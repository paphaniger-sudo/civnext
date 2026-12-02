# -*- coding: utf-8 -*-
"""
Общие архитектурные элементы для генераторов чудес света (поверх defgen.World).

Все функции принимают World первым аргументом. Координаты в блоках шаблона,
ориентация north: фасад на стороне z=SZ-1 (юг).
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World, OUTWARD, INWARD, DIRS, OPP  # noqa: E402,F401

DEFAULT_ROOT = r"D:\tr346\civnext-test\plugins\CivNext\templates\themes\default\wonders"


def out_dir(name):
    return sys.argv[1] if len(sys.argv) > 1 else os.path.join(DEFAULT_ROOT, name)


# ------------------------------------------------------------------ геометрия
def disc(cx, cz, r, inner=-1.0):
    """Клетки круга радиуса r (центр в cx+0.5, cz+0.5 если cx целое → центр блока)."""
    cells = []
    for x in range(int(math.floor(cx - r)) - 1, int(math.ceil(cx + r)) + 2):
        for z in range(int(math.floor(cz - r)) - 1, int(math.ceil(cz + r)) + 2):
            d = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if inner < d <= r:
                cells.append((x, z))
    return cells


def circle(cx, cz, r, thick=1.0):
    return disc(cx, cz, r, r - thick)


def column(w, x, z, y0, y1, block, base=None, cap=None, **props):
    """Колонна: база, ствол, капитель."""
    if base:
        w.put(x, y0, z, base)
        y0 += 1
    if cap:
        w.put(x, y1, z, cap)
        y1 -= 1
    if y1 >= y0:
        w.fill(x, y0, z, x, y1, z, block, **props)


def column_row(w, cells, y0, y1, block, base=None, cap=None, **props):
    for (x, z) in cells:
        column(w, x, z, y0, y1, block, base, cap, **props)


def dome(w, cx, cz, y0, r, block, alt=None, cap=None, rise=1.0, solid=False):
    """Купол: полусфера радиуса r с центром (cx, cz) на высоте y0. rise<1 — приплюснутый."""
    h = int(round(r * rise))
    top = y0
    for k in range(h + 1):
        yy = y0 + k
        f = k / max(1, h)
        rr = r * math.sqrt(max(0.0, 1.0 - f * f))
        if rr < 0.6:
            cells = disc(cx, cz, 0.8)
        elif solid:
            cells = disc(cx, cz, rr)
        else:
            nxt = r * math.sqrt(max(0.0, 1.0 - ((k + 1) / max(1, h)) ** 2))
            cells = disc(cx, cz, rr, min(rr - 1.0, nxt - 0.7))
        for i, (x, z) in enumerate(cells):
            w.put(x, yy, z, alt if (alt and (x + z + k) % 2 == 0) else block)
        top = yy
    if cap:
        w.put(int(cx), top + 1, int(cz), cap)
    return top


def cone(w, cx, cz, y0, r, h, block, alt=None, stairs=None, solid=False):
    """Конус (шпиль/крыша башни): радиус r у основания, высота h."""
    top = y0
    for k in range(h + 1):
        rr = r * (1.0 - k / h)
        cells = disc(cx, cz, max(0.7, rr)) if (solid or rr < 1.6) else disc(cx, cz, rr, rr - 1.15)
        for (x, z) in cells:
            w.put(x, y0 + k, z, alt if (alt and (x + z) % 2 == 0) else block)
        top = y0 + k
    return top


def hip_roof(w, x0, z0, x1, z1, y0, stairs, full, ridge=None, ridge_slab=None):
    """Четырёхскатная (вальмовая) крыша ступенями: каждый уровень — кольцо ступеней внутрь, заполнение — full."""
    k = 0
    top = y0
    while x0 + k <= x1 - k and z0 + k <= z1 - k:
        ax0, az0, ax1, az1 = x0 + k, z0 + k, x1 - k, z1 - k
        yy = y0 + k
        if ax1 - ax0 <= 1 or az1 - az0 <= 1:
            # гребень
            w.fill(ax0, yy, az0, ax1, yy, az1, ridge_slab or ridge or full, **({"type": "bottom", "waterlogged": False} if ridge_slab else {}))
            top = yy
            break
        for (x, z) in w.ring(ax0, az0, ax1, az1):
            s = w.side_of(x, z, ax0, az0, ax1, az1)
            if s is None:
                w.put(x, yy, z, full)
            else:
                w.put(x, yy, z, stairs, facing=INWARD[s], half="bottom", waterlogged=False)
        w.fill(ax0 + 1, yy, az0 + 1, ax1 - 1, yy, az1 - 1, full)
        top = yy
        k += 1
    return top


def gable_roof(w, x0, z0, x1, z1, y0, stairs, full, axis="x", slab=None, overhang=True):
    """Двускатная крыша, гребень вдоль оси axis. Торцы (фронтоны) заполняются full."""
    top = y0
    if axis == "x":
        depth = z1 - z0
        k = 0
        while z0 + k <= z1 - k:
            za, zb = z0 + k, z1 - k
            yy = y0 + k
            if zb - za <= 1:
                if slab:
                    w.fill(x0, yy, za, x1, yy, zb, slab, type="bottom", waterlogged=False)
                else:
                    w.fill(x0, yy, za, x1, yy, zb, full)
                top = yy
                break
            for x in range(x0, x1 + 1):
                w.put(x, yy, za, stairs, facing="south", half="bottom", waterlogged=False)
                w.put(x, yy, zb, stairs, facing="north", half="bottom", waterlogged=False)
                if k > 0 or not overhang:
                    for z in range(za + 1, zb):
                        if x in (x0, x1):
                            w.put(x, yy, z, full)
            top = yy
            k += 1
    else:
        k = 0
        while x0 + k <= x1 - k:
            xa, xb = x0 + k, x1 - k
            yy = y0 + k
            if xb - xa <= 1:
                if slab:
                    w.fill(xa, yy, z0, xb, yy, z1, slab, type="bottom", waterlogged=False)
                else:
                    w.fill(xa, yy, z0, xb, yy, z1, full)
                top = yy
                break
            for z in range(z0, z1 + 1):
                w.put(xa, yy, z, stairs, facing="east", half="bottom", waterlogged=False)
                w.put(xb, yy, z, stairs, facing="west", half="bottom", waterlogged=False)
                if k > 0 or not overhang:
                    for x in range(xa + 1, xb):
                        if z in (z0, z1):
                            w.put(x, yy, z, full)
            top = yy
            k += 1
    return top


def arch_opening(w, x, y0, z, width, height, axis, corner_stairs=None):
    """Проём шириной width и высотой height в стене; верхние углы — перевёрнутые ступени (арка)."""
    half = width // 2
    for i in range(-half, width - half):
        for yy in range(y0, y0 + height):
            if axis == "x":
                w.rem(x + i, yy, z)
            else:
                w.rem(x, yy, z + i)
        if corner_stairs and i in (-half, width - half - 1) and width >= 3:
            facing = ("east" if i < 0 else "west") if axis == "x" else ("south" if i < 0 else "north")
            if axis == "x":
                w.put(x + i, y0 + height - 1, z, corner_stairs, facing=facing, half="top", waterlogged=False)
            else:
                w.put(x, y0 + height - 1, z + i, corner_stairs, facing=facing, half="top", waterlogged=False)


def windows_on_wall(w, x0, z0, x1, z1, y, glass, every=3, height=2, offset=1, skip_corners=True):
    """Окна (панели) по периметру прямоугольника на уровне y..y+height-1."""
    for (x, z) in w.ring(x0, z0, x1, z1):
        s = w.side_of(x, z, x0, z0, x1, z1)
        if s is None:
            continue
        t = x if s in ("N", "S") else z
        if (t - offset) % every == 0:
            for yy in range(y, y + height):
                w.put(x, yy, z, glass)


def tree(w, x, y, z, log, leaves, h=5, r=2, shape="round"):
    w.fill(x, y, z, x, y + h - 1, z, log, axis="y")
    top = y + h - 1
    if shape == "round":
        for dy in range(-2, 3):
            rr = r if abs(dy) <= 1 else r - 1
            if dy == 2:
                rr = max(1, r - 2) if r > 1 else 0.7
            for (lx, lz) in disc(x + 0.5, z + 0.5, rr + 0.3):
                if not (lx == x and lz == z and dy <= 0):
                    if w.get(lx, top + dy, lz) is None:
                        w.put(lx, top + dy, lz, leaves, persistent=True, distance=1, waterlogged=False)
    elif shape == "cone":
        for i in range(h - 1):
            rr = r * (1 - i / (h - 1)) + 0.4
            for (lx, lz) in disc(x + 0.5, z + 0.5, rr):
                if w.get(lx, y + 1 + i, lz) is None:
                    w.put(lx, y + 1 + i, lz, leaves, persistent=True, distance=1, waterlogged=False)
        w.put(x, top + 1, z, leaves, persistent=True, distance=1, waterlogged=False)
    elif shape == "palm":
        for (dx, dz) in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            yy = top + 1 if (abs(dx) + abs(dz)) <= 1 else top
            if abs(dx) + abs(dz) >= 3:
                yy = top - 1
            w.put(x + dx, yy, z + dz, leaves, persistent=True, distance=1, waterlogged=False)


def lamp_post(w, x, y, z, post="minecraft:polished_blackstone_wall", lamp="minecraft:lantern", h=3):
    for i in range(h):
        w.put(x, y + i, z, post, up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    if "lantern" in lamp and "sea_lantern" not in lamp:
        w.put(x, y + h, z, lamp, hanging=False, waterlogged=False)
    else:
        w.put(x, y + h, z, lamp)


def fountain(w, cx, cz, y, r, rim, floor, water="minecraft:water", jet="minecraft:sea_lantern"):
    for (x, z) in disc(cx, cz, r):
        w.put(x, y, z, floor)
    for (x, z) in disc(cx, cz, r, r - 1.0):
        w.put(x, y + 1, z, rim)
    for (x, z) in disc(cx, cz, r - 1.0):
        w.put(x, y + 1, z, water, level=0)
    ix, iz = int(cx), int(cz)
    w.put(ix, y + 1, iz, floor)
    w.put(ix, y + 2, iz, jet)
    w.put(ix, y + 3, iz, water, level=0)


def stair_run(w, x0, x1, z, y0, steps, toward, block, side=None, side_wall=None):
    """Лестница поперёк x0..x1: ступень k на высоте y0+k, смещаясь в направлении toward (north = z уменьшается)."""
    dz = -1 if toward == "north" else 1
    for k in range(steps):
        zz = z + k * dz
        for x in range(x0, x1 + 1):
            w.put(x, y0 + k, zz, block, facing=toward, half="bottom", waterlogged=False)
        if side:
            w.put(x0 - 1, y0 + k, zz, side)
            w.put(x1 + 1, y0 + k, zz, side)
            if side_wall:
                w.wall_post(x0 - 1, y0 + k + 1, zz, side_wall)
                w.wall_post(x1 + 1, y0 + k + 1, zz, side_wall)


def plaza(w, x0, z0, x1, z1, y, palette, border=None, grid=0, grid_block=None):
    w.fill_pick(x0, y, z0, x1, y, z1, palette)
    if grid and grid_block:
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x - x0) % grid == 0 or (z - z0) % grid == 0:
                    w.put(x, y, z, grid_block)
    if border:
        for (x, z) in w.ring(x0, z0, x1, z1):
            w.put(x, y, z, border)


def hedge(w, x0, z0, x1, z1, y, leaves, h=1):
    for (x, z) in w.ring(x0, z0, x1, z1):
        for i in range(h):
            w.put(x, y + i, z, leaves, persistent=True, distance=1, waterlogged=False)


def flower_bed(w, x0, z0, x1, z1, y, flowers, soil="minecraft:grass_block", density=0.6):
    w.fill(x0, y, z0, x1, y, z1, soil)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if w.rng.random() < density:
                w.put(x, y + 1, z, w.pick(flowers))


def name_plate(w, x, y, z, lines, rotation=8, block="minecraft:oak_sign"):
    """Табличка-имя чуда (у неё встаёт NPC, если у постройки есть роль)."""
    w.put(x, y, z, block, rotation=rotation, waterlogged=False, __sign=list(lines))


def banner_row(w, cells, y, facing, colors):
    for i, (x, z) in enumerate(cells):
        w.banner(x, y, z, facing, colors[i % len(colors)])


def frame_box(w, x0, y0, z0, x1, y1, z1, edge, face=None):
    """Каркас параллелепипеда: рёбра из edge, грани (если face) — из face."""
    if face:
        w.fill(x0, y0, z0, x1, y1, z1, face)
    for x in (x0, x1):
        for z in (z0, z1):
            w.fill(x, y0, z, x, y1, z, edge)
    for y in (y0, y1):
        for x in (x0, x1):
            w.fill(x, y, z0, x, y, z1, edge)
        for z in (z0, z1):
            w.fill(x0, y, z, x1, y, z, edge)


def low_gable_roof(w, x0, z0, x1, z1, y0, stairs, full, axis="x", slab=None):
    """Пологая двускатная крыша (уклон 1:2): ряд ступеней, ряд полных блоков, далее выше. Возвращает высоту гребня."""
    top = y0
    if axis == "x":
        k = 0
        while z0 + 2 * k <= z1 - 2 * k:
            za, zb = z0 + 2 * k, z1 - 2 * k
            yy = y0 + k
            if zb - za <= 2:
                for z in range(za, zb + 1):
                    for x in range(x0, x1 + 1):
                        w.put(x, yy, z, slab if (slab and z != za and z != zb) else full, **({"type": "bottom", "waterlogged": False} if (slab and z != za and z != zb) else {}))
                        if slab and z in (za, zb) and zb - za == 2:
                            w.put(x, yy, z, stairs, facing="south" if z == za else "north", half="bottom", waterlogged=False)
                top = yy
                break
            for x in range(x0, x1 + 1):
                w.put(x, yy, za, stairs, facing="south", half="bottom", waterlogged=False)
                w.put(x, yy, zb, stairs, facing="north", half="bottom", waterlogged=False)
                w.put(x, yy, za + 1, full)
                w.put(x, yy, zb - 1, full)
            top = yy
            k += 1
    else:
        k = 0
        while x0 + 2 * k <= x1 - 2 * k:
            xa, xb = x0 + 2 * k, x1 - 2 * k
            yy = y0 + k
            if xb - xa <= 2:
                for x in range(xa, xb + 1):
                    for z in range(z0, z1 + 1):
                        w.put(x, yy, z, slab if (slab and x != xa and x != xb) else full, **({"type": "bottom", "waterlogged": False} if (slab and x != xa and x != xb) else {}))
                        if slab and x in (xa, xb) and xb - xa == 2:
                            w.put(x, yy, z, stairs, facing="east" if x == xa else "west", half="bottom", waterlogged=False)
                top = yy
                break
            for z in range(z0, z1 + 1):
                w.put(xa, yy, z, stairs, facing="east", half="bottom", waterlogged=False)
                w.put(xb, yy, z, stairs, facing="west", half="bottom", waterlogged=False)
                w.put(xa + 1, yy, z, full)
                w.put(xb - 1, yy, z, full)
            top = yy
            k += 1
    return top


def doric_temple(w, x0, z0, x1, z1, y0, spacing=3, col_h=10, axis="x", front="east", pal=None,
                 cella=True, cella_front_open=False, roof=True, skylight=None):
    """
    Греческий периптер. (x0,z0)-(x1,z1) — стилобат (верхняя ступень), y0 — уровень земли.
    Колонны стоят по периметру стилобата с шагом spacing. axis — направление длинной оси / гребня крыши.
    Возвращает dict с ключами: stylobate_y, col_top, roof_top, cella (x0,z0,x1,z1), interior_y.
    """
    p = dict(marble="minecraft:smooth_quartz", marble2="minecraft:quartz_block", brick="minecraft:quartz_bricks",
             col="minecraft:quartz_pillar", cap="minecraft:chiseled_quartz_block", base="minecraft:quartz_block",
             step_stairs="minecraft:smooth_quartz_stairs", slab="minecraft:smooth_quartz_slab",
             roof_stairs="minecraft:smooth_sandstone_stairs", roof_full="minecraft:smooth_sandstone", roof_slab="minecraft:smooth_sandstone_slab",
             triglyph="minecraft:blue_terracotta", metope="minecraft:red_terracotta", gold="minecraft:gold_block",
             floor=[("minecraft:smooth_quartz", 5), ("minecraft:quartz_block", 2), ("minecraft:polished_diorite", 1)],
             door="minecraft:dark_oak_door")
    if pal:
        p.update(pal)
    # крепидома: 3 ступени
    for i, off in enumerate((2, 1, 0)):
        yy = y0 + 1 + i
        w.fill(x0 - off, yy, z0 - off, x1 + off, yy, z1 + off, p["marble"])
        if off > 0:
            for (x, z) in w.ring(x0 - off, z0 - off, x1 + off, z1 + off):
                s = w.side_of(x, z, x0 - off, z0 - off, x1 + off, z1 + off)
                if s:
                    w.put(x, yy, z, p["step_stairs"], facing=INWARD[s], half="bottom", waterlogged=False)
    sty = y0 + 3
    w.fill_pick(x0 + 1, sty, z0 + 1, x1 - 1, sty, z1 - 1, p["floor"])
    # колонны
    cy0, cy1 = sty + 1, sty + col_h
    cells = [(x, z) for (x, z) in w.ring(x0, z0, x1, z1)
             if ((x - x0) % spacing == 0 and z in (z0, z1)) or ((z - z0) % spacing == 0 and x in (x0, x1))]
    for (x, z) in cells:
        column(w, x, z, cy0, cy1, p["col"], base=p["base"], cap=p["cap"], axis="y")
    # антаблемент: архитрав, фриз (триглифы/метопы), карниз с выносом
    w.box_walls(x0, cy1 + 1, z0, x1, cy1 + 1, z1, p["marble"])
    for (x, z) in w.ring(x0, z0, x1, z1):
        s = w.side_of(x, z, x0, z0, x1, z1)
        t = x if s in ("N", "S") else z
        w.put(x, cy1 + 2, z, p["triglyph"] if (s is None or t % 2 == 0) else p["metope"])
    w.box_walls(x0 - 1, cy1 + 3, z0 - 1, x1 + 1, cy1 + 3, z1 + 1, p["marble"])
    w.box_walls(x0, cy1 + 3, z0, x1, cy1 + 3, z1, p["marble"])
    for (x, z) in w.ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1):
        s = w.side_of(x, z, x0 - 1, z0 - 1, x1 + 1, z1 + 1)
        w.put(x, cy1 + 2, z, p["slab"], type="top", waterlogged=False) if s else None
    # потолок над колоннадой
    w.fill(x0 + 1, cy1 + 1, z0 + 1, x1 - 1, cy1 + 1, z1 - 1, p["marble2"])
    # целла
    cx0, cz0, cx1, cz1 = x0 + 4, z0 + 2, x1 - 4, z1 - 2
    if axis == "z":
        cx0, cz0, cx1, cz1 = x0 + 2, z0 + 4, x1 - 2, z1 - 4
    if cella:
        for y in range(cy0, cy1 + 1):
            for (x, z) in w.ring(cx0, cz0, cx1, cz1):
                w.put(x, y, z, p["brick"] if (y in (cy0, cy1) or w.side_of(x, z, cx0, cz0, cx1, cz1) is None) else p["marble"])
        # дверь / открытый фронт
        if axis == "x":
            fx = cx1 if front == "east" else cx0
            mid = (cz0 + cz1) // 2
            if cella_front_open:
                for z in range(cz0 + 1, cz1):
                    for y in range(cy0, cy1):
                        w.rem(fx, y, z)
                for z in range(cz0 + 1, cz1, 3):
                    column(w, fx, z, cy0, cy1 - 1, p["col"], axis="y")
            else:
                for z in (mid - 1, mid, mid + 1):
                    for y in range(cy0, cy0 + 5):
                        w.rem(fx, y, z)
                    w.door(fx, cy0, z, "east" if front == "east" else "west", block=p["door"])
                w.put(fx, cy0 + 5, mid, p["gold"])
        else:
            fz = cz1 if front == "south" else cz0
            mid = (cx0 + cx1) // 2
            if cella_front_open:
                for x in range(cx0 + 1, cx1):
                    for y in range(cy0, cy1):
                        w.rem(x, y, fz)
                for x in range(cx0 + 1, cx1, 3):
                    column(w, x, fz, cy0, cy1 - 1, p["col"], axis="y")
            else:
                for x in (mid - 1, mid, mid + 1):
                    for y in range(cy0, cy0 + 5):
                        w.rem(x, y, fz)
                    w.door(x, cy0, fz, "south" if front == "south" else "north", block=p["door"])
                w.put(mid, cy0 + 5, fz, p["gold"])
    roof_top = cy1 + 3
    if roof:
        roof_top = low_gable_roof(w, x0 - 1, z0 - 1, x1 + 1, z1 + 1, cy1 + 4, p["roof_stairs"], p["roof_full"], axis=axis, slab=p["roof_slab"])
        # тимпаны (фронтоны) — заполняем треугольник мрамором + золотые фигуры
        if axis == "x":
            for xx in (x0 - 1, x1 + 1):
                for z in range(z0, z1 + 1):
                    depth = min(z - (z0 - 1), (z1 + 1) - z)
                    for y in range(cy1 + 4, cy1 + 4 + depth // 2):
                        if w.get(xx, y, z) is None:
                            w.put(xx, y, z, p["marble"])
                mid = (z0 + z1) // 2
                for (dz, dy, b) in ((0, 0, p["gold"]), (0, 1, p["gold"]), (0, 2, p["marble2"]), (-2, 0, p["gold"]), (2, 0, p["gold"]), (-4, 0, p["marble2"]), (4, 0, p["marble2"]), (-1, 1, p["gold"]), (1, 1, p["gold"])):
                    if w.get(xx, cy1 + 4 + dy, mid + dz) == (p["marble"], {}):
                        w.put(xx, cy1 + 4 + dy, mid + dz, b)
            w.put(x0 - 1, roof_top + 1, (z0 + z1) // 2, p["gold"]); w.put(x1 + 1, roof_top + 1, (z0 + z1) // 2, p["gold"])
        else:
            for zz in (z0 - 1, z1 + 1):
                for x in range(x0, x1 + 1):
                    depth = min(x - (x0 - 1), (x1 + 1) - x)
                    for y in range(cy1 + 4, cy1 + 4 + depth // 2):
                        if w.get(x, y, zz) is None:
                            w.put(x, y, zz, p["marble"])
                mid = (x0 + x1) // 2
                for (dx, dy, b) in ((0, 0, p["gold"]), (0, 1, p["gold"]), (0, 2, p["marble2"]), (-2, 0, p["gold"]), (2, 0, p["gold"]), (-4, 0, p["marble2"]), (4, 0, p["marble2"]), (-1, 1, p["gold"]), (1, 1, p["gold"])):
                    if w.get(mid + dx, cy1 + 4 + dy, zz) == (p["marble"], {}):
                        w.put(mid + dx, cy1 + 4 + dy, zz, b)
            w.put((x0 + x1) // 2, roof_top + 1, z0 - 1, p["gold"]); w.put((x0 + x1) // 2, roof_top + 1, z1 + 1, p["gold"])
        # закрываем низ крыши изнутри (чтобы не было видно ступеней снизу): плоский потолок
        w.fill(x0, cy1 + 4, z0, x1, cy1 + 4, z1, p["marble2"])
        if skylight:
            sx0, sz0, sx1, sz1 = skylight
            for y in range(cy1 + 1, roof_top + 2):
                w.clear(sx0, y, sz0, sx1, y, sz1)
            for (x, z) in w.ring(sx0 - 1, sz0 - 1, sx1 + 1, sz1 + 1):
                for y in range(cy1 + 4, roof_top + 1):
                    if w.get(x, y, z) is None or w.get(x, y, z)[0].endswith("_stairs") or w.get(x, y, z)[0].endswith("_slab"):
                        w.put(x, y, z, p["marble"])
    # акротерии по углам
    for (x, z) in ((x0 - 1, z0 - 1), (x1 + 1, z0 - 1), (x0 - 1, z1 + 1), (x1 + 1, z1 + 1)):
        w.put(x, cy1 + 4, z, p["gold"])
    return dict(stylobate_y=sty, col_top=cy1, roof_top=roof_top, cella=(cx0, cz0, cx1, cz1), interior_y=cy0)


def heightfield(w, hfn, top_fn, body_fn, y_base=1, x0=0, z0=0, x1=None, z1=None):
    """Рельеф: hfn(x,z)->высота верхнего блока (>= y_base-1 → пусто), top_fn(x,z,h)->блок поверхности, body_fn(x,z,y,h)->блок толщи."""
    x1 = w.SX - 1 if x1 is None else x1
    z1 = w.SZ - 1 if z1 is None else z1
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            h = int(hfn(x, z))
            if h < y_base:
                continue
            for y in range(y_base, h):
                w.put(x, y, z, body_fn(x, z, y, h))
            w.put(x, h, z, top_fn(x, z, h))


def surface_y(w, x, z, y_max=None):
    """Высота первого свободного блока над рельефом в колонке (x,z)."""
    y_max = w.SY - 1 if y_max is None else y_max
    y = 0
    for yy in range(y_max, -1, -1):
        b = w.get(x, yy, z)
        if b is not None and b[0] != "minecraft:air":
            return yy + 1
    return y


def report(w, out, bedrock=True):
    """Запись 4 ориентаций + статистика. Все чудеса получают бедроковую подложку (слой y=0)."""
    w.bedrock_base = bedrock
    paths = w.write_all(out)
    for p, n in paths:
        print(p, n)
    total, distinct, maxy, top = w.stats()
    print("blocks:", total, "distinct:", distinct, "maxY:", maxy)
    for name, cnt in top:
        print(f"{cnt:6d} {name}")
