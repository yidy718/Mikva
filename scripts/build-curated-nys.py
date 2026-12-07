#!/usr/bin/env python3
"""New York State's kosher register (Kosher Law Protection Act filings) -> data/curated/<area>.json for import-certifier.py.

The register (https://apps.agriculture.ny.gov/FS/kosher-establishment-registrations.html) lists each place that sells
food as kosher in New York with its address, phone and the rav / agency certifying it. It is a public state record. It is
not complete (registering is the law, but not every place does) and it uses the company's legal name, so each area has a
hand-made table below: what the business is called and what it is. Places not in the table, and the ones marked None,
go into the file as 'unclear' and import-certifier.py reports them instead of adding them.

  python3 scripts/build-curated-nys.py monsey          # writes data/curated/monsey.json
  python3 scripts/import-certifier.py curated:monsey --dry-run
"""
import html, json, re, sys, urllib.request
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
URL = "https://apps.agriculture.ny.gov/FS/kosher-establishment-registrations.html"
CACHE = Path.home() / ".cache" / "mikva-certifiers" / "nys-register.html"

# certifier as written in the register (lowercased, start of it) -> (name in our hechshers table, short name)
CERTIFIERS = [
    (r"rabbi yechiel steinmetz", ("Rabbi Yechiel Steinmetz (Monsey)", "Rabbi Steinmetz")),
    (r"central rabbinical congress|^crc\b|cong\. crc", ("Hisachdus HaRabonim (Central Rabbinical Congress)", "CRC")),
    (r"tarnopol|tarnipol", ("Tarnopol Kashrus", "Tarnopol")),
    (r"wagshal", ("New Square Beth Din of Kashrus (Rabbi Wagshal)", "New Square")),
    (r"binyamin gruber", ("Rabbi Binyamin Gruber (Monsey)", "Rabbi Gruber")),
    (r"machon l'kashrus|mechon l'hoyroa", ("Machon L'Kashrus (Monsey)", "Machon L'Kashrus")),
    (r"tartikov", ("Tartikov Beth Din", "Tartikov")),
    (r"kj kosher|kiryas joel|kiryes joel", ("KJ Kosher (Vaad Hakashrus of Kiryas Joel)", "KJ Kosher")),
    (r"nitra|weissmand", ("Nitra (Cong. Chemed, Rabbi M.M. Weissmandl)", "Nitra")),
    (r"rabbi aaron teitelbaum", ("Rabbi Aaron Teitelbaum (Nirbater Rav)", "Nirbater Rav")),
    (r"moses rosner", ("Rabbi Moses Rosner", "Rabbi Rosner")),
    (r"mishmeres hakashrus", ("Mishmeres Hakashrus", "Mishmeres Hakashrus")),
    (r"mishmeres hatorah", ("Mishmeres Hatorah", "Mishmeres Hatorah")),
    (r"cheskel gold", ("Rabbi Cheskel Gold", "Rabbi Gold")),
    (r"shimon katz", ("Rabbi Shimon Katz", "Rabbi Katz")),
    (r"wettenstein", ("Rabbi Wettenstein", "Rabbi Wettenstein")),
    (r"asher may", ("Rabbi Asher May", "Rabbi May")),
    (r"polatsek", ("Rabbi B. Polatsek", "Rabbi Polatsek")),
    (r"toras chaim vi", ("Vaad Hakashrus of Khal Toras Chaim Viznitz", "Toras Chaim Viznitz")),
    (r"national kosher supervision", ("National Kosher Supervision (NKS)", "NKS")),
    (r"yisrael steinberg", ("Rabbi Yisrael Steinberg", "Rabbi Steinberg")),
    (r"bernhard rosenberg", ("Rabbi Dr. Bernhard Rosenberg", "Rabbi Rosenberg")),
    (r"mehlman", ("Rabbi Aaron D. Mehlman", "Rabbi Mehlman")),
    (r"lankry", ("Rabbi Aron Lankry", "Rabbi Lankry")),
    (r"bnai yoel|bnei yoel", ("Bnei Yoel (Cong. Bnai Yoel)", "Bnei Yoel")),
    (r"yetev lev d'satm", ("Vaad Hakashrus of Cong. Yetev Lev D'Satmar", "Yetev Lev D'Satmar")),
    (r"zenta", ("Zenta Kashrus (Rabbi B. Teitelbaum)", "Zenta")),
    (r"kof-k|kof - k", ("Kof-K", "Kof-K")),
    (r"orthodox union|^ou\b", ("Orthodox Union", "OU")),
    (r"^ok\b", ("OK Kosher Certification", "OK")),
    (r"kehil+ah? kashrus", ("Kehilah Kashrus (Flatbush Community Kashrus)", "Kehilah")),
    (r"yechiel babad", ("Rabbi Yechiel Babad (Tartikover Rav)", "Rabbi Babad")),
    (r"crown h[ei]+ghts|^chk\b", ("Crown Heights Kashrus (CHK)", "CHK")),
    (r"gornish", ("Rabbi Yisroel Gornish", "Rabbi Gornish")),
    (r"shmiel berger", ("Rabbi Shmiel Berger", "Rabbi Berger")),
    (r"vaad hakashrus of flatbush|tzvi goldberg", ("Vaad Hakashrus of Flatbush (Rabbi Tzvi Goldberg)", "Flatbush Vaad")),
    (r"usher eckstein", ("Rabbi Usher Eckstein", "Rabbi Eckstein")),
    (r"israel (m\. )?steinberg", ("Rabbi Israel M. Steinberg", "Rabbi Steinberg")),
    (r"volov|volova", ("Volove Kashrus (Rabbi N.E. Teitelbaum)", "Volove")),
    (r"leibish teitelbaum", ("Rabbi Leibish Teitelbaum", "Rabbi L. Teitelbaum")),
    (r"amrom roth|karlsburg", ("Beis Din of Karlsburg (Rabbi Amrom Roth)", "Karlsburg")),
    (r"pupa|m\.m\. weiss", ("Pupa (Rabbi M.M. Weiss)", "Pupa")),
    (r"benzion loeb", ("Rabbi Benzion Loeb", "Rabbi Loeb")),
    (r"star[- ]?k", ("Star-K", "Star-K")),
    (r"jersey shore orthodox", ("Jersey Shore Orthodox Rabbinate", "JSOR")),
    (r"new square", ("New Square Beth Din of Kashrus (Rabbi Wagshal)", "New Square")),
    (r"sephardic bet", ("Sephardic Bet Din", "Sephardic Bet Din")),
]
# our food kinds (src/lib/place-categories.ts FOOD_KINDS): a fish store is a grocery, bagels a bakery and cafe
KINDS = {"fish": ["grocery"], "bagels": ["bakery", "cafe"], "ice_cream": ["cafe"]}
SELF = re.compile(r"self[- ]certif", re.I)

