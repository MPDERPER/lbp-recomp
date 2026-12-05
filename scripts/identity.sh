#!/usr/bin/env bash
# Gate 0 step 3: print the game's identity and write versions/profiles.json (RACiT's format).
# Every value is read from the files; nothing is typed by hand.
set -euo pipefail
cd /c/lbp
PY=("$(cygpath "$LOCALAPPDATA")/Programs/Python/Python312/python.exe" -I -X utf8)
sfo() { "${PY[@]}" scripts/sfo.py "$1" "$2" | tr -d '\r'; }
disc=input/disc/PS3_GAME/PARAM.SFO
upd=input/hdd0/game/BCUS98208/PARAM.SFO
elf=input/EBOOT.ELF
for f in "$disc" "$upd" "$elf"; do [ -f "$f" ] || { echo "STOP: $f missing: run scripts/prepare_inputs.sh" >&2; exit 1; }; done

title=$(sfo "$upd" TITLE_ID)
ver=$(sfo "$upd" APP_VER)
sha=$(sha256sum "$elf" | cut -d' ' -f1)
echo "disc:   TITLE_ID=$(sfo "$disc" TITLE_ID) APP_VER=$(sfo "$disc" APP_VER)"
echo "update: TITLE_ID=$title APP_VER=$ver"
echo "EBOOT.ELF sha256=$sha"
[ "$title" = BCUS98208 ] || { echo "STOP: update TITLE_ID is $title" >&2; exit 1; }

mkdir -p versions
"${PY[@]}" - "$title" "${ver#0}" "$sha" > versions/profiles.json <<'EOF'
import json, sys
title, ver, sha = sys.argv[1:]
print(json.dumps({"schema": 1, "profiles": [{
    "id": f"{title}-{ver}", "title_id": title, "app_version": ver, "elf_sha256": sha,
    "buildable": True, "status": "NA GOTY disc with official updates to 1.30: the only EBOOT hooks may patch"}]}, indent=2))
EOF
cat versions/profiles.json
