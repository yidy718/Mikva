'use client'

import { useState, useEffect, useRef } from 'react'
import { useRouter } from 'next/navigation'
import dynamic from 'next/dynamic'
import { useTranslation } from 'react-i18next'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { toast } from 'sonner'
import { FileText, MapPin as MapPinIcon, Info, Image as ImageIcon, X } from 'lucide-react'
import { createClient } from '@/lib/supabase/client'
import { mikvahSubmissionSchema, type MikvahSubmissionData } from '@/lib/validations/mikvah'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { AddressInput } from '@/components/ui/address-input'
import { type GeocodingResult } from '@/lib/geocoding'
import { Spinner } from '@/components/ui/spinner'
import { MIKVAH_TYPES, MIKVAH_TYPE_LABEL_KEY } from '@/lib/mikvah-types'
import { ProgressSteps } from '@/components/ui/progress-steps'
import { CATEGORIES, CATEGORY_ICON, CATEGORY_LABEL_KEY, FOOD_KINDS, HO_TYPES, KEVER_TYPES, NUSACHS, isCategory } from '@/lib/place-categories'
import { HechsherPicker } from '@/components/food/HechsherPicker'
import { MinyanEditor, toSchedule, draftsValid, type MinyanDraft } from '@/components/minyanim/MinyanEditor'
import { resizeImage } from '@/lib/images'
import type { PlaceCategory } from '@/lib/supabase/database.types'

const KOSHER_TAGS = ['cholov_yisroel', 'pas_yisroel', 'glatt', 'yoshon', 'bishul_yisroel'] as const

const MapView = dynamic(
  () => import('@/components/map/MapView').then((mod) => mod.MapView),
  { ssr: false }
)

