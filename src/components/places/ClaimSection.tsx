'use client'

import { useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { KeyRound, Pencil, Clock } from 'lucide-react'
import { toast } from 'sonner'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { useAuth } from '@/lib/hooks/useAuth'
import { CLAIM_ROLES, useMyClaim, useSubmitClaim, type ClaimRole } from '@/lib/hooks/useClaims'
import type { Mikvah } from '@/lib/types'

/**
 * Bottom of a place window, for everyone but admins: "I run this place" (ask to manage it), the request's
 * status, or, once approved, an Edit button (onEdit opens the owner's edit dialog).
 */
export function ClaimSection({ place, onEdit }: { place: Mikvah; onEdit: () => void }) {
  const { t } = useTranslation()
  const { user, isAdmin } = useAuth()
  const { data: claim, isLoading } = useMyClaim(place.id)
  const submit = useSubmitClaim()
  const [open, setOpen] = useState(false)
  const [role, setRole] = useState<ClaimRole>(place.category === 'shul' ? 'gabbai' : 'owner')
  const [contactName, setContactName] = useState('')
  const [phone, setPhone] = useState('')
  const [note, setNote] = useState('')

  if (isAdmin) return null
  if (!user) {
    const back = typeof window !== 'undefined' ? `${window.location.pathname}${window.location.search}` : '/map'
    return (
      <Link href={`/login?redirectTo=${encodeURIComponent(back)}`} className="inline-flex items-center gap-1.5 text-xs text-muted-foreground hover:text-foreground">
        <KeyRound className="h-3.5 w-3.5" /> {t('claims.loginFirst')}
      </Link>
    )
  }
  if (isLoading) return null

  if (claim?.status === 'approved') {
    return (
      <div className="flex items-center justify-between gap-2 rounded-lg border border-primary/30 bg-primary/5 px-3 py-2">
        <span className="text-sm flex items-center gap-1.5"><KeyRound className="h-4 w-4 text-primary" /> {t('claims.youManage')}</span>
        <Button size="sm" onClick={onEdit}><Pencil className="h-3.5 w-3.5 me-1" /> {t('claims.editMine')}</Button>
      </div>
    )
  }
  if (claim?.status === 'pending') {
    return <p className="text-xs text-muted-foreground flex items-center gap-1.5"><Clock className="h-3.5 w-3.5" /> {t('claims.pending')}</p>
  }
  if (claim) return <p className="text-xs text-muted-foreground">{t('claims.rejected')}</p>

  const send = () => submit.mutate(
    { placeId: place.id, role, contactName, phone, note },
    { onSuccess: () => { setOpen(false); toast.success(t('claims.sent')) } },
  )

  return (
    <>
      <button type="button" onClick={() => setOpen(true)} className="inline-flex items-center gap-1.5 text-xs text-muted-foreground hover:text-foreground">
        <KeyRound className="h-3.5 w-3.5" /> {t('claims.iRun')}
      </button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-w-md max-h-[90vh] overflow-y-auto">
          <DialogHeader>
            <DialogTitle dir="auto">{t('claims.title', { name: place.name_en || place.name_he })}</DialogTitle>
            <DialogDescription>{t('claims.intro')}</DialogDescription>
          </DialogHeader>
          <div className="space-y-3">
            <div>
              <Label>{t('claims.role')}</Label>
              <Select value={role} onValueChange={v => setRole(v as ClaimRole)}>
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>
                  {CLAIM_ROLES.map(r => <SelectItem key={r} value={r}>{t(`claims.roles.${r}`)}</SelectItem>)}
                </SelectContent>
              </Select>
            </div>
            <div>
              <Label htmlFor="claim-name">{t('claims.name')}</Label>
              <Input id="claim-name" value={contactName} onChange={e => setContactName(e.target.value)} maxLength={120} autoComplete="name" />
            </div>
            <div>
              <Label htmlFor="claim-phone">{t('claims.phone')} *</Label>
              <Input id="claim-phone" type="tel" dir="ltr" value={phone} onChange={e => setPhone(e.target.value)} maxLength={40} autoComplete="tel" />
            </div>
            <div>
              <Label htmlFor="claim-note">{t('claims.note')}</Label>
              <Textarea id="claim-note" rows={2} value={note} onChange={e => setNote(e.target.value)} maxLength={1000} />
            </div>
          </div>
          <DialogFooter className="flex-row gap-2 sm:justify-end">
            <Button variant="outline" onClick={() => setOpen(false)}>{t('claims.cancel')}</Button>
            <Button onClick={send} disabled={phone.trim().length < 5 || submit.isPending}>{t('claims.send')}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  )
}
