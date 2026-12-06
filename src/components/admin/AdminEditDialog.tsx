import { useState, useEffect } from 'react'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import type { Mikvah } from '@/lib/types'
import { useTranslation } from 'react-i18next'
import { MIKVAH_TYPES, MIKVAH_TYPE_LABEL_KEY } from '@/lib/mikvah-types'
import { AdminPhotoEditor } from './AdminPhotoEditor'
import { AdminSourcesEditor } from './AdminSourcesEditor'
import { AdminMergeNearby } from './AdminMergeNearby'
import { FOOD_KINDS, HO_TYPES, KEVER_TYPES, NUSACHS } from '@/lib/place-categories'
import { HechsherPicker } from '@/components/food/HechsherPicker'
import { MinyanEditor, toDrafts, toSchedule, draftsValid, type MinyanDraft } from '@/components/minyanim/MinyanEditor'
import { createClient } from '@/lib/supabase/client'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import type { Minyan } from '@/lib/supabase/database.types'
import type { MeatDairy } from '@/lib/supabase/database.types'

interface AdminEditDialogProps {
  mikvah: Mikvah | null
  open: boolean
  onOpenChange: (open: boolean) => void
  onSave: (mikvahId: string, updates: Partial<Mikvah>) => Promise<void>
  /** a place's owner editing it: no address / map position / kashrus / status / photos (the database refuses them too) */
  limited?: boolean
}

