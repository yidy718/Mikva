#!/usr/bin/env python3
"""Import mikvahs from OpenStreetMap into Supabase (source='osm', idempotent on external_id).

Usage: python3 scripts/import-osm-mikvahs.py [--dry-run]
Reads NEXT_PUBLIC_SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, NEXT_PUBLIC_MAPBOX_TOKEN from .env.local.
Rows go in as status='approved', mikvah_type from OSM female/male tags or the name, else 'unknown'.
Address: OSM addr:* tags, else Mapbox reverse geocoding.
"""
import json, re, sys, time, urllib.error, urllib.parse, urllib.request
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY, MAPBOX = ENV["NEXT_PUBLIC_SUPABASE_URL"], ENV["SUPABASE_SERVICE_ROLE_KEY"], ENV["NEXT_PUBLIC_MAPBOX_TOKEN"]
DRY = "--dry-run" in sys.argv
UA = {"User-Agent": "mikvah-locator-import/1.0"}
GEO_HEADERS = {**UA, "Referer": "https://mikva.vercel.app/"}  # the public Mapbox token is URL-restricted

QUERY = """[out:json][timeout:270];(nwr["amenity"="mikveh"];nwr["building"="mikveh"];nwr["mikveh"];
nwr["name"~"mikv|mikwe|mikve|מקוה|מקווה",i];);out center tags;"""
WORD = re.compile(r"\b(mikvah|mikveh|mikva|mikve|mikwe|mikvaot|mikvot)\b", re.I)
HEB = re.compile(r"^\s*(ה?מקוו?ה)(\s|$)")
SKIP_KEYS = ("shop", "craft", "historic", "tourism", "information", "disused:amenity", "ruins", "place",
             "highway", "landuse", "railway", "public_transport")
SKIP_AMENITY = ("school", "kindergarten", "bar", "restaurant", "cafe", "bus_station")


def fetch_osm():
    data = urllib.parse.urlencode({"data": QUERY}).encode()
    req = urllib.request.Request("https://overpass-api.de/api/interpreter", data=data, headers=UA)
    return json.load(urllib.request.urlopen(req, timeout=300))["elements"]


def is_mikvah(t):
    name = t.get("name", "") or t.get("name:he", "") or t.get("name:en", "")
    if any(k in t for k in SKIP_KEYS) or t.get("amenity") in SKIP_AMENITY:
        return False
    tagged = t.get("amenity") in ("mikveh", "mikvah") or t.get("building") in ("mikveh", "mikvah") or "mikveh" in t
    if not (tagged or WORD.search(name) or HEB.match(name)):
        return False
    if re.search(r"ישראל|school|tafel|museum", name, re.I) and not tagged:
        return False
    return True


def mikvah_type(t):
    name = " ".join(t.get(k, "") for k in ("name", "name:he", "name:en")).lower()
    f, m = t.get("female") == "yes", t.get("male") == "yes"
    kind = t.get("mikveh:type", "") + t.get("mikveh", "")
    if f and m: return "separate_hours"
    if f or "נשים" in name or "women" in name or "women" in kind: return "women_only"
    if m or "גברים" in name or "men's" in name or "men" == kind: return "men_only"
    return "unknown"


def osm_address(t):
    street = " ".join(x for x in (t.get("addr:housenumber"), t.get("addr:street")) if x)
    parts = [street, t.get("addr:city"), t.get("addr:postcode"), t.get("addr:country")]
    return ", ".join(p for p in parts if p)


def reverse_geocode(lat, lon):
    """-> (full address, town) in English, or ("", "")."""
    url = (f"https://api.mapbox.com/geocoding/v5/mapbox.places/{lon},{lat}.json"
           f"?types=address,poi,neighborhood,locality,place&limit=1&language=en&access_token={MAPBOX}")
    try:
        f = json.load(urllib.request.urlopen(urllib.request.Request(url, headers=GEO_HEADERS), timeout=20))["features"]
    except Exception as e:
        print("  geocode failed", lat, lon, e)
        return "", ""
    if not f:
        return "", ""
    town = next((c["text"] for c in f[0].get("context", []) if c["id"].split(".")[0] in ("place", "locality")), "")
    if f[0]["id"].split(".")[0] in ("place", "locality"):
        town = f[0]["text"]
    return f[0]["place_name"], town


def main():
    els = [e for e in fetch_osm() if is_mikvah(e.get("tags", {}))]
    rows = []
    for e in els:
        t = e["tags"]
        lat = e.get("lat") or e.get("center", {}).get("lat")
        lon = e.get("lon") or e.get("center", {}).get("lon")
        name = t.get("name") or t.get("name:he") or t.get("name:en") or ""
        he = t.get("name:he") or (name if re.search("[א-ת]", name) else None)
        geo_addr, town = reverse_geocode(lat, lon)
        generic = lambda n: bool(re.fullmatch(r"\s*(the )?(mikvah|mikveh|mikva|mikve|mikwe)\s*", n or "", re.I))
        latin = name if name and not re.search("[א-ת]", name) else None
        en = next((n for n in (t.get("name:en"), latin) if n and not generic(n)), None) or (f"Mikvah, {town}" if town else "Mikvah")
        addr = osm_address(t) or geo_addr or f"{lat:.5f}, {lon:.5f}"
        rows.append({
            "name_en": en, "name_he": he, "address": addr, "latitude": round(lat, 8), "longitude": round(lon, 8),
            "phone": t.get("phone") or t.get("contact:phone"), "website": t.get("website") or t.get("contact:website"),
            "mikvah_type": mikvah_type(t), "status": "approved", "source": "osm",
            "external_id": f'{e["type"]}/{e["id"]}',
        })
        time.sleep(0.05)
    print(len(rows), "mikvahs from OSM;", {k: sum(r["mikvah_type"] == k for r in rows) for k in set(r["mikvah_type"] for r in rows)})
    if DRY:
        for r in rows[:15]: print(" ", r["name_en"], "|", r["name_he"], "|", r["address"], "|", r["mikvah_type"])
        return
    req = urllib.request.Request(f"{SB}/rest/v1/mikvahs?on_conflict=source,external_id", data=json.dumps(rows).encode(),
        headers={"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json",
                 "Prefer": "resolution=merge-duplicates,return=minimal"}, method="POST")
    try:
        print("upsert:", urllib.request.urlopen(req, timeout=120).status)
    except urllib.error.HTTPError as e:
        sys.exit(f"upsert failed {e.code}: {e.read().decode()[:500]}")


if __name__ == "__main__":
    main()
