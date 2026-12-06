# Mikva Android App — Status

Last updated: 2026-12-06

## What Works

### 1. Project & Build Setup (reusing KSH Door app toolchain)
- **Package IDs**:
  - `full` flavor: `dev.yidy.mikva` (app name: **Mikva** / **מקווה**)
  - `kosher` flavor: `dev.yidy.mikva.kosher` (app name: **Mikva Kosher** / **מקווה כשר**)
- **Toolchain**: Gradle `9.9.3`, AGP `9.5.3`, Kotlin `2.4.21`, Compose BOM `2026.11.01`, `compileSdk 37.2`, `targetSdk 36`, `minSdk 26`, Java 17 target, built with `JAVA_HOME=~/Android/jdk-21`.
- **Signing**: Dedicated Play upload keystore generated at `keys/upload.jks` (git-ignored) with password `MIKVA_UPLOAD_STORE_PASS` in `.env` (git-ignored). Plain builds use the debug key; pass `-Pplay` for upload-signed Play bundles (`bundleFullRelease` / `bundleKosherRelease`).
- **Credentials**: Reads `supabase.url` and `supabase.anonKey` from git-ignored `local.properties` into `BuildConfig` (never committed; anon key only, never service-role key).
- **Verified build outputs**:
  - `app-full-debug.apk` (22 MB), `app-kosher-debug.apk` (22 MB)
  - `app-full-release.apk` (1.6 MB), `app-kosher-release.apk` (1.6 MB) — R8 shrunk & verified clean
  - `app-full-release.aab` (4.0 MB), `app-kosher-release.aab` (4.0 MB) — signed with `keys/upload.jks`

### 2. Data Layer, Zmanim & Offline Cache
- **`SupabaseApi`** (`app/src/main/java/dev/yidy/mikva/data/network/SupabaseApi.kt`):
  - `POST /rest/v1/rpc/nearby_places` (`p_lat`, `p_lng`, `p_radius_m <= 30000`, `p_category`)
  - `GET /rest/v1/places?id=eq.<id>&select=*` (including `mens_mikvah*`, `yahrzeit`, `kever_type`, `ho_type`, `directions_parking`)
  - `GET /rest/v1/minyanim?place_id=eq.<id>&order=sort.asc`
  - `GET /rest/v1/hechshers?select=id,name,short_name,logo_url` (cached 24h)
  - `GET /rest/v1/places?status=eq.approved&...` search by name (EN/HE) and town/address
  - Enriches shul lists with `mens_mikvah` flags and includes shuls with men's mikvahs when filtering Mikvah → Men.
- **`DomainAllowlistInterceptor`**: Hard-blocks cleartext HTTP and any host outside the configured Supabase host.
- **`MinyanScheduleCalculator`**: Uses KosherJava `ComplexZmanimCalendar` (`alos` 16.1°, `sunrise`, `chatzos`, `mincha_gedola`, `plag`, `sunset`, `tzeis` 8.5°) + fixed times to compute today's upcoming minyanim and the next minyan up to 7 days ahead.
- **`DiskOfflineCache` & `FavoritesStore`**: Caches nearby lists per category, place details, minyanim, and hechshers to disk for out-of-signal driving; stores phone favorites locally with no sign-in.
- **Unit & Live API Tests** (`testFullDebugUnitTest` & `testKosherDebugUnitTest` — all passing):
  - `LiveSupabaseApiTest`: Verified against the live Supabase REST API (Lakewood mikvahs, shuls, food, hechshers, minyanim, getPlace, search).
  - `DomainAllowlistInterceptorTest`, `MinyanScheduleCalculatorTest`, `PlaceFormatterTest`, `CarDetailRowsTest`, `KosherFlavorPolicyTest`, `FullFlavorPolicyTest`.

### 3. Android Auto (`androidx.car.app.category.POI`)
- Registered `MikvaCarAppService` with `androidx.car.app.category.POI` and `androidx.car.app.MAP_TEMPLATES`.
- **`CarHomeScreen`**: `GridTemplate` with 5 kinds (Mikvah, Shul, Food, Kevarim, Orchim) + Search action.
- **`CarNearbyScreen`**: `PlaceListMapTemplate` with native car map markers, `DistanceSpan`, nearest-first sorting, `ConstraintManager` item cap, Mikvah All/Women/Men filter toggle, and offline cache toast.
- **`CarPlaceDetailScreen`**: `PaneTemplate` (<= 4 concise rows, no photos) with category-specific fields (who mikvah is for + hours; shul nusach + men's mikvah + today's next minyanim; food hechsher + meat/dairy + hours + Shabbos meals; kever yahrzeit + directions; orchim offers + details) and **Navigate** (`CarContext.ACTION_NAVIGATE`) + **Call** (`Intent.ACTION_DIAL`) actions.
- **`CarSearchScreen`**: `SearchTemplate` by place name or town (host-gated while driving).
- Uses pure Android `LocationManager` (`AndroidLocationProvider`) with no Google Play Services dependency (works on both Android Auto phones and de-Googled kosher phones).

