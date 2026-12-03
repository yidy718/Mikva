import { useMutation, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { useTranslation } from 'react-i18next'
import { createClient } from '@/lib/supabase/client'

// Small fixes a logged-in visitor makes right away (logged in place_quick_edits, so admins can undo them).

export const MENS_MIKVAH_WHEN = ['weekday_mornings', 'shabbat_morning', 'erev_shabbat', 'erev_yom_tov', 'by_arrangement'] as const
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
