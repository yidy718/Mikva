'use client'

import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Input } from '@/components/ui/input'
import { useHechshers } from '@/lib/hooks/useHechshers'

/** Pick hechshers from the admin-kept list (several allowed) + a free-text "other". */
export function HechsherPicker({ value, onChange, other, onOtherChange, includeHidden = false }: {
  value: string[]
  onChange: (ids: string[]) => void
  other: string | null
  onOtherChange: (v: string | null) => void
  includeHidden?: boolean
}) {
  const { t } = useTranslation()
  const { data: list = [] } = useHechshers(includeHidden)
  const [filter, setFilter] = useState('')
  const f = filter.trim().toLowerCase()
  const shown = list.filter(h => value.includes(h.id) || !f ||
    [h.name, h.short_name, h.region].some(x => x?.toLowerCase().includes(f)))
  return (
    <div className="space-y-2">
      {list.length > 8 && (
        <Input placeholder={t('places.findHechsher')} value={filter} onChange={e => setFilter(e.target.value)} />
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-1 max-h-56 overflow-y-auto rounded border p-2">
        {shown.map(h => (
          <label key={h.id} className={`flex items-center gap-2 text-sm py-0.5 ${h.active ? '' : 'opacity-60'}`}>
            <input type="checkbox" checked={value.includes(h.id)}
              onChange={e => onChange(e.target.checked ? [...value, h.id] : value.filter(x => x !== h.id))} />
            <span>{h.short_name ? <><b>{h.short_name}</b> - {h.name}</> : h.name}</span>
          </label>
        ))}
      </div>
      <Input placeholder={t('places.hechsherOther')} value={other || ''} onChange={e => onOtherChange(e.target.value || null)} />
    </div>
  )
}
