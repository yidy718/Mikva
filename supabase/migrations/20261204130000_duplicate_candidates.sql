-- Admin > Duplicates: pairs of places of the same kind close together, to merge (merge_places) or mark
-- "not a duplicate" (remembered here so the pair stops coming back). Safe to re-run.

CREATE TABLE IF NOT EXISTS place_not_duplicates (
  a uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  b uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  marked_by uuid DEFAULT auth.uid(),
  marked_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (a, b),
  CHECK (a < b)
);
ALTER TABLE place_not_duplicates ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Admins manage not-duplicates" ON place_not_duplicates;
CREATE POLICY "Admins manage not-duplicates" ON place_not_duplicates FOR ALL
  USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE OR REPLACE FUNCTION public.duplicate_candidates(p_max_m int DEFAULT 40, p_category text DEFAULT NULL, p_limit int DEFAULT 200)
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
  JOIN places b ON b.id > a.id AND b.category = a.category AND b.status = 'approved'
                AND ST_DWithin(a.location, b.location, least(greatest(p_max_m, 1), 500))
  WHERE a.status = 'approved' AND (p_category IS NULL OR a.category::text = p_category)
    AND NOT EXISTS (SELECT 1 FROM place_not_duplicates n WHERE n.a = a.id AND n.b = b.id)
    AND a.inside_place_id IS DISTINCT FROM b.id AND b.inside_place_id IS DISTINCT FROM a.id -- one is inside the other: not a duplicate
  ORDER BY ST_Distance(a.location, b.location), a.id
  LIMIT least(greatest(p_limit, 1), 500);
END $f$;
REVOKE ALL ON FUNCTION public.duplicate_candidates(int, text, int) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.duplicate_candidates(int, text, int) TO authenticated;
