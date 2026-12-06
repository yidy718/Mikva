import { useQuery } from '@tanstack/react-query'
import { createClient } from '@/lib/supabase/client'
import type { Mikvah } from '@/lib/types'
import type { PlaceCategory } from '@/lib/supabase/database.types'

// Map / list fields only; the details window loads the whole row (useMikvah).
const MAP_FIELDS = 'id,category,name_en,name_he,address,latitude,longitude,phone,mikvah_type,food_types,' +
  'meat_dairy,kosher_tags,hechsher_ids,hechsher_other,nusach,kever_type,yahrzeit,ho_type,mens_mikvah,status,source,created_at,verification_count'
const PAGE = 1000 // the API returns at most 1000 rows per request

/** Approved places of one map tab (a few thousand shuls: loaded in parallel pages). */
export const usePlaces = (category: PlaceCategory, enabled = true) => {
  const supabase = createClient()

  return useQuery({
    queryKey: ['places', category],
    queryFn: async (): Promise<Mikvah[]> => {
      const base = () => supabase.from('places').select(MAP_FIELDS, { count: 'exact' })
        .eq('status', 'approved').eq('category', category).order('id')
      const first = await base().range(0, PAGE - 1)
      if (first.error) throw new Error(`Failed to load places: ${first.error.message}`)
      const total = first.count ?? first.data.length
      const rest = await Promise.all(
        Array.from({ length: Math.max(0, Math.ceil(total / PAGE) - 1) }, (_, i) =>
          base().range((i + 1) * PAGE, (i + 2) * PAGE - 1))
      )
      const bad = rest.find(r => r.error)
      if (bad?.error) throw new Error(`Failed to load places: ${bad.error.message}`)
      return [first.data, ...rest.map(r => r.data || [])].flat() as unknown as Mikvah[]
    },
    enabled,
    staleTime: 10 * 60 * 1000,
    gcTime: 30 * 60 * 1000,
  })
}

export const useMikvahs = () => usePlaces('mikvah')

export const useMikvah = (id: string | undefined) => {
  const supabase = createClient()

  return useQuery({
    queryKey: ['mikvah', id],
    queryFn: async (): Promise<Mikvah | null> => {
      const { data, error } = await supabase
        .from('places')
        .select('*')
        .eq('id', id as string)
        .eq('status', 'approved')
        .single()

      if (error) {
        if (error.code === 'PGRST116') {
          // No rows returned
          return null
        }
        throw new Error(`Failed to fetch mikvah: ${error.message}`)
      }

      return data
    },
    enabled: !!id,
    staleTime: 1 * 60 * 1000, // 1 minute
    gcTime: 5 * 60 * 1000,
  })
}
