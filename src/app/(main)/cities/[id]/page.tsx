'use client'

import { useMemo } from 'react'
import Link from 'next/link'
import { useParams, useRouter, useSearchParams } from 'next/navigation'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { ArrowLeft, MapPin } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { CATEGORIES, CATEGORY_ICON, CATEGORY_LABEL_KEY, isCategory } from '@/lib/place-categories'
import { type Area, areaName, countryName } from '@/lib/areas'
import { LoadingScreen } from '@/components/ui/spinner'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'

type Row = { id: string; name_en: string; name_he: string | null; address: string; category: string; neighborhood_id: number | null }

/** One city: its neighborhoods and everything we have there, by kind. ?kind=shul&n=<neighborhood id> */
export default function CityPage() {
  const { t, i18n } = useTranslation()
  const lang = i18n.language
  const router = useRouter()
  const sp = useSearchParams()
  const id = parseInt(String(useParams().id || ''), 10)
  const kind = isCategory(sp.get('kind')) ? sp.get('kind')! : 'shul'
  const hood = sp.get('n') ? parseInt(sp.get('n')!, 10) : null

  const { data, isLoading } = useQuery({
    queryKey: ['city', id],
    enabled: Number.isFinite(id),
    staleTime: 10 * 60 * 1000,
    queryFn: async () => {
      const sb = createClient()
      const [a, p, n] = await Promise.all([
        sb.from('areas').select('*').eq('id', id).maybeSingle(),
        sb.from('places').select('id,name_en,name_he,address,category,neighborhood_id')
          .eq('city_id', id).eq('status', 'approved').order('name_en').limit(3000),
        sb.from('areas').select('*').eq('city_id', id).eq('kind', 'neighborhood'),
      ])
      if (a.error || p.error || n.error) throw a.error || p.error || n.error
      return { city: a.data as Area | null, places: (p.data || []) as Row[], hoods: (n.data || []) as Area[] }
    },
  })

  const set = (k: string, v: string | null) => {
    const u = new URLSearchParams(sp.toString())
    if (v == null) u.delete(k); else u.set(k, v)
    if (k === 'kind') u.delete('n')
    router.replace(`?${u.toString()}`, { scroll: false })
  }

  const ofKind = useMemo(() => (data?.places || []).filter(p => p.category === kind), [data, kind])
  const hoodCounts = useMemo(() => {
    const m = new Map<number, number>()
    for (const p of ofKind) if (p.neighborhood_id) m.set(p.neighborhood_id, (m.get(p.neighborhood_id) || 0) + 1)
    return (data?.hoods || []).filter(h => m.has(h.id)).map(h => ({ ...h, places: m.get(h.id)! }))
      .sort((a, b) => b.places - a.places || a.name.localeCompare(b.name))
  }, [data, ofKind])
  const shown = hood ? ofKind.filter(p => p.neighborhood_id === hood) : ofKind
  const hoodName = (nid: number | null) => {
    const h = nid ? data?.hoods.find(x => x.id === nid) : null
    return h ? areaName(h, lang) : null
  }

  if (isLoading) return <LoadingScreen message={t('common.loading')} />
  if (!data?.city) return <div className="container max-w-3xl py-8"><p>{t('cities.notFound')}</p></div>
  const city = data.city
  const kindsHere = CATEGORIES.filter(c => data.places.some(p => p.category === c))

  return (
    <div className="container max-w-3xl py-6 sm:py-8">
      <Link href={`/cities?kind=${kind}`} className="text-sm text-muted-foreground hover:text-primary inline-flex items-center gap-1">
        <ArrowLeft className="h-4 w-4 rtl:rotate-180" /> {t('cities.title')}
      </Link>
      <h1 className="text-2xl sm:text-3xl font-bold mt-2">
        {t('cities.kindIn', { kind: t(`cities.kinds.${kind}`), city: areaName(city, lang) })}
      </h1>
      <p className="text-muted-foreground">
        {[city.admin1 !== city.name ? city.admin1 : null, countryName(city.country_code, lang)].filter(Boolean).join(', ')}
        {' · '}{t('cities.count', { count: ofKind.length })}
      </p>

      <div className="flex flex-wrap gap-2 my-4">
        {kindsHere.map(c => {
          const Icon = CATEGORY_ICON[c]
          return (
            <button key={c} onClick={() => set('kind', c)}
              className={cn('flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-sm',
                c === kind ? 'bg-primary text-primary-foreground border-primary' : 'hover:bg-muted')}>
              <Icon className="h-4 w-4" /> {t(CATEGORY_LABEL_KEY[c])}
              <span className="opacity-70">{data.places.filter(p => p.category === c).length}</span>
            </button>
          )
        })}
        <Button asChild variant="outline" size="sm" className="rounded-full">
          <Link href={`/map?tab=${kind}&lat=${city.latitude}&lng=${city.longitude}&z=13`}><MapPin className="h-4 w-4 me-1" />{t('nav.map')}</Link>
        </Button>
      </div>

      {hoodCounts.length > 0 && (
        <div className="mb-5">
          <h2 className="text-sm font-semibold text-muted-foreground mb-2">{t('cities.neighborhoods')}</h2>
          <div className="flex flex-wrap gap-1.5">
            <button onClick={() => set('n', null)}
              className={cn('rounded-md border px-2.5 py-1 text-sm', !hood ? 'bg-muted font-medium' : 'hover:bg-muted')}>
              {t('cities.all')} <span className="text-muted-foreground">{ofKind.length}</span>
            </button>
            {hoodCounts.map(h => (
              <button key={h.id} onClick={() => set('n', String(h.id))}
                className={cn('rounded-md border px-2.5 py-1 text-sm', hood === h.id ? 'bg-muted font-medium' : 'hover:bg-muted')}>
                {areaName(h, lang)} <span className="text-muted-foreground">{h.places}</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {shown.length === 0 ? <p className="text-muted-foreground">{t('cities.empty')}</p> : (
        <ul className="divide-y">
          {shown.map(p => (
            <li key={p.id}>
              <Link href={`/map?tab=${p.category}&place=${p.id}`} className="block py-2.5 hover:bg-muted/50 rounded-md px-1 -mx-1">
                <div className="font-medium">{(lang === 'he' && p.name_he) || p.name_en}</div>
                <div className="text-sm text-muted-foreground">
                  {!hood && hoodName(p.neighborhood_id) && <span>{hoodName(p.neighborhood_id)} · </span>}{p.address}
                </div>
              </Link>
            </li>
          ))}
        </ul>
      )}
      <p className="text-xs text-muted-foreground mt-8">{t('cities.credit')}</p>
    </div>
  )
}

