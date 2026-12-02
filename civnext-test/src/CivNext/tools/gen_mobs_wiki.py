# -*- coding: utf-8 -*-
"""
Генерирует src/main/resources/mobs.yml по вики VimeWorld «Мобы» (civ-wiki.vimeworld.com/wiki/Мобы, oldid 5719).

На вики 4 семейства (Yobo, Savage, Ruffian, Behemoth) × 4 уровня (Lesser, Greater, Elite, Brutal) + крыса подземелья.
Каждый уровень привязан к списку биомов 1.7 — они переводятся в ключи биомов 26.x таблицей WIKI_BIOMES ниже.
Характеристики (хп, урон, броня, скорость, опыт) на вики не указаны — берутся из текущего mobs.yml (оригинальный CivCraft).
Мобы, которых нет на вики (Arachne, Cube, Direwolf, Undead, Kodiac, Leviathan), удаляются.

Запуск:  python tools/gen_mobs_wiki.py      (из папки src/CivNext; проверяет id предметов по items.yml)
"""
import os
import sys

import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "main", "resources")
MOBS = os.path.join(RES, "mobs.yml")
ITEMS = os.path.join(RES, "items.yml")

# ---------------------------------------------------------------------------------------------------------------- биомы
# Биом вики (1.7) -> ключи биомов 26.x. В 1.18 холмы/«M»-варианты слились с основным биомом, поэтому в один современный биом
# может попасть несколько биомов вики. Вес моба в современном биоме: каждый биом вики даёт 1 (основной) или VARIANT (его
# холмы/горы — название начинается с названия другого биома вики того же современного биома; в 1.7 они были редкими),
# и этот вес делится поровну между мобами, перечисленными на вики для этого биома.
# Биомы, появившиеся после 1.7, отнесены к ближайшему биому вики (помечено «нов.»). Биомов без мобов на вики (тайга, океаны,
# реки кроме Ice River, пляжи, грибные острова) здесь нет — там кастомные мобы не появляются.
VARIANT = 0.25
WIKI_BIOMES = {
    "Plains": ["plains"],
    "Sunflower Plains": ["sunflower_plains"],
    "Forest": ["forest"],
    "Forest Hills": ["forest"],
    "Flower Forest": ["flower_forest"],
    "Birch Forest": ["birch_forest"],
    "Birch Forest Hills": ["birch_forest"],
    "Birch Forest Mountains": ["old_growth_birch_forest"],
    "Birch Forest Hills Mountains": ["old_growth_birch_forest"],
    "Roofed Forest": ["dark_forest", "pale_garden"],                      # нов.: бледный сад — вариант тёмного леса
    "Roofed Forest Mountains": ["dark_forest"],
    "Extreme Hills": ["windswept_hills", "stony_peaks", "meadow", "cherry_grove"],  # нов.: тёплые горные биомы 1.18
    "Extreme Hills Plus": ["windswept_forest"],
    "Extreme Hills Mountains": ["windswept_gravelly_hills"],
    "Extreme Hills Plus Mountains": ["windswept_gravelly_hills"],
    "Mega Taiga": ["old_growth_pine_taiga"],
    "Mega Taiga Hills": ["old_growth_pine_taiga"],
    "Mega Spruce Taiga": ["old_growth_spruce_taiga"],
    "Mega Spruce Taiga Hills": ["old_growth_spruce_taiga"],
    "Desert": ["desert"],
    "Desert Hills": ["desert"],
    "Desert Mountains": ["desert"],
    "Savanna": ["savanna"],
    "Savanna Mountains": ["windswept_savanna"],
    "Savanna Plateau": ["savanna_plateau"],
    "Savanna Plateau Mountains": ["windswept_savanna"],
    "Mesa": ["badlands"],
    "Mesa Plateau": ["badlands"],
    "Mesa Plateau Forest": ["wooded_badlands"],
    "Mesa Bryce": ["eroded_badlands"],
    "Mesa Plateau Mountains": ["badlands"],
    "Mesa Plateau Forest Mountains": ["wooded_badlands"],
    "Jungle": ["jungle", "bamboo_jungle"],                                # нов.: бамбуковые джунгли
    "Jungle Hills": ["jungle"],
    "Jungle Mountains": ["jungle"],
    "Jungle Edge": ["sparse_jungle"],
    "Jungle Edge Mountains": ["sparse_jungle"],
    "Swampland": ["swamp", "mangrove_swamp"],                             # нов.: мангровое болото
    "Swampland Mountains": ["swamp"],
    "Ice River": ["frozen_river"],
    "Cold Taiga Hills": ["snowy_taiga"],
    "Cold Taiga Mountains": ["snowy_taiga"],
    "Ice Mountains": ["snowy_slopes", "grove", "frozen_peaks", "jagged_peaks"],  # снежные горы 1.18
    "Ice Plains": ["snowy_plains"],
    "Ice Plains Spikes": ["ice_spikes"],
}

