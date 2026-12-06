'use client'

import { createClient } from '@/lib/supabase/client'
import { useEffect, useMemo, useState } from 'react'
import dynamic from 'next/dynamic'
import { useTranslation } from 'react-i18next'
import { usePlaces } from '@/lib/hooks/useMikvahs'
import { isCategory } from '@/lib/place-categories'
import type { PlaceCategory } from '@/lib/supabase/database.types'

// Dynamic import to avoid SSR issues with Mapbox
const MapView = dynamic(
  () => import('@/components/map/MapView').then((mod) => mod.MapView),
  { ssr: false }
)

export default function MapPage() {
  const { t } = useTranslation()
  // the tab lives in the link (/map?tab=food) so it can be shared and survives a reload
  const [category, setCategory] = useState<PlaceCategory>('mikvah')
  // the map fills the screen: the page itself never scrolls (a finger on the map moves the map only)
  useEffect(() => {
    const el = document.documentElement
    const before = [el.style.overflow, el.style.overscrollBehavior]
    el.style.overflow = 'hidden'
    el.style.overscrollBehavior = 'none'
    return () => { [el.style.overflow, el.style.overscrollBehavior] = before }
  }, [])

  // /map?place=<id> opens that place (e.g. from Recently checked)
  const [openPlaceId, setOpenPlaceId] = useState<string | null>(null)
  // /map?lat=..&lng=..&z=.. starts the map there (e.g. back from the Shabbat page)
  const [initialView] = useState(() => {
    if (typeof window === 'undefined') return null
    const q = new URLSearchParams(window.location.search)
    const latitude = parseFloat(q.get('lat') || ''), longitude = parseFloat(q.get('lng') || '')
    const zoom = parseFloat(q.get('z') || '') || 13
    return Number.isFinite(latitude) && Number.isFinite(longitude) ? { latitude, longitude, zoom } : null
  })
  useEffect(() => {
    const q = new URLSearchParams(window.location.search)
    const tab = q.get('tab')
    if (isCategory(tab)) setCategory(tab)
    setOpenPlaceId(q.get('place'))
  }, [])
  // a link inside a place's window ("Inside Fooderie Market"): open that place
  useEffect(() => {
    const on = (e: Event) => {
      const id = (e as CustomEvent<{ id: string }>).detail?.id
      if (!id) return
      setOpenPlaceId(null)
      requestAnimationFrame(() => setOpenPlaceId(id))
    }
    window.addEventListener('mikva:open-place', on)
    return () => window.removeEventListener('mikva:open-place', on)
  }, [])
  const changeCategory = (c: PlaceCategory) => {
    setCategory(c)
    const url = new URL(window.location.href)
    if (c === 'mikvah') url.searchParams.delete('tab')
    else url.searchParams.set('tab', c)
    window.history.replaceState(null, '', url)
  }

  // all tabs load at once (light rows), so search finds any place
  const mikvah = usePlaces('mikvah')
  const food = usePlaces('food')
  const shul = usePlaces('shul')
  const kever = usePlaces('kever')
  const ho = usePlaces('hachnasat_orchim')
  const byTab: Record<PlaceCategory, typeof mikvah> = { mikvah, food, shul, kever, hachnasat_orchim: ho }
  const active = byTab[category]
  // the mikvah tab also shows shuls that have a men's mikvah (it is part of the shul, not its own place)
  const mikvahTab = useMemo(
    () => [
      ...(mikvah.data || []),
      ...(shul.data || []).filter(s => s.mens_mikvah).map(s => ({ ...s, as_mikvah: true })),
    ],
    [mikvah.data, shul.data]
  )
  const all = useMemo(
    () => [...(mikvah.data || []), ...(food.data || []), ...(shul.data || []), ...(kever.data || []), ...(ho.data || [])],
    [mikvah.data, food.data, shul.data, kever.data, ho.data]
  )

  // a link to a place that was merged into another (admin > Duplicates): open the one it became
  const loaded = !!(mikvah.data && food.data && shul.data && kever.data && ho.data)
  useEffect(() => {
    if (!openPlaceId || !loaded || all.some(p => p.id === openPlaceId)) return
    let live = true
    createClient().rpc('place_redirect' as never, { p_id: openPlaceId } as never).then(({ data }) => {
      if (live && typeof data === 'string' && data !== openPlaceId) setOpenPlaceId(data)
    })
    return () => { live = false }
  }, [openPlaceId, loaded, all])

  if (active.error) {
    return (
      <div className="min-h-[400px] flex items-center justify-center">
        <div className="text-center">
          <h2 className="text-xl font-semibold mb-2">{t('places.loadFailed')}</h2>
          <p className="text-muted-foreground">{t('places.tryRefresh')}</p>
        </div>
      </div>
    )
  }

  return (
    <div className="h-[calc(100dvh-4rem-1px)] w-full overflow-hidden">
      <MapView
        mikvahs={category === 'mikvah' ? mikvahTab : active.data || []}
        category={category}
        onCategoryChange={changeCategory}
        searchPlaces={all}
        showSearch={true}
        isLoading={active.isLoading}
        openPlaceId={openPlaceId}
        initialView={initialView}
      />
    </div>
  )
}
