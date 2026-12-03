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

  // Every search gets a number; only the newest one may set the suggestions
  // (a slow answer for "Lak" must not replace the answer for "Lakewood").
  const searchSeqRef = useRef(0)
  // the text the current suggestions belong to
  const suggestionsForRef = useRef('')

  const runSearch = useCallback(async (query: string): Promise<GeocodingResult[]> => {
    const seq = ++searchSeqRef.current
    if (query.trim().length < 2) {
      setSuggestions([])
      setIsLoading(false)
      return []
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
      // mikvahs named like the query first, then places (cities, states...), then mikvahs
      // that only match by address - so "Montreal" goes to the city, "Montefiore" to the mikvah
      const byName = local.filter(r => r.properties?.accuracy !== 'address')
      const byAddress = local.filter(r => r.properties?.accuracy === 'address')
      // typed exactly a town's name ("Lakewood") -> the town first, before "Lakewood Yeshiva"
      const q = query.trim().toLowerCase()
      const townFirst = results.length > 0 && results[0].place_name.split(',')[0].trim().toLowerCase() === q
        && !byName.some(r => r.place_name.trim().toLowerCase() === q)
      const all = townFirst ? [...results, ...byName, ...byAddress] : [...byName, ...results, ...byAddress]
      if (seq === searchSeqRef.current) {
        setSuggestions(all)
        suggestionsForRef.current = query
      }
      return all
    } catch (error) {
      console.error('Address search error:', error)
      if (seq === searchSeqRef.current) {
        // Show a fallback message if geocoding fails
        setSuggestions([...local, {
          id: 'error',
          place_name: 'Geocoding service unavailable. Please check your Mapbox token.',
          center: [0, 0],
          context: [],
          properties: {}
        }])
        suggestionsForRef.current = query
      }
      return local
    } finally {
      if (seq === searchSeqRef.current) setIsLoading(false)
    }
  }, [country, proximityKey, typesKey])

  const debouncedSearch = useMemo(() => debounce((q: string) => { runSearch(q) }, 300), [runSearch])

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

  const handleKeyDown = async (e: React.KeyboardEvent) => {
    // Enter / phone "Go" before the suggestions arrived: search now and take the best match
    if (e.key === 'Enter') {
      const q = value.trim()
      const ready = suggestions.length > 0 && suggestionsForRef.current === value
      if (!ready && q.length >= 2 && value !== pickedRef.current) {
        e.preventDefault()
        const results = (await runSearch(value)).filter(r => r.id !== 'error')
        if (results.length > 0) {
          handleSuggestionClick(results[0])
          inputRef.current?.blur() // close the phone keyboard so the map is visible
        }
        return
      }
    }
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
        inputRef.current?.blur()
        break
      case 'Escape':
        setShowSuggestions(false)
        setSelectedIndex(-1)
        break
    }
  }

  const handleFocus = () => {
    // after a pick, tapping the box selects the old text so typing replaces it
    if (value && value === pickedRef.current) {
      const el = inputRef.current
      setTimeout(() => el?.select(), 0)
    }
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
          <Search className="absolute start-2.5 sm:start-3 top-1/2 transform -translate-y-1/2 h-4 w-4 text-muted-foreground pointer-events-none" />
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
            enterKeyHint="search"
            className="ps-9 sm:ps-10 pe-10 h-10 sm:h-11 text-base md:text-sm placeholder:text-sm border-none bg-transparent focus-visible:ring-0 focus-visible:ring-offset-0"
            autoComplete="off"
          />
          {isLoading && (
            <Loader2 className="absolute end-2.5 sm:end-3 top-1/2 transform -translate-y-1/2 h-4 w-4 animate-spin text-muted-foreground" />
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
                // keep focus on press so the list does not close before the tap lands (phones)
                onPointerDown={(e) => e.preventDefault()}
                onClick={() => { handleSuggestionClick(suggestion); inputRef.current?.blur() }}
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

