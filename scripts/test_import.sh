#!/usr/bin/env bash
# The launcher's import rules on made-up files, on this PC; with your own copy in input/, that is searched and its update unpacked too.
set -euo pipefail
cd /c/lbp
OUT=run/test-import; mkdir -p "$OUT"
JDK=toolchains/jdk-17/bin
SRC=android/app/src/main/java/com/lbp/recomp
"$JDK/javac" -encoding UTF-8 -d "$OUT" "$SRC"/{GameImport,IsoImage,Ps3Files}.java android/app/src/test/java/com/lbp/recomp/GameImportTest.java
"$JDK/java" -cp "$OUT" com.lbp.recomp.GameImportTest
