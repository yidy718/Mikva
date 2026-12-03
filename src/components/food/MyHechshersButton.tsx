'use client'

import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { BadgeCheck } from 'lucide-react'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { useHechshers } from '@/lib/hooks/useHechshers'
import { useMyHechshers } from '@/lib/hooks/useMyHechshers'

/** Food tab chip: "My hechsherim (3)". Opens a list to tick the ones this person accepts; saved (device + account). */
export function MyHechshersButton({ className = '' }: { className?: string }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const { data: hechshers = [] } = useHechshers()
  const { ids, save, signedIn } = useMyHechshers()
  // only count ones still in the list (a hechsher can be hidden later)
  const active = ids.filter(id => hechshers.some(h => h.id === id))

  const groups = useMemo(() => {
    const by = new Map<string, typeof hechshers>()
    for (const h of hechshers) {
      const r = h.region || ''
      by.set(r, [...(by.get(r) || []), h])
    }
    return [...by.entries()].sort(([a], [b]) => (a ? 0 : 1) - (b ? 0 : 1) || a.localeCompare(b))
  }, [hechshers])

  const toggle = (id: string) => save(ids.includes(id) ? ids.filter(x => x !== id) : [...ids, id])

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-pressed={active.length > 0}
        className={`shrink-0 inline-flex items-center gap-1.5 rounded-full border bg-card/95 backdrop-blur px-3 py-1.5 text-xs font-medium shadow-sm ${active.length ? 'ring-2 ring-primary' : ''} ${className}`}
      >
        <BadgeCheck className="h-3.5 w-3.5" aria-hidden="true" />
        {active.length ? t('places.myHechshers.buttonCount', { count: active.length }) : t('places.myHechshers.button')}
      </button>

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-w-md max-h-[85vh] flex flex-col">
          <DialogHeader>
            <DialogTitle>{t('places.myHechshers.title')}</DialogTitle>
            <DialogDescription>
              {t('places.myHechshers.intro')}{' '}
              {signedIn ? t('places.myHechshers.savedAccount') : t('places.myHechshers.savedDevice')}
            </DialogDescription>
          </DialogHeader>
          <div className="flex-1 overflow-y-auto -mx-1 px-1 space-y-4">
            {groups.map(([region, list]) => (
              <div key={region || '-'}>
                {region && <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground mb-1">{region}</p>}
                <div className="space-y-0.5">
                  {list.map(h => (
                    <label key={h.id} className="flex items-center gap-3 rounded-md px-2 py-2 hover:bg-muted cursor-pointer min-h-[44px]">
                      <input
                        type="checkbox"
                        className="h-4 w-4 shrink-0 accent-primary"
                        checked={ids.includes(h.id)}
                        onChange={() => toggle(h.id)}
                      />
                      <span dir="auto" className="text-sm">
                        {h.short_name ? <><b>{h.short_name}</b> · {h.name}</> : h.name}
                      </span>
                    </label>
                  ))}
                </div>
              </div>
            ))}
          </div>
          <DialogFooter className="flex-row gap-2 sm:justify-between">
            <Button variant="outline" onClick={() => save([])} disabled={!ids.length}>{t('places.myHechshers.showAll')}</Button>
            <Button onClick={() => setOpen(false)}>{t('places.myHechshers.done')}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  )
}
