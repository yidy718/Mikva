'use client'

import { useState, useEffect, useRef, useCallback, useMemo } from 'react'
import { Search, MapPin, Loader2, Droplets } from 'lucide-react'
import { Input } from './input'
import { Button } from './button'
import { Label } from './label'
import { geocodingService, type GeocodingResult, debounce } from '@/lib/geocoding'
import { cn } from '@/lib/utils'

interface AddressInputProps {
  value: string
  onChange: (value: string) => void
  onLocationSelect?: (result: GeocodingResult) => void
  placeholder?: string
  label?: string
  error?: string
  disabled?: boolean
  className?: string
  country?: string
  proximity?: [number, number]
  searchTypes?: string[] // Allow customizing search types
  localSearch?: (query: string) => GeocodingResult[] // our own places, shown above Mapbox results
}

export function AddressInput({
  value,
  onChange,
  onLocationSelect,
  placeholder = "Enter address...",
  label,
  error,
  disabled = false,
  className,
  country, // No default country for worldwide access
  proximity,
  searchTypes = ['address', 'poi'], // Default to address and poi, but allow override
  localSearch,
}: AddressInputProps) {
  const [suggestions, setSuggestions] = useState<GeocodingResult[]>([])
  const [isLoading, setIsLoading] = useState(false)
  const [showSuggestions, setShowSuggestions] = useState(false)
  const [selectedIndex, setSelectedIndex] = useState(-1)
  
  const inputRef = useRef<HTMLInputElement>(null)
  const suggestionsRef = useRef<HTMLDivElement>(null)
  // text we put in the box ourselves after a pick: don't search it again
  const pickedRef = useRef<string | null>(null)
  // stable keys so the debounced function is not rebuilt on every render / map move
  const proximityKey = proximity ? proximity.map(n => n.toFixed(2)).join(',') : ''
  const typesKey = searchTypes.join(',')
  const localSearchRef = useRef(localSearch)
  localSearchRef.current = localSearch

  // Debounced search function
  const debouncedSearch = useMemo(
    () => debounce(async (query: string) => {
      if (query.length < 2) {
        setSuggestions([])
        setIsLoading(false)
        return
      }

      const local = localSearchRef.current ? localSearchRef.current(query).slice(0, 5) : []
      setIsLoading(true)
      try {
        const results = await geocodingService.searchAddress(query, {
          country,
          proximity: proximityKey ? (proximityKey.split(',').map(Number) as [number, number]) : undefined,
          types: typesKey ? typesKey.split(',') : undefined,
          limit: 5,
        })
        setSuggestions([...local, ...results])
      } catch (error) {
        console.error('Address search error:', error)
        // Show a fallback message if geocoding fails
        setSuggestions([{
          id: 'error',
          place_name: 'Geocoding service unavailable. Please check your Mapbox token.',
          center: [0, 0],
          context: [],
          properties: {}
        }])
      } finally {
        setIsLoading(false)
      }
    }, 300),
    [country, proximityKey, typesKey]
  )

  useEffect(() => {
    if (value && value === pickedRef.current) return
    if (value) {
      debouncedSearch(value)
    } else {
      setSuggestions([])
    }
  }, [value, debouncedSearch])

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const newValue = e.target.value
    pickedRef.current = null
    onChange(newValue)
    setShowSuggestions(true)
    setSelectedIndex(-1)
  }

  const handleSuggestionClick = (suggestion: GeocodingResult) => {
    if (suggestion.id === 'error') return
    pickedRef.current = suggestion.place_name
    onChange(suggestion.place_name)
    setShowSuggestions(false)
    setSelectedIndex(-1)
    
    if (onLocationSelect) {
      onLocationSelect(suggestion)
    }
  }

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (!showSuggestions || suggestions.length === 0) return

    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault()
        setSelectedIndex(prev => 
          prev < suggestions.length - 1 ? prev + 1 : prev
        )
        break
      case 'ArrowUp':
        e.preventDefault()
        setSelectedIndex(prev => prev > 0 ? prev - 1 : -1)
        break
      case 'Enter':
        e.preventDefault()
        // Enter with nothing highlighted takes the first suggestion
        handleSuggestionClick(suggestions[selectedIndex >= 0 && selectedIndex < suggestions.length ? selectedIndex : 0])
        break
      case 'Escape':
        setShowSuggestions(false)
        setSelectedIndex(-1)
        break
    }
  }

  const handleFocus = () => {
    if (suggestions.length > 0) {
      setShowSuggestions(true)
    }
  }

  const handleBlur = (e: React.FocusEvent) => {
    // Delay hiding suggestions to allow for clicks
    setTimeout(() => {
      if (!suggestionsRef.current?.contains(document.activeElement)) {
        setShowSuggestions(false)
        setSelectedIndex(-1)
      }
    }, 150)
  }

  return (
    <div className={cn("relative", className)}>
      {label && (
        <Label htmlFor="address-input" className="text-sm font-medium mb-2">
          {label}
        </Label>
      )}

      <div className="relative">
        <div className="relative">
          <Search className="absolute left-2.5 sm:left-3 top-1/2 transform -translate-y-1/2 h-4 w-4 text-muted-foreground pointer-events-none" />
          <Input
            ref={inputRef}
            id="address-input"
            type="text"
            value={value}
            onChange={handleInputChange}
            onKeyDown={handleKeyDown}
            onFocus={handleFocus}
            onBlur={handleBlur}
            placeholder={placeholder}
            disabled={disabled}
            className="pl-9 sm:pl-10 pr-10 h-10 sm:h-11 text-sm border-none bg-transparent focus-visible:ring-0 focus-visible:ring-offset-0"
            autoComplete="off"
          />
          {isLoading && (
            <Loader2 className="absolute right-2.5 sm:right-3 top-1/2 transform -translate-y-1/2 h-4 w-4 animate-spin text-muted-foreground" />
          )}
        </div>

        {showSuggestions && suggestions.length > 0 && (
          <div
            ref={suggestionsRef}
            className="absolute z-50 w-full mt-2 bg-background/95 dark:bg-background/90 backdrop-blur-md border border-border/50 rounded-xl shadow-2xl max-h-60 overflow-y-auto animate-slide-down"
          >
            {suggestions.map((suggestion, index) => (
              <div
                key={suggestion.id}
                className={cn(
                  "flex items-start gap-2.5 p-2.5 sm:p-3 cursor-pointer hover:bg-muted/60 transition-all duration-200 first:rounded-t-xl last:rounded-b-xl",
                  index === selectedIndex && "bg-muted/80"
                )}
                onClick={() => handleSuggestionClick(suggestion)}
              >
                {suggestion.properties?.mikvahId ? (
                  <Droplets className="h-4 w-4 text-pink-600 mt-0.5 flex-shrink-0" />
                ) : (
                  <MapPin className="h-4 w-4 text-primary mt-0.5 flex-shrink-0" />
                )}
                <div className="flex-1 min-w-0">
                  <p dir="auto" className="text-sm font-medium truncate">
                    {suggestion.place_name}
                  </p>
                  {suggestion.context && suggestion.context.length > 0 && (
                    <p className="text-xs text-muted-foreground">
                      {suggestion.context
                        .slice(0, 2)
                        .map(ctx => ctx.text)
                        .join(', ')}
                    </p>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {error && (
        <p className="text-sm text-destructive mt-1">{error}</p>
      )}
    </div>
  )
}