export default function SubmitPage() {
  const { t } = useTranslation()
  const router = useRouter()
  const [step, setStep] = useState(1)
  const [selectedLocation, setSelectedLocation] = useState<{ lng: number; lat: number } | null>(null)
  const [isLoading, setIsLoading] = useState(false)
  const [photos, setPhotos] = useState<File[]>([])
  const [address, setAddress] = useState('')
  const [minyanim, setMinyanim] = useState<MinyanDraft[]>([])
  const supabase = createClient()

  const {
    register,
    handleSubmit,
    setValue,
    watch,
    formState: { errors },
  } = useForm<MikvahSubmissionData>({
    resolver: zodResolver(mikvahSubmissionSchema),
    defaultValues: {
      category: 'mikvah',
      mikvah_type: 'separate_hours',
      food_types: ['restaurant'],
      kosher_tags: [],
      hechsher_ids: [],
      hechsher_other: null,
      meat_dairy: null,
      nusach: null,
    },
  })

  const mikvahType = watch('mikvah_type')
  const category = watch('category') as PlaceCategory
  const setCategory = (c: PlaceCategory) => setValue('category', c, { shouldValidate: true })
  // /submit?type=food opens on that type (the map links here from its tab)
  useEffect(() => {
    const type = new URLSearchParams(window.location.search).get('type')
    if (isCategory(type)) setValue('category', type)
  }, [setValue])
  const kosherTags = watch('kosher_tags') || []
  const hechsherIds = watch('hechsher_ids') || []
  const watchedAddress = watch('address')

  // Sync address state with form
  useEffect(() => {
    if (watchedAddress && watchedAddress !== address) {
      setAddress(watchedAddress)
    }
  }, [watchedAddress, address])

  const handleMapClick = (lng: number, lat: number) => {
    setSelectedLocation({ lng, lat })
    setValue('longitude', lng)
    setValue('latitude', lat)
  }

  const handleLocationSelect = (result: GeocodingResult) => {
    const [lng, lat] = result.center
    setSelectedLocation({ lng, lat })
    setValue('longitude', lng)
    setValue('latitude', lat)
    setValue('address', result.place_name)
    setAddress(result.place_name)
  }

  const handlePhotoUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files) {
      const newPhotos = Array.from(e.target.files).slice(0, 5 - photos.length)
      setPhotos([...photos, ...newPhotos])
    }
  }

  const handlePhotoRemove = (index: number) => {
    setPhotos(photos.filter((_, i) => i !== index))
  }

  const isStepValid = (stepNumber: number): boolean => {
    switch (stepNumber) {
      case 1:
        // Step 1 requires name_en and address
        const nameEn = watch('name_en')
        const addressValue = watch('address')
        return !!nameEn && nameEn.trim().length > 0 && !!addressValue && addressValue.trim().length > 0
      case 2:
        // Step 2 requires location selection
        return !!selectedLocation
      case 3:
        // shul: minyan rows must be complete (none is fine)
        return category !== 'shul' || draftsValid(minyanim)
      case 4:
        // Step 4 has no required fields
        return true
      default:
        return false
    }
  }

  const uploadPhotos = async (userId: string): Promise<string[]> => {
    const uploadedUrls: string[] = []

    for (const original of photos) {
      const photo = await resizeImage(original)
      const fileName = `${userId}/${Date.now()}-${Math.random().toString(36).slice(2, 8)}.jpg`
      const { data, error } = await supabase.storage
        .from('mikvah-photos')
        .upload(fileName, photo, { contentType: photo.type || 'image/jpeg' })

      if (!error) {
        const { data: { publicUrl } } = supabase.storage
          .from('mikvah-photos')
          .getPublicUrl(data.path)
        uploadedUrls.push(publicUrl)
      }
    }

    return uploadedUrls
  }

  const sendingRef = useRef(false)
  const onSubmit = async (data: MikvahSubmissionData) => {
    if (sendingRef.current) return // one send per click
    if (data.category === 'shul' && !draftsValid(minyanim)) {
      toast.error(t('minyan.fixRows'))
      setStep(3)
      return
    }
    sendingRef.current = true
    setIsLoading(true)

    try {
      const { data: { user } } = await supabase.auth.getUser()
      if (!user) throw new Error('Not authenticated')

      // Upload photos
      const photoUrls = await uploadPhotos(user.id)

      // only the fields of the chosen type
      const { category: cat, mikvah_type, food_types, meat_dairy, kosher_tags, hechsher_ids, hechsher_other, nusach,
        kever_type, yahrzeit, ho_type, price_info, directions_parking, accessibility_info, ...common } = data
      const typeFields = cat === 'mikvah'
        ? { mikvah_type, price_info, directions_parking, accessibility_info }
        : cat === 'food'
          ? { mikvah_type: null, food_types, meat_dairy: meat_dairy || null, kosher_tags, hechsher_ids, hechsher_other: hechsher_other?.trim() || null }
          : cat === 'shul'
            ? { mikvah_type: null, nusach: nusach || null }
            : cat === 'kever'
              ? { mikvah_type: null, kever_type: kever_type || null, yahrzeit: yahrzeit?.trim() || null, directions_parking, accessibility_info }
              : { mikvah_type: null, ho_type: ho_type || null, directions_parking, accessibility_info }
      const { data: created, error } = await supabase.from('places').insert({
        ...common,
        ...typeFields,
        category: cat,
        photos: photoUrls,
        submitted_by: user.id,
        status: 'pending',
      }).select('id').single()

      if (error) throw error

      if (cat === 'shul' && minyanim.length > 0 && created) {
        const { error: mErr } = await supabase.rpc('replace_minyanim', { p_place: created.id, p_schedule: toSchedule(minyanim) })
        if (mErr) {
          console.error('Minyan times not saved:', mErr)
          toast.warning(t('submit.sentNoTimes'), { description: t('submit.sentNoTimesDesc') })
        }
      }

      toast.success(t('submit.sent'), {
        description: t('submit.sentDesc'),
      })
      router.push(cat === 'mikvah' ? '/map' : `/map?tab=${cat}`)
    } catch (error) {
      console.error('Error submitting place:', error)
      toast.error(t('submit.error'), {
        description: 'Please try again or contact support.',
      })
    } finally {
      sendingRef.current = false
      setIsLoading(false)
    }
  }

  const steps = [
    {
      label: t('submit.basicInfo') || 'Basic Info',
      icon: <FileText className="h-5 w-5" />,
      description: t('submit.basicInfoDesc') || 'Name and contact',
    },
    {
      label: t('submit.location') || 'Location',
      icon: <MapPinIcon className="h-5 w-5" />,
      description: t('submit.locationDesc') || 'Pin on map',
    },
    {
      label: t('submit.details') || 'Details',
      icon: <Info className="h-5 w-5" />,
      description: t('submit.detailsDesc') || 'Additional info',
    },
    {
      label: t('submit.photos') || 'Photos',
      icon: <ImageIcon className="h-5 w-5" />,
      description: t('submit.photosDesc') || 'Add images',
    },
  ]

  return (
    <div className="container max-w-4xl py-8">
      <Card>
        <CardHeader>
          <CardTitle>{t('submit.titlePlace')}</CardTitle>
          <CardDescription>{t('submit.descriptionPlace')}</CardDescription>
          <div className="mt-4">
            <p className="text-sm font-medium mb-2">{t('submit.whatAdding')}</p>
            <div className="grid grid-cols-3 gap-2" role="radiogroup">
              {CATEGORIES.map(c => {
                const Icon = CATEGORY_ICON[c]
                const on = c === category
                return (
                  <button key={c} type="button" role="radio" aria-checked={on} onClick={() => setCategory(c)}
                    className={`rounded-xl border-2 p-3 flex flex-col items-center gap-1 text-sm font-medium transition ${on ? 'border-primary bg-primary/10 text-primary' : 'hover:bg-muted'}`}>
                    <Icon className="h-5 w-5" />
                    {t(CATEGORY_LABEL_KEY[c])}
                  </button>
                )
              })}
            </div>
          </div>
          <div className="mt-6">
            <ProgressSteps steps={steps} currentStep={step} />
          </div>
        </CardHeader>
        <CardContent>
          <form onSubmit={handleSubmit(onSubmit)} className="space-y-6">
            {/* Step 1: Basic Information */}
            {step === 1 && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="space-y-2">
                  <Label htmlFor="name_en">{t('submit.nameEn')}</Label>
                  <Input id="name_en" {...register('name_en')} />
                  {errors.name_en && (
                    <p className="text-sm text-destructive">{errors.name_en.message}</p>
                  )}
                </div>

                <div className="space-y-2">
                  <Label htmlFor="name_he">{t('submit.nameHe')}</Label>
                  <Input id="name_he" {...register('name_he')} />
                </div>

                <div className="space-y-2">
                  <AddressInput
                    value={address}
                    onChange={(value) => {
                      setAddress(value)
                      setValue('address', value)
                    }}
                    onLocationSelect={handleLocationSelect}
                    label={t('submit.address')}
                    placeholder={t('submit.addressPlaceholder')}
                    error={errors.address?.message}
                  />
                </div>

                <div className="space-y-2">
                  <Label htmlFor="phone">{t('submit.phone')}</Label>
                  <Input id="phone" type="tel" {...register('phone')} />
                </div>

                <div className="space-y-2">
                  <Label htmlFor="website">{t('submit.website')}</Label>
                  <Input id="website" type="url" placeholder="https://" {...register('website')} />
                </div>

                {category === 'food' && (
                  <div className="grid sm:grid-cols-2 gap-4">
                    <div className="space-y-2">
                      <Label>{t('submit.foodType')}</Label>
                      <Select value={watch('food_types')?.[0] || 'restaurant'} onValueChange={v => setValue('food_types', [v])}>
                        <SelectTrigger><SelectValue /></SelectTrigger>
                        <SelectContent>
                          {FOOD_KINDS.filter(k => k !== 'kosher_section').map(k => (
                            <SelectItem key={k} value={k}>{t(`places.food.${k}`)}</SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                    <div className="space-y-2">
                      <Label>{t('places.meatDairyLabel')}</Label>
                      <Select value={watch('meat_dairy') || 'none'} onValueChange={v => setValue('meat_dairy', v === 'none' ? null : v as any)}>
                        <SelectTrigger><SelectValue /></SelectTrigger>
                        <SelectContent>
                          <SelectItem value="none">{t('submit.notSure')}</SelectItem>
                          {(['meat', 'dairy', 'pareve', 'fish', 'mixed'] as const).map(v => (
                            <SelectItem key={v} value={v}>{t(`places.meatDairy.${v}`)}</SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                  </div>
                )}

                {category === 'kever' && (
                  <div className="grid sm:grid-cols-2 gap-4">
                    <div className="space-y-2">
                      <Label>{t('places.keverTypeLabel')}</Label>
                      <Select value={watch('kever_type') || 'unknown'} onValueChange={v => setValue('kever_type', v === 'unknown' ? null : v as any)}>
                        <SelectTrigger><SelectValue /></SelectTrigger>
                        <SelectContent>
                          {[...KEVER_TYPES, 'unknown'].map(v => (
                            <SelectItem key={v} value={v}>{t(`places.kever.${v}`)}</SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                    <div className="space-y-2">
                      <Label htmlFor="yahrzeit">{t('places.yahrzeit')}</Label>
                      <Input id="yahrzeit" dir="auto" placeholder={t('places.yahrzeitHint')} {...register('yahrzeit')} />
                    </div>
                  </div>
                )}

                {category === 'hachnasat_orchim' && (
                  <div className="space-y-2">
                    <Label>{t('places.hoTypeLabel')}</Label>
                    <Select value={watch('ho_type') || 'unknown'} onValueChange={v => setValue('ho_type', v === 'unknown' ? null : v as any)}>
                      <SelectTrigger><SelectValue /></SelectTrigger>
                      <SelectContent>
                        {[...HO_TYPES, 'unknown'].map(v => (
                          <SelectItem key={v} value={v}>{t(`places.ho.${v}`)}</SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                )}

                {category === 'shul' && (
                  <div className="space-y-2">
                    <Label>{t('places.nusachLabel')}</Label>
                    <Select value={watch('nusach') || 'unknown'} onValueChange={v => setValue('nusach', v === 'unknown' ? null : v)}>
                      <SelectTrigger><SelectValue /></SelectTrigger>
                      <SelectContent>
                        {[...NUSACHS, 'unknown'].map(v => (
                          <SelectItem key={v} value={v}>{t(`places.nusach.${v}`)}</SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>
                )}

                {category === 'mikvah' && (
                <div className="space-y-2">
                  <Label>{t('submit.type')}</Label>
                  <Select
                    value={mikvahType}
                    onValueChange={(value) => setValue('mikvah_type', value as any)}
                  >
                    <SelectTrigger>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {MIKVAH_TYPES.map(v => (
                        <SelectItem key={v} value={v}>{t(MIKVAH_TYPE_LABEL_KEY[v])}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                )}
              </div>
            )}

            {/* Step 2: Location */}
            {step === 2 && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="flex items-center justify-between">
                  <p className="text-sm text-muted-foreground">{t('submit.selectLocation')}</p>
                  {!selectedLocation && (
                    <span className="text-xs text-muted-foreground bg-muted px-2 py-1 rounded">
                      Click on the map to select location
                    </span>
                  )}
                </div>
                <div className="h-[400px] rounded-lg overflow-hidden border">
                  <MapView
                    mikvahs={[]}
                    onMapClick={handleMapClick}
                    selectedLocation={selectedLocation || undefined}
                    showSearch={true}
                    onLocationSelect={handleLocationSelect}
                    embedded
                  />
                </div>
                {selectedLocation ? (
                  <div className="space-y-2 p-3 bg-green-50 dark:bg-green-950 border border-green-200 dark:border-green-800 rounded-lg">
                    <p className="text-sm font-medium text-green-900 dark:text-green-100">✓ Location Selected</p>
                    <p className="text-xs text-green-700 dark:text-green-300">
                      {address || `${selectedLocation.lat.toFixed(6)}, ${selectedLocation.lng.toFixed(6)}`}
                    </p>
                  </div>
                ) : (
                  <div className="p-3 bg-amber-50 dark:bg-amber-950 border border-amber-200 dark:border-amber-800 rounded-lg">
                    <p className="text-sm text-amber-900 dark:text-amber-100">
                      Please click on the map or search for an address to select a location
                    </p>
                  </div>
                )}
              </div>
            )}

            {/* Step 3: Details - kosher food */}
            {step === 3 && category === 'food' && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="space-y-2">
                  <Label>{t('places.hechsher')}</Label>
                  <p className="text-xs text-muted-foreground">{t('submit.hechsherHint')}</p>
                  <HechsherPicker
                    value={hechsherIds}
                    onChange={ids => setValue('hechsher_ids', ids)}
                    other={watch('hechsher_other') || null}
                    onOtherChange={v => setValue('hechsher_other', v)}
                  />
                </div>
                <div className="space-y-2">
                  <Label>{t('submit.kosherDetails')}</Label>
                  <div className="flex flex-wrap gap-x-4 gap-y-2">
                    {KOSHER_TAGS.map(tag => (
                      <label key={tag} className="flex items-center gap-2 text-sm">
                        <input type="checkbox" checked={kosherTags.includes(tag)}
                          onChange={e => setValue('kosher_tags', e.target.checked ? [...kosherTags, tag] : kosherTags.filter(x => x !== tag))} />
                        {t(`places.tags.${tag}`)}
                      </label>
                    ))}
                  </div>
                  <label className="flex items-center gap-2 text-sm pt-1">
                    <input type="checkbox" checked={kosherTags.includes('kosher_section')}
                      onChange={e => setValue('kosher_tags', e.target.checked ? [...kosherTags, 'kosher_section'] : kosherTags.filter(x => x !== 'kosher_section'))} />
                    {t('places.kosherSectionOnly')}
                  </label>
                </div>
              </div>
            )}

            {/* Step 3: Details - shul */}
            {step === 3 && category === 'shul' && (
              <div className="space-y-2 animate-in fade-in slide-in-from-right-4 duration-300">
                <Label>{t('places.minyanim')}</Label>
                <p className="text-xs text-muted-foreground">{t('submit.minyanHint')}</p>
                <MinyanEditor value={minyanim} onChange={setMinyanim} />
              </div>
            )}

            {/* Step 3: Details - mikvah */}
            {step === 3 && category === 'mikvah' && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="space-y-2">
                  <Label htmlFor="price_info">{t('submit.price')}</Label>
                  <Input id="price_info" {...register('price_info')} />
                </div>

                <div className="space-y-2">
                  <Label htmlFor="directions_parking">{t('submit.parking')}</Label>
                  <Textarea id="directions_parking" {...register('directions_parking')} />
                </div>

                <div className="space-y-2">
                  <Label htmlFor="accessibility_info">{t('submit.accessibility')}</Label>
                  <Textarea id="accessibility_info" {...register('accessibility_info')} />
                </div>
              </div>
            )}

            {/* Step 3: Details - kever / hachnasat orchim: how to get there, access */}
            {step === 3 && (category === 'kever' || category === 'hachnasat_orchim') && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="space-y-2">
                  <Label htmlFor="directions_parking">{t('submit.parking')}</Label>
                  <Textarea id="directions_parking" dir="auto" {...register('directions_parking')} />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="accessibility_info">{t('submit.accessibility')}</Label>
                  <Textarea id="accessibility_info" dir="auto" {...register('accessibility_info')} />
                </div>
              </div>
            )}

            {/* Step 4: Photos */}
            {step === 4 && (
              <div className="space-y-4 animate-in fade-in slide-in-from-right-4 duration-300">
                <div className="space-y-2">
                  <Label>{t('submit.uploadPhotos')}</Label>
                  <Input
                    type="file"
                    accept="image/*"
                    multiple
                    onChange={handlePhotoUpload}
                    disabled={photos.length >= 5}
                  />
                  <p className="text-sm text-muted-foreground">
                    {photos.length}/5 photos uploaded
                  </p>
                </div>

                {photos.length > 0 && (
                  <div className="grid grid-cols-3 gap-4">
                    {photos.map((photo, idx) => (
                      <div key={idx} className="relative aspect-square group">
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img
                          src={URL.createObjectURL(photo)}
                          alt={`Preview ${idx + 1}`}
                          className="w-full h-full object-cover rounded-lg"
                        />
                        <Button
                          type="button"
                          variant="destructive"
                          size="icon"
                          className="absolute top-2 right-2 h-8 w-8 opacity-0 group-hover:opacity-100 transition-opacity"
                          onClick={() => handlePhotoRemove(idx)}
                        >
                          <X className="h-4 w-4" />
                        </Button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

            {/* Navigation Buttons */}
            <div className="flex justify-between pt-4">
              {step > 1 && (
                <Button type="button" variant="outline" onClick={() => setStep(step - 1)}>
                  {t('submit.back')}
                </Button>
              )}
              {step < 4 ? (
                <Button
                  key="next"
                  type="button"
                  onClick={(e) => { e.preventDefault(); setStep(step + 1) }}
                  className="ml-auto"
                  disabled={!isStepValid(step)}
                >
                  {t('submit.next')}
                </Button>
              ) : (
                <Button key="submit" type="submit" disabled={isLoading} className="ml-auto">
                  {isLoading && <Spinner size="sm" className="mr-2" />}
                  {isLoading ? t('submit.submitting') : t('submit.submit')}
                </Button>
              )}
            </div>
          </form>
        </CardContent>
      </Card>
    </div>
  )
}
