-- KSR, the Sephardic hechsher in Montreal (Grand Rabbinat du Québec); its list is imported by scripts/import-certifier.py ksr
INSERT INTO hechshers (name, short_name, region, sort) VALUES
  ('Kashrut Supervision du Rabbinat (Grand Rabbinat du Québec)', 'KSR', 'Montreal', 32)
ON CONFLICT DO NOTHING;
