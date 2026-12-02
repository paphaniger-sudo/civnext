# -*- coding: utf-8 -*-
"""
Генератор шаблона чуда света «Замок Химедзи» для CivNext (.def, 64x51x64), версия 2.

Ориентация north: фасад (мост, главные ворота) на стороне z=63 (юг); игрок стоит южнее и смотрит на север.
Слой y=0 кладётся на уровень блока под ногами; весь объём предварительно очищается (незаполненное = воздух).
"""
import os, random, sys, math

SX, SY, SZ = 64, 51, 64
OUT_DIR = sys.argv[1] if len(sys.argv) > 1 else r"D:\tr346\civnext-test\plugins\CivNext\templates\themes\default\wonders\w_himeji_castle"
NAME = "w_himeji_castle"

rng = random.Random(20260926)
W = {}


# ------------------------------------------------------------------ примитивы
def put(x, y, z, block, **props):
    if 0 <= x < SX and 0 <= y < SY and 0 <= z < SZ:
        W[(x, y, z)] = (block, dict(props))


def get(x, y, z):
    return W.get((x, y, z))


def rem(x, y, z):
    W.pop((x, y, z), None)


def fill(x0, y0, z0, x1, y1, z1, block, **props):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, block, **props)


def pick(choices):
    return rng.choices([c[0] for c in choices], [c[1] for c in choices])[0]


def fill_pick(x0, y0, z0, x1, y1, z1, choices):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, pick(choices))


def clear(x0, y0, z0, x1, y1, z1):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                rem(x, y, z)


def ring(x0, z0, x1, z1):
    cells = []
    for x in range(x0, x1 + 1):
        cells.append((x, z0))
        if z1 != z0:
            cells.append((x, z1))
    for z in range(z0 + 1, z1):
        cells.append((x0, z))
        if x1 != x0:
            cells.append((x1, z))
    return cells


def side_of(x, z, x0, z0, x1, z1):
    """Грань прямоугольника, на которой лежит клетка периметра: N/S/E/W (углы -> None)."""
    on_n, on_s, on_w, on_e = z == z0, z == z1, x == x0, x == x1
    if (on_n or on_s) and (on_w or on_e):
        return None
    if on_n: return "N"
    if on_s: return "S"
    if on_w: return "W"
    return "E"


INWARD = {"N": "south", "S": "north", "W": "east", "E": "west"}
OUTWARD = {"N": "north", "S": "south", "W": "west", "E": "east"}
NOCONN = dict(north=False, south=False, east=False, west=False, waterlogged=False)


def wall_post(x, y, z, block="minecraft:andesite_wall"):
    put(x, y, z, block, up=True, north="none", south="none", east="none", west="none", waterlogged=False)


# ------------------------------------------------------------------ палитра
ISHIGAKI = [("minecraft:stone_bricks", 40), ("minecraft:mossy_stone_bricks", 14), ("minecraft:cracked_stone_bricks", 10),
            ("minecraft:polished_andesite", 10), ("minecraft:cobblestone", 10), ("minecraft:andesite", 8), ("minecraft:mossy_cobblestone", 5)]
ISHIGAKI_STAIRS = [("minecraft:stone_brick_stairs", 5), ("minecraft:mossy_stone_brick_stairs", 2), ("minecraft:cobblestone_stairs", 2), ("minecraft:polished_andesite_stairs", 1)]
PLASTER = [("minecraft:white_concrete", 14), ("minecraft:calcite", 1)]
WHITE = "minecraft:white_concrete"
TIMBER = "minecraft:dark_oak_log"
PLANK = "minecraft:dark_oak_planks"
BEAM = "minecraft:stripped_dark_oak_log"
ROOF = "minecraft:deepslate_tiles"
ROOF_STAIRS = "minecraft:deepslate_tile_stairs"
ROOF_SLAB = "minecraft:deepslate_tile_slab"
RIDGE = "minecraft:polished_deepslate"
RIDGE_SLAB = "minecraft:polished_deepslate_slab"
GOLD = "minecraft:gold_block"
COPPER = "minecraft:waxed_cut_copper"
COPPER_SLAB = "minecraft:waxed_cut_copper_slab"
VERMILION = "minecraft:red_concrete"
VERMILION_T = "minecraft:red_terracotta"
LACQ_FENCE = "minecraft:mangrove_fence"
FLOOR = "minecraft:spruce_planks"
WINDOW = "minecraft:gray_stained_glass_pane"
PATH = [("minecraft:gravel", 3), ("minecraft:smooth_stone", 2), ("minecraft:polished_andesite", 1)]
LAWN = [("minecraft:grass_block", 7), ("minecraft:moss_block", 3)]


# ------------------------------------------------------------------ элементы
def ishigaki_pick(y):
    """Камень с выветриванием: чем ниже — тем больше мха и трещин."""
    moss = max(0.0, 1.0 - y / 12.0)
    return pick([("minecraft:stone_bricks", 40), ("minecraft:mossy_stone_bricks", 4 + 18 * moss), ("minecraft:cracked_stone_bricks", 8 + 6 * moss),
                 ("minecraft:polished_andesite", 10), ("minecraft:cobblestone", 8), ("minecraft:andesite", 8), ("minecraft:mossy_cobblestone", 2 + 8 * moss)])


