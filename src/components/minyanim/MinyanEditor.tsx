'use client'

import { useTranslation } from 'react-i18next'
import { Copy, Plus, Trash2 } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { PRAYERS } from '@/lib/minyanim'
import type { Minyan, Prayer, Zman } from '@/lib/supabase/database.types'

export const ZMANIM: Zman[] = ['alos', 'sunrise', 'chatzos', 'mincha_gedola', 'plag', 'sunset', 'tzeis']

/** One row being edited. fixed_time is 'HH:MM'. */
export type MinyanDraft = {
  key: string
  prayer: Prayer
  days: number[]
  time_type: 'fixed' | 'zman'
  fixed_time: string | null
  zman: Zman | null
  offset_minutes: number
  notes: string | null
}

const newKey = () => Math.random().toString(36).slice(2)

export function toDrafts(rows: Pick<Minyan, 'prayer' | 'days' | 'time_type' | 'fixed_time' | 'zman' | 'offset_minutes' | 'notes'>[]): MinyanDraft[] {
  return rows.map(r => ({
    key: newKey(), prayer: r.prayer, days: [...r.days], time_type: r.time_type,
    fixed_time: r.fixed_time ? r.fixed_time.slice(0, 5) : null, zman: r.zman,
    offset_minutes: r.offset_minutes, notes: r.notes,
  }))
}

/** -> the JSON the database functions take (replace_minyanim / minyan_suggestions.schedule) */
export function toSchedule(drafts: MinyanDraft[]) {
  return drafts.map(({ key: _k, ...r }) => ({
    ...r,
    fixed_time: r.time_type === 'fixed' ? r.fixed_time : null,
    zman: r.time_type === 'zman' ? r.zman : null,
    offset_minutes: r.time_type === 'zman' ? r.offset_minutes : 0,
    notes: r.notes?.trim() || null,
  }))
}

export const draftProblem = (d: MinyanDraft) =>
  d.days.length === 0 ? 'days' : d.time_type === 'fixed' ? (!d.fixed_time ? 'time' : null) : (!d.zman ? 'zman' : null)
export const draftsValid = (drafts: MinyanDraft[]) => drafts.every(d => !draftProblem(d))

const PRESETS: { key: string; days: number[] }[] = [
  { key: 'sunThu', days: [0, 1, 2, 3, 4] },
  { key: 'sunFri', days: [0, 1, 2, 3, 4, 5] },
]

