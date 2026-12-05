#!/usr/bin/env bash
# Gate 0 step 4: boot the game in RPCS3 with networking off and the most verbose log, for SECONDS
# (default 180), then copy RPCS3.log to input/rpcs3.log. RPCS3 picks up the installed 1.30 update.
set -euo pipefail
cd /c/lbp
R=tools/rpcs3
SECONDS_TO_RUN=${1:-180}
[ -f "$R/config/config.yml" ] && [ -f "$R/GuiConfigs/CurrentSettings.ini" ] || { echo "STOP: RPCS3 config files missing" >&2; exit 1; }
# Online stays off (rule 4) and the logger records everything (7 = Trace).
sed -i 's/^\(  Internet enabled:\).*/\1 Disconnected/' "$R/config/config.yml"
sed -i '/^\[Logger\]/,/^\[/ s/^level=.*/level=7/' "$R/GuiConfigs/CurrentSettings.ini"
grep -q '^  Internet enabled: Disconnected' "$R/config/config.yml" || { echo "STOP: could not set network to Disconnected" >&2; exit 1; }
grep -q '^level=7' "$R/GuiConfigs/CurrentSettings.ini" || { echo "STOP: could not set log level" >&2; exit 1; }

# A force-killed RPCS3 leaves its lock file, and the next start then refuses to run.
tasklist //FI "IMAGENAME eq rpcs3.exe" | grep -qi rpcs3.exe && { echo "STOP: close the running RPCS3 first" >&2; exit 1; }
rm -f "$R/RPCS3.buf"
timeout "$SECONDS_TO_RUN" "$R/rpcs3.exe" --no-gui "$(cygpath -w input/disc/PS3_GAME/USRDIR/EBOOT.BIN)" || true
taskkill //IM rpcs3.exe //F >/dev/null 2>&1 || true
[ -s "$R/log/RPCS3.log" ] || { echo "STOP: no RPCS3.log written" >&2; exit 1; }
cp "$R/log/RPCS3.log" input/rpcs3.log
echo "input/rpcs3.log: $(wc -l < input/rpcs3.log) lines"
