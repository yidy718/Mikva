-- A building photo from open data (Wikimedia Commons via OSM image / wikimedia_commons / wikidata P18 tags).
-- {url, credit, link}. Shown when nobody uploaded a photo; otherwise the window shows an aerial view.
ALTER TABLE places ADD COLUMN IF NOT EXISTS external_photo jsonb;
