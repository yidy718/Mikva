# Mikva Android App — Status

Last updated: 2026-12-06 (Round 5 — `0.6.0`, `versionCode 8`)

## What Works

### 1. Project & Build Setup
- **Package IDs & Version**:
  - `full` flavor (regular Play app): `dev.yidy.mikva`, label **Mikva** / **מקווה**, `versionCode 8`, `versionName 0.6.0`.
  - `kosher` flavor (filtered-phone Play app): `dev.yidy.mikva.kosher`, label **Mikva Kosher** / **מקווה כשר**, `versionCode 8`, `versionName 0.6.0-kosher`.
- **Toolchain**: Gradle `9.9.3`, AGP `9.5.3`, Kotlin `2.4.21`, Compose BOM `2026.11.01`, `compileSdk 37.2`, `targetSdk 36`, `minSdk 26`, Java 17 target, built with `JAVA_HOME=~/Android/jdk-21`.
- **Signing**: Dedicated Play upload keystore at `keys/upload.jks` (git-ignored) with password `MIKVA_UPLOAD_STORE_PASS` in `.env` (git-ignored). Plain builds use the debug key; pass `-Pplay` for upload-signed Play releases (`assembleFullRelease` / `assembleKosherRelease` / `bundleFullRelease` / `bundleKosherRelease`).
- **Credentials**: Reads `supabase.url` and `supabase.anonKey` (both flavors) plus `mapbox.token` (`full` flavor BuildConfig only) from git-ignored `local.properties` (never committed).
- **Verified build outputs (`0.6.0` / `versionCode 8`)**:
  - `app-kosher-debug.apk` (22 MB)
  - `app-full-release.apk` (50 MB), `app-kosher-release.apk` (1.9 MB) — Play-signed, R8 shrunk, verified clean with `./tools/verify-kosher.sh` (debug + release), and smoke-tested on Android emulator (API 34) with zero crashes in `logcat -b crash`.

### 2. Browse by City (New in Round 5 — Both Flavors, Phone UI Only)
1. **Data & Caching (`Models.kt`, `SupabaseApi`, `OfflineCache`, `MikvaRepository`, `AreaBrowseLogic`)**:
   - Added `Area` / `AreaCountsRequest` models and `city_id` / `neighborhood_id` fields on `Place`.
   - Calls `POST /rest/v1/rpc/area_counts` (`{p_category, p_country, p_city}`) with anon key and caches city counts per kind in memory + disk (`DiskOfflineCache`, 24-hour TTL) with offline fallback.
   - Loads a city's approved places via `GET /rest/v1/places?select=...&city_id=eq.<id>&status=eq.approved&category=eq.<kind>&order=name_en&limit=3000` and neighborhoods/per-kind counts via `rpc/area_counts` with `p_city`.
   - Matches website naming/label rules (`src/lib/areas.ts`): Hebrew UI shows `name_he` when present else `name`, US cities append `, <admin1>`, and ISO-2 country codes resolve via `java.util.Locale` display names in the active UI language.
2. **Search Tab Entry Point & Browse Screen (`MikvaApp`, `BrowseCitiesScreen`)**:
   - When the Search tab input is empty, displays a **"Browse by city"** / **"לפי עיר"** card (keeping the existing `mikva.yidy.dev/api/towns` search results untouched).
   - Browse screen shows kind chips (defaulting to the currently selected kind), a local filter box (matching city name, Hebrew name, state/district, or country name), and collapsible country headers ordered by total places descending with the user's own country (from last known location or phone locale) first and expanded.
   - Displays `"City and neighborhood names: GeoNames (CC BY 4.0)"` (and Hebrew equivalent) at the bottom.
3. **City Screen & Map/Nearby Action (`BrowseCityScreen`, `MapTabScreen`)**:
   - Headline `"<Kind plural> in <City>"` (e.g. `"Shuls in Brooklyn"` / `"בתי כנסת בברוקלין"`), subtitle state/country + count, kind chips with counts for that city, neighborhood chips with counts (**All** + each neighborhood sorted by count desc), and place list (`name`, `neighborhood · address`).
   - Tapping a place opens `PlaceDetailScreen` and returns cleanly to the city list on back.
   - Top-bar **Map** (`full` flavor) opens the Map tab centered on the city (`zoom 13`); **Nearby** (`kosher` flavor) opens the Nearby list around the city center (`placesInTown`, nearest first), matching existing town search.

