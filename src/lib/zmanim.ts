// Zmanim and "next minyan" for a place, in the place's own time zone (not the viewer's).
// Approximate (GRA shaos zmaniyos from sunrise to sunset; alos 16.1 deg, tzeis 8.5 deg) - the UI says so.
import * as SunCalc from 'suncalc'
import tzLookup from '@photostructure/tz-lookup'
import type { Minyan, Zman } from './supabase/database.types'

let added = false
function ensureTimes() {
  if (added) return
  SunCalc.addTime(-16.1, 'alos', 'alosEvening')
  SunCalc.addTime(-8.5, 'tzeisMorning', 'tzeis')
  added = true
}

export function placeTimeZone(lat: number, lng: number): string {
  try { return tzLookup(lat, lng) } catch { return 'UTC' }
}

/** Wall-clock date parts of an instant in a time zone. weekday: 0 = Sunday .. 6 = Shabbos */
export function tzParts(instant: Date, tz: string) {
  const f = new Intl.DateTimeFormat('en-US', {
    timeZone: tz, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
    hourCycle: 'h23', weekday: 'short',
  })
  const p = Object.fromEntries(f.formatToParts(instant).map(x => [x.type, x.value]))
  const weekday = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(p.weekday)
  return { y: +p.year, m: +p.month, d: +p.day, weekday, minutes: +p.hour * 60 + +p.minute }
}

function utcOffsetMinutes(instant: Date, tz: string) {
  const p = tzParts(instant, tz)
  const asUtc = Date.UTC(p.y, p.m - 1, p.d, Math.floor(p.minutes / 60), p.minutes % 60)
  return Math.round((asUtc - Math.floor(instant.getTime() / 60000) * 60000) / 60000)
}

/** Zmanim for the civil day (in tz) that contains `day`. */
export function zmanimFor(lat: number, lng: number, tz: string, day = new Date()): Record<Zman, Date | null> {
  ensureTimes()
  const t = SunCalc.getTimes(day, lat, lng, 0, utcOffsetMinutes(day, tz))
  const sunrise = t.sunrise, sunset = t.sunset
  const shaah = sunrise && sunset ? (sunset.getTime() - sunrise.getTime()) / 12 : null
  const plus = (d: Date | null, ms: number | null) => (d && ms !== null ? new Date(d.getTime() + ms) : null)
  return {
    alos: (t.alos as Date) || null,
    sunrise,
    chatzos: t.solarNoon,
    mincha_gedola: plus(t.solarNoon, shaah === null ? null : shaah / 2),
    plag: plus(sunset, shaah === null ? null : -1.25 * shaah),
    sunset,
    tzeis: (t.tzeis as Date) || null,
  }
}

type Timed = Pick<Minyan, 'time_type' | 'fixed_time' | 'zman' | 'offset_minutes'>

/** Minutes after local midnight when this minyan is, on the day containing `day`; null if unknown. */
export function minyanMinutes(m: Timed, lat: number, lng: number, tz: string, day = new Date()): number | null {
  if (m.time_type !== 'zman') {
    if (!m.fixed_time) return null
    const [h, min] = m.fixed_time.split(':').map(Number)
    return h * 60 + min
  }
  if (!m.zman) return null
  const z = zmanimFor(lat, lng, tz, day)[m.zman]
  if (!z) return null
  return tzParts(new Date(z.getTime() + m.offset_minutes * 60000), tz).minutes
}

export function formatMinutes(minutes: number, locale: string) {
  return new Date(2000, 0, 1, Math.floor(minutes / 60), minutes % 60)
    .toLocaleTimeString(locale, { hour: 'numeric', minute: '2-digit' })
}

/** The next minyan from now (in the place's time zone), looking up to a week ahead. */
export function nextMinyan<T extends Timed & { days: number[] }>(
  rows: T[], lat: number, lng: number, tz: string, now = new Date(),
): { row: T; minutes: number; dayOffset: number } | null {
  const today = tzParts(now, tz)
  for (let dayOffset = 0; dayOffset < 7; dayOffset++) {
    const day = new Date(now.getTime() + dayOffset * 86400000)
    const weekday = (today.weekday + dayOffset) % 7
    let best: { row: T; minutes: number; dayOffset: number } | null = null
    for (const row of rows) {
      if (!row.days.includes(weekday)) continue
      const minutes = minyanMinutes(row, lat, lng, tz, day)
      if (minutes === null || (dayOffset === 0 && minutes <= today.minutes)) continue
      if (!best || minutes < best.minutes) best = { row, minutes, dayOffset }
    }
    if (best) return best
  }
  return null
}
