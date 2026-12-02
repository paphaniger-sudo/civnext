# -*- coding: utf-8 -*-
"""Изометрический и ортографический рендер .def шаблона (Pillow)."""
import sys, os, re
from PIL import Image, ImageDraw

COL = {
    "stone_bricks": (122, 122, 122), "mossy_stone_bricks": (105, 120, 95), "cracked_stone_bricks": (110, 110, 110),
    "polished_andesite": (132, 135, 134), "andesite": (128, 128, 128), "cobblestone": (118, 118, 118), "mossy_cobblestone": (100, 118, 90),
    "stone": (125, 125, 125), "gravel": (128, 124, 122), "smooth_stone": (160, 160, 160), "polished_deepslate": (72, 72, 74),
    "deepslate_tiles": (55, 55, 58), "deepslate_tile_stairs": (60, 60, 63), "deepslate_tile_slab": (58, 58, 61), "polished_deepslate_slab": (78, 78, 80),
    "white_concrete": (236, 240, 242), "calcite": (225, 225, 220), "white_terracotta": (210, 178, 161), "quartz_block": (236, 232, 226),
    "dark_oak_log": (60, 45, 28), "stripped_dark_oak_log": (80, 60, 38), "dark_oak_planks": (66, 43, 21), "dark_oak_slab": (66, 43, 21),
    "spruce_planks": (114, 84, 48), "spruce_stairs": (114, 84, 48), "oak_sign": (160, 130, 80), "dark_oak_fence": (66, 43, 21),
    "gold_block": (250, 210, 60), "waxed_cut_copper": (190, 110, 80), "lightning_rod": (200, 120, 90),
    "red_concrete": (142, 33, 33), "red_terracotta": (143, 61, 47), "red_carpet": (160, 40, 40), "red_banner": (160, 40, 40), "red_wall_banner": (160, 40, 40),
    "white_banner": (240, 240, 240), "white_wall_banner": (240, 240, 240), "mangrove_fence": (117, 54, 48),
    "white_stained_glass_pane": (250, 250, 250), "gray_stained_glass_pane": (70, 70, 80), "waxed_cut_copper_slab": (190, 110, 80), "water": (50, 90, 200), "lily_pad": (40, 120, 40), "prismarine": (90, 150, 140), "dark_prismarine": (50, 90, 80),
    "grass_block": (95, 160, 60), "moss_block": (80, 130, 50), "sand": (220, 205, 160), "smooth_sandstone": (225, 210, 165),
    "cherry_log": (60, 40, 40), "cherry_leaves": (240, 170, 200), "azalea_leaves": (90, 130, 60), "flowering_azalea_leaves": (140, 130, 120),
    "azalea": (80, 120, 50), "flowering_azalea": (150, 120, 130), "lantern": (255, 200, 90), "andesite_wall": (128, 128, 128), "cobblestone_slab": (118, 118, 118),
    "pink_tulip": (230, 160, 190), "red_tulip": (200, 40, 40), "poppy": (200, 30, 30), "short_grass": (90, 150, 60), "fern": (80, 140, 60), "pink_petals": (240, 170, 200),
    "dark_oak_trapdoor": (66, 43, 21), "dark_oak_door": (66, 43, 21), "ladder": (150, 120, 70), "polished_blackstone_slab": (40, 36, 42),
    "stone_brick_stairs": (122, 122, 122), "mossy_stone_brick_stairs": (105, 120, 95), "cobblestone_stairs": (118, 118, 118), "polished_andesite_stairs": (132, 135, 134),
    "bedrock": (60, 60, 60), "dirt": (120, 85, 60), "podzol": (90, 65, 40), "oak_planks": (170, 135, 80), "oak_stairs": (170, 135, 80), "oak_fence": (170, 135, 80),
    "oak_log": (100, 80, 50), "spruce_leaves": (60, 90, 60), "oak_leaves": (70, 130, 50), "oak_trapdoor": (170, 135, 80), "oak_slab": (170, 135, 80),
    "purple_concrete": (100, 32, 156), "glowstone": (250, 220, 130), "light_blue_terracotta": (113, 108, 137), "cyan_concrete": (21, 119, 136),
    "smooth_stone_slab": (160, 160, 160), "spruce_log": (60, 40, 20), "sugar_cane": (140, 190, 90), "dark_oak_stairs": (66, 43, 21),
    "chain": (50, 50, 55), "sea_lantern": (170, 220, 210), "end_rod": (240, 240, 230), "bookshelf": (150, 110, 70), "smooth_quartz": (236, 232, 226),
    "quartz_slab": (236, 232, 226), "quartz_stairs": (236, 232, 226), "chiseled_quartz_block": (230, 226, 220), "quartz_pillar": (236, 232, 226),
    "yellow_terracotta": (186, 133, 35), "orange_terracotta": (161, 83, 37), "black_concrete": (8, 10, 15), "gray_concrete": (55, 58, 62),
    "light_gray_concrete": (125, 125, 115), "deepslate_bricks": (70, 70, 72), "deepslate_brick_stairs": (72, 72, 74), "deepslate_brick_slab": (72, 72, 74),
    "cut_copper": (190, 110, 80), "waxed_oxidized_copper": (80, 160, 130), "waxed_weathered_copper": (110, 155, 110), "copper_block": (190, 110, 80),
    "blackstone": (42, 36, 42), "polished_blackstone": (50, 44, 50), "polished_blackstone_bricks": (48, 42, 48), "crimson_planks": (100, 50, 70),
    "red_nether_bricks": (70, 10, 15), "nether_bricks": (44, 22, 26), "iron_bars": (140, 140, 140), "birch_planks": (200, 180, 130),
}
PARTIAL_SLAB = ("_slab",)
THIN = ("_fence", "_pane", "_wall", "lantern", "lightning_rod", "end_rod", "chain", "ladder", "_banner", "sign", "iron_bars")
FLAT = ("carpet", "lily_pad", "pink_petals", "trapdoor")
PLANT = ("tulip", "poppy", "short_grass", "fern", "azalea", "sugar_cane")


