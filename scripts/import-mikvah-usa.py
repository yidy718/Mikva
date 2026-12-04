#!/usr/bin/env python3
"""Mikvah USA (mikvahusa.org): the mikvaos it built or renovated, matched to our mikvahs to fill in what we lack.

Usage: python3 scripts/import-mikvah-usa.py [--fetch] [--refetch] [--dry-run]

Source: wp-sitemap-posts-mikvaos-1.xml lists ~190 project pages (/mikvaos/<slug>/), US and Eretz Yisroel (and a
few in Panama, Quebec, Puerto Rico). Each page: mikvah name, location, Affiliated Congregation, Grand Opening year,
address, phone, and a status image (completed / ongoing). robots.txt allows them. Cache: ~/.cache/mikva-mikvah-usa/.
Its own "find a mikvah" links to mikvah.org and its "book an appointment" button goes nowhere. Its photos are
theirs: not copied (ask Mikvah USA first).

- Ongoing projects (not open yet) are only reported.
- A completed project is matched to our mikvah by phone (same digits), else by pin (US: Census geocode of its
  address) within 150 m. Matched: phone and a street address only where ours has none; a place_sources row
  (source 'mikvah_usa') with the congregation, year opened and page link, shown in the place window's mikvah box.
- Not matched, US, geocoded: added (source 'mikvah_usa', type 'unknown'). Elsewhere not matched: reported (Israel
  is the ministry list's; others have no reliable geocoder here).
Writes data/mikvah-usa/<date>-plan.json and <date>-applied.json (before-values).
"""
import gzip, html, json, math, re, sys, time, urllib.parse, urllib.request
from datetime import date, datetime, timezone
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip()
KEY = ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache/mikva-mikvah-usa"
SITEMAP = "https://www.mikvahusa.org/wp-sitemap-posts-mikvaos-1.xml"
GEOCACHE_FILE = Path.home() / ".cache" / "mikva-certifiers" / "geocode.json"
NOW = datetime.now(timezone.utc).isoformat()
OUT = Path("data/mikvah-usa")
US_STATE = re.compile(r",\s*([A-Z]{2})\b")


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


def clean(s):
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", s or ""))).strip()


def parse(page, url):
    rec = {"url": url, "slug": url.rstrip("/").rsplit("/", 1)[1]}
    for m in re.finditer(r'<div class="mtwl_set">(.*?)</div>', page, re.S):
        block = m.group(1)
        head = re.search(r'<p class="mika_head">(.*?)</p>', block, re.S)
        vals = [clean(v) for v in re.findall(r'class="mi_ttl">(.*?)</(?:p|li)>', block, re.S)]
        if not head:
            if vals:
                rec["name"] = vals[0]
            continue
        h = clean(head.group(1)).lower()
        if h == "mikvah location":
            rec["location"] = vals[0] if vals else ""
        elif h.startswith("affiliated"):
            rec["congregation"] = vals[0] if vals else ""
        elif "opening" in h or "renovat" in h or "completed" in h:
            rec["opened" if "opening" in h else "renovated"] = vals[0] if vals else ""
        elif h == "mikvah info":
            for v in vals:
                k, _, x = v.partition(":")
                if k.strip().lower() in ("address", "phone"):
                    rec[k.strip().lower()] = x.strip()
    st = re.search(r'mik_status">\s*<img src="[^"]*/(mu_pro_\w+)\.png', page)
    cls = re.search(r'mikvah_status-([\w-]+)', page)
    rec["status"] = (st.group(1).replace("mu_pro_", "") if st else "") or (cls.group(1) if cls else "")
    return rec


def fetch(refetch):
    CACHE.mkdir(parents=True, exist_ok=True)
    sm = CACHE / "sitemap.xml"
    if refetch or not sm.exists():
        sm.write_text(get(SITEMAP))
    for u in re.findall(r"<loc>([^<]+)</loc>", sm.read_text()):
        f = CACHE / (u.rstrip("/").rsplit("/", 1)[1] + ".json")
        if f.exists() and not refetch:
            continue
        try:
            f.write_text(json.dumps(parse(get(u), u), ensure_ascii=False))
        except Exception as e:  # noqa: BLE001 - report and go on
            print("fetch failed", u, e, file=sys.stderr)
        time.sleep(1.0)


