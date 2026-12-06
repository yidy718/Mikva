import { NextRequest, NextResponse } from 'next/server'
import { createClient } from '@/lib/supabase/server'

/**
 * Where confirmation emails land. Website sign-ups come back with ?code= (PKCE): sign them in here and go to the
 * map. App sign-ups come back with tokens in the #fragment (the server never sees it): show "email confirmed".
 */
export async function GET(req: NextRequest) {
  const url = req.nextUrl
  const code = url.searchParams.get('code')
  const err = url.searchParams.get('error_description') || url.searchParams.get('error')
  if (err) return NextResponse.redirect(new URL(`/auth/confirmed?error=${encodeURIComponent(err.slice(0, 200))}`, url.origin))
  if (code) {
    const supabase = await createClient()
    const { error } = await supabase.auth.exchangeCodeForSession(code)
    if (!error) return NextResponse.redirect(new URL('/map', url.origin))
    // Opened in another browser than the one that signed up: the account is still confirmed, just not signed in here.
  }
  return NextResponse.redirect(new URL('/auth/confirmed', url.origin))
}
