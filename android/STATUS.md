# Mikva Android App — Status

Last updated: 2026-12-06 (Round 2 — `0.2.0`, `versionCode 3`)

## What Works

### 1. Project & Build Setup
- **Package IDs & Version**:
  - `full` flavor (regular Play app): `dev.yidy.mikva`, label **Mikva** / **מקווה**, `versionCode 3`, `versionName 0.2.0`.
  - `kosher` flavor (filtered-phone Play app): `dev.yidy.mikva.kosher`, label **Mikva Kosher** / **מקווה כשר**, `versionCode 3`, `versionName 0.2.0-kosher`.
- **Toolchain**: Gradle `9.9.3`, AGP `9.5.3`, Kotlin `2.4.21`, Compose BOM `2026.11.01`, `compileSdk 37.2`, `targetSdk 36`, `minSdk 26`, Java 17 target, built with `JAVA_HOME=~/Android/jdk-21`.
- **Signing**: Dedicated Play upload keystore at `keys/upload.jks` (git-ignored) with password `MIKVA_UPLOAD_STORE_PASS` in `.env` (git-ignored). Plain builds use the debug key; pass `-Pplay` for upload-signed Play bundles (`bundleFullRelease` / `bundleKosherRelease`).
- **Credentials**: Reads `supabase.url` and `supabase.anonKey` (both flavors) plus `mapbox.token` (`full` flavor BuildConfig only) from git-ignored `local.properties` (never committed).
- **Verified build outputs (`0.2.0` / `versionCode 3`)**:
  - `app-full-debug.apk` (70 MB), `app-kosher-debug.apk` (22 MB)
  - `app-full-release.apk` (50 MB), `app-kosher-release.apk` (1.6 MB) — R8 shrunk & verified clean
  - `app-full-release.aab` (22 MB), `app-kosher-release.aab` (4.1 MB) — signed with `keys/upload.jks`

### 2. Full-Flavor Phone Features (New in Round 2 — strictly in `src/full/` + `fullImplementation`)
All new features are compiled only into `full`; `kosher` uses no-op stubs and has zero Coil, MapLibre, Mapbox, Hebcal, photo, or share code/dependencies.

1. **Photos** (`coil-compose 2.7.0`, `fullImplementation` only):
   - Place Detail shows a swipeable `HorizontalPager` photo strip (with page counter and dots) combining uploaded `places.photos` and `places.external_photo`.
   - `external_photo` always displays the `Photo: <credit>` (`צילום: <credit>`) caption bar with a clickable underlined link to `external_photo.link`.
   - Nearby, Search, and Favorites lists display crisp `56 dp` rounded thumbnails when photos exist; Nearby lists prefetch photo URLs asynchronously via a single batched query filtered to rows that actually have photos (`or=(external_photo.not.is.null,photos.neq.{})`) so list rendering stays instant.
   - Coil uses the full-flavor allowlisted `OkHttpClient` with a descriptive `User-Agent` (`MikvaAndroid/0.2.0 (https://mikva.yidy.dev)`) so Wikimedia Commons images load cleanly without 403s.
2. **Links + Community Groups** (`CommunityLinksSection`):
   - Place Detail (and Shabbat Planner) calls `POST /rest/v1/rpc/links_near` with `{p_lat, p_lng}` (mirroring `CommunityLinks.tsx`, cached 30 min per 3-decimal coordinate).
   - Displays local groups with a distinct icon & color per `kind` (`whatsapp`, `telegram`, `facebook`, `website`, `other`); tapping opens the link in the appropriate installed app or browser.