def load(path):
    d = {}
    with open(path, encoding="utf-8") as f:
        sx, sy, sz = map(int, f.readline().strip().split(";"))
        for line in f:
            line = line.rstrip("\n")
            if not line.strip():
                continue
            pos, _, rest = line.partition(",")
            x, y, z = map(int, pos.split(":"))
            spec = rest[: rest.find("]") + 1] if rest.startswith("minecraft:") and "[" in rest.split(",")[0] else rest.split(",")[0]
            name = spec.split("[")[0].replace("minecraft:", "")
            if name == "air":
                continue
            props = {}
            if "[" in spec:
                for kv in spec[spec.find("[") + 1: -1].split(","):
                    k, _, v = kv.partition("=")
                    props[k] = v
            d[(x, y, z)] = (name, props)
    return (sx, sy, sz), d


DYES = {
    "white": (240, 240, 240), "light_gray": (150, 150, 145), "gray": (70, 75, 80), "black": (25, 25, 30), "brown": (110, 70, 40),
    "red": (170, 45, 40), "orange": (225, 120, 30), "yellow": (240, 200, 50), "lime": (120, 190, 30), "green": (85, 110, 30),
    "cyan": (25, 140, 145), "light_blue": (90, 170, 215), "blue": (55, 65, 165), "purple": (125, 50, 170), "magenta": (185, 70, 175), "pink": (235, 140, 165),
}
EXTRA = {
    "cut_sandstone": (215, 200, 155), "chiseled_sandstone": (210, 195, 150), "smooth_sandstone_stairs": (225, 210, 165), "smooth_sandstone_slab": (225, 210, 165),
    "red_sandstone": (185, 95, 35), "cut_red_sandstone": (180, 92, 34), "red_sandstone_stairs": (185, 95, 35), "red_sandstone_slab": (185, 95, 35),
    "terracotta": (150, 95, 70), "lapis_block": (30, 65, 170), "prismarine_brick_stairs": (100, 170, 155), "barrel": (120, 90, 55), "chest": (150, 110, 60),
    "crafting_table": (130, 95, 55), "lectern": (150, 110, 60), "jungle_log": (90, 70, 40), "jungle_leaves": (60, 130, 40), "iron_chain": (50, 50, 55),
    "torch": (255, 220, 120), "polished_diorite": (200, 200, 200), "cracked_deepslate_bricks": (65, 65, 68), "deepslate_brick_wall": (70, 70, 72), "stone_brick_wall": (122, 122, 122),
    "stone_brick_slab": (122, 122, 122), "soul_lantern": (120, 200, 210),
}
COL.update(EXTRA)
EXTRA2 = {
    "quartz_bricks": (228, 224, 216), "smooth_quartz_slab": (236, 232, 226), "smooth_quartz_stairs": (236, 232, 226), "coarse_dirt": (110, 78, 52),
    "copper_door": (190, 110, 80), "pressure_plate": (120, 90, 60), "enchanting_table": (60, 30, 80),
    "dandelion": (230, 210, 60), "dead_bush": (130, 100, 60), "bone_block": (225, 220, 200), "end_rod": (240, 235, 220),
    "mangrove_roots": (90, 70, 50), "muddy_mangrove_roots": (80, 65, 50), "mud_bricks": (140, 110, 80), "packed_mud": (150, 120, 90),
    "cornflower": (80, 100, 220), "oxeye_daisy": (235, 235, 225), "allium": (200, 130, 230),
    "lily_of_the_valley": (240, 240, 240), "blue_orchid": (60, 170, 220), "azure_bluet": (220, 220, 235), "campfire": (230, 140, 50), "soul_campfire": (90, 200, 210), "polished_diorite": (200, 200, 200), "diorite": (190, 190, 190),
    "chiseled_stone_bricks": (118, 118, 118), "red_wool": (170, 45, 40), "iron_block": (215, 215, 215), "glass": (200, 225, 235), "glass_pane": (200, 225, 235),
    "tinted_glass": (40, 35, 50), "waxed_exposed_copper": (160, 125, 100), "waxed_exposed_cut_copper": (155, 120, 95), "waxed_exposed_cut_copper_stairs": (155, 120, 95),
    "waxed_exposed_cut_copper_slab": (155, 120, 95), "waxed_oxidized_cut_copper": (80, 160, 130), "waxed_oxidized_cut_copper_stairs": (80, 160, 130),
    "waxed_oxidized_cut_copper_slab": (80, 160, 130), "waxed_weathered_cut_copper": (110, 155, 110), "waxed_copper_block": (190, 110, 80), "waxed_cut_copper_stairs": (190, 110, 80),
    "bricks": (150, 90, 75), "brick_stairs": (150, 90, 75), "brick_slab": (150, 90, 75), "brick_wall": (150, 90, 75), "mud_bricks": (140, 105, 80),
    "sandstone": (218, 208, 160), "sandstone_stairs": (218, 208, 160), "sandstone_slab": (218, 208, 160), "sandstone_wall": (218, 208, 160), "chiseled_sandstone": (210, 195, 150),
    "smooth_sandstone_stairs": (225, 210, 165), "smooth_sandstone_slab": (225, 210, 165), "cut_sandstone_slab": (215, 200, 155), "moss_block": (80, 130, 50), "moss_carpet": (80, 130, 50),
    "jungle_planks": (160, 115, 80), "jungle_fence": (160, 115, 80), "mangrove_leaves": (60, 110, 40), "spruce_leaves": (55, 85, 55), "spruce_fence": (100, 75, 45), "spruce_slab": (114, 84, 48),
    "light_gray_concrete": (125, 125, 115), "gray_concrete": (55, 58, 62), "white_concrete": (236, 240, 242), "sea_lantern": (170, 220, 210), "beacon": (120, 220, 220),
    "raw_gold_block": (220, 170, 60), "copper_block": (190, 110, 80), "oxidized_copper": (80, 160, 130), "stone_slab": (125, 125, 125), "stone_stairs": (125, 125, 125),
    "andesite_slab": (128, 128, 128), "andesite_stairs": (128, 128, 128), "granite": (150, 105, 90), "polished_granite": (155, 108, 92), "polished_granite_slab": (155, 108, 92),
    "polished_granite_stairs": (155, 108, 92), "chiseled_deepslate": (60, 60, 62), "deepslate_tile_wall": (55, 55, 58), "cobbled_deepslate": (78, 78, 80), "tuff": (108, 110, 100),
    "polished_tuff": (100, 105, 95), "iron_trapdoor": (200, 200, 200), "iron_door": (200, 200, 200), "heavy_weighted_pressure_plate": (215, 215, 215), "flower_pot": (120, 70, 50),
    "birch_log": (215, 210, 190), "birch_leaves": (110, 150, 60), "vine": (60, 110, 40), "bamboo": (110, 160, 60), "anvil": (70, 70, 70), "chiseled_bookshelf": (150, 110, 70),
    "oak_fence": (170, 135, 80), "stone_bricks": (122, 122, 122), "smooth_stone_slab": (160, 160, 160), "stone_brick_slab": (122, 122, 122), "polished_blackstone_wall": (50, 44, 50),
    "polished_blackstone_brick_wall": (48, 42, 48), "polished_blackstone_bricks": (48, 42, 48), "polished_blackstone_brick_stairs": (48, 42, 48), "polished_blackstone_brick_slab": (48, 42, 48),
    "polished_blackstone_stairs": (50, 44, 50), "cobblestone_wall": (118, 118, 118), "mossy_cobblestone_wall": (100, 118, 90), "mossy_stone_brick_wall": (105, 120, 95),
    "mossy_stone_brick_slab": (105, 120, 95), "cracked_stone_bricks": (110, 110, 110), "sandstone_wall": (218, 208, 160), "red_sandstone_wall": (185, 95, 35), "spruce_trapdoor": (114, 84, 48),
    "dark_oak_slab": (66, 43, 21), "oak_door": (170, 135, 80), "spruce_door": (114, 84, 48), "hanging_roots": (130, 100, 70), "emerald_block": (60, 200, 110), "diamond_block": (120, 230, 220),
    "dark_prismarine": (50, 90, 80), "prismarine_bricks": (100, 170, 155), "quartz_pillar": (236, 232, 226), "chiseled_quartz_block": (230, 226, 220), "cut_copper_stairs": (190, 110, 80),
    "waxed_oxidized_copper": (80, 160, 130), "candle": (240, 230, 200), "white_candle": (240, 240, 240), "podzol": (90, 65, 40), "rooted_dirt": (120, 85, 60),
    "stripped_spruce_log": (120, 90, 55), "stripped_oak_log": (170, 135, 80), "stripped_jungle_log": (170, 125, 85), "acacia_log": (100, 90, 80), "acacia_leaves": (100, 140, 60),
    "cherry_leaves": (240, 170, 200), "pink_petals": (240, 170, 200), "oak_slab": (170, 135, 80), "spruce_stairs": (114, 84, 48), "spruce_planks": (114, 84, 48),
    "iron_bars": (140, 140, 140), "iron_chain": (50, 50, 55), "chain": (50, 50, 55), "ladder": (150, 120, 70), "scaffolding": (180, 150, 80), "oak_sign": (160, 130, 80), "oak_wall_sign": (160, 130, 80),
}
COL.update(EXTRA2)


