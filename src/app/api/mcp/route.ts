// MCP server: lets AI assistants (Claude, ChatGPT, ...) look things up in the map: mikvahs, kosher food, shuls,
// kivrei tzadikim, hachnasat orchim. Read-only, public data only (the anon key, so row-level security shows exactly
// what the website shows). Endpoint: /api/mcp (streamable HTTP).
import { createMcpHandler } from 'mcp-handler'
import { createClient } from '@supabase/supabase-js'
import { z } from 'zod'

// links in answers always point at the public site (NEXT_PUBLIC_APP_URL is localhost in development)
const SITE = (process.env.MCP_PUBLIC_SITE_URL || 'https://mikva.yidy.dev').replace(/\/$/, '')
const KINDS = ['mikvah', 'food', 'shul', 'kever', 'hachnasat_orchim'] as const
type Kind = (typeof KINDS)[number]

const db = () =>
  createClient(process.env.NEXT_PUBLIC_SUPABASE_URL!, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, {
    auth: { persistSession: false, autoRefreshToken: false },
  })

const MIKVAH_FOR: Record<string, string> = {
  women_only: 'women', men_only: 'men', separate_hours: 'women and men (separate times)',
  family: 'family', unknown: 'not known',
}
const KIND_LABEL: Record<Kind, string> = {
  mikvah: 'mikvah', food: 'kosher food', shul: 'shul', kever: 'kever (grave of a tzadik)',
  hachnasat_orchim: 'hachnasat orchim (meals / lodging for visitors)',
}
const NOTE = 'Community-sourced data: hours and details change, so call ahead. Each place has a link to see it on the map.'

type Row = Record<string, unknown> & { id: string; category: string }

function hoursText(h: unknown): string | null {
  if (!h) return null
  if (typeof h === 'string') return h.trim() || null
  if (typeof h === 'object' && Object.keys(h as object).length) return JSON.stringify(h)
  return null
}

async function hechsherNames(ids: string[]): Promise<Map<string, string>> {
  const m = new Map<string, string>()
  if (!ids.length) return m
  const { data } = await db().from('hechshers').select('id,name,short_name').in('id', ids)
  for (const h of data ?? []) m.set(h.id, h.short_name ? `${h.short_name} (${h.name})` : h.name)
  return m
}

async function describe(rows: Row[]) {
  const hs = await hechsherNames([...new Set(rows.flatMap((r) => (r.hechsher_ids as string[] | null) ?? []))])
  return rows.map((r) => {
    const out: Record<string, unknown> = {
      id: r.id,
      kind: KIND_LABEL[r.category as Kind] ?? r.category,
      name: r.name_en || r.name_he,
      ...(r.name_he && r.name_en ? { name_he: r.name_he } : {}),
      address: r.address ?? null,
    }
    if (typeof r.distance_m === 'number') out.distance_km = Math.round((r.distance_m as number) / 100) / 10
    if (r.category === 'mikvah') out.for = MIKVAH_FOR[(r.mikvah_type as string) ?? 'unknown'] ?? 'not known'
    if (r.category === 'food') {
      if ((r.food_types as string[])?.length) out.food_types = r.food_types
      if (r.meat_dairy) out.meat_dairy = r.meat_dairy
      if ((r.kosher_tags as string[])?.length) out.kosher_tags = r.kosher_tags
      const h = ((r.hechsher_ids as string[]) ?? []).map((i) => hs.get(i)).filter(Boolean)
      out.hechsher = h.length ? h : (r.hechsher_other as string) || 'not known'
      if (r.shabbat_meals) out.shabbat_meals = r.shabbat_meals
    }
    if (r.category === 'shul') {
      if (r.nusach) out.nusach = r.nusach
      if (r.mens_mikvah) {
        out.for = "men (the shul's men's mikvah)"
        out.mens_mikvah = { when: r.mens_mikvah_when, notes: r.mens_mikvah_notes ?? undefined }
      }
    }
    if (r.category === 'kever' && r.yahrzeit) out.yahrzeit = r.yahrzeit
    if (r.category === 'hachnasat_orchim' && r.ho_type) out.offers = r.ho_type
    const hours = hoursText(r.hours_of_operation)
    if (hours) out.hours = hours
    if (r.phone) out.phone = r.phone
    if (r.website) out.website = r.website
    out.map_link = `${SITE}/map?place=${r.id}`
    return out
  })
}

