'use client'

import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { ExternalLink } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { createClient } from '@/lib/supabase/client'

type Pair = {
  a_id: string; a_name: string | null; a_name_he: string | null; a_address: string | null; a_phone: string | null
  a_website: string | null; a_source: string | null; a_reviews: number
  b_id: string; b_name: string | null; b_name_he: string | null; b_address: string | null; b_phone: string | null
  b_website: string | null; b_source: string | null; b_reviews: number
  category: string; dist_m: number; lat: number; lng: number
}
type Side = { id: string; name: string | null; he: string | null; address: string | null; phone: string | null
  website: string | null; source: string | null; reviews: number }
const side = (p: Pair, s: 'a' | 'b'): Side => s === 'a'
  ? { id: p.a_id, name: p.a_name, he: p.a_name_he, address: p.a_address, phone: p.a_phone, website: p.a_website, source: p.a_source, reviews: p.a_reviews }
  : { id: p.b_id, name: p.b_name, he: p.b_name_he, address: p.b_address, phone: p.b_phone, website: p.b_website, source: p.b_source, reviews: p.b_reviews }

const GENERATED = /^(shul|synagogue|mikvah)\s*,/i
const host = (w: string) => { try { return new URL(w.startsWith('http') ? w : `https://${w}`).hostname } catch { return w } }
const DISTANCES = [5, 15, 40, 100]
const KINDS = [['', 'All'], ['shul', 'Shuls'], ['food', 'Food'], ['mikvah', 'Mikvahs'], ['kever', 'Kevarim'], ['hachnasat_orchim', 'Hachnasat orchim']] as const

/**
 * Admin > Duplicates: places of the same kind close together (duplicate_candidates), nearest first. For each pair:
 * keep one (merge_places: the other's reviews / favorites / sources move over, it is hidden, never deleted), mark one
 * as inside the other (a counter inside a supermarket), or "not a duplicate" (remembered, the pair stops showing).
 */
