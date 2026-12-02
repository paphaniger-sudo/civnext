# -*- coding: utf-8 -*-
"""
Шаблон здания «Мировой рынок» (world_market) по карточке вики VimeWorld: 1x1 чанк, 16x13x16.

Открытый павильон: песчаниковая площадка, колонны по углам и серединам сторон, пёстрые навесы-шатры,
прилавки со строительными блоками, сырьём и уловом, в центре — стойка брокера с табличкой (у неё
встаёт NPC «Брокер», открывающий серверный магазин). Ориентация north: вход со стороны z=15 (юг).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402

OUT = sys.argv[1] if len(sys.argv) > 1 else r"C:\mc\civnext-test\plugins\CivNext\templates\placeholders\structures\world_market"
SX, SY, SZ = 16, 13, 16
w = World(SX, SY, SZ, "world_market", seed=11)

FLOOR = [("minecraft:smooth_sandstone", 6), ("minecraft:cut_sandstone", 2), ("minecraft:polished_diorite", 1)]
PILLAR = "minecraft:cut_sandstone"
TRIM = "minecraft:chiseled_sandstone"
BEAM = "minecraft:stripped_spruce_log"
ROOF = [("minecraft:red_wool", 1), ("minecraft:white_wool", 1)]
ROOF2 = [("minecraft:yellow_wool", 1), ("minecraft:white_wool", 1)]

# основание и площадка
w.fill(0, 0, 0, 15, 0, 15, "minecraft:sandstone")
w.fill_pick(0, 1, 0, 15, 1, 15, FLOOR)
for x in range(16):
    for z in (0, 15):
        w.put(x, 1, z, "minecraft:smooth_sandstone_slab", type="bottom", waterlogged=False) if 5 <= x <= 10 and z == 15 else None
# дорожка от входа к центру
w.fill(6, 1, 9, 9, 1, 15, "minecraft:red_sandstone")

# колонны (углы и середины сторон)
cols = [(1, 1), (14, 1), (1, 14), (14, 14), (1, 7), (14, 7), (7, 1)]
for x, z in cols:
    w.put(x, 2, z, TRIM)
    w.fill(x, 3, z, x, 6, z, PILLAR)
    w.put(x, 7, z, TRIM)

# балки по периметру
for x in range(1, 15):
    w.put(x, 8, 1, BEAM, axis="x")
    w.put(x, 8, 14, BEAM, axis="x")
for z in range(1, 15):
    w.put(1, 8, z, BEAM, axis="z")
    w.put(14, 8, z, BEAM, axis="z")

# шатровая крыша ступенями к центру, полосами двух цветов
for i, y in enumerate(range(9, 13)):
    x0, x1 = 1 + i * 2, 14 - i * 2
    if x0 > x1:
        break
    pal = ROOF if i % 2 == 0 else ROOF2
    for x in range(x0, x1 + 1):
        for z in range(x0, x1 + 1):
            if x in (x0, x1) or z in (x0, x1) or i == 3:
                w.put(x, y, z, w.pick(pal))
w.put(7, 12, 7, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)
w.put(8, 12, 8, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)

# навесы-козырьки над прилавками вдоль боковых стен
for z in range(3, 13):
    w.put(2, 6, z, "minecraft:spruce_trapdoor", facing="east", half="top", open=False, powered=False, waterlogged=False)
    w.put(13, 6, z, "minecraft:spruce_trapdoor", facing="west", half="top", open=False, powered=False, waterlogged=False)

# прилавки: запад — строительные блоки, восток — сырьё, север — улов
for z in range(3, 13, 3):
    w.put(3, 2, z, "minecraft:barrel", facing="up", open=False)
    w.put(3, 2, z + 1, "minecraft:spruce_slab", type="top", waterlogged=False)
    w.put(3, 3, z + 1, w.pick([("minecraft:bricks", 1), ("minecraft:stone_bricks", 1), ("minecraft:oak_log", 1)]))
    w.put(12, 2, z, "minecraft:barrel", facing="up", open=False)
    w.put(12, 2, z + 1, "minecraft:spruce_slab", type="top", waterlogged=False)
    w.put(12, 3, z + 1, w.pick([("minecraft:iron_block", 1), ("minecraft:coal_block", 1), ("minecraft:hay_block", 1)]))
for x in range(4, 12, 2):
    w.put(x, 2, 3, "minecraft:spruce_slab", type="top", waterlogged=False)
    w.put(x + 1, 2, 3, "minecraft:water_cauldron", level=3)

# центр: стойка брокера и табличка (у неё NPC)
w.fill(6, 2, 6, 9, 2, 6, "minecraft:spruce_planks")
w.put(6, 2, 7, "minecraft:spruce_planks")
w.put(9, 2, 7, "minecraft:spruce_planks")
w.put(7, 3, 6, "minecraft:lectern", facing="south", has_book=False, powered=False)
w.put(8, 3, 6, "minecraft:emerald_block")
w.sign(8, 3, 7, ["Мировой рынок", "брокер", "ПКМ по NPC", ""], facing="south")
w.put(7, 7, 7, "minecraft:lantern", hanging=True, waterlogged=False)
w.put(8, 7, 8, "minecraft:lantern", hanging=True, waterlogged=False)
w.fill(7, 8, 7, 8, 8, 8, BEAM, axis="y")

# вход: вывеска над аркой и фонари
w.put(5, 7, 14, "minecraft:lantern", hanging=True, waterlogged=False)
w.put(10, 7, 14, "minecraft:lantern", hanging=True, waterlogged=False)
w.sign(8, 7, 15, ["Мировой", "рынок", "", ""], facing="south")
for x, z in ((0, 15), (15, 15), (0, 0), (15, 0)):
    w.put(x, 2, z, "minecraft:potted_orange_tulip") if (x + z) % 2 else w.put(x, 2, z, "minecraft:potted_red_tulip")

print(w.stats())
for p in w.write_all(OUT):
    print(p)
