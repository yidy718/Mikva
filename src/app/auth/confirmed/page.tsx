'use client'

import { useEffect, useState } from 'react'
import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'

/** "Your email is confirmed" (or why not), for sign-ups from the website and from the Android apps. */
export default function EmailConfirmedPage() {
  const { t } = useTranslation()
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    // errors come as ?error= from /auth/callback, or as #error_description= straight from Supabase
    const q = new URLSearchParams(window.location.search)
    const h = new URLSearchParams(window.location.hash.replace(/^#/, ''))
    setError(q.get('error') || h.get('error_description'))
  }, [])
  return (
    <div className="min-h-screen flex items-center justify-center p-4">
      <Card className="w-full max-w-md">
        <CardHeader>
          <CardTitle>{error ? t('auth.confirmFailed') : t('auth.confirmed')}</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3 text-sm">
          <p>{error ? `${error.replace(/\+/g, ' ')}. ${t('auth.confirmFailedHelp')}` : t('auth.confirmedHelp')}</p>
          <Link href="/login" className="text-primary hover:underline">{t('auth.login')}</Link>
        </CardContent>
      </Card>
    </div>
  )
}
