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
| mikvah.org directory (Mivtza Taharas Hamishpacha) | in use (2026-12-03: 1,042 added, 23 matched) | scripts/import-mikvah-org.py | ~1,190 worldwide, sitemap-mikvahs.xml; JSON-LD with lat/long, phone; construction type, supervising rabbi; no hours |
| Mikvah USA (mikvahusa.org) built/renovated projects | in use (2026-12-04: 122 matched, 6 added) | scripts/import-mikvah-usa.py | ~190 pages (158 completed, 31 ongoing); congregation, year opened, address, phone; photos are theirs (ask first); booking button dead, its search links to mikvah.org |
| Chabad.org centers of type "Mikveh" | in use (2026-12-04: 36 added, 47 matched) | scripts/import-chabad.py | 86 |

## Shuls

| Source | Status | Where | Notes |
|---|---|---|---|
| OpenStreetMap | in use | scripts/import-osm-places.py | |
| Chabad.org center directory | in use (2026-12-04: 1,955 shuls added, 287 matched, 47 left as same building as one of ours) | scripts/import-chabad.py | `/api/v2/chabadorg/centers/` (robots.txt allows exactly this path); ~4,250 centers, full record per id: address, phone, site, Hebrew name, services (Synagogue, Mikveh (for men), Shabbat/Holiday Hospitality, Kosher Meal Plan...). Public chabad.org pages are behind Cloudflare. |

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
| Baltimore (+NJ, NY) | Star-K | in use (2026-12-04: 60 added, 1 matched, Crown Market West Hartford merged; a market's departments joined into one place; caterers, gift baskets, senior homes left out) | star-k.org/retail-establishments, one HTML page | 95 (MD 50) | address, phone, site, type; M/D and CY/PY as text |
| NYC / LA | OK | next | wp-json/wp/v2/cpt_restaurant + admin-ajax `load-all-restaurants` | 88 | M/D via taxonomy; lat/long maybe via `filter_posts_by_bounds` (untested); robots Crawl-delay 10 |
| Sydney | Kashrut Authority (KA) | parked (2026-12-04: the page shows 20 at a time by distance; paging and search do nothing without the map's script) | ka.org.au/establishments, Drupal view, one page | 60 | lat/lng, M/D/P, CY/PY |
| Crown Heights | CHK | blocked (2026-12-04: answers 403 to our importer's own User-Agent; not disguising it - ask them, or add by hand) | chkosher.org/wp-json/wp/v2/rtcl_listing?per_page=100 + detail pages | 53 | lat/lng on detail pages, Meat/Dairy category, PY tag |
| Philadelphia | Keystone K | blocked (2026-12-04: 403 to our importer's User-Agent) | keystone-k.org/establishments (or wp-json avada_portfolio) | ~53 | address, phone, Glatt/CY/PY text |
| Houston | Houston Kashruth Association | in use (2026-12-04: 14 added; hotels, school, nut / coffee companies, caterers left out) | kosherhouston.org/kosher-in-houston, one page | 28 | address, phone, hours |
| Detroit | K-COR (Council of Orthodox Rabbis) | in use (2026-12-04: 22 added; no type on the site, kind from name and notes; Pizza Stop inside The Grove) | cordetroit.com/k-cor/retail/all, one page | 27 | CY/PY notes |
| St. Louis | Vaad Hoeir (OV) | next | ovkosher.org/food, one page | ~25 | duplicates across categories |
| Denver | Scroll K | in use (2026-12-04: 16 added; East Side Kosher Deli's 3 rows joined; King Soopers bakery counters marked kosher section) | scrollk.org/kosher-food-establishments, HTML table | 21 | best-structured: M/D/P, CY, PY columns |
| Cleveland | Cleveland Kosher | in use (2026-12-04: 14 added; nursing home, federation kitchen, delivery-only and Speedway slushies left out) | clevelandkosher.org/establishments (Elementor tabs) | 20 | |
| Seattle | Seattle Va'ad | next | seattlevaad.org/kosher-portfolio | ~10 | names + M/D only |
| NYC | Kof-K | on hold | POST server.kof-k.org/api/Search/SearchRestaurants/ | ? | no street address: needs geocoding by name |
| Boston | KVH | on hold | kvhkosher.org/kosher-consumers/certified-providers/ | ? | Incapsula bot challenge; would need a real browser past their protection. Ask KVH, or decide. |
| Atlanta | Atlanta Kashrus Commission | on hold | akckosher.org/local-info/ = Softr app over an Airtable table | ? | JS-rendered; needs a browser or asking AKC |
| Buenos Aires | Ajdut Kosher | on hold | api.kosher.org.ar/api/v1/restaurants | 300+ (their claim) | needs the API key that sits in their site's JS; not used without asking them |
| Melbourne | Kosher Australia | on hold | app / login only | | |
| West Coast US + W. Canada | KIB "2022 West Coast Shopping and Dining" (kosherquest.org/uploads/2021/12/KIB-Eating-Out-2021-1.pdf) | leads only | PDF, 28 pages, Dec 2021 | hundreds | outdated; mixes supermarkets that only stock kosher products. Use for cities with no agency list, check each place first. KIB's 2026 issues are halacha only. |

## Kosher food: US and Canada, second pass (2026-12-03)

| Place | Source | Status | URL / how served | Count | Notes |
|---|---|---|---|---|---|
| Jersey Shore | JSOR | in use (2026-12-04: 63 added, 13 matched; wholesale, camps, caterers and home kitchens left out) | public Google Sheet the site reads: docs.google.com/spreadsheets/d/14fTcMJO6tTH-ajXl6R6qHYijht-Jn-_tBv0N-WaXUvI/gviz/tq?tqx=out:csv&headers=1 | 117 | lat/lng, M/D, CY/PY, Bet Yosef, Yashan, certificate, seasonal flag; 2026 certificates |
| Five Towns / Far Rockaway | Vaad Hakashrus of the Five Towns | in use (2026-12-04: 83 added, none on the map there before; caterers without a shop, yeshiva kitchens, nursing homes left out) | vaadhakashrus.org/wp-json/wp/v2/listings?per_page=100 (2 pages) + /listing/<slug>/ pages | 104 | API: name, category, M/D; page: address, CY/PY, Yoshon, certificate PDF; updated 2026-11 |
| DC / Silver Spring | Capitol K (vaadgw.org) | in use (2026-12-04: 24 added, 2 matched; caterers, hotels, online-only left out; no e-mails kept) | vaadgw.org/directory, one page, data-category per entry | 46 | addr, phone, hours, M/D, CY/PY/Yoshon |
| CT (Stamford, Fairfield Co., New Haven) + New Rochelle, Port Chester | VKFC | next | ctvaad.org/establishments.html, one page by town | ~30 | some entries stale |
| Cincinnati | Cincinnati Kosher | in use (2026-12-04: 17 added; product-only certificates left out; Orange Spot Bistro's meat and dairy kitchens as one place) | cincinnatikosher.org/kosher-directory/ (parse HTML) | 21 | M/D, CY/PY, valid-until date, certificate PDF; "checked Oct 6, 2026" |
| Minneapolis | Minnesota Kosher | next (gently) | mplscommunity.org/minnesotakosher (Wix) | 22 | addr, certificate; no M/D; Wix bot check sometimes |
| Las Vegas | Va'ad of Las Vegas (Chabad of Southern Nevada) | in use (2026-12-04, data/curated/las-vegas.json: 12) | chabadlv.org/las-vegas-visitors-guide/kosher-las-vegas-dining-supermarkets/ + Google My Maps KML (mid=1e7WzcdIo3Mmho23chG62R6utHv9OvEk) | 16 | M/D, CY; lat/lng from KML; certifier not per entry |
| SF Bay Area | Sunrise Kosher (Vaad of Northern California) | next | sunrisekosher.org /restaurants /kosher-caterers /markets (Drupal) | ~15 | certificate links; Crawl-delay 10; nothing in Sacramento |
| Orlando | kosherorlando.org (community guide) | in use (2026-12-04, data/curated/orlando.json: 10; orlandovaad.com answers 403) | kosherorlando.org/kosher-food-2/ | ~20 | names certifier per place (RCF / OVO); also orlandovaad.com/local/ (~3) |
| Pittsburgh | Vaad Harabonim of Greater Pittsburgh | in use (2026-12-04: 11 added, Murray Avenue Kosher confirmed) | vaadpgh.org/kashrus/our-establishments -> data/curated/pittsburgh.json | 22 | phones only: addresses researched by hand; CMU venues at Resnik combined into a meat and a dairy pin; left out: caterers, home bakers, Mondays Brewery (beer only), JCC lunch (members 60+), Manna (maybe gone), Giant Eagle bakery (which store unclear: phone is #63 4250 Murray Ave) |
| Kansas City | Vaad HaKashruth of KC | later | vaadkc.org/eat (Squarespace; robots disallows ?format=json) | ~10 | |
| San Diego | Vaad Harabonim of San Diego | later | adatyeshurun.org/kosherfood (needs browser Accept header) | ~15 | some places under KSA / Star-K |
| Columbus | Buckeye Kosher | later | buckeyekosher.org/establishments/ | ~35 | names + M/D only, no addresses |
| Memphis | Vaad Hakehilloth | later | vaadofmemphis.org/kosher.html | ~10 | ©2023 |
| Highland Park / Edison | Vaad of Raritan Valley | later | agency site 403; copy at etzahaim.org/kosher | ~15 | copy undated |
| Portland OR | Oregon Kosher | later | oregonkosher.org/locally-kosher-o/ (wp-json pages/222) | 5 | |
| Westchester | shul page (Anshe Sholom New Rochelle) | leads | anshesholomnewrochelle.org/kosher-establishments.html | ~17 | third party, no agency named |
| Norfolk | federation PDF (Tidewater Vaad + Chabad) | leads | cdn-assets.fedwebplatform.org/fed-151 PDF | ~20 | July 2024 |
| Jacksonville, Tampa, Austin, Nashville, Omaha, Hamilton, Halifax, Hartford | shul / federation / Chabad pages | leads | jewishjacksonville.org/kosher-food; chabadsocialcircle.com/kosher/restaurants; tiferetaustin.org/kosher-in-austin.html; sherithisrael.com/keeping-kosher-in-nashville; orthodoxomaha.org/kashrut.html; jewishhamilton.org/growhamilton-finding-kosher-food-; thebethisrael.com/info/kosher/; hartfordkashrut.org | 2-10 each | small, partly stale |
| Ottawa | Ottawa Vaad HaKashrut | later | ovhkosher.ca establishment guide (names) + 68-page 2024 PDF | ~11 | names only |
| Vancouver | BCK (Kosher Check) | on hold | bckosher.org/consumer/foodservices.html | 7 | robots.txt disallows ClaudeBot and its Content-Signal says ai-train=no: do not fetch it with our tools; add by hand from a person's visit, or ask BCK |
| Milwaukee | Kosher Supervisors of Wisconsin / KCW (Chabad) | on hold | kosherwisconsin.com/clients (Wix bot check, 403) | ? | KCW list "coming soon" |
| Salt Lake City, Hawaii, Raleigh/Durham | Chabad sites | on hold | Cloudflare challenge | | |
| Buffalo | BVK | no list | bvkkosher.com dead; yibuffalo.org/kosher 403 (2021 list) | | |

No list online (second pass): South Shore Vaad (Long Beach, site down), Staten Island, Riverdale (in NY registry),
Albany (vhcd.org unreachable), Rochester, Springfield MA, Elizabeth, Cherry Hill (Cherry-K), Scranton, Wilmington DE,
Richmond, Charlotte, New Orleans (louisianakosher.com down), Indianapolis (IOBK), San Antonio, Orange County (Irvine
Vaad), Calgary, Edmonton (ekollel.com unreachable), Winnipeg, London ON, Savannah, Providence (no restaurants).
Note: ShulCloud shul sites answer 406 unless the request sends a browser Accept header (not bot protection).

## Kosher food: rest of the world (2026-12-03)

| Place | Source | Status | URL / how served | Count | Notes |
|---|---|---|---|---|---|
| Panama | Kosher Panamá (Shevet Ahim) | next (best) | kosher.com.pa/establecimientos-certificados/ + /listing/<cat>/<slug>/ pages | 99 | lat/lng on detail pages, meat / Jalav Stam / Jalav Israel / parve, glatt, Pat Israel |
| South Africa (Johannesburg, Cape Town, Durban) | Kosher SA (UOS Beth Din) | blocked for now (2026-12-04: listing pages now come back with only the name; the details load some other way) | koshersa.co.za/kosher-shopping-dining/; URLs in wp-sitemap-posts-shopping-dining-1.xml, one page each | 139 | address, phone, Google Maps link with lat/lng, M/D/CY. Public (the Food Services page asks for login, this directory does not) |
| London | KF (Federation) | next | kfkosher.org/license/... (URLs in wp-sitemap-posts-license-1.xml) | 37 | mostly caterers and butchers; earlier our importer got 403, this pass got 200 |
| London | Sephardi Kashrut Authority | next | ska.org.uk/licensees, one page | 28 (11 restaurants/delis) | all meat glatt, all dairy CY (agency-wide) |
| Russia (Moscow, St Petersburg, Novosibirsk) | Chief Rabbinate of Russia kashrut dept. | next (check freshness) | kosher.ru/restaurants/moskva, /sankt-peterburg, /novosibirsk | ~15 | footer © 2022 |
| Madrid | Comunidad Judía de Madrid | in use (2026-12-04, researched list data/curated/madrid.json: 8) | cjmadrid.org/madrid-kosher (Wix) | ~15 | M/D |
| Rome | Comunità Ebraica di Roma | in use (2026-12-04, data/curated/rome.json: 35, each branch its own place) | romaebraica.it/ristoranti/ (+ /macellerie/ /pasticcerie/ /catering/) | 9 restaurants + shops | M/D, glatt, CY; Content-Signal ai-train=no (we only read it, no training) |
| Santiago | Chile Kosher (Aish) | in use (2026-12-04, data/curated/santiago.json: 8) | chilekosher.cl/restaurantes-y-locales-2/ | 10 | M/D |
| Chabad "Kosher Traveling" sites | Chabad houses on one WordPress multisite | in use via researched lists (2026-12-04: berlin 12, prague 14, barcelona 5, panama 50 mostly from Shevet Ahim's kosher.com.pa) | <site>/food/ and /food/<id>/ (Hebrew): chabadberlin.de (5), chabadbarcelona.org (6), chabadprague.cz/en/kosher-prague-2/ (3), chabadpanama.com/es/food/ (28) | ~40 | one parser covers all; other cities on it not checked yet |
| Warsaw, Porto, Florence, Munich, Lisbon, Istanbul | communities | later (small) | warszawa.jewish.org.pl/pl/kosher (5); comunidade-israelita-porto.org/kashrut/ (6, 4 suspended July 2026); firenzebraica.it/kasher/ (3); ikg-m.de/kultus-und-religion/koscheres-essen/ (2); cilisboa.org/home/casher/ (3); turkyahudileri.com/content-page.php?page=kosher-catering / kosher-marketler / kosher-kasaplar (~10 shops/caterers) | 2-10 each | |
| São Paulo | BDK do Brasil | later | bdk.com.br/estabelecimentos | 12 | mostly shops, "partially kosher" flag |
| Stockholm | Judiska Församlingen | later | jfst.se kosherrestauranger page | 4 | no addresses, mostly pre-order |
| Cape Town | Cape Jewish Chronicle article | leads | cjc.org.za/2024/10/10/kosher-cape-town/ | ~10 | Sept 2024; Kosher SA covers it |
| Frankfurt | Jüdische Gemeinde Frankfurt | on hold | jg-ffm.de/tipps-tools/koscher-essen | ~10 | robots.txt blocks AI crawlers: do not fetch with our tools; add by hand or ask the community |
| Tokyo | Chabad Japan | on hold | chabadjapan.org | 1 | robots.txt blocks AI crawlers |
| Most Chabad sites on the chabad.org platform (UAE, Thailand ~30 places, Japan, Beijing, India, Greece, Venice) | Chabad | on hold | Cloudflare challenge | | Chabad Thailand's guide exists but is blocked |
| Hong Kong | Va'ad / JCC | on hold | jcc.org.hk bot challenge (403) | | |
| Dubai / Abu Dhabi | EAKC (Chabad UAE) | no list | eakc.ae (Wix, no list in page) | | |

No list online (rest of world): Kedassia (kedassia.co.uk parked), Gateshead, Leeds, Glasgow (contact page only), Edinburgh,
Dublin (Deli 613 only), Berlin Jüdische Gemeinde, Hamburg (order form), Milan (product PDFs only), Brussels, Copenhagen
and Oslo (product lists), Helsinki, Bucharest, Athens, Thessaloniki, Riga, Vilnius, Tbilisi, Baku, Kyiv, Odessa,
Dnipro, Gibraltar, Montevideo, Punta del Este, Bogotá, Medellín, Lima, Caracas, Costa Rica, Córdoba, Rosario, Rio,
Bahrain, Singapore (1 place), China, India, Nepal, Vietnam, Korea, Bali, Morocco, Djerba, Auckland (product list),
Perth, Brisbane, Gold Coast, Adelaide. Germany's ORD koscherliste = products. Third-party directories
(TotallyJewishTravel, GoKosher) exist for most of these: leads only.

## No list online (checked 2026-12-03)

Vaad Harabonim of Flatbush, Kehilah Kashrus (Monsey), KCL Lakewood (kclkosher.org is a placeholder), Passaic-Clifton
Kashrus, Phoenix Va'ad, Israeli rabbinates (no
national or city business list; data.gov.il `kosherbusiness` is Yokneam Illit only; the gov.il Rabbinate list is
imported products), Badatz Eida / Rubin / Landau, Kedassia and the Sephardi Kashrut Authority (London), KF
(kfkosher.org answers 403), Florida K (flkosher.com down), RCF Orlando (refuses automated requests), KSA (manufacturers
only), Kehilla Kosher (domain parked). For NYC's Flatbush and Monsey, the NY State registry above covers them.
Third-party: easy.co.il filters Israeli restaurants by hechsher (commercial directory, not an agency source).

## Not usable as a source

- KosherQuest (kosherquest.org): agency directory and product database, no places. Used for "who certifies where".
- kashrut.com/travel: link list, mostly dead links. Leads only.
- OpenStreetMap `diet:kosher=yes` on shops: mostly ordinary groceries; shops are imported only when the name says kosher.
