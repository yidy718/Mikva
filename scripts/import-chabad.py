#!/usr/bin/env python3
"""Import Chabad centers (shuls / Chabad houses, and Chabad mikvehs) from the Chabad.org center directory.

Usage: python3 scripts/import-chabad.py [--fetch] [--refetch] [--dry-run]

Source: chabad.org's center directory feed. robots.txt disallows /api/ but explicitly allows
/api/v2/chabadorg/centers/ (checked 2026-12-03). The list (/centers/) gives ~4,250 centers with lat/long and type;
/centers/<id> gives the full record: street address, phone, website, Hebrew name and the services it lists.
Cache: ~/.cache/mikva-chabad/ (list.json, centers/<id>.json). --fetch fetches missing records (1 a second),
--refetch fetches the list and every record again.

What is imported:
- a place to daven: center type Chabad House / Campus Chabad House / Synagogue / Jewish Community Center / Israeli
  Center / Russian Jewry Center / Young Professionals / Kollel, or any center that lists the 'Synagogue' service
  -> category 'shul', nusach 'chabad'. Schools, camps, seminaries, publishers etc. are left out.
- center type 'Mikveh' -> category 'mikvah' (type unknown: shows under Women). A Chabad house that only lists a
  'Mikveh' service is not given a mikvah: the mikvah is often in another building.
- 'Mikveh (for men)' service on a shul -> mens_mikvah = true (only while nobody has said).
- 'ADA/Wheelchair Accessible' -> accessibility_info (only where empty).
- Left out: centers whose location chabad.org marks approximate, or with no street address (pin would be the city).
  Two kept centers within 30 m of each other: one place (a Synagogue or Chabad House wins).
Matching (shuls / mikvahs we already have, any status): within 150 m and the names agree (a shared distinctive word,
or ours says Chabad / Lubavitch / חב"ד), or within 40 m and ours has no real name ("Synagogue", "בית כנסת", empty).
Matched: nusach 'chabad' if not set, phone / website / Hebrew name only where empty, a generic name is replaced,
mens_mikvah only while null; a place_sources row (source 'chabad'). Hidden (rejected) places stay hidden.
Added: source 'chabad', external_id = chabad.org center id, status approved. last_verified_at is left empty: the
directory is kept by the centers themselves but says nothing about when minyanim run.
Writes data/chabad/<date>-plan.json (every center and what happened) and <date>-applied.json (before-values).
"""
import json, math, re, sys, time, urllib.request
from datetime import date, datetime, timezone
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip()
KEY = ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache/mikva-chabad"
API = "https://www.chabad.org/api/v2/chabadorg/centers/"
NOW = datetime.now(timezone.utc).isoformat()
OUT = Path("data/chabad")

SHUL_TYPES = {"Chabad House", "Campus Chabad House", "Synagogue", "Jewish Community Center", "Israeli Center",
              "Russian Jewry Center", "Young Professionals", "Kollel"}
GENERIC = {"chabad", "lubavitch", "of", "the", "and", "at", "center", "centre", "jewish", "house", "synagogue", "shul",
           "congregation", "cong", "beth", "beit", "bais", "bet", "community", "chabadlubavitch", "torah", "rohr",
           "kehilat", "kehillat", "בית", "כנסת", "חבד", "חב\"ד", "של", "מרכז", "ישיבת", "beis", "for", "in", "chabad's"}
NO_NAME = re.compile(r'^(synagogue|shul|בית כנסת|בית הכנסת|beit knesset|beth knesset|beit kneset|sinagoga|synagoge|'
                     r'synagogue \(.*\)|)$', re.I)
CHABADISH = re.compile(r'chabad|lubavitch|חב"?ד|habad|jabad', re.I)
# place-name words: two shuls of one town share them ("Chabad of Brooklyn Heights" is not "Brooklyn Heights Synagogue")
PLACEISH = {"israel", "yisrael", "young", "new", "york", "greater", "north", "south", "east", "west", "upper", "lower",
            "city", "county", "university", "valley", "beach", "park", "heights", "hills", "village", "downtown",
            "central", "regional", "headquarters", "student", "students", "life", "united", "jerusalem", "tel", "aviv"}
