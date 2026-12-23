#!/usr/bin/env python3
"""Builds engine/cities.json from GeoNames, for engine/Places.js.

    mkdir geonames && (cd geonames && curl -O https://download.geonames.org/export/dump/cities500.zip)
    python3 -I tools/build-cities.py geonames/cities500.zip engine/cities.json

GeoNames is CC BY 4.0: the README credits it. (Android's list of 238,000 towns
is android/tools/build-towns.py's, from the same file.)

What gets in: every capital, the biggest town of every time zone, and every
city of a million, unless it is within 25 km of a bigger one. So there is
somewhere to pick near most people, and a right clock for everyone. Of two
with the same name and time zone, which nothing tells apart, the bigger.

The file: [name, time zone, latitude, longitude, thousands of people], biggest
first.
"""
import json
import math
import sys
import unicodedata
import zipfile

MILLION = 1000000
APART_KM = 25
# Historical, abandoned, destroyed, or a part of another town.
SKIP = {"PPLH", "PPLQ", "PPLW", "PPLCH", "PPLX"}
# Split from America/Santiago in 2025, so a Mac or a Linux machine that is a
# little behind doesn't know it, and would show the wrong time.
NEW_ZONES = {"America/Coyhaique"}
# GeoNames has these parts of Auckland, by their numbers there, on the Chatham
# Islands' clock.
WRONG = {"13631316", "13631317"}
LETTERS = str.maketrans({"ø": "o", "Ø": "O", "ł": "l", "Ł": "L", "đ": "d", "Đ": "D", "ı": "i", "ħ": "h", "ß": "ss", "æ": "ae", "ð": "d", "þ": "th",
                         "’": "'", "‘": "'", "ʻ": "'", "ʼ": "'", ".": ""})


def plain(name):
    """As someone would type it: no accents, no periods."""
    return "".join(c for c in unicodedata.normalize("NFKD", name) if unicodedata.category(c) != "Mn").translate(LETTERS)


def km(a, b):
    lat1, lon1, lat2, lon2 = map(math.radians, (*a, *b))
    h = math.sin((lat2 - lat1) / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin((lon2 - lon1) / 2) ** 2
    return 12742 * math.asin(math.sqrt(h))


def main(source, target):
    with zipfile.ZipFile(source) as z:
        rows = [line.split("\t") for line in z.read("cities500.txt").decode("utf8").splitlines()]
    towns = [{"name": plain(r[1]), "zone": r[17], "at": (float(r[4]), float(r[5])), "people": int(r[14] or 0), "capital": r[7] == "PPLC"}
             for r in rows if r[7] not in SKIP and r[17] not in NEW_ZONES and r[0] not in WRONG]
    towns.sort(key=lambda t: (-t["people"], t["name"]))

    kept, zones, names = [], set(), set()
    for t in towns:
        first = t["zone"] not in zones
        zones.add(t["zone"])
        big = t["people"] >= MILLION and all(km(t["at"], k["at"]) >= APART_KM for k in kept)
        if (first or t["capital"] or big) and (t["name"], t["zone"]) not in names:
            names.add((t["name"], t["zone"]))
            kept.append(t)

    lines = [json.dumps([t["name"], t["zone"], round(t["at"][0], 2), round(t["at"][1], 2), round(t["people"] / 1000)], ensure_ascii=False,
                        separators=(",", ":")) for t in kept]
    with open(target, "w", encoding="utf8") as out:
        out.write("[" + ",\n".join(lines) + "]\n")
    print(f"{len(kept)} cities in {len(zones)} time zones")


if __name__ == "__main__":
    main(*sys.argv[1:])
