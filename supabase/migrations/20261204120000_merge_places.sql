-- Admin: merge a duplicate place into the one to keep (Yidy 2026-12-04: Kyiv's Great Choral Synagogue was on the map
-- three times, one per OpenStreetMap building outline).
-- The kept place gets whatever it is missing from the duplicate (Hebrew name, phone, website, hours, photos...), the
-- duplicate's reviews, favorites, verifications, Q&A, reports, sources and so on move over, and the duplicate is hidden
-- (status 'rejected', merged_into set), never deleted: its own fields stay as they were, and importers keep it hidden.
-- A row that would collide on the kept place (the same person's second review or favorite, a source the kept place
-- already has) stays with the hidden duplicate. Safe to re-run.

ALTER TABLE places ADD COLUMN IF NOT EXISTS merged_into uuid REFERENCES places(id) ON DELETE SET NULL;
ALTER TABLE places ADD COLUMN IF NOT EXISTS merge_log jsonb;

CREATE OR REPLACE FUNCTION public.merge_places(p_keep uuid, p_dup uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $f$
DECLARE
  k places; d places; filled text[] := '{}'; moved jsonb := '{}'; n int;
BEGIN
  IF NOT public.is_admin() THEN RAISE EXCEPTION 'admins only'; END IF;
  IF p_keep = p_dup THEN RAISE EXCEPTION 'pick two different places'; END IF;
  SELECT * INTO k FROM places WHERE id = p_keep FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'place to keep not found'; END IF;
  SELECT * INTO d FROM places WHERE id = p_dup FOR UPDATE;
  IF NOT FOUND THEN RAISE EXCEPTION 'duplicate not found'; END IF;
  IF d.merged_into IS NOT NULL THEN RAISE EXCEPTION 'that place was already merged'; END IF;
  IF k.category IS DISTINCT FROM d.category THEN RAISE EXCEPTION 'both places must be the same kind (mikvah / food / shul)'; END IF;

  -- fields the kept place is missing
  IF coalesce(k.name_he, '') = '' AND coalesce(d.name_he, '') <> '' THEN k.name_he := d.name_he; filled := array_append(filled, 'name_he'); END IF;
  IF coalesce(k.phone, '') = '' AND coalesce(d.phone, '') <> '' THEN k.phone := d.phone; filled := array_append(filled, 'phone'); END IF;
  IF coalesce(k.website, '') = '' AND coalesce(d.website, '') <> '' THEN k.website := d.website; filled := array_append(filled, 'website'); END IF;
  IF coalesce(k.email, '') = '' AND coalesce(d.email, '') <> '' THEN k.email := d.email; filled := array_append(filled, 'email'); END IF;
  IF k.address !~ '\d' AND d.address ~ '\d' THEN k.address := d.address; filled := array_append(filled, 'address'); END IF;
  IF (k.hours_of_operation IS NULL OR k.hours_of_operation IN ('{}'::jsonb, '""'::jsonb))
     AND d.hours_of_operation IS NOT NULL AND d.hours_of_operation NOT IN ('{}'::jsonb, '""'::jsonb) THEN
    k.hours_of_operation := d.hours_of_operation; filled := array_append(filled, 'hours'); END IF;
  IF coalesce(k.price_info, '') = '' AND coalesce(d.price_info, '') <> '' THEN k.price_info := d.price_info; filled := array_append(filled, 'price_info'); END IF;
  IF coalesce(k.directions_parking, '') = '' AND coalesce(d.directions_parking, '') <> '' THEN k.directions_parking := d.directions_parking; filled := array_append(filled, 'directions'); END IF;
  IF coalesce(k.accessibility_info, '') = '' AND coalesce(d.accessibility_info, '') <> '' THEN k.accessibility_info := d.accessibility_info; filled := array_append(filled, 'accessibility'); END IF;
  IF k.nusach IS NULL AND d.nusach IS NOT NULL THEN k.nusach := d.nusach; filled := array_append(filled, 'nusach'); END IF;
  IF coalesce(k.mikvah_type, 'unknown') = 'unknown' AND coalesce(d.mikvah_type, 'unknown') <> 'unknown' THEN k.mikvah_type := d.mikvah_type; filled := array_append(filled, 'mikvah_type'); END IF;
  IF k.mens_mikvah IS NULL AND d.mens_mikvah IS NOT NULL THEN
    k.mens_mikvah := d.mens_mikvah; k.mens_mikvah_when := d.mens_mikvah_when; k.mens_mikvah_notes := d.mens_mikvah_notes;
    filled := array_append(filled, 'mens_mikvah'); END IF;
  IF k.meat_dairy IS NULL AND d.meat_dairy IS NOT NULL THEN k.meat_dairy := d.meat_dairy; filled := array_append(filled, 'meat_dairy'); END IF;
  IF coalesce(k.hechsher_other, '') = '' AND coalesce(d.hechsher_other, '') <> '' THEN k.hechsher_other := d.hechsher_other; filled := array_append(filled, 'hechsher_other'); END IF;
  IF k.shabbat_meals IS NULL AND d.shabbat_meals IS NOT NULL THEN k.shabbat_meals := d.shabbat_meals; filled := array_append(filled, 'shabbat_meals'); END IF;
  IF coalesce(array_length(d.photos, 1), 0) > 0 THEN
    k.photos := ARRAY(SELECT DISTINCT unnest(coalesce(k.photos, '{}') || d.photos)); filled := array_append(filled, 'photos'); END IF;
  k.hechsher_ids := ARRAY(SELECT DISTINCT unnest(coalesce(k.hechsher_ids, '{}') || coalesce(d.hechsher_ids, '{}')));
  k.food_types := ARRAY(SELECT DISTINCT unnest(coalesce(k.food_types, '{}') || coalesce(d.food_types, '{}')));
  k.kosher_tags := ARRAY(SELECT DISTINCT unnest(coalesce(k.kosher_tags, '{}') || coalesce(d.kosher_tags, '{}')));
  k.last_verified_at := greatest(k.last_verified_at, d.last_verified_at);

  UPDATE places SET name_he = k.name_he, phone = k.phone, website = k.website, email = k.email, address = k.address,
    hours_of_operation = k.hours_of_operation, price_info = k.price_info, directions_parking = k.directions_parking,
    accessibility_info = k.accessibility_info, nusach = k.nusach, mikvah_type = k.mikvah_type,
    mens_mikvah = k.mens_mikvah, mens_mikvah_when = k.mens_mikvah_when, mens_mikvah_notes = k.mens_mikvah_notes,
    meat_dairy = k.meat_dairy, hechsher_other = k.hechsher_other, shabbat_meals = k.shabbat_meals, photos = k.photos,
    hechsher_ids = k.hechsher_ids, food_types = k.food_types, kosher_tags = k.kosher_tags,
    last_verified_at = k.last_verified_at, updated_at = now()
  WHERE id = p_keep;

  -- rows that belong to the place; one-per-person / one-per-source rows move only when they don't collide
  UPDATE reviews r SET mikvah_id = p_keep WHERE r.mikvah_id = p_dup
    AND NOT EXISTS (SELECT 1 FROM reviews x WHERE x.mikvah_id = p_keep AND x.user_id = r.user_id);
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('reviews', n);
  UPDATE user_favorites f SET mikvah_id = p_keep WHERE f.mikvah_id = p_dup
    AND NOT EXISTS (SELECT 1 FROM user_favorites x WHERE x.mikvah_id = p_keep AND x.user_id = f.user_id);
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('favorites', n);
  UPDATE mikvah_verifications v SET mikvah_id = p_keep WHERE v.mikvah_id = p_dup
    AND NOT EXISTS (SELECT 1 FROM mikvah_verifications x WHERE x.mikvah_id = p_keep AND x.user_id = v.user_id);
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('verifications', n);
  UPDATE place_claims c SET place_id = p_keep WHERE c.place_id = p_dup
    AND NOT EXISTS (SELECT 1 FROM place_claims x WHERE x.place_id = p_keep AND x.user_id = c.user_id);
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('claims', n);
  UPDATE place_sources s SET place_id = p_keep WHERE s.place_id = p_dup
    AND NOT EXISTS (SELECT 1 FROM place_sources x WHERE x.place_id = p_keep AND x.source = s.source);
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('sources', n);
  -- a minyan schedule moves only if the kept place has none (two schedules would mix)
  IF NOT EXISTS (SELECT 1 FROM minyanim WHERE place_id = p_keep) THEN
    UPDATE minyanim SET place_id = p_keep WHERE place_id = p_dup;
    GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('minyanim', n);
  END IF;
  UPDATE minyan_suggestions SET place_id = p_keep WHERE place_id = p_dup;
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('minyan_suggestions', n);
  UPDATE mikvah_questions SET mikvah_id = p_keep WHERE mikvah_id = p_dup;
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('questions', n);
  UPDATE mikvah_reports SET mikvah_id = p_keep WHERE mikvah_id = p_dup;
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('reports', n);
  UPDATE corrections SET mikvah_id = p_keep WHERE mikvah_id = p_dup;
  GET DIAGNOSTICS n = ROW_COUNT; moved := moved || jsonb_build_object('corrections', n);
  UPDATE place_edits SET place_id = p_keep WHERE place_id = p_dup;
  UPDATE place_quick_edits SET place_id = p_keep WHERE place_id = p_dup;

  UPDATE places SET verification_count = (SELECT count(*) FROM mikvah_verifications WHERE mikvah_id = p_keep)
  WHERE id = p_keep AND verification_count < (SELECT count(*) FROM mikvah_verifications WHERE mikvah_id = p_keep);

  UPDATE places SET status = 'rejected', merged_into = p_keep, updated_at = now(),
    merge_log = jsonb_build_object('at', now(), 'by', auth.uid(), 'kept_name', k.name_en, 'filled', to_jsonb(filled), 'moved', moved)
  WHERE id = p_dup;
  RETURN jsonb_build_object('filled', to_jsonb(filled), 'moved', moved);
END $f$;

REVOKE ALL ON FUNCTION public.merge_places(uuid, uuid) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.merge_places(uuid, uuid) TO authenticated;