AREAS = {
    "brooklyn": {"city": "Brooklyn", "country": "United States", "area": [40.56, 40.74, -74.05, -73.83],
                 "towns": {"brooklyn"}, "auto": True,
                 "names": {   # where the registered name misleads; the rest are named by auto_name()
                     "Brooklyn Coffee Brothers Inc.": None,               # a roaster in East New York, not a cafe
                     "United Chocolate Corp dba US Chocolate Company": None,   # factory, Sunset Park
                     "Coffee At M, Inc (Dunkin)": ("Dunkin' (Avenue M)", ["cafe"]),
                     "Baku Palace Kosher Midwood Inc.": ("Baku Palace", ["restaurant"]),
                     "Chocolatte Inc.": ("Chocolatte", ["cafe"]),
                     "Chocolatte Avenue S LLC": ("Chocolatte (Ocean Parkway)", ["cafe"]),
                     "Gobos Cafe of Borogh Park Inc": ("Gobos Cafe", ["cafe"]),
                     "Satmar Meat Div. of Flabush": ("Satmar Meats (Flatbush)", ["butcher"]),
                     "Satmar Meats Division of BP Inc.": ("Satmar Meats (Boro Park)", ["butcher"]),
                     "Gottliebs kosher restaurant": ("Gottlieb's Restaurant", ["restaurant"]),
                     "Kosher Class Inc./ Glatt A La Carte": ("Glatt A La Carte", ["grocery"]),
                     "Moisha's Kosher Discount Supermarket INC": ("Moisha's Discount Supermarket", ["grocery"]),
                     "Refresh Fruits & Deli": ("Refresh", ["grocery", "deli"]),
                 }},
    "kiryas-joel": {
        "city": "Kiryas Joel", "country": "United States", "area": [41.25, 41.46, -74.36, -74.05],
        "towns": {"monroe", "kiryas joel", "palm tree", "chester", "blooming grove", "harriman"},  # not Woodbury: Long Island's
        "names": {
            "Kiryas Joel Meat Market Inc.": ("Kiryas Joel Meat Market", ["butcher"]),
            "Kiryas Yoel Bakery": ("Kiryas Yoel Bakery", ["bakery"]),
            "Kiryas Yoel Dairy Inc.": ("Kiryas Yoel Dairy", ["grocery"]),
            "KJ Deli": ("KJ Deli", ["deli"]),
            "KJ Grand Food Market Inc.": ("KJ Grand Food Market", ["grocery"]),
            "KJ Meats of Monsey": ("KJ Meats", ["butcher"]),
            "6th Avenue Gourmet Inc.": ("6th Avenue Gourmet", ["takeout"]),
            "KJ Munch A Brunch": ("KJ Munch A Brunch", ["cafe", "takeout"]),
            "KJ Vendors Inc.": None, "Aishes Chayil D' Kiryas Joel Mother Reli": None, "Hatzlocho Gas Inc.": None,
            "BJ's Wholesale Club #148": None,
            "Kosher on the Go Inc.": ("Kosher on the Go", ["takeout"]),
            "KY Fish": ("KY Fish", ["fish"]),
            "Madanim Fish Inc.": ("Madanim Fish", ["fish"]),
            "Beets Supermarket Inc.": ("Beets Supermarket", ["grocery"]),
            "Mazel Fish Inc.": ("Mazel Fish", ["fish"]),
            "The Tortilla Villa (dba Nummies Bakery)": ("Nummies Bakery", ["bakery"]),
            "Eatalyn Dairy Inc.": ("Eatalyn", ["restaurant"]),
            "Feder Supermarket Inc.": ("Feder Supermarket", ["grocery"]),
            "Hatzlacha Meat Market Inc.": ("Hatzlacha Meat Market", ["butcher"]),
            "Hungarian Bakery Inc.": ("Hungarian Bakery", ["bakery"]),
            "Satmar Meats": ("Satmar Meats", ["butcher"]),
            "R F FOOD, INC. dba Yossies Cafe": ("Yossie's Cafe", ["cafe"]),
            "Gesheft Supermarket": ("Gesheft Supermarket", ["grocery"]),
            "Malchos Fish Inc.": ("Malchos Fish", ["fish"]),
            "M&L Food Store (DBA Landaus Lupermarket)": ("Landau's Supermarket", ["grocery"]),
        },
    },
    "monsey": {
        "city": "Monsey", "country": "United States", "area": [41.03, 41.20, -74.20, -73.93],
        "branches": {("Evergreen Kosher", "59"): "Evergreen Kosher (Route 59)",
                     ("Evergreen Kosher Uptown", "1581"): "Evergreen Kosher Uptown (Pomona)",
                     ("Evergreen Kosher", "1581"): "Evergreen Kosher Uptown (Pomona)",
                     ("Simply Sushi", "59"): "Simply Sushi (Route 59)"},
        # Evergreen's own site lists three stores (Route 59, Uptown, Lakewood): these filings are its meat company's
        "not_here": {("Evergreen Kosher Meat LLC", "303"): "Evergreen's meat company; not an Evergreen store",
                     ("Evergreen Kosher Meat LLC", "250"): "Evergreen's meat company; not an Evergreen store"},
        "towns": {"monsey", "spring valley", "airmont", "pomona", "suffern", "new city", "nanuet", "new square",
                  "wesley hills", "chestnut ridge", "viola", "hillcrest", "new hempstead"},
        # (register name, street start) -> (name people know, food types) ; None = not a place to list (wholesale,
        # manufacturer, gas station, home business)
        "names": {
            "Hive Kosher LLC": ("Hive", ["restaurant"]),
            "Upscale Fish Inc.": ("Upscale Fish", ["fish"]),
            "Kohn's Fresh Fish": ("Kohn's Fresh Fish", ["fish"]),
            "Yanay Dips Inc.": None, "Kosher Gifts Com Inc.": None, "All State Distributors USA Inc.": None,
            "All Fresh Produce Inc.": ("All Fresh Produce", ["grocery"]),
            "Alpine Pastry Shoppe": None,                # filed under Monsey, but Route 111, 11787 = Smithtown, Long Island
            "Yummy Pizza": ("Yummy Pizza", ["pizza"]),
            "Le Chocolat LTD - Monsey": ("Le Chocolat", ["cafe"]),
            "Atrium Bagels & Cafe": ("Atrium Bagels & Cafe", ["bagels", "cafe"]),
            "Mandarin Chinese LLC": ("Mandarin Chinese", ["restaurant"]),
            "Mechel's Take Out & Deli LLC": ("Mechel's Take Out & Deli", ["takeout"]),
            "Monsey Glatt Kosher": ("Monsey Glatt Kosher", ["butcher"]),
            "Monsey Take Out of RC Inc.": ("Monsey Take Out", ["takeout"]),
            "Nussy's Cuisine Inc.": ("Nussy's Cuisine", ["takeout"]),
            "Chai Pizza LLC": ("Chai Pizza", ["pizza"]),
            "Oh Nuts Inc.": ("Oh Nuts", ["grocery"]),
            "Primavera Kosher LLC": ("Primavera", ["restaurant"]),
            "Primavera Kosher LLC (Meat)": None,          # same restaurant, its meat filing
            "Rockland Kosher Inc.": ("Rockland Kosher", ["grocery"]),
            "Royal Barbecue Inc.": ("Royal Barbecue", ["restaurant"]),
            "Shell Kosher Inc.": None, "Exxon on the Hill Inc.": None,
            "Slice N Spice Inc.": ("Slice N Spice", ["pizza"]),
            "The Aventura Buffet LLC": ("Aventura Buffet", ["restaurant"]),
            "The Peklach 4 You Inc.": ("Peklach 4 You", ["grocery"]),
            "Evergreen Kosher Meat LLC": ("Evergreen Kosher", ["grocery", "butcher"]),
            "Evergreen Kosher - Uptown": ("Evergreen Kosher Uptown", ["grocery"]),
            "Famous Fish of Monsey": ("Famous Fish", ["fish"]),
            "Glatt KYO Japannese Restaurant": ("Glatt KYO", ["restaurant"]),
            "Hatzlacha Supermarket": ("Hatzlacha Supermarket", ["grocery"]),
            "Hatzlocha Bakery Corp.": ("Hatzlocha Bakery", ["bakery"]),
            "Icy Summit Treats Inc.": ("Icy Summit Treats", ["ice_cream"]),
            "Sanders Bakery of Monsey": ("Sanders Bakery", ["bakery"]),
            "BSD Food DBA Bagel D'Lox": ("Bagel D'Lox", ["bagels"]),
            "Simply Sushi - Monsey": ("Simply Sushi", ["restaurant"]),
            "Simply Sushi - Pomona": ("Simply Sushi Pomona", ["restaurant"]),
            "Carousel Cakes": ("Carousel Cakes", ["bakery"]),
            "Costco Wholesale Corp": None,
            "Ben's One Stop Kosher LTD": ("Ben's One Stop Kosher", ["grocery"]),
            "New City Kosher Deli": ("New City Kosher Deli", ["restaurant"]),
            "16 Handles New City": ("16 Handles New City", ["ice_cream"]),
            "Smash house monsey": ("Smash House", ["restaurant"]),
            "The Diner": ("The Diner", ["restaurant"]),
            "West Kosher Bakery - Taam Eden": ("Taam Eden Bakery (West Street)", ["bakery"]),
            "Tam Eden Bakery Inc": ("Taam Eden Bakery", ["bakery"]),
            "Kosher Fish": ("Kosher Fish", ["fish"]),
            "Madanim Supermarket Inc": ("Madanim Supermarket", ["grocery"]),
            "Pineapple Supermarket LLC": ("Pineapple Supermarket", ["grocery"]),
            "New Square Fish Market Inc": ("New Square Fish Market", ["fish"]),
            "Ocean Fresh Fish Market": ("Ocean Fresh Fish Market", ["fish"]),
            "Oneg Butcher Shop Inc.": ("Oneg Butcher Shop", ["butcher"]),
            "Continental Glatt Kosher Meat": ("Continental Glatt Kosher Meat", ["butcher"]),
            "D & F Kosher Fish Inc.": ("D & F Kosher Fish", ["fish"]),
            "Eli's Bagel Shop Inc.": ("Eli's Bagel Shop", ["bagels"]),
            "Glauber's Bakery Inc.": ("Glauber's Bakery", ["bakery"]),
            "Rugelech": ("Rugelech", ["bakery"]),
            "Bites Cafe Inc.": ("Bites Cafe", ["cafe"]),
            "Rella Cafe 400 LLC": ("Rella Cafe", ["cafe"]),
            "YMC Sweets LLC": None, "Marav USA LLC": None,
        },
    },
}


