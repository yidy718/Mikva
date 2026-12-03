'use client'

import Link from 'next/link'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { CalendarCheck, ShieldCheck } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { CERTIFIERS } from '@/lib/certifiers'
import { CATEGORY_ICON, isCategory } from '@/lib/place-categories'
import { LoadingScreen } from '@/components/ui/spinner'
import { Card, CardContent } from '@/components/ui/card'

type Group = {
  checked_at: string
  n: number
  source: string | null
  category: string
  places: { id: string; name: string | null; address: string; category: string }[]
}

/** Recently checked: agency list imports (one line each), our research, admin edits and visitors' Verify. */
export default function RecentPage() {
  const { t, i18n } = useTranslation()
  const locale = i18n.language === 'he' ? 'he-IL' : 'en-US'
  const { data: groups = [], isLoading } = useQuery({
    queryKey: ['recent-checks'],
    staleTime: 5 * 60 * 1000,
    queryFn: async (): Promise<Group[]> => {
      const { data, error } = await createClient().rpc('recent_checks', { max_groups: 60 })
      if (error) throw error
      return (data || []) as Group[]
    },
  })

  if (isLoading) return <LoadingScreen message={t('common.loading')} />

  const when = (iso: string) => new Date(iso).toLocaleString(locale, {
    month: 'short', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit',
  })

  return (
    <div className="container max-w-2xl py-6 sm:py-8">
      <h1 className="text-2xl sm:text-3xl font-bold flex items-center gap-2">
        <CalendarCheck className="h-7 w-7 text-primary" /> {t('recent.title')}
      </h1>
      <p className="text-muted-foreground mt-2 mb-6">{t('recent.intro')}</p>

      {groups.length === 0 ? (
        <p className="text-muted-foreground">{t('recent.empty')}</p>
      ) : (
        <div className="space-y-3">
          {groups.map(g => {
            const agency = g.source && g.source !== 'curated' ? CERTIFIERS[g.source]?.label : null
            // many places stamped at one moment = an agency import or our research; a few could be visitors, so no label
            const title = g.n <= 3 ? null
              : agency ? t('recent.agencyList', { agency, count: g.n })
              : g.source === 'curated' ? t('recent.researched', { count: g.n })
              : null
            return (
              <Card key={g.checked_at}>
                <CardContent className="py-3 px-4">
                  <p className="text-xs text-muted-foreground">{when(g.checked_at)}</p>
                  {title && (
                    <p className="font-medium flex items-center gap-1.5 mt-0.5">
                      <ShieldCheck className="h-4 w-4 text-green-700 dark:text-green-400 shrink-0" /> {title}
                    </p>
                  )}
                  <ul className="mt-1.5 space-y-1">
                    {g.places.map(p => {
                      const Icon = CATEGORY_ICON[isCategory(p.category) ? p.category : 'mikvah']
                      return (
                        <li key={p.id}>
                          <Link href={`/map?tab=${p.category}&place=${p.id}`} className="flex w-full items-start gap-2 rounded-md -mx-1 px-1 py-1 hover:bg-muted">
                            <Icon className="h-4 w-4 mt-0.5 text-muted-foreground shrink-0" />
                            <span className="min-w-0">
                              <span dir="auto" className="font-medium block truncate">{p.name}</span>
                              <span dir="auto" className="text-xs text-muted-foreground block truncate">{p.address}</span>
                            </span>
                          </Link>
                        </li>
                      )
                    })}
                  </ul>
                  {g.n > g.places.length && (
                    <p className="text-xs text-muted-foreground mt-1">{t('recent.andMore', { count: g.n - g.places.length })}</p>
                  )}
                </CardContent>
              </Card>
            )
          })}
        </div>
      )}
    </div>
  )
}
