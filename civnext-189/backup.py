#!/usr/bin/env python3
"""
Бэкап сервера с ротацией. Запускается скриптом start.* перед каждым стартом,
то есть когда сервер ОСТАНОВЛЕН — файлы мира в этот момент согласованы.

Вручную (только при остановленном сервере!):
  python backup.py --keep 10
"""
import argparse
import datetime
import zipfile
from pathlib import Path

INCLUDE = ["world", "world_nether", "world_the_end", "plugins", "server.properties",
           "whitelist.json", "ops.json", "banned-players.json", "banned-ips.json"]
SKIP_SUFFIXES = {".jar", ".part"}         # jar-ы плагинов скачиваются заново
SKIP_DIRS = {"backups", "cache", "libraries", "versions", "logs"}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--keep", type=int, default=10)
    ap.add_argument("--dest", default="backups")
    a = ap.parse_args()

    root = Path(__file__).resolve().parent
    if not (root / "world").exists():
        print("[backup] мира ещё нет — пропускаю")
        return
    dest = (root / a.dest)
    dest.mkdir(exist_ok=True)
    name = dest / ("backup-" + datetime.datetime.now().strftime("%Y%m%d-%H%M%S") + ".zip")
    count = 0
    with zipfile.ZipFile(name, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for item in INCLUDE:
            p = root / item
            if p.is_file():
                z.write(p, p.relative_to(root))
                count += 1
            elif p.is_dir():
                for f in p.rglob("*"):
                    if not f.is_file() or f.suffix in SKIP_SUFFIXES:
                        continue
                    if any(part in SKIP_DIRS for part in f.relative_to(root).parts):
                        continue
                    if f.name == "session.lock":
                        continue
                    z.write(f, f.relative_to(root))
                    count += 1
    size = name.stat().st_size / 1024 / 1024
    print(f"[backup] {name.name}: {count} файлов, {size:.1f} МБ")

    olds = sorted(dest.glob("backup-*.zip"))
    for old in olds[:-a.keep] if a.keep > 0 else []:
        old.unlink()
        print(f"[backup] удалён старый {old.name}")


if __name__ == "__main__":
    main()
