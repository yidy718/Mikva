'use client'

import { mikvahTypeLabelKey } from '@/lib/mikvah-types'
import { formatHours } from '@/lib/hours'
import React, { useState, useEffect, useCallback } from 'react'
import Image from 'next/image'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Card, CardContent } from '@/components/ui/card'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import {
  MapPin,
  Phone,
  Clock,
  Users,
  MessageSquare,
  Star,
  PenSquare
} from 'lucide-react'
import { Mikvah } from '@/lib/supabase/database.types'
import { useTranslation } from 'react-i18next'
import { createClient } from '@/lib/supabase/client'
import { CorrectionForm } from './CorrectionForm'
import { ReviewsList } from '@/components/reviews/ReviewsList'
import { ReviewForm } from '@/components/reviews/ReviewForm'
import { StarRating } from '@/components/ui/star-rating'
import { FavoriteButton } from '@/components/ui/favorite-button'
import { ReportMikvahForm } from '@/components/community/ReportMikvahForm'
import { VerifyButton } from '@/components/community/VerifyButton'
import { QASection } from '@/components/community/QASection'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useMikvah } from '@/lib/hooks/useMikvahs'
import { MensMikvahSection } from '@/components/mikvah/MensMikvahSection'
import { MikvahForPicker } from '@/components/mikvah/MikvahForPicker'
import { useHechshers } from '@/lib/hooks/useHechshers'
import { CertifiedBy } from '@/components/food/CertifiedBy'
import { CATEGORY_ICON, kindLabelKey } from '@/lib/place-categories'
import { groupMinyanim } from '@/lib/minyanim'
import { AlertTriangle, BadgeCheck } from 'lucide-react'
import type { Minyan } from '@/lib/supabase/database.types'
import { MinyanSuggestDialog } from '@/components/minyanim/MinyanSuggestDialog'
import { BuildingPhoto } from '@/components/photos/BuildingPhoto'
import { AddPhotoDialog } from '@/components/photos/AddPhotoDialog'
import { Pencil, CalendarClock } from 'lucide-react'
import { useAuth } from '@/lib/hooks/useAuth'
import { useSavePlace } from '@/lib/hooks/useSavePlace'
import { AdminEditDialog } from '@/components/admin/AdminEditDialog'
import { LastChecked } from '@/components/places/LastChecked'
import { MikvahFacts } from '@/components/places/MikvahFacts'
import { PlaceInside } from '@/components/places/PlaceInside'
import { LinkifiedText } from '@/components/ui/linkified-text'
import { UtensilsCrossed, Banknote } from 'lucide-react'
import { PlaceActions } from '@/components/places/PlaceActions'
import { WalkingNearby } from '@/components/places/WalkingNearby'
import { ClaimSection } from '@/components/places/ClaimSection'
import { CommunityLinks } from '@/components/places/CommunityLinks'
import { OWNER_FIELDS } from '@/lib/hooks/useClaims'
import { useMyHechshers } from '@/lib/hooks/useMyHechshers'

// Extended type for mikvahs with distance
type MikvahWithDistance = Mikvah & { distance?: number }

interface MikvahDetailsModalProps {
  mikvah: Mikvah | null
  isOpen: boolean
  onClose: () => void
  onNavigate?: (mikvah: Mikvah) => void
}

