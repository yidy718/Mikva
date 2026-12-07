#!/usr/bin/env python3
"""Bring in a kashrus agency's own list of certified places, one agency (= one city) at a time.

Usage: python3 scripts/import-certifier.py mk [--dry-run] [--refetch]
Reads NEXT_PUBLIC_SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY from .env.local.

What it does (decided 2026-12-03):
- Reads the agency's site (cached in ~/.cache/mikva-certifiers/<agency>/; --refetch reads it again).
- Each listed place is matched to a place we already have (same phone, or close by with a similar name),
  else it is added. Either way it goes live (status approved), gets the agency's hechsher, and its
  last_verified_at is set to now; a place_sources row keeps the agency page link and the date it was seen.
- Places we show with this agency's hechsher in its area that the agency no longer lists are NOT changed:
  they are printed in the report for a person to check.
- A report goes to ~/.cache/mikva-certifiers/<agency>/report-<date>.md.

Adding an agency: write a fetch_<agency>() that returns a list of dicts like fetch_mk() does, and add it to AGENCIES.
"""
import collections
import csv, html, io, json, math, re, sys, time, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timezone
from difflib import SequenceMatcher
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"], ENV["SUPABASE_SERVICE_ROLE_KEY"]
ARGS = sys.argv[1:]
DRY, REFETCH = "--dry-run" in ARGS, "--refetch" in ARGS
UA = {"User-Agent": "Mozilla/5.0 (kosher-places directory; checks certification lists, a few requests a month)"}
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
NOW = datetime.now(timezone.utc).isoformat(timespec="seconds")


def http(url, data=None, headers=None, method=None, timeout=60):
    body = urllib.parse.urlencode(data).encode() if isinstance(data, dict) else data
    req = urllib.request.Request(url, data=body, headers={**UA, **(headers or {})}, method=method)
    return urllib.request.urlopen(req, timeout=timeout).read()


def text_of(fragment):
    t = re.sub(r"<script.*?</script>|<style.*?</style>", "", fragment, flags=re.S)
    t = html.unescape(re.sub(r"<[^>]+>", "\n", t)).replace("\xa0", " ")
    return [l.strip() for l in t.splitlines() if l.strip()]


# ---------- MK (Montreal) ----------
MK_AJAX = "https://mk.ca/wp-admin/admin-ajax.php"


def fetch_mk(cache):
    """mk.ca/montreal-dining: WordPress list, 8 per page through admin-ajax, plus one page per place."""
    first = json.loads(http(MK_AJAX, {"action": "dining_ajax_filter_search"}))
    query, pages, total = first["posts"], first["max_page"], first["found_posts"]
    by_url = {}
    for n in range(1, pages + 1):
        chunk = first["content"] if n == 1 else json.loads(
            http(MK_AJAX, {"action": "more_post_ajax", "query": query, "page": n - 1}))["content"]
        for card in chunk.split("class='col'")[1:]:
            m = re.search(r'<h4><a href="([^"]+)">(.*?)</a>', card)
            if m:
                by_url.setdefault(m.group(1), html.unescape(m.group(2)).strip())
        time.sleep(0.5)
    print(f"  mk: {len(by_url)} of {total} listed places found", flush=True)

    out = []
    for i, (url, name) in enumerate(sorted(by_url.items())):
        slug = url.rstrip("/").rsplit("/", 1)[-1]
        f = cache / "pages" / f"{slug}.html"
        if REFETCH or not f.exists():
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(http(url))
            time.sleep(0.7)
        page = f.read_text(errors="replace")
        b, k, m = page.find("Business Info"), page.find("Kashrus Info"), page.find(">Map<")
        info = text_of(page[b:k])[1:] if b >= 0 and k > b else []
        kash = text_of(page[k:m if m > k else k + 4000])[1:] if k >= 0 else []
        fields, label = {}, None
        for l in kash:
            if l.endswith(":"):
                label = l[:-1].strip(); fields[label] = []
            elif label:
                fields[label].append(l)
        phone = next((l for l in info if re.search(r"\d{3}\D{0,2}\d{3}\D?\d{4}", l) and "@" not in l and "http" not in l), "")
        address = next((l for l in info if l != phone and "@" not in l and "http" not in l and
                        (re.search(r"[A-Z]\d[A-Z] ?\d[A-Z]\d", l) or re.search(r"\b(QC|Qu[ée]bec|Montr[ée]al)\b", l))), "")
        site = next((l for l in info if l.startswith("http") and not re.search(r"ubereats|doordash|google|facebook|instagram", l)), None)
        lat, lon = re.search(r"\blat = (-?[\d.]+)", page), re.search(r"\blon = (-?[\d.]+)", page)
        pdf = re.search(r'href="([^"]+\.pdf)"', page[k:k + 6000]) if k >= 0 else None
        out.append({
            "agency_id": slug, "url": url, "name": name, "address": address, "phone": phone, "website": site,
            "lat": float(lat.group(1)) if lat else None, "lon": float(lon.group(1)) if lon else None,
            "business_type": ", ".join(fields.get("Business Type", [])),
            "kashrus_type": ", ".join(fields.get("Kashrus Type", [])),
            "certificate": pdf.group(1) if pdf else None,
        })
        if (i + 1) % 25 == 0:
            print(f"  mk: {i + 1}/{len(by_url)} place pages read", flush=True)
    return out


def withdrawn_mk():
    """Names in MK news titles like 'MK Certification Withdrawn from Deli Boyz' (the list itself can lag behind)."""
    page = http("https://mk.ca/news-alerts/").decode(errors="replace")
    names = []
    for t in re.findall(r"<h[2-5][^>]*>\s*(?:<a[^>]*>)?([^<]{8,160})", page):
        m = re.search(r"(?:withdrawn|revoked|removed|no longer)\b.*?\b(?:from|for)\s+(.+)", html.unescape(t), re.I)
        if m: names.append(m.group(1).strip(" .!"))
    return names


# ---------- KSR (Montreal, Grand Rabbinat du Québec) ----------
KSR_LIST = "https://www.ksrkosher.com/restaurants.html?lng=en"


def fetch_ksr(cache):
    """ksrkosher.com: one page, one <article> per business (no coordinates: geocoded later)."""
    page = http(KSR_LIST).decode(errors="replace")
    (cache / "list.html").write_text(page)
    out = []
    for a in page.split("<article")[1:]:
        a = a.split("</article>")[0]
        name = re.search(r"<h3[^>]*>(.*?)</h3>", a, re.S)
        if not name: continue
        cat = re.search(r'<p class="[^"]*text-red-dark[^"]*">(.*?)</p>', a, re.S)
        addr = re.search(r'maps/search/[^>]*>.*?<span[^>]*>(.*?)</span>', a, re.S)
        tel = re.search(r'href="tel:[^"]*"[^>]*>.*?<span[^>]*>(.*?)</span>', a, re.S)
        site = next((u for u in re.findall(r'href="(https?://[^"]+)"', a)
                     if not re.search(r"google\.com/maps|instagram|facebook", u)), None)
        logo = re.search(r"/api/logos/(\d+)", a)
        clean = lambda m: html.unescape(re.sub(r"<[^>]+>", "", m.group(1))).strip() if m else ""
        out.append({
            "agency_id": logo.group(1) if logo else norm_name(clean(name)), "url": KSR_LIST,
            "name": clean(name).title() if clean(name).isupper() else clean(name),  # "BENNY & FILS" -> "Benny & Fils"
            "address": clean(addr), "phone": clean(tel), "website": html.unescape(site) if site else None,
            "lat": None, "lon": None, "business_type": clean(cat), "kashrus_type": "", "certificate": None,
        })
    print(f"  ksr: {len(out)} listed businesses", flush=True)
    return out


# ---------- COR (Kashruth Council of Canada, Toronto; certifies across Canada) ----------
COR_AJAX = "https://cor.ca/wp-admin/admin-ajax.php"
COR_PAGE = "https://cor.ca/consumers/kosher-dining-in-toronto/"
COR_LISTS = [("restaurant", "restaurant"), ("bakery", "bakery"), ("butcher", "butcher"), ("candy", "bakery"),
             ("caterer", "caterer"), ("grocery", "grocery")]  # the site's buttons -> our main kind
COR_TAGS = [(r"\bglatt\b", "glatt"), (r"(?<!not )cholov yisroel", "cholov_yisroel"),
            (r"(?<!not )pas yisroel", "pas_yisroel"), (r"\byoshon\b", "yoshon")]
CHAIN = re.compile(r"superstore|sobeys|loblaw|no frills|metro\b|walmart|costco|fortinos|longo|freshco|food basics|farm boy", re.I)


def fetch_cor(cache):
    """cor.ca 'Kosher Dining in Toronto': admin-ajax cor_establishment_search per button, JSON with lat/long."""
    by = {}
    for button, kind in COR_LISTS:
        res = json.loads(http(COR_AJAX, {"action": "cor_establishment_search", "search": button}))["result"]
        (cache / f"{button}.json").write_text(json.dumps(res, ensure_ascii=False, indent=1))
        for e in res:
            key = (e["name"].strip(), (e.get("address") or "").strip())
            by.setdefault(key, {"e": e, "kinds": []})["kinds"].append(kind)
        time.sleep(1)
    out = []
    for (name, address), v in by.items():
        e, cat = v["e"], v["e"].get("category") or ""
        low = cat.lower()
        plain = re.sub(r"restaurants/cafes/take-out|caterers/take-out", "", low)  # COR's group labels, not a kind
        kinds = list(dict.fromkeys(v["kinds"]))
        for rx, kind in ((r"take-?out", "takeout"), (r"\bcafe\b|ice cream|yogurt", "cafe"), (r"pizz", "pizza"),
                         (r"bakery|baked goods|cakes", "bakery"), (r"catering services|caterers", "caterer")):
            if re.search(rx, plain + " " + name.lower()) and kind not in kinds: kinds.append(kind)
        if "pizz" in name.lower(): kinds = ["pizza"] + [k for k in kinds if k != "pizza"]
        num = re.search(r"\d+", address)
        out.append({
            "agency_id": f"{norm_name(name)[:40]}-{num.group(0) if num else ''}", "url": COR_PAGE, "name": name,
            "address": address if re.search(r"\d", address) else "", "phone": e.get("phone") or "",
            "website": ("https://" + e["web_site"].strip().removeprefix("https://").removeprefix("http://")) if e.get("web_site") else None,
            "lat": float(e["lat"]) if e.get("lat") else None, "lon": float(e["long"]) if e.get("long") else None,
            "business_type": cat,  # a grocery sells everything: no meat / dairy label
            "kashrus_type": "" if kinds[0] == "grocery" else ", ".join(w for w in ("Meat", "Dairy", "Pareve", "Fish") if re.search(rf"\b{w}\b", cat)),
            "certificate": None, "food_types": kinds,
            "kosher_tags": [t for rx, t in COR_TAGS if re.search(rx, low)],
            "kosher_section": bool(CHAIN.search(name)) and "kosher food/novelty" not in low,
        })
    print(f"  cor: {len(out)} listed places", flush=True)
    return out


# ---------- ORB (Orthodox Rabbinical Board, Broward / Palm Beach / Miami) ----------
ORB_PAGE = "https://www.orbkosher.com/find-kosher/"
ORB_KIND = {"restaurants": ["restaurant"], "caterers": ["caterer"], "bakery": ["bakery"], "fish": ["grocery"],
            "sweets/chocolates/desserts": ["bakery"], "donut & coffee shops": ["cafe", "bakery"], "cart": ["takeout"],
            "ice cream/gelato": ["cafe"], "market/butcher": ["butcher", "grocery"], "market": ["grocery"],
            "seasonal/sports": ["takeout"]}  # other headings (factory, school, senior home, by request) are skipped


def fetch_orb(cache):
    """orbkosher.com/find-kosher: one big page, town > heading > listing; certificate PDF names carry the expiry date."""
    page = http(ORB_PAGE).decode(errors="replace")
    (cache / "list.html").write_text(page)
    clean = lambda t: re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", t))).strip()
    marks = sorted([(m.start(), "town", clean(m.group(1))) for m in re.finditer(r'class="title_part"[^>]*>(.*?)<a', page, re.S)] +
                   [(m.start(), "heading", clean(m.group(1))) for m in re.finditer(r'class="headingbox">(.*?)</h3>', page, re.S)] +
                   [(m.start(), "item", None) for m in re.finditer(r'<div class="business-listing">', page)])
    by, town, heading = {}, "", ""
    for pos, kind, val in marks:
        if kind == "town": town = val; continue
        if kind == "heading": heading = val; continue
        block = page[pos:page.find("</li>", pos)]
        pid = re.search(r"getClick\('(\d+)'\)", block)
        name = re.search(r'class="logoTitle"[^>]*>(.*?)</span>', block, re.S)
        if not pid or not name: continue
        e = by.setdefault(pid.group(1), {"headings": [], "block": block, "town": town, "name": clean(name.group(1))})
        e["headings"].append(heading)
    out = []
    for pid, e in by.items():
        b = e["block"]
        tel = re.search(r'class="phone"><a[^>]*>(.*?)</a>', b, re.S)
        addr = re.search(r'class="viewmap"[^>]*>(.*?)</a>', b, re.S)
        area = re.search(r"</a></span>\s*[^<]*?\(([^)]+)\)", b)
        pdf = re.search(r'href="(/pdf/[^"]+\.pdf)"', b)
        expires = re.search(r"([A-Z][a-z]+ \d{1,2}, \d{4})\.pdf", html.unescape(pdf.group(1))) if pdf else None
        site = re.search(r'<a href="(https?://[^"]+)"', b)
        heads = [h for h in dict.fromkeys(e["headings"])]
        kinds = list(dict.fromkeys(k for h in heads for k in ORB_KIND.get(h.lower(), [])))
        address = clean(addr.group(1)) if addr else ""
        out.append({
            "agency_id": pid, "url": ORB_PAGE, "name": e["name"], "address": address,
            "phone": clean(tel.group(1)) if tel else "", "website": html.unescape(site.group(1)) if site else None,
            "lat": None, "lon": None, "business_type": ", ".join(heads) if kinds else "Skipped heading: " + ", ".join(heads),
            "kashrus_type": "", "food_types": kinds or None,
            "certificate": "https://www.orbkosher.com" + urllib.parse.quote(html.unescape(pdf.group(1))) if pdf else None,
            "details": {"town": e["town"], "certificate_expires": expires.group(1) if expires else None},
        })
    print(f"  orb: {len(out)} listed places", flush=True)
    return out


# ---------- Kosher Miami (Vaad HaKashrus of Miami-Dade; symbols KM and KDM) ----------
KM_SITE = "https://koshermiami.org"
KM_UA = {"User-Agent": "Mozilla/5.0"}  # its firewall refuses the descriptive UA; a plain one is OK'd by Yidy 2026-12-03


