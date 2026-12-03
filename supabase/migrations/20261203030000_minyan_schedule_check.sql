-- A suggested schedule must be well formed (agy review 2026-12-02): bad JSON could break the admin review tab.
CREATE OR REPLACE FUNCTION public.valid_minyan_schedule(s jsonb)
RETURNS boolean LANGUAGE sql IMMUTABLE SET search_path = public AS $f$
  SELECT jsonb_typeof(s) = 'array' AND jsonb_array_length(s) <= 60 AND NOT EXISTS (
    SELECT 1 FROM jsonb_array_elements(s) r
    WHERE NOT (
      jsonb_typeof(r) = 'object'
      AND r->>'prayer' IN ('shacharis','vasikin','mincha','maariv','mincha_maariv','kabbalas_shabbos')
      AND jsonb_typeof(r->'days') = 'array' AND jsonb_array_length(r->'days') BETWEEN 1 AND 7
      AND NOT EXISTS (SELECT 1 FROM jsonb_array_elements(r->'days') d
                      WHERE jsonb_typeof(d) <> 'number' OR d::text NOT IN ('0','1','2','3','4','5','6'))
      AND (
        (coalesce(r->>'time_type','fixed') = 'fixed' AND coalesce(r->>'fixed_time','') ~ '^([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9])?$')
        OR (r->>'time_type' = 'zman'
            AND r->>'zman' IN ('alos','sunrise','chatzos','mincha_gedola','plag','sunset','tzeis')
            AND coalesce(r->>'offset_minutes','0') ~ '^-?[0-9]{1,3}$'
            AND abs(coalesce((r->>'offset_minutes')::int, 0)) <= 180)
      )
      AND (r->'notes' IS NULL OR jsonb_typeof(r->'notes') IN ('null','string'))
    ));
$f$;
ALTER TABLE minyan_suggestions DROP CONSTRAINT IF EXISTS minyan_suggestions_schedule_check;
ALTER TABLE minyan_suggestions ADD CONSTRAINT minyan_suggestions_schedule_check CHECK (public.valid_minyan_schedule(schedule));
ALTER TABLE minyan_suggestions ADD CONSTRAINT minyan_suggestions_note_len CHECK (note IS NULL OR length(note) <= 1000);
