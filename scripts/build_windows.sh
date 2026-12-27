#!/usr/bin/env bash
# Gate 2 Windows build: lbp.exe with the Vulkan RSX backend, built by zig's clang (no Visual Studio).
#   1 pin Vulkan-Headers and glslang (+ the SPIRV-Tools/Headers glslang's known_good.json names)
#   2 build and install glslang into tools/glslang-win (guest shader programs need it)
#   3 configure game/ (from ps3recomp templates/project) with Ninja, Release, PS3RECOMP_RSX_VULKAN=ON
#   4 build with -j4 (JOBS=); extra args are passed to the build, e.g. --target ps3recomp_runtime
# Versions: Vulkan-Headers and glslang are the commits RACiT pins. Safe to rerun.
set -euo pipefail
cd /c/lbp
die() { echo "STOP: $*" >&2; exit 1; }
export PATH="/c/lbp/tools/venv/Scripts:$PATH"
TC=C:/lbp/windows/toolchain/zig-windows.cmake
JOBS=${JOBS:-4}
[ -x tools/venv/Scripts/cmake.exe ] || die "no cmake in tools/venv: run scripts/setup_windows.sh"

# pin DIR REPO COMMIT: shallow fetch of one commit over verified HTTPS, logged in INSTALLED.md.
pin() {
    local dir=$1 repo=$2 sha=$3
    if [ "$(git -C "$dir" rev-parse HEAD 2>/dev/null || true)" = "$sha" ]; then return 0; fi
    [ -e "$dir" ] && die "$dir exists but is not at $sha; move it aside yourself"
    git init -q "$dir"
    git -C "$dir" remote add origin "https://github.com/$repo"
    git -C "$dir" -c core.autocrlf=false -c core.longpaths=true fetch -q --depth 1 origin "$sha"
    git -C "$dir" -c core.autocrlf=false -c core.longpaths=true checkout -q FETCH_HEAD
    [ "$(git -C "$dir" rev-parse HEAD)" = "$sha" ] || die "$dir did not check out $sha"
    echo "| $repo (git) | https://github.com/$repo | commit \`$sha\` | \`$dir\` |" >> INSTALLED.md
    echo "pinned $dir at ${sha:0:12}"
}

