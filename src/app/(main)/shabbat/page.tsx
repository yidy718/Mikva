'use client'

import { useEffect, useMemo, useState } from 'react'
import Link from 'next/link'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { ArrowLeft, Flame, Moon, ShoppingBasket, UtensilsCrossed, Droplets, BadgeCheck, Phone } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { geocodingService } from '@/lib/geocoding'
import { placeTimeZone } from '@/lib/zmanim'
import { formatMinyanTime } from '@/lib/minyanim'
import { fetchShabbatTimes, fridayHours, walkMinutes, WALKABLE_MIN } from '@/lib/shabbat'
import { useMyHechshers } from '@/lib/hooks/useMyHechshers'
import { CATEGORY_ICON, isCategory, kindLabelKey } from '@/lib/place-categories'
import { Card, CardContent } from '@/components/ui/card'
import { LoadingScreen } from '@/components/ui/spinner'
import { LinkifiedText } from '@/components/ui/linkified-text'
import { CommunityLinks } from '@/components/places/CommunityLinks'
import { WalkFromPicker } from '@/components/shabbat/WalkFromPicker'
import type { Database, Minyan } from '@/lib/supabase/database.types'

type Near = Database['public']['Functions']['nearby_places']['Returns'][number]

const SHOP_KINDS = ['bakery', 'grocery', 'butcher', 'deli', 'takeout', 'caterer']
const FRIDAY_NIGHT = ['mincha', 'mincha_maariv', 'kabbalas_shabbos', 'maariv']
const SHABBAT_MORNING = ['vasikin', 'shacharis']
const isChabad = (p: Near) => p.nusach === 'chabad' || /chabad|lubavitch|חב"ד|חבד/i.test(`${p.name_en} ${p.name_he || ''}`)

