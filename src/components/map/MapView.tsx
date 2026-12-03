'use client'

import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import Map, { NavigationControl, GeolocateControl } from 'react-map-gl'
import type { MapRef } from 'react-map-gl'
import { type GeocodingResult } from '@/lib/geocoding'
import { MikvahListView } from './MikvahListView'
import { MikvahDetailsModal } from './MikvahDetailsModal'
import { MapControls } from './MapControls'
import { MapMarkers } from './MapMarkers'
import { FilterPanel, MEAT_DAIRY_FILTERS, type FilterOptions, type MeatDairyFilter } from './FilterPanel'
import { useMapClustering } from '@/lib/hooks/useMapClustering'
import { useMapFiltering } from '@/lib/hooks/useMapFiltering'
import { useHechshers } from '@/lib/hooks/useHechshers'
import { CATEGORY_LABEL_KEY, kindColor, kindLabelKey, kindsFor, placeKind } from '@/lib/place-categories'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import type { Mikvah } from '@/lib/types'
import type { PlaceCategory } from '@/lib/supabase/database.types'

const LIST_MAX = 100

interface MapViewProps {
  mikvahs: Mikvah[] // places of the active tab
  category?: PlaceCategory
  onCategoryChange?: (c: PlaceCategory) => void
  searchPlaces?: Mikvah[] // every loaded place (all tabs), for the search box
  onMikvahClick?: (mikvah: Mikvah) => void
  onMapClick?: (lng: number, lat: number) => void
  selectedLocation?: { lng: number; lat: number }
  showSearch?: boolean
  /** small map inside a scrolling page: one finger scrolls the page, two fingers move the map */
  embedded?: boolean
  onLocationSelect?: (result: GeocodingResult) => void
  isLoading?: boolean
}

const emptyFilters: FilterOptions = { types: [], searchQuery: '', sortBy: 'nearest', hechsherId: null, meatDairy: null }

