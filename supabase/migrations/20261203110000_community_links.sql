-- Community groups (WhatsApp, Telegram, ...) for an area, optionally only between two dates (holiday groups).
create table if not exists public.community_links (
  id uuid primary key default gen_random_uuid(),
  name text not null check (length(trim(name)) between 2 and 120),
  url text not null check (url ~ '^https://[^\s<>"'']+$' and length(url) <= 500),
  kind text not null default 'whatsapp' check (kind in ('whatsapp', 'telegram', 'facebook', 'website', 'other')),
  area_name text check (length(area_name) <= 120),
  latitude double precision not null check (latitude between -90 and 90),
  longitude double precision not null check (longitude between -180 and 180),
  radius_km int not null default 30 check (radius_km between 1 and 500),
  note text check (length(note) <= 500),
  show_from date,  -- holiday groups: first day to show it (e.g. a few weeks before Pesach)
  show_until date, -- last day to show it
  active boolean not null default true,
  created_at timestamptz not null default now(),
  created_by uuid default auth.uid() references auth.users(id) on delete set null,
  check (show_until is null or show_from is null or show_until >= show_from)
);
alter table public.community_links enable row level security;
drop policy if exists "Anyone sees current groups" on public.community_links;
create policy "Anyone sees current groups" on public.community_links for select using (
  active and (show_from is null or show_from <= current_date) and (show_until is null or show_until >= current_date)
  or public.is_admin());
drop policy if exists "Admins manage groups" on public.community_links;
create policy "Admins manage groups" on public.community_links for all using (public.is_admin()) with check (public.is_admin());
grant select on public.community_links to anon, authenticated;
grant insert, update, delete on public.community_links to authenticated;

-- Groups whose area covers a point, nearest first (row security hides inactive / out-of-date ones from visitors)
create or replace function public.links_near(p_lat double precision, p_lng double precision)
returns setof public.community_links language sql stable as $$
  select l.* from public.community_links l
  where l.active
    and (l.show_from is null or l.show_from <= current_date) and (l.show_until is null or l.show_until >= current_date)
    and st_dwithin(st_setsrid(st_makepoint(l.longitude, l.latitude), 4326)::geography,
                   st_setsrid(st_makepoint(p_lng, p_lat), 4326)::geography, l.radius_km * 1000)
  order by st_distance(st_setsrid(st_makepoint(l.longitude, l.latitude), 4326)::geography,
                       st_setsrid(st_makepoint(p_lng, p_lat), 4326)::geography)
  limit 10
$$;
grant execute on function public.links_near(double precision, double precision) to anon, authenticated;