def census(address):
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
    GEOCACHE_FILE.write_text(json.dumps(cache))
    time.sleep(0.5)
    return ll


def digits(p):
    d = re.sub(r"\D", "", p or "")
    return d[-9:] if len(d) >= 9 else ""


def meters(a, b, c, d):
    k = math.pi / 180
    x = (d - b) * k * math.cos((a + c) / 2 * k)
    return math.hypot(x, (c - a) * k) * 6371000


GENERIC = {"mikvah", "mikveh", "mikva", "mikvas", "mikvat", "the", "of", "at", "and", "community", "center", "mei",
           "association", "jewish", "chabad", "women", "womens", "society"}


def words(s):
    return {w for w in re.findall(r"[a-z]{3,}", (s or "").lower()) if w not in GENERIC}


def town_match(r, others, used):
    """No address on the page: our mikvah in the same town - the only one there, or the one whose name agrees."""
    town = re.split(r",|\s[A-Z]{2}$", r.get("location") or "")[0].strip().lower()
    if len(town) < 3:
        return None
    here = [p for p in others if p["id"] not in used and town in (p.get("address") or "").lower()]
    if len(here) == 1:
        return here[0], "town (only one)"
    agree = [p for p in here if words(r.get("name")) - words(town) & words(p["name_en"])]
    if len(agree) == 1:
        return agree[0], "town + name"
    return None


def where(r):
    loc = (r.get("location") or "") + " " + (r.get("address") or "") + " " + r["slug"]
    if re.search(r"eretz|israel", loc, re.I):
        return "israel"
    if re.search(r"united states|\bUSA\b", loc, re.I) or US_STATE.search(r.get("location") or "") \
            or re.search(r"\s(?:[A-Z]{2})$", r.get("location") or ""):
        return "us"
    return "other"


