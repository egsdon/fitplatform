"""Builds the app's own map: a folder of tiles for one part of the world, ready for the server.

    python infra/map/build.py <work folder> <west,south,east,north>

The corners are in degrees, such as 7.40,43.72,7.45,43.76 for Monaco. The tiles are cut out of VersaTiles' map of the world
(versatiles.org), whose Shortbread layout asks for no credit; only the parts needed are fetched. For everywhere else
the server sends the phone to VersaTiles. Map data: OpenStreetMap contributors, ODbL.
"""
import hashlib, os, platform, shutil, subprocess, sys, tarfile, urllib.request
from pathlib import Path

VERSION = "v5.20.0"
WINDOWS_SHA256 = "786ee522d5bd4f8eb2c057676c6607391e4a1062274716d80fb706e395f2bf2a"
WORLD = "https://download.versatiles.org/osm-vector/osm-vector.versatiles"
FONTS = "https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/"
FONT_RANGES = [0, 256, 512, 768, 1024, 7680, 8192]


def fetch(url, to):
    if not to.exists():
        part = to.with_suffix(".part")
        request = urllib.request.Request(url, headers={"User-Agent": "fitness-app/1.0"})
        with urllib.request.urlopen(request, timeout=60) as r, open(part, "wb") as f:
            shutil.copyfileobj(r, f)
        part.replace(to)
    return to


def versatiles(work):
    """The program that cuts tiles out: VERSATILES, the one on PATH, or on Windows its release."""
    known = os.environ.get("VERSATILES") or shutil.which("versatiles")
    if known:
        return known
    if platform.system() != "Windows":
        sys.exit("Install versatiles first: https://docs.versatiles.org/guides/install_versatiles.html")
    name = "versatiles-windows-x86_64.tar.gz"
    packed = fetch(f"https://github.com/versatiles-org/versatiles-rs/releases/download/{VERSION}/{name}", work / name)
    if hashlib.sha256(packed.read_bytes()).hexdigest() != WINDOWS_SHA256:
        sys.exit(f"{name} isn't the one expected")
    with tarfile.open(packed) as tar:
        tar.extract("versatiles.exe", work, filter="data")
    return str(work / "versatiles.exe")


def main():
    work, corners = Path(sys.argv[1]).resolve(), sys.argv[2]
    work.mkdir(parents=True, exist_ok=True)
    tiles = work / "tiles"
    if not tiles.exists():
        subprocess.run([versatiles(work), "convert", f"--bbox={corners}", "--compress=gzip", WORLD, str(tiles)], check=True)
    count = 0
    with tarfile.open(work / "map.tar", "w") as tar:
        for tile in sorted(tiles.glob("*/*/*.pbf.gz")):
            z, x, y = tile.relative_to(tiles).parts
            tar.add(tile, arcname=f"streets/{z}/{x}/{y.removesuffix('.gz')}")
            count += 1
        for first in FONT_RANGES:
            font = f"{first}-{first + 255}.pbf"
            tar.add(fetch(FONTS + font, work / f"font-{font}"), arcname=f"fonts/Noto Sans Regular/{font}")
    print(f"{count} tiles, {(work / 'map.tar').stat().st_size // 2 ** 20} MB: {work / 'map.tar'}")


main()
