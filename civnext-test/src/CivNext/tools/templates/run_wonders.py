# -*- coding: utf-8 -*-
"""
Генерация, валидация и рендер всех переработанных чудес света.

  python run_wonders.py                 -> пишет в plugins/CivNext/templates/themes/default/wonders/<id>/
  python run_wonders.py <out_root>      -> пишет в <out_root>/<id>/ (для просмотра)
  python run_wonders.py <out_root> w_parthenon w_statue_of_zeus   -> только выбранные
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
THEME = r"D:\tr346\civnext-test\plugins\CivNext\templates\themes\default\wonders"
WONDERS = ["w_himeji_castle", "w_parthenon", "w_statue_of_zeus", "w_world_bank", "w_world_university",
           "w_eiffel_tower", "w_neuschwanstein", "w_angkor_wat", "w_burj_al_arab"]
GENERATORS = {"w_himeji_castle": "gen_himeji.py"}
ORIENTS = ["north", "east", "south", "west"]


def run(*args):
    r = subprocess.run([sys.executable] + list(args), cwd=HERE, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return r.returncode, (r.stdout or "") + (r.stderr or "")


def main():
    out_root = sys.argv[1] if len(sys.argv) > 1 else THEME
    only = sys.argv[2:] or WONDERS
    render_root = os.path.join(os.environ.get("TEMP", HERE), "wonders_render")
    failed = []
    for wid in only:
        gen = os.path.join(HERE, GENERATORS.get(wid, "gen_" + wid[2:] + ".py"))
        out = os.path.join(out_root, wid)
        os.makedirs(out, exist_ok=True)
        code, log = run(gen, out)
        stats = [ln for ln in log.splitlines() if ln.startswith("blocks") or "total" in ln.lower()][:1]
        if code != 0:
            print(f"[{wid}] GENERATOR FAILED\n{log}")
            failed.append(wid)
            continue
        files = [os.path.join(out, f"{wid}_{o}.def") for o in ORIENTS]
        code, log = run(os.path.join(HERE, "validate_def.py"), *files)
        problems = sum(int(ln.split("problems=")[1]) for ln in log.splitlines() if "problems=" in ln)
        header = next((ln.split("header=")[1].split()[0] for ln in log.splitlines() if "header=" in ln), "?")
        blocks = next((ln.split("blocks=")[1].split()[0] for ln in log.splitlines() if "blocks=" in ln), "?")
        if problems:
            print(f"[{wid}] {header} blocks={blocks} PROBLEMS={problems}\n{log}")
            failed.append(wid)
        else:
            print(f"[{wid}] {header} blocks={blocks} ok")
        rdir = os.path.join(render_root, wid)
        run(os.path.join(HERE, "render_def.py"), files[0], rdir)
    print("renders:", render_root)
    if failed:
        print("FAILED:", ", ".join(failed))
        sys.exit(1)


if __name__ == "__main__":
    main()
