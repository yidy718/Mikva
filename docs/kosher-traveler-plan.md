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
2. DONE 2026-12-03 - Map with 3 tabs (Mikvah / Kosher food / Shul; ?tab= in the link), chips per tab
   (mikvah type / food type / nusach), hechsher filter on food, one search across all tabs (a town name typed
   exactly goes to the town). List = places in the area on screen, nearest 100. Admin Approved: per tab + search;
   edit window has food fields (type, meat/dairy, hechshers, other) and shul nusach.
3. DONE 2026-12-03 - OSM import (scripts/import-osm-places.py): 1,148 food (457 fully kosher + groceries;
   691 are regular stores with a kosher section -> gray "Kosher section" chip) and 6,549 shuls.
   Left out: restaurants only "with kosher options", Reform/Conservative/Messianic/"Temple", historic/museum
   buildings, and OSM elements already imported as mikvahs. Hechsher only on 7 (raw text kept in hechsher_other
   for ~125). Addresses: OSM tags, else nearest town (GeoNames; OSM place names inside Israel/Judea-Samaria).
4. DONE 2026-12-02: Add/edit forms per type, Admin approval per type.
   - /submit = "Add a place": pick Mikvah / Kosher food / Shul (?type=food|shul opens on it). Food: kind, meat/dairy,
     hechshers from the admin list (HechsherPicker) + other, kosher tags, kosher-section flag. Shul: nusach + minyanim.
   - Everything lands as pending; Admin > Pending shows the type and has Edit (check minyanim before Approve).
   - Suggest Edit offers hechsher / meat-dairy / nusach / "it closed" per type.
   - Fixed an old double-submit (Next turned into Submit under the click).
5. DONE 2026-12-02: Minyan schedule editor, next minyan, zmanim-relative times per location.
   - MinyanEditor: tefillah, days (+ Sun-Thu / Sun-Fri), fixed time or N min before/after a zman, note, copy/remove.
   - DB: replace_minyanim(place, jsonb) (runs as caller, RLS decides: admin, or submitter while pending);
     minyan_suggestions table + apply_minyan_suggestion(id) (admin only). Admin tab "Minyan times": now vs suggested, Apply/Dismiss.
   - Shul window: "Next minyan" + zman rows show today's clock time, in the shul's own time zone
     (src/lib/zmanim.ts: suncalc, alos 16.1 deg, tzeis 8.5 deg, GRA hours; tz-lookup). Loaded only when a shul with times opens.
   - "Add/Edit minyan times" in the shul window: admin saves directly, others send for review.
   - Not done: "next minyan near me" across many shuls (needs times data first).
6. Name, domain, Hebrew text, polish.
