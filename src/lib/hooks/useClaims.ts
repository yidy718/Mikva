'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { createClient } from '@/lib/supabase/client'
import { useAuth } from '@/lib/hooks/useAuth'
import type { Database, Json } from '@/lib/supabase/database.types'

export type Claim = Database['public']['Tables']['place_claims']['Row']
export type ClaimRole = Claim['role']
export const CLAIM_ROLES: ClaimRole[] = ['owner', 'manager', 'gabbai', 'rabbi', 'staff', 'other']
type PlaceRef = { id: string; name_en: string; name_he: string | null; address: string; category: string }
export type ClaimWithPlace = Claim & { places: PlaceRef | null }
export type PlaceEdit = Database['public']['Tables']['place_edits']['Row'] & { places: PlaceRef | null }

/** What an owner may change: keep in step with owner_editable_columns() in the database. */
export const OWNER_FIELDS = [
  'name_en', 'name_he', 'phone', 'website', 'email', 'hours_of_operation', 'shabbat_meals',
  'directions_parking', 'accessibility_info', 'price_info', 'pricing_type', 'price_amount',
  'price_currency', 'price_notes', 'contact_person', 'contact_organization', 'social_media',
  'amenities', 'nusach', 'mikvah_type', 'food_types', 'is_operational',
] as const

/** My claim on this place (pending / approved / ...), or null. */
export function useMyClaim(placeId?: string | null) {
  const { user } = useAuth()
  return useQuery({
    queryKey: ['my-claim', placeId, user?.id],
    enabled: !!placeId && !!user?.id,
    queryFn: async (): Promise<Claim | null> => {
      const { data, error } = await createClient().from('place_claims')
        .select('*').eq('place_id', placeId!).eq('user_id', user!.id).maybeSingle()
      if (error) throw error
      return data as Claim | null
    },
  })
}

export function useSubmitClaim() {
  const queryClient = useQueryClient()
  const { user } = useAuth()
  return useMutation({
    mutationFn: async (v: { placeId: string; role: ClaimRole; contactName: string; phone: string; note: string }) => {
      if (!user) throw new Error('Please log in first')
      const { error } = await createClient().from('place_claims').insert({
        place_id: v.placeId, role: v.role, phone: v.phone.trim(),
        contact_name: v.contactName.trim() || null, note: v.note.trim() || null, email: user.email || null,
      })
      if (error) throw new Error(error.code === '23505' ? 'You already asked to manage this place' : error.message)
    },
    onSuccess: (_d, v) => queryClient.invalidateQueries({ queryKey: ['my-claim', v.placeId] }),
    onError: (e: Error) => toast.error(e.message),
  })
}

// ---------- Admin ----------

const PLACE = 'places(id, name_en, name_he, address, category)'

export function useAdminClaims() {
  return useQuery({
    queryKey: ['admin', 'claims'],
    queryFn: async (): Promise<ClaimWithPlace[]> => {
      const { data, error } = await createClient().from('place_claims')
        .select(`*, ${PLACE}`).in('status', ['pending', 'approved']).order('created_at', { ascending: false })
      if (error) throw error
      return (data || []) as unknown as ClaimWithPlace[]
    },
  })
}

export function useReviewClaim() {
  const queryClient = useQueryClient()
  const { user } = useAuth()
  return useMutation({
    mutationFn: async (v: { id: string; status: 'approved' | 'rejected' | 'revoked' }) => {
      const { error } = await createClient().from('place_claims')
        .update({ status: v.status, reviewed_at: new Date().toISOString(), reviewed_by: user?.id || null }).eq('id', v.id)
      if (error) throw error
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['admin', 'claims'] })
      queryClient.invalidateQueries({ queryKey: ['my-claim'] })
    },
    onError: (e: Error) => toast.error(e.message),
  })
}

export function usePlaceEdits() {
  return useQuery({
    queryKey: ['admin', 'place-edits'],
    queryFn: async (): Promise<PlaceEdit[]> => {
      const { data, error } = await createClient().from('place_edits')
        .select(`*, ${PLACE}`).order('created_at', { ascending: false }).limit(60)
      if (error) throw error
      return (data || []) as unknown as PlaceEdit[]
    },
  })
}

/** Put back what an owner changed (each column's old value; the old minyan schedule). */
export function useUndoEdit() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (edit: PlaceEdit) => {
      const supabase = createClient()
      const { minyanim, ...cols } = edit.changes
      if (minyanim) {
        const { error } = await supabase.rpc('replace_minyanim', { p_place: edit.place_id, p_schedule: minyanim[0] })
        if (error) throw error
      }
      const back = Object.fromEntries(Object.entries(cols).map(([k, [old]]) => [k, old as Json]))
      if (Object.keys(back).length) {
        const { error } = await supabase.from('places').update(back as never).eq('id', edit.place_id)
        if (error) throw error
      }
      const { error } = await supabase.from('place_edits').update({ undone_at: new Date().toISOString() }).eq('id', edit.id)
      if (error) throw error
    },
    onSuccess: (_d, edit) => {
      toast.success('Undone')
      queryClient.invalidateQueries({ queryKey: ['admin', 'place-edits'] })
      queryClient.invalidateQueries({ queryKey: ['mikvah', edit.place_id] })
      queryClient.invalidateQueries({ queryKey: ['minyanim', edit.place_id] })
      queryClient.invalidateQueries({ queryKey: ['places'] })
    },
    onError: (e: Error) => toast.error(`Could not undo: ${e.message}`),
  })
}
