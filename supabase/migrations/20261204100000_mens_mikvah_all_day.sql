-- Men's mikvah "when": add "weekdays, all day" (Ohel Moshe Vienna is open from 3:30 to 23:00; "weekday mornings"
-- was the only weekday choice). Safe to re-run.
ALTER TABLE places DROP CONSTRAINT IF EXISTS places_mens_mikvah_when_check;
ALTER TABLE places ADD CONSTRAINT places_mens_mikvah_when_check
  CHECK (mens_mikvah_when <@ ARRAY['weekday_mornings', 'weekdays_all_day', 'shabbat_morning', 'erev_shabbat', 'erev_yom_tov',
                                   'by_arrangement']::text[]);
