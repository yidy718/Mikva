'use client'

import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { ShieldCheck, FileText, ExternalLink, AlertTriangle } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { CERTIFIERS, isCertifier } from '@/lib/certifiers'
import type { Mikvah, PlaceSource } from '@/lib/supabase/database.types'

const STALE_DAYS = 60

type Shown = Pick<PlaceSource, 'source' | 'url' | 'certificate_url' | 'seen_at'>

/** "Certified by MK - on the mk.ca list as of Dec 3, 2026" with the certificate and agency page, when an agency list has the place. */
export function CertifiedBy({ place }: { place: Mikvah }) {
  const { t, i18n } = useTranslation()
  const { data: rows = [] } = useQuery({
    queryKey: ['place-sources', place.id],
    queryFn: async (): Promise<Shown[]> => {
      const { data, error } = await createClient()
        .from('place_sources')
        .select('source,url,certificate_url,seen_at')
        .eq('place_id', place.id)
        .in('source', Object.keys(CERTIFIERS))
      return error ? [] : (data as Shown[]) // table not there yet: fall back below
    },
    staleTime: 10 * 60 * 1000,
  })

  // Before place_sources existed, the place itself says which agency list it came from
  const shown: Shown[] = rows.length ? rows : isCertifier(place.source) && place.last_verified_at ? [{
    source: place.source,
    url: place.external_id ? CERTIFIERS[place.source].pageUrl?.(place.external_id) ?? null : null,
    certificate_url: null,
    seen_at: place.last_verified_at,
  }] : []
  if (!shown.length) return null

  const locale = i18n.language === 'he' ? 'he-IL' : 'en-US'
  return (
    <div className="space-y-2">
      {shown.map(s => {
        const c = CERTIFIERS[s.source]
        const seen = new Date(s.seen_at)
        const stale = Date.now() - seen.getTime() > STALE_DAYS * 86400000
        return (
          <div key={s.source} className="rounded-md border border-green-600/30 bg-green-50 dark:bg-green-950/30 p-3 text-sm">
            <p className="flex items-center gap-1.5 font-medium text-green-800 dark:text-green-300">
              <ShieldCheck className="h-4 w-4 shrink-0" />
              {t('places.certified.title', { agency: c.label })}
            </p>
            <p className="text-muted-foreground mt-0.5">
              {t('places.certified.checked', { site: c.site, date: seen.toLocaleDateString(locale, { year: 'numeric', month: 'short', day: 'numeric' }) })}
            </p>
            {stale && (
              <p className="flex items-center gap-1 mt-1 text-amber-700 dark:text-amber-400">
                <AlertTriangle className="h-4 w-4 shrink-0" /> {t('places.certified.stale')}
              </p>
            )}
            {(s.certificate_url || s.url) && (
              <div className="flex flex-wrap gap-x-4 gap-y-1 mt-1.5">
                {s.certificate_url && (
                  <a href={s.certificate_url} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-1 text-primary hover:underline">
                    <FileText className="h-3.5 w-3.5" /> {t('places.certified.certificate')}
                  </a>
                )}
                {s.url && (
                  <a href={s.url} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-1 text-primary hover:underline">
                    <ExternalLink className="h-3.5 w-3.5" /> {t('places.certified.page', { agency: c.label })}
                  </a>
                )}
              </div>
            )}
          </div>
        )
      })}
    </div>
  )
}