NO_NAME_EN = re.compile(r'^(synagogue|shul|בית כנסת|בית הכנסת)\s*,', re.I)  # "Shul, West Bloomfield Township": a generated name
SAME_SPOT_M = 30  # a center this close to a shul of ours we could not match is set aside, not stacked on it


def db(path, method="GET", body=None, prefer=None):
    h = {**HDR, **({"Prefer": prefer} if prefer else {})}
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=h,
                                 data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            t = r.read()
            return json.loads(t) if t else None
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path[:60]}: {e.code} {e.read()[:500]!r}")


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0", "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()


def fetch(refetch):
    (CACHE / "centers").mkdir(parents=True, exist_ok=True)
    if refetch or not (CACHE / "list.json").exists():
        (CACHE / "list.json").write_bytes(get(API))
    rows = json.loads((CACHE / "list.json").read_text())["data"]
    todo = [r for r in rows if wanted_type(r)]
    n = 0
    for r in todo:
        f = CACHE / "centers" / f"{r['id']}.json"
        if f.exists() and not refetch:
            continue
        try:
            f.write_bytes(get(API + r["id"]))
        except Exception as e:  # noqa: BLE001 - report and go on
            print("fetch failed", r["id"], e, file=sys.stderr)
        n += 1
        if n % 200 == 0:
            print(n, "fetched", file=sys.stderr)
        time.sleep(1.0)


def wanted_type(r):
    t = (r.get("center-type") or {}).get("name")
    return t in SHUL_TYPES or t == "Mikveh" or t is None


def words(s):
    s = re.sub(r"[^\w֐-׿\"]+", " ", (s or "").lower())
    return {w for w in s.split() if len(w) > 2 and w not in GENERIC and w not in PLACEISH}


def own_words(d):
    """Words of the center's own name that name the shul, not the place: 'Chabad of <town>' says only where it is."""
    names = []
    for n in (d["name"], d.get("native-name") or ""):
        n = re.sub(r"(chabad|lubavitch|חב\"?ד)([\s-]+(lubavitch|chabad))?\s+(of|at|in|on|ב|של)\b[^-–|]*", " ", n, flags=re.I)
        names.append(n)
    return (words(names[0]) | words(names[1])) - words(d.get("city"))


def meters(a, b, c, d):
    k = math.pi / 180
    x = (d - b) * k * math.cos((a + c) / 2 * k)
    return math.hypot(x, (c - a) * k) * 6371000


def address(a):
    zip_ = (a.get("zip-code") or "").strip()
    if re.fullmatch(r"0+|1234567|12345|00000", zip_):
        zip_ = ""
    region = " ".join(x for x in [(a.get("state") or "").strip(), zip_] if x)
    parts = [(a.get("address-line1") or "").strip(), (a.get("city") or "").strip(), region, (a.get("country") or "").strip()]
    return ", ".join(p for p in parts if p)


def website(u):
    u = (u or "").strip()
    if not u or " " in u or "." not in u:
        return None
    return u if u.startswith("http") else "https://" + u


def all_places(cat):
    out, off = [], 0
    sel = "id,name_en,name_he,latitude,longitude,status,phone,website,nusach,mens_mikvah,accessibility_info,source,external_id"
    while True:
        got = db(f"places?select={sel}&category=eq.{cat}&order=id&limit=1000&offset={off}")
        out += got
        if len(got) < 1000:
            return out
        off += 1000


