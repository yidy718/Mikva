# Google Play Store Listing Draft & Android Auto Quality Checklist

## App Identity
- **Package ID (`full`)**: `dev.yidy.mikva`
- **Package ID (`kosher`)**: `dev.yidy.mikva.kosher`
- **Category**: Maps & Navigation (or Travel & Local)
- **Android Auto Category**: Point of Interest (`androidx.car.app.category.POI`)
- **Pricing**: Free, no ads, no in-app purchases, no account required

---

## English Listing (`en-US`)

### Title (max 30 chars)
`Mikva: Kosher Travel & Auto`

### Short Description (max 80 chars)
`Find nearby mikvahs, shuls with minyanim, and kosher food on phone & Android Auto`

### Full Description
Find Jewish travel essentials wherever you are — on your phone or right from your car dashboard with Android Auto.

Mikva connects directly to the community-maintained Mikva map to help travelers find places along their route:
• **Mikvahs**: See distance and who each mikvah is for (women only, men only, or women and men at separate times), hours, address, and phone.
• **Shuls & Minyanim**: Browse nearby shuls with nusach, men's mikvah availability, and today's upcoming minyan times (including zmanim-based times calculated locally for the shul's coordinates).
• **Kosher Food**: Filter by meat, dairy, or pareve, see the supervising hechsher, type of establishment (restaurant, bakery, grocery, deli), hours, and Shabbos meal info.
• **Kivrei Tzadikim**: Find nearby kevarim with yahrzeit dates and arrival/parking notes.
• **Hachnasat Orchim**: Locate visitor hospitality offering meals, lodging, or both.

Built for the road and for travelers:
• **Android Auto (POI)**: Safely pick a category, view nearest places on your car's native map, check concise details, and start turn-by-turn navigation in Google Maps or Waze—or call ahead—in one tap.
• **Offline cache**: Keeps your last nearby results, place details, minyanim, and hechshers available when you lose cell signal.
• **English & Hebrew**: Instant language switching with full right-to-left (RTL) support.
• **Private & simple**: No sign-in required, no ads, no tracking. Favorites are stored locally on your device.

Community-sourced data: hours and minyan times can change, so please call ahead to confirm.

---

## Hebrew Listing (`iw-IL`)

### Title
`מקווה: מקוואות, בתי כנסת וכשרות`

### Short Description
`איתור מקוואות, מניינים ואוכל כשר בסביבה — בטלפון וב-Android Auto`

### Full Description
מצאו מקוואות, בתי כנסת עם זמני מניינים, אוכל כשר עם הכשר, קברי צדיקים והכנסת אורחים — בטלפון ובמסך הרכב עם Android Auto.

• **מקוואות**: מרחק, למי המקווה מיועד (נשים, גברים או שעות נפרדות), שעות פעילות, כתובת וטלפון.
• **בתי כנסת ומניינים**: נוסח, מקווה גברים וזמני המניינים הקרובים להיום (כולל זמנים לפי זמן היום).
• **אוכל כשר**: בשרי / חלבי / פרווה, הכשר, סוג המקום, שעות פעילות וסעודות שבת.
• **קברי צדיקים והכנסת אורחים**: יום ההילולא, הוראות הגעה, ארוחות ולינה.
• **ניווט והתקשרות בלחיצה**: פתיחה ישירה ב-Google Maps או Waze וחיוג ישיר.
• **שמירה לאופליין**: גישה לתוצאות האחרונות גם ללא קליטה.

---

## Reviewer Notes for Google Play (Android Auto POI Review)
Copy into Play Console → App content / Release reviewer notes:

> Mikva is a Point-of-Interest (POI) discovery app for travelers to find essential stops along the way: ritual baths (mikvahs), kosher food establishments, and prayer houses (shuls with upcoming prayer times).
> - Uses Car App Library POI templates only (`GridTemplate` home of 5 categories, `PlaceListMapTemplate` for nearby results with native car map markers, `PaneTemplate` with <= 4 concise rows + Navigate & Call actions, and `SearchTemplate`).
> - No login required. No photos, ads, or long text in the car UI.
> - Tapping **Navigate** launches turn-by-turn navigation via `CarContext.ACTION_NAVIGATE` (`geo:` URI).
> - To test rich nearby data in the emulator/DHU, set mock GPS to Lakewood, NJ (`40.0979, -74.2179`) or Jerusalem (`31.7767, 35.2345`).

---

## Android Auto Car App Quality Checklist

| ID | Criterion | Status | Implementation Notes |
|---|---|---|---|
| **CA-1** | Declares `CarAppService` with `androidx.car.app.category.POI` and `androidx.car.app.MAP_TEMPLATES` | ✅ Done | Declared in `app/src/main/AndroidManifest.xml` + `res/xml/automotive_app_desc.xml`. |
| **CA-2** | Validates host in `createHostValidator()` | ✅ Done | Uses `hosts_allowlist_sample` in release builds; `ALLOW_ALL_HOSTS_VALIDATOR` in debug builds for DHU. |
| **CA-3** | Uses approved POI templates only | ✅ Done | `GridTemplate` (Home), `PlaceListMapTemplate` (Nearby), `PaneTemplate` (Place detail), `SearchTemplate` (Search). |
| **CA-4** | Respects list length limits while driving (`ConstraintManager`) | ✅ Done | Queries `CONTENT_LIMIT_TYPE_PLACE_LIST` / `CONTENT_LIMIT_TYPE_LIST` (defaults to 6). Home has 5 items. |
| **CA-5** | No photos, animations, or long text in car screens | ✅ Done | Zero images/photos; `PaneTemplate` capped at 4 rows and 120 chars/row. |
| **CA-6** | No keyboard input while driving | ✅ Done | Typing exists only inside `SearchTemplate`, which the car host locks automatically while moving. |
| **CA-7** | Navigation uses `CarContext.ACTION_NAVIGATE` (`geo:` URI) | ✅ Done | Primary action on `CarPlaceDetailScreen` starts `geo:lat,lng?q=lat,lng(name)`. |
| **CA-8** | Calling uses `Intent.ACTION_DIAL` (`tel:` URI) | ✅ Done | Secondary action on `CarPlaceDetailScreen` when phone is listed. |
| **CA-9** | Handles offline / missing GPS gracefully | ✅ Done | Falls back to disk cache with `CarToast`; shows clear message if location permission missing. |
| **CA-10** | Tested end-to-end on Desktop Head Unit (DHU) | ⏳ Hand-test needed | DHU not installed on build machine yet; see `STATUS.md` for exact DHU test script. |

---

## Kosher Filter Allow-List Sheet (for `dev.yidy.mikva.kosher`)
Give this summary to kosher-phone filter companies during app review:

- **Package ID**: `dev.yidy.mikva.kosher`
- **Outgoing network domain allow-list** (enforced in code by `DomainAllowlistInterceptor`, HTTPS-only, cleartext blocked in `network_security_config.xml`):
  1. `eoohyqgejbakmuhhlxwm.supabase.co` (read-only public place directory via Supabase REST + anon key)
  *(Optional future domain, not currently called: `mikva.yidy.dev`)*
- **Zero browser / WebView / media**:
  - No `WebView`, no `CustomTabs`, no clickable website links (URL shown as plain text at most).
  - No image loaders, no user/OSM/Google photos fetched or rendered.
  - No sign-in, accounts, comments, reviews, chat, or social features.
- **Only outgoing Android intents**:
  - `Intent.ACTION_DIAL` (`tel:`)
  - Navigation intents (`google.navigation:`, `waze://`, `geo:`)
- **Automated verification**: Run `./tools/verify-kosher.sh` against the built APK.

---

## Store Assets Checklist (`store/`)
- [x] `store/icon-512.png` (512×512 PNG)
- [x] `store/feature-1024x500.png` (1024×500 PNG)
- [ ] Phone screenshots (at least 2 PNGs captured on device or emulator: Nearby list, Place details with minyanim/hechsher, Search, Hebrew RTL)
- [ ] Android Auto DHU screenshots (Home grid, Nearby `PlaceListMapTemplate`, Place `PaneTemplate`)
