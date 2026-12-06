// Cities and neighborhoods (public.areas, from GeoNames). Pages: /cities and /cities/<id>-<slug>.
export type Area = {
  id: number
  kind: 'city' | 'neighborhood'
  name: string
  name_he: string | null
  country_code: string | null
  admin1: string | null
  city_id: number | null
  latitude: number
  longitude: number
  places: number
}

export const areaName = (a: Pick<Area, 'name' | 'name_he'>, lang: string) => (lang === 'he' && a.name_he) || a.name

export const areaHref = (a: Pick<Area, 'id' | 'name'>) =>
  `/cities/${a.id}-${a.name.normalize('NFKD').replace(/[^\w\s-]/g, '').trim().toLowerCase().replace(/[\s_]+/g, '-')}`

export function countryName(code: string | null, lang: string) {
  if (!code) return ''
  try { return new Intl.DisplayNames([lang === 'he' ? 'he' : 'en'], { type: 'region' }).of(code) || code } catch { return code }
}
