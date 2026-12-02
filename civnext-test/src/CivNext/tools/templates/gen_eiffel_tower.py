# -*- coding: utf-8 -*-
"""
Чудо света «Эйфелева башня» (w_eiffel_tower), 64x110x64.

Ажурная железная башня: четыре сужающихся ноги с большой аркой между ними, две широкие платформы
с ограждениями и ресторанами, сходящаяся к вершине решётчатая шахта, третья платформа, антенна.
Вокруг — Марсово поле: газоны, фонтаны, аллеи, фонари. Фасад (главный вход) при z=63.
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from defgen import World  # noqa: E402
from wonderlib import tree, lamp_post, name_plate, report, out_dir, fountain, disc, hedge  # noqa: E402

NAME = "w_eiffel_tower"
SX, SY, SZ = 64, 110, 64
w = World(SX, SY, SZ, NAME, seed=505)

IRON = "minecraft:waxed_exposed_copper"          # тёплая «эйфелева» бронза
IRON_CUT = "minecraft:waxed_exposed_cut_copper"
IRON_DARK = "minecraft:waxed_weathered_cut_copper"
BARS = "minecraft:iron_bars"
DECK = "minecraft:spruce_planks"
DECK_DARK = "minecraft:dark_oak_planks"
LAWN = [("minecraft:grass_block", 12), ("minecraft:moss_block", 1)]
PATH = [("minecraft:gravel", 3), ("minecraft:smooth_stone", 1), ("minecraft:andesite", 1)]
CX, CZ = 31.5, 31.5

# профиль башни: полуширина (от центра до внешней грани ноги) по высоте
PROFILE = [(0, 24.5), (18, 17.5), (20, 17.5), (21, 16.0), (40, 9.0), (43, 9.0), (44, 7.5), (74, 3.5), (96, 2.5), (100, 2.5)]


def half_width(y: int) -> float:
    for (y0, w0), (y1, w1) in zip(PROFILE, PROFILE[1:]):
        if y0 <= y <= y1:
            t = (y - y0) / max(1, (y1 - y0))
            return w0 + (w1 - w0) * t
    return PROFILE[-1][1]


def leg_cells(y: int):
    """Координаты четырёх ног на высоте y: каждая нога — квадрат размером leg с центром на диагонали."""
    hw = half_width(y)
    leg = 3 if y < 20 else (2 if y < 44 else 1)
    cells = []
    for sx in (-1, 1):
        for sz in (-1, 1):
            ox = CX + sx * (hw - leg / 2.0)
            oz = CZ + sz * (hw - leg / 2.0)
            for dx in range(leg):
                for dz in range(leg):
                    cells.append((int(round(ox - leg / 2.0 + dx + 0.001)), int(round(oz - leg / 2.0 + dz + 0.001)), sx, sz))
    return cells


def legs():
    prev = None
    for y in range(1, 100):
        cells = leg_cells(y)
        cur = set((x, z) for (x, z, _, _) in cells)
        for (x, z, sx, sz) in cells:
            blk = IRON if (y % 4) else IRON_CUT
            w.put(x, y, z, blk)
        # диагональные связи между уровнями, чтобы ноги не «рвались» при сужении
        if prev:
            for (x, z) in cur:
                if (x, z) not in prev:
                    for (px, pz) in prev:
                        if abs(px - x) <= 1 and abs(pz - z) <= 1:
                            w.put(x, y - 1, z, IRON_DARK) if w.get(x, y - 1, z) is None else None
                            break
        prev = cur
    # решётчатые связи (крест) между ногами на каждом ярусе: ряды iron_bars
    for y in (15,):
        hw = half_width(y)
        if True:
            for side in ("x", "z"):
                lo = int(round(CX - hw + 2)); hi = int(round(CX + hw - 2))
                for t in range(lo, hi + 1):
                    for s in (-1, 1):
                        pos = int(round(CZ + s * (hw - 1.5)))
                        x, z = (t, pos) if side == "x" else (pos, t)
                        if w.get(x, y, z) is None:
                            w.put(x, y, z, BARS)
    # большая арка между ногами (на всех 4 фасадах)
    for a in range(0, 181, 2):
        ang = math.radians(a)
        rx = 13.5 * math.cos(ang)
        ry = 11.0 * math.sin(ang)
        for s in (-1, 1):
            edge = int(round(CZ + s * (half_width(1) - 1.0)))
            x = int(round(CX + rx)); y = int(round(3 + ry))
            for (ex, ez) in ((x, edge), (edge, x)):
                if 0 <= ex < SX and 0 <= ez < SZ and w.get(ex, y, ez) is None:
                    w.put(ex, y, ez, IRON_CUT)
                    if y > 3 and w.get(ex, y - 1, ez) is None and a % 6 == 0:
                        w.put(ex, y - 1, ez, BARS)


def platform(y: int, hw: float, name: str, deck=True, rail=True, house=None):
    x0, x1 = int(round(CX - hw)), int(round(CX + hw))
    z0, z1 = int(round(CZ - hw)), int(round(CZ + hw))
    if deck:
        # решётчатая балка под платформой
        for (x, z) in w.ring(x0, z0, x1, z1):
            w.put(x, y - 1, z, IRON_DARK)
        w.fill(x0, y, z0, x1, y, z1, DECK)
        for (x, z) in w.ring(x0, z0, x1, z1):
            w.put(x, y, z, IRON_CUT)
    if rail:
        for (x, z) in w.ring(x0, z0, x1, z1):
            w.put(x, y + 1, z, BARS)
        for (x, z) in w.ring(x0, z0, x1, z1):
            s = w.side_of(x, z, x0, z0, x1, z1)
            if s is None or (x - x0) % 6 == 0 or (z - z0) % 6 == 0:
                w.put(x, y + 1, z, IRON)
                w.put(x, y + 2, z, "minecraft:lantern", hanging=False, waterlogged=False) if (s is None or (x + z) % 12 == 0) else None
    if house:
        hx0, hz0, hx1, hz1, hh = house
        for yy in range(y + 1, y + 1 + hh):
            for (x, z) in w.ring(hx0, hz0, hx1, hz1):
                if w.get(x, yy, z) is not None and yy == y + 1:
                    continue
                corner = w.side_of(x, z, hx0, hz0, hx1, hz1) is None
                w.put(x, yy, z, IRON_DARK if (corner or yy in (y + 1, y + hh)) else "minecraft:glass_pane")
        w.fill(hx0, y + 1 + hh, hz0, hx1, y + 1 + hh, hz1, "minecraft:waxed_weathered_cut_copper_slab", type="bottom", waterlogged=False)


def platforms():
    # 1-я платформа (y=19..20): широкая, с рестораном и обзорной галереей
    platform(19, 17.5, "first", house=None)
    for (hx, hz) in ((CX - 12, CZ - 12), (CX + 12, CZ - 12), (CX - 12, CZ + 12), (CX + 12, CZ + 12)):
        hx0, hz0 = int(round(hx - 3.5)), int(round(hz - 3.5))
        for yy in range(20, 24):
            for (x, z) in w.ring(hx0, hz0, hx0 + 6, hz0 + 6):
                if w.get(x, yy, z) is None:
                    corner = w.side_of(x, z, hx0, hz0, hx0 + 6, hz0 + 6) is None
                    w.put(x, yy, z, IRON_DARK if (corner or yy in (20, 23)) else "minecraft:glass_pane")
        w.fill(hx0, 24, hz0, hx0 + 6, 24, hz0 + 6, "minecraft:waxed_weathered_cut_copper_slab", type="bottom", waterlogged=False)
        w.fill(hx0 + 1, 24, hz0 + 1, hx0 + 5, 24, hz0 + 5, DECK_DARK)
        # интерьер: столики
        for (tx, tz) in ((hx0 + 2, hz0 + 2), (hx0 + 4, hz0 + 4), (hx0 + 2, hz0 + 4), (hx0 + 4, hz0 + 2)):
            if w.get(tx, 20, tz) is None:
                w.put(tx, 20, tz, "minecraft:spruce_fence", north=False, south=False, east=False, west=False, waterlogged=False)
                w.put(tx, 21, tz, "minecraft:spruce_pressure_plate", powered=False)
        # двери
        w.rem(hx0 + 3, 20, hz0 if hz < CZ else hz0 + 6); w.rem(hx0 + 3, 21, hz0 if hz < CZ else hz0 + 6)
    # арочный проём в первой платформе — свет вниз, пол-«стекло» по центру
    w.fill(int(CX) - 5, 19, int(CZ) - 5, int(CX) + 6, 19, int(CZ) + 6, "minecraft:glass")
    # 2-я платформа (y=42..43)
    platform(42, 9.0, "second")
    for yy in range(43, 46):
        for (x, z) in w.ring(int(CX) - 4, int(CZ) - 4, int(CX) + 5, int(CZ) + 5):
            if w.get(x, yy, z) is None:
                corner = w.side_of(x, z, int(CX) - 4, int(CZ) - 4, int(CX) + 5, int(CZ) + 5) is None
                w.put(x, yy, z, IRON_DARK if corner or yy == 45 else "minecraft:glass_pane")
    w.fill(int(CX) - 4, 46, int(CZ) - 4, int(CX) + 5, 46, int(CZ) + 5, "minecraft:waxed_weathered_cut_copper_slab", type="bottom", waterlogged=False)
    # промежуточная площадка (y=74)
    platform(74, 4.0, "mid", rail=True)
    # 3-я платформа — смотровая (y=96..97)
    platform(96, 4.5, "third")
    for yy in range(97, 100):
        for (x, z) in w.ring(int(CX) - 2, int(CZ) - 2, int(CX) + 3, int(CZ) + 3):
            if w.get(x, yy, z) is None:
                corner = w.side_of(x, z, int(CX) - 2, int(CZ) - 2, int(CX) + 3, int(CZ) + 3) is None
                w.put(x, yy, z, IRON_DARK if corner or yy == 99 else "minecraft:glass_pane")
    w.fill(int(CX) - 2, 100, int(CZ) - 2, int(CX) + 3, 100, int(CZ) + 3, IRON_CUT)
    w.fill(int(CX) - 1, 101, int(CZ) - 1, int(CX) + 2, 101, int(CZ) + 2, IRON_DARK)
    # антенна
    w.fill(int(CX), 102, int(CZ), int(CX) + 1, 104, int(CZ) + 1, IRON)
    for y in range(105, 109):
        w.put(int(CX), y, int(CZ), "minecraft:iron_bars")
    w.put(int(CX), 109, int(CZ), "minecraft:redstone_lamp", lit=True)
    w.put(int(CX) + 1, 104, int(CZ) + 1, "minecraft:lightning_rod", facing="up", powered=False, waterlogged=False)


def shaft():
    """Внутренняя решётка между ногами выше 2-й платформы: X-образные связи и лифтовая шахта."""
    for y in range(44, 96):
        hw = half_width(y)
        lo = int(round(CX - hw + 0.5)); hi = int(round(CX + hw - 0.5))
        if y % 3 == 0:
            for t in range(lo, hi + 1):
                for s in (lo, hi):
                    for (x, z) in ((t, s), (s, t)):
                        if w.get(x, y, z) is None:
                            w.put(x, y, z, BARS)
    # лифтовая клеть: цепи в центре + лестница
    for y in range(1, 96):
        if w.get(int(CX), y, int(CZ)) is None:
            w.put(int(CX), y, int(CZ), "minecraft:ladder", facing="north", waterlogged=False)
        if w.get(int(CX) + 1, y, int(CZ) + 1) is None and 20 < y < 96:
            w.put(int(CX) + 1, y, int(CZ) + 1, "minecraft:waxed_exposed_copper_chain", axis="y", waterlogged=False)
    # площадка перед лесенкой: опоры ladder — блоки позади
    for y in range(1, 96):
        if w.get(int(CX), y, int(CZ) - 1) is None:
            w.put(int(CX), y, int(CZ) - 1, IRON_DARK)
    # люк в палубах
    for y in (19, 42, 74, 96):
        w.put(int(CX), y, int(CZ), "minecraft:spruce_trapdoor", facing="north", half="bottom", open=True, powered=False, waterlogged=False)


def grounds():
    w.fill_pick(0, 0, 0, SX - 1, 0, SZ - 1, LAWN)
    # мощёная площадь под башней (ромб)
    for x in range(SX):
        for z in range(SZ):
            if abs(x - CX) + abs(z - CZ) <= 30:
                w.put(x, 0, z, w.pick(PATH))
    for x in range(SX):
        for z in range(SZ):
            if abs(x - CX) + abs(z - CZ) <= 20 and abs(x - CX) + abs(z - CZ) >= 19:
                w.put(x, 0, z, "minecraft:smooth_stone")
    # аллеи на 4 стороны
    w.fill_pick(29, 0, 0, 34, 0, SZ - 1, PATH)
    w.fill_pick(0, 0, 29, SX - 1, 0, 34, PATH)
    for (x, z) in w.ring(0, 0, SX - 1, SZ - 1):
        w.put(x, 0, z, "minecraft:stone_bricks")
    # пьедесталы ног
    for (x, z, _, _) in leg_cells(1):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if 0 <= x + dx < SX and 0 <= z + dz < SZ:
                    w.put(x + dx, 0, z + dz, "minecraft:polished_andesite")
    # фонтаны по углам Марсова поля
    for (fx, fz) in ((9.5, 9.5), (53.5, 9.5), (9.5, 53.5), (53.5, 53.5)):
        fountain(w, fx, fz, 0, 3.6, "minecraft:polished_andesite", "minecraft:smooth_stone")
    # фонари и деревья
    for (x, z) in ((24, 60), (39, 60), (60, 24), (60, 39), (3, 24), (3, 39), (24, 3), (39, 3),
                   (16, 16), (47, 16), (16, 47), (47, 47)):
        lamp_post(w, x, 1, z, post="minecraft:polished_blackstone_wall")
    for (x, z) in ((3, 16), (16, 3), (60, 16), (47, 3), (3, 47), (16, 60), (60, 47), (47, 60),
                   (6, 26), (6, 37), (57, 26), (57, 37), (26, 6), (37, 6), (26, 57), (37, 57)):
        tree(w, x, 1, z, "minecraft:spruce_log", "minecraft:spruce_leaves", h=4 + (x * 7 + z) % 3, r=2, shape="cone")
    # живая изгородь вокруг угловых фонтанов
    for (x0, z0) in ((4, 4), (48, 4), (4, 48), (48, 48)):
        hedge(w, x0, z0, x0 + 11, z0 + 11, 1, "minecraft:spruce_leaves")
        w.fill(x0 + 1, 1, z0 + 1, x0 + 10, 1, z0 + 10, "minecraft:air")
        fountain(w, x0 + 5.5, z0 + 5.5, 0, 3.6, "minecraft:polished_andesite", "minecraft:smooth_stone")
    # билетные киоски у южной ноги
    for (kx, kz) in ((22, 58), (38, 58)):
        w.fill(kx, 1, kz, kx + 2, 2, kz + 2, "minecraft:spruce_planks")
        w.fill(kx + 1, 1, kz + 1, kx + 1, 2, kz + 1, "minecraft:air")
        w.fill(kx, 1, kz + 2, kx + 2, 1, kz + 2, "minecraft:spruce_planks")
        w.put(kx + 1, 2, kz + 2, "minecraft:glass_pane")
        w.fill(kx - 1, 3, kz - 1, kx + 3, 3, kz + 3, "minecraft:spruce_slab", type="bottom", waterlogged=False)
        w.put(kx + 1, 4, kz + 1, "minecraft:red_banner", rotation=8)
    name_plate(w, 27, 1, 61, ["Эйфелева башня", "Чудо света", "", ""])


def build():
    grounds()
    legs()
    platforms()
    shaft()


if __name__ == "__main__":
    build()
    report(w, out_dir(NAME))
