# -*- coding: utf-8 -*-
"""
Чудо света «Всемирный банк» (w_world_bank), 64x82x64 — банковский квартал.

Неоклассический подиум-операционный зал в три этажа с гигантской колоннадой, бронзовыми дверями и
фронтоном с земным шаром; из подиума растут две стеклянные башни (78 и 56 блоков) с уступами,
золотыми поясами и стеклянным атриумом между ними, соединённые небесным мостом. Внутри — двусветный
зал с антресолью, стойки, хранилище с круглой дверью и золотом. Перед фасадом — площадь с фонтаном-глобусом,
флагами государств, аллеей берёз. Табличка банкира — в зале. Фасад при z=63.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import (column, tree, lamp_post, name_plate, report, out_dir, disc, frame_box, fountain, hedge,
                       low_gable_roof, dome)  # noqa: E402

NAME = "w_world_bank"
SX, SY, SZ = 64, 82, 64
w = World(SX, SY, SZ, NAME, seed=303)

GRANITE = [("minecraft:polished_deepslate", 5), ("minecraft:deepslate_tiles", 2), ("minecraft:polished_blackstone", 1)]
LIME = [("minecraft:smooth_quartz", 6), ("minecraft:quartz_bricks", 2), ("minecraft:quartz_block", 1)]
WHITE, QB, QP, QC = "minecraft:smooth_quartz", "minecraft:quartz_bricks", "minecraft:quartz_pillar", "minecraft:chiseled_quartz_block"
Q_STAIRS, Q_SLAB = "minecraft:smooth_quartz_stairs", "minecraft:smooth_quartz_slab"
GLASS_A = "minecraft:blue_stained_glass"
GLASS_B = "minecraft:light_blue_stained_glass"
GLASS_C = "minecraft:cyan_stained_glass"
MULLION = "minecraft:white_concrete"
SPANDREL = "minecraft:light_gray_concrete"
DARK = "minecraft:gray_concrete"
GOLD = "minecraft:gold_block"
IRON = "minecraft:iron_block"
FLOOR = [("minecraft:polished_diorite", 4), ("minecraft:smooth_quartz", 2), ("minecraft:polished_andesite", 1)]
CARPET = "minecraft:red_carpet"
PAVE = [("minecraft:smooth_stone", 4), ("minecraft:polished_andesite", 2), ("minecraft:andesite", 1), ("minecraft:light_gray_concrete", 1)]
LAWN = [("minecraft:grass_block", 8), ("minecraft:moss_block", 1)]

# подиум (зал)
HX0, HZ0, HX1, HZ1 = 4, 28, 59, 55
HY0, HY1 = 1, 13
# башни
AX0, AZ0, AX1, AZ1 = 4, 4, 27, 27     # главная башня 24x24
BX0, BZ0, BX1, BZ1 = 36, 4, 59, 27    # вторая башня 24x24
ATX0, ATX1 = 28, 35                    # атриум между башнями


def plaza():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, PAVE)
    for (x, z) in w.ring(0, 0, SX - 1, SZ - 1):
        w.put(x, 0, z, "minecraft:polished_andesite")
    # газоны по бокам площади
    w.fill_pick(1, 0, 57, 20, 0, 62, LAWN)
    w.fill_pick(43, 0, 57, 62, 0, 62, LAWN)
    for (x, z) in ((4, 60), (10, 60), (16, 60), (47, 60), (53, 60), (59, 60)):
        tree(w, x, 1, z, "minecraft:birch_log", "minecraft:birch_leaves", h=5 + (x % 3), r=2)
    hedge(w, 1, 57, 20, 62, 1, "minecraft:azalea_leaves")
    hedge(w, 43, 57, 62, 62, 1, "minecraft:azalea_leaves")
    w.fill(2, 1, 58, 19, 1, 61, "minecraft:air"); w.fill(44, 1, 58, 61, 1, 61, "minecraft:air")
    for (x, z) in ((4, 60), (10, 60), (16, 60), (47, 60), (53, 60), (59, 60)):
        tree(w, x, 1, z, "minecraft:birch_log", "minecraft:birch_leaves", h=5 + (x % 3), r=2)
    # фонтан-глобус по оси
    fountain(w, 31.5, 60.5, 0, 4.6, "minecraft:polished_deepslate", "minecraft:smooth_quartz")
    w.fill(31, 1, 60, 32, 2, 61, "minecraft:polished_blackstone")
    globe_top = dome(w, 31.5 + 0.5, 60.5 + 0.5, 3, 2.6, "minecraft:lapis_block", alt="minecraft:light_blue_concrete", solid=True)
    for (x, z) in disc(32.0, 61.0, 2.6, 1.8):
        w.put(x, 3, z, GOLD) if (x + z) % 2 == 0 else None
    w.put(31, globe_top + 1, 60, GOLD); w.put(32, globe_top + 1, 61, GOLD)
    # флагштоки государств по обеим сторонам оси
    colors = ["red", "blue", "white", "yellow", "green", "orange", "light_blue", "purple", "lime", "black"]
    for i, x in enumerate(range(22, 42, 4)):
        for k, z in enumerate((58, 62)):
            w.put(x, 1, z, "minecraft:polished_deepslate")
            for y in range(2, 9):
                w.put(x, y, z, "minecraft:iron_bars")
            w.put(x, 9, z, IRON)
            w.banner(x + 1, 8, z, "east", colors[(i * 2 + k) % len(colors)])
    # фонари, скамьи, тумбы
    for (x, z) in ((2, 30), (61, 30), (2, 45), (61, 45), (22, 56), (41, 56), (2, 56), (61, 56)):
        lamp_post(w, x, 1, z, post="minecraft:polished_blackstone_wall", lamp="minecraft:sea_lantern")
    for z in (58, 61):
        for x in (24, 39):
            w.put(x, 1, z, "minecraft:dark_oak_stairs", facing="west" if x < 30 else "east", half="bottom", waterlogged=False)
    for x in range(1, SX - 1, 3):
        w.put(x, 1, SZ - 1, "minecraft:polished_blackstone_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False) if not (26 <= x <= 37) else None
    # табличка на пьедестале у входа на площадь
    w.put(24, 1, 63, "minecraft:polished_deepslate")
    name_plate(w, 24, 2, 63, ["Всемирный банк", "Чудо света", "", ""])


def hall():
    """Подиум: гранитный цоколь, известняковые стены с пилястрами, колоннада южного фасада, фронтон."""
    # цоколь и ступени
    w.fill_pick(HX0, HY0, HZ0, HX1, HY0, HZ1, GRANITE)
    for i in range(3):
        w.fill(HX0 + 8 + i, HY0 + i, HZ1 + 4 - i, HX1 - 8 - i, HY0 + i, HZ1 + 4 - i, "minecraft:polished_deepslate")
        for x in range(HX0 + 8 + i, HX1 - 8 - i + 1):
            w.put(x, HY0 + i, HZ1 + 4 - i, "minecraft:polished_deepslate_stairs", facing="north", half="bottom", waterlogged=False)
        w.fill(HX0 + 8 + i, HY0, HZ1 + 4 - i, HX1 - 8 - i, HY0 + i - 1, HZ1 + 4 - i, "minecraft:polished_deepslate") if i > 0 else None
    w.fill(HX0 + 10, HY0 + 2, HZ1 + 1, HX1 - 10, HY0 + 2, HZ1 + 1, "minecraft:polished_deepslate")
    # стены
    for y in range(HY0 + 1, HY1 + 1):
        for (x, z) in w.ring(HX0, HZ0, HX1, HZ1):
            s = w.side_of(x, z, HX0, HZ0, HX1, HZ1)
            t = x if s in ("N", "S") else z
            pilaster = s is not None and t % 6 == 0
            band = y in (HY0 + 1, HY1, HY0 + 6)
            if s is None or pilaster or band:
                w.put(x, y, z, QB if (s is None or band) else QP, **({} if (s is None or band) else {"axis": "y"}))
            elif y in (HY0 + 3, HY0 + 4, HY0 + 8, HY0 + 9, HY0 + 10) and t % 6 == 3:
                w.put(x, y, z, "minecraft:gray_stained_glass_pane")
            else:
                w.put(x, y, z, w.pick(LIME))
    # карниз
    for (x, z) in w.ring(HX0 - 1, HZ0 - 1, HX1 + 1, HZ1 + 1):
        w.put(x, HY1, z, Q_SLAB, type="top", waterlogged=False)
        w.put(x, HY1 + 1, z, QB)
    w.fill(HX0, HY1 + 1, HZ0, HX1, HY1 + 1, HZ1, QB)
    for (x, z) in w.ring(HX0, HZ0, HX1, HZ1):
        if (x + z) % 3 == 0:
            w.put(x, HY1 + 2, z, "minecraft:quartz_pillar", axis="y")
            w.put(x, HY1 + 3, z, Q_SLAB, type="bottom", waterlogged=False) if (x + z) % 6 == 0 else None
    # южная колоннада: 8 колонн высотой 10 перед стеной, антаблемент и фронтон
    for x in range(HX0 + 10, HX1 - 9, 6):
        column(w, x, HZ1 + 3, HY0 + 3, HY1 - 1, QP, base=QC, cap=QC, axis="y")
    w.fill(HX0 + 9, HY1, HZ1 + 1, HX1 - 9, HY1, HZ1 + 4, QB)
    w.fill(HX0 + 9, HY1 + 1, HZ1 + 1, HX1 - 9, HY1 + 1, HZ1 + 4, WHITE)
    for x in range(HX0 + 9, HX1 - 8):
        w.put(x, HY1 + 1, HZ1 + 4, "minecraft:blue_terracotta" if x % 2 else "minecraft:smooth_quartz")
    top = low_gable_roof(w, HX0 + 8, HZ1 + 1, HX1 - 8, HZ1 + 5, HY1 + 2, Q_STAIRS, WHITE, axis="x", slab=Q_SLAB)
    # тимпан фронтона с земным шаром
    for x in range(HX0 + 10, HX1 - 9):
        depth = min(x - (HX0 + 8), (HX1 - 8) - x)
        for y in range(HY1 + 2, HY1 + 2 + depth // 3):
            w.put(x, y, HZ1 + 5, WHITE)
    gx = (HX0 + HX1) // 2
    for (dx, dy) in ((0, 0), (0, 1), (0, 2), (-1, 0), (1, 0), (-1, 1), (1, 1), (-1, 2), (1, 2), (0, 3), (-2, 1), (2, 1)):
        w.put(gx + dx, HY1 + 3 + dy, HZ1 + 5, "minecraft:lapis_block" if (dx + dy) % 2 else GOLD)
    w.put(gx, top + 1, HZ1 + 3, GOLD)
    # бронзовые двери (3 портала) и надпись
    for dx in (-8, 0, 8):
        x = gx + dx
        for xx in (x - 1, x, x + 1):
            for y in range(HY0 + 3, HY0 + 8):
                w.rem(xx, y, HZ1)
            w.door(xx, HY0 + 3, HZ1, "south", block="minecraft:copper_door", hinge="left" if xx < x else "right")
        w.fill(x - 2, HY0 + 3, HZ1, x - 2, HY0 + 8, HZ1, "minecraft:waxed_copper_block")
        w.fill(x + 2, HY0 + 3, HZ1, x + 2, HY0 + 8, HZ1, "minecraft:waxed_copper_block")
        w.fill(x - 2, HY0 + 8, HZ1, x + 2, HY0 + 8, HZ1, "minecraft:waxed_copper_block")
        w.put(x, HY0 + 9, HZ1, GOLD)
    for x in range(HX0 + 12, HX1 - 11, 5):
        w.put(x, HY0 + 8, HZ1 + 4, "minecraft:lantern", hanging=True, waterlogged=False)
    # стеклянный купол над операционным залом (световой фонарь)
    dcx, dcz = (HX0 + HX1) / 2 + 0.5, (HZ0 + HZ1) / 2 + 3.5
    for (x, z) in disc(dcx, dcz, 7.5, 6.4):
        w.put(x, HY1 + 2, z, QB)
        w.put(x, HY1 + 3, z, "minecraft:glass_pane" if (x + z) % 2 else QP, **({} if (x + z) % 2 else {"axis": "y"}))
    for (x, z) in disc(dcx, dcz, 7.5):
        w.rem(x, HY1, z); w.rem(x, HY1 + 1, z)
    for (x, z) in disc(dcx, dcz, 7.5, 6.4):
        w.put(x, HY1 + 1, z, QB); w.put(x, HY1, z, QB)
    d_top = dome(w, dcx, dcz, HY1 + 4, 7.5, "minecraft:light_blue_stained_glass", alt="minecraft:iron_block", rise=0.8)
    w.put(int(dcx), d_top + 1, int(dcz), GOLD)
    w.put(int(dcx), d_top + 2, int(dcz), "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
    # крышные детали подиума: парапет-тумбы и вентблоки
    for (x, z) in ((HX0 + 3, HZ0 + 3), (HX1 - 3, HZ0 + 3), (HX0 + 3, HZ1 - 3), (HX1 - 3, HZ1 - 3)):
        w.fill(x - 1, HY1 + 2, z - 1, x + 1, HY1 + 2, z + 1, "minecraft:light_gray_concrete")
        w.put(x, HY1 + 3, z, "minecraft:iron_trapdoor", facing="north", half="bottom", open=False, powered=False, waterlogged=False)


def hall_interior():
    X0, Z0, X1, Z1 = HX0 + 1, HZ0 + 1, HX1 - 1, HZ1 - 1
    w.fill_pick(X0, HY0, Z0, X1, HY0, Z1, FLOOR)
    w.fill(X0, HY0 + 1, Z0, X1, HY1 - 1, Z1, "minecraft:air")
    # потолок-кессоны
    w.fill(X0, HY1, Z0, X1, HY1, Z1, QB)
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            if x % 4 == 0 and z % 4 == 0:
                w.put(x, HY1 - 1, z, "minecraft:sea_lantern")
    # антресоль по периметру (y=HY0+6) с балюстрадой
    w.fill(X0, HY0 + 6, Z0, X1, HY0 + 6, Z1, "minecraft:dark_oak_planks")
    w.fill(X0 + 4, HY0 + 6, Z0 + 4, X1 - 4, HY0 + 6, Z1 - 4, "minecraft:air")
    for (x, z) in w.ring(X0 + 4, Z0 + 4, X1 - 4, Z1 - 4):
        w.put(x, HY0 + 7, z, "minecraft:dark_oak_fence", north=False, south=False, east=False, west=False, waterlogged=False)
    for x in range(X0 + 4, X1 - 3, 8):
        for z in (Z0 + 4, Z1 - 4):
            column(w, x, z, HY0 + 1, HY1 - 1, QP, base=QC, cap=QC, axis="y")
    for z in range(Z0 + 4, Z1 - 3, 8):
        for x in (X0 + 4, X1 - 4):
            column(w, x, z, HY0 + 1, HY1 - 1, QP, base=QC, cap=QC, axis="y")
    # красная дорожка от дверей к стойкам
    w.fill(X0 + 12, HY0 + 1, Z1 - 12, X1 - 12, HY0 + 1, Z1, CARPET)
    # стойки банкиров (полукруг)
    cx, cz = (X0 + X1) / 2 + 0.5, Z0 + 12.5
    for (x, z) in disc(cx, cz, 7.0, 6.0):
        if z > cz:
            w.put(x, HY0 + 1, z, "minecraft:dark_oak_planks")
            w.put(x, HY0 + 2, z, "minecraft:dark_oak_slab", type="bottom", waterlogged=False)
            if (x + z) % 3 == 0:
                w.put(x, HY0 + 3, z, "minecraft:lantern", hanging=False, waterlogged=False)
    w.put(int(cx), HY0 + 3, int(cz) + 6, "minecraft:lectern", facing="south", has_book=False, powered=False)
    # табличка банкира (низко, рядом с центром — сюда встаёт NPC)
    name_plate(w, int(cx), HY0 + 1, int(cz) + 8, ["Всемирный банк", "Всемирный банкир", "ПКМ по NPC", ""])
    # хранилище за стойками: круглая дверь, решётки, золото
    vx0, vz0, vx1, vz1 = X0 + 14, Z0, X1 - 14, Z0 + 8
    for y in range(HY0 + 1, HY0 + 6):
        for (x, z) in w.ring(vx0, vz0, vx1, vz1):
            if z == vz0:
                continue
            w.put(x, y, z, IRON if (y in (HY0 + 1, HY0 + 5) or w.side_of(x, z, vx0, vz0, vx1, vz1) is None) else "minecraft:iron_bars")
    for (x, y) in disc(int(cx) + 0.5, HY0 + 3.5, 2.0):
        w.put(x, y, vz1, "minecraft:polished_blackstone" if (x + y) % 2 else IRON)
    w.put(int(cx), HY0 + 3, vz1, GOLD)
    w.fill(vx0 + 1, HY0 + 1, vz0 + 1, vx1 - 1, HY0 + 1, vz1 - 1, GOLD)
    for x in range(vx0 + 2, vx1 - 1, 3):
        w.put(x, HY0 + 2, vz0 + 2, "minecraft:chest", facing="south", type="single", waterlogged=False)
        w.fill(x, HY0 + 2, vz0 + 5, x, HY0 + 3, vz0 + 5, GOLD)
    w.put(int(cx), HY0 + 4, vz0 + 4, "minecraft:sea_lantern")
    # лифтовые холлы к башням: лестницы в северных углах
    for x in (X0 + 2, X1 - 2):
        for y in range(HY0 + 1, HY1 + 2):
            w.rem(x, y, Z0 + 1)
            w.put(x, y, Z0 + 1, "minecraft:ladder", facing="south", waterlogged=False)


def tower(x0, z0, x1, z1, y0, y1, setbacks, glass, crown="spire"):
    """Стеклянная башня с уступами. setbacks: список (y, inset)."""
    cx0, cz0, cx1, cz1 = x0, z0, x1, z1
    floor_h = 4
    for y in range(y0, y1 + 1):
        for (sy, inset) in setbacks:
            if y == sy:
                # терраса на уступе
                w.fill(cx0, y, cz0, cx1, y, cz1, QB)
                for (x, z) in w.ring(cx0, cz0, cx1, cz1):
                    w.put(x, y + 1, z, "minecraft:iron_bars") if (x + z) % 2 else w.put(x, y + 1, z, GOLD)
                cx0, cz0, cx1, cz1 = x0 + inset, z0 + inset, x1 - inset, z1 - inset
                w.fill(cx0, y, cz0, cx1, y, cz1, GOLD)
        fl = (y - y0) % floor_h
        for (x, z) in w.ring(cx0, cz0, cx1, cz1):
            s = w.side_of(x, z, cx0, cz0, cx1, cz1)
            t = x if s in ("N", "S") else z
            if s is None:
                w.put(x, y, z, MULLION)
            elif fl == 0:
                w.put(x, y, z, SPANDREL if (t % 3) else MULLION)
            elif t % 3 == 0:
                w.put(x, y, z, MULLION)
            else:
                w.put(x, y, z, glass if (y // floor_h + t // 3) % 5 else GLASS_C)
        if fl == 0:
            w.fill(cx0 + 1, y, cz0 + 1, cx1 - 1, y, cz1 - 1, "minecraft:smooth_stone")   # перекрытие
            # офисы: лампы и столы через этаж
            if (y - y0) // floor_h % 2 == 0:
                for x in range(cx0 + 3, cx1 - 2, 5):
                    for z in range(cz0 + 3, cz1 - 2, 5):
                        w.put(x, y + 1, z, "minecraft:dark_oak_planks") if y + 1 < y1 else None
                        w.put(x, y + 3, z, "minecraft:lantern", hanging=True, waterlogged=False) if y + 3 < y1 else None
    # ядро (лифты): колонна лестниц
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    w.fill(mx - 1, y0, mz - 1, mx + 1, y1, mz + 1, DARK)
    for y in range(y0, y1 + 1):
        w.rem(mx, y, mz)
        w.put(mx, y, mz, "minecraft:ladder", facing="south", waterlogged=False)
        if (y - y0) % floor_h == 0:
            w.rem(mx, y, mz + 1)
    # крона
    w.fill(cx0, y1 + 1, cz0, cx1, y1 + 1, cz1, GOLD)
    frame_box(w, cx0, y1 + 1, cz0, cx1, y1 + 4, cz1, GOLD, face=None)
    for (x, z) in w.ring(cx0, cz0, cx1, cz1):
        if (x + z) % 2:
            w.put(x, y1 + 2, z, "minecraft:iron_bars"); w.put(x, y1 + 3, z, "minecraft:iron_bars")
    w.fill(cx0 + 2, y1 + 4, cz0 + 2, cx1 - 2, y1 + 4, cz1 - 2, IRON)
    if crown == "spire":
        w.fill(mx - 1, y1 + 5, mz - 1, mx + 1, y1 + 8, mz + 1, IRON)
        for y in range(y1 + 9, min(SY - 2, y1 + 22)):
            w.put(mx, y, mz, IRON if y % 3 else GOLD)
        w.put(mx, min(SY - 1, y1 + 22), mz, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
        for (x, z) in ((mx - 3, mz - 3), (mx + 3, mz - 3), (mx - 3, mz + 3), (mx + 3, mz + 3)):
            w.put(x, y1 + 5, z, "minecraft:beacon")
    else:
        # вертолётная площадка
        for (x, z) in disc(mx + 0.5, mz + 0.5, 7.0):
            w.put(x, y1 + 5, z, "minecraft:gray_concrete")
        for (x, z) in disc(mx + 0.5, mz + 0.5, 7.0, 6.2):
            w.put(x, y1 + 5, z, "minecraft:yellow_concrete")
        w.fill(mx - 2, y1 + 5, mz, mx + 2, y1 + 5, mz, "minecraft:white_concrete")
        w.fill(mx, y1 + 5, mz - 2, mx, y1 + 5, mz + 2, "minecraft:white_concrete")
        for (x, z) in disc(mx + 0.5, mz + 0.5, 7.4, 6.8):
            w.put(x, y1 + 6, z, "minecraft:redstone_lamp", lit=True) if (x + z) % 3 == 0 else None
    return (cx0, cz0, cx1, cz1)


def towers_and_atrium():
    tower(AX0, AZ0, AX1, AZ1, HY1 + 2, 74, [(40, 2), (60, 2)], GLASS_A, crown="spire")
    tower(BX0, BZ0, BX1, BZ1, HY1 + 2, 52, [(36, 2)], GLASS_B, crown="helipad")
    # башни продолжаются вниз внутрь подиума? нет — они стоят на крыше подиума над северной частью зала:
    # опоры башен в зале (колоннада каркаса) — тяжёлые колонны по периметру башен внутри зала
    for (x0, z0, x1, z1) in ((AX0, AZ0, AX1, AZ1), (BX0, BZ0, BX1, BZ1)):
        for y in range(HY0, HY1 + 2):
            for (x, z) in w.ring(x0, z0, x1, z1):
                if HZ0 <= z <= HZ1:
                    continue
                w.put(x, y, z, MULLION if y >= HY0 + 2 else w.pick(GRANITE))
            w.fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, "minecraft:air") if y > HY0 else None
        # первый уровень башен: стеклянные лобби (север) — стены с большими окнами
        for y in range(HY0 + 2, HY1 + 1):
            for (x, z) in w.ring(x0, z0, x1, z1):
                if HZ0 <= z <= HZ1:
                    continue
                s = w.side_of(x, z, x0, z0, x1, z1)
                t = x if s in ("N", "S") else z
                if s is not None and t % 3 != 0 and y not in (HY0 + 2, HY1):
                    w.put(x, y, z, "minecraft:glass")
        w.fill_pick(x0, HY0, z0, x1, HY0, z1, FLOOR)
        w.fill(x0 + 1, HY1 + 1, z0 + 1, x1 - 1, HY1 + 1, z1 - 1, "minecraft:smooth_stone")
    # атриум между башнями: стеклянный объём высотой до y=40 с арочной крышей
    for y in range(HY0, 41):
        for x in range(ATX0, ATX1 + 1):
            for z in (AZ0, AZ1):
                if HZ0 <= z <= HZ1:
                    continue
                w.put(x, y, z, MULLION if (x % 3 == 0 or y % 4 == 0 or y < HY0 + 2) else "minecraft:glass")
    for y in range(41, 45):
        k = y - 41
        for x in range(ATX0 + k, ATX1 + 1 - k):
            for z in range(AZ0, AZ1 + 1):
                if x in (ATX0 + k, ATX1 - k):
                    w.put(x, y, z, MULLION if z % 3 == 0 else "minecraft:glass")
    w.fill(ATX0 + 4, 44, AZ0, ATX1 - 4, 44, AZ1, "minecraft:glass")
    w.fill_pick(ATX0, HY0, AZ0, ATX1, HY0, AZ1, FLOOR)
    # деревья и сад в атриуме, стеклянные лифты (цепи)
    for z in range(AZ0 + 4, AZ1 - 2, 8):
        tree(w, (ATX0 + ATX1) // 2, HY0 + 1, z, "minecraft:jungle_log", "minecraft:jungle_leaves", h=6, r=2)
    for y in range(HY0 + 1, 40):
        w.put(ATX0 + 1, y, AZ0 + 2, "minecraft:iron_chain", axis="y", waterlogged=False)
        w.put(ATX1 - 1, y, AZ1 - 2, "minecraft:iron_chain", axis="y", waterlogged=False)
    # небесный мост на y=46..49 между башнями
    w.fill(ATX0 - 1, 46, 12, ATX1 + 1, 46, 17, IRON)
    for x in range(ATX0 - 1, ATX1 + 2):
        for z in (12, 17):
            w.put(x, 47, z, MULLION if x % 3 == 0 else "minecraft:glass")
            w.put(x, 48, z, MULLION if x % 3 == 0 else "minecraft:glass")
    w.fill(ATX0 - 1, 49, 12, ATX1 + 1, 49, 17, "minecraft:smooth_quartz_slab", type="bottom", waterlogged=False)
    w.fill(ATX0, 46, 13, ATX1, 46, 16, "minecraft:dark_oak_planks")
    for x in (AX1, BX0):
        for y in range(47, 49):
            for z in range(13, 17):
                w.rem(x, y, z)
    # эмблема банка на главной башне (золотая монета) со стороны площади
    ex, ey = (AX0 + AX1) // 2, 30
    for (x, y) in disc(ex + 0.5, ey + 0.5, 3.6):
        w.put(x, y, AZ1, GOLD)
    for (x, y) in disc(ex + 0.5, ey + 0.5, 2.0):
        w.put(x, y, AZ1, "minecraft:lapis_block")
    w.put(ex, ey, AZ1, GOLD); w.put(ex, ey + 1, AZ1, GOLD); w.put(ex, ey - 1, AZ1, GOLD)


def build():
    plaza()
    hall()
    hall_interior()
    towers_and_atrium()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