def fetch_km(cache):
    """koshermiami.org: admin-ajax getLocations gives every place with lat/lng; each place page has CY / PY / yoshon."""
    locs = json.loads(http(f"{KM_SITE}/wp-admin/admin-ajax.php?action=getLocations", {"search": ""}, KM_UA))["locations"]
    out = []
    for i, x in enumerate(locs):
        h = x["html"]
        slug = re.search(r"href='/establishments/([^']+)'", h).group(1)
        typ = (re.search(r"fa-cutlery'></i>([^<]*)", h) or [None, ""])[1]
        street = (re.search(r"fa-map-marker'></i>([^<]*)", h) or [None, ""])[1]
        area = (re.search(r"fa-street-view'></i>([^<]*)", h) or [None, ""])[1]
        phone = (re.search(r"fa-phone'></i>([^<]*)", h) or [None, ""])[1]
        f = cache / "pages" / f"{slug}.html"
        if REFETCH or not f.exists():
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(http(f"{KM_SITE}/establishments/{slug}", headers=KM_UA))
            time.sleep(0.7)
        lines = text_of(f.read_text(errors="replace"))
        def field(label):
            for j, l in enumerate(lines):
                if l == label and j + 1 < len(lines): return lines[j + 1]
            return ""
        full = field("Address")
        city_line = lines[lines.index(full) + 1] if full in lines and lines.index(full) + 1 < len(lines) else ""
        tokens = [t.strip() for t in typ.split(",") if t.strip()]
        name = html.unescape(x["name"]).strip()
        kinds = []
        for t in tokens:
            k = {"Bakery": "bakery", "Take Out": "takeout", "Catering": "caterer", "Butcher": "butcher", "Grocery": "grocery"}.get(t)
            if k and k not in kinds: kinds.append(k)
        guess = [k for k in food_types("", name) if k != "restaurant"]  # "3 Scoops" -> cafe, "Cupcakes" -> bakery
        if not kinds and {"Meat", "Dairy", "Pareve"} & set(tokens): kinds = guess or ["restaurant"]
        if not kinds:  # "Misc": guess from the name, else leave it out
            kinds = guess
        skip = "Commercial" in tokens or "Wholesale Only" in tokens or not kinds or re.search(r"\bschool\b", name, re.I)
        site = field("Website")
        yes = lambda v: v.lower() in ("all items", "yes")
        out.append({
            "agency_id": slug, "url": f"{KM_SITE}/establishments/{slug}", "name": name,
            "address": ", ".join(p for p in (full or street, city_line or area) if p), "phone": phone.strip(),
            "website": ("https://" + site.removeprefix("https://").removeprefix("http://")) if site and "." in site else None,
            "lat": float(x["latitude"]) if x.get("latitude") else None, "lon": float(x["longitude"]) if x.get("longitude") else None,
            "business_type": ("Factory / wholesale / unclear: " if skip else "") + typ,
            "kashrus_type": ", ".join(t for t in tokens if t in ("Meat", "Dairy", "Pareve")),
            "food_types": kinds or None, "certificate": None, "kosher_section": False,  # KM certifies whole places
            "kosher_tags": [t for t, v in (("cholov_yisroel", field("Cholov Yisroel")), ("pas_yisroel", field("Pas Yisroel")),
                                           ("yoshon", field("Yoshon"))) if yes(v)],
            "details": {"symbol": x.get("certification"), "area": area},
        })
        if (i + 1) % 40 == 0: print(f"  km: {i + 1}/{len(locs)} place pages read", flush=True)
    print(f"  km: {len(out)} listed places", flush=True)
    return out


# ---------- KLBD (London Beth Din, kosher.org.uk; London and the rest of the UK) ----------
KLBD_PAGES = [("restaurants", "Restaurant"), ("bakeries", "Bakery"), ("delis-shops-pop-ups", "Deli / shop / pop-up"),
              ("fishmongers", "Fishmonger"), ("caterers-party-food", "Caterer")]


def fetch_klbd(cache):
    """kosher.org.uk 'Kosher places': one page per kind, every business on the page (grid show_all), one <article>
    each with the title "Name (Meat|Dairy|Parev)", address, phone, website and a short note. No coordinates."""
    out = []
    for slug, label in KLBD_PAGES:
        url = f"https://kosher.org.uk/kosher-places/{slug}/"
        page = http(url).decode(errors="replace")
        (cache / f"{slug}.html").write_text(page)
        for a in page.split('<article class="w-grid-item')[1:]:
            a = a.split("</article>")[0]
            clean = lambda m: html.unescape(re.sub(r"<[^>]+>", "", m.group(1))).strip() if m else ""
            title = clean(re.search(r"<h2[^>]*>(.*?)</h2>", a, re.S))
            if not title: continue
            m = re.match(r"(.*?)\s*\(([^()]*)\)\s*$", title)
            name, ktype = (m.group(1), m.group(2)) if m and re.search(r"(?i)meat|dairy|parev|fish", m.group(2)) else (title, "")
            note = clean(re.search(r'class="[^"]*\bnote\b[^"]*"[^>]*><span[^>]*>(.*?)</span>', a, re.S))
            site = re.search(r'href="(https?://[^"]+)"[^>]*>\s*<i class="fas fa-globe"', a)
            text = f"{name} {note}".lower()
            if slug == "restaurants":
                ft = ["takeout"] if re.search(r"take ?aways? only", text) else ["restaurant"]
                if re.search(r"pizz", text): ft.insert(0, "pizza")
                if re.search(r"take ?-?away|deliveroo", text) and "takeout" not in ft: ft.append("takeout")
                if re.search(r"caf[eé]|coffee", text): ft.append("cafe")
            elif slug == "bakeries":
                ft = ["bakery"] + (["cafe"] if re.search(r"caf[eé]|coffee", text) else [])
            elif slug == "fishmongers":
                ft, ktype = ["grocery"], ktype or "fish"
            elif slug == "caterers-party-food":
                ft = ["caterer"]
            else:   # delis / shops / pop-ups: the note says what it is
                ft = ["grocery"] if re.search(r"gift|homeware|fruit|supermarket|grocer", text) else \
                    [k for k in food_types(f"{name} {note}") if k != "caterer"
                     if any(re.search(rx, f"{name} {note}", re.I) for rx, _ in KINDS)] or ["grocery"]
            out.append({
                "agency_id": re.search(r'data-id="(\d+)"', a).group(1), "url": url, "name": name,
                "address": clean(re.search(r'class="[^"]*\baddress\b[^"]*".*?<span class="w-post-elm-value">(.*?)</span>', a, re.S)),
                "phone": clean(re.search(r'href="tel:[^"]*"><span[^>]*>(.*?)</span>', a, re.S)),
                "website": html.unescape(site.group(1)) if site else None, "lat": None, "lon": None,
                "business_type": "manufacturer" if "business-type-food-manufacturers" in a.split(">")[0]
                else "factory / wholesale" if re.search(r"(?i)\(commerc?i?al\)", name) else label,
                "kashrus_type": ktype, "certificate": None, "food_types": ft, "kosher_section": False,
                "details": {"note": note} if note else {},
            })
    print(f"  klbd: {len(out)} listed businesses", flush=True)
    return out


# ---------- cRc (Chicago Rabbinical Council, consumer.crckosher.org) ----------
CRC_PAGE = "https://consumer.crckosher.org/kosher-establishments/"
US_CHAIN = re.compile(r"jewel|mariano|walmart|costco|target\b|whole foods|trader joe|kroger|meijer|sam'?s club|shoprite|stop ?& ?shop|acme|wegmans", re.I)


def fetch_crc(cache):
    """consumer.crckosher.org/kosher-establishments/: every place on one page (cards with data-id); the page's own
    "More Info" call ?food-id=<id> gives JSON with address, lat/long, Pas/Chalav/Bishul Yisroel, Yoshon, glatt and
    the kosher letter (certificate PDF)."""
    page = http(CRC_PAGE).decode(errors="replace")
    (cache / "list.html").write_text(page)
    ids = list(dict.fromkeys(re.findall(r'data-id="(\d+)" data-bs-toggle="modal"', page)))
    pages = cache / "pages"; pages.mkdir(exist_ok=True)
    out = []
    for i in ids:
        f = pages / f"{i}.json"
        if REFETCH or not f.exists():
            f.write_text(http(f"{CRC_PAGE}?food-id={i}").decode(errors="replace").strip()); time.sleep(1)
        d = {k: (html.unescape(v).strip() if isinstance(v, str) and v.strip("\x00 ") not in ("", "N/A") else "")
             for k, v in json.loads(f.read_text()).items()}
        name, kind = d["company_name"], d["comp_type"]
        all_ = lambda k: bool(re.match(r"(?i)all\b", d.get(k, "")))
        tags = [t for k, t in (("pas_yisroel", "pas_yisroel"), ("chalav_yisroel", "cholov_yisroel"),
                               ("bishul_yisroel", "bishul_yisroel"), ("yoshon", "yoshon")) if all_(k)]
        if re.search(r"(?i)glatt", d.get("meat", "")) and not re.search(r"(?i)not glatt|non.?glatt", d.get("meat", "")):
            tags.append("glatt")
        if kind == "Hotel or Caterer":
            ft = list(dict.fromkeys([k for k in food_types("", name) if any(re.search(rx, name, re.I) for rx, _ in KINDS)] + ["caterer"]))
            btype = "Hotel" if re.search(r"(?i)hotel|hilton|marriott|hyatt", name) else "Caterer"
        else:
            btype = kind
            ft = {"Restaurant": food_types(name) if any(re.search(rx, name, re.I) for rx, _ in KINDS[:4]) else ["restaurant"],
                  "Retail Bakery": ["bakery"], "Candy & Nut": ["bakery"], "Grocery": ["grocery"]}.get(kind, ["restaurant"])
        section = kind == "Grocery" and bool(US_CHAIN.search(name))
        lat, lon = (float(d["latitude"]), float(d["longitude"])) if d.get("latitude") and float(d["latitude"]) else (None, None)
        out.append({
            "agency_id": i, "url": CRC_PAGE, "name": name,
            "address": ", ".join(x for x in (d.get("address"), d.get("city"), d.get("state"), d.get("zip")) if x),
            "phone": d.get("phone", ""), "website": (d["website"] if d.get("website", "").startswith("http")
                                                     else "https://" + d["website"]) if d.get("website") else None,
            "lat": lat, "lon": lon, "business_type": btype, "kashrus_type": d.get("meat_or_dairy", "").replace(" or ", ", "),
            "certificate": d.get("loc") or None, "food_types": ft, "kosher_tags": tags, "kosher_section": section,
            "details": {k: d[k] for k in ("equipment", "pas_yisroel", "chalav_yisroel", "bishul_yisroel", "yoshon", "fish",
                                          "meat", "vegetable_checking", "hashgachah", "facility", "updated_at") if d.get(k)},
        })
    print(f"  crc: {len(out)} listed businesses", flush=True)
    return out


# ---------- RCBC (Rabbinical Council of Bergen County, rcbcvaad.org) ----------
RCBC_API = "https://rcbcvaad.org/wp-json/wp/v2/stores?per_page=100"
RCBC_SKIP = re.compile(r"nursing|event space|party rental|employee cafe|commercial meat|meat delivery", re.I)


def fetch_rcbc(cache):
    """rcbcvaad.org/stores/: a WordPress post type; the API gives names and links, each store page has
    'Business Type', 'Kashrus Type', Cholov / Pas Yisrael, Yoshon, Exceptions, then address, phone, website."""
    stores = json.loads(http(RCBC_API))
    pages = cache / "pages"; pages.mkdir(exist_ok=True)
    out = []
    for st in stores:
        f = pages / f"{st['id']}.html"
        if REFETCH or not f.exists():
            f.write_text(http(st["link"]).decode(errors="replace")); time.sleep(1)
        page = re.sub(r"<script.*?</script>|<style.*?</style>|<nav.*?</nav>|<header.*?</header>|<footer.*?</footer>", "",
                      f.read_text(), flags=re.S)
        lines = [l.strip() for l in html.unescape(re.sub(r"<[^>]+>", "\n", page)).splitlines() if l.strip()]
        field = lambda k: next((l.split(":", 1)[1].strip() for l in lines if l.lower().startswith(k.lower() + ":")), "")
        name, btype, ktype = html.unescape(st["title"]["rendered"]).strip(), field("Business Type"), field("Kashrus Type").split("\t")[0].strip()
        if RCBC_SKIP.search(btype): continue
        info = lines[lines.index("Business Information") + 1:] if "Business Information" in lines else []
        info = info[:info.index("Map")] if "Map" in info else info[:3]
        address = next((l for l in info if re.match(r"\d", l) and re.search(r"\bNJ\b|New Jersey", l)), "")
        phone = next((l for l in info if re.fullmatch(r"[\d\s().+-]{10,}", l)), "")
        website = next((l for l in info if l.startswith("http")), None)
        tags = [t for k, t in (("Cholov Yisrael", "cholov_yisroel"), ("Pas Yisrael", "pas_yisroel"), ("Yoshon", "yoshon"))
                if field(k).lower().startswith("yes")]
        out.append({
            "agency_id": str(st["id"]), "url": st["link"], "name": re.sub(r"\s*\(.*?only\)\s*$", "", name, flags=re.I),
            "address": address, "phone": phone, "website": website, "lat": None, "lon": None,
            "business_type": btype, "kashrus_type": ktype, "certificate": None,
            "food_types": ["grocery"] if re.search(r"(?i)pickle|fish", btype) else food_types(btype, name), "kosher_tags": tags,
            "kosher_section": btype.lower() == "supermarket" and bool(US_CHAIN.search(name)),
            "details": {k: v for k, v in (("exceptions", field("Exceptions")), ("note", name if "only)" in name.lower() else ""),
                                          ("modified", st.get("modified"))) if v},
        })
    print(f"  rcbc: {len(out)} listed businesses", flush=True)
    return out


# ---------- KMD (Kosher Maguen David, Mexico) ----------
KMD_LIST = "https://kosher.com.mx/productos/establecimientos"
KMD_KIND = {"Banqueteros": ["caterer"], "Cafeterías": ["cafe"], "Carnes Frías": ["deli"], "Carnicerías": ["butcher"],
            "Comida para Llevar": ["takeout"], "Dulces y Chocolates": ["bakery"], "Helados, Paletas y Nieves": ["cafe"],
            "Hornos Lajmayin": ["bakery"], "Otro": ["grocery"], "Panaderías y Pastelerías": ["bakery"], "Pescaderías": ["grocery"],
            "Restaurantes Lácteos": ["restaurant"], "Restaurantes Parve": ["restaurant"], "Restaurantes de Carne": ["restaurant"],
            "Tiendas de Abarrotes": ["grocery"], "Tortillerías": ["bakery"]}
KMD_SKIP = re.compile(r"Fábricas de Queso|Hospitales|Salones", re.I)
KMD_ADDR_FIX = {   # KMD addresses with no town / postal code or a 'km' address, checked by hand 2026-12-03.
    # (address, lat, lon) pins it by hand; None = no usable address, left out
    "platinumgrill": ("Calle 28 Norte, Aldea Thai, Gonzalo Guerrero, 77710 Playa del Carmen, Quintana Roo", 20.6315, -87.0665),
    "shomerteva": "Paseo de la Reforma 454, Lomas de Cuernavaca, 62584 Temixco, Morelos",
    # Cancún hotel zone: 'Blvd Kukulcán km N' - pinned at that km of the boulevard (OSM), within about 500 m
    "vicosgrillcancun": ("Boulevard Kukulcán km 13, local 112, Zona Hotelera, 77500 Cancún, Quintana Roo", 21.1058, -86.7631),
    "italianandmexicankoshercancn": ("Boulevard Kukulcán km 13, Zona Hotelera, 77500 Cancún, Quintana Roo", 21.1058, -86.7631),
    "theemberkoshercancun": ("Boulevard Kukulcán km 15.1, Plaza Zazil-Ha, Zona Hotelera, 77500 Cancún, Quintana Roo", 21.0894, -86.7699),
    "sorbettosyheladosartesanalesdelcaribe": None,   # 'Blvd Colosio, Plaza Universidad' (Cancún): no number, not found
    "servicioyexelencia": None,
}
MX_CHAIN = re.compile(r"chedraui|superama|walmart|soriana|city market|la comer|fresko|costco|sumesa|sam'?s", re.I)
MX_HOTEL = re.compile(r"westin|marriott|hilton|hyatt|camino real|presidente|sheraton|hotel|four seasons|st\.? regis", re.I)


