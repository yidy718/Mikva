-- Shabbat page: who offers Shabbat meals, and places near a point (walking distance first).

-- 1. Shabbat meals: empty = not known. Text = how it works ("Prepaid, order by Thursday 6pm: https://...").
alter table public.places add column if not exists shabbat_meals text;

-- 2. Approved places within radius_m of a point (one category, or all), nearest first, with the distance in meters.
drop function if exists public.nearby_places(double precision, double precision, int);
create or replace function public.nearby_places(p_lat double precision, p_lng double precision, p_radius_m int default 10000, p_category text default null)
returns table (
  id uuid, category text, name_en text, name_he text, address text, latitude numeric, longitude numeric,
  phone text, website text, mikvah_type text, food_types text[], meat_dairy text, kosher_tags text[],
  hechsher_ids uuid[], nusach text, hours_of_operation jsonb, shabbat_meals text, distance_m double precision
)
language sql stable as $$
  select p.id, p.category::text, p.name_en, p.name_he, p.address, p.latitude, p.longitude,
         p.phone, p.website, p.mikvah_type::text, p.food_types, p.meat_dairy::text, p.kosher_tags,
         p.hechsher_ids, p.nusach::text, to_jsonb(p.hours_of_operation), p.shabbat_meals,
         st_distance(p.location, st_setsrid(st_makepoint(p_lng, p_lat), 4326)::geography) as distance_m
  from public.places p
  where p.status = 'approved' and (p_category is null or p.category::text = p_category)
    and st_dwithin(p.location, st_setsrid(st_makepoint(p_lng, p_lat), 4326)::geography, least(greatest(p_radius_m, 100), 30000))
  order by distance_m
  limit 400
$$;
grant execute on function public.nearby_places(double precision, double precision, int, text) to anon, authenticated;
