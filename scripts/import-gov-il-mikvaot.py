#!/usr/bin/env python3
"""Import Israel's Religious Services Ministry mikvah list (data.gov.il dataset 'mikve') into places.

Usage: python3 scripts/import-gov-il-mikvaot.py data/mikvah-gov-il/<date>-mikvaot.csv [--dry-run]

Each row says yes/no for women and for men, with address, phone and hours.
- Geocoded with Nominatim (structured: street + city, Israel; cached in ~/.cache/mikva-gov-il/), and the result
  must be in the row's town. A town-level pin is used only for a single mikvah in a small place (a regional council's
  village); a city-level pin in a city is never used (reported as 'no_pin' instead).
- Matched to a mikvah we already have (any source, any status) within 150 m, or within 500 m on the same street.
  Matched: mikvah_type only while 'unknown', phone only where empty, last_verified_at = now, a place_sources row
  'gov_il'. Never un-hides a hidden place; a disagreement on women / men is reported, not changed.
- Not matched: added as source 'gov_il' (idempotent on external_id), status approved, last_verified_at = now.
- Dishes-only rows are skipped.
Writes <csv>.plan.json (every row and what happens to it) and, when not a dry run, <csv>.applied.json (before-values).
"""
import csv, difflib, json, re, sys, time, math, urllib.parse, urllib.request
from datetime import datetime, timezone
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip(), ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
UA = {"User-Agent": "mikvah-locator-import/1.0", "Accept-Language": "he"}
SRC_URL = "https://data.gov.il/dataset/mikve"
NOW = datetime.now(timezone.utc).isoformat()
CACHE = Path.home() / ".cache" / "mikva-gov-il" / "nominatim.json"
CACHE.parent.mkdir(parents=True, exist_ok=True)
GEO = json.loads(CACHE.read_text()) if CACHE.exists() else {}
YES, NO = "כן", "לא"
TOWN_PIN = "The pin is the centre of the village: the list gives no street. · הנעץ במרכז היישוב: ברשימה אין כתובת מדויקת."


def db(path, method="GET", body=None, prefer=None):
    h = {**HDR, **({"Prefer": prefer} if prefer else {})}
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=h,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=120) as r:
        t = r.read()
        return json.loads(t) if t else None


def nominatim(params):
    key = json.dumps(params, sort_keys=True, ensure_ascii=False)
    # Judea and Samaria settlements are under 'ps' in OSM: empty answers from the il-only first pass are asked again
    if key not in GEO or (GEO[key] == [] and not GEO.get(key + "|ps")):
        GEO[key + "|ps"] = True
        q = urllib.parse.urlencode({**params, "format": "jsonv2", "addressdetails": 1, "namedetails": 1,
                                    "countrycodes": "il,ps", "limit": 3})
        for attempt in range(3):
            try:
                req = urllib.request.Request("https://nominatim.openstreetmap.org/search?" + q, headers=UA)
                GEO[key] = json.load(urllib.request.urlopen(req, timeout=30))
                break
            except Exception as e:
                print("  nominatim retry", attempt, e, file=sys.stderr); time.sleep(5)
        else:
            return []
        CACHE.write_text(json.dumps(GEO, ensure_ascii=False))
        time.sleep(1.1)  # Nominatim policy: at most one request a second
    return GEO[key]


def norm(s):
    s = re.sub(r"[\"'׳״`\-–־\s.()]", "", s or "")
    return s.replace("יי", "י").replace("וו", "ו")


TOWN_KEYS = ("city", "town", "village", "municipality", "hamlet", "suburb", "isolated_dwelling", "neighbourhood")


def same_town(n, c):
    n, c = norm(n), norm(c)
    return bool(n) and (n == c or (min(len(n), len(c)) >= 4 and (n.startswith(c) or c.startswith(n))))


def in_town(res, city):
    a = res.get("address", {})
    return any(same_town(a.get(k, ""), city) for k in TOWN_KEYS) or same_town(res.get("name", ""), city)


def is_town(res):
    return res.get("category") in ("place", "boundary") and res.get("type") not in ("house",)


def clean_street(addr, city):
    a = re.sub(r"\(.*?\)", "", addr or "")
    a = re.sub(r"^\s*(רח['׳]?|רחוב|רח\b)\s*", "", a.strip())
    a = re.sub(r"\bשד['׳]\s*", "שדרות ", a)
    a = a.split(",")[0].strip(" .-")
    if not a or norm(a) == norm(city) or not re.search(r"[א-ת]{2}", a):
        return None
    return a


def geocode(row, small_place):
    city, street = row["mikveCity"], clean_street(row["MikveAddress"], row["mikveCity"])
    tries = []
    if street:
        tries += [{"street": street, "city": city}, {"q": f"{street}, {city}"}]
        bare = re.sub(r"\s*\d+[א-ת]?\s*$", "", street)  # without the house number: the street itself
        if bare != street:
            tries.append({"street": bare, "city": city})
    for p in tries:
        for res in nominatim(p):
            if is_town(res) or not in_town(res, city):
                continue
            prec = "street" if res.get("category") == "highway" else "house"
            return float(res["lat"]), float(res["lon"]), prec, res.get("display_name", "")
    if street:
        got = mapbox(street, city)
        if got:
            return got
    if small_place:
        t = town(city)
        if t:
            return t[0], t[1], "town", t[2]
    return None


