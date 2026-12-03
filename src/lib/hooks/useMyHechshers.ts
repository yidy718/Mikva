'use client'

import { useCallback, useEffect, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createClient } from '@/lib/supabase/client'
import { useAuth } from '@/lib/hooks/useAuth'

const KEY = 'myHechshers'
const EVENT = 'myHechshers:change' // keeps every open component in step on this page

function readLocal(): string[] {
  if (typeof window === 'undefined') return []
  try {
    const v = JSON.parse(localStorage.getItem(KEY) || '[]')
    return Array.isArray(v) ? v.filter(x => typeof x === 'string') : []
  } catch { return [] }
}

function writeLocal(ids: string[]) {
  try { localStorage.setItem(KEY, JSON.stringify(ids)) } catch { /* private mode: this visit only */ }
  window.dispatchEvent(new Event(EVENT))
}

/**
 * The hechsherim this person accepts (empty = show all). Kept on the device; when logged in, also in
 * user_preferences, so it follows them. The account wins when both exist; a device choice made before
 * logging in is copied up when the account has none.
 */
export function useMyHechshers() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [ids, setIds] = useState<string[]>([])

  useEffect(() => {
    setIds(readLocal())
    const sync = () => setIds(readLocal())
    window.addEventListener(EVENT, sync)
    window.addEventListener('storage', sync)
    return () => { window.removeEventListener(EVENT, sync); window.removeEventListener('storage', sync) }
  }, [])

  const { data: saved } = useQuery({
    queryKey: ['my-hechshers', user?.id],
    enabled: !!user?.id,
    staleTime: 10 * 60 * 1000,
    queryFn: async () => {
      const { data, error } = await createClient()
        .from('user_preferences').select('accepted_hechshers').eq('user_id', user!.id).maybeSingle()
      if (error) throw error
      return data ? data.accepted_hechshers : null // null = no row yet
    },
  })

  const save = useCallback(async (next: string[]) => {
    writeLocal(next)
    if (!user?.id) return
    const { error } = await createClient().from('user_preferences')
      .upsert({ user_id: user.id, accepted_hechshers: next, updated_at: new Date().toISOString() })
    if (!error) queryClient.setQueryData(['my-hechshers', user.id], next)
  }, [user?.id, queryClient])

  // account <-> device, once the account's row has loaded
  useEffect(() => {
    if (saved === undefined || !user?.id) return
    const local = readLocal()
    if (saved === null) { if (local.length) save(local) }
    else if (JSON.stringify(saved) !== JSON.stringify(local)) writeLocal(saved)
  }, [saved, user?.id, save])

  return { ids, save, signedIn: !!user?.id }
}
