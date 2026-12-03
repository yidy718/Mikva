'use client'

import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { MessageCircle, Send, Users, Globe } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import type { Database } from '@/lib/supabase/database.types'

export type CommunityLink = Database['public']['Tables']['community_links']['Row']
const ICON = { whatsapp: MessageCircle, telegram: Send, facebook: Users, website: Globe, other: Globe }

/** Community groups whose area covers this point (current ones only). Renders nothing when there are none. */
export function CommunityLinks({ lat, lng, framed = true }: { lat: number; lng: number; framed?: boolean }) {
  const { t } = useTranslation()
  const { data: links = [] } = useQuery({
    queryKey: ['links-near', lat.toFixed(3), lng.toFixed(3)],
    staleTime: 30 * 60 * 1000,
    queryFn: async (): Promise<CommunityLink[]> => {
      const { data, error } = await createClient().rpc('links_near', { p_lat: lat, p_lng: lng })
      if (error) throw error
      return (data || []) as CommunityLink[]
    },
  })
  if (!links.length) return null

  const list = (
    <ul className="space-y-2">
      {links.map(l => {
        const Icon = ICON[l.kind] || Globe
        return (
          <li key={l.id}>
            <a href={l.url} target="_blank" rel="noopener noreferrer nofollow" className="flex w-full items-start gap-2.5 hover:opacity-80">
              <Icon className="h-4 w-4 mt-0.5 text-green-700 dark:text-green-400 shrink-0" />
              <span className="min-w-0">
                <span dir="auto" className="font-medium block">{l.name}</span>
                {(l.note || l.area_name) && <span dir="auto" className="text-xs text-muted-foreground block">{l.note || l.area_name}</span>}
              </span>
            </a>
          </li>
        )
      })}
    </ul>
  )
  if (!framed) return list
  return (
    <div className="rounded-lg border p-3 text-sm space-y-2">
      <p className="font-medium flex items-center gap-1.5"><Users className="h-4 w-4 text-primary" /> {t('groups.title')}</p>
      {list}
    </div>
  )
}