MX_ABBR = [(r"^\s*C\.\s", "Calle "), (r"\bCto\.", "Circuito"), (r"\bPso\.", "Paseo"), (r"\bProl\.", "Prolongación"),
           (r"\bBLV(R)?D\.?", "Boulevard"), (r"^\s*(A\.?V\.?|Av\.?)\s", "Avenida "), (r"\bGral\.", "General"),
           (r"\bPriv\.", "Privada"), (r"\bCuidad\b", "Ciudad"), (r"\bCdad\.", "Ciudad")]


def mx_address(a):
    """Mexican address for the geocoder: no unit / local / floor / tower parts ('Loc 3', 'P.B', '121-101', 'Torre C'),
    abbreviations spelled out, 'Edo. Méx.' as 'Estado de México', the city named once, country at the end."""
    a = re.sub(r"(?i)\bC\.?\s?P\.?\s*(\d{5})", r"\1", a)
    a = re.sub(r"(?i)\bEdo\.?\s*(de\s*)?M[eé]x(ico)?\.?|\bM[eé]x\.?(?=\s*(,\s*M[eé]xico)?\s*$)", "Estado de México", a)
    a = re.sub(r"(?i)\b(loc(al)?|int(erior)?|piso|pb|p\.\s?b|planta baja|depto?|dep\.|ofic(ina)?|torre|edif(icio)?|lote|mza?|manzana)\.?\s*[\w-]*(\s*y\s*\d+)?", "", a)
    a = re.sub(r"(?i)\bP\.\s*\d+\b|\bph\b|\b\d+(do|ro|er)\.|\b[CL]-\d+\b|#|\bcol(onia)?\.?\s|\b[IV]+\s*secc?(ión)?\.?", " ", a)
    a = re.sub(r"\b(\d+)\s*-\s*[\w]*", r"\1", a)                    # 121-101, 400-, 6-1a -> the street number
    a = re.sub(r"(?i)\bCDMX\b", "Ciudad de México", a)
    if re.search(r"(?i)cuernavaca|temixco|jiutepec", a) and not re.search(r"(?i)morelos\s*(,\s*m[eé]xico)?\s*$", a): a += ", Morelos"
    for rx, to in MX_ABBR: a = re.sub(rx, to, a, flags=re.I)
    a = re.sub(r"(?i)(Ciudad de M[eé]xico)[\s,.]+Ciudad de M[eé]xico", r"\1", a)
    a = re.sub(r"\s*,\s*(,\s*)+", ", ", re.sub(r"\s+", " ", a)).strip(" ,.")
    return a if re.search(r"(?i)m[eé]xico\s*$", a) else f"{a}, México"


def photon_mx(q, **extra):
    r = json.loads(http("https://photon.komoot.io/api/?" + urllib.parse.urlencode(
        {"q": q, "limit": 1, "bbox": "-118.5,14.5,-86.5,32.8", "lat": 19.40, "lon": -99.25, **extra})))
    f = r["features"][0]
    if f["properties"].get("countrycode") not in (None, "MX"): raise ValueError
    lon, lat = f["geometry"]["coordinates"]
    return lat, lon


def km_apart(a, b):
    return math.hypot((a[0] - b[0]) * 111.2, (a[1] - b[1]) * 111.2 * math.cos(math.radians(a[0])))


def geocode_mx(address, near=None):
    """Photon inside Mexico only: the address, then the street without its number, then the colonia. Most house numbers
    in CDMX are not in OSM, so a pin is often the street: close, not exact. A pin must lie within 3 km of the address's
    postal code (Photon knows Mexican CPs); with none that fits, the pin is the postal code itself. `near` (coordinates
    from the agency's own map link) wins when it agrees with the address: KMD copied some links from other branches."""
    key = "mx2:" + address
    if key in GEOCACHE and not near: return tuple(GEOCACHE[key])
    cp = re.search(r"\b(\d{5})\b", address)
    centre = None
    if cp:
        ck = "mxcp:" + cp.group(1)
        if ck not in GEOCACHE:
            try: GEOCACHE[ck] = photon_mx(cp.group(1), osm_tag="place:postcode")
            except Exception: GEOCACHE[ck] = None
            time.sleep(1)
        centre = GEOCACHE[ck]
    fits = lambda ll: centre is None or km_apart(ll, centre) <= 3
    if near and centre and fits(near): return near
    if key in GEOCACHE: return tuple(GEOCACHE[key])
    parts = [x.strip() for x in address.split(",") if x.strip()]
    street = re.sub(r"\s+\d+\w?\b.*$", "", parts[0] if parts else address)   # 'Avenida Stim 1358 ...' -> 'Avenida Stim'
    rest = ", ".join(parts[1:])
    found = None
    for q in dict.fromkeys(t for t in (address, f"{street}, {rest}" if rest else street, rest) if t and t != "México"):
        try: ll = photon_mx(q)
        except Exception: ll = None
        time.sleep(1)
        if ll and fits(ll): found = ll; break
    if not found and centre: found = tuple(centre)
    if not found and near and not cp: found = near
    if found:
        GEOCACHE[key] = found; GEOCACHE_FILE.write_text(json.dumps(GEOCACHE))
        return tuple(found)
    return None, None


def fetch_kmd(cache):
    """kosher.com.mx/productos/establecimientos: KMD's own list, 12 a page (/page:N). Each card: name (h3), category
    (button), scope note (italic), Estatus (Carne / Lácteo Jalav Israel / Parve Mehadrin...), Dirección, Horarios, tel:."""
    pages = cache / "pages"; pages.mkdir(exist_ok=True)
    out, n = [], 1
    while True:
        f = pages / f"{n}.html"
        if REFETCH or not f.exists():
            f.write_text(http(KMD_LIST + (f"/page:{n}" if n > 1 else "")).decode(errors="replace")); time.sleep(1)
        cards = [c for c in f.read_text().split("u-repeater-item")[1:] if "Estatus:" in c]   # the class name is also in the CSS
        for i, c in enumerate(cards):
            txt = lambda rx: re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", m.group(1)))).strip() if (m := re.search(rx, c, re.S)) else ""
            name, cat, scope = txt(r"<h3[^>]*>(.*?)</h3>"), txt(r'u-btn-2">(.*?)</a>'), txt(r"<i>(.*?)</i>")
            status, addr, hours = txt(r"Estatus:</b><br>(.*?)<br><b>Direcci"), txt(r"Dirección:</b><br>(.*?)<br><b>"), txt(r"Horarios:</b><br>(.*?)</p>")
            if not name or KMD_SKIP.search(cat) or MX_HOTEL.search(name): continue
            # 'events with a KMD card' only (Hacienda de los Morales, Bar Barra...): nothing a visitor can walk in for
            if cat == "Banqueteros" and re.search(r"(?i)tarjet[oó]n", scope) and not re.search(r"(?i)kosher", name): continue
            if cat == "Otro":                       # 'Otro' says what it is in the scope note
                cat = next((c for rx, c in ((r"(?i)restaurante", "Restaurantes de Carne" if "carne" in scope.lower() else "Restaurantes Parve"),
                                            (r"(?i)panader|reposter|panificad", "Panaderías y Pastelerías"),
                                            (r"(?i)tortill", "Tortillerías"), (r"(?i)chocolat|dulce", "Dulces y Chocolates"),
                                            (r"(?i)comida empacada", "Comida para Llevar")) if re.search(rx, scope)), cat)
            phone = (re.search(r'href="tel:([^"]*)"', c) or [None, ""])[1].strip(" .")
            # the card's Google Maps link sometimes has the place's own coordinates (!3d..!4d.., or @lat,lon of a search)
            maps = html.unescape((re.search(r'href="(https://www\.google[^"]*maps[^"]*)"', c) or [None, ""])[1])
            ll = re.search(r"!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)", maps) or re.search(r"/(?:search|place)/[^@]*@(-?\d+\.\d+),(-?\d+\.\d+)", maps)
            fix = KMD_ADDR_FIX.get(norm_name(name), addr)
            if fix is None: continue
            if isinstance(fix, tuple): addr, lat, lon = fix
            else: addr = fix; lat, lon = geocode_mx(mx_address(addr), (float(ll.group(1)), float(ll.group(2))) if ll else None)
            st = status.lower()
            ktype = ", ".join(w for w, k in (("meat", "carne"), ("dairy", "lácteo"), ("dairy", "leche"), ("pareve", "parve")) if k in st)
            ktype = ", ".join(dict.fromkeys(ktype.split(", "))) if ktype else ""
            if cat == "Restaurantes Lácteos": ktype = ktype or "dairy"
            if cat == "Restaurantes de Carne": ktype = ktype or "meat"
            tags = (["cholov_yisroel"] if "jalav israel" in st else []) + (["glatt"] if "carne mehadrin" in st else [])
            out.append({
                "agency_id": f"{norm_name(name)[:40]}|{norm_name(addr)[:30]}", "url": f"{KMD_LIST}/page:{n}", "name": name.title() if name.isupper() else name,
                "address": mx_address(addr), "phone": phone, "website": None, "lat": lat, "lon": lon,
                "business_type": cat, "kashrus_type": ktype, "certificate": None,
                "food_types": KMD_KIND.get(cat, ["restaurant"]), "kosher_tags": tags,
                "kosher_section": bool(MX_CHAIN.search(name)),
                "details": {k: v for k, v in (("status", status), ("scope", scope), ("hours", hours)) if v},
            })
        if len(cards) < 12: break
        n += 1
    print(f"  kmd: {len(out)} listed businesses ({n} pages)", flush=True)
    return out


# ---------- MBD (Manchester Beth Din, "MK") ----------
MBD_DATA = "https://mbd-eats.mbd-uk.workers.dev/data/places.js"   # MK Eats app, linked from mbd.org.uk/mkeats
MBD_LIST = "https://www.mbd.org.uk/licensees"
MBD_KIND = {"Restaurant": "restaurant", "Bakery": "bakery", "Coffee shop": "cafe", "Caterer": "caterer",
            "Butcher": "butcher", "Fishmonger": "grocery", "Grocery": "grocery", "Confectionery": "bakery", "Milk": "grocery"}


def fetch_mbd(cache):
    """mbd.org.uk/licensees is a Wix page whose text comes out in scrambled order; the Beth Din's own MK Eats app
    (mbd.org.uk/mkeats) serves the same list, synced from that page, as data/places.js with lat/lng and categories.
    MBD's statement: in its restaurants and bakeries all bread is Pas Yisroel + Yoshon, all meat Glatt, all milk Cholov Yisroel."""
    raw = http(MBD_DATA).decode(errors="replace")
    (cache / "places.js").write_text(raw)
    d = json.loads(raw[raw.index("{"):raw.rstrip().rstrip(";").rindex("}") + 1])
    out = []
    for x in d["places"]:
        cats = x.get("categories") or []
        ft = list(dict.fromkeys(MBD_KIND.get(c, "restaurant") for c in cats)) or ["restaurant"]
        kt = (x.get("kosher_type") or "").replace("Parev", "Pareve")
        if "Fishmonger" in cats and not kt: kt = "fish"
        # MK Eats rarely gives meat/dairy: take it from the cuisine (pizza / Italian / gelato = dairy, grill = meat)
        food = f"{x.get('cuisine') or ''} {x.get('keywords') or ''}".lower()
        if not kt and re.search(r"pizza|italian|gelato|ice cream", food): kt = "Dairy"
        elif not kt and re.search(r"grill|shawarma|shipudim|chinese", food): kt = "Meat"
        if "Restaurant" in cats and food.strip():
            ft = list(dict.fromkeys([k for k in food_types(food) if any(re.search(rx, food) for rx, _ in KINDS)] + ft))
        tags = []
        if {"Restaurant", "Bakery", "Coffee shop"} & set(cats): tags += ["pas_yisroel", "yoshon"]
        if kt == "Dairy" or "Coffee shop" in cats: tags.append("cholov_yisroel")
        if kt == "Meat" or "Butcher" in cats: tags.append("glatt")
        out.append({
            "agency_id": x["id"], "url": MBD_LIST, "name": x["name"], "address": x.get("address") or "",
            "phone": x.get("phone") or "", "website": x.get("website"), "lat": x.get("lat"), "lon": x.get("lng"),
            "business_type": ", ".join(cats), "kashrus_type": kt, "certificate": None, "food_types": ft,
            "kosher_tags": tags, "kosher_section": False,
            "details": {k: x[k] for k in ("area", "cuisine", "notes", "hours_note") if x.get(k)} | {"list_checked": x.get("checked")},
        })
    print(f"  mbd: {len(out)} listed businesses (list synced {d['meta'].get('live', {}).get('fetched', '?')})", flush=True)
    return out


# ---------- RCC (Rabbinical Council of California, Los Angeles) ----------
RCC_PAGE = "https://rccvaad.org/kosher-directory/"
RCC_KIND = {"Bakeries": "bakery", "Caterers": "caterer", "Ice Cream & Party Carts": "cafe", "Nuts & Candy": "bakery",
            "Restaurants": "restaurant", "Specialty Foods": "grocery"}
RCC_TAGS = [(r"(?<!non )(?<!non-)(?<!not )pas yisr", "pas_yisroel"),
            (r"(?<!non )(?<!non-)(?<!not )(?:cholov|chalav) yisr", "cholov_yisroel"),
            (r"(?<!non )(?<!non-)(?<!not )yoshon", "yoshon"), (r"\bglatt\b", "glatt"), (r"bishul yisr", "bishul_yisroel")]


def fetch_rcc(cache):
    """rccvaad.org/kosher-directory: one page; <h5> toggle = section (Bakeries, Restaurants, ...), <h2> = kind
    (Meat / Dairy, Cholov Yisrael / Pareve ...), one "metabox" block per place: name, "Type: ...", address lines,
    phone, teudah (certificate PDF), "Map it" link with the address."""
    page = http(RCC_PAGE).decode(errors="replace")
    (cache / "list.html").write_text(page)
    out = []
    clean = lambda t: html.unescape(re.sub(r"<[^>]+>", " ", t or "")).replace("\xa0", " ").strip()
    for sec in re.split(r'<h5 class="et_pb_toggle_title">', page)[1:]:
        section = clean(sec.split("</h5>")[0])
        sub = ""
        for part in re.split(r"(<h2>.*?</h2>|<!-+metabox tags-+>)", sec.split("et_pb_toggle_title")[0], flags=re.S):
            if part.startswith("<h2>"): sub = clean(part); continue
            name = re.search(r'font-size: 1.5em; font-weight: bold;">(.*?)</div>', part, re.S)
            if not name: continue
            name = re.sub(r"\s+", " ", clean(name.group(1)))
            typ = clean((re.search(r'<div style="color: #0E457E[^"]*">(.*?)</div>', part, re.S) or [None, ""])[1])
            typ = re.sub(r"^Type:\s*", "", typ)
            q = re.search(r'maps\.google\.com/maps\?q=([^"]*)"', part)
            teudah = re.search(r'href="([^"]+)"[^>]*>View Teudah', part)
            site = next((u for u in re.findall(r'href="(https?://[^"]+)"', part) if "maps.google" not in u), None)
            text = f"{sub}, {typ}".lower()
            if section == "Butchers and Markets":
                ft = ["butcher"] if re.search(r"(?i)meat|butcher|glatt", name + typ) else ["grocery"]
                if re.search(r"(?i)fish", name): ft = ["grocery"]
            elif section == "Restaurants":
                ft = [k for k in food_types(name) if any(re.search(rx, name, re.I) for rx, _ in KINDS)] or ["restaurant"]
            else:
                ft = [RCC_KIND.get(section, "restaurant")]
            kt = ", ".join(w for w in ("meat", "dairy", "pareve", "fish") if re.search(w if w != "pareve" else r"par[e]?ve", text))
            if not kt and re.search(r"(?i)fish", name): kt = "fish"
            # community services = hospitals / senior homes; specialty foods = producers (Huy Fong, bakeries' wholesale)
            btype = section if section not in ("Community Services", "Specialty Foods") else f"skipped heading: {section.lower()}"
            if re.search(r"(?i)wholesale|distribut", name): btype = "factory / wholesale"
            out.append({
                "agency_id": (teudah.group(1).rsplit("/", 1)[-1] if teudah else norm_name(name)), "url": RCC_PAGE,
                # a caterer with only "Los Angeles, CA" (or a phone number) has no address: no pin in the city center
                "name": name, "address": addr if re.match(r"\d", addr := re.sub(r"\bLos ,", "Los Angeles,", re.sub(
                    r"\s+", " ", html.unescape(q.group(1))).strip(" ,")) if q else "") else "",
                "phone": clean((re.search(r'href="tel:[^"]*">(.*?)</a>', part) or [None, ""])[1]),
                "website": html.unescape(site) if site else None, "lat": None, "lon": None,
                "business_type": f"{btype} / {sub}" if sub else btype, "kashrus_type": kt,
                "certificate": urllib.parse.urljoin(RCC_PAGE, urllib.parse.quote(teudah.group(1), safe="/:")) if teudah else None,
                "food_types": ft, "kosher_tags": [t for rx, t in RCC_TAGS if re.search(rx, text)],
                "kosher_section": bool(US_CHAIN.search(name) or re.search(r"(?i)ralphs|vons|gelson|pavilions|albertsons", name)),
                "details": {"type": typ} if typ else {},
            })
    print(f"  rcc: {len(out)} listed businesses", flush=True)
    return out


