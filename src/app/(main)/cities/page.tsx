'use client'

import { useEffect, useMemo, useState } from 'react'
import Link from 'next/link'
import { useRouter } from 'next/navigation'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Building2, Search } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { CATEGORIES, CATEGORY_ICON, CATEGORY_LABEL_KEY, isCategory } from '@/lib/place-categories'
import { type Area, areaHref, areaName, countryName } from '@/lib/areas'
import { LoadingScreen } from '@/components/ui/spinner'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'

/** Every city we have places in, by country, with how many of the chosen kind. */
export default function CitiesPage() {
  const { t, i18n } = useTranslation()
  const lang = i18n.language
  const router = useRouter()
  const [kind, setKind] = useState<string>('shul')
  useEffect(() => {
    const k = new URLSearchParams(window.location.search).get('kind')
    if (isCategory(k)) setKind(k)
  }, [])
  const [q, setQ] = useState('')

  const { data: cities = [], isLoading } = useQuery({
    queryKey: ['area-counts', kind],
    staleTime: 30 * 60 * 1000,
    queryFn: async (): Promise<Area[]> => {
      const { data, error } = await createClient().rpc('area_counts', { p_category: kind })
      if (error) throw error
      return ((data || []) as Area[]).filter(a => a.kind === 'city')
    },
  })

  const groups = useMemo(() => {
    const needle = q.trim().toLowerCase()
    const shown = needle
      ? cities.filter(c => c.name.toLowerCase().includes(needle) || (c.name_he || '').includes(needle)
          || (c.admin1 || '').toLowerCase().includes(needle) || countryName(c.country_code, lang).toLowerCase().includes(needle))
      : cities
    const by = new Map<string, Area[]>()
    for (const c of shown) by.set(c.country_code || '', [...(by.get(c.country_code || '') || []), c])
    return [...by.entries()]
      .map(([cc, list]) => ({ cc, list, total: list.reduce((s, c) => s + c.places, 0) }))
      .sort((a, b) => b.total - a.total)
  }, [cities, q, lang])

  return (
    <div className="container max-w-3xl py-6 sm:py-8">
      <h1 className="text-2xl sm:text-3xl font-bold flex items-center gap-2">
        <Building2 className="h-7 w-7 text-primary" /> {t('cities.title')}
      </h1>
      <p className="text-muted-foreground mt-2">{t('cities.intro')}</p>

      <div className="flex flex-wrap gap-2 my-4">
        {CATEGORIES.map(c => {
          const Icon = CATEGORY_ICON[c]
          return (
            <button key={c} onClick={() => { setKind(c); router.replace(`/cities?kind=${c}`, { scroll: false }) }}
              className={cn('flex items-center gap-1.5 rounded-full border px-3 py-1.5 text-sm',
                c === kind ? 'bg-primary text-primary-foreground border-primary' : 'hover:bg-muted')}>
              <Icon className="h-4 w-4" /> {t(CATEGORY_LABEL_KEY[c])}
            </button>
          )
        })}
      </div>
      <div className="relative mb-6">
        <Search className="absolute start-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted-foreground" />
        <Input value={q} onChange={e => setQ(e.target.value)} placeholder={t('cities.search')} className="ps-9" />
      </div>

      {isLoading ? <LoadingScreen message={t('common.loading')} /> : groups.length === 0 ? (
        <p className="text-muted-foreground">{t('cities.empty')}</p>
      ) : groups.map(g => (
        <section key={g.cc} className="mb-6">
          <h2 className="font-semibold text-lg mb-2">
            {countryName(g.cc, lang)} <span className="text-muted-foreground text-sm font-normal">· {g.total}</span>
          </h2>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-6">
            {g.list.map(c => (
              <Link key={c.id} href={`${areaHref(c)}?kind=${kind}`}
                className="flex items-baseline justify-between gap-2 border-b py-2 hover:text-primary">
                <span className="truncate">
                  {areaName(c, lang)}
                  {c.country_code === 'US' && c.admin1 && <span className="text-muted-foreground text-sm">, {c.admin1}</span>}
                </span>
                <span className="text-sm text-muted-foreground shrink-0">{c.places}</span>
              </Link>
            ))}
          </div>
        </section>
      ))}
      <p className="text-xs text-muted-foreground mt-8">{t('cities.credit')}</p>
    </div>
  )
}

