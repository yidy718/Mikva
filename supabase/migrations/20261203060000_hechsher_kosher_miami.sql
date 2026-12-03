-- Kosher Miami (Vaad HaKashrus of Miami-Dade; symbols KM and KDM); its list is imported by scripts/import-certifier.py km
INSERT INTO hechshers (name, short_name, region, sort) VALUES
  ('Kosher Miami (Vaad HaKashrus of Miami-Dade)', 'Kosher Miami', 'Miami', 26)
ON CONFLICT DO NOTHING;
