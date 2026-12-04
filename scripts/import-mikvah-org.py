#!/usr/bin/env python3
"""Import mikvahs from mikvah.org's directory (Mivtza Taharas Hamishpacha), worldwide.

Usage: python3 scripts/import-mikvah-org.py [--fetch] [--refetch] [--dry-run]

Source: mikvah.org/sitemap-mikvahs.xml lists every mikvah page (/mikvaos/<id>/<region>/<city>/<slug>, ~1,190 on
2026-12-03). Each page carries schema.org JSON-LD (name, street address, lat/long, phone) and a details block
(Contact, Shul, Supervision, Type = construction, e.g. "Bor Min Hatzad"). No hours. robots.txt allows these pages.
--fetch fetches pages not cached yet (gzip, 1 a second); only the extracted fields are kept, in
~/.cache/mikva-mikvah-org/<id>.json. --refetch fetches the sitemap and every page again.

mikvah.org lists mikvahs for women's immersion, but many also have men's hours: new ones get mikvah_type
'unknown' (shown under Women, never under Men), and a type we already have is never changed.
Matching (all statuses): within 150 m, or within 400 m with a shared distinctive name word. A hidden (rejected)
match stays hidden. Matched: phone only where empty, a place_sources row (source 'mikvah_org'). Added: source
'mikvah_org', external_id = mikvah.org id, status approved, construction type and supervision in place_sources
details. Two mikvah.org entries on one of our places: the nearer keeps it, the other is added.
Pins: mikvah.org's own lat/long, except (a) none given or (b) "stacked": two entries with different streets on one
point (a city-centre pin: six Jerusalem mikvahs share one). US ones are then looked up by street address with the US
Census geocoder (exact house numbers; cache shared with import-certifier.py); others are left out (action stacked_pin).
Same name on the same spot twice: one place (action duplicate).
Israel: the Religious Services Ministry list (import-gov-il-mikvaot.py) is the source there, and mikvah.org's Israeli
pins are often the city centre, so Israeli entries are never added: only matched (within 100 m, not stacked; no
phone copied) or reported (action israel_not_added).
Writes data/mikvah-org/<date>-plan.json and <date>-applied.json (before-values).
"""
import gzip, html, json, math, re, sys, time, urllib.parse, urllib.request
from datetime import date, datetime, timezone
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip()
KEY = ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache/mikva-mikvah-org"
SITEMAP = "https://mikvah.org/sitemap-mikvahs.xml"
NOW = datetime.now(timezone.utc).isoformat()
OUT = Path("data/mikvah-org")
GENERIC = {"mikvah", "mikveh", "mikva", "mikvas", "mikvaos", "mikvaot", "mikve", "of", "the", "and", "at", "in",
           "center", "centre", "jewish", "community", "congregation", "cong", "chabad", "lubavitch", "house", "new",
           "north", "south", "east", "west", "greater", "mivtza", "taharas", "hamishpacha", "mei", "beth", "bais", "beit",
           "מקווה", "מקוה", "נשים", "טהרה", "של"}


def db(path, method="GET", body=None, prefer=None):
    h = {**HDR, **({"Prefer": prefer} if prefer else {})}
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=h,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=120) as r:
        t = r.read()
        return json.loads(t) if t else None


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0", "Accept-Encoding": "gzip"})
    with urllib.request.urlopen(req, timeout=60) as r:
        b = r.read()
        return (gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b).decode("utf-8", "replace")


def parse(page, url):
    ld = None
    for m in re.findall(r'<script type="application/ld\+json">(.*?)</script>', page, re.S):
        try:
            j = json.loads(m)
        except ValueError:
            continue
        if j.get("@type") == "LocalBusiness":
            ld = j
    if not ld:
        return None
    text = re.sub(r"\s+", " ", re.sub(r"<script.*?</script>|<style.*?</style>|<[^>]+>", " ", page, flags=re.S))
    text = html.unescape(text)
    info = {}
    i = text.find(" Phone ")
    block = text[i:i + 1500] if i >= 0 else ""
    block = block.split(" More Mikvaos in ")[0]
    # the block goes on with Email / Website / Handicap Access after Type: stop there (those emails are often
    # personal, and they leaked into "type" for 907 mikvahs until 2026-12-04)
    END = r"Email|Website|Handicap Access|$"
    for k, nxt in [("Contact", rf"Shul|Supervision|Type|{END}"), ("Shul", rf"Supervision|Type|{END}"),
                   ("Supervision", rf"Type|{END}"), ("Type", END)]:
        m = re.search(rf"\b{k} (.+?)(?= (?:{nxt}) |$)", block)
        if m:
            info[k.lower()] = m.group(1).strip()
    a, g = ld.get("address") or {}, ld.get("geo") or {}
    return {"id": re.search(r"/mikvaos/(\d+)/", url).group(1), "url": url, "name": html.unescape(ld.get("name") or "").strip(),
            "street": (a.get("streetAddress") or "").strip(), "city": (a.get("addressLocality") or "").strip(),
            "region": (a.get("addressRegion") or "").strip(), "zip": (a.get("postalCode") or "").strip(),
            "country": (a.get("addressCountry") or "").strip(), "lat": g.get("latitude"), "lon": g.get("longitude"),
            "phone": (ld.get("telephone") or "").strip(), **info}


