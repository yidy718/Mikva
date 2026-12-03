'use client'

import Link from 'next/link'
import { useTranslation } from 'react-i18next'
import { Button } from '@/components/ui/button'
import { useAuth } from '@/lib/hooks/useAuth'
import { useSetMikvahFor, type MikvahFor } from '@/lib/hooks/useQuickEdits'

const CHOICES: { type: MikvahFor; key: string }[] = [
  { type: 'women_only', key: 'mikvahFor.women' },
  { type: 'men_only', key: 'mikvahFor.men' },
  { type: 'separate_hours', key: 'mikvahFor.both' },
]

/** On a mikvah nobody classified yet: one tap says who it is for (logged-in visitors, saved right away). */
export function MikvahForPicker({ placeId }: { placeId: string }) {
  const { t } = useTranslation()
  const { user } = useAuth()
  const save = useSetMikvahFor(placeId)

  return (
    <div className="mt-2 space-y-2">
      <p className="text-sm text-muted-foreground">{t('mikvahFor.ask')}</p>
      {user ? (
        <div className="flex flex-wrap gap-2">
          {CHOICES.map(c => (
            <Button
              key={c.type}
              size="sm"
              variant="outline"
              className="min-h-[40px]"
              disabled={save.isPending}
              onClick={() => save.mutate(c.type)}
            >
              {t(c.key)}
            </Button>
          ))}
        </div>
      ) : (
        <Button asChild size="sm" variant="outline" className="min-h-[40px]">
          <Link href={`/login?redirectTo=${encodeURIComponent(`/map?place=${placeId}`)}`}>{t('mensMikvah.loginToEdit')}</Link>
        </Button>
      )}
    </div>
  )
}
