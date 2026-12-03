'use client'

import { useQuery } from '@tanstack/react-query'
import { geocodingService, metersBetween, type Hotel } from '@/lib/geocoding'

/**
 * Hotels within ~2 km of a point, nearest first. Asked around the point rounded to ~100 m and cached for a day
 * (each ask is a billed Mapbox request), then distances are worked out again from the exact point.
 */
export function useHotelsNear(lat: number, lng: number, enabled = true) {
  const rLat = +lat.toFixed(3), rLng = +lng.toFixed(3)
  return useQuery({
    queryKey: ['hotels-near', rLat, rLng],
    enabled,
    staleTime: 24 * 60 * 60 * 1000,
    gcTime: 24 * 60 * 60 * 1000,
    retry: 1,
    queryFn: () => geocodingService.hotelsNear(rLat, rLng, 2100),
    select: (hotels: Hotel[]) => hotels
      .map(h => ({ ...h, distance_m: metersBetween(lat, lng, h.lat, h.lng) }))
      .filter(h => h.distance_m <= 2000)
      .sort((a, b) => a.distance_m - b.distance_m),
  })
}

/** Link to the Shabbat page measured from a hotel (shows its name as the walk-from point) */
export const shabbatFromHotel = (h: Pick<Hotel, 'lat' | 'lng' | 'name'>) =>
  `/shabbat?lat=${h.lat.toFixed(5)}&lng=${h.lng.toFixed(5)}&z=15&at=${encodeURIComponent(h.name)}`
