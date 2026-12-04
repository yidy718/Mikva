import { useCallback } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { createClient } from '@/lib/supabase/client'
import type { Mikvah } from '@/lib/types'

/** Admin: save a place from the edit dialog (Admin page or the place window). Throws when it fails. */
export function useSavePlace() {
  const queryClient = useQueryClient()
  return useCallback(async (placeId: string, updates: Partial<Mikvah>) => {
    // Send only editable columns: the form holds the whole row, and the generated
    // `location` column (and id / timestamps) can't be written.
    const {
      id: _id, created_at: _c, updated_at: _u, submitted_by: _s,
      location: _l, averageRating: _r, reviewCount: _n, distance: _d,
      // set by their own admin buttons (merge / located inside), not by this form
      inside_place_id: _i, merged_into: _m, merge_log: _ml,
      ...editable
    } = updates as Partial<Mikvah> & Record<string, unknown>
    // an admin going over the details counts as a check ("Last checked" in the place window)
    const { error } = await createClient().from('places')
      .update({ ...editable, last_verified_at: new Date().toISOString() }).eq('id', placeId)
    if (error) {
      console.error('Update failed:', error)
      toast.error(`Could not save: ${error.message}`)
      throw error
    }
    queryClient.invalidateQueries({ queryKey: ['admin', 'mikvahs'] })
    queryClient.invalidateQueries({ queryKey: ['places'] })
    queryClient.invalidateQueries({ queryKey: ['mikvah', placeId] })
    toast.success('Saved')
  }, [queryClient])
}
