'use client'

import Link from 'next/link'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Undo2, Droplets, Users, ExternalLink } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { useQuickEditLog, useUndoQuickEdit, type QuickEdit } from '@/lib/hooks/useQuickEdits'
import { mikvahTypeLabelKey } from '@/lib/mikvah-types'

type MensMikvahValue = { has: boolean | null; when?: string[] | null; notes?: string | null } | null

/** Admin > Visitor edits: what logged-in visitors changed right away, newest first, with undo. */
export function AdminQuickEdits({ userEmails }: { userEmails: Record<string, string> }) {
  const { t, i18n } = useTranslation()
  const { data: edits = [], isLoading, error } = useQuickEditLog()
  const undo = useUndoQuickEdit()
  const [showUndone, setShowUndone] = useState(false)

  const describe = (e: QuickEdit, v: unknown): string => {
    if (e.field === 'mikvah_type') return t(mikvahTypeLabelKey(typeof v === 'string' ? v : 'unknown'))
    const m = v as MensMikvahValue
    if (!m || m.has === null || m.has === undefined) return t('quickEdits.notSet')
    if (!m.has) return t('mensMikvah.no')
    const when = (m.when || []).map(w => t(`mensMikvah.whenOpts.${w}`)).join(', ')
    return [t('mensMikvah.yes'), when, m.notes].filter(Boolean).join(' · ')
  }
  const placeName = (e: QuickEdit) =>
    (i18n.language === 'he' ? e.place?.name_he || e.place?.name_en : e.place?.name_en || e.place?.name_he) || e.place_id
  const when = (iso: string) =>
    new Date(iso).toLocaleString(i18n.language === 'he' ? 'he-IL' : 'en-US', { dateStyle: 'medium', timeStyle: 'short' })

  if (isLoading) return <p className="text-sm text-muted-foreground">{t('common.loading')}</p>
  if (error) return <p className="text-sm text-destructive">{(error as Error).message}</p>

  const shown = showUndone ? edits : edits.filter(e => !e.undone_at)
  const undoneCount = edits.length - edits.filter(e => !e.undone_at).length

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">{t('quickEdits.intro')}</p>
        {undoneCount > 0 && (
          <Button variant="ghost" size="sm" onClick={() => setShowUndone(v => !v)}>
            {showUndone ? t('quickEdits.hideUndone') : t('quickEdits.showUndone', { count: undoneCount })}
          </Button>
        )}
      </div>

      {shown.length === 0 ? (
        <p className="text-sm text-muted-foreground py-8 text-center">{t('quickEdits.none')}</p>
      ) : (
        <ul className="divide-y rounded-xl border bg-card">
          {shown.map(e => {
            const Icon = e.field === 'mens_mikvah' ? Droplets : Users
            const tab = e.place?.category === 'shul' ? 'shul' : 'mikvah'
            return (
              <li key={e.id} className={`p-3 sm:p-4 flex flex-col sm:flex-row sm:items-center gap-3 ${e.undone_at ? 'opacity-60' : ''}`}>
                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex items-center gap-2 flex-wrap">
                    <Icon className="h-4 w-4 text-muted-foreground shrink-0" aria-hidden="true" />
                    <span className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                      {t(e.field === 'mens_mikvah' ? 'mensMikvah.title' : 'mikvahFor.label')}
                    </span>
                    <Link
                      href={`/map?tab=${tab}&place=${e.place_id}`}
                      target="_blank"
                      className="font-medium hover:underline inline-flex items-center gap-1"
                      dir="auto"
                    >
                      {placeName(e)} <ExternalLink className="h-3 w-3" aria-hidden="true" />
                    </Link>
                  </div>
                  <p className="text-sm" dir="auto">
                    <span className="text-muted-foreground line-through">{describe(e, e.old_value)}</span>
                    {' → '}
                    <span className="font-medium">{describe(e, e.new_value)}</span>
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {userEmails[e.user_id] || e.user_id.slice(0, 8)} · {when(e.created_at)}
                    {e.undone_at && ` · ${t('quickEdits.undoneAt', { when: when(e.undone_at) })}`}
                  </p>
                </div>
                {!e.undone_at && (
                  <Button
                    variant="outline"
                    size="sm"
                    className="shrink-0 min-h-[40px]"
                    disabled={undo.isPending && undo.variables === e.id}
                    onClick={() => undo.mutate(e.id)}
                  >
                    <Undo2 className="h-4 w-4 me-1.5" aria-hidden="true" /> {t('quickEdits.undo')}
                  </Button>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
