'use client'

import { useRef, useState } from 'react'
import { ImagePlus, Loader2, Star, X } from 'lucide-react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { createClient } from '@/lib/supabase/client'
import { resizeImage } from '@/lib/images'

const MAX_PHOTOS = 10

interface AdminPhotoEditorProps {
  mikvahId: string
  photos: string[]
  onChange: (photos: string[]) => void
}

/** Admin: add / remove / reorder a mikvah's photos. Uploads go to storage right away;
 *  the photo list itself is saved with the rest of the form. The first photo is the main one. */
export function AdminPhotoEditor({ mikvahId, photos, onChange }: AdminPhotoEditorProps) {
  const supabase = createClient()
  const inputRef = useRef<HTMLInputElement>(null)
  const [uploading, setUploading] = useState(0)

  const handleFiles = async (files: FileList | null) => {
    if (!files?.length) return
    const { data: { user } } = await supabase.auth.getUser()
    if (!user) {
      toast.error('Please log in again')
      return
    }
    const room = MAX_PHOTOS - photos.length
    const picked = Array.from(files).filter(f => f.type.startsWith('image/')).slice(0, room)
    if (picked.length < files.length) toast.message(`Up to ${MAX_PHOTOS} photos, images only`)

    setUploading(picked.length)
    const added: string[] = []
    for (const file of picked) {
      try {
        const blob = await resizeImage(file)
        const ext = blob.type === 'image/jpeg' ? 'jpg' : (file.name.split('.').pop() || 'jpg').toLowerCase()
        const path = `${user.id}/${mikvahId}/${Date.now()}-${Math.random().toString(36).slice(2, 8)}.${ext}`
        const { data, error } = await supabase.storage
          .from('mikvah-photos')
          .upload(path, blob, { contentType: blob.type || file.type, cacheControl: '31536000' })
        if (error) throw error
        added.push(supabase.storage.from('mikvah-photos').getPublicUrl(data.path).data.publicUrl)
      } catch (e) {
        console.error('Photo upload failed:', e)
        toast.error(`Could not upload ${file.name}`)
      } finally {
        setUploading(n => n - 1)
      }
    }
    if (added.length) onChange([...photos, ...added])
    if (inputRef.current) inputRef.current.value = ''
  }

  const remove = (url: string) => onChange(photos.filter(p => p !== url))
  const makeMain = (url: string) => onChange([url, ...photos.filter(p => p !== url)])

  return (
    <div>
      <div className="flex items-center justify-between mb-2">
        <Label>Photos ({photos.length}/{MAX_PHOTOS})</Label>
        <Button
          type="button"
          variant="outline"
          size="sm"
          onClick={() => inputRef.current?.click()}
          disabled={photos.length >= MAX_PHOTOS || uploading > 0}
        >
          {uploading > 0 ? <Loader2 className="h-4 w-4 me-2 animate-spin" /> : <ImagePlus className="h-4 w-4 me-2" />}
          {uploading > 0 ? `Uploading ${uploading}...` : 'Add photos'}
        </Button>
        <input
          ref={inputRef}
          type="file"
          accept="image/*"
          multiple
          className="hidden"
          onChange={e => handleFiles(e.target.files)}
        />
      </div>

      {photos.length === 0 ? (
        <p className="text-sm text-muted-foreground">No photos yet.</p>
      ) : (
        <div className="grid grid-cols-3 sm:grid-cols-4 gap-2">
          {photos.map((url, i) => (
            <div key={url} className="relative group aspect-square rounded-lg overflow-hidden border bg-muted">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={url} alt={`Photo ${i + 1}`} className="h-full w-full object-cover" />
              {i === 0 && (
                <span className="absolute bottom-1 start-1 rounded bg-black/60 px-1.5 py-0.5 text-[10px] text-white">Main</span>
              )}
              <button
                type="button"
                onClick={() => remove(url)}
                className="absolute top-1 end-1 rounded-full bg-black/60 p-1 text-white hover:bg-black/80"
                aria-label="Remove photo"
              >
                <X className="h-3.5 w-3.5" />
              </button>
              {i > 0 && (
                <button
                  type="button"
                  onClick={() => makeMain(url)}
                  className="absolute bottom-1 end-1 rounded-full bg-black/60 p-1 text-white hover:bg-black/80"
                  aria-label="Set as main photo"
                  title="Set as main photo"
                >
                  <Star className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          ))}
        </div>
      )}
      <p className="mt-1 text-xs text-muted-foreground">Removed photos disappear after you press Save.</p>
    </div>
  )
}
