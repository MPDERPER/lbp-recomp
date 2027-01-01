#!/usr/bin/env bash
# The on-screen pad's layout and finger rules, settings.txt, the save's copies and the player's own graphics driver, on this PC: no device, no window.
set -euo pipefail
cd /c/lbp
OUT=run/test-touch; mkdir -p "$OUT"
JDK=toolchains/jdk-17/bin
"$JDK/javac" -encoding UTF-8 -d "$OUT" android/app/src/main/java/com/lbp/recomp/{TouchLayout,Settings,Language,Saves,Driver,DuoPad,GameState}.java android/app/src/test/java/com/lbp/recomp/{TouchLayout,Settings,Saves,Driver,DuoPad,GameState}Test.java
"$JDK/java" -cp "$OUT" com.lbp.recomp.TouchLayoutTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.SettingsTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.SavesTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.DriverTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.DuoPadTest
"$JDK/java" -cp "$OUT" com.lbp.recomp.GameStateTest