echo "== 1 sources"
pin tools/Vulkan-Headers KhronosGroup/Vulkan-Headers c46850864f4661461b0f6cb9922c058ffea4915e
pin tools/glslang-src    KhronosGroup/glslang        2fbed5e1fb43a1c480fe020e3bb686a31010989a
# known_good.json: {"commits": [{"name": ..., "subrepo": "Owner/Repo", "commit": ...}]}
kg() { tools/venv/Scripts/python.exe -I -c 'import json,sys
for r in json.load(open(sys.argv[1]))["commits"]:
    if r["name"] == sys.argv[2]: print(r["subrepo"] + " " + r["commit"])' tools/glslang-src/known_good.json "$1" | tr -d '\r'; }
read -r st_repo st_sha <<< "$(kg spirv-tools)"
read -r sh_repo sh_sha <<< "$(kg spirv-tools/external/spirv-headers)"
[ -n "$st_sha" ] && [ -n "$sh_sha" ] || die "could not read SPIRV-Tools/Headers commits from known_good.json"
pin tools/glslang-src/External/spirv-tools                         "$st_repo" "$st_sha"
pin tools/glslang-src/External/spirv-tools/external/spirv-headers  "$sh_repo" "$sh_sha"

pin tools/SDL2-src libsdl-org/SDL 5d249570393f7a37e037abf22cd6012a4cc56a71   # release-2.32.10, as RACiT
pin tools/adrenotools-src bylaws/libadrenotools 8fae8ce254dfc1344527e05301e43f37dea2df80   # Android only; its submodule:
rmdir tools/adrenotools-src/lib/linkernsbypass 2>/dev/null || true      # the empty folder Git leaves for it
pin tools/adrenotools-src/lib/linkernsbypass bylaws/liblinkernsbypass aa3975893d83ef1bc84c321ec60c65fbf1287887

echo "== 2 SDL2 (static, for game controllers) and glslang"
if [ ! -f tools/sdl2-win/lib/libSDL2.a ]; then
    cmake -S tools/SDL2-src -B tools/sdl2-win-build -G Ninja -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_TOOLCHAIN_FILE="$TC" -DCMAKE_INSTALL_PREFIX=C:/lbp/tools/sdl2-win \
        -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_TEST=OFF \
        > run/sdl2-config.log 2>&1 || { tail -20 run/sdl2-config.log; die "SDL2 configure failed"; }
    cmake --build tools/sdl2-win-build -j "$JOBS" --target install \
        > run/sdl2-build.log 2>&1 || { tail -30 run/sdl2-build.log; die "SDL2 build failed"; }
fi
echo "SDL2 installed in tools/sdl2-win"
if [ ! -f tools/glslang-win/lib/cmake/glslang/glslang-config.cmake ]; then
    cmake -S tools/glslang-src -B tools/glslang-build -G Ninja -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_TOOLCHAIN_FILE="$TC" -DCMAKE_INSTALL_PREFIX=C:/lbp/tools/glslang-win \
        -DENABLE_OPT=ON -DENABLE_HLSL=ON -DENABLE_GLSLANG_BINARIES=OFF -DGLSLANG_TESTS=OFF \
        -DBUILD_SHARED_LIBS=OFF -DSPIRV_SKIP_TESTS=ON -DSPIRV_SKIP_EXECUTABLES=ON \
        -DCMAKE_PROJECT_spirv-tools_INCLUDE=C:/lbp/windows/toolchain/spirv-tools-zig.cmake \
        > run/glslang-config.log 2>&1 || { tail -20 run/glslang-config.log; die "glslang configure failed"; }
    cmake --build tools/glslang-build -j "$JOBS" --target install \
        > run/glslang-build.log 2>&1 || { tail -30 run/glslang-build.log; die "glslang build failed"; }
fi
echo "glslang installed in tools/glslang-win"

echo "== 3 patch ps3recomp, configure game"
# Every ps3recomp change lives in patches/ps3recomp-lbp.patch; apply it once, refuse a tree that has neither.
P=C:/lbp/patches/ps3recomp-lbp.patch
if git -C tools/ps3recomp apply --check "$P" 2>/dev/null; then
    git -C tools/ps3recomp apply "$P" && echo "applied patches/ps3recomp-lbp.patch"
elif ! git -C tools/ps3recomp apply --reverse --check "$P" 2>/dev/null; then
    die "patches/ps3recomp-lbp.patch neither applies nor is applied in tools/ps3recomp"
fi
# -O1 for the lifted PPU TUs (the template's own choice; Release would give -O3). The runtime and
# SPU sources set -O2 themselves. Changing these later recompiles all 140 chunks.
cmake -S game -B game/build-win -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$TC" \
    -DPS3RECOMP_RSX_VULKAN=ON -DPS3RECOMP_BUILD_TESTS=OFF \
    -DPS3RECOMP_VULKAN_INCLUDE_DIR=C:/lbp/tools/Vulkan-Headers/include \
    "-DCMAKE_PREFIX_PATH=C:/lbp/tools/glslang-win;C:/lbp/tools/sdl2-win" \
    -DCMAKE_CXX_FLAGS_RELEASE="-O1 -DNDEBUG" -DCMAKE_C_FLAGS_RELEASE="-O2 -DNDEBUG" \
    -DCMAKE_C_FLAGS="-Wno-error=date-time" -DCMAKE_CXX_FLAGS="-Wno-error=date-time" \
    > run/game-config.log 2>&1 || { tail -30 run/game-config.log; die "game configure failed"; }
grep -E 'Lifted SPU|glslang|Vulkan' run/game-config.log || true
grep -q 'glslang not found' run/game-config.log && die "configure did not find glslang (run/game-config.log)"

echo "== 4 build (-j$JOBS) $*"
cmake --build game/build-win -j "$JOBS" "$@" > run/build-win.log 2>&1 \
    || { grep -E 'error|FAILED' run/build-win.log | head -40; die "build failed (run/build-win.log)"; }
tail -2 run/build-win.log
