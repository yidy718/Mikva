'use client'

import { useTranslation } from 'react-i18next'
import { Globe, MapPinned, MessageCircle, Navigation, Phone } from 'lucide-react'
import type { Mikvah } from '@/lib/types'

/** A phone number WhatsApp can open: only in international form (+44..., 0044...), since we don't know the country otherwise. */
export function whatsappNumber(phone?: string | null): string | null {
  if (!phone) return null
  let p = phone.trim().replace(/[\s\-().\/]/g, '')
  if (p.startsWith('00')) p = '+' + p.slice(2)
  return /^\+\d{8,15}$/.test(p) ? p.slice(1) : null
}

export function websiteUrl(site?: string | null): string | null {
  const s = site?.trim()
  if (!s) return null
  return /^https?:\/\//i.test(s) ? s : `https://${s}`
}

/** One row of big buttons: Google Maps, Waze, Call, WhatsApp, Website (each only when we have what it needs). */
export function PlaceActions({ place }: { place: Mikvah }) {
  const { t } = useTranslation()
  const lat = Number(place.latitude), lng = Number(place.longitude)
  const wa = whatsappNumber(place.phone)
  const site = websiteUrl(place.website)
  const items = [
    { key: 'googleMaps', href: `https://www.google.com/maps/dir/?api=1&destination=${lat},${lng}`, Icon: MapPinned, ext: true },
    { key: 'waze', href: `https://waze.com/ul?ll=${lat},${lng}&navigate=yes`, Icon: Navigation, ext: true },
    place.phone ? { key: 'call', href: `tel:${place.phone.replace(/[^\d+]/g, '')}`, Icon: Phone, ext: false } : null,
    wa ? { key: 'whatsapp', href: `https://wa.me/${wa}`, Icon: MessageCircle, ext: true } : null,
    site ? { key: 'website', href: site, Icon: Globe, ext: true } : null,
  ].filter(Boolean) as { key: string; href: string; Icon: typeof Globe; ext: boolean }[]

  return (
    // 2-4 buttons fit one row on a phone; 5 go 3 + 2
    <div className="grid gap-2" style={{ gridTemplateColumns: `repeat(${items.length <= 4 ? items.length : 3}, minmax(0, 1fr))` }}>
      {items.map(({ key, href, Icon, ext }) => (
        <a
          key={key}
          href={href}
          {...(ext ? { target: '_blank', rel: 'noopener noreferrer' } : {})}
          className="flex flex-col items-center justify-center gap-1 rounded-lg border bg-card px-2 py-2.5 text-center text-xs font-medium hover:bg-muted active:scale-[0.98] transition min-h-[56px]"
        >
          <Icon className="h-5 w-5 text-primary" aria-hidden="true" />
          {t(`places.actions.${key}`)}
        </a>
      ))}
    </div>
  )
}
