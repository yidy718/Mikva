-- Photos: images only, max 10 MB each (the app shrinks them to ~1600px before upload).
UPDATE storage.buckets
SET file_size_limit = 10485760,
    allowed_mime_types = ARRAY['image/jpeg', 'image/png', 'image/webp', 'image/heic', 'image/heif', 'image/gif']
WHERE id = 'mikvah-photos';