# ---------- Consistoire (Beth Din de Paris + regional rabbinates of the French Consistoire) ----------
BDP_PAGE = "https://www.consistoire.org/commerces/"
BDP_KIND = {"restaurant": ["restaurant"], "boucherie": ["butcher"], "traiteur": ["caterer"], "patisserie": ["bakery"],
            "boutique": ["deli", "takeout"]}
BDP_REGIONAL = "Consistoire - rabbinat régional"


def fetch_bdp(cache):
    """consistoire.org/commerces: the page's Vue app loads /getJson?f=_commerce, every business in France with
    lat/long and flags (halavi / bassari / parve, vente_emporter, formule_chabbat, ouvert_pessah, salon_de_the).
    Région Parisienne (id_region 1) = Beth Din de Paris; other regions = that region's Consistoire rabbinate."""
    rows = json.loads(http("https://www.consistoire.org/getJson?f=_commerce"))
    (cache / "commerce.json").write_text(json.dumps(rows, ensure_ascii=False))
    out = []
    on = lambda r, k: str(r.get(k) or "0") == "1"
    for r in rows:
        name = re.sub(r"\s+", " ", (r.get("nom") or "").strip())
        if name.isupper(): name = name.title()
        kind = r.get("type") or ""
        ft = list(BDP_KIND.get(kind, ["restaurant"]))
        if kind == "restaurant":
            ft = [k for k in food_types(name) if any(re.search(rx, name, re.I) for rx, _ in KINDS)] or ft
            if on(r, "vente_emporter") and "takeout" not in ft: ft.append("takeout")
        if kind == "patisserie" and on(r, "salon_de_the"): ft.append("cafe")
        kt = ", ".join(w for k, w in (("bassari", "meat"), ("halavi", "dairy"), ("parve", "pareve")) if on(r, k))
        if kind == "boucherie" and not kt: kt = "meat"
        paris = r.get("id_region") == "1"
        addr = ", ".join(x for x in ((r.get("adresse") or "").strip(), f"{r.get('code_postal', '')} {(r.get('ville') or '').title()}".strip()) if x)
        site = (r.get("detail") or "").strip()
        out.append({
            "agency_id": f"{norm_name(name)[:30]}-{r.get('code_postal', '')}-{norm_name(r.get('adresse'))[:20]}", "url": BDP_PAGE,
            "name": name, "address": addr, "phone": (r.get("tel") or "").strip(),
            "website": (site if site.startswith("http") else "https://" + site) if re.match(r"(https?://|www\.)", site) else None,
            "lat": float(r["latitude"]) if r.get("latitude") else None, "lon": float(r["longitude"]) if r.get("longitude") else None,
            "business_type": {"maison": "nursing home", "hotel": "hotel", "vaisselle": "skipped heading: dish rental"}.get(kind, r.get("lbl_type") or kind),
            "kashrus_type": kt, "certificate": None, "food_types": ft, "kosher_section": False,
            "hechsher_name": None if paris else BDP_REGIONAL,
            "details": {k: True for k in ("formule_chabbat", "ouvert_pessah", "livraison") if on(r, k)} |
                       ({} if paris else {"hechsher_short": "Consistoire (rabbinat régional)"}),
        })
    print(f"  bdp: {len(out)} listed businesses", flush=True)
    return out


# ---------- researched lists (cities without an agency list: Budapest, Vienna, Krakow, ...) ----------
CURATED_DIR = Path(__file__).resolve().parent.parent / "data" / "curated"


# ---------- CHK (Crown Heights Kashrus, chkosher.org) ----------
CHK_SITE = "https://chkosher.org"
CHK_KINDS = {"dairy-restaurant": "restaurant", "restaurant": "restaurant", "parve-restaurant": "restaurant",
             "sushi": "restaurant", "pizza": "pizza", "bakery": "bakery", "ice-cream": "cafe", "take-out": "takeout",
             "meat-and-poultry": "butcher", "poultry": "butcher", "fish": "grocery", "catering": "caterer"}


def fetch_chk(cache):
    """WP REST rtcl_listing (name, category, tags) + each listing page (address, phone, lat/lng)."""
    items = json.loads(http(f"{CHK_SITE}/wp-json/wp/v2/rtcl_listing?per_page=100"))
    out = []
    for x in items:
        f = cache / "pages" / f"{x['slug']}.html"
        if REFETCH or not f.exists():
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(http(x["link"]))
            time.sleep(0.7)
        raw = f.read_text(errors="replace")
        lines = text_of(re.sub(r"(?s)<(nav|header|footer)[^>]*>.*?</\1>", "", raw))
        def field(label):
            for j, l in enumerate(lines):
                if l == label and j + 1 < len(lines):
                    return lines[j + 1]
            return ""
        cl = x["class_list"]
        cats = [c.removeprefix("rtcl_category-") for c in cl if c.startswith("rtcl_category-")]
        tags = [c.removeprefix("rtcl_tag-") for c in cl if c.startswith("rtcl_tag-")]
        kinds = list(dict.fromkeys(CHK_KINDS[c] for c in cats if c in CHK_KINDS))
        lat = re.search(r'data-latitude="(-?[\d.]+)"', raw)
        lon = re.search(r'data-longitude="(-?[\d.]+)"', raw)
        street, zipc, loc = field("Address"), field("Zip/Post Code"), field("Location")
        town = loc.split(",")[-1].strip() if loc else ""
        state = loc.split(",")[0].strip() if loc else ""
        address = ", ".join(p for p in (street, town, f"{state} {zipc}".strip()) if p and p not in ("Phone", "Website"))
        phone = field("Phone") if re.search(r"\d{3}", field("Phone")) else ""
        site = field("Website") if field("Website").startswith("http") else None
        ktype = ("Dairy" if "dairy-restaurant" in cats else "Pareve" if "parve-restaurant" in cats else
                 "Meat" if "meat-and-poultry" in cats or "chassidishe-shechita" in tags else "")
        why = ("factory / wholesale" if not kinds else
               "unclear evidence: no street address" if not re.search(r"\d", street) else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        out.append({
            "agency_id": x["slug"], "url": x["link"], "name": html.unescape(x["title"]["rendered"]).strip(),
            "address": address, "phone": phone, "website": site,
            "lat": float(lat.group(1)) if lat and float(lat.group(1)) else None,
            "lon": float(lon.group(1)) if lon and float(lon.group(1)) else None,
            "business_type": (why + ": " if why else "") + ", ".join(cats), "kashrus_type": ktype,
            "food_types": kinds or ["restaurant"], "certificate": None, "kosher_section": False,
            "kosher_tags": [t for t, tag in (("cholov_yisroel", "cholov-yisroel"), ("pas_yisroel", "pas-yisroel"))
                            if tag in tags],
            "details": {"tags": tags},
        })
    print(f"  chk: {len(out)} listed places", flush=True)
    return out


# ---------- Cincinnati Kosher (Central Kosher, cincinnatikosher.org/kosher-directory, one page) ----------
CK_URL = "https://cincinnatikosher.org/kosher-directory/"
CK_KINDS = {"Dining": "restaurant", "Bakery": "bakery", "Desserts": "cafe", "Grocery": "grocery"}


def fetch_ck(cache):
    """Cards: '<Category> · Through <date>', name, address, conditions, 'Download LOC' (the certificate PDF)."""
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(CK_URL))
    t = f.read_text(errors="replace")
    pdfs = re.findall(r'href="([^"]+\.pdf)"', t)
    lines = text_of(re.sub(r"(?s)<(nav|header|footer)[^>]*>.*?</\1>", "", t))
    seen, n = {}, 0
    for i, l in enumerate(lines):
        m = re.match(r"^(Dining|Bakery|Desserts|Grocery|Products) · Through (.+)$", l)
        if not m or i + 3 >= len(lines):
            continue
        cat, until = m.groups()
        name, addr, cond = lines[i + 1], lines[i + 2], lines[i + 3]
        cert = pdfs[n] if n < len(pdfs) else None
        n += 1
        base = re.sub(r"\s*·\s*(Meat|Dairy) Kitchen$", "", name)   # Orange Spot Bistro: two kitchens, one place
        kind = CK_KINDS.get(cat)
        kinds = [k for k in food_types("", base) if k != "restaurant" and kind != "grocery"] + ([kind] if kind else [])
        kinds = list(dict.fromkeys(kinds))
        if not re.search(r",\s*(OH|KY|IN)\b", addr):
            addr += ", OH"
        text = f"{name} {cond}"
        md = ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(rf"\b{w}\b", text, re.I)) or \
            ("Meat" if re.search(r"glatt", text, re.I) else "")
        why = "factory / wholesale" if not kinds or cat == "Products" else ""   # products: made there, not sold there
        if base in seen:
            x = seen[base]
            x["kashrus_type"] = ", ".join(dict.fromkeys((x["kashrus_type"] + ", " + md).split(", "))).strip(", ")
            x["details"]["conditions"] += " | " + cond
            if re.search(r"all dairy is cholov yisroel", cond, re.I):
                x["kosher_tags"] = list(dict.fromkeys(x["kosher_tags"] + ["cholov_yisroel"]))
            continue
        seen[base] = {
            "agency_id": re.sub(r"[^a-z0-9]+", "-", base.lower()).strip("-"), "url": CK_URL, "name": base.replace(" · ", " - "),
            "address": addr, "phone": "", "website": None, "lat": None, "lon": None,
            "business_type": (why + ": " if why else "") + cat, "kashrus_type": md, "food_types": kinds or ["restaurant"],
            "certificate": cert, "kosher_section": bool(re.search(r"\bKroger\b", name)),
            "kosher_tags": [t for t, rx in (("cholov_yisroel", r"(?<!not )cholov yisroel(?! available)"),
                                             ("pas_yisroel", r"pas yisroel(?! available)")) if re.search(rx, cond, re.I)
                            and not (t == "cholov_yisroel" and re.search(r"cholov stam", cond, re.I) and
                                     not re.search(r"(all|prepared foods are) .*cholov yisroel", cond, re.I))],
            "details": {"conditions": cond, "valid_until": until},
        }
    out = list(seen.values())
    print(f"  ck: {len(out)} listed places", flush=True)
    return out


# ---------- Cleveland Kosher (clevelandkosher.org/establishments, Elementor tabs) ----------
CLK_URL = "https://www.clevelandkosher.org/establishments"
CLK_KINDS = [("Restaurant", "restaurant"), ("Pizza", "pizza"), ("Take-out", "takeout"), ("To Go", "takeout"),
             ("Butcher", "butcher"), ("Grocery", "grocery"), ("Market", "grocery"), ("Baked", "bakery"),
             ("Bakery", "bakery"), ("Coffee", "cafe"), ("Cafe", "cafe"), ("Ice Cream", "cafe"), ("Breakfast", "cafe"), ("Catering", "caterer")]


def fetch_clk(cache):
    """Text after the tab list: name (twice), type, 'Address :', lines, 'Phone :', 'Website :', 'Kashrus Information :'."""
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(CLK_URL))
    lines = [l.replace("\u200b", "").strip() for l in
             text_of(re.sub(r"(?s)<(nav|header|footer)[^>]*>.*?</\1>", "", f.read_text(errors="replace")))]
    h = lines.index("Establishments Certified Under Cleveland Kosher", 1)
    names = []
    for l in lines[h + 1:]:
        if l in names:
            break
        names.append(l)
    starts = [i for i in range(h + len(names) + 1, len(lines) - 2) if lines[i] in names and lines[i + 2] != "Address :"
              and (lines[i + 3] == "Address :" or lines[i + 2] == "Address :")]
    out = []
    for n, i in enumerate(starts):
        block = lines[i:starts[n + 1] if n + 1 < len(starts) else len(lines)]
        name = block[1] if block[2] != "Address :" and block[3] == "Address :" else block[0]
        typ = block[2] if block[3] == "Address :" else ""
        def between(a, b):
            try:
                j = block.index(a)
                k = block.index(b, j)
                return block[j + 1:k]
            except ValueError:
                return []
        addr = " ".join(between("Address :", "Phone :")).replace(" ,", ",").strip(", ")
        addr = re.sub(r",?\s*(Ohio|OH)\s+(\d{5})", r", OH \2", addr)
        phone = " ".join(between("Phone :", "Website :"))
        site = " ".join(between("Website :", "Kashrus Information :"))
        notes = block[block.index("Kashrus Information :") + 1:] if "Kashrus Information :" in block else []
        text = " ".join(notes)
        pos = {}
        for label, k in CLK_KINDS:          # in the order the type line names them: Unger's is a bakery first
            at = typ.lower().find(label.lower())
            if at >= 0 and (k not in pos or at < pos[k]):
                pos[k] = at
        kinds = sorted(pos, key=pos.get)
        if re.search(r"rehab|long term|hospice|federation|gas station|convenience", typ + " " + name, re.I):
            why = "camp / school / institution"
        elif not re.match(r"\d", addr):
            why = "unclear evidence: no street address (delivery or by order)"
        elif not kinds:
            why = "factory / wholesale"
        elif kinds == ["caterer"]:
            why = "unclear evidence: caterer"
        else:
            why = ""
        md = ("Meat" if re.search(r"\bmeat\b", text, re.I) and not re.search(r"dairy", text, re.I) else
              "Dairy" if re.search(r"\bdairy\b", text, re.I) and not re.search(r"\bmeat\b", text, re.I) else
              "Pareve" if re.search(r"\bpar[e]?ve\b", text, re.I) and not re.search(r"\b(meat|dairy)\b", text, re.I) else "")
        out.append({
            "agency_id": re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"), "url": CLK_URL, "name": name,
            "address": addr, "phone": phone if re.search(r"\d{3}", phone) else "",
            "website": (site if site.startswith("http") else "https://" + site) if "." in site and " " not in site else None,
            "lat": None, "lon": None, "business_type": (why + ": " if why else "") + typ, "kashrus_type": md,
            "food_types": kinds or ["restaurant"], "certificate": None, "kosher_section": False,
            "kosher_tags": [t for t, rx in (("cholov_yisroel", r"(?<!not )cholov yisroel"), ("pas_yisroel", r"(?<!not )pas yisroel"),
                                             ("yoshon", r"\byoshon\b")) if re.search(rx, text, re.I)
                            and not re.search(r"(not|some items are|some) " + rx.split(")")[-1], text, re.I)],
            "details": {"notes": "; ".join(notes)[:400] or None},
        })
    print(f"  clk: {len(out)} listed places", flush=True)
    return out


