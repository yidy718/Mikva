export interface GeocodingResult {
  id: string
  place_name: string
  center: [number, number] // [longitude, latitude]
  bbox?: [number, number, number, number] // area bounds for cities, states, countries
  place_type?: string[] // e.g. ['place'], ['region'], ['country'], ['address']
  context?: Array<{
    id: string
    text: string
    short_code?: string
  }>
  properties?: {
    accuracy?: string
    address?: string
    category?: string
    mikvahId?: string // set on results from our own data (search box "local" results)
  }
}

export interface GeocodingOptions {
  country?: string
  proximity?: [number, number] // [longitude, latitude]
  bbox?: [number, number, number, number] // [minLng, minLat, maxLng, maxLat]
  types?: string[]
  limit?: number
}

class GeocodingService {
  private mapboxToken: string

  constructor() {
    const token = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
    if (!token) {
      throw new Error('Mapbox token is required')
    }
    // Clean the token by removing any newlines or whitespace
    this.mapboxToken = token.trim().replace(/\n/g, '').replace(/\r/g, '')
  }

  async searchAddress(
    query: string,
    options: GeocodingOptions = {}
  ): Promise<GeocodingResult[]> {
    try {
      const params = new URLSearchParams({
        access_token: this.mapboxToken,
        q: query,
        limit: (options.limit || 5).toString(),
        language: 'en',
      })

      if (options.country) {
        params.append('country', options.country)
      }
      if (options.proximity) {
        params.append('proximity', `${options.proximity[0]},${options.proximity[1]}`)
      }
      if (options.bbox) {
        params.append('bbox', options.bbox.join(','))
      }
      if (options.types) {
        params.append('types', options.types.join(','))
      }

      const url = `https://api.mapbox.com/geocoding/v5/mapbox.places/${encodeURIComponent(query)}.json?${params}`
      const response = await fetch(url)

      if (!response.ok) {
        if (response.status === 401) {
          throw new Error('Mapbox authentication failed. Please check your token.')
        }
        throw new Error(`Geocoding API error: ${response.status}`)
      }

      const data = await response.json()
      
      return data.features.map((feature: any) => ({
        id: feature.id,
        place_name: feature.place_name,
        center: feature.center as [number, number],
        bbox: feature.bbox,
        place_type: feature.place_type,
        context: feature.context?.map((ctx: any) => ({
          id: ctx.id,
          text: ctx.text,
          short_code: ctx.short_code,
        })),
        properties: {
          accuracy: feature.properties?.accuracy,
          address: feature.properties?.address,
          category: feature.properties?.category,
        },
      }))
    } catch (error) {
      console.error('Geocoding error:', error)
      return []
    }
  }

  async reverseGeocode(
    longitude: number,
    latitude: number
  ): Promise<GeocodingResult | null> {
    try {
      const params = new URLSearchParams({
        access_token: this.mapboxToken,
        limit: '1',
        language: 'en',
      })

      const response = await fetch(
        `https://api.mapbox.com/geocoding/v5/mapbox.places/${longitude},${latitude}.json?${params}`
      )

      if (!response.ok) {
        throw new Error(`Reverse geocoding API error: ${response.status}`)
      }

      const data = await response.json()

      if (data.features.length === 0) {
        return null
      }

      const feature = data.features[0]
      return {
        id: feature.id,
        place_name: feature.place_name,
        center: feature.center as [number, number],
        bbox: feature.bbox,
        place_type: feature.place_type,
        context: feature.context?.map((ctx: any) => ({
          id: ctx.id,
          text: ctx.text,
          short_code: ctx.short_code,
        })),
        properties: {
          accuracy: feature.properties?.accuracy,
          address: feature.properties?.address,
          category: feature.properties?.category,
        },
      }
    } catch (error) {
      console.error('Reverse geocoding error:', error)
      return null
    }
  }

  /**
   * Hotels within radiusM of a point, nearest first. Mapbox Search Box category "hotel" ("lodging" also brings in
   * flats and odd shops). Billed per request: callers cache by a rounded point and only ask when shown. Names only.
   */
  async hotelsNear(lat: number, lng: number, radiusM = 2000): Promise<Hotel[]> {
    const dLat = radiusM / 111320, dLng = radiusM / (111320 * Math.cos((lat * Math.PI) / 180))
    const params = new URLSearchParams({
      access_token: this.mapboxToken,
      proximity: `${lng},${lat}`,
      bbox: [lng - dLng, lat - dLat, lng + dLng, lat + dLat].map(n => n.toFixed(5)).join(','),
      limit: '25',
      language: 'en',
    })
    const res = await fetch(`https://api.mapbox.com/search/searchbox/v1/category/hotel?${params}`)
    if (!res.ok) throw new Error(`Hotel search error: ${res.status}`)
    const data = await res.json()
    const seen = new Set<string>()
    return (data.features || [])
      .map((f: any): Hotel => {
        const [hLng, hLat] = f.geometry.coordinates
        return {
          id: f.properties.mapbox_id, name: f.properties.name, address: f.properties.address || '',
          lat: hLat, lng: hLng, distance_m: metersBetween(lat, lng, hLat, hLng),
        }
      })
      .filter((h: Hotel) => h.name && !GENERIC_HOTEL.test(h.name.trim()) && h.distance_m <= radiusM && !seen.has(h.name) && seen.add(h.name))
      .sort((a: Hotel, b: Hotel) => a.distance_m - b.distance_m)
  }
}

// map entries named only "Hotel" / "Hoteles" etc. are not a place anyone can pick
const GENERIC_HOTEL = /^(hotels?|hoteles|hôtels?|motels?|hostels?|lodging)$/i

export type Hotel = { id: string; name: string; address: string; lat: number; lng: number; distance_m: number }

/** Straight-line meters between two points (haversine) */
export function metersBetween(lat1: number, lng1: number, lat2: number, lng2: number) {
  const r = Math.PI / 180, dLat = (lat2 - lat1) * r, dLng = (lng2 - lng1) * r
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin(dLng / 2) ** 2
  return 2 * 6371000 * Math.asin(Math.sqrt(a))
}

export const geocodingService = new GeocodingService()

// Utility function for debouncing
export function debounce<T extends (...args: any[]) => any>(
  func: T,
  wait: number
): (...args: Parameters<T>) => void {
  let timeout: NodeJS.Timeout
  return (...args: Parameters<T>) => {
    clearTimeout(timeout)
    timeout = setTimeout(() => func(...args), wait)
  }
}
