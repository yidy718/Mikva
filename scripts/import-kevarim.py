#!/usr/bin/env python3
"""Researched kivrei tzadikim lists (data/curated-kevarim/<region>.json) onto the map (category 'kever').

A kever is added when it is 'confirmed' or 'likely' AND its pin is the kever itself ('exact') or at least its
cemetery ('cemetery'; the place window then says the pin shows the cemetery). Pins known only to the town, and
'unclear' ones, are reported, not added. Two list entries within 40 m with alike names are one place (the first
wins). Each added kever gets a place_sources row (source 'curated') with the evidence. Re-running updates the same
rows (external_id 'kever:<country>:<town>:<name>').

  python3 scripts/import-kevarim.py --dry-run            # all lists, report only
  python3 scripts/import-kevarim.py poland israel        # apply these lists
"""
import json, math, re, sys, unicodedata, urllib.error, urllib.request
from datetime import date
from difflib import SequenceMatcher
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ENV = dict(l.split("=", 1) for l in (ROOT / ".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip(), ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
DATA = ROOT / "data" / "curated-kevarim"
OUT = Path.home() / ".cache" / "mikva-kevarim"
KEVER_TYPES = {"ohel", "grave", "cemetery"}
GENERIC = re.compile(r"\b(rabbi|rebbe|reb|rav|r|the|of|tomb|kever|grave|ohel|tzadik|tzaddik|hatzadik|ha|harav|"
                     r"rabbeinu|baba|holy|kevarim|kivrei)\b", re.I)


def db(path, method="GET", body=None, prefer=None):
    h = dict(HDR, **({"Prefer": prefer} if prefer else {}))
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=h,
                                 data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            t = r.read()
            return json.loads(t) if t else None
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path}: {e.code} {e.read().decode()[:400]}")


def meters(a, b, c, d):
    return 6371000 * math.hypot(math.radians(c - a), math.radians(d - b) * math.cos(math.radians(a)))


def core(name):
    # "(Tzfas old cemetery)" names where it is, not who: two kevarim there are not alike because of it
    s = unicodedata.normalize("NFKD", re.sub(r"\([^)]*\)", " ", name or "")).encode("ascii", "ignore").decode().lower()
    return " ".join(GENERIC.sub(" ", re.sub(r"[^a-z0-9 ]", " ", s)).split())


def alike(a, b):
    a, b = core(a), core(b)
    return bool(a and b) and (a in b or b in a or SequenceMatcher(None, a, b).ratio() >= 0.7)


def slug(*parts):
    s = ":".join(unicodedata.normalize("NFKD", p or "").encode("ascii", "ignore").decode().lower() for p in parts)
    return re.sub(r"[^a-z0-9:]+", "-", s).strip("-")[:200]


def yahrzeit(x):
    en, he = (x.get("yahrzeit") or "").strip(), (x.get("yahrzeit_he") or "").strip()
    return f"{en} ({he})" if en and he else (en or he or None)


def main():
    dry = "--dry-run" in sys.argv
    names = [a for a in sys.argv[1:] if not a.startswith("--")]
    files = [DATA / f"{n}.json" for n in names] if names else sorted(DATA.glob("*.json"))
    report = {"add": [], "town_only": [], "unclear": [], "no_pin": [], "same_place": [], "bad": []}
    plan, kept = [], []
    for f in files:
        d = json.loads(f.read_text())
        for x in d.get("kevarim", []):
            label = f"{x.get('name')} ({x.get('town')}, {x.get('country')})"
            lat, lon = x.get("lat"), x.get("lon")
            if not x.get("name") or not x.get("country"):
                report["bad"].append(f"{f.stem}: {label} - no name or country"); continue
            if x.get("confidence") not in ("confirmed", "likely"):
                report["unclear"].append(f"{label} - {x.get('confidence')}: {x.get('notes') or ''}"[:300]); continue
            if lat is None or lon is None or (lat == 0 and lon == 0):
                report["no_pin"].append(label); continue
            if x.get("location_precision") not in ("exact", "cemetery"):
                report["town_only"].append(label); continue
            twin = next((k for k in kept if meters(lat, lon, k["lat"], k["lon"]) < 40 and alike(k["name"], x["name"])
                         and not (k.get("wikidata") and x.get("wikidata") and k["wikidata"] != x["wikidata"])), None)
            if twin:
                report["same_place"].append(f"{label} = {twin['name']} ({meters(lat, lon, twin['lat'], twin['lon']):.0f} m)"); continue
            kept.append(x)
            plan.append((f.stem, x, d.get("checked")))
            report["add"].append(f"{f.stem}: {label} | {x.get('kever_type')} | {x['location_precision']} | "
                                 f"{x['confidence']} | {yahrzeit(x) or '-'}")

    out = [f"# Kevarim import {date.today()} ({'dry run' if dry else 'applied'})",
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
        ext = "kever:" + slug(x.get("country"), x.get("town"), x["name"])
        visiting = (x.get("visiting") or "").strip()
        if x["location_precision"] == "cemetery":
            visiting = ("The pin shows the cemetery; the kever is inside it. " + visiting).strip()
        row = {"category": "kever", "status": "approved", "is_operational": True,
               "name_en": x["name"], "name_he": x.get("name_he"),
               "address": x.get("address") or ", ".join(p for p in (x.get("town"), x.get("country")) if p),
               "latitude": round(float(x["lat"]), 7), "longitude": round(float(x["lon"]), 7),
               "kever_type": x.get("kever_type") if x.get("kever_type") in KEVER_TYPES else None,
               "yahrzeit": yahrzeit(x), "directions_parking": visiting or None,
               "phone": x.get("phone"), "website": x.get("website"), "hours_of_operation": {},
               "source": "curated", "external_id": ext}
        pid = db("places?on_conflict=source,external_id", "POST", [row],
                 prefer="resolution=merge-duplicates,return=representation")[0]["id"]
        url = (x.get("evidence") or [{}])[0].get("url") or (x.get("location_source") or {}).get("url")
        sources.append({"place_id": pid, "source": "curated", "external_id": ext, "url": url,
                        "details": {"region": region, "tzadik": x.get("tzadik"), "confidence": x.get("confidence"),
                                    "location_precision": x["location_precision"],
                                    "location_source": x.get("location_source"), "evidence": x.get("evidence"),
                                    "notes": x.get("notes"), "checked": checked}})
    for k in range(0, len(sources), 200):
        db("place_sources?on_conflict=place_id,source", "POST", sources[k:k + 200], prefer="resolution=merge-duplicates")
    print(f"applied: {len(plan)} kevarim, {len(sources)} sources")


if __name__ == "__main__":
    main()
