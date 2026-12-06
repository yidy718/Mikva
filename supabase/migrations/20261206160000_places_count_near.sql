-- How many approved places are within a radius of a point (optionally one kind). Used by /api/towns to show
-- "Lakewood, New Jersey · 420 places" and push towns we have nothing in to the bottom. Safe to re-run.
create or replace function public.places_count_near(p_lat double precision, p_lng double precision, p_radius_m int default 10000, p_category text default null)
returns int
language sql stable as $$
  select count(*)::int
  from public.places p
  where p.status = 'approved' and (p_category is null or p.category::text = p_category)
    and st_dwithin(p.location, st_setsrid(st_makepoint(p_lng, p_lat), 4326)::geography, least(greatest(p_radius_m, 100), 30000))
$$;
grant execute on function public.places_count_near(double precision, double precision, int, text) to anon, authenticated;
