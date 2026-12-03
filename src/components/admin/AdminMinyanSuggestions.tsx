'use client'

import { useTranslation } from 'react-i18next'
import { Check, X, Clock } from 'lucide-react'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { groupMinyanim } from '@/lib/minyanim'
import { usePendingMinyanSuggestions, useReviewMinyanSuggestion } from '@/lib/hooks/useMinyanSuggestions'
import type { Minyan } from '@/lib/supabase/database.types'

function Schedule({ rows, title }: { rows: Minyan[]; title: string }) {
  const { t, i18n } = useTranslation()
  const groups = groupMinyanim(rows, t, i18n.language === 'he' ? 'he-IL' : 'en-US')
  return (
    <div className="min-w-0">
      <p className="text-xs font-semibold uppercase text-muted-foreground mb-1">{title}</p>
      {groups.length === 0 ? <p className="text-sm text-muted-foreground">-</p> : (
        <dl className="text-sm grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
          {groups.map(g => (
            <div key={g.prayer} className="contents">
              <dt className="font-medium">{t(`places.prayer.${g.prayer}`)}</dt>
              <dd>{g.lines.map(l => <div key={l}>{l}</div>)}</dd>
            </div>
          ))}
        </dl>
      )}
    </div>
  )
}

export function AdminMinyanSuggestions() {
  const { t } = useTranslation()
  const { data, isLoading } = usePendingMinyanSuggestions()
  const review = useReviewMinyanSuggestion()
  if (isLoading) return <p className="text-muted-foreground">{t('common.loading')}</p>
  if (!data || data.rows.length === 0) {
    return (
      <Card><CardContent className="py-12 text-center">
        <Clock className="h-12 w-12 text-muted-foreground mx-auto mb-4" />
        <p className="text-muted-foreground">{t('minyan.noSuggestions')}</p>
      </CardContent></Card>
    )
  }
  return (
    <div className="space-y-4">
      {data.rows.map(s => (
        <Card key={s.id}>
          <CardHeader className="pb-2">
            <CardTitle dir="auto" className="text-lg">{s.places?.name_en || s.places?.name_he}</CardTitle>
            <p dir="auto" className="text-sm text-muted-foreground">{s.places?.address}</p>
            <p className="text-xs text-muted-foreground">{new Date(s.created_at).toLocaleString()}</p>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="grid sm:grid-cols-2 gap-4">
              <Schedule title={t('minyan.now')} rows={data.current[s.place_id] || []} />
              <Schedule title={t('minyan.suggested')} rows={s.schedule} />
            </div>
            {s.note && <p dir="auto" className="text-sm rounded bg-muted p-2">{s.note}</p>}
            <div className="flex gap-2">
              <Button size="sm" onClick={() => review.mutate({ id: s.id, apply: true })} disabled={review.isPending}>
                <Check className="h-4 w-4 me-1" /> {t('minyan.apply')}
              </Button>
              <Button size="sm" variant="outline" onClick={() => review.mutate({ id: s.id, apply: false })} disabled={review.isPending}>
                <X className="h-4 w-4 me-1" /> {t('minyan.dismiss')}
              </Button>
            </div>
          </CardContent>
        </Card>
      ))}
    </div>
  )
}
