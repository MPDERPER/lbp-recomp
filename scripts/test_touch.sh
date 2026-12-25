#!/usr/bin/env bash
# The on-screen pad's layout and finger rules, on this PC: no device, no window.
set -euo pipefail
cd /c/lbp
OUT=run/test-touch; mkdir -p "$OUT"
JDK=toolchains/jdk-17/bin
"$JDK/javac" -d "$OUT" android/app/src/main/java/com/lbp/recomp/TouchLayout.java android/app/src/test/java/com/lbp/recomp/TouchLayoutTest.java
"$JDK/java" -cp "$OUT" com.lbp.recomp.TouchLayoutTest