# ---------- K-COR (Council of Orthodox Rabbis of Greater Detroit, cordetroit.com/k-cor/retail/all, one page) ----------
KCOR_URL = "https://cordetroit.com/k-cor/retail/all/"


def fetch_kcor(cache):
    """Boxes (fbox_<id>): <h3> name (maybe a link to the site), then address / phone / notes lines. No type given:
    the kind comes from the name and notes."""
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(KCOR_URL))
    t = f.read_text(errors="replace")
    out = []
    for fid, b in re.findall(r'<div id="fbox_(\d+)" class="fbox[^"]*">(.*?)(?=<div id="fbox_|$)', t, re.S):
        h = re.search(r"<h3>(.*?)</h3>", b, re.S)
        if not h:
            continue
        name = html.unescape(re.sub(r"<[^>]+>", "", h.group(1))).strip()
        link = re.search(r'<h3>\s*<a[^>]*href="([^"]+)"', b)
        box = re.search(r'<div class="fboxtext">(.*?)</div>', b, re.S)
        lines = text_of(box.group(1)) if box else []
        street = next((l for l in lines if re.match(r"^\d+\s+\w", l) and not re.match(r"^\(?\d{3}\)?[\s–-]", l)), "")
        city = next((l for l in lines if re.search(r",?\s*(MI|Michigan)\b|\b48\d{3}\b", l) and l != street), "")
        phone = next((l for l in lines if re.search(r"\d{3}\s*[–-]\s*\d{4}", l) and l not in (street, city)), "")
        notes = [l for l in lines if l not in (street, city, phone) and "@" not in l and l != "."]
        text = " ".join([name] + notes)
        kinds = [k for k in food_types("", name) if k != "restaurant"]
        if re.search(r"\bbread\b", name, re.I):
            kinds = ["bakery"]
        if re.search(r"slurpee|icee", text, re.I):
            kinds = ["cafe"]
        if re.search(r"department", name, re.I):
            kinds = ["grocery"]
        kinds = kinds or ["restaurant"]
        why = ("unclear evidence: no street address (order by phone or caterer)" if not street else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        out.append({
            "agency_id": fid, "url": KCOR_URL, "name": name,
            "address": ", ".join(p for p in (street, city) if p), "phone": phone.replace("–", "-"),
            "website": link.group(1) if link and "cordetroit" not in link.group(1) else None, "lat": None, "lon": None,
            "business_type": (why + ": " if why else "") + ", ".join(kinds),   # notes stay out: "Bishul" is not a shul
            "kashrus_type": "Dairy" if kinds[0] == "pizza" and re.search(r"cholov yisroel", text, re.I) else
                            ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(rf"\b{w}\b", text, re.I)),
            "food_types": kinds, "certificate": None, "kosher_section": bool(re.search(r"department", name, re.I)),
            "kosher_tags": [t for t, rx in (("cholov_yisroel", r"cholov yisroel"), ("pas_yisroel", r"pas yisroel"),
                                             ("yoshon", r"\byoshon\b")) if re.search(rx, text, re.I)
                            and not (t == "cholov_yisroel" and re.search(r"non[- ]?cholov|not under supervision", text, re.I))],
            "details": {"notes": "; ".join(notes) or None},
        })
    print(f"  kcor: {len(out)} listed places", flush=True)
    return out


# ---------- Houston Kashruth Association (kosherhouston.org/kosher-in-houston, one page by section) ----------
HKA_URL = "https://kosherhouston.org/kosher-in-houston/"
HKA_SECTIONS = {"Uncategorized": None, "Groceries": "grocery", "Restaurants/Dining": "restaurant",
                "Other HKA Certified Institutions": None, "Bakeries": "bakery", "Caterers": "caterer", "Hotels": None,
                "HKA Certified Stores": "grocery"}


def fetch_hka(cache):
    """Sections are <h3>, each place an <h4> followed by <strong>Phone:</strong> / Address / Hours / Website."""
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(HKA_URL))
    t = f.read_text(errors="replace")
    seen = {}
    for part in re.split(r"(?=<h3[^>]*>)", t):
        sec = re.match(r"<h3[^>]*>(.*?)</h3>", part, re.S)
        section = html.unescape(sec.group(1)).strip() if sec else None
        if section not in HKA_SECTIONS:
            continue
        for block in re.split(r"<h4[^>]*>", part)[1:]:
            name = html.unescape(re.sub(r"<[^>]+>", "", re.split(r"</h\d>", block, 1)[0])).strip()
            fields = {}
            for lab, val in re.findall(r"<strong>\s*(Phone|Address|Hours|Website):?\s*</strong>:?(.*?)(?=<strong>|<p>|</p>|$)",
                                       block, re.S):
                fields[lab] = " ".join(l.strip() for l in text_of(val))
            addr = re.sub(r"^Retail location;\s*", "", fields.get("Address", ""))
            addr = re.sub(r"\s+(Bellaire|Houston),?\s+(TX|Texas)", r", \1, \2", addr).strip(", ")
            phone = (re.search(r"\(?\d{3}\)?[\s.-]*\d{3}[\s.-]\d{4}", fields.get("Phone", "")) or [""])[0]
            site = (re.search(r"(https?://\S+|[\w.-]+\.(?:com|org|net)\S*)", fields.get("Website", "")) or [None, None])[1]
            kind = HKA_SECTIONS.get(section)
            guess = [k for k in food_types("", name) if k != "restaurant"]
            kinds = list(dict.fromkeys(([kind] if kind and kind != "restaurant" else []) + guess +
                                       (["restaurant"] if kind == "restaurant" else [])))
            if re.search(r"\b(nut|pecan|coffee)\b", name, re.I) and section == "HKA Certified Stores":
                kinds = []                        # nut / coffee companies: products, not a place to eat or shop for food
            why = ("camp / school / institution" if section in ("Other HKA Certified Institutions", "Hotels") else
                   "factory / wholesale" if not kinds else
                   "unclear evidence: no street address" if not re.match(r"\d", addr) else
                   "unclear evidence: caterer" if kinds == ["caterer"] else "")
            key = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
            if key in seen:                       # Harova: under Groceries and Restaurants
                seen[key]["food_types"] = list(dict.fromkeys(seen[key]["food_types"] + kinds))
                continue
            seen[key] = {
                "agency_id": key, "url": HKA_URL, "name": name, "address": addr, "phone": phone,
                "website": (site if site.startswith("http") else "https://" + site) if site else None,
                "lat": None, "lon": None, "business_type": (why + ": " if why else "") + section,
                "kashrus_type": "", "food_types": kinds or ["restaurant"], "certificate": None,
                "kosher_section": bool(re.search(r"\b(HEB|H-E-B|Kroger|Randalls|Costco)\b", name)),
                "kosher_tags": [], "details": {"hours": fields.get("Hours") or None},
            }
    out = list(seen.values())
    print(f"  hka: {len(out)} listed places", flush=True)
    return out


# ---------- Scroll K (Denver, scrollk.org/kosher-food-establishments, one HTML table) ----------
SCROLLK_URL = "https://scrollk.org/kosher-food-establishments/"
SCROLLK_KINDS = [("Pizz", "pizza"), ("Restaurant", "restaurant"), ("Deli", "deli"), ("Bagel", "bakery"),
                 ("Bakery", "bakery"), ("Ice Cream", "cafe"), ("Smoothie", "cafe"), ("Cider bar", "cafe"),
                 ("Takeout", "takeout"), ("Grocery", "grocery"), ("Catering", "caterer")]


def fetch_scrollk(cache):
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(SCROLLK_URL))
    t = f.read_text(errors="replace")
    table = re.findall(r"<table.*?</table>", t, re.S)[0]
    seen = {}
    for r in re.findall(r"<tr.*?</tr>", table, re.S)[1:]:
        c = [re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", x)).replace("\xa0", " ")).strip()
             for x in re.findall(r"<t[dh][^>]*>(.*?)</t[dh]>", r, re.S)]
        if len(c) < 8 or not c[0]:
            continue
        name, contact, addr, typ, md, cy, py, allc = c[:8]
        addr = re.sub(r"\s*\((?:This location only|[^)]*@[^)]*)\)", "", addr).replace(" C0 ", " CO ").strip()
        addr = re.sub(r"\s+(Denver|Boulder|Aurora|Edgewater),", r", \1,", addr)
        kinds = [k for label, k in SCROLLK_KINDS if label.lower() in typ.lower()]
        kinds = list(dict.fromkeys(kinds))
        phone = (re.search(r"\(?\d{3}\)?\s*\d{3}-\d{4}", contact) or [""])[0]
        site = re.search(r"(https?://\S+|www\.\S+|[a-z0-9-]+\.(?:com|org|net)\b)", contact)
        key = (name, addr)
        if key in seen:   # East Side Kosher Deli: restaurant, takeout and bakery & grocery rows
            m = seen[key]
            m["food_types"] = list(dict.fromkeys(m["food_types"] + kinds))
            m["kashrus_type"] = ", ".join(dict.fromkeys((m["kashrus_type"] + ", " + md).split(", "))).strip(", ")
            continue
        why = ("unclear evidence: no street address (truck, caterer or home bakery)" if not re.search(r"\d", addr) else
               "unclear evidence: caterer" if kinds == ["caterer"] else "factory / wholesale" if not kinds else "")
        section = "department" in typ.lower()
        seen[key] = {
            "agency_id": re.sub(r"[^a-z0-9]+", "-", f"{name} {addr}".lower()).strip("-")[:80], "url": SCROLLK_URL,
            "name": name, "address": addr, "phone": phone,
            "website": (site.group(1) if site.group(1).startswith("http") else "https://" + site.group(1)) if site else None,
            "lat": None, "lon": None, "business_type": (why + ": " if why else "") + typ,
            "kashrus_type": ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(w[:4], md, re.I)) if "Parve" not in md
                            else ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(w[:4] if w != "Pareve" else "Parve", md, re.I)),
            "food_types": kinds or ["restaurant"], "certificate": None, "kosher_section": section,
            "kosher_tags": [t for t, v in (("cholov_yisroel", cy), ("pas_yisroel", py)) if v.lower().startswith("yes")],
            "details": {"all_items_certified": allc or None},
        }
    out = list(seen.values())
    print(f"  scrollk: {len(out)} listed places", flush=True)
    return out


# ---------- Capitol K (Vaad HaRabanim of Greater Washington, vaadgw.org/directory, one page) ----------
GW_URL = "https://vaadgw.org/directory"
GW_KINDS = {"Restaurants": "restaurant", "Bakeries": "bakery", "Caterers": "caterer", "Supermarkets": "grocery"}
STATE_ZIP = re.compile(r"\b([A-Z]{2}|Maryland|Virginia|Delaware|New Jersey)\.?,?\s+\d{5}\b")


def fetch_gw(cache):
    f = cache / "directory.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(GW_URL))
    t = f.read_text(errors="replace")
    out = []
    for b in re.findall(r'<details class="directory-item"(.*?)</details>', t, re.S):
        name = html.unescape(re.search(r"<h2>(.*?)</h2>", b, re.S).group(1)).strip()
        cat = html.unescape(re.search(r'data-category="([^"]+)"', b).group(1))
        para = re.search(r'<div class="paragraph">(.*?)</div>', b, re.S)
        lines = [html.unescape(re.sub(r"<[^>]+>", "", l)).replace("\u200b", "").replace("\xa0", " ").strip()
                 for l in re.split(r"<br\s*/?>|\n", para.group(1) if para else "")]
        lines = [l for l in lines if l]
        street = city = phone = site = ""
        desc, hours = [], []
        for i, l in enumerate(lines):
            low = l.lower()
            if low.startswith(("email", "fax")) or "@" in l:
                continue                                   # no e-mail addresses (often personal)
            if not street and re.match(r"^\d+[A-Za-z]?\b", l) and not re.match(r"^\(?\d{3}\)?[\s.-]\d{3}", l):
                street = l
                if STATE_ZIP.search(l):
                    city = "-"
                continue
            if street and not city and STATE_ZIP.search(l):
                city = l
                continue
            m = re.search(r"\(?\d{3}\)?[\s.-]*\d{3}[\s.-]\d{4}", l)
            if m and not phone and not low.startswith("hours"):
                phone = m.group(0)
                continue
            w = re.search(r"(https?://\S+|www\.\S+)", l)
            if w and not site:
                site = w.group(1) if w.group(1).startswith("http") else "https://" + w.group(1)
                continue
            if low.startswith("hours") or hours:
                hours.append(l)
                continue
            if i == 0 and " - " in l:
                desc.append(l.split(" - ", 1)[1])
            elif i > 0 and not street:
                desc.append(l)
        address = street if city == "-" else ", ".join(p for p in (street, city) if p)
        kind = GW_KINDS.get(cat)
        kinds = [kind] if kind else []
        if kind == "restaurant":
            kinds = [k for k in food_types("", name) if k != "restaurant"] + ["restaurant"]
        text = " ".join(desc)
        why = ("camp / school / institution" if cat.startswith("Hotels") else
               "unclear evidence: no street address (online or delivery)" if not street else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        ktype = ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(rf"\b{w}\b", text, re.I))
        if "non-cholov" in text.lower():
            text = text.lower().replace("non-cholov yisroel", "")
        out.append({
            "agency_id": re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-"), "url": GW_URL, "name": name,
            "address": address, "phone": phone, "website": site or None, "lat": None, "lon": None,
            "business_type": (why + ": " if why else "") + cat, "kashrus_type": ktype,
            "food_types": kinds or ["restaurant"], "certificate": None, "kosher_section": False,
            "kosher_tags": [t for t, rx in (("cholov_yisroel", r"cholov yisroel"), ("pas_yisroel", r"pas yisroel"),
                                             ("yoshon", r"yoshon")) if re.search(rx, text, re.I)],
            "details": {"notes": "; ".join(desc) or None, "hours": " ".join(hours) or None},
        })
    # one shop listed under two headings (Goldberg's: Restaurants and Bakeries): one place, kinds joined
    seen = {}
    for x in out:
        k = (x["name"], x["address"])
        if k in seen:
            m = seen[k]
            m["food_types"] = list(dict.fromkeys(x["food_types"] + m["food_types"]))
            m["kosher_tags"] = list(dict.fromkeys(m["kosher_tags"] + x["kosher_tags"]))
            m["kashrus_type"] = m["kashrus_type"] or x["kashrus_type"]
        else:
            seen[k] = x
    out = list(seen.values())
    print(f"  gw: {len(out)} listed places", flush=True)
    return out


# ---------- Star-K (Baltimore + other states; star-k.org/retail-establishments, one HTML page) ----------
STARK_URL = "https://www.star-k.org/retail-establishments"
STARK_KINDS = [("Pizza Shop", "pizza"), ("Restaurant", "restaurant"), ("Delicatessen", "deli"),
               ("Bakery", "bakery"), ("Cake & Pastry", "bakery"), ("Doughnut Shop", "bakery"), ("Bagel", "bakery"),
               ("Coffee Shop", "cafe"), ("Ice Cream", "cafe"), ("Slurpees", "cafe"), ("Butcher", "butcher"),
               ("Supermarket", "grocery"), ("Concession Stand", "takeout"), ("Take Out", "takeout"), ("Caterer", "caterer")]


