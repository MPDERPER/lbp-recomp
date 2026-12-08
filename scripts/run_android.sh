#!/usr/bin/env bash
# Gate 3: run the installed APK on a device for SECONDS, then save logcat, the game's own log and a
# screenshot of the game's display.   scripts/run_android.sh [SECONDS] [SERIAL]
# Files must already be in /sdcard/Android/data/com.lbp.recomp/files (EBOOT.ELF, disc/, hdd0/, hdd1/,
# dev_flash/); test switches go in files/env.txt as KEY=VALUE lines.
set -euo pipefail
cd /c/lbp
export MSYS_NO_PATHCONV=1
SECS=${1:-90}
SERIAL=${2:-$(toolchains/android-sdk/platform-tools/adb.exe devices | awk 'NR>1 && $2=="device"{print $1; exit}')}
[ -n "$SERIAL" ] || { echo "no authorized device"; exit 1; }
A="toolchains/android-sdk/platform-tools/adb.exe -s $SERIAL"
PKG=com.lbp.recomp D=/sdcard/Android/data/com.lbp.recomp/files
STAMP=$(date +%Y%m%d-%H%M%S)
mkdir -p run/logs run/shots

# More than one display (the Thor): launch on the 1920x1080 one so the game never opens on the small screen.
DISP=$($A shell dumpsys display | tr -d '\r' | awk '/mDisplayId=/{id=$0; sub(/.*mDisplayId=/,"",id)} /mBaseDisplayInfo=.*1920 x 1080|mBaseDisplayInfo=.*1080 x 1920/ && !done {print id; done=1}')
NDISP=$($A shell dumpsys display | tr -d '\r' | grep -c 'DisplayDeviceInfo{')
LAUNCH="am start -n $PKG/.LbpActivity"
[ "$NDISP" -gt 1 ] && [ -n "$DISP" ] && LAUNCH="am start --display $DISP -n $PKG/.LbpActivity"
echo "device $SERIAL, $NDISP display(s), launching: $LAUNCH"

$A shell am force-stop $PKG
$A logcat -c
$A shell $LAUNCH
powershell -NoProfile -Command "Start-Sleep $SECS"

# screencap -d takes the physical display id; SurfaceFlinger lists them in logical-display order.
PHYS=$($A shell dumpsys SurfaceFlinger --display-id | tr -d '\r' | awk -v n="${DISP:-0}" 'NR==n+1{sub(/^Display /,""); print $1}')
$A exec-out screencap -p ${PHYS:+-d $PHYS} > "run/shots/android-$STAMP.png" || true
$A logcat -d > run/logcat.txt
$A shell cat $D/log.txt > "run/logs/android-$STAMP.log" || true
$A shell am force-stop $PKG
echo "log: run/logs/android-$STAMP.log ($(wc -l < "run/logs/android-$STAMP.log") lines), logcat: run/logcat.txt, shot: run/shots/android-$STAMP.png"
