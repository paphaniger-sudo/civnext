# -*- coding: utf-8 -*-
"""
Сегменты городских стен (footprint S, 16x16): «Стена» (wall) и «Укреплённая стена» (fortified_wall).

Сегмент идёт по оси X через середину чанка (z=6..9), торцы заподлицо с границей чанка — соседние
сегменты стыкуются в сплошную стену. Внутри — лестница на боевой ход.
Ориентация north: игрок стоит южнее (внутри города) и смотрит на север — стена перегораживает путь.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402

ROOT = sys.argv[1] if len(sys.argv) > 1 else r"D:\tr346\civnext-test\plugins\CivNext\templates\placeholders\structures"

STONE = [("minecraft:stone_bricks", 10), ("minecraft:mossy_stone_bricks", 2), ("minecraft:cracked_stone_bricks", 2)]
DEEP = [("minecraft:deepslate_bricks", 10), ("minecraft:cracked_deepslate_bricks", 2), ("minecraft:deepslate_tiles", 3)]


def wall(name, height, thick, palette, stairs, slab, wall_block, towers, seed):
    SX, SZ = 16, 16
    SY = height + 6
    w = World(SX, SY, SZ, name, seed=seed)
    z0 = 8 - thick // 2
    z1 = z0 + thick - 1
    # фундамент под всем сегментом, чуть шире стены
    w.fill_pick(0, 0, z0 - 1, SX - 1, 0, z1 + 1, palette)
    # тело стены
    for y in range(1, height):
        for x in range(SX):
            for z in range(z0, z1 + 1):
                w.put(x, y, z, w.pick(palette))
    # цоколь-скос снаружи (север) и внутри (юг)
    for x in range(SX):
        w.put(x, 1, z0 - 1, stairs, facing="south", half="bottom", waterlogged=False)
        w.put(x, 1, z1 + 1, stairs, facing="north", half="bottom", waterlogged=False)
    # боевой ход: пол
    for x in range(SX):
        for z in range(z0, z1 + 1):
            w.put(x, height, z, "minecraft:polished_andesite" if thick > 1 else w.pick(palette))
    # зубцы с наружной стороны (север) и низкий парапет внутри
    for x in range(SX):
        if x % 2 == 0:
            w.put(x, height + 1, z0, w.pick(palette))
            w.put(x, height + 2, z0, slab, type="bottom", waterlogged=False)
        else:
            w.put(x, height + 1, z0, slab, type="bottom", waterlogged=False)
        if thick > 1:
            w.put(x, height + 1, z1, wall_block, up=True, waterlogged=False)
    # бойницы
    for x in range(2, SX, 4):
        for z in range(z0, z1 + 1):
            w.put(x, height - 2, z, "minecraft:iron_bars", waterlogged=False)
    # лестница на боевой ход с внутренней стороны
    if thick > 1:
        for i in range(height):
            x = 3 + i
            if x >= SX - 2:
                break
            w.put(x, i + 1, z1 + 1, stairs, facing="east", half="bottom", waterlogged=False)
            for y in range(1, i + 1):
                w.put(x, y, z1 + 1, w.pick(palette))
    else:
        for i in range(height):
            y = i + 1
            w.put(1, y, z1 + 1, "minecraft:ladder", facing="south", waterlogged=False)
    # башни на торцах (у укреплённой стены)
    if towers:
        for tx in (0, SX - 1):
            xa, xb = (0, 2) if tx == 0 else (SX - 3, SX - 1)
            for y in range(1, height + 4):
                for x in range(xa, xb + 1):
                    for z in range(z0 - 1, z1 + 2):
                        edge = x in (xa, xb) or z in (z0 - 1, z1 + 1)
                        if edge or y <= height:
                            w.put(x, y, z, w.pick(palette))
                        else:
                            w.rem(x, y, z)
            for x in range(xa, xb + 1):
                for z in range(z0 - 1, z1 + 2):
                    if (x + z) % 2 == 0:
                        w.put(x, height + 4, z, w.pick(palette))
                    else:
                        w.put(x, height + 4, z, slab, type="bottom", waterlogged=False)
            # дверной проём из башни на боевой ход
            w.rem(xa if tx != 0 else xb, height + 1, 8)
            w.rem(xa if tx != 0 else xb, height + 2, 8)
            w.lantern(xa + 1, height + 3, 8, hanging=True)
    # факелы на боевом ходу
    for x in range(1, SX, 5):
        w.put(x, height + 1, z1 if thick > 1 else z0, "minecraft:torch")
    # знамёна снаружи
    for x in range(4, SX, 8):
        w.banner(x, height - 3, z0 - 1, "north", "red")
    return w


if __name__ == "__main__":
    for spec in (
        dict(name="wall", height=6, thick=1, palette=STONE, stairs="minecraft:stone_brick_stairs", slab="minecraft:stone_brick_slab",
             wall_block="minecraft:stone_brick_wall", towers=False, seed=11),
        dict(name="fortified_wall", height=10, thick=3, palette=DEEP, stairs="minecraft:deepslate_brick_stairs", slab="minecraft:deepslate_brick_slab",
             wall_block="minecraft:deepslate_brick_wall", towers=True, seed=12),
    ):
        w = wall(**spec)
        out = os.path.join(ROOT, spec["name"])
        for p, n in w.write_all(out):
            print(p, n)
        total, distinct, maxy, top = w.stats()
        print(spec["name"], "blocks:", total, "distinct:", distinct, "maxY:", maxy)
