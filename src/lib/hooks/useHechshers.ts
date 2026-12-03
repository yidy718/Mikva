'use client'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { createClient } from '@/lib/supabase/client'
import type { Hechsher } from '@/lib/supabase/database.types'

/** The hechsher list. Admin sees hidden ones too (includeHidden). */
export function useHechshers(includeHidden = false) {
  const supabase = createClient()
  return useQuery({
    queryKey: ['hechshers', includeHidden],
    queryFn: async (): Promise<Hechsher[]> => {
      let q = supabase.from('hechshers').select('*').order('sort').order('name')
      if (!includeHidden) q = q.eq('active', true)
      const { data, error } = await q
      if (error) throw new Error(`Failed to load hechshers: ${error.message}`)
      return (data || []) as Hechsher[]
    },
    staleTime: 10 * 60 * 1000,
  })
}

export type HechsherInput = Pick<Hechsher, 'name' | 'short_name' | 'region' | 'sort' | 'active'> & { id?: string }

/** Add (no id) or change (with id) one hechsher. */
export function useSaveHechsher() {
  const supabase = createClient()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async ({ id, ...fields }: HechsherInput) => {
      const clean = {
        ...fields,
        name: fields.name.trim(),
        short_name: fields.short_name?.trim() || null,
        region: fields.region?.trim() || null,
      }
      if (!clean.name) throw new Error('Name is required')
      const { error } = id
        ? await supabase.from('hechshers').update(clean).eq('id', id)
        : await supabase.from('hechshers').insert(clean)
      if (error) {
        throw new Error(error.code === '23505' ? 'A hechsher with this name is already in the list' : error.message)
      }
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['hechshers'] }),
    onError: (e: Error) => toast.error(e.message),
  })
}