3. **Interactive Map Tab** (`MapLibre Native Android 11.13.5`, `fullImplementation` only):
   - Dedicated **Map** (`מפה`) tab in the phone bottom bar with colored pin markers for all 5 place kinds (including Mikvah subtype colors and food shop/restaurant/kosher-section colors matching the website).
   - Shares the exact same kind, Mikvah (All/Women/Men — including shuls with men's mikvahs), and Food (All/Meat/Dairy/Pareve) filters with the Nearby tab, plus an **All** chip to display every kind at once.
   - Tapping any pin highlights it and opens a bottom preview card (thumbnail, subtitle, distance, address, favorite, Navigate, and View Details → Place Detail).
   - Supports panning to a new area with a floating **Search this area** button and a **My Location** button.
   - **Map tile choice**: Uses a local MapLibre Style JSON backed by Mapbox's Raster Styles API (`https://api.mapbox.com/styles/v1/mapbox/streets-v12/tiles/512/{z}/{x}/{y}@2x?access_token=...`) with `© Mapbox © OpenStreetMap` attribution, bound via `HttpRequestUtil.setOkHttpClient(...)` to the allowlisted HTTP client. Chosen because Mapbox's `streets-v12` vector style JSON relies on Mapbox GL JS v2/v3 spec features (`mapbox://` URIs, projections/imports) that can fail or render blank in MapLibre Native, whereas Mapbox's 512px `@2x` raster tiles render the exact same `streets-v12` map cleanly over standard HTTPS on `api.mapbox.com` alone (and never touch OpenStreetMap's own tile servers).
4. **Shabbat Planner Tab** (`ShabbatTabScreen`, `ShabbatPlannerLogic`, `HebcalApi`, `MapboxSearchApi`):
   - Dedicated **Shabbat** (`שבת`) tab + a **Shabbat here** (`שבת כאן`) shortcut button on Place Detail.
   - **Walk-from point picker**: Use my location, search any hotel/address/Mikva place (Mapbox Geocoding + Mikva search), or pick a nearby hotel (Mapbox Search Box hotel category, sorted by walking minutes to the nearest shul, filtering generic names like "Hotel").
   - **Times**: Fetches candle lighting, havdalah, parsha (EN/HE), and Shabbat-window holidays from `https://www.hebcal.com/shabbat` (auto-resolving the place's IANA `tzid` from coordinates and noting when local time differs from the phone's time zone), with clickable Hebcal CC BY 4.0 credit.
   - **Shuls**: Up to 8 walkable shuls (<= 40 min walk using `round(distance * 1.3 / 80)`), falling back to 3 nearest; batch-loads minyanim and displays Friday-night (`mincha`, `mincha_maariv`, `kabbalas_shabbos`, `maariv`) and Shabbat-morning (`vasikin`, `shacharis`) times.
   - **Shabbat Meals**: Places with `shabbat_meals` plus Chabad detection (`nusach == "chabad"` or `/chabad|lubavitch|חב"ד|חבד/i`, up to 3, without duplicating places that already list `shabbat_meals`) with direct Call action.
   - **Friday Shopping**: Bakeries, groceries, butchers, delis, takeout, and caterers within 3 km (up to 8) with parsed Friday hours (both structured JSON `{friday: {open, close, closed}}` and OSM `opening_hours` strings including ranges, wrap-around, `24/7`, and rule overrides).
   - **Mikvahs & Local Groups**: Up to 3 nearest mikvahs within 15 km + `CommunityLinksSection`.
5. **Share Action**:
   - Share icon in Place Detail `TopAppBar` and **Share** (`שתף`) action button opening the Android share sheet with the place name and `https://mikva.yidy.dev/map?place=<id>`.

### 3. Shared Data Layer, Domain Allowlists & Offline Cache
- **`SupabaseApi`**: `nearby_places`, `getPlace`, `getShulMensMikvahInfo`, `getMinyanim`, `getHechshers` (24h cache), and `searchPlaces` (selects `photos,external_photo` only when `!BuildConfig.IS_KOSHER_FLAVOR`).
- **Domain allowlists**:
  - `kosher` flavor (`FlavorInit.allowedHosts`): **Supabase host only** (`eoohyqgejbakmuhhlxwm.supabase.co`), cleartext HTTP blocked.
  - `full` flavor (`FlavorInit.allowedHosts`): Supabase host + `commons.wikimedia.org`, `upload.wikimedia.org` (photos) + `api.mapbox.com` / `*.tiles.mapbox.com` (map tiles, geocoding, hotels) + `www.hebcal.com` / `hebcal.com` (Shabbat times) + `mikva.yidy.dev`.
