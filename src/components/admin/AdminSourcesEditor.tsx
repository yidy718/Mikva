'use client'

import { useEffect, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ExternalLink, Trash2 } from 'lucide-react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { createClient } from '@/lib/supabase/client'
import { CERTIFIERS } from '@/lib/certifiers'

type Row = { id: string; source: string; url: string | null; seen_at: string; details: Record<string, unknown> | null }
type Curated = { hechsher?: string; hechsher_short?: string; confidence?: string; notes?: string | null; evidence?: unknown[] }

const LABEL: Record<string, string> = {
  curated: 'Our research', osm: 'OpenStreetMap', gov_il: 'Religious Services Ministry', chabad: 'Chabad.org',
  mikvah_org: 'mikvah.org', mikvah_usa: 'Mikvah USA',
}

/**
 * Admin: where this place's kosher / listing info comes from (place_sources). The research row ('curated') drives the
 * green "Certified by" box (confirmed) or the amber "not confirmed" one (likely): fix its link, hechsher, note or
 * confidence here, add one when an agency's own page lists the place, or remove a wrong row. Saved right away.
 */
export function AdminSourcesEditor({ placeId, category }: { placeId: string; category?: string | null }) {
  const qc = useQueryClient()
  const { data: rows = [], refetch } = useQuery({
    queryKey: ['admin-place-sources', placeId],
    queryFn: async (): Promise<Row[]> => {
      const { data, error } = await createClient().from('place_sources')
        .select('id,source,url,seen_at,details').eq('place_id', placeId).order('seen_at')
      if (error) throw error
      return data as Row[]
    },
  })
  const cur = rows.find(r => r.source === 'curated')
  const d = (cur?.details || {}) as Curated
  const [form, setForm] = useState({ hechsher: '', url: '', confidence: 'confirmed', notes: '' })
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    setForm({ hechsher: d.hechsher || '', url: cur?.url || '', confidence: d.confidence || 'confirmed', notes: d.notes || '' })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cur?.id, cur?.seen_at])

  const done = (msg: string) => {
    toast.success(msg)
    refetch()
    qc.invalidateQueries({ queryKey: ['place-sources', placeId] })
    qc.invalidateQueries({ queryKey: ['mikvah-facts', placeId] })
  }

  const save = async () => {
    if (!form.url.startsWith('http')) { toast.error('Link must start with http'); return }
    if (category === 'food' && !form.hechsher.trim()) { toast.error('Name the hechsher'); return }
    setBusy(true)
    const today = new Date().toISOString()
    const evidence = [{ url: form.url, date: today.slice(0, 10), says: 'checked by an admin' },
      ...((d.evidence || []) as unknown[])]
    const details: Curated & Record<string, unknown> = {
      ...(cur?.details || {}), hechsher: form.hechsher.trim(), hechsher_short: form.hechsher.trim(),
      confidence: form.confidence, notes: form.notes.trim() || null, evidence, checked: today.slice(0, 10), review: 'admin',
    }
    const { error } = await createClient().from('place_sources').upsert({
      place_id: placeId, source: 'curated', external_id: `admin:${placeId}`, url: form.url, details, seen_at: today,
    } as never, { onConflict: 'place_id,source' })
    setBusy(false)
    if (error) toast.error(error.message)
    else done('Source saved')
  }

  const remove = async (r: Row) => {
    if (!confirm(`Remove the "${LABEL[r.source] || CERTIFIERS[r.source]?.label || r.source}" source from this place?`)) return
    const { error } = await createClient().from('place_sources').delete().eq('id', r.id)
    if (error) toast.error(error.message)
    else done('Source removed')
  }

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <div>
        <Label>Sources</Label>
        <p className="text-xs text-muted-foreground">
          Where this place&apos;s info comes from. Our research row makes the green box (confirmed) or the amber
          &quot;not confirmed&quot; box (likely).
        </p>
      </div>
      {rows.length === 0 && <p className="text-sm text-muted-foreground">No sources yet.</p>}
      {rows.map(r => (
        <div key={r.id} className="flex items-center gap-2 text-sm">
          <span className="font-medium shrink-0">{LABEL[r.source] || CERTIFIERS[r.source]?.label || r.source}</span>
          {r.source === 'curated' && (
            <span className={`text-xs rounded px-1.5 ${(r.details as Curated)?.confidence === 'likely'
              ? 'bg-amber-100 text-amber-800' : 'bg-green-100 text-green-800'}`}>
              {(r.details as Curated)?.confidence || 'confirmed'}
            </span>
          )}
          {r.url && (
            <a href={r.url} target="_blank" rel="noopener noreferrer" className="text-primary hover:underline truncate min-w-0 inline-flex items-center gap-1">
              <ExternalLink className="h-3.5 w-3.5 shrink-0" /> {new URL(r.url).hostname.replace(/^www\./, '')}
            </a>
          )}
          <span className="text-xs text-muted-foreground shrink-0">{new Date(r.seen_at).toLocaleDateString()}</span>
          <Button type="button" variant="ghost" size="icon" className="ms-auto shrink-0" aria-label="Remove source" onClick={() => remove(r)}>
            <Trash2 className="h-4 w-4" />
          </Button>
        </div>
      ))}

      <div className="space-y-2 border-t pt-3">
        <p className="text-sm font-medium">{cur ? 'Edit our research row' : 'Add a source (e.g. the agency’s own list)'}</p>
        <div className="grid gap-2 sm:grid-cols-2">
          <div>
            <Label htmlFor="src-url" className="text-xs">Link where it is listed</Label>
            <Input id="src-url" placeholder="https://www.vaadpgh.org/kashrus/our-establishments" value={form.url}
                   onChange={e => setForm({ ...form, url: e.target.value })} />
          </div>
          <div>
            <Label htmlFor="src-hechsher" className="text-xs">Hechsher (shown in the box)</Label>
            <Input id="src-hechsher" placeholder="Vaad Harabonim of Greater Pittsburgh" value={form.hechsher}
                   onChange={e => setForm({ ...form, hechsher: e.target.value })} />
          </div>
        </div>
        <div>
          <Label htmlFor="src-notes" className="text-xs">Note shown to visitors (optional)</Label>
          <Input id="src-notes" value={form.notes} onChange={e => setForm({ ...form, notes: e.target.value })} />
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <label className="flex items-center gap-1.5 text-sm">
            <input type="radio" name="src-conf" checked={form.confidence === 'confirmed'}
                   onChange={() => setForm({ ...form, confidence: 'confirmed' })} />
            Confirmed (on the agency&apos;s list / certificate seen)
          </label>
          <label className="flex items-center gap-1.5 text-sm">
            <input type="radio" name="src-conf" checked={form.confidence === 'likely'}
                   onChange={() => setForm({ ...form, confidence: 'likely' })} />
            Likely (not confirmed)
          </label>
          <Button type="button" size="sm" className="ms-auto" onClick={save} disabled={busy}>
            {busy ? 'Saving...' : 'Save source'}
          </Button>
        </div>
      </div>
    </div>
  )
}
