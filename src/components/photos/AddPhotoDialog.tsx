'use client'

import { useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { X } from 'lucide-react'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { createClient } from '@/lib/supabase/client'
import { useAuth } from '@/lib/hooks/useAuth'
import { resizeImage } from '@/lib/images'
import type { Mikvah } from '@/lib/types'

/** A visitor sends building photos; they wait in Admin > Suggestions until approved. */
export function AddPhotoDialog({ place, open, onClose }: { place: Mikvah; open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  const { user } = useAuth()
  const [files, setFiles] = useState<File[]>([])
  const [sending, setSending] = useState(false)

  const close = () => { setFiles([]); onClose() }

  const send = async () => {
    if (!user || files.length === 0) return
    setSending(true)
    try {
      const supabase = createClient()
      const urls: string[] = []
      for (const f of files) {
        const blob = await resizeImage(f)
        const path = `${user.id}/${Date.now()}-${Math.random().toString(36).slice(2, 8)}.jpg`
        const { data, error } = await supabase.storage.from('mikvah-photos').upload(path, blob, { contentType: blob.type || 'image/jpeg' })
        if (error) throw error
        urls.push(supabase.storage.from('mikvah-photos').getPublicUrl(data.path).data.publicUrl)
      }
      const res = await fetch('/api/corrections', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ mikvah_id: place.id, type: 'missing_info', field: 'photos', suggested_value: 'Photo of the building', photo_urls: urls }),
      })
      if (!res.ok) throw new Error(await res.text())
      toast.success(t('photos.sent'), { description: t('photos.sentDesc') })
      close()
    } catch (e) {
      console.error('Photo upload failed', e)
      toast.error(t('photos.failed'))
    } finally {
      setSending(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={o => !o && close()}>
      <DialogContent className="max-w-md">
        <DialogHeader>
          <DialogTitle dir="auto">{t('photos.title')}: {place.name_en || place.name_he}</DialogTitle>
          <DialogDescription>{t('photos.desc')}</DialogDescription>
        </DialogHeader>
        {!user ? (
          <div className="py-4 text-center space-y-3">
            <p>{t('photos.loginFirst')}</p>
            <Button asChild><Link href="/login">{t('nav.login')}</Link></Button>
          </div>
        ) : (
          <>
            <Input type="file" accept="image/*" multiple disabled={files.length >= 5}
              onChange={e => { if (e.target.files) setFiles([...files, ...Array.from(e.target.files)].slice(0, 5)); e.target.value = '' }} />
            {files.length > 0 && (
              <div className="grid grid-cols-3 gap-2">
                {files.map((f, i) => (
                  <div key={i} className="relative aspect-square">
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    <img src={URL.createObjectURL(f)} alt="" className="w-full h-full object-cover rounded-md" />
                    <button type="button" aria-label={t('minyan.remove')} onClick={() => setFiles(files.filter((_, j) => j !== i))}
                      className="absolute top-1 end-1 rounded-full bg-black/60 text-white p-1"><X className="h-3 w-3" /></button>
                  </div>
                ))}
              </div>
            )}
            <DialogFooter>
              <Button variant="outline" onClick={close}>{t('common.cancel')}</Button>
              <Button onClick={send} disabled={sending || files.length === 0}>{sending ? t('submit.submitting') : t('photos.send')}</Button>
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  )
}