- **Unit & Live API Tests** (`testFullDebugUnitTest` & `testKosherDebugUnitTest` — all passing):
  - Existing: `LiveSupabaseApiTest`, `DomainAllowlistInterceptorTest`, `MinyanScheduleCalculatorTest`, `PlaceFormatterTest`, `CarDetailRowsTest`, `KosherFlavorPolicyTest`.
  - New in Round 2: `ShabbatPlannerLogicTest` (walk minutes, 40-min walkable limit & fallback, Chabad detection, Friday hours JSON + OSM parser, Friday-night/Shabbat-morning minyan filters, Hebcal parsing, hotel sorting), `CommunityLinksQueryTest` (`links_near` RPC URL/headers/payload + all 5 kinds decoding), expanded `FullFlavorPolicyTest` (share URL/text, photo/credit extraction, full allowlist, Mapbox raster style & pin icons), expanded `KosherFlavorPolicyTest`.

### 4. Android Auto (`androidx.car.app.category.POI`)
- Unchanged from Round 1: `CarHomeScreen`, `CarNearbyScreen`, `CarPlaceDetailScreen`, `CarSearchScreen`. Strictly no photos, no custom map SDK, and no browser links in the car.

### 5. Kosher Flavor Verification
- `./tools/verify-kosher.sh` passed on **both** `app-kosher-debug.apk` and `app-kosher-release.apk`.
- Verified `app-kosher-release.apk` (1.6 MB) contains zero Coil or MapLibre files/classes and keeps the exact same permissions and Supabase-only domain allowlist.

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

# Build Play-signed release bundles (reads MIKVA_UPLOAD_STORE_PASS from .env)
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew -Pplay bundleFullRelease bundleKosherRelease
```

---

## What Is Left to Test by Hand

1. **Full flavor (`app-full-debug.apk` / `app-full-release.aab`) on a phone**:
   - **Photos**: Open a place with Wikimedia `external_photo` (e.g., *Congregation Beth Israel* or *Synagoge Agudas Achim*) and verify the image loads, `Photo: Wikimedia Commons` caption is visible, and tapping the credit link opens the Wikimedia file page. Also check list thumbnails render smoothly while scrolling.
   - **Community groups**: Open a place in an area that has active `community_links` rows (or add a test row in Supabase) and verify icons per kind (`whatsapp`, `telegram`, `facebook`, `website`, `other`) and that tapping launches WhatsApp/Telegram/browser.
   - **Map tab**: Verify Mapbox `streets-v12` tiles load smoothly in MapLibre, pins show distinct colors per kind, toggling **All / Mikvah (All/Women/Men) / Shul / Food (All/Meat/Dairy/Pareve) / Kevarim / Orchim** stays synced with Nearby, panning shows **Search this area**, and tapping a pin opens the bottom preview card → Place Detail.
   - **Shabbat planner**: Test from current GPS location AND by searching a distant city/hotel (e.g., Antwerp or Jerusalem — verify local time zone notice, Hebcal candle lighting & havdalah, nearby hotels with shul walk minutes, Friday-night/Shabbat-morning minyanim, meals + Chabad houses, Friday shopping hours, and mikvahs). Test jumping from Place Detail via **Shabbat here**.
   - **Share**: Tap Share on Place Detail and confirm the Android share sheet shares `<Place Name>\nhttps://mikva.yidy.dev/map?place=<id>`.
   - **Hebrew RTL**: Toggle `עב` / `EN` across Map, Shabbat, and Place Detail.
2. **Kosher flavor (`app-kosher-debug.apk` / `app-kosher-release.aab`)**:
   - Confirm only 3 tabs (Nearby, Search, Favorites) appear, no photos/thumbnails/community links/Share button/Website button appear, and proxy/logcat confirms zero network calls outside `eoohyqgejbakmuhhlxwm.supabase.co`.
3. **Android Auto Desktop Head Unit (DHU)**:
   - Install DHU (`sdkmanager "extras;google;auto"`) and run through Home → Nearby → Place Detail → Navigate/Call and Search while parked; confirm car screens remain photo-free and map-SDK-free.
