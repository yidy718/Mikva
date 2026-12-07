#!/usr/bin/env python3
"""Link every place to its city and neighborhood (Yidy 2026-12-06), using GeoNames (CC BY 4.0).

  python3 scripts/assign-areas.py            # compute + upload areas and places.city_id / neighborhood_id
  python3 scripts/assign-areas.py --dry-run  # compute and print a summary only

Needs ~/data/geonames/{placesP.tsv, alt_he_yi.tsv, admin1CodesASCII.txt}; build them with:
  cd ~/data/geonames && curl -sO https://download.geonames.org/export/dump/allCountries.zip \
    && curl -sO https://download.geonames.org/export/dump/alternateNamesV2.zip \
    && curl -sO https://download.geonames.org/export/dump/admin1CodesASCII.txt \
    && unzip -p allCountries.zip | awk -F'\t' '$7=="P"' > placesP.tsv \
    && unzip -p alternateNamesV2.zip alternateNamesV2.txt | awk -F'\t' '$3=="he" || $3=="yi"' > alt_he_yi.tsv
City = nearest town, big cities weighted by population, a small "town" inside a big city folded into it, New York City
split into its boroughs. Neighborhood = best-known GeoNames neighborhood within 1.5 km (housing projects skipped).
"""
import ast, json, math, re, subprocess, sys
from collections import Counter, defaultdict
from pathlib import Path
D = str(Path.home() / 'data/geonames') + '/'
ROOT = Path(__file__).resolve().parent.parent
def sql(q):
    f = Path('/tmp') / 'assign-areas.sql'
    f.write_text(q)
    r = subprocess.run(['python3', str(ROOT / 'scripts/apply-migration.py'), str(f)], capture_output=True, text=True)
    if r.returncode: sys.exit(r.stdout + r.stderr)
    return r.stdout
places = ast.literal_eval(sql("select id, category::text cat, latitude::float lat, longitude::float lng, address from places "
                              "where status in ('approved','pending') and latitude is not null"))
CELL = 0.25
def cell(lat, lng): return (int(math.floor(lat / CELL)), int(math.floor(lng / CELL)))
need = set()
for p in places:
    a, b = cell(p['lat'], p['lng'])
    for i in (-1, 0, 1):
        for j in (-1, 0, 1): need.add((a + i, b + j))
LETTERS = re.compile(r'[א-ת]'); NIQQUD = re.compile(r'[֑-ׇ]')
admin1 = {}
for l in open(D + 'admin1CodesASCII.txt', encoding='utf-8'):
    f = l.rstrip('\n').split('\t'); admin1[f[0]] = f[1]
# official Hebrew (he) names, then Yiddish (yi): preferred first, then short, without vowel points
alt = defaultdict(list)
for l in open(D + 'alt_he_yi.tsv', encoding='utf-8'):
    f = l.rstrip('\n').split('\t')
    if f[7] == '1' or f[6] == '1' and False: continue  # skip historic
    name = NIQQUD.sub('', f[3]).strip()
    if not LETTERS.search(name): continue
    alt[int(f[1])].append(((0 if f[2] == 'he' else 1), (0 if f[4] == '1' else 1), (1 if f[5] == '1' else 0), len(name), name))
def hebrew(gid, field):
    if alt.get(gid): return sorted(alt[gid])[0][-1]
    c = [NIQQUD.sub('', n).strip() for n in field.split(',') if LETTERS.search(n)]
    c = [n for n in c if not re.search(r'[A-Za-z]', n)]
    return min(c, key=len) if c else None
SKIP = {'PPLQ', 'PPLH', 'PPLW', 'PPLCH', 'PPLR', 'PPLS', 'STLMT'}
JUNK_HOOD = re.compile(r'\b(Houses|Apartments|Apts|Projects?|Trailer|Mobile Home|Condominiums?|Estates|Terrace|Towers?|Gardens|Village Apartments|Heights Apartments|Court)\b', re.I)
grid = defaultdict(list)
for l in open(D + 'placesP.tsv', encoding='utf-8'):
    f = l.rstrip('\n').split('\t')
    code = f[7]
    if code in SKIP: continue
    lat, lng = float(f[4]), float(f[5])
    c = cell(lat, lng)
    if c not in need: continue
    if code == 'PPLX' and JUNK_HOOD.search(f[1]): continue
    gid = int(f[0])
    grid[c].append(dict(id=gid, name=f[1], he=None, raw_alt=f[3], lat=lat, lng=lng, code=code, cc=f[8], a1=admin1.get(f'{f[8]}.{f[10]}'), a2=f[11], pop=int(f[14] or 0), nalt=len(f[3].split(',')) if f[3] else 0))
