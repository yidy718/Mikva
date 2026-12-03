'use client'

import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'
import { Pencil, Trash2, Search, Users } from 'lucide-react'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { createClient } from '@/lib/supabase/client'
import { geocodingService, type GeocodingResult } from '@/lib/geocoding'
import type { CommunityLink } from '@/components/places/CommunityLinks'

const KINDS = ['whatsapp', 'telegram', 'facebook', 'website', 'other'] as const
type Form = {
  id?: string; name: string; url: string; kind: CommunityLink['kind']; area_name: string
  latitude: number | null; longitude: number | null; radius_km: number; note: string
  show_from: string; show_until: string; active: boolean
}
const EMPTY: Form = { name: '', url: '', kind: 'whatsapp', area_name: '', latitude: null, longitude: null, radius_km: 30, note: '', show_from: '', show_until: '', active: true }

/** Admin > Groups: WhatsApp / Telegram / ... groups for an area, optionally only between two dates (holiday groups). */
export function AdminGroups() {
  const { t } = useTranslation()
  const queryClient = useQueryClient()
  const [form, setForm] = useState<Form>(EMPTY)
  const [areaQuery, setAreaQuery] = useState('')
  const [areaResults, setAreaResults] = useState<GeocodingResult[]>([])

  const { data: links = [] } = useQuery({
    queryKey: ['admin', 'groups'],
    queryFn: async (): Promise<CommunityLink[]> => {
      const { data, error } = await createClient().from('community_links').select('*').order('area_name').order('name')
      if (error) throw error
      return (data || []) as CommunityLink[]
    },
  })

  const done = () => {
    queryClient.invalidateQueries({ queryKey: ['admin', 'groups'] })
    queryClient.invalidateQueries({ queryKey: ['links-near'] })
  }
  const save = useMutation({
    mutationFn: async (f: Form) => {
      if (f.latitude === null || f.longitude === null) throw new Error(t('groups.pickArea'))
      const row = {
        name: f.name.trim(), url: f.url.trim(), kind: f.kind, area_name: f.area_name.trim() || null,
        latitude: f.latitude, longitude: f.longitude, radius_km: f.radius_km, note: f.note.trim() || null,
        show_from: f.show_from || null, show_until: f.show_until || null, active: f.active,
      }
      const supabase = createClient()
      const { error } = f.id
        ? await supabase.from('community_links').update(row).eq('id', f.id)
        : await supabase.from('community_links').insert(row)
      if (error) throw new Error(error.code === '23514' ? t('groups.badLink') : error.message)
    },
    onSuccess: () => { done(); setForm(EMPTY); setAreaQuery(''); toast.success(t('groups.saved')) },
    onError: (e: Error) => toast.error(e.message),
  })
  const remove = useMutation({
    mutationFn: async (id: string) => {
      const { error } = await createClient().from('community_links').delete().eq('id', id)
      if (error) throw error
    },
    onSuccess: done,
    onError: (e: Error) => toast.error(e.message),
  })

  const findArea = async () => {
    if (areaQuery.trim().length < 2) return
    setAreaResults(await geocodingService.searchAddress(areaQuery.trim(), { limit: 5 }))
  }
  const edit = (l: CommunityLink) => {
    setForm({ ...EMPTY, ...l, area_name: l.area_name || '', note: l.note || '', show_from: l.show_from || '', show_until: l.show_until || '' })
    setAreaQuery(l.area_name || '')
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }
  const urlOk = /^https:\/\/\S+$/.test(form.url.trim())
  const today = new Date().toISOString().slice(0, 10)

  return (
    <div className="space-y-6">
      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-lg">{form.id ? t('groups.edit') : t('groups.add')}</CardTitle>
          <p className="text-sm text-muted-foreground">{t('groups.intro')}</p>
        </CardHeader>
        <CardContent className="space-y-3">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <Label htmlFor="g-name">{t('groups.name')} *</Label>
              <Input id="g-name" value={form.name} onChange={e => setForm({ ...form, name: e.target.value })} maxLength={120} />
            </div>
            <div>
              <Label>{t('groups.kind')}</Label>
              <Select value={form.kind} onValueChange={v => setForm({ ...form, kind: v as Form['kind'] })}>
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>{KINDS.map(k => <SelectItem key={k} value={k}>{t(`groups.kinds.${k}`)}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
          <div>
            <Label htmlFor="g-url">{t('groups.link')} *</Label>
            <Input id="g-url" dir="ltr" type="url" placeholder="https://chat.whatsapp.com/..." value={form.url} onChange={e => setForm({ ...form, url: e.target.value })} />
            {form.url && !urlOk && <p className="text-xs text-destructive mt-1">{t('groups.badLink')}</p>}
          </div>
          <div>
            <Label htmlFor="g-area">{t('groups.area')} *</Label>
            <div className="flex gap-2">
              <Input id="g-area" value={areaQuery} onChange={e => setAreaQuery(e.target.value)}
                onKeyDown={e => { if (e.key === 'Enter') { e.preventDefault(); findArea() } }} placeholder={t('groups.areaHint')} />
              <Button type="button" variant="outline" onClick={findArea}><Search className="h-4 w-4" /></Button>
            </div>
            {areaResults.length > 0 && (
              <ul className="mt-1 rounded-md border divide-y">
                {areaResults.map(r => (
                  <li key={r.id}>
                    <button type="button" className="w-full text-start px-3 py-2 text-sm hover:bg-muted" onClick={() => {
                      setForm({ ...form, area_name: r.place_name.split(',')[0], latitude: r.center[1], longitude: r.center[0] })
                      setAreaQuery(r.place_name); setAreaResults([])
                    }}>{r.place_name}</button>
                  </li>
                ))}
              </ul>
            )}
            {form.latitude !== null && <p className="text-xs text-muted-foreground mt-1">{t('groups.areaSet', { name: form.area_name })}</p>}
          </div>
          <div className="grid grid-cols-3 gap-3">
            <div>
              <Label htmlFor="g-radius">{t('groups.radius')}</Label>
              <Input id="g-radius" type="number" min={1} max={500} value={form.radius_km} onChange={e => setForm({ ...form, radius_km: Math.min(500, Math.max(1, parseInt(e.target.value) || 1)) })} />
            </div>
            <div>
              <Label htmlFor="g-from">{t('groups.from')}</Label>
              <Input id="g-from" type="date" value={form.show_from} onChange={e => setForm({ ...form, show_from: e.target.value })} />
            </div>
            <div>
              <Label htmlFor="g-until">{t('groups.until')}</Label>
              <Input id="g-until" type="date" value={form.show_until} onChange={e => setForm({ ...form, show_until: e.target.value })} />
            </div>
          </div>
          <p className="text-xs text-muted-foreground">{t('groups.datesHint')}</p>
          <div>
            <Label htmlFor="g-note">{t('groups.note')}</Label>
            <Input id="g-note" value={form.note} onChange={e => setForm({ ...form, note: e.target.value })} maxLength={500} placeholder={t('groups.noteHint')} />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" className="h-4 w-4 accent-primary" checked={form.active} onChange={e => setForm({ ...form, active: e.target.checked })} />
            {t('groups.active')}
          </label>
          <div className="flex gap-2">
            <Button onClick={() => save.mutate(form)} disabled={save.isPending || !form.name.trim() || !urlOk || form.latitude === null}>{t('groups.save')}</Button>
            {form.id && <Button variant="outline" onClick={() => { setForm(EMPTY); setAreaQuery('') }}>{t('claims.cancel')}</Button>}
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2"><CardTitle className="text-lg flex items-center gap-2"><Users className="h-5 w-5" /> {t('groups.list')}</CardTitle></CardHeader>
        <CardContent>
          {links.length === 0 ? <p className="text-sm text-muted-foreground">{t('groups.none')}</p> : (
            <ul className="divide-y">
              {links.map(l => {
                const showing = l.active && (!l.show_from || l.show_from <= today) && (!l.show_until || l.show_until >= today)
                return (
                  <li key={l.id} className="py-2 flex items-start justify-between gap-2 text-sm">
                    <span className="min-w-0">
                      <span className="font-medium" dir="auto">{l.name}</span>
                      <span className="text-muted-foreground"> · {l.area_name} ({l.radius_km} km)</span>
                      {(l.show_from || l.show_until) && <span className="block text-xs text-muted-foreground">{l.show_from || '…'} → {l.show_until || '…'}</span>}
                      <span className={`block text-xs ${showing ? 'text-green-700 dark:text-green-400' : 'text-muted-foreground'}`}>{showing ? t('groups.showing') : t('groups.hidden')}</span>
                    </span>
                    <span className="flex shrink-0">
                      <Button size="icon" variant="ghost" aria-label={t('groups.edit')} onClick={() => edit(l)}><Pencil className="h-4 w-4" /></Button>
                      <Button size="icon" variant="ghost" aria-label={t('groups.delete')} onClick={() => { if (confirm(t('groups.confirmDelete'))) remove.mutate(l.id) }}><Trash2 className="h-4 w-4" /></Button>
                    </span>
                  </li>
                )
              })}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  )
}
