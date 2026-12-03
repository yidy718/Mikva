#!/usr/bin/env python3
"""Exact pins for kosher places in Mexico from INEGI's DENUE (the national business directory: every business with
its street, number and coordinates). OSM has almost no house numbers in Mexico City, so the importer often pins a
place on the middle of its street; this moves it to its building.

Usage: python3 scripts/denue-pins.py [--dry-run]
Needs DENUE_TOKEN in .env.local (free key: inegi.org.mx/app/api/denue/tokenVerify/tokenverify.html).

For each approved KMD place, and each researched place in greater Mexico City (never one a user or owner placed):
  1. DENUE business with the same name within 1.5 km of the current pin
  2. else a DENUE business at the same street + number (any business in that building)
  3. else between the two nearest numbers on the same street (same side: odd/even), if they are close in number
A new pin more than 2 km from the old one is not used. Every move is written to data/denue-pins-<date>.json.
"""
import json, math, re, sys, time, unicodedata, urllib.parse, urllib.request
from datetime import date
from pathlib import Path

DRY = "--dry-run" in sys.argv
ROOT = Path(__file__).resolve().parent.parent
env = dict(l.split("=", 1) for l in (ROOT / ".env.local").read_text().splitlines() if "=" in l and not l.startswith("#"))
SB, KEY, TOKEN = env["NEXT_PUBLIC_SUPABASE_URL"].strip(), env["SUPABASE_SERVICE_ROLE_KEY"].strip(), env["DENUE_TOKEN"].strip()
HDR = {"apikey": KEY, "Authorization": f"Bearer {KEY}", "Content-Type": "application/json"}
CACHE = Path.home() / ".cache/mikva-certifiers/denue"; CACHE.mkdir(parents=True, exist_ok=True)


def db(path, method="GET", body=None):
    req = urllib.request.Request(f"{SB}/rest/v1/{path}", method=method, headers=HDR,
                                 data=json.dumps(body).encode() if body is not None else None)
    with urllib.request.urlopen(req, timeout=60) as r:
        t = r.read().decode(); return json.loads(t) if t else None


def denue_around(lat, lon):
    """Every DENUE business within 1.5 km of a 0.01-degree cell centre (cached per cell)."""
    cl, co = round(lat, 2), round(lon, 2)
    f = CACHE / f"{cl:.2f},{co:.2f}.json"
    if not f.exists():
        u = f"https://www.inegi.org.mx/app/api/denue/v1/consulta/Buscar/todos/{cl:.6f},{co:.6f}/1500/{TOKEN}"   # 6 decimals: "19.39" finds nothing
        with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=120) as r:
            f.write_bytes(r.read())
        time.sleep(0.5)
    try: return json.loads(f.read_text())
    except ValueError: return []


def plain(s):
    s = unicodedata.normalize("NFKD", s or "").encode("ascii", "ignore").decode().upper()
    return re.sub(r"\s+", " ", re.sub(r"[^A-Z0-9 ]", " ", s)).strip()


STREET_WORDS = r"\b(AVENIDA|AV|CALLE|C|BOULEVARD|BLVD|PASEO|PSO|PRIVADA|PRIV|CERRADA|CDA|CIRCUITO|CTO|PROLONGACION|PROL|CARRETERA|CAMINO|ANDADOR|RETORNO|CALZADA|GENERAL|GRAL|DE LA|DE LAS|DE LOS|DEL|DE|LA|LAS|LOS|EL)\b"


def street_key(s):
    return re.sub(r"\s+", " ", re.sub(STREET_WORDS, " ", plain(s))).strip()


def parse(address):
    """'Avenida Stim 1358, Lomas del Chamizal, ...' -> ('STIM', 1358)"""
    first = address.split(",")[0]
    m = re.match(r"\s*(.*?\D)\s*(?:No\.?\s*)?#?\s*(\d+)", first, re.I)
    if not m: return None, None
    return street_key(m.group(1)), int(m.group(2))


NAME_NOISE = r"\b(SUCURSAL|SUC|KOSHER|KASHER|KOCHER|MEHADRIN|RESTAURANTE|RESTAURANT|PASTELERIA|PANADERIA|TORTILLERIA|SA DE CV|S A|THE|EL|LA|LOS|LAS)\b"


def name_key(s):
    return re.sub(r"\s+", " ", re.sub(NAME_NOISE, " ", plain(re.sub(r"\(.*?\)", "", s or "")))).strip()


def alike(a, b):
    a, b = name_key(a), name_key(b)
    if not a or not b: return 0
    if a == b: return 1
    short, long_ = sorted((a, b), key=len)
    # one name inside the other counts only if it is most of it ('KOSHER CLICK' / 'KOSHER CLICK MX'), not one word of
    # a longer name ('POLANCO' inside 'EMET POLANCO', 'MEXICANO' inside 'INSTITUTO MEXICANO DE LA PAREJA')
    if re.search(rf"\b{re.escape(short)}\b", long_) and len(short) >= 0.6 * len(long_) and len(short) >= 5: return 1
    ta, tb = set(a.split()), set(b.split())
    return len(ta & tb) / max(len(ta), len(tb))