# ---------------------------------------------------------------------------------------------------------------- лут
# Название на вики -> id предмета CivNext (items.yml) или "vanilla:<MATERIAL>". В CivNext у некоторых предметов другие имена:
# «Жидкая резина» = mat_sticky_resin («Липкая смола»), «Жесткая резина» = mat_smithy_resin («Кузнечная смола»),
# «Упругая палка» = mat_aged_wood_stave, «Особая нить» = mat_crafted_string, «Армированное волокно» = mat_reinforced_braid,
# «Композитная кожа» = mat_artisan_leather, «Основа лука» = mat_longbow_stave, «Формировочная глина» = mat_clay_molding.
ITEM = {
    "Т1 Глина": "mat_forged_clay",
    "Т1 Отборный тростник": "mat_crafted_reeds",
    "Т1 Обработанные палки": "mat_crafted_sticks",
    "Пшеница": "vanilla:WHEAT",
    "Кожа": "vanilla:LEATHER",
    "Т2 Стальной слиток": "mat_steel_ingot",
    "Т2 Стальная пластина": "mat_steel_plate",
    "Т2 Лак": "mat_varnish",
    "Т2 Жидкая резина": "mat_sticky_resin",
    "Т3 Жесткая резина": "mat_smithy_resin",
    "Т2 Упругая палка": "mat_aged_wood_stave",
    "Т2 Сплетенная нить": "mat_woven_threading",
    "Т1 Особая нить": "mat_crafted_string",
    "Т1 Резная кожа": "mat_carved_leather",
    "Т1 Изысканная слизь": "mat_refined_slime",
    "Т1 Очищенная сера": "mat_refined_sulphur",
    "Т3 Форма для литья стали": "mat_clay_steel_cast",
    "Т3 Кожаные ремни": "mat_leather_straps",
    "Т3 Карбидный слиток": "mat_carbide_steel_ingot",
    "Т3 Карбидная плита": "mat_carbide_steel_plate",
    "Т3 Армированное волокно": "mat_reinforced_braid",
    "Т3 Формировочная глина": "mat_clay_molding",
    "Т3 Основа лука": "mat_longbow_stave",
    "Т3 Слиток вольфрама": "mat_tungsten_ingot",           # на вики у Brutal Behemoth — «Т4», это тот же предмет
    "Т3 Форма для литья вольфрама": "mat_clay_tungsten_casting",
    "Т4 Вольфрамовая пластина": "mat_tungsten_plate",
    "Т4 Композитная кожа": "mat_artisan_leather",
    "Т1 Меркурий": "mat_mercury",
    "Т2 Меркурий": "mat_mercury_bath",
    "Т1 Обычный осколок металлокристалла": "mat_metallic_crystal_fragment_1",
    "Т2 Особый осколок металлокристалла": "mat_metallic_crystal_fragment_2",
    "Т3 Редкий осколок металлокристалла": "mat_metallic_crystal_fragment_3",
    "Т4 Легендарный осколок металлокристалла": "mat_metallic_crystal_fragment_4",
    "Т1 Обычный осколок ионнокристалла": "mat_ionic_crystal_fragment_1",
    "Т2 Особый осколок ионнокристалла": "mat_ionic_crystal_fragment_2",
    "Т3 Редкий осколок ионнокристалла": "mat_ionic_crystal_fragment_3",
    "Т4 Легендарный осколок ионнокристалла": "mat_ionic_crystal_fragment_4",
}

# «У всех мобов есть шанс дропа ванильных предметов»
VANILLA = [("BONE", 10), ("SUGAR", 10), ("GUNPOWDER", 25), ("POTATO", 10), ("CARROT", 10), ("COAL", 10), ("STRING", 10), ("SLIME_BALL", 2)]

