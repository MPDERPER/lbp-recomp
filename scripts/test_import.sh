#!/usr/bin/env bash
# The launcher's import rules on made-up files, on this PC; with your own copy in input/, that is searched too (nothing is copied).
set -euo pipefail
cd /c/lbp
OUT=run/test-import; mkdir -p "$OUT"
JDK=toolchains/jdk-17/bin
"$JDK/javac" -encoding UTF-8 -d "$OUT" android/app/src/main/java/com/lbp/recomp/GameImport.java android/app/src/test/java/com/lbp/recomp/GameImportTest.java
REAL=(); [ -f input/EBOOT.ELF ] && REAL=(android/app/src/main/assets/game_files.txt input)
"$JDK/java" -cp "$OUT" com.lbp.recomp.GameImportTest "${REAL[@]}"