def main():
    dry = "--dry-run" in sys.argv
    if "--fetch" in sys.argv or "--refetch" in sys.argv:
        fetch("--refetch" in sys.argv)
    recs = [json.loads(f.read_text()) for f in sorted(CACHE.glob("*.json"))]
    have, off = [], 0
    while True:
        got = db("places?select=id,name_en,name_he,address,latitude,longitude,status,phone,source,external_id"
                 f"&category=eq.mikvah&order=id&limit=1000&offset={off}")
        have += got
        if len(got) < 1000:
            break
        off += 1000
    mine = {p["external_id"]: p for p in have if p["source"] == "mikvah_usa"}
    others = [p for p in have if p["source"] != "mikvah_usa"]
    by_phone = {}
    for p in others:
        if digits(p.get("phone")):
            by_phone.setdefault(digits(p["phone"]), []).append(p)
    plan, used = [], set()
    for r in recs:
        item = {"slug": r["slug"], "name": r.get("name"), "location": r.get("location"), "status": r.get("status"),
                "address": r.get("address"), "congregation": r.get("congregation"), "opened": r.get("opened")}
        plan.append(item)
        item["region"] = where(r)
        if r.get("status") not in ("complete", "completed"):
            item["action"] = "skip_not_completed"; continue
        if r["slug"] in mine:
            item["action"] = "already_imported"; continue
        ll = None
        if item["region"] == "us" and r.get("address"):
            ll = census(re.sub(r",?\s*United States$", "", r["address"]))
            if ll:
                item["lat"], item["lon"] = ll
        p = None
        cands = [c for c in by_phone.get(digits(r.get("phone")), []) if c["id"] not in used]
        if cands:
            p = min(cands, key=lambda c: meters(ll[0], ll[1], c["latitude"], c["longitude"]) if ll else 0)
            item["matched_by"] = "phone"
        elif ll:
            near = [(meters(ll[0], ll[1], c["latitude"], c["longitude"]), c) for c in others if c["id"] not in used]
            near = [x for x in near if x[0] <= 150]
            if near:
                d, p = min(near, key=lambda x: x[0])
                item["matched_by"] = f"pin {round(d)} m"
        if not p and item["region"] != "israel" and not r.get("address"):
            tm = town_match(r, others, used)
            if tm:
                p, item["matched_by"] = tm
        if p:
            used.add(p["id"])
            item.update(action="match_hidden" if p["status"] == "rejected" else "match", place_id=p["id"],
                        place=p["name_en"] or p["name_he"])
        elif item["region"] == "us" and ll:
            item["action"] = "add"
        else:
            item["action"] = f"not_matched_{item['region']}" + ("" if ll or item["region"] != "us" else "_no_geocode")
    counts = {}
    for it in plan:
        counts[it["action"]] = counts.get(it["action"], 0) + 1
    print(("DRY RUN " if dry else "") + json.dumps(counts, sort_keys=True))
    OUT.mkdir(parents=True, exist_ok=True)
    stamp = date.today().isoformat()
    (OUT / f"{stamp}-plan.json").write_text(json.dumps(plan, ensure_ascii=False, indent=1) + "\n")
    if dry:
        return

    by_slug = {r["slug"]: r for r in recs}
    live = {p["id"]: p for p in others}
    before, new_rows, src = [], [], {}
    for it in plan:
        r = by_slug[it["slug"]]
        details = {k: r.get(k) for k in ("name", "location", "congregation", "opened", "renovated", "address", "phone",
                                         "status")}
        if it["action"] == "match":
            p = live[it["place_id"]]
            upd = {}
            if r.get("phone") and not p.get("phone"):
                upd["phone"] = r["phone"]
            if r.get("address") and not re.search(r"\d", p.get("address") or ""):
                upd["address"] = re.sub(r",?\s*United States$", ", USA", r["address"])
            if upd:
                before.append({"id": p["id"], "before": {k: p.get(k) for k in upd}, "after": upd})
                db(f"places?id=eq.{p['id']}", "PATCH", upd)
            src[p["id"]] = (r["slug"], r["url"], details)
        elif it["action"] == "match_hidden":
            src[it["place_id"]] = (r["slug"], r["url"], details)
        elif it["action"] == "add":
            new_rows.append(({"name_en": r.get("name") or f'Mikvah, {r.get("location")}',
                              "address": re.sub(r",?\s*United States$", ", USA", r["address"]),
                              "latitude": round(it["lat"], 7), "longitude": round(it["lon"], 7),
                              "phone": r.get("phone") or None, "hours_of_operation": {}, "mikvah_type": "unknown",
                              "category": "mikvah", "status": "approved", "source": "mikvah_usa",
                              "external_id": r["slug"]}, r["url"], details))
    if new_rows:
        got = db("places?on_conflict=source,external_id", "POST", [x for x, _, _ in new_rows],
                 prefer="resolution=merge-duplicates,return=representation")
        meta = {x["external_id"]: (u, det) for x, u, det in new_rows}
        for p in got:
            src[p["id"]] = (p["external_id"], *meta[p["external_id"]])
    rows = [{"place_id": pid, "source": "mikvah_usa", "external_id": ext, "url": url, "details": det, "seen_at": NOW}
            for pid, (ext, url, det) in src.items()]
    if rows:
        db("place_sources?on_conflict=place_id,source", "POST", rows, prefer="resolution=merge-duplicates")
    (OUT / f"{stamp}-applied.json").write_text(json.dumps({"matched_updated": before, "added": len(new_rows),
                                                           "sources": len(rows)}, ensure_ascii=False, indent=1) + "\n")
    print(f"matched and updated {len(before)}, added {len(new_rows)}, place_sources {len(rows)}")


if __name__ == "__main__":
    main()
