#!/usr/bin/env bash
# Gate 0 input preparation. Safe to rerun: every step skips work whose output exists.
# Stops at the first failure with a clear message. Never disables TLS checks.
set -euo pipefail

ROOT=/c/lbp
cd "$ROOT"
IN=$ROOT/input
RPCS3_DIR=$ROOT/tools/rpcs3
RPCS3=$RPCS3_DIR/rpcs3.exe
TITLE=BCUS98208
DL=$ROOT/tools/downloads

die()  { echo "STOP: $*" >&2; exit 1; }
step() { echo; echo "== $* =="; }

# Python 3.12, isolated (-I) so nothing in the cwd or user site can be imported.
if py -3.12 -c '' 2>/dev/null; then PY=(py -3.12 -I -X utf8)
elif [ -x "$(cygpath "$LOCALAPPDATA")/Programs/Python/Python312/python.exe" ]; then
    PY=("$(cygpath "$LOCALAPPDATA")/Programs/Python/Python312/python.exe" -I -X utf8)
else die "Python 3.12 not found: winget install -e --id Python.Python.3.12"; fi
"${PY[@]}" scripts/sfo.py --selftest >/dev/null || die "sfo.py selftest failed"

# fetch URL DEST WHAT [SHA256] [PROTO]: strict-TLS download, optional hash check, logged in INSTALLED.md.
# PROTO defaults to https only; '=http' is used once, for Sony's firmware host (approved by the user).
fetch() {
    local url=$1 dest=$2 what=$3 want=${4:-} proto=${5:-=https}
    mkdir -p "$(dirname "$dest")"
    curl -fsSL --proto "$proto" --proto-redir "$proto" --tlsv1.2 --retry 2 -o "$dest.part" "$url" \
        || die "download failed (TLS or HTTP error): $url"
    local got; got=$(sha256sum "$dest.part" | cut -d' ' -f1)
    if [ -n "$want" ] && [ "$got" != "$want" ]; then
        rm -f "$dest.part"; die "SHA-256 mismatch for $url: got $got, expected $want"
    fi
    mv "$dest.part" "$dest"
    [ -f INSTALLED.md ] || printf '# Downloads\n\n| What | URL | SHA-256 | Where |\n|---|---|---|---|\n' > INSTALLED.md
    echo "| $what | $url | \`$got\` | \`${dest#$ROOT/}\` |" >> INSTALLED.md
}

# run_rpcs3 SECONDS DONE_REGEX ARGS...: run RPCS3 until it exits, its log matches DONE_REGEX (empty:
# don't watch), or SECONDS pass. RPCS3 keeps its window open after finishing, so closing it is not a
# failure: every caller judges success by the files on disk afterwards.
run_rpcs3() {
    local limit=$1 done_re=$2; shift 2
    local log=$RPCS3_DIR/log/RPCS3.log t=0
    # A force-killed RPCS3 leaves its lock file, and the next start then refuses to run.
    tasklist //FI "IMAGENAME eq rpcs3.exe" | grep -qi rpcs3.exe || rm -f "$RPCS3_DIR/RPCS3.buf"
    rm -f "$log"   # so the done-check can't match the previous run's log
    "$RPCS3" "$@" &
    local pid=$!
    while kill -0 "$pid" 2>/dev/null && [ "$t" -lt "$limit" ]; do
        if [ -n "$done_re" ] && grep -q "$done_re" "$log" 2>/dev/null; then
            sleep 2   # let RPCS3 finish its post-install bookkeeping
            break
        fi
        sleep 1; t=$((t + 1))
    done
    if kill -0 "$pid" 2>/dev/null; then
        taskkill //IM rpcs3.exe //F >/dev/null 2>&1 || true
        [ "$t" -ge "$limit" ] && echo "note: rpcs3 $* still open after ${limit}s; closed it, checking its output" >&2
    fi
    wait "$pid" 2>/dev/null || true
    return 0
}

step "1. Disc"
if [ ! -f "$IN/disc/PS3_GAME/PARAM.SFO" ]; then
    # shortcut: no ISO extraction yet (needs full 7-Zip for ISO9660); add it if someone ships an ISO.
    [ -f "$IN/disc.iso" ] && die "input/disc.iso found but ISO extraction isn't implemented: extract it with 7-Zip into input/disc/"
    die "no disc dump: input/disc/PS3_GAME/PARAM.SFO is missing"
fi
disc_id=$("${PY[@]}" scripts/sfo.py "$IN/disc/PS3_GAME/PARAM.SFO" TITLE_ID)
[ "$disc_id" = "$TITLE" ] || die "disc TITLE_ID is '$disc_id', expected $TITLE (hard stop)"
echo "disc TITLE_ID=$disc_id APP_VER=$("${PY[@]}" scripts/sfo.py "$IN/disc/PS3_GAME/PARAM.SFO" APP_VER)"

