export type Json =
  | string
  | number
  | boolean
  | null
  | { [key: string]: Json | undefined }
  | Json[]

export type MikvahType = 'men_only' | 'women_only' | 'separate_hours' | 'family' | 'unknown'
export type MikvahStatus = 'pending' | 'approved' | 'rejected'
export type UserRole = 'user' | 'admin'
export type PlaceCategory = 'mikvah' | 'food' | 'shul' | 'kever' | 'hachnasat_orchim'
export type MeatDairy = 'meat' | 'dairy' | 'pareve' | 'fish' | 'mixed'
export type Prayer = 'shacharis' | 'vasikin' | 'mincha' | 'maariv' | 'mincha_maariv' | 'kabbalas_shabbos'
export type Zman = 'alos' | 'sunrise' | 'chatzos' | 'mincha_gedola' | 'plag' | 'sunset' | 'tzeis'

export interface Database {
  public: {
    Tables: {
      places: {
        Row: {
          id: string
          name_en: string
          name_he: string | null
          address: string
          latitude: number
          longitude: number
          phone: string | null
          hours_of_operation: Json
          price_info: string | null
          mikvah_type: MikvahType
          photos: string[]
          external_photo: { url: string; credit: string; link: string } | null
          shabbat_meals: string | null // how its Shabbat meals work; null = not known
          directions_parking: string | null
          accessibility_info: string | null
          status: MikvahStatus
          submitted_by: string | null
          created_at: string
          updated_at: string
          category: PlaceCategory
          food_types: string[]
          meat_dairy: MeatDairy | null
          kosher_tags: string[]
          hechsher_ids: string[]
          hechsher_other: string | null
          nusach: string | null
          kever_type: 'ohel' | 'grave' | 'cemetery' | null
          yahrzeit: string | null // as written, e.g. "21 Adar"
          ho_type: 'meals' | 'lodging' | 'both' | null // hachnasat orchim
          mens_mikvah: boolean | null // a shul with a men's mikvah (null = nobody said)
          mens_mikvah_when: string[] // weekday_mornings, weekdays_all_day, shabbat_morning, erev_shabbat, erev_yom_tov, by_arrangement
          mens_mikvah_notes: string | null
          inside_place_id: string | null
          merged_into: string | null
          source: string // 'user', 'osm', or a kashrus agency key such as 'mk' (src/lib/certifiers.ts)
          external_id: string | null
          website: string | null
          verification_count: number | null
          last_verified_at: string | null
        }
        Insert: {
          id?: string
          name_en: string
          name_he?: string | null
          address: string
          latitude: number
          longitude: number
          phone?: string | null
          hours_of_operation?: Json
          price_info?: string | null
          mikvah_type: MikvahType
          photos?: string[]
          external_photo?: { url: string; credit: string; link: string } | null
          shabbat_meals?: string | null // how its Shabbat meals work; null = not known
          directions_parking?: string | null
          accessibility_info?: string | null
          status?: MikvahStatus
          submitted_by?: string | null
          created_at?: string
          updated_at?: string
          category?: PlaceCategory
          food_types?: string[]
          meat_dairy?: MeatDairy | null
          kosher_tags?: string[]
          hechsher_ids?: string[]
          hechsher_other?: string | null
          nusach?: string | null
          kever_type?: 'ohel' | 'grave' | 'cemetery' | null
          yahrzeit?: string | null
          ho_type?: 'meals' | 'lodging' | 'both' | null
          mens_mikvah?: boolean | null // a shul with a men's mikvah (null = nobody said)
          mens_mikvah_when?: string[] // weekday_mornings, weekdays_all_day, shabbat_morning, erev_shabbat, erev_yom_tov, by_arrangement
          mens_mikvah_notes?: string | null
          inside_place_id?: string | null
          merged_into?: string | null
        }
        Update: {
          id?: string
          name_en?: string
          name_he?: string | null
          address?: string
          latitude?: number
          longitude?: number
          phone?: string | null
          hours_of_operation?: Json
          price_info?: string | null
          mikvah_type?: MikvahType
          photos?: string[]
          external_photo?: { url: string; credit: string; link: string } | null
          shabbat_meals?: string | null // how its Shabbat meals work; null = not known
          directions_parking?: string | null
          accessibility_info?: string | null
          status?: MikvahStatus
          submitted_by?: string | null
          created_at?: string
          updated_at?: string
          category?: PlaceCategory
          food_types?: string[]
          meat_dairy?: MeatDairy | null
          kosher_tags?: string[]
          hechsher_ids?: string[]
          hechsher_other?: string | null
          nusach?: string | null
          kever_type?: 'ohel' | 'grave' | 'cemetery' | null
          yahrzeit?: string | null
          ho_type?: 'meals' | 'lodging' | 'both' | null
          mens_mikvah?: boolean | null // a shul with a men's mikvah (null = nobody said)
          mens_mikvah_when?: string[] // weekday_mornings, weekdays_all_day, shabbat_morning, erev_shabbat, erev_yom_tov, by_arrangement
          mens_mikvah_notes?: string | null
          inside_place_id?: string | null
          merged_into?: string | null
        }
      }
      hechshers: {
        Row: {
          id: string
          name: string
          short_name: string | null
          region: string | null
          logo_url: string | null
          active: boolean
          sort: number
          created_at: string
          updated_at: string
        }
        Insert: {
          id?: string
          name: string
          short_name?: string | null
          region?: string | null
          logo_url?: string | null
          active?: boolean
          sort?: number
        }
        Update: {
          name?: string
          short_name?: string | null
          region?: string | null
          logo_url?: string | null
          active?: boolean
          sort?: number
        }
      }
      minyanim: {
        Row: {
          id: string
          place_id: string
          prayer: Prayer
          days: number[] // 0=Sunday .. 5=Friday, 6=Shabbos
          time_type: 'fixed' | 'zman'
          fixed_time: string | null // 'HH:MM:SS'
          zman: Zman | null
          offset_minutes: number
          notes: string | null
          sort: number
          created_at: string
          updated_at: string
        }
        Insert: {
          id?: string
          place_id: string
          prayer: Prayer
          days: number[]
          time_type?: 'fixed' | 'zman'
          fixed_time?: string | null
          zman?: Zman | null
          offset_minutes?: number
          notes?: string | null
          sort?: number
        }
        Update: {
          prayer?: Prayer
          days?: number[]
          time_type?: 'fixed' | 'zman'
          fixed_time?: string | null
          zman?: Zman | null
          offset_minutes?: number
          notes?: string | null
          sort?: number
        }
      }
      place_sources: {
        Row: {
          id: string
          place_id: string
          source: string // mk, osm, ...
          external_id: string | null
          url: string | null
          certificate_url: string | null
          details: Json
          seen_at: string // last time the source still listed the place
          created_at: string
        }
        Insert: {
          place_id: string
          source: string
          external_id?: string | null
          url?: string | null
          certificate_url?: string | null
          details?: Json
          seen_at?: string
        }
        Update: {
          external_id?: string | null
          url?: string | null
          certificate_url?: string | null
          details?: Json
          seen_at?: string
        }
      }
      user_roles: {
        Row: {
          user_id: string
          role: UserRole
          created_at: string
          updated_at: string
        }
        Insert: {
          user_id: string
          role?: UserRole
          created_at?: string
          updated_at?: string
        }
        Update: {
          user_id?: string
          role?: UserRole
          created_at?: string
          updated_at?: string
        }
      }
      user_favorites: {
        Row: {
          id: string
          user_id: string
          mikvah_id: string
          created_at: string
        }
        Insert: {
          id?: string
          user_id: string
          mikvah_id: string
          created_at?: string
        }
        Update: {
          id?: string
          user_id?: string
          mikvah_id?: string
          created_at?: string
        }
      }
      place_quick_edits: {
        Row: {
          id: string
          place_id: string
          user_id: string
          field: 'mens_mikvah' | 'mikvah_type'
          old_value: Json
          new_value: Json
          created_at: string
          undone_at: string | null
          undone_by: string | null
        }
        Insert: Record<string, never> // rows come only from set_mens_mikvah / set_mikvah_for
        Update: Record<string, never>
      }
      community_links: {
        Row: {
          id: string
          name: string
          url: string
          kind: 'whatsapp' | 'telegram' | 'facebook' | 'website' | 'other'
          area_name: string | null
          latitude: number
          longitude: number
          radius_km: number
          note: string | null
          show_from: string | null
          show_until: string | null
          active: boolean
          created_at: string
          created_by: string | null
        }
        Insert: {
          name: string
          url: string
          latitude: number
          longitude: number
          kind?: 'whatsapp' | 'telegram' | 'facebook' | 'website' | 'other'
          area_name?: string | null
          radius_km?: number
          note?: string | null
          show_from?: string | null
          show_until?: string | null
          active?: boolean
        }
        Update: {
          name?: string
          url?: string
          latitude?: number
          longitude?: number
          kind?: 'whatsapp' | 'telegram' | 'facebook' | 'website' | 'other'
          area_name?: string | null
          radius_km?: number
          note?: string | null
          show_from?: string | null
          show_until?: string | null
          active?: boolean
        }
      }
      place_claims: {
        Row: {
          id: string
          place_id: string
          user_id: string
          role: 'owner' | 'manager' | 'gabbai' | 'rabbi' | 'staff' | 'other'
          contact_name: string | null
          phone: string
          email: string | null
          note: string | null
          status: 'pending' | 'approved' | 'rejected' | 'revoked'
          created_at: string
          reviewed_at: string | null
          reviewed_by: string | null
        }
        Insert: {
          place_id: string
          role: 'owner' | 'manager' | 'gabbai' | 'rabbi' | 'staff' | 'other'
          phone: string
          user_id?: string
          contact_name?: string | null
          email?: string | null
          note?: string | null
          status?: 'pending'
        }
        Update: {
          status?: 'pending' | 'approved' | 'rejected' | 'revoked'
          reviewed_at?: string | null
          reviewed_by?: string | null
        }
      }
      place_edits: {
        Row: {
          id: string
          place_id: string
          user_id: string | null
          changes: Record<string, [Json, Json]>
          created_at: string
          undone_at: string | null
        }
        Insert: { place_id: string; changes: Record<string, [Json, Json]>; user_id?: string | null }
        Update: { undone_at?: string | null }
      }
      user_preferences: {
        Row: {
          user_id: string
          accepted_hechshers: string[]
          updated_at: string
        }
        Insert: {
          user_id: string
          accepted_hechshers?: string[]
          updated_at?: string
        }
        Update: {
          user_id?: string
          accepted_hechshers?: string[]
          updated_at?: string
        }
      }
    }
    Functions: {
      undo_quick_edit: {
        Args: { p_edit: string }
        Returns: undefined
      }
      set_mens_mikvah: {
        Args: { p_place: string; p_has: boolean; p_when?: string[]; p_notes?: string | null }
        Returns: undefined
      }
      set_mikvah_for: {
        Args: { p_place: string; p_type: 'women_only' | 'men_only' | 'separate_hours' }
        Returns: undefined
      }
      links_near: {
        Args: { p_lat: number; p_lng: number }
        Returns: Database['public']['Tables']['community_links']['Row'][]
      }
      nearby_places: {
        Args: { p_lat: number; p_lng: number; p_radius_m?: number; p_category?: string }
        Returns: {
          id: string; category: string; name_en: string; name_he: string | null; address: string
          latitude: number; longitude: number; phone: string | null; website: string | null
          mikvah_type: string | null; food_types: string[] | null; meat_dairy: string | null
          kosher_tags: string[] | null; hechsher_ids: string[] | null; nusach: string | null
          hours_of_operation: Json; shabbat_meals: string | null; distance_m: number
        }[]
      }
      recent_checks: {
        Args: { max_groups?: number }
        Returns: {
          checked_at: string
          n: number
          source: string | null
          category: string
          places: { id: string; name: string | null; address: string; category: string }[]
        }[]
      }
      search_mikvahs_nearby: {
        Args: {
          user_lat: number
          user_lng: number
          radius_meters?: number
        }
        Returns: {
          id: string
          name_en: string
          name_he: string | null
          address: string
          latitude: number
          longitude: number
          phone: string | null
          hours_of_operation: Json
          price_info: string | null
          mikvah_type: MikvahType
          photos: string[]
          directions_parking: string | null
          accessibility_info: string | null
          distance_meters: number
        }[]
      }
    }
  }
}

// Export commonly used types
// A place is a mikvah, kosher food or a shul (table `places`, was `mikvahs`)
export type Mikvah = Database['public']['Tables']['places']['Row']
export type MikvahInsert = Database['public']['Tables']['places']['Insert']
export type MikvahUpdate = Database['public']['Tables']['places']['Update']
export type Place = Mikvah
export type Hechsher = Database['public']['Tables']['hechshers']['Row']
export type Minyan = Database['public']['Tables']['minyanim']['Row']
export type PlaceSource = Database['public']['Tables']['place_sources']['Row']
export type UserRoleRow = Database['public']['Tables']['user_roles']['Row']
