"""Offline HUD preview: lays out a bossbar title the way the client does and applies the CivNext shader math.

Usage: python tools/hud_preview.py build/hudcheck   (after running HudDump)
Writes preview_shader.png (overlay fonts + shader) and preview_fallback.png (base fonts, no shader).
"""
import io
import json
import os
import re
import sys
import zipfile

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, "build", "hud-cache")
GUI_W, GUI_H, SCALE = 640, 360, 3
LIFT, ROWS, ROW_H, MARGIN_X, MARGIN_Y = 4096, 8, 14, 6, 5


def load_texture(zf, ref):
    ns, path = ref.split(":", 1)
    if ns == "minecraft":
        return Image.open(os.path.join(CACHE, path.replace("/", "_"))).convert("RGBA")
    return Image.open(io.BytesIO(zf.read("assets/%s/textures/%s" % (ns, path)))).convert("RGBA")


class Font:
    def __init__(self, zf, data):
        self.space, self.glyphs = {}, {}
        for p in data["providers"]:
            if p["type"] == "space":
                for k, v in p["advances"].items():
                    self.space.setdefault(k, v)
                continue
            tex = load_texture(zf, p["file"])
            rows = p["chars"]
            cols = len(rows[0])
            cw, ch = tex.width // cols, tex.height // len(rows)
            height = p.get("height", 8)
            scale = height / ch
            for r, line in enumerate(rows):
                for c, s in enumerate(line):
                    if s == "\0" or s in self.glyphs or s in self.space:
                        continue
                    cell = tex.crop((c * cw, r * ch, c * cw + cw, r * ch + ch))
                    w = 0
                    px = cell.load()
                    for x in range(cw - 1, -1, -1):
                        if any(px[x, y][3] for y in range(ch)):
                            w = x + 1
                            break
                    self.glyphs[s] = (cell.crop((0, 0, max(w, 1), ch)), w * scale, height, p["ascent"], int(0.5 + w * scale) + 1)

    def advance(self, s):
        if s in self.space:
            return self.space[s]
        g = self.glyphs.get(s)
        if g is None:
            raise KeyError("missing glyph U+%04X" % ord(s))
        return g[4]


def flatten(comp, style=None, out=None):
    style = dict(style or {})
    out = [] if out is None else out
    for k in ("font", "color", "shadow_color"):
        if k in comp:
            style[k] = comp[k]
    if comp.get("text"):
        out.append((comp["text"], style))
    for ch in comp.get("extra", []):
        flatten(ch if isinstance(ch, dict) else {"text": ch}, style, out)
    return out


def rgb(c):
    named = {"white": "#FFFFFF", "gray": "#AAAAAA", "dark_gray": "#555555", "black": "#000000"}
    if c is None:
        return (255, 255, 255)
    c = int(named.get(c, c)[1:], 16)
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def shader(x, y):
    if y < LIFT:
        return x, y
    slot = int(y) // LIFT
    local = y - slot * LIFT
    d = local - 3.0 - 19.0 * ((local + 3.0) // 19.0)
    anchor, row = (slot - 1) // ROWS, (slot - 1) % ROWS
    lx = x - GUI_W // 2
    if anchor == 0:
        return MARGIN_X + lx, MARGIN_Y + row * ROW_H + d
    return GUI_W - MARGIN_X + lx, GUI_H // 2 - ROW_H * 2 + row * ROW_H + d


def render(zf, prefix, title, apply_shader, path):
    fonts = {}
    runs = flatten(title)

    def font(key):
        if key not in fonts:
            ns, name = key.split(":", 1)
            fonts[key] = Font(zf, json.loads(zf.read(prefix + "assets/%s/font/%s.json" % (ns, name))))
        return fonts[key]

    width = sum(font(st["font"]).advance(s) for text, st in runs for s in text)
    img = Image.new("RGBA", (GUI_W * SCALE, GUI_H * SCALE))
    for y in range(img.height):
        t = y / img.height
        for_row = (int(92 + 60 * t), int(150 + 40 * t), int(205 - 30 * t), 255)
        img.paste(for_row, (0, y, img.width, y + 1))
    start = GUI_W // 2 - width // 2
    for shadow in (True, False):
        pen = start
        for text, st in runs:
            f = font(st["font"])
            flat = st.get("shadow_color") in (0, "#00000000")
            col = rgb(st.get("color"))
            for s in text:
                if s in f.space:
                    pen += f.space[s]
                    continue
                cell, w, h, ascent, adv = f.glyphs[s]
                if not (shadow and flat) and w > 0:
                    off = 1 if shadow else 0
                    x0, y0 = pen + off, 3 + 7 - ascent + off
                    if apply_shader:
                        x0, y0 = shader(x0, y0)
                    if 0 <= y0 < GUI_H:
                        q = cell.resize((max(1, round(w * SCALE)), round(h * SCALE)), Image.NEAREST)
                        mul = [c * (0.25 if shadow else 1.0) / 255.0 for c in col]
                        r, g, b, a = q.split()
                        q = Image.merge("RGBA", (r.point(lambda v: v * mul[0]), g.point(lambda v: v * mul[1]), b.point(lambda v: v * mul[2]), a.point(lambda v: 0 if v < 26 else v)))
                        img.alpha_composite(q, (round(x0 * SCALE), round(y0 * SCALE)))
                pen += adv
    img.save(path)
    return width


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "build", "hudcheck")
    zf = zipfile.ZipFile(os.path.join(out, "hud-pack.zip"))
    title = json.loads(open(os.path.join(out, "hud-title.json"), encoding="utf-8").read())
    for name in zf.namelist():
        if name.endswith(".json"):
            json.loads(zf.read(name))
    w1 = render(zf, "civnext_hud_1_21_9/", title, True, os.path.join(out, "preview_shader.png"))
    w2 = render(zf, "", title, False, os.path.join(out, "preview_fallback.png"))
    print("net title width (must be 0):", w1, w2)
    sys.exit(0 if w1 == 0 and w2 == 0 else 1)


if __name__ == "__main__":
    main()
