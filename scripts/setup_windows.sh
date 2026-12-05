#!/usr/bin/env bash
# Gate 1 setup: a Python 3.12 venv in tools/venv with ps3recomp's tool requirements, plus the
# build tools the later gates use (ziglang, cmake, ninja), and a check that ps3recomp is checked
# out at its pinned commit. Safe to rerun.
# shortcut: Vulkan-Headers, glslang, zlib and SDL2 are not fetched yet; Gate 2 (first build) adds
# them if ps3recomp's own build doesn't already provide them.
set -euo pipefail
cd /c/lbp
die() { echo "STOP: $*" >&2; exit 1; }

PY312="$(cygpath "$LOCALAPPDATA")/Programs/Python/Python312/python.exe"
[ -x "$PY312" ] || die "Python 3.12 not found: winget install -e --id Python.Python.3.12"
VENV=tools/venv
[ -x "$VENV/Scripts/python.exe" ] || "$PY312" -m venv "$VENV"
VPY="$VENV/Scripts/python.exe"
"$VPY" -I -m pip install --quiet --disable-pip-version-check \
    -r tools/ps3recomp/requirements.txt -r tools/ps3recomp/tools/requirements.txt \
    ziglang cmake ninja

# ps3recomp must be at the commit PINS.md records (read from git when it was cloned).
want=$(sed -nE 's/^\| ps3recomp \|.*\| `([0-9a-f]{40})` \|$/\1/p' PINS.md)
got=$(git -C tools/ps3recomp rev-parse HEAD)
[ -n "$want" ] || die "no ps3recomp pin in PINS.md"
[ "$got" = "$want" ] || die "tools/ps3recomp is at $got, PINS.md pins $want"

"$VPY" -I -m pip freeze --disable-pip-version-check | grep -iE '^(capstone|construct|pycryptodome|tabulate|tqdm|ziglang|cmake|ninja)==' \
    | tr -d '\r' > tools/venv-freeze.txt
echo "venv ok: $("$VPY" --version | tr -d '\r'); ps3recomp at ${got:0:12}"
cat tools/venv-freeze.txt
