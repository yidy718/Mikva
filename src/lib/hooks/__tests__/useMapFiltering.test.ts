import { renderHook } from '@testing-library/react'
import { useMapFiltering } from '../useMapFiltering'
import type { Mikvah } from '@/lib/types'

const place = (id: string, hechsher_ids: string[] | null) =>
  ({ id, name_en: id, address: '', hechsher_ids, category: 'food' } as unknown as Mikvah)
const places = [place('mk', ['h-mk']), place('both', ['h-mk', 'h-cor']), place('cor', ['h-cor']), place('none', null)]
const base = { types: [], searchQuery: '', sortBy: 'nearest' as const }

describe('My hechsherim filter', () => {
  it('shows everything when none are picked', () => {
    const { result } = renderHook(() => useMapFiltering({ mikvahs: places, filters: { ...base, acceptedHechshers: [] } }))
    expect(result.current.filteredMikvahs.map(p => p.id)).toEqual(['mk', 'both', 'cor', 'none'])
  })
  it('keeps places with any accepted hechsher, drops places with none', () => {
    const { result } = renderHook(() => useMapFiltering({ mikvahs: places, filters: { ...base, acceptedHechshers: ['h-mk'] } }))
    expect(result.current.filteredMikvahs.map(p => p.id)).toEqual(['mk', 'both'])
  })
})
