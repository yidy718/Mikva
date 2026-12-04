# Data sources: what we use, what we found, what we left and why

One list of every place-data source we have looked at, so nobody has to research it twice.
Status: **in use** (an importer reads it), **next** (checked, worth importing), **saved** (data kept in the repo,
not imported yet), **on hold** (usable but blocked or needs a decision), **no list** (agency publishes nothing usable).
How each importer works is in claude.md ("Data imports"). Agency directory (who certifies where):
`kosherquest-2026-12-03.md` next to this file. Last full check: 2026-12-03.

## Mikvahs

| Source | Status | Where | Notes |
|---|---|---|---|
| OpenStreetMap | in use | scripts/import-osm-mikvahs.py | worldwide, often no type (women/men) |
| Israel Religious Services Ministry, data.gov.il dataset `mikve` | in use | scripts/import-gov-il-mikvaot.py | ~640 mikvaot, women/men yes/no, hours; CSV download (datastore API returns 0 rows) |
| mikvah.org directory (Mivtza Taharas Hamishpacha) | importing (2026-12-03) | scripts/import-mikvah-org.py | ~1,190 worldwide, sitemap-mikvahs.xml; JSON-LD with lat/long, phone; construction type, supervising rabbi; no hours |
| Chabad.org centers of type "Mikveh" | importing (2026-12-03) | scripts/import-chabad.py | 86 |

## Shuls

| Source | Status | Where | Notes |
|---|---|---|---|
| OpenStreetMap | in use | scripts/import-osm-places.py | |
| Chabad.org center directory | importing (2026-12-03) | scripts/import-chabad.py | `/api/v2/chabadorg/centers/` (robots.txt allows exactly this path); ~4,250 centers, full record per id: address, phone, site, Hebrew name, services (Synagogue, Mikveh (for men), Shabbat/Holiday Hospitality, Kosher Meal Plan...). Public chabad.org pages are behind Cloudflare. |

## Kosher food: agency lists in use

MK and KSR (Montreal), COR (Toronto / Canada), ORB and Kosher Miami (Florida), KLBD (London), MBD (Manchester),
cRc (Chicago), RCC (Los Angeles), RCBC (Bergen County), Consistoire / Beth Din de Paris (France), KMD and KA (Mexico),
Dallas Kosher (curated from its site). Curated cities (research + evidence): Budapest, Vienna, Kraków, Antwerp,
Amsterdam, Switzerland, Dallas, rest of Mexico. All via scripts/import-certifier.py.

## Kosher food: checked, not imported yet