MERCURY = [("Т1 Меркурий", 2), ("Т2 Меркурий", 0.8)]
NO_ANGRY = "!"  # строка лута с этим префиксом не выпадает из Angry Yobo

# Таблицы вики: (биомы вики, [(предмет, шанс %)])
WIKI = {
    "yobo": {
        "lesser": (["Plains", "Forest", "Birch Forest", "Birch Forest Hills"],
                   [("Т1 Глина", 10), ("Т1 Отборный тростник", 10), ("Т1 Обработанные палки", 10), ("Пшеница", 2.5)]),
        "greater": (["Sunflower Plains", "Flower Forest", "Birch Forest Hills Mountains", "Birch Forest Mountains", "Forest Hills"],
                    [("Т3 Форма для литья стали", 5), ("Т2 Стальной слиток", 5), ("Т2 Лак", 1), ("Т2 Жидкая резина", 1),
                     ("!Т3 Кожаные ремни", 5)]),
        "elite": (["Extreme Hills", "Extreme Hills Plus", "Roofed Forest", "Roofed Forest Mountains"],
                  [("Т3 Форма для литья стали", 5), ("Т3 Карбидный слиток", 5), ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 1),
                   ("!Т3 Армированное волокно", 5)]),
        "brutal": (["Mega Spruce Taiga Hills", "Extreme Hills Mountains", "Extreme Hills Plus Mountains"],
                   [("Т4 Легендарный осколок металлокристалла", 5), ("Т3 Слиток вольфрама", 5), ("Т3 Форма для литья вольфрама", 5),
                    ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 1), ("!Т4 Композитная кожа", 5)] + MERCURY),
    },
    "savage": {
        "lesser": (["Desert", "Desert Hills", "Desert Mountains"],
                   [("Т1 Глина", 10), ("Т1 Отборный тростник", 10), ("Т1 Обработанные палки", 10), ("Пшеница", 2.5)]),
        "greater": (["Savanna", "Savanna Mountains", "Savanna Plateau", "Savanna Plateau Mountains"],
                    [("Т2 Упругая палка", 10), ("Т1 Особая нить", 5), ("Т2 Лак", 1), ("Т2 Жидкая резина", 1)]),
        "elite": (["Mesa", "Mesa Plateau", "Mega Taiga", "Mega Spruce Taiga", "Mesa Plateau Forest", "Mega Spruce Taiga Hills",
                   "Mega Taiga Hills"],
                  [("Т2 Упругая палка", 10), ("Т2 Лак", 5), ("Т2 Сплетенная нить", 10), ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 1)]),
        "brutal": (["Mesa Bryce", "Mesa Plateau Mountains", "Mesa Plateau Forest Mountains"],
                   [("Т4 Легендарный осколок металлокристалла", 5), ("Т3 Основа лука", 10), ("Т3 Армированное волокно", 15),
                    ("Т3 Кожаные ремни", 10), ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 1)] + MERCURY),
    },
    "ruffian": {
        "lesser": (["Jungle", "Mega Taiga", "Jungle Edge", "Jungle Edge Mountains", "Swampland"],
                   [("Т1 Обычный осколок ионнокристалла", 5), ("Т1 Глина", 10), ("Т1 Отборный тростник", 10), ("Т1 Обработанные палки", 10),
                    ("Кожа", 40), ("Т1 Очищенная сера", 15), ("Пшеница", 2.5)]),
        "greater": (["Mega Spruce Taiga Hills", "Jungle Hills"],
                    [("Т2 Особый осколок ионнокристалла", 5), ("Т1 Резная кожа", 10), ("Т1 Особая нить", 3), ("Т1 Изысканная слизь", 5),
                     ("Т2 Лак", 1), ("Т2 Жидкая резина", 1), ("Т1 Очищенная сера", 25)]),
        "elite": (["Birch Forest Hills Mountains", "Roofed Forest Mountains"],
                  [("Т3 Редкий осколок ионнокристалла", 5), ("Т3 Кожаные ремни", 10), ("Т1 Особая нить", 5), ("Т1 Изысканная слизь", 5),
                   ("Т2 Лак", 1), ("Т2 Жидкая резина", 1), ("Т1 Очищенная сера", 35)]),
        "brutal": (["Jungle Mountains", "Swampland Mountains"],
                   [("Т4 Легендарный осколок ионнокристалла", 5), ("Т4 Композитная кожа", 10), ("Т1 Особая нить", 10),
                    ("Т1 Изысканная слизь", 5), ("Т2 Лак", 1), ("Т2 Жидкая резина", 1), ("Т1 Очищенная сера", 50)] + MERCURY),
    },
    "behemoth": {
        "lesser": (["Ice River"],
                   [("Т1 Обычный осколок металлокристалла", 5), ("Т1 Глина", 10), ("Т1 Отборный тростник", 10), ("Т1 Обработанные палки", 10),
                    ("Пшеница", 2.5)]),
        "greater": (["Cold Taiga Hills", "Cold Taiga Mountains", "Ice Mountains"],
                    [("Т2 Особый осколок металлокристалла", 5), ("Т2 Стальная пластина", 10), ("Т2 Стальной слиток", 5),
                     ("Т3 Формировочная глина", 5), ("Т2 Лак", 1), ("Т2 Жидкая резина", 5)]),
        "elite": (["Ice Plains"],
                  [("Т3 Редкий осколок металлокристалла", 5), ("Т3 Карбидная плита", 10), ("Т3 Карбидный слиток", 5),
                   ("Т3 Формировочная глина", 5), ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 5)]),
        "brutal": (["Ice Plains Spikes"],
                   [("Т4 Легендарный осколок ионнокристалла", 5), ("Т4 Вольфрамовая пластина", 10), ("Т3 Слиток вольфрама", 5),
                    ("Т3 Форма для литья вольфрама", 5), ("Т2 Жидкая резина", 10), ("Т3 Жесткая резина", 5)] + MERCURY),
    },
}

