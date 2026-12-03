'use client'

import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import Map, { Marker, NavigationControl } from 'react-map-gl'
import { toast } from 'sonner'
import { Crosshair, MapPin, Search, Loader2 } from 'lucide-react'
import { Card, CardContent } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { geocodingService, type GeocodingResult } from '@/lib/geocoding'

type Pt = { lat: number; lng: number }
type Dot = { id: string; lat: number; lng: number }

/**
 * "Walking times from": the exact point the Shabbat page measures from, as a street address and a pin on a small
 * map. Move it with my location, a typed address (where I'm staying), a tap on the map or by dragging the pin.
 */
export function WalkFromPicker({ pt, onChange, shuls = [] }: { pt: Pt; onChange: (p: Pt) => void; shuls?: Dot[] }) {
  const { t } = useTranslation()
  const [view, setView] = useState({ latitude: pt.lat, longitude: pt.lng, zoom: 14 })
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<GeocodingResult[]>([])
  const [searching, setSearching] = useState(false)
  const [locating, setLocating] = useState(false)

  // keep the pin in view when the point changes from outside the map (my location, a search result)
  useEffect(() => {
    setView(v => ({ ...v, latitude: pt.lat, longitude: pt.lng }))
  }, [pt.lat, pt.lng])

  const { data: address } = useQuery({
    queryKey: ['street-address', pt.lat.toFixed(5), pt.lng.toFixed(5)],
    staleTime: Infinity,
    queryFn: async () => {
      const r = await geocodingService.reverseGeocode(pt.lng, pt.lat)
      return r ? r.place_name.split(',').slice(0, 2).join(',').trim() : null
    },
  })

  const move = (p: Pt) => { setResults([]); onChange({ lat: +p.lat.toFixed(5), lng: +p.lng.toFixed(5) }) }

  const myLocation = () => {
    if (!navigator.geolocation) { toast.error(t('shabbat.from.noLocation')); return }
    setLocating(true)
    navigator.geolocation.getCurrentPosition(
      pos => { setLocating(false); setView(v => ({ ...v, zoom: 15 })); move({ lat: pos.coords.latitude, lng: pos.coords.longitude }) },
      () => { setLocating(false); toast.error(t('shabbat.from.noLocation')) },
      { enableHighAccuracy: true, timeout: 10000 },
    )
  }

  const search = async () => {
    if (query.trim().length < 3) return
    setSearching(true)
    try {
      setResults(await geocodingService.searchAddress(query.trim(), { limit: 5, proximity: [pt.lng, pt.lat] }))
    } finally { setSearching(false) }
  }

  return (
    <Card>
      <CardContent className="py-4 px-4 space-y-3">
        <div>
          <p className="text-xs text-muted-foreground">{t('shabbat.from.label')}</p>
          <p className="font-medium flex items-start gap-1.5" dir="auto">
            <MapPin className="h-4 w-4 mt-0.5 text-red-600 shrink-0" />
            <span className="min-w-0">{address || `${pt.lat.toFixed(4)}, ${pt.lng.toFixed(4)}`}</span>
          </p>
        </div>

        <div className="h-48 rounded-lg overflow-hidden border">
          <Map
            {...view}
            onMove={e => setView(e.viewState)}
            onClick={e => move({ lat: e.lngLat.lat, lng: e.lngLat.lng })}
            mapStyle="mapbox://styles/mapbox/streets-v12"
            mapboxAccessToken={process.env.NEXT_PUBLIC_MAPBOX_TOKEN || ''}
            scrollZoom={false}
            dragRotate={false}
            style={{ width: '100%', height: '100%' }}
          >
            <NavigationControl position="top-right" showCompass={false} />
            {shuls.map(s => (
              <Marker key={s.id} latitude={s.lat} longitude={s.lng}>
                <span className="block h-2.5 w-2.5 rounded-full bg-blue-600 border border-white shadow" />
              </Marker>
            ))}
            <Marker latitude={pt.lat} longitude={pt.lng} anchor="bottom" draggable
              onDragEnd={e => move({ lat: e.lngLat.lat, lng: e.lngLat.lng })}>
              <MapPin className="h-8 w-8 text-red-600 fill-red-200 drop-shadow" />
            </Marker>
          </Map>
        </div>
        <p className="text-xs text-muted-foreground">{t('shabbat.from.mapHint')}</p>

        <div className="flex gap-2">
          <Input
            value={query}
            onChange={e => setQuery(e.target.value)}
            onKeyDown={e => { if (e.key === 'Enter') { e.preventDefault(); search() } }}
            placeholder={t('shabbat.from.searchHint')}
            aria-label={t('shabbat.from.searchHint')}
          />
          <Button type="button" variant="outline" size="icon" onClick={search} aria-label={t('shabbat.from.search')} disabled={searching}>
            {searching ? <Loader2 className="h-4 w-4 animate-spin" /> : <Search className="h-4 w-4" />}
          </Button>
        </div>
        {results.length > 0 && (
          <ul className="rounded-md border divide-y">
            {results.map(r => (
              <li key={r.id}>
                <button type="button" className="w-full text-start px-3 py-2 text-sm hover:bg-muted" dir="auto"
                  onClick={() => { setQuery(''); setView(v => ({ ...v, zoom: 15 })); move({ lat: r.center[1], lng: r.center[0] }) }}>
                  {r.place_name}
                </button>
              </li>
            ))}
          </ul>
        )}
        <Button type="button" variant="outline" className="w-full" onClick={myLocation} disabled={locating}>
          {locating ? <Loader2 className="h-4 w-4 me-2 animate-spin" /> : <Crosshair className="h-4 w-4 me-2" />}
          {t('shabbat.from.myLocation')}
        </Button>
      </CardContent>
    </Card>
  )
}
