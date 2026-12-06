-- Admin > Duplicates, area by area: an optional city (areas.id) to look in. Pairs of kevarim from our researched lists
-- (source 'curated') are skipped: those lists are checked for duplicates when imported, and many different kevarim
-- share one cemetery pin. Replaces the 3-argument version.

DROP FUNCTION IF EXISTS public.duplicate_candidates(int, text, int);

CREATE OR REPLACE FUNCTION public.duplicate_candidates(p_max_m int DEFAULT 40, p_category text DEFAULT NULL,
                                                       p_limit int DEFAULT 200, p_city bigint DEFAULT NULL)
RETURNS TABLE (a_id uuid, a_name text, a_name_he text, a_address text, a_phone text, a_website text, a_source text,
               a_reviews int, b_id uuid, b_name text, b_name_he text, b_address text, b_phone text, b_website text,
               b_source text, b_reviews int, category text, dist_m int, lat double precision, lng double precision)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = public AS $f$
BEGIN
  IF NOT public.is_admin() THEN RAISE EXCEPTION 'admins only'; END IF;
  RETURN QUERY
  SELECT a.id, a.name_en, a.name_he, a.address, a.phone, a.website, a.source,
         (SELECT count(*)::int FROM reviews r WHERE r.mikvah_id = a.id),
         b.id, b.name_en, b.name_he, b.address, b.phone, b.website, b.source,
         (SELECT count(*)::int FROM reviews r WHERE r.mikvah_id = b.id),
         a.category::text, round(ST_Distance(a.location, b.location))::int, a.latitude::float8, a.longitude::float8
  FROM places a
  JOIN places b ON b.id <> a.id AND b.category = a.category AND b.status = 'approved'
                AND ST_DWithin(a.location, b.location, least(greatest(p_max_m, 1), 500))
                -- each pair once; looking in one city, a neighbour just over the city line still counts
                AND (b.id > a.id OR (p_city IS NOT NULL AND b.city_id IS DISTINCT FROM p_city))
  WHERE a.status = 'approved' AND (p_category IS NULL OR a.category::text = p_category)
    AND (p_city IS NULL OR a.city_id = p_city)
    AND NOT (a.category = 'kever' AND a.source = 'curated' AND b.source = 'curated')
    AND NOT EXISTS (SELECT 1 FROM place_not_duplicates n WHERE n.a = least(a.id, b.id) AND n.b = greatest(a.id, b.id))
    AND a.inside_place_id IS DISTINCT FROM b.id AND b.inside_place_id IS DISTINCT FROM a.id -- one is inside the other: not a duplicate
  ORDER BY ST_Distance(a.location, b.location), a.id
  LIMIT least(greatest(p_limit, 1), 500);
END $f$;
REVOKE ALL ON FUNCTION public.duplicate_candidates(int, text, int, bigint) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.duplicate_candidates(int, text, int, bigint) TO authenticated;
