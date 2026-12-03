'use client'

import { useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { Droplets, Pencil } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { useAuth } from '@/lib/hooks/useAuth'
import { MENS_MIKVAH_WHEN, useSetMensMikvah, type MensMikvahWhen } from '@/lib/hooks/useQuickEdits'
import type { Mikvah } from '@/lib/types'

/**
 * A shul's men's mikvah: shown on the shul's window, and filled in by any logged-in visitor
 * (no separate mikvah place: the mikvah is part of the shul).
 */
export function MensMikvahSection({ place }: { place: Mikvah }) {
  const { t } = useTranslation()
  const { user } = useAuth()
  const save = useSetMensMikvah(place.id)
  const [editing, setEditing] = useState(false)
  const [when, setWhen] = useState<MensMikvahWhen[]>([])
  const [notes, setNotes] = useState('')

  const startEdit = () => {
    setWhen((place.mens_mikvah_when || []) as MensMikvahWhen[])
    setNotes(place.mens_mikvah_notes || '')
    setEditing(true)
  }
  const toggle = (w: MensMikvahWhen) => setWhen(prev => (prev.includes(w) ? prev.filter(x => x !== w) : [...prev, w]))
  const loginHref = `/login?redirectTo=${encodeURIComponent(`/map?tab=shul&place=${place.id}`)}`

  const header = (
    <p className="font-medium flex items-center gap-2">
      <Droplets className="h-5 w-5 text-blue-500" aria-hidden="true" />
      {t('mensMikvah.title')}
    </p>
  )

  if (editing) {
    return (
      <section className="rounded-xl border p-4 space-y-3">
        {header}
        <fieldset>
          <legend className="text-sm text-muted-foreground mb-2">{t('mensMikvah.when')}</legend>
          <div className="flex flex-wrap gap-2">
            {MENS_MIKVAH_WHEN.map(w => (
              <button
                key={w}
                type="button"
                aria-pressed={when.includes(w)}
                onClick={() => toggle(w)}
                className={`rounded-full border px-3 min-h-[40px] text-sm ${when.includes(w) ? 'bg-primary text-primary-foreground border-primary' : 'bg-background'}`}
              >
                {t(`mensMikvah.whenOpts.${w}`)}
              </button>
            ))}
          </div>
        </fieldset>
        <div>
          <label htmlFor={`mm-notes-${place.id}`} className="text-sm text-muted-foreground">{t('mensMikvah.notes')}</label>
          <Textarea
            id={`mm-notes-${place.id}`}
            dir="auto"
            value={notes}
            maxLength={300}
            rows={2}
            onChange={e => setNotes(e.target.value)}
            placeholder={t('mensMikvah.notesPlaceholder')}
            className="mt-1"
          />
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            className="min-h-[44px]"
            disabled={save.isPending}
            onClick={() => save.mutate({ has: true, when, notes }, { onSuccess: () => setEditing(false) })}
          >
            {t('mensMikvah.save')}
          </Button>
          <Button variant="outline" className="min-h-[44px]" onClick={() => setEditing(false)}>
            {t('common.cancel')}
          </Button>
          {place.mens_mikvah && (
            <Button
              variant="ghost"
              className="min-h-[44px] text-destructive"
              disabled={save.isPending}
              onClick={() => save.mutate({ has: false }, { onSuccess: () => setEditing(false) })}
            >
              {t('mensMikvah.remove')}
            </Button>
          )}
        </div>
      </section>
    )
  }

  if (place.mens_mikvah) {
    const whenList = place.mens_mikvah_when || []
    return (
      <section className="rounded-xl border border-blue-200 bg-blue-50/60 dark:border-blue-900 dark:bg-blue-950/30 p-4 space-y-2">
        <div className="flex items-start justify-between gap-2">
          {header}
          {user && (
            <Button variant="ghost" size="sm" onClick={startEdit} className="min-h-[40px] shrink-0">
              <Pencil className="h-3.5 w-3.5 me-1.5" aria-hidden="true" /> {t('mensMikvah.edit')}
            </Button>
          )}
        </div>
        <p className="text-sm">{t('mensMikvah.has')}</p>
        {whenList.length > 0 && (
          <div className="flex flex-wrap gap-1.5">
            {whenList.map(w => (
              <span key={w} className="rounded-full bg-background border px-2.5 py-0.5 text-xs">{t(`mensMikvah.whenOpts.${w}`)}</span>
            ))}
          </div>
        )}
        {place.mens_mikvah_notes && <p dir="auto" className="text-sm text-muted-foreground whitespace-pre-line">{place.mens_mikvah_notes}</p>}
      </section>
    )
  }

  // Nobody said yet, or someone said no
  return (
    <section className="rounded-xl border border-dashed p-3 flex flex-wrap items-center gap-x-3 gap-y-2">
      <Droplets className="h-5 w-5 text-muted-foreground shrink-0" aria-hidden="true" />
      <p className="text-sm flex-1 min-w-[10rem]">
        {place.mens_mikvah === false ? t('mensMikvah.hasNot') : t('mensMikvah.ask')}
      </p>
      {!user ? (
        <Button asChild variant="outline" size="sm" className="min-h-[40px]">
          <Link href={loginHref}>{t('mensMikvah.loginToEdit')}</Link>
        </Button>
      ) : place.mens_mikvah === false ? (
        <Button variant="ghost" size="sm" className="min-h-[40px]" onClick={startEdit}>
          {t('mensMikvah.edit')}
        </Button>
      ) : (
        <div className="flex gap-2">
          <Button size="sm" className="min-h-[40px]" onClick={startEdit}>{t('mensMikvah.yes')}</Button>
          <Button
            size="sm"
            variant="outline"
            className="min-h-[40px]"
            disabled={save.isPending}
            onClick={() => save.mutate({ has: false })}
          >
            {t('mensMikvah.no')}
          </Button>
        </div>
      )}
    </section>
  )
}