### 4. Jetpack Compose Phone App
- **Nearby tab**: 5 kind chips, Mikvah (All/Women/Men) and Kosher Food (All/Meat/Dairy/Pareve) sub-filters, nearest-first list, offline cache banner, GPS permission handling.
- **Search tab**: Search by name/address + optional town filter + category chips.
- **Favorites tab**: Local favorites (no account required).
- **Place Detail screen**: Category-specific highlight cards, full today + weekly minyan schedule for shuls, hechsher + Shabbos meals for food, Google Maps / Waze / Call buttons, and Website button **only in `full` flavor** (plain text URL at most in `kosher` flavor).
- **English & Hebrew**: Live `EN` / `עב` toggle with automatic `LayoutDirection.Rtl` / `Ltr`.

### 5. Kosher Flavor Verification & Store Assets
- Flavor-isolated `ExternalActions` (`src/full/` vs `src/kosher/`): `kosher` APK has no browser/HTTP intents, no WebView, no image loader, no photos, no reviews, no sign-in.
- `./tools/verify-kosher.sh` verified both `app-kosher-debug.apk` and `app-kosher-release.apk` (manifest, permissions, POI service, DEX bytecode check for WebView).
- Play Store graphics created in `store/icon-512.png` and `store/feature-1024x500.png`.
- Play Store listing draft + Android Auto quality checklist in `docs/play-store-listing.md`.
- Adapted CDP Play Console publisher script in `tools/play.py`.

---

## How to Build, Test & Install

All Gradle commands use JDK 21 at `~/Android/jdk-21` and Android SDK at `~/Android/Sdk`:

```bash
# Build both debug APKs
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew assembleFullDebug assembleKosherDebug

# Run all unit tests (including live Supabase API + kosher/full flavor policy tests)
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew testFullDebugUnitTest testKosherDebugUnitTest

# Verify kosher APK compliance (manifest, permissions, zero WebView / browser intents)
./tools/verify-kosher.sh app/build/outputs/apk/kosher/debug/app-kosher-debug.apk

# Build Play-signed release bundles (reads MIKVA_UPLOAD_STORE_PASS from .env)
JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew -Pplay bundleFullRelease bundleKosherRelease

# Install debug APKs on a connected phone (both flavors can be installed side by side)
~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/full/debug/app-full-debug.apk
~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/kosher/debug/app-kosher-debug.apk
```

---

## What Is Left to Test by Hand

1. **Android Auto Desktop Head Unit (DHU) walkthrough** (DHU is not yet installed under `~/Android/Sdk/extras/google/auto` and no phone was attached during this build):
   - Install DHU via SDK Manager:
     `JAVA_HOME=~/Android/jdk-21 ~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager "extras;google;auto"`
   - On a phone with Android Auto Developer Mode enabled: start **Head Unit Server** in Android Auto settings, connect via USB, install `app-full-debug.apk`, then run:
     ```bash
     ~/Android/Sdk/platform-tools/adb forward tcp:5277 tcp:5277
     ~/Android/Sdk/extras/google/auto/desktop-head-unit
     ```
   - Verify in DHU:
     - Home screen displays Mikvah, Shul, Food, Kevarim, Orchim + Search.
     - **Mikvah → nearby** lists real mikvahs with who each is for; opening one shows hours and **Navigate** launches Google Maps.
     - **Shul → nearby** opens a shul with today's next minyanim.
     - **Food → nearby** opens a restaurant with its hechsher.
     - **Search** finds a place by name/town while parked.
     - Capture DHU screenshots for Play Store review.
2. **Phone & Kosher-phone manual checks**:
   - Install `app-full-debug.apk` and `app-kosher-debug.apk` on a real phone (and/or emulator `Pixel_3a_API_34_extension_level_7_x86_64`), verify GPS fix, Google Maps / Waze / Dialer intents, Hebrew RTL layout, and capture Play Store phone screenshots into `store/`.
   - Verify `kosher` APK makes **zero network calls outside `eoohyqgejbakmuhhlxwm.supabase.co`** via proxy (mitmproxy/Charles) or `adb logcat` while tapping through all screens.
3. **Optional future enhancements**:
   - "Along my route" search in Android Auto.
   - Optional Mapbox/Google map tab on the `full` phone flavor if desired.
   - Play Store privacy policy page on `mikva.yidy.dev`.

---

## Needed From Yidy

1. **Back up the upload key now**: Copy `keys/upload.jks` and `MIKVA_UPLOAD_STORE_PASS` (from `.env`) to the **offsite backup and Proton Pass**. (Do not lose this key — Google Play App Signing binds future uploads to it.)
2. **Play Console app entry**:
   - Create the new Mikva app (`dev.yidy.mikva`) in Play Console (under developer account `8426550334088417348`, same as KSH Door).
   - Enable Android Auto form factor under *Release → Setup → Advanced settings → Form factors*.
   - Update `APP_ID` in `tools/play.py` with the new Play Console app ID, then publish `app-full-release.aab` to Internal Testing first.
   - Decide whether `dev.yidy.mikva.kosher` will also have its own Play Console listing or be distributed directly to kosher filter companies as a signed APK/AAB.
3. **Kosher filter targets**: Let us know which kosher-filter companies to submit to (e.g., Techloq, Meshimer, Gentech, MB Smart, Hadran/NetFree, Fig, Sunbeam, KosherPlay) so we can package any filter-specific forms or metadata they require.
4. **Privacy policy URL & Play Console contact details**: Confirm the privacy policy URL (e.g. `https://mikva.yidy.dev/privacy`) for Play Console Data Safety / Store listing.