def fetch_stark(cache):
    f = cache / "page.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(STARK_URL))
    t = f.read_text(errors="replace")
    out = []
    for aid, b in re.findall(r'<div class="box" id="item-([A-Z0-9]+)">(.*?)(?=<div class="box"|</section|<footer)', t, re.S):
        name = html.unescape(re.sub(r"<[^>]+>", "", re.search(r'<span class="name">(.*?)</span>', b, re.S).group(1))).strip()
        addr = re.search(r'<span class="address">(.*?)</span>', b, re.S)
        addr_lines = [html.unescape(l).strip() for l in re.split(r"<br\s*/?>", addr.group(1)) if l.strip()] if addr else []
        desc = html.unescape((re.search(r'<span class="desc">(.*?)</span>', b, re.S) or [None, ""])[1]).strip()
        middle = b[addr.end():] if addr else b
        middle = middle.split('<span class="desc">')[0]
        lines = [l for l in text_of(middle) if l != "View Letter of Certification"]
        phone = next((l for l in lines if re.fullmatch(r"[\d\s().+-]{7,}", l)), "")
        site = next((l for l in lines if re.match(r"(www\.|https?://)|\w+\.(com|org|net)$", l)), None)
        notes = [l for l in lines if l not in (phone, site)]
        kinds = []
        d2 = re.sub(r"Restaurant/Take Out", "Restaurant", desc)   # one label, not a take-out shop
        d2 = re.sub(r"(^|,\s*)ice(\s*,|$)", r"\1Ice Cream\2", d2)
        for label, kind in STARK_KINDS:
            if label in d2 and kind not in kinds:
                kinds.append(kind)
        if "grocery" in kinds:
            kinds = [k for k in kinds if k not in ("restaurant", "takeout")]
        why = ("camp / school / institution" if "Senior Resident" in desc else
               "factory / wholesale" if not kinds else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        text = " ".join(notes)
        ktype = ", ".join(w for w in ("Meat", "Dairy", "Pareve") if re.search(rf"\b{w}\b", text, re.I))
        symbol = (re.search(r'<div class="icons"><img[^>]*alt="([^"]+)"', b) or [None, "STAR-K"])[1]
        out.append({
            "agency_id": aid, "url": f"https://apiservice.star-k.org/api/Loc/LoadLoc/{aid}", "name": name,
            "address": ", ".join(addr_lines).replace(" USA", "").strip(", "), "phone": phone,
            "website": ("https://" + site.removeprefix("https://").removeprefix("http://")) if site else None,
            "lat": None, "lon": None, "business_type": (why + ": " if why else "") + desc, "kashrus_type": ktype,
            "food_types": kinds or ["restaurant"], "certificate": None,
            "kosher_section": "Select Departments" in desc,
            "kosher_tags": [t for t, rx in (("cholov_yisroel", r"cholov yisroel"), ("pas_yisroel", r"pas yisroel"),
                                             ("yoshon", r"\byoshon\b")) if re.search(rx, text, re.I)
                            and not re.search(r"ask .*" + rx, text, re.I)],
            "details": {"symbol": symbol, "notes": "; ".join(notes) or None},
        })
    # a market's departments are listed one by one ("Market Maven ... Fish Department", "... Bakery Department"):
    # one place per store address, kinds and notes joined
    merged, by_addr = [], {}
    for x in out:
        if x["kosher_section"] and x["address"] in by_addr:
            m = by_addr[x["address"]]
            m["food_types"] = list(dict.fromkeys(m["food_types"] + x["food_types"]))
            m["kosher_tags"] = list(dict.fromkeys(m["kosher_tags"] + x["kosher_tags"]))
            m["business_type"] += "; " + x["business_type"]
            continue
        if x["kosher_section"]:
            x["name"] = re.sub(r"\s*-?\s*BKM Holdings? LLC.*|,\s*\w+ Department$", "", x["name"]).strip()
            by_addr[x["address"]] = x
        merged.append(x)
    out = merged
    print(f"  stark: {len(out)} listed places", flush=True)
    return out


# ---------- Five Towns / Far Rockaway (Vaad Hakashrus of the Five Towns, vaadhakashrus.org) ----------
FT_SITE = "https://vaadhakashrus.org"
FT_BTYPE = {"Restaurant": "restaurant", "Steakhouse": "restaurant", "Sushi": "restaurant", "Chinese Food": "restaurant",
            "Cafe": "cafe", "Coffee Store": "cafe", "Ice Cream": "cafe", "Bagels": "bakery", "Bakery": "bakery",
            "Pizza": "pizza", "Supermarket": "grocery", "Mini Market": "grocery", "Cheese": "grocery",
            "Butcher": "butcher", "Takeout": "takeout", "Caterer": "caterer", "Candy Store": "grocery", "Chocolate": "grocery"}
FT_NOT_FOOD = {"Yeshiva", "Nursing Home", "Memory Care Assisted Living", "Cooking Classes"}
FT_KINDS = {"dairy-eateries": "restaurant", "meat-eateries": "restaurant", "restaurant": "restaurant",
            "steakhouse": "restaurant", "catering": "caterer", "takeout": "takeout", "cafe": "cafe", "butcher": "butcher",
            "bakery": "bakery", "grocery-stores": "grocery", "pizza": "pizza"}


def fetch_ft(cache):
    """WP REST listings (name, categories) + each /listing/<slug>/ page (address, Pas Yisroel, Yoshon, certificate)."""
    items = []
    for page in (1, 2, 3):
        try:
            r = json.loads(http(f"{FT_SITE}/wp-json/wp/v2/listings?per_page=100&page={page}"))
        except urllib.error.HTTPError:
            break
        items += r
        if len(r) < 100:
            break
    out = []
    for i, x in enumerate(items):
        slug = x["slug"]
        f = cache / "pages" / f"{slug}.html"
        if REFETCH or not f.exists():
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(http(x["link"]))
            time.sleep(0.7)
        raw = f.read_text(errors="replace")
        lines = text_of(raw)
        def field(label):
            for j, l in enumerate(lines):
                if l == label and j + 1 < len(lines):
                    return lines[j + 1]
            return ""
        cats = [c.removeprefix("listing_cat-") for c in x["class_list"] if c.startswith("listing_cat-")]
        btype = field("Business Type:")
        btype = "" if btype == "-" else btype
        tokens = [t.strip() for t in btype.split(",") if t.strip()]
        kinds = []
        for k in [FT_BTYPE.get(t) for t in tokens] + [FT_KINDS.get(c) for c in cats]:
            if k and k not in kinds:
                kinds.append(k)
        if "grocery" in kinds:          # a supermarket with a deli / bakery counter is a store, not a restaurant
            kinds = [k for k in kinds if k != "restaurant"]
        name = html.unescape(x["title"]["rendered"]).strip()
        m = re.search(r"google\.com/maps/search/([^\"']+)", raw)
        address = urllib.parse.unquote(m.group(1)).removesuffix(", USA") if m else ""
        ktype = field("Kashrus Type:") if field("Kashrus Type:") not in ("-", "") else \
            ("Meat" if "meat-eateries" in cats or "steakhouse" in cats else "Dairy" if "dairy-eateries" in cats else "")
        tel = re.search(r'href="tel:([^"]+)"', raw)
        cert = re.search(r'href="([^"]+\.pdf)"', raw)
        why = ("camp / school / institution" if FT_NOT_FOOD & set(tokens) else
               "unclear evidence: no food category" if not kinds else
               "unclear evidence: no street address (home business, caterer or delivery)"
               if not re.search(r"\d|\b(street|st|avenue|ave|road|rd|blvd|boulevard|turnpike|tpke|lane)\b", address, re.I) else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        yes = lambda label: field(label).strip().lower() == "yes"
        out.append({
            "agency_id": slug, "url": x["link"], "name": name.title() if name.isupper() else name,
            "address": address, "phone": urllib.parse.unquote(tel.group(1)) if tel else "", "website": None,
            "lat": None, "lon": None,
            "business_type": (why + ": " if why else "") + ", ".join(cats + ([btype] if btype not in ("", "-") else [])),
            "kashrus_type": ktype, "food_types": kinds or ["restaurant"], "certificate": cert.group(1) if cert else None,
            "kosher_section": False,
            "kosher_tags": [t for t, label in (("cholov_yisroel", "Cholov Yisroel:"), ("pas_yisroel", "Pas Yisroel:"),
                                                ("yoshon", "Yoshon:")) if yes(label)],
            "details": {"categories": cats, "updated": x.get("modified", "")[:10]},
        })
        if (i + 1) % 25 == 0:
            print(f"  ft: {i + 1}/{len(items)} listing pages read", flush=True)
    print(f"  ft: {len(out)} listed places", flush=True)
    return out


# ---------- JSOR (Jersey Shore Orthodox Rabbinate: Deal, Long Branch, Oakhurst, Ocean + some Brooklyn) ----------
JSOR_SHEET = ("https://docs.google.com/spreadsheets/d/14fTcMJO6tTH-ajXl6R6qHYijht-Jn-_tBv0N-WaXUvI/gviz/tq"
              "?tqx=out:csv&headers=1")  # the public sheet jsor.org's own directory reads
JSOR_KINDS = [("Sweets & Ice Cream", "cafe"), ("Cafe / Bakery", "cafe"), ("Cafe / Bakery", "bakery"),
              ("Family Dining", "restaurant"), ("Fine Dining", "restaurant"), ("Sushi", "restaurant"),
              ("Butcher / Grocery", "butcher"), ("Butcher / Grocery", "grocery"), ("Caterers", "caterer")]


def fetch_jsor(cache):
    f = cache / "sheet.csv"
    if REFETCH or not f.exists():
        f.write_bytes(http(JSOR_SHEET))
    out = []
    for x in csv.DictReader(io.StringIO(f.read_text(encoding="utf-8"))):
        name = x["Name"].strip()
        if not name:
            continue
        cat, typ, street, town = x["Category"], x["Type"].strip(), x["Street"].strip(), x["Town"].strip()
        kinds = []
        for label, kind in JSOR_KINDS:
            if label in cat and kind not in kinds:
                kinds.append(kind)
        try:
            lat, lon = float(x["Latitude"]), float(x["Longitude"])
        except ValueError:
            lat = lon = None
        # products sold elsewhere, camps / schools, and home kitchens / trucks with no address are not places to go to
        why = ("factory / wholesale" if "Wholesale" in cat and not set(kinds) - {"caterer"} else
               "camp / school / institution" if "Community" in cat else
               "unclear evidence: no street address (home kitchen, truck or delivery)" if not street else "")
        if not why and kinds == ["caterer"]:
            why = "unclear evidence: caterer"
        yes = lambda col: x.get(col, "").strip().lower() == "yes"
        ktype = {"Meat": "Meat", "Dairy": "Dairy", "Cheese": "Dairy", "Parve": "Pareve", "Dairy, Meat, Parve": "Meat, Dairy"}.get(typ, "")
        site = x.get("Website / Instagram", "").strip()
        notes = [n for n in (x["Note"].strip() if not re.match(r"^\(?\d{3}", x["Note"].strip()) else "",
                             "Seasonal (summer)" if yes("Seasonal") else "", "Mehadrin" if yes("מהדרין") else "",
                             "Bet Yosef" if yes("Bet Yosef") else "") if n]
        out.append({
            # one name can be several branches (Coney Waffle x3): the street keeps them apart
            "agency_id": re.sub(r"[^a-z0-9]+", "-", f"{name} {street}".lower()).strip("-"), "url": "https://www.jsor.org/",
            "name": name,
            "address": ", ".join(p for p in (street, town if "," in town else (f"{town}, NJ" if town else "")) if p),
            "phone": x["Phone"].strip(), "website": site if site.startswith("http") else None,
            "lat": lat if x["Location check"].strip() == "OK" else None,
            "lon": lon if x["Location check"].strip() == "OK" else None,
            "business_type": (why + ": " if why else "") + cat, "kashrus_type": ktype,
            "food_types": kinds or ["restaurant"], "certificate": x["Certificate Link"].strip() or None,
            # a JSOR counter inside a regular supermarket ("Kosher Experience @ ShopRite of Neptune")
            "kosher_section": bool(re.search(r"@\s*(shoprite|stop\s*&\s*shop|acme|wegmans|whole foods)", name, re.I)),
            "kosher_tags": [t for t, col in (("cholov_yisroel", "Halav Yisrael"), ("pas_yisroel", "Pat Yisrael"),
                                              ("yoshon", "Yashan")) if yes(col)],
            "details": {"category": cat, "notes": "; ".join(notes) or None},
        })
    print(f"  jsor: {len(out)} listed places", flush=True)
    return out


QV_SITE = "https://queensvaad.org"
# their establishment types -> our food kinds; Meat / Dairy / Pareve are the kitchen's kashrus, not a kind of place
QV_KINDS = {"bakery": "bakery", "butcher": "butcher", "cafe": "cafe", "catering": "caterer", "confectionary": "grocery",
            "fish": "grocery", "grocery": "grocery", "ice-cream": "cafe", "icecream": "cafe", "bar": "cafe", "japanese": "restaurant", "juice-bar": "cafe",
            "pizza": "pizza", "supermarket": "grocery", "sushi": "restaurant", "take-out": "takeout"}
QV_NOT_FOOD = {"assisted-living", "nursing-homes", "misc"}


def fetch_qv(cache):
    """One page with a card per place: name, pin, types, area, address (in a Google Maps link) and Cholov / Pas Yisroel."""
    f = cache / "list.html"
    if REFETCH or not f.exists():
        f.write_bytes(http(f"{QV_SITE}/kashrus/certified-establishments/"))
    raw = f.read_text(errors="replace")
    out, seen = [], set()
    for card in re.split(r'(?=<div class="np-map-card")', raw)[1:]:
        a = dict(re.findall(r'data-([a-z-]+)="([^"]*)"', card[:1200]))
        if a.get("status") != "publish" or a["permalink"] in seen:
            continue                                   # each card is on the page twice (map and list)
        seen.add(a["permalink"])
        name = html.unescape(a["title"]).strip()
        types = [t for t in a.get("type", "").split(",") if t]
        kinds = list(dict.fromkeys(QV_KINDS[t] for t in types if t in QV_KINDS))
        if re.search(r"\brestaurant\b", name, re.I) and "restaurant" not in kinds:
            kinds.insert(0, "restaurant")
        if not kinds and set(types) & {"meat", "dairy", "pareve"}:
            kinds = ["restaurant"]
        if "grocery" in kinds:
            kinds = [k for k in kinds if k != "restaurant"]
        m = re.search(r'google\.com/maps\?q=([^"&]+)', card)
        address = urllib.parse.unquote_plus(html.unescape(m.group(1))).removesuffix(", USA") if m else ""
        ktype = ", ".join(t.title() for t in types if t in ("meat", "dairy", "pareve"))
        why = ("assisted living / nursing home / misc" if set(types) & QV_NOT_FOOD else
               "a department inside another store" if re.search(r"\(located in ", name, re.I) else
               "unclear evidence: event hall" if "events" in types and (not kinds or re.search(
                   r"palace|\bhall\b|events|center|palazzo", name, re.I)) else
               "unclear evidence: no food category" if not kinds else
               "unclear evidence: caterer" if kinds == ["caterer"] else "")
        extra = a.get("additional", "").split(",")
        out.append({
            "agency_id": a["permalink"].rstrip("/").rsplit("/", 1)[-1], "url": a["permalink"], "name": name,
            "address": address, "phone": "", "website": None,
            "lat": float(a["lat"]) if a.get("lat") else None, "lon": float(a["lng"]) if a.get("lng") else None,
            "business_type": (why + ": " if why else "") + ", ".join(types),
            "kashrus_type": ktype, "food_types": kinds or ["restaurant"], "certificate": None, "kosher_section": False,
            "kosher_tags": [t for t, k in (("cholov_yisroel", "cholov-yisroel"), ("pas_yisroel", "pas-yisroel"),
                                           ("yoshon", "yoshon")) if k in extra],
            "details": {"types": types, "area": a.get("area"), "also": [x for x in extra if x] or None},
        })
    names = collections.Counter(x["name"] for x in out)          # branches: "Meat Maven (Roslyn)", "Meat Maven (Great Neck)"
    for x in out:
        if names[x["name"]] > 1 and x["address"].count(",") >= 2:
            x["name"] += f" ({x['address'].split(',')[1].strip()})"
    print(f"  qv: {len(out)} listed places", flush=True)
    return out


def fetch_curated(city):
    """data/curated/<city>.json: places checked by hand / by a research agent, each with evidence URLs and a confidence."""
    d = json.loads((CURATED_DIR / f"{city}.json").read_text())
    short = {h["name"]: h.get("short_name") or h["name"] for h in d.get("hechshers", [])}
    out, used = [], set()
    for x in d["places"]:
        ev = x.get("evidence") or []
        # branches share a name ("Fonzie Burger (Ghetto)", "(Via Catanzaro)"): the first keeps the plain id, the next
        # ones add their street, so they stay separate places instead of overwriting one another
        aid = f"{city}:{norm_name(x['name'])[:40]}"
        if aid in used:
            aid += ":" + norm_name(x.get("address") or x["name"])[:24]
        used.add(aid)
        best = next((e for e in ev if e.get("kind") in ("agency", "certificate", "own_site")), ev[0] if ev else {})
        cert = next((e["url"] for e in ev if e.get("kind") == "certificate"), None)
        out.append({
            "agency_id": aid, "url": best.get("url"), "name": x["name"],
            "address": x.get("address") or "", "phone": x.get("phone") or "", "website": x.get("website"),
            "lat": x.get("lat"), "lon": x.get("lon"),
            "business_type": ", ".join(x.get("food_types") or []), "kashrus_type": "",
            "meat_dairy": x.get("meat_dairy"), "food_types": x.get("food_types") or None,
            "kosher_tags": x.get("kosher_tags") or [], "kosher_section": "kosher_section" in (x.get("kosher_tags") or []),
            "certificate": cert, "hechsher_name": x.get("hechsher"), "confidence": x.get("confidence", "unclear"),
            "details": {"hechsher": x.get("hechsher"), "hechsher_short": short.get(x.get("hechsher")),
                        "confidence": x.get("confidence"), "mehadrin": x.get("mehadrin"), "notes": x.get("notes"),
                        "checked": d.get("checked"), "evidence": ev},
        })
    return out, d


AGENCIES = {
    # hechsher_name: name in the hechshers table. area: lat/lon box the agency covers (for "no longer listed").
    "mk": {"fetch": fetch_mk, "withdrawn": withdrawn_mk, "label": "MK (Montreal Kosher)", "hechsher_name": "Montreal Kosher (Va'ad Ha'ir)",
           "area": (45.30, 45.80, -74.10, -73.35), "geocode_hint": "Montreal, Quebec, Canada"},
    "crc": {"fetch": fetch_crc, "label": "cRc (Chicago Rabbinical Council)", "hechsher_name": "Chicago Rabbinical Council",
            "area": (36.0, 49.5, -97.0, -80.0), "geocode_hint": "Illinois, USA"},  # Chicago + the Midwest
    "mbd": {"fetch": fetch_mbd, "label": "MBD (Manchester Beth Din)", "hechsher_name": "Manchester Beth Din",
            "area": (49.8, 58.8, -8.2, 1.8), "geocode_hint": "Manchester, United Kingdom"},
    "rcbc": {"fetch": fetch_rcbc, "label": "RCBC (Rabbinical Council of Bergen County)",
             "hechsher_name": "Rabbinical Council of Bergen County", "area": (40.70, 41.20, -74.35, -73.85),
             "geocode_hint": "Bergen County, New Jersey, USA"},   # Bergen County, NJ
    "kmd": {"fetch": fetch_kmd, "label": "KMD (Kosher Maguen David, Mexico)", "hechsher_name": "Kosher Maguen David (KMD)",
            "area": (14.5, 32.8, -118.5, -86.5), "geocode_hint": "México"},   # all of Mexico (mostly CDMX / Edo. Méx.)
    "rcc": {"fetch": fetch_rcc, "label": "RCC (Rabbinical Council of California)", "hechsher_name": "Rabbinical Council of California",
            "area": (32.4, 36.5, -121.0, -114.0), "geocode_hint": "California, USA"},   # Southern California
    "bdp": {"fetch": fetch_bdp, "label": "Beth Din de Paris (Consistoire)", "hechsher_name": "Beth Din de Paris",
            "hechshers": {BDP_REGIONAL: "Consistoire"}, "region": "France",
            "area": (41.0, 51.5, -5.5, 10.0), "geocode_hint": "France"},   # mainland France (DOM-TOM left out)
    "klbd": {"fetch": fetch_klbd, "label": "KLBD (London Beth Din)", "hechsher_name": "London Beth Din",
             "area": (49.8, 58.8, -8.2, 1.8), "geocode_hint": "United Kingdom"},
    "ksr": {"fetch": fetch_ksr, "label": "KSR (Grand Rabbinat du Québec)",
            "hechsher_name": "Kashrut Supervision du Rabbinat (Grand Rabbinat du Québec)",
            "area": (44.95, 46.10, -74.60, -71.40), "geocode_hint": "Quebec, Canada"},  # Montreal + Sherbrooke/Magog
    "cor": {"fetch": fetch_cor, "label": "COR (Kashruth Council of Canada)", "hechsher_name": "Kashruth Council of Canada",
            "area": (41.5, 62.0, -141.0, -52.0), "geocode_hint": "Toronto, Ontario, Canada"},  # all of Canada
    "orb": {"fetch": fetch_orb, "label": "ORB (Orthodox Rabbinical Board)",
            "hechsher_name": "Orthodox Rabbinical Board (Broward & Palm Beach)",
            "area": (24.4, 31.1, -87.7, -79.8), "geocode_hint": "Florida, USA"},  # Florida
    "chk": {"fetch": fetch_chk, "label": "CHK (Crown Heights Kashrus)", "hechsher_name": "Crown Heights Kashrus (CHK)",
            "area": (40.0, 41.6, -75.8, -73.0), "geocode_hint": "Brooklyn, New York, USA"},   # Crown Heights + NJ / upstate
    "ck": {"fetch": fetch_ck, "label": "Cincinnati Kosher (CK)", "hechsher_name": "Cincinnati Kosher (Central Kosher)",
           "area": (38.8, 40.0, -84.9, -83.9), "geocode_hint": "Cincinnati, Ohio, USA"},   # + Dayton, Newport KY
    "clk": {"fetch": fetch_clk, "label": "Cleveland Kosher", "hechsher_name": "Cleveland Kosher",
            "area": (41.2, 41.8, -82.0, -81.2), "geocode_hint": "Cleveland, Ohio, USA"},
    "kcor": {"fetch": fetch_kcor, "label": "K-COR (Council of Orthodox Rabbis of Greater Detroit)",
             "hechsher_name": "Council of Orthodox Rabbis of Greater Detroit (K-COR)", "area": (42.0, 43.0, -83.8, -82.8),
             "geocode_hint": "Oak Park, Michigan, USA"},
    "hka": {"fetch": fetch_hka, "label": "Houston Kashruth Association", "hechsher_name": "Houston Kashruth Association (HKA)",
            "area": (29.3, 30.3, -96.0, -94.9), "geocode_hint": "Houston, Texas, USA"},
    "scrollk": {"fetch": fetch_scrollk, "label": "Scroll K (Vaad Hakashrus of Denver)",
                "hechsher_name": "Scroll K (Vaad Hakashrus of Denver)", "area": (39.3, 40.3, -105.5, -104.5),
                "geocode_hint": "Denver, Colorado, USA"},
    "gw": {"fetch": fetch_gw, "label": "Capitol K (Vaad HaRabanim of Greater Washington)",
           "hechsher_name": "Capitol K (Vaad HaRabanim of Greater Washington)", "area": (38.2, 39.7, -77.8, -76.3),
           "geocode_hint": "Silver Spring, Maryland, USA"},   # DC, Silver Spring, Rockville, Baltimore-Washington
    "stark": {"fetch": fetch_stark, "label": "STAR-K", "hechsher_name": "Star-K",
              "area": (24.0, 50.0, -125.0, -66.0), "geocode_hint": "USA"},   # Baltimore mostly, plus other states
    "ft": {"fetch": fetch_ft, "label": "Vaad Hakashrus of the Five Towns & Far Rockaway",
           "hechsher_name": "Vaad Hakashrus of the Five Towns", "area": (40.55, 40.70, -73.85, -73.60),
           "geocode_hint": "Lawrence, New York, USA"},
    "jsor": {"fetch": fetch_jsor, "label": "JSOR (Jersey Shore Orthodox Rabbinate)",
             "hechsher_name": "Jersey Shore Orthodox Rabbinate", "area": (40.0, 40.9, -74.4, -73.7),
             "geocode_hint": "Monmouth County, New Jersey, USA"},   # the Shore + its Brooklyn / Manhattan places
    "qv": {"fetch": fetch_qv, "label": "Vaad Harabonim of Queens", "hechsher_name": "Vaad Harabonim of Queens",
           "area": (40.55, 41.00, -74.15, -73.05), "geocode_hint": "Queens, New York, USA"},  # + Great Neck, W. Hempstead
    "km": {"fetch": fetch_km, "label": "Kosher Miami", "hechsher_name": "Kosher Miami (Vaad HaKashrus of Miami-Dade)",
           "area": (24.4, 31.1, -87.7, -79.8), "geocode_hint": "Florida, USA"},
}

# ---------- mapping ----------
# by business type: not a place a traveler walks into to eat or shop
SKIP = re.compile(r"^unclear evidence|^university|^skipped heading|^factory / wholesale|hospital|nursing|rehab|\bhomes?\b|shul|synagogue|party planner|reception hall|hotel|venue|school|camp|residence|manufacturer|passover|cafeteria|department inside", re.I)
KINDS = [  # first hit wins for the main kind; all hits are kept
    (r"pizz", "pizza"), (r"restaurant|resto|bistro|grill|sushi bar|steakhouse|dining|cuisine", "restaurant"),
    (r"take ?-?out|takeaway|ready.?made|sushi|fast.?food|chicken|shawarma|burger|salad", "takeout"),
    (r"cafe|café|coffee|espresso|ice cream|gelat|italian ice|yogurt|scoops?\b|\bpops\b|juice|smoothie|acai|açaí", "cafe"), (r"\bdeli\b", "deli"),
    (r"bak|boulang|p[aâ]tiss|cake|chocolat|cand|sweets|confectio|gift|bagel", "bakery"),
    (r"butcher|boucher|meat market", "butcher"),
    (r"cater|traiteur|reception|hall|banquet|event", "caterer"),
    (r"grocer|[ée]picerie|supermarket|fish (store|market|counter)|poisson|counter", "grocery"),
]


def food_types(btype, name=""):
    """Kinds in the order the agency wrote them (the first one is the pin); the name helps when the type is blank."""
    hits = {}
    for text in (btype, name) if btype.strip() else (name,):
        for rx, kind in KINDS:
            m = re.search(rx, text, re.I)
            if m and kind not in hits:
                hits[kind] = m.start() + (1000 if text is name else 0)
        if hits: break
    return sorted(hits, key=hits.get) or ["restaurant"]


def meat_dairy(ktype):
    k = {w.strip().lower() for w in re.split(r"[,/&]| and ", ktype) if w.strip()}
    meat, dairy = "meat" in k, "dairy" in k
    if meat and dairy: return "mixed"
    if meat: return "meat"
    if dairy: return "dairy"
    if "pareve" in k or "parve" in k: return "pareve"
    if "fish" in k: return "fish"
    return None


def digits(phone):
    d = re.sub(r"\D", "", phone or "")
    return d[-10:] if len(d) >= 10 else ""


def norm_name(s):
    s = re.sub(r"@.*|\(.*?\)", "", (s or "").lower())
    return re.sub(r"[^a-z0-9א-ת]", "", s.replace("&", "and"))


GENERIC = re.compile(r"\b(kosher|koscher|koszer|kóser|cacher|glatt|orthodox|restaurant|restaurante|koscheres|"
                     r"supermarkt|supermarket|market|markt|shop|store|the|and|at|inc|llc|ltd|co|dba|company|catering|caterers)\b", re.I)


def alike(a, b):
    """name similarity without the generic words ("Kosher Market" is not "Kosher MeatUp"; "Hanna" is
    "Hanna Orthodox Kosher Restaurant")"""
    ca, cb = norm_name(GENERIC.sub(" ", a or "")), norm_name(GENERIC.sub(" ", b or ""))
    if not ca and not cb: ca, cb = norm_name(a), norm_name(b)
    elif not ca or not cb: return 0.0          # only one is all generic words
    # same words in another order ("Chalavi at Main Pizza" / "Main Pizza Chalavi") or one name inside the other
    # ("Great Chicago Catering" / "Great Chicago Food & Beverage Company"): share of the shorter name's words
    wa, wb = ({w for w in re.findall(r"[a-z0-9א-ת]+", GENERIC.sub(" ", n.lower())) if len(w) > 1} for n in (a, b))
    overlap = len(wa & wb) / min(len(wa), len(wb)) if min(len(wa), len(wb)) >= 2 else 0
    return max(SequenceMatcher(None, ca, cb).ratio(), overlap)


def meters(a, b, c, d):
    dl, dn = math.radians(c - a), math.radians(d - b)
    h = math.sin(dl / 2) ** 2 + math.cos(math.radians(a)) * math.cos(math.radians(c)) * math.sin(dn / 2) ** 2
    return 6371000 * 2 * math.asin(math.sqrt(h))


GEOCACHE_FILE = Path.home() / ".cache" / "mikva-certifiers" / "geocode.json"
GEOCACHE = json.loads(GEOCACHE_FILE.read_text()) if GEOCACHE_FILE.exists() else {}


def census(address):
    """US Census Bureau geocoder (free, no key): exact house numbers, where Photon often gives only the street
    ("8670 W. Pico Blvd." -> a point 10 km away). US addresses only."""
    key = "census:" + address
    if key in GEOCACHE: return tuple(GEOCACHE[key]) if GEOCACHE[key] else (None, None)
    try:
        r = json.loads(http("https://geocoding.geo.census.gov/geocoder/locations/onelineaddress?" + urllib.parse.urlencode(
            {"address": address, "benchmark": "Public_AR_Current", "format": "json"})))["result"]["addressMatches"]
        ll = (r[0]["coordinates"]["y"], r[0]["coordinates"]["x"]) if r else None
    except Exception:
        return None, None                       # not cached: try again next run
    GEOCACHE[key] = ll; GEOCACHE_FILE.write_text(json.dumps(GEOCACHE))
    time.sleep(0.5)
    return ll or (None, None)


US_ADDR = re.compile(r",\s*(A[LKZR]|C[AOT]|D[EC]|FL|GA|HI|I[DLNA]|K[SY]|LA|M[EDAINSOT]|N[EVHJMYCD]|O[HKR]|PA|RI|S[CD]|"
                     r"T[NX]|UT|V[TA]|W[AVIY]|Florida|California|Illinois|New York|New Jersey)\b\.?(\s+\d{5})?", re.I)


def geocode(address, hint):
    """Census for US addresses, else (or if it finds nothing) Photon (OSM). Cached, so re-runs ask only for new addresses."""
    if hint == "México": return geocode_mx(mx_address(address))
    if US_ADDR.search(address) or "USA" in hint:
        one = re.sub(r",?\s*(suite|ste\.?|apt\.?|unit|bldg\.?|#)\s*[\w&-]+", "", address.split(" / ")[0], flags=re.I)
        lat, lon = census(one if US_ADDR.search(one) else f"{one}, {hint.replace(', USA', '')}")
        if lat is not None: return lat, lon
    words = set(re.findall(r"[a-z]+", address.lower()))
    # an address that already names its state/province is asked as is (Photon finds nothing for "..., NJ 07603, Bergen County, ...")
    q = address if words & {"quebec", "qc", "fl", "florida", "on", "ontario"} or US_ADDR.search(address) else f"{address}, {hint}"
    if q in GEOCACHE:
        return tuple(GEOCACHE[q])
    # then the same without suite / unit / building parts, and the first of two addresses
    plain = re.sub(r",?\s*(suite|ste\.?|apt\.?|unit|bldg\.?|bay|#)\s*[\w&-]+", "", q.split(" / ")[0], flags=re.I)
    plain = re.sub(r"\(.*?\)|\.\s*$", "", plain).strip(" ,.")
    for attempt in dict.fromkeys((q, plain)):
        try:
            r = json.loads(http("https://photon.komoot.io/api/?" + urllib.parse.urlencode({"q": attempt, "limit": 1})))
            lon, lat = r["features"][0]["geometry"]["coordinates"]
        except Exception:
            lat = lon = None
        time.sleep(1)
        if lat is not None:
            GEOCACHE[q] = (lat, lon)
            GEOCACHE_FILE.write_text(json.dumps(GEOCACHE))
            return lat, lon
    return None, None


# ---------- database ----------
def db(path, method="GET", body=None, prefer=None):
    h = {**HDR, **({"Prefer": prefer} if prefer else {})}
    try:
        raw = http(f"{SB}/rest/v1/{path}", data=json.dumps(body).encode() if body is not None else None,
                   headers=h, method=method, timeout=120)
        return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"{method} {path.split('?')[0]} -> {e.code}: {e.read().decode()[:400]}")


def has_place_sources():
    try:
        db("place_sources?select=id&limit=1"); return True
    except RuntimeError:
        return False


def main():
    arg = next((a for a in ARGS if not a.startswith("--")), None)
    curated = arg.split(":", 1)[1] if arg and arg.startswith("curated:") else None
    if not curated and arg not in AGENCIES:
        sys.exit(f"usage: import-certifier.py {{{'|'.join(AGENCIES)}|curated:<city>}} [--dry-run] [--refetch]")
    agency = "curated" if curated else arg          # places.source / place_sources.source
    cache = Path.home() / ".cache" / "mikva-certifiers" / (f"curated-{curated}" if curated else agency)
    cache.mkdir(parents=True, exist_ok=True)
    hechsher_ids = {}                                 # name -> id, created when a researched list names a new one
    if curated:
        listed, d = fetch_curated(curated)
        for h in d.get("hechshers", []):
            row = db(f"hechshers?select=id&name=eq.{urllib.parse.quote(h['name'])}")
            if not row and not DRY:
                row = db("hechshers", "POST", [{"name": h["name"], "short_name": h.get("short_name"),
                                                "region": d["city"], "sort": 70}], "return=representation")
            hechsher_ids[h["name"]] = row[0]["id"] if row else None
        lat, lon = geocode(f"{d['city']}, {d['country']}", "")
        A = {"label": f"Researched list: {d['city']}",   # "area": [s, n, w, e] in the file for a list wider than one city
             "area": tuple(d["area"]) if d.get("area") else (lat - 0.35, lat + 0.35, lon - 0.5, lon + 0.5),
             "geocode_hint": "México" if d["country"] == "Mexico" else f"{d['city']}, {d['country']}"}
        hid, withdrawn = None, []
        for x in listed:
            if x["confidence"] == "unclear":
                x["business_type"] = "unclear evidence: " + x["business_type"]
        report_extra = d.get("not_kosher_or_closed", [])
    else:
        A = AGENCIES[agency]
        listed = A["fetch"](cache)
        withdrawn = A["withdrawn"]() if A.get("withdrawn") else []
        hid = db(f"hechshers?select=id&name=eq.{urllib.parse.quote(A['hechsher_name'])}")
        if not hid: sys.exit(f"hechsher {A['hechsher_name']!r} not in the hechshers table")
        hid = hid[0]["id"]
        for name, short in A.get("hechshers", {}).items():
            row = db(f"hechshers?select=id&name=eq.{urllib.parse.quote(name)}")
            if not row and not DRY:
                row = db("hechshers", "POST", [{"name": name, "short_name": short, "region": A.get("region"), "sort": 70}],
                         "return=representation")
            hechsher_ids[name] = row[0]["id"] if row else None
        report_extra = []
    (cache / "listed.json").write_text(json.dumps(listed, ensure_ascii=False, indent=1))
    s, n, w, e = A["area"]
    ours = db(f"places?select=id,name_en,address,phone,latitude,longitude,source,external_id,food_types,meat_dairy,"
              f"hechsher_ids,kosher_tags,website&category=eq.food&latitude=gte.{s}&latitude=lte.{n}"
              f"&longitude=gte.{w}&longitude=lte.{e}")
    by_phone = {}
    for p in ours:
        if digits(p["phone"]): by_phone.setdefault(digits(p["phone"]), []).append(p)
    sources_ok = has_place_sources()

    report = {"added": [], "updated": [], "skipped": [], "gone": [], "unsure": [], "withdrawn": []}
    seen_ids = set()
    taken = set()                                   # our places already matched in this run
    # best name match first, so "Hummus Elite" claims our Hummus Elite before "Pressed Elite" (same phone) can
    listed.sort(key=lambda x: -max([alike(p["name_en"], x["name"]) for p in by_phone.get(digits(x["phone"]), [])] or [0]))
    listed_ids = {x["agency_id"] for x in listed}
    def owned_by_other(p, x):   # a place from this list that is another listed branch's (Kosher Cakes 50 m apart)
        return p["source"] == agency and p["external_id"] in listed_ids and p["external_id"] != x["agency_id"]
    for x in listed:
        if SKIP.search(x["business_type"]):
            report["skipped"].append(x); continue
        if any(norm_name(w) and norm_name(w) in norm_name(x["name"]) for w in withdrawn):
            report["withdrawn"].append(x); continue
        if x["lat"] is None:
            if x["address"]: x["lat"], x["lon"] = geocode(x["address"], A["geocode_hint"])
        # match: same external id > same phone + similar name > within 150 m + similar name
        match, why = None, ""
        for p in ours:
            if p["source"] == agency and p["external_id"] == x["agency_id"] and p["id"] not in taken:
                match, why = p, "already from this list"
        if not match:
            for p in by_phone.get(digits(x["phone"]), []):
                if p["id"] in taken or owned_by_other(p, x): continue   # two listed businesses sharing a phone
                # branches of a chain share one phone number: same phone + far apart is another branch
                if x["lat"] and meters(x["lat"], x["lon"], p["latitude"], p["longitude"]) > 1000: continue
                if alike(p["name_en"], x["name"]) > 0.5 or \
                   (x["lat"] and meters(x["lat"], x["lon"], p["latitude"], p["longitude"]) < 150):
                    match, why = p, "same phone"
        if not match and x["lat"]:
            near = [(alike(p["name_en"], x["name"]), p) for p in ours
                    if p["id"] not in taken and not owned_by_other(p, x)
                    and meters(x["lat"], x["lon"], p["latitude"], p["longitude"]) < 150]
            near.sort(key=lambda t: -t[0])
            close = near and meters(x["lat"], x["lon"], near[0][1]["latitude"], near[0][1]["longitude"]) < 40
            if near and (near[0][0] >= 0.75 or close and near[0][0] >= 0.6):
                match, why = near[0][1], f"same spot, name {near[0][0]:.0%} alike"
            elif near and near[0][0] >= 0.45:
                report["unsure"].append({"listed": x, "ours": near[0][1], "score": near[0][0]})
        if not x["lat"]:
            report["skipped"].append({**x, "why": "could not geocode the address" if x["address"] else "no address on the agency page"}); continue
        if not (s <= x["lat"] <= n and w <= x["lon"] <= e):
            report["skipped"].append({**x, "why": f"located outside the agency's area ({x['lat']:.3f},{x['lon']:.3f})"}); continue

        # an agency adapter may give food_types / kosher_tags / kosher_section itself (COR does)
        ft = x.get("food_types") or food_types(x["business_type"], x["name"])
        section = x.get("kosher_section", "@" in x["name"] or "counter" in x["business_type"].lower())
        tags = x.get("kosher_tags") or []
        place_hid = hechsher_ids.get(x.get("hechsher_name")) or (None if curated else hid)
        verified = x.get("confidence", "confirmed") == "confirmed"   # researched "likely" places: listed, not verified
        md = x.get("meat_dairy") or meat_dairy(x["kashrus_type"]) or meat_dairy(" , ".join(re.findall(r"\b(meat|dairy|parve|pareve|fish)\b", (x["business_type"] + " " + x["name"]).lower())))
        if match:
            seen_ids.add(match["id"])
            patch = {"hechsher_ids": sorted(set(match["hechsher_ids"] or []) | ({place_hid} if place_hid else set())),
                     "status": "approved", "is_operational": True}
            if verified: patch["last_verified_at"] = NOW
            if md and not match["meat_dairy"]: patch["meat_dairy"] = md
            # same phone + same spot + not one word in common: the business was renamed, take the agency's name
            words = lambda n: {w for w in re.findall(r"[a-z0-9א-ת]{2,}", GENERIC.sub(" ", n.lower()))}
            if why == "same phone" and not words(match["name_en"]) & words(x["name"]) and alike(match["name_en"], x["name"]) < 0.5:
                patch["name_en"] = x["name"]
            if not match["phone"] and x["phone"]: patch["phone"] = x["phone"]
            have = match["kosher_tags"] or []
            new_tags = have + [t for t in tags if t not in have]
            # a store the agency certifies as a whole is a kosher store, not a regular store with a kosher section
            if "kosher_section" in have and not section:
                new_tags = [t for t in new_tags if t != "kosher_section"]
                patch["food_types"] = ft
            if new_tags != have: patch["kosher_tags"] = new_tags
            if not DRY: db(f"places?id=eq.{match['id']}", "PATCH", patch, "return=minimal")
            report["updated"].append({"listed": x, "ours": match, "why": why, "patch": patch})
            place_id = match["id"]; taken.add(place_id)
        else:
            row = {"category": "food", "status": "approved", "source": agency, "external_id": x["agency_id"],
                   "name_en": x["name"], "address": x["address"], "phone": x["phone"] or None, "website": x["website"],
                   "latitude": round(x["lat"], 7), "longitude": round(x["lon"], 7),
                   "food_types": ft, "meat_dairy": md, "kosher_tags": tags + (["kosher_section"] if section else []),
                   "hechsher_ids": [place_hid] if place_hid else [],
                   "last_verified_at": NOW if verified else None, "is_operational": True}
            place_id = None
            if not DRY:
                r = db("places?on_conflict=source,external_id", "POST", [row],
                       "resolution=merge-duplicates,return=representation")
                place_id = r[0]["id"]
            report["added"].append({"listed": x, "row": row})
        if sources_ok and place_id and not DRY:
            db("place_sources?on_conflict=place_id,source", "POST", [{
                "place_id": place_id, "source": agency, "external_id": x["agency_id"], "url": x["url"],
                "certificate_url": x["certificate"], "seen_at": NOW,
                "details": {"business_type": x["business_type"], "kashrus_type": x["kashrus_type"], **x.get("details", {})}}],
               "resolution=merge-duplicates,return=minimal")

    added_ids = {a["row"]["external_id"] for a in report["added"]}
    for p in ours:
        mine = (p["source"] == "curated" and (p["external_id"] or "").startswith(f"{curated}:")) if curated \
            else hid in (p["hechsher_ids"] or [])
        if mine and p["id"] not in seen_ids and not (p["source"] == agency and p["external_id"] in added_ids):
            report["gone"].append(p)
    # research says "not kosher / closed": do we show any of them? (reported only, never changed here)
    report["contradicted"] = []
    flagged = set()
    for c in report_extra:
        for p in ours:
            if p["id"] not in flagged and p["id"] not in seen_ids and alike(p["name_en"], c["name"]) >= 0.75:
                flagged.add(p["id"]); report["contradicted"].append({"ours": p, "research": c})
    report["not_kosher"] = report_extra

    write_report(cache.name, A, listed, report, sources_ok)


def write_report(agency, A, listed, r, sources_ok):
    day = NOW[:10]
    L = [f"# {A['label']} check, {day}{' (dry run, nothing saved)' if DRY else ''}", "",
         f"Listed by the agency: {len(listed)}. Added: {len(r['added'])}. Updated: {len(r['updated'])}. "
         f"Skipped: {len(r['skipped'])}. Possibly the same place (check by hand): {len(r['unsure'])}. "
         f"Shown with this hechsher but no longer listed: {len(r['gone'])}.", ""]
    if not sources_ok:
        L += ["**place_sources table missing**: the agency link and certificate were not saved. Apply the migration and run again.", ""]
    if r.get("not_kosher"):
        L += ["## We show these, but the research says not kosher / closed / no evidence (NOT changed: check)"] + [
            f"- {c['ours']['name_en']} - {c['ours']['address']} ({c['ours']['id']}): {c['research']['reason']} {c['research'].get('url') or ''}"
            for c in r["contradicted"]] + [""]
        L += ["## Research: not kosher or closed (for information)"] + [
            f"- {c['name']}: {c['reason']}" for c in r["not_kosher"]] + [""]
    L += ["## Still on the list but the agency announced a withdrawal (left out)"] + [f"- {x['name']} - {x['address']}" for x in r["withdrawn"]] + [""]
    L += ["## No longer listed (we did not change these)"] + [f"- {p['name_en']} - {p['address']} ({p['id']})" for p in r["gone"]] + [""]
    L += ["## Possibly the same place (we added the agency's one; merge by hand if it is a duplicate)"] + [
        f"- {u['listed']['name']} ({u['listed']['address']}) vs ours {u['ours']['name_en']} ({u['ours']['address']}), names {u['score']:.0%} alike"
        for u in r["unsure"]] + [""]
    L += ["## Updated"] + [f"- {u['ours']['name_en']} <- {u['listed']['name']} ({u['why']}): {', '.join(u['patch'])}" for u in r["updated"]] + [""]
    L += ["## Added"] + [f"- {a['listed']['name']} - {a['listed']['business_type']} / {a['listed']['kashrus_type']} -> "
                         f"{','.join(a['row']['food_types'])} {a['row']['meat_dairy'] or ''} {' '.join(a['row']['kosher_tags'])}"
                         f"{'' if a['row']['last_verified_at'] else ' (listed, NOT verified: ' + str(a['listed'].get('confidence')) + ')'}"
                         for a in r["added"]] + [""]
    L += ["## Skipped"] + [f"- {x['name']} - {x['business_type']}{' - ' + x['why'] if x.get('why') else ''}" for x in r["skipped"]]
    f = Path.home() / ".cache" / "mikva-certifiers" / agency / f"report-{day}.md"
    f.write_text("\n".join(L) + "\n")
    print("\n".join(L[:3]), f"\nreport: {f}", flush=True)


if __name__ == "__main__":
    main()