def plan_centers():
    rows = json.loads((CACHE / "list.json").read_text())["data"]
    centers, plan = [], []
    for r in rows:
        t = (r.get("center-type") or {}).get("name")
        if not wanted_type(r):
            continue
        f = CACHE / "centers" / f"{r['id']}.json"
        if not f.exists():
            plan.append({"id": r["id"], "name": r["name"].strip(), "action": "not_fetched"}); continue
        d = json.loads(f.read_text())
        services = {s["name"] for s in d.get("services") or []}
        cat = "mikvah" if t == "Mikveh" else "shul" if (t in SHUL_TYPES or "Synagogue" in services) else None
        item = {"id": d["id"], "name": d["name"].strip(), "type": t, "city": d.get("city")}
        plan.append(item)
        if not cat:
            item["action"] = "skip_not_a_shul"; continue
        if t is None and not CHABADISH.search(d["name"] + " " + (d.get("native-name") or "")) and "Synagogue" not in services:
            item["action"] = "skip_not_a_shul"; continue
        a = d.get("address") or {}
        co = d.get("coordinates") or {}
        if d.get("location-is-approximate") or not (a.get("address-line1") or "").strip() or not co.get("latitude"):
            item["action"] = "skip_no_street"; continue
        item.update(category=cat, lat=co["latitude"], lon=co["longitude"])
        centers.append((item, d, services))
    # two kept centers in one spot: one place
    rank = {"Synagogue": 0, "Chabad House": 1, "Campus Chabad House": 2}
    centers.sort(key=lambda c: rank.get(c[0]["type"], 9))
    kept = []
    for c in centers:
        dup = next((k for k in kept if k[0]["category"] == c[0]["category"] and
                    meters(c[0]["lat"], c[0]["lon"], k[0]["lat"], k[0]["lon"]) < 30), None)
        if dup:
            c[0]["action"] = "same_spot_as"; c[0]["same_as"] = dup[0]["id"]
            dup[2].update(c[2])  # services of both
        else:
            kept.append(c)
    return plan, kept


def match(item, d, places):
    best = None
    mine = own_words(d)
    for p in places:
        dist = meters(item["lat"], item["lon"], p["latitude"], p["longitude"])
        if dist > 150:
            continue
        theirs = f'{p["name_en"] or ""} {p["name_he"] or ""}'
        agree = (mine & (words(p["name_en"]) | words(p["name_he"]))) or CHABADISH.search(theirs) or p.get("nusach") == "chabad"
        en = (p["name_en"] or "").strip()
        unnamed = dist <= 40 and (NO_NAME.match(en) or NO_NAME_EN.match(en)) and (NO_NAME.match((p["name_he"] or "").strip()) or NO_NAME_EN.match((p["name_he"] or "").strip()))
        if agree or unnamed:
            score = dist - (100 if agree else 0)
            if not best or score < best[0]:
                best = (score, dist, p, bool(unnamed and not agree))
    return best


