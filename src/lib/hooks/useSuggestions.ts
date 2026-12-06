'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { createClient } from '@/lib/supabase/client'

type PlaceRef = { id: string; name_en: string; name_he: string | null; address: string; photos: string[] | null } | null
export type CorrectionRow = {
  id: string; mikvah_id: string; type: string; field: string | null; current_value: string | null
  suggested_value: string; description: string | null; contact_email: string | null; photo_urls: string[] | null
  created_at: string; places: PlaceRef
}
export type ReportRow = { id: string; mikvah_id: string; report_type: string; description: string | null; created_at: string; places: PlaceRef }

const PLACE = 'places(id, name_en, name_he, address, photos)'

/** Admin: Suggest Edit / Add a photo (corrections) and Report Issue (mikvah_reports) still waiting. */
export function usePendingSuggestions() {
  return useQuery({
    queryKey: ['admin', 'suggestions'],
    queryFn: async () => {
      const supabase = createClient()
      const [c, r] = await Promise.all([
        supabase.from('corrections').select(`*, ${PLACE}`).eq('status', 'pending').order('created_at'),
        supabase.from('mikvah_reports').select(`id, mikvah_id, report_type, description, created_at, ${PLACE}`).eq('status', 'pending').order('created_at'),
      ])
      if (c.error) throw new Error(c.error.message)
      if (r.error) throw new Error(r.error.message)
      return { corrections: (c.data || []) as unknown as CorrectionRow[], reports: (r.data || []) as unknown as ReportRow[] }
    },
    staleTime: 30 * 1000,
  })
}

export function useResolveSuggestion() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (v: { kind: 'correction' | 'report'; id: string; status: 'resolved' | 'rejected'; addPhotos?: { placeId: string; urls: string[] }; setHours?: { placeId: string; hours: Record<string, unknown> } }) => {
      const supabase = createClient()
      const { data: { user } } = await supabase.auth.getUser()
      if (v.addPhotos) {
        // read the place's photos now (not the cached list), so nothing added meanwhile is lost
        const { data: place, error: readErr } = await supabase.from('places').select('photos').eq('id', v.addPhotos.placeId).single()
        if (readErr) throw new Error(readErr.message)
        const current: string[] = place?.photos || []
        const photos = [...current, ...v.addPhotos.urls.filter(u => !current.includes(u))]
        if (photos.length > 10) throw new Error(`This place would have ${photos.length} photos (max 10). Remove some in Edit first.`)
        const { error } = await supabase.from('places').update({ photos }).eq('id', v.addPhotos.placeId)
        if (error) throw new Error(error.message)
      }
      if (v.setHours) {
        // hours suggested from the Android apps: { sunday: { open, close, closed }, ... }
        const { error } = await supabase.from('places').update({ hours_of_operation: v.setHours.hours }).eq('id', v.setHours.placeId)
        if (error) throw new Error(error.message)
      }
      const now = new Date().toISOString()
      const { error } = v.kind === 'correction'
        ? await supabase.from('corrections').update({ status: v.status, resolved_at: now, resolved_by: user?.id }).eq('id', v.id)
        : await supabase.from('mikvah_reports').update({ status: v.status, reviewed_at: now, reviewed_by: user?.id }).eq('id', v.id)
      if (error) throw new Error(error.message)
    },
    onSuccess: (_d, v) => {
      queryClient.invalidateQueries({ queryKey: ['admin', 'suggestions'] })
      const placeId = v.addPhotos?.placeId || v.setHours?.placeId
      if (placeId) {
        queryClient.invalidateQueries({ queryKey: ['mikvah', placeId] })
        queryClient.invalidateQueries({ queryKey: ['places'] })
      }
      toast.success(v.addPhotos ? 'Photos added' : v.setHours ? 'Hours updated' : v.status === 'resolved' ? 'Marked done' : 'Dismissed')
    },
    onError: (e: Error) => toast.error(e.message),
  })
}
