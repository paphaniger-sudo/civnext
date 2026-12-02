"""Generates HUD/menu assets for the CivNext resource pack.

Outputs into src/main/resources/ui/:
  icons.png         - Font Awesome Free (solid) icons, 32x32 cells, coloured, left-aligned
  icons.json        - icon name -> {index, advance at the HUD glyph height}
  vanilla_font.json - vanilla bitmap providers (ascii/accented/nonlatin) with exact per-char advances,
                      so the server can measure text drawn with the shifted HUD fonts
  ICONS-LICENSE.txt - Font Awesome attribution (icons are CC BY 4.0)

Usage: python tools/hud_assets.py   (needs: pillow fonttools brotli pyyaml)
"""
import io
import json
import os
import sys
import tarfile
import urllib.request

import yaml
from fontTools.ttLib import TTFont
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "resources", "ui")
CACHE = os.path.join(ROOT, "build", "hud-cache")
MC = "https://raw.githubusercontent.com/misode/mcmeta/1.21.11-assets/assets/minecraft"
FA_REGISTRY = "https://registry.npmjs.org/@fortawesome/fontawesome-free/latest"

CELL = 32
COLS = 16
GLYPH_H = 9

# name -> (font awesome icon, accent colour)
ICONS = [
    ("coin", "coins", 0xF5C542),
    ("hammer", "hammer", 0xC9CED6),
    ("flask", "flask", 0x6FD3FF),
    ("culture", "masks-theater", 0xD98CFF),
    ("smile", "face-smile", 0xFFD166),
    ("frown", "face-frown", 0xFF7A7A),
    ("build", "trowel-bricks", 0xE8955A),
    ("treasury", "building-columns", 0xF2D27A),
    ("city", "city", 0x8FB8FF),
    ("town", "chess-rook", 0x8FB8FF),
    ("star", "star", 0xFFD34D),
    ("users", "users", 0xB8C4D6),
    ("civ", "landmark-flag", 0xE58CFF),
    ("gem", "gem", 0x7FE3D0),
    ("user", "user", 0xE6E6E6),
    ("book", "book", 0xE8B26A),
    ("camp", "campground", 0xFF9F5A),
    ("quests", "list-check", 0x9BE38C),
    ("buffs", "wand-magic-sparkles", 0xFFD166),
    ("guide", "compass", 0x7FD4FF),
    ("steward", "user-tie", 0xC7A7FF),
    ("settings", "gear", 0xB0B6C0),
    ("exchange", "scale-balanced", 0xF5C542),
    ("world", "earth-europe", 0x6FC3FF),
    ("help", "circle-question", 0x9FD8FF),
    ("recipes", "book-open", 0xE8B26A),
    ("shield", "shield-halved", 0x9BE38C),
    ("sword", "khanda", 0xFF8A8A),
    ("clock", "clock", 0xC9CED6),
    ("heart", "heart", 0xFF6B81),
    ("rat", "otter", 0xC4AE94),
    ("broom", "broom", 0xE8C27A),
    ("flag", "flag", 0x8FB8FF),
    ("hourglass", "hourglass-half", 0xFF8A8A),
    ("crown", "crown", 0xFFD34D),
    ("target", "bullseye", 0xFF7A7A),
    ("left", "caret-left", 0xE6E6E6),
    ("right", "caret-right", 0xE6E6E6),
    ("scout", "binoculars", 0xFFD166),
    ("peace", "dove", 0x9BE38C),
]


def fetch(url, name):
    os.makedirs(CACHE, exist_ok=True)
    path = os.path.join(CACHE, name)
    if not os.path.exists(path):
        print("download", url)
        with urllib.request.urlopen(url, timeout=60) as r, open(path, "wb") as f:
            f.write(r.read())
    with open(path, "rb") as f:
        return f.read()


def font_awesome():
    meta = json.loads(fetch(FA_REGISTRY, "fa-latest.json"))
    tgz = fetch(meta["dist"]["tarball"], "fa-%s.tgz" % meta["version"])
    tar = tarfile.open(fileobj=io.BytesIO(tgz), mode="r:gz")
    woff2 = tar.extractfile("package/webfonts/fa-solid-900.woff2").read()
    icons = yaml.safe_load(tar.extractfile("package/metadata/icons.yml").read())
    license_text = tar.extractfile("package/LICENSE.txt").read().decode("utf-8")
    font = TTFont(io.BytesIO(woff2))
    font.flavor = None
    ttf = io.BytesIO()
    font.save(ttf)
    return meta["version"], ttf.getvalue(), icons, license_text


