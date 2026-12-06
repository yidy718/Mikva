-- Two more kinds of place, under the map's "More" tab (Yidy 2026-12-06):
--   kever             kivrei tzadikim (Lizhensk, Uman, Meron ...)
--   hachnasat_orchim  a place that gives guests meals and/or a bed
-- Safe to re-run. The new enum values are not used in this file (Postgres refuses that in the same transaction).

ALTER TYPE place_category ADD VALUE IF NOT EXISTS 'kever';
ALTER TYPE place_category ADD VALUE IF NOT EXISTS 'hachnasat_orchim';

ALTER TABLE places
  -- kever: ohel (a building over the kever), grave (in the open / in a cemetery), cemetery (a beis olam with several)
  ADD COLUMN IF NOT EXISTS kever_type text CHECK (kever_type IN ('ohel', 'grave', 'cemetery')),
  -- the tzadik's yahrzeit as written, e.g. "21 Adar" / "כ״א אדר"
  ADD COLUMN IF NOT EXISTS yahrzeit text,
  -- hachnasat orchim: meals, lodging, or both
  ADD COLUMN IF NOT EXISTS ho_type text CHECK (ho_type IN ('meals', 'lodging', 'both'));
