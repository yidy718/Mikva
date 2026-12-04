-- A place inside another one: counters and restaurants inside a kosher supermarket (Fooderie Market, Montreal: Yanky's
-- Pizza, Deli 365, Parc Prime...), a shul inside a community centre. The window of each says where it is, the
-- parent lists what is inside it. Set by admins (Edit > Located inside, Admin > Duplicates). Safe to re-run.
ALTER TABLE places ADD COLUMN IF NOT EXISTS inside_place_id uuid REFERENCES places(id) ON DELETE SET NULL;
ALTER TABLE places DROP CONSTRAINT IF EXISTS places_inside_not_self;
ALTER TABLE places ADD CONSTRAINT places_inside_not_self CHECK (inside_place_id IS NULL OR inside_place_id <> id);
CREATE INDEX IF NOT EXISTS places_inside_place ON places (inside_place_id) WHERE inside_place_id IS NOT NULL;