RAT = [("Т1 Меркурий", 4.5), ("Т2 Меркурий", 2)]   # «Мобы подземелья», без ванильного лута

TIERS = ["lesser", "greater", "elite", "brutal"]
WEIGHT = {"lesser": 1.0, "greater": 0.3, "elite": 0.1, "brutal": 0.05}
COLOR = {"lesser": "§a", "greater": "§e", "elite": "§d", "brutal": "§c"}
STAT_KEYS = ["entity", "health", "damage", "armor", "speed", "knockback-resist", "follow-range", "xp", "fire-proof", "baby", "size",
             "angry", "scale", "pure-damage", "blast"]


def drops(rows, angry=False, vanilla=True):
    out = []
    for name, pct in rows:
        if name.startswith(NO_ANGRY):
            if angry:
                continue
            name = name[1:]
        ref = ITEM[name]
        chance = round(pct / 100.0, 6)
        if ref.startswith("vanilla:"):
            out.append({"vanilla": ref[8:], "chance": chance})
        else:
            out.append({"item": ref, "chance": chance})
    if vanilla:
        out += [{"vanilla": m, "chance": round(p / 100.0, 6)} for m, p in VANILLA]
    return out


def biome_weights():
    """(id моба, ключ биома) -> вес по правилу из комментария к WIKI_BIOMES."""
    listed = {}  # биом вики -> мобы
    for fam, tiers in WIKI.items():
        for tier in TIERS:
            for wb in tiers[tier][0]:
                listed.setdefault(wb, []).append(f"{fam}_{tier}")
    sources = {}  # современный биом -> биомы вики
    for wb, keys in WIKI_BIOMES.items():
        for k in keys:
            sources.setdefault(k, []).append(wb)
    out = {}
    for key, wbs in sources.items():
        for wb in wbs:
            variant = any(o != wb and wb.startswith(o + " ") for o in wbs)
            share = (VARIANT if variant else 1.0) / len(listed[wb])
            for mid in listed[wb]:
                out[(mid, key)] = out.get((mid, key), 0.0) + share
    return out


def biomes(mid, wiki_names, weights):
    res = {}
    for n in wiki_names:
        for k in WIKI_BIOMES[n]:
            res[k] = round(weights[(mid, k)], 4)
    return res


def flow(v):
    """Однострочный YAML (как в прежнем файле): списки/словари в стиле JSON, строки в кавычках."""
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, (int, float)):
        return repr(v)
    if isinstance(v, str):
        return '"' + v.replace("\\", "\\\\").replace('"', '\\"') + '"'
    if isinstance(v, list):
        return "[" + ", ".join(flow(x) for x in v) + "]"
    if isinstance(v, dict):
        return "{" + ", ".join(flow(k) + ": " + flow(x) for k, x in v.items()) + "}"
    raise TypeError(v)


