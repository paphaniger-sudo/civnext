# -*- coding: utf-8 -*-
"""
Чудо света «Бурдж аль-Араб» (w_burj_al_arab), 64x100x64 — отель-парус на острове.

Гладко изогнутые V-образные крылья из белого бетона с ленточными окнами, между ними — вогнутый
тефлоновый «парус» из голубого стекла с белой X-фермой экзоскелета, консольная вертолётная
площадка, ресторан-«капля» над морем, мачта. Внутри — атриум на всю высоту с цветными ярусами,
фонтаном и пальмами. Остров с волноломом, пляжем, бассейнами, пальмовой рощей и мариной с яхтами,
дугообразный мост-дамба на берег (фасад при z=63).
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import tree, lamp_post, name_plate, report, out_dir, disc, fountain  # noqa: E402

NAME = "w_burj_al_arab"
SX, SY, SZ = 64, 100, 64
w = World(SX, SY, SZ, NAME, seed=808)

WHITE = "minecraft:white_concrete"
WHITE2 = "minecraft:smooth_quartz"
GLASS = "minecraft:light_blue_stained_glass"
GLASS_W = "minecraft:white_stained_glass"
GLASS_D = "minecraft:blue_stained_glass"
FRAME = "minecraft:light_gray_concrete"
STEEL = "minecraft:iron_block"
SAND = [("minecraft:sand", 6), ("minecraft:smooth_sandstone", 1)]
PAVE = [("minecraft:smooth_quartz", 4), ("minecraft:polished_diorite", 2), ("minecraft:light_gray_concrete", 1)]
WATER = "minecraft:water"
GOLD = "minecraft:gold_block"
FLOOR = "minecraft:polished_diorite"
TIERS = ["minecraft:orange_concrete", "minecraft:yellow_concrete", "minecraft:lime_concrete", "minecraft:cyan_concrete",
         "minecraft:blue_concrete", "minecraft:purple_concrete", "minecraft:red_concrete"]

CX = 31.5
BASE_Y = 1
TOP_Y = 86
Z_NOSE0 = 10.0      # «нос» V (север, к морю) у основания
Z_TAIL0 = 44.0      # открытая сторона V (юг, парус) у основания


def profile(y):
    """Гладкий профиль паруса: (z_nose, z_tail, half_open) как float."""
    t = (y - BASE_Y) / float(TOP_Y - BASE_Y)
    t = max(0.0, min(1.0, t))
    curve = math.sin(t * math.pi / 2)
    z_nose = Z_NOSE0 + 5.0 * curve                       # нос слегка отступает
    z_tail = Z_TAIL0 - 20.0 * (t ** 1.5)                 # задняя кромка паруса — плавная дуга
    half_open = 15.0 - 7.5 * curve
    return z_nose, z_tail, half_open


def wing_x(z, z_nose, z_tail, half_open, side):
    """Центр стенки крыла для данной z (float)."""
    f = (z - z_nose) / max(0.5, (z_tail - z_nose))
    return CX + side * half_open * f


def wings():
    for y in range(BASE_Y, TOP_Y + 1):
        z_nose, z_tail, half_open = profile(y)
        z0, z1 = int(math.floor(z_nose)), int(math.ceil(z_tail))
        floor_band = (y - BASE_Y) % 3 == 0
        for z in range(z0, z1 + 1):
            for side in (-1, 1):
                xc = wing_x(z + 0.5, z_nose, z_tail, half_open, side)
                # крыло толщиной 3: внешняя грань, середина, внутренняя грань
                for k, off in ((0, 1.0), (1, 0.0), (2, -1.0)):
                    x = int(math.floor(xc + side * off))
                    if not (0 <= x < SX):
                        continue
                    if floor_band:
                        blk = WHITE2 if k != 1 else FLOOR
                    elif k == 0:
                        blk = GLASS_W if ((z - z0) % 3 == 1 and (y - BASE_Y) % 3 == 2) else WHITE
                    elif k == 2:
                        blk = GLASS if (z % 2 == 0) else WHITE
                    else:
                        blk = None
                    if blk:
                        w.put(x, y, z, blk)
        # нос: белый объём лифтов
        for x in range(int(CX) - 2, int(CX) + 3):
            w.put(x, y, z0, WHITE2 if floor_band else WHITE)
            w.put(x, y, z0 - 1, WHITE2 if (floor_band or x in (int(CX) - 2, int(CX) + 2)) else GLASS)
        # парус: вогнутая стеклянная стена по задней кромке
        xl = int(math.floor(wing_x(z_tail, z_nose, z_tail, half_open, -1) + 1.0))
        xr = int(math.floor(wing_x(z_tail, z_nose, z_tail, half_open, 1) - 1.0))
        for x in range(xl + 1, xr):
            if w.get(x, y, z1) is None:
                w.put(x, y, z1, GLASS if not floor_band else GLASS_D)
    # X-ферма экзоскелета на парусе: две диагонали от нижних углов к вершине и горизонтали
    for y in range(BASE_Y + 3, TOP_Y - 2):
        z_nose, z_tail, half_open = profile(y)
        z1 = int(math.ceil(z_tail))
        t = (y - BASE_Y) / float(TOP_Y - BASE_Y)
        xl = wing_x(z_tail, z_nose, z_tail, half_open, -1) + 1.5
        xr = wing_x(z_tail, z_nose, z_tail, half_open, 1) - 1.5
        for k in range(3):
            s = (t * 3 + k) % 3 / 3.0          # три ромба по высоте
            for xa in (xl + (xr - xl) * s, xr - (xr - xl) * s):
                x = int(math.floor(xa))
                if w.get(x, y, z1) in ((GLASS, {}), (GLASS_D, {})):
                    w.put(x, y, z1, WHITE)
        if (y - BASE_Y) % 12 == 0:
            for x in range(int(xl), int(xr) + 1):
                if w.get(x, y, z1) in ((GLASS, {}), (GLASS_D, {})):
                    w.put(x, y, z1, WHITE)
    # X-фермы по внешним граням крыльев (знаменитые диагональные раскосы)
    for side in (-1, 1):
        for y in range(BASE_Y + 2, TOP_Y - 20):
            z_nose, z_tail, half_open = profile(y)
            t = (y - BASE_Y) / float(TOP_Y - 20 - BASE_Y)
            for zf in (z_nose + 2 + (z_tail - z_nose - 4) * t, z_tail - 2 - (z_tail - z_nose - 4) * t):
                z = int(math.floor(zf))
                x = int(math.floor(wing_x(z + 0.5, z_nose, z_tail, half_open, side) + side * 1.0))
                if 0 <= x < SX and w.get(x, y, z) is not None:
                    w.put(x, y, z, FRAME)
    # верхняя кромка — белая «корона», мачта
    for y in range(TOP_Y - 1, TOP_Y + 1):
        z_nose, z_tail, half_open = profile(y)
        for z in range(int(z_nose) - 1, int(math.ceil(z_tail)) + 1):
            for x in range(int(CX - half_open - 2), int(CX + half_open + 3)):
                b = w.get(x, y, z)
                if b is not None and b[0] not in (FLOOR,):
                    w.put(x, y, z, WHITE2)
    mz = int(Z_NOSE0) + 2
    w.fill(int(CX) - 1, TOP_Y + 1, mz - 1, int(CX) + 1, TOP_Y + 4, mz + 1, WHITE2)
    for y in range(TOP_Y + 5, SY - 1):
        w.put(int(CX), y, mz, STEEL if y % 3 else WHITE)
        if y % 6 == 0:
            w.put(int(CX) + 1, y, mz, FRAME); w.put(int(CX) - 1, y, mz, FRAME)
    w.put(int(CX), SY - 1, mz, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    w.put(int(CX), TOP_Y + 5, mz, GOLD)


def atrium():
    """Атриум: цветные ярусы-балконы по внутренним граням крыльев, фонтан, ресепшен, пальмы, лифты."""
    w.fill(int(CX) - 14, BASE_Y, 12, int(CX) + 15, BASE_Y, 44, FLOOR)
    for y in range(BASE_Y + 3, TOP_Y - 24, 3):
        z_nose, z_tail, half_open = profile(y)
        tier = TIERS[((y - BASE_Y) // 3) % len(TIERS)]
        for z in range(int(z_nose) + 1, int(z_tail) - 1):
            for side in (-1, 1):
                xc = wing_x(z + 0.5, z_nose, z_tail, half_open, side)
                xb = int(math.floor(xc - side * 2.0))
                if 0 <= xb < SX and w.get(xb, y, z) is None:
                    w.put(xb, y, z, tier)
                    if z % 2 == 0 and w.get(xb, y + 1, z) is None:
                        w.put(xb, y + 1, z, "minecraft:iron_bars")
    fountain(w, CX + 0.5, 30.5, BASE_Y, 4.6, WHITE2, "minecraft:light_blue_concrete")
    w.put(int(CX), BASE_Y + 3, 30, GOLD); w.put(int(CX), BASE_Y + 4, 30, WATER, level=0)
    w.fill(int(CX) - 4, BASE_Y + 1, 39, int(CX) + 5, BASE_Y + 1, 39, "minecraft:polished_blackstone")
    w.fill(int(CX) - 4, BASE_Y + 2, 39, int(CX) + 5, BASE_Y + 2, 39, GOLD)
    w.put(int(CX), BASE_Y + 3, 39, "minecraft:lectern", facing="south", has_book=False, powered=False)
    w.put(int(CX) + 1, BASE_Y + 3, 39, "minecraft:lectern", facing="south", has_book=False, powered=False)
    for (x, z) in ((int(CX) - 9, 20), (int(CX) + 10, 20), (int(CX) - 9, 38), (int(CX) + 10, 38), (int(CX) - 5, 15), (int(CX) + 6, 15)):
        tree(w, x, BASE_Y + 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=4, r=2, shape="palm")
    w.fill(int(CX) - 1, BASE_Y + 1, 33, int(CX) + 2, BASE_Y + 1, 44, "minecraft:red_carpet")
    for x in (int(CX) - 1, int(CX) + 1):
        for y in range(BASE_Y + 1, TOP_Y):
            z0 = int(math.floor(profile(y)[0]))
            w.rem(x, y, z0)
            w.put(x, y, z0, "minecraft:ladder", facing="south", waterlogged=False)
    for y in range(BASE_Y + 1, TOP_Y - 24):
        for x in (int(CX) - 6, int(CX) + 7):
            w.put(x, y, 14, "minecraft:iron_chain", axis="y", waterlogged=False)
    # вход: проём в парусе на 1..4 ярусе
    z_tail = int(math.ceil(profile(BASE_Y + 1)[1]))
    for x in range(int(CX) - 3, int(CX) + 5):
        for y in range(BASE_Y + 1, BASE_Y + 5):
            w.rem(x, y, z_tail)
    w.fill(int(CX) - 4, BASE_Y + 5, z_tail - 1, int(CX) + 5, BASE_Y + 5, z_tail + 4, "minecraft:smooth_quartz_slab", type="top", waterlogged=False)
    for x in (int(CX) - 4, int(CX) + 5):
        w.fill(x, BASE_Y + 1, z_tail + 4, x, BASE_Y + 4, z_tail + 4, STEEL)
    for x in range(int(CX) - 3, int(CX) + 5, 2):
        w.put(x, BASE_Y + 4, z_tail + 2, "minecraft:lantern", hanging=True, waterlogged=False)


def helipad_and_restaurant():
    hy = 72
    z_nose, z_tail, half_open = profile(hy)
    # вертолётная площадка — консоль от правого крыла над морем (северо-восток)
    hx = int(math.floor(wing_x(z_nose + 6, z_nose, z_tail, half_open, 1)))
    cx, cz = hx + 9.5, z_nose + 4.5
    for x in range(hx, int(cx)):
        for zz in (int(cz) - 1, int(cz), int(cz) + 1):
            w.put(x, hy - 1, zz, STEEL)
        w.put(x, hy - 2, int(cz), FRAME) if x % 2 == 0 else None
    for (x, z) in disc(cx, cz, 6.8):
        w.put(x, hy, z, WHITE2)
    for (x, z) in disc(cx, cz, 6.8, 5.9):
        w.put(x, hy, z, "minecraft:green_concrete")
        w.put(x, hy + 1, z, "minecraft:iron_bars") if (x + z) % 2 == 0 else None
    for (x, z) in disc(cx, cz, 2.3, 1.3):
        w.put(x, hy, z, "minecraft:yellow_concrete")
    w.put(int(cx), hy, int(cz), "minecraft:yellow_concrete")
    for (x, z) in disc(cx, cz, 5.4, 4.6):
        w.put(x, hy - 1, z, FRAME) if (x + z) % 2 == 0 else None
    # ресторан Al Muntaha — «капля» с левого крыла
    ry = 66
    z_nose, z_tail, half_open = profile(ry)
    rx = int(math.floor(wing_x(z_nose + 8, z_nose, z_tail, half_open, -1)))
    rcx, rcz = rx - 8.5, z_nose + 6.5
    for x in range(int(rcx) + 4, rx + 1):
        for zz in (int(rcz) - 1, int(rcz), int(rcz) + 1):
            w.put(x, ry - 1, zz, STEEL)
    for (x, z) in disc(rcx, rcz, 6.0):
        w.put(x, ry, z, FLOOR); w.put(x, ry + 4, z, WHITE2)
    for (x, z) in disc(rcx, rcz, 6.0, 5.1):
        for y in range(ry + 1, ry + 4):
            w.put(x, y, z, GLASS if (y != ry + 2 or (x + z) % 3) else FRAME)
    for (x, z) in disc(rcx, rcz, 6.6, 6.0):
        w.put(x, ry + 4, z, "minecraft:smooth_quartz_slab", type="bottom", waterlogged=False)
        w.put(x, ry, z, "minecraft:smooth_quartz_slab", type="top", waterlogged=False)
    for (x, z) in disc(rcx, rcz, 4.0, 3.2):
        w.put(x, ry + 1, z, "minecraft:white_carpet") if (x + z) % 2 else None
    for (dx, dz) in ((-2, 0), (2, 0), (0, -2), (0, 2)):
        w.put(int(rcx) + dx, ry + 3, int(rcz) + dz, "minecraft:lantern", hanging=True, waterlogged=False)
        w.put(int(rcx) + dx, ry + 1, int(rcz) + dz, "minecraft:spruce_fence", north=False, south=False, east=False, west=False, waterlogged=False)
        w.put(int(rcx) + dx, ry + 2, int(rcz) + dz, "minecraft:spruce_pressure_plate", powered=False)


def island():
    w.fill(0, 0, 0, SX - 1, 0, SZ - 1, WATER)
    for x in range(SX):
        for z in range(SZ):
            d = ((x - CX) / 28.0) ** 2 + ((z - 27.5) / 25.0) ** 2
            if d <= 1.0:
                if d > 0.84:
                    w.put(x, 0, z, w.pick(SAND))
                else:
                    near = ((x - int(CX)) ** 2 + (z - 28) ** 2) < 21 ** 2
                    w.put(x, 0, z, w.pick(PAVE) if near else "minecraft:grass_block")
            elif d <= 1.18 and (x * 7 + z * 3) % 4 == 0:
                w.put(x, 0, z, "minecraft:stone")                       # волнолом
            elif d <= 1.18 and (x * 7 + z * 3) % 4 == 1:
                w.put(x, 0, z, "minecraft:cobblestone")
    # дугообразный мост-дамба на берег (юг): изгиб к востоку
    for z in range(44, SZ):
        t = (z - 44) / float(SZ - 1 - 44)
        xc = int(round(CX + 6.0 * math.sin(t * math.pi)))
        for x in range(xc - 4, xc + 5):
            w.put(x, 0, z, "minecraft:stone")
            w.put(x, 1, z, "minecraft:smooth_stone" if abs(x - xc) > 1 else WHITE)
        for x in (xc - 5, xc + 5):
            w.put(x, 0, z, "minecraft:stone")
            w.put(x, 1, z, "minecraft:diorite_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
        if z % 4 == 0:
            lamp_post(w, xc - 5, 1, z, post="minecraft:diorite_wall")
            lamp_post(w, xc + 5, 1, z, post="minecraft:diorite_wall")
    # въездная площадь с фонтаном и пальмами
    w.fill_pick(19, 0, 44, 44, 0, 50, PAVE)
    fountain(w, 31.5, 48.5, 0, 2.6, WHITE2, "minecraft:light_blue_concrete")
    for (x, z) in ((21, 46), (42, 46), (21, 50), (42, 50)):
        tree(w, x, 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=5, r=3, shape="palm")
    # пальмовая роща и лужайки
    for (x, z) in ((10, 18), (7, 28), (11, 38), (54, 18), (57, 28), (52, 38), (18, 8), (45, 8), (15, 46), (48, 46), (26, 4), (37, 4), (5, 22), (58, 34)):
        if w.get(x, 0, z) and w.get(x, 0, z)[0] not in (WATER, "minecraft:stone", "minecraft:cobblestone"):
            tree(w, x, 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=5 + (x + z) % 3, r=3, shape="palm")
    # бассейны (восток) с шезлонгами
    w.fill(47, 0, 28, 55, 0, 38, WATER)
    for (x, z) in w.ring(46, 27, 56, 39):
        w.put(x, 0, z, WHITE2)
    for z in (29, 32, 35, 38):
        w.put(45, 1, z, "minecraft:quartz_stairs", facing="west", half="bottom", waterlogged=False)
        w.put(44, 1, z, "minecraft:white_carpet")
    for (x, z) in ((50, 31), (52, 35)):
        w.put(x, 0, z, WHITE2); w.put(x, 1, z, "minecraft:sea_lantern")
    # марина (запад): пирс и яхты
    w.fill(4, 1, 24, 12, 1, 25, "minecraft:jungle_planks")
    for z in (24, 25):
        w.put(3, 1, z, "minecraft:jungle_planks")
    for (bx, bz) in ((5, 20), (9, 20), (5, 29), (9, 29)):
        w.fill(bx, 1, bz, bx + 2, 1, bz + 2, WHITE)
        w.put(bx + 1, 1, bz - 1, WHITE); w.put(bx + 1, 1, bz + 3, WHITE)
        w.put(bx + 1, 2, bz + 1, "minecraft:oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
        w.put(bx + 1, 3, bz + 1, "minecraft:oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
        w.put(bx + 1, 4, bz + 1, "minecraft:white_wool")
        w.put(bx + 2, 2, bz + 1, "minecraft:light_blue_stained_glass_pane")
    for z in (22, 27):
        w.put(6, 2, z, "minecraft:lantern", hanging=False, waterlogged=False) if False else None
    lamp_post(w, 3, 2, 24, post="minecraft:diorite_wall"); lamp_post(w, 12, 2, 25, post="minecraft:diorite_wall")
    # пляжные зонтики на песке (юго-запад)
    for (x, z) in ((14, 50), (18, 54), (46, 54), (50, 50)):
        if w.get(x, 0, z) and w.get(x, 0, z)[0] == "minecraft:sand":
            w.put(x, 1, z, "minecraft:oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
            w.put(x, 2, z, "minecraft:oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
            for (dx, dz) in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
                w.put(x + dx, 3, z + dz, "minecraft:red_carpet" if (dx + dz) % 2 else "minecraft:white_carpet") if False else w.put(x + dx, 3, z + dz, "minecraft:red_wool" if (dx + dz) % 2 else "minecraft:white_wool")
    # табличка у начала моста
    xc = int(round(CX + 6.0 * math.sin(((61 - 44) / 19.0) * math.pi)))
    w.put(xc - 6, 1, 61, WHITE2)
    name_plate(w, xc - 6, 2, 61, ["Бурдж аль-Араб", "Чудо света", "", ""])


def build():
    island()
    wings()
    atrium()
    helipad_and_restaurant()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