step "2. RPCS3"
if [ ! -x "$RPCS3" ]; then
    [ -x "$DL/7zr.exe" ] || fetch https://www.7-zip.org/a/7zr.exe "$DL/7zr.exe" "7-Zip standalone console (7zr)"
    rel=$(curl -fsSL --proto '=https' https://api.github.com/repos/RPCS3/rpcs3-binaries-win/releases/latest) \
        || die "GitHub API unreachable"
    read -r url sha < <(printf '%s' "$rel" | "${PY[@]}" -c '
import json, sys
a = [x for x in json.load(sys.stdin)["assets"] if x["name"].endswith("_win64_msvc.7z")][0]
print(a["browser_download_url"], a["digest"].removeprefix("sha256:"))' | tr -d '\r')
    [ -n "$sha" ] || die "RPCS3 release has no published SHA-256"
    fetch "$url" "$DL/$(basename "$url")" "RPCS3 (Windows, portable)" "$sha"
    mkdir -p "$RPCS3_DIR"
    "$DL/7zr.exe" x -y -o"$(cygpath -w "$RPCS3_DIR")" "$(cygpath -w "$DL/$(basename "$url")")" >/dev/null
fi
[ -x "$RPCS3" ] || die "rpcs3.exe missing after unpack"
# VC++ runtime: check the registry; install only if missing.
reg query 'HKLM\SOFTWARE\Microsoft\VisualStudio\14.0\VC\Runtimes\x64' //v Installed 2>/dev/null | grep -q 0x1 \
    || die "Microsoft VC++ x64 runtime missing: install https://aka.ms/vs/17/release/vc_redist.x64.exe"
echo "RPCS3: $(ls "$DL"/rpcs3-*.7z 2>/dev/null | xargs -n1 basename | tail -1)"

step "3. PS3 system software"
mkdir -p "$RPCS3_DIR/log"
if [ ! -f "$RPCS3_DIR/dev_flash/vsh/etc/version.txt" ]; then
    if [ ! -f "$IN/PS3UPDAT.PUP" ]; then
        # Sony's page is HTTPS-verified, but the PUP link on it is plain HTTP and the host's HTTPS
        # certificate is for another name. User approved: take the link from the page, allow http
        # for that one host, and rely on RPCS3's PUP hash validation at install.
        page=$(curl -fsSL --proto '=https' https://www.playstation.com/en-us/support/hardware/ps3/system-software/) \
            || die "Sony's PS3 system software page failed to load over HTTPS"
        pup_url=$(printf '%s' "$page" | grep -oE 'https?://dus01\.ps3\.update\.playstation\.net/update/ps3/image/[a-z]+/[0-9_]+_[0-9a-f]{32}/PS3UPDAT\.PUP' | head -1)
        [ -n "$pup_url" ] || die "no dus01.ps3.update.playstation.net PS3UPDAT.PUP link on Sony's page"
        fetch "$pup_url" "$IN/PS3UPDAT.PUP" "PS3 system software (link from playstation.com, served over HTTP)" "" '=http'
        # The 32-hex folder name looks like an MD5 of the file: report it, but RPCS3's check is the gate.
        dir_hash=$(echo "$pup_url" | grep -oE '[0-9a-f]{32}')
        echo "PUP md5=$(md5sum "$IN/PS3UPDAT.PUP" | cut -d' ' -f1) url-folder-hash=$dir_hash"
    fi
    run_rpcs3 600 "" --installfw "$(cygpath -w "$IN/PS3UPDAT.PUP")"
    if [ ! -f "$RPCS3_DIR/dev_flash/vsh/etc/version.txt" ]; then
        grep -iE 'pup|firmware' "$RPCS3_DIR/log/RPCS3.log" 2>/dev/null | tail -20 >&2 || true
        die "firmware install failed or was rejected by RPCS3 (log lines above)"
    fi
fi
echo "firmware: $(tr -d '\r' < "$RPCS3_DIR/dev_flash/vsh/etc/version.txt" | head -1)"

step "4. Game updates"
# Sony's update XML fails TLS (private CA), so per the user: PKGs are placed by hand in input/updates/
# and each is verified by its own built-in SHA-1 and header (scripts/pkg_check.py), then installed
# oldest first by the -A<version>- tag in Sony's file name. The target version is 01.30.
HDD_GAME=$RPCS3_DIR/dev_hdd0/game/$TITLE
UPD=$IN/updates
TARGET_VER=01.30
"${PY[@]}" scripts/pkg_check.py --selftest >/dev/null || die "pkg_check.py selftest failed"
mapfile -t pkgs < <(cd "$UPD" && ls -- *.pkg 2>/dev/null | sed -nE 's/.*-A([0-9]{4})-.*/\1 &/p' | sort -n | cut -d' ' -f2-)
[ "${#pkgs[@]}" -gt 0 ] || die "no update PKGs with an -A<version>- tag in input/updates/"
[ "$(ls "$UPD"/*.pkg | wc -l)" = "${#pkgs[@]}" ] || die "a PKG in input/updates/ has no -A<version>- tag in its name; keep Sony's file names"
for name in "${pkgs[@]}"; do
    pkg=$UPD/$name
    cid=$("${PY[@]}" scripts/pkg_check.py "$pkg" | tr -d '\r' | sed -n 's/^content_id=//p') \
        || die "$name failed its built-in hash or header check (fatal)"
    [[ "$cid" == *"-${TITLE}_"* ]] || die "$name is for $cid, not $TITLE: remove it from input/updates/ (hard stop)"
    # Install only what the installed game doesn't have yet: compare APP_VER (01.19 -> 119) to the
    # PKG's -A0119- tag. Reruns then skip done PKGs without any marker files.
    pkg_ver=$((10#$(echo "$name" | sed -nE 's/.*-A([0-9]{4})-.*/\1/p')))
    before=$("${PY[@]}" scripts/sfo.py "$HDD_GAME/PARAM.SFO" APP_VER 2>/dev/null | tr -d '\r.' || true)
    [ -n "$before" ] && [ $((10#$before)) -ge "$pkg_ver" ] && { echo "already at or past $name"; continue; }
    run_rpcs3 600 'GUI: Successfully installed' --installpkg "$(cygpath -w "$pkg")"
    ver=$("${PY[@]}" scripts/sfo.py "$HDD_GAME/PARAM.SFO" APP_VER 2>/dev/null | tr -d '\r.') \
        || die "$name: install produced no dev_hdd0/game/$TITLE/PARAM.SFO (manual fallback: install it from RPCS3's File menu)"
    [ $((10#$ver)) -eq "$pkg_ver" ] || die "$name: APP_VER is $ver after install, expected $pkg_ver (manual fallback: RPCS3 File > Install Packages/Raps/Edats)"
    echo "installed $name: APP_VER ${before:-none} -> $ver"
done
final_ver=$("${PY[@]}" scripts/sfo.py "$HDD_GAME/PARAM.SFO" APP_VER | tr -d '\r')
[ "$final_ver" = "$TARGET_VER" ] || die "after all updates APP_VER is $final_ver, expected $TARGET_VER"
echo "update APP_VER=$final_ver"

step "5. hdd0 copy"
mkdir -p "$IN/hdd0/game"
rm -rf "$IN/hdd0/game/$TITLE"   # inside C:\lbp\input only; refreshed from RPCS3's install every run
cp -r "$HDD_GAME" "$IN/hdd0/game/$TITLE"

step "6. Decrypt"
# rpcs3 --decrypt writes next to its input: EBOOT.BIN -> EBOOT.elf, libsre.sprx -> libsre.prx
is_elf() { [ "$(head -c 4 "$1" | od -An -tx1 | tr -d ' \n')" = 7f454c46 ]; }
if [ ! -f "$IN/EBOOT.ELF" ]; then
    cp "$IN/hdd0/game/$TITLE/USRDIR/EBOOT.BIN" "$IN/EBOOT.BIN"
    run_rpcs3 120 "" --decrypt "$(cygpath -w "$IN/EBOOT.BIN")"
    [ -f "$IN/EBOOT.elf" ] || die "decrypt produced no input/EBOOT.elf"
    mv "$IN/EBOOT.elf" "$IN/EBOOT.ELF.tmp" && mv "$IN/EBOOT.ELF.tmp" "$IN/EBOOT.ELF"  # case-only rename on NTFS
fi
is_elf "$IN/EBOOT.ELF" || die "input/EBOOT.ELF does not start with \\x7FELF"
if [ ! -f "$IN/libsre.prx" ]; then
    cp "$RPCS3_DIR/dev_flash/sys/external/libsre.sprx" "$IN/libsre.sprx"
    run_rpcs3 120 "" --decrypt "$(cygpath -w "$IN/libsre.sprx")"
    [ -f "$IN/libsre.prx" ] || die "decrypt produced no input/libsre.prx"
fi
is_elf "$IN/libsre.prx" || die "input/libsre.prx does not start with \\x7FELF"
echo "EBOOT.ELF sha256=$(sha256sum "$IN/EBOOT.ELF" | cut -d' ' -f1)"
echo "prepare_inputs: done"
