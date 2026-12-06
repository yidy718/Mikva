# Brief: Mikva Android app (Android Auto + kosher phones)

For whoever builds it (agy). Written 2026-12-06.

## Why
Many people who travel for mikvah, minyan and kosher food use **kosher phones**. These are filtered Android phones
with no open browser: apps get on only through the filter company's approved list. A native Android app with an
**Android Auto** screen gives them the whole map in the car and on the phone, without the web.

## What it shows (all from the existing Mikva data)
| Kind | In the list | In the details |
|---|---|---|
| Mikvah | name, distance, **who it is for** (women / men / both, separate times) | hours, phone, address |
| Shul | name, distance, nusach, men's mikvah if any | **next minyanim today** (Shacharis / Mincha / Maariv), phone |
| Kosher food | name, distance, meat / dairy / pareve | **hechsher**, type (restaurant, grocery, bakery, ...), hours, Shabbos meals |
| Kever | name, distance | yahrzeit, directions note |
| Hachnasat orchim | name, distance, meals / lodging / both | how it works, phone |

From any place, **Navigate** opens Google Maps or Waze, and **Call** opens the dialer.

## Android Auto part (Car App Library)
- Category `androidx.car.app.category.POI`, declared in the `CarAppService` intent filter, plus the
  `androidx.car.app.MAP_TEMPLATES` permission. See https://developer.android.com/training/cars/apps/poi.
- Screens:
  1. **Home**: a row of kinds (Mikvah, Shul, Food, Kevarim, Orchim). Use `PlaceListMapTemplate` for nearby
     results: the car draws the map, so no Mapbox is needed in the car.
  2. **Nearby list**: nearest first, from the car's location. Lists are short while driving, which is the
     library's limit.
  3. **Place**: `PaneTemplate` with the lines from the table above, plus Navigate and Call actions.
  4. **Search**: `SearchTemplate` by name, and by town when parked.
  5. Optional: "along my route" later.
- Follow the driver-distraction rules: no photos, no long text, no typing while moving.
- Test with the Desktop Head Unit (DHU) emulator before Play review.

## Phone part
- Native Kotlin with Jetpack Compose, kept simple. The screens mirror the car: kinds → nearby list → place details,
  plus search and favorites.
- A map on the phone is optional (Mapbox Android SDK, or Google Maps). The list comes first.
- Hebrew and English (the site has both; the strings are in `src/lib/i18n/`).

## Kosher build (product flavor `kosher`)
Filter companies review the app, so this flavor must have:
- no WebView, no links that open a browser, no website buttons (show the URL as text at most);
- no photos (user, OSM or Google);
- no free-text reviews or comments, and no sign-in or social features;
- only these outgoing links: dialer (`tel:`), Google Maps / Waze navigation intents, and email (optional);
- a short list of network domains for the filter's allow-list:
  - the Supabase project URL (data);
  - `mikva.yidy.dev` (optional, for the MCP or a JSON API later);
  - map tiles only if a phone map is used.

The normal flavor can have the website links.

## Data (read-only, same as the website)
Supabase REST with the **anon key**. Row-level security shows only approved, public rows. The URL and key are the
`NEXT_PUBLIC_SUPABASE_*` values in `.env.local` (public by design).
- Nearby: `POST /rest/v1/rpc/nearby_places` with
  `{p_lat, p_lng, p_radius_m (≤30000), p_category: 'mikvah'|'food'|'shul'|'kever'|'hachnasat_orchim'|null}`. It
  returns id, category, name_en, name_he, address, latitude, longitude, phone, website, mikvah_type, food_types,
  meat_dairy, kosher_tags, hechsher_ids, nusach, hours_of_operation, shabbat_meals and distance_m, nearest first,
  at most 400 rows.
- Place: `GET /rest/v1/places?id=eq.<id>&select=*`. Its extra fields are mens_mikvah, mens_mikvah_when,
  mens_mikvah_notes, yahrzeit, kever_type, ho_type and directions_parking.
- Minyanim: `GET /rest/v1/minyanim?place_id=eq.<id>`. Rows have prayer, days (0=Sun..6=Shabbos), time_type
  fixed|zman, fixed_time, zman, offset_minutes and notes. Zmanim-based times need a zmanim library (e.g. KosherJava).
- Hechshers: `GET /rest/v1/hechshers?select=id,name,short_name,logo_url`. Cache it.
- mikvah_type values: women_only, men_only, separate_hours (women and men at separate times), family, unknown.
- Search by name: `GET /rest/v1/places?status=eq.approved&or=(name_en.ilike.*q*,name_he.ilike.*q*)`.
- Reference: `src/app/api/mcp/route.ts` already turns all of this into plain answers. Copy its labels.
- Cache the last results offline: the car is often out of signal.

## Done when
- In the DHU, "Mikvah → nearby" lists real mikvahs with who each is for, a place opens with hours, and Navigate
  starts Google Maps.
- A shul shows today's next minyan times, and a restaurant shows its hechsher.
- The `kosher` flavor APK makes no request outside the domain list, which you can check with a proxy or
  `adb logcat`.
- There is a Play Store listing draft with the Android Auto quality checklist filled in.

## Risks
- Google reviews Android Auto apps against its POI rules, which are written mostly with parking and charging in
  mind. Pitch it as "find places on the way: mikvah, kosher food, prayer".
- Each kosher-filter company has its own approval process. Ask Yidy which filters to target.