def color(name):
    if name in COL:
        return COL[name]
    for dye in sorted(DYES, key=len, reverse=True):
        if name.startswith(dye + "_"):
            base = DYES[dye]
            if "glazed" in name:
                return tuple(min(255, int(c * 1.1 + 15)) for c in base)
            if "terracotta" in name:
                return tuple(int(c * 0.75 + 20) for c in base)
            if "glass" in name:
                return tuple(min(255, int(c * 0.9 + 40)) for c in base)
            return base
    for k, v in sorted(COL.items(), key=lambda kv: -len(kv[0])):
        if k in name:
            return v
    if name not in _UNKNOWN:
        _UNKNOWN.add(name)
        print("render: unknown colour for", name, file=sys.stderr)
    return (255, 0, 255)


_UNKNOWN = set()


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


def kind(name):
    if any(t in name for t in FLAT):
        return "flat"
    if any(t in name for t in PLANT) and "leaves" not in name:
        return "plant"
    if any(t in name for t in THIN):
        return "thin"
    if name.endswith("_slab"):
        return "slab"
    if name.endswith("_stairs"):
        return "stairs"
    if "water" in name:
        return "water"
    return "full"


def render_iso(dims, d, path, s=10, view="SE"):
    sx, sy, sz = dims
    # преобразование координат в зависимости от направления взгляда
    def tf(x, y, z):
        if view == "SE":
            return x, y, z
        if view == "SW":
            return sz - 1 - z, y, x
        if view == "NE":
            return z, y, sx - 1 - x
        return sx - 1 - x, y, sz - 1 - z

    W = (sx + sz) * s + 40
    H = (sx + sz) * s // 2 + sy * s + 60
    img = Image.new("RGB", (W, H), (28, 30, 40))
    dr = ImageDraw.Draw(img)
    ox = sz * s + 20
    oy = 30 + sy * s

    def proj(x, y, z):
        return ox + (x - z) * s, oy + (x + z) * s // 2 - y * s

    items = []
    for (x, y, z), (name, props) in d.items():
        tx, ty, tz = tf(x, y, z)
        items.append((tx + tz, ty, tx, tz, name, props, (x, y, z)))
    items.sort(key=lambda t: (t[0], t[1]))
    dset = {}
    for (x, y, z), (name, props) in d.items():
        dset[tf(x, y, z)] = kind(name)
    for depth, y, x, z, name, props, orig in items:
        k = kind(name)
        c = color(name)
        h = 1.0
        if k == "slab":
            h = 0.5
            if props.get("type") == "top":
                pass
        if k == "full":
            # скрытые блоки пропускаем
            if dset.get((x + 1, y, z)) == "full" and dset.get((x, y, z + 1)) == "full" and dset.get((x, y + 1, z)) == "full":
                continue
        if k == "stairs":
            h = 1.0
            c = shade(c, 0.93)
        if k == "thin":
            X0, Y0 = proj(x + 0.35, y, z + 0.35)
            X1, Y1 = proj(x + 0.65, y + 1, z + 0.65)
            dr.rectangle([min(X0, X1), min(Y0, Y1) - s * 0.3, max(X0, X1) + 1, max(Y0, Y1)], fill=shade(c, 0.9))
            continue
        if k == "plant":
            X, Y = proj(x + 0.5, y + 0.5, z + 0.5)
            dr.ellipse([X - s * 0.3, Y - s * 0.3, X + s * 0.3, Y + s * 0.3], fill=c)
            continue
        if k == "flat":
            top = [proj(x, y + 0.06, z), proj(x + 1, y + 0.06, z), proj(x + 1, y + 0.06, z + 1), proj(x, y + 0.06, z + 1)]
            dr.polygon(top, fill=c)
            continue
        if k == "water":
            h = 0.9
            c = (50, 100, 210)
        yb = y
        if k == "slab" and props.get("type") == "top":
            yb = y + 0.5
        # три видимые грани: верх, юг (+z), восток (+x)
        top = [proj(x, yb + h, z), proj(x + 1, yb + h, z), proj(x + 1, yb + h, z + 1), proj(x, yb + h, z + 1)]
        south = [proj(x, yb, z + 1), proj(x + 1, yb, z + 1), proj(x + 1, yb + h, z + 1), proj(x, yb + h, z + 1)]
        east = [proj(x + 1, yb, z), proj(x + 1, yb, z + 1), proj(x + 1, yb + h, z + 1), proj(x + 1, yb + h, z)]
        if k == "stairs":
            # верх лестницы рисуем двухуровневым: тёмная полоса по низкой стороне
            dr.polygon(top, fill=shade(c, 1.0))
            f = props.get("facing", "north")
            lowc = shade(c, 0.75)
            if f == "north":
                dr.polygon([proj(x, y + 1, z + 0.5), proj(x + 1, y + 1, z + 0.5), proj(x + 1, y + 0.5, z + 1), proj(x, y + 0.5, z + 1)], fill=lowc)
            elif f == "south":
                dr.polygon([proj(x, y + 0.5, z), proj(x + 1, y + 0.5, z), proj(x + 1, y + 1, z + 0.5), proj(x, y + 1, z + 0.5)], fill=lowc)
            elif f == "west":
                dr.polygon([proj(x + 0.5, y + 1, z), proj(x + 1, y + 0.5, z), proj(x + 1, y + 0.5, z + 1), proj(x + 0.5, y + 1, z + 1)], fill=lowc)
            else:
                dr.polygon([proj(x, y + 0.5, z), proj(x + 0.5, y + 1, z), proj(x + 0.5, y + 1, z + 1), proj(x, y + 0.5, z + 1)], fill=lowc)
            dr.polygon(south, fill=shade(c, 0.8))
            dr.polygon(east, fill=shade(c, 0.6))
            continue
        dr.polygon(top, fill=shade(c, 1.0))
        dr.polygon(south, fill=shade(c, 0.8))
        dr.polygon(east, fill=shade(c, 0.6))
    img.save(path)
    return path


