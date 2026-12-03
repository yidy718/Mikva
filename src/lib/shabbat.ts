// Shabbat page helpers: Friday opening hours, walking time, and this week's times from Hebcal.

const OSM_DAYS = ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa']

/** Does an OSM day spec like "Mo-Th", "Fr", "Su,Tu-Th" or "Mo-Fr" include `day` (0 = Sunday)? */
function osmDaysInclude(spec: string, day: number): boolean {
  return spec.split(',').some(part => {
    const [a, b] = part.trim().split('-').map(d => OSM_DAYS.indexOf(d.trim().slice(0, 2)))
    if (a < 0) return false
    if (b === undefined || b < 0) return a === day
    return a <= b ? day >= a && day <= b : day >= a || day <= b // wraps past Sunday: "Fr-Mo"
  })
}

/**
 * Friday hours from hours_of_operation: { friday: { open, close, closed } } or an OSM string
 * ("Mo-Th 07:45-19:45; Fr 07:45-14:30; Sa off"). 'closed', a time text like "07:45-14:30", or null when not listed.
 */
export function fridayHours(hours: unknown): string | null {
  if (!hours) return null
  if (typeof hours === 'object' && !Array.isArray(hours)) {
    const f = (hours as Record<string, { open?: string; close?: string; closed?: boolean }>).friday
    if (!f) return null
    if (f.closed) return 'closed'
    return [f.open, f.close].filter(Boolean).join('-') || null
  }
  if (typeof hours !== 'string') return null
  if (/^\s*24\/7\s*$/.test(hours)) return '24/7'
  let found: string | null = null
  for (const rule of hours.split(';')) {
    const m = rule.trim().match(/^((?:(?:Mo|Tu|We|Th|Fr|Sa|Su)(?:\s*-\s*(?:Mo|Tu|We|Th|Fr|Sa|Su))?\s*,?\s*)+)\s+(.+)$/)
    if (!m || !osmDaysInclude(m[1].replace(/\s/g, ''), 5)) continue
    const times = m[2].trim()
    found = /^(off|closed)$/i.test(times) ? 'closed' : times.replace(/\s/g, '') // later rules win, as in OSM
  }
  return found
}

/** Rough walking time: streets are about 1.3x longer than a straight line, 80 m a minute. */
export function walkMinutes(distanceM: number) {
  return Math.max(1, Math.round((distanceM * 1.3) / 80))
}
export const WALKABLE_MIN = 40

export type ShabbatTimes = {
  candles: string | null // ISO time with the place's offset
  havdalah: string | null
  parsha: { en: string; he: string } | null
  holidays: { en: string; he: string; date: string }[]
}

/** This (or the coming) Shabbat at a point, from Hebcal (CC BY 4.0). Havdalah at tzeis 8.5 degrees. */
export async function fetchShabbatTimes(lat: number, lng: number, tz: string): Promise<ShabbatTimes> {
  const q = new URLSearchParams({
    cfg: 'json', latitude: lat.toFixed(4), longitude: lng.toFixed(4), tzid: tz, M: 'on', leyning: 'off',
  })
  const res = await fetch(`https://www.hebcal.com/shabbat?${q}`)
  if (!res.ok) throw new Error(`Hebcal ${res.status}`)
  const data = await res.json() as { items?: { category: string; title: string; hebrew?: string; date: string }[] }
  const items = data.items || []
  const first = (c: string) => items.find(i => i.category === c)
  const candles = first('candles')
  const havdalah = items.find(i => i.category === 'havdalah' && (!candles || i.date > candles.date))
  const parsha = first('parashat')
  return {
    candles: candles?.date || null,
    havdalah: havdalah?.date || null,
    parsha: parsha ? { en: parsha.title, he: parsha.hebrew || parsha.title } : null,
    // holidays from Friday to havdalah (e.g. Chanukah candles that week)
    holidays: items
      .filter(i => i.category === 'holiday' && (!candles || i.date.slice(0, 10) >= candles.date.slice(0, 10))
        && (!havdalah || i.date.slice(0, 10) <= havdalah.date.slice(0, 10)))
      .map(i => ({ en: i.title, he: i.hebrew || i.title, date: i.date })),
  }
}
