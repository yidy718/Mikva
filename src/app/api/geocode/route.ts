import { NextRequest, NextResponse } from 'next/server'

/**
 * Address lookup for the Android apps' "add a place" form (the kosher app may only reach Supabase and this site).
 *   GET /api/geocode?q=1757 Madison Ave Lakewood&lang=en  -> up to 5 matches (addresses and named places)
 *   GET /api/geocode?lat=40.08&lng=-74.21&lang=en          -> the address at that point (for "use my location")
 * Each result: { label, lat, lng }. CDN-cached for a day.
 */

export const maxDuration = 15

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

export async function GET(req: NextRequest) {
  const p = req.nextUrl.searchParams
  const lang = p.get('lang') === 'he' ? 'he' : 'en'
  const q = (p.get('q') || '').trim().slice(0, 160)
  const lat = Number(p.get('lat')), lng = Number(p.get('lng'))
  const reverse = !q && p.has('lat') && p.has('lng') && Number.isFinite(lat) && Number.isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180
  if (!reverse && q.length < 3) return NextResponse.json({ results: [] })

  const ip = req.headers.get('x-forwarded-for')?.split(',')[0]?.trim() || 'unknown'
  if (limited(ip)) return NextResponse.json({ error: 'too many requests' }, { status: 429 })
  const token = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
  if (!token) return NextResponse.json({ error: 'not configured' }, { status: 503 })

  const params = new URLSearchParams({ access_token: token, language: lang, types: 'address,poi', limit: reverse ? '1' : '5' })
  const where = reverse ? `${lng.toFixed(6)},${lat.toFixed(6)}` : encodeURIComponent(q)
  try {
    const res = await fetch(`https://api.mapbox.com/geocoding/v5/mapbox.places/${where}.json?${params}`, { signal: AbortSignal.timeout(8000) })
    if (!res.ok) return NextResponse.json({ error: 'lookup failed' }, { status: 502 })
    const features: any[] = (await res.json())?.features || []
    const results = features
      .filter(f => Array.isArray(f?.center) && f.center.length === 2)
      .map(f => ({ label: String(f.place_name || f.text || ''), lat: f.center[1] as number, lng: f.center[0] as number }))
    return NextResponse.json({ results }, { headers: { 'Cache-Control': 'public, s-maxage=86400, stale-while-revalidate=604800' } })
  } catch {
    return NextResponse.json({ error: 'lookup failed' }, { status: 502 })
  }
}