export function AdminDuplicates() {
  const qc = useQueryClient()
  const [maxM, setMaxM] = useState(15)
  const [kind, setKind] = useState<string>('')
  const [city, setCity] = useState<{ id: number; label: string } | null>(null)
  const [cityQ, setCityQ] = useState('')
  const { data: cityHits = [] } = useQuery({
    queryKey: ['admin-duplicates-cities', cityQ],
    enabled: cityQ.trim().length >= 2,
    queryFn: async () => {
      const { data } = await createClient().from('areas')
        .select('id, name, admin1, country_code').eq('kind', 'city').ilike('name', `${cityQ.trim()}%`)
        .order('population', { ascending: false }).limit(8)
      return (data || []) as { id: number; name: string; admin1: string | null; country_code: string }[]
    },
  })
  const [busy, setBusy] = useState<string | null>(null)
  const [done, setDone] = useState<Set<string>>(new Set())
  const { data: pairs = [], isLoading, error, refetch } = useQuery({
    queryKey: ['admin-duplicates', maxM, kind, city?.id],
    queryFn: async (): Promise<Pair[]> => {
      const { data, error } = await createClient().rpc('duplicate_candidates' as never,
        { p_max_m: maxM, p_category: kind || null, p_limit: 200, p_city: city?.id ?? null } as never)
      if (error) throw error
      return (data || []) as Pair[]
    },
  })
  const key = (p: Pair) => `${p.a_id}:${p.b_id}`
  const shown = pairs.filter(p => !done.has(key(p)))

  const act = async (p: Pair, what: () => PromiseLike<{ error: { message: string } | null }>, msg: string) => {
    setBusy(key(p))
    const { error } = await what()
    setBusy(null)
    if (error) { toast.error(error.message); return }
    toast.success(msg)
    setDone(prev => new Set(prev).add(key(p)))
    qc.invalidateQueries({ queryKey: ['places'] })
  }
  const sb = () => createClient()
  const keep = (p: Pair, k: Side, d: Side) =>
    act(p, () => sb().rpc('merge_places' as never, { p_keep: k.id, p_dup: d.id } as never), `Kept "${k.name || k.he}"`)
  const inside = (p: Pair, child: Side, parent: Side) =>
    act(p, () => sb().from('places').update({ inside_place_id: parent.id } as never).eq('id', child.id),
      `"${child.name || child.he}" is inside "${parent.name || parent.he}"`)
  const notDup = (p: Pair) =>
    act(p, () => sb().from('place_not_duplicates')
      .insert({ a: p.a_id < p.b_id ? p.a_id : p.b_id, b: p.a_id < p.b_id ? p.b_id : p.a_id } as never), 'Marked as two different places')

  const card = (s: Side) => (
    <div className="min-w-0 flex-1 rounded-md border p-2 text-sm space-y-0.5">
      <p className={`font-medium break-words ${GENERATED.test(s.name || '') ? 'text-muted-foreground italic' : ''}`} dir="auto">
        {s.name || s.he || '(no name)'}
      </p>
      {s.he && s.name && <p className="text-xs break-words" dir="auto">{s.he}</p>}
      <p className="text-xs text-muted-foreground break-words" dir="auto">{s.address || 'no address'}</p>
      <p className="text-xs text-muted-foreground">
        {[s.phone, s.website && host(s.website),
          s.source || 'by hand', s.reviews ? `${s.reviews} review${s.reviews > 1 ? 's' : ''}` : null].filter(Boolean).join(' · ')}
      </p>
    </div>
  )

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="text-muted-foreground">Within</span>
        {DISTANCES.map(d => (
          <Button key={d} size="sm" variant={maxM === d ? 'default' : 'outline'} onClick={() => setMaxM(d)}>{d} m</Button>
        ))}
        <span className="text-muted-foreground ms-2">Kind</span>
        {KINDS.map(([k, label]) => (
          <Button key={k} size="sm" variant={kind === k ? 'default' : 'outline'} onClick={() => setKind(k)}>{label}</Button>
        ))}
        <Button size="sm" variant="ghost" onClick={() => { setDone(new Set()); refetch() }}>Refresh</Button>
      </div>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="text-muted-foreground">City</span>
        {city ? (
          <Button size="sm" variant="secondary" onClick={() => { setCity(null); setCityQ('') }}>{city.label} ✕</Button>
        ) : (
          <>
            <input value={cityQ} onChange={e => setCityQ(e.target.value)} placeholder="Everywhere (type a city)"
                   className="h-8 w-56 rounded-md border bg-background px-2 text-sm" dir="auto" />
            {cityHits.map(c => {
              const label = [c.name, c.admin1, c.country_code].filter(Boolean).join(', ')
              return <Button key={c.id} size="sm" variant="outline" onClick={() => setCity({ id: c.id, label })}>{label}</Button>
            })}
          </>
        )}
      </div>
      <p className="text-sm text-muted-foreground">
        {isLoading ? 'Looking...' : error ? `Could not load: ${(error as Error).message}` :
          `${shown.length} pair${shown.length === 1 ? '' : 's'}${pairs.length >= 200 ? ' (first 200, nearest first)' : ''}. ` +
          'Grey italic names were made up by the importer ("Shul, <area>"). Merging hides the other place, it is not deleted.'}
      </p>
      {shown.map(p => {
        const a = side(p, 'a'), b = side(p, 'b'), k = key(p), off = busy !== null
        return (
          <div key={k} className="rounded-lg border p-3 space-y-2">
            <div className="flex items-center justify-between text-xs text-muted-foreground">
              <span>{p.category} · {p.dist_m} m apart</span>
              <a href={`/map?tab=${p.category === 'mikvah' ? '' : p.category}&place=${p.a_id}`} target="_blank" rel="noopener noreferrer"
                 className="inline-flex items-center gap-1 text-primary hover:underline">
                <ExternalLink className="h-3 w-3" /> map
              </a>
            </div>
            <div className="flex flex-col sm:flex-row gap-2">{card(a)}{card(b)}</div>
            <div className="flex flex-wrap gap-1.5">
              <Button size="sm" disabled={off} onClick={() => keep(p, a, b)}>Same place: keep left</Button>
              <Button size="sm" disabled={off} onClick={() => keep(p, b, a)}>Same place: keep right</Button>
              <Button size="sm" variant="outline" disabled={off} onClick={() => inside(p, b, a)}>Right is inside left</Button>
              <Button size="sm" variant="outline" disabled={off} onClick={() => inside(p, a, b)}>Left is inside right</Button>
              <Button size="sm" variant="ghost" disabled={off} onClick={() => notDup(p)}>Two different places</Button>
            </div>
          </div>
        )
      })}
    </div>
  )
}
