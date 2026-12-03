// The three map tabs and the "kind" of a place inside each tab (the quick-filter chips + pin color).
import { Droplets, Landmark, UtensilsCrossed, type LucideIcon } from 'lucide-react'
import { MIKVAH_TYPES, MIKVAH_TYPE_COLOR, MIKVAH_TYPE_LABEL_KEY, isMikvahType } from './mikvah-types'
import type { PlaceCategory } from './supabase/database.types'

export const CATEGORIES: readonly PlaceCategory[] = ['mikvah', 'food', 'shul']
export const isCategory = (v: unknown): v is PlaceCategory =>
  typeof v === 'string' && (CATEGORIES as readonly string[]).includes(v)

export const CATEGORY_ICON: Record<PlaceCategory, LucideIcon> = {
  mikvah: Droplets,
  food: UtensilsCrossed,
  shul: Landmark,
}
export const CATEGORY_LABEL_KEY: Record<PlaceCategory, string> = {
  mikvah: 'places.tabs.mikvah',
  food: 'places.tabs.food',
  shul: 'places.tabs.shul',
}
// cluster bubble colors
export const CATEGORY_GRADIENT: Record<PlaceCategory, string> = {
  mikvah: 'linear-gradient(135deg, #667eea 0%, #764ba2 100%)',
  food: 'linear-gradient(135deg, #fb923c 0%, #c2410c 100%)',
  shul: 'linear-gradient(135deg, #818cf8 0%, #4338ca 100%)',
}

// 'kosher_section' = a regular store that has a kosher section (not a kosher store)
export const FOOD_KINDS = ['restaurant', 'takeout', 'pizza', 'cafe', 'deli', 'bakery', 'butcher', 'grocery', 'caterer', 'kosher_section'] as const
const FOOD_SHOPS = new Set(['bakery', 'butcher', 'grocery'])
export const NUSACHS = ['ashkenaz', 'sefard', 'edot_hamizrach', 'chabad', 'other'] as const

type Kindable = { category?: PlaceCategory | null; as_mikvah?: boolean; mikvah_type?: string | null; food_types?: string[] | null; kosher_tags?: string[] | null; nusach?: string | null }

/**
 * The tab a place shows in. A shul with a men's mikvah also shows in the mikvah tab,
 * as a men's mikvah (the map page marks those copies with as_mikvah).
 */
export function mapCategory(p: Kindable): PlaceCategory {
  return p.as_mikvah ? 'mikvah' : p.category || 'mikvah'
}

/** One kind per place: mikvah type / first food type / nusach. */
export function placeKind(p: Kindable): string {
  if (p.as_mikvah) return 'men_only'
  const cat = p.category || 'mikvah'
  if (cat === 'food') return p.kosher_tags?.includes('kosher_section') ? 'kosher_section' : p.food_types?.[0] || 'restaurant'
  if (cat === 'shul') return p.nusach || 'unknown'
  return isMikvahType(p.mikvah_type) ? p.mikvah_type : 'unknown'
}

export function kindsFor(cat: PlaceCategory): readonly string[] {
  if (cat === 'food') return FOOD_KINDS
  if (cat === 'shul') return [...NUSACHS, 'unknown']
  return MIKVAH_TYPES
}

export function kindLabelKey(cat: PlaceCategory, kind: string): string {
  if (cat === 'food') return `places.food.${kind}`
  if (cat === 'shul') return `places.nusach.${kind}`
  return isMikvahType(kind) ? MIKVAH_TYPE_LABEL_KEY[kind] : MIKVAH_TYPE_LABEL_KEY.unknown
}

/** [normal, selected] pin color */
export function kindColor(cat: PlaceCategory, kind: string): [string, string] {
  if (cat === 'food') return kind === 'kosher_section' ? ['#94a3b8', '#64748b'] : FOOD_SHOPS.has(kind) ? ['#22c55e', '#15803d'] : ['#fb923c', '#ea580c']
  if (cat === 'shul') return kind === 'unknown' ? ['#a5b4fc', '#6366f1'] : ['#6366f1', '#4338ca']
  return MIKVAH_TYPE_COLOR[isMikvahType(kind) ? kind : 'unknown']
}

// Mikvah tab: Women / Men switch. Ones that serve both show in both. Not yet classified ones show under
// Women (most are women's mikvahs) but never under Men (Yidy 2026-12-03).
export const MIKVAH_FOR = ['all', 'women', 'men'] as const
export type MikvahFor = (typeof MIKVAH_FOR)[number]
export function servesFor(kind: string, f: MikvahFor): boolean {
  if (f === 'all' || kind === 'separate_hours' || kind === 'family') return true
  if (f === 'women') return kind === 'women_only' || kind === 'unknown'
  return kind === 'men_only'
}
