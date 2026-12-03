-- Men's mikvah as part of a shul (not a separate place), plus "who is this mikvah for" on mikvahs nobody classified.
-- Logged-in visitors change these right away (Yidy 2026-12-03); every change is logged so a bad one can be undone.
-- Safe to re-run.

ALTER TABLE places
  ADD COLUMN IF NOT EXISTS mens_mikvah boolean,                         -- null = nobody said, false = no, true = yes
  ADD COLUMN IF NOT EXISTS mens_mikvah_when text[] NOT NULL DEFAULT '{}',
  ADD COLUMN IF NOT EXISTS mens_mikvah_notes text;

ALTER TABLE places DROP CONSTRAINT IF EXISTS places_mens_mikvah_when_check;
ALTER TABLE places ADD CONSTRAINT places_mens_mikvah_when_check
  CHECK (mens_mikvah_when <@ ARRAY['weekday_mornings', 'shabbat_morning', 'erev_shabbat', 'erev_yom_tov', 'by_arrangement']::text[]);
ALTER TABLE places DROP CONSTRAINT IF EXISTS places_mens_mikvah_notes_check;
ALTER TABLE places ADD CONSTRAINT places_mens_mikvah_notes_check CHECK (char_length(mens_mikvah_notes) <= 300);

CREATE INDEX IF NOT EXISTS places_mens_mikvah ON places (category) WHERE mens_mikvah;

-- What visitors changed, before and after (admins see all, people see their own)
CREATE TABLE IF NOT EXISTS place_quick_edits (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  place_id uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  field text NOT NULL CHECK (field IN ('mens_mikvah', 'mikvah_type')),
  old_value jsonb,
  new_value jsonb,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS place_quick_edits_recent ON place_quick_edits (created_at DESC);
CREATE INDEX IF NOT EXISTS place_quick_edits_user ON place_quick_edits (user_id, created_at);
ALTER TABLE place_quick_edits ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "Admins see quick edits" ON place_quick_edits;
CREATE POLICY "Admins see quick edits" ON place_quick_edits FOR SELECT USING (public.is_admin());
DROP POLICY IF EXISTS "Users see their own quick edits" ON place_quick_edits;
CREATE POLICY "Users see their own quick edits" ON place_quick_edits FOR SELECT USING (auth.uid() = user_id);
-- no insert/update policy: rows come only from the functions below

-- 40 quick edits a day per person (admins: no limit)
CREATE OR REPLACE FUNCTION public.quick_edit_allowed()
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $f$
BEGIN
  IF auth.uid() IS NULL THEN
    RAISE EXCEPTION 'login required' USING ERRCODE = '42501';
  END IF;
  IF NOT public.is_admin() AND (SELECT count(*) FROM place_quick_edits
      WHERE user_id = auth.uid() AND created_at > now() - interval '1 day') >= 40 THEN
    RAISE EXCEPTION 'too many edits today' USING ERRCODE = '54000';
  END IF;
END $f$;
REVOKE ALL ON FUNCTION public.quick_edit_allowed() FROM PUBLIC, anon;

-- A shul has (or has no) men's mikvah, when it is open, a short note
CREATE OR REPLACE FUNCTION public.set_mens_mikvah(p_place uuid, p_has boolean, p_when text[] DEFAULT '{}', p_notes text DEFAULT NULL)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $f$
DECLARE
  before jsonb;
  w text[] := CASE WHEN p_has THEN coalesce(p_when, '{}') ELSE '{}' END;
  n text := CASE WHEN p_has THEN nullif(btrim(p_notes), '') ELSE NULL END;
BEGIN
  PERFORM public.quick_edit_allowed();
  SELECT jsonb_build_object('has', mens_mikvah, 'when', mens_mikvah_when, 'notes', mens_mikvah_notes) INTO before
    FROM places WHERE id = p_place AND status = 'approved' AND category = 'shul' FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'not an approved shul' USING ERRCODE = 'P0002';
  END IF;
  UPDATE places SET mens_mikvah = p_has, mens_mikvah_when = w, mens_mikvah_notes = n WHERE id = p_place;
  INSERT INTO place_quick_edits (place_id, user_id, field, old_value, new_value)
  VALUES (p_place, auth.uid(), 'mens_mikvah', before, jsonb_build_object('has', p_has, 'when', w, 'notes', n));
END $f$;
REVOKE ALL ON FUNCTION public.set_mens_mikvah(uuid, boolean, text[], text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_mens_mikvah(uuid, boolean, text[], text) TO authenticated;

-- Who a mikvah is for. Visitors may only fill in a mikvah nobody classified ('unknown'); admins may change any.
CREATE OR REPLACE FUNCTION public.set_mikvah_for(p_place uuid, p_type text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $f$
DECLARE
  before text;
BEGIN
  PERFORM public.quick_edit_allowed();
  IF p_type NOT IN ('women_only', 'men_only', 'separate_hours') THEN
    RAISE EXCEPTION 'bad type' USING ERRCODE = '22023';
  END IF;
  SELECT mikvah_type::text INTO before
    FROM places WHERE id = p_place AND status = 'approved' AND category = 'mikvah' FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'not an approved mikvah' USING ERRCODE = 'P0002';
  END IF;
  IF before IS DISTINCT FROM 'unknown' AND NOT public.is_admin() THEN
    RAISE EXCEPTION 'already set' USING ERRCODE = '42501';
  END IF;
  UPDATE places SET mikvah_type = p_type::mikvah_type WHERE id = p_place;
  INSERT INTO place_quick_edits (place_id, user_id, field, old_value, new_value)
  VALUES (p_place, auth.uid(), 'mikvah_type', to_jsonb(before), to_jsonb(p_type));
END $f$;
REVOKE ALL ON FUNCTION public.set_mikvah_for(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_mikvah_for(uuid, text) TO authenticated;
