# -*- coding: utf-8 -*-
"""
Шаблон здания «Мировой рынок» (world_market), 32x24x32 (footprint L).

Крытый базар: четыре угловых павильона с цветными навесами, центральный купол над торговым залом,
ряды прилавков, табличка брокера в центре (у неё встаёт NPC «Брокер»).
Ориентация north: главный вход со стороны z=31 (юг).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World, OUTWARD, INWARD  # noqa: E402

OUT = sys.argv[1] if len(sys.argv) > 1 else r"D:\tr346\civnext-test\plugins\CivNext\templates\placeholders\structures\world_market"
SX, SY, SZ = 32, 24, 32
w = World(SX, SY, SZ, "world_market", seed=7)

SAND = "minecraft:smooth_sandstone"
SAND_CUT = "minecraft:cut_sandstone"
SAND_CHISEL = "minecraft:chiseled_sandstone"
SAND_STAIRS = "minecraft:smooth_sandstone_stairs"
SAND_SLAB = "minecraft:smooth_sandstone_slab"
RED = "minecraft:red_sandstone"
RED_CUT = "minecraft:cut_red_sandstone"
RED_STAIRS = "minecraft:red_sandstone_stairs"
RED_SLAB = "minecraft:red_sandstone_slab"
TERRA = "minecraft:terracotta"
FLOOR = [("minecraft:smooth_sandstone", 6), ("minecraft:cut_sandstone", 2), ("minecraft:polished_diorite", 1)]
PATH = [("minecraft:red_sandstone", 3), ("minecraft:cut_red_sandstone", 1)]
GOLD = "minecraft:gold_block"
LAPIS = "minecraft:lapis_block"
DOME = "minecraft:light_blue_glazed_terracotta"
DOME2 = "minecraft:blue_terracotta"
DOME_STAIRS = "minecraft:prismarine_brick_stairs"
GLASS = "minecraft:light_blue_stained_glass_pane"
AWNING = ["red", "yellow", "lime", "purple", "orange", "cyan"]
DARK = "minecraft:dark_oak_planks"
LOG = "minecraft:stripped_dark_oak_log"
FENCE = "minecraft:dark_oak_fence"


def platform():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, FLOOR)
    # красная дорожка крестом
    w.fill_pick(14, 0, 0, 17, 0, SZ - 1, PATH)
    w.fill_pick(0, 0, 14, SX - 1, 0, 17, PATH)
    # бордюр
    for (x, z) in w.ring(0, 0, SX - 1, SZ - 1):
        w.put(x, 0, z, SAND_CUT)


def pavilion(x0, z0, colour):
    """Угловой павильон 9x9: каменный цоколь, колонны, цветной навес-шатёр."""
    x1, z1 = x0 + 8, z0 + 8
    w.fill(x0, 1, z0, x1, 1, z1, SAND_CUT)
    w.fill(x0 + 1, 1, z0 + 1, x1 - 1, 1, z1 - 1, RED_CUT)
    # колонны
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1), (x0 + 4, z0), (x0 + 4, z1), (x0, z0 + 4), (x1, z0 + 4)):
        w.fill(x, 2, z, x, 6, z, SAND)
        w.put(x, 7, z, SAND_CHISEL)
    # низкие стены между колоннами с окнами
    for (x, z) in w.ring(x0, z0, x1, z1):
        w.put(x, 2, z, SAND_CUT)
        if (x, z) not in ((x0, z0), (x1, z0), (x0, z1), (x1, z1), (x0 + 4, z0), (x0 + 4, z1), (x0, z0 + 4), (x1, z0 + 4)):
            w.put(x, 3, z, GLASS)
            w.put(x, 4, z, GLASS)
    # потолочная балка и навес-шатёр
    wool = f"minecraft:{colour}_wool"
    wool2 = f"minecraft:{colour}_terracotta"
    w.fill(x0, 7, z0, x1, 7, z1, wool2)
    w.fill(x0 + 1, 8, z0 + 1, x1 - 1, 8, z1 - 1, wool)
    w.fill(x0 + 2, 9, z0 + 2, x1 - 2, 9, z1 - 2, wool2)
    w.fill(x0 + 3, 10, z0 + 3, x1 - 3, 10, z1 - 3, wool)
    w.put(x0 + 4, 11, z0 + 4, GOLD)
    w.put(x0 + 4, 12, z0 + 4, "minecraft:lightning_rod", facing="up", powered=False)
    # ступени-скаты навеса по периметрам
    w.stairs_ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1, 7, f"minecraft:{colour}_terracotta" if False else SAND_STAIRS)
    # фонари под навесом
    for (x, z) in ((x0 + 2, z0 + 2), (x1 - 2, z0 + 2), (x0 + 2, z1 - 2), (x1 - 2, z1 - 2)):
        w.lantern(x, 6, z, hanging=True)
    # прилавки внутри
    for (x, z, f) in ((x0 + 2, z0 + 4, "east"), (x1 - 2, z0 + 4, "west")):
        w.put(x, 2, z, "minecraft:barrel", facing="up", open=False)
        w.put(x, 2, z - 1, "minecraft:chest", facing=f, type="single", waterlogged=False)
        w.put(x, 2, z + 1, "minecraft:crafting_table")
        w.put(x, 3, z, f"minecraft:{colour}_carpet")


def hall():
    """Центральный зал 14x14 под куполом."""
    x0, z0, x1, z1 = 9, 9, 22, 22
    w.fill(x0, 1, z0, x1, 1, z1, SAND)
    w.fill_pick(x0 + 1, 1, z0 + 1, x1 - 1, 1, z1 - 1, FLOOR)
    # арки-проходы на 4 стороны, колонны по углам
    for y in range(2, 9):
        for (x, z) in w.ring(x0, z0, x1, z1):
            s = w.side_of(x, z, x0, z0, x1, z1)
            centre = (s in ("N", "S") and 13 <= x <= 18) or (s in ("W", "E") and 13 <= z <= 18)
            if centre and y <= 5:
                continue  # проём
            if s is None or (x - x0) % 4 == 0 or (z - z0) % 4 == 0:
                w.put(x, y, z, SAND if y < 8 else SAND_CHISEL)
            else:
                w.put(x, y, z, GLASS if 3 <= y <= 6 else RED_CUT)
    # антаблемент и купол
    w.fill(x0 - 1, 9, z0 - 1, x1 + 1, 9, z1 + 1, RED)
    w.stairs_ring(x0 - 2, z0 - 2, x1 + 2, z1 + 2, 9, RED_STAIRS)
    w.fill(x0, 10, z0, x1, 10, z1, SAND_CUT)
    cx, cz = 15.5, 15.5
    for y, r in ((11, 6.6), (12, 6.2), (13, 5.7), (14, 5.0), (15, 4.2), (16, 3.3), (17, 2.3), (18, 1.2)):
        for x in range(x0 - 1, x1 + 2):
            for z in range(z0 - 1, z1 + 2):
                d = ((x + 0.5 - cx) ** 2 + (z + 0.5 - cz) ** 2) ** 0.5
                if d <= r:
                    if d > r - 1.1:
                        w.put(x, y, z, DOME if (x + z) % 2 == 0 else DOME2)
                    elif y == 11:
                        w.put(x, y, z, SAND_CUT)
    w.put(15, 19, 15, GOLD); w.put(16, 19, 15, GOLD); w.put(15, 19, 16, GOLD); w.put(16, 19, 16, GOLD)
    w.put(15, 20, 15, GOLD); w.put(16, 20, 16, GOLD)
    w.put(15, 21, 16, "minecraft:lightning_rod", facing="up", powered=False)
    # внутри: центральная касса брокера
    w.fill(14, 1, 14, 17, 1, 17, LAPIS)
    w.fill(15, 2, 15, 16, 2, 16, GOLD)
    w.put(15, 3, 15, "minecraft:lectern", facing="south", has_book=False, powered=False)
    w.put(16, 3, 16, "minecraft:oak_sign", rotation=8, waterlogged=False, __sign=["Мировой рынок", "Брокер", "ПКМ по NPC", "/civ market"])
    for (x, z) in ((11, 11), (20, 11), (11, 20), (20, 20)):
        w.put(x, 2, z, "minecraft:barrel", facing="up", open=False)
        w.put(x, 3, z, "minecraft:lantern", hanging=False, waterlogged=False)
    for (x, z) in ((12, 15), (19, 16), (15, 12), (16, 19)):
        w.lantern(x, 8, z, hanging=True)
    # люстра
    w.fill(15, 12, 15, 16, 12, 16, "minecraft:iron_chain", axis="y", waterlogged=False)
    w.fill(15, 11, 15, 16, 11, 16, "minecraft:glowstone")


def galleries():
    """Крытые галереи между павильонами и залом."""
    for (xa, xb, za, zb) in ((9, 22, 0, 8), (9, 22, 23, 31), (0, 8, 9, 22), (23, 31, 9, 22)):
        # колонны и крыша-навес
        for x in range(xa, xb + 1):
            for z in range(za, zb + 1):
                edge = x in (xa, xb) or z in (za, zb)
                if edge and (x % 3 == 0 or z % 3 == 0) and (x in (xa, xb) or z in (za, zb)):
                    w.fill(x, 1, z, x, 5, z, LOG, axis="y")
        w.fill(xa, 6, za, xb, 6, zb, DARK)
        for i, (x, z) in enumerate(w.ring(xa, za, xb, zb)):
            w.put(x, 6, z, SAND_SLAB, type="top", waterlogged=False)
        # прилавки вдоль галерей
        for x in range(xa + 1, xb, 3):
            for z in range(za + 1, zb, 3):
                if (x + z) % 2 == 0:
                    w.put(x, 1, z, "minecraft:barrel", facing="up", open=False)
                    colour = AWNING[(x * 7 + z * 3) % len(AWNING)]
                    w.put(x, 2, z, f"minecraft:{colour}_carpet")
                else:
                    w.put(x, 1, z, "minecraft:chest", facing="south", type="single", waterlogged=False)
        for x in range(xa + 1, xb, 4):
            for z in range(za + 1, zb, 4):
                w.lantern(x, 5, z, hanging=True)


def gates():
    """Входные ворота с юга (фасад) и арки с других сторон."""
    for (xa, xb, z, f) in ((13, 18, SZ - 1, "north"), (13, 18, 0, "south")):
        w.fill(xa - 1, 1, z, xa - 1, 7, z, SAND)
        w.fill(xb + 1, 1, z, xb + 1, 7, z, SAND)
        w.fill(xa - 1, 8, z, xb + 1, 8, z, RED)
        w.fill(xa, 9, z, xb, 9, z, RED_SLAB, type="bottom", waterlogged=False)
        w.put(xa - 1, 9, z, GOLD)
        w.put(xb + 1, 9, z, GOLD)
        for x in range(xa, xb + 1):
            w.banner(x, 6, z, f, AWNING[x % len(AWNING)])
    for (x, za, zb, f) in ((0, 13, 18, "east"), (SX - 1, 13, 18, "west")):
        w.fill(x, 1, za - 1, x, 7, za - 1, SAND)
        w.fill(x, 1, zb + 1, x, 7, zb + 1, SAND)
        w.fill(x, 8, za - 1, x, 8, zb + 1, RED)
        for z in range(za, zb + 1):
            w.banner(x, 6, z, f, AWNING[z % len(AWNING)])


def build():
    platform()
    for (x0, z0, c) in ((0, 0, "red"), (23, 0, "yellow"), (0, 23, "lime"), (23, 23, "purple")):
        pavilion(x0, z0, c)
    galleries()
    hall()
    gates()
    # пальмы у входа
    for (x, z) in ((11, 30), (20, 30)):
        w.fill(x, 1, z, x, 4, z, "minecraft:jungle_log", axis="y")
        for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            w.put(x + dx, 5, z + dz, "minecraft:jungle_leaves", persistent=True, distance=1, waterlogged=False)
        w.put(x, 5, z, "minecraft:jungle_leaves", persistent=True, distance=1, waterlogged=False)
        w.put(x, 6, z, "minecraft:jungle_leaves", persistent=True, distance=1, waterlogged=False)


if __name__ == "__main__":
    build()
    for p, n in w.write_all(OUT):
        print(p, n)
    total, distinct, maxy, top = w.stats()
    print("blocks:", total, "distinct:", distinct, "maxY:", maxy)
    for name, cnt in top:
        print(f"{cnt:6d} {name}")
