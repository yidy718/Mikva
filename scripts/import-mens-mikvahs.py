#!/usr/bin/env python3
"""Men's mikvahs (and both-use ones) from community lists onto the map: data/curated-mens-mikvahs/<date>.json.

Each entry's published address is geocoded with OpenStreetMap Nominatim (https://nominatim.org/release-docs/latest/api/Search/;
at most 1 request a second, a real User-Agent, results cached in ~/.cache/mikva-mens-mikvahs; data (c) OpenStreetMap
contributors, ODbL). An entry is added (category 'mikvah', source 'curated', mikvah_type men_only / separate_hours)
only when:
- it has a street address (location_precision 'address'), and the geocode found the building (a house number, or a
  named amenity / building / office), not just the street or town; `geocode_query` overrides the text looked up;
- no approved mikvah is within NEAR_M of it. If there is one, it is the same mikvah or the same complex: reported, not
  added - unless the entry says `not_same_as_near` (a different building close by, with the reason).
Re-running updates the same rows (external_id 'mensmikvah:<slug>'). Each added place gets a place_sources row with the source.

  python3 scripts/import-mens-mikvahs.py data/curated-mens-mikvahs/2026-12-06.json --dry-run
  python3 scripts/import-mens-mikvahs.py data/curated-mens-mikvahs/2026-12-06.json
"""
import importlib.util, json, sys, time, urllib.parse, urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
_spec = importlib.util.spec_from_file_location("kevarim", ROOT / "scripts" / "import-kevarim.py")
K = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(K)  # db, meters, slug
CACHE = Path.home() / ".cache" / "mikva-mens-mikvahs"
UA = "mikva-locator-mens-mikvahs/1.0 (+https://mikva.yidy.dev)"
NEAR_M = 80
POI = {"amenity", "building", "office", "place_of_worship"}  # a named place the geocoder knows, not a street


def geocode(q):
    CACHE.mkdir(parents=True, exist_ok=True)
    f = CACHE / (K.slug(q)[:150] + ".json")
    if f.exists():
        return json.loads(f.read_text())
    url = "https://nominatim.openstreetmap.org/search?" + urllib.parse.urlencode(
        {"q": q, "format": "jsonv2", "limit": 1, "addressdetails": 1, "accept-language": "en"})
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=60) as r:
        j = json.loads(r.read())
    f.write_text(json.dumps(j, ensure_ascii=False))
    time.sleep(1.1)
    return j


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry = "--dry-run" in sys.argv
    if len(args) != 1:
        sys.exit(__doc__)
    d = json.loads(Path(args[0]).read_text())
    have, off = [], 0
    while True:
        b = K.db(f"places?select=id,name_en,address,latitude,longitude,mikvah_type,source&category=eq.mikvah"
                 f"&status=eq.approved&latitude=not.is.null&order=id&limit=1000&offset={off}")
        have += b; off += 1000
        if len(b) < 1000:
            break
    add, near, skip = [], [], []
    for x in d["places"]:
        label = f"{x['name']} ({x['address']})"
        if x.get("location_precision") != "address":
            skip.append(f"{label} - no street address"); continue
        g = geocode(x.get("geocode_query") or x["address"])
        if not g:
            skip.append(f"{label} - address not found"); continue
        g = g[0]
        if not (g.get("address") or {}).get("house_number") and not (g.get("name") and g.get("category") in POI):
            skip.append(f"{label} - geocode is not the building: {g.get('addresstype')}/{g.get('type')} {g.get('display_name', '')[:80]}"); continue
        lat, lon = float(g["lat"]), float(g["lon"])
        close = sorted((K.meters(lat, lon, p["latitude"], p["longitude"]), p) for p in have
                       if abs(p["latitude"] - lat) < 0.01 and K.meters(lat, lon, p["latitude"], p["longitude"]) < NEAR_M)
        if close and not x.get("not_same_as_near"):
            m, p = close[0]
            near.append(f"{label} - {m:.0f} m from '{p['name_en']}' ({p['mikvah_type']}, {p['source']})"); continue
        add.append((x, lat, lon, g.get("display_name")))
    print(f"add {len(add)}, already a mikvah near {len(near)}, skipped {len(skip)}")
    for x, lat, lon, dn in add:
        print("  ADD", x["for"], "|", x["name"], "|", dn[:90])
    for s in near:
        print("  NEAR", s)
    for s in skip:
        print("  SKIP", s)
    if dry:
        return
    sources = []
    for x, lat, lon, dn in add:
        ext = "mensmikvah:" + K.slug(x["name"], x["address"])
        row = {"category": "mikvah", "status": "approved", "is_operational": True, "name_en": x["name"],
               "address": x["address"], "latitude": round(lat, 7), "longitude": round(lon, 7),
               "mikvah_type": x["for"], "hours_of_operation": (x.get("hours") or "").strip() or {},
               "phone": x.get("phone"), "website": None, "source": "curated", "external_id": ext}
        pid = K.db("places?on_conflict=source,external_id", "POST", [row],
                   prefer="resolution=merge-duplicates,return=representation")[0]["id"]
        sources.append({"place_id": pid, "source": "curated", "external_id": ext, "url": x.get("source_url"),
                        "details": {"list": Path(args[0]).name, "for": x["for"], "hours": x.get("hours"),
                                    "geocode": dn, "checked": d.get("checked")}})
    if sources:
        K.db("place_sources?on_conflict=place_id,source", "POST", sources, prefer="resolution=merge-duplicates")
    print(f"applied: {len(add)} places")


if __name__ == "__main__":
    main()