### 3. Opening Hours & Minyan Times Entry, Suggestions & OSM Hours Display (Round 4 — Phone UI Only)
1. **OSM + JSON Opening Hours Parser & Display (`OpeningHours.kt`, `PlaceDetailScreen`)**:
   - Parses both the website's `hours_of_operation` JSON object (`{ sunday: { open, close, closed }, ... }`) and OpenStreetMap `opening_hours` strings (including `Mo-Sa 06:00-22:00; Su off`, `Su-We 12:00-24:00; Th 12:00-01:00; Fr 08:00-(sunset-02:48); Sa off`, `24/7`, multi-range days, wraparound day ranges, overriding rules, and unparseable/free-text fallbacks) without crashing on `null`, `{}`, or malformed inputs.
   - Displays a clean weekly table on `PlaceDetailScreen` (highlighting today), shows raw text lines for any unparsed parts, and computes an **Open now / Closed now** badge (handling `24:00`, overnight spillover from the previous day, and solar sunset endpoints via KosherJava when coordinates are available).
2. **Add-a-Place Hours & Minyan Times (`HoursEditor`, `MinyanEditor`, `AddPlaceScreen`)**:
   - Added **Opening hours** section (Sun..Sat with Closed toggle, Material 3 24h time pickers, and **Copy to all weekdays**) for all kinds except `kever`, storing `places.hours_of_operation` in the website's exact JSON shape (`sunday`..`saturday` -> `{open, close, closed}`).
   - Added **Minyan times** section (shul only) supporting all 6 prayers (`vasikin`, `shacharis`, `mincha`, `mincha_maariv`, `maariv`, `kabbalas_shabbos`), days `0..6` with `Sun–Thu` / `Sun–Fri` presets, fixed `HH:MM` or zman + signed offset (`-180..180` min across all 7 zmanim), and notes. After place insert succeeds, calls `POST /rest/v1/rpc/replace_minyanim` (`{p_place, p_schedule}`) with bearer auth.
   - Removed the old "Opening hours and minyan times can be added on mikva.yidy.dev" note from the submit success screen.
3. **Update Hours & Update Minyan Times for Existing Places (`UpdatePlaceScreens`, `ScheduleAndSuggestions`)**:
   - Place page now shows **Update hours** (any kind except `kever`) and **Update minyan times** (shuls) to everyone; if signed out, prompts sign-in first and continues straight into the editor pre-filled with existing data.
   - **Hours** submits `POST /rest/v1/corrections` (`Prefer: return=minimal`) with `{mikvah_id, type: "missing_info"|"outdated_info", field: "hours_of_operation", current_value, suggested_value, description, status: "pending"}`.
   - **Minyan times** submits `POST /rest/v1/minyan_suggestions` (`Prefer: return=minimal`) with `{place_id, schedule, note}` validated against `valid_minyan_schedule`.
   - Both show *"Thanks! An admin will check it."* / *"תודה! מנהל יבדוק את זה."* on success.