export function MinyanEditor({ value, onChange }: { value: MinyanDraft[]; onChange: (v: MinyanDraft[]) => void }) {
  const { t } = useTranslation()
  const set = (key: string, patch: Partial<MinyanDraft>) =>
    onChange(value.map(d => (d.key === key ? { ...d, ...patch } : d)))
  const add = () => onChange([...value, {
    key: newKey(), prayer: 'shacharis', days: [0, 1, 2, 3, 4], time_type: 'fixed', fixed_time: '07:00',
    zman: null, offset_minutes: 0, notes: null,
  }])

  return (
    <div className="space-y-3">
      {value.length === 0 && <p className="text-sm text-muted-foreground">{t('places.noMinyanim')}</p>}
      {value.map(d => {
        const problem = draftProblem(d)
        return (
          <div key={d.key} className={`rounded-lg border p-3 space-y-2 ${problem ? 'border-destructive' : ''}`}>
            <div className="flex flex-wrap gap-2 items-center">
              <Select value={d.prayer} onValueChange={v => set(d.key, { prayer: v as Prayer })}>
                <SelectTrigger className="w-44" aria-label={t('minyan.tefillah')}><SelectValue /></SelectTrigger>
                <SelectContent>
                  {PRAYERS.map(p => <SelectItem key={p} value={p}>{t(`places.prayer.${p}`)}</SelectItem>)}
                </SelectContent>
              </Select>

              <div className="flex rounded-md border p-0.5 text-sm">
                {(['fixed', 'zman'] as const).map(tt => (
                  <button key={tt} type="button" onClick={() => set(d.key, { time_type: tt, zman: tt === 'zman' ? (d.zman || 'sunset') : d.zman })}
                    className={`px-2.5 py-1 rounded ${d.time_type === tt ? 'bg-primary text-primary-foreground' : ''}`}>
                    {t(`minyan.${tt}`)}
                  </button>
                ))}
              </div>

              {d.time_type === 'fixed' ? (
                <Input type="time" className="w-32" aria-label={t('minyan.fixed')} value={d.fixed_time || ''}
                  onChange={e => set(d.key, { fixed_time: e.target.value || null })} />
              ) : (
                <div className="flex flex-wrap gap-1.5 items-center">
                  <Input type="number" min={0} max={180} className="w-20" aria-label={t('minyan.minutes')}
                    value={Math.abs(d.offset_minutes)}
                    onChange={e => {
                      const n = Math.min(180, Math.max(0, Number(e.target.value) || 0))
                      set(d.key, { offset_minutes: d.offset_minutes < 0 ? -n : n })
                    }} />
                  <span className="text-sm">{t('minyan.min')}</span>
                  <Select value={d.offset_minutes < 0 ? 'before' : 'after'}
                    onValueChange={v => set(d.key, { offset_minutes: v === 'before' ? -Math.abs(d.offset_minutes) : Math.abs(d.offset_minutes) })}>
                    <SelectTrigger className="w-28"><SelectValue /></SelectTrigger>
                    <SelectContent>
                      <SelectItem value="before">{t('minyan.before')}</SelectItem>
                      <SelectItem value="after">{t('minyan.after')}</SelectItem>
                    </SelectContent>
                  </Select>
                  <Select value={d.zman || 'sunset'} onValueChange={v => set(d.key, { zman: v as Zman })}>
                    <SelectTrigger className="w-40" aria-label={t('minyan.zman')}><SelectValue /></SelectTrigger>
                    <SelectContent>
                      {ZMANIM.map(z => <SelectItem key={z} value={z}>{t(`places.zman.${z}`)}</SelectItem>)}
                    </SelectContent>
                  </Select>
                </div>
              )}

              <div className="ms-auto flex gap-1">
                <Button type="button" size="icon" variant="ghost" aria-label={t('minyan.copy')} title={t('minyan.copy')}
                  onClick={() => onChange([...value, { ...d, key: newKey() }])}>
                  <Copy className="h-4 w-4" />
                </Button>
                <Button type="button" size="icon" variant="ghost" aria-label={t('minyan.remove')} title={t('minyan.remove')}
                  onClick={() => onChange(value.filter(x => x.key !== d.key))}>
                  <Trash2 className="h-4 w-4" />
                </Button>
              </div>
            </div>

            <div className="flex flex-wrap gap-1 items-center">
              {[0, 1, 2, 3, 4, 5, 6].map(n => {
                const on = d.days.includes(n)
                return (
                  <button key={n} type="button" aria-pressed={on}
                    onClick={() => set(d.key, { days: on ? d.days.filter(x => x !== n) : [...d.days, n].sort() })}
                    className={`h-8 min-w-9 px-2 rounded-md border text-xs font-medium ${on ? 'bg-primary text-primary-foreground border-primary' : ''}`}>
                    {t(`places.days.${n}`)}
                  </button>
                )
              })}
              <span className="mx-1 text-muted-foreground">|</span>
              {PRESETS.map(p => (
                <button key={p.key} type="button" onClick={() => set(d.key, { days: p.days })}
                  className="h-8 px-2 rounded-md text-xs text-primary hover:bg-primary/10">
                  {t(`minyan.presets.${p.key}`)}
                </button>
              ))}
            </div>

            <Input placeholder={t('minyan.notes')} value={d.notes || ''} onChange={e => set(d.key, { notes: e.target.value || null })} />
            {problem && <p className="text-xs text-destructive">{t(`minyan.problem.${problem}`)}</p>}
          </div>
        )
      })}
      <Button type="button" variant="outline" onClick={add}>
        <Plus className="h-4 w-4 me-1" /> {t('minyan.add')}
      </Button>
      <p className="text-xs text-muted-foreground">{t('minyan.zmanNote')}</p>
    </div>
  )
}