def town(city):
    for p in ({"city": city}, {"q": city}):
        for res in nominatim(p):
            if is_town(res) and in_town(res, city):
                return float(res["lat"]), float(res["lon"]), res.get("display_name", ""), res
    return None


MAPBOX = ENV.get("NEXT_PUBLIC_MAPBOX_TOKEN", "").strip()


def mapbox(street, city):
    """Second geocoder, for streets OSM does not know. Kept only when its street and town match the row."""
    if not MAPBOX:
        return None
    key = json.dumps({"mapbox": f"{street}, {city}"}, ensure_ascii=False)
    if key not in GEO:
        url = ("https://api.mapbox.com/geocoding/v5/mapbox.places/" + urllib.parse.quote(f"{street}, {city}") +
               ".json?" + urllib.parse.urlencode({"country": "il", "language": "he", "limit": 3, "types": "address",
                                                   "access_token": MAPBOX}))
        req = urllib.request.Request(url, headers={**UA, "Referer": "https://mikva.vercel.app/"})
        try:
            GEO[key] = json.load(urllib.request.urlopen(req, timeout=30)).get("features", [])
        except Exception as e:
            print("  mapbox", e, file=sys.stderr); return None
        CACHE.write_text(json.dumps(GEO, ensure_ascii=False))
    want = norm(re.sub(r"\s*\d+[א-ת]?\s*$", "", street))
    for f in GEO[key]:
        places = [c.get("text", "") for c in f.get("context", []) if c.get("id", "").startswith(("place", "locality"))]
        if not any(same_town(pl, city) for pl in places):
            continue
        if difflib.SequenceMatcher(None, norm(f.get("text", "")), want).ratio() < 0.85:
            continue
        lon, lat = f["center"]
        return lat, lon, "house" if f.get("address") else "street", f.get("place_name", "")
    return None


CITY_EN = {}


def city_en(city):
    if city not in CITY_EN:
        t = town(city)
        CITY_EN[city] = (t[3].get("namedetails") or {}).get("name:en") if t else None
    return CITY_EN[city]


def kind(row):
    w, m = row["mikveForWomenYesNo"], row["mikveForMenYesNo"]
    if w == YES and m == YES: return "separate_hours"
    if w == YES: return "women_only"
    if m == YES: return "men_only"
    return None  # dishes only


def hours(row):
    parts = [("קיץ", row["activityHoursSummer"]), ("חורף", row["activityHoursWinter"]), ("שבת", row["activityHoursShabat"])]
    return " | ".join(f"{k}: {v}" for k, v in parts if v and v not in ('כנ"ל', "-")) or None


def meters(a, b, c, d):
    p = math.pi / 180
    x = (d - b) * p * math.cos((a + c) / 2 * p)
    return 6371000 * math.hypot(x, (c - a) * p)


