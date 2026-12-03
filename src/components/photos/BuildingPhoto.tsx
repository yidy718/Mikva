'use client'

import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Camera } from 'lucide-react'
import type { Mikvah } from '@/lib/types'

/** Top of a place window: the first uploaded photo, else an open-data photo (Wikimedia), else an aerial view (Mapbox). */
export function BuildingPhoto({ place, onAddPhoto }: { place: Mikvah; onAddPhoto?: () => void }) {
  const { t } = useTranslation()
  const [ownFailed, setOwnFailed] = useState(false)
  const [extFailed, setExtFailed] = useState(false)
  const [aerialFailed, setAerialFailed] = useState(false)
  const lat = Number(place.latitude), lng = Number(place.longitude)
  const token = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
  const own = !ownFailed ? place.photos?.[0] : undefined
  const ext = !extFailed ? place.external_photo : null

  let src: string | null = null
  let caption: React.ReactNode = null
  let kind: 'own' | 'ext' | 'aerial' = 'aerial'
  if (own) {
    src = own; kind = 'own'
  } else if (ext?.url) {
    src = ext.url; kind = 'ext'
    caption = <a href={ext.link} target="_blank" rel="noopener noreferrer" className="underline">{t('photos.credit', { credit: ext.credit })}</a>
  } else if (token && Number.isFinite(lat) && Number.isFinite(lng) && !aerialFailed) {
    src = `https://api.mapbox.com/styles/v1/mapbox/satellite-streets-v12/static/pin-l+2563eb(${lng},${lat})/${lng},${lat},18.2,0/640x280@2x?access_token=${token}&logo=false`
    caption = t('photos.aerial')
  }
  const addButton = onAddPhoto && (
    <button type="button" onClick={onAddPhoto}
      className="shrink-0 inline-flex items-center gap-1 rounded-full bg-white/90 text-gray-900 px-2.5 py-1 font-medium hover:bg-white border">
      <Camera className="h-3.5 w-3.5" /> {t('photos.add')}
    </button>
  )
  if (!src) {
    return addButton ? <div className="flex justify-end text-xs">{addButton}</div> : null
  }

  return (
    <figure className="relative overflow-hidden rounded-xl border bg-muted">
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img src={src} alt={kind === 'aerial' ? t('photos.aerialAlt', { name: place.name_en }) : place.name_en}
        loading="lazy" className="w-full h-44 sm:h-52 object-cover"
        onError={() => (kind === 'own' ? setOwnFailed(true) : kind === 'ext' ? setExtFailed(true) : setAerialFailed(true))} />
      <figcaption className="absolute inset-x-0 bottom-0 flex items-end justify-between gap-2 p-2 bg-gradient-to-t from-black/60 to-transparent text-white text-xs">
        <span>{caption}{kind === 'aerial' && <span className="opacity-80"> &copy; Mapbox &copy; OpenStreetMap</span>}</span>
        {addButton}
      </figcaption>
    </figure>
  )
}
