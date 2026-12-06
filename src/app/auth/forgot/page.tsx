'use client'

import { useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { createClient } from '@/lib/supabase/client'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'

/** Ask for a password-reset email. The link opens /auth/reset in this browser. */
export default function ForgotPasswordPage() {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | 'error'>('idle')
  const [error, setError] = useState<string | null>(null)

  const send = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) return
    setState('sending')
    setError(null)
    const { error } = await createClient().auth.resetPasswordForEmail(email.trim(), {
      redirectTo: `${window.location.origin}/auth/reset`,
    })
    if (error) { setError(error.message); setState('error') } else setState('sent')
  }

  return (
    <div className="min-h-screen flex items-center justify-center p-4">
      <Card className="w-full max-w-md">
        <CardHeader>
          <CardTitle>{t('auth.forgotPassword')}</CardTitle>
          <CardDescription>{t('auth.forgotHelp')}</CardDescription>
        </CardHeader>
        <CardContent>
          {state === 'sent' ? (
            <p className="text-sm">{t('auth.resetSent')}</p>
          ) : (
            <form onSubmit={send} className="space-y-4">
              <div className="space-y-2">
                <Label htmlFor="email">{t('auth.email')}</Label>
                <Input id="email" type="email" value={email} onChange={e => setEmail(e.target.value)} disabled={state === 'sending'} />
              </div>
              {error && <div className="p-3 text-sm bg-destructive/10 text-destructive rounded-md">{error}</div>}
              <Button type="submit" className="w-full" disabled={state === 'sending'}>{t('auth.sendReset')}</Button>
            </form>
          )}
          <Link href="/login" className="mt-4 inline-block text-sm text-primary hover:underline">{t('auth.login')}</Link>
        </CardContent>
      </Card>
    </div>
  )
}