/** Shabbat around a point (/shabbat?lat=..&lng=..): times, shuls, meals, Friday shopping, mikvahs. */
export default function ShabbatPage() {
  const { t, i18n } = useTranslation()
  const he = i18n.language === 'he'
  const locale = he ? 'he-IL' : 'en-US'
  const [pt, setPt] = useState<{ lat: number; lng: number; z: number } | null | undefined>(undefined)
  useEffect(() => {
    const q = new URLSearchParams(window.location.search)
    const lat = parseFloat(q.get('lat') || ''), lng = parseFloat(q.get('lng') || '')
    const z = parseFloat(q.get('z') || '') || 14
    setPt(Number.isFinite(lat) && Number.isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180 ? { lat, lng, z } : null)
    setAtName(q.get('at')?.slice(0, 120) || null)
  }, [])
  const [atName, setAtName] = useState<string | null>(null) // the hotel picked as the walk-from point
  // walking times are measured from this point: move it and the page follows (and the link keeps it)
  const movePoint = (p: { lat: number; lng: number }, name?: string) => {
    setPt(cur => ({ lat: p.lat, lng: p.lng, z: Math.max(cur?.z || 15, 15) }))
    setAtName(name || null)
    setAllShops(false)
    const at = name ? `&at=${encodeURIComponent(name)}` : ''
    window.history.replaceState(null, '', `/shabbat?lat=${p.lat}&lng=${p.lng}&z=${Math.max(pt?.z || 15, 15)}${at}`)
  }
  const tz = pt ? placeTimeZone(pt.lat, pt.lng) : null
  const viewerTz = typeof Intl !== 'undefined' ? Intl.DateTimeFormat().resolvedOptions().timeZone : tz
  const { ids: myHechshers } = useMyHechshers()
  const [allShops, setAllShops] = useState(false) // see shops outside my hechsherim too

  const { data: area } = useQuery({
    queryKey: ['area-name', pt?.lat, pt?.lng],
    enabled: !!pt,
    staleTime: Infinity,
    queryFn: async () => {
      const r = await geocodingService.reverseGeocode(pt!.lng, pt!.lat)
      const place = r?.context?.find(c => c.id.startsWith('place.'))
      return place?.text || (r?.place_type?.includes('place') ? r.place_name.split(',')[0] : null)
    },
  })
  const times = useQuery({
    queryKey: ['shabbat-times', pt?.lat.toFixed(3), pt?.lng.toFixed(3)],
    enabled: !!pt && !!tz,
    staleTime: 60 * 60 * 1000,
    retry: 1,
    queryFn: () => fetchShabbatTimes(pt!.lat, pt!.lng, tz!),
  })
  const { data: near = [], isLoading: nearLoading } = useQuery({
    queryKey: ['nearby', pt?.lat, pt?.lng],
    enabled: !!pt,
    staleTime: 5 * 60 * 1000,
    queryFn: async (): Promise<Near[]> => {
      const { data, error } = await createClient().rpc('nearby_places', { p_lat: pt!.lat, p_lng: pt!.lng, p_radius_m: 5000 })
      if (error) throw error
      return (data || []) as Near[]
    },
  })
  const { data: mikvahs = [] } = useQuery({
    queryKey: ['nearby-mikvahs', pt?.lat, pt?.lng],
    enabled: !!pt,
    staleTime: 5 * 60 * 1000,
    queryFn: async (): Promise<Near[]> => {
      const { data, error } = await createClient().rpc('nearby_places', { p_lat: pt!.lat, p_lng: pt!.lng, p_radius_m: 15000, p_category: 'mikvah' })
      if (error) throw error
      return ((data || []) as Near[]).slice(0, 3)
    },
  })

  const lists = useMemo(() => {
    const walkable = (p: Near) => walkMinutes(p.distance_m) <= WALKABLE_MIN
    const shulsAll = near.filter(p => p.category === 'shul')
    const shulsWalk = shulsAll.filter(walkable).slice(0, 8)
    const shuls = shulsWalk.length ? shulsWalk : shulsAll.slice(0, 3)
    const withMeals = near.filter(p => p.shabbat_meals?.trim())
    const chabad = shulsAll.filter(p => isChabad(p) && !p.shabbat_meals).slice(0, 3)
    const shops = near.filter(p => p.category === 'food' && p.distance_m <= 3000
      && (p.food_types || []).some(k => SHOP_KINDS.includes(k)))
    const mine = (p: Near) => (p.hechsher_ids || []).some(id => myHechshers.includes(id))
    const filtering = myHechshers.length > 0 && !allShops
    const shopping = (filtering ? shops.filter(mine) : shops).slice(0, 8)
    return { shuls, withMeals, chabad, shopping, filtering, hiddenShops: filtering ? shops.filter(p => !mine(p)).length : 0 }
  }, [near, myHechshers, allShops])

  const shulIds = lists.shuls.map(s => s.id)
  const { data: minyanim = [] } = useQuery({
    queryKey: ['minyanim-for', shulIds.join(',')],
    enabled: shulIds.length > 0,
    queryFn: async (): Promise<Minyan[]> => {
      const { data, error } = await createClient().from('minyanim').select('*').in('place_id', shulIds)
      if (error) throw error
      return (data || []) as Minyan[]
    },
  })

  if (pt === undefined) return <LoadingScreen message={t('common.loading')} />
  if (pt === null) {
    return (
      <div className="container max-w-2xl py-10 text-center space-y-4">
        <p className="text-muted-foreground">{t('shabbat.noPlace')}</p>
        <Link href="/map" className="text-primary underline">{t('shabbat.showMap')}</Link>
      </div>
    )
  }

  const fmtTime = (iso: string) => new Date(iso).toLocaleTimeString(locale, { hour: 'numeric', minute: '2-digit', timeZone: tz! })
  const fmtDay = (iso: string) => new Date(iso).toLocaleDateString(locale, { weekday: 'long', month: 'short', day: 'numeric', timeZone: tz! })
  const away = (p: Near) => {
    const min = walkMinutes(p.distance_m)
    return min <= WALKABLE_MIN ? t('shabbat.walk', { min }) : t('shabbat.far', { km: (p.distance_m / 1000).toFixed(1) })
  }
  const placeLink = (p: Near) => `/map?tab=${p.category}&place=${p.id}`
  const Row = ({ p, children }: { p: Near; children?: React.ReactNode }) => {
    const Icon = CATEGORY_ICON[isCategory(p.category) ? p.category : 'mikvah']
    return (
      <li className="py-2.5 border-b last:border-b-0">
        <Link href={placeLink(p)} className="flex w-full items-start gap-2.5 hover:opacity-80">
          <Icon className="h-4 w-4 mt-1 text-muted-foreground shrink-0" />
          <span className="min-w-0 flex-1">
            <span className="flex items-baseline justify-between gap-2">
              <span dir="auto" className="font-medium truncate min-w-0">{(he && p.name_he) || p.name_en || p.name_he}</span>
              <span className="text-xs text-muted-foreground shrink-0">{away(p)}</span>
            </span>
            <span dir="auto" className="text-xs text-muted-foreground block truncate">{p.address}</span>
          </span>
        </Link>
        {children && <div className="ps-6 mt-1 text-sm">{children}</div>}
      </li>
    )
  }
  const Section = ({ icon: Icon, title, children }: { icon: typeof Flame; title: string; children: React.ReactNode }) => (
    <Card>
      <CardContent className="py-4 px-4">
        <h2 className="font-semibold flex items-center gap-2 mb-1"><Icon className="h-5 w-5 text-primary" /> {title}</h2>
        {children}
      </CardContent>
    </Card>
  )

  const tm = times.data
  return (
    <div className="container max-w-2xl py-5 sm:py-8 space-y-4">
      <Link href={`/map?tab=shul&lat=${pt.lat}&lng=${pt.lng}&z=${pt.z}`} className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ArrowLeft className="h-4 w-4 rtl:rotate-180" /> {t('shabbat.showMap')}
      </Link>
      <div>
        <h1 className="text-2xl sm:text-3xl font-bold">{area ? t('shabbat.title', { place: area }) : t('shabbat.titleHere')}</h1>
        {tm?.parsha && <p className="text-muted-foreground mt-1">{he ? tm.parsha.he : tm.parsha.en}</p>}
      </div>

      {/* Times */}
      <Card className="border-primary/30 bg-primary/5">
        <CardContent className="py-4 px-4">
          {times.isLoading ? (
            <div className="h-16 rounded-md bg-muted animate-pulse" />
          ) : !tm || times.isError || !tm.candles ? (
            <p className="text-sm text-muted-foreground">{t('shabbat.timesFailed')}</p>
          ) : (
            <>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <p className="text-xs text-muted-foreground flex items-center gap-1"><Flame className="h-3.5 w-3.5" /> {t('shabbat.candles')}</p>
                  <p className="text-2xl font-bold">{fmtTime(tm.candles)}</p>
                  <p className="text-xs text-muted-foreground">{fmtDay(tm.candles)}</p>
                </div>
                {tm.havdalah && (
                  <div>
                    <p className="text-xs text-muted-foreground flex items-center gap-1"><Moon className="h-3.5 w-3.5" /> {t('shabbat.havdalah')}</p>
                    <p className="text-2xl font-bold">{fmtTime(tm.havdalah)}</p>
                    <p className="text-xs text-muted-foreground">{fmtDay(tm.havdalah)}</p>
                  </div>
                )}
              </div>
              {tz !== viewerTz && <p className="text-xs text-muted-foreground mt-2">{t('shabbat.localTime')} ({tz})</p>}
              {tm.holidays.length > 0 && (
                <ul className="mt-3 text-sm space-y-0.5">
                  {tm.holidays.map(h => (
                    <li key={h.date + h.en} dir="auto">
                      <b>{he ? h.he : h.en}</b>
                      <span className="text-muted-foreground"> · {fmtDay(h.date)}{h.date.length > 10 ? `, ${fmtTime(h.date)}` : ''}</span>
                    </li>
                  ))}
                </ul>
              )}
              <p className="text-xs text-muted-foreground mt-3">{t('shabbat.timesNote')}</p>
              <p className="text-xs text-muted-foreground mt-1">
                <a href="https://www.hebcal.com/" target="_blank" rel="noopener noreferrer" className="underline">{t('shabbat.credit')}</a>
              </p>
            </>
          )}
        </CardContent>
      </Card>

      <WalkFromPicker
        pt={pt}
        placeName={atName}
        onChange={movePoint}
        shuls={lists.shuls.map(s => ({ id: s.id, lat: Number(s.latitude), lng: Number(s.longitude) }))}
        allShuls={near.filter(p => p.category === 'shul').map(s => ({ id: s.id, lat: Number(s.latitude), lng: Number(s.longitude) }))}
      />

      <CommunityLinks lat={pt.lat} lng={pt.lng} />

      {nearLoading ? <div className="h-40 rounded-xl bg-muted animate-pulse" /> : (
        <>
          {/* Shuls */}
          <Section icon={CATEGORY_ICON.shul} title={t('shabbat.shuls')}>
            {lists.shuls.length === 0 ? <p className="text-sm text-muted-foreground">{t('shabbat.noShuls')}</p> : (
              <ul>
                {lists.shuls.map(s => {
                  const rows = minyanim.filter(m => m.place_id === s.id)
                  const fri = rows.filter(m => m.days.includes(5) && FRIDAY_NIGHT.includes(m.prayer))
                  const sat = rows.filter(m => m.days.includes(6) && SHABBAT_MORNING.includes(m.prayer))
                  const line = (label: string, list: Minyan[]) => list.length > 0 && (
                    <p><span className="font-medium">{label}:</span>{' '}
                      <span className="text-muted-foreground">{list.map(m => `${t(`places.prayer.${m.prayer}`)} ${formatMinyanTime(m, t, locale)}`).join(' · ')}</span>
                    </p>
                  )
                  return (
                    <Row key={s.id} p={s}>
                      {s.nusach && <p className="text-xs text-muted-foreground">{t(kindLabelKey('shul', s.nusach))}</p>}
                      {fri.length || sat.length ? <>{line(t('shabbat.fridayNight'), fri)}{line(t('shabbat.shabbatMorning'), sat)}</>
                        : <p className="text-xs text-muted-foreground">{t('shabbat.noTimes')}</p>}
                    </Row>
                  )
                })}
              </ul>
            )}
          </Section>

          {/* Meals */}
          <Section icon={UtensilsCrossed} title={t('shabbat.meals')}>
            {lists.withMeals.length + lists.chabad.length === 0 ? <p className="text-sm text-muted-foreground">{t('shabbat.noMeals')}</p> : (
              <>
                <p className="text-xs text-muted-foreground mb-1">{t('shabbat.mealsIntro')}</p>
                <ul>
                  {lists.withMeals.map(p => (
                    <Row key={p.id} p={p}><LinkifiedText text={p.shabbat_meals!} /></Row>
                  ))}
                  {lists.chabad.map(p => (
                    <Row key={p.id} p={p}>
                      <p className="text-muted-foreground">{t('shabbat.chabad')}</p>
                      {p.phone && (
                        <a href={`tel:${p.phone.replace(/[^\d+]/g, '')}`} className="inline-flex items-center gap-1 text-primary mt-0.5">
                          <Phone className="h-3.5 w-3.5" /> <span dir="ltr">{p.phone}</span>
                        </a>
                      )}
                    </Row>
                  ))}
                </ul>
              </>
            )}
          </Section>

          {/* Friday shopping */}
          <Section icon={ShoppingBasket} title={t('shabbat.shopping')}>
            {lists.filtering && (
              <p className="text-xs text-muted-foreground mb-1 flex flex-wrap items-center gap-x-1">
                <BadgeCheck className="h-3.5 w-3.5" /> {t('shabbat.yoursOnly')}
                {lists.hiddenShops > 0 && (
                  <button type="button" className="text-primary underline" onClick={() => setAllShops(true)}>
                    {t('shabbat.showOthers', { count: lists.hiddenShops })}
                  </button>
                )}
              </p>
            )}
            {lists.shopping.length === 0 ? (lists.hiddenShops === 0 && <p className="text-sm text-muted-foreground">{t('shabbat.noShopping')}</p>) : (
              <ul>
                {lists.shopping.map(p => {
                  const fh = fridayHours(p.hours_of_operation)
                  return (
                    <Row key={p.id} p={p}>
                      <p className="text-xs">
                        <span className="text-muted-foreground">{(p.food_types || []).filter(k => SHOP_KINDS.includes(k)).map(k => t(kindLabelKey('food', k))).join(', ')} · </span>
                        {fh === 'closed' ? <span className="text-amber-700 dark:text-amber-400">{t('shabbat.closedFriday')}</span>
                          : fh ? <span className="font-medium" dir="ltr">{t('shabbat.friday', { hours: fh })}</span>
                          : <span className="text-muted-foreground">{t('shabbat.hoursUnknown')}</span>}
                      </p>
                    </Row>
                  )
                })}
              </ul>
            )}
          </Section>

          {/* Mikvahs */}
          <Section icon={Droplets} title={t('shabbat.mikvahs')}>
            {mikvahs.length === 0 ? <p className="text-sm text-muted-foreground">{t('shabbat.noMikvahs')}</p> : (
              <ul>{mikvahs.map(p => <Row key={p.id} p={p} />)}</ul>
            )}
          </Section>

          <p className="text-xs text-muted-foreground text-center">{t('shabbat.missing')}</p>
        </>
      )}
    </div>
  )
}
