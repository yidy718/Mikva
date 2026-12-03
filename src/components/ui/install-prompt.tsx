'use client'

import { useState, useEffect } from 'react'
import { Button } from '@/components/ui/button'
import { X, Download, Share } from 'lucide-react'
import { useTranslation } from 'react-i18next'

interface BeforeInstallPromptEvent extends Event {
  readonly platforms: string[]
  readonly userChoice: Promise<{
    outcome: 'accepted' | 'dismissed'
    platform: string
  }>
  prompt(): Promise<void>
}

const VISITS_KEY = 'mk-visits'
const VISIT_COUNTED_KEY = 'mk-visit-counted'
const DISMISSED_KEY = 'install-prompt-dismissed'
// Never on a first visit: people first need to see what the app does.
const MIN_VISITS = 2
const SHOW_AFTER_MS = 15000

/** Counts one visit per browser session and returns the total. */
function countVisit(): number {
  try {
    let visits = Number(localStorage.getItem(VISITS_KEY) || '0')
    if (!sessionStorage.getItem(VISIT_COUNTED_KEY)) {
      visits += 1
      localStorage.setItem(VISITS_KEY, String(visits))
      sessionStorage.setItem(VISIT_COUNTED_KEY, '1')
    }
    return visits
  } catch {
    return 0
  }
}

export function InstallPrompt() {
  const { t } = useTranslation()
  const [deferredPrompt, setDeferredPrompt] = useState<BeforeInstallPromptEvent | null>(null)
  const [showPrompt, setShowPrompt] = useState(false)
  const [isIOS, setIsIOS] = useState(false)

  useEffect(() => {
    const standalone =
      window.matchMedia('(display-mode: standalone)').matches ||
      (window.navigator as any).standalone === true
    const visits = countVisit()
    const dismissed = (() => {
      try {
        return !!localStorage.getItem(DISMISSED_KEY) || !!localStorage.getItem('ios-install-shown')
      } catch {
        return true
      }
    })()
    const eligible = !standalone && !dismissed && visits >= MIN_VISITS

    const iOS = /iPad|iPhone|iPod/.test(navigator.userAgent)
    setIsIOS(iOS)

    let timer: ReturnType<typeof setTimeout> | undefined
    const handleBeforeInstallPrompt = (e: Event) => {
      e.preventDefault()
      setDeferredPrompt(e as BeforeInstallPromptEvent)
      if (eligible) timer = setTimeout(() => setShowPrompt(true), SHOW_AFTER_MS)
    }
    window.addEventListener('beforeinstallprompt', handleBeforeInstallPrompt)

    if (iOS && eligible) {
      timer = setTimeout(() => setShowPrompt(true), SHOW_AFTER_MS)
    }

    return () => {
      window.removeEventListener('beforeinstallprompt', handleBeforeInstallPrompt)
      if (timer) clearTimeout(timer)
    }
  }, [])

  const handleInstallClick = async () => {
    if (!deferredPrompt) return
    try {
      await deferredPrompt.prompt()
      await deferredPrompt.userChoice
    } catch (error) {
      if (process.env.NODE_ENV === 'development') {
        console.error('Install prompt failed:', error)
      }
    }
    setDeferredPrompt(null)
    handleDismiss()
  }

  const handleDismiss = () => {
    setShowPrompt(false)
    try {
      localStorage.setItem(DISMISSED_KEY, 'true')
    } catch {
      // private mode: it just shows again next visit
    }
  }

  if (!showPrompt || (!isIOS && !deferredPrompt)) return null

  // A compact bar that sits above the map's bottom chips and the iPhone home indicator.
  return (
    <div
      role="dialog"
      aria-label={t('install.title')}
      className="fixed inset-x-3 z-50 mx-auto max-w-md rounded-2xl border border-primary/20 bg-card/95 backdrop-blur shadow-lg p-3 flex items-center gap-3 animate-slide-up"
      style={{ bottom: 'calc(env(safe-area-inset-bottom, 0px) + 5.5rem)' }}
    >
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold">{t('install.title')}</p>
        {isIOS ? (
          <p className="text-xs text-muted-foreground leading-snug">
            <Share className="inline h-3.5 w-3.5 align-text-bottom me-1" aria-hidden="true" />
            {t('install.iosHow')}
          </p>
        ) : (
          <p className="text-xs text-muted-foreground leading-snug">{t('install.body')}</p>
        )}
      </div>
      {!isIOS && (
        <Button size="sm" onClick={handleInstallClick} className="shrink-0 min-h-[44px]">
          <Download className="h-4 w-4 me-1.5" aria-hidden="true" />
          {t('install.install')}
        </Button>
      )}
      <Button
        variant="ghost"
        size="icon"
        onClick={handleDismiss}
        aria-label={t('install.notNow')}
        className="shrink-0 min-h-[44px] min-w-[44px]"
      >
        <X className="h-4 w-4" aria-hidden="true" />
      </Button>
    </div>
  )
}
