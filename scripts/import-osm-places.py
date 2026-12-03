#!/usr/bin/env python3
"""Import kosher food and shuls from OpenStreetMap into `places` (source='osm', idempotent on external_id).

Usage: python3 scripts/import-osm-places.py [--dry-run] [--only food|shul] [--from file.json]
Reads NEXT_PUBLIC_SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY from .env.local. Rows go in as status='approved'.

What comes in (decided 2026-12-03, see docs/kosher-traveler-plan.md):
- food: every place tagged diet:kosher=only (fully kosher), plus shops tagged diet:kosher=yes whose name says
  kosher. Shops and restaurants that only "have kosher" are left out (not reliable).
- shuls: amenity=place_of_worship + religion=jewish, without Reform/Conservative/etc. denominations and
  without historic / disused / museum buildings.
- hechsher: diet:kosher:certifier matched to the hechshers list when unambiguous; the raw text always
  goes to hechsher_other.
Address: OSM addr:* tags; the town comes from addr:city, else the nearest GeoNames town (cities1000, CC BY 4.0,
downloaded to ~/.cache/geonames - see below), looked up offline. Earlier Photon lookups (~/.cache/mikva-photon.json)
are reused when present. Not Mapbox: its free geocoding may not be stored.
  mkdir -p ~/.cache/geonames && cd ~/.cache/geonames && for f in cities1000.zip countryInfo.txt admin1CodesASCII.txt;
  do curl -sO https://download.geonames.org/export/dump/$f; done && unzip -o cities1000.zip
"""
import json, re, sys, time, urllib.error, urllib.parse, urllib.request
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"], ENV["SUPABASE_SERVICE_ROLE_KEY"]
ARGS = sys.argv[1:]
DRY = "--dry-run" in ARGS
ONLY = ARGS[ARGS.index("--only") + 1] if "--only" in ARGS else None
SRC = ARGS[ARGS.index("--from") + 1] if "--from" in ARGS else None
UA = {"User-Agent": "kosher-places-import/1.0 (small one-off import)"}
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE_FILE = Path.home() / ".cache" / "mikva-photon.json"

QUERY = """[out:json][timeout:300];(nwr["diet:kosher"~"^(yes|only)$"];
nwr["amenity"="place_of_worship"]["religion"="jewish"];);out center tags;"""

NOT_ORTHODOX = re.compile(r"reform|conservative|liberal|progressive|reconstruction|masorti|humanist|renewal", re.I)
MESSIANIC = re.compile(r"messianic|yeshua|jesus|christ|adonai|messiah", re.I)
ORTHODOX_HINT = re.compile(r"orthodox|chabad|lubavitch|hasid|chasid|young israel|agudath|agudas|kollel|beis|bais", re.I)
FORMER = re.compile(r"former|ehemalig|alte synagoge|museum|memorial|gedenk|ruin|bývalá|dawna", re.I)
OLD_KEYS = ("historic", "disused", "ruins", "abandoned", "was:", "tourism", "razed")
GROCERY = {"supermarket", "convenience", "greengrocer"}
KOSHER_NAME = re.compile(r"kosher|koscher|kosjer|koosjer|casher|cacher|kasher|glatt|כשר", re.I)
FOOD_TYPE = {  # OSM amenity/shop -> our food_types
    "restaurant": "restaurant", "fast_food": "takeout", "food_court": "takeout", "cafe": "cafe",
    "ice_cream": "cafe", "supermarket": "grocery", "convenience": "grocery", "greengrocer": "grocery",
    "butcher": "butcher", "bakery": "bakery", "pastry": "bakery", "confectionery": "bakery",
    "deli": "deli", "seafood": "grocery", "chocolate": "bakery", "caterer": "caterer",
}
KIND_LABEL = {"restaurant": "Kosher restaurant", "takeout": "Kosher takeout", "cafe": "Kosher cafe",
              "grocery": "Grocery", "butcher": "Kosher butcher", "bakery": "Kosher bakery", "deli": "Kosher deli",
              "pizza": "Kosher pizza", "caterer": "Kosher caterer"}
HEB = re.compile("[֐-׿]")


def get(url, data=None, headers=None, timeout=60, method=None):
    req = urllib.request.Request(url, data=data, headers={**UA, **(headers or {})}, method=method)
    return urllib.request.urlopen(req, timeout=timeout)


def fetch_osm():
    if SRC:
        return json.load(open(SRC))["elements"]
    data = urllib.parse.urlencode({"data": QUERY}).encode()
    return json.load(get("https://overpass-api.de/api/interpreter", data=data, timeout=330))["elements"]


