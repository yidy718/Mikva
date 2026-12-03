'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { createClient } from '@/lib/supabase/client'
import type { Minyan } from '@/lib/supabase/database.types'

export type MinyanSuggestion = {
  id: string
  place_id: string
  schedule: Minyan[]
  note: string | null
  created_at: string
  places: { name_en: string; name_he: string | null; address: string } | null
}

/** Admin: suggestions waiting for review, with each shul's current schedule. */
export function usePendingMinyanSuggestions() {
  return useQuery({
    queryKey: ['admin', 'minyan-suggestions'],
    queryFn: async () => {
      const supabase = createClient()
      const { data, error } = await supabase.from('minyan_suggestions')
        .select('id, place_id, schedule, note, created_at, places(name_en, name_he, address)')
        .eq('status', 'pending').order('created_at')
      if (error) throw new Error(error.message)
      const rows = (data || []) as unknown as MinyanSuggestion[]
      const ids = [...new Set(rows.map(r => r.place_id))]
      const { data: cur } = ids.length
        ? await supabase.from('minyanim').select('*').in('place_id', ids).order('sort')
        : { data: [] }
      const current: Record<string, Minyan[]> = {}
      for (const m of (cur || []) as Minyan[]) (current[m.place_id] ||= []).push(m)
      return { rows, current }
    },
    staleTime: 30 * 1000,
  })
}

export function useReviewMinyanSuggestion() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async ({ id, apply }: { id: string; apply: boolean }) => {
      const supabase = createClient()
      const { error } = apply
        ? await supabase.rpc('apply_minyan_suggestion', { p_id: id })
        : await supabase.from('minyan_suggestions').update({ status: 'dismissed', reviewed_at: new Date().toISOString() }).eq('id', id)
      if (error) throw new Error(error.message)
    },
    onSuccess: (_d, v) => {
      queryClient.invalidateQueries({ queryKey: ['admin', 'minyan-suggestions'] })
      queryClient.invalidateQueries({ queryKey: ['minyanim'] })
      toast.success(v.apply ? 'Minyan times updated' : 'Dismissed')
    },
    onError: (e: Error) => toast.error(e.message),
  })
}
