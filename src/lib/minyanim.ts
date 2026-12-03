// Minyan rows -> readable lines, grouped by tefillah.
import type { TFunction } from 'i18next'
import type { Minyan, Prayer } from './supabase/database.types'

export const PRAYERS: Prayer[] = ['vasikin', 'shacharis', 'mincha', 'mincha_maariv', 'maariv', 'kabbalas_shabbos']

/** [0,1,2,3,4] -> "Sun-Thu", [6] -> "Shabbos", [0,2,4] -> "Sun, Tue, Thu" */
export function formatDays(days: number[], t: TFunction): string {
  const d = [...new Set(days)].sort((a, b) => a - b)
  const name = (n: number) => t(`places.days.${n}`)
  const runs: number[][] = []
  for (const x of d) {
    const last = runs[runs.length - 1]
    if (last && x === last[last.length - 1] + 1) last.push(x)
    else runs.push([x])
  }
  return runs.map(r => (r.length >= 3 ? `${name(r[0])}-${name(r[r.length - 1])}` : r.map(name).join(', '))).join(', ')
}

export function formatMinyanTime(m: Minyan, t: TFunction, locale: string): string {
  if (m.time_type === 'zman' && m.zman) {
    const zman = t(`places.zman.${m.zman}`)
    if (!m.offset_minutes) return t('places.atZman', { zman })
    return t(m.offset_minutes < 0 ? 'places.beforeZman' : 'places.afterZman', { min: Math.abs(m.offset_minutes), zman })
  }
  if (!m.fixed_time) return ''
  const [h, min] = m.fixed_time.split(':').map(Number)
  return new Date(2000, 0, 1, h, min).toLocaleTimeString(locale, { hour: 'numeric', minute: '2-digit' })
}

/** -> [{ prayer, lines: ["Sun-Thu 6:30 AM, 7:15 AM", "Shabbos 8:45 AM"] }] */
export function groupMinyanim(rows: Minyan[], t: TFunction, locale: string, extra?: (m: Minyan) => string | null) {
  return PRAYERS.map(prayer => {
    const mine = rows.filter(r => r.prayer === prayer).sort((a, b) => a.sort - b.sort ||
      (a.fixed_time || '').localeCompare(b.fixed_time || ''))
    const byDays = new Map<string, string[]>()
    for (const r of mine) {
      const key = formatDays(r.days, t)
      const more = extra?.(r)
      byDays.set(key, [...(byDays.get(key) || []),
        formatMinyanTime(r, t, locale) + (more ? ` (${more})` : '') + (r.notes ? ` - ${r.notes}` : '')])
    }
    return { prayer, lines: [...byDays].map(([days, times]) => `${days}: ${times.join(', ')}`) }
  }).filter(g => g.lines.length > 0)
}
