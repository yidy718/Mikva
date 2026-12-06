import { MIKVAH_TYPES } from '@/lib/mikvah-types'
import * as z from 'zod'

// "Add a place": a mikvah, kosher food, a shul, a kever or hachnasat orchim. Type-specific fields are optional here and checked below.
export const mikvahSubmissionSchema = z.object({
  category: z.enum(['mikvah', 'food', 'shul', 'kever', 'hachnasat_orchim']),
  name_en: z.string().min(2, 'Name must be at least 2 characters'),
  name_he: z.string().optional(),
  address: z.string().min(5, 'Address is required'),
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
  phone: z.string().optional(),
  website: z.string().optional(),
  hours_of_operation: z.record(
    z.object({
      open: z.string().optional(),
      close: z.string().optional(),
      closed: z.boolean().optional(),
    })
  ).optional(),
  price_info: z.string().optional(),
  mikvah_type: z.enum(MIKVAH_TYPES).optional(),
  directions_parking: z.string().optional(),
  accessibility_info: z.string().optional(),
  photos: z.array(z.string()).max(5, 'Maximum 5 photos allowed').optional(),
  // food
  food_types: z.array(z.string()).optional(),
  meat_dairy: z.enum(['meat', 'dairy', 'pareve', 'fish', 'mixed']).nullable().optional(),
  kosher_tags: z.array(z.string()).optional(),
  hechsher_ids: z.array(z.string()).optional(),
  hechsher_other: z.string().nullable().optional(),
  // shul
  nusach: z.string().nullable().optional(),
  // kever
  kever_type: z.enum(['ohel', 'grave', 'cemetery']).nullable().optional(),
  yahrzeit: z.string().nullable().optional(),
  // hachnasat orchim
  ho_type: z.enum(['meals', 'lodging', 'both']).nullable().optional(),
}).refine(d => d.category !== 'mikvah' || !!d.mikvah_type, { path: ['mikvah_type'], message: 'Choose the mikvah type' })

export type MikvahSubmissionData = z.infer<typeof mikvahSubmissionSchema>
