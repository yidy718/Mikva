'use client'

import { useState } from 'react'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Badge } from '@/components/ui/badge'
import { Eye, EyeOff, Pencil, Plus, Check, X } from 'lucide-react'
import { toast } from 'sonner'
import { useHechshers, useSaveHechsher, type HechsherInput } from '@/lib/hooks/useHechshers'
import type { Hechsher } from '@/lib/supabase/database.types'

const empty: HechsherInput = { name: '', short_name: '', region: '', sort: 100, active: true }

function Fields({ value, onChange }: { value: HechsherInput; onChange: (v: HechsherInput) => void }) {
  return (
    <div className="grid grid-cols-1 sm:grid-cols-[2fr_1fr_1fr_5rem] gap-2 flex-1">
      <Input aria-label="Full name" placeholder="Full name (Orthodox Union)" value={value.name}
        onChange={e => onChange({ ...value, name: e.target.value })} />
      <Input aria-label="Symbol" placeholder="Symbol (OU)" value={value.short_name || ''}
        onChange={e => onChange({ ...value, short_name: e.target.value })} />
      <Input aria-label="Region" placeholder="Region (USA)" value={value.region || ''}
        onChange={e => onChange({ ...value, region: e.target.value })} />
      <Input aria-label="Order" type="number" title="Order in the list (lower = higher up)" value={value.sort}
        onChange={e => onChange({ ...value, sort: Number(e.target.value) || 0 })} />
    </div>
  )
}

export function AdminHechsherList() {
  const { data: list = [], isLoading } = useHechshers(true)
  const save = useSaveHechsher()
  const [draft, setDraft] = useState<HechsherInput>(empty)
  const [editing, setEditing] = useState<HechsherInput | null>(null)

  const add = () =>
    save.mutate(draft, { onSuccess: () => { toast.success(`Added ${draft.name.trim()}`); setDraft(empty) } })
  const saveEdit = () =>
    editing && save.mutate(editing, { onSuccess: () => { toast.success('Saved'); setEditing(null) } })
  const toggle = (h: Hechsher) =>
    save.mutate({ id: h.id, name: h.name, short_name: h.short_name, region: h.region, sort: h.sort, active: !h.active })

  return (
    <Card>
      <CardHeader>
        <CardTitle>Hechshers ({list.filter(h => h.active).length})</CardTitle>
        <CardDescription>
          The list people pick from when they add kosher food. Hide one instead of deleting it, so places that
          have it keep it.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <form className="flex flex-col sm:flex-row gap-2" onSubmit={e => { e.preventDefault(); add() }}>
          <Fields value={draft} onChange={setDraft} />
          <Button type="submit" disabled={!draft.name.trim() || save.isPending}>
            <Plus className="h-4 w-4 me-1" /> Add
          </Button>
        </form>

        {isLoading ? (
          <p className="text-muted-foreground">Loading...</p>
        ) : (
          <ul className="divide-y rounded-lg border">
            {list.map(h => (
              <li key={h.id} className={`flex flex-col sm:flex-row sm:items-center gap-2 p-3 ${h.active ? '' : 'opacity-50'}`}>
                {editing?.id === h.id ? (
                  <>
                    <Fields value={editing} onChange={setEditing} />
                    <div className="flex gap-1">
                      <Button size="sm" onClick={saveEdit} disabled={!editing.name.trim() || save.isPending}>
                        <Check className="h-4 w-4 me-1" /> Save
                      </Button>
                      <Button size="sm" variant="outline" onClick={() => setEditing(null)} aria-label="Cancel">
                        <X className="h-4 w-4" />
                      </Button>
                    </div>
                  </>
                ) : (
                  <>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        {h.short_name && <Badge variant="secondary">{h.short_name}</Badge>}
                        <span className="font-medium">{h.name}</span>
                        {!h.active && <Badge variant="outline">Hidden</Badge>}
                      </div>
                      {h.region && <p className="text-xs text-muted-foreground mt-0.5">{h.region}</p>}
                    </div>
                    <div className="flex gap-1">
                      <Button size="sm" variant="outline" onClick={() => setEditing({
                        id: h.id, name: h.name, short_name: h.short_name, region: h.region, sort: h.sort, active: h.active,
                      })}>
                        <Pencil className="h-4 w-4 me-1" /> Edit
                      </Button>
                      <Button size="sm" variant="outline" onClick={() => toggle(h)} disabled={save.isPending}>
                        {h.active
                          ? <><EyeOff className="h-4 w-4 me-1" /> Hide</>
                          : <><Eye className="h-4 w-4 me-1" /> Show</>}
                      </Button>
                    </div>
                  </>
                )}
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  )
}