def norm(s):
    return re.sub(r"[\s\"'״”“׳`.\-()]", "", (s or "").lower())


def hechsher_matcher():
    rows = json.load(get(f"{SB}/rest/v1/hechshers?select=id,name,short_name", headers=HDR))
    by = {}
    for h in rows:
        for k in (h["name"], h["short_name"]):
            if k and norm(k) not in ("crc", "mk"):  # ambiguous: two CRCs, two MKs
                by[norm(k)] = h["id"]
    alias = {"בדץהעדההחרדית": "badatzeida", "העדההחרדית": "badatzeida", "בדצביתיוסף": "beityosef",
             "ביתיוסף": "beityosef", "רבנות": "rabbanut", "הרבלנדא": "ravlandau", "londonbethdin": "klbd"}
    def match(raw):
        ids = []
        for part in re.split(r"[;,/]", raw or ""):
            k = norm(part)
            k = alias.get(k, k)
            if k.startswith("רבנות"): k = "rabbanut"
            if k in by and by[k] not in ids: ids.append(by[k])
        return ids
    return match


_cache = json.loads(CACHE_FILE.read_text()) if CACHE_FILE.exists() else {}


GEO = Path.home() / ".cache" / "geonames"
_grid = None


def _load_geonames():
    global _grid
    countries = {}
    for l in (GEO / "countryInfo.txt").read_text(encoding="utf-8").splitlines():
        if l and not l.startswith("#"):
            f = l.split("\t"); countries[f[0]] = f[4]
    admin1 = {}
    for l in (GEO / "admin1CodesASCII.txt").read_text(encoding="utf-8").splitlines():
        f = l.split("\t"); admin1[f[0]] = f[1]
    _grid = {}
    with open(GEO / "cities1000.txt", encoding="utf-8") as fh:
        for l in fh:
            f = l.split("\t")
            la, lo = float(f[4]), float(f[5])
            cc = f[8]
            _grid.setdefault((int(la // 1), int(lo // 1)), []).append(
                (la, lo, f[2] or f[1], admin1.get(f"{cc}.{f[10]}", ""), countries.get(cc, cc), cc))


def nearest_town(lat, lon):
    """-> (town, state, country, country_code) of the nearest GeoNames town within ~30 km, else ('', '', '', '')."""
    if _grid is None: _load_geonames()
    import math
    best, bd = None, 9e9
    k = math.cos(math.radians(lat))
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            for c in _grid.get((int(lat // 1) + dy, int(lon // 1) + dx), ()):
                d = (c[0] - lat) ** 2 + ((c[1] - lon) * k) ** 2
                if d < bd: best, bd = c, d
    if not best or bd > 0.27 ** 2:  # ~30 km
        return "", "", "", ""
    return best[2], best[3], best[4], best[5]


IL_BOX = (29.4, 34.2, 33.4, 35.95)
_il_box = lambda la, lo: IL_BOX[0] < la < IL_BOX[2] and IL_BOX[1] < lo < IL_BOX[3]  # Israel + Judea/Samaria: OSM place names (every community + neighborhood)
_il = None


def nearest_il_place(lat, lon):
    """OSM place nodes (~/.cache/geonames/osm-places-il.json, Overpass place=* in IL_BOX) -> name within ~4 km."""
    global _il
    if _il is None:
        f = GEO / "osm-places-il.json"
        _il = json.loads(f.read_text()) if f.exists() else []
    def near(kinds):
        best, bd = None, 9e9
        for la, lo, name, kind in _il:
            if kinds and kind not in kinds: continue
            d = (la - lat) ** 2 + (lo - lon) ** 2 * 0.72
            if d < bd: best, bd = (name, kind), d
        return best, bd
    (name, kind), bd = near(None)
    if bd > 0.036 ** 2: return ""
    if kind in ("suburb", "neighbourhood", "quarter"):  # "Ganei Ayalon, Lod", "Ramot, Jerusalem"
        for kinds, r in ((("city",), 0.12), (("town",), 0.06), (("village",), 0.03)):
            (city, _), cd = near(kinds)
            if city and city != name and cd < r ** 2: return f"{name}, {city}"
    return name


def reverse(lat, lon):
    """-> (address, town): a cached Photon answer if we have one, else the nearest GeoNames town."""
    key = f"{lat:.5f},{lon:.5f}"
    if key not in _cache and _il_box(lat, lon):
        town = nearest_il_place(lat, lon)
        if town:  # no country on these: the community / neighborhood name is what a traveler needs
            return town, town
    if key not in _cache:
        town, state, country, cc = nearest_town(lat, lon)
        # US/Canada/Australia: "Town, State, Country"; elsewhere the state is noise
        parts = (town, state if cc in ("US", "CA", "AU") else "", country)
        return ", ".join(x for x in parts if x), town
    if False:
        try:
            f = json.load(get(f"https://photon.komoot.io/reverse?lat={lat}&lon={lon}&lang=en&limit=1", timeout=20))
            p = f["features"][0]["properties"] if f.get("features") else {}
        except Exception as e:
            print("  photon failed", key, e, flush=True)
            time.sleep(5)
            return "", ""
        _cache[key] = {k: p.get(k) for k in ("housenumber", "street", "city", "town", "village", "district",
                                             "state", "postcode", "country")}
        if len(_cache) % 50 == 0:
            CACHE_FILE.parent.mkdir(exist_ok=True); CACHE_FILE.write_text(json.dumps(_cache))
        time.sleep(1.0)
    p = _cache[key]
    town = p.get("city") or p.get("town") or p.get("village") or p.get("district") or ""
    street = " ".join(x for x in (p.get("housenumber"), p.get("street")) if x)
    return ", ".join(x for x in (street, town, p.get("state"), p.get("country")) if x), town


def osm_address(t):
    street = " ".join(x for x in (t.get("addr:housenumber"), t.get("addr:street")) if x)
    return ", ".join(p for p in (street, t.get("addr:city"), t.get("addr:postcode"), t.get("addr:country")) if p)


def names(t, generic):
    name = t.get("name") or ""
    he = t.get("name:he") or (name if HEB.search(name) else None)
    en = t.get("name:en") or (name if name and not HEB.search(name) else None)
    return en or generic, he


def build(e, match):
    t = e.get("tags", {})
    lat = e.get("lat") or e.get("center", {}).get("lat")
    lon = e.get("lon") or e.get("center", {}).get("lon")
    is_shul = t.get("amenity") == "place_of_worship" and t.get("religion") == "jewish"
    if is_shul:
        if ONLY == "food": return None
        if NOT_ORTHODOX.search(t.get("denomination", "")): return None
        label = " ".join(t.get(k, "") for k in ("name", "name:en", "denomination"))
        if MESSIANIC.search(label): return None
        if re.search(r"\btemple\b", label, re.I) and not ORTHODOX_HINT.search(label): return None
        if any(k.startswith(OLD_KEYS) for k in t) or FORMER.search(t.get("name", "") + " " + t.get("description", "")):
            return None
        category = "shul"
    else:
        if ONLY == "shul": return None
        kind = t.get("amenity") or t.get("shop") or ""
        if t.get("diet:kosher") != "only" and kind not in GROCERY:
            return None
        # a supermarket that only "has kosher" (diet:kosher=yes) is not shown: OSM can't tell a real supervised meat/dairy
        # counter from a shelf of kosher products (Yidy 2026-12-03). Agency lists bring the real kosher counters.
        if t.get("diet:kosher") != "only" and not KOSHER_NAME.search(t.get("name", "")):
            return None
        if kind not in FOOD_TYPE and t.get("diet:kosher") != "only":
            return None
        category = "food"

    addr = osm_address(t)
    town = t.get("addr:city") or ""
    if not addr or not town:
        geo, gtown = reverse(lat, lon)
        if addr and not t.get("addr:city") and gtown: addr = f"{addr}, {gtown}"
        addr = addr or geo
        town = town or gtown

    row = {
        "category": category, "status": "approved", "source": "osm", "external_id": f'{e["type"]}/{e["id"]}',
        "latitude": round(lat, 8), "longitude": round(lon, 8), "address": addr or f"{lat:.5f}, {lon:.5f}",
        "phone": t.get("phone") or t.get("contact:phone"), "website": t.get("website") or t.get("contact:website"),
        "hours_of_operation": t.get("opening_hours") or {}, "mikvah_type": None,
        "food_types": [], "meat_dairy": None, "kosher_tags": [], "hechsher_ids": [], "hechsher_other": None,
        "nusach": None,
    }
    where = f", {town}" if town else ""
    if is_shul:
        d = " ".join(t.get(k, "") for k in ("denomination", "name", "name:en", "name:he")).lower()
        row["nusach"] = ("chabad" if re.search(r"chabad|lubavitch|חב\"ד|חבד|חב״ד", d) else
                         "edot_hamizrach" if re.search(r"sephard|sefard|mizrach|ספרדי|עדות המזרח|תימני", d) else
                         "sefard" if re.search(r"hasidic|chasid|נוסח ספרד|חסידי", d) else
                         "ashkenaz" if re.search(r"ashkenaz|אשכנז", d) else None)
        row["name_en"], row["name_he"] = names(t, f"Shul{where}")
    else:
        kind = t.get("amenity") or t.get("shop") or ""
        ft = FOOD_TYPE.get(kind, "restaurant")
        if "pizza" in t.get("cuisine", ""): ft = "pizza"
        row["food_types"] = [ft]
        # diet:kosher=yes on a shop means "sells kosher food"; mappers also use it for kosher shops, so a name that
        # says kosher (Seasons Kosher, Super Cacher...) wins
        if t.get("diet:kosher") != "only" and not KOSHER_NAME.search(t.get("name", "")):
            row["kosher_tags"] = ["kosher_section"]
        for md in ("meat", "dairy", "pareve"):
            if t.get(f"diet:kosher:{md}") in ("yes", "only"):
                row["meat_dairy"] = md if row["meat_dairy"] in (None, md) else "mixed"
        cert = t.get("diet:kosher:certifier") or t.get("certification:certifier")
        if cert:
            row["hechsher_ids"], row["hechsher_other"] = match(cert), cert
        row["name_en"], row["name_he"] = names(t, f"{KIND_LABEL.get(ft, 'Kosher food')}{where}")
    return row


_rejected = None


def all_rows(query):
    """Every row of a PostgREST query, a page at a time (the API returns at most 1000 per request)."""
    out, off = [], 0
    while True:
        req = urllib.request.Request(f"{SB}/rest/v1/{query}&limit=1000&offset={off}", headers={**UA, **HDR})
        page = json.load(urllib.request.urlopen(req, timeout=120))
        out += page
        if len(page) < 1000: return out
        off += 1000


def rejected_ids():
    """OSM places we hid on purpose (status=rejected, e.g. Vienna supermarkets with no supervised kosher section):
    a re-import must not bring them back as approved."""
    global _rejected
    if _rejected is None:
        _rejected = {r["external_id"] for r in all_rows("places?select=external_id&source=eq.osm&status=eq.rejected")}
    return _rejected


_kept = None
def kept_ids():
    """OSM places that a kashrus agency or a researched list has matched (a place_sources row other than osm), or
    that users have checked: their hechsher, kind and tags come from there, so a re-import leaves them alone."""
    global _kept
    if _kept is None:
        rows = all_rows("places?select=external_id,verification_count,place_sources(source)&source=eq.osm")
        _kept = {r["external_id"] for r in rows
                 if (r.get("verification_count") or 0) > 0 or any(s["source"] != "osm" for s in r["place_sources"])}
    return _kept


def upsert(rows):
    rows = [r for r in rows if r["external_id"] not in rejected_ids() | kept_ids()]
    if not rows: return
    req = urllib.request.Request(f"{SB}/rest/v1/places?on_conflict=source,external_id", data=json.dumps(rows).encode(),
        headers={**UA, **HDR, "Prefer": "resolution=merge-duplicates,return=minimal"}, method="POST")
    try:
        urllib.request.urlopen(req, timeout=120)
    except urllib.error.HTTPError as e:
        sys.exit(f"upsert failed {e.code}: {e.read().decode()[:500]}")


def main():
    els = fetch_osm()
    match = hechsher_matcher()
    # A building tagged both shul and mikvah is already a mikvah (import-osm-mikvahs.py): never overwrite it.
    taken = {r["external_id"] for r in json.load(get(
        f"{SB}/rest/v1/places?select=external_id&source=eq.osm&category=eq.mikvah", headers=HDR))}
    print(len(els), "OSM elements;", len(taken), "already mikvahs (skipped)", flush=True)
    batch, done, kept = [], 0, {"food": 0, "shul": 0}
    for i, e in enumerate(els):
        if f'{e["type"]}/{e["id"]}' in taken: continue
        r = build(e, match)
        if not r: continue
        kept[r["category"]] += 1
        batch.append(r)
        if len(batch) >= 250:
            if not DRY: upsert(batch)
            done += len(batch); batch = []
            print(f"  {i+1}/{len(els)} looked at, {done} saved {kept}", flush=True)
    if batch and not DRY: upsert(batch)
    done += len(batch)
    CACHE_FILE.parent.mkdir(exist_ok=True); CACHE_FILE.write_text(json.dumps(_cache))
    print("done:", done, "places", kept, "(dry run)" if DRY else "", flush=True)


if __name__ == "__main__":
    main()
