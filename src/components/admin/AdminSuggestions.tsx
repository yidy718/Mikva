'use client'

import { useTranslation } from 'react-i18next'
import { Check, X, ImagePlus, Inbox } from 'lucide-react'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { usePendingSuggestions, useResolveSuggestion } from '@/lib/hooks/useSuggestions'

const BUCKET = `${process.env.NEXT_PUBLIC_SUPABASE_URL}/storage/v1/object/public/mikvah-photos/`
const isOurPhoto = (u: unknown): u is string => typeof u === 'string' && u.startsWith(BUCKET) && !u.includes('..')

export function AdminSuggestions() {
  const { t } = useTranslation()
  const { data, isLoading, error } = usePendingSuggestions()
  const resolve = useResolveSuggestion()
  if (isLoading) return <p className="text-muted-foreground">{t('common.loading')}</p>
  if (error) return <p className="text-destructive">{(error as Error).message}</p>
  const items = [
    ...(data?.corrections || []).map(c => ({ kind: 'correction' as const, at: c.created_at, c })),
    ...(data?.reports || []).map(r => ({ kind: 'report' as const, at: r.created_at, r })),
  ].sort((a, b) => a.at.localeCompare(b.at))
  if (items.length === 0) {
    return (
      <Card><CardContent className="py-12 text-center">
        <Inbox className="h-12 w-12 text-muted-foreground mx-auto mb-4" />
        <p className="text-muted-foreground">{t('suggestions.none')}</p>
      </CardContent></Card>
    )
  }
  return (
    <div className="space-y-4">
      {items.map(item => {
        const place = item.kind === 'correction' ? item.c.places : item.r.places
        const id = item.kind === 'correction' ? item.c.id : item.r.id
        // only photos uploaded to our bucket (a row written around the API could hold any link)
        const photos = item.kind === 'correction' ? (item.c.photo_urls || []).filter(isOurPhoto) : []
        return (
          <Card key={id}>
            <CardHeader className="pb-2">
              <p className="text-xs font-semibold uppercase text-muted-foreground">
                {item.kind === 'report' ? t('suggestions.report')
                  : item.c.field === 'photos' ? t('suggestions.photo') : t('suggestions.edit')}
                {' - '}{new Date(item.at).toLocaleString()}
              </p>
              <CardTitle dir="auto" className="text-lg">{place?.name_en || place?.name_he || '?'}</CardTitle>
              <p dir="auto" className="text-sm text-muted-foreground">{place?.address}</p>
            </CardHeader>
            <CardContent className="space-y-3 text-sm">
              {item.kind === 'correction' ? (
                <>
                  {item.c.field !== 'photos' && (
                    <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
                      {item.c.field && <><dt className="font-medium">{t('suggestions.field')}</dt><dd>{item.c.field}</dd></>}
                      {item.c.current_value && <><dt className="font-medium">{t('suggestions.now')}</dt><dd dir="auto">{item.c.current_value}</dd></>}
                      <dt className="font-medium">{t('suggestions.suggested')}</dt><dd dir="auto">{item.c.suggested_value}</dd>
                    </dl>
                  )}
                  {item.c.description && <p dir="auto" className="rounded bg-muted p-2">{item.c.description}</p>}
                  {item.c.contact_email && <p className="text-muted-foreground">{item.c.contact_email}</p>}
                </>
              ) : (
                <>
                  <p className="font-medium">{item.r.report_type}</p>
                  {item.r.description && <p dir="auto" className="rounded bg-muted p-2">{item.r.description}</p>}
                </>
              )}
              {photos.length > 0 && (
                <div className="grid grid-cols-3 sm:grid-cols-5 gap-2">
                  {photos.map(u => (
                    <a key={u} href={u} target="_blank" rel="noopener noreferrer" className="block aspect-square overflow-hidden rounded-md border">
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img src={u} alt="" className="w-full h-full object-cover" />
                    </a>
                  ))}
                </div>
              )}
              <div className="flex flex-wrap gap-2">
                {photos.length > 0 && place && (
                  <Button size="sm" disabled={resolve.isPending}
                    onClick={() => resolve.mutate({ kind: 'correction', id, status: 'resolved', addPhotos: { placeId: place.id, urls: photos } })}>
                    <ImagePlus className="h-4 w-4 me-1" /> {t('suggestions.addPhotos')}
                  </Button>
                )}
                <Button size="sm" variant={photos.length ? 'outline' : 'default'} disabled={resolve.isPending}
                  onClick={() => resolve.mutate({ kind: item.kind, id, status: 'resolved' })}>
                  <Check className="h-4 w-4 me-1" /> {t('suggestions.done')}
                </Button>
                <Button size="sm" variant="outline" disabled={resolve.isPending}
                  onClick={() => resolve.mutate({ kind: item.kind, id, status: 'rejected' })}>
                  <X className="h-4 w-4 me-1" /> {t('minyan.dismiss')}
                </Button>
              </div>
            </CardContent>
          </Card>
        )
      })}
    </div>
  )
}
