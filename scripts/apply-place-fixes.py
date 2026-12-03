#!/usr/bin/env python3
"""Apply hand-checked fixes to places (address, name, pin) from a JSON list, saving before-values.

Usage: python3 scripts/apply-place-fixes.py data/<...>-fixes.json [--dry-run]
Each item: {"id", "why", "set": {column: value}, "pin": optional {"q" or "street"+"city", "cc", "max_m"}}.
A pin moves only when Nominatim finds the street in that town and it is within max_m of the current pin;
otherwise the text is fixed and the pin is left (reported). Writes <file>.applied.json with the before-values.
"""
import json, math, sys, time, urllib.parse, urllib.request
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip(), ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}


def db(path, method="GET", body=None):
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=HDR,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=60) as r:
        t = r.read()
        return json.loads(t) if t else None


def find(pin):
    params = {k: v for k, v in pin.items() if k in ("q", "street", "city")}
    q = urllib.parse.urlencode({**params, "countrycodes": pin["cc"], "format": "jsonv2", "limit": 1})
    req = urllib.request.Request("https://nominatim.openstreetmap.org/search?" + q,
                                 headers={"User-Agent": "mikvah-locator-import/1.0"})
    res = json.load(urllib.request.urlopen(req, timeout=30))
    time.sleep(1.1)
    return (float(res[0]["lat"]), float(res[0]["lon"]), res[0]["display_name"]) if res else None


def meters(a, b, c, d):
    p = math.pi / 180
    return 6371000 * math.hypot((d - b) * p * math.cos((a + c) / 2 * p), (c - a) * p)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry = "--dry-run" in sys.argv
    if len(args) != 1:
        sys.exit(__doc__)
    fixes = json.loads(Path(args[0]).read_text())
    ids = ",".join(f["id"] for f in fixes)
    live = {p["id"]: p for p in db(f"places?select=id,name_en,name_he,address,latitude,longitude&id=in.({ids})")}
    done = []
    for f in fixes:
        p = live.get(f["id"])
        if not p:
            print("missing", f["id"]); continue
        upd = {k: v for k, v in f["set"].items() if p.get(k) != v}
        if f.get("pin"):
            got = find(f["pin"])
            if got and meters(p["latitude"], p["longitude"], got[0], got[1]) <= f["pin"]["max_m"]:
                d = meters(p["latitude"], p["longitude"], got[0], got[1])
                upd.update(latitude=round(got[0], 7), longitude=round(got[1], 7))
                print(f"  pin {p['name_en']}: moved {d:.0f} m to {got[2][:70]}")
            else:
                print(f"  pin {p['name_en']}: left ({'not found' if not got else 'too far: ' + got[2][:60]})")
        if not upd:
            continue
        done.append({"id": p["id"], "why": f["why"], "before": {k: p.get(k) for k in upd}, "after": upd})
        print(p["name_en"], "->", upd)
        if not dry:
            db(f"places?id=eq.{p['id']}", "PATCH", upd)
    print(("DRY RUN: would change" if dry else "changed"), len(done), "places")
    if not dry:
        out = Path(args[0]).with_suffix(".applied.json")
        out.write_text(json.dumps(done, ensure_ascii=False, indent=1) + "\n")
        print("before-values saved to", out)


if __name__ == "__main__":
    main()
