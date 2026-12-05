#!/usr/bin/env python3
"""Audit venue coordinates against OpenStreetMap and postcode centres.

Fetches every venue from the public API (IDs are sequential, with gaps where
venues closed), looks each one up on OpenStreetMap by name and then by
address, and compares the stored point with what it finds and with the
centre of the venue's postcode. Writes results.json and results.html, a
work list sorted worst first, with suggested coordinates to copy into the
venue dashboard.

  python3 -I tools/venue-audit/audit.py [--limit N] [--refresh]

Every lookup is cached in cache.json beside this script, so a rerun after an
interruption, or after changing the rules, only does what's missing.
--refresh drops the cached venues (keeping the OpenStreetMap and postcode
lookups) so corrections made in the dashboard are picked up. OpenStreetMap
allows one lookup a second, so a first run takes about 20 minutes.
"""
import datetime, json, math, os, re, ssl, sys, time, difflib, urllib.parse, urllib.request, urllib.error

HERE = os.path.dirname(os.path.abspath(__file__))
CACHE_PATH = os.path.join(HERE, "cache.json")
RESULTS_PATH = os.path.join(HERE, "results.json")
PAGE_PATH = os.path.join(HERE, "results.html")
TEMPLATE_PATH = os.path.join(HERE, "template.html")
API = "https://api.makemydaylondon.uk/api/v1/"
NOMINATIM = "https://nominatim.openstreetmap.org/search"
UA = "venue-location-audit/1.0"
GIVE_UP_AFTER_MISSING = 80  # consecutive missing IDs that mean the end

# python.org builds ship without root certificates; use the system ones
SSL = ssl.create_default_context(cafile="/etc/ssl/cert.pem" if os.path.exists("/etc/ssl/cert.pem") else None)

POSTCODE_RE = re.compile(r"\b([A-Z]{1,2}\d[A-Z\d]?)\s*(\d[A-Z]{2})\b", re.I)

cache = json.load(open(CACHE_PATH)) if os.path.exists(CACHE_PATH) else {}
_last_save = time.time()
_last_nominatim = 0.0


def save(force=False):
    global _last_save
    if force or time.time() - _last_save > 15:
        tmp = CACHE_PATH + ".tmp"
        json.dump(cache, open(tmp, "w"))
        os.replace(tmp, CACHE_PATH)
        _last_save = time.time()


def get_json(url, data=None):
    for attempt in range(4):
        req = urllib.request.Request(url, data=data, headers={"User-Agent": UA, "Accept": "application/json",
                                                              **({"Content-Type": "application/json"} if data else {})})
        try:
            with urllib.request.urlopen(req, timeout=30, context=SSL) as r:
                return r.status, json.load(r)
        except urllib.error.HTTPError as e:
            if e.code in (404, 410):
                return e.code, None
            if e.code in (429, 500, 502, 503, 504):
                time.sleep(5 * (attempt + 1)); continue
            raise
        except (urllib.error.URLError, TimeoutError):
            time.sleep(5 * (attempt + 1))
    raise RuntimeError(f"giving up on {url}")


# --- geometry -------------------------------------------------------------

def metres(a, b):
    lat1, lon1, lat2, lon2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 2 * 6371000 * math.asin(math.sqrt(h))


def rings(geojson):
    """Outer rings as lists of (lat, lon)."""
    if not geojson:
        return []
    t, c = geojson.get("type"), geojson.get("coordinates")
    if t == "Polygon":
        polys = [c]
    elif t == "MultiPolygon":
        polys = c
    else:
        return []
    return [[(p[1], p[0]) for p in poly[0]] for poly in polys if poly]


def inside(pt, ring):
    lat, lon = pt
    hit = False
    for (a_lat, a_lon), (b_lat, b_lon) in zip(ring, ring[1:] + ring[:1]):
        if (a_lat > lat) != (b_lat > lat):
            x = a_lon + (lat - a_lat) * (b_lon - a_lon) / (b_lat - a_lat)
            if lon < x:
                hit = not hit
    return hit


