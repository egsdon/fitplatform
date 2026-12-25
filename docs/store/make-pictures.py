#!/usr/bin/env python3
"""Makes the stores' pictures: each screen under a line of text, in one dusk sky that goes on from picture to picture.

    python docs/store/make-pictures.py <folder of screens> android|iphone

The screens are PNGs named as in PAGES. The workflow "Store pictures" takes the iPhone's; for Android, run the UI test
server with STORE=1 and take them on an emulator. Needs Pillow."""
import math
import random
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

REPO = Path(__file__).resolve().parents[2]
FONTS = REPO / "mobile/designsystem/src/commonMain/composeResources/font"
SIGN = REPO / "mobile/androidApp/src/main/res/drawable/ic_launcher_foreground.xml"
SIZES = {"android": (1080, 1920), "iphone": (1320, 2868)}
PAGES = [
    ("1-plan", "A plan that fits\nyour week"),
    ("2-run", "The road runs\nwith you"),
    ("3-town", "Run your streets.\nHold your town."),
    ("4-street", "A lamp for every\nday you ran it"),
    ("5-questions", "Tell it what\nyou run for"),
    ("6-after", "Every run,\nas far as you went"),
    ("7-year", "A year of runs,\na sky of stars"),
    ("8-friends", "Your friends,\none house"),
]
# The app's own line about the map's data has faded by the time a picture is taken.
WITH_MAP = {"3-town", "4-street", "6-after"}
CREDIT = "© OpenStreetMap contributors"
WORDS = (255, 244, 235)


def rgb(code):
    return tuple(int(code[i:i + 2], 16) for i in (1, 3, 5))


def mix(a, b, part):
    return tuple(round(x + (y - x) * part) for x, y in zip(a, b))


def sky(width, height, pages, unit):
    top, middle, low, glow = map(rgb, ("#0B0D22", "#1B2350", "#3A2F63", "#C4603F"))
    picture = Image.new("RGB", (width * pages, height))
    draw = ImageDraw.Draw(picture)
    for y in range(height):
        at = y / height
        if at < 0.45:
            color = mix(top, middle, at / 0.45)
        elif at < 0.75:
            color = mix(middle, low, (at - 0.45) / 0.3)
        else:
            color = mix(low, glow, (at - 0.75) / 0.25 * 0.55)
        draw.line([(0, y), (width * pages, y)], fill=color)
    chance = random.Random(4)
    for _ in range(46 * pages):
        x, y = chance.random() * width * pages, chance.random() ** 1.5 * height * 0.6
        size = chance.choice([1, 1, 1.5, 2.2]) * unit
        color = mix(picture.getpixel((int(x), int(y))), (255, 244, 225), chance.uniform(0.25, 0.9))
        draw.ellipse([x - size, y - size, x + size, y + size], fill=color)
    for lift, color, swing, start in ((0.80, "#2A2450", 0.030, 1), (0.88, "#1A1838", 0.024, 5), (0.95, "#0F1020", 0.012, 9)):
        ridge = [
            (x, height * (lift + swing * math.sin(x / width * 2.1 + start) + swing * 0.6 * math.sin(x / width * 5.3 + start * 2)))
            for x in range(0, width * pages + 1, 8)
        ]
        draw.polygon([(0, height)] + ridge + [(width * pages, height)], fill=rgb(color))
    return picture


def rounded(width, height, radius):
    mask = Image.new("L", (width * 2, height * 2), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, width * 2 - 1, height * 2 - 1], radius * 2, fill=255)
    return mask.resize((width, height), Image.LANCZOS)


def page(back, screen, name, words, unit):
    width, height = back.size
    tall = height / width > 1.9
    draw = ImageDraw.Draw(back)
    font = ImageFont.truetype(str(FONTS / "outfit_bold.ttf"), round(92 * unit))
    at = (round(76 * unit), round((150 if tall else 96) * unit))
    draw.multiline_text(at, words, font=font, fill=WORDS, spacing=round(8 * unit))
    top = draw.multiline_textbbox(at, words, font=font, spacing=round(8 * unit))[3] + round(70 * unit)

    # A tall picture holds the whole screen; in a short one it runs off the bottom.
    wide = round(width - 2 * 92 * unit)
    high = round(screen.height * wide / screen.width)
    room = height - top - round(70 * unit)
    if tall and high > room:
        wide, high = round(screen.width * room / screen.height), room
    left, radius, edge = (width - wide) // 2, round(wide * 0.085), round(10 * unit)

    shade = Image.new("L", back.size, 0)
    ImageDraw.Draw(shade).rounded_rectangle([left - edge * 2, top - edge, left + wide + edge * 2, top + high + edge * 4], radius + edge, fill=150)
    back.paste((4, 4, 14), (0, 0), shade.filter(ImageFilter.GaussianBlur(28 * unit)))
    back.paste((58, 54, 92), (left - edge, top - edge), rounded(wide + 2 * edge, high + 2 * edge, radius + edge))
    back.paste(screen.resize((wide, high), Image.LANCZOS), (left, top), rounded(wide, high, radius))

    if name in WITH_MAP:
        small = ImageFont.truetype(str(FONTS / "outfit_medium.ttf"), round(23 * unit))
        box = draw.textbbox((0, 0), CREDIT, font=small)
        corner = (width - box[2] - round(26 * unit), height - box[3] - round(20 * unit))
        draw.text(corner, CREDIT, font=small, fill=(214, 208, 224), stroke_width=round(2 * unit), stroke_fill=(12, 12, 28))
    return back


def wide_picture():
    """The one Google Play shows above the listing: the sign from the app's icon, and the name."""
    back = sky(1536, 750, 2, 1.4).resize((2048, 500), Image.LANCZOS).crop((0, 0, 1024, 500))
    sign = Image.new("RGBA", (2160, 2160), (0, 0, 0, 0))
    draw = ImageDraw.Draw(sign)
    for path, color in re.findall(r'pathData="([^"]+)"\s+android:fillColor="([^"]+)"', SIGN.read_text(encoding="utf-8")):
        draw.polygon([(float(x) * 20, float(y) * 20) for x, y in re.findall(r"([\d.]+),([\d.]+)", path)], fill=color)
    sign = sign.crop(sign.getbbox())
    sign.thumbnail((250, 250), Image.LANCZOS)
    font = ImageFont.truetype(str(FONTS / "outfit_bold.ttf"), 118)
    draw = ImageDraw.Draw(back)
    box = draw.textbbox((0, 0), "Streethold", font=font)
    left = (1024 - sign.width - 44 - box[2]) // 2
    back.paste(sign, (left, (500 - sign.height) // 2), sign)
    draw.text((left + sign.width + 44, (500 - box[3] - box[1]) // 2), "Streethold", font=font, fill=WORDS)
    return back


def main():
    screens, phone = Path(sys.argv[1]), sys.argv[2]
    width, height = SIZES[phone]
    out = Path(__file__).resolve().parent / "pictures" / phone
    out.mkdir(parents=True, exist_ok=True)
    unit = width / 1080
    behind = sky(width, height, len(PAGES), unit)
    for i, (name, words) in enumerate(PAGES):
        screen = Image.open(screens / f"{name}.png").convert("RGB")
        back = behind.crop((width * i, 0, width * (i + 1), height))
        page(back, screen, name, words, unit).save(out / f"{name}.jpg", quality=91, subsampling=0, optimize=True)
    if phone == "android":
        wide_picture().save(out / "wide.jpg", quality=93, subsampling=0, optimize=True)


if __name__ == "__main__":
    main()