def main():
    old = yaml.safe_load(open(MOBS, encoding="utf-8"))["mobs"]
    items = yaml.safe_load(open(ITEMS, encoding="utf-8"))
    items = items.get("items", items)
    missing = sorted({v for v in ITEM.values() if not v.startswith("vanilla:") and v not in items})
    if missing:
        sys.exit("нет в items.yml: " + ", ".join(missing))

    weights = biome_weights()
    mobs = {}  # id -> (комментарий, dict)
    for fam, tiers in WIKI.items():
        for tier in TIERS:
            wiki_b, rows = tiers[tier]
            mid = f"{fam}_{tier}"
            base = old[mid]
            m = {"name": f"{COLOR[tier]}{tier.capitalize()} {fam.capitalize()}", "family": fam, "tier": tier}
            m.update({k: base[k] for k in STAT_KEYS if k in base})
            m["drops"] = drops(rows)
            m["biomes"] = biomes(mid, wiki_b, weights)
            m["water"] = False
            m["spawn-weight"] = WEIGHT[tier]
            if fam == "yobo":
                m["split"] = f"angryyobo_{tier}"
            mobs[mid] = ("вики: " + ", ".join(wiki_b), m)
            if fam == "yobo":
                aid = f"angryyobo_{tier}"
                a = {"name": f"{COLOR[tier]}{tier.capitalize()} Angry Yobo", "family": "yobo", "tier": tier}
                a.update({k: old[aid][k] for k in STAT_KEYS if k in old[aid]})
                a["drops"] = drops(rows, angry=True)
                a["biomes"] = {}
                a["water"] = False
                a["spawn-weight"] = 0.0
                mobs[aid] = (f"рождается при ударе по {tier.capitalize()} Yobo (6 штук, раз в 30 с); сам не появляется", a)

    r = {k: v for k, v in old["rat"].items() if k not in ("drops", "biomes", "spawn-weight", "water")}
    r["drops"] = drops(RAT, vanilla=False)
    r["biomes"] = {}
    r["water"] = False
    r["spawn-weight"] = 0.0
    r["dungeon"] = True
    mobs["rat"] = ("только в подземелье (Канализация), спавнит DungeonService", r)

    lines = [
        "# СГЕНЕРИРОВАНО tools/gen_mobs_wiki.py по вики VimeWorld «Мобы» (лут, биомы); характеристики — из оригинального CivCraft.",
        "# Кастомные мобы заменяют ванильных враждебных (mobs.disable-vanilla-hostiles в config.yml).",
        "# entity — тип Bukkit; health/damage/armor/speed — атрибуты; xp — опыт [мин, макс]; drops: item — предмет CivNext (items.yml),",
        "# vanilla — материал Bukkit, chance — шанс 0..1 (каждая строка бросается отдельно);",
        "# biomes — {ключ биома 26.x: вес}, где моб появляется сам; вес сравнивается с весами других мобов этого биома",
        "#   ({} или [] — сам не появляется: только через split/подземелье/команды; список без весов — вес = spawn-weight);",
        "# water — только в воде; spawn-weight — справочный вес уровня (Lesser 1, Greater 0.3, Elite 0.1, Brutal 0.05);",
        "# split — кого рождает удар (Yobo); pure-damage — удар по игроку наносит ровно damage, игнорируя броню (крыса); blast — не кидает зелья, бьёт направленным взрывом с фикс. уроном damage (Ruffian).",
        "mobs:",
    ]
    for mid, (comment, m) in mobs.items():
        lines.append(f"  # {comment}")
        lines.append(f"  {mid}:")
        for k, v in m.items():
            lines.append(f"    {k}: {flow(v)}")
    with open(MOBS, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")

    # сводка: какие мобы в каком биоме
    by_biome = {}
    for mid, (_, m) in mobs.items():
        for b in m["biomes"]:
            by_biome.setdefault(b, []).append(mid)
    for b in sorted(by_biome):
        tot = sum(mobs[i][1]["biomes"][b] for i in by_biome[b])
        print(f"{b:26} " + ", ".join(f"{i} {100 * mobs[i][1]['biomes'][b] / tot:.0f}%" for i in by_biome[b]))
    print(f"мобов: {len(mobs)}")


if __name__ == "__main__":
    main()
