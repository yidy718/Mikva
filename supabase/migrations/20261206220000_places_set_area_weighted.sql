-- New places: pick the city the way scripts/assign-areas.py does (nearer is better, bigger towns count more), not the
-- nearest town point: a new place on Madison Ave, Lakewood NJ got "Coventry Square" (Yidy's e2e test, 2026-12-06).
create or replace function public.places_set_area() returns trigger
language plpgsql security definer set search_path = public as $$
declare pt geography;
begin
  if new.latitude is null or new.longitude is null then return new; end if;
  if tg_op = 'UPDATE' and new.latitude is not distinct from old.latitude and new.longitude is not distinct from old.longitude
     and new.city_id is not null then return new; end if;
  pt := st_setsrid(st_makepoint(new.longitude::float, new.latitude::float), 4326)::geography;
  select a.id into new.city_id from areas a
    where a.kind = 'city' and st_dwithin(a.location, pt, 25000)
    order by st_distance(a.location, pt) / (1 + 0.5 * log(1 + a.population / 1000.0)) limit 1;
  select a.id into new.neighborhood_id from areas a
    where a.kind = 'neighborhood' and st_dwithin(a.location, pt, 1500) order by a.location <-> pt limit 1;
  return new;
end $$;
