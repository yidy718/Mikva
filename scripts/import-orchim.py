#!/usr/bin/env python3
"""Researched hachnasat orchim lists (data/curated-orchim/<region>.json) onto the map (category 'hachnasat_orchim').

A place is added when it is 'confirmed' or 'likely' AND its pin is the building ('exact') or its geocoded published
address ('address'). Town-only pins and 'unclear' ones are reported, not added. Two entries within 40 m with alike
names are one place (the first wins). `when` goes to the hours line, `how` to the directions line; each added place
gets a place_sources row (source 'curated') with the evidence. Re-running updates the same rows
(external_id 'orchim:<country>:<town>:<name>'). Private homes are never listed (the research brief excludes them).

  python3 scripts/import-orchim.py --dry-run              # all lists, report only
  python3 scripts/import-orchim.py north-america          # apply this list
"""
import importlib.util, json, sys
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
_spec = importlib.util.spec_from_file_location("kevarim", ROOT / "scripts" / "import-kevarim.py")
K = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(K)  # db, meters, alike, slug
DATA = ROOT / "data" / "curated-orchim"
OUT = Path.home() / ".cache" / "mikva-orchim"
HO_TYPES = {"meals", "lodging", "both"}


def main():
    dry = "--dry-run" in sys.argv
    names = [a for a in sys.argv[1:] if not a.startswith("--")]
    files = [DATA / f"{n}.json" for n in names] if names else sorted(DATA.glob("*.json"))
    report = {"add": [], "town_only": [], "unclear": [], "no_pin": [], "same_place": [], "bad": []}
    plan, kept = [], []
    for f in files:
        d = json.loads(f.read_text())
        for x in d.get("places", []):
            label = f"{x.get('name')} ({x.get('town')}, {x.get('country')})"
            lat, lon = x.get("lat"), x.get("lon")
            if not x.get("name") or not x.get("country") or x.get("ho_type") not in HO_TYPES:
                report["bad"].append(f"{f.stem}: {label} - no name, country or ho_type"); continue
            if x.get("confidence") not in ("confirmed", "likely"):
                report["unclear"].append(f"{label} - {x.get('confidence')}: {x.get('notes') or ''}"[:300]); continue
            if lat is None or lon is None or (lat == 0 and lon == 0):
                report["no_pin"].append(label); continue
            if x.get("location_precision") not in ("exact", "address"):
                report["town_only"].append(label); continue
            twin = next((k for k in kept if K.meters(lat, lon, k["lat"], k["lon"]) < 40 and K.alike(k["name"], x["name"])), None)
            if twin:
                report["same_place"].append(f"{label} = {twin['name']} ({K.meters(lat, lon, twin['lat'], twin['lon']):.0f} m)"); continue
            kept.append(x)
            plan.append((f.stem, x, d.get("checked")))
            report["add"].append(f"{f.stem}: {label} | {x.get('kind')} | {x['ho_type']} | {x['location_precision']} | "
                                 f"{x['confidence']} | {x.get('when') or '-'}")

    out = [f"# Hachnasat orchim import {date.today()} ({'dry run' if dry else 'applied'})",
           ", ".join(f"{k}: {len(v)}" for k, v in report.items())]
    for k, v in report.items():
        out += ["", f"## {k} ({len(v)})"] + [f"- {s}" for s in v]
    OUT.mkdir(parents=True, exist_ok=True)
    rep = OUT / f"report-{date.today()}.md"
    rep.write_text("\n".join(out) + "\n")
    print(out[1]); print(f"report: {rep}")
    if dry:
        return

    sources = []
    for region, x, checked in plan:
        ext = "orchim:" + K.slug(x.get("country"), x.get("town"), x["name"])
        row = {"category": "hachnasat_orchim", "status": "approved", "is_operational": True,
               "name_en": x["name"], "name_he": x.get("name_he"),
               "address": x.get("address") or ", ".join(p for p in (x.get("town"), x.get("country")) if p),
               "latitude": round(float(x["lat"]), 7), "longitude": round(float(x["lon"]), 7),
               "ho_type": x["ho_type"], "hours_of_operation": (x.get("when") or "").strip() or {},
               "directions_parking": (x.get("how") or "").strip() or None,
               "phone": x.get("phone"), "website": x.get("website"),
               "source": "curated", "external_id": ext}
        pid = K.db("places?on_conflict=source,external_id", "POST", [row],
                   prefer="resolution=merge-duplicates,return=representation")[0]["id"]
        url = x.get("website") or (x.get("evidence") or [{}])[0].get("url")
        sources.append({"place_id": pid, "source": "curated", "external_id": ext, "url": url,
                        "details": {"region": region, "kind": x.get("kind"), "run_by": x.get("run_by"),
                                    "confidence": x.get("confidence"), "location_precision": x["location_precision"],
                                    "location_source": x.get("location_source"), "evidence": x.get("evidence"),
                                    "notes": x.get("notes"), "checked": checked}})
    for k in range(0, len(sources), 200):
        K.db("place_sources?on_conflict=place_id,source", "POST", sources[k:k + 200], prefer="resolution=merge-duplicates")
    print(f"applied: {len(plan)} places, {len(sources)} sources")


if __name__ == "__main__":
    main()
