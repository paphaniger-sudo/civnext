# -*- coding: utf-8 -*-
"""
Библиотека генерации шаблонов CivNext (.def).

Формат .def: первая строка «SX;SY;SZ», далее «x:y:z,minecraft:block[props][,строка_таблички...]».
Ориентация north: фасад на стороне z=SZ-1 (игрок стоит южнее и смотрит на север).
east = поворот на 90° по часовой, south = 180°, west = 270°.
Слой y=0 кладётся на уровень блока под ногами игрока.

Использование:
    from defgen import World
    w = World(16, 12, 16, "my_struct")
    w.fill(0, 0, 0, 15, 0, 15, "minecraft:stone_bricks")
    w.write_all(out_dir)
"""
import os
import random

DIRS = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
CCW = {"north": "west", "west": "south", "south": "east", "east": "north"}
CW = {v: k for k, v in CCW.items()}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
INWARD = {"N": "south", "S": "north", "W": "east", "E": "west"}
OUTWARD = {"N": "north", "S": "south", "W": "west", "E": "east"}

NON_SOLID_PREFIX = (
    "minecraft:water", "minecraft:lantern", "minecraft:soul_lantern", "minecraft:lily_pad", "minecraft:ladder",
    "minecraft:short_grass", "minecraft:fern", "minecraft:azalea", "minecraft:flowering_azalea", "minecraft:pink_petals",
    "minecraft:poppy", "minecraft:dandelion", "minecraft:lightning_rod", "minecraft:torch", "minecraft:wall_torch",
    "minecraft:chain", "minecraft:candle", "minecraft:flower_pot", "minecraft:potted_",
)