def register():
    if not CACHE.exists() or "--refetch" in sys.argv:
        CACHE.parent.mkdir(parents=True, exist_ok=True)
        req = urllib.request.Request(URL, headers={"User-Agent": "Mozilla/5.0 (kosher-places directory)"})
        CACHE.write_bytes(urllib.request.urlopen(req, timeout=60).read())
    h = CACHE.read_text(errors="replace")
    cell = lambda c: re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", c))).strip()
    rows = [[cell(c) for c in re.findall(r"<t[dh][^>]*>(.*?)</t[dh]>", r, re.S)] for r in re.findall(r"<tr[^>]*>(.*?)</tr>", h, re.S)]
    hdr = next(r for r in rows if "Name of Establishment" in r)
    return [dict(zip(hdr, r)) for r in rows if len(r) == len(hdr) and r != hdr]


def certifier(text):
    t = text.strip().lower()
    hit = next((v for k, v in CERTIFIERS if re.search(k, t)), None)
    if not hit and re.match(r"rabbi \S+ \S+", t):     # a rav named once or twice: his name as written
        name = re.sub(r"\s+", " ", text.strip()).title()
        hit = (name, name)
    return hit


# a Brooklyn shop registers as "Braun's Fish Store" or "Retro Grill Inc.": where the name says what it sells, use it
# (company suffix dropped); "E & T 15th Avenue Corp." says nothing and is held back
SUFFIX = re.compile(r"[,\s]*\b(inc|llc|l\.l\.c|corp|corporation|ltd|co)\b\.?\s*$", re.I)
NOT_A_PLACE = re.compile(r"wholesal|distribut|paper|import|export|packing|provision|manufactur|\bgas\b|exxon|shell|mobil|"
                         r"costco|bj's|walmart|target|stop & shop|shoprite|key food|associated|c-town|met food|foodtown|"
                         r"food bazaar|food universe|bravo|western beef|dollar|cvs|duane|walgreens|7-eleven|pharmacy|"
                         r"hospital|nursing|rehab|school|yeshiva|camp\b|hotel|\bhall\b|lounge|caterer|catering|truck", re.I)
