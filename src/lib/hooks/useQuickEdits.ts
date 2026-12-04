import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { useTranslation } from 'react-i18next'
import { createClient } from '@/lib/supabase/client'

// Small fixes a logged-in visitor makes right away (logged in place_quick_edits, so admins can undo them).

export const MENS_MIKVAH_WHEN = ['weekday_mornings', 'weekdays_all_day', 'shabbat_morning', 'erev_shabbat', 'erev_yom_tov', 'by_arrangement'] as const
export type MensMikvahWhen = (typeof MENS_MIKVAH_WHEN)[number]
export type MikvahFor = 'women_only' | 'men_only' | 'separate_hours'

function useAfterSave(placeId: string) {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  return {
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['mikvah', placeId] })
      queryClient.invalidateQueries({ queryKey: ['places'] })
      toast.success(t('mensMikvah.saved'))
    },
    onError: (e: Error) => {
      toast.error(/too many/.test(e.message) ? t('mensMikvah.tooMany') : t('mensMikvah.failed'))
    },
  }
}

export function useSetMensMikvah(placeId: string) {
  return useMutation({
    mutationFn: async (v: { has: boolean; when?: MensMikvahWhen[]; notes?: string }) => {
      const { error } = await createClient().rpc('set_mens_mikvah', {
        p_place: placeId,
        p_has: v.has,
        p_when: v.when || [],
        p_notes: v.notes?.trim() || null,
      })
      if (error) throw new Error(error.message)
    },
    ...useAfterSave(placeId),
  })
}

export function useSetMikvahFor(placeId: string) {
  return useMutation({
    mutationFn: async (type: MikvahFor) => {
      const { error } = await createClient().rpc('set_mikvah_for', { p_place: placeId, p_type: type })
      if (error) throw new Error(error.message)
    },
    ...useAfterSave(placeId),
  })
}

// ---- Admin: the log of visitor quick edits, with undo ----

export type QuickEdit = {
  id: string
  place_id: string
  user_id: string
  field: 'mens_mikvah' | 'mikvah_type'
  old_value: unknown
  new_value: unknown
  created_at: string
  undone_at: string | null
  place: { id: string; name_en: string | null; name_he: string | null; category: string; address: string } | null
}

export function useQuickEditLog(enabled = true) {
  return useQuery({
    queryKey: ['admin', 'quick-edits'],
    enabled,
    queryFn: async (): Promise<QuickEdit[]> => {
      const { data, error } = await createClient()
        .from('place_quick_edits')
        .select('id,place_id,user_id,field,old_value,new_value,created_at,undone_at,place:places(id,name_en,name_he,category,address)')
        .order('created_at', { ascending: false })
        .limit(300)
      if (error) throw new Error(error.message)
      return (data || []) as unknown as QuickEdit[]
    },
    staleTime: 30 * 1000,
  })
}

export function useUndoQuickEdit() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (editId: string) => {
      const { error } = await createClient().rpc('undo_quick_edit', { p_edit: editId })
      if (error) throw new Error(error.message)
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['admin', 'quick-edits'] })
      queryClient.invalidateQueries({ queryKey: ['places'] })
      queryClient.invalidateQueries({ queryKey: ['mikvah'] })
      toast.success(t('quickEdits.undone'))
    },
    onError: (e: Error) => {
      toast.error(/changed since/.test(e.message) ? t('quickEdits.changedSince') : t('mensMikvah.failed'))
    },
  })
}
