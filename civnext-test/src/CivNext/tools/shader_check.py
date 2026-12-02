"""Compiles the generated HUD vertex shaders with glslang, inlining vanilla #moj_import files like the client does.

Usage: python tools/shader_check.py build/hudcheck/hud-pack.zip path/to/glslang.exe
"""
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, "build", "hud-cache")
TARGETS = {"civnext_hud_1_21_6": "1.21.8", "civnext_hud_1_21_9": "1.21.11"}


def include(version, name):
    path = os.path.join(CACHE, "inc_%s_%s" % (version, name))
    if not os.path.exists(path):
        url = "https://raw.githubusercontent.com/misode/mcmeta/%s-assets/assets/minecraft/shaders/include/%s" % (version, name)
        with urllib.request.urlopen(url, timeout=60) as r, open(path, "wb") as f:
            f.write(r.read())
    return open(path, encoding="utf-8").read()


def expand(src, version):
    def repl(m):
        body = include(version, m.group(1).split(":")[-1])
        return re.sub(r"^\s*#version.*$", "", body, flags=re.M)

    return re.sub(r"^#moj_import <([^>]+)>", repl, src, flags=re.M)


def main():
    zf = zipfile.ZipFile(sys.argv[1])
    glslang = sys.argv[2]
    ok = True
    for directory, version in TARGETS.items():
        src = zf.read(directory + "/assets/minecraft/shaders/core/rendertype_text.vsh").decode("utf-8")
        with tempfile.NamedTemporaryFile("w", suffix=".vert", delete=False, encoding="utf-8") as f:
            f.write(expand(src, version))
        r = subprocess.run([glslang, "-S", "vert", f.name], capture_output=True, text=True)
        print(directory, "(%s)" % version, "OK" if r.returncode == 0 else "FAIL")
        if r.returncode != 0:
            ok = False
            print(r.stdout, r.stderr)
        os.unlink(f.name)
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
