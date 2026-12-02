# -*- coding: utf-8 -*-
"""
Чудо света «Замок Нойшванштайн» (w_neuschwanstein), 64x60x64.

Замок на вытянутом скальном гребне над ущельем Пёллат. План — как у настоящего: с востока красный
надвратный корпус с двумя башнями, нижний двор, вдоль северной стороны — Рыцарский дом, вдоль южной —
Кемената, верхний двор, на западе — пятиэтажный белый Палас с квадратной лестничной башней (58 блоков)
и круглой башней. Через ущелье с водопадом и горной речкой перекинут мост Мариенбрюкке — с него
игрок (фасад при z=63) видит замок целиком. Склоны в еловом лесу.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import (column, tree, lamp_post, name_plate, report, out_dir, cone, gable_roof, hip_roof, disc,
                       heightfield, surface_y)  # noqa: E402

NAME = "w_neuschwanstein"
SX, SY, SZ = 64, 60, 64
w = World(SX, SY, SZ, NAME, seed=606)

WHITE = [("minecraft:white_concrete", 6), ("minecraft:smooth_quartz", 3), ("minecraft:calcite", 1)]
TRIM = "minecraft:quartz_bricks"
TRIM2 = "minecraft:chiseled_quartz_block"
W_STAIRS = "minecraft:smooth_quartz_stairs"
W_SLAB = "minecraft:smooth_quartz_slab"
RED = [("minecraft:bricks", 7), ("minecraft:red_terracotta", 1)]
RED_STAIRS = "minecraft:brick_stairs"
ROOF = "minecraft:deepslate_tiles"
ROOF_ALT = "minecraft:polished_deepslate"
ROOF_STAIRS = "minecraft:deepslate_tile_stairs"
ROOF_SLAB = "minecraft:deepslate_tile_slab"
GLASS = "minecraft:light_blue_stained_glass_pane"
GLASS_D = "minecraft:blue_stained_glass_pane"
GOLD = "minecraft:gold_block"
FLOOR = "minecraft:dark_oak_planks"
ROCK = [("minecraft:stone", 6), ("minecraft:andesite", 5), ("minecraft:tuff", 2), ("minecraft:cobblestone", 2), ("minecraft:gravel", 1)]
ROCK_TOP = [("minecraft:stone", 3), ("minecraft:andesite", 2), ("minecraft:mossy_cobblestone", 1), ("minecraft:grass_block", 3), ("minecraft:podzol", 1)]
FOREST = [("minecraft:grass_block", 5), ("minecraft:podzol", 3), ("minecraft:moss_block", 1), ("minecraft:coarse_dirt", 1)]
COBBLE = [("minecraft:stone_bricks", 4), ("minecraft:cobblestone", 2), ("minecraft:mossy_stone_bricks", 1), ("minecraft:andesite", 1)]

RIDGE = 14           # высота гребня (двор замка)
GORGE_Z0, GORGE_Z1 = 43, 57


# ---------------------------------------------------------------- рельеф
def h_ridge(x, z):
    """Гребень: плато y=RIDGE в полосе z 15..38, скругление по краям x; к северу пологий склон, к югу обрыв в ущелье."""
    # продольный профиль: концы гребня ниже
    endfall = max(0, 4 - x) + max(0, x - 59)
    top = RIDGE - endfall
    if 15 <= z <= 38:
        return top
    if z < 15:
        return max(3, int(round(top - (15 - z) * 0.75)))
    # южный обрыв: резкое падение к ущелью
    if z < GORGE_Z0:
        return max(2, int(round(top - (z - 38) * 2.6)))
    if z <= GORGE_Z1:
        return 1
    # южный холм (опора моста)
    return min(7, 1 + (z - GORGE_Z1) * 1.4)


def hfn(x, z):
    n = ((x * 7 + z * 13) % 3) - 1
    h = h_ridge(x, z)
    if 15 <= z <= 38:
        return h
    return max(1, int(round(h + n * 0.4)))


def top_block(x, z, h):
    if h >= RIDGE - 1 and 15 <= z <= 38:
        return w.pick(COBBLE) if 4 <= x <= 59 else w.pick(ROCK_TOP)
    if h <= 2 and GORGE_Z0 <= z <= GORGE_Z1:
        return w.pick([("minecraft:gravel", 3), ("minecraft:cobblestone", 2), ("minecraft:stone", 1)])
    if z > 38 and z < GORGE_Z0:
        return w.pick(ROCK)
    return w.pick(FOREST if z < 12 or z > GORGE_Z1 else ROCK_TOP)


def body_block(x, z, y, h):
    return w.pick(ROCK)


def terrain():
    heightfield(w, hfn, top_block, body_block, y_base=1)
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, FOREST)
    # речка Пёллат по дну ущелья, водопад с западного края гребня
    for x in range(SX):
        for z in range(48, 53):
            w.put(x, 1, z, "minecraft:water", level=0)
            w.rem(x, 2, z)
    for z in range(46, 55):
        w.put(0, 1, z, "minecraft:water", level=0) if z < 48 or z > 52 else None
    # водопад: с уступа гребня (x=1..2, z=39..42) вниз в реку
    for z in range(39, 48):
        h = hfn(1, z)
        for y in range(2, h + 2):
            w.put(1, y, z, "minecraft:water", level=0)
            w.put(2, y, z, "minecraft:water", level=0)
    w.fill(1, RIDGE - 1, 36, 2, RIDGE, 38, "minecraft:water", level=0)
    # лес на склонах
    for (x, z) in ((2, 3), (8, 6), (15, 3), (24, 5), (33, 3), (42, 6), (51, 3), (58, 6), (61, 11), (4, 10), (28, 9), (46, 10),
                   (5, 60), (12, 62), (20, 59), (44, 60), (52, 62), (60, 59), (8, 56), (56, 56), (3, 45), (61, 45), (62, 20), (1, 22)):
        y = surface_y(w, x, z, RIDGE + 2)
        if y <= RIDGE + 1:
            tree(w, x, y, z, "minecraft:spruce_log", "minecraft:spruce_leaves", h=6 + (x * 5 + z) % 5, r=2, shape="cone")
    for x in range(SX):
        for z in range(SZ):
            y = surface_y(w, x, z, RIDGE + 1)
            below = w.get(x, y - 1, z)
            if below and below[0] in ("minecraft:grass_block", "minecraft:podzol") and w.get(x, y, z) is None and (x * 3 + z * 7) % 5 == 0:
                w.put(x, y, z, w.pick([("minecraft:fern", 3), ("minecraft:short_grass", 3), ("minecraft:large_fern", 1)]) if True else None)


def bridge():
    """Мариенбрюкке: висячий мост через ущелье к южному холму, с него — тропа к воротам."""
    bx0, bx1 = 30, 32
    for z in range(38, 60):
        w.fill(bx0, RIDGE - 1, z, bx1, RIDGE - 1, z, "minecraft:dark_oak_planks")
        for x in (bx0 - 1, bx1 + 1):
            w.put(x, RIDGE - 1, z, "minecraft:iron_block" if z % 5 == 0 else "minecraft:dark_oak_slab", **({} if z % 5 == 0 else {"type": "top", "waterlogged": False}))
            w.put(x, RIDGE, z, "minecraft:iron_bars")
            if z % 5 == 0:
                w.put(x, RIDGE + 1, z, "minecraft:lantern", hanging=False, waterlogged=False)
        # убрать скалу над мостом (обрыв прорезан)
        for x in range(bx0 - 1, bx1 + 2):
            for y in range(RIDGE, RIDGE + 4):
                if w.get(x, y, z) and w.get(x, y, z)[0] in [b for b, _ in ROCK] + [b for b, _ in ROCK_TOP]:
                    w.rem(x, y, z)
    # южная опора: каменный пилон на холме
    for z in (58, 59):
        for x in range(bx0 - 1, bx1 + 2):
            for y in range(1, RIDGE - 1):
                w.put(x, y, z, w.pick(COBBLE))
    # северный конец: лестница на гребень (мост ниже плато на 1)
    for x in range(bx0, bx1 + 1):
        w.put(x, RIDGE, 38, "minecraft:stone_brick_stairs", facing="north", half="bottom", waterlogged=False)
    # ступени с южного холма на пилон и тропа к краю шаблона
    for i, z in enumerate(range(60, 64)):
        y = RIDGE - 2 - i * 3
        for x in range(bx0 - 1, bx1 + 2):
            for yy in range(1, max(1, y)):
                w.put(x, yy, z, w.pick(COBBLE))
            for yy in range(max(1, y), RIDGE + 2):
                w.rem(x, yy, z)
            if y >= 1:
                w.put(x, y, z, "minecraft:stone_brick_stairs", facing="north", half="bottom", waterlogged=False)
    w.put(27, 2, 61, "minecraft:stone_bricks")
    name_plate(w, 27, 3, 61, ["Замок", "Нойшванштайн", "Чудо света", ""])


# ---------------------------------------------------------------- здания
def stone_block(x0, z0, x1, z1, y0, y1, pal, trim, floor_h=4, win_every=3, glass=GLASS, arched=True, hollow=True):
    """Корпус: стены с угловыми пилястрами и поэтажными тягами, арочные окна, перекрытия."""
    for y in range(y0, y1 + 1):
        for (x, z) in w.ring(x0, z0, x1, z1):
            corner = w.side_of(x, z, x0, z0, x1, z1) is None
            band = (y - y0) % floor_h == 0 or y == y1
            w.put(x, y, z, trim if (corner or band) else w.pick(pal))
    f = y0 + 1
    while f + 2 <= y1 - 1:
        for (x, z) in w.ring(x0, z0, x1, z1):
            s = w.side_of(x, z, x0, z0, x1, z1)
            if s is None:
                continue
            t = (x - x0) if s in ("N", "S") else (z - z0)
            L = (x1 - x0) if s in ("N", "S") else (z1 - z0)
            if t % win_every == win_every // 2 and 0 < t < L:
                w.put(x, f, z, glass); w.put(x, f + 1, z, glass)
                if arched and f + 2 < y1:
                    w.put(x, f + 2, z, W_STAIRS if trim == TRIM else RED_STAIRS, facing={"N": "south", "S": "north", "W": "east", "E": "west"}[s], half="top", waterlogged=False)
        if hollow:
            w.fill(x0 + 1, f - 1, z0 + 1, x1 - 1, f - 1, z1 - 1, FLOOR)
        f += floor_h
    if hollow:
        w.fill(x0 + 1, y0, z0 + 1, x1 - 1, y0, z1 - 1, FLOOR)
        w.fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, "minecraft:air")
        f = y0 + 1
        while f + 2 <= y1 - 1:
            w.fill(x0 + 1, f - 1, z0 + 1, x1 - 1, f - 1, z1 - 1, FLOOR)
            f += floor_h


def round_tower(cx, cz, r, y0, y1, roof_h, pal=WHITE, trim=TRIM, band=5):
    for y in range(y0, y1 + 1):
        for (x, z) in disc(cx, cz, r, r - 1.1):
            b = y in (y0, y1) or (y - y0) % band == 0
            w.put(x, y, z, trim if b else w.pick(pal))
        if (y - y0) % band in (2, 3) and y > y0 + 1:
            for (x, z) in disc(cx, cz, r, r - 1.1):
                if abs(x + 0.5 - cx) < 0.6 or abs(z + 0.5 - cz) < 0.6:
                    w.put(x, y, z, GLASS)
    for (x, z) in disc(cx, cz, r - 1.1):
        w.put(x, y0, z, FLOOR)
        for y in range(y0 + 1, y1):
            w.rem(x, y, z)
        w.put(x, y1, z, FLOOR)
    for (x, z) in disc(cx, cz, r + 0.6, r - 0.4):
        if (x + z) % 2 == 0:
            w.put(x, y1 + 1, z, trim)
        else:
            w.put(x, y1 + 1, z, ROOF_SLAB, type="bottom", waterlogged=False)
    top = cone(w, cx, cz, y1 + 1, r + 0.6, roof_h, ROOF, alt=ROOF_ALT)
    w.put(int(cx), top + 1, int(cz), GOLD)
    w.put(int(cx), top + 2, int(cz), "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    return top


def gable_with_pediments(x0, z0, x1, z1, y0, axis, pal, trim):
    """Двускатная крыша + закрытые фронтоны + люкарны."""
    top = gable_roof(w, x0 - 1, z0 - 1, x1 + 1, z1 + 1, y0, ROOF_STAIRS, ROOF, axis=axis, slab=ROOF_SLAB)
    if axis == "x":
        for xx in (x0, x1):
            for z in range(z0, z1 + 1):
                i = min(z - z0 + 1, z1 - z + 1)
                for y in range(y0, y0 + i):
                    if w.get(xx, y, z) is None or w.get(xx, y, z)[0].endswith("_stairs"):
                        w.put(xx, y, z, trim if (z in (z0, z1) or y == y0) else (GLASS if (y - y0) % 3 == 1 and (z - z0) % 3 == 1 else w.pick(pal)))
    else:
        for zz in (z0, z1):
            for x in range(x0, x1 + 1):
                i = min(x - x0 + 1, x1 - x + 1)
                for y in range(y0, y0 + i):
                    if w.get(x, y, zz) is None or w.get(x, y, zz)[0].endswith("_stairs"):
                        w.put(x, y, zz, trim if (x in (x0, x1) or y == y0) else (GLASS if (y - y0) % 3 == 1 and (x - x0) % 3 == 1 else w.pick(pal)))
    return top


def palas():
    X0, Z0, X1, Z1 = 5, 17, 23, 35
    Y0, Y1 = RIDGE + 1, RIDGE + 21          # 5 этажей по 4
    stone_block(X0, Z0, X1, Z1, Y0, Y1, WHITE, TRIM, floor_h=4)
    # аркада-балкон западного фасада (знаменитый балкон Зала певцов)
    for y in range(Y1 - 5, Y1):
        for z in range(Z0 + 2, Z1 - 1):
            w.put(X0 - 1, y, z, w.pick(WHITE) if (z - Z0) % 3 == 2 or y == Y1 - 5 else "minecraft:air")
            if y == Y1 - 5:
                w.put(X0 - 1, y, z, TRIM)
            if y == Y1 - 1 and (z - Z0) % 3 != 2:
                w.put(X0 - 1, y, z, W_STAIRS, facing="east", half="top", waterlogged=False)
        w.put(X0 - 1, y, Z0 + 1, TRIM); w.put(X0 - 1, y, Z1 - 1, TRIM)
    w.fill(X0 - 2, Y1 - 6, Z0 + 1, X0 - 1, Y1 - 6, Z1 - 1, W_SLAB, type="top", waterlogged=False)
    for z in range(Z0 + 3, Z1 - 1, 3):
        w.rem(X0, Y1 - 4, z); w.rem(X0, Y1 - 3, z)
        w.put(X0, Y1 - 4, z, GLASS); w.put(X0, Y1 - 3, z, GLASS)
    # эркеры на южном фасаде (к мосту)
    for bx in (X0 + 5, X0 + 12):
        for y in range(Y0 + 4, Y1 - 2):
            for xx in (bx - 1, bx, bx + 1):
                w.put(xx, y, Z1 + 1, GLASS if ((y - Y0) % 4 in (1, 2) and xx == bx) else (TRIM if (y - Y0) % 4 == 0 else w.pick(WHITE)))
        w.fill(bx - 1, Y0 + 3, Z1 + 1, bx + 1, Y0 + 3, Z1 + 1, W_STAIRS, facing="north", half="top", waterlogged=False)
        cone(w, bx + 0.5, Z1 + 1.5, Y1 - 2, 2.0, 4, ROOF, alt=ROOF_ALT)
    # высокая крыша вдоль x + фронтоны + люкарны + коньковые башенки
    r_top = gable_with_pediments(X0, Z0, X1, Z1, Y1 + 1, "x", WHITE, TRIM)
    for x in range(X0 + 3, X1 - 2, 5):
        for zz in (Z0 + 1, Z1 - 1):
            w.put(x, Y1 + 2, zz, TRIM); w.put(x, Y1 + 3, zz, GLASS)
            w.put(x, Y1 + 4, zz, ROOF_SLAB, type="bottom", waterlogged=False)
    for x in (X0 + 2, X1 - 2):
        w.fill(x, r_top - 1, (Z0 + Z1) // 2, x, r_top + 2, (Z0 + Z1) // 2 + 1, TRIM)
        cone(w, x + 0.5, (Z0 + Z1) // 2 + 1.0, r_top + 3, 1.6, 4, ROOF, alt=ROOF_ALT)
    w.fill(X0 + 4, r_top + 1, (Z0 + Z1) // 2, X1 - 4, r_top + 1, (Z0 + Z1) // 2 + 1, GOLD) if False else None
    # квадратная лестничная башня (северо-восточный угол Паласа) — самая высокая
    TX0, TZ0 = X1 - 3, Z0 - 2
    stone_block(TX0, TZ0, TX0 + 3, TZ0 + 3, Y0, RIDGE + 34, WHITE, TRIM, floor_h=5, win_every=2, hollow=False)
    for y in range(Y0 + 1, RIDGE + 34):
        w.rem(TX0 + 1, y, TZ0 + 1); w.rem(TX0 + 2, y, TZ0 + 2)
        w.put(TX0 + 1, y, TZ0 + 1, "minecraft:ladder", facing="south", waterlogged=False)
    for (x, z) in w.ring(TX0 - 1, TZ0 - 1, TX0 + 4, TZ0 + 4):
        w.put(x, RIDGE + 34, z, TRIM); w.put(x, RIDGE + 35, z, TRIM2 if (x + z) % 2 else ROOF_SLAB, **({} if (x + z) % 2 else {"type": "bottom", "waterlogged": False}))
    for k in range(9):
        yy = RIDGE + 36 + k
        rr = 3.2 - k * 0.32
        for (x, z) in disc(TX0 + 2.0, TZ0 + 2.0, max(0.7, rr)):
            w.put(x, yy, z, ROOF if (x + z) % 2 else ROOF_ALT)
    w.put(TX0 + 1, RIDGE + 45, TZ0 + 1, GOLD); w.put(TX0 + 1, RIDGE + 46, TZ0 + 1, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    # круглая башня (юго-восточный угол Паласа)
    round_tower(X1 - 0.5, Z1 + 0.5, 3.0, Y0, RIDGE + 26, 7)
    # угловые башенки-эркеры на западных углах
    round_tower(X0 + 0.5, Z0 + 0.5, 2.0, Y1 - 8, Y1 + 2, 5, band=4)
    round_tower(X0 + 0.5, Z1 + 0.5, 2.0, Y1 - 8, Y1 + 2, 5, band=4)
    # интерьер: тронный зал (4-5 этаж) и Зал певцов (верх)
    ty = Y0 + 12
    w.fill(X0 + 2, ty + 4, Z0 + 2, X1 - 2, ty + 4, Z1 - 2, "minecraft:air")
    w.fill(X0 + 1, ty, Z0 + 1, X1 - 1, ty, Z1 - 1, "minecraft:polished_diorite")
    w.fill(X0 + 2, ty + 1, (Z0 + Z1) // 2, X1 - 2, ty + 1, (Z0 + Z1) // 2, "minecraft:red_carpet")
    for x in range(X0 + 3, X1 - 2, 4):
        for zz in (Z0 + 2, Z1 - 2):
            column(w, x, zz, ty + 1, ty + 7, "minecraft:quartz_pillar", base="minecraft:lapis_block", cap=GOLD, axis="y")
    w.fill(X0 + 2, ty + 1, (Z0 + Z1) // 2 - 1, X0 + 2, ty + 1, (Z0 + Z1) // 2 + 1, GOLD)
    w.put(X0 + 2, ty + 2, (Z0 + Z1) // 2, "minecraft:dark_oak_stairs", facing="west", half="bottom", waterlogged=False)
    w.fill(X0 + 1, ty + 2, (Z0 + Z1) // 2 - 2, X0 + 1, ty + 6, (Z0 + Z1) // 2 + 2, "minecraft:blue_wool")
    w.fill(X0 + 1, ty + 7, (Z0 + Z1) // 2 - 2, X0 + 1, ty + 7, (Z0 + Z1) // 2 + 2, GOLD)
    for x in range(X0 + 5, X1 - 3, 6):
        for zz in ((Z0 + Z1) // 2 - 3, (Z0 + Z1) // 2, (Z0 + Z1) // 2 + 3):
            w.put(x, ty + 8, zz, "minecraft:lantern", hanging=True, waterlogged=False)
    # рыцарский зал на 1 этаже: столы, факелы
    for x in range(X0 + 3, X1 - 3, 5):
        w.put(x, Y0 + 1, (Z0 + Z1) // 2, "minecraft:dark_oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
        w.put(x, Y0 + 2, (Z0 + Z1) // 2, "minecraft:dark_oak_pressure_plate", powered=False)
        w.put(x, Y0 + 3, Z0 + 1, "minecraft:wall_torch", facing="south"); w.put(x, Y0 + 3, Z1 - 1, "minecraft:wall_torch", facing="north")
    # вход в Палас из верхнего двора
    for zz in (25, 26):
        w.rem(X1, Y0 + 1, zz); w.rem(X1, Y0 + 2, zz)
        w.door(X1, Y0 + 1, zz, "east", block="minecraft:dark_oak_door", hinge="left" if zz == 25 else "right")
    w.put(X1, Y0 + 3, 25, GOLD); w.put(X1, Y0 + 3, 26, GOLD)


def side_wings():
    """Рыцарский дом (север) и Кемената (юг) — вдоль дворов."""
    for (z0, z1, name) in ((15, 20, "knights"), (32, 37, "kemenate")):
        X0, X1 = 27, 47
        Y0, Y1 = RIDGE + 1, RIDGE + 12
        stone_block(X0, z0, X1, z1, Y0, Y1, WHITE, TRIM, floor_h=4)
        gable_with_pediments(X0, z0, X1, z1, Y1 + 1, "x", WHITE, TRIM)
        # аркада первого этажа со стороны двора
        zc = z1 if name == "knights" else z0
        for x in range(X0 + 2, X1 - 1, 3):
            w.rem(x, Y0 + 1, zc); w.rem(x, Y0 + 2, zc)
            w.put(x, Y0 + 3, zc, W_STAIRS, facing="north" if name == "knights" else "south", half="top", waterlogged=False)
        # угловые башенки
        round_tower(X1 + 0.5, (z0 if name == "knights" else z1) + 0.5, 2.0, Y0, Y1 + 3, 5, band=4)
        # интерьер: спальни/оружейная
        for x in range(X0 + 3, X1 - 2, 4):
            w.put(x, Y0 + 1, (z0 + z1) // 2, "minecraft:red_bed" if name == "knights" else "minecraft:armor_stand" if False else "minecraft:anvil", **({"facing": "west", "part": "foot", "occupied": False} if name == "knights" else {"facing": "west"}))
            w.put(x + 1, Y0 + 1, (z0 + z1) // 2, "minecraft:red_bed", facing="west", part="head", occupied=False) if name == "knights" else None
            w.put(x, Y0 + 3, (z0 + z1) // 2, "minecraft:lantern", hanging=True, waterlogged=False)


def gatehouse():
    """Красный надвратный корпус с двумя башнями (восток) и проездной аркой."""
    X0, Z0, X1, Z1 = 50, 20, 58, 32
    Y0, Y1 = RIDGE + 1, RIDGE + 12
    stone_block(X0, Z0, X1, Z1, Y0, Y1, RED, TRIM, floor_h=4)
    hip_roof(w, X0 - 1, Z0 - 1, X1 + 1, Z1 + 1, Y1 + 1, ROOF_STAIRS, ROOF, ridge_slab=ROOF_SLAB)
    # проездная арка сквозь корпус по оси двора (z 25..26)
    for x in range(X0, X1 + 1):
        for z in (25, 26):
            for y in range(Y0, Y0 + 5):
                w.rem(x, y, z)
        w.put(x, Y0 + 4, 24, W_STAIRS, facing="south", half="top", waterlogged=False)
        w.put(x, Y0 + 4, 27, W_STAIRS, facing="north", half="top", waterlogged=False)
        w.fill(x, Y0, 25, x, Y0, 26, "minecraft:stone_bricks")
    w.fill(X0 + 1, Y0 + 5, 24, X1 - 1, Y0 + 5, 27, FLOOR)
    # решётка-портикул на восточном входе
    for z in (25, 26):
        w.put(X1, Y0 + 3, z, "minecraft:iron_bars")
    # герб над воротами
    w.fill(X1 + 1, Y0 + 6, 24, X1 + 1, Y0 + 8, 27, "minecraft:blue_concrete")
    w.put(X1 + 1, Y0 + 7, 25, GOLD); w.put(X1 + 1, Y0 + 7, 26, GOLD)
    w.put(X1 + 1, Y0 + 8, 25, "minecraft:white_concrete"); w.put(X1 + 1, Y0 + 6, 26, "minecraft:white_concrete")
    # две башни с шатрами
    for cz in (Z0 - 0.5, Z1 + 1.5):
        round_tower(X1 + 0.5, cz, 2.5, Y0, RIDGE + 17, 6, pal=RED, trim=TRIM, band=4)
    # флаги
    for z in (22, 30):
        w.banner(X1 + 1, Y1 - 1, z, "east", "blue" if z < 26 else "white")
    # дорога от ворот к восточному краю шаблона (спуск)
    for x in range(X1 + 1, SX):
        h = hfn(x, 25)
        for z in (24, 25, 26, 27):
            for y in range(1, h + 1):
                w.put(x, y, z, "minecraft:stone_bricks" if y == h else "minecraft:cobblestone")
            for y in range(h + 1, RIDGE + 3):
                w.rem(x, y, z)


def courtyards():
    # верхний двор (между Паласом и крыльями) и нижний (перед воротами)
    for (x0, x1) in ((24, 49),):
        for x in range(x0, x1 + 1):
            for z in range(21, 32):
                if w.get(x, RIDGE + 1, z) is None:
                    w.put(x, RIDGE, z, w.pick(COBBLE))
    # фонтан-колодец во верхнем дворе, фонари
    w.fill(36, RIDGE + 1, 25, 38, RIDGE + 1, 27, "minecraft:stone_bricks")
    w.fill(37, RIDGE + 1, 26, 37, RIDGE + 1, 26, "minecraft:water", level=0)
    w.put(37, RIDGE + 2, 26, "minecraft:stone_brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    w.put(37, RIDGE + 3, 26, "minecraft:water", level=0)
    for (x, z) in ((30, 23), (30, 29), (44, 23), (44, 29)):
        lamp_post(w, x, RIDGE + 1, z, post="minecraft:cobblestone_wall")
    # балюстрада по южной кромке гребня (над обрывом), с видом на мост
    for x in range(4, 60):
        if w.get(x, RIDGE + 1, 38) is None and hfn(x, 38) >= RIDGE:
            w.put(x, RIDGE + 1, 38, "minecraft:stone_brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False) if x % 2 == 0 else None
    # тропа вдоль южной кромки от моста к воротам
    for x in range(30, 60):
        w.put(x, RIDGE, 39, w.pick(COBBLE)) if hfn(x, 39) >= RIDGE - 2 else None
        for y in range(RIDGE + 1, RIDGE + 3):
            w.rem(x, y, 39)


def build():
    terrain()
    palas()
    side_wings()
    gatehouse()
    courtyards()
    bridge()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
