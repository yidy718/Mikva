// The one list of mikvah types. DB enum: supabase/migrations (mikvah_type).
export const MIKVAH_TYPES = ['men_only', 'women_only', 'separate_hours', 'family', 'unknown'] as const
export type MikvahTypeValue = (typeof MIKVAH_TYPES)[number]

// i18n key under mikvah.types.*
export const MIKVAH_TYPE_LABEL_KEY: Record<MikvahTypeValue, string> = {
  men_only: 'mikvah.types.menOnly',
  women_only: 'mikvah.types.womenOnly',
  separate_hours: 'mikvah.types.separateHours',
  family: 'mikvah.types.family',
  unknown: 'mikvah.types.unknown',
}

// [normal, selected]
export const MIKVAH_TYPE_COLOR: Record<MikvahTypeValue, [string, string]> = {
  men_only: ['#60a5fa', '#3b82f6'],
  women_only: ['#f472b6', '#db2777'],
  separate_hours: ['#a78bfa', '#8b5cf6'],
  family: ['#34d399', '#10b981'],
  unknown: ['#94a3b8', '#64748b'],
}

export function isMikvahType(v: unknown): v is MikvahTypeValue {
  return typeof v === 'string' && (MIKVAH_TYPES as readonly string[]).includes(v)
}

export function mikvahTypeLabelKey(v: string): string {
  return isMikvahType(v) ? MIKVAH_TYPE_LABEL_KEY[v] : MIKVAH_TYPE_LABEL_KEY.unknown
}
