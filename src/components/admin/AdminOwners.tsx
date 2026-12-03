'use client'

import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { Check, X, Undo2, KeyRound, Phone } from 'lucide-react'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { useAdminClaims, usePlaceEdits, useReviewClaim, useUndoEdit, type ClaimWithPlace } from '@/lib/hooks/useClaims'
import type { Json } from '@/lib/supabase/database.types'

const when = (iso: string, locale: string) =>
  new Date(iso).toLocaleString(locale, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })

/** Admin > Owners: requests to manage a place (approve after a call), approved owners, and their edits (undo). */
export function AdminOwners() {
  const { t, i18n } = useTranslation()
  const locale = i18n.language === 'he' ? 'he-IL' : 'en-US'
  const { data: claims = [], isLoading } = useAdminClaims()
  const { data: edits = [] } = usePlaceEdits()
  const review = useReviewClaim()
  const undo = useUndoEdit()
  const pending = claims.filter(c => c.status === 'pending')
  const approved = claims.filter(c => c.status === 'approved')

  const placeLink = (c: { places: ClaimWithPlace['places'] }) => c.places && (
    <Link href={`/map?tab=${c.places.category}&place=${c.places.id}`} className="font-medium hover:underline" dir="auto">
      {c.places.name_en || c.places.name_he}
    </Link>
  )
  const show = (v: Json) => {
    if (v === null || v === '' || (Array.isArray(v) && !v.length)) return t('admin.empty')
    return typeof v === 'string' ? v : JSON.stringify(v)
  }

  if (isLoading) return <p className="text-muted-foreground">{t('common.loading')}</p>
  return (
    <div className="space-y-6">
      <Card>
        <CardHeader className="pb-2"><CardTitle className="text-lg flex items-center gap-2"><KeyRound className="h-5 w-5" /> {t('admin.claimsTitle')}</CardTitle></CardHeader>
        <CardContent className="space-y-3">
          {pending.length === 0 ? <p className="text-sm text-muted-foreground">{t('admin.noClaims')}</p> : pending.map(c => (
            <div key={c.id} className="rounded-lg border p-3 space-y-1 text-sm">
              <p>{placeLink(c)} <span className="text-muted-foreground">· {c.places?.address}</span></p>
              <p><b>{t(`claims.roles.${c.role}`)}</b>{c.contact_name ? `: ${c.contact_name}` : ''}{c.email ? ` · ${c.email}` : ''}</p>
              <p className="flex items-center gap-1"><Phone className="h-3.5 w-3.5" />
                <a href={`tel:${c.phone.replace(/[^\d+]/g, '')}`} className="text-primary" dir="ltr">{c.phone}</a>
                <span className="text-muted-foreground"> · {t('admin.callFirst', { phone: c.phone })}</span>
              </p>
              {c.note && <p className="text-muted-foreground" dir="auto">{c.note}</p>}
              <p className="text-xs text-muted-foreground">{when(c.created_at, locale)}</p>
              <div className="flex gap-2 pt-1">
                <Button size="sm" onClick={() => review.mutate({ id: c.id, status: 'approved' })} disabled={review.isPending}><Check className="h-4 w-4 me-1" /> {t('admin.approve')}</Button>
                <Button size="sm" variant="outline" onClick={() => review.mutate({ id: c.id, status: 'rejected' })} disabled={review.isPending}><X className="h-4 w-4 me-1" /> {t('admin.reject')}</Button>
              </div>
            </div>
          ))}
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2"><CardTitle className="text-lg">{t('admin.editsTitle')}</CardTitle></CardHeader>
        <CardContent className="space-y-3">
          {edits.length === 0 ? <p className="text-sm text-muted-foreground">{t('admin.noEdits')}</p> : edits.map(e => (
            <div key={e.id} className={`rounded-lg border p-3 text-sm space-y-1 ${e.undone_at ? 'opacity-60' : ''}`}>
              <div className="flex items-start justify-between gap-2">
                <p>{placeLink(e)} <span className="text-xs text-muted-foreground">· {when(e.created_at, locale)}</span></p>
                {e.undone_at ? <span className="text-xs text-muted-foreground shrink-0">{t('admin.undone')}</span> : (
                  <Button size="sm" variant="outline" className="shrink-0" onClick={() => undo.mutate(e)} disabled={undo.isPending}>
                    <Undo2 className="h-4 w-4 me-1" /> {t('admin.undo')}
                  </Button>
                )}
              </div>
              <ul className="space-y-0.5">
                {Object.entries(e.changes).map(([k, [before, after]]) => (
                  <li key={k} className="break-words">
                    <span className="font-medium">{k === 'minyanim' ? t('admin.minyanTimes') : k}:</span>{' '}
                    {k === 'minyanim' ? (
                      <span className="text-muted-foreground">{(before as unknown[]).length} → {(after as unknown[]).length}</span>
                    ) : (
                      <><span className="line-through text-muted-foreground" dir="auto">{show(before)}</span> → <span dir="auto">{show(after)}</span></>
                    )}
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2"><CardTitle className="text-lg">{t('admin.approvedTitle')}</CardTitle></CardHeader>
        <CardContent className="space-y-2">
          {approved.length === 0 ? <p className="text-sm text-muted-foreground">{t('admin.noApproved')}</p> : approved.map(c => (
            <div key={c.id} className="flex items-center justify-between gap-2 text-sm border-b last:border-b-0 py-2">
              <span className="min-w-0">
                {placeLink(c)}{' '}
                <span className="text-muted-foreground">· {t(`claims.roles.${c.role}`)}{c.contact_name ? `: ${c.contact_name}` : ''}</span>
              </span>
              <Button size="sm" variant="ghost" className="shrink-0" onClick={() => review.mutate({ id: c.id, status: 'revoked' })} disabled={review.isPending}>{t('admin.revoke')}</Button>
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  )
}
