-- "My hechsherim" saved per user, and the "Recently checked" feed.

-- 1. Per-user settings. Only the user reads or writes their own row.
create table if not exists public.user_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  accepted_hechshers uuid[] not null default '{}',
  updated_at timestamptz not null default now()
);
alter table public.user_preferences enable row level security;
drop policy if exists "Users read own preferences" on public.user_preferences;
create policy "Users read own preferences" on public.user_preferences
  for select using (auth.uid() = user_id);
drop policy if exists "Users add own preferences" on public.user_preferences;
create policy "Users add own preferences" on public.user_preferences
  for insert with check (auth.uid() = user_id);
drop policy if exists "Users change own preferences" on public.user_preferences;
create policy "Users change own preferences" on public.user_preferences
  for update using (auth.uid() = user_id) with check (auth.uid() = user_id);
grant select, insert, update on public.user_preferences to authenticated;

-- 2. Recently checked places, newest first. An agency import stamps all its places with one time,
--    so places checked at the same moment come back as one group (n places, the first 3 by name).
create or replace function public.recent_checks(max_groups int default 40)
returns table (checked_at timestamptz, n bigint, source text, category text, places jsonb)
language sql stable as $$
  select p.last_verified_at,
         count(*),
         mode() within group (order by p.source),
         mode() within group (order by p.category::text),
         to_jsonb((array_agg(jsonb_build_object(
           'id', p.id, 'name', coalesce(p.name_en, p.name_he), 'address', p.address, 'category', p.category
         ) order by p.name_en))[1:3])
  from public.places p
  where p.status = 'approved' and p.last_verified_at is not null
  group by p.last_verified_at
  order by p.last_verified_at desc
  limit least(greatest(max_groups, 1), 100)
$$;
grant execute on function public.recent_checks(int) to anon, authenticated;
