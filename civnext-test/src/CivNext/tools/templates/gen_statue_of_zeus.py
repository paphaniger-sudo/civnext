# -*- coding: utf-8 -*-
"""
Чудо света «Статуя Зевса» (w_statue_of_zeus), 64x34x64 — святилище Альтис в Олимпии.

Храм Зевса (дорический периптер 6x13, колонны 14 блоков) с открытым фронтом и световым проёмом в кровле;
внутри — сидящий Зевс из золота и слоновой кости (17 блоков), голова выходит в проём крыши.
Вокруг — священная роща: Великий алтарь Зевса (пепельный конус с огнём), стоа, ряд сокровищниц,
круглый Филиппейон, Пелопион, аркада входа на стадион, дорога процессий с бронзовыми статуями.
Фасад (ворота Альтиса) при z=63.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import (column, tree, name_plate, report, out_dir, disc, doric_temple, low_gable_roof, cone,
                       lamp_post, fountain)  # noqa: E402

NAME = "w_statue_of_zeus"
SX, SY, SZ = 64, 34, 64
w = World(SX, SY, SZ, NAME, seed=202)

MARBLE, MARBLE2, QB = "minecraft:smooth_quartz", "minecraft:quartz_block", "minecraft:quartz_bricks"
QP, QC = "minecraft:quartz_pillar", "minecraft:chiseled_quartz_block"
Q_STAIRS, Q_SLAB = "minecraft:smooth_quartz_stairs", "minecraft:smooth_quartz_slab"
LIME = [("minecraft:smooth_sandstone", 4), ("minecraft:sandstone", 3), ("minecraft:cut_sandstone", 2), ("minecraft:chiseled_sandstone", 1)]
LIME_STAIRS, LIME_SLAB = "minecraft:smooth_sandstone_stairs", "minecraft:smooth_sandstone_slab"
GOLD = "minecraft:gold_block"
IVORY = "minecraft:bone_block"
IVORY2 = "minecraft:white_concrete"
EBONY = "minecraft:polished_blackstone"
BRONZE, BRONZE2 = "minecraft:waxed_exposed_copper", "minecraft:waxed_weathered_copper"
LAWN = [("minecraft:grass_block", 8), ("minecraft:moss_block", 1), ("minecraft:coarse_dirt", 1)]
PATH = [("minecraft:smooth_sandstone", 3), ("minecraft:sandstone", 2), ("minecraft:gravel", 2), ("minecraft:polished_andesite", 1)]
WALL = [("minecraft:stone_bricks", 5), ("minecraft:mossy_stone_bricks", 2), ("minecraft:cracked_stone_bricks", 1)]

TX0, TZ0, TX1, TZ1 = 24, 8, 39, 44      # стилобат храма: 15 x 36 → 6 x 13 колонн (шаг 3)


def grounds():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, LAWN)
    # ограда Альтиса с воротами на юге
    for (x, z) in w.ring(1, 1, SX - 2, SZ - 2):
        if 27 <= x <= 36 and z == SZ - 2:
            continue
        w.put(x, 1, z, w.pick(WALL))
        if (x + z) % 4 == 0:
            w.put(x, 2, z, "minecraft:stone_brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    # пилоны ворот с бронзовыми орлами
    for x in (26, 37):
        w.fill(x, 1, SZ - 3, x, 5, SZ - 2, w.pick(LIME))
        w.put(x, 6, SZ - 2, BRONZE); w.put(x, 7, SZ - 2, GOLD)
    # дорога процессий
    w.fill_pick(28, 0, 45, 35, 0, SZ - 1, PATH)
    for z in range(48, SZ - 3, 4):
        for x in (26, 37):
            w.put(x, 1, z, QB); w.put(x, 2, z, BRONZE); w.put(x, 3, z, BRONZE2)      # Заны — бронзовые статуи
            w.put(x, 4, z, GOLD) if z % 8 == 0 else None
    # мощёная площадь перед храмом
    w.fill_pick(TX0 - 3, 0, TZ1 + 1, TX1 + 3, 0, TZ1 + 6, PATH)
    # роща: платаны и оливы
    for (x, z) in ((6, 12), (10, 20), (6, 30), (12, 40), (8, 52), (16, 58), (48, 58), (56, 52), (54, 18), (50, 8), (18, 8), (46, 40)):
        tree(w, x, 1, z, "minecraft:oak_log", "minecraft:oak_leaves", h=5 + (x * 3 + z) % 3, r=2)
    for (x, z) in ((14, 26), (20, 50), (44, 50), (52, 30)):
        tree(w, x, 1, z, "minecraft:dark_oak_log", "minecraft:azalea_leaves", h=3, r=2)
    for (x, z) in ((3, 3), (60, 3), (3, 60), (60, 60)):
        tree(w, x, 1, z, "minecraft:spruce_log", "minecraft:spruce_leaves", h=8, r=1, shape="cone")
    for x in range(2, SX - 2):
        for z in range(2, SZ - 2):
            if w.get(x, 1, z) is None and w.get(x, 0, z)[0] == "minecraft:grass_block" and (x * 5 + z * 11) % 7 == 0:
                w.put(x, 1, z, w.pick([("minecraft:short_grass", 5), ("minecraft:poppy", 1), ("minecraft:oxeye_daisy", 1)]))
    # треножники-светильники вдоль дороги
    for z in (46, 54, 60):
        for x in (24, 39):
            lamp_post(w, x, 1, z, post="minecraft:polished_blackstone_wall", lamp="minecraft:lantern")
    w.put(25, 1, 61, QB)
    name_plate(w, 25, 2, 61, ["Статуя Зевса", "Олимпия", "Чудо света", ""])


def temple():
    r = doric_temple(w, TX0, TZ0, TX1, TZ1, 0, spacing=3, col_h=14, axis="z", front="south", cella=True, cella_front_open=True,
                     skylight=(TX0 + 4, TZ0 + 4, TX1 - 4, TZ0 + 14),
                     pal=dict(roof_stairs=LIME_STAIRS, roof_full="minecraft:smooth_sandstone", roof_slab=LIME_SLAB,
                              floor=[("minecraft:polished_diorite", 3), ("minecraft:smooth_quartz", 2), ("minecraft:polished_andesite", 1)]))
    cx0, cz0, cx1, cz1 = r["cella"]
    iy = r["interior_y"]
    top = r["col_top"]
    # интерьер: чёрный пол-бассейн с маслом перед статуей, двухъярусные колоннады по бокам
    w.fill(cx0 + 1, iy - 1, cz0 + 9, cx1 - 1, iy - 1, cz1 - 1, "minecraft:polished_blackstone")
    w.fill(cx0 + 2, iy - 1, cz0 + 11, cx1 - 2, iy - 1, cz1 - 3, "minecraft:water", level=0)
    for z in range(cz0 + 2, cz1 - 1, 3):
        for x in (cx0 + 1, cx1 - 1):
            column(w, x, z, iy, iy + 6, QP, base=MARBLE2, cap=QC, axis="y")
            column(w, x, z, iy + 8, top - 1, QP, base=MARBLE2, cap=QC, axis="y")
    w.fill(cx0 + 1, iy + 7, cz0 + 1, cx1 - 1, iy + 7, cz1 - 1, MARBLE2)
    w.fill(cx0 + 2, iy + 7, cz0 + 1, cx1 - 2, iy + 7, cz1 - 1, "minecraft:air")
    for z in range(cz0 + 2, cz1 - 1, 3):
        for x in (cx0 + 1, cx1 - 1):
            w.put(x, iy + 7, z, MARBLE2)
    # красная дорожка и лампы
    w.fill((cx0 + cx1) // 2, iy, cz0 + 9, (cx0 + cx1) // 2 + 1, iy, cz1 + 1, "minecraft:red_carpet")
    for z in range(cz0 + 3, cz1, 4):
        for x in (cx0 + 2, cx1 - 2):
            w.put(x, top - 2, z, "minecraft:lantern", hanging=True, waterlogged=False)
    zeus(cx0, cz0, cx1, cz1, iy, top)
    return r


def zeus(cx0, cz0, cx1, cz1, iy, top):
    """Сидящий Зевс: трон из чёрного дерева и золота у северной стены наоса, лицом на юг."""
    mx = (cx0 + cx1) // 2          # центр по x (статуя шириной 5: mx-2..mx+2)
    zb = cz0 + 2                   # спинка трона
    # подиум
    w.fill(mx - 4, iy, zb - 1, mx + 4, iy, zb + 7, EBONY)
    w.fill(mx - 4, iy + 1, zb - 1, mx + 4, iy + 1, zb + 7, "minecraft:polished_blackstone_bricks")
    w.fill(mx - 3, iy + 1, zb + 8, mx + 3, iy + 1, zb + 8, "minecraft:polished_blackstone_stairs", facing="north", half="bottom", waterlogged=False)
    # трон: сиденье, подлокотники со сфинксами, спинка до потолка
    w.fill(mx - 3, iy + 2, zb, mx + 3, iy + 4, zb + 4, EBONY)
    for y in range(iy + 2, iy + 13):
        w.fill(mx - 3, y, zb - 1, mx + 3, y, zb, EBONY if y % 3 else GOLD)
    w.fill(mx - 3, iy + 13, zb - 1, mx + 3, iy + 13, zb, GOLD)
    for x in (mx - 4, mx + 4):
        w.fill(x, iy + 2, zb, x, iy + 6, zb + 4, EBONY)
        w.put(x, iy + 7, zb + 3, GOLD); w.put(x, iy + 7, zb + 4, GOLD); w.put(x, iy + 8, zb + 4, IVORY)     # сфинксы
        for z in range(zb, zb + 5, 2):
            w.put(x, iy + 6, z, GOLD)
    # ноги (сидит: бёдра вперёд, голени вниз)
    w.fill(mx - 2, iy + 5, zb + 1, mx + 2, iy + 6, zb + 6, GOLD)         # бёдра под гиматием
    w.fill(mx - 2, iy + 2, zb + 6, mx - 1, iy + 4, zb + 7, IVORY)        # голени
    w.fill(mx + 1, iy + 2, zb + 6, mx + 2, iy + 4, zb + 7, IVORY)
    w.fill(mx - 2, iy + 2, zb + 8, mx - 1, iy + 2, zb + 8, GOLD)         # сандалии
    w.fill(mx + 1, iy + 2, zb + 8, mx + 2, iy + 2, zb + 8, GOLD)
    # торс (слоновая кость), гиматий на левом плече (золото)
    w.fill(mx - 2, iy + 7, zb + 1, mx + 2, iy + 11, zb + 3, IVORY)
    w.fill(mx - 2, iy + 7, zb + 1, mx, iy + 9, zb + 3, GOLD)
    w.fill(mx - 2, iy + 10, zb + 1, mx - 2, iy + 11, zb + 3, GOLD)
    # плечи и руки
    w.fill(mx - 3, iy + 11, zb + 1, mx + 3, iy + 11, zb + 3, IVORY)
    w.fill(mx + 3, iy + 8, zb + 3, mx + 3, iy + 11, zb + 4, IVORY)       # правая рука — вперёд, на ней Ника
    w.fill(mx + 3, iy + 8, zb + 5, mx + 3, iy + 8, zb + 6, IVORY)
    w.put(mx + 3, iy + 9, zb + 6, IVORY2); w.put(mx + 3, iy + 10, zb + 6, GOLD); w.put(mx + 3, iy + 11, zb + 6, IVORY2)   # Ника
    w.put(mx + 4, iy + 10, zb + 6, GOLD); w.put(mx + 2, iy + 10, zb + 6, GOLD)
    w.fill(mx - 3, iy + 7, zb + 3, mx - 3, iy + 11, zb + 3, IVORY)       # левая рука со скипетром
    for y in range(iy + 5, iy + 20):
        w.put(mx - 4, y, zb + 3, "minecraft:end_rod", facing="up") if y > iy + 6 else w.put(mx - 4, y, zb + 3, GOLD)
    w.put(mx - 4, iy + 20, zb + 3, GOLD)                                  # орёл на скипетре
    w.put(mx - 5, iy + 20, zb + 3, BRONZE); w.put(mx - 3, iy + 20, zb + 3, BRONZE)
    # голова: борода, лицо, венок из олив — выходит в проём кровли
    w.fill(mx - 1, iy + 12, zb + 1, mx + 1, iy + 12, zb + 3, "minecraft:light_gray_wool")   # борода
    w.fill(mx - 1, iy + 13, zb + 1, mx + 1, iy + 15, zb + 3, IVORY)
    w.fill(mx - 1, iy + 13, zb + 3, mx + 1, iy + 13, zb + 3, "minecraft:light_gray_wool")
    w.put(mx - 1, iy + 14, zb + 3, "minecraft:black_concrete"); w.put(mx + 1, iy + 14, zb + 3, "minecraft:black_concrete")   # глаза
    w.fill(mx - 1, iy + 16, zb + 1, mx + 1, iy + 16, zb + 3, "minecraft:white_wool")        # волосы
    for (x, z) in w.ring(mx - 2, zb, mx + 2, zb + 4):
        if (x + z) % 2 == 0:
            w.put(x, iy + 16, z, GOLD)                                                        # венок
    w.put(mx, iy + 17, zb + 2, GOLD)


def great_altar():
    """Великий алтарь Зевса — конус из пепла с лестницей и вечным огнём (к северо-востоку от храма)."""
    cx, cz = 52.5, 14.5
    cone(w, cx, cz, 1, 7.5, 9, "minecraft:light_gray_concrete_powder", alt="minecraft:white_concrete_powder", solid=True)
    for (x, z) in disc(cx, cz, 8.2, 7.4):
        w.put(x, 1, z, w.pick(LIME))
    for i in range(8):
        w.put(int(cx), 2 + i, int(cz) + 7 - i, "minecraft:smooth_sandstone_stairs", facing="north", half="bottom", waterlogged=False)
        w.put(int(cx) - 1, 2 + i, int(cz) + 7 - i, "minecraft:smooth_sandstone_stairs", facing="north", half="bottom", waterlogged=False)
    w.fill(int(cx) - 1, 10, int(cz) - 1, int(cx) + 1, 10, int(cz) + 1, "minecraft:polished_blackstone")
    w.put(int(cx), 11, int(cz), "minecraft:campfire", facing="south", lit=True, signal_fire=True, waterlogged=False)
    for (dx, dz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        w.put(int(cx) + dx, 11, int(cz) + dz, "minecraft:soul_campfire", facing="south", lit=True, signal_fire=False, waterlogged=False)


def stoa():
    """Стоа Эхо — длинная колоннада вдоль восточной ограды."""
    x0, x1, z0, z1 = 56, 61, 22, 56
    w.fill_pick(x0, 1, z0, x1, 1, z1, LIME)
    for z in range(z0, z1 + 1, 3):
        column(w, x0, z, 2, 7, QP, base=MARBLE2, cap=QC, axis="y")
    for y in range(2, 8):
        for z in range(z0, z1 + 1):
            w.put(x1, y, z, w.pick(LIME) if y in (2, 7) else ("minecraft:red_terracotta" if (z % 6 == 0 and y in (4, 5)) else w.pick(LIME)))
        w.fill(x0, y, z0, x1, y, z0, w.pick(LIME)); w.fill(x0, y, z1, x1, y, z1, w.pick(LIME))
    w.fill(x0, 8, z0, x1, 8, z1, MARBLE)
    low_gable_roof(w, x0 - 1, z0 - 1, x1 + 1, z1 + 1, 9, LIME_STAIRS, "minecraft:smooth_sandstone", axis="z", slab=LIME_SLAB)
    for z in range(z0 + 3, z1, 6):
        w.put(x1 - 1, 5, z, "minecraft:lantern", hanging=True, waterlogged=False)
        w.put(x1 - 2, 2, z, "minecraft:oak_stairs", facing="west", half="bottom", waterlogged=False)


def treasuries():
    """Ряд сокровищниц полисов вдоль северной ограды."""
    for i, x0 in enumerate(range(3, 22, 6)):
        z0, z1 = 2, 6
        x1 = x0 + 4
        w.fill_pick(x0, 1, z0, x1, 1, z1, LIME)
        for y in range(2, 6):
            for (x, z) in w.ring(x0, z0, x1, z1):
                w.put(x, y, z, QB if (y in (2, 5) or w.side_of(x, z, x0, z0, x1, z1) is None) else MARBLE)
        for x in (x0 + 1, x0 + 3):
            w.rem(x, 2, z1); w.rem(x, 3, z1); w.rem(x, 4, z1)
            w.put(x, 2, z1, QP, axis="y"); w.put(x, 3, z1, QP, axis="y"); w.put(x, 4, z1, QP, axis="y")
        w.rem(x0 + 2, 2, z1); w.rem(x0 + 2, 3, z1)
        w.fill(x0, 6, z0, x1, 6, z1, MARBLE)
        low_gable_roof(w, x0 - 1, z0 - 1, x1 + 1, z1 + 1, 7, Q_STAIRS, MARBLE, axis="z", slab=Q_SLAB)
        w.put(x0 + 2, 8, z1 + 1, GOLD) if i % 2 == 0 else None
        w.put(x0 + 2, 2, z0 + 2, "minecraft:chest", facing="south", type="single", waterlogged=False)
        w.put(x0 + 2, 5, z0 + 2, "minecraft:lantern", hanging=True, waterlogged=False)
        w.put(x0 + 2, 5, z1 + 1, "minecraft:red_wall_banner" if i % 2 else "minecraft:blue_wall_banner", facing="south")


def philippeion():
    """Филиппейон — круглый храм-толос с колоннами и конической крышей (запад)."""
    cx, cz = 10.5, 32.5
    for (x, z) in disc(cx, cz, 6.5):
        w.put(x, 1, z, w.pick(LIME))
    for (x, z) in disc(cx, cz, 5.5, 4.6):
        w.put(x, 2, z, MARBLE)
    for i, (x, z) in enumerate(disc(cx, cz, 5.4, 4.7)):
        if i % 2 == 0:
            column(w, x, z, 3, 8, QP, base=MARBLE2, cap=QC, axis="y")
    for y in range(3, 9):
        for (x, z) in disc(cx, cz, 3.2, 2.3):
            w.put(x, y, z, QB if y in (3, 8) else MARBLE)
    for (x, z) in disc(cx, cz, 6.0):
        w.put(x, 9, z, MARBLE)
    cone(w, cx, cz, 10, 6.5, 5, "minecraft:smooth_sandstone", alt="minecraft:cut_sandstone", solid=True)
    w.put(int(cx), 15, int(cz), GOLD)
    for y in range(3, 6):
        w.rem(int(cx), y, int(cz) + 3); w.rem(int(cx), y, int(cz) + 2)
    w.put(int(cx), 3, int(cz), "minecraft:gold_block"); w.put(int(cx), 4, int(cz), IVORY); w.put(int(cx), 5, int(cz), GOLD)


def pelopion_and_krypte():
    # Пелопион — низкий курган Пелопа с пятиугольной оградой (юго-запад)
    cx, cz = 12.5, 50.5
    for (x, z) in disc(cx, cz, 5.5):
        w.put(x, 1, z, "minecraft:grass_block")
    for (x, z) in disc(cx, cz, 3.5):
        w.put(x, 2, z, "minecraft:moss_block")
    for (x, z) in disc(cx, cz, 1.5):
        w.put(x, 3, z, "minecraft:moss_block")
    for (x, z) in disc(cx, cz, 6.2, 5.5):
        w.put(x, 1, z, w.pick(WALL)); w.put(x, 2, z, "minecraft:stone_brick_wall", up=True, north="none", south="none", east="none", west="none", waterlogged=False)
    w.put(int(cx), 4, int(cz), "minecraft:polished_blackstone"); w.put(int(cx), 5, int(cz), BRONZE)
    # Крипта — сводчатый вход на стадион в северо-восточном углу
    for z in range(2, 10):
        for x in range(54, 61):
            for y in range(1, 6):
                if x in (54, 60) or y == 5 and x in (55, 59):
                    w.put(x, y, z, w.pick(WALL))
                elif y == 5:
                    w.put(x, y, z, "minecraft:stone_brick_slab", type="bottom", waterlogged=False) if x in (56, 58) else w.put(x, y, z, w.pick(WALL))
        w.put(55, 4, z, "minecraft:stone_brick_stairs", facing="east", half="top", waterlogged=False)
        w.put(59, 4, z, "minecraft:stone_brick_stairs", facing="west", half="top", waterlogged=False)
        w.fill(55, 6, z, 59, 6, z, w.pick(WALL))
        w.fill(56, 7, z, 58, 7, z, "minecraft:stone_brick_slab", type="bottom", waterlogged=False)
    w.fill_pick(55, 0, 2, 59, 0, 12, PATH)
    for z in (3, 7):
        w.put(57, 4, z, "minecraft:lantern", hanging=True, waterlogged=False)
    # фонтан-нимфей у дороги
    fountain(w, 46.5, 54.5, 0, 3.0, MARBLE, "minecraft:polished_andesite")


def build():
    grounds()
    temple()
    great_altar()
    stoa()
    treasuries()
    philippeion()
    pelopion_and_krypte()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