def km(a, b):
    return math.hypot((a[0] - b[0]) * 111.2, (a[1] - b[1]) * 111.2 * math.cos(math.radians(a[0])))


def num(x):
    m = re.match(r"\d+", x.get("Num_Exterior") or "")
    return int(m.group()) if m else None


def find(p):
    here = (p["latitude"], p["longitude"])
    rows = denue_around(*here)
    for r in rows:
        try: r["_ll"] = (float(r["Latitud"]), float(r["Longitud"]))
        except (TypeError, ValueError): r["_ll"] = None
    rows = [r for r in rows if r["_ll"]]
    named = sorted(((alike(p["name_en"], r["Nombre"]), r) for r in rows if km(here, r["_ll"]) <= 1.5), key=lambda t: -t[0])
    street, n = parse(p["address"])
    same_street = [r for r in rows if street and street_key(r["Calle"]) == street and num(r) is not None]
    strong = [r for sc, r in named if sc >= 0.99]
    on_street = [r for r in strong if street and street_key(r["Calle"]) == street]
    if on_street or (strong and not street):
        r = (on_street or strong)[0]
        return r["_ll"], f"name: {r['Nombre']} ({r['Calle']} {r['Num_Exterior']})"
    if n is not None:
        at = [r for r in same_street if num(r) == n]
        if at: return at[0]["_ll"], f"building: {at[0]['Calle']} {at[0]['Num_Exterior']} ({at[0]['Nombre'][:40]})"
        side = [r for r in same_street if num(r) % 2 == n % 2] or same_street
        lo = max((r for r in side if num(r) < n), key=num, default=None)
        hi = min((r for r in side if num(r) > n), key=num, default=None)
        if lo and hi and num(hi) - num(lo) <= 60:
            t = (n - num(lo)) / (num(hi) - num(lo))
            ll = tuple(lo["_ll"][i] + t * (hi["_ll"][i] - lo["_ll"][i]) for i in (0, 1))
            return ll, f"between {lo['Calle']} {num(lo)} and {num(hi)}"
        near = [r for r in side if abs(num(r) - n) <= 4]
        if near:
            r = min(near, key=lambda r: abs(num(r) - n))
            return r["_ll"], f"next door: {r['Calle']} {r['Num_Exterior']}"
    # the same name on another street (KMD's address may be old): only close by
    strong = [r for r in strong if km(here, r["_ll"]) <= 1.0]
    if strong:
        r = strong[0]
        return r["_ll"], f"name, other street: {r['Nombre']} ({r['Calle']} {r['Num_Exterior']})"
    return None, None


def main():
    q = ("places?select=id,name_en,address,latitude,longitude,source,place_sources(source,external_id)"
         "&status=eq.approved&category=eq.food&latitude=gte.14.5&latitude=lte.32.8&longitude=gte.-118.5&longitude=lte.-86.5")
    # KMD places, and researched places in greater Mexico City. The tourist towns' researched places were pinned by
    # hand from street corners, and short names there match the wrong business ('Kosher Tulum' -> 'TULUM')
    cdmx = lambda p: 19.0 <= p["latitude"] <= 19.7 and -99.5 <= p["longitude"] <= -98.9
    places = [p for p in db(q) if p["source"] == "kmd" or (p["source"] == "curated" and cdmx(p))]
    moves, missed = [], []
    for p in places:
        try: ll, how = find(p)
        except Exception as e: ll, how = None, f"error {e}"
        if not ll: missed.append(p["name_en"]); continue
        d = km((p["latitude"], p["longitude"]), ll)
        if d < 0.02: continue
        if d > 2:
            print(f"  far   {p['name_en'][:30]:30} {d:5.2f} km  {how}  (not used)"); continue
        moves.append({"id": p["id"], "name": p["name_en"], "address": p["address"], "from": [p["latitude"], p["longitude"]],
                      "to": [round(ll[0], 7), round(ll[1], 7)], "km": round(d, 3), "how": how})
        print(f"  move  {p['name_en'][:30]:30} {d:5.2f} km  {how}")
        if not DRY: db(f"places?id=eq.{p['id']}", "PATCH", {"latitude": ll[0], "longitude": ll[1]})
    out = ROOT / f"data/denue-pins-{date.today().isoformat()}.json"
    if not DRY: out.write_text(json.dumps(moves, ensure_ascii=False, indent=1) + "\n")
    print(f"{len(places)} places: {len(moves)} moved, {len(missed)} not found in DENUE" + (" (dry run)" if DRY else f" -> {out.name}"))
    print("  not found:", ", ".join(missed))


if __name__ == "__main__":
    main()
