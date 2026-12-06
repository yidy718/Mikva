'use client'

import { useEffect, useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { createClient } from '@/lib/supabase/client'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'

/**
 * Set a new password from the reset email. Website requests come back with ?code= (PKCE, same browser);
 * requests from the Android apps come back with #access_token=...&refresh_token=...&type=recovery.
 */
export default function ResetPasswordPage() {
  const { t } = useTranslation()
  const supabase = createClient()
  const [ready, setReady] = useState<'checking' | 'ok' | 'bad'>('checking')
  const [pw, setPw] = useState('')
  const [pw2, setPw2] = useState('')
  const [state, setState] = useState<'idle' | 'saving' | 'done'>('idle')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    (async () => {
      const q = new URLSearchParams(window.location.search)
      const h = new URLSearchParams(window.location.hash.replace(/^#/, ''))
      const code = q.get('code')
      const at = h.get('access_token'), rt = h.get('refresh_token')
      let ok = false
      if (at && rt) ok = !(await supabase.auth.setSession({ access_token: at, refresh_token: rt })).error
      else if (code) ok = !(await supabase.auth.exchangeCodeForSession(code)).error
      else ok = !!(await supabase.auth.getUser()).data.user
      if (at || code) window.history.replaceState(null, '', '/auth/reset') // don't leave tokens in the address bar
      setReady(ok ? 'ok' : 'bad')
    })()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const save = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    if (pw.length < 6) return setError(t('auth.passwordShort'))
    if (pw !== pw2) return setError(t('auth.passwordMismatch'))
    setState('saving')
    const { error } = await supabase.auth.updateUser({ password: pw })
    if (error) { setError(error.message); setState('idle') } else setState('done')
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-4">
      <Card className="w-full max-w-md">
        <CardHeader><CardTitle>{t('auth.newPassword')}</CardTitle></CardHeader>
        <CardContent className="space-y-4 text-sm">
          {ready === 'checking' && <p>…</p>}
          {ready === 'bad' && (
            <p>{t('auth.resetLinkBad')} <Link href="/auth/forgot" className="text-primary hover:underline">{t('auth.forgotPassword')}</Link></p>
          )}
          {ready === 'ok' && state === 'done' && (
            <p>{t('auth.passwordChanged')} <Link href="/map" className="text-primary hover:underline">{t('nav.map', 'Map')}</Link></p>
          )}
          {ready === 'ok' && state !== 'done' && (
            <form onSubmit={save} className="space-y-4">
              <div className="space-y-2">
                <Label htmlFor="pw">{t('auth.newPassword')}</Label>
                <Input id="pw" type="password" autoComplete="new-password" value={pw} onChange={e => setPw(e.target.value)} />
              </div>
              <div className="space-y-2">
                <Label htmlFor="pw2">{t('auth.confirmPassword')}</Label>
                <Input id="pw2" type="password" autoComplete="new-password" value={pw2} onChange={e => setPw2(e.target.value)} />
              </div>
              {error && <div className="p-3 bg-destructive/10 text-destructive rounded-md">{error}</div>}
              <Button type="submit" className="w-full" disabled={state === 'saving'}>{t('auth.savePassword')}</Button>
            </form>
          )}
        </CardContent>
      </Card>
    </div>
  )
}