WORDS = [(r"fish", ["grocery"]), (r"bagel", ["bakery", "cafe"]), (r"\bbak(e|er|ers|ery|eries|eshop|eshoppe|ing)\b|bake shop|pastr|cake|patisser", ["bakery"]),
         (r"pizz", ["pizza"]), (r"grill|restaurant|cuisine|burger|steak|sushi|falafel|shawarma|bistro", ["restaurant"]),
         (r"caf[eé]|coffee|ice cream|yogurt|juice|smoothie|gelat", ["cafe"]), (r"\bdeli\b|appetiz", ["deli"]),
         (r"take ?-?out", ["takeout"]), (r"butcher|meat", ["butcher"]),
         (r"supermarket|grocer|market|food store|\bmart\b|produce|fruit|glatt|sweets|candy|chocolat|nosh|peklach",
          ["grocery"])]


def auto_name(reg_name):
    """(name, food types) when the registered name says what the place is, else None."""
    n = re.split(r"\b[dD]/?[bB]/?[aA]\b\.?:?", reg_name)[-1].strip(" ()-")   # "R F Food, Inc. dba Yossies Cafe"
    while SUFFIX.search(n):
        n = SUFFIX.sub("", n).strip()
    types = list(dict.fromkeys(t for k, ts in WORDS if re.search(k, n, re.I) for t in ts))
    if not types or len(n) < 3:
        return None
    if n.isupper() or n.islower():
        n = re.sub(r"'S\b", "'s", n.title())
    return n, types


