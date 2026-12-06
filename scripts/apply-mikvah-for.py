#!/usr/bin/env python3
"""Apply the "who is this mikvah for" research (data/mikvah-review/<date>-mikvah-for.json) to live places.

Usage: python3 scripts/apply-mikvah-for.py data/mikvah-review/2026-12-03-mikvah-for.json [--dry-run] [--include-listing-only]

- women_only / men_only / separate_hours -> mikvah_type (only while it is still 'unknown': a visitor or admin
  may have set it since; never overwritten)
- historic / closed, and ids in HIDE below -> status 'rejected' (hidden; the OSM importers never bring a rejected place back)
- phone / website from the research -> filled in only where the place has none
- unknown -> nothing
- confidence 'neighborhood_default' (women_only for a mikvah.org listing in Brooklyn, Lakewood, Monsey, KJ: Yidy 2026-12-06) -> applied like confirmed
- confidence 'listing_only' (women_only only because the mikvah is on mikvah.org, the women's directory, and nothing
  about men was found) -> skipped unless --include-listing-only
Writes <file>.applied.json next to the input with the before-values of every row it changed (to undo by hand).
"""
import json, sys, urllib.request
from pathlib import Path

ENV = dict(l.split("=", 1) for l in Path(".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip()
KEY = ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}

# Not a mikvah at all (research notes): Congregation Mikveh Israel, Philadelphia, is the historic synagogue.
HIDE = {"Congregation Mikveh Israel"}
TYPES = {"women_only", "men_only", "separate_hours"}


def db(path, method="GET", body=None):
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=HDR,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=60) as r:
        t = r.read()
        return json.loads(t) if t else None


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry = "--dry-run" in sys.argv
    with_listing = "--include-listing-only" in sys.argv
    if len(args) != 1:
        sys.exit(__doc__)
    rows = json.loads(Path(args[0]).read_text())
    if not with_listing:
        rows = [r for r in rows if r.get("confidence") != "listing_only"]
    ids = ",".join(r["id"] for r in rows)
    live = {p["id"]: p for p in db(f"places?select=id,name_en,mikvah_type,status,phone,website&id=in.({ids})")}
    changes, counts = [], {}
    for r in rows:
        p = live.get(r["id"])
        if not p:
            print("missing", r["id"], r.get("name")); continue
        upd = {}
        v = r["verdict"]
        if v in TYPES and p["mikvah_type"] == "unknown":
            upd["mikvah_type"] = v
        if (v in ("historic", "closed") or p["name_en"] in HIDE) and p["status"] != "rejected":
            upd["status"] = "rejected"
        if r.get("phone") and not p.get("phone"):
            upd["phone"] = r["phone"]
        if r.get("website") and not p.get("website"):
            upd["website"] = r["website"]
        if not upd:
            continue
        for k in upd:
            counts[k] = counts.get(k, 0) + 1
        changes.append({"id": p["id"], "name": p["name_en"], "before": {k: p.get(k) for k in upd}, "after": upd})
        if not dry:
            db(f"places?id=eq.{p['id']}", "PATCH", upd)
    print(("DRY RUN: would change" if dry else "changed"), len(changes), "places;", counts)
    if not dry:
        out = Path(args[0]).with_suffix(".applied.json")
        out.write_text(json.dumps(changes, ensure_ascii=False, indent=1) + "\n")
        print("before-values saved to", out)


if __name__ == "__main__":
    main()
