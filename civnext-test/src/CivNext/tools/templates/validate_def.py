# -*- coding: utf-8 -*-
"""Проверка .def шаблона CivNext по реестру блоков Minecraft (blocks.json из Data Generator)."""
import json, sys, os, re, collections

BLOCKS = json.load(open(os.path.join(os.environ["TEMP"], "mcdata", "generated", "reports", "blocks.json"), encoding="utf-8"))


def parse_spec(spec):
    m = re.match(r"^([a-z0-9_:.]+)(\[(.*)\])?$", spec)
    if not m:
        return None, None
    name = m.group(1)
    props = {}
    if m.group(3):
        for kv in m.group(3).split(","):
            k, _, v = kv.partition("=")
            props[k] = v
    return name, props


def validate(path):
    errors = collections.Counter()
    examples = {}
    with open(path, encoding="utf-8") as f:
        header = f.readline().strip()
        sx, sy, sz = map(int, header.split(";"))
        n = 0
        seen = set()
        for ln, line in enumerate(f, 2):
            line = line.rstrip("\n")
            if not line.strip():
                continue
            n += 1
            pos, _, rest = line.partition(",")
            x, y, z = map(int, pos.split(":"))
            if not (0 <= x < sx and 0 <= y < sy and 0 <= z < sz):
                errors["out of bounds"] += 1; examples.setdefault("out of bounds", line); continue
            if (x, y, z) in seen:
                errors["duplicate position"] += 1; examples.setdefault("duplicate position", line)
            seen.add((x, y, z))
            # та же логика, что в DefTemplateParser плагина
            br = rest.find("[")
            comma = rest.find(",")
            if br >= 0 and (comma < 0 or br < comma):
                end = rest.find("]", br)
                if end < 0:
                    errors["unclosed ["] += 1; examples.setdefault("unclosed [", line); continue
                spec = rest[: end + 1]
            else:
                spec = rest if comma < 0 else rest[:comma]
            name, props = parse_spec(spec)
            if name is None:
                errors["bad spec syntax"] += 1; examples.setdefault("bad spec syntax", line); continue
            b = BLOCKS.get(name)
            if b is None:
                errors[f"unknown block {name}"] += 1; examples.setdefault(f"unknown block {name}", line); continue
            allowed = b.get("properties", {})
            for k, v in props.items():
                if k not in allowed:
                    key = f"unknown property {name}[{k}]"
                    errors[key] += 1; examples.setdefault(key, line)
                elif v not in allowed[k]:
                    key = f"bad value {name}[{k}={v}]"
                    errors[key] += 1; examples.setdefault(key, line)
    return header, n, errors, examples


if __name__ == "__main__":
    ok = True
    for p in sys.argv[1:]:
        header, n, errors, examples = validate(p)
        print(f"{os.path.basename(p)}: header={header} blocks={n} problems={sum(errors.values())}")
        for k, c in errors.most_common():
            ok = False
            print(f"   {c:6d} {k}   e.g. {examples[k]}")
    sys.exit(0 if ok else 1)
