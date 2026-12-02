# -*- coding: utf-8 -*-
"""
Чудо света «Парфенон» (w_parthenon), 64x42x64 — Афинский Акрополь целиком.

Скальный холм с отвесными утёсами и античными подпорными стенами; наверху — Парфенон
(дорический периптер 8x17 колонн с раскрашенным фризом и золотыми фронтонами, внутри —
статуя Афины Парфенос), бронзовая Афина Промахос, алтарь, Эрехтейон с кариатидами.
С юга — парадная лестница и Пропилеи; на юго-восточном склоне — театр (одеон), на юго-западном —
оливковая роща и святилище-грот. Фасад (лестница) при z=63.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import (column, tree, name_plate, report, out_dir, disc, doric_temple, heightfield, surface_y,
                       low_gable_roof)  # noqa: E402

NAME = "w_parthenon"
SX, SY, SZ = 64, 42, 64
w = World(SX, SY, SZ, NAME, seed=101)

# ---------------------------------------------------------------- палитра
ROCK = [("minecraft:stone", 6), ("minecraft:andesite", 4), ("minecraft:tuff", 3), ("minecraft:cobblestone", 2), ("minecraft:calcite", 1)]
ROCK_TOP = [("minecraft:stone", 3), ("minecraft:andesite", 2), ("minecraft:mossy_cobblestone", 1), ("minecraft:gravel", 1)]
ASHLAR = [("minecraft:smooth_sandstone", 5), ("minecraft:cut_sandstone", 3), ("minecraft:sandstone", 2), ("minecraft:chiseled_sandstone", 1)]
ASHLAR_STAIRS = "minecraft:smooth_sandstone_stairs"
PLATEAU = [("minecraft:smooth_stone", 4), ("minecraft:andesite", 2), ("minecraft:polished_andesite", 2), ("minecraft:gravel", 1), ("minecraft:stone", 1)]
LAWN = [("minecraft:grass_block", 6), ("minecraft:moss_block", 1), ("minecraft:coarse_dirt", 1)]
MARBLE = "minecraft:smooth_quartz"
MARBLE2 = "minecraft:quartz_block"
QB = "minecraft:quartz_bricks"
QP, QC = "minecraft:quartz_pillar", "minecraft:chiseled_quartz_block"
Q_STAIRS, Q_SLAB = "minecraft:smooth_quartz_stairs", "minecraft:smooth_quartz_slab"
GOLD = "minecraft:gold_block"
BRONZE = "minecraft:waxed_exposed_copper"
BRONZE2 = "minecraft:waxed_weathered_copper"
IVORY = "minecraft:bone_block"

TOP = 12                     # высота плато
CX, CZ = 31.5, 26.0


# ---------------------------------------------------------------- рельеф
def hill_height(x, z):
    """Профиль холма: плоское плато с крутыми утёсами; южный склон положе (лестница, театр, роща)."""
    # эллипс плато
    ex = (x - CX) / 26.5
    ez = (z - 24.0) / 21.5
    d = math.hypot(ex, ez)
    noise = ((x * 7 + z * 13) % 5) * 0.12
    if d <= 1.0:
        return TOP
    # южная сторона (z большое) — пологий спуск
    south = z > 46
    fall = (d - 1.0) * (9.0 if south else 22.0) + noise
    h = TOP - fall
    return max(1, int(round(h)))


def rock_top(x, z, h):
    if h >= TOP:
        return w.pick(PLATEAU)
    return w.pick(ROCK_TOP) if h > 3 else w.pick(LAWN)


def rock_body(x, z, y, h):
    return w.pick(ROCK)


def terrain():
    heightfield(w, hill_height, rock_top, rock_body, y_base=1)
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, LAWN)
    # античная подпорная стена по кромке плато (там, где рядом обрыв)
    for x in range(SX):
        for z in range(SZ):
            if hill_height(x, z) < TOP:
                continue
            edge = False
            for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, nz = x + dx, z + dz
                if 0 <= nx < SX and 0 <= nz < SZ and hill_height(nx, nz) < TOP - 1:
                    edge = True
            if edge:
                # стена: облицовка вниз по обрыву на 6 блоков + парапет
                for y in range(max(2, TOP - 7), TOP + 1):
                    w.put(x, y, z, w.pick(ASHLAR))
                w.put(x, TOP + 1, z, w.pick(ASHLAR))
                if (x + z) % 3 == 0:
                    w.put(x, TOP + 2, z, "minecraft:sandstone_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    # облицовываем сами утёсы: ниже парапета клетки внешнего склона на 1 блок наружу
    for x in range(SX):
        for z in range(SZ):
            h = hill_height(x, z)
            if h < TOP and h >= 6:
                for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, nz = x + dx, z + dz
                    if 0 <= nx < SX and 0 <= nz < SZ and hill_height(nx, nz) >= TOP:
                        for y in range(h + 1, TOP - 6):
                            w.put(x, y, z, w.pick(ASHLAR))
    # трава и кусты на склонах
    for x in range(SX):
        for z in range(SZ):
            h = hill_height(x, z)
            if 1 <= h < TOP - 1 and w.get(x, h + 1, z) is None and (x * 11 + z * 7) % 6 == 0:
                w.put(x, h + 1, z, w.pick([("minecraft:short_grass", 4), ("minecraft:fern", 1), ("minecraft:dead_bush", 1)]))


# ---------------------------------------------------------------- лестница и Пропилеи
def grand_stairs():
    # осевая лестница с z=62 (y=1) до плато (y=12) — ступени по 1 блоку каждые ~4 z
    x0, x1 = 27, 36
    z = 62
    y = 1
    while y <= TOP and z > 44:
        h_here = hill_height(x0, z)
        # площадка/ступень: подрезаем рельеф и кладём мрамор
        for x in range(x0, x1 + 1):
            for yy in range(1, y):
                w.put(x, yy, z, w.pick(ASHLAR))
            for yy in range(y, TOP + 3):
                w.rem(x, yy, z)
            w.put(x, y, z, Q_STAIRS if y < TOP else MARBLE, **({"facing": "north", "half": "bottom", "waterlogged": False} if y < TOP else {}))
        # парапеты со статуями
        for x in (x0 - 1, x1 + 1):
            for yy in range(1, y + 1):
                w.put(x, yy, z, w.pick(ASHLAR))
            for yy in range(y + 1, TOP + 3):
                w.rem(x, yy, z)
            if z % 4 == 0:
                w.put(x, y + 1, z, QB)
                w.put(x, y + 2, z, BRONZE)
                w.put(x, y + 3, z, "minecraft:lantern", hanging=False, waterlogged=False) if z % 8 == 0 else w.put(x, y + 3, z, BRONZE2)
        z -= 1
        if z % 2 == 0:
            y += 1
    # площадка перед Пропилеями
    w.fill(26, TOP, 38, 37, TOP, 45, MARBLE)
    w.fill(26, TOP + 1, 38, 37, TOP + 3, 45, "minecraft:air")
    # Пропилеи: центральный проход с 6 колоннами и два крыла
    r = doric_temple(w, 27, 38, 36, 44, TOP - 3, spacing=3, col_h=7, axis="z", front="south", cella=False, roof=True,
                     pal=dict(roof_stairs=Q_STAIRS, roof_full=MARBLE, roof_slab=Q_SLAB, triglyph="minecraft:blue_terracotta", metope="minecraft:red_terracotta"))
    # убираем крепидому Пропилей на уровне плато (она внутри площадки) — фактически ступени начинаются на TOP
    for wing in ((20, 40, 25, 44), (38, 40, 43, 44)):
        wx0, wz0, wx1, wz1 = wing
        w.fill(wx0, TOP + 1, wz0, wx1, TOP + 6, wz1, MARBLE)
        w.fill(wx0 + 1, TOP + 1, wz0 + 1, wx1 - 1, TOP + 5, wz1 - 1, "minecraft:air")
        for x in range(wx0, wx1 + 1, 2):
            for y in range(TOP + 1, TOP + 6):
                w.put(x, y, wz1, QP if 0 < (y - TOP) < 5 else MARBLE, **({"axis": "y"} if 0 < (y - TOP) < 5 else {}))
            w.rem(x + 1, TOP + 1, wz1) if x + 1 < wx1 else None
            w.rem(x + 1, TOP + 2, wz1) if x + 1 < wx1 else None
            w.rem(x + 1, TOP + 3, wz1) if x + 1 < wx1 else None
        low_gable_roof(w, wx0 - 1, wz0 - 1, wx1 + 1, wz1 + 1, TOP + 7, Q_STAIRS, MARBLE, axis="x", slab=Q_SLAB)
        w.fill(wx0 + 1, TOP + 1, wz0 + 1, wx1 - 1, TOP + 1, wz1 - 1, "minecraft:red_carpet") if False else None
    # табличка у подножия лестницы
    w.put(25, 1, 62, QB)
    name_plate(w, 25, 2, 62, ["Парфенон", "Акрополь", "Чудо света", ""])


# ---------------------------------------------------------------- Парфенон и статуи
def parthenon():
    # стилобат 8 колонн (x: 22 блока = 7 пролётов * 3 +1) x 17 колонн (z: 48 = 16*3) — вдоль оси x
    # в 64 блока не влезает 17 колонн по x с холмом, берём 8 x 15 (шаг 3): 22 x 43
    X0, X1 = 10, 52          # 42 = 14 пролётов -> 15 колонн
    Z0, Z1 = 6, 27           # 21 = 7 пролётов -> 8 колонн
    r = doric_temple(w, X0, Z0, X1, Z1, TOP - 1, spacing=3, col_h=10, axis="x", front="east", cella=True)
    cx0, cz0, cx1, cz1 = r["cella"]
    iy = r["interior_y"]
    # интерьер: пол, два ряда внутренних колонн, бассейн, статуя Афины Парфенос (у западной стены наоса)
    w.fill_pick(cx0 + 1, iy - 1, cz0 + 1, cx1 - 1, iy - 1, cz1 - 1, [("minecraft:polished_diorite", 3), ("minecraft:smooth_quartz", 2), ("minecraft:quartz_bricks", 1)])
    for x in range(cx0 + 3, cx1 - 3, 3):
        for z in (cz0 + 2, cz1 - 2):
            column(w, x, z, iy, r["col_top"] - 1, QP, base=MARBLE2, cap=QC, axis="y")
    # отражающий бассейн перед статуей
    w.fill(cx0 + 9, iy - 1, cz0 + 5, cx1 - 4, iy - 1, cz1 - 5, "minecraft:water", level=0)
    for (x, z) in w.ring(cx0 + 8, cz0 + 4, cx1 - 3, cz1 - 4):
        w.put(x, iy - 1, z, MARBLE2)
    # статуя Афины: ~9 блоков, лицом на восток (к входу)
    sx, sz = cx0 + 5, (cz0 + cz1) // 2
    w.fill(sx - 1, iy, sz - 2, sx + 1, iy, sz + 2, "minecraft:polished_blackstone")       # пьедестал
    w.fill(sx - 1, iy + 1, sz - 1, sx + 1, iy + 1, sz + 1, GOLD)
    w.fill(sx, iy + 2, sz - 1, sx, iy + 5, sz + 1, GOLD)                                    # пеплос
    w.fill(sx, iy + 6, sz, sx, iy + 7, sz, IVORY)                                           # лицо/шея
    w.put(sx, iy + 8, sz, GOLD); w.put(sx, iy + 9, sz, GOLD)                                # шлем
    w.put(sx, iy + 10, sz, "minecraft:red_wool")                                           # гребень
    w.put(sx - 1, iy + 8, sz, GOLD); w.put(sx + 1, iy + 8, sz, GOLD)
    w.fill(sx, iy + 3, sz + 2, sx, iy + 6, sz + 2, GOLD)                                   # правая рука с Никой
    w.put(sx, iy + 7, sz + 2, IVORY); w.put(sx, iy + 8, sz + 2, "minecraft:white_wool")
    w.fill(sx, iy + 3, sz - 2, sx, iy + 6, sz - 2, GOLD)                                   # левая рука со щитом
    for (dy, dz) in ((2, -3), (3, -3), (4, -3), (5, -3), (3, -4), (4, -4)):
        w.put(sx, iy + dy, sz + dz, "minecraft:lapis_block" if (dy + dz) % 2 else GOLD)
    for y in range(iy, iy + 12):
        w.put(sx + 1, y, sz - 2, "minecraft:end_rod", facing="up") if y > iy + 1 else None   # копьё
    # лампы внутри
    for x in range(cx0 + 3, cx1 - 2, 6):
        for z in (cz0 + 1, cz1 - 1):
            w.put(x, r["col_top"] - 2, z, "minecraft:lantern", hanging=True, waterlogged=False)
    # раскрашенный фриз по целле (ионический фриз Панафиней)
    for (x, z) in w.ring(cx0, cz0, cx1, cz1):
        if w.side_of(x, z, cx0, cz0, cx1, cz1):
            w.put(x, r["col_top"] - 1, z, "minecraft:red_terracotta" if (x + z) % 4 else "minecraft:blue_terracotta")
    return r


def promachos():
    """Бронзовая Афина Промахос — на площади между Пропилеями и Парфеноном."""
    x, z = 45, 33
    w.fill(x - 1, TOP + 1, z - 1, x + 1, TOP + 2, z + 1, "minecraft:polished_blackstone")
    w.fill(x, TOP + 3, z, x, TOP + 7, z, BRONZE)
    w.put(x, TOP + 8, z, BRONZE2); w.put(x, TOP + 9, z, BRONZE)
    w.put(x, TOP + 10, z, GOLD)
    w.fill(x + 1, TOP + 5, z, x + 1, TOP + 7, z, BRONZE)
    for y in range(TOP + 3, TOP + 14):
        w.put(x + 1, y, z + 1, "minecraft:end_rod", facing="up") if y > TOP + 4 else None
    w.fill(x - 1, TOP + 5, z, x - 1, TOP + 6, z, BRONZE)
    w.put(x - 2, TOP + 5, z, BRONZE2); w.put(x - 2, TOP + 6, z, BRONZE2)


def altar_and_erechtheion():
    # алтарь Афины — восточнее Парфенона
    ax, az = 56, 16
    w.fill(ax - 1, TOP + 1, az - 1, ax + 1, TOP + 1, az + 1, QB)
    w.put(ax, TOP + 2, az, "minecraft:campfire", facing="south", lit=True, signal_fire=False, waterlogged=False)
    # Эрехтейон — малый ионический храм на северо-западе с портиком кариатид
    X0, Z0, X1, Z1 = 8, 31, 19, 39
    w.fill(X0, TOP + 1, Z0, X1, TOP + 1, Z1, MARBLE)
    for y in range(TOP + 2, TOP + 8):
        for (x, z) in w.ring(X0 + 1, Z0 + 1, X1 - 1, Z1 - 1):
            w.put(x, y, z, QB if y in (TOP + 2, TOP + 7) else MARBLE)
    # портик кариатид с южной стороны
    for x in range(X0 + 2, X1 - 1, 2):
        w.put(x, TOP + 2, Z1, MARBLE2)
        w.put(x, TOP + 3, Z1, IVORY); w.put(x, TOP + 4, Z1, IVORY)
        w.put(x, TOP + 5, Z1, "minecraft:white_concrete"); w.put(x, TOP + 6, Z1, IVORY)
        w.put(x, TOP + 7, Z1, QC)
    w.fill(X0 + 1, TOP + 8, Z0, X1 - 1, TOP + 8, Z1, MARBLE)
    low_gable_roof(w, X0, Z0, X1, Z1, TOP + 9, Q_STAIRS, MARBLE, axis="x", slab=Q_SLAB)
    for x in (X0 + 4, X0 + 8):
        w.rem(x, TOP + 3, Z1 - 1); w.rem(x, TOP + 4, Z1 - 1)
    w.put((X0 + X1) // 2, TOP + 3, (Z0 + Z1) // 2, "minecraft:lantern", hanging=False, waterlogged=False)
    # священная олива у Эрехтейона
    tree(w, 22, TOP + 1, 36, "minecraft:dark_oak_log", "minecraft:azalea_leaves", h=4, r=2)


def theatre():
    """Одеон на юго-восточном склоне: полукруглые ряды-ступени, орхестра, скена."""
    cx, cz = 51.5, 58.5
    for r_i, rad in enumerate((11.5, 10.0, 8.5, 7.0, 5.5, 4.0)):
        y = 8 - r_i
        for (x, z) in disc(cx, cz, rad, rad - 1.5):
            if z < cz - 0.5 and 40 <= x < SX and z >= 46:
                for yy in range(1, y):
                    w.put(x, yy, z, w.pick(ASHLAR))
                for yy in range(y, TOP + 1):
                    w.rem(x, yy, z)
                w.put(x, y, z, "minecraft:smooth_sandstone_slab", type="top", waterlogged=False) if (x + z) % 2 else w.put(x, y, z, w.pick(ASHLAR))
    for (x, z) in disc(cx, cz, 4.0):
        if 40 <= x < SX and 46 <= z < SZ:
            for yy in range(1, TOP + 1):
                w.rem(x, yy, z)
            w.put(x, 1, z, "minecraft:polished_andesite")
    # скена (сцена) — стенка с колоннами
    w.fill(46, 1, 61, 57, 1, 62, "minecraft:smooth_sandstone")
    for x in range(46, 58, 3):
        column(w, x, 2, 62, 5, QP, base=MARBLE2, cap=QC, axis="y")
    w.fill(45, 6, 62, 58, 6, 62, "minecraft:smooth_sandstone_slab", type="bottom", waterlogged=False)


def grove_and_grotto():
    """Юго-западный склон: оливковая роща, дорожка, грот-святилище с источником."""
    for (x, z) in ((4, 58), (9, 61), (14, 57), (6, 52), (12, 50), (18, 60), (20, 54), (3, 46)):
        y = surface_y(w, x, z, TOP + 1)
        if y <= TOP:
            tree(w, x, y, z, "minecraft:dark_oak_log", "minecraft:azalea_leaves", h=3 + (x + z) % 2, r=2)
    for (x, z) in ((2, 40), (60, 40), (61, 8), (2, 6), (60, 48)):
        y = surface_y(w, x, z, TOP + 1)
        tree(w, x, y, z, "minecraft:spruce_log", "minecraft:spruce_leaves", h=7 + (x * 3 + z) % 3, r=1, shape="cone")
    # грот с источником в юго-западном утёсе
    gx, gz = 10, 47
    for x in range(gx - 2, gx + 3):
        for z in range(gz - 1, gz + 3):
            for y in range(4, 8):
                if abs(x - gx) + max(0, z - gz) < 4:
                    w.rem(x, y, z)
    w.fill(gx - 1, 4, gz - 1, gx + 1, 4, gz, "minecraft:water", level=0)
    w.put(gx, 5, gz - 1, "minecraft:sea_lantern")
    w.put(gx, 7, gz, "minecraft:soul_lantern", hanging=True, waterlogged=False)
    for (x, z) in ((gx - 2, gz + 2), (gx + 2, gz + 2)):
        column(w, x, z, 4, 7, QP, base=MARBLE2, cap=QC, axis="y")
    # тропинка от подножия к гроту
    for i, (x, z) in enumerate(((13, 62), (13, 59), (12, 56), (11, 53), (10, 50))):
        y = surface_y(w, x, z, TOP + 1) - 1
        w.put(x, y, z, "minecraft:gravel"); w.put(x + 1, y, z, "minecraft:gravel")


def plateau_details():
    # мощение площади между Пропилеями и Парфеноном, статуи-вотивы на пьедесталах, треножники
    for x in range(20, 44):
        for z in range(29, 38):
            if w.get(x, TOP, z) is not None and w.get(x, TOP + 1, z) is None:
                w.put(x, TOP, z, w.pick([("minecraft:smooth_quartz", 2), ("minecraft:polished_andesite", 3), ("minecraft:smooth_stone", 2)]))
    for (x, z) in ((24, 30), (30, 30), (36, 30), (54, 30), (56, 8), (8, 8), (8, 24), (56, 24)):
        if w.get(x, TOP + 1, z) is None and hill_height(x, z) >= TOP:
            w.put(x, TOP + 1, z, QB)
            w.put(x, TOP + 2, z, BRONZE if (x + z) % 2 else MARBLE2)
            w.put(x, TOP + 3, z, BRONZE2 if (x + z) % 2 else IVORY)
    for (x, z) in ((22, 44), (41, 44), (14, 28), (50, 28)):
        if hill_height(x, z) >= TOP:
            w.put(x, TOP + 1, z, "minecraft:polished_blackstone_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
            w.put(x, TOP + 2, z, "minecraft:campfire", facing="south", lit=True, signal_fire=False, waterlogged=False)


def build():
    terrain()
    grand_stairs()
    parthenon()
    promachos()
    altar_and_erechtheion()
    theatre()
    grove_and_grotto()
    plateau_details()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
