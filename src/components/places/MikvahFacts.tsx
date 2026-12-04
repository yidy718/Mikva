'use client'

import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Landmark, ExternalLink } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'

// What the mikvah directories say about a mikvah (place_sources.details, scripts/import-mikvah-org.py and
// import-mikvah-usa.py): who runs it, when it opened, the rav, how it is built.
type Row = { source: string; url: string | null; details: Record<string, string | null> | null }
const SOURCES = ['mikvah_org', 'mikvah_usa'] as const
const SITE: Record<string, string> = { mikvah_org: 'mikvah.org', mikvah_usa: 'Mikvah USA' }

export function MikvahFacts({ placeId }: { placeId: string }) {
  const { t } = useTranslation()
  const { data: rows = [] } = useQuery({
    queryKey: ['mikvah-facts', placeId],
    queryFn: async (): Promise<Row[]> => {
      const { data, error } = await createClient()
        .from('place_sources')
        .select('source,url,details')
        .eq('place_id', placeId)
        .in('source', [...SOURCES])
      return error ? [] : (data as Row[])
    },
    staleTime: 10 * 60 * 1000,
  })
  const org = rows.find(r => r.source === 'mikvah_org')?.details || {}
  const usa = rows.find(r => r.source === 'mikvah_usa')?.details || {}
  const facts: [string, string][] = []
  const runBy = usa.congregation || org.shul
  if (runBy) facts.push([t('mikvahFacts.runBy'), runBy])
  if (usa.opened) facts.push([t('mikvahFacts.opened'), usa.opened])
  if (usa.renovated) facts.push([t('mikvahFacts.renovated'), usa.renovated])
  if (org.supervision) facts.push([t('mikvahFacts.supervision'), org.supervision])
  if (org.type) facts.push([t('mikvahFacts.construction'), org.type])
  const links = rows.filter(r => r.url)
  if (!facts.length && !links.length) return null

  return (
    <div className="flex items-start gap-3">
      <Landmark className="h-5 w-5 text-muted-foreground mt-0.5 shrink-0" />
      <div className="min-w-0 space-y-1">
        {facts.length > 0 && (
          <dl className="text-sm grid grid-cols-[auto_1fr] gap-x-3 gap-y-0.5">
            {facts.map(([k, v]) => (
              <div key={k} className="contents">
                <dt className="text-muted-foreground">{k}</dt>
                <dd dir="auto">{v}</dd>
              </div>
            ))}
          </dl>
        )}
        {links.length > 0 && (
          <div className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
            {links.map(r => (
              <a key={r.source} href={r.url!} target="_blank" rel="noopener noreferrer"
                 className="inline-flex items-center gap-1 text-primary hover:underline">
                <ExternalLink className="h-3.5 w-3.5" /> {t('mikvahFacts.onSite', { site: SITE[r.source] })}
              </a>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
