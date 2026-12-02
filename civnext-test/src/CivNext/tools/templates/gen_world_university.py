# -*- coding: utf-8 -*-
"""
Чудо света «Всемирный университет» (w_world_university), 64x32x64.

Университетский кампус в духе классицизма: главный корпус с портиком, часами и медным куполом,
два длинных крыла (библиотека и лаборатории) с черепичными крышами, внутренний двор-квадрат
с фонтаном, аллеями и оградой с воротами на юг (фасад при z=63).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import (column, tree, lamp_post, name_plate, plaza, report, out_dir, fountain, dome, gable_roof,
                       hedge, arch_opening, disc)  # noqa: E402

NAME = "w_world_university"
SX, SY, SZ = 64, 32, 64
w = World(SX, SY, SZ, NAME, seed=404)

BRICK = [("minecraft:bricks", 12), ("minecraft:terracotta", 1)]
TRIM = "minecraft:smooth_quartz"
TRIM_B = "minecraft:quartz_bricks"
QP, QC = "minecraft:quartz_pillar", "minecraft:chiseled_quartz_block"
Q_SLAB, Q_STAIRS = "minecraft:smooth_quartz_slab", "minecraft:smooth_quartz_stairs"
ROOF = "minecraft:deepslate_tiles"
ROOF_STAIRS = "minecraft:deepslate_tile_stairs"
ROOF_SLAB = "minecraft:deepslate_tile_slab"
COPPER = "minecraft:waxed_oxidized_copper"
COPPER_CUT = "minecraft:waxed_oxidized_cut_copper"
GLASS = "minecraft:glass_pane"
FLOOR = "minecraft:oak_planks"
LAWN = [("minecraft:grass_block", 9), ("minecraft:moss_block", 1)]
PATH = [("minecraft:gravel", 4), ("minecraft:smooth_stone", 2), ("minecraft:andesite", 1)]
GOLD = "minecraft:gold_block"


def brick_block(x0, z0, x1, z1, y0, floors, floor_h=4, windows="arched"):
    """Кирпичный корпус: стены с кварцевыми углами, ряды окон, межэтажные перекрытия."""
    y1 = y0 + floors * floor_h
    for y in range(y0, y1 + 1):
        for (x, z) in w.ring(x0, z0, x1, z1):
            s = w.side_of(x, z, x0, z0, x1, z1)
            corner = s is None or (x in (x0, x1) and z in (z0 + 1, z1 - 1)) or (z in (z0, z1) and x in (x0 + 1, x1 - 1))
            if corner or y in (y0, y1) or (y - y0) % floor_h == 0:
                w.put(x, y, z, TRIM_B if corner else TRIM)
            else:
                w.put(x, y, z, w.pick(BRICK))
    # окна: через 3 блока, высотой 2 (+ арочная перемычка)
    for f in range(floors):
        base = y0 + f * floor_h + 1
        for (x, z) in w.ring(x0, z0, x1, z1):
            s = w.side_of(x, z, x0, z0, x1, z1)
            if s is None:
                continue
            t = x if s in ("N", "S") else z
            if (t - (x0 if s in ("N", "S") else z0)) % 3 == 2 and t not in (x0 + 1, x1 - 1, z0 + 1, z1 - 1):
                w.put(x, base, z, GLASS)
                w.put(x, base + 1, z, GLASS)
                w.put(x, base + 2, z, TRIM)
                w.put(x, base - 1, z, Q_SLAB, type="top", waterlogged=False) if False else None
    # перекрытия
    for f in range(1, floors):
        w.fill(x0 + 1, y0 + f * floor_h, z0 + 1, x1 - 1, y0 + f * floor_h, z1 - 1, FLOOR)
    w.fill(x0 + 1, y0, z0 + 1, x1 - 1, y0, z1 - 1, FLOOR)
    return y1


def grounds():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, LAWN)
    for (x, z) in w.ring(0, 0, SX - 1, SZ - 1):
        w.put(x, 0, z, "minecraft:stone_bricks")
    # главная аллея и кольцо вокруг двора
    w.fill_pick(29, 0, 31, 34, 0, SZ - 1, PATH)
    for (x, z) in w.ring(21, 32, 42, 57) + w.ring(22, 33, 41, 56):
        w.put(x, 0, z, w.pick(PATH))
    # ограда кампуса с юга: столбы и решётка, ворота
    for x in range(1, SX - 1):
        if 27 <= x <= 36:
            continue
        if x % 6 == 1:
            w.fill(x, 1, 62, x, 2, 62, "minecraft:stone_bricks")
            w.put(x, 3, 62, Q_SLAB, type="bottom", waterlogged=False)
        else:
            w.put(x, 1, 62, "minecraft:iron_bars")
            w.put(x, 2, 62, "minecraft:iron_bars")
    for x in (26, 37):
        w.fill(x, 1, 62, x, 4, 62, TRIM_B)
        w.put(x, 5, 62, GOLD)
        w.put(x, 6, 62, "minecraft:lantern", hanging=False, waterlogged=False)
    w.fill(27, 5, 62, 36, 5, 62, "minecraft:iron_bars")
    # фонтан и скамьи во дворе
    fountain(w, 31.5, 45.5, 0, 3.6, "minecraft:polished_andesite", "minecraft:smooth_quartz")
    for (x, z) in ((25, 40), (38, 40), (25, 51), (38, 51)):
        w.put(x, 1, z, "minecraft:oak_stairs", facing="south" if z < 45 else "north", half="bottom", waterlogged=False)
        w.put(x + 1, 1, z, "minecraft:oak_stairs", facing="south" if z < 45 else "north", half="bottom", waterlogged=False)
    for (x, z) in ((23, 36), (40, 36), (23, 55), (40, 55), (10, 58), (53, 58)):
        lamp_post(w, x, 1, z, post="minecraft:polished_blackstone_wall")
    # деревья
    for (x, z) in ((3, 50), (3, 58), (60, 50), (60, 58), (10, 50), (53, 50), (3, 4), (60, 4), (14, 3), (49, 3)):
        tree(w, x, 1, z, "minecraft:oak_log", "minecraft:oak_leaves", h=4 + (x + z) % 2, r=2)
    # живая изгородь вдоль крыльев
    hedge(w, 6, 47, 19, 58, 1, "minecraft:azalea_leaves")
    hedge(w, 44, 47, 57, 58, 1, "minecraft:azalea_leaves")
    w.fill(7, 1, 48, 18, 1, 57, "minecraft:air"); w.fill(45, 1, 48, 56, 1, 57, "minecraft:air")
    for (x0, z0) in ((7, 48), (45, 48)):
        for x in range(x0, x0 + 12):
            for z in range(z0, z0 + 10):
                if (x * 3 + z * 5) % 4 == 0:
                    w.put(x, 1, z, w.pick([("minecraft:poppy", 2), ("minecraft:cornflower", 2), ("minecraft:oxeye_daisy", 2), ("minecraft:short_grass", 4)]))


def main_hall():
    X0, Z0, X1, Z1 = 20, 8, 43, 30
    top = brick_block(X0, Z0, X1, Z1, 1, 3)          # 3 этажа, крыша на y=13
    # портик с юга: 6 колонн, антаблемент, фронтон с часами
    for x in range(22, 42, 4):
        column(w, x, Z1 + 3, 1, 8, QP, base=TRIM, cap=QC, axis="y")
    w.fill(X0 + 1, 9, Z1 + 1, X1 - 1, 9, Z1 + 4, TRIM)
    w.fill(X0, 10, Z1, X1, 10, Z1 + 5, Q_SLAB, type="bottom", waterlogged=False)
    w.fill_pick(X0 + 1, 0, Z1 + 1, X1 - 1, 0, Z1 + 4, [("minecraft:smooth_quartz", 5), ("minecraft:polished_andesite", 1)])
    # фронтон (треугольник) над портиком
    for i in range(0, 12):
        xa, xb = X0 + 1 + i, X1 - 1 - i
        if xa > xb:
            break
        yy = 10 + i // 2
        for x in range(xa, xb + 1):
            w.put(x, yy, Z1 + 4, TRIM if x in (xa, xb) else w.pick(BRICK))
        if i % 2 == 0:
            w.put(xa - 1, yy, Z1 + 4, Q_STAIRS, facing="east", half="bottom", waterlogged=False)
            w.put(xb + 1, yy, Z1 + 4, Q_STAIRS, facing="west", half="bottom", waterlogged=False)
    # часы на фронтоне
    for (x, y) in disc(31.5, 12.5, 2.6):
        w.put(x, y, Z1 + 5, "minecraft:white_concrete")
    for (x, y) in disc(31.5, 12.5, 2.6, 1.9):
        w.put(x, y, Z1 + 5, "minecraft:black_concrete")
    w.put(31, 12, Z1 + 5, GOLD); w.put(31, 13, Z1 + 5, GOLD); w.put(32, 12, Z1 + 5, GOLD)
    # парадные двери
    for x in range(30, 34):
        for y in range(1, 5):
            w.rem(x, y, Z1)
    w.fill(29, 1, Z1, 29, 5, Z1, QC); w.fill(34, 1, Z1, 34, 5, Z1, QC); w.fill(29, 5, Z1, 34, 5, Z1, QC)
    for x in range(30, 34):
        w.door(x, 1, Z1, "south", block="minecraft:dark_oak_door", hinge="left" if x % 2 == 0 else "right")
    # крыша главного корпуса: низкая вальма + барабан и медный купол
    w.fill(X0, top, Z0, X1, top, Z1, ROOF)
    for (x, z) in w.ring(X0 - 1, Z0 - 1, X1 + 1, Z1 + 1):
        s = w.side_of(x, z, X0 - 1, Z0 - 1, X1 + 1, Z1 + 1)
        if s:
            w.put(x, top, z, ROOF_STAIRS, facing={"N": "south", "S": "north", "W": "east", "E": "west"}[s], half="bottom", waterlogged=False)
    for (x, z) in w.ring(X0 + 1, Z0 + 1, X1 - 1, Z1 - 1):
        s = w.side_of(x, z, X0 + 1, Z0 + 1, X1 - 1, Z1 - 1)
        if s:
            w.put(x, top + 1, z, ROOF_STAIRS, facing={"N": "north", "S": "south", "W": "west", "E": "east"}[s], half="bottom", waterlogged=False)
    w.fill(X0 + 2, top + 1, Z0 + 2, X1 - 2, top + 1, Z1 - 2, ROOF)
    cx, cz = 31.5, 19.5
    drum_y0 = top + 2
    for y in range(drum_y0, drum_y0 + 4):
        for i, (x, z) in enumerate(disc(cx, cz, 7.2, 6.2)):
            w.put(x, y, z, TRIM if (y == drum_y0 or y == drum_y0 + 3 or (x + z) % 3 == 0) else GLASS)
    for (x, z) in disc(cx, cz, 7.8, 7.0):
        w.put(x, drum_y0 + 3, z, Q_SLAB, type="top", waterlogged=False)
    d_top = dome(w, cx, cz, drum_y0 + 4, 7.4, COPPER, alt=COPPER_CUT, rise=0.85)
    w.fill(31, d_top + 1, 19, 32, d_top + 2, 20, TRIM)
    w.fill(31, d_top + 3, 19, 32, d_top + 3, 20, GOLD)
    w.put(31, d_top + 4, 19, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    # интерьер: актовый зал с амфитеатром на 1 этаже, кафедра; выше — аудитории
    w.fill(X0 + 1, 1, Z0 + 1, X1 - 1, 1, Z1 - 1, "minecraft:air")
    w.fill(X0 + 1, 0, Z0 + 1, X1 - 1, 0, Z1 - 1, "minecraft:oak_planks")
    for k in range(4):
        zz = Z0 + 3 + k * 2
        for x in range(X0 + 3, X1 - 2):
            w.put(x, 1 + k, zz, "minecraft:dark_oak_stairs", facing="south", half="bottom", waterlogged=False)
            w.put(x, 1 + k, zz + 1, "minecraft:dark_oak_planks")
        w.fill(X0 + 3, 1, zz, X1 - 3, k, zz + 1, "minecraft:dark_oak_planks") if k > 0 else None
    w.fill(29, 1, Z1 - 5, 34, 1, Z1 - 4, "minecraft:polished_blackstone")
    w.put(31, 2, Z1 - 5, "minecraft:lectern", facing="south", has_book=False, powered=False)
    w.put(32, 2, Z1 - 5, "minecraft:lectern", facing="south", has_book=False, powered=False)
    for (x, z) in ((23, 14), (40, 14), (23, 26), (40, 26)):
        w.put(x, 4, z, "minecraft:lantern", hanging=True, waterlogged=False)
    # лестничные шахты в углах главного корпуса
    for (x, z) in ((X0 + 2, Z0 + 2), (X1 - 2, Z0 + 2)):
        for y in range(1, top):
            w.rem(x, y, z)
            w.put(x, y, z, "minecraft:ladder", facing="south", waterlogged=False)
        w.rem(x, top, z)
        w.put(x, top, z, "minecraft:oak_trapdoor", facing="south", half="bottom", open=True, powered=False, waterlogged=False)
    # библиотечные стеллажи на 2 и 3 этажах вдоль стен
    for f in (5, 9):
        for (x, z) in w.ring(X0 + 1, Z0 + 1, X1 - 1, Z1 - 1):
            if w.get(x, f + 1, z) is None and (x + z) % 3 != 0:
                w.put(x, f + 1, z, "minecraft:bookshelf")
                w.put(x, f + 2, z, "minecraft:chiseled_bookshelf" if (x + z) % 2 else "minecraft:bookshelf",
                      **({"facing": "south", "slot_0_occupied": True, "slot_1_occupied": False, "slot_2_occupied": True,
                          "slot_3_occupied": False, "slot_4_occupied": True, "slot_5_occupied": False} if (x + z) % 2 else {}))


def wing(x0, x1, kind):
    Z0, Z1 = 8, 46
    top = brick_block(x0, Z0, x1, Z1, 1, 2)   # 2 этажа, крыша на y=9
    # двускатная крыша вдоль z с торцевыми фронтонами
    r_top = gable_roof(w, x0 - 1, Z0 - 1, x1 + 1, Z1 + 1, top, ROOF_STAIRS, ROOF, axis="z", slab=ROOF_SLAB)
    for zz in (Z0, Z1):
        for i in range(0, (x1 - x0) // 2 + 1):
            for y in range(top, top + i + 1):
                if x0 + i <= x1 - i:
                    w.put(x0 + i, y, zz, TRIM if (i == 0 or y == top) else w.pick(BRICK))
                    w.put(x1 - i, y, zz, TRIM if (i == 0 or y == top) else w.pick(BRICK))
        for x in range(x0 + 1, x1):
            i = min(x - x0, x1 - x)
            for y in range(top, top + i):
                if w.get(x, y, zz) is None:
                    w.put(x, y, zz, w.pick(BRICK))
    # окошки-люкарны и трубы
    cx = (x0 + x1) // 2
    for z in range(Z0 + 6, Z1 - 4, 10):
        w.put(cx, r_top - 1, z, "minecraft:brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
        w.put(cx, r_top, z, "minecraft:brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    # вход в крыло со двора
    door_x = x1 if kind == "library" else x0
    for zz in (Z1 - 6, Z1 - 5):
        w.rem(door_x, 1, zz); w.rem(door_x, 2, zz)
        w.door(door_x, 1, zz, "west" if kind == "library" else "east", block="minecraft:dark_oak_door", hinge="left" if zz == Z1 - 6 else "right")
    # интерьер
    if kind == "library":
        for y in (1, 5):
            for z in range(Z0 + 2, Z1 - 1, 2):
                for xx in (x0 + 2, x0 + 3, x1 - 3, x1 - 2):
                    if xx + 1 < x1 - 1:
                        w.fill(xx, y + 1, z, xx, y + 3, z, "minecraft:bookshelf")
            for z in range(Z0 + 4, Z1 - 3, 8):
                w.put((x0 + x1) // 2, y + 1, z, "minecraft:lectern", facing="south", has_book=False, powered=False)
                w.put((x0 + x1) // 2, y + 3, z + 2, "minecraft:lantern", hanging=True, waterlogged=False)
    else:
        for y in (1, 5):
            for z in range(Z0 + 3, Z1 - 2, 4):
                w.put(x0 + 2, y + 1, z, "minecraft:brewing_stand", has_bottle_0=True, has_bottle_1=False, has_bottle_2=True)
                w.put(x0 + 3, y + 1, z, "minecraft:cauldron")
                w.put(x1 - 2, y + 1, z, "minecraft:crafting_table")
                w.put(x1 - 3, y + 1, z, "minecraft:smithing_table" if z % 2 else "minecraft:cartography_table")
                w.put((x0 + x1) // 2, y + 3, z, "minecraft:lantern", hanging=True, waterlogged=False)
    # лестница в крыле
    lx = x0 + 1 if kind == "library" else x1 - 1
    for y in range(1, top):
        w.rem(lx, y, Z0 + 1)
        w.put(lx, y, Z0 + 1, "minecraft:ladder", facing="south", waterlogged=False)
    # переход в главный корпус на уровне 2 этажа (крытая галерея)
    gx0, gx1 = (x1 + 1, 19) if kind == "library" else (44, x0 - 1)
    if gx1 >= gx0:
        w.fill(gx0, 5, 12, gx1, 5, 15, FLOOR)
        w.fill(gx0, 9, 12, gx1, 9, 15, ROOF_SLAB, type="bottom", waterlogged=False)
        for x in range(gx0, gx1 + 1):
            for zz in (12, 15):
                w.put(x, 6, zz, TRIM); w.put(x, 7, zz, GLASS); w.put(x, 8, zz, TRIM)


def build():
    grounds()
    main_hall()
    wing(6, 19, "library")
    wing(44, 57, "labs")
    # флаги на портике и табличка
    for x in (24, 39):
        w.fill(x, 10, 35, x, 13, 35, "minecraft:iron_bars")
        w.banner(x + (1 if x < 32 else -1), 13, 35, "east" if x < 32 else "west", "blue" if x < 32 else "yellow")
    name_plate(w, 27, 1, 60, ["Всемирный", "университет", "Чудо света", ""])


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