def render_icons(ttf, icons):
    rows = (len(ICONS) + COLS - 1) // COLS
    atlas = Image.new("RGBA", (COLS * CELL, rows * CELL), (0, 0, 0, 0))
    info = {}
    size = CELL * 4
    font = ImageFont.truetype(io.BytesIO(ttf), size)
    for i, (key, fa, rgb) in enumerate(ICONS):
        meta = icons.get(fa)
        if meta is None or "solid" not in meta.get("free", meta.get("styles", [])):
            sys.exit("icon %s is not in Font Awesome Free solid" % fa)
        ch = chr(int(meta["unicode"], 16))
        big = Image.new("L", (size * 2, size * 2), 0)
        ImageDraw.Draw(big).text((size // 2, size // 2), ch, font=font, fill=255)
        box = big.getbbox()
        if box is None:
            sys.exit("icon %s rendered empty" % fa)
        glyph = big.crop(box)
        inner = CELL - 4
        scale = inner / max(glyph.width, glyph.height)
        gw, gh = max(1, round(glyph.width * scale)), max(1, round(glyph.height * scale))
        glyph = glyph.resize((gw, gh), Image.LANCZOS)
        colour = Image.new("RGBA", glyph.size, ((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255))
        colour.putalpha(glyph.point(lambda a: 0 if a < 40 else a))
        cx, cy = (i % COLS) * CELL, (i // COLS) * CELL
        atlas.alpha_composite(colour, (cx, cy + (CELL - gh) // 2))
        width = actual_width(atlas, cx, cy, CELL, CELL)
        info[key] = {"index": i, "advance": int(0.5 + width * GLYPH_H / CELL) + 1, "fa": fa}
    return atlas, info


def actual_width(img, x0, y0, w, h):
    px = img.load()
    for x in range(w - 1, -1, -1):
        for y in range(h):
            if px[x0 + x, y0 + y][3] != 0:
                return x + 1
    return 0


def vanilla_font():
    include = json.loads(fetch(MC + "/font/include/default.json", "include_default.json"))
    providers, widths = [], {}
    for p in include["providers"]:
        if p.get("type") != "bitmap":
            continue
        ns, path = p["file"].split(":", 1)
        img = Image.open(io.BytesIO(fetch(MC + "/textures/" + path, path.replace("/", "_")))).convert("RGBA")
        chars = p["chars"]
        rows, cols = len(chars), len(chars[0])
        cw, ch = img.width // cols, img.height // rows
        height = p.get("height", 8)
        scale = height / ch
        for r, line in enumerate(chars):
            for c, s in enumerate(line):
                cp = ord(s)
                if cp == 0 or str(cp) in widths:
                    continue
                width = actual_width(img, c * cw, r * ch, cw, ch)
                widths[str(cp)] = int(0.5 + width * scale) + 1
        providers.append({"file": p["file"], "ascent": p["ascent"], "height": height, "chars": chars})
    widths[str(ord(" "))] = 4
    return {"providers": providers, "widths": widths}


def main():
    os.makedirs(OUT, exist_ok=True)
    version, ttf, icons, license_text = font_awesome()
    atlas, info = render_icons(ttf, icons)
    atlas.save(os.path.join(OUT, "icons.png"), optimize=True)
    with open(os.path.join(OUT, "icons.json"), "w", encoding="utf-8") as f:
        json.dump({"cell": CELL, "cols": COLS, "height": GLYPH_H, "fa": version, "icons": info}, f, indent=1)
    vf = vanilla_font()
    with open(os.path.join(OUT, "vanilla_font.json"), "w", encoding="utf-8") as f:
        json.dump(vf, f, ensure_ascii=True, separators=(",", ":"))
    with open(os.path.join(OUT, "ICONS-LICENSE.txt"), "w", encoding="utf-8") as f:
        f.write("HUD and menu icons: Font Awesome Free %s by Fonticons, Inc. - https://fontawesome.com\n" % version)
        f.write("Icons licensed under CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/).\n")
        f.write("Rasterized and recoloured for CivNext.\n\n")
        f.write(license_text)
    print("icons:", len(info), "fa", version, "| vanilla chars:", len(vf["widths"]), "providers:", len(vf["providers"]))


if __name__ == "__main__":
    main()