def _fmt(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    return str(v)


class World:
    def __init__(self, sx, sy, sz, name, seed=20260926, bedrock_base=False):
        self.SX, self.SY, self.SZ = sx, sy, sz
        self.name = name
        self.W = {}
        self.rng = random.Random(seed)
        # True: при записи весь слой y=0 — бедрок, остальное сдвигается на +1 (высота в заголовке +1)
        self.bedrock_base = bedrock_base

    # ------------------------------------------------------------ примитивы
    def put(self, x, y, z, block, **props):
        if 0 <= x < self.SX and 0 <= y < self.SY and 0 <= z < self.SZ:
            self.W[(x, y, z)] = (block, dict(props))

    def sign(self, x, y, z, lines, facing="south", block="minecraft:oak_wall_sign"):
        """Табличка с текстом (маркеры плагина начинаются с «/», например «/chest»)."""
        self.put(x, y, z, block, facing=facing, waterlogged=False, __sign=list(lines))

    def get(self, x, y, z):
        return self.W.get((x, y, z))

    def rem(self, x, y, z):
        self.W.pop((x, y, z), None)

    def fill(self, x0, y0, z0, x1, y1, z1, block, **props):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, block, **props)

    def pick(self, choices):
        return self.rng.choices([c[0] for c in choices], [c[1] for c in choices])[0]

    def fill_pick(self, x0, y0, z0, x1, y1, z1, choices):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, self.pick(choices))

    def clear(self, x0, y0, z0, x1, y1, z1):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.rem(x, y, z)

    def air(self, x0, y0, z0, x1, y1, z1):
        self.fill(x0, y0, z0, x1, y1, z1, "minecraft:air")

    @staticmethod
    def ring(x0, z0, x1, z1):
        cells = []
        for x in range(x0, x1 + 1):
            cells.append((x, z0))
            if z1 != z0:
                cells.append((x, z1))
        for z in range(z0 + 1, z1):
            cells.append((x0, z))
            if x1 != x0:
                cells.append((x1, z))
        return cells

    @staticmethod
    def side_of(x, z, x0, z0, x1, z1):
        on_n, on_s, on_w, on_e = z == z0, z == z1, x == x0, x == x1
        if (on_n or on_s) and (on_w or on_e):
            return None
        if on_n:
            return "N"
        if on_s:
            return "S"
        if on_w:
            return "W"
        return "E"

    def box_walls(self, x0, y0, z0, x1, y1, z1, block, **props):
        for y in range(y0, y1 + 1):
            for (x, z) in self.ring(x0, z0, x1, z1):
                self.put(x, y, z, block, **props)

    def wall_post(self, x, y, z, block="minecraft:stone_brick_wall"):
        self.put(x, y, z, block, up=True, north="none", south="none", east="none", west="none", waterlogged=False)

    def stairs_ring(self, x0, z0, x1, z1, y, block, half="bottom"):
        """Кольцо ступеней, обращённых внутрь прямоугольника (карниз/цоколь)."""
        for (x, z) in self.ring(x0, z0, x1, z1):
            s = self.side_of(x, z, x0, z0, x1, z1)
            if s is None:
                # угол: ступень по ближайшей длинной стороне
                s = "N" if z == z0 else "S"
            self.put(x, y, z, block, facing=OUTWARD[s], half=half, waterlogged=False)

    def lantern(self, x, y, z, hanging=False, soul=False):
        self.put(x, y, z, "minecraft:soul_lantern" if soul else "minecraft:lantern", hanging=hanging, waterlogged=False)

    def banner(self, x, y, z, facing, color="red"):
        self.put(x, y, z, f"minecraft:{color}_wall_banner", facing=facing)

    def door(self, x, y, z, facing, block="minecraft:spruce_door", hinge="left"):
        self.put(x, y, z, block, facing=facing, half="lower", hinge=hinge, open=False, powered=False)
        self.put(x, y + 1, z, block, facing=facing, half="upper", hinge=hinge, open=False, powered=False)

    # ------------------------------------------------------------ пост-обработка
    @staticmethod
    def _is_stairs(b):
        return b is not None and b[0].endswith("_stairs")

    @staticmethod
    def _solid(b):
        if b is None:
            return False
        n = b[0]
        if n == "minecraft:air":
            return False
        return not (n.startswith(NON_SOLID_PREFIX) or n.endswith("_banner") or n.endswith("_slab") or n.endswith("_stairs")
                    or "_fence" in n or n.endswith("_pane") or n.endswith("_wall") or "leaves" in n or n.endswith("_sign")
                    or n.endswith("_door") or n.endswith("_trapdoor") or n.endswith("_carpet") or n.endswith("_bars"))

    def fix_stairs(self):
        """Форма ступеней по алгоритму Minecraft (StairBlock.getStairsShape)."""
        g = self.get
        for (x, y, z), b in list(self.W.items()):
            if not self._is_stairs(b):
                continue
            f = b[1].get("facing", "north")
            half = b[1].get("half", "bottom")
            shape = "straight"
            dx, dz = DIRS[f]
            behind = g(x + dx, y, z + dz)
            if self._is_stairs(behind) and behind[1].get("half") == half:
                f2 = behind[1]["facing"]
                if f2 in (CCW[f], CW[f]):
                    odx, odz = DIRS[OPP[f2]]
                    other = g(x + odx, y, z + odz)
                    if not (self._is_stairs(other) and other[1].get("facing") == f and other[1].get("half") == half):
                        shape = "outer_left" if f2 == CCW[f] else "outer_right"
            if shape == "straight":
                fdx, fdz = DIRS[OPP[f]]
                front = g(x + fdx, y, z + fdz)
                if self._is_stairs(front) and front[1].get("half") == half:
                    f3 = front[1]["facing"]
                    if f3 in (CCW[f], CW[f]):
                        odx, odz = DIRS[f3]
                        other = g(x + odx, y, z + odz)
                        if not (self._is_stairs(other) and other[1].get("facing") == f and other[1].get("half") == half):
                            shape = "inner_left" if f3 == CCW[f] else "inner_right"
            b[1]["shape"] = shape

    def fix_connections(self):
        g = self.get
        for (x, y, z), b in list(self.W.items()):
            n = b[0]
            if ("_fence" in n and "gate" not in n) or n.endswith("_pane") or n == "minecraft:iron_bars":
                for d, (dx, dz) in DIRS.items():
                    nb = g(x + dx, y, z + dz)
                    b[1][d] = bool(nb is not None and (self._solid(nb) or ("_fence" in nb[0] and "_fence" in n)
                                                       or (nb[0].endswith("_pane") and n.endswith("_pane"))
                                                       or (nb[0] == "minecraft:iron_bars" and n == "minecraft:iron_bars")))
                b[1].setdefault("waterlogged", False)
            elif n.endswith("_wall") and not n.endswith("_wall_banner") and not n.endswith("_wall_sign") \
                    and not n.endswith("_wall_torch") and not n.endswith("_wall_fan") and not n.endswith("_wall_head") and not n.endswith("_wall_skull"):
                for d, (dx, dz) in DIRS.items():
                    nb = g(x + dx, y, z + dz)
                    b[1][d] = "low" if (nb is not None and (self._solid(nb) or nb[0].endswith("_wall"))) else "none"
                b[1]["up"] = True
                b[1].setdefault("waterlogged", False)

    def finish(self):
        self.fix_stairs()
        self.fix_connections()

    # ------------------------------------------------------------ поворот и запись
    @staticmethod
    def rotate_props(props, k):
        p = dict(props)
        for _ in range(k):
            q = dict(p)
            if p.get("facing") in CW:
                q["facing"] = CW[p["facing"]]
            for d in DIRS:
                if d in p:
                    q[CW[d]] = p[d]
            if p.get("axis") == "x":
                q["axis"] = "z"
            elif p.get("axis") == "z":
                q["axis"] = "x"
            if "rotation" in p:
                q["rotation"] = (int(p["rotation"]) + 4) % 16
            p = q
        return p

    def rotate_pos(self, x, y, z, k):
        sx, sz = self.SX, self.SZ
        for _ in range(k):
            x, z = sz - 1 - z, x
            sx, sz = sz, sx
        return x, y, z

    def dims(self, k):
        return (self.SX, self.SY, self.SZ) if k % 2 == 0 else (self.SZ, self.SY, self.SX)

    def write(self, out_dir, direction, k):
        os.makedirs(out_dir, exist_ok=True)
        path = os.path.join(out_dir, f"{self.name}_{direction}.def")
        items = []
        lift = 1 if self.bedrock_base else 0
        sx, sy, sz = self.dims(k)
        sy += lift
        if self.bedrock_base:
            for bx in range(sx):
                for bz in range(sz):
                    items.append((0, bz, bx, f"{bx}:0:{bz},minecraft:bedrock"))
        for (x, y, z), (name, props) in self.W.items():
            if name == "minecraft:air":
                continue  # плагин и так очищает объём; явный воздух только раздувает файл
            rx, ry, rz = self.rotate_pos(x, y, z, k)
            ry += lift
            sign = props.get("__sign")
            p = self.rotate_props({kk: vv for kk, vv in props.items() if not kk.startswith("__")}, k)
            spec = name + ("[" + ",".join(f"{kk}={_fmt(vv)}" for kk, vv in sorted(p.items())) + "]" if p else "")
            line = f"{rx}:{ry}:{rz},{spec}" + ("," + ",".join(sign) if sign else "")
            items.append((ry, rz, rx, line))
        items.sort()
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write(f"{sx};{sy};{sz}\n")
            for _, _, _, line in items:
                f.write(line + "\n")
        return path, len(items)

    def write_all(self, out_dir):
        self.finish()
        out = []
        for d, k in (("north", 0), ("east", 1), ("south", 2), ("west", 3)):
            out.append(self.write(out_dir, d, k))
        return out

    def stats(self):
        from collections import Counter
        c = Counter(v[0] for v in self.W.values())
        return len(self.W), len(c), (max(k[1] for k in self.W) if self.W else 0), c.most_common(10)
