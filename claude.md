# Mikvah Locator - Setup & Development Guide

## Project Overview

**Mikvah Locator** is a Next.js application for finding and submitting mikvah locations worldwide with interactive maps, bilingual support (Hebrew/English), and comprehensive admin features.

## 🚀 Quick Start

### Prerequisites
- Node.js 18+ 
- npm or yarn
- Supabase account
- Mapbox account

### 1. Clone and Install
```bash
git clone <repository-url>
cd Mikva
npm install
```

### 2. Environment Setup
Create `.env.local`:
```env
NEXT_PUBLIC_SUPABASE_URL=your-supabase-url
NEXT_PUBLIC_SUPABASE_ANON_KEY=your-supabase-anon-key
SUPABASE_SERVICE_ROLE_KEY=your-service-role-key
NEXT_PUBLIC_MAPBOX_TOKEN=your-mapbox-token
NEXT_PUBLIC_APP_URL=http://localhost:3000
```

### 3. Database Setup
1. Create Supabase project at [supabase.com](https://supabase.com)
2. Enable PostGIS: `CREATE EXTENSION IF NOT EXISTS postgis;`
3. Run migration: `supabase/migrations/20240101000000_initial_schema.sql`
4. Apply `supabase/migrations/` in order (RLS fixes are a migration now); `scripts/make-admin.sql` makes an admin

### 4. Mapbox Setup
1. Create account at [mapbox.com](https://mapbox.com)
2. Generate access token
3. Add to `.env.local`

### 5. Run Development Server
```bash
npm run dev
```
Open [http://localhost:3000](http://localhost:3000)

## 🏗️ Project Structure

```
src/
├── app/                    # Next.js App Router
│   ├── (auth)/            # Authentication pages
│   ├── (main)/            # Main application
│   ├── api/               # API routes
│   └── globals.css        # Global styles
├── components/            # React components
│   ├── map/              # Map components
│   └── ui/               # shadcn/ui components
├── lib/                  # Utilities and configs
│   ├── i18n/            # Internationalization
│   ├── supabase/        # Supabase client configs
│   └── validations/     # Zod schemas
└── middleware.ts         # Route protection
```

## 🛠️ Development Commands

```bash
# Development
npm run dev              # Start dev server
npm run build           # Build for production
npm run start           # Start production server
npm run lint            # Run ESLint

# Database
npm run db:reset        # Reset database (if configured)
npm run db:seed         # Seed database (if configured)
```

## 🔧 Key Technologies

- **Next.js 15** - React framework with App Router
- **TypeScript** - Type safety
- **Supabase** - Backend (PostgreSQL + Auth + Storage)
- **Tailwind CSS** - Styling
- **shadcn/ui** - UI components
- **React Hook Form + Zod** - Form handling
- **Mapbox GL JS** - Interactive maps
- **i18next** - Internationalization

## 🗄️ Database Schema

### Tables
- **mikvahs** - Mikvah locations with PostGIS spatial data
- **user_roles** - User permissions (user/admin)

### Key Features
- PostGIS for spatial queries
- Row Level Security (RLS) policies
- Automatic user role creation
- Photo storage in Supabase Storage

## 📥 Data imports (scripts/)

All read `.env.local` (service role key) and are safe to re-run (upsert on `source, external_id`).

- `import-osm-mikvahs.py`, `import-osm-places.py`: OpenStreetMap mikvahs / kosher food / shuls (`source='osm'`).
  To hide an OSM place for good set `status='rejected'`: `import-osm-places.py` skips rejected ids on re-import
  (8 Vienna supermarket "kosher sections" hidden 2026-12-03: no supervised section; Vienna has real kosher supermarkets).
- `import-certifier.py <agency> [--dry-run] [--refetch]`: a kashrus agency's own list, one agency (= one city) at a time.
  Agencies: `mk` (MK, Montreal; mk.ca, with certificates) and `ksr` (KSR, Sephardic, Grand Rabbinat du Québec; ksrkosher.com,
  one page, geocoded with Photon) and `cor` (COR, Toronto + rest of Canada; cor.ca admin-ajax `cor_establishment_search` per
  button, JSON with lat/long and Glatt / Cholov Yisroel / Pas Yisroel / Yoshon, which go into `kosher_tags`).
  `orb` (ORB, Florida; one page town > heading > listing, certificate PDFs with expiry date, geocoded) and `km`
  (Kosher Miami; admin-ajax getLocations JSON + one page per place for CY/PY/yoshon. Its firewall answers 403 to the
  importer's User-Agent, so `km` alone sends a plain `Mozilla/5.0` - OK'd by Yidy 2026-12-03). Florida K (flkosher.com) is down and RCF Orlando (vaadrcf.com)
  refuses automated requests: not imported.
  `klbd` (KLBD / London Beth Din, kosher.org.uk: one page per kind - restaurants, bakeries, delis-shops-pop-ups,
  fishmongers, caterers - all items on the page, title "Name (Meat|Dairy|Parev)"; "(Commercial)" bakeries and places
  with no address (most caterers) are left out; geocoded, UK postcodes put a pin within ~150 m). London's other
  agencies: KF (kfkosher.org) answers 403 to the importer, Kedassia and the Sephardi Kashrut Authority have no list
  online (checked 2026-12-03). Chain branches share one phone, so a phone match must also be within 1 km.
  `crc` (cRc Chicago, consumer.crckosher.org/kosher-establishments/: all places on one page; `?food-id=<id>` - the
  page's own "More Info" call - gives JSON with lat/long, the kosher letter PDF and Pas/Chalav/Bishul Yisroel, Yoshon,
  glatt: "All ..." = tag). Hotels and universities left out.
  Matching (all agencies): names compared without generic words (kosher, market, inc, llc, catering...), and also by
  the share of the shorter name's words ("Chalavi at Main Pizza" = "Main Pizza Chalavi"); within 40 m 60% is enough.
  Same phone + same spot + no word in common = the place was renamed: the agency's name replaces ours.
  `mbd` (Manchester Beth Din "MK": mbd.org.uk/licensees is Wix with scrambled text order, so we read the Beth Din's
  own MK Eats app data, mbd-eats.mbd-uk.workers.dev/data/places.js (linked from mbd.org.uk/mkeats, synced from the
  licensee page, lat/lng + categories). MBD states its restaurants/bakeries use Pas Yisroel + Yoshon bread, Glatt meat
  and Cholov Yisroel milk: tagged per place by cuisine (pizza/Italian/gelato = dairy + CY, grill/Chinese = meat + glatt).
  `rcc` (RCC Los Angeles, rccvaad.org/kosher-directory: one page, <h5> section > <h2> kind > one block per place
  with "Type: ...", teudah PDF and a maps link holding the address; community services and specialty foods
  (producers) left out; an address must start with a street number). KSA's directory is manufacturers only and
  Kehilla Kosher's domain is parked: LA = RCC.
  Geocoding: US addresses go to the US Census geocoder first (exact house numbers), else Photon. Photon put
  "8670 W. Pico Blvd." 10 km away; 102 Florida pins (orb/km) were moved to Census results on 2026-12-03.
  `bdp` (Consistoire / Beth Din de Paris: consistoire.org/commerces loads /getJson?f=_commerce - all of France with
  lat/long and halavi/bassari/parve, take-away, Shabbat-formula and Pesach flags. id_region 1 (Région Parisienne) =
  Beth Din de Paris; other regions get the hechsher "Consistoire - rabbinat régional" (an agency entry may list extra
  `hechshers` and an adapter may set `hechsher_name` per place; `details.hechsher_short` is what the Certified-by box
  shows). Nursing homes, hotels and DOM-TOM left out. Paris's other certifiers (Beth Din Loubavitch, Rav Rottenberg)
  have no reachable list.
  Montreal checked 2026-12-03: no other agency publishes a list. Adapters may set `food_types`, `kosher_tags` and
  `kosher_section` themselves (COR: chain supermarkets with a COR department = kosher section).
  Run monthly with `--refetch`; always `--dry-run` first after code changes. A new agency also needs its hechsher in
  `hechshers` (migration) and an entry in `src/lib/certifiers.ts` (label shown in the "Certified by" box).
  - Matches to our places (same agency id > same phone > within 150 m with a similar name), else adds.
    Added or matched places go live: `status=approved`, the agency's hechsher in `hechsher_ids`, `last_verified_at=now`.
  - Left out: shuls, hotels, reception halls, hospitals/homes, party planners, places with no address, and places the
    agency announced as withdrawn in its news (MK's list itself lags: Deli Boyz was still listed after its withdrawal).
  - Places we show with that hechsher that the agency no longer lists are **only reported**, never changed or deleted.
  - Agency page link, certificate PDF and last-seen date go in `place_sources` (one row per place + source).
  - Cache and report: `~/.cache/mikva-certifiers/<agency>/` (`listed.json`, `pages/`, `report-<date>.md`).
  - New agency: write `fetch_<agency>(cache)` returning the same dict shape as `fetch_mk`, add it to `AGENCIES` with the
    hechsher's exact name in the `hechshers` table and a lat/lon box of its area. MK's list comes from the WordPress
    admin-ajax actions behind its "Load More" button; each place page has `lat = ...` / `lon = ...` and the certificate.
- `import-certifier.py curated:<city> [--dry-run]`: cities with no agency list (budapest, vienna, krakow so far). Reads
  `data/curated/<city>.json`: places researched by hand / by a research agent, each with `hechsher`, `confidence` and
  `evidence` URLs. New hechshers named there are created (`region` = city). `confirmed` (a current official list or the
  supervisor names it) = live + verified; `likely` = live, NOT verified, amber "not confirmed recently" box; `unclear` =
  left out. `not_kosher_or_closed` is only reported (places we show that it contradicts). `source='curated'`,
  `external_id='<city>:<name>'`. Names are compared without generic words (kosher, restaurant, market...).
  Re-running adds hechshers but never removes one: fix a changed hechsher by hand.
  Antwerp (2026-12-03): Machsike Hadass and Shomre Hadas publish no establishment list (product lists only; Shomre
  says call the office), so places are confirmed from their own sites (Rivis, Eighteen); the rest is 'likely'.
  Amsterdam (2026-12-03): nik.nl/tourists is the agency list (joint Amsterdam Ashkenazi & Sephardi rabbinate) -> confirmed.
  Switzerland (data/curated/zurich.json, "area" = all of CH): koscher.ch serves its data as JSON
  (koscher.ch/assets/data-18-6/{restaurants,stores}.json, names the kashrut per restaurant) but it is a guide, so 'likely';
  confirmed only from own site / certificate (Florentin, Kol Tuv, Ma'adan's 2026 IRG certificate).
  Supermarket kosher sections are left out wherever the city has real kosher shops (Yidy, for Vienna).
  A curated file may set "area": [s, n, w, e] when it covers more than one city.
  kashrut.com/travel/Europe is a link list (mostly dead links); useful only as leads.
  OSM (import-osm-places.py): diet:kosher=yes on a shop -> 'kosher_section', unless the name says kosher/cacher/glatt.
  A re-import skips OSM places that an agency/researched list matched (place_sources row other than osm) or that
  users checked (verification_count > 0), so their hechsher/kind/tags are not wiped. Hidden (rejected) stay hidden.
  OSM review (scripts/apply-osm-review.py, files in data/osm-review/): 2026-12-03 the 290 OSM 'kosher section' shops
  that were neither chains nor kosher-named: 218 hidden (not kosher / mis-tagged), 13 made kosher shops (with a
  researched source = amber box), rest unknown and left as is. cRc's own lat/long is wrong for some Skokie
  addresses (~4.4 km west): fixed Sarah's Tent, Ken's Diner, Sandwich Club by hand (updates never move pins).
  RCBC (Bergen County NJ): rcbcvaad.org/wp-json/wp/v2/stores lists the 70 stores; each store page has Business /
  Kashrus Type, Cholov/Pas Yisrael, Yoshon, Exceptions, address, phone, site. Nursing/event/party/delivery skipped.
  Matching: a place matched once in a run is not matched again (two businesses sharing a phone), and the best
  name match goes first. US address with its state: Photon is asked without the region hint.
  Dallas: dallaskosher.org (Squarespace; ?format=json gives the page) is free text, so data/curated/dallas.json is
  built from it by hand (confirmed, agency). OSM around Dallas/Plano had 24 mainstream chains tagged kosher
  (Subway, Chick-fil-A, IHOP...): all hidden. Watch for this elsewhere: OSM diet:kosher=only is not reliable.
  Mexico (2026-12-03): `kmd` = Kosher Maguen David's own list (kosher.com.mx/productos/establecimientos, /page:N,
  12 cards a page; ~200 places, mostly CDMX west: Polanco, Tecamachalco, Interlomas, Chamizal; a few in Cuernavaca,
  Cancún, Playa). Event-only caterers ('con tarjetón'), hotels, halls, hospitals, cheese plants are left out; Chedraui
  counters = kosher_section. Geocoding: geocode_mx() (Photon inside MX, address cleaned by mx_address(): no Loc/P.B/
  unit parts), then street without number, then colonia; every pin must be within 3 km of its postal code (Photon knows
  MX CPs), else the CP centre. The card's Google Maps link is used only when it agrees: KMD copied some links from
  other branches. OSM has almost no house numbers in CDMX, so many pins are the street (Av. Stim, Atlaltunco, Av. de
  las Fuentes: 8-15 places share one pin). KMD_ADDR_FIX holds hand fixes (Cancún 'km' addresses pinned by hand).
  Then scripts/denue-pins.py moves pins to INEGI DENUE (national business directory, exact coordinates): same name on
  the same street, else any business at the same street + number, else between the nearest numbers. DENUE_TOKEN in
  .env.local (free key, sent to info@yidy.dev 2026-12-03). API gotchas: coordinates need 6 decimals ('19.39' finds
  nothing), radius up to ~3 km works. 2026-12-03: 114 of 203 moved (data/denue-pins-2026-12-03.json). Re-run it after
  each KMD import (the importer never changes coordinates of places it already has, only sets them on insert).
  Rest of Mexico: data/curated/mexico.json (research agent: Playa, Cozumel, Isla Mujeres, Tulum, Cabo, Vallarta,
  San Miguel, Guadalajara; mostly Chabad, one hechsher per Chabad house). Its Playa/Cozumel pins were set from OSM
  street corners ('Av. 10 entre Calle 6 y 8'). Cancún's restaurants are all KMD. CDMX's other agency, KA Kosher
  (kakosher.com/establecimientos, ~19 entries, mostly caterers on request) gave 5 walk-in restaurants, also in
  mexico.json. Bake & Roll (Playa) has no
  certifier anywhere: left as it was.
  OSM 'fully kosher' review 2026-12-03 (399 places no agency confirmed; data/osm-review/2026-12-03-kosher-*.json):
  100 confirmed kosher with evidence (researched source, amber box), 64 hidden (mis-tags/closed), 234 unknown = unchanged.
  Review rule: a verdict resting only on the OSM tag or a name match is 'unknown', not kosher.
  Second pass on the 146 non-Tel-Aviv unknowns (2026-12-03, data/osm-review/2026-12-03-unknowns-*.json): 51 confirmed
  (JSOR Jersey Shore list, OU, BC Kosher, Ottawa Vaad, NY State kosher registry, Warsaw community, Russian Rabbinate,
  Consistoire lists, own sites with a named certifier), 23 hidden (8 closed, 15 not kosher: blanket-tagged kiosks,
  hotel buffets, kosher-style), 72 still unknown (search budget ran out for some; Kedassia has no online list).
  Tel Aviv's 88 unknowns not touched yet.
  Mikvah "who is it for" research 2026-12-03 (scripts/apply-mikvah-for.py, data/mikvah-review/): the 82 OSM mikvahs
  with type 'unknown' -> 36 women, 13 both, 1 men, 6 historic + 1 synagogue hidden, 26 still unknown; 40 phones, 6 sites.
  Before-values in 2026-12-03-mikvah-for.applied.json. Israel source: Religious Services Ministry list on data.gov.il
  (dataset 'mikve', ~640 mikvaot, yes/no for women and men per row) - not imported yet. Its 'both' rows give no men's
  hours. ~15 addresses in the research notes look wrong (e.g. Stamford Hill = 25 Margaret Road) - not fixed yet.
  Men / Women switch (map): unclassified mikvahs show under Women, never under Men (Yidy 2026-12-03).
  Israel ministry import 2026-12-03 (scripts/import-gov-il-mikvaot.py, data/mikvah-gov-il/): data.gov.il 'mikve'
  CSV (the datastore API returns 0 rows; the CSV download works with a browser User-Agent). 648 rows -> 504 added
  (source 'gov_il', place_sources row each), 33 matched to ours (type only if unknown, phone only if empty), 110 not
  pinned (street unknown to OSM and Mapbox, in towns with 3+ mikvaot: listed in the .plan.json). Geocoding: Nominatim
  with countrycodes il,ps (Judea and Samaria settlements are 'ps' in OSM), Mapbox fallback only when street and town
  match; a village with 1-2 mikvaot gets the village centre (directions_parking says so). English names: hand list,
  2026-12-03-names-en.applied.json (re-import would bring back "Mikvah, <city>" for new rows).
  Supermarket kosher sections (Yidy 2026-12-03): shown only from agency lists (supervised meat/dairy/fish counters:
  MK IGA counters, Ralphs Kosher Experience, cRc Jewel/Mariano's...). OSM-only sections: 333 hidden, and
  import-osm-places.py no longer imports diet:kosher=yes shops unless the name says kosher. Israeli chains that are
  kosher chain-wide (Shufersal, Victory, Yochananof...) shown as kosher shops; Tel Aviv left for later.
  Sources used 2026-12-03: Budapest = Chabad Hungary directory (chabadhungary.com/en/food/<id>/, names the supervisor);
  Vienna = IKG Wien Drink & Dine map (place list with lat/lng in the page's `:initial-places`, no supervisor per
  place: hechsher "IKG Wien list") + kosherwien.com (Komitee Kosher Wien); Krakow = kosherkrakow.com only
  (chabadkrakow.org refuses automated requests). Vienna's OSM supermarket "kosher sections" have no evidence: reported, not changed.
- `import-mikvah-org.py [--fetch] [--dry-run]`: mikvah.org's worldwide mikvah directory (sitemap-mikvahs.xml, JSON-LD
  per page; cache ~/.cache/mikva-mikvah-org/). 2026-12-03: 1,042 added (US 486, France 116, Canada 44...), 23 matched;
  mikvahs live 95 -> 599 (ministry) -> 1,641. Israel is never added from it (ministry list is the source; its Israeli
  pins are often the city centre). Pins: its own, or the Census geocoder for US entries with none / a stacked
  city-centre pin (Lakewood, Jackson). New ones are type 'unknown' (shown under Women). data/mikvah-org/ has the plan
  and before-values. Re-run with --fetch for new entries.
- `import-chabad.py [--fetch|--refetch] [--dry-run]`: Chabad.org centers (API cache ~/.cache/mikva-chabad). Shul-like
  types + type Mikveh; skips approximate pins / no street. A center within 30 m of one of our shuls that it can't match
  by name is NOT added (action near_existing in the plan: same building, other name - fix by hand). Re-running refreshes
  place_sources for already-imported ones. 2026-12-04: 1,955 shuls + 36 mikvahs added, 334 matched.
  Offices with no 'Synagogue' service (Aleph Institute, Merkos L'inyonei Chinuch) were hidden by hand
  (data/chabad/2026-12-04-hidden-offices.json); watch for more when people report them.
- `import-mikvah-usa.py [--fetch] [--dry-run]`: Mikvah USA's built/renovated mikvaos (wp-sitemap-posts-mikvaos-1.xml,
  ~190 pages: name, Affiliated Congregation, Grand Opening year, address, phone, completed/ongoing). Matched by phone,
  Census pin (150 m) or town (only mikvah there / name agrees); fills phone / street address only where missing and
  adds a place_sources row. 2026-12-04: 122 matched, 6 added, 31 ongoing skipped, Israel left to the ministry. Their
  photos are theirs: ask Mikvah USA before using. The place window's mikvah box (components/places/MikvahFacts.tsx)
  shows run by / opened / renovated / supervision / construction from mikvah_org + mikvah_usa place_sources.
- Duplicates: merge_places(keep, dup) (migration 20261204120000) fills the kept place's empty fields, moves reviews /
  favorites / verifications / sources / Q&A..., hides the dup (status rejected, merged_into, merge_log) - never deletes.
  Admin > Duplicates tab (AdminDuplicates.tsx, duplicate_candidates RPC, "not a duplicate" in place_not_duplicates)
  and Edit > Nearby box (AdminMergeNearby.tsx). 2026-12-04: Kyiv Great Choral + 48 generated "Shul, <area>" pins
  within 5 m merged automatically (keep the real name).
- places.inside_place_id: a counter inside a supermarket (Fooderie Market Montreal: 6 MK counters), shown both ways in
  the place window (places/PlaceInside.tsx; links open the other place via the 'mikva:open-place' window event).
- Admin edit dialog > Sources (components/admin/AdminSourcesEditor.tsx): lists a place's place_sources; the research
  row ('curated') can be edited (link, hechsher, confirmed / likely, note) or added, any row removed. Confirmed =
  green "Certified by" box, likely = amber. Murray Avenue Kosher fixed this way 2026-12-04 (vaadpgh.org list).
- Every source we've looked at (in use, next, saved, on hold, no list): data/agencies/SOURCES.md - update it when
  checking a new agency. NY State kosher registry snapshot: data/nys-kosher-registry/2026-12-03.csv.
- Who certifies where: data/agencies/kosherquest-2026-12-03.{md,json} = KosherQuest's agency directory (~390 agencies
  by US state / country, website, symbol; ✓ = a hechsher we already have, matched by hand). Use it to find a city's
  agencies (e.g. Toronto: COR and Badatz Toronto), then look for each agency's establishment list. Agency contacts
  (rabbis, phones, emails) are not in the public repo: ~/.cache/mikva-certifiers/kosherquest-2026-12-03-full.json on
  ge66, or kosherquest.org/kosher-symbols/ (all on one page, `const CERTS = {...}` in the HTML).
- Agency establishment lists checked 2026-12-03 (research, not imported yet; next agencies for import-certifier.py):
  NY State Ag & Markets kosher registry apps.agriculture.ny.gov/FS/kosher-establishment-registrations.html (one HTML
  table, ~1,265 rows: Brooklyn 444, Manhattan 159, Monsey 88; certifier per row; self-registered, so a seed list to
  cross-check; curl needs --http1.1); OU oukosher.org/wp-json/kosher-api/v1/restaurants/posts?page=N (JSON, 107,
  CY/PY/glatt flags); Star-K star-k.org/retail-establishments (one page, 95, Baltimore 50); OK wp-json/wp/v2/cpt_restaurant
  + admin-ajax load-all-restaurants (88, NYC/LA; Crawl-delay 10); KA Sydney ka.org.au/establishments (60, lat/lng);
  CHK Crown Heights chkosher.org/wp-json/wp/v2/rtcl_listing (53, lat/lng on detail pages); Keystone K Philadelphia
  keystone-k.org/establishments (~53); HKA Houston kosherhouston.org/kosher-in-houston (28); K-COR Detroit
  cordetroit.com/k-cor/retail/all (27); OV St. Louis ovkosher.org/food (~25); Scroll K Denver
  scrollk.org/kosher-food-establishments (21, table with M/D/CY/PY); Cleveland clevelandkosher.org/establishments (20);
  Seattle seattlevaad.org/kosher-portfolio (~10). No list online: Vaad of Flatbush, Kehilah Kashrus Monsey, KCL
  Lakewood, Passaic, Phoenix Va'ad, UOS Johannesburg, Israeli rabbinates/Badatzim. Kosher Australia (Melbourne) = app
  login only. KVH Boston: Incapsula challenge. AKC Atlanta: Softr/Airtable embed. Ajdut Buenos Aires: API key in their JS
  (not used). Kof-K's restaurant API has no street address.
  KIB "West Coast Shopping and Dining" (kosherquest.org/uploads/2021/12/KIB-Eating-Out-2021-1.pdf, Dec 2021, 28 pages,
  western US + western Canada) is the last place guide KIB published (the 2026 issues are halacha only): leads only,
  check each place before using it.
- `apply-migration.py supabase/migrations/<file>.sql`: runs a migration on the project through the Supabase Management
  API (`SUPABASE_ACCESS_TOKEN` in `.env.local`, git-ignored). No Supabase CLI link here. Applied so far: all in `supabase/migrations/`.

## 🌐 Internationalization

Supports Hebrew (RTL) and English with:
- Language detection and persistence
- RTL layout support
- Complete translation coverage
- Worldwide address search in multiple languages

## 🗺️ Map Features

- Interactive Mapbox GL JS maps
- Marker clustering with Supercluster
- Location selection for submissions
- Geolocation support
- Worldwide address search and suggestions
- Global map coverage

## 🔐 Authentication & Security

- Supabase Auth for user management
- RLS policies for data protection
- Middleware for route protection
- Admin role checking

## 📱 Features

### User Features
- Browse mikvahs worldwide on interactive map
- Submit new mikvah locations anywhere
- Upload photos (max 5)
- Bilingual interface
- Mobile-responsive design
- Worldwide address search
- Place window: Google Maps / Waze / Call / WhatsApp / Website buttons (`components/places/PlaceActions.tsx`;
  WhatsApp only for numbers with a country code) and "Last checked" (`places.last_verified_at`: set by agency
  imports, by an admin Save, and by a visitor's Verify via the verification trigger)
- Recently checked page (`/recent`, SQL `recent_checks()`): places stamped at the same moment come back as one group,
  so an agency import is one line. Links open the place: `/map?tab=<tab>&place=<id>`
- My hechsherim (Food tab): kept in localStorage, and in `user_preferences.accepted_hechshers` when logged in
  (`useMyHechshers`); filters places whose `hechsher_ids` include none of them

- Shabbat page (`/shabbat?lat=..&lng=..`, from the map's "Shabbat here" button, zoom 9+): this week's candle lighting,
  havdalah (tzeis 8.5) and parsha from the Hebcal API (called from the browser; credit line required, CC BY 4.0; we
  don't use @hebcal/core because it's GPL), shuls within ~40 min walk (`nearby_places()`, PostGIS) with Friday-night /
  Shabbat-morning minyanim, Shabbat meals (`places.shabbat_meals` text, set in the admin edit dialog; plus Chabad
  houses), Friday shopping with Friday hours (`lib/shabbat.ts` reads OSM hour strings), nearest mikvahs
  Walking times are measured from one point, shown as a street address + pin (`components/shabbat/WalkFromPicker`);
  the visitor moves it with My location, a typed hotel/address, a tap on the map, by dragging the pin, or by picking a
  hotel ("Staying at a hotel?" list, sorted by walk to the nearest shul; purple squares on the small map). A picked
  hotel's name rides in the URL as `&at=`
- `/map?lat=..&lng=..&z=..` starts the map there
- Place window "Within walking distance" (`components/places/WalkingNearby.tsx`): nearest shul, kosher food (one of
  My hechsherim if any is near) and mikvah from `nearby_places()`, walking minutes, link to the Shabbat page there.
  "Hotels nearby" (asked only when tapped) lists hotels with walk minutes; a hotel opens the Shabbat page from there.
- Hotels = names only, from Mapbox Search Box category `hotel` (`geocodingService.hotelsNear`, `hooks/useHotelsNear`,
  cached a day per ~100 m; billed per request, so never fetch on map pan). NOT from Expedia TAAP or other agent tools
  (agent-only data, terms forbid showing it). No prices / booking yet (Yidy decides later)
- Owners claim a place ("I run this place", `place_claims`): admin calls the phone and approves in Admin > Owners;
  then the owner edits directly (AdminEditDialog `limited`). Database rule `places_owner_guard` lets owners change
  only `owner_editable_columns()` (never hechsher / meat-dairy / tags / address / position / status / photos) and logs
  every change in `place_edits` (also minyan schedules, via `replace_minyanim`); Admin > Owners shows them with Undo.
  Keep `OWNER_FIELDS` in `lib/hooks/useClaims.ts` in step with `owner_editable_columns()`
- Local groups (`community_links`: WhatsApp etc. with an area + radius and optional show-from / show-until dates for
  holiday groups), added in Admin > Groups, shown on the Shabbat page and place windows via `links_near()`

### Admin Features
- Review pending submissions
- Approve/reject mikvahs
- Edit approved mikvahs (also from the place window: Edit replaces Suggest Edit for admins)
- Manage user roles
- User management dashboard

## 🚀 Deployment

### Vercel (Recommended)
1. Push to GitHub
2. Import in Vercel
3. Configure environment variables
4. Update Supabase Auth URLs
5. Deploy

### Environment Variables for Production
```env
NEXT_PUBLIC_SUPABASE_URL=your-production-supabase-url
NEXT_PUBLIC_SUPABASE_ANON_KEY=your-production-anon-key
SUPABASE_SERVICE_ROLE_KEY=your-production-service-role-key
NEXT_PUBLIC_MAPBOX_TOKEN=your-mapbox-token
NEXT_PUBLIC_APP_URL=https://your-domain.com
```

## 🐛 Troubleshooting

### Common Issues
1. **Map not loading**: Check Mapbox token
2. **Database errors**: Verify RLS policies
3. **Auth issues**: Check Supabase configuration
4. **Build errors**: Clear `.next` folder and reinstall

### Debug Mode
```bash
DEBUG=* npm run dev  # Enable debug logging
```

## 📚 Additional Resources

- [Next.js Documentation](https://nextjs.org/docs)
- [Supabase Documentation](https://supabase.com/docs)
- [Mapbox GL JS](https://docs.mapbox.com/mapbox-gl-js/)
- [Tailwind CSS](https://tailwindcss.com/docs)
- [shadcn/ui](https://ui.shadcn.com/)

## 🤝 Contributing

1. Fork the repository
2. Create feature branch
3. Make changes with tests
4. Submit pull request

## 📄 License

MIT License - See LICENSE file for details