def main():
    key = sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else sys.exit("usage: build-curated-nys.py <area>")
    A = AREAS[key]
    today = date.today().isoformat()
    places, skipped, hechshers = [], [], {}
    for x in register():
        town = x["City of Establishment"].strip().lower()
        if town not in A["towns"]:
            continue
        reg_name, cert_text = x["Name of Establishment"].strip(), x["Name of Individual or Organization Certifying Food as Kosher"].strip()
        street = x["Street Address of Establishment"].strip()
        if SELF.search(cert_text):
            skipped.append(f"{reg_name} ({street}): self-certified"); continue
        if (reg_name, street.split()[0]) in A.get("not_here", ()):
            skipped.append(f"{reg_name} ({street}): {A['not_here'][(reg_name, street.split()[0])]}"); continue
        known = A["names"].get(reg_name, "?")
        if known == "?" and A.get("auto"):
            known = None if NOT_A_PLACE.search(reg_name) else (auto_name(reg_name) or "?")
        if known is None:
            skipped.append(f"{reg_name} ({street}): not a place to list (wholesale, manufacturer, gas station or home)"); continue
        h = certifier(cert_text)
        if h:
            hechshers[h[0]] = h[1]
        name, types = known if known != "?" else (reg_name, None)
        if types:
            types = list(dict.fromkeys(k for t in types for k in KINDS.get(t, [t])))
        addr = f"{street}, {x['City of Establishment'].strip().title()}, NY {x['Zip Code of Establishment'].strip()}"
        name = A.get("branches", {}).get((name, street.split()[0]), name)   # chain branches named by where they are
        said = f"NY State kosher registration: '{reg_name}', certified by '{cert_text}'"
        # one store filed twice (the store, and its meat department under another hechsher): one place, both noted
        twin = next((p for p in places if p["name"] == name and p["address"][:12].lower() == addr[:12].lower()), None)
        if twin:
            twin["evidence"].append({"url": URL, "kind": "agency", "date": f"read {today}", "says": said})
            twin["notes"] = "; ".join(filter(None, [twin["notes"], f"Also filed as '{reg_name}', certified by '{cert_text}'"]))
            if types: twin["food_types"] = list(dict.fromkeys((twin["food_types"] or []) + types))
            continue
        places.append({
            "name": name, "address": addr, "phone": x["Phone Number of Establishment"].strip() or None, "website": None,
            "lat": None, "lon": None, "food_types": types, "meat_dairy": None, "kosher_tags": [],
            "hechsher": h[0] if h else None, "mehadrin": None,
            "confidence": "likely" if known != "?" and h else "unclear",
            "evidence": [{"url": URL, "kind": "agency", "date": f"read {today}", "says": said}],
            "notes": None if known != "?" else "Registered under its company name; what the business is called is not known yet",
        })
    out = {"city": A["city"], "country": A["country"], "checked": today, "area": A["area"],
           "hechshers": [{"name": n, "short_name": s, "website": None} for n, s in sorted(hechshers.items())],
           "places": places, "left_out": skipped}  # not "not kosher": wholesale, gas stations, self-certified
    p = ROOT / "data" / "curated" / f"{key}.json"
    p.write_text(json.dumps(out, ensure_ascii=False, indent=1))
    print(f"{p}: {len(places)} places ({sum(1 for x in places if x['confidence'] == 'unclear')} unclear), "
          f"{len(skipped)} left out, {len(hechshers)} hechshers")


if __name__ == "__main__":
    main()
