-- Kosher Traveler, step 1: the mikvahs table becomes `places` (mikvah / kosher food / shul).
-- Reviews, favorites, verifications, reports, corrections and questions keep pointing at it
-- (Postgres follows the rename); their column stays named mikvah_id and holds the place id.

ALTER TABLE mikvahs RENAME TO places;
ALTER TRIGGER update_mikvahs_updated_at ON places RENAME TO update_places_updated_at;

DO $do$ BEGIN
  CREATE TYPE place_category AS ENUM ('mikvah', 'food', 'shul');
EXCEPTION WHEN duplicate_object THEN NULL; END $do$;

ALTER TABLE places
  ADD COLUMN category place_category NOT NULL DEFAULT 'mikvah',
  ALTER COLUMN mikvah_type DROP NOT NULL,
  -- food: restaurant, grocery, bakery, butcher, pizza, cafe, takeout, caterer
  ADD COLUMN food_types text[] NOT NULL DEFAULT '{}',
  ADD COLUMN meat_dairy text CHECK (meat_dairy IN ('meat', 'dairy', 'pareve', 'fish', 'mixed')),
  -- cholov_yisroel, pas_yisroel, yoshon, glatt, bishul_yisroel
  ADD COLUMN kosher_tags text[] NOT NULL DEFAULT '{}',
  ADD COLUMN hechsher_ids uuid[] NOT NULL DEFAULT '{}',
  ADD COLUMN hechsher_other text,          -- a hechsher not in the list, as typed
  -- shul: ashkenaz, sefard, edot_hamizrach, chabad, other
  ADD COLUMN nusach text;

ALTER TABLE places ADD CONSTRAINT places_mikvah_type_required
  CHECK (category <> 'mikvah' OR mikvah_type IS NOT NULL);
CREATE INDEX IF NOT EXISTS places_category_status ON places (category, status);
CREATE INDEX IF NOT EXISTS places_hechsher_ids ON places USING gin (hechsher_ids);

-- Functions that named the old table
DO $do$
DECLARE f record;
BEGIN
  FOR f IN SELECT p.oid FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
           WHERE n.nspname = 'public' AND p.prokind = 'f' AND p.prosrc ~ '\mmikvahs\M'
  LOOP
    EXECUTE regexp_replace(pg_get_functiondef(f.oid), '\mmikvahs\M', 'places', 'g');
  END LOOP;
END $do$;

-- Hechsher list: admins edit it in Admin > Hechshers. Hide (active=false) instead of deleting,
-- so places keep their link.
CREATE TABLE IF NOT EXISTS hechshers (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL,
  short_name text,            -- what the symbol says, e.g. OU
  region text,                -- where it is mostly seen
  logo_url text,
  active boolean NOT NULL DEFAULT true,
  sort int NOT NULL DEFAULT 100,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS hechshers_name ON hechshers (lower(name));
ALTER TABLE hechshers ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Anyone can read hechshers" ON hechshers FOR SELECT USING (true);
CREATE POLICY "Admins manage hechshers" ON hechshers FOR ALL
  USING (public.is_admin()) WITH CHECK (public.is_admin());
CREATE TRIGGER update_hechshers_updated_at BEFORE UPDATE ON hechshers
  FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

-- Minyan times for a shul. days: 0=Sunday .. 5=Friday, 6=Shabbos.
-- A time is fixed (07:00) or tied to a zman (sunset - 15 min).
CREATE TABLE IF NOT EXISTS minyanim (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  place_id uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  prayer text NOT NULL CHECK (prayer IN
    ('shacharis', 'vasikin', 'mincha', 'maariv', 'mincha_maariv', 'kabbalas_shabbos')),
  days smallint[] NOT NULL CHECK (cardinality(days) > 0 AND days <@ ARRAY[0,1,2,3,4,5,6]::smallint[]),
  time_type text NOT NULL DEFAULT 'fixed' CHECK (time_type IN ('fixed', 'zman')),
  fixed_time time,
  zman text CHECK (zman IN ('alos', 'sunrise', 'chatzos', 'mincha_gedola', 'plag', 'sunset', 'tzeis')),
  offset_minutes int NOT NULL DEFAULT 0,   -- -15 = 15 minutes before the zman
  notes text,
  sort int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CHECK ((time_type = 'fixed' AND fixed_time IS NOT NULL) OR (time_type = 'zman' AND zman IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS minyanim_place ON minyanim (place_id);
ALTER TABLE minyanim ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Anyone can read minyanim of approved places" ON minyanim FOR SELECT USING (
  EXISTS (SELECT 1 FROM places p WHERE p.id = place_id
          AND (p.status = 'approved' OR p.submitted_by = auth.uid())));
CREATE POLICY "Admins manage minyanim" ON minyanim FOR ALL
  USING (public.is_admin()) WITH CHECK (public.is_admin());
CREATE POLICY "Submitters manage minyanim of their pending place" ON minyanim FOR ALL USING (
  EXISTS (SELECT 1 FROM places p WHERE p.id = place_id AND p.submitted_by = auth.uid() AND p.status = 'pending')
) WITH CHECK (
  EXISTS (SELECT 1 FROM places p WHERE p.id = place_id AND p.submitted_by = auth.uid() AND p.status = 'pending'));
CREATE TRIGGER update_minyanim_updated_at BEFORE UPDATE ON minyanim
  FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

-- Starting hechsher list (admins add, fix and hide entries in Admin)
INSERT INTO hechshers (name, short_name, region, sort) VALUES
  ('Orthodox Union', 'OU', 'USA', 10),
  ('OK Kosher Certification', 'OK', 'USA', 11),
  ('Star-K', 'Star-K', 'USA', 12),
  ('Kof-K', 'Kof-K', 'USA', 13),
  ('Chicago Rabbinical Council', 'cRc', 'USA', 14),
  ('Hisachdus HaRabonim (Central Rabbinical Congress)', 'CRC', 'Brooklyn / NY', 20),
  ('K''hal Adath Jeshurun', 'KAJ', 'Washington Heights', 21),
  ('Vaad Harabonim of Queens', 'Vaad of Queens', 'Queens', 22),
  ('Orthodox Rabbinical Board (Broward & Palm Beach)', 'ORB', 'Florida', 23),
  ('Kosher Supervision of America', 'KSA', 'Los Angeles', 24),
  ('Rabbinical Council of California', 'RCC', 'Los Angeles', 25),
  ('Kashruth Council of Canada', 'COR', 'Toronto', 30),
  ('Montreal Kosher (Va''ad Ha''ir)', 'MK', 'Montreal', 31),
  ('Chief Rabbinate of Israel', 'Rabbanut', 'Israel', 40),
  ('Badatz Eida Chareidis', 'Badatz Eida', 'Israel', 41),
  ('Badatz Beit Yosef', 'Beit Yosef', 'Israel', 42),
  ('Badatz Machzikei Hadas (Belz)', 'Belz', 'Israel', 43),
  ('Rav Landau (Bnei Brak)', 'Rav Landau', 'Israel', 44),
  ('London Beth Din', 'KLBD', 'UK', 50),
  ('Kedassia', 'Kedassia', 'UK', 51),
  ('Manchester Beth Din', 'MK (Manchester)', 'UK', 52),
  ('Beth Din de Paris', 'Beth Din Paris', 'France', 60),
  ('Machzikei Hadas Antwerp', 'MH Antwerp', 'Belgium', 61)
ON CONFLICT DO NOTHING;

-- Until the new site code is live: old code still asks for "mikvahs". Removed in the next migration.
CREATE VIEW mikvahs WITH (security_invoker = true) AS SELECT * FROM places;
