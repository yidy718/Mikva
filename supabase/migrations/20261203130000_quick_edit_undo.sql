-- Admin > Visitor edits: undo a quick edit (men's mikvah on a shul, who a mikvah is for). Safe to re-run.

ALTER TABLE place_quick_edits
  ADD COLUMN IF NOT EXISTS undone_at timestamptz,
  ADD COLUMN IF NOT EXISTS undone_by uuid REFERENCES auth.users(id) ON DELETE SET NULL;

-- Puts back the value from before the edit. Refused when the place changed again since (undo the newer edit first).
CREATE OR REPLACE FUNCTION public.undo_quick_edit(p_edit uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $f$
DECLARE
  e place_quick_edits%ROWTYPE;
  now_value jsonb;
BEGIN
  IF NOT public.is_admin() THEN
    RAISE EXCEPTION 'admins only' USING ERRCODE = '42501';
  END IF;
  SELECT * INTO e FROM place_quick_edits WHERE id = p_edit FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'no such edit' USING ERRCODE = 'P0002';
  END IF;
  IF e.undone_at IS NOT NULL THEN
    RAISE EXCEPTION 'already undone' USING ERRCODE = '55000';
  END IF;

  IF e.field = 'mens_mikvah' THEN
    SELECT jsonb_build_object('has', mens_mikvah, 'when', mens_mikvah_when, 'notes', mens_mikvah_notes) INTO now_value
      FROM places WHERE id = e.place_id FOR UPDATE;
    IF now_value IS DISTINCT FROM e.new_value THEN
      RAISE EXCEPTION 'changed since' USING ERRCODE = '55000';
    END IF;
    UPDATE places SET
      mens_mikvah = (e.old_value->>'has')::boolean,
      mens_mikvah_when = coalesce(ARRAY(SELECT jsonb_array_elements_text(e.old_value->'when')), '{}'),
      mens_mikvah_notes = e.old_value->>'notes'
    WHERE id = e.place_id;
  ELSIF e.field = 'mikvah_type' THEN
    SELECT to_jsonb(mikvah_type::text) INTO now_value FROM places WHERE id = e.place_id FOR UPDATE;
    IF now_value IS DISTINCT FROM e.new_value THEN
      RAISE EXCEPTION 'changed since' USING ERRCODE = '55000';
    END IF;
    UPDATE places SET mikvah_type = (e.old_value #>> '{}')::mikvah_type WHERE id = e.place_id;
  END IF;

  UPDATE place_quick_edits SET undone_at = now(), undone_by = auth.uid() WHERE id = p_edit;
END $f$;
REVOKE ALL ON FUNCTION public.undo_quick_edit(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.undo_quick_edit(uuid) TO authenticated;