export function MapView({
  mikvahs,
  category = 'mikvah',
  onCategoryChange,
  searchPlaces,
  onMikvahClick,
  onMapClick,
  selectedLocation,
  showSearch = false,
  onLocationSelect,
  isLoading = false,
  embedded = false,
}: MapViewProps) {
  const { t } = useTranslation()
  const mapRef = useRef<MapRef>(null)
  // Start over Europe / Middle East (most listings); jump to the user if location is already allowed.
  const [viewState, setViewState] = useState({
    longitude: 15,
    latitude: 38,
    zoom: typeof window !== 'undefined' && window.innerWidth >= 768 ? 2.1 : 1.4,
  })

  useEffect(() => {
    if (typeof navigator === 'undefined' || !navigator.permissions || !navigator.geolocation) return
    navigator.permissions.query({ name: 'geolocation' as PermissionName }).then(status => {
      if (status.state !== 'granted') return
      navigator.geolocation.getCurrentPosition(pos => {
        setViewState({ longitude: pos.coords.longitude, latitude: pos.coords.latitude, zoom: 10 })
      })
    }).catch(() => {})
  }, [])
  const [selectedMikvah, setSelectedMikvah] = useState<Mikvah | null>(null)
  const [searchQuery, setSearchQuery] = useState('')
  const [showDetailsModal, setShowDetailsModal] = useState(false)
  const [viewMode, setViewMode] = useState<'map' | 'list'>('map')
  const [hoveredMarkerId, setHoveredMarkerId] = useState<string | null>(null)
  const [filters, setFilters] = useState<FilterOptions>(emptyFilters)

  // each tab has its own kinds: start clean when the tab changes
  useEffect(() => { setFilters(emptyFilters) }, [category])

  const { data: hechshers = [] } = useHechshers()
  const mapboxToken = process.env.NEXT_PUBLIC_MAPBOX_TOKEN || ''

  const { filteredMikvahs } = useMapFiltering({ mikvahs, filters })
  const { clusters, handleClusterClick, refreshClusters } = useMapClustering({
    mikvahs: filteredMikvahs,
    viewState,
    mapRef,
  })

  // List view: the places in the area on screen, nearest to its center first
  const { listPlaces, listTotal } = useMemo(() => {
    if (viewMode !== 'list') return { listPlaces: [] as Mikvah[], listTotal: 0 }
    const b = viewState.zoom >= 4 ? mapRef.current?.getMap().getBounds() : null
    const inArea = b
      ? filteredMikvahs.filter(p => b.contains([Number(p.longitude), Number(p.latitude)]))
      : filteredMikvahs
    const { longitude: cx, latitude: cy } = viewState
    const d = (p: Mikvah) => (p.longitude - cx) ** 2 + (p.latitude - cy) ** 2
    return { listPlaces: [...inArea].sort((a, z) => d(a) - d(z)).slice(0, LIST_MAX), listTotal: inArea.length }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [viewMode, filteredMikvahs, Math.round(viewState.longitude * 100), Math.round(viewState.latitude * 100), Math.round(viewState.zoom)])

  // Our own places in the search box (all tabs): name, Hebrew name, address
  const localSearch = (query: string): GeocodingResult[] => {
    const q = query.trim().toLowerCase()
    if (q.length < 2) return []
    const hit = (v?: string | null) => !!v && v.toLowerCase().includes(q)
    return (searchPlaces || mikvahs)
      .filter(m => hit(m.name_en) || hit(m.name_he) || hit(m.address))
      .map(m => ({
        id: `place:${m.id}`,
        place_name: m.name_en || m.name_he || 'Place',
        center: [m.longitude, m.latitude] as [number, number],
        context: [{ id: 'address', text: m.address }],
        // 'name' = its name matched; 'address' = only its address did (e.g. a city name)
        properties: {
          mikvahId: m.id,
          category: m.category,
          accuracy: hit(m.name_en) || hit(m.name_he) ? 'name' : 'address',
        },
      }))
      .sort((a, b) => (a.properties.accuracy === 'name' ? 0 : 1) - (b.properties.accuracy === 'name' ? 0 : 1))
  }

  const handleLocationSelect = (result: GeocodingResult) => {
    const [lng, lat] = result.center

    if (result.properties?.mikvahId) {
      const m = (searchPlaces || mikvahs).find(x => x.id === result.properties?.mikvahId)
      if (m) {
        if (m.category && m.category !== category) onCategoryChange?.(m.category)
        setViewState({ longitude: lng, latitude: lat, zoom: 15 })
        setViewMode('map')
        handleMikvahClick(m)
        return
      }
    }

    setViewMode('map') // a pick from list view should show the map, not move it behind the list

    // Cities, states, countries: fit the whole area on screen
    if (result.bbox && mapRef.current) {
      const [w, s, e, n] = result.bbox
      const pt = result.place_type || []
      const maxZoom = pt.includes('country') ? 5 : pt.includes('region') ? 7 : 12
      mapRef.current.fitBounds([[w, s], [e, n]], { padding: 40, maxZoom, duration: 900 })
      if (onLocationSelect) onLocationSelect(result)
      return
    }

    const pt = result.place_type || []
    const zoomLevel = pt.some(x => ['place', 'locality', 'region', 'district', 'country'].includes(x)) ? 11
      : pt.some(x => ['neighborhood', 'postcode'].includes(x)) ? 13 : 16
    setViewState({ longitude: lng, latitude: lat, zoom: zoomLevel })
    if (onLocationSelect) onLocationSelect(result)
  }

  const handleMikvahClick = (mikvah: Mikvah) => {
    setSelectedMikvah(mikvah)
    setShowDetailsModal(true)
    if (onMikvahClick) {
      onMikvahClick(mikvah)
    }
  }

  const handleMikvahSelect = (mikvah: Mikvah) => {
    setSelectedMikvah(mikvah)
    setViewState({
      longitude: mikvah.longitude,
      latitude: mikvah.latitude,
      zoom: 15,
    })
    setViewMode('map')
  }

  const handleNavigate = (mikvah: Mikvah) => {
    const url = `https://www.google.com/maps/dir/?api=1&destination=${mikvah.latitude},${mikvah.longitude}`
    window.open(url, '_blank')
  }

  const toggleType = (kind: string) => {
    setFilters(prev => ({
      ...prev,
      types: prev.types.includes(kind) ? prev.types.filter(x => x !== kind) : [...prev.types, kind],
    }))
  }
  const kindCounts = useMemo(() => {
    const c: Record<string, number> = {}
    for (const m of mikvahs) {
      const k = placeKind(m)
      c[k] = (c[k] || 0) + 1
    }
    return c
  }, [mikvahs])
  // hechshers that at least one place in this tab has
  const hechsherOptions = useMemo(() => {
    if (category !== 'food') return []
    const used = new Set(mikvahs.flatMap(m => m.hechsher_ids || []))
    return hechshers.filter(h => used.has(h.id))
  }, [category, mikvahs, hechshers])

  // meat / dairy choices that at least one place in this tab has
  const meatDairyOptions = useMemo(() => {
    if (category !== 'food') return []
    const used = new Set(mikvahs.map(m => m.meat_dairy).filter(Boolean))
    return MEAT_DAIRY_FILTERS.filter(md => used.has(md) || (used.has('mixed') && (md === 'meat' || md === 'dairy')))
  }, [category, mikvahs])

  const handleClusterClickWithViewState = (clusterId: number, longitude: number, latitude: number) => {
    const newViewState = handleClusterClick(clusterId, longitude, latitude)
    setViewState(prev => ({ ...prev, ...newViewState }))
  }

  return (
    <div className="relative w-full h-full">
      {/* Map Controls */}
      <MapControls
        viewMode={viewMode}
        onViewModeChange={setViewMode}
        category={onCategoryChange ? category : undefined}
        onCategoryChange={onCategoryChange}
        searchQuery={searchQuery}
        onSearchChange={setSearchQuery}
        onLocationSelect={handleLocationSelect}
        showSearch={showSearch}
        proximity={[viewState.longitude, viewState.latitude]}
        localSearch={localSearch}
      />

      {/* List View */}
      {viewMode === 'list' && (
        <div className="absolute top-[132px] left-2 right-2 bottom-2 sm:top-[84px] sm:left-4 sm:right-4 sm:bottom-4 bg-background rounded-lg shadow-lg border z-20 md:right-auto md:w-96 animate-slide-up">
          <div className="h-full flex flex-col">
            <div className="p-3 sm:p-4 border-b">
              <h2 className="text-lg sm:text-xl font-semibold">{t(`places.count.${category}`, { count: listTotal })}</h2>
              {listTotal > LIST_MAX && (
                <p className="text-xs text-muted-foreground mt-0.5">{t('places.showingNearest', { count: LIST_MAX })}</p>
              )}
            </div>
            {category === 'mikvah' && (
              <div className="p-3 sm:p-4 border-b">
                <FilterPanel filters={filters} onFiltersChange={setFilters} />
              </div>
            )}
            <div className="flex-1 overflow-hidden px-3 sm:px-4">
              <MikvahListView
                mikvahs={listPlaces}
                onMikvahSelect={handleMikvahSelect}
                selectedMikvahId={selectedMikvah?.id}
                isLoading={isLoading}
              />
            </div>
          </div>
        </div>
      )}

      {/* Kind legend / quick filter (map mode) */}
      {viewMode === 'map' && (
        <div className="absolute bottom-8 left-2 right-2 sm:left-4 sm:right-auto z-10 flex gap-1.5 overflow-x-auto pb-1" aria-label={t('map.legend')}>
          {hechsherOptions.length > 0 && (
            <Select
              value={filters.hechsherId || 'any'}
              onValueChange={v => setFilters(prev => ({ ...prev, hechsherId: v === 'any' ? null : v }))}
            >
              <SelectTrigger
                aria-label={t('places.hechsher')}
                className={`shrink-0 h-auto w-auto gap-1.5 rounded-full border bg-card/95 backdrop-blur px-3 py-1.5 text-xs font-medium shadow-sm ${filters.hechsherId ? 'ring-2 ring-primary' : ''}`}
              >
                <SelectValue placeholder={t('places.anyHechsher')} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="any">{t('places.anyHechsher')}</SelectItem>
                {hechsherOptions.map(h => (
                  <SelectItem key={h.id} value={h.id}>{h.short_name || h.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
          {meatDairyOptions.length > 0 && (
            <Select
              value={filters.meatDairy || 'any'}
              onValueChange={v => setFilters(prev => ({ ...prev, meatDairy: v === 'any' ? null : v as MeatDairyFilter }))}
            >
              <SelectTrigger
                aria-label={t('places.meatDairyLabel')}
                className={`shrink-0 h-auto w-auto gap-1.5 rounded-full border bg-card/95 backdrop-blur px-3 py-1.5 text-xs font-medium shadow-sm ${filters.meatDairy ? 'ring-2 ring-primary' : ''}`}
              >
                <SelectValue placeholder={t('places.anyMeatDairy')} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="any">{t('places.anyMeatDairy')}</SelectItem>
                {meatDairyOptions.map(md => (
                  <SelectItem key={md} value={md}>{t(`places.meatDairy.${md}`)}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
          {kindsFor(category).filter(kind => kindCounts[kind] > 0).map(kind => {
            const active = filters.types.length === 0 || filters.types.includes(kind)
            return (
              <button
                key={kind}
                onClick={() => toggleType(kind)}
                aria-pressed={filters.types.includes(kind)}
                className={`shrink-0 flex items-center gap-1.5 rounded-full border bg-card/95 backdrop-blur px-3 py-1.5 text-xs font-medium shadow-sm transition ${active ? '' : 'opacity-50'}`}
              >
                <span className="h-2.5 w-2.5 rounded-full" style={{ background: kindColor(category, kind)[1] }} />
                {t(kindLabelKey(category, kind))}
                <span className="text-muted-foreground">{kindCounts[kind]}</span>
              </button>
            )
          })}
        </div>
      )}

      {/* Map (always rendered; the list overlays it) */}
      <div className="relative w-full h-full">
        <Map
          ref={mapRef}
          {...viewState}
          onMove={(evt) => setViewState(evt.viewState)}
          onLoad={refreshClusters}
          cooperativeGestures={embedded}
          locale={embedded ? {
            'TouchPanBlocker.Message': t('map.twoFingers'),
            'ScrollZoomBlocker.CtrlMessage': t('map.ctrlZoom'),
            'ScrollZoomBlocker.CmdMessage': t('map.cmdZoom'),
          } : undefined}
          onClick={(e) => {
            if (onMapClick) {
              onMapClick(e.lngLat.lng, e.lngLat.lat)
            }
          }}
          mapStyle="mapbox://styles/mapbox/streets-v12"
          mapboxAccessToken={mapboxToken}
          style={{ width: '100%', height: '100%' }}
        >
          <NavigationControl position="top-right" />
          <GeolocateControl position="top-right" />

          <MapMarkers
            category={category}
            clusters={clusters}
            filteredMikvahs={filteredMikvahs}
            selectedMikvah={selectedMikvah}
            hoveredMarkerId={hoveredMarkerId}
            selectedLocation={selectedLocation}
            onClusterClick={handleClusterClickWithViewState}
            onMarkerClick={handleMikvahClick}
            onMarkerHover={setHoveredMarkerId}
            onPopupClose={() => setSelectedMikvah(null)}
          />
        </Map>

        {/* Loading Overlay */}
        {isLoading && (
          <div className="absolute inset-0 bg-background/60 backdrop-blur-sm flex items-center justify-center z-10 pointer-events-none">
            <div className="text-center animate-fade-in">
              <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary mx-auto mb-2"></div>
              <p className="text-sm text-muted-foreground">
                {t('common.loading')} {t(CATEGORY_LABEL_KEY[category])}...
              </p>
            </div>
          </div>
        )}
      </div>

      {/* Details Modal */}
      <MikvahDetailsModal
        mikvah={selectedMikvah}
        isOpen={showDetailsModal}
        onClose={() => {
          setShowDetailsModal(false)
          setSelectedMikvah(null)
        }}
        onNavigate={handleNavigate}
      />
    </div>
  )
}