def street_word(addr):
    m = re.match(r"([א-ת\"' ]+?)\s*\d", addr or "")
    return norm(m.group(1)) if m else None


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry = "--dry-run" in sys.argv
    if len(args) != 1:
        sys.exit(__doc__)
    path = Path(args[0])
    raw = list(csv.reader(path.open(encoding="utf-8-sig")))
    hdr = [h.strip() for h in raw[0]]
    rows = [dict(zip(hdr, [c.strip() for c in r])) for r in raw[1:] if any(c.strip() for c in r)]
    per_city = {}
    for r in rows:
        per_city[r["mikveCity"]] = per_city.get(r["mikveCity"], 0) + 1

    have = db("places?select=id,name_en,name_he,address,latitude,longitude,status,mikvah_type,phone,source,external_id"
              "&category=eq.mikvah&limit=5000")
    mine = {p["external_id"]: p for p in have if p["source"] == "gov_il"}
    others = [p for p in have if p["source"] != "gov_il"]
    plan, used = [], {}
    for i, r in enumerate(rows):
        ext = f'{r["councuilNum"]}|{r["mikveCity"]}|{r["mikveName"]}|{r["MikveAddress"]}'
        item = {"external_id": ext, "city": r["mikveCity"], "name": r["mikveName"], "address": r["MikveAddress"],
                "women": r["mikveForWomenYesNo"], "men": r["mikveForMenYesNo"]}
        plan.append(item)
        k = kind(r)
        if not k:
            item["action"] = "skip_dishes_only"; continue
        item["type"] = k
        small = per_city[r["mikveCity"]] <= 2 and norm(r["counciName"]) != norm(r["mikveCity"])
        g = geocode(r, small)
        print(f"{i + 1}/{len(rows)} {r['mikveCity']} {r['MikveAddress']} -> {g[2] if g else 'NO PIN'}", file=sys.stderr)
        if not g:
            item["action"] = "no_pin"; continue
        lat, lon, prec, where = g
        item.update(lat=lat, lon=lon, precision=prec, geocoded=where)
        if ext in mine:
            item["action"] = "already_imported"; item["place_id"] = mine[ext]["id"]; continue
        best = None
        for p in others:
            if {k, p["mikvah_type"]} == {"women_only", "men_only"}:
                continue  # a women's and a men's mikvah near each other are two places
            d = meters(lat, lon, p["latitude"], p["longitude"])
            sw = street_word(clean_street(r["MikveAddress"], r["mikveCity"]) or "")
            same_street = bool(sw and len(sw) > 2 and sw in norm((p.get("address") or "") + (p.get("name_he") or "")))
            if d <= 150 or (d <= 500 and same_street) or (prec == "town" and d <= 1500):
                if not best or d < best[0]:
                    best = (d, p)
        if best:
            d, p = best
            item.update(action="match", place_id=p["id"], place=p["name_he"] or p["name_en"], dist_m=round(d),
                        place_type=p["mikvah_type"], place_status=p["status"])
            if p["mikvah_type"] not in ("unknown", k):
                item["type_differs"] = True
            used.setdefault(p["id"], []).append(i)
        else:
            item["action"] = "add"
    # two ministry rows on one place: the nearer keeps the match, the other is added
    for pid, idx in used.items():
        if len(idx) > 1:
            for j in sorted(idx, key=lambda j: plan[j]["dist_m"])[1:]:
                plan[j]["action"] = "add"; plan[j]["note"] = f"second ministry row near {pid}"

    counts = {}
    for it in plan:
        counts[it["action"]] = counts.get(it["action"], 0) + 1
    print(("DRY RUN " if dry else "") + json.dumps(counts))
    Path(str(path) + ".plan.json").write_text(json.dumps(plan, ensure_ascii=False, indent=1) + "\n")
    if dry:
        return

    by_ext = {f'{r["councuilNum"]}|{r["mikveCity"]}|{r["mikveName"]}|{r["MikveAddress"]}': r for r in rows}
    before, new_rows, taken = [], [], set()
    live = {p["id"]: p for p in others}
    for it in plan:
        r = by_ext[it["external_id"]]
        details = {k: r[k] for k in hdr}
        if it["action"] == "match":
            p = live[it["place_id"]]
            upd = {"last_verified_at": NOW}
            if p["mikvah_type"] == "unknown": upd["mikvah_type"] = it["type"]
            if not p.get("phone") and r["mikvePhone"]: upd["phone"] = r["mikvePhone"]
            before.append({"id": p["id"], "before": {k: p.get(k) for k in upd if k != "last_verified_at"}, "after": upd})
            if p["status"] == "approved":
                db(f"places?id=eq.{p['id']}", "PATCH", upd)
            db("place_sources?on_conflict=place_id,source", "POST",
               [{"place_id": p["id"], "source": "gov_il", "external_id": it["external_id"], "url": SRC_URL,
                 "details": details, "seen_at": NOW}], prefer="resolution=merge-duplicates")
        elif it["action"] == "add":
            city, nm = r["mikveCity"], r["mikveName"]
            looks_addr = re.search(r"\d", nm) or re.match(r"רח", nm) or norm(nm) == norm(city) or not nm
            he = f"מקווה {city}" if looks_addr else (nm if "מקוו" in nm else f"מקווה {nm}")
            if norm(city) not in norm(he): he += f", {city}"
            en_city = city_en(city)
            acc = r["accessability"]
            lat, lon = round(it["lat"], 7), round(it["lon"], 7)
            while (round(lat, 5), round(lon, 5)) in taken:  # two mikvaot of one village: keep both pins tappable
                lat += 0.00025
            taken.add((round(lat, 5), round(lon, 5)))
            new_rows.append({
                "name_en": f"Mikvah, {en_city}" if en_city else he, "name_he": he,
                "address": f'{r["MikveAddress"]}, {city}' if r["MikveAddress"] and norm(r["MikveAddress"]) != norm(city) else city,
                "latitude": lat, "longitude": lon,
                "directions_parking": TOWN_PIN if it["precision"] == "town" else None,
                "phone": r["mikvePhone"] or None, "hours_of_operation": hours(r) or {},
                "accessibility_info": acc if acc and acc not in ("ללא", "אין", NO, "-") else None,
                "mikvah_type": it["type"], "category": "mikvah", "status": "approved",
                "source": "gov_il", "external_id": it["external_id"], "last_verified_at": NOW})
    for k in range(0, len(new_rows), 200):
        got = db("places?on_conflict=source,external_id", "POST", new_rows[k:k + 200],
                 prefer="resolution=merge-duplicates,return=representation")
        db("place_sources?on_conflict=place_id,source", "POST",
           [{"place_id": p["id"], "source": "gov_il", "external_id": p["external_id"], "url": SRC_URL,
             "details": {kk: by_ext[p["external_id"]][kk] for kk in hdr}, "seen_at": NOW} for p in got],
           prefer="resolution=merge-duplicates")
    Path(str(path) + ".applied.json").write_text(json.dumps({"matched": before, "added": len(new_rows)},
                                                            ensure_ascii=False, indent=1) + "\n")
    print(f"matched {len(before)} (updated), added {len(new_rows)}")


if __name__ == "__main__":
    main()
