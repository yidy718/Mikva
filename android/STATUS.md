# Mikva Android App — Status

Last updated: 2026-12-06 (Round 3 — `0.4.0`, `versionCode 6`)

## What Works

### 1. Project & Build Setup
- **Package IDs & Version**:
  - `full` flavor (regular Play app): `dev.yidy.mikva`, label **Mikva** / **מקווה**, `versionCode 6`, `versionName 0.4.0`.
  - `kosher` flavor (filtered-phone Play app): `dev.yidy.mikva.kosher`, label **Mikva Kosher** / **מקווה כשר**, `versionCode 6`, `versionName 0.4.0-kosher`.
- **Toolchain**: Gradle `9.9.3`, AGP `9.5.3`, Kotlin `2.4.21`, Compose BOM `2026.11.01`, `compileSdk 37.2`, `targetSdk 36`, `minSdk 26`, Java 17 target, built with `JAVA_HOME=~/Android/jdk-21`.
- **Signing**: Dedicated Play upload keystore at `keys/upload.jks` (git-ignored) with password `MIKVA_UPLOAD_STORE_PASS` in `.env` (git-ignored). Plain builds use the debug key; pass `-Pplay` for upload-signed Play releases (`assembleFullRelease` / `assembleKosherRelease` / `bundleFullRelease` / `bundleKosherRelease`).
- **Credentials**: Reads `supabase.url` and `supabase.anonKey` (both flavors) plus `mapbox.token` (`full` flavor BuildConfig only) from git-ignored `local.properties` (never committed).
- **Verified build outputs (`0.4.0` / `versionCode 6`)**:
  - `app-kosher-debug.apk` (22 MB)
  - `app-full-release.apk` (50 MB), `app-kosher-release.apk` (1.7 MB) — Play-signed, R8 shrunk, verified clean, and smoke-tested on Android emulator (API 34) with zero crashes in `logcat -b crash`.

### 2. Accounts, Add a Place & My Places (New in Round 3 — Both Flavors, Phone UI Only)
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
   - Success screen: *"Thanks! An admin will check it before it shows on the map."* (noting opening hours and minyan times can be added on `mikva.yidy.dev`).
3. **My Places (on `AccountScreen`)**:
   - `GET /rest/v1/places?submitted_by=eq.<uid>&select=id,category,name_en,name_he,address,status,created_at&order=created_at.desc` with bearer auth and 401 refresh retry.
   - Shows status badges (*Waiting for review* / *On the map* / *Not approved*); tapping an approved place opens its `PlaceDetailScreen`.

### 3. Full-Flavor Phone Features (strictly in `src/full/` + `fullImplementation`)
All full-only features are compiled only into `full`; `kosher` uses no-op stubs and has zero Coil, MapLibre, Mapbox, Hebcal, photo-picker/upload, website-input, or share code/dependencies.

1. **Photos** (`coil-compose 2.7.0`, `fullImplementation` only):
   - Place Detail swipeable `HorizontalPager` photo strip with `external_photo` attribution links, list thumbnails with batched prefetch, and upload support on Add a Place.
2. **Links + Community Groups** (`CommunityLinksSection`): `POST /rest/v1/rpc/links_near`.
3. **Interactive Map Tab** (`MapLibre Native Android 11.13.5`, `fullImplementation` only):
   - `MapLibre.getInstance` runs before `HttpRequestUtil.setOkHttpClient` (`FlavorInit.kt`, fixing the 0.2.0 launch crash).
   - Mapbox `streets-v12` 512px `@2x` raster tiles, colored pins per kind, synced filters + **All**, **Search this area**, **My Location**, and `+` **Add a place** FAB.
4. **Shabbat Planner Tab** (`ShabbatTabScreen`, `ShabbatPlannerLogic`, `HebcalApi`, `MapboxSearchApi`).
5. **Share Action**: Android share sheet for `https://mikva.yidy.dev/map?place=<id>`.