def km(a, b, c, d): return 6371 * math.hypot(math.radians(c - a), math.radians(d - b) * math.cos(math.radians(a)))
def near(lat, lng):
    a, b = cell(lat, lng)
    for i in (-1, 0, 1):
        for j in (-1, 0, 1):
            for g in grid.get((a + i, b + j), ()): yield km(lat, lng, g['lat'], g['lng']), g
BROOKLYN_ZIP_HOOD = {'11211': 'Williamsburg', '11249': 'Williamsburg', '11206': 'Williamsburg', '11205': 'Williamsburg',
                     '11219': 'Borough Park', '11204': 'Borough Park', '11213': 'Crown Heights', '11225': 'Crown Heights',
                     '11230': 'Midwood'}
POSTAL_TOWN_COVERS = {('Monroe', 'Kiryas Joel')}   # (name in the address, village it also covers)
NYC_BORO = {'047': 'Brooklyn', '081': 'Queens', '005': 'The Bronx', '085': 'Staten Island', '061': 'Manhattan'}
boro = {}
for cellv in grid.values():
    for g in cellv:
        if g['cc'] == 'US' and g['a1'] == 'New York' and g['name'] in NYC_BORO.values() and g['code'].startswith('PPLA'): boro[g['name']] = g
heb_names = {gid: sorted(v)[0][-1] for gid, v in alt.items()}
out = []; used = {}
for p in places:
    best = None; hood = None
    for dist, g in near(p['lat'], p['lng']):
        if g['code'] == 'PPLX':
            if dist <= 1.5:
                s = dist / (1 + 0.35 * math.log(1 + g['nalt']))
                if hood is None or s < hood[0]: hood = (s, g)
            continue
        if g['code'] == 'PPLL' or dist > 25: continue
        score = dist / (1 + 0.5 * math.log10(1 + g['pop'] / 1000))
        if best is None or score < best[0]: best = (score, g)
    c = best[1] if best else None; h = hood[1] if hood else None
    # the address names the town ("352 Laurel Ave, Lakewood, NJ"): trust it over a tiny GeoNames place nearby
    segs = {x.strip().lower() for x in (p.get('address') or '').split(',') if x.strip()}
    named = [g for dist, g in near(p['lat'], p['lng']) if dist <= 20 and g['code'] not in ('PPLX', 'PPLL')
             and (g['name'].lower() in segs or (heb_names.get(g['id']) or '') in segs) and (not c or g['cc'] == c['cc'])]
    if named:
        g = max(named, key=lambda g: g['pop'])
        # a post-office town that also serves a village of its own: "Monroe, NY 10950" mail goes to Kiryas Joel too
        if c and (g['name'], c['name']) in POSTAL_TOWN_COVERS: named = []
        elif not c or g['id'] != c['id']: c = g
    # a small "town" inside a big city (Qiryat HaYovel in Jerusalem): use the big city
    if c and c['pop'] < 30000:
        for dist, g in near(p['lat'], p['lng']):
            if g['code'] in ('PPLX', 'PPLL') or g['pop'] < 300000 or g['a1'] != c['a1'] or g['cc'] != c['cc']: continue
            if dist <= math.sqrt(g['pop'] / (math.pi * 4000)): c = g; break
    if c and c['name'] == 'New York City' and c['cc'] == 'US':
        name = NYC_BORO.get(h['a2']) if h else None
        if not name:  # nearest borough point
            name = min(boro, key=lambda n: km(p['lat'], p['lng'], boro[n]['lat'], boro[n]['lng'])) if boro else None
        if name in boro: c = boro[name]
    # the nearest neighborhood point can be the wrong side of a line people draw differently ("Fort Greene" for Lee Ave):
    # in the frum parts of Brooklyn the zip code says it, if that neighborhood is near
    z = re.search(r'\b(\d{5})(?:-\d{4})?\s*(?:,\s*(?:USA|United States))?\s*$', p.get('address') or '')
    want = BROOKLYN_ZIP_HOOD.get(z.group(1)) if z and c and c['name'] == 'Brooklyn' else None
    if want and (not h or h['name'] != want):
        g = next((g for dist, g in sorted(near(p['lat'], p['lng']), key=lambda t: t[0])
                  if g['code'] == 'PPLX' and g['name'] == want and dist <= 2.5), None)
        if g: h = g
    if h and c and h['cc'] != c['cc']: h = None
    for g in (c, h):
        if g: used[g['id']] = g
    out.append(dict(id=p['id'], city_id=c and c['id'], hood_id=h and h['id']))
