#!/usr/bin/env python3
"""Apply a web review of OSM food places (one JSON file per batch, written by research agents or by hand).

Usage: python3 scripts/apply-osm-review.py <review.json>... [--dry-run]

Each entry: {"id": <places.id>, "name", "verdict": kosher_shop|kosher_section|not_kosher|closed|unknown,
             "hechsher", "food_types", "evidence": [{url, says, date}], "notes"}
- not_kosher / closed -> status 'rejected' (hidden; import-osm-places.py never brings a rejected place back)
- kosher_shop         -> no 'kosher_section' tag, food_types from the review, and a place_sources row
                         (source 'curated', confidence 'likely') holding the evidence: the place window shows it,
                         and import-osm-places.py leaves places with such a row alone
- kosher_section / unknown -> unchanged
Only rows that are still source=osm are touched.
"""
import json, os, sys, urllib.parse, urllib.request
from datetime import date, datetime, timezone
from pathlib import Path

DRY = "--dry-run" in sys.argv
FILES = [a for a in sys.argv[1:] if not a.startswith("--")]
env = dict(l.split("=", 1) for l in Path(__file__).resolve().parent.parent.joinpath(".env.local").read_text().splitlines()
           if "=" in l and not l.startswith("#"))
SB, KEY = env["NEXT_PUBLIC_SUPABASE_URL"].strip(), env["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}


def db(path, method="GET", body=None, prefer=None):
    h = dict(HDR)
    if prefer: h["Prefer"] = prefer
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=h,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=60) as r:
        txt = r.read().decode()
        return json.loads(txt) if txt else None


def hechsher_id(name):
    if not name: return None
    v = urllib.parse.quote('"' + name.replace('"', '') + '"')     # quoted: names with commas or brackets break or=()
    rows = db(f"hechshers?select=id,name,short_name&or=(name.ilike.{v},short_name.ilike.{v})")
    return rows[0]["id"] if len(rows or []) == 1 else None


def main():
    today = date.today().isoformat()
    counts = {}
    for f in FILES:
        for r in json.loads(Path(f).read_text()):
            v = r.get("verdict", "unknown")
            counts[v] = counts.get(v, 0) + 1
            if v not in ("not_kosher", "closed", "kosher_shop"): continue
            rows = db(f"places?select=id,name_en,source,kosher_tags,food_types,hechsher_ids&id=eq.{r['id']}")
            if not rows or rows[0]["source"] != "osm":
                print("  skip (gone or not osm):", r.get("name")); continue
            p = rows[0]
            if v in ("not_kosher", "closed"):
                print(f"  hide  {p['name_en']}  ({v}: {(r.get('notes') or '')[:90]})")
                if not DRY: db(f"places?id=eq.{p['id']}", "PATCH", {"status": "rejected"})
                continue
            hid = hechsher_id(r.get("hechsher"))
            patch = {"kosher_tags": [t for t in (p["kosher_tags"] or []) if t != "kosher_section"],
                     "food_types": r.get("food_types") or p["food_types"] or ["grocery"]}
            if hid and hid not in (p["hechsher_ids"] or []): patch["hechsher_ids"] = (p["hechsher_ids"] or []) + [hid]
            if r.get("hechsher") and not hid: patch["hechsher_other"] = r["hechsher"]
            ev = r.get("evidence") or []
            src = {"place_id": p["id"], "source": "curated", "external_id": f"osm-review:{p['id']}",
                   "url": next((e.get("url") for e in ev if e.get("url")), None),
                   "details": {"hechsher": r.get("hechsher"), "hechsher_short": r.get("hechsher"), "confidence": "likely",
                               "notes": r.get("notes"), "checked": today, "evidence": ev, "review": "osm"},
                   "seen_at": datetime.now(timezone.utc).isoformat()}
            print(f"  shop  {p['name_en']}  hechsher={r.get('hechsher')}  ({(r.get('notes') or '')[:80]})")
            if not DRY:
                db(f"places?id=eq.{p['id']}", "PATCH", patch)
                db("place_sources?on_conflict=place_id,source", "POST", [src], "resolution=merge-duplicates")
    print("verdicts:", counts, "(dry run)" if DRY else "")


if __name__ == "__main__":
    main()