| City | Source | Status | URL / how served | Count | Notes |
|---|---|---|---|---|---|
| New York State | NY State Ag & Markets kosher registry | **saved** | apps.agriculture.ny.gov/FS/kosher-establishment-registrations.html, one HTML table (curl needs `--http1.1` + Accept headers) | 1,265 (Brooklyn 444, Manhattan 159, Five Towns ~120, Monsey/Rockland ~90, Catskills ~80, Queens ~150) | Saved: `data/nys-kosher-registry/2026-12-03.csv` (no certifier phones/emails; full copy ~/.cache/mikva-certifiers/nys/ on ge66). Businesses register themselves (Agriculture & Markets Law 201-c): 1,215 say "exclusively kosher", 46 not. Names are often the company's legal name ("1202 Asli Kitchen Inc."). 348 certifier spellings (CRC 94, Vaad of Queens 100, OU ~70, Five Towns Vaad 51, Kehilah 39, OK ~55, Kof-K ~40, Crown Heights Vaad 19, Flatbush Vaad 12, KJ 27...). Better than OSM's kosher tags. No lat/long, no meat/dairy. |
| NYC / worldwide | OU | next | oukosher.org/wp-json/kosher-api/v1/restaurants/posts?page=N (JSON, 10 a page) | 107 | meat/dairy, CY/PY/glatt/yoshon flags; geo mostly empty |
| Baltimore (+NJ, NY) | Star-K | next | star-k.org/retail-establishments, one HTML page | 95 (MD 50) | address, phone, site, type; M/D and CY/PY as text |
| NYC / LA | OK | next | wp-json/wp/v2/cpt_restaurant + admin-ajax `load-all-restaurants` | 88 | M/D via taxonomy; lat/long maybe via `filter_posts_by_bounds` (untested); robots Crawl-delay 10 |
| Sydney | Kashrut Authority (KA) | next | ka.org.au/establishments, Drupal view, one page | 60 | lat/lng, M/D/P, CY/PY |
| Crown Heights | CHK | next | chkosher.org/wp-json/wp/v2/rtcl_listing?per_page=100 + detail pages | 53 | lat/lng on detail pages, Meat/Dairy category, PY tag |
| Philadelphia | Keystone K | next | keystone-k.org/establishments (or wp-json avada_portfolio) | ~53 | address, phone, Glatt/CY/PY text |
| Houston | Houston Kashruth Association | next | kosherhouston.org/kosher-in-houston, one page | 28 | address, phone, hours |
| Detroit | K-COR (Council of Orthodox Rabbis) | next | cordetroit.com/k-cor/retail/all, one page | 27 | CY/PY notes |
| St. Louis | Vaad Hoeir (OV) | next | ovkosher.org/food, one page | ~25 | duplicates across categories |
| Denver | Scroll K | next | scrollk.org/kosher-food-establishments, HTML table | 21 | best-structured: M/D/P, CY, PY columns |
| Cleveland | Cleveland Kosher | next | clevelandkosher.org/establishments (Elementor tabs) | 20 | |
| Seattle | Seattle Va'ad | next | seattlevaad.org/kosher-portfolio | ~10 | names + M/D only |
| NYC | Kof-K | on hold | POST server.kof-k.org/api/Search/SearchRestaurants/ | ? | no street address: needs geocoding by name |
| Boston | KVH | on hold | kvhkosher.org/kosher-consumers/certified-providers/ | ? | Incapsula bot challenge; would need a real browser past their protection. Ask KVH, or decide. |
| Atlanta | Atlanta Kashrus Commission | on hold | akckosher.org/local-info/ = Softr app over an Airtable table | ? | JS-rendered; needs a browser or asking AKC |
| Buenos Aires | Ajdut Kosher | on hold | api.kosher.org.ar/api/v1/restaurants | 300+ (their claim) | needs the API key that sits in their site's JS; not used without asking them |
| Melbourne | Kosher Australia | on hold | app / login only | | |
| West Coast US + W. Canada | KIB "2022 West Coast Shopping and Dining" (kosherquest.org/uploads/2021/12/KIB-Eating-Out-2021-1.pdf) | leads only | PDF, 28 pages, Dec 2021 | hundreds | outdated; mixes supermarkets that only stock kosher products. Use for cities with no agency list, check each place first. KIB's 2026 issues are halacha only. |

## No list online (checked 2026-12-03)

Vaad Harabonim of Flatbush, Kehilah Kashrus (Monsey), KCL Lakewood (kclkosher.org is a placeholder), Passaic-Clifton
Kashrus, Phoenix Va'ad, UOS Beth Din Johannesburg (uos.co.za 403, kosher.co.za parked), Israeli rabbinates (no
national or city business list; data.gov.il `kosherbusiness` is Yokneam Illit only; the gov.il Rabbinate list is
imported products), Badatz Eida / Rubin / Landau, Kedassia and the Sephardi Kashrut Authority (London), KF
(kfkosher.org answers 403), Florida K (flkosher.com down), RCF Orlando (refuses automated requests), KSA (manufacturers
only), Kehilla Kosher (domain parked). For NYC's Flatbush and Monsey, the NY State registry above covers them.
Third-party: easy.co.il filters Israeli restaurants by hechsher (commercial directory, not an agency source).

## Not usable as a source

- KosherQuest (kosherquest.org): agency directory and product database, no places. Used for "who certifies where".
- kashrut.com/travel: link list, mostly dead links. Leads only.
- OpenStreetMap `diet:kosher=yes` on shops: mostly ordinary groceries; shops are imported only when the name says kosher.
