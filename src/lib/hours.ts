// hours_of_operation: { sunday: { open: '19:00', close: '22:00', closed?: boolean }, ... } or a free-text string.
const DAYS = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'] as const

type DayHours = { open?: string; close?: string; closed?: boolean }

export function formatHours(
  hours: unknown,
  t: (key: string) => string
): { day: string; text: string }[] | string | null {
  if (!hours) return null
  if (typeof hours === 'string') return hours.trim() || null
  if (typeof hours !== 'object') return null
  const h = hours as Record<string, DayHours>
  const rows = DAYS.filter(d => h[d]).map(d => {
    const v = h[d]
    const text = v.closed ? t('mikvah.closed') : [v.open, v.close].filter(Boolean).join(' – ')
    return { day: t(`days.${d}`), text }
  }).filter(r => r.text)
  return rows.length ? rows : null
}
