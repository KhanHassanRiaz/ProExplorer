"""Build the offline world data bundled in the app (Explore the World).

Downloads Natural Earth (public domain) GeoJSON, simplifies it and precomputes
which cities, rivers, mountains, deserts, seas and neighbours belong to every
country and continent.

Usage:  python -I tools/build_world_data.py <download_dir> <assets_out_dir>
Needs:  shapely >= 2
"""
import json
import os
import sys
import urllib.request

from shapely.geometry import shape, mapping, Point
from shapely.ops import unary_union
from shapely.strtree import STRtree

BASE = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/"
FILES = {
    "countries": "ne_50m_admin_0_countries.geojson",
    "marine": "ne_50m_geography_marine_polys.geojson",
    "regions": "ne_50m_geography_regions_polys.geojson",
    "peaks": "ne_10m_geography_regions_elevation_points.geojson",
    "rivers": "ne_50m_rivers_lake_centerlines.geojson",
    "lakes": "ne_50m_lakes.geojson",
    "places": "ne_10m_populated_places_simple.geojson",
}

# Continents as Natural Earth names them -> names spoken in the app
CONTINENT_NAMES = {
    "Asia": "Asia", "Africa": "Africa", "Europe": "Europe",
    "North America": "North America", "South America": "South America",
    "Oceania": "Oceania", "Antarctica": "Antarctica",
    "Seven seas (open ocean)": None,
}

# Well-known geographic links between continents (facts, not computed).
CONNECTIONS = {
    "Asia": [
        "Joined to Europe by land along the Ural Mountains, the Ural River, the Caspian Sea and the Caucasus Mountains; the Bosporus and Dardanelles straits split Istanbul between the two.",
        "Joined to Africa by the Isthmus of Suez (Sinai Peninsula); the Red Sea and the Suez Canal separate them.",
        "Separated from North America by the Bering Strait, only about 82 kilometres wide, between Russia and Alaska.",
        "Reaches toward Oceania through the islands of Indonesia, Timor and New Guinea, across the Arafura and Timor seas.",
    ],
    "Europe": [
        "Joined to Asia by land along the Ural Mountains, the Ural River, the Caspian Sea and the Caucasus Mountains.",
        "Separated from Africa by the Mediterranean Sea; the Strait of Gibraltar between Spain and Morocco is only about 14 kilometres wide.",
        "Separated from North America by the Atlantic Ocean; Iceland and Greenland lie between them.",
    ],
    "Africa": [
        "Joined to Asia by the Isthmus of Suez (Sinai Peninsula, Egypt); the Red Sea and the Suez Canal separate them.",
        "The Bab-el-Mandeb strait separates Africa (Djibouti, Eritrea) from Asia (Yemen) at the south of the Red Sea.",
        "Separated from Europe by the Mediterranean Sea and the narrow Strait of Gibraltar.",
    ],
    "North America": [
        "Joined to South America by the Isthmus of Panama; the Panama Canal cuts through it.",
        "Separated from Asia by the Bering Strait between Alaska and Russia.",
        "Greenland, in the North Atlantic, is geographically part of North America.",
    ],
    "South America": [
        "Joined to North America by the Isthmus of Panama, at the border of Panama and Colombia.",
        "Separated from Antarctica by the Drake Passage, south of Cape Horn.",
    ],
    "Oceania": [
        "Separated from Asia by the Timor and Arafura seas and the islands of Indonesia; New Guinea is shared with Indonesia.",
        "Surrounded by the Pacific Ocean to the east and the Indian Ocean to the west and south.",
    ],
    "Antarctica": [
        "Surrounded by the Southern Ocean.",
        "The Drake Passage separates it from the tip of South America.",
    ],
}


def download(dl_dir):
    os.makedirs(dl_dir, exist_ok=True)
    for key, name in FILES.items():
        path = os.path.join(dl_dir, name)
        if not os.path.exists(path):
            print("downloading", name)
            req = urllib.request.Request(BASE + name, headers={"User-Agent": "AccessibleMap-build"})
            with urllib.request.urlopen(req) as r, open(path, "wb") as f:
                f.write(r.read())