def render_top(dims, d, path, s=8):
    sx, sy, sz = dims
    img = Image.new("RGB", (sx * s, sz * s), (28, 30, 40))
    dr = ImageDraw.Draw(img)
    best = {}
    for (x, y, z), (name, props) in d.items():
        if (x, z) not in best or best[(x, z)][0] < y:
            best[(x, z)] = (y, name)
    for (x, z), (y, name) in best.items():
        c = shade(color(name), 0.55 + 0.45 * y / sy)
        dr.rectangle([x * s, z * s, x * s + s - 1, z * s + s - 1], fill=c)
    img.save(path)


def render_elev(dims, d, path, s=8, side="S"):
    sx, sy, sz = dims
    w = sx if side in ("S", "N") else sz
    img = Image.new("RGB", (w * s, sy * s), (28, 30, 40))
    dr = ImageDraw.Draw(img)
    best = {}
    for (x, y, z), (name, props) in d.items():
        if side == "S":
            key, depth = (x, y), z
        elif side == "N":
            key, depth = (sx - 1 - x, y), -z
        elif side == "E":
            key, depth = (sz - 1 - z, y), x
        else:
            key, depth = (z, y), -x
        if kind(name) in ("plant",):
            continue
        if key not in best or best[key][0] < depth:
            best[key] = (depth, name)
    for (u, y), (depth, name) in best.items():
        c = shade(color(name), 0.6 + 0.4 * (depth + 64) / 128)
        dr.rectangle([u * s, (sy - 1 - y) * s, u * s + s - 1, (sy - 1 - y) * s + s - 1], fill=c)
    img.save(path)


if __name__ == "__main__":
    src = sys.argv[1]
    out = sys.argv[2]
    dims, d = load(src)
    os.makedirs(out, exist_ok=True)
    print(render_iso(dims, d, os.path.join(out, "iso_SE.png"), s=10, view="SE"))
    print(render_iso(dims, d, os.path.join(out, "iso_SW.png"), s=10, view="SW"))
    render_top(dims, d, os.path.join(out, "top.png"))
    render_elev(dims, d, os.path.join(out, "elev_S.png"), side="S")
    render_elev(dims, d, os.path.join(out, "elev_E.png"), side="E")
    print("done", len(d))
