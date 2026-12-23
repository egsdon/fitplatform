"""Builds the app's own map: a folder of tiles for the areas named, ready for the server.

    python infra/map/build.py <work folder> <area> [<area> ...]

An area is a path at download.geofabrik.de, such as europe/monaco. Needs Java 25 (JAVA25, or java on PATH), about 3 GB of
memory and 3 GB of disk. Only what the app draws goes in (MapStyle.kt), and only tiles that lie wholly inside an area:
the server sends the phone to OpenFreeMap for the rest. Map data: OpenStreetMap contributors, ODbL.
"""
import hashlib, math, os, shutil, sqlite3, subprocess, sys, tarfile, urllib.request
from pathlib import Path

PLANETILER = "https://github.com/onthegomap/planetiler/releases/download/v0.11.2/planetiler.jar"
PLANETILER_SHA256 = "ef972d7ce4688c182fe05399dbebc877cb23ea38467f91454f61c9d95fb32248"
FONTS = "https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/"
FONT_RANGES = [0, 256, 512, 768, 1024, 7680, 8192]
LAYERS = "landcover,park,water,waterway,transportation,transportation_name,boundary,place"


def fetch(url, to):
    if not to.exists():
        part = to.with_suffix(".part")
        request = urllib.request.Request(url, headers={"User-Agent": "fitness-app/1.0"})
        with urllib.request.urlopen(request, timeout=60) as r, open(part, "wb") as f:
            shutil.copyfileobj(r, f)
        part.replace(to)
    return to


def rings(poly):
    """The area's outlines, as (lng, lat) lists; holes ("!") apart."""
    inside, holes, ring = [], [], None
    for line in poly.read_text().splitlines()[1:]:
        word = line.split()
        if not word:
            continue
        if word[0] == "END":
            ring = None
        elif ring is None:
            ring = []
            (holes if word[0].startswith("!") else inside).append(ring)
        else:
            ring.append((float(word[0]), float(word[1])))
    return inside, holes


def within(ring, x, y):
    hit = False
    for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]):
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            hit = not hit
    return hit


def crosses(ring, w, s, e, n):
    """Whether the outline passes through the box."""
    for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]):
        if max(x1, x2) < w or min(x1, x2) > e or max(y1, y2) < s or min(y1, y2) > n:
            continue
        t0, t1 = 0.0, 1.0
        dx, dy = x2 - x1, y2 - y1
        for p, q in ((-dx, x1 - w), (dx, e - x1), (-dy, y1 - s), (dy, n - y1)):
            if p == 0:
                if q < 0:
                    t0 = 2
            elif p < 0:
                t0 = max(t0, q / p)
            else:
                t1 = min(t1, q / p)
        if t0 <= t1:
            return True
    return False


def whole(area, z, x, y):
    inside, holes = area
    k = 2 ** z
    lat = lambda row: math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * row / k))))
    w, e, n, s = x / k * 360 - 180, (x + 1) / k * 360 - 180, lat(y), lat(y + 1)
    return any(within(r, w, s) for r in inside) and not any(within(r, w, s) for r in holes) and not any(crosses(r, w, s, e, n) for r in inside + holes)


def main():
    work, areas = Path(sys.argv[1]).resolve(), sys.argv[2:]
    work.mkdir(parents=True, exist_ok=True)
    jar = fetch(PLANETILER, work / "planetiler.jar")
    if hashlib.sha256(jar.read_bytes()).hexdigest() != PLANETILER_SHA256:
        sys.exit("planetiler.jar isn't the one expected")
    out = work / "tiles"
    if out.exists():
        shutil.rmtree(out)
    count = 0
    for area in areas:
        name = area.split("/")[-1]
        poly = rings(fetch(f"https://download.geofabrik.de/{area}.poly", work / f"{name}.poly"))
        made = work / f"{name}.mbtiles"
        with open(work / f"{name}.log", "w") as log:
            subprocess.run(
                [os.environ.get("JAVA25", "java"), "-Xmx3g", "-jar", str(jar), "--download", f"--osm-url=https://download.geofabrik.de/{area}-latest.osm.pbf",
                 f"--osm-path=data/sources/{name}.osm.pbf", f"--output={made.name}", "--force", "--threads=6", f"--only-layers={LAYERS}"],
                cwd=work, stdout=log, stderr=subprocess.STDOUT, check=True,
            )
        db = sqlite3.connect(made)
        for z, x, row, data in db.execute("select zoom_level, tile_column, tile_row, tile_data from tiles"):
            y = 2 ** z - 1 - row
            if whole(poly, z, x, y):
                to = out / str(z) / str(x) / f"{y}.pbf"
                to.parent.mkdir(parents=True, exist_ok=True)
                to.write_bytes(data)  # gzipped already
                count += 1
        db.close()
    fonts = out / "fonts" / "Noto Sans Regular"
    fonts.mkdir(parents=True)
    for first in FONT_RANGES:
        shutil.copy(fetch(f"{FONTS}{first}-{first + 255}.pbf", work / f"font-{first}.pbf"), fonts / f"{first}-{first + 255}.pbf")
    with tarfile.open(work / "map.tar", "w") as tar:
        tar.add(out, arcname=".")
    print(f"{count} tiles, {(work / 'map.tar').stat().st_size // 2 ** 20} MB: {work / 'map.tar'}")


main()