def load(dl_dir, key):
    with open(os.path.join(dl_dir, FILES[key]), encoding="utf-8") as f:
        return json.load(f)["features"]


def rnd(geom, tol, digits=3):
    g = geom.simplify(tol, preserve_topology=True) if tol else geom
    if g.is_empty:
        g = geom
    m = mapping(g)

    def r(c):
        if isinstance(c[0], (int, float)):
            return [round(c[0], digits), round(c[1], digits)]
        return [r(x) for x in c]

    return {"type": m["type"], "coordinates": r(m["coordinates"])}


def title(s):
    if not s:
        return s
    return s if not s.isupper() else s.title()


def prop(p, *keys):
    for k in keys:
        if k in p and p[k] not in (None, "", -99, "-99"):
            return p[k]
    return None


def bbox(g):
    b = g.bounds
    return [round(b[0], 2), round(b[1], 2), round(b[2], 2), round(b[3], 2)]


def main():
    dl_dir, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    download(dl_dir)

    # ---------- countries ----------
    countries = []
    for f in load(dl_dir, "countries"):
        p = f["properties"]
        cont = CONTINENT_NAMES.get(p.get("CONTINENT"))
        g = shape(f["geometry"])
        if not g.is_valid:
            g = g.buffer(0)
        countries.append({
            "id": p["ADM0_A3"],
            "name": prop(p, "NAME_EN", "NAME", "ADMIN"),
            "long": prop(p, "NAME_LONG", "FORMAL_EN"),
            "continent": cont or "Islands",
            "subregion": p.get("SUBREGION"),
            "pop": int(p.get("POP_EST") or 0),
            "lx": p.get("LABEL_X"), "ly": p.get("LABEL_Y"),
            "rank": p.get("LABELRANK", 5),
            "mc": p.get("MAPCOLOR7", 1),
            "geom": g,
        })
    by_id = {c["id"]: c for c in countries}
    print(len(countries), "countries")

    # ---------- other layers ----------
    def feats(key, name_keys, extra=None, valid=None):
        out = []
        for f in load(dl_dir, key):
            p = {k.lower(): v for k, v in f["properties"].items()}
            n = prop(p, *name_keys)
            if not n or f["geometry"] is None:
                continue
            g = shape(f["geometry"])
            if not g.is_valid:
                g = g.buffer(0)
            d = {"name": title(str(n)), "geom": g, "p": p}
            if extra:
                d.update(extra(p))
            if valid and not valid(d):
                continue
            out.append(d)
        return out

    marine = feats("marine", ["name_en", "name"], lambda p: {"kind": (p.get("featurecla") or "sea").lower()})
    regions = feats("regions", ["name_en", "name"], lambda p: {"kind": p.get("featurecla") or "region"},
                    valid=lambda d: d["kind"] not in ("Continent", "Lake"))
    peaks = feats("peaks", ["name_en", "name"], lambda p: {"elev": int(p.get("elevation") or 0), "kind": p.get("featurecla")},
                  valid=lambda d: d["kind"] in ("mountain", "spot elevation", "pass", "depression"))
    rivers = feats("rivers", ["name_en", "name"], lambda p: {"kind": (p.get("featurecla") or "River").lower(), "rank": p.get("scalerank", 9)})
    lakes = feats("lakes", ["name_en", "name"])
    places = feats("places", ["name_en", "name"], lambda p: {
        "pop": int(p.get("pop_max") or 0),
        "country": p.get("adm0_a3"),
        "admin1": p.get("adm1name"),
        "capital": 1 if (p.get("featurecla") or "").startswith("Admin-0 capital") else 0,
        "rank": p.get("scalerank", 10),
    })
    # keep real cities: capitals, or >= 100k people
    places = [c for c in places if c["capital"] or c["pop"] >= 100000]
    print(len(places), "cities")

    # region kinds that are meaningful to speak
    kind_map = {
        "Range/mtn": "mountain range", "Desert": "desert", "Plateau": "plateau",
        "Plain": "plain", "Basin": "basin", "Peninsula": "peninsula", "Island": "island",
        "Isthmus": "isthmus", "Valley": "valley", "Delta": "delta", "Wetlands": "wetlands",
        "Foothills": "foothills", "Lowland": "lowland", "Tundra": "tundra", "Gorge": "gorge",
        "Geoarea": "region", "Coast": "coast", "Cape": "cape", "Archipelago": "archipelago",
        "Island group": "island group", "Pen/cape": "peninsula",
    }
    for r in regions:
        r["kind"] = kind_map.get(r["kind"], r["kind"].lower())
    for m in marine:
        k = m["kind"]
        m["kind"] = {"ocean": "ocean", "sea": "sea", "bay": "bay", "gulf": "gulf",
                     "strait": "strait", "channel": "channel", "sound": "sound",
                     "lagoon": "lagoon", "inlet": "inlet", "fjord": "fjord", "reef": "reef"}.get(k, k)

    # ---------- spatial joins ----------
    geoms = [c["geom"] for c in countries]
    tree = STRtree(geoms)

    def countries_hit(g, buffer=0.0):
        q = g.buffer(buffer) if buffer else g
        idx = tree.query(q, predicate="intersects")
        return [countries[i] for i in idx]

    for c in countries:
        c.update(neighbours=set(), seas=set(), rivers=set(), regions={}, peaks=[], cities=[])

    # neighbours: countries whose borders touch (tiny buffer to absorb simplification gaps)
    for c in countries:
        for o in countries_hit(c["geom"], 0.02):
            if o["id"] != c["id"]:
                c["neighbours"].add(o["id"])
                o["neighbours"].add(c["id"])
    for m in marine:
        for c in countries_hit(m["geom"], 0.25):
            c["seas"].add(m["name"])
    for r in rivers:
        for c in countries_hit(r["geom"]):
            c["rivers"].add(r["name"])
    for r in regions:
        for c in countries_hit(r["geom"]):
            c["regions"][r["name"]] = r["kind"]
    for pk in peaks:
        hit = countries_hit(pk["geom"])
        for c in hit[:1]:
            c["peaks"].append([pk["name"], pk["elev"]])
    for pl in places:
        c = by_id.get(pl["country"])
        if c is None:
            hit = countries_hit(pl["geom"], 0.05)
            c = hit[0] if hit else None
        if c is None:
            continue
        pl["country"] = c["id"]
        c["cities"].append(pl)

    # ---------- continents ----------
    conts = {}
    for c in countries:
        conts.setdefault(c["continent"], []).append(c)
    continent_feats = []
    continent_index = {}
    for name, members in conts.items():
        if name == "Islands":
            continue
        g = unary_union([m["geom"] for m in members])
        oceans = set()
        seas = set()
        for m in marine:
            if m["geom"].intersects(g.buffer(0.3)):
                (oceans if m["kind"] == "ocean" else seas).add(m["name"])
        regs = {}
        for r in regions:
            if r["geom"].intersects(g):
                regs[r["name"]] = r["kind"]
        rivs = sorted({r["name"] for r in rivers if r["rank"] <= 5 and r["geom"].intersects(g)})
        member_ids = {m["id"] for m in members}
        cross = set()
        for m in members:
            for nb in m["neighbours"]:
                if nb not in member_ids and by_id[nb]["continent"] != "Islands":
                    cross.add(f"{m['name']} borders {by_id[nb]['name']} in {by_id[nb]['continent']}")
        biggest = sorted(members, key=lambda m: -m["geom"].area)
        continent_feats.append({"type": "Feature", "properties": {"name": name},
                                "geometry": rnd(g, 0.05, 2)})
        continent_index[name] = {
            "bbox": bbox(g),
            "countries": sorted([m["id"] for m in members], key=lambda i: by_id[i]["name"]),
            "largest": [m["name"] for m in biggest[:5]],
            "pop": sum(m["pop"] for m in members),
            "oceans": sorted(oceans),
            "seas": sorted(seas),
            "regions": [[k, v] for k, v in sorted(regs.items())],
            "rivers": rivs,
            "connections": CONNECTIONS.get(name, []),
            "crossBorders": sorted(cross),
        }

    # ---------- write geojson ----------
    def write(name, items, props, tol, digits=3):
        fc = {"type": "FeatureCollection", "features": [
            {"type": "Feature", "properties": props(i), "geometry": rnd(i["geom"], tol, digits)}
            for i in items if not i["geom"].is_empty]}
        with open(os.path.join(out_dir, name), "w", encoding="utf-8") as f:
            json.dump(fc, f, ensure_ascii=False, separators=(",", ":"))
        print(name, os.path.getsize(os.path.join(out_dir, name)) // 1024, "KB")

    write("countries.geojson", countries, lambda c: {
        "id": c["id"], "name": c["name"], "continent": c["continent"], "mc": c["mc"]}, 0.02)
    with open(os.path.join(out_dir, "continents.geojson"), "w", encoding="utf-8") as f:
        json.dump({"type": "FeatureCollection", "features": continent_feats}, f, separators=(",", ":"))
    write("marine.geojson", marine, lambda m: {"name": m["name"], "kind": m["kind"]}, 0.05, 2)
    write("regions.geojson", regions, lambda r: {"name": r["name"], "kind": r["kind"]}, 0.03, 2)
    write("rivers.geojson", rivers, lambda r: {"name": r["name"], "kind": r["kind"], "rank": r["rank"]}, 0.02)
    write("lakes.geojson", lakes, lambda l: {"name": l["name"]}, 0.02)
    write("peaks.geojson", peaks, lambda p: {"name": p["name"], "elev": p["elev"]}, 0)
    write("cities.geojson", places, lambda p: {
        "name": p["name"], "country": p["country"], "pop": p["pop"],
        "capital": p["capital"], "admin1": p["admin1"], "rank": p["rank"]}, 0, 4)

    # ---------- label points ----------
    cont_label = {"Asia": (90, 48), "Africa": (18, 6), "Europe": (20, 54), "North America": (-100, 48),
                  "South America": (-60, -15), "Oceania": (134, -25), "Antarctica": (0, -80)}
    labels = []
    for c in countries:
        if c["lx"] is not None:
            labels.append(("country", c["name"], c["rank"], c["lx"], c["ly"]))
    for n, (x, y) in cont_label.items():
        labels.append(("continent", n.upper(), 0, x, y))
    for m in marine:
        pt = m["geom"].representative_point()
        labels.append((m["kind"] if m["kind"] == "ocean" else "sea", m["name"], 1 if m["kind"] == "ocean" else 4, pt.x, pt.y))
    for r in regions:
        if r["kind"] in ("desert", "mountain range", "plateau"):
            pt = r["geom"].representative_point()
            labels.append((r["kind"], r["name"], 5, pt.x, pt.y))
    with open(os.path.join(out_dir, "labels.geojson"), "w", encoding="utf-8") as f:
        json.dump({"type": "FeatureCollection", "features": [
            {"type": "Feature", "properties": {"kind": k, "name": n, "rank": rk},
             "geometry": {"type": "Point", "coordinates": [round(x, 3), round(y, 3)]}}
            for k, n, rk, x, y in labels]}, f, ensure_ascii=False, separators=(",", ":"))

    # ---------- index ----------
    index = {"countries": {}, "continents": continent_index}
    for c in sorted(countries, key=lambda c: c["name"]):
        cities = sorted(c["cities"], key=lambda p: -p["pop"])
        capital = next((p["name"] for p in cities if p["capital"]), None)
        index["countries"][c["id"]] = {
            "name": c["name"],
            "long": c["long"],
            "continent": c["continent"],
            "subregion": c["subregion"],
            "pop": c["pop"],
            "capital": capital,
            "bbox": bbox(c["geom"]),
            "neighbours": sorted(c["neighbours"], key=lambda i: by_id[i]["name"]),
            "seas": sorted(c["seas"]),
            "rivers": sorted(c["rivers"]),
            "regions": [[k, v] for k, v in sorted(c["regions"].items())],
            "peaks": sorted(c["peaks"], key=lambda p: -p[1])[:25],
            "cities": [[p["name"], p["pop"], p["admin1"]] for p in cities[:60]],
        }
    with open(os.path.join(out_dir, "index.json"), "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, separators=(",", ":"))
    print("index.json", os.path.getsize(os.path.join(out_dir, "index.json")) // 1024, "KB")


if __name__ == "__main__":
    main()