export function AdminEditDialog({ mikvah, open, onOpenChange, onSave, limited = false }: AdminEditDialogProps) {
  const { t } = useTranslation()
  const [editForm, setEditForm] = useState<Partial<Mikvah>>({})
  const [isLoading, setIsLoading] = useState(false)

  const queryClient = useQueryClient()
  // shul: the minyan schedule, loaded when the window opens, saved with the rest
  const [minyanim, setMinyanim] = useState<MinyanDraft[] | null>(null) // null = not loaded: saving leaves times alone
  const [minyanError, setMinyanError] = useState(false)

  useEffect(() => {
    if (mikvah) {
      setEditForm(mikvah)
    }
    setMinyanim(null)
    setMinyanError(false)
    let current = true
    if (mikvah?.category === 'shul') {
      createClient().from('minyanim').select('*').eq('place_id', mikvah.id).order('sort')
        .then(({ data, error }) => {
          if (!current) return
          if (error) setMinyanError(true)
          else setMinyanim(toDrafts((data || []) as Minyan[]))
        })
    }
    return () => { current = false }
  }, [mikvah])

  const handleSave = async () => {
    if (!mikvah) return
    if (minyanim && !draftsValid(minyanim)) {
      toast.error(t('minyan.fixRows'))
      return
    }

    setIsLoading(true)
    try {
      if (mikvah.category === 'shul' && minyanim) {
        const { error } = await createClient().rpc('replace_minyanim', { p_place: mikvah.id, p_schedule: toSchedule(minyanim) })
        if (error) {
          toast.error(`${t('minyan.saveFailed')}: ${error.message}`)
          return
        }
        queryClient.invalidateQueries({ queryKey: ['minyanim', mikvah.id] })
      }
      await onSave(mikvah.id, editForm)
      onOpenChange(false)
    } catch (error) {
      console.error('Failed to save:', error)
    } finally {
      setIsLoading(false)
    }
  }

  const handleClose = () => {
    setEditForm({})
    onOpenChange(false)
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Edit {mikvah?.name_en || "place"}</DialogTitle>
          <DialogDescription>
            {limited ? t('claims.ownerEditHint') : t('places.editHint')}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div>
              <Label htmlFor="name_en">Name (English) *</Label>
              <Input
                id="name_en"
                value={editForm.name_en || ''}
                onChange={(e) => setEditForm({ ...editForm, name_en: e.target.value })}
              />
            </div>
            <div>
              <Label htmlFor="name_he">Name (Hebrew)</Label>
              <Input
                id="name_he"
                value={editForm.name_he || ''}
                onChange={(e) => setEditForm({ ...editForm, name_he: e.target.value })}
              />
            </div>
          </div>

          {!limited && (<>
          <div>
            <Label htmlFor="address">Address *</Label>
            <Input
              id="address"
              value={editForm.address || ''}
              onChange={(e) => setEditForm({ ...editForm, address: e.target.value })}
            />
          </div>

          <div className="grid grid-cols-2 gap-4">
            <div>
              <Label htmlFor="latitude">Latitude *</Label>
              <Input
                id="latitude"
                type="number"
                step="0.000001"
                value={editForm.latitude || ''}
                onChange={(e) =>
                  setEditForm({ ...editForm, latitude: parseFloat(e.target.value) || 0 })
                }
              />
            </div>
            <div>
              <Label htmlFor="longitude">Longitude *</Label>
              <Input
                id="longitude"
                type="number"
                step="0.000001"
                value={editForm.longitude || ''}
                onChange={(e) =>
                  setEditForm({ ...editForm, longitude: parseFloat(e.target.value) || 0 })
                }
              />
            </div>
          </div>
          </>)}

          <div className="grid grid-cols-2 gap-4">
            <div>
              <Label htmlFor="phone">Phone</Label>
              <Input
                id="phone"
                value={editForm.phone || ''}
                onChange={(e) => setEditForm({ ...editForm, phone: e.target.value })}
              />
            </div>
            <div>
              <Label htmlFor="website">Website</Label>
              <Input
                id="website"
                type="url"
                placeholder="https://"
                value={editForm.website || ''}
                onChange={(e) => setEditForm({ ...editForm, website: e.target.value.trim() || null })}
              />
            </div>
            {(editForm.category === 'food' || editForm.category === 'shul') && (
              <div>
                <Label htmlFor="shabbat_meals">{t('places.shabbatMeals.label')}</Label>
                <Textarea
                  id="shabbat_meals"
                  rows={2}
                  placeholder={t('places.shabbatMeals.hint')}
                  value={editForm.shabbat_meals || ''}
                  onChange={(e) => setEditForm({ ...editForm, shabbat_meals: e.target.value || null })}
                />
              </div>
            )}
            {(editForm.category || 'mikvah') === 'mikvah' && (
            <div>
              <Label htmlFor="type">Type *</Label>
              <Select
                value={editForm.mikvah_type || 'unknown'}
                onValueChange={(value: any) => setEditForm({ ...editForm, mikvah_type: value })}
              >
                <SelectTrigger>
                  <SelectValue placeholder="Select type" />
                </SelectTrigger>
                <SelectContent>
                  {MIKVAH_TYPES.map(v => (
                    <SelectItem key={v} value={v}>{t(MIKVAH_TYPE_LABEL_KEY[v])}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            )}
            {editForm.category === 'shul' && (
            <div>
              <Label>{t('places.nusachLabel')}</Label>
              <Select
                value={editForm.nusach || 'unknown'}
                onValueChange={v => setEditForm({ ...editForm, nusach: v === 'unknown' ? null : v })}
              >
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>
                  {[...NUSACHS, 'unknown'].map(v => (
                    <SelectItem key={v} value={v}>{t(`places.nusach.${v}`)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            )}
            {editForm.category === 'kever' && (
            <>
            <div>
              <Label>{t('places.keverTypeLabel')}</Label>
              <Select
                value={editForm.kever_type || 'unknown'}
                onValueChange={v => setEditForm({ ...editForm, kever_type: v === 'unknown' ? null : v as any })}
              >
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>
                  {[...KEVER_TYPES, 'unknown'].map(v => (
                    <SelectItem key={v} value={v}>{t(`places.kever.${v}`)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div>
              <Label htmlFor="yahrzeit">{t('places.yahrzeit')}</Label>
              <Input
                id="yahrzeit"
                dir="auto"
                placeholder={t('places.yahrzeitHint')}
                value={editForm.yahrzeit || ''}
                onChange={(e) => setEditForm({ ...editForm, yahrzeit: e.target.value || null })}
              />
            </div>
            </>
            )}
            {editForm.category === 'hachnasat_orchim' && (
            <div>
              <Label>{t('places.hoTypeLabel')}</Label>
              <Select
                value={editForm.ho_type || 'unknown'}
                onValueChange={v => setEditForm({ ...editForm, ho_type: v === 'unknown' ? null : v as any })}
              >
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>
                  {[...HO_TYPES, 'unknown'].map(v => (
                    <SelectItem key={v} value={v}>{t(`places.ho.${v}`)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            )}
            {editForm.category === 'food' && (
            <div>
              <Label>{t('places.tabs.food')}</Label>
              <Select
                value={editForm.food_types?.[0] || 'restaurant'}
                onValueChange={v => setEditForm({ ...editForm, food_types: [v] })}
              >
                <SelectTrigger><SelectValue /></SelectTrigger>
                <SelectContent>
                  {FOOD_KINDS.filter(k => k !== 'kosher_section').map(v => (
                    <SelectItem key={v} value={v}>{t(`places.food.${v}`)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            )}
          </div>

          <div>
            <Label htmlFor="hours">Hours of Operation</Label>
            <Textarea
              id="hours"
              placeholder="e.g., Mon-Fri: 9am-9pm, Sat: Closed"
              value={
                typeof editForm.hours_of_operation === 'string'
                  ? editForm.hours_of_operation
                  : editForm.hours_of_operation && Object.keys(editForm.hours_of_operation).length > 0
                  ? JSON.stringify(editForm.hours_of_operation)
                  : ''
              }
              onChange={(e) => setEditForm({ ...editForm, hours_of_operation: e.target.value })}
              rows={3}
            />
          </div>

          {!limited && editForm.category === 'food' && (
            <div className="space-y-3 rounded-lg border p-3">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <Label>{t('places.meatDairyLabel')}</Label>
                  <Select
                    value={editForm.meat_dairy || 'none'}
                    onValueChange={v => setEditForm({ ...editForm, meat_dairy: v === 'none' ? null : (v as MeatDairy) })}
                  >
                    <SelectTrigger><SelectValue /></SelectTrigger>
                    <SelectContent>
                      <SelectItem value="none">-</SelectItem>
                      {(['meat', 'dairy', 'pareve', 'fish', 'mixed'] as const).map(v => (
                        <SelectItem key={v} value={v}>{t(`places.meatDairy.${v}`)}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <label className="flex items-center gap-2 text-sm sm:mt-7">
                  <input
                    type="checkbox"
                    checked={!!editForm.kosher_tags?.includes('kosher_section')}
                    onChange={e => setEditForm({
                      ...editForm,
                      kosher_tags: e.target.checked
                        ? [...(editForm.kosher_tags || []).filter(x => x !== 'kosher_section'), 'kosher_section']
                        : (editForm.kosher_tags || []).filter(x => x !== 'kosher_section'),
                    })}
                  />
                  {t('places.kosherSectionOnly')}
                </label>
              </div>
              <div>
                <Label>{t('places.hechsher')}</Label>
                <div className="mt-1">
                  <HechsherPicker
                    includeHidden
                    value={editForm.hechsher_ids || []}
                    onChange={ids => setEditForm({ ...editForm, hechsher_ids: ids })}
                    other={editForm.hechsher_other || null}
                    onOtherChange={v => setEditForm({ ...editForm, hechsher_other: v })}
                  />
                </div>
              </div>
            </div>
          )}

          {editForm.category === 'shul' && (
            <div className="space-y-2">
              <Label>{t('places.minyanim')}</Label>
              {minyanim ? <MinyanEditor value={minyanim} onChange={setMinyanim} />
                : <p className="text-sm text-muted-foreground">{minyanError ? t('minyan.loadFailed') : t('common.loading')}</p>}
            </div>
          )}

          {(editForm.category || 'mikvah') === 'mikvah' && (
          <div>
            <Label htmlFor="price">Price Info</Label>
            <Input
              id="price"
              value={editForm.price_info || ''}
              onChange={(e) => setEditForm({ ...editForm, price_info: e.target.value })}
            />
          </div>
          )}

          <div>
            <Label htmlFor="directions">Directions & Parking</Label>
            <Textarea
              id="directions"
              value={editForm.directions_parking || ''}
              onChange={(e) => setEditForm({ ...editForm, directions_parking: e.target.value })}
              rows={3}
            />
          </div>

          <div>
            <Label htmlFor="accessibility">Accessibility Info</Label>
            <Textarea
              id="accessibility"
              value={editForm.accessibility_info || ''}
              onChange={(e) => setEditForm({ ...editForm, accessibility_info: e.target.value })}
              rows={3}
            />
          </div>

          {!limited && (<>
          <div>
            <Label htmlFor="status">Status</Label>
            <Select
              value={editForm.status}
              onValueChange={(value: any) => setEditForm({ ...editForm, status: value })}
            >
              <SelectTrigger>
                <SelectValue placeholder="Select status" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="pending">Pending</SelectItem>
                <SelectItem value="approved">Approved</SelectItem>
                <SelectItem value="rejected">Rejected</SelectItem>
              </SelectContent>
            </Select>
          </div>

          {mikvah && <AdminSourcesEditor placeId={mikvah.id} category={editForm.category} />}
          {mikvah && mikvah.latitude != null && mikvah.longitude != null && (
            <AdminMergeNearby place={{ id: mikvah.id, category: mikvah.category, latitude: mikvah.latitude, longitude: mikvah.longitude, name_en: mikvah.name_en, inside_place_id: mikvah.inside_place_id }} />
          )}

          {mikvah && (
            <AdminPhotoEditor
              mikvahId={mikvah.id}
              photos={editForm.photos || []}
              onChange={photos => setEditForm({ ...editForm, photos })}
            />
          )}
          </>)}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={handleClose} disabled={isLoading}>
            Cancel
          </Button>
          <Button onClick={handleSave} disabled={isLoading}>
            {isLoading ? 'Saving...' : 'Save Changes'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