def distance_to_ring(pt, ring):
    """Approximate metres from pt to the nearest edge of ring."""
    k = math.cos(math.radians(pt[0]))
    def xy(p): return ((p[1] - pt[1]) * k * 111320, (p[0] - pt[0]) * 110540)
    best = float("inf")
    for a, b in zip(ring, ring[1:] + ring[:1]):
        (ax, ay), (bx, by) = xy(a), xy(b)
        dx, dy = bx - ax, by - ay
        t = 0 if dx == dy == 0 else max(0, min(1, -(ax * dx + ay * dy) / (dx * dx + dy * dy)))
        best = min(best, math.hypot(ax + t * dx, ay + t * dy))
    return best


# --- sources --------------------------------------------------------------

def venue(vid):
    key = f"venue:{vid}"
    if key not in cache:
        status, body = get_json(f"{API}venues/{vid}")
        cache[key] = body["data"] if body else None
        time.sleep(0.15)
        save()
    return cache[key]


def nominatim(q, bounded=False):
    global _last_nominatim
    key = f"osm{':b' if bounded else ''}:{q}"
    if key not in cache:
        wait = 1.1 - (time.time() - _last_nominatim)
        if wait > 0:
            time.sleep(wait)
        params = {"q": q, "format": "jsonv2", "limit": 5, "countrycodes": "gb", "polygon_geojson": 1,
                  "viewbox": "-0.56,51.73,0.34,51.25", "bounded": int(bounded)}
        _, body = get_json(NOMINATIM + "?" + urllib.parse.urlencode(params))
        _last_nominatim = time.time()
        cache[key] = body or []
        save()
    return cache[key]


def postcodes(codes):
    todo = [c for c in codes if f"pc:{c}" not in cache]
    for i in range(0, len(todo), 100):
        chunk = todo[i:i + 100]
        _, body = get_json("https://api.postcodes.io/postcodes", json.dumps({"postcodes": chunk}).encode())
        for item in body["result"]:
            r = item["result"]
            cache[f"pc:{item['query']}"] = [r["latitude"], r["longitude"]] if r else None
    save(force=True)


# --- matching -------------------------------------------------------------

STOP = {"the", "of", "and", "museum", "gallery", "london", "&", "at"}


def words(s):
    return {w for w in re.findall(r"[a-z0-9]+", s.lower().replace("'", "")) if w not in STOP}


def name_score(venue_name, osm_name):
    """0..1. Whole-name similarity, or most of both names' distinctive words in common."""
    if not osm_name:
        return 0
    a, b = venue_name.lower(), osm_name.lower()
    a, b = re.sub(r"^the ", "", a), re.sub(r"^the ", "", b)
    ratio = difflib.SequenceMatcher(None, a, b).ratio()
    wa, wb = words(a), words(b)
    jaccard = len(wa & wb) / len(wa | wb) if wa and wb else 0
    return max(ratio, jaccard)


def bare(name):
    return re.sub(r"^the\s+", "", name.strip(), flags=re.I)


def best_name_match(v, near):
    """The best OSM feature named like the venue, within 3 km of where it should be."""
    for q, bounded in ((bare(v["name"]), True), (f"{bare(v['name'])}, London", False)):
        scored = []
        for r in nominatim(q, bounded):
            score = name_score(v["name"], r.get("name") or r.get("display_name", "").split(",")[0])
            point = (float(r["lat"]), float(r["lon"]))
            if score >= 0.75 and any(metres(point, n) <= 3000 for n in near):
                scored.append((score, r))
        if scored:
            return max(scored, key=lambda s: (s[0], float(s[1].get("importance") or 0)))[1]
    return None


def address_match(v):
    if not v.get("address"):
        return None
    hits = nominatim(", ".join(v["address"]))
    return hits[0] if hits else None


