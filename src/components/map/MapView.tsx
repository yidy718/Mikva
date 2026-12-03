'use client'

import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MIKVAH_TYPES, MIKVAH_TYPE_COLOR, MIKVAH_TYPE_LABEL_KEY, type MikvahTypeValue } from '@/lib/mikvah-types'
import Map, { NavigationControl, GeolocateControl } from 'react-map-gl'
import type { MapRef } from 'react-map-gl'
import { geocodingService, type GeocodingResult } from '@/lib/geocoding'
import { MikvahListView } from './MikvahListView'
import { MikvahDetailsModal } from './MikvahDetailsModal'
import { MapControls } from './MapControls'
import { MapMarkers } from './MapMarkers'
import { FilterPanel, type FilterOptions } from './FilterPanel'
import { useMapClustering } from '@/lib/hooks/useMapClustering'
import { useMapFiltering } from '@/lib/hooks/useMapFiltering'
import type { Mikvah } from '@/lib/types'

interface MapViewProps {
  mikvahs: Mikvah[]
  onMikvahClick?: (mikvah: Mikvah) => void
  onMapClick?: (lng: number, lat: number) => void
  selectedLocation?: { lng: number; lat: number }
  showSearch?: boolean
  onLocationSelect?: (result: GeocodingResult) => void
  isLoading?: boolean
}