4. **Google Maps Place Listing Button (`full` flavor ONLY)**:
   - On `PlaceDetailScreen`, `full` flavor adds a **Google Maps** button opening `https://www.google.com/maps/search/?api=1&query=<url-encoded name + address>` (to view Google's hours and reviews; opens Google Maps app or browser). Existing turn-by-turn navigation button (`google.navigation:` / `geo:`) is labeled **Navigate** / **ניווט** in both flavors; `kosher` has no Google Maps web/search button or `https://` URLs.

### 4. Accounts, Add a Place & My Places (Round 3 — Both Flavors, Phone UI Only)
1. **Accounts (`SupabaseAuthApi`, `FileSessionStorage`, `AuthSessionManager`, `AccountScreen`)**:
   - Email + password accounts shared with `mikva.yidy.dev`, calling Supabase Auth REST directly on the Supabase host (`apikey` header):
     - Sign in: `POST /auth/v1/token?grant_type=password`
     - Create account: `POST /auth/v1/signup?redirect_to=https%3A%2F%2Fmikva.yidy.dev%2Fauth%2Fconfirmed` (email confirmation ON; shows confirmation prompt when no session is returned)
     - Forgot password: `POST /auth/v1/recover?redirect_to=https%3A%2F%2Fmikva.yidy.dev%2Fauth%2Freset`
     - Session refresh: `POST /auth/v1/token?grant_type=refresh_token` (proactively refreshed before expiry and retried once on HTTP 401)
     - Sign out: `POST /auth/v1/logout` with bearer token, then clears local session
   - Session (`access_token`, `refresh_token`, `expires_at_ms`, `user_id`, `email`) stored in app-private `noBackupFilesDir/mikva_auth_session.json` (`0600`), never logged (`toString()` redacted).
   - Plain-word English & Hebrew error messages (`AuthErrorMapper`) for wrong credentials, unconfirmed email, existing account, weak password, rate limiting, expired session, and network failures.
   - Account icon in the top bar opens `AccountScreen`: signed out -> Sign in / Create account / Forgot password; signed in -> email, **Add a place**, **My places**, and Sign out.
2. **Add a Place (`PlaceSubmission`, `PlaceInsertBuilder`, `AddPlaceScreen`)**:
   - Entry points: `+` FAB on **Nearby** (both flavors) and **Map** (`full` flavor), plus **Add a place** on **Account**. If signed out, prompts to sign in first and then continues straight into the form.
   - Ports website validation and per-kind insert rules (`submit/page.tsx` and `lib/validations/mikvah.ts`) for all 5 kinds (`mikvah`, `shul`, `food`, `kever`, `hachnasat_orchim`), sending ONLY the fields belonging to the selected kind plus `category`, `submitted_by`, and `status = "pending"`.
   - Location picker: **Use my location** (GPS + `GET https://mikva.yidy.dev/api/geocode?lat=..&lng=..&lang=en|he`) or address autocomplete (`GET https://mikva.yidy.dev/api/geocode?q=...&lang=en|he`). In `full`, also supports fine-tuning the pin on an expandable MapLibre map.
   - Duplicate warning before submit: calls `nearby_places` within 100 m for the same kind and prompts *"Is it one of these?"* with a **Continue anyway** option.
   - **Full flavor only** (`src/full/`): optional Website field and up to 5 photos via Android Photo Picker (zero storage permission), re-encoded as JPEG (max side 1600 px, quality 85) and uploaded to `POST /storage/v1/object/mikvah-photos/<uid>/<epoch>-<6 random>.jpg`, storing public URLs in `photos`.
   - **Kosher flavor**: no Website field, no photos UI or upload code, and neither `website` nor `photos` in the insert payload.
   - Success screen: *"Thanks! An admin will check it before it shows on the map."*
3. **My Places (on `AccountScreen`)**:
   - `GET /rest/v1/places?submitted_by=eq.<uid>&select=id,category,name_en,name_he,address,status,created_at&order=created_at.desc` with bearer auth and 401 refresh retry.
   - Shows status badges (*Waiting for review* / *On the map* / *Not approved*); tapping an approved place opens its `PlaceDetailScreen`.

### 5. Full-Flavor Phone Features (strictly in `src/full/` + `fullImplementation`)
All full-only features are compiled only into `full`; `kosher` uses no-op stubs and has zero Coil, MapLibre, Mapbox, Hebcal, photo-picker/upload, website-input, or share code/dependencies.

1. **Photos** (`coil-compose 2.7.0`, `fullImplementation` only):
   - Place Detail swipeable `HorizontalPager` photo strip with `external_photo` attribution links, list thumbnails with batched prefetch, and upload support on Add a Place.
2. **Links + Community Groups** (`CommunityLinksSection`): `POST /rest/v1/rpc/links_near`.
3. **Interactive Map Tab** (`MapLibre Native Android 11.13.5`, `fullImplementation` only):
   - `MapLibre.getInstance` runs before `HttpRequestUtil.setOkHttpClient` (`FlavorInit.kt`, fixing the 0.2.0 launch crash).
   - Mapbox `streets-v12` 512px `@2x` raster tiles, colored pins per kind, synced filters + **All**, **Search this area**, **My Location**, and `+` **Add a place** FAB.
4. **Shabbat Planner Tab** (`ShabbatTabScreen`, `ShabbatPlannerLogic`, `HebcalApi`, `MapboxSearchApi`).
5. **Share Action**: Android share sheet for `https://mikva.yidy.dev/map?place=<id>`.

### 6. Shared Data Layer, City Search, Domain Allowlists & Offline Cache
- **`SupabaseApi`**: `nearby_places`, `getPlace`, `getShulMensMikvahInfo`, `getMinyanim`, `getHechshers` (24h cache), `searchPlaces`, `searchTowns` (`mikva.yidy.dev/api/towns`), `geocodeSearch` & `reverseGeocode` (`mikva.yidy.dev/api/geocode`), `submitPlace`, `getMyPlaces`, `replaceMinyanim`, `submitMinyanSuggestion`, `submitHoursCorrection`, `areaCounts` (`rpc/area_counts`, 24h memory + disk cache), and `placesInCity`.
- **Search by city (`0.3.0`)**: Single search box combining places (`SearchRanking`) and towns (`mikva.yidy.dev/api/towns`), plus `CarTownScreen` on Android Auto.
- **Domain allowlists**:
  - `kosher` flavor (`FlavorInit.allowedHosts`): **exactly two hosts** — Supabase host (`*.supabase.co`) and `mikva.yidy.dev` (JSON APIs `/api/towns` and `/api/geocode` only; cleartext HTTP blocked).
  - `full` flavor (`FlavorInit.allowedHosts`): Supabase host + `mikva.yidy.dev` + `commons.wikimedia.org`, `upload.wikimedia.org`, `api.mapbox.com` / `*.tiles.mapbox.com`, `www.hebcal.com` / `hebcal.com`.
- **Unit Tests** (`testFullDebugUnitTest` & `testKosherDebugUnitTest` — all passing, zero live network calls):
  - Existing: `LiveSupabaseApiTest`, `DomainAllowlistInterceptorTest`, `MinyanScheduleCalculatorTest`, `PlaceFormatterTest`, `CarDetailRowsTest`, `SearchRankingTest`, `ShabbatPlannerLogicTest`, `CommunityLinksQueryTest`, `FullFlavorPolicyTest`, `KosherFlavorPolicyTest`, `SupabaseAuthTest`, `PlaceSubmissionTest`, `PhotoUploadHelperTest`, `OpeningHoursParserTest`, `ScheduleAndSuggestionsTest`.
  - New in Round 5: `AreaBrowseTest` (parsing `area_counts`, Hebrew `name_he` fallback & US `, <admin1>` label rules, `Locale` country names, city screen titles/subtitles, grouping by country with user-country-first + total desc, nearest-city & locale user country detection, local filtering, neighborhood counting/filtering/subtitles, mock OkHttp tests for `areaCounts` & `placesInCity`, and `MikvaRepository` memory + disk caching + offline fallback).

### 7. Android Auto (`androidx.car.app.category.POI`)
- `CarHomeScreen`, `CarNearbyScreen`, `CarPlaceDetailScreen`, `CarSearchScreen`, `CarTownScreen`. Strictly no accounts, no add-place form, no hours/minyan editors, no Browse by city, no photos, no custom map SDK, and no browser links in the car.

### 8. Kosher Flavor Verification & Emulator Smoke Test
- `./tools/verify-kosher.sh` passed on **both** `app-kosher-debug.apk` and `app-kosher-release.apk` (zero storage/media permissions, zero WebView/Coil/browser references, zero `http(s)://` in kosher `ExternalActions`).
- Emulator smoke test (`Pixel_3a_API_34_extension_level_7_x86_64` with `-skin 1080x2220 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot-save`) passed on **both** signed release APKs (`dev.yidy.mikva` and `dev.yidy.mikva.kosher`):
  - Verified Search tab empty state **"Browse by city"** / **"לפי עיר"**, United States first & expanded (from mock Brooklyn GPS), kind switching (`Shul`), Brooklyn (`Shuls in Brooklyn` / `בתי כנסת בברוקלין`) and Jerusalem (`בתי כנסת בירושלים`), neighborhood chip filtering (`Borough Park 25`, `גונן 28`), tapping a place to open `PlaceDetailScreen` and returning to the city list, full-flavor **Map** action opening MapLibre centered on Jerusalem, kosher-flavor **Nearby** action opening the Nearby list around Jerusalem's center, GeoNames credit at bottom, and completely empty `adb logcat -d -b crash`.

---

## How to Build, Test & Install

All Gradle commands use JDK 21 at `~/Android/jdk-21` and Android SDK at `~/Android/Sdk`:

```bash
# Build debug APKs
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew assembleFullDebug assembleKosherDebug

# Run all unit tests (both flavors)
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew testFullDebugUnitTest testKosherDebugUnitTest

# Verify kosher APK compliance (debug + release)
./tools/verify-kosher.sh app/build/outputs/apk/kosher/debug/app-kosher-debug.apk
./tools/verify-kosher.sh app/build/outputs/apk/kosher/release/app-kosher-release.apk

# Build Play-signed release APKs / bundles (reads MIKVA_UPLOAD_STORE_PASS from .env)
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew -Pplay assembleFullRelease assembleKosherRelease
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew -Pplay bundleFullRelease bundleKosherRelease
```

---

## What Is Left to Test by Hand

1. **Real account round-trip (both flavors)**:
   - Create a real account, confirm via the email link on `mikva.yidy.dev/auth/confirmed`, sign in on the app, verify session survives app restart, and test Forgot Password (`mikva.yidy.dev/auth/reset`).
2. **Submit a real pending place with hours & minyan times, and Update existing places**:
   - Submit a new shul with opening hours + minyan times (`replace_minyanim`), and verify both appear in admin review on `mikva.yidy.dev`.
   - On an existing place, submit **Update hours** (`corrections`) and on an existing shul submit **Update minyan times** (`minyan_suggestions`), verify both show *"Thanks! An admin will check it."* and appear in the admin review queue on `mikva.yidy.dev`.
   - In `full` flavor, tap **Google Maps** on a place page and verify it opens the place's Google Maps listing (hours & reviews).
   - Test GPS "Use my location" + address autocomplete + duplicate warning within 100 m + full-flavor photo upload (up to 5 photos) + Hebrew RTL toggle (`עב`).
3. **Android Auto Desktop Head Unit (DHU)**:
   - Run through Home -> Nearby / Search / Town -> Place Detail while parked; confirm car screens remain photo-free and map-SDK-free.