### 4. Shared Data Layer, City Search, Domain Allowlists & Offline Cache
- **`SupabaseApi`**: `nearby_places`, `getPlace`, `getShulMensMikvahInfo`, `getMinyanim`, `getHechshers` (24h cache), `searchPlaces`, `searchTowns` (`mikva.yidy.dev/api/towns`), `geocodeSearch` & `reverseGeocode` (`mikva.yidy.dev/api/geocode`), `submitPlace`, and `getMyPlaces`.
- **Search by city (`0.3.0`)**: Single search box combining places (`SearchRanking`) and towns (`mikva.yidy.dev/api/towns`), plus `CarTownScreen` on Android Auto.
- **Domain allowlists**:
  - `kosher` flavor (`FlavorInit.allowedHosts`): **exactly two hosts** — Supabase host (`*.supabase.co`) and `mikva.yidy.dev` (JSON APIs `/api/towns` and `/api/geocode` only; cleartext HTTP blocked).
  - `full` flavor (`FlavorInit.allowedHosts`): Supabase host + `mikva.yidy.dev` + `commons.wikimedia.org`, `upload.wikimedia.org`, `api.mapbox.com` / `*.tiles.mapbox.com`, `www.hebcal.com` / `hebcal.com`.
- **Unit Tests** (`testFullDebugUnitTest` & `testKosherDebugUnitTest` — all passing):
  - Existing: `LiveSupabaseApiTest`, `DomainAllowlistInterceptorTest`, `MinyanScheduleCalculatorTest`, `PlaceFormatterTest`, `CarDetailRowsTest`, `SearchRankingTest`, `ShabbatPlannerLogicTest`, `CommunityLinksQueryTest`, `FullFlavorPolicyTest`, `KosherFlavorPolicyTest`.
  - New in Round 3: `SupabaseAuthTest` (sign in / sign up redirect_to / recover redirect_to / logout / proactive refresh / 401 single-retry / error mapping EN & HE / `FileSessionStorage`), `PlaceSubmissionTest` (validation, exact per-kind JSON payload for all 5 kinds, no `website`/`photos` in kosher, bearer auth & 401 on `submitPlace` / `getMyPlaces`, geocode requests), `PhotoUploadHelperTest` (`testFull` — object path, upload/public URLs, 1600px scaling, JPEG upload headers & 401).

### 5. Android Auto (`androidx.car.app.category.POI`)
- `CarHomeScreen`, `CarNearbyScreen`, `CarPlaceDetailScreen`, `CarSearchScreen`, `CarTownScreen`. Strictly no accounts, no add-place form, no photos, no custom map SDK, and no browser links in the car.

### 6. Kosher Flavor Verification & Emulator Smoke Test
- `./tools/verify-kosher.sh` passed on **both** `app-kosher-debug.apk` and `app-kosher-release.apk` (zero storage/media permissions, zero WebView/Coil/browser references).
- Emulator smoke test (`Pixel_3a_API_34_extension_level_7_x86_64`) passed on **both** signed release APKs (`dev.yidy.mikva` and `dev.yidy.mikva.kosher`):
  - Verified Account icon, `+` FABs (Nearby & Map), signed-out gate to Sign in, live wrong-password error message (*"Wrong email or password."*), Create account form, Forgot password form, Add a place form across all 5 kinds, Website & Photos present in `full` and absent in `kosher`, invalid-token 401 refresh -> clean sign-out, and empty `adb logcat -d -b crash`.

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
2. **Submit a real pending place & My Places**:
   - Test GPS "Use my location" + address autocomplete + duplicate warning within 100 m + full-flavor photo upload (up to 5 photos) + Hebrew RTL toggle (`עב`) across Account and Add a place.
   - Verify the submitted place appears in **My places** as *Waiting for review*, and after approving in admin, turns to *On the map* and opens its `PlaceDetailScreen` on tap.
3. **Android Auto Desktop Head Unit (DHU)**:
   - Run through Home -> Nearby / Search / Town -> Place Detail while parked; confirm car screens remain photo-free and map-SDK-free.