for g in used.values():
    g['he'] = hebrew(g['id'], g.pop('raw_alt')); g.pop('nalt', None)
# a neighborhood's city: the city most of its places are in
parent = defaultdict(Counter)
for o in out:
    if o['hood_id'] and o['city_id']: parent[o['hood_id']][o['city_id']] += 1
print('places', len(out), 'with city', sum(1 for o in out if o['city_id']), 'with neighborhood',
      sum(1 for o in out if o['hood_id']), 'areas', len(used))
if '--dry-run' in sys.argv: sys.exit()

import unicodedata
def tidy(n):  # GeoNames' scholarly spellings -> everyday English (Petaẖ Tiqva -> Petah Tiqva)
    n = unicodedata.normalize('NFC', n)
    for a, b in {'ẖ': 'h', 'Ḥ': 'H', 'ḥ': 'h', 'Ẕ': 'Tz', 'ẕ': 'tz', '‘': "'", '’': "'", 'ʼ': "'", 'ʻ': "'", 'ʿ': "'", 'ʾ': "'"}.items():
        n = n.replace(a, b)
    return unicodedata.normalize('NFC', n.replace('\u0331', ''))
def q(v): return 'null' if v is None else "'" + str(v).replace("'", "''") + "'"
rows = [f"({g['id']},{q('neighborhood' if g['code'] == 'PPLX' else 'city')},{q(tidy(g['name']))},{q(g['he'])},{q(g['cc'])},"
        f"{q(g['a1'])},{g['lat']},{g['lng']},{g['pop']})" for g in used.values()]
for i in range(0, len(rows), 2000):
    sql("insert into areas (id, kind, name, name_he, country_code, admin1, latitude, longitude, population) values "
        + ",".join(rows[i:i + 2000]) + " on conflict (id) do update set kind = excluded.kind, "
        "name_he = coalesce(areas.name_he, excluded.name_he), country_code = excluded.country_code, admin1 = excluded.admin1, "
        "latitude = excluded.latitude, longitude = excluded.longitude, population = excluded.population;")
pv = [f"({h},{c.most_common(1)[0][0]})" for h, c in parent.items()]
for i in range(0, len(pv), 3000):
    sql("update areas a set city_id = v.c from (values " + ",".join(pv[i:i + 3000]) + ") v(h, c) where a.id = v.h;")
pr = [f"('{o['id']}',{o['city_id'] or 'null'},{o['hood_id'] or 'null'})" for o in out]
for i in range(0, len(pr), 3000):
    # one-time relabel: don't bump updated_at (apps sync on it) or log owner edits
    sql("alter table places disable trigger update_places_updated_at; alter table places disable trigger places_owner_guard;"
        "update places p set city_id = v.c::bigint, neighborhood_id = v.h::bigint from (values " + ",".join(pr[i:i + 3000])
        + ") v(id, c, h) where p.id = v.id::uuid and (p.city_id is distinct from v.c::bigint or p.neighborhood_id is distinct from v.h::bigint);"
        "alter table places enable trigger update_places_updated_at; alter table places enable trigger places_owner_guard;")
print('uploaded')