export function MapView({
  mikvahs,
  onMikvahClick,
  onMapClick,
  selectedLocation,
  showSearch = false,
  onLocationSelect,
  isLoading = false,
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
  const [isSearching, setIsSearching] = useState(false)
  const [showDetailsModal, setShowDetailsModal] = useState(false)
  const [viewMode, setViewMode] = useState<'map' | 'list'>('map')
  const [hoveredMarkerId, setHoveredMarkerId] = useState<string | null>(null)
  const [filters, setFilters] = useState<FilterOptions>({
    types: [],
    searchQuery: '',
    sortBy: 'nearest',
  })

  const mapboxToken = process.env.NEXT_PUBLIC_MAPBOX_TOKEN || ''

  // Use custom hooks for filtering and clustering
  const { filteredMikvahs } = useMapFiltering({ mikvahs, filters })
  const { clusters, handleClusterClick, refreshClusters } = useMapClustering({ 
    mikvahs: filteredMikvahs, 
    viewState, 
    mapRef 
  })

  // Our own mikvahs in the search box (name, Hebrew name, address)
  const localSearch = (query: string): GeocodingResult[] => {
    const q = query.trim().toLowerCase()
    if (q.length < 2) return []
    const hit = (v?: string | null) => !!v && v.toLowerCase().includes(q)
    return mikvahs
      .filter(m => hit(m.name_en) || hit(m.name_he) || hit(m.address))
      .map(m => ({
        id: `mikvah:${m.id}`,
        place_name: m.name_en || m.name_he || 'Mikvah',
        center: [m.longitude, m.latitude] as [number, number],
        context: [{ id: 'address', text: m.address }],
        // 'name' = the mikvah's name matched; 'address' = only its address did (e.g. a city name)
        properties: { mikvahId: m.id, accuracy: hit(m.name_en) || hit(m.name_he) ? 'name' : 'address' },
      }))
      .sort((a, b) => (a.properties.accuracy === 'name' ? 0 : 1) - (b.properties.accuracy === 'name' ? 0 : 1))
  }

  const handleLocationSelect = (result: GeocodingResult) => {
    const [lng, lat] = result.center

    if (result.properties?.mikvahId) {
      const m = mikvahs.find(x => x.id === result.properties?.mikvahId)
      if (m) {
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

    // Determine appropriate zoom level based on location type
    let zoomLevel = 15 // Default zoom for specific locations

    // If it's a city/place/regional location, zoom out more to show broader area
    const placeTypes = result.properties?.category?.split(',') || []
    const contextTypes = result.context?.map(ctx => ctx.id) || []

    // Check if this is a city, region, or country level search
    const isCityOrRegion = contextTypes.some(type =>
      type.includes('place') ||
      type.includes('region') ||
      type.includes('country')
    ) || placeTypes.some(type =>
      type.includes('place') ||
      type.includes('locality') ||
      type.includes('region')
    )

    if (isCityOrRegion) {
      zoomLevel = 11 // Zoom out more for cities/regions to show broader area
    } else if (result.place_name.includes(',') && result.place_name.split(',').length > 2) {
      // Likely a specific address with multiple parts
      zoomLevel = 16 // Zoom in for specific addresses
    }

    setViewState({
      longitude: lng,
      latitude: lat,
      zoom: zoomLevel,
    })

    if (onLocationSelect) {
      onLocationSelect(result)
    }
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
    // This would typically open a navigation app or provide directions
    const url = `https://www.google.com/maps/dir/?api=1&destination=${mikvah.latitude},${mikvah.longitude}`
    window.open(url, '_blank')
  }

  const toggleType = (type: MikvahTypeValue) => {
    setFilters(prev => ({
      ...prev,
      types: prev.types.includes(type) ? prev.types.filter(x => x !== type) : [...prev.types, type],
    }))
  }
  const typeCounts = MIKVAH_TYPES.reduce((acc, type) => {
    acc[type] = mikvahs.filter(m => m.mikvah_type === type).length
    return acc
  }, {} as Record<MikvahTypeValue, number>)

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
        searchQuery={searchQuery}
        onSearchChange={setSearchQuery}
        onLocationSelect={handleLocationSelect}
        showSearch={showSearch}
        proximity={[viewState.longitude, viewState.latitude]}
        isSearching={isSearching}
        localSearch={localSearch}
      />

      {/* List View */}
      {viewMode === 'list' && (
        <div className="absolute top-[132px] left-2 right-2 bottom-2 sm:top-[84px] sm:left-4 sm:right-4 sm:bottom-4 bg-background rounded-lg shadow-lg border z-20 md:right-auto md:w-96 animate-slide-up">
          <div className="h-full flex flex-col">
            <div className="p-3 sm:p-4 border-b">
              <h2 className="text-lg sm:text-xl font-semibold">{t('map.results', { count: filteredMikvahs.length })}</h2>
            </div>
            <div className="p-3 sm:p-4 border-b">
              <FilterPanel filters={filters} onFiltersChange={setFilters} />
            </div>
            <div className="flex-1 overflow-hidden px-3 sm:px-4">
              <MikvahListView
                mikvahs={filteredMikvahs}
                onMikvahSelect={handleMikvahSelect}
                selectedMikvahId={selectedMikvah?.id}
                isLoading={isLoading}
              />
            </div>
          </div>
        </div>
      )}

      {/* Type legend / quick filter (map mode) */}
      {viewMode === 'map' && (
        <div className="absolute bottom-8 left-2 right-2 sm:left-4 sm:right-auto z-10 flex gap-1.5 overflow-x-auto pb-1" aria-label={t('map.legend')}>
          {MIKVAH_TYPES.filter(type => typeCounts[type] > 0).map(type => {
            const active = filters.types.length === 0 || filters.types.includes(type)
            return (
              <button
                key={type}
                onClick={() => toggleType(type)}
                aria-pressed={filters.types.includes(type)}
                className={`shrink-0 flex items-center gap-1.5 rounded-full border bg-card/95 backdrop-blur px-3 py-1.5 text-xs font-medium shadow-sm transition ${active ? '' : 'opacity-50'}`}
              >
                <span className="h-2.5 w-2.5 rounded-full" style={{ background: MIKVAH_TYPE_COLOR[type][1] }} />
                {t(MIKVAH_TYPE_LABEL_KEY[type])}
                <span className="text-muted-foreground">{typeCounts[type]}</span>
              </button>
            )
          })}
        </div>
      )}

      {/* Map (always rendered; the list overlays it) */}
      {(
        <div className="relative w-full h-full">
          <Map
            ref={mapRef}
            {...viewState}
            onMove={(evt) => setViewState(evt.viewState)}
            onLoad={refreshClusters}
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
            <div className="absolute inset-0 bg-background/80 backdrop-blur-sm flex items-center justify-center z-10">
              <div className="text-center animate-fade-in">
                <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-primary mx-auto mb-2"></div>
                <p className="text-sm text-muted-foreground">Loading map...</p>
              </div>
            </div>
          )}
        </div>
      )}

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
