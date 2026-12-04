#!/usr/bin/env python3
"""Researched shul lists (data/curated-shuls/<city>.json) onto the map.

Each listed shul is matched to one of ours nearby (OpenStreetMap pins often have a name but no street):
  - within 80 m and the names alike, or within 30 m and somewhat alike, or the same name within 400 m;
  - an importer-made name ("Shul, Borgerhout") within 25 m is the same building: it takes the community's name.
A match only fills what ours is missing (street address, Hebrew name, nusach, phone, website) and gets a
place_sources row (source 'curated') with the evidence. Shuls we don't have are added when 'confirmed' or 'likely';
'unclear' ones are reported, not added. Near-misses are listed for a look by hand (admin > Duplicates).

  python3 scripts/import-shuls.py antwerp --dry-run     # report only
  python3 scripts/import-shuls.py antwerp               # apply
"""
import json, math, re, sys, time, urllib.parse, urllib.request
from datetime import date
from difflib import SequenceMatcher
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ENV = dict(l.split("=", 1) for l in (ROOT / ".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY = ENV["NEXT_PUBLIC_SUPABASE_URL"].strip(), ENV["SUPABASE_SERVICE_ROLE_KEY"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache" / "mikva-shuls"
UA = {"User-Agent": "mikva-locator-shul-import/1.0 (+https://mikva.yidy.dev)"}
NUSACHS = {"ashkenaz", "sefard", "edot_hamizrach", "chabad", "other"}
GENERATED = re.compile(r"^(shul|synagogue)\s*,", re.I)
GENERIC = re.compile(r"\b(synagog(ue|e|a)?|sinagoga|zsinag[oó]ga|shul|beth?|beit|bet|ha|hamedrash|hamidrash|medrash|"
                     r"midrash|bais|beis|kehilla|kehilat|kahal|k'hal|congregation|of|the|de|van|antwerp(en)?)\b", re.I)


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
    s = re.sub(r"\(.*?\)", " ", (name or "").lower())
    s = GENERIC.sub(" ", s)
    return re.sub(r"[^a-z0-9א-ת]+", " ", s).strip()


def alike(a, b):
    a, b = core(a), core(b)
    if not a or not b:
        return 0.0
    words_a, words_b = set(a.split()), set(b.split())
    overlap = len(words_a & words_b) / max(1, min(len(words_a), len(words_b)))
    return max(SequenceMatcher(None, a, b).ratio(), overlap)


def geocode(address, city):
    CACHE.mkdir(parents=True, exist_ok=True)
    f = CACHE / ("geo-" + re.sub(r"[^a-z0-9]+", "-", address.lower())[:90] + ".json")
    if f.exists():
        r = json.loads(f.read_text())
    else:
        q = urllib.parse.urlencode({"q": address if city.lower() in address.lower() else f"{address}, {city}",
                                    "format": "jsonv2", "limit": 1})
        r = json.loads(urllib.request.urlopen(urllib.request.Request(
            f"https://nominatim.openstreetmap.org/search?{q}", headers=UA), timeout=60).read())
        f.write_text(json.dumps(r))
        time.sleep(1.1)   # Nominatim: max 1 request a second
    return (float(r[0]["lat"]), float(r[0]["lon"])) if r else (None, None)


def main():
    city = next((a for a in sys.argv[1:] if not a.startswith("--")), None) or sys.exit(__doc__)
    dry = "--dry-run" in sys.argv
    d = json.loads((ROOT / "data" / "curated-shuls" / f"{city}.json").read_text())
    s, n, w, e = d["area"]
    ours = db(f"places?select=id,name_en,name_he,address,latitude,longitude,nusach,phone,website,source,external_id"
              f"&category=eq.shul&status=eq.approved&latitude=gte.{s}&latitude=lte.{n}&longitude=gte.{w}&longitude=lte.{e}")
    report = {"matched": [], "added": [], "unclear": [], "unsure": [], "no_location": []}
    taken, plan = set(), []
    for x in d["places"]:
        ext = f"{city}:{re.sub(r'[^a-z0-9]+', '-', (x['name'] + ' ' + (x.get('address') or '')).lower()).strip('-')[:80]}"
        lat, lon = x.get("lat"), x.get("lon")
        if lat is None and x.get("address"):
            lat, lon = geocode(x["address"], d["city"])
        if lat is None:
            report["no_location"].append(x["name"]); continue
        if not (s <= lat <= n and w <= lon <= e):
            report["no_location"].append(f"{x['name']} (outside the city box: {lat:.4f},{lon:.4f})"); continue
        best, why = None, ""
        for p in ours:
            if p["id"] in taken:
                continue
            if p["source"] == "curated" and p["external_id"] == ext:
                best, why = p, "already from this list"; break
            m = meters(lat, lon, p["latitude"], p["longitude"])
            score = max(alike(p["name_en"], x["name"]), alike(p["name_he"], x.get("name_he")) if p["name_he"] else 0)
            ok = (GENERATED.match(p["name_en"] or "") and m < 25) or (m < 80 and score >= 0.6) or \
                 (m < 30 and score >= 0.4) or (m < 400 and score >= 0.9)
            if ok and (best is None or m < meters(lat, lon, best["latitude"], best["longitude"])):
                best, why = p, f"{m:.0f} m, names {score:.0%} alike"
        if best:
            taken.add(best["id"])
            upd = {}
            if not re.search(r"\d", best["address"] or "") and x.get("address"):
                upd["address"] = x["address"]
            if x.get("name_he") and not best["name_he"]:
                upd["name_he"] = x["name_he"]
            if x.get("nusach") in NUSACHS and not best["nusach"]:
                upd["nusach"] = x["nusach"]
            for k in ("phone", "website"):
                if x.get(k) and not best[k]:
                    upd[k] = x[k]
            if GENERATED.match(best["name_en"] or ""):
                upd["name_en"] = x["name"]
            report["matched"].append(f"{best['name_en']} <- {x['name']} ({why}): {', '.join(upd) or 'source only'}")
            plan.append(("match", best["id"], upd, x, ext))
            continue
        near = sorted(((meters(lat, lon, p["latitude"], p["longitude"]), p) for p in ours if p["id"] not in taken),
                      key=lambda t: t[0])
        if near and near[0][0] < 60 and alike(near[0][1]["name_en"], x["name"]) >= 0.35:
            report["unsure"].append(f"{x['name']} vs ours {near[0][1]['name_en']} ({near[0][0]:.0f} m)")
        if x.get("confidence") == "unclear":
            report["unclear"].append(f"{x['name']} ({x.get('notes') or ''})"[:160]); continue
        report["added"].append(f"{x['name']} | {x.get('address')} | {x.get('nusach')} | {x.get('confidence')}")
        plan.append(("add", None, {"lat": lat, "lon": lon}, x, ext))

    out = [f"# {d['city']} shuls, {date.today()} {'(dry run, nothing saved)' if dry else ''}", "",
           f"Listed: {len(d['places'])}. Matched to ours: {len(report['matched'])}. Added: {len(report['added'])}. "
           f"Unclear (not added): {len(report['unclear'])}. No location: {len(report['no_location'])}. "
           f"Near a shul of ours with a different name (check): {len(report['unsure'])}.", ""]
    for k, v in report.items():
        out += [f"## {k}"] + [f"- {l}" for l in v] + [""]
    CACHE.mkdir(parents=True, exist_ok=True)
    rep = CACHE / f"report-{city}-{date.today()}.md"
    rep.write_text("\n".join(out))
    print(out[2]); print(f"report: {rep}")
    if dry:
        return

    sources = []
    for action, pid, upd, x, ext in plan:
        details = {"confidence": x.get("confidence"), "community": x.get("community"), "notes": x.get("notes"),
                   "evidence": x.get("evidence"), "checked": d.get("checked")}
        if action == "match":
            if upd:
                db(f"places?id=eq.{pid}", "PATCH", upd)
        else:
            row = {"category": "shul", "status": "approved", "is_operational": True, "name_en": x["name"],
                   "name_he": x.get("name_he"), "address": x.get("address"), "latitude": round(upd["lat"], 7),
                   "longitude": round(upd["lon"], 7), "nusach": x.get("nusach") if x.get("nusach") in NUSACHS else None,
                   "phone": x.get("phone"), "website": x.get("website"), "hours_of_operation": {},
                   "source": "curated", "external_id": ext}
            pid = db("places?on_conflict=source,external_id", "POST", [row],
                     prefer="resolution=merge-duplicates,return=representation")[0]["id"]
        url = next((ev["url"] for ev in x.get("evidence") or [] if ev.get("kind") in ("community", "own_site")),
                   (x.get("evidence") or [{}])[0].get("url"))
        sources.append({"place_id": pid, "source": "curated", "external_id": ext, "url": url, "details": details})
    for k in range(0, len(sources), 200):
        db("place_sources?on_conflict=place_id,source", "POST", sources[k:k + 200], prefer="resolution=merge-duplicates")
    print(f"applied: {len(report['matched'])} matched, {len(report['added'])} added, {len(sources)} sources")


if __name__ == "__main__":
    main()
