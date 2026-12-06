import { NextRequest, NextResponse } from 'next/server'

/**
 * GET /api/towns?q=lakewood&lang=en|he
 * City / town / neighborhood lookup for the Android apps (regular and kosher). The kosher app may only talk to
 * Supabase and this site, so the Mapbox call happens here. Returns up to 6 matches with a center and a search
 * radius sized to the area (a neighborhood is small, a city bigger), capped at nearby_places' 30 km, and how many
 * places we have there (places_count_near); towns with none go last.
 * Responses are cached at the CDN for a day, so repeated lookups don't reach Mapbox.
 */

export const maxDuration = 15

type Town = { label: string; name: string; type: string; lat: number; lng: number; radius_m: number; count: number }

const TYPES = 'place,locality,neighborhood,district,region'
const DEFAULT_RADIUS: Record<string, number> = { neighborhood: 3000, locality: 6000, place: 12000, district: 25000, region: 30000 }

// Haversine distance in meters, used to size the radius from the Mapbox bounding box.
function meters(lat1: number, lng1: number, lat2: number, lng2: number) {
  const r = Math.PI / 180
  const a = Math.sin(((lat2 - lat1) * r) / 2) ** 2 + Math.cos(lat1 * r) * Math.cos(lat2 * r) * Math.sin(((lng2 - lng1) * r) / 2) ** 2
  return 2 * 6371000 * Math.asin(Math.sqrt(a))
}

// Small per-instance limiter (the CDN cache absorbs repeats): 40 lookups a minute per IP.
const hits = new Map<string, { n: number; until: number }>()
function limited(ip: string) {
  const now = Date.now()
  const h = hits.get(ip)
  if (!h || h.until < now) {
    hits.set(ip, { n: 1, until: now + 60_000 })
    if (hits.size > 5000) hits.clear()
    return false
  }
  return ++h.n > 40
}

async function countNear(lat: number, lng: number, radius: number): Promise<number> {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL, key = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY
  if (!url || !key) return 0
  try {
    const res = await fetch(`${url}/rest/v1/rpc/places_count_near`, {
      method: 'POST',
      headers: { apikey: key, Authorization: `Bearer ${key}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ p_lat: lat, p_lng: lng, p_radius_m: radius }),
      signal: AbortSignal.timeout(5000),
    })
    return res.ok ? Number(await res.json()) || 0 : 0
  } catch {
    return 0
  }
}

export async function GET(req: NextRequest) {
  const q = (req.nextUrl.searchParams.get('q') || '').trim().slice(0, 80)
  const lang = req.nextUrl.searchParams.get('lang') === 'he' ? 'he' : 'en'
  if (q.length < 2) return NextResponse.json({ towns: [] })

  const ip = req.headers.get('x-forwarded-for')?.split(',')[0]?.trim() || 'unknown'
  if (limited(ip)) return NextResponse.json({ error: 'too many requests' }, { status: 429 })

  const token = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
  if (!token) return NextResponse.json({ error: 'not configured' }, { status: 503 })

  const params = new URLSearchParams({ access_token: token, types: TYPES, limit: '6', language: lang, autocomplete: 'true' })
  let features: any[] = []
  try {
    const res = await fetch(`https://api.mapbox.com/geocoding/v5/mapbox.places/${encodeURIComponent(q)}.json?${params}`, {
      signal: AbortSignal.timeout(8000),
    })
    if (!res.ok) return NextResponse.json({ error: 'lookup failed' }, { status: 502 })
    features = (await res.json())?.features || []
  } catch {
    return NextResponse.json({ error: 'lookup failed' }, { status: 502 })
  }

  const towns: Town[] = features
    .filter(f => Array.isArray(f?.center) && f.center.length === 2)
    .map(f => {
      const type = String(f.place_type?.[0] || 'place')
      const [lng, lat] = f.center as [number, number]
      let radius = DEFAULT_RADIUS[type] ?? 12000
      if (Array.isArray(f.bbox) && f.bbox.length === 4) {
        const [w, s, e, n] = f.bbox as number[]
        radius = Math.round(meters(s, w, n, e) / 2) + 1000 // half the diagonal, plus a margin for edge-of-town places
      }
      return {
        label: String(f.place_name || f.text || q),
        name: String(f.text || q),
        type,
        lat,
        lng,
        radius_m: Math.min(30000, Math.max(2000, radius)),
        count: 0,
      }
    })

  // How many places we have in each: towns with places first (keeping Mapbox's order), empty ones last.
  await Promise.all(towns.map(async t => { t.count = await countNear(t.lat, t.lng, t.radius_m) }))
  towns.sort((a, b) => Number(b.count > 0) - Number(a.count > 0))

  return NextResponse.json(
    { towns },
    { headers: { 'Cache-Control': 'public, s-maxage=86400, stale-while-revalidate=604800' } },
  )
}