def fetch(refetch):
    CACHE.mkdir(parents=True, exist_ok=True)
    sm = CACHE / "sitemap.xml"
    if refetch or not sm.exists():
        sm.write_text(get(SITEMAP))
    urls = re.findall(r"<loc>(https://mikvah\.org/mikvaos/\d+/[^<]+)</loc>", sm.read_text())
    n = 0
    for u in urls:
        f = CACHE / f'{re.search(r"/mikvaos/(\d+)/", u).group(1)}.json'
        if f.exists() and not refetch:
            continue
        try:
            rec = parse(get(u), u)
            f.write_text(json.dumps(rec or {"url": u, "unparsed": True}, ensure_ascii=False))
        except Exception as e:  # noqa: BLE001 - report and go on
            print("fetch failed", u, e, file=sys.stderr)
        n += 1
        if n % 100 == 0:
            print(n, "fetched", file=sys.stderr, flush=True)
        time.sleep(1.0)


GEOCACHE_FILE = Path.home() / ".cache" / "mikva-certifiers" / "geocode.json"


def census(address):
    """US Census Bureau geocoder (free, no key), exact house numbers. Shares import-certifier.py's cache."""
    cache = json.loads(GEOCACHE_FILE.read_text()) if GEOCACHE_FILE.exists() else {}
    key = "census:" + address
    if key in cache:
        return tuple(cache[key]) if cache[key] else None
    try:
        r = json.loads(get("https://geocoding.geo.census.gov/geocoder/locations/onelineaddress?" + urllib.parse.urlencode(
            {"address": address, "benchmark": "Public_AR_Current", "format": "json"})))["result"]["addressMatches"]
    except Exception:  # noqa: BLE001 - not cached: asked again next run
        return None
    ll = (r[0]["coordinates"]["y"], r[0]["coordinates"]["x"]) if r else None
    cache[key] = ll
    GEOCACHE_FILE.parent.mkdir(parents=True, exist_ok=True)
    GEOCACHE_FILE.write_text(json.dumps(cache))
    time.sleep(0.5)
    return ll


def is_us(r):
    return r["country"].lower() in ("united states", "us", "usa")


def is_il(r):
    return r["country"].lower() == "israel"


def fix_pins(recs):
    """Mark duplicates and stacked pins; give US ones without a usable pin the Census point. Returns {id: action}."""
    out, spots = {}, {}
    for r in recs:
        if r.get("lat") and r.get("lon") and not (abs(r["lat"]) < 0.01 and abs(r["lon"]) < 0.01):
            spots.setdefault((round(r["lat"], 4), round(r["lon"], 4)), []).append(r)
    for group in spots.values():
        if len(group) < 2:
            continue
        seen = {}
        for r in sorted(group, key=lambda r: int(r["id"])):
            k = (r["name"].lower().strip(), r["street"].lower().strip())
            if k in seen or (r["name"].lower().strip(), "") in [(a, "") for a, _ in seen]:
                out[r["id"]] = "duplicate"
            seen[k] = r["id"]
        if len({r["street"].lower().strip() for r in group}) > 1:
            for r in group:
                if r["id"] not in out:
                    r["stacked"] = True
    for r in recs:
        if r["id"] in out:
            continue
        no_pin = not r.get("lat") or not r.get("lon") or (abs(r["lat"]) < 0.01 and abs(r["lon"]) < 0.01)
        if not (no_pin or r.get("stacked")):
            continue
        if is_us(r) and r["street"]:
            ll = census(f'{r["street"]}, {r["city"]}, {r["region"]} {r["zip"]}'.strip())
            if ll:
                r["lat"], r["lon"], r["pin"] = ll[0], ll[1], "census"
                r.pop("stacked", None)
                continue
        out[r["id"]] = "no_pin" if no_pin else "stacked_pin"
    return out


def words(s):
    s = re.sub(r"[^\w֐-׿]+", " ", (s or "").lower())
    return {w for w in s.split() if len(w) > 2 and w not in GENERIC}


def meters(a, b, c, d):
    k = math.pi / 180
    x = (d - b) * k * math.cos((a + c) / 2 * k)
    return math.hypot(x, (c - a) * k) * 6371000


def address(r):
    region = " ".join(x for x in [r["region"], r["zip"]] if x and not re.fullmatch(r"0+", x))
    country = {"United States": "USA"}.get(r["country"], r["country"])
    return ", ".join(x for x in [r["street"], r["city"], region, country] if x)


