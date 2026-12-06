-- area_counts timed out for the public (3 s): count places per city / neighborhood first, then join the names.
create or replace function public.area_counts(p_category text default null, p_country text default null, p_city bigint default null)
returns table (id bigint, kind text, name text, name_he text, country_code text, admin1 text, city_id bigint,
               latitude double precision, longitude double precision, places int)
language sql stable set search_path = public as $$
  with p as (
    select city_id, neighborhood_id from places
    where status = 'approved' and (p_category is null or category::text = p_category)),
  c as (
    select city_id as id, count(*)::int as n from p where city_id is not null group by 1
    union all
    select neighborhood_id, count(*)::int from p where neighborhood_id is not null group by 1)
  select a.id, a.kind, a.name, a.name_he, a.country_code, a.admin1, a.city_id, a.latitude, a.longitude, c.n
  from c join areas a on a.id = c.id
  where (p_country is null or a.country_code = p_country)
    and (p_city is null or a.city_id = p_city or a.id = p_city)
  order by c.n desc, a.name
$$;
