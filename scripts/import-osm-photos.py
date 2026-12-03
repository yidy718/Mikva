#!/usr/bin/env python3
"""Attach open-data building photos to OSM places (places.external_photo = {url, credit, link}).

Sources, per OSM element tags: wikimedia_commons=File:..., image=<commons link or direct image URL>,
wikidata=Q.. -> its P18 (image) claim. Photos are served by Wikimedia (Special:FilePath, 800 px wide).
Usage: scripts/import-osm-photos.py /path/to/osm.json   (env from .env.local; --dry-run to only count)
"""
import json, os, re, sys, time, urllib.error, urllib.parse, urllib.request

UA = {"User-Agent": "MikvahLocator-photo-import/1.0"}
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
env = dict(l.strip().split("=", 1) for l in open(os.path.join(ROOT, ".env.local")) if "=" in l and not l.startswith("#"))
SB = env["NEXT_PUBLIC_SUPABASE_URL"].strip('"')
KEY = env["SUPABASE_SERVICE_ROLE_KEY"].strip('"')

def commons(name):
    name = urllib.parse.unquote(name).replace("_", " ").strip()
    name = re.sub(r"^(File|Image):", "", name, flags=re.I).strip()
    if not name or name.lower().startswith("category:"):
        return None
    f = name.replace(" ", "_")
    return {"url": f"https://commons.wikimedia.org/wiki/Special:FilePath/{urllib.parse.quote(f)}?width=800",
            "credit": "Wikimedia Commons", "link": f"https://commons.wikimedia.org/wiki/File:{urllib.parse.quote(f)}"}

def from_image_tag(v):
    v = v.split(";")[0].strip()
    m = re.search(r"commons\.wikimedia\.org/wiki/(File:[^?#]+)", v) or re.match(r"^(File:.+)$", v)
    if m:
        return commons(m.group(1))
    # upload.wikimedia.org/wikipedia/commons/a/ab/File.jpg  or  .../commons/thumb/a/ab/File.jpg/800px-File.jpg
    m = re.search(r"upload\.wikimedia\.org/wikipedia/commons/(?:thumb/)?[0-9a-f]/[0-9a-f]{2}/([^/?#]+\.(?:jpe?g|png|webp))", v, re.I)
    if m:
        return commons(m.group(1))
    return None  # other sites: not used (we only show Wikimedia Commons photos)

def wikidata_images(qids):
    out = {}
    qids = sorted(qids)
    for i in range(0, len(qids), 50):
        q = "|".join(qids[i:i + 50])
        url = f"https://www.wikidata.org/w/api.php?action=wbgetentities&ids={q}&props=claims&format=json"
        for attempt in range(8):
            try:
                data = json.load(urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60))
                break
            except urllib.error.HTTPError as e:
                wait = int(e.headers.get("Retry-After") or 0) or 20 * (attempt + 1)
                print(f"wikidata {e.code}, waiting {wait}s", file=sys.stderr); time.sleep(wait)
            except Exception as e:
                print("wikidata retry", e, file=sys.stderr); time.sleep(10)
        else:
            print(f"gave up on batch {i // 50}", file=sys.stderr); continue
        for qid, ent in data.get("entities", {}).items():
            for c in ent.get("claims", {}).get("P18", []):
                v = c.get("mainsnak", {}).get("datavalue", {}).get("value")
                if v:
                    out[qid] = commons(v); break
        time.sleep(3)
    return out

def main():
    src = [a for a in sys.argv[1:] if not a.startswith("--")][0]
    dry = "--dry-run" in sys.argv
    d = json.load(open(src))
    els = d["elements"] if isinstance(d, dict) else d
    photos, need_wd = {}, {}
    for e in els:
        t, ext = e.get("tags", {}), f'{e["type"]}/{e["id"]}'
        p = (commons(t["wikimedia_commons"]) if t.get("wikimedia_commons", "").lower().startswith("file:") else None) \
            or (from_image_tag(t["image"]) if "image" in t else None)
        if p:
            photos[ext] = p
        elif re.match(r"^Q\d+$", t.get("wikidata", "")):
            need_wd[ext] = t["wikidata"]
    wd = wikidata_images(set(need_wd.values()))
    for ext, q in need_wd.items():
        if wd.get(q):
            photos[ext] = wd[q]
    print(f"{len(els)} elements, {len(photos)} with a photo ({len(wd)} from wikidata)")
    if dry:
        for k in list(photos)[:5]: print(k, photos[k])
        return
    # only places we hold (source=osm); one PATCH per place, skip ones that already have this photo
    have = {}
    off = 0
    while True:
        req = urllib.request.Request(f"{SB}/rest/v1/places?select=id,external_id,external_photo&source=eq.osm&order=id&offset={off}&limit=1000",
                                     headers={"apikey": KEY, "Authorization": f"Bearer {KEY}"})
        rows = json.load(urllib.request.urlopen(req, timeout=120))
        for r in rows: have[r["external_id"]] = r
        if len(rows) < 1000: break
        off += 1000
    n = 0
    for ext, p in photos.items():
        r = have.get(ext)
        if not r or r.get("external_photo") == p:
            continue
        req = urllib.request.Request(f"{SB}/rest/v1/places?id=eq.{r['id']}", method="PATCH",
                                     data=json.dumps({"external_photo": p}).encode(),
                                     headers={"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json",
                                              "Prefer": "return=minimal"})
        urllib.request.urlopen(req, timeout=60); n += 1
    # photos from an earlier run that this run no longer gives (bad link, non-Commons site): remove
    cleared = 0
    for ext, r in have.items():
        if r.get("external_photo") and ext not in photos:
            req = urllib.request.Request(f"{SB}/rest/v1/places?id=eq.{r['id']}", method="PATCH",
                                         data=json.dumps({"external_photo": None}).encode(),
                                         headers={"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json",
                                                  "Prefer": "return=minimal"})
            urllib.request.urlopen(req, timeout=60); cleared += 1
    print(f"updated {n} places, cleared {cleared}")

main()
