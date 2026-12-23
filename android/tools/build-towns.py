#!/usr/bin/env python3
"""Builds app/src/main/assets/towns.txt from GeoNames, for core/Towns.kt.

    mkdir geonames && cd geonames
    for f in cities500.zip admin1CodesASCII.txt countryInfo.txt; do
      curl -O https://download.geonames.org/export/dump/$f
    done
    cd .. && python3 android/tools/build-towns.py geonames android/app/src/main/assets/towns.txt

GeoNames is CC BY 4.0: the app and the README credit it.

The file, UTF-8, tabs between fields:
    line 1   where the towns start and where the other names start, in bytes
    line 2   time zones
    line 3   regions: region|country|region code|country code
    towns    name, population (roughly), latitude, longitude, region, zone;
             sorted by folded name, by byte
    names    folded other name, where its town's line starts; sorted by byte
"""
import sys
import unicodedata
import zipfile

# Towns at least this big can be found by their names in other languages.
OTHER_NAMES_FROM = 100000
# Gone, abandoned, or destroyed.
SKIP = {"PPLH", "PPLQ", "PPLW", "PPLCH"}
# Towns GeoNames has on a neighbor's clock, by their numbers there: two parts of
# Auckland, one of Brunei's capital, and a border town that keeps Texas's time.
CLOCKS = {"13631316": "Pacific/Auckland", "13631317": "Pacific/Auckland", "13535832": "Asia/Brunei", "3514868": "America/Matamoros"}
LETTERS = str.maketrans({"ß": "ss", "ø": "o", "đ": "d", "ł": "l", "æ": "ae", "œ": "oe", "ı": "i", "ð": "d", "þ": "th",
                         "-": " ", ".": "", "'": "", "’": "", "‘": "", "`": "", "ʻ": "", "ʼ": ""})


def fold(name):
    """As Towns.fold does it. TownsTest checks the two agree."""
    plain = "".join(c for c in unicodedata.normalize("NFKD", name) if unicodedata.category(c) != "Mn")
    return " ".join(plain.lower().translate(LETTERS).split())


def main(source, target):
    countries = {}
    for line in open(f"{source}/countryInfo.txt", encoding="utf8"):
        if not line.startswith("#"):
            f = line.split("\t")
            countries[f[0]] = f[4]
    regions = {}
    for line in open(f"{source}/admin1CodesASCII.txt", encoding="utf8"):
        f = line.split("\t")
        regions[f[0]] = f[1]

    zone_ids, region_ids, towns, names = {}, {}, [], set()
    with zipfile.ZipFile(f"{source}/cities500.zip") as z:
        rows = [line.split("\t") for line in z.read("cities500.txt").decode("utf8").splitlines()]
    rows = [r for r in rows if r[7] not in SKIP and fold(r[1])]
    rows.sort(key=lambda r: (fold(r[1]).encode(), -int(r[14] or 0)))
    size = 0
    for r in rows:
        name, ascii_name, others, country, admin = r[1], r[2], r[3], r[8], r[10]
        code = admin if admin.isalpha() else ""
        region = "|".join((regions.get(f"{country}.{admin}", ""), countries.get(country, country), code, country))
        population = int(r[14] or 0)
        line = "\t".join((
            name, str(int(float(f"{population:.1e}"))), f"{float(r[4]):.2f}", f"{float(r[5]):.2f}",
            str(region_ids.setdefault(region, len(region_ids))), str(zone_ids.setdefault(CLOCKS.get(r[0], r[17]), len(zone_ids))),
        )).encode() + b"\n"
        keys = {fold(ascii_name)}
        if population >= OTHER_NAMES_FROM:
            keys |= {fold(other) for other in others.split(",")}
        names |= {(key.encode(), size) for key in keys if key and key != fold(name)}
        towns.append(line)
        size += len(line)

    head = ("\t".join(zone_ids) + "\n" + "\t".join(region_ids) + "\n").encode()
    start = 18 + len(head)
    with open(target, "wb") as out:
        out.write(f"{start:08d}\t{start + size:08d}\n".encode() + head)
        out.writelines(towns)
        out.writelines(key + f"\t{start + at}\n".encode() for key, at in sorted(names))
    print(f"{len(towns)} towns, {len(names)} other names")


if __name__ == "__main__":
    main(*sys.argv[1:])
