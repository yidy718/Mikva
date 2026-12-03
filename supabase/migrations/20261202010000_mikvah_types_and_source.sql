-- Women's mikvahs + "unknown" (imported places without men/women info), and import provenance.
ALTER TYPE mikvah_type ADD VALUE IF NOT EXISTS 'women_only';
ALTER TYPE mikvah_type ADD VALUE IF NOT EXISTS 'unknown';

ALTER TABLE mikvahs ADD COLUMN IF NOT EXISTS source TEXT NOT NULL DEFAULT 'user';      -- user | osm | admin
ALTER TABLE mikvahs ADD COLUMN IF NOT EXISTS external_id TEXT;                          -- e.g. osm node/123
-- NULL external_id never conflicts (NULLs are distinct), so no partial index needed (upserts need a full one).
CREATE UNIQUE INDEX IF NOT EXISTS mikvahs_source_external_id ON mikvahs (source, external_id);
