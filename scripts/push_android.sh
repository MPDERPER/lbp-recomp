#!/usr/bin/env bash
# Gate 3: copy the game files from your dump into the app's folder on a device.
#   scripts/push_android.sh [SERIAL]      (install the APK and launch it once first: that creates the folder)
# adb push's own folder creation (secure_mkdirs) is refused inside /sdcard/Android/data/<package>,
# while a plain mkdir from adb shell works, so the directory tree is created first and push only copies.
set -euo pipefail
cd /c/lbp
export MSYS_NO_PATHCONV=1
SERIAL=${1:-$(toolchains/android-sdk/platform-tools/adb.exe devices | awk 'NR>1 && $2=="device"{print $1; exit}')}
[ -n "$SERIAL" ] || { echo "no authorized device"; exit 1; }
A="toolchains/android-sdk/platform-tools/adb.exe -s $SERIAL"
D=/sdcard/Android/data/com.lbp.recomp/files
$A shell "[ -d $D ]" || { echo "$D missing: install the APK and launch it once"; exit 1; }

MK=run/android-mkdirs.sh
{ echo "mkdir -p '$D/hdd1'"
  { (cd tools/rpcs3 && find dev_flash -type d); (cd input && find hdd0 disc -type d); } |
      sed "s/'/'\\\\''/g; s#^#mkdir -p '$D/#; s#\$#'#"; } > $MK
$A push $MK /data/local/tmp/lbp-mkdirs.sh > /dev/null
$A shell sh /data/local/tmp/lbp-mkdirs.sh
$A shell rm /data/local/tmp/lbp-mkdirs.sh

$A push input/EBOOT.ELF $D/ | tail -1
$A push tools/rpcs3/dev_flash $D/ | tail -1
$A push input/hdd0 $D/ | tail -1
$A push input/disc $D/ | tail -1
$A shell du -sh $D/disc $D/hdd0 $D/dev_flash