export function MikvahDetailsModal({ mikvah: light, isOpen, onClose, onNavigate }: MikvahDetailsModalProps) {
  const { t, i18n } = useTranslation()
  // the map holds a short version of each place; load the whole row for the window
  const { data: full } = useMikvah(light?.id)
  const mikvah = full ?? light
  const category = mikvah?.category || 'mikvah'
  const { data: hechshers = [] } = useHechshers(true)
  const supabaseForMinyanim = createClient()
  const [showMinyanEdit, setShowMinyanEdit] = useState(false)
  const [showAddPhoto, setShowAddPhoto] = useState(false)
  // zmanim + time zones load only when a shul with times is open (keeps the map page light)
  const [zm, setZm] = useState<typeof import('@/lib/zmanim') | null>(null)
  const { data: minyanim = [], isSuccess: minyanimLoaded } = useQuery({
    queryKey: ['minyanim', mikvah?.id],
    enabled: isOpen && category === 'shul' && !!mikvah?.id,
    queryFn: async (): Promise<Minyan[]> => {
      const { data, error } = await supabaseForMinyanim.from('minyanim').select('*').eq('place_id', mikvah!.id)
      if (error) throw error
      return (data || []) as Minyan[]
    },
  })
  const [showCorrectionForm, setShowCorrectionForm] = useState(false)
  // admins edit the place right here (same dialog as Admin > Approved); everyone else suggests an edit
  const { isAdmin } = useAuth()
  const savePlace = useSavePlace()
  const [showAdminEdit, setShowAdminEdit] = useState(false)
  const [showOwnerEdit, setShowOwnerEdit] = useState(false)
  // an owner saves only what owners may change (the database refuses the rest anyway)
  const saveAsOwner = async (id: string, updates: Partial<Mikvah>) => {
    const allowed = Object.fromEntries(
      Object.entries(updates).filter(([k]) => (OWNER_FIELDS as readonly string[]).includes(k))
    ) as Partial<Mikvah>
    await savePlace(id, allowed)
  }
  const queryClient = useQueryClient()
  const { ids: myHechshers } = useMyHechshers()
  const [showReviewForm, setShowReviewForm] = useState(false)
  const [showReportForm, setShowReportForm] = useState(false)
  const [averageRating, setAverageRating] = useState<number | null>(null)
  const [reviewCount, setReviewCount] = useState(0)
  const supabase = createClient()

  const loadRatings = useCallback(async () => {
    if (!mikvah) return

    const { data, error } = await supabase
      .from('reviews')
      .select('rating')
      .eq('mikvah_id', mikvah.id)
      .eq('is_approved', true)

    if (!error && data && data.length > 0) {
      const avg = data.reduce((sum, review) => sum + review.rating, 0) / data.length
      setAverageRating(avg)
      setReviewCount(data.length)
    } else {
      setAverageRating(null)
      setReviewCount(0)
    }
  }, [mikvah, supabase])

  useEffect(() => {
    if (mikvah?.id) {
      loadRatings()
    }
  }, [mikvah?.id, loadRatings])

  useEffect(() => {
    if (category === 'shul' && minyanim.length > 0 && !zm) import('@/lib/zmanim').then(setZm)
  }, [category, minyanim.length, zm])

  if (!mikvah) return null

  const mikvahWithDistance = mikvah as MikvahWithDistance

  const getMikvahTypeLabel = (type: string) => t(mikvahTypeLabelKey(type))
  const hours = formatHours(mikvah.hours_of_operation, t)

  const formatDistance = (distance?: number) => {
    if (!distance) return ''
    if (distance < 1) {
      return `${Math.round(distance * 1000)}m`
    }
    return `${distance.toFixed(1)}km`
  }

  return (
    <Dialog open={isOpen} onOpenChange={onClose}>
      <DialogContent className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <div className="flex items-start justify-between gap-2 pe-8">
            <div className="flex-1 min-w-0">
              <DialogTitle dir="auto">
                {mikvah.name_en || mikvah.name_he}
              </DialogTitle>
              {mikvah.name_he && mikvah.name_en && (
                <p className="mt-1 text-sm text-muted-foreground">{mikvah.name_he}</p>
              )}
              {averageRating !== null && (
                <div className="mt-2">
                  <StarRating
                    rating={averageRating}
                    showCount={true}
                    count={reviewCount}
                    size="sm"
                  />
                </div>
              )}
            </div>
            <FavoriteButton
              mikvahId={mikvah.id}
              size="sm"
              variant="ghost"
              className="shrink-0 -mt-1"
            />
          </div>
        </DialogHeader>

        <Tabs defaultValue="details" className="w-full">
          <TabsList className="grid w-full grid-cols-3">
            <TabsTrigger value="details">{t('places.details')}</TabsTrigger>
            <TabsTrigger value="reviews">
              {t('reviews.title') || 'Reviews'} {reviewCount > 0 && `(${reviewCount})`}
            </TabsTrigger>
            <TabsTrigger value="qa">Q&A</TabsTrigger>
          </TabsList>

          <TabsContent value="details" className="space-y-6 mt-4">
          {full ? <BuildingPhoto key={full.id} place={full} onAddPhoto={() => setShowAddPhoto(true)} />
            : <div className="h-44 sm:h-52 rounded-xl bg-muted animate-pulse" />}
          <PlaceActions place={mikvah} />
          {/* a men's mikvah is part of the shul: shown and filled in here */}
          {category === 'shul' && full && <MensMikvahSection key={`mens-mikvah-${full.id}`} place={full} />}
          {/* Basic Information */}
          <Card>
            <CardContent className="pt-6">
              <div className="space-y-4">
                {/* Address */}
                <div className="flex items-start gap-3">
                  <MapPin className="h-5 w-5 text-muted-foreground mt-0.5" />
                  <div>
                    <p dir="auto" className="font-medium">{mikvah.address}</p>
                    {mikvahWithDistance.distance && (
                      <p className="text-sm text-muted-foreground">
                        {formatDistance(mikvahWithDistance.distance)} {t('map.away')}
                      </p>
                    )}
                  </div>
                </div>

                {/* Phone */}
                {mikvah.phone && (
                  <div className="flex items-center gap-3">
                    <Phone className="h-5 w-5 text-muted-foreground" />
                    <p dir="ltr" className="font-medium">{mikvah.phone}</p>
                  </div>
                )}

                {/* Price / how to book (mikvah) */}
                {category === 'mikvah' && mikvah.price_info && (
                  <div className="flex items-start gap-3">
                    <Banknote className="h-5 w-5 text-muted-foreground mt-0.5 shrink-0" />
                    <div className="min-w-0">
                      <p className="font-medium">{t('mikvah.price')}</p>
                      <p className="text-sm text-muted-foreground whitespace-pre-line break-words" dir="auto">{mikvah.price_info}</p>
                    </div>
                  </div>
                )}

                {/* Hours */}
                {hours && (
                  <div className="flex items-start gap-3">
                    <Clock className="h-5 w-5 text-muted-foreground mt-0.5" />
                    <div>
                      <p className="font-medium">{t('mikvah.hours')}</p>
                      {typeof hours === 'string' ? (
                        <p className="text-sm text-muted-foreground whitespace-pre-line">{hours}</p>
                      ) : (
                        <dl className="text-sm text-muted-foreground grid grid-cols-[auto_1fr] gap-x-4 gap-y-0.5">
                          {hours.map(r => (
                            <div key={r.day} className="contents">
                              <dt>{r.day}</dt>
                              <dd>{r.text}</dd>
                            </div>
                          ))}
                        </dl>
                      )}
                    </div>
                  </div>
                )}

                {/* Type (mikvah) */}
                {category === 'mikvah' && (
                <div className="flex items-center gap-3">
                  <Users className="h-5 w-5 text-muted-foreground" />
                  <div>
                    <p className="font-medium">{t('mikvah.type')}</p>
                    <Badge variant="outline">
                      {getMikvahTypeLabel(mikvah.mikvah_type || 'unknown')}
                    </Badge>
                    {(mikvah.mikvah_type || 'unknown') === 'unknown' && <MikvahForPicker placeId={mikvah.id} />}
                  </div>
                </div>
                )}

                {category === 'mikvah' && <MikvahFacts placeId={mikvah.id} />}

                <PlaceInside place={mikvah} />

                {/* Kever: ohel / grave / cemetery + yahrzeit */}
                {category === 'kever' && (() => {
                  const KeverIcon = CATEGORY_ICON.kever
                  return (
                    <div className="flex items-start gap-3">
                      <KeverIcon className="h-5 w-5 text-muted-foreground mt-0.5" />
                      <div className="space-y-1 min-w-0">
                        {mikvah.kever_type && <Badge variant="outline">{t(kindLabelKey('kever', mikvah.kever_type))}</Badge>}
                        {mikvah.yahrzeit && (
                          <p className="text-sm"><span className="font-medium">{t('places.yahrzeit')}:</span> <span dir="auto">{mikvah.yahrzeit}</span></p>
                        )}
                      </div>
                    </div>
                  )
                })()}

                {/* Hachnasat orchim: meals / lodging */}
                {category === 'hachnasat_orchim' && mikvah.ho_type && (() => {
                  const HoIcon = CATEGORY_ICON.hachnasat_orchim
                  return (
                    <div className="flex items-start gap-3">
                      <HoIcon className="h-5 w-5 text-muted-foreground mt-0.5" />
                      <Badge variant="outline">{t(kindLabelKey('hachnasat_orchim', mikvah.ho_type))}</Badge>
                    </div>
                  )
                })()}

                {/* Kosher food: kind, meat/dairy, hechsher */}
                {category === 'food' && (() => {
                  const FoodIcon = CATEGORY_ICON.food
                  const names = (mikvah.hechsher_ids || [])
                    .map(id => hechshers.find(h => h.id === id))
                    .filter(Boolean)
                    .map(h => h!.short_name ? `${h!.short_name} - ${h!.name}` : h!.name)
                  const other = mikvah.hechsher_other && !names.length ? mikvah.hechsher_other : null
                  return (
                    <>
                      <div className="flex items-start gap-3">
                        <FoodIcon className="h-5 w-5 text-muted-foreground mt-0.5" />
                        <div className="flex flex-wrap gap-1.5">
                          {(mikvah.food_types?.length ? mikvah.food_types : ['restaurant']).map(k => (
                            <Badge key={k} variant="outline">{t(kindLabelKey('food', k))}</Badge>
                          ))}
                          {mikvah.meat_dairy && <Badge variant="secondary">{t(`places.meatDairy.${mikvah.meat_dairy}`)}</Badge>}
                          {(mikvah.kosher_tags || []).filter(x => x !== 'kosher_section').map(x => (
                            <Badge key={x} variant="secondary">{t(`places.tags.${x}`)}</Badge>
                          ))}
                        </div>
                      </div>
                      <div className="flex items-start gap-3">
                        <BadgeCheck className="h-5 w-5 text-muted-foreground mt-0.5" />
                        <div>
                          <p className="font-medium flex flex-wrap items-center gap-x-2">
                            {t('places.hechsher')}
                            {(mikvah.hechsher_ids || []).some(id => myHechshers.includes(id)) && (
                              <span className="inline-flex items-center gap-1 text-xs font-normal text-green-700 dark:text-green-400">
                                <BadgeCheck className="h-3.5 w-3.5" /> {t('places.myHechshers.yours')}
                              </span>
                            )}
                          </p>
                          {names.length > 0 || other ? (
                            <p dir="auto" className="text-sm">{[...names, ...(other ? [other] : [])].join(', ')}</p>
                          ) : (
                            <p className="text-sm text-amber-700 dark:text-amber-400 flex items-center gap-1">
                              <AlertTriangle className="h-4 w-4 shrink-0" /> {t('places.noHechsher')}
                            </p>
                          )}
                        </div>
                      </div>
                      <CertifiedBy place={mikvah} />
                      {mikvah.kosher_tags?.includes('kosher_section') && (
                        <p className="text-sm text-amber-700 dark:text-amber-400 flex items-start gap-1">
                          <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" /> {t('places.kosherSection')}
                        </p>
                      )}
                    </>
                  )
                })()}

                {/* Shul: nusach + minyanim */}
                {category === 'shul' && (() => {
                  const ShulIcon = CATEGORY_ICON.shul
                  const locale = i18n.language === 'he' ? 'he-IL' : 'en-US'
                  const lat = Number(mikvah.latitude), lng = Number(mikvah.longitude)
                  const tz = zm ? zm.placeTimeZone(lat, lng) : null
                  // zman-based rows: today's clock time at the shul
                  const groups = groupMinyanim(minyanim, t, locale, m => {
                    if (!zm || !tz || m.time_type !== 'zman') return null
                    const min = zm.minyanMinutes(m, lat, lng, tz)
                    return min === null ? null : t('minyan.today', { time: zm.formatMinutes(min, locale) })
                  })
                  const next = zm && tz ? zm.nextMinyan(minyanim, lat, lng, tz) : null
                  const viewerTz = typeof Intl !== 'undefined' ? Intl.DateTimeFormat().resolvedOptions().timeZone : tz
                  const nextDay = next ? (next.dayOffset === 0 ? t('minyan.todayWord') : next.dayOffset === 1 ? t('minyan.tomorrow')
                    : t(`places.days.${(zm!.tzParts(new Date(), tz!).weekday + next.dayOffset) % 7}`)) : ''
                  return (
                    <div className="flex items-start gap-3">
                      <ShulIcon className="h-5 w-5 text-muted-foreground mt-0.5" />
                      <div className="space-y-2 min-w-0">
                        {mikvah.nusach && (
                          <p className="text-sm">
                            <span className="font-medium">{t('places.nusachLabel')}:</span>{' '}
                            {t(kindLabelKey('shul', mikvah.nusach))}
                          </p>
                        )}
                        {next && (
                          <p className="text-sm rounded-md bg-primary/10 text-primary px-2 py-1 flex items-center gap-1.5">
                            <CalendarClock className="h-4 w-4 shrink-0" />
                            <span>
                              {t('minyan.next')}: <b>{t(`places.prayer.${next.row.prayer}`)}</b>, {nextDay}{' '}
                              {zm!.formatMinutes(next.minutes, locale)}
                              {tz !== viewerTz && <span className="text-muted-foreground"> ({t('minyan.localTime')})</span>}
                            </span>
                          </p>
                        )}
                        <div>
                          <p className="font-medium">{t('places.minyanim')}</p>
                          {groups.length === 0 ? (
                            <p className="text-sm text-muted-foreground">{t('places.noMinyanim')}</p>
                          ) : (
                            <dl className="text-sm grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
                              {groups.map(g => (
                                <div key={g.prayer} className="contents">
                                  <dt className="font-medium">{t(`places.prayer.${g.prayer}`)}</dt>
                                  <dd className="text-muted-foreground">{g.lines.map(l => <div key={l}>{l}</div>)}</dd>
                                </div>
                              ))}
                            </dl>
                          )}
                          <Button variant="link" size="sm" className="px-0 h-auto mt-1" disabled={!minyanimLoaded} onClick={() => setShowMinyanEdit(true)}>
                            <Pencil className="h-3.5 w-3.5 me-1" />
                            {minyanim.length ? t('minyan.editTimes') : t('minyan.addTimes')}
                          </Button>
                        </div>
                      </div>
                    </div>
                  )
                })()}

                {full?.shabbat_meals?.trim() && (
                  <div className="flex items-start gap-3">
                    <UtensilsCrossed className="h-5 w-5 text-muted-foreground mt-0.5" />
                    <div className="min-w-0">
                      <p className="font-medium">{t('places.shabbatMeals.label')}</p>
                      <LinkifiedText text={full.shabbat_meals} className="text-sm whitespace-pre-line" />
                    </div>
                  </div>
                )}

                {full && <LastChecked place={full} />}
              </div>
            </CardContent>
          </Card>

          {full && <WalkingNearby place={full} />}
          {full && <CommunityLinks lat={Number(full.latitude)} lng={Number(full.longitude)} />}

          {/* Additional Details */}
          {(mikvah.directions_parking || mikvah.accessibility_info) && (
            <Card>
              <CardContent className="pt-6">
                <h4 className="font-medium mb-3">{t('mikvah.details')}</h4>
                <div className="space-y-2 text-sm text-muted-foreground">
                  {mikvah.directions_parking && (
                    <p><strong>{t('mikvah.parking')}:</strong> {mikvah.directions_parking}</p>
                  )}
                  {mikvah.accessibility_info && (
                    <p><strong>{t('mikvah.accessibility')}:</strong> {mikvah.accessibility_info}</p>
                  )}
                </div>
              </CardContent>
            </Card>
          )}

          {/* Photos */}
          {mikvah.photos && mikvah.photos.length > 1 && (
            <Card>
              <CardContent className="pt-6">
                <h4 className="font-medium mb-3">{t('mikvah.photos')}</h4>
                <div className="grid grid-cols-2 gap-2">
                  {mikvah.photos.map((photo, index) => (
                    <div key={index} className="relative aspect-square rounded-lg overflow-hidden">
                      <Image
                        src={photo}
                        alt={`${mikvah.name_en} photo ${index + 1}`}
                        fill
                        className="object-cover"
                        sizes="(max-width: 768px) 50vw, 25vw"
                      />
                    </div>
                  ))}
                </div>
              </CardContent>
            </Card>
          )}

          {/* Action Buttons */}
          <div className="space-y-3">
            <div className="flex gap-3">
              {isAdmin ? (
                <Button
                  variant="outline"
                  onClick={() => setShowAdminEdit(true)}
                  disabled={!full}
                  className="flex-1"
                >
                  <Pencil className="h-4 w-4 mr-2" />
                  Edit
                </Button>
              ) : (
                <Button
                  variant="outline"
                  onClick={() => setShowCorrectionForm(true)}
                  className="flex-1"
                >
                  <MessageSquare className="h-4 w-4 mr-2" />
                  Suggest Edit
                </Button>
              )}
            </div>

            {/* Community Actions */}
            <div className="flex gap-3">
              <VerifyButton
                mikvahId={mikvah.id}
                verificationCount={(mikvah as any).verification_count || 0}
                onVerified={() => {
                  loadRatings()
                  queryClient.invalidateQueries({ queryKey: ['mikvah', mikvah.id] })
                }}
              />
              <Button
                variant="outline"
                size="sm"
                onClick={() => setShowReportForm(true)}
                className="flex-1"
              >
                Report Issue
              </Button>
            </div>
            {full && <ClaimSection place={full} onEdit={() => setShowOwnerEdit(true)} />}
          </div>
          </TabsContent>

          <TabsContent value="reviews" className="mt-4">
            <div className="space-y-4">
              <div className="flex justify-between items-center">
                <h3 className="text-lg font-semibold">
                  {t('reviews.title') || 'Reviews'}
                </h3>
                <Button onClick={() => setShowReviewForm(true)} size="sm">
                  <PenSquare className="h-4 w-4 mr-2" />
                  {t('reviews.writeReview') || 'Write Review'}
                </Button>
              </div>

              <ReviewsList mikvahId={mikvah.id} />
            </div>
          </TabsContent>

          <TabsContent value="qa" className="mt-4">
            <QASection mikvahId={mikvah.id} />
          </TabsContent>
        </Tabs>

        {/* Admin: edit the place in place (whole row loaded, so every field is filled in) */}
        {isAdmin && full && (
          <AdminEditDialog
            mikvah={showAdminEdit ? full : null}
            open={showAdminEdit}
            onOpenChange={setShowAdminEdit}
            onSave={savePlace}
          />
        )}

        {!isAdmin && full && (
          <AdminEditDialog
            mikvah={showOwnerEdit ? full : null}
            open={showOwnerEdit}
            onOpenChange={setShowOwnerEdit}
            onSave={saveAsOwner}
            limited
          />
        )}

        {/* Correction Form Modal */}
        {showCorrectionForm && (
          <CorrectionForm
            mikvah={mikvah}
            isOpen={showCorrectionForm}
            onClose={() => setShowCorrectionForm(false)}
          />
        )}

        {/* Review Form Modal */}
        <ReviewForm
          mikvahId={mikvah.id}
          isOpen={showReviewForm}
          onClose={() => setShowReviewForm(false)}
          onSuccess={() => {
            loadRatings()
          }}
        />

        {category === 'shul' && (
          <MinyanSuggestDialog place={mikvah} current={minyanim} open={showMinyanEdit} onClose={() => setShowMinyanEdit(false)} />
        )}

        <AddPhotoDialog place={mikvah} open={showAddPhoto} onClose={() => setShowAddPhoto(false)} />

        {/* Report Form Modal */}
        {mikvah && (
          <ReportMikvahForm
            mikvah={mikvah}
            isOpen={showReportForm}
            onClose={() => setShowReportForm(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  )
}