def slope_level(x0, z0, x1, z1, y):
    """Уровень исигаки: внешнее кольцо — ступени наклоном наружу, углы — массивные блоки, внутри — камень."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            put(x, y, z, ishigaki_pick(y))
    for (x, z) in ring(x0, z0, x1, z1):
        s = side_of(x, z, x0, z0, x1, z1)
        if s is None:
            put(x, y, z, "minecraft:stone_bricks")
        else:
            put(x, y, z, pick(ISHIGAKI_STAIRS), facing=INWARD[s], half="bottom", shape="straight")


def corridor(xa, xb, z0, z1, y_floor, y_top):
    """Крытый переход (ватари-ягура) вдоль X между башнями: стены по z0/z1, двускатная крыша."""
    for x in range(xa, xb + 1):
        for z in (z0, z1):
            for y in range(y_floor + 1, y_top + 1):
                put(x, y, z, PLANK if y == y_floor + 1 else pick(PLASTER))
            if (x - xa) % 2 == 1:
                put(x, y_floor + 3, z, WINDOW, north=False, south=False, east=True, west=True, waterlogged=False)
        for z in range(z0 + 1, z1):
            put(x, y_floor, z, FLOOR)
        put(x, y_top, z0 - 1, "minecraft:dark_oak_slab", type="top"); put(x, y_top, z1 + 1, "minecraft:dark_oak_slab", type="top")
        put(x, y_top + 1, z0 - 1, ROOF_SLAB, type="bottom", waterlogged=False); put(x, y_top + 1, z1 + 1, ROOF_SLAB, type="bottom", waterlogged=False)
        put(x, y_top + 1, z0, ROOF_STAIRS, facing="south", half="bottom", shape="straight")
        put(x, y_top + 1, z1, ROOF_STAIRS, facing="north", half="bottom", shape="straight")
        for z in range(z0 + 1, z1):
            put(x, y_top + 1, z, ROOF)
        put(x, y_top + 2, (z0 + z1) // 2, RIDGE_SLAB, type="bottom", waterlogged=False)
        if (x - xa) % 3 == 1:
            put(x, y_top - 1 + 1, (z0 + z1) // 2, "minecraft:lantern", hanging=True, waterlogged=False)


def stairs_ring(x0, z0, x1, z1, y, block=ROOF_STAIRS, corner=None):
    for (x, z) in ring(x0, z0, x1, z1):
        s = side_of(x, z, x0, z0, x1, z1)
        if s is None:
            if corner:
                put(x, y, z, corner)
            else:
                # угол: ступень по любой грани, форму подберёт fix_stairs
                put(x, y, z, block, facing=("north" if z == z1 else "south"), half="bottom", shape="straight")
        else:
            put(x, y, z, block, facing=INWARD[s], half="bottom", shape="straight")


def curved_roof(x0, z0, x1, z1, yw, gables=(), gold=True, floor=FLOOR, top_ridge=False):
    """Крыша с изогнутым карнизом над стенами [x0..x1]x[z0..z1], верхний ряд стен = yw.
    Профиль: вылет 2 — плита, вылет 1 — ступень, вылет 0 — ступень на уровень выше. Возвращает y слоя пола следующего яруса."""
    yb = yw + 1
    # карниз (подшивка тёмным деревом)
    for off in (1, 2):
        for (x, z) in ring(x0 - off, z0 - off, x1 + off, z1 + off):
            if get(x, yb - 1, z) is None:
                put(x, yb - 1, z, "minecraft:dark_oak_slab", type="top")
    # вылет 2: тонкая плита, углы — золото (сятихоко)
    for (x, z) in ring(x0 - 2, z0 - 2, x1 + 2, z1 + 2):
        s = side_of(x, z, x0 - 2, z0 - 2, x1 + 2, z1 + 2)
        if s is None:
            put(x, yb, z, GOLD if gold else COPPER)
        else:
            put(x, yb, z, ROOF_SLAB, type="bottom", waterlogged=False)
    # вылет 1: ступени
    stairs_ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1, yb)
    # вылет 0: сплошной ряд плитки на стене, над ним ступени
    for (x, z) in ring(x0, z0, x1, z1):
        put(x, yb, z, ROOF)
    stairs_ring(x0, z0, x1, z1, yb + 1)
    # внутренность: кромка плиткой, глубже пол
    fill(x0 + 1, yb + 1, z0 + 1, x1 - 1, yb + 1, z1 - 1, floor)
    for (x, z) in ring(x0 + 1, z0 + 1, x1 - 1, z1 - 1):
        put(x, yb + 1, z, ROOF)
    for s in gables:
        gable(x0, z0, x1, z1, yb + 1, s)
    if top_ridge:
        # конёк верхней крыши: медь + золото
        for (x, z) in ring(x0 + 1, z0 + 1, x1 - 1, z1 - 1):
            put(x, yb + 2, z, COPPER_SLAB, type="bottom", waterlogged=False)
        fill(x0 + 2, yb + 2, z0 + 2, x1 - 2, yb + 2, z1 - 2, RIDGE)
    return yb + 1


def gable(x0, z0, x1, z1, yb, side):
    """Чидори-хафу — треугольный фронтон на скате: ширина 5/3/1, белая штукатурка, тёмное окно, золотой конёк."""
    widths = [5, 3, 1]
    if side in ("N", "S"):
        cx = (x0 + x1) // 2
        zf = z1 + 1 if side == "S" else z0 - 1      # лицевая плоскость (над ступенями вылета 1)
        zb = z1 if side == "S" else z0              # опора (над стеной)
        for i, w in enumerate(widths):
            y = yb + i
            h = w // 2
            for x in range(cx - h, cx + h + 1):
                if w == 1:
                    put(x, y, zf, GOLD); put(x, y, zb, RIDGE_SLAB, type="bottom", waterlogged=False)
                elif x == cx - h:
                    put(x, y, zf, ROOF_STAIRS, facing="east", half="bottom", shape="straight"); put(x, y, zb, ROOF)
                elif x == cx + h:
                    put(x, y, zf, ROOF_STAIRS, facing="west", half="bottom", shape="straight"); put(x, y, zb, ROOF)
                else:
                    put(x, y, zf, WINDOW if (i == 0 and x == cx) else (VERMILION_T if i == 1 else WHITE),
                        **(dict(north=False, south=False, east=True, west=True, waterlogged=False) if (i == 0 and x == cx) else {}))
                    put(x, y, zb, WHITE)
    else:
        cz = (z0 + z1) // 2
        xf = x1 + 1 if side == "E" else x0 - 1
        xb = x1 if side == "E" else x0
        for i, w in enumerate(widths):
            y = yb + i
            h = w // 2
            for z in range(cz - h, cz + h + 1):
                if w == 1:
                    put(xf, y, z, GOLD); put(xb, y, z, RIDGE_SLAB, type="bottom", waterlogged=False)
                elif z == cz - h:
                    put(xf, y, z, ROOF_STAIRS, facing="south", half="bottom", shape="straight"); put(xb, y, z, ROOF)
                elif z == cz + h:
                    put(xf, y, z, ROOF_STAIRS, facing="north", half="bottom", shape="straight"); put(xb, y, z, ROOF)
                else:
                    put(xf, y, z, WINDOW if (i == 0 and z == cz) else (VERMILION_T if i == 1 else WHITE),
                        **(dict(north=True, south=True, east=False, west=False, waterlogged=False) if (i == 0 and z == cz) else {}))
                    put(xb, y, z, WHITE)


def plaster_walls(x0, z0, x1, z1, y0, y1, window_every=4, sill=True):
    """Белые стены: тёмный цоколь-доска понизу, брус поверху с золотыми углами, угловые брусья, тёмные окна с киноварными подоконниками."""
    for (x, z) in ring(x0, z0, x1, z1):
        s = side_of(x, z, x0, z0, x1, z1)
        for y in range(y0, y1 + 1):
            if s is None:
                put(x, y, z, TIMBER, axis="y")
            elif y == y0:
                put(x, y, z, PLANK)
            elif y == y1:
                put(x, y, z, BEAM, axis=("x" if s in ("N", "S") else "z"))
            else:
                put(x, y, z, pick(PLASTER))
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        put(x, y1, z, GOLD)
    h = y1 - y0 + 1
    if h < 4:
        return
    wy0 = y0 + 2
    wy1 = wy0 + (1 if h >= 6 else 0)
    for (x, z) in ring(x0, z0, x1, z1):
        s = side_of(x, z, x0, z0, x1, z1)
        if s is None:
            continue
        along = x if s in ("N", "S") else z
        start = x0 if s in ("N", "S") else z0
        if (along - start) % window_every == 2 and along not in (x0, x1, z0, z1):
            conn = dict(north=False, south=False, east=True, west=True, waterlogged=False) if s in ("N", "S") else dict(north=True, south=True, east=False, west=False, waterlogged=False)
            for y in range(wy0, wy1 + 1):
                put(x, y, z, WINDOW, **conn)
            if sill:
                put(x, wy0 - 1, z, VERMILION_T)


def lanterns_under(x0, z0, x1, z1, y_ceiling, step=4):
    for x in range(x0 + 2, x1 - 1, step):
        for z in range(z0 + 2, z1 - 1, step):
            if get(x, y_ceiling, z) is not None and get(x, y_ceiling - 1, z) is None:
                put(x, y_ceiling - 1, z, "minecraft:lantern", hanging=True, waterlogged=False)


def stairwell(xs, z, y_floor, y_ceiling, direction="east"):
    """Лестница вдоль X от пола (стоим на y_floor) до перекрытия y_ceiling (слой пола следующего яруса)."""
    steps = y_ceiling - y_floor
    dx = 1 if direction == "east" else -1
    for i in range(steps):
        x = xs + dx * i
        y = y_floor + 1 + i
        put(x, y, z, "minecraft:spruce_stairs", facing=direction, half="bottom", shape="straight")
        for yy in range(y_floor + 1, y):
            put(x, yy, z, FLOOR)
        put(x, y, z + 1, LACQ_FENCE, **NOCONN)
        for yy in range(y_floor + 1, y):
            put(x, yy, z + 1, PLANK)
    for i in range(max(0, steps - 3), steps - 1):
        x = xs + dx * i
        rem(x, y_ceiling, z); rem(x, y_ceiling, z + 1)


def ladder_shaft(x, z, y_floor, y_ceiling, facing):
    for y in range(y_floor + 1, y_ceiling + 1):
        put(x, y, z, "minecraft:ladder", facing=facing, waterlogged=False)


def stone_lantern(x, y, z):
    wall_post(x, y, z)
    put(x, y + 1, z, "minecraft:lantern", hanging=False, waterlogged=False)
    put(x, y + 2, z, "minecraft:cobblestone_slab", type="bottom", waterlogged=False)


def cherry_tree(x, y, z, h=4, r=2):
    for i in range(h):
        put(x, y + i, z, "minecraft:cherry_log", axis="y")
    top = y + h - 1
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            for dy in range(-1, 2):
                d = abs(dx) + abs(dz) + abs(dy)
                if d <= r + 1 and not (dx == 0 and dz == 0 and dy <= 0):
                    if d == r + 1 and rng.random() < 0.45:
                        continue
                    if get(x + dx, top + dy, z + dz) is None:
                        put(x + dx, top + dy, z + dz, "minecraft:cherry_leaves", persistent=True, distance=1, waterlogged=False)
    put(x, top + 2, z, "minecraft:cherry_leaves", persistent=True, distance=1, waterlogged=False)


def torii(xc, y, z, half=3, height=5):
    """Крупные киноварные тории: две колонны, две перекладины, чёрная «шапка»."""
    for x in (xc - half, xc + half + 1):
        for i in range(height):
            put(x, y + i, z, VERMILION)
        put(x, y, z, "minecraft:polished_blackstone")
    for x in range(xc - half - 1, xc + half + 3):
        put(x, y + height, z, VERMILION)
        put(x, y + height + 1, z, "minecraft:polished_blackstone_slab", type="bottom", waterlogged=False)
    for x in range(xc - half + 1, xc + half + 1):
        put(x, y + height - 2, z, VERMILION_T)
    put(xc, y + height - 1, z, GOLD); put(xc + 1, y + height - 1, z, GOLD)


def banner(x, y, z, facing, color="red"):
    put(x, y, z, f"minecraft:{color}_wall_banner", facing=facing)


# ================================================================== СБОРКА
def build():
    # ---- 0. Цоколь, парапет, ров, мост -------------------------------------
    fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, [("minecraft:stone_bricks", 6), ("minecraft:polished_andesite", 2), ("minecraft:andesite", 1)])
    fill_pick(2, 0, 2, SX - 3, 0, SZ - 3, [("minecraft:gravel", 5), ("minecraft:mossy_cobblestone", 2), ("minecraft:prismarine", 2), ("minecraft:dark_prismarine", 1)])
    for (x, z) in ring(0, 0, SX - 1, SZ - 1) + ring(1, 1, SX - 2, SZ - 2):
        put(x, 1, z, "minecraft:polished_andesite")
    for (x, z) in ring(0, 0, SX - 1, SZ - 1):
        if (x % 9 == 0 and z in (0, SZ - 1)) or (z % 9 == 0 and x in (0, SX - 1)):
            wall_post(x, 2, z); put(x, 3, z, "minecraft:lantern", hanging=False, waterlogged=False)
    for x in range(2, SX - 2):
        for z in range(2, SZ - 2):
            if x < 6 or x > SX - 7 or z < 6 or z > SZ - 7:
                put(x, 1, z, "minecraft:water", level=0)
                if rng.random() < 0.06:
                    put(x, 2, z, "minecraft:lily_pad")
    # мост (киноварные перила, фонари, красная дорожка)
    for x in range(27, 37):
        for z in range(58, 62):
            put(x, 1, z, PLANK); rem(x, 2, z)
    for z in range(58, 62):
        put(27, 2, z, LACQ_FENCE, **NOCONN); put(36, 2, z, LACQ_FENCE, **NOCONN)
    for x in (27, 36):
        for z in (58, 61):
            put(x, 2, z, VERMILION); put(x, 3, z, "minecraft:lantern", hanging=False, waterlogged=False)
    for x in range(30, 34):
        for z in range(58, 63):
            put(x, 2, z, "minecraft:red_carpet")

    # ---- 1. Внешнее исигаки (y1..y4), двор y5 --------------------------------
    for k in range(1, 5):
        i = 5 + k
        slope_level(i, i, SX - 1 - i, SZ - 1 - i, k)
    for k in range(1, 5):  # парадная лестница
        zz = SZ - 1 - (5 + k)
        for x in range(28, 36):
            put(x, k, zz, "minecraft:polished_andesite_stairs", facing="north", half="bottom", shape="straight")
        for x in (27, 36):
            put(x, k, zz, "minecraft:polished_andesite"); wall_post(x, k + 1, zz)
    put(27, 6, 57, "minecraft:lantern", hanging=False, waterlogged=False); put(36, 6, 57, "minecraft:lantern", hanging=False, waterlogged=False)
    fill_pick(10, 5, 10, SX - 11, 5, SZ - 11, LAWN)
    fill_pick(29, 5, 41, 34, 5, SZ - 11, PATH)                 # главная аллея
    fill_pick(10, 5, 44, SX - 11, 5, 46, PATH)                 # поперечная
    fill_pick(13, 5, 12, 15, 5, 46, PATH); fill_pick(48, 5, 12, 50, 5, 46, PATH); fill_pick(13, 5, 12, 50, 5, 13, PATH)

    # ---- 2. Крепостная стена (кольцо 9/54) с черепичным навесом ---------------
    WX0, WZ0, WX1, WZ1 = 9, 9, SX - 10, SZ - 10
    for (x, z) in ring(WX0, WZ0, WX1, WZ1):
        put(x, 5, z, PLANK)
        for y in (6, 7, 8):
            put(x, y, z, pick(PLASTER))
        put(x, 9, z, ROOF)
        put(x, 10, z, RIDGE_SLAB, type="bottom", waterlogged=False)
        s = side_of(x, z, WX0, WZ0, WX1, WZ1)
        if s and (x + z) % 5 == 0:   # бойницы (закрытые люки в стене)
            put(x, 7, z, "minecraft:dark_oak_trapdoor", facing=OUTWARD[s], half="top", open=False, powered=False, waterlogged=False)
    for (x, z) in ring(WX0 - 1, WZ0 - 1, WX1 + 1, WZ1 + 1):
        s = side_of(x, z, WX0 - 1, WZ0 - 1, WX1 + 1, WZ1 + 1)
        if s is None:
            put(x, 9, z, GOLD)
        else:
            put(x, 9, z, ROOF_STAIRS, facing=INWARD[s], half="bottom", shape="straight")
            put(x, 8, z, "minecraft:dark_oak_slab", type="top")
    for (x, z) in ring(WX0 + 1, WZ0 + 1, WX1 - 1, WZ1 - 1):
        s = side_of(x, z, WX0 + 1, WZ0 + 1, WX1 - 1, WZ1 - 1)
        if s is None:
            put(x, 9, z, ROOF)
        else:
            put(x, 9, z, ROOF_STAIRS, facing=OUTWARD[s], half="bottom", shape="straight")

    # ---- 3. Угловые башни-ягура (южные углы, 7x7, два яруса) --------------------
    for (cx0, cz0) in ((WX0, WZ1 - 6), (WX1 - 6, WZ1 - 6)):
        cx1, cz1 = cx0 + 6, cz0 + 6
        clear(cx0 - 2, 5, cz0 - 2, cx1 + 2, 26, cz1 + 2)
        fill(cx0, 5, cz0, cx1, 5, cz1, "minecraft:polished_andesite")
        plaster_walls(cx0, cz0, cx1, cz1, 6, 10, window_every=3)
        top = curved_roof(cx0, cz0, cx1, cz1, 10, gables=(), gold=True)
        plaster_walls(cx0 + 1, cz0 + 1, cx1 - 1, cz1 - 1, top + 1, top + 4, window_every=2)
        top2 = curved_roof(cx0 + 1, cz0 + 1, cx1 - 1, cz1 - 1, top + 4, gold=True, top_ridge=True)
        put(cx0 + 3, top2 + 3, cz0 + 3, GOLD)
        put(cx0 + 3, top2 + 4, cz0 + 3, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
        lanterns_under(cx0, cz0, cx1, cz1, top, step=3)
    # северные углы стены — каменные бастионы с фонарями
    for (bx, bz) in ((WX0, WZ0), (WX1 - 2, WZ0)):
        fill_pick(bx, 5, bz, bx + 2, 9, bz + 2, ISHIGAKI)
        put(bx + 1, 10, bz + 1, GOLD)
        put(bx + 1, 11, bz + 1, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
        for (lx, lz) in ((bx, bz + 2), (bx + 2, bz + 2), (bx, bz), (bx + 2, bz)):
            put(lx, 10, lz, "minecraft:lantern", hanging=False, waterlogged=False)

    # ---- 4. Ворота-ягура-мон (юг, центр) --------------------------------------
    GX0, GX1, GZ0, GZ1 = 26, 37, WZ1 - 5, WZ1
    clear(GX0 - 2, 5, GZ0 - 2, GX1 + 2, 24, GZ1 + 2)
    for x in range(GX0, GX0 + 3):
        for z in range(GZ0, GZ1 + 1):
            for y in range(5, 11):
                put(x, y, z, ishigaki_pick(y)); put(GX1 - (x - GX0), y, z, ishigaki_pick(y))
    fill_pick(GX0 + 3, 5, GZ0, GX1 - 3, 5, GZ1, [("minecraft:smooth_stone", 3), ("minecraft:polished_andesite", 1)])
    for z in (GZ0, GZ1):
        for x in (GX0 + 3, GX1 - 3):
            for y in range(6, 10):
                put(x, y, z, VERMILION)
        for x in range(GX0 + 3, GX1 - 2):
            put(x, 10, z, GOLD if x in (GX0 + 3, GX1 - 3) else PLANK)
    for z in range(GZ0 + 1, GZ1):
        for x in range(GX0 + 3, GX1 - 2):
            put(x, 10, z, PLANK)
    put(GX0 + 4, 9, (GZ0 + GZ1) // 2, "minecraft:lantern", hanging=True, waterlogged=False)
    put(GX1 - 4, 9, (GZ0 + GZ1) // 2, "minecraft:lantern", hanging=True, waterlogged=False)
    for x in range(GX0 + 4, GX1 - 3):
        hinge = "left" if x < (GX0 + GX1) // 2 + 1 else "right"
        put(x, 6, GZ1, "minecraft:dark_oak_door", facing="north", half="lower", hinge=hinge, open=True, powered=False)
        put(x, 7, GZ1, "minecraft:dark_oak_door", facing="north", half="upper", hinge=hinge, open=True, powered=False)
    plaster_walls(GX0, GZ0, GX1, GZ1, 11, 15, window_every=3)
    curved_roof(GX0, GZ0, GX1, GZ1, 15, gables=("S",), gold=True, top_ridge=True)
    banner(GX0 + 1, 9, GZ1 + 1, "south"); banner(GX1 - 1, 9, GZ1 + 1, "south")
    banner(GX0 + 1, 8, GZ1 + 1, "south", "white"); banner(GX1 - 1, 8, GZ1 + 1, "south", "white")

    # ---- 5. Основание башенного комплекса (исигаки y5..y7), площадка y8 ------
    KX0, KZ0, KX1, KZ1 = 11, 11, 52, 37
    clear(KX0 - 1, 5, KZ0 - 1, KX1 + 1, 50, KZ1 + 1)
    for k in range(3):
        slope_level(KX0 + k, KZ0 + k, KX1 - k, KZ1 - k, 5 + k)
    BX0, BZ0, BX1, BZ1 = KX0 + 3, KZ0 + 3, KX1 - 3, KZ1 - 3      # [14..49]x[14..34]
    # пол площадки: полированный андезит с сеткой из тёмного сланца
    for x in range(BX0, BX1 + 1):
        for z in range(BZ0, BZ1 + 1):
            grid = ((x - BX0) % 5 == 0) or ((z - BZ0) % 5 == 0)
            put(x, 8, z, "minecraft:polished_deepslate" if grid else pick([("minecraft:polished_andesite", 6), ("minecraft:smooth_stone", 1)]))
    # внутренняя белая ограда с черепичным гребнем по краю площадки (кроме парадного входа)
    for (x, z) in ring(BX0, BZ0, BX1, BZ1):
        if z == BZ1 and 28 <= x <= 35:
            continue
        s = side_of(x, z, BX0, BZ0, BX1, BZ1)
        put(x, 9, z, PLANK)
        put(x, 10, z, WHITE)
        put(x, 11, z, RIDGE_SLAB, type="bottom", waterlogged=False)
        if s and (x + z) % 4 == 0:
            put(x, 10, z, "minecraft:dark_oak_trapdoor", facing=OUTWARD[s], half="top", open=False, powered=False, waterlogged=False)
    for (x, z) in ((BX0, BZ0), (BX1, BZ0), (BX0, BZ1), (BX1, BZ1)):
        put(x, 11, z, GOLD)
        put(x, 12, z, "minecraft:lantern", hanging=False, waterlogged=False)
    for x in (27, 36):
        put(x, 11, BZ1, VERMILION); put(x, 12, BZ1, "minecraft:lantern", hanging=False, waterlogged=False)
    # кадки с клёнами и каменные фонари вдоль боковых дворов площадки
    for (px, pz) in ((BX0 + 3, BZ1 - 3), (BX1 - 3, BZ1 - 3), (BX0 + 3, BZ0 + 10), (BX1 - 3, BZ0 + 10)):
        put(px, 9, pz, "minecraft:polished_deepslate")
        put(px, 10, pz, "minecraft:azalea_leaves", persistent=True, distance=1, waterlogged=False)
        put(px, 11, pz, "minecraft:flowering_azalea_leaves", persistent=True, distance=1, waterlogged=False)
    for (px, pz) in ((BX0 + 7, BZ1 - 3), (BX1 - 7, BZ1 - 3), (BX0 + 3, BZ0 + 14), (BX1 - 3, BZ0 + 14)):
        stone_lantern(px, 9, pz)
    for k in range(3):  # парадная лестница на основание (юг)
        zz = KZ1 - k
        for x in range(29, 35):
            put(x, 5 + k, zz, "minecraft:polished_andesite_stairs", facing="north", half="bottom", shape="straight")
        for x in (28, 35):
            put(x, 5 + k, zz, "minecraft:polished_andesite"); wall_post(x, 6 + k, zz)
    for x in (28, 35):
        put(x, 9, KZ1, "minecraft:lantern", hanging=False, waterlogged=False)
        put(x, 9, KZ1 - 2, "minecraft:lantern", hanging=False, waterlogged=False)

    # ---- 6. Двор перед комплексом: пруд, сад камней, тории, фонари, сакуры ----
    fill(12, 5, 40, 20, 5, 46, "minecraft:water", level=0)
    for (x, z) in ring(11, 39, 21, 47):
        put(x, 5, z, "minecraft:polished_andesite")
    for _ in range(10):
        put(rng.randint(12, 20), 6, rng.randint(40, 46), "minecraft:lily_pad")
    put(16, 5, 43, "minecraft:mossy_cobblestone"); put(16, 6, 43, "minecraft:azalea")
    for x in range(11, 22):  # красный мостик через пруд
        put(x, 6, 43, "minecraft:dark_oak_slab", type="bottom", waterlogged=False)
    for x in (11, 15, 17, 21):
        put(x, 6, 42, LACQ_FENCE, **NOCONN); put(x, 6, 44, LACQ_FENCE, **NOCONN)
    fill_pick(43, 5, 40, 51, 5, 46, [("minecraft:sand", 5), ("minecraft:smooth_sandstone", 2)])
    for (x, z) in ring(42, 39, 52, 47):
        put(x, 5, z, "minecraft:polished_andesite")
    for (x, z) in ((45, 42), (49, 45), (47, 41), (50, 41)):
        put(x, 6, z, "minecraft:mossy_cobblestone")
    put(48, 6, 44, "minecraft:cobblestone"); put(48, 7, 44, "minecraft:mossy_cobblestone")
    torii(31, 6, 44, half=3, height=5)
    for z in (47, 41):
        stone_lantern(27, 6, z); stone_lantern(36, 6, z)
    for (x, z) in ((10, 20), (10, 30), (53, 20), (53, 30), (24, 38), (39, 38)):
        stone_lantern(x, 6, z)
    for (x, z) in ((24, 44), (39, 44), (13, 37), (50, 37), (23, 48), (40, 48)):
        cherry_tree(x, 6, z, h=rng.randint(4, 5), r=2)
    for _ in range(80):
        x, z = rng.randint(22, 41), rng.randint(38, 48)
        b = get(x, 5, z)
        if b and b[0] in ("minecraft:grass_block", "minecraft:moss_block") and get(x, 6, z) is None:
            kind = rng.choice(["minecraft:pink_tulip", "minecraft:red_tulip", "minecraft:short_grass", "minecraft:fern", "minecraft:azalea",
                               "minecraft:flowering_azalea", "minecraft:poppy", "minecraft:pink_petals", "minecraft:pink_petals"])
            if kind == "minecraft:pink_petals":
                put(x, 6, z, kind, flower_amount=rng.randint(2, 4), facing=rng.choice(["north", "south", "east", "west"]))
            else:
                put(x, 6, z, kind)
    for x in range(22, 42):  # живые изгороди вдоль поперечной аллеи
        for z in (43, 47):
            b = get(x, 5, z)
            if get(x, 6, z) is None and b and b[0] in ("minecraft:grass_block", "minecraft:moss_block"):
                put(x, 6, z, rng.choice(["minecraft:azalea_leaves", "minecraft:flowering_azalea_leaves"]), persistent=True, distance=1, waterlogged=False)
    for (x, z) in ((25, 39), (38, 39)):  # флагштоки
        for y in range(6, 13):
            put(x, y, z, "minecraft:dark_oak_fence", **NOCONN)
        put(x, 13, z, GOLD)
        put(x, 12, z, "minecraft:red_banner", rotation=8)
        put(x, 10, z, "minecraft:white_banner", rotation=8)

    # ---- 7. Малые башни (小天守) и переходы ---------------------------------------
    minor = ((BX0, BZ0 + 1), (BX1 - 6, BZ0 + 1))     # 7x7: [14..20]x[15..21], [43..49]x[15..21]
    for (mx0, mz0) in minor:
        mx1, mz1 = mx0 + 6, mz0 + 6
        plaster_walls(mx0, mz0, mx1, mz1, 9, 13, window_every=3)
        fill(mx0 + 1, 8, mz0 + 1, mx1 - 1, 8, mz1 - 1, FLOOR)
        top = curved_roof(mx0, mz0, mx1, mz1, 13, gables=("N",), gold=True)
        plaster_walls(mx0 + 1, mz0 + 1, mx1 - 1, mz1 - 1, top + 1, top + 4, window_every=2)
        top2 = curved_roof(mx0 + 1, mz0 + 1, mx1 - 1, mz1 - 1, top + 4, gold=True, top_ridge=True)
        put(mx0 + 3, top2 + 3, mz0 + 3, GOLD)
        put(mx0 + 3, top2 + 4, mz0 + 3, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
        lanterns_under(mx0, mz0, mx1, mz1, top, step=3)
        ladder_shaft(mx0 + 1, mz0 + 3, 8, top, "east"); rem(mx0 + 1, top, mz0 + 3)
    # переходы к главной башне (стены z=17..19)
    corridor(21, 22, 17, 19, 8, 11)
    corridor(41, 42, 17, 19, 8, 11)

    # ---- 8. Главный тэнсю: 5 ярусов с неравномерными уступами -------------------
    x0, z0, x1, z1 = 23, 15, 40, 32          # 18x18
    y = 9
    heights = [6, 6, 5, 5, 5]
    insets = [1, 2, 2, 1]
    gables = [("S", "N"), ("E", "W"), ("S", "N"), ("S",), ("S", "N", "E", "W")]
    tiers = []
    for n in range(5):
        h = heights[n]
        plaster_walls(x0, z0, x1, z1, y, y + h - 1, window_every=4 if n < 3 else 3)
        fill(x0 + 1, y - 1, z0 + 1, x1 - 1, y - 1, z1 - 1, FLOOR)
        last = (n == 4)
        top = curved_roof(x0, z0, x1, z1, y + h - 1, gables=gables[n], gold=True, floor=FLOOR, top_ridge=last)
        tiers.append((x0, z0, x1, z1, y - 1, top))
        lanterns_under(x0, z0, x1, z1, top, step=4)
        if n == 1:  # киноварная галерея вокруг 3-го яруса
            for (gx, gz) in ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1):
                if get(gx, top + 1, gz) is None:
                    put(gx, top + 1, gz, LACQ_FENCE, **NOCONN)
            for (gx, gz) in ((x0 - 1, z0 - 1), (x1 + 1, z0 - 1), (x0 - 1, z1 + 1), (x1 + 1, z1 + 1)):
                put(gx, top + 1, gz, VERMILION); put(gx, top + 2, gz, "minecraft:lantern", hanging=False, waterlogged=False)
        if n < 4:
            i = insets[n]
            x0, z0, x1, z1 = x0 + i, z0 + i, x1 - i, z1 - i
        y = top + 1
    tx0, tz0, tx1, tz1, _, ttop = tiers[-1]
    yt = ttop + 2
    fill(tx0 + 2, yt + 1, tz0 + 2, tx1 - 2, yt + 1, tz1 - 2, GOLD)
    for (x, z) in ((tx0 + 2, tz0 + 2), (tx1 - 2, tz0 + 2), (tx0 + 2, tz1 - 2), (tx1 - 2, tz1 - 2)):
        put(x, yt + 2, z, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)

    # интерьер главной башни
    t = tiers
    stairwell(t[0][0] + 2, t[0][1] + 2, t[0][4], t[0][5], "east")
    stairwell(t[1][2] - 2, t[1][1] + 2, t[1][4], t[1][5], "west")
    stairwell(t[2][0] + 2, t[2][1] + 2, t[2][4], t[2][5], "east")
    ladder_shaft(t[3][2] - 1, t[3][1] + 2, t[3][4], t[3][5], "west"); rem(t[3][2] - 1, t[3][5], t[3][1] + 2)
    ladder_shaft(t[4][2] - 1, t[4][1] + 2, t[4][4], t[4][5], "west"); rem(t[4][2] - 1, t[4][5], t[4][1] + 2)
    cx, cz = (t[0][0] + t[0][2]) // 2, (t[0][1] + t[0][3]) // 2
    fill(cx - 2, 9, cz - 3, cx + 3, 9, cz + 3, "minecraft:red_carpet")
    put(cx, 9, cz + 3, GOLD); put(cx + 1, 9, cz + 3, GOLD)
    put(cx, 10, cz + 3, "minecraft:red_carpet"); put(cx + 1, 10, cz + 3, "minecraft:red_carpet")
    for x in (cx - 3, cx + 4):
        for z in (cz - 3, cz + 3):
            put(x, 9, z, "minecraft:lantern", hanging=False, waterlogged=False)
    zf = t[0][3]
    for x in (cx, cx + 1):
        for yy in (9, 10, 11):
            rem(x, yy, zf)
    for x in (cx - 1, cx + 2):
        for yy in (9, 10, 11):
            put(x, yy, zf, VERMILION)
    for x in range(cx - 1, cx + 3):
        put(x, 12, zf, GOLD if x in (cx - 1, cx + 2) else VERMILION_T)
    banner(cx - 2, 11, zf + 1, "south"); banner(cx + 3, 11, zf + 1, "south")
    # проёмы из переходов в малые башни и в главную башню
    for (mx0, mz0) in minor:
        side_x = mx0 + 6 if mx0 < 30 else mx0
        for yy in (9, 10):
            rem(side_x, yy, 18)
    for yy in (9, 10):
        rem(t[0][0], yy, 18); rem(t[0][2], yy, 18)
    W[(31, 2, 63)] = ("minecraft:oak_sign", {"rotation": 8, "waterlogged": False, "__sign": ["", "Himeji Castle", "World Wonder", ""]})


# ============================================================ ПОСТОБРАБОТКА
DIRS = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
CCW = {"north": "west", "west": "south", "south": "east", "east": "north"}
CW = {v: k for k, v in CCW.items()}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
NON_SOLID = ("minecraft:water", "minecraft:lantern", "minecraft:lily_pad", "minecraft:ladder", "minecraft:red_carpet", "minecraft:short_grass",
             "minecraft:fern", "minecraft:azalea", "minecraft:flowering_azalea", "minecraft:pink_petals", "minecraft:red_tulip", "minecraft:pink_tulip",
             "minecraft:poppy", "minecraft:lightning_rod", "minecraft:oak_sign", "minecraft:dark_oak_trapdoor", "minecraft:dark_oak_door")


def is_stairs(b):
    return b is not None and b[0].endswith("_stairs")


def solid(b):
    if b is None:
        return False
    n = b[0]
    return not (n.startswith(NON_SOLID) or n.endswith("_banner") or n.endswith("_slab") or n.endswith("_stairs") or "_fence" in n
                or n.endswith("_pane") or n.endswith("_wall") or "leaves" in n)


def fix_stairs():
    """Форма ступеней по алгоритму Minecraft (StairBlock.getStairsShape)."""
    for (x, y, z), b in list(W.items()):
        if not is_stairs(b):
            continue
        f = b[1].get("facing", "north"); half = b[1].get("half", "bottom")
        shape = "straight"
        dx, dz = DIRS[f]
        behind = get(x + dx, y, z + dz)
        if is_stairs(behind) and behind[1].get("half") == half:
            f2 = behind[1]["facing"]
            if f2 in (CCW[f], CW[f]):
                odx, odz = DIRS[OPP[f2]]
                other = get(x + odx, y, z + odz)
                if not (is_stairs(other) and other[1].get("facing") == f and other[1].get("half") == half):
                    shape = "outer_left" if f2 == CCW[f] else "outer_right"
        if shape == "straight":
            fdx, fdz = DIRS[OPP[f]]
            front = get(x + fdx, y, z + fdz)
            if is_stairs(front) and front[1].get("half") == half:
                f3 = front[1]["facing"]
                if f3 in (CCW[f], CW[f]):
                    odx, odz = DIRS[f3]
                    other = get(x + odx, y, z + odz)
                    if not (is_stairs(other) and other[1].get("facing") == f and other[1].get("half") == half):
                        shape = "inner_left" if f3 == CCW[f] else "inner_right"
        b[1]["shape"] = shape


def fix_connections():
    for (x, y, z), b in list(W.items()):
        n = b[0]
        if ("_fence" in n and "gate" not in n) or n.endswith("_pane") or n == "minecraft:iron_bars":
            for d, (dx, dz) in DIRS.items():
                nb = get(x + dx, y, z + dz)
                b[1][d] = bool(nb is not None and (solid(nb) or ("_fence" in nb[0] and "_fence" in n) or (nb[0].endswith("_pane") and n.endswith("_pane"))))
        elif n.endswith("_wall") and not n.endswith("_wall_banner"):
            for d, (dx, dz) in DIRS.items():
                nb = get(x + dx, y, z + dz)
                b[1][d] = "low" if (nb is not None and (solid(nb) or nb[0].endswith("_wall"))) else "none"
            b[1]["up"] = True


# ============================================================ ПОВОРОТ И ЗАПИСЬ
def rotate_props(props, k):
    p = dict(props)
    for _ in range(k):
        q = dict(p)
        if p.get("facing") in CW:
            q["facing"] = CW[p["facing"]]
        for d in DIRS:
            if d in p:
                q[CW[d]] = p[d]
        if p.get("axis") == "x":
            q["axis"] = "z"
        elif p.get("axis") == "z":
            q["axis"] = "x"
        if "rotation" in p:
            q["rotation"] = (int(p["rotation"]) + 4) % 16
        if p.get("hinge") and p.get("facing") in CW:
            pass  # петля относительна facing — не меняется
        p = q
    return p


def rotate_pos(x, y, z, k):
    for _ in range(k):
        x, z = SZ - 1 - z, x
    return x, y, z


def fmt(v):
    return ("true" if v else "false") if isinstance(v, bool) else str(v)


def write(direction, k):
    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, f"{NAME}_{direction}.def")
    items = []
    # бедроковая подложка: слой y=0 целиком бедрок, всё остальное сдвинуто на +1
    for bx in range(SX):
        for bz in range(SZ):
            items.append((0, bz, bx, f"{bx}:0:{bz},minecraft:bedrock"))
    for (x, y, z), (name, props) in W.items():
        if name == "minecraft:air":
            continue
        rx, ry, rz = rotate_pos(x, y, z, k)
        ry += 1
        sign = props.get("__sign")
        p = rotate_props({kk: vv for kk, vv in props.items() if not kk.startswith("__")}, k)
        spec = name + ("[" + ",".join(f"{kk}={fmt(vv)}" for kk, vv in sorted(p.items())) + "]" if p else "")
        line = f"{rx}:{ry}:{rz},{spec}" + ("," + ",".join(sign) if sign else "")
        items.append((ry, rz, rx, line))
    items.sort()
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"{SX};{SY + 1};{SZ}\n")
        for _, _, _, line in items:
            f.write(line + "\n")
    return path, len(items)


if __name__ == "__main__":
    build()
    fix_stairs()
    fix_connections()
    for d, k in (("north", 0), ("east", 1), ("south", 2), ("west", 3)):
        p, n = write(d, k)
        print(p, n)
    from collections import Counter
    c = Counter(v[0] for v in W.values())
    print("blocks:", len(W), "distinct:", len(c), "maxY:", max(k[1] for k in W))
    for name, cnt in c.most_common(12):
        print(f"{cnt:6d} {name}")
