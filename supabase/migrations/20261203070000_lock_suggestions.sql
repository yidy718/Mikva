-- Suggestions and reports are private; visitors' photos are locked once sent.
-- (agy review of the photo change, items Yidy OK'd 2026-12-03)

-- 1. Suggest Edit (corrections) and Report Issue (mikvah_reports): only admins read them,
--    plus a logged-in user their own reports. corrections has no user_id, so admins only.
--    Inserts are unchanged and never read the row back.
drop policy if exists "Users can view corrections" on public.corrections;
drop policy if exists "Admins can view corrections" on public.corrections;
create policy "Admins can view corrections" on public.corrections
  for select using (public.is_admin());

drop policy if exists "Anyone can view reports" on public.mikvah_reports;
drop policy if exists "Admins and reporters can view reports" on public.mikvah_reports;
create policy "Admins and reporters can view reports" on public.mikvah_reports
  for select using (public.is_admin() or auth.uid() = user_id);

-- 2. Photos in the mikvah-photos bucket can't be replaced or deleted by the person who uploaded them
--    (they could swap in a different picture after approval). The app only ever uploads new files.
drop policy if exists "Users can update own photos" on storage.objects;
drop policy if exists "Users can delete own photos" on storage.objects;

-- 3. A suggestion's photos must be files in our own bucket, at most 5, no path tricks.
create or replace function public.photo_urls_ok(urls text[]) returns boolean
language sql immutable as $$
  select urls is null or (
    cardinality(urls) <= 5 and not exists (
      select 1 from unnest(urls) u
      where u is null
         or u not like 'https://eoohyqgejbakmuhhlxwm.supabase.co/storage/v1/object/public/mikvah-photos/%'
         or u like '%..%' or u ~ '[?#\s]'
    )
  )
$$;

alter table public.corrections drop constraint if exists corrections_photo_urls_ours;
alter table public.corrections add constraint corrections_photo_urls_ours check (public.photo_urls_ok(photo_urls));
