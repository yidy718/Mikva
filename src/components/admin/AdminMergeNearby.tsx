'use client'

import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { toast } from 'sonner'
import { Merge } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { createClient } from '@/lib/supabase/client'

type Near = { id: string; name_en: string | null; name_he: string | null; address: string | null; source: string | null;
  latitude: number; longitude: number; inside_place_id: string | null; dist: number }

const RADIUS_M = 150
const meters = (a: number, b: number, c: number, d: number) =>
  6371000 * Math.hypot((c - a) * Math.PI / 180, (d - b) * Math.PI / 180 * Math.cos(a * Math.PI / 180))

/**
 * Admin: places of the same kind within 150 m of this one, each with "Merge into this place" (merge_places in
 * supabase/migrations/20261204120000_merge_places.sql): this place keeps its name and fields, takes what it is
 * missing plus the other's reviews / favorites / verifications / sources, and the other one is hidden, not deleted.
 */
export function AdminMergeNearby({ place, onMerged }: {
  place: { id: string; category?: string | null; latitude: number; longitude: number; name_en?: string | null; inside_place_id?: string | null }
  onMerged?: () => void
}) {
  const qc = useQueryClient()
  const [busy, setBusy] = useState<string | null>(null)
  const [insideOf, setInsideOf] = useState<string | null>(place.inside_place_id || null) // this place is inside...
  const dLat = RADIUS_M / 111000
  const dLon = dLat / Math.max(Math.cos(place.latitude * Math.PI / 180), 0.2)
  const { data: near = [], refetch } = useQuery({
    queryKey: ['admin-merge-nearby', place.id],
    queryFn: async (): Promise<Near[]> => {
      const { data, error } = await createClient().from('places')
        .select('id,name_en,name_he,address,source,latitude,longitude,inside_place_id')
        .eq('category', place.category || 'mikvah').eq('status', 'approved').neq('id', place.id)
        .gte('latitude', place.latitude - dLat).lte('latitude', place.latitude + dLat)
        .gte('longitude', place.longitude - dLon).lte('longitude', place.longitude + dLon)
        .limit(30)
      if (error) throw error
      return (data as Omit<Near, 'dist'>[])
        .map(p => ({ ...p, dist: meters(place.latitude, place.longitude, p.latitude, p.longitude) }))
        .filter(p => p.dist <= RADIUS_M)
        .sort((a, b) => a.dist - b.dist)
    },
  })
  if (!near.length) return null

  const merge = async (other: Near) => {
    const otherName = other.name_en || other.name_he || 'that place'
    if (!confirm(`Merge "${otherName}" into "${place.name_en || 'this place'}"?\n\n` +
      'This place keeps its name and details and takes anything it is missing, plus the other one\'s reviews, ' +
      'favorites, verifications and sources. The other one is hidden from the map (not deleted).')) return
    setBusy(other.id)
    const { data, error } = await createClient().rpc('merge_places' as never, { p_keep: place.id, p_dup: other.id } as never)
    setBusy(null)
    if (error) { toast.error(error.message); return }
    const r = (data || {}) as { filled?: string[] }
    toast.success(`Merged${r.filled?.length ? `; took: ${r.filled.join(', ')}` : ''}`)
    refetch()
    qc.invalidateQueries({ queryKey: ['places'] })
    qc.invalidateQueries({ queryKey: ['place-sources', place.id] })
    onMerged?.()
  }

  // located inside: a counter inside a supermarket (Fooderie), a shul inside a community centre
  const setInside = async (child: string, parent: string | null, msg: string) => {
    setBusy(child)
    const { error } = await createClient().from('places').update({ inside_place_id: parent } as never).eq('id', child)
    setBusy(null)
    if (error) { toast.error(error.message); return }
    if (child === place.id) setInsideOf(parent)
    toast.success(msg)
    refetch()
    qc.invalidateQueries({ queryKey: ['place-inside'] })
  }

  return (
    <div className="space-y-2 rounded-lg border border-amber-300 bg-amber-50/50 dark:bg-amber-950/20 p-3">
      <div>
        <Label>Nearby: duplicates, or places inside one another</Label>
        <p className="text-xs text-muted-foreground">
          Same kind of place within {RADIUS_M} m. The same place twice: merge it here (this one stays, the other is
          hidden). A counter inside a supermarket or a shul inside a centre: mark which one is inside which.
        </p>
      </div>
      {near.map(p => (
        <div key={p.id} className="flex items-center gap-2 text-sm">
          <div className="min-w-0 flex-1">
            <p className="font-medium truncate" dir="auto">{p.name_en || p.name_he || '(no name)'}</p>
            <p className="text-xs text-muted-foreground truncate" dir="auto">
              {Math.round(p.dist)} m · {p.address || 'no address'} · {p.source || 'added by hand'}
            </p>
          </div>
          <div className="flex flex-col gap-1 shrink-0">
            <Button type="button" size="sm" variant="outline" className="gap-1" disabled={busy !== null} onClick={() => merge(p)}>
              <Merge className="h-3.5 w-3.5" /> {busy === p.id ? 'Working...' : 'Merge into this place'}
            </Button>
            {insideOf === p.id ? (
              <Button type="button" size="sm" variant="ghost" disabled={busy !== null}
                      onClick={() => setInside(place.id, null, 'No longer inside it')}>This is inside it ✓ (undo)</Button>
            ) : (
              <Button type="button" size="sm" variant="ghost" disabled={busy !== null}
                      onClick={() => setInside(place.id, p.id, 'Marked as inside it')}>This is inside it</Button>
            )}
            {p.inside_place_id === place.id ? (
              <Button type="button" size="sm" variant="ghost" disabled={busy !== null}
                      onClick={() => setInside(p.id, null, 'No longer inside this place')}>It&apos;s inside this ✓ (undo)</Button>
            ) : (
              <Button type="button" size="sm" variant="ghost" disabled={busy !== null}
                      onClick={() => setInside(p.id, place.id, 'Marked as inside this place')}>It&apos;s inside this</Button>
            )}
          </div>
        </div>
      ))}
    </div>
  )
}
