-- Where a place's info comes from, more than one per place (OSM + a kashrus agency's list, ...).
-- Filled by scripts/import-certifier.py: the agency page, its certificate, and when we last saw the place listed.
CREATE TABLE IF NOT EXISTS place_sources (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  place_id uuid NOT NULL REFERENCES places(id) ON DELETE CASCADE,
  source text NOT NULL,              -- mk, cor, osm, ...
  external_id text,                  -- the id on that source
  url text,                          -- the page on that source
  certificate_url text,              -- certificate (PDF) when the source is a kashrus agency
  details jsonb NOT NULL DEFAULT '{}',
  seen_at timestamptz NOT NULL DEFAULT now(),   -- last time the source still listed it
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (place_id, source)
);
CREATE INDEX IF NOT EXISTS place_sources_place ON place_sources (place_id);
ALTER TABLE place_sources ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Anyone can read sources of approved places" ON place_sources FOR SELECT USING (
  EXISTS (SELECT 1 FROM places p WHERE p.id = place_id AND p.status = 'approved'));
CREATE POLICY "Admins manage place sources" ON place_sources FOR ALL
  USING (public.is_admin()) WITH CHECK (public.is_admin());
