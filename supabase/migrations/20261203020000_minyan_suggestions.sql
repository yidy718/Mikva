-- Kosher Traveler steps 4+5: replace a shul's minyan schedule in one go, and let visitors suggest schedules.

-- Replace all minyanim of a place with p_schedule (json array of rows). Runs as the caller, so row security
-- decides who may (admins; the submitter while the place is pending). Any bad row -> nothing changes.
CREATE OR REPLACE FUNCTION public.replace_minyanim(p_place uuid, p_schedule jsonb)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER SET search_path = public AS $f$
BEGIN
  DELETE FROM minyanim WHERE place_id = p_place;
  INSERT INTO minyanim (place_id, prayer, days, time_type, fixed_time, zman, offset_minutes, notes, sort)
  SELECT p_place,
         r->>'prayer',
         ARRAY(SELECT jsonb_array_elements_text(r->'days'))::smallint[],
         coalesce(r->>'time_type', 'fixed'),
         nullif(r->>'fixed_time', '')::time,
         nullif(r->>'zman', ''),
         coalesce((r->>'offset_minutes')::int, 0),
         nullif(r->>'notes', ''),
         ord::int
  FROM jsonb_array_elements(coalesce(p_schedule, '[]'::jsonb)) WITH ORDINALITY AS t(r, ord);
END $f$;

CREATE TABLE IF NOT EXISTS minyan_suggestions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  place_id uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  user_id uuid NOT NULL DEFAULT auth.uid() REFERENCES auth.users(id) ON DELETE CASCADE,
  schedule jsonb NOT NULL CHECK (jsonb_typeof(schedule) = 'array'),
  note text,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'applied', 'dismissed')),
  created_at timestamptz NOT NULL DEFAULT now(),
  reviewed_at timestamptz
);
CREATE INDEX IF NOT EXISTS minyan_suggestions_pending ON minyan_suggestions (status, created_at);
ALTER TABLE minyan_suggestions ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users suggest minyanim for approved shuls" ON minyan_suggestions FOR INSERT WITH CHECK (
  auth.uid() = user_id AND status = 'pending'
  AND EXISTS (SELECT 1 FROM places p WHERE p.id = place_id AND p.status = 'approved' AND p.category = 'shul'));
CREATE POLICY "Users see their own suggestions" ON minyan_suggestions FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY "Admins manage suggestions" ON minyan_suggestions FOR ALL
  USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Admin: apply a suggestion (replace the schedule) and mark it applied, together.
CREATE OR REPLACE FUNCTION public.apply_minyan_suggestion(p_id uuid)
RETURNS void LANGUAGE plpgsql SECURITY INVOKER SET search_path = public AS $f$
DECLARE s minyan_suggestions;
BEGIN
  IF NOT public.is_admin() THEN RAISE EXCEPTION 'admins only'; END IF;
  SELECT * INTO s FROM minyan_suggestions WHERE id = p_id AND status = 'pending';
  IF NOT FOUND THEN RAISE EXCEPTION 'suggestion not found or already handled'; END IF;
  PERFORM public.replace_minyanim(s.place_id, s.schedule);
  UPDATE minyan_suggestions SET status = 'applied', reviewed_at = now() WHERE id = p_id;
END $f$;