def main():
    dry = "--dry-run" in sys.argv
    if "--fetch" in sys.argv or "--refetch" in sys.argv:
        fetch("--refetch" in sys.argv)
    recs = []
    for f in sorted(CACHE.glob("*.json"), key=lambda f: int(f.stem) if f.stem.isdigit() else 0):
        r = json.loads(f.read_text())
        if r.get("unparsed") or "id" not in r:
            continue
        recs.append(r)
    have = []
    off = 0
    while True:
        got = db("places?select=id,name_en,name_he,address,latitude,longitude,status,phone,mikvah_type,source,external_id"
                 f"&category=eq.mikvah&order=id&limit=1000&offset={off}")
        have += got
        if len(got) < 1000:
            break
        off += 1000
    mine = {p["external_id"]: p for p in have if p["source"] == "mikvah_org"}
    others = [p for p in have if p["source"] != "mikvah_org"]
    plan, used = [], {}
    pins = fix_pins(recs)
    for r in recs:
        item = {"id": r["id"], "name": r["name"], "address": address(r), "url": r["url"], "country": r["country"]}
        plan.append(item)
        if r["id"] in mine:
            item["action"] = "already_imported"; item["place_id"] = mine[r["id"]]["id"]; continue
        if r["id"] in pins and not (is_il(r) and pins[r["id"]] == "stacked_pin"):
            item["action"] = pins[r["id"]]; continue
        if not r["street"]:
            item["action"] = "no_street"; continue
        if r.get("pin"):
            item["pin"] = r["pin"]
        mw = words(r["name"]) - words(r["city"])  # a shared town name is not a name match
        best = None
        for p in others:
            d = meters(r["lat"], r["lon"], p["latitude"], p["longitude"])
            if is_il(r):
                ok = d <= 100 and not r.get("stacked")
            else:
                ok = d <= 150 or (d <= 400 and mw & (words(p["name_en"]) | words(p["name_he"])))
            if ok and (not best or d < best[0]):
                best = (d, p)
        if best:
            d, p = best
            item.update(action="match_hidden" if p["status"] == "rejected" else "match", place_id=p["id"],
                        place=p["name_en"] or p["name_he"], dist_m=round(d))
            used.setdefault(p["id"], []).append(len(plan) - 1)
        elif is_il(r):
            item["action"] = "israel_not_added"
        else:
            item["action"] = "add"
    for pid, idx in used.items():
        if len(idx) > 1:
            for j in sorted(idx, key=lambda j: plan[j]["dist_m"])[1:]:
                plan[j]["action"] = "israel_not_added" if plan[j]["country"].lower() == "israel" else "add"
                plan[j]["note"] = f"second mikvah.org entry near {pid}"
    counts = {}
    for it in plan:
        counts[it["action"]] = counts.get(it["action"], 0) + 1
    print(("DRY RUN " if dry else "") + json.dumps(counts, sort_keys=True))
    OUT.mkdir(parents=True, exist_ok=True)
    stamp = date.today().isoformat()
    (OUT / f"{stamp}-plan.json").write_text(json.dumps(plan, ensure_ascii=False, indent=1) + "\n")
    if dry:
        return

    by_id = {r["id"]: r for r in recs}
    live = {p["id"]: p for p in others}
    before, new_rows, src = [], [], {}
    for it in plan:
        r = by_id.get(it["id"])
        if not r:
            continue
        details = {k: r.get(k) for k in ("name", "street", "city", "region", "zip", "country", "phone",
                                         "shul", "supervision", "type")}
        if it["action"] == "match":
            p = live[it["place_id"]]
            upd = {}
            if r["phone"] and not p.get("phone") and not is_il(r):
                upd["phone"] = r["phone"]
            if upd:
                before.append({"id": p["id"], "before": {k: p.get(k) for k in upd}, "after": upd})
                db(f"places?id=eq.{p['id']}", "PATCH", upd)
            src[p["id"]] = (r["id"], r["url"], details)
        elif it["action"] == "match_hidden":
            src[it["place_id"]] = (r["id"], r["url"], details)
        elif it["action"] == "add":
            new_rows.append(({"name_en": r["name"], "address": address(r), "latitude": round(r["lat"], 7),
                              "longitude": round(r["lon"], 7), "phone": r["phone"] or None, "hours_of_operation": {},
                              "mikvah_type": "unknown", "category": "mikvah", "status": "approved",
                              "source": "mikvah_org", "external_id": r["id"]}, r["url"], details))
    for k in range(0, len(new_rows), 200):
        chunk = new_rows[k:k + 200]
        got = db("places?on_conflict=source,external_id", "POST", [x for x, _, _ in chunk],
                 prefer="resolution=merge-duplicates,return=representation")
        meta = {x["external_id"]: (u, det) for x, u, det in chunk}
        for p in got:
            src[p["id"]] = (p["external_id"], *meta[p["external_id"]])
    rows = [{"place_id": pid, "source": "mikvah_org", "external_id": ext, "url": url, "details": det, "seen_at": NOW}
            for pid, (ext, url, det) in src.items()]
    for k in range(0, len(rows), 300):
        db("place_sources?on_conflict=place_id,source", "POST", rows[k:k + 300], prefer="resolution=merge-duplicates")
    (OUT / f"{stamp}-applied.json").write_text(json.dumps({"matched_updated": before, "added": len(new_rows),
                                                           "sources": len(rows)}, ensure_ascii=False, indent=1) + "\n")
    print(f"matched and updated {len(before)}, added {len(new_rows)}, place_sources {len(rows)}")


if __name__ == "__main__":
    main()
