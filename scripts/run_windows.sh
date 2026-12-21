#!/usr/bin/env bash
# Gate 2 run: lbp.exe on the decrypted 1.30 EBOOT with the Vulkan backend.
# run/hdd0 is a fresh copy of input/hdd0 every run, so saves never touch the inputs.
# Usage: scripts/run_windows.sh [SECONDS]   (default 300; the window is closed after that)
set -euo pipefail
cd /c/lbp
die() { echo "STOP: $*" >&2; exit 1; }
EXE=game/build-win/lbp.exe
[ -x "$EXE" ] || die "no $EXE: run scripts/build_windows.sh"
SECS=${1:-300}

HDD0=run/hdd0
rm -rf "${HDD0:?}" run/hdd1
cp -r input/hdd0 "$HDD0"
mkdir -p run/hdd1 run/logs run/shots

export PS3_VFS_ROOT=C:/lbp/input/disc PS3_HDD0_ROOT=C:/lbp/run/hdd0 PS3_HDD1_ROOT=C:/lbp/run/hdd1 \
    PS3_DEV_FLASH=C:/lbp/tools/rpcs3/dev_flash \
    PS3RECOMP_VK_WINDOW=1 PS3RECOMP_VK_GUEST_PROGRAMS=1 PS3RECOMP_VK_FPS=1 \
    PS3_TITLE=LittleBigPlanet PS3_GAME_BOOT_PATCH=1 PS3_HLE_TRACE=200 ${SPU_DUMP_MISS:+SPU_DUMP_MISS=$SPU_DUMP_MISS} \
    GCM_SEMA_ACQUIRE=${GCM_SEMA_ACQUIRE:-1} GCM_SEMA_ACQUIRE_MS=${GCM_SEMA_ACQUIRE_MS:-2000} VK_DRAW_BATCH=${VK_DRAW_BATCH:-1}   # 30 fps flip gate, see game/main.cpp
log=run/logs/boot-$(date +%Y%m%d-%H%M%S).log
echo "log: $log"
timeout "$SECS" "$EXE" C:/lbp/input/EBOOT.ELF > "$log" 2>&1 || echo "exit $? (124 = stopped after ${SECS}s)"
grep -nE "title id|backend init|dispatching entry|RSX FPS" "$log" | head -20 || true
