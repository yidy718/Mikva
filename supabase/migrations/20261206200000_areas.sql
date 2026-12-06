-- Cities and neighborhoods (Yidy 2026-12-06: "group it by city or neighborhood").
-- Names come from GeoNames (CC BY 4.0, credited on /about), loaded by scripts/assign-areas.py, which also links every
-- place to its city and neighborhood. New places are linked by the trigger below to the nearest city / neighborhood we
-- already have; re-run the script now and then to pick up new towns.

create table if not exists public.areas (
  id bigint primary key,                       -- GeoNames id
  kind text not null check (kind in ('city', 'neighborhood')),
  name text not null,
  name_he text,
  country_code text,
  admin1 text,                                 -- state / district, e.g. "New York"
  city_id bigint references public.areas(id),  -- for a neighborhood: the city most of its places are in
  latitude double precision not null,
  longitude double precision not null,
  population int not null default 0,
  location geography(point, 4326) generated always as (st_setsrid(st_makepoint(longitude, latitude), 4326)::geography) stored
);
create index if not exists areas_location on public.areas using gist (location);
create index if not exists areas_kind on public.areas (kind);
alter table public.areas enable row level security;
drop policy if exists "Areas are public" on public.areas;
create policy "Areas are public" on public.areas for select using (true);
drop policy if exists "Admins manage areas" on public.areas;
create policy "Admins manage areas" on public.areas for all using (public.is_admin()) with check (public.is_admin());

alter table public.places add column if not exists city_id bigint references public.areas(id) on delete set null;
alter table public.places add column if not exists neighborhood_id bigint references public.areas(id) on delete set null;
create index if not exists places_city on public.places (city_id) where status = 'approved';
create index if not exists places_neighborhood on public.places (neighborhood_id) where status = 'approved';

-- new or moved places: nearest city within 15 km, nearest neighborhood within 1.5 km
create or replace function public.places_set_area() returns trigger
language plpgsql security definer set search_path = public as $$
declare pt geography;
begin
  if new.latitude is null or new.longitude is null then return new; end if;
  if tg_op = 'UPDATE' and new.latitude is not distinct from old.latitude and new.longitude is not distinct from old.longitude
     and new.city_id is not null then return new; end if;
  pt := st_setsrid(st_makepoint(new.longitude::float, new.latitude::float), 4326)::geography;
  select a.id into new.city_id from areas a
    where a.kind = 'city' and st_dwithin(a.location, pt, 15000) order by a.location <-> pt limit 1;
  select a.id into new.neighborhood_id from areas a
    where a.kind = 'neighborhood' and st_dwithin(a.location, pt, 1500) order by a.location <-> pt limit 1;
  return new;
end $$;
drop trigger if exists places_set_area on public.places;
create trigger places_set_area before insert or update of latitude, longitude on public.places
  for each row execute function public.places_set_area();

-- "Shuls by city": cities (and their neighborhoods) with how many approved places of a kind they have
create or replace function public.area_counts(p_category text default null, p_country text default null, p_city bigint default null)
returns table (id bigint, kind text, name text, name_he text, country_code text, admin1 text, city_id bigint,
               latitude double precision, longitude double precision, places int)
language sql stable set search_path = public as $$
  select a.id, a.kind, a.name, a.name_he, a.country_code, a.admin1, a.city_id, a.latitude, a.longitude, count(p.id)::int
  from areas a
  join places p on p.status = 'approved'
    and (p_category is null or p.category::text = p_category)
    and (case when a.kind = 'city' then p.city_id else p.neighborhood_id end) = a.id
  where (p_country is null or a.country_code = p_country)
    and (p_city is null or a.city_id = p_city or a.id = p_city)
  group by a.id
  order by count(p.id) desc, a.name
$$;
grant execute on function public.area_counts(text, text, bigint) to anon, authenticated;
