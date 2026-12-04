'use client'

import { useTranslation } from 'react-i18next'
import { AlertTriangle, CalendarCheck, Users } from 'lucide-react'
import type { Mikvah } from '@/lib/types'

const OLD_DAYS = 365

/**
 * When this place's details were last confirmed (agency list, our research, an admin edit or a visitor's Verify),
 * and how many visitors confirmed it. Never checked, or over a year ago: says so and asks visitors to help.
 */
export function LastChecked({ place }: { place: Mikvah }) {
  const { t, i18n } = useTranslation()
  const locale = i18n.language === 'he' ? 'he-IL' : 'en-US'
  const at = place.last_verified_at ? new Date(place.last_verified_at) : null
  const old = !at || Date.now() - at.getTime() > OLD_DAYS * 86400000
  const visitors = place.verification_count || 0

  return (
    <div className="space-y-1 text-sm">
      <p className={`flex items-center gap-1.5 ${old ? 'text-amber-700 dark:text-amber-400' : 'text-muted-foreground'}`}>
        {old ? <AlertTriangle className="h-4 w-4 shrink-0" /> : <CalendarCheck className="h-4 w-4 shrink-0" />}
        <span>
          {at
            ? t('places.checked.on', { date: at.toLocaleDateString(locale, { year: 'numeric', month: 'short', day: 'numeric' }) })
            : t('places.checked.never')}
          {at && old && <> · {t('places.checked.old')}</>}
        </span>
      </p>
      {visitors > 0 && (
        <p className="flex items-center gap-1.5 text-muted-foreground">
          <Users className="h-4 w-4 shrink-0" /> {t('places.checked.visitors', { count: visitors })}
        </p>
      )}
      {/* once confirmed (agency list, admin save, visitor Verify) it is no longer "may be out of date" */}
      {place.source === 'osm' && old && <p className="text-xs text-muted-foreground">{t('places.fromOsm')}</p>}
      {place.source === 'gov_il' && <p className="text-xs text-muted-foreground">{t('places.fromGovIl')}</p>}
      {place.source === 'chabad' && <p className="text-xs text-muted-foreground">{t('places.fromChabad')}</p>}
      {place.source === 'mikvah_org' && <p className="text-xs text-muted-foreground">{t('places.fromMikvahOrg')}</p>}
      {old && place.source !== 'osm' && <p className="text-xs text-muted-foreground">{t('places.checked.confirm')}</p>}
    </div>
  )
}