def main():
    dry = "--dry-run" in sys.argv
    if "--fetch" in sys.argv or "--refetch" in sys.argv:
        fetch("--refetch" in sys.argv)
    plan, kept = plan_centers()
    have = {"shul": all_places("shul"), "mikvah": all_places("mikvah")}
    mine = {p["external_id"]: p for cat in have.values() for p in cat if p["source"] == "chabad"}
    used = {}
    for item, d, services in kept:
        if d["id"] in mine:
            item["action"] = "already_imported"; item["place_id"] = mine[d["id"]]["id"]; continue
        m = match(item, d, [p for p in have[item["category"]] if p["source"] != "chabad"])
        if m:
            _, dist, p, rename = m
            if p["id"] in used:  # one of ours already taken by a nearer/better center
                if dist <= SAME_SPOT_M:
                    item.update(action="near_existing", place_id=p["id"], place=p["name_en"] or p["name_he"], dist_m=round(dist)); continue
                item["action"] = "add"; item["note"] = f"near {p['id']} (taken)"; continue
            used[p["id"]] = item["id"]
            item.update(action="match_hidden" if p["status"] == "rejected" else "match", place_id=p["id"],
                        place=p["name_en"] or p["name_he"], dist_m=round(dist), rename=rename)
        else:
            near = min(((meters(item["lat"], item["lon"], p["latitude"], p["longitude"]), p) for p in have[item["category"]]
                        if abs(p["latitude"] - item["lat"]) < 0.001 and abs(p["longitude"] - item["lon"]) < 0.0015),
                       default=None, key=lambda t: t[0])
            if near and near[0] <= SAME_SPOT_M:
                # same building as one of ours with another name (Chabad of Brooklyn Heights = Cong. B'nai Avraham):
                # don't stack a second pin; listed in the plan to fix by hand
                item.update(action="near_existing", place_id=near[1]["id"], place=near[1]["name_en"] or near[1]["name_he"],
                            dist_m=round(near[0]))
            else:
                item["action"] = "add"
    counts = {}
    for it in plan:
        k = it["action"] + ("" if it.get("category") in (None, "shul") else "_" + it["category"])
        counts[k] = counts.get(k, 0) + 1
    print(("DRY RUN " if dry else "") + json.dumps(counts, sort_keys=True))
    OUT.mkdir(parents=True, exist_ok=True)
    stamp = date.today().isoformat()
    (OUT / f"{stamp}-plan.json").write_text(json.dumps(plan, ensure_ascii=False, indent=1) + "\n")
    if dry:
        return

    live = {p["id"]: p for cat in have.values() for p in cat}
    before, new_rows, src = [], [], {}
    for item, d, services in kept:
        details = {"name": d["name"].strip(), "native_name": d.get("native-name"), "type": item["type"],
                   "address": d.get("address"), "phone": (d.get("phone-number") or {}).get("number"),
                   "website": d.get("url"), "services": sorted(services)}
        phone = (d.get("phone-number") or {}).get("number") or None
        site = website(d.get("url"))
        he = (d.get("native-name") or "").strip() or None
        acc = "Wheelchair accessible (Chabad.org)" if "ADA/Wheelchair Accessible" in services else None
        mens = True if (item["category"] == "shul" and "Mikveh (for men)" in services) else None
        if item["action"] == "match":
            p = live[item["place_id"]]
            upd = {}
            if item["category"] == "shul" and not p.get("nusach"): upd["nusach"] = "chabad"
            if phone and not p.get("phone"): upd["phone"] = phone
            if site and not p.get("website"): upd["website"] = site
            if he and not p.get("name_he"): upd["name_he"] = he
            if item["rename"]: upd["name_en"] = d["name"].strip()
            if mens and p.get("mens_mikvah") is None: upd["mens_mikvah"] = True
            if acc and not p.get("accessibility_info"): upd["accessibility_info"] = acc
            if upd:
                before.append({"id": p["id"], "before": {k: p.get(k) for k in upd}, "after": upd})
                db(f"places?id=eq.{p['id']}", "PATCH", upd)
            src[p["id"]] = (d["id"], details)
        elif item["action"] in ("match_hidden", "already_imported"):  # a re-run refreshes their source row
            src[item["place_id"]] = (d["id"], details)
        elif item["action"] == "add":
            row = {"name_en": d["name"].strip(), "name_he": he, "address": address(d["address"]),
                   "latitude": round(item["lat"], 7), "longitude": round(item["lon"], 7), "phone": phone,
                   "website": site, "hours_of_operation": {}, "accessibility_info": acc, "category": item["category"],
                   "mikvah_type": "unknown", "status": "approved", "source": "chabad", "external_id": d["id"],
                   "nusach": None, "mens_mikvah": None}  # every row of one POST needs the same keys (PostgREST)
            if item["category"] == "shul":
                row.update(nusach="chabad", mens_mikvah=mens)
            new_rows.append((row, details))
    for k in range(0, len(new_rows), 200):
        chunk = new_rows[k:k + 200]
        got = db("places?on_conflict=source,external_id", "POST", [r for r, _ in chunk],
                 prefer="resolution=merge-duplicates,return=representation")
        det = {r["external_id"]: x for r, x in chunk}
        for p in got:
            src[p["id"]] = (p["external_id"], det[p["external_id"]])
    rows = [{"place_id": pid, "source": "chabad", "external_id": ext, "url": API + ext, "details": det, "seen_at": NOW}
            for pid, (ext, det) in src.items()]
    for k in range(0, len(rows), 300):
        db("place_sources?on_conflict=place_id,source", "POST", rows[k:k + 300], prefer="resolution=merge-duplicates")
    (OUT / f"{stamp}-applied.json").write_text(json.dumps({"matched_updated": before, "added": len(new_rows),
                                                           "sources": len(rows)}, ensure_ascii=False, indent=1) + "\n")
    print(f"matched and updated {len(before)}, added {len(new_rows)}, place_sources {len(rows)}")


if __name__ == "__main__":
    main()
