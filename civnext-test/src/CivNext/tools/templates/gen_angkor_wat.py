# -*- coding: utf-8 -*-
"""
Чудо света «Ангкор-Ват» (w_angkor_wat), 64x50x64 — храм-гора целиком.

Ров, латеритовая ограда с воротами-гопурой, дамба с балюстрадами-нагами, два пруда и две библиотеки;
первая (внешняя) галерея с барельефной стеной и угловыми павильонами, крестообразная терраса,
вторая галерея на террасе с четырьмя башнями, крутая пирамида Бакан и пять лотосовых прангов
(центральный — 47 блоков) с ребристым профилем. В теле террасы — подземное святилище мудреца
(табличка NPC), вход с востока и запада. Джунгли с корнями поверх стен по углам. Фасад при z=63.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import tree, name_plate, report, out_dir, disc  # noqa: E402

NAME = "w_angkor_wat"
SX, SY, SZ = 64, 50, 64
w = World(SX, SY, SZ, NAME, seed=707)

SAND = [("minecraft:sandstone", 6), ("minecraft:smooth_sandstone", 3), ("minecraft:cut_sandstone", 2), ("minecraft:chiseled_sandstone", 1)]
SAND_LOW = [("minecraft:sandstone", 4), ("minecraft:smooth_sandstone", 2), ("minecraft:mossy_cobblestone", 1), ("minecraft:tuff", 1), ("minecraft:cut_sandstone", 1)]
LATERITE = [("minecraft:red_sandstone", 4), ("minecraft:cut_red_sandstone", 2), ("minecraft:packed_mud", 2), ("minecraft:mud_bricks", 1)]
CUT, CHIS, SMOOTH = "minecraft:cut_sandstone", "minecraft:chiseled_sandstone", "minecraft:smooth_sandstone"
S_STAIRS, S_SLAB, S_WALL = "minecraft:sandstone_stairs", "minecraft:sandstone_slab", "minecraft:sandstone_wall"
SM_STAIRS, SM_SLAB = "minecraft:smooth_sandstone_stairs", "minecraft:smooth_sandstone_slab"
RELIEF = [("minecraft:chiseled_sandstone", 3), ("minecraft:cut_red_sandstone", 1), ("minecraft:chiseled_red_sandstone", 1)]
WATER = "minecraft:water"
GOLD = "minecraft:gold_block"
LAWN = [("minecraft:grass_block", 7), ("minecraft:moss_block", 3), ("minecraft:podzol", 1)]
NOCONN = dict(up=True, north="none", south="none", east="none", west="none", waterlogged=False)


def post(x, y, z, block=S_WALL):
    w.put(x, y, z, block, **NOCONN)


# ---------------------------------------------------------------- башни
def lotus_tower(cx, cz, y0, r, h, hollow_h=0):
    """Пранг с ребристым лотосовым профилем: ярусы сужаются по кривой, каждые 3 блока — выступающее кольцо ступеней."""
    top = y0
    for k in range(h):
        f = k / float(h)
        rr = r * (1.0 - f ** 1.7) + 0.6
        yy = y0 + k
        for (x, z) in disc(cx, cz, rr):
            w.put(x, yy, z, w.pick(SAND) if k % 3 != 2 else CUT)
        if k % 3 == 2 and rr > 1.2:
            for (x, z) in disc(cx, cz, rr + 0.9, rr - 0.1):
                dx, dz = x + 0.5 - cx, z + 0.5 - cz
                facing = ("east" if dx > 0 else "west") if abs(dx) > abs(dz) else ("south" if dz > 0 else "north")
                w.put(x, yy, z, S_STAIRS, facing=facing, half="bottom", waterlogged=False)
            # антефиксы по осям
            for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                ax, az = int(cx + dx * (rr + 0.9)), int(cz + dz * (rr + 0.9))
                post(ax, yy + 1, az)
        top = yy
    w.put(int(cx), top + 1, int(cz), CHIS)
    w.put(int(cx), top + 2, int(cz), GOLD)
    w.put(int(cx), top + 3, int(cz), "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    if hollow_h:
        for y in range(y0, y0 + hollow_h):
            for (x, z) in disc(cx, cz, r - 1.6):
                w.rem(x, y, z)
    return top


# ---------------------------------------------------------------- галереи
def gallery(x0, z0, x1, z1, y0, wall_h, width, relief=False, inner_open=True):
    """Крытая галерея: наружная стена (с барельефом), внутренняя колоннада, двускатная кровля ступенями, конёк."""
    y1 = y0 + wall_h
    for y in range(y0, y1):
        for (x, z) in w.ring(x0, z0, x1, z1):
            corner = w.side_of(x, z, x0, z0, x1, z1) is None
            if relief and not corner and y0 + 1 <= y <= y0 + 2:
                w.put(x, y, z, w.pick(RELIEF) if (x + z) % 3 else w.pick(SAND))
            elif not corner and y == y0 + 3 and (x + z) % 3 == 0 and wall_h > 4:
                post(x, y, z)
            else:
                w.put(x, y, z, CHIS if corner and y in (y0, y1 - 1) else w.pick(SAND if y > y0 else SAND_LOW))
        for (x, z) in w.ring(x0 + width, z0 + width, x1 - width, z1 - width):
            s = w.side_of(x, z, x0 + width, z0 + width, x1 - width, z1 - width)
            t = x if s in ("N", "S") else z
            if s is None or t % 2 == 0:
                w.put(x, y, z, CUT if y in (y0, y1 - 1) else SMOOTH)
    # пол
    for k in range(width + 1):
        for (x, z) in w.ring(x0 + k, z0 + k, x1 - k, z1 - k):
            if w.get(x, y0 - 1, z) is None or True:
                w.put(x, y0 - 1, z, w.pick(SAND))
    # кровля: ступени наружу и внутрь, конёк из плит
    for k in range(width // 2 + 1):
        yy = y1 + k
        o = w.ring(x0 - 1 + k, z0 - 1 + k, x1 + 1 - k, z1 + 1 - k)
        for (x, z) in o:
            s = w.side_of(x, z, x0 - 1 + k, z0 - 1 + k, x1 + 1 - k, z1 + 1 - k)
            if s:
                w.put(x, yy, z, S_STAIRS, facing={"N": "south", "S": "north", "W": "east", "E": "west"}[s], half="bottom", waterlogged=False)
            else:
                w.put(x, yy, z, CUT)
        i = w.ring(x0 + width + 1 - k, z0 + width + 1 - k, x1 - width - 1 + k, z1 - width - 1 + k)
        for (x, z) in i:
            s = w.side_of(x, z, x0 + width + 1 - k, z0 + width + 1 - k, x1 - width - 1 + k, z1 - width - 1 + k)
            if s:
                w.put(x, yy, z, S_STAIRS, facing={"N": "north", "S": "south", "W": "west", "E": "east"}[s], half="bottom", waterlogged=False)
            else:
                w.put(x, yy, z, CUT)
        for x in range(x0 - 1 + k, x1 + 2 - k):
            for z in range(z0 - 1 + k, z1 + 2 - k):
                inside = (x0 + width + 1 - k) < x < (x1 - width - 1 + k) and (z0 + width + 1 - k) < z < (z1 - width - 1 + k)
                if not inside and w.get(x, yy, z) is None:
                    w.put(x, yy, z, w.pick(SAND))
    ry = y1 + width // 2 + 1
    for (x, z) in w.ring(x0 + width // 2, z0 + width // 2, x1 - width // 2, z1 - width // 2):
        w.put(x, ry, z, SM_SLAB, type="bottom", waterlogged=False)
    for (x, z) in w.ring(x0 + width // 2, z0 + width // 2, x1 - width // 2, z1 - width // 2):
        if (x + z) % 4 == 0:
            post(x, ry, z)
    return y1


def gopura(cx, z, half_w, wall_h, y0, tower_h, depth=1):
    """Надвратный павильон с проходом и прангом; z — линия стены."""
    x0, x1 = int(cx - half_w), int(cx + half_w)
    for y in range(y0, y0 + wall_h + 1):
        for x in range(x0, x1 + 1):
            for zz in range(z - depth, z + depth + 1):
                w.put(x, y, zz, w.pick(SAND) if y < y0 + wall_h else CUT)
    for zz in range(z - depth - 1, z + depth + 2):
        for x in range(int(cx) - 1, int(cx) + 2):
            for y in range(y0, y0 + 4):
                w.rem(x, y, zz)
        w.put(int(cx) - 1, y0 + 3, zz, S_STAIRS, facing="east", half="top", waterlogged=False)
        w.put(int(cx) + 1, y0 + 3, zz, S_STAIRS, facing="west", half="top", waterlogged=False)
    for x in (x0 - 1, x1 + 1):
        for zz in (z - depth, z + depth):
            post(x, y0 + wall_h, zz)
    lotus_tower(cx, z + 0.5, y0 + wall_h + 1, half_w - 0.5, tower_h)


def steep_stairs(x0, x1, z_start, y_start, steps, toward):
    """Крутая кхмерская лестница: шаг = ступень + полный блок (подъём 2 на 1)."""
    for i in range(steps):
        z = z_start - i if toward == "north" else z_start + i
        y = y_start + 2 * i
        for x in range(x0, x1 + 1):
            for yy in range(1, y):
                w.put(x, yy, z, w.pick(SAND))
            w.put(x, y, z, SM_STAIRS, facing=toward, half="bottom", waterlogged=False)
        for x in (x0 - 1, x1 + 1):
            w.put(x, y, z, CUT); w.put(x, y - 1, z, CUT) if y - 1 >= 1 else None
            post(x, y + 1, z) if i % 2 == 0 else None


def steep_stairs_x(z0, z1, x_start, y_start, steps, toward):
    for i in range(steps):
        x = x_start - i if toward == "west" else x_start + i
        y = y_start + 2 * i
        for z in range(z0, z1 + 1):
            for yy in range(1, y):
                w.put(x, yy, z, w.pick(SAND))
            w.put(x, y, z, SM_STAIRS, facing=toward, half="bottom", waterlogged=False)
        for z in (z0 - 1, z1 + 1):
            w.put(x, y, z, CUT); w.put(x, y - 1, z, CUT) if y - 1 >= 1 else None
            post(x, y + 1, z) if i % 2 == 0 else None


# ---------------------------------------------------------------- территория
def grounds():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, LAWN)
    # ров (кольцо 1..4) с каменными берегами
    for k in range(1, 5):
        for (x, z) in w.ring(k, k, SX - 1 - k, SZ - 1 - k):
            w.put(x, 0, z, WATER)
    for (x, z) in w.ring(0, 0, SX - 1, SZ - 1) + w.ring(5, 5, SX - 6, SZ - 6):
        w.put(x, 0, z, w.pick(SAND_LOW))
    for (x, z) in w.ring(5, 5, SX - 6, SZ - 6):
        if (x + z) % 5 == 0 and not (26 <= x <= 37 and z == SZ - 6):
            post(x, 1, z)
    # латеритовая ограда с гопурой на юге
    for (x, z) in w.ring(6, 6, SX - 7, SZ - 7):
        if 27 <= x <= 36 and z == SZ - 7:
            continue
        for y in range(1, 4):
            w.put(x, y, z, w.pick(LATERITE) if y < 3 else CUT)
        if (x + z) % 3 == 0:
            post(x, 4, z, "minecraft:red_sandstone_wall")
    gopura(31.5, SZ - 7, 4.5, 4, 1, 7, depth=1)
    # дамба через ров и до храма
    w.fill_pick(28, 0, 6, 35, 0, SZ - 1, SAND)
    w.fill_pick(28, 1, 47, 35, 1, SZ - 1, SAND)
    for z in range(47, SZ - 1):
        for x in (27, 36):
            w.put(x, 1, z, CUT)
            post(x, 2, z) if z % 2 == 0 else w.put(x, 2, z, S_SLAB, type="bottom", waterlogged=False)
    # головы наг у начала дамбы и львы
    for x in (27, 36):
        w.fill(x, 2, SZ - 2, x, 4, SZ - 2, CUT)
        for dx in (-1, 1):
            w.put(x + dx, 4, SZ - 2, "minecraft:cut_sandstone_slab", type="bottom", waterlogged=False)
            w.put(x + dx, 3, SZ - 2, S_STAIRS, facing="east" if dx < 0 else "west", half="top", waterlogged=False)
        w.put(x, 5, SZ - 2, GOLD)
    for x in (26, 37):
        w.fill(x, 1, 58, x, 2, 59, CUT); w.put(x, 3, 58, CHIS)
        w.put(x, 3, 59, SM_STAIRS, facing="south", half="bottom", waterlogged=False)
    # пруды и библиотеки между оградой и галереей
    for px in (9, 46):
        w.fill(px, 0, 51, px + 8, 0, 55, WATER)
        for (x, z) in w.ring(px - 1, 50, px + 9, 56):
            w.put(x, 0, z, SMOOTH)
            post(x, 1, z) if (x + z) % 3 == 0 else None
        for (x, z) in ((px + 2, 52), (px + 6, 54)):
            w.put(x, 0, z, "minecraft:lily_pad") if False else None
    for lx in (10, 45):
        w.fill_pick(lx, 1, 41, lx + 8, 3, 46, SAND)
        w.fill(lx + 1, 1, 42, lx + 7, 3, 45, "minecraft:air")
        w.fill(lx, 4, 41, lx + 8, 4, 46, CUT)
        w.fill(lx + 1, 5, 42, lx + 7, 5, 45, SM_SLAB, type="bottom", waterlogged=False)
        for (x, z) in w.ring(lx - 1, 40, lx + 9, 47):
            w.put(x, 4, z, S_STAIRS, facing={"N": "south", "S": "north", "W": "east", "E": "west"}.get(w.side_of(x, z, lx - 1, 40, lx + 9, 47), "north"), half="bottom", waterlogged=False)
        dx = lx + 8 if lx < 30 else lx
        for zz in (43, 44):
            w.rem(dx, 1, zz); w.rem(dx, 2, zz)
        lotus_tower(lx + 4.5, 43.5, 5, 2.5, 6)
        for xx in range(lx + 1, lx + 8, 2):
            w.put(xx, 1, 42, "minecraft:bookshelf"); w.put(xx, 2, 42, "minecraft:bookshelf")
            w.put(xx, 1, 45, "minecraft:bookshelf"); w.put(xx, 2, 45, "minecraft:bookshelf")
        w.put(lx + 4, 3, 43, "minecraft:lantern", hanging=True, waterlogged=False)
    # джунгли и корни по углам двора
    for (x, z, big) in ((9, 9, True), (54, 9, True), (9, 36, False), (54, 36, False), (20, 57, False), (43, 57, False), (56, 50, True), (7, 50, True)):
        tree(w, x, 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=(9 if big else 6) + (x * 5 + z) % 3, r=3 if big else 2)
        if big:
            for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1)):
                for yy in range(1, 3 + (dx + dz) % 2):
                    if w.get(x + dx, yy, z + dz) is None:
                        w.put(x + dx, yy, z + dz, "minecraft:mangrove_roots", waterlogged=False)
    for (x, z) in ((14, 12), (49, 12), (13, 33), (50, 33)):
        tree(w, x, 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=5, r=2, shape="palm")
    for x in range(7, SX - 7):
        for z in range(7, SZ - 7):
            if w.get(x, 1, z) is None and w.get(x, 0, z) and w.get(x, 0, z)[0] in ("minecraft:grass_block", "minecraft:moss_block") and (x * 11 + z * 7) % 6 == 0:
                w.put(x, 1, z, w.pick([("minecraft:fern", 3), ("minecraft:short_grass", 3), ("minecraft:large_fern", 1), ("minecraft:azalea", 1)]))
    # наружная табличка (выше внутренней — не перебивает её для NPC)
    w.put(25, 1, 61, CUT); w.put(25, 2, 61, CUT)
    name_plate(w, 25, 3, 61, ["Ангкор-Ват", "Чудо света", "", ""])


# ---------------------------------------------------------------- храм
def temple():
    # --- первая галерея ---
    G = (9, 9, 54, 47)
    w.fill_pick(G[0], 0, G[1], G[2], 0, G[3], SAND)
    gy1 = gallery(*G, y0=1, wall_h=5, width=4, relief=True)
    for x in range(30, 34):                          # осевой проход
        for z in range(G[3] - 4, G[3] + 2):
            for y in range(1, 6):
                w.rem(x, y, z)
            w.put(x, 0, z, SMOOTH)
    gopura(31.5, G[3], 4.5, 5, 1, 9, depth=2)
    gopura(31.5, G[1], 3.5, 5, 1, 7, depth=2)
    for x in range(30, 34):
        for z in range(G[1] - 2, G[1] + 5):
            for y in range(1, 5):
                w.rem(x, y, z)
    for (cx, cz) in ((G[0] + 0.5, G[1] + 0.5), (G[2] + 0.5, G[1] + 0.5), (G[0] + 0.5, G[3] + 0.5), (G[2] + 0.5, G[3] + 0.5)):
        for y in range(1, 7):
            for (x, z) in disc(cx, cz, 2.6, 1.6):
                w.put(x, y, z, w.pick(SAND) if y < 6 else CUT)
        lotus_tower(cx, cz, 7, 2.6, 7)
    # двор первого уровня
    w.fill_pick(G[0] + 5, 0, G[1] + 5, G[2] - 5, 0, G[3] - 5, [("minecraft:grass_block", 4), ("minecraft:moss_block", 2), ("minecraft:sandstone", 2)])
    w.fill_pick(28, 0, G[1] + 5, 35, 0, G[3] - 5, SAND)

    # --- крестообразная терраса перед второй галереей ---
    for (x0, z0, x1, z1) in ((26, 41, 37, 44), (23, 42, 40, 43)):
        w.fill_pick(x0, 1, z0, x1, 1, z1, SAND)
        for (x, z) in w.ring(x0, z0, x1, z1):
            post(x, 2, z) if (x + z) % 2 == 0 else None
    for x in (25, 38):
        w.put(x, 1, 44, CUT); w.put(x, 2, 44, CHIS); w.put(x, 3, 44, SM_STAIRS, facing="south", half="bottom", waterlogged=False)

    # --- терраса 2 уровня + галерея ---
    T = (15, 13, 48, 40)
    w.fill_pick(T[0], 1, T[1], T[2], 5, T[3], SAND)
    for (x, z) in w.ring(T[0], T[1], T[2], T[3]):
        w.put(x, 5, z, CUT)
        w.put(x, 3, z, CHIS) if (x + z) % 4 == 0 else None
    gallery(T[0], T[1], T[2], T[3], y0=6, wall_h=4, width=3, relief=False)
    for (cx, cz) in ((T[0] + 0.5, T[1] + 0.5), (T[2] + 0.5, T[1] + 0.5), (T[0] + 0.5, T[3] + 0.5), (T[2] + 0.5, T[3] + 0.5)):
        for y in range(6, 12):
            for (x, z) in disc(cx, cz, 2.6, 1.6):
                w.put(x, y, z, w.pick(SAND) if y < 11 else CUT)
        lotus_tower(cx, cz, 12, 2.8, 12)
    steep_stairs(29, 34, T[3] + 3, 1, 3, "north")           # z 43,42,41 -> y 1,3,5
    steep_stairs(29, 34, T[1] - 3, 1, 3, "south")
    for x in range(30, 34):
        for z in range(T[3] - 3, T[3] + 1):
            for y in range(6, 10):
                w.rem(x, y, z)
            w.put(x, 5, z, SMOOTH)
        for z in range(T[1], T[1] + 4):
            for y in range(6, 10):
                w.rem(x, y, z)
            w.put(x, 5, z, SMOOTH)
    gopura(31.5, T[3], 3.5, 4, 6, 7, depth=1)
    gopura(31.5, T[1], 3.5, 4, 6, 7, depth=1)
    for x in range(30, 34):
        for z in range(T[3] - 2, T[3] + 3):
            for y in range(6, 10):
                w.rem(x, y, z)
    w.fill_pick(T[0] + 4, 5, T[1] + 4, T[2] - 4, 5, T[3] - 4, [("minecraft:smooth_sandstone", 4), ("minecraft:sandstone", 2), ("minecraft:cut_sandstone", 1)])

    # --- святилище мудреца в теле террасы ---
    w.fill(26, 1, 21, 37, 4, 31, "minecraft:air")
    w.fill(26, 0, 21, 37, 0, 31, "minecraft:polished_andesite")
    w.fill(T[0], 1, 25, 25, 3, 27, "minecraft:air"); w.fill(38, 1, 25, T[2], 3, 27, "minecraft:air")
    w.fill(T[0], 0, 25, T[2], 0, 27, SMOOTH)
    for x in (T[0], T[2]):
        w.put(x, 4, 25, SM_STAIRS, facing="south", half="top", waterlogged=False)
        w.put(x, 4, 27, SM_STAIRS, facing="north", half="top", waterlogged=False)
        w.put(x, 4, 26, CHIS)
        for zz in (24, 28):
            w.put(x, 1, zz, CHIS); w.put(x, 2, zz, "minecraft:lantern", hanging=False, waterlogged=False)
    for x in range(T[0] + 3, 25, 4):
        w.put(x, 3, 25, "minecraft:lantern", hanging=True, waterlogged=False)
        w.put(T[2] - (x - T[0]), 3, 27, "minecraft:lantern", hanging=True, waterlogged=False)
    for (x, z) in ((28, 23), (35, 23), (28, 29), (35, 29)):
        w.put(x, 1, z, CHIS); w.fill(x, 2, z, x, 3, z, CUT); w.put(x, 4, z, CHIS)
    w.fill(29, 1, 26, 34, 1, 26, "minecraft:red_carpet")
    w.fill(29, 1, 22, 34, 1, 22, "minecraft:polished_blackstone")
    w.put(31, 2, 22, "minecraft:enchanting_table"); w.put(32, 2, 22, "minecraft:enchanting_table")
    for x in (29, 30, 33, 34):
        w.fill(x, 2, 22, x, 3, 22, "minecraft:bookshelf")
    w.put(31, 3, 22, "minecraft:candle", candles=3, lit=True, waterlogged=False)
    w.put(32, 3, 22, "minecraft:candle", candles=2, lit=True, waterlogged=False)
    for (x, z) in ((29, 24), (34, 24), (29, 30), (34, 30)):
        w.put(x, 4, z, "minecraft:soul_lantern", hanging=True, waterlogged=False)
    name_plate(w, 31, 1, 24, ["Ангкор-Ват", "Мудрец", "ПКМ по NPC", ""], rotation=8)

    # --- Бакан ---
    B = (24, 19, 39, 33)
    for k in range(3):
        w.fill_pick(B[0] - 2 + k, 6, B[1] - 2 + k, B[2] + 2 - k, 7 + k * 2, B[3] + 2 - k, SAND)
        for (x, z) in w.ring(B[0] - 2 + k, B[1] - 2 + k, B[2] + 2 - k, B[3] + 2 - k):
            w.put(x, 7 + k * 2, z, CUT)
            post(x, 8 + k * 2, z) if (x + z) % 3 == 0 else None
    w.fill_pick(B[0], 6, B[1], B[2], 13, B[3], SAND)
    steep_stairs(30, 33, B[3] + 4, 6, 4, "north")            # z 37..34 -> y 6..12
    steep_stairs(30, 33, B[1] - 4, 6, 4, "south")
    steep_stairs_x(24, 27, B[0] - 4, 6, 4, "east")
    steep_stairs_x(24, 27, B[2] + 4, 6, 4, "west")
    w.fill(B[0], 14, B[1], B[2], 14, B[3], SMOOTH)
    for (x, z) in w.ring(B[0], B[1], B[2], B[3]):
        w.put(x, 14, z, CUT)
        if (x + z) % 2 == 0 and not (30 <= x <= 33) and not (24 <= z <= 27):
            post(x, 15, z)
    # галерея-крест на вершине, соединяющая башни
    for x in range(B[0] + 1, B[2]):
        for zz in (25, 26):
            pass
    # пять башен
    for cx in (B[0] + 2.5, B[2] - 1.5):
        for cz in (B[1] + 2.5, B[3] - 1.5):
            lotus_tower(cx, cz, 15, 3.0, 16, hollow_h=4)
    top = lotus_tower(31.5, 25.5, 15, 5.2, 30, hollow_h=6)
    # святилище в центральной башне, открытое с юга
    for y in range(15, 19):
        for x in (31, 32):
            for z in range(27, 32):
                w.rem(x, y, z)
    w.fill(29, 14, 23, 34, 14, 28, "minecraft:polished_andesite")
    w.put(31, 15, 23, GOLD); w.put(32, 15, 23, GOLD)
    w.put(31, 16, 23, "minecraft:candle", candles=4, lit=True, waterlogged=False)
    w.put(32, 16, 23, "minecraft:candle", candles=4, lit=True, waterlogged=False)
    for (x, z) in ((29, 25), (34, 25)):
        w.put(x, 18, z, "minecraft:lantern", hanging=True, waterlogged=False)
    # львы у южной лестницы Бакана
    for x in (28, 35):
        w.put(x, 6, B[3] + 5, CUT); w.put(x, 7, B[3] + 5, CHIS)
        w.put(x, 8, B[3] + 5, SM_STAIRS, facing="south", half="bottom", waterlogged=False)


def build():
    grounds()
    temple()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
