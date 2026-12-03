'use client'

import { useEffect, useRef, useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { createClient } from '@/lib/supabase/client'
import { useAuth } from '@/lib/hooks/useAuth'
import { MinyanEditor, toDrafts, toSchedule, draftsValid, type MinyanDraft } from './MinyanEditor'
import type { Minyan } from '@/lib/supabase/database.types'
import type { Mikvah } from '@/lib/types'

/** Add or change a shul's minyan times. Admins save directly; everyone else sends a suggestion for review. */
export function MinyanSuggestDialog({ place, current, open, onClose }: {
  place: Mikvah
  current: Minyan[]
  open: boolean
  onClose: () => void
}) {
  const { t } = useTranslation()
  const { user, isAdmin } = useAuth()
  const queryClient = useQueryClient()
  const [drafts, setDrafts] = useState<MinyanDraft[]>([])
  const [note, setNote] = useState('')
  const [saving, setSaving] = useState(false)

  const currentRef = useRef(current)
  currentRef.current = current
  useEffect(() => {
    if (open) { setDrafts(toDrafts(currentRef.current)); setNote('') }
  }, [open])

  const save = async () => {
    if (!draftsValid(drafts)) { toast.error(t('minyan.fixRows')); return }
    setSaving(true)
    const supabase = createClient()
    const schedule = toSchedule(drafts)
    const { error } = isAdmin
      ? await supabase.rpc('replace_minyanim', { p_place: place.id, p_schedule: schedule })
      : await supabase.from('minyan_suggestions').insert({ place_id: place.id, schedule, note: note.trim() || null })
    setSaving(false)
    if (error) { toast.error(`${t('minyan.saveFailed')}: ${error.message}`); return }
    if (isAdmin) {
      queryClient.invalidateQueries({ queryKey: ['minyanim', place.id] })
      toast.success(t('minyan.saved'))
    } else {
      toast.success(t('minyan.sent'), { description: t('minyan.sentDesc') })
    }
    onClose()
  }

  return (
    <Dialog open={open} onOpenChange={o => !o && onClose()}>
      <DialogContent className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle dir="auto">{t('minyan.title')}: {place.name_en || place.name_he}</DialogTitle>
          <DialogDescription>{isAdmin ? t('minyan.adminDesc') : t('minyan.userDesc')}</DialogDescription>
        </DialogHeader>
        {!user ? (
          <div className="py-6 text-center space-y-3">
            <p>{t('minyan.loginFirst')}</p>
            <Button asChild><Link href="/login">{t('nav.login')}</Link></Button>
          </div>
        ) : (
          <>
            <MinyanEditor value={drafts} onChange={setDrafts} />
            {!isAdmin && (
              <Textarea placeholder={t('minyan.notePlaceholder')} value={note} onChange={e => setNote(e.target.value)} rows={2} />
            )}
            <DialogFooter>
              <Button variant="outline" onClick={onClose}>{t('common.cancel')}</Button>
              <Button onClick={save} disabled={saving}>{isAdmin ? t('minyan.save') : t('minyan.send')}</Button>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  )
}
