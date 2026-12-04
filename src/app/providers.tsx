'use client'

import { useEffect, useState } from 'react'
import { DirectionProvider } from '@radix-ui/react-direction'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ReactQueryDevtools } from '@tanstack/react-query-devtools'
import { I18nextProvider } from 'react-i18next'
import { Toaster } from 'sonner'
import { TooltipProvider } from '@/components/ui/tooltip'
import { InstallPrompt } from '@/components/ui/install-prompt'
import { ThemeProvider } from '@/components/ThemeProvider'
import i18n, { savedLanguage } from '@/lib/i18n/config'

// Create a client-side QueryClient instance
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 5 * 60 * 1000, // 5 minutes
      gcTime: 10 * 60 * 1000, // 10 minutes (formerly cacheTime)
      retry: (failureCount, error: any) => {
        // Don't retry on 4xx errors (client errors)
        if (error?.status >= 400 && error?.status < 500) {
          return false
        }
        // Retry up to 3 times for other errors
        return failureCount < 3
      },
      refetchOnWindowFocus: false,
    },
    mutations: {
      retry: false, // Don't retry mutations by default
    },
  },
})

export function Providers({ children }: { children: React.ReactNode }) {
  // Radix parts (tabs, menus, selects) read direction from DirectionProvider, not from <html dir>:
  // without it they force dir="ltr" and the place panel's tabs and details stayed left-to-right in Hebrew.
  const [dir, setDir] = useState<'ltr' | 'rtl'>(i18n.language === 'he' ? 'rtl' : 'ltr')

  useEffect(() => {
    // Update HTML dir attribute based on language
    const updateDirection = () => {
      const dir = i18n.language === 'he' ? 'rtl' : 'ltr'
      document.documentElement.setAttribute('dir', dir)
      setDir(dir)
    }

    updateDirection()
    i18n.on('languageChanged', updateDirection)

    // Restore the saved language (or the browser's) after hydration.
    const saved = savedLanguage || window.navigator.language || 'en'
    const wanted = saved.toLowerCase().startsWith('he') ? 'he' : 'en'
    if (wanted !== i18n.language) i18n.changeLanguage(wanted)

    return () => {
      i18n.off('languageChanged', updateDirection)
    }
  }, [])

  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <I18nextProvider i18n={i18n}>
          <DirectionProvider dir={dir}>
            <TooltipProvider delayDuration={300}>
              {children}
              <Toaster position="top-center" richColors closeButton />
              <InstallPrompt />
            </TooltipProvider>
          </DirectionProvider>
        </I18nextProvider>
      </ThemeProvider>
      <ReactQueryDevtools initialIsOpen={false} />
    </QueryClientProvider>
  )
}
