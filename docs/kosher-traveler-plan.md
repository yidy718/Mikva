# Kosher Traveler plan

Mikva grows from a mikvah map into a kosher traveler map: mikvahs, kosher food and shuls.

## Decisions (Yidy, 2026-12-02)
- Same app and database (no new project). Data: OpenStreetMap + user submissions, approved in Admin.
- Mikvah tab covers men's and women's mikvahs.
- Hechsher: a list people pick from (several per place) + an "other" box. **Admins edit the list** (Admin > Hechshers).
- Shuls: all tefillos (Shacharis incl. vasikin, Mincha, Maariv, Mincha/Maariv) and **Shabbos** (Kabbalas Shabbos,
  Shabbos Shacharis/Mincha, Motzei Shabbos Maariv). **No Daf Yomi / shiurim.**
- Name and domain: later.

## Steps
1. DONE 2026-12-03 - Data model: `mikvahs` renamed `places` + `category` (mikvah/food/shul); food fields
   (food_types, meat_dairy, kosher_tags, hechsher_ids, hechsher_other); shul `nusach`; tables `hechshers`
   (23 to start) and `minyanim` (days 0=Sun..6=Shabbos, fixed time or zman +/- minutes). Admin > Hechshers tab.
   Link columns in reviews/favorites/etc. stay named `mikvah_id` (they hold the place id).
2. Map with 3 tabs (Mikvah / Kosher food / Shul), filters per tab, one search across all.
3. OSM import: ~2,500 kosher-tagged food places, ~7,700 synagogues worldwide (Overpass count 2026-12-02).
   OSM almost never has the hechsher and never has minyan times - those come from users and Admin.
4. Add/edit forms per type, Admin approval per type.
5. Minyan schedule editor, "next minyan near me", zmanim-relative times computed per location.
6. Name, domain, Hebrew text, polish.
