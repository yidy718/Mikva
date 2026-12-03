'use client'

import { MapIcon, List } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { AddressInput } from '@/components/ui/address-input'
import { type GeocodingResult } from '@/lib/geocoding'
import { CATEGORIES, CATEGORY_ICON, CATEGORY_LABEL_KEY } from '@/lib/place-categories'
import type { PlaceCategory } from '@/lib/supabase/database.types'

interface MapControlsProps {
  viewMode: 'map' | 'list'
  onViewModeChange: (mode: 'map' | 'list') => void
  category?: PlaceCategory // shown as tabs when set
  onCategoryChange?: (c: PlaceCategory) => void
  searchQuery: string
  onSearchChange: (query: string) => void
  onLocationSelect: (result: GeocodingResult) => void
  showSearch?: boolean
  proximity?: [number, number]
  localSearch?: (query: string) => GeocodingResult[]
}

export function MapControls({
  viewMode,
  onViewModeChange,
  category,
  onCategoryChange,
  searchQuery,
  onSearchChange,
  onLocationSelect,
  showSearch = false,
  proximity,
  localSearch,
}: MapControlsProps) {
  const { t } = useTranslation()
  const tabButton = (mode: 'map' | 'list', extra = '') => {
    const on = viewMode === mode
    const Icon = mode === 'map' ? MapIcon : List
    return (
      <button
        onClick={() => onViewModeChange(mode)}
        className={`px-3 sm:px-4 py-2.5 text-sm font-medium rounded-xl transition-all duration-300 min-h-[44px] min-w-[44px] flex items-center justify-center group ${extra} ${
          on
            ? 'bg-gradient-to-br from-primary to-primary/90 text-primary-foreground shadow-lg shadow-primary/25 scale-[1.02]'
            : 'hover:bg-primary/10 hover:text-primary'
        }`}
        aria-label={t(mode === 'map' ? 'map.mapView' : 'map.listView')}
        aria-pressed={on}
      >
        <Icon className={`h-4 w-4 transition-transform duration-300 ${on ? 'scale-110' : 'group-hover:scale-110'}`} />
      </button>
    )
  }
  // Phones: one button that switches to the other view, so the category tabs get a full row
  const otherMode = viewMode === 'map' ? 'list' : 'map'
  const OtherIcon = otherMode === 'map' ? MapIcon : List

  return (
    <div className="absolute top-3 left-3 right-14 sm:top-4 sm:left-4 sm:right-auto z-30 flex flex-col sm:flex-row sm:items-start gap-2 animate-slide-down">
      {/* sm+: map / list toggle */}
      <div className="hidden sm:block shrink-0">
        <div className="bg-card/95 backdrop-blur-xl border border-border/60 rounded-2xl shadow-lg hover:shadow-xl transition-all duration-300 p-1">
          <div className="flex gap-1">
            {(['map', 'list'] as const).map(mode => (
              <Tooltip key={mode}>
                <TooltipTrigger asChild>{tabButton(mode)}</TooltipTrigger>
                <TooltipContent side="bottom" className="animate-scale-in">
                  <p>{t(mode === 'map' ? 'map.mapView' : 'map.listView')}</p>
                </TooltipContent>
              </Tooltip>
            ))}
          </div>
        </div>
      </div>

      {category && onCategoryChange && (
        <div role="tablist" aria-label={t('places.what')} className="bg-card/95 backdrop-blur-xl border border-border/60 rounded-2xl shadow-lg p-1 flex gap-1 w-full sm:w-auto">
          {CATEGORIES.map(c => {
            const Icon = CATEGORY_ICON[c]
            const on = c === category
            return (
              <button
                key={c}
                role="tab"
                aria-selected={on}
                onClick={() => onCategoryChange(c)}
                className={`min-h-[44px] flex-1 sm:flex-none justify-center px-2 sm:px-3 rounded-xl text-sm font-medium flex items-center gap-1.5 whitespace-nowrap transition-all duration-300 ${
                  on ? 'bg-gradient-to-br from-primary to-primary/90 text-primary-foreground shadow-lg shadow-primary/25' : 'hover:bg-primary/10 hover:text-primary'
                }`}
              >
                <Icon className="hidden sm:block h-4 w-4 shrink-0" />
                <span className="sm:hidden">{t(`places.tabsShort.${c}`)}</span>
                <span className="hidden sm:inline">{t(CATEGORY_LABEL_KEY[c])}</span>
              </button>
            )
          })}
        </div>
      )}

      <div className="flex gap-2 items-stretch sm:contents">
        {/* phones: switch to the other view */}
        <button
          onClick={() => onViewModeChange(otherMode)}
          className="sm:hidden shrink-0 bg-card/95 backdrop-blur-xl border border-border/60 rounded-2xl shadow-lg min-h-[44px] min-w-[52px] flex items-center justify-center text-foreground active:bg-primary/10"
          aria-label={t(otherMode === 'map' ? 'map.mapView' : 'map.listView')}
        >
          <OtherIcon className="h-5 w-5" aria-hidden="true" />
        </button>

        {/* Search Bar */}
        {showSearch && (
          <div className="flex-1 min-w-0 sm:flex-none sm:w-[22rem]">
            <div className="bg-card/95 backdrop-blur-xl border border-border/60 rounded-2xl shadow-lg hover:shadow-xl transition-all duration-300 px-2 py-1.5 sm:px-2.5 sm:py-2">
              <AddressInput
                value={searchQuery}
                onChange={onSearchChange}
                onLocationSelect={onLocationSelect}
                placeholder={t('map.searchWorldwide')}
                searchTypes={['place', 'locality', 'neighborhood', 'district', 'region', 'country', 'postcode']}
                localSearch={localSearch}
              />
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
