#!/usr/bin/env python3
"""Give places a street address where ours has none ("Homestead, Pennsylvania, United States", "Podil, Ukraine").

Reverse-geocodes the pin with OpenStreetMap Nominatim (https://nominatim.org/release-docs/latest/api/Reverse/; usage
policy: at most 1 request a second, a real User-Agent, results cached - data (c) OpenStreetMap contributors, ODbL) and
keeps the answer only when it is a street within MAX_M of our pin. Only `address` changes; before/after go to
data/addresses/<date>-applied.json.

  python3 scripts/fill-addresses.py --dry-run [--limit 40]    # look first (writes the plan)
  python3 scripts/fill-addresses.py [--limit N]               # apply
"""
import json, math, re, sys, time, urllib.parse, urllib.request
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ENV = dict(l.split("=", 1) for l in (ROOT / ".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip(), ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache" / "mikva-addresses"
OUT = ROOT / "data" / "addresses"
UA = "mikva-locator-address-fill/1.0 (+https://mikva.yidy.dev)"
MAX_M = 30
STREETISH = re.compile(r"\b(street|st|avenue|ave|road|rd|lane|ln|drive|dr|boulevard|blvd|way|place|pl|court|ct|"
                       r"rue|calle|avenida|strasse|straße|ulica|vulytsia|ulitsa|via|rambla|chemin|allée)\b|רחוב|שדרות|ул\.?|вулиця",
                       re.I)


def db(path, method="GET", body=None):
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=HDR,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=60) as r:
        t = r.read()
        return json.loads(t) if t else None


def meters(a, b, c, d):
    return 6371000 * math.hypot(math.radians(c - a), math.radians(d - b) * math.cos(math.radians(a)))


def reverse(pid, lat, lon):
    f = CACHE / f"{pid}.json"
    if f.exists():
        return json.loads(f.read_text())
    q = urllib.parse.urlencode({"lat": f"{lat:.7f}", "lon": f"{lon:.7f}", "format": "jsonv2", "zoom": 18,
                                "addressdetails": 1, "accept-language": "en"})
    req = urllib.request.Request(f"https://nominatim.openstreetmap.org/reverse?{q}", headers={"User-Agent": UA})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                j = json.loads(r.read())
            break
        except Exception as e:  # noqa: BLE001 - back off and retry, then give up on this one
            if attempt == 2:
                print("reverse failed", pid, e, file=sys.stderr)
                return None
            time.sleep(5 * (attempt + 1))
    f.write_text(json.dumps(j, ensure_ascii=False))
    time.sleep(1.1)  # Nominatim policy: max 1 request / second
    return j


def street_address(j, lat, lon):
    """'12 Main Street, Town, 12345, Country' when Nominatim found a street within MAX_M of our pin."""
    a = (j or {}).get("address") or {}
    road = a.get("road") or a.get("pedestrian") or a.get("footway") or a.get("street")
    if not road:
        return None, None
    try:
        dist = meters(lat, lon, float(j["lat"]), float(j["lon"]))
    except (KeyError, ValueError):
        return None, None
    if dist > MAX_M:
        return None, round(dist)
    town = a.get("city") or a.get("town") or a.get("village") or a.get("suburb") or a.get("municipality")
    first = f'{a["house_number"]} {road}' if a.get("house_number") else road
    parts = [first, town, a.get("postcode"), a.get("country")]
    return ", ".join(p for p in parts if p), round(dist)


def main():
    dry = "--dry-run" in sys.argv
    limit = int(sys.argv[sys.argv.index("--limit") + 1]) if "--limit" in sys.argv else None
    CACHE.mkdir(parents=True, exist_ok=True)
    rows, off = [], 0
    while True:
        r = db(f"places?select=id,name_en,address,latitude,longitude,source&status=eq.approved&order=id&limit=1000&offset={off}")
        rows += r
        off += 1000
        if len(r) < 1000:
            break
    todo = [r for r in rows if not re.search(r"\d", r["address"] or "")]
    if limit:
        todo = todo[:limit]
    print(f"{len(todo)} places without a street number", file=sys.stderr)
    plan, counts = [], {}
    for i, p in enumerate(todo, 1):
        j = reverse(p["id"], p["latitude"], p["longitude"])
        new, dist = street_address(j, p["latitude"], p["longitude"])
        action = "fill" if new else ("too_far" if dist else "no_street")
        if new and not re.search(r"\d", new.split(",")[0]):
            # only a street, no house number: worth it when ours has no street at all, not to swap one street for another
            action = "has_street_already" if STREETISH.search(p["address"] or "") else "fill_street_only"
        counts[action] = counts.get(action, 0) + 1
        plan.append({"id": p["id"], "name": p["name_en"], "before": p["address"], "after": new, "dist_m": dist, "action": action})
        if i % 200 == 0:
            print(i, counts, file=sys.stderr, flush=True)
    OUT.mkdir(parents=True, exist_ok=True)
    stamp = date.today().isoformat()
    (OUT / f"{stamp}-plan.json").write_text(json.dumps(plan, ensure_ascii=False, indent=1) + "\n")
    print(("DRY RUN " if dry else "") + json.dumps(counts, sort_keys=True))
    if dry:
        return
    done = []
    for it in plan:
        if it["action"] in ("fill", "fill_street_only"):
            db(f"places?id=eq.{it['id']}", "PATCH", {"address": it["after"]})
            done.append({k: it[k] for k in ("id", "before", "after", "dist_m")})
    (OUT / f"{stamp}-applied.json").write_text(json.dumps(done, ensure_ascii=False, indent=1) + "\n")
    print(f"addresses filled: {len(done)}")


if __name__ == "__main__":
    main()
