#!/usr/bin/env bash
# Gate 3 step 1: Android toolchains into C:\lbp\toolchains, from vendor hosts only.
# Every archive is checked against the checksum its vendor publishes (run/gate3-toolchains.md):
# Google publishes SHA-1 only for the NDK and SDK packages, Gradle and Adoptium SHA-256.
# SDK packages come afterwards from sdkmanager, which checks Google's checksums itself; the
# licences are accepted by the user, not by this script.
set -euo pipefail
cd /c/lbp
DL=tools/downloads TC=toolchains
mkdir -p "$DL" "$TC"

fetch() {   # url file algo sum
    local url=$1 f=$DL/$2 algo=$3 sum=$4
    if [ ! -f "$f" ] || ! echo "$sum  $f" | ${algo}sum -c --status; then
        echo "== download $2"
        curl -fL --proto '=https' --tlsv1.2 -o "$f.part" "$url"
        mv "$f.part" "$f"
    fi
    echo "$sum  $f" | ${algo}sum -c || { echo "CHECKSUM MISMATCH: $f -- stopping"; exit 1; }
    grep -qF "$url" INSTALLED.md || echo "| $2 | $url | $algo \`$sum\` | \`$f\` |" >> INSTALLED.md
}

unpack() {  # file dest top   (top = the archive's top-level folder)
    [ -d "$TC/$2" ] && return
    echo "== unpack $1 -> $TC/$2"
    rm -rf "$TC/.x" && mkdir "$TC/.x" && unzip -q "$DL/$1" -d "$TC/.x"
    [ -d "$TC/.x/$3" ] || { echo "unexpected layout in $1:"; ls "$TC/.x"; exit 1; }
    mv "$TC/.x/$3" "$TC/$2" && rmdir "$TC/.x"
}

G=https://dl.google.com/android/repository
fetch $G/android-ndk-r29-windows.zip android-ndk-r29-windows.zip sha1 ab3bb30fbb9e6903666d60c55d11e78b04e07472
fetch $G/commandlinetools-win-17093898_latest.zip commandlinetools-win-17093898_latest.zip sha1 967ec3b35648fec8bb5720e2745b04073767a1ce
fetch https://services.gradle.org/distributions/gradle-8.13-bin.zip gradle-8.13-bin.zip sha256 20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78
fetch https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip \
      OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip sha256 eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87

unpack android-ndk-r29-windows.zip android-ndk-r29 android-ndk-r29
unpack gradle-8.13-bin.zip gradle-8.13 gradle-8.13
unpack OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip jdk-17 jdk-17.0.21.1+2
mkdir -p $TC/android-sdk/cmdline-tools
unpack commandlinetools-win-17093898_latest.zip android-sdk/cmdline-tools/latest cmdline-tools

"$TC/jdk-17/bin/java" -version
"$TC/android-ndk-r29/toolchains/llvm/prebuilt/windows-x86_64/bin/clang" --version | head -1
echo "== done. Next: the user accepts the SDK licences (scripts/sdk_packages.ps1)"
