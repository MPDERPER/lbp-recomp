#!/usr/bin/env bash
# The on-screen pad's layout and finger rules, and settings.txt, on this PC: no device, no window.
set -euo pipefail
cd /c/lbp
OUT=run/test-touch; mkdir -p "$OUT"
JDK=toolchains/jdk-17/bin
"$JDK/javac" -encoding UTF-8 -d "$OUT" android/app/src/main/java/com/lbp/recomp/{TouchLayout,Settings}.java android/app/src/test/java/com/lbp/recomp/{TouchLayout,Settings}Test.java
"$JDK/java" -cp "$OUT" com.lbp.recomp.TouchLayoutTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.SettingsTest