async function geocode(q: string): Promise<{ lat: number; lng: number; label: string } | null> {
  const token = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
  if (!token) return null
  const url = `https://api.mapbox.com/geocoding/v5/mapbox.places/${encodeURIComponent(q)}.json?limit=1&access_token=${token}`
  const res = await fetch(url, { signal: AbortSignal.timeout(8000) })
  if (!res.ok) return null
  const f = (await res.json())?.features?.[0]
  return f ? { lng: f.center[0], lat: f.center[1], label: f.place_name } : null
}

const json = (v: unknown) => ({ content: [{ type: 'text' as const, text: JSON.stringify(v, null, 1) }] })
const fail = (msg: string) => ({ content: [{ type: 'text' as const, text: msg }], isError: true })

const handler = createMcpHandler(
  (server) => {
    server.registerTool(
      'find_places_near',
      {
        title: 'Find Jewish places near a location',
        description:
          'Mikvahs, kosher food, shuls, kivrei tzadikim and hachnasat orchim near a place, nearest first. ' +
          'Give either `near` (an address, town or landmark) or latitude + longitude. ' +
          'For mikvahs, `mikvah_for` filters by who may use it; "men" also returns shuls that have a men\'s mikvah.',
        inputSchema: {
          near: z.string().min(2).max(200).optional().describe('Address, town or landmark, e.g. "Lakewood, NJ"'),
          latitude: z.number().min(-90).max(90).optional(),
          longitude: z.number().min(-180).max(180).optional(),
          kind: z.enum(KINDS).optional().describe('What to look for; leave out for everything'),
          mikvah_for: z.enum(['women', 'men']).optional().describe('Only for kind "mikvah"'),
          radius_km: z.number().min(0.1).max(30).default(10).describe('Up to 30 km'),
          limit: z.number().int().min(1).max(30).default(10),
        },
      },
      async ({ near, latitude, longitude, kind, mikvah_for, radius_km, limit }) => {
        let lat = latitude, lng = longitude, where: string | undefined
        if (lat === undefined || lng === undefined) {
          if (!near) return fail('Give `near` (an address or town) or both latitude and longitude.')
          const g = await geocode(near)
          if (!g) return fail(`Could not find "${near}". Try a fuller address or give coordinates.`)
          lat = g.lat; lng = g.lng; where = g.label
        }
        const radius = Math.round(radius_km * 1000)
        const rpc = async (category: string | null) => {
          const { data, error } = await db().rpc('nearby_places', { p_lat: lat, p_lng: lng, p_radius_m: radius, p_category: category })
          if (error) throw new Error(error.message)
          return (data ?? []) as Row[]
        }
        let rows: Row[]
        try {
          if (kind === 'mikvah' && mikvah_for === 'men') {
            const [mik, shuls] = await Promise.all([rpc('mikvah'), rpc('shul')])
            const ids = shuls.map((s) => s.id)
            const withMen = new Map<string, Row>()
            if (ids.length) {
              const { data } = await db().from('places').select('id,mens_mikvah,mens_mikvah_when,mens_mikvah_notes').in('id', ids).eq('mens_mikvah', true)
              for (const d of data ?? []) withMen.set(d.id, d as unknown as Row)
            }
            rows = [
              ...mik.filter((m) => m.mikvah_type === 'men_only' || m.mikvah_type === 'separate_hours'),
              ...shuls.filter((s) => withMen.has(s.id)).map((s) => ({ ...s, ...withMen.get(s.id) })),
            ].sort((a, b) => (a.distance_m as number) - (b.distance_m as number))
          } else {
            rows = await rpc(kind ?? null)
            if (kind === 'mikvah' && mikvah_for === 'women')
              rows = rows.filter((m) => m.mikvah_type === 'women_only' || m.mikvah_type === 'separate_hours')
          }
        } catch (e) {
          return fail(`Lookup failed: ${(e as Error).message}`)
        }
        return json({
          searched_near: where ?? { latitude: lat, longitude: lng },
          radius_km, found: rows.length, showing: Math.min(rows.length, limit),
          places: await describe(rows.slice(0, limit)),
          note: NOTE,
        })
      },
    )

    server.registerTool(
      'search_places',
      {
        title: 'Search places by name',
        description: 'Find mikvahs, kosher restaurants, shuls, kevarim or hachnasat orchim by name (English or Hebrew), optionally only of one kind or in one town.',
        inputSchema: {
          query: z.string().min(2).max(100).describe('Part of the name, e.g. "Mikvah Israel" or "Rabbi Nachman"'),
          kind: z.enum(KINDS).optional(),
          town: z.string().min(2).max(100).optional().describe('Only places whose address contains this'),
          limit: z.number().int().min(1).max(30).default(10),
        },
      },
      async ({ query, kind, town, limit }) => {
        const q = query.replace(/[%_,()]/g, ' ').trim()
        let req = db().from('places')
          .select('id,category,name_en,name_he,address,phone,website,mikvah_type,food_types,meat_dairy,kosher_tags,hechsher_ids,hechsher_other,nusach,mens_mikvah,mens_mikvah_when,mens_mikvah_notes,yahrzeit,ho_type,hours_of_operation,shabbat_meals')
          .eq('status', 'approved')
          .or(`name_en.ilike.%${q}%,name_he.ilike.%${q}%`)
          .limit(limit)
        if (kind) req = req.eq('category', kind)
        if (town) req = req.ilike('address', `%${town.replace(/[%_]/g, ' ')}%`)
        const { data, error } = await req
        if (error) return fail(`Lookup failed: ${error.message}`)
        return json({ found: data?.length ?? 0, places: await describe((data ?? []) as Row[]), note: NOTE })
      },
    )

    server.registerTool(
      'get_place',
      {
        title: 'Details of one place',
        description: 'Everything known about one place (by the id from find_places_near or search_places): hours, phone, who a mikvah is for, hechsher, minyan times for a shul, and where the information came from.',
        inputSchema: { id: z.string().uuid() },
      },
      async ({ id }) => {
        const c = db()
        const { data: p, error } = await c.from('places').select('*').eq('id', id).eq('status', 'approved').maybeSingle()
        if (error) return fail(`Lookup failed: ${error.message}`)
        if (!p) return fail('No such place (or it is not public).')
        const [place] = await describe([p as Row])
        const extra: Record<string, unknown> = {}
        for (const k of ['description', 'directions_parking', 'notes', 'kever_type', 'women_hours', 'men_hours'] as const)
          if ((p as Record<string, unknown>)[k]) extra[k] = (p as Record<string, unknown>)[k]
        if (p.category === 'shul') {
          const { data: m } = await c.from('minyanim')
            .select('prayer,days,time_type,fixed_time,zman,offset_minutes,notes').eq('place_id', id).order('sort')
          if (m?.length) extra.minyanim = m.map((x) => ({
            prayer: x.prayer,
            days: (x.days as number[]).map((d) => ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Shabbos'][d]),
            time: x.time_type === 'fixed' ? String(x.fixed_time).slice(0, 5)
              : `${x.zman}${x.offset_minutes ? ` ${x.offset_minutes > 0 ? '+' : ''}${x.offset_minutes} min` : ''}`,
            ...(x.notes ? { notes: x.notes } : {}),
          }))
        }
        const { data: src } = await c.from('place_sources').select('source,url').eq('place_id', id)
        if (src?.length) extra.sources = src.map((s) => s.url || s.source)
        return json({ ...place, ...extra, note: NOTE })
      },
    )
  },
  {
    serverInfo: { name: 'mikva-kosher-traveler', version: '1.0.0' },
    instructions:
      'Jewish travel map: mikvahs (and who each is for), kosher food with hechsher, shuls with minyanim, ' +
      'kivrei tzadikim and hachnasat orchim worldwide. Use find_places_near for "near X" questions, ' +
      'search_places for a name, get_place for details. Always give the map_link and remind to call ahead.',
  },
  { basePath: '/api', maxDuration: 30, disableSse: true },
)

export { handler as GET, handler as POST, handler as DELETE }
