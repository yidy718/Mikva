'use client'

import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Store } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'

type Ref = { id: string; name_en: string | null; name_he: string | null }

/** Ask the map page to open another place's window (map/page.tsx listens). */
export function openPlace(id: string) {
  window.dispatchEvent(new CustomEvent('mikva:open-place', { detail: { id } }))
}

/**
 * Where a place is inside another one (places.inside_place_id): "Inside Fooderie Market" on a counter, and on the
 * market the list of what is inside it. Each name opens that place.
 */
export function PlaceInside({ place }: { place: { id: string; inside_place_id?: string | null } }) {
  const { t, i18n } = useTranslation()
  const he = i18n.language === 'he'
  const { data } = useQuery({
    queryKey: ['place-inside', place.id, place.inside_place_id],
    queryFn: async () => {
      const sb = createClient()
      const [parent, kids] = await Promise.all([
        place.inside_place_id
          ? sb.from('places').select('id,name_en,name_he').eq('id', place.inside_place_id).eq('status', 'approved').maybeSingle()
          : Promise.resolve({ data: null }),
        sb.from('places').select('id,name_en,name_he').eq('inside_place_id', place.id).eq('status', 'approved').order('name_en'),
      ])
      return { parent: (parent.data || null) as Ref | null, kids: ((kids as { data: Ref[] | null }).data || []) }
    },
    staleTime: 5 * 60 * 1000,
  })
  if (!data || (!data.parent && !data.kids.length)) return null
  const name = (p: Ref) => (he && p.name_he) || p.name_en || p.name_he || ''
  const link = (p: Ref) => (
    <button type="button" onClick={() => openPlace(p.id)} className="text-primary hover:underline text-start" dir="auto">
      {name(p)}
    </button>
  )

  return (
    <div className="flex items-start gap-3">
      <Store className="h-5 w-5 text-muted-foreground mt-0.5 shrink-0" />
      <div className="min-w-0 text-sm space-y-1">
        {data.parent && <p>{t('places.inside.in')} {link(data.parent)}</p>}
        {data.kids.length > 0 && (
          <div>
            <p className="font-medium">{t('places.inside.here')}</p>
            <ul className="flex flex-wrap gap-x-3 gap-y-0.5">
              {data.kids.map(k => <li key={k.id}>{link(k)}</li>)}
            </ul>
          </div>
        )}
      </div>
    </div>
  )
}
