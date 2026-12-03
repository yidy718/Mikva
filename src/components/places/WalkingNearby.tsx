'use client'

import Link from 'next/link'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Footprints, Flame, BedDouble, Loader2 } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { walkMinutes, WALKABLE_MIN } from '@/lib/shabbat'
import { useMyHechshers } from '@/lib/hooks/useMyHechshers'
import { useHotelsNear, shabbatFromHotel } from '@/lib/hooks/useHotelsNear'
import type { Database } from '@/lib/supabase/database.types'
import type { Mikvah } from '@/lib/types'

type Near = Database['public']['Functions']['nearby_places']['Returns'][number]

/**
 * "Within walking distance": the nearest shul, kosher food (one of my hechsherim if I set any) and mikvah
 * from this place, with walking minutes; a mikvah further away shows in km. Plus a link to the Shabbat page here.
 */
export function WalkingNearby({ place }: { place: Mikvah }) {
  const { t, i18n } = useTranslation()
  const he = i18n.language === 'he'
  const lat = Number(place.latitude), lng = Number(place.longitude)
  const { ids: mine } = useMyHechshers()

  const { data } = useQuery({
    queryKey: ['walking-nearby', place.id],
    staleTime: 10 * 60 * 1000,
    queryFn: async () => {
      const rpc = (radius: number, category: string) => createClient()
        .rpc('nearby_places', { p_lat: lat, p_lng: lng, p_radius_m: radius, p_category: category })
        .then(({ data, error }) => { if (error) throw error; return ((data || []) as Near[]).filter(p => p.id !== place.id) })
      const [shul, food, mikvah] = await Promise.all([rpc(3500, 'shul'), rpc(3500, 'food'), rpc(15000, 'mikvah')])
      return { shul, food, mikvah }
    },
  })
  if (!data) return null

  // nearest with one of my hechsherim if I set any, else the nearest kosher food
  const food = (mine.length && data.food.find(p => (p.hechsher_ids || []).some(id => mine.includes(id)))) || data.food[0]
  const rows = [
    { key: 'shul', p: data.shul[0] },
    { key: 'food', p: food },
    { key: 'mikvah', p: data.mikvah[0] },
  ].filter(r => r.p) as { key: string; p: Near }[]

  const name = (p: Near) => (he && p.name_he) || p.name_en || p.name_he
  const away = (p: Near) => {
    const min = walkMinutes(p.distance_m)
    return min <= WALKABLE_MIN ? t('shabbat.walk', { min }) : t('places.nearby.km', { km: (p.distance_m / 1000).toFixed(1) })
  }

  return (
    <div className="rounded-lg border p-3 text-sm space-y-1.5">
      <p className="font-medium flex items-center gap-1.5"><Footprints className="h-4 w-4 text-primary" /> {t('places.nearby.title')}</p>
      {rows.length === 0 ? (
        <p className="text-muted-foreground">{t('places.nearby.none')}</p>
      ) : (
        <ul className="space-y-1">
          {rows.map(({ key, p }) => (
            <li key={key} className="flex items-baseline justify-between gap-2">
              <span className="min-w-0 truncate">
                <span className="text-muted-foreground">{t(`places.nearby.${key}`)}:</span>{' '}
                <span dir="auto">{name(p)}</span>
              </span>
              <span className="shrink-0 text-xs text-muted-foreground">{away(p)}</span>
            </li>
          ))}
        </ul>
      )}
      <Link href={`/shabbat?lat=${lat.toFixed(5)}&lng=${lng.toFixed(5)}&z=15`} className="inline-flex items-center gap-1 text-primary text-sm pt-0.5">
        <Flame className="h-3.5 w-3.5 text-amber-600" /> {t('places.nearby.shabbat')}
      </Link>
      <HotelsHere lat={lat} lng={lng} />
    </div>
  )
}

/** "Hotels nearby": asked only when opened (each ask is a billed map request). A hotel opens Shabbat from there. */
function HotelsHere({ lat, lng }: { lat: number; lng: number }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const { data: hotels, isLoading, isError } = useHotelsNear(lat, lng, open)

  if (!open) return (
    <button type="button" onClick={() => setOpen(true)} className="flex items-center gap-1 text-primary text-sm">
      <BedDouble className="h-3.5 w-3.5" /> {t('hotels.nearby')}
    </button>
  )
  return (
    <div className="border-t pt-2 mt-1 space-y-1">
      <p className="font-medium flex items-center gap-1.5"><BedDouble className="h-4 w-4 text-primary" /> {t('hotels.nearby')}</p>
      {isLoading ? <Loader2 className="h-4 w-4 animate-spin text-muted-foreground" />
        : isError ? <p className="text-muted-foreground">{t('hotels.error')}</p>
        : !hotels?.length ? <p className="text-muted-foreground">{t('hotels.none')}</p> : (
          <>
            <ul className="space-y-1">
              {hotels.slice(0, 6).map(h => (
                <li key={h.id}>
                  <Link href={shabbatFromHotel(h)} className="flex w-full items-baseline justify-between gap-2 hover:underline">
                    <span dir="auto" className="min-w-0 truncate">{h.name}</span>
                    <span className="shrink-0 text-xs text-muted-foreground">{t('shabbat.walk', { min: walkMinutes(h.distance_m) })}</span>
                  </Link>
                </li>
              ))}
            </ul>
            <p className="text-xs text-muted-foreground">{t('hotels.tapHint')}</p>
          </>
        )}
    </div>
  )
}