def audit(v, pc_point):
    stored = (v["location"]["latitude"], v["location"]["longitude"])
    postcode = v.get("_postcode")
    row = {"id": v["id"], "name": v["name"], "address": ", ".join(v.get("address") or []), "postcode": postcode,
           "stored": stored, "notes": []}
    if stored[0] is None or stored[1] is None:
        row.update(status="nomatch", notes=["No coordinates stored"], suggested=None, distance=None)
        return row

    match = best_name_match(v, [stored] + ([tuple(pc_point)] if pc_point else []))
    addr = None if match else address_match(v)
    pc_dist = metres(stored, pc_point) if pc_point else None
    row["postcodeDistance"] = round(pc_dist) if pc_dist is not None else None

    status, suggested, dist, source = "nomatch", None, None, None
    if match:
        source = "name"
        centre = (float(match["lat"]), float(match["lon"]))
        rs = rings(match.get("geojson"))
        if rs and any(inside(stored, r) for r in rs):
            dist, row["insideOutline"] = 0, True
        elif rs:
            dist = round(min(distance_to_ring(stored, r) for r in rs))
        else:
            dist = round(metres(stored, centre))
        suggested = centre
        row["osmName"] = match.get("name") or match.get("display_name")
        row["osm"] = f"{match.get('osm_type')}/{match.get('osm_id')}"
        status = "ok" if dist <= 40 else "check" if dist <= 250 else "wrong"
    elif addr:
        source = "address"
        suggested = (float(addr["lat"]), float(addr["lon"]))
        dist = round(metres(stored, suggested))
        precise = addr.get("addresstype") in ("house", "building", "amenity", "tourism") or addr.get("category") == "building"
        status = "ok" if dist <= 60 else "check" if dist <= 250 or not precise else "wrong"
        if not precise:
            row["notes"].append("Address only matched a street or area")

    if pc_dist is not None and pc_dist <= 15:
        row["notes"].append("Stored point is the postcode centre: probably geocoded from the postcode")
        # A close match by name confirms the point however it was made; an address match doesn't
        if status == "ok" and source != "name":
            status = "check"
    if pc_dist is not None and pc_dist > 1000:
        row["notes"].append(f"{pc_dist / 1000:.1f} km from its postcode: address or coordinates wrong")
        if status in ("ok", "nomatch"):
            status = "check"
    if not match and not addr:
        row["notes"].append("OpenStreetMap found neither the name nor the address")

    row.update(status=status, suggested=[round(suggested[0], 6), round(suggested[1], 6)] if suggested else None,
               distance=dist, source=source)
    return row


def write_page(rows):
    for r in rows:
        r["stored"] = [round(x, 6) if x is not None else None for x in r["stored"]]
    data = json.dumps(rows, separators=(",", ":")).replace("</", "<\\/")
    meta = json.dumps({"date": datetime.date.today().strftime("%-d %B %Y")})
    page = open(TEMPLATE_PATH).read().replace("/*DATA*/", data, 1).replace("/*META*/", meta, 1)
    open(PAGE_PATH, "w").write(page)


def main():
    if "--refresh" in sys.argv:
        for k in [k for k in cache if k.startswith("venue:")]:
            del cache[k]
    limit = int(sys.argv[sys.argv.index("--limit") + 1]) if "--limit" in sys.argv else None
    venues, missing, vid = [], 0, 0
    while missing < GIVE_UP_AFTER_MISSING and (limit is None or len(venues) < limit):
        vid += 1
        v = venue(vid)
        if v is None:
            missing += 1
            continue
        missing = 0
        m = POSTCODE_RE.search(" ".join(v.get("address") or []))
        v["_postcode"] = f"{m.group(1).upper()} {m.group(2).upper()}" if m else None
        venues.append(v)
    print(f"{len(venues)} venues (highest id {vid - missing})", flush=True)

    postcodes(sorted({v["_postcode"] for v in venues if v["_postcode"]}))
    rows = []
    for i, v in enumerate(venues, 1):
        rows.append(audit(v, cache.get(f"pc:{v['_postcode']}") if v["_postcode"] else None))
        if i % 25 == 0:
            print(f"{i}/{len(venues)}", flush=True)
    save(force=True)
    order = {"wrong": 0, "check": 1, "nomatch": 2, "ok": 3}
    rows.sort(key=lambda r: (order[r["status"]], -(r["distance"] or 0)))
    json.dump(rows, open(RESULTS_PATH, "w"), indent=1)
    write_page(rows)
    counts = {k: sum(r["status"] == k for r in rows) for k in order}
    print("done", counts, flush=True)
    print(f"open {PAGE_PATH}", flush=True)


if __name__ == "__main__":
    main()
