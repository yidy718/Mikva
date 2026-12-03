'use client'

import { useTranslation } from 'react-i18next'
import { useFavorites, useRemoveFavorite } from '@/lib/hooks/useFavorites'
import { useAuth } from '@/lib/hooks/useAuth'
import { useQuery } from '@tanstack/react-query'
import { createClient } from '@/lib/supabase/client'
import type { Mikvah } from '@/lib/types'
import { Card, CardContent } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { LoadingScreen } from '@/components/ui/spinner'
import { CATEGORY_ICON, CATEGORY_LABEL_KEY } from '@/lib/place-categories'
import { Heart, HeartOff, MapPin, LogIn, ChevronRight } from 'lucide-react'
import Link from 'next/link'

export default function FavoritesPage() {
  const { t, i18n } = useTranslation()
  const { user, isLoading: authLoading } = useAuth()
  const { data: favorites = [], isLoading: favoritesLoading } = useFavorites()
  const removeFavorite = useRemoveFavorite()
  // favorites can be any place (mikvah, food, shul): load just those
  const ids = favorites.map(f => f.mikvah_id).sort()
  const { data: places = [], isLoading: placesLoading } = useQuery({
    queryKey: ['favorite-places', ids],
    enabled: ids.length > 0,
    queryFn: async (): Promise<Mikvah[]> => {
      const { data, error } = await createClient().from('places').select('*').in('id', ids).eq('status', 'approved')
      if (error) throw error
      return (data || []) as Mikvah[]
    },
  })
  // newest favorite first, as the favorites list is ordered
  const order = new Map(favorites.map((f, i) => [f.mikvah_id, i]))
  const favoritePlaces = [...places].sort((a, b) => (order.get(a.id) ?? 0) - (order.get(b.id) ?? 0))

  if (authLoading || favoritesLoading || (ids.length > 0 && placesLoading)) {
    return <LoadingScreen message={t('common.loading')} />
  }

  const name = (p: Mikvah) => (i18n.language === 'he' ? p.name_he || p.name_en : p.name_en || p.name_he) || ''

  return (
    <div className="container max-w-2xl py-6 sm:py-8 px-4">
      <div className="mb-6">
        <div className="flex items-center gap-3 mb-1">
          <Heart className="h-7 w-7 text-red-500" aria-hidden="true" />
          <h1 className="text-2xl sm:text-3xl font-bold">{t('favorites.title')}</h1>
        </div>
        <p className="text-muted-foreground">{t('favorites.description')}</p>
      </div>

      {!user ? (
        // Favorites are saved to an account: say so instead of "no favorites yet"
        <Card>
          <CardContent className="py-10 text-center">
            <Heart className="h-12 w-12 text-muted-foreground mx-auto mb-4" aria-hidden="true" />
            <h2 className="text-lg font-semibold mb-2">{t('favorites.loginTitle')}</h2>
            <p className="text-muted-foreground mb-6">{t('favorites.loginBody')}</p>
            <Button asChild className="min-h-[44px]">
              <Link href="/login?redirectTo=%2Ffavorites">
                <LogIn className="h-4 w-4 me-2" aria-hidden="true" />
                {t('nav.login')}
              </Link>
            </Button>
          </CardContent>
        </Card>
      ) : favoritePlaces.length === 0 ? (
        <Card>
          <CardContent className="py-10 text-center">
            <Heart className="h-12 w-12 text-muted-foreground mx-auto mb-4" aria-hidden="true" />
            <h2 className="text-lg font-semibold mb-2">{t('favorites.empty.title')}</h2>
            <p className="text-muted-foreground mb-6">{t('favorites.empty.description')}</p>
            <Button asChild className="min-h-[44px]">
              <Link href="/map">
                <MapPin className="h-4 w-4 me-2" aria-hidden="true" />
                {t('favorites.explore')}
              </Link>
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-3">
          <p className="text-sm text-muted-foreground">{t('favorites.count', { count: favoritePlaces.length })}</p>
          <ul className="space-y-2">
            {favoritePlaces.map(p => {
              const category = p.category || 'mikvah'
              const Icon = CATEGORY_ICON[category]
              return (
                <li key={p.id} className="flex items-stretch rounded-xl border bg-card shadow-sm">
                  <Link
                    href={`/map?tab=${category}&place=${p.id}`}
                    className="flex min-w-0 flex-1 items-center gap-3 p-3 rounded-s-xl hover:bg-muted/50"
                  >
                    <Icon className="h-5 w-5 shrink-0 text-primary" aria-hidden="true" />
                    <div className="min-w-0 flex-1">
                      <p className="font-medium line-clamp-2">{name(p)}</p>
                      <p className="text-sm text-muted-foreground line-clamp-2">{p.address}</p>
                      <p className="text-xs text-muted-foreground mt-0.5">{t(CATEGORY_LABEL_KEY[category])}</p>
                    </div>
                    <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground rtl:rotate-180" aria-hidden="true" />
                  </Link>
                  <button
                    type="button"
                    onClick={() => removeFavorite.mutate(p.id)}
                    disabled={removeFavorite.isPending && removeFavorite.variables === p.id}
                    aria-label={t('favorites.remove', { name: name(p) })}
                    className="shrink-0 flex items-center justify-center min-w-[52px] border-s text-muted-foreground hover:text-destructive hover:bg-destructive/5 rounded-e-xl disabled:opacity-50"
                  >
                    <HeartOff className="h-5 w-5" aria-hidden="true" />
                  </button>
                </li>
              )
            })}
          </ul>
        </div>
      )}
    </div>
  )
}
