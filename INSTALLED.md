# Downloads

| What | URL | SHA-256 | Where |
|---|---|---|---|
| 7-Zip standalone console (7zr) | https://www.7-zip.org/a/7zr.exe | `256feca8e274e5da655e2a284fabafd9f554365eb164862089dacd4e8276d282` | `tools/downloads/7zr.exe` |
| RPCS3 (Windows, portable) | https://github.com/RPCS3/rpcs3-binaries-win/releases/download/build-67d376314e61f6505b59cbe63734dacbac8528b4/rpcs3-v0.0.44-20684-67d37631_win64_msvc.7z | `b7b82dc14fc0071494e531299451a8b0d1dac5351ca22358890f59de199eb3d9` | `tools/downloads/rpcs3-v0.0.44-20684-67d37631_win64_msvc.7z` |
| PS3 system software (link from playstation.com, served over HTTP) | http://dus01.ps3.update.playstation.net/update/ps3/image/us/2026_0318_a2b60b6ac1d2e49e230144345616927c/PS3UPDAT.PUP | `158471fd834f8ea8036136b6aab43cd86c7ba73d79ca30e0af3c0fe0001cf365` | `input/PS3UPDAT.PUP` |
| KhronosGroup/Vulkan-Headers (git) | https://github.com/KhronosGroup/Vulkan-Headers | commit `c46850864f4661461b0f6cb9922c058ffea4915e` | `tools/Vulkan-Headers` |
| KhronosGroup/glslang (git) | https://github.com/KhronosGroup/glslang | commit `2fbed5e1fb43a1c480fe020e3bb686a31010989a` | `tools/glslang-src` |
| KhronosGroup/SPIRV-Tools (git) | https://github.com/KhronosGroup/SPIRV-Tools | commit `ef96ed763b43b59b33b31b362f09a02b729fa1c9` | `tools/glslang-src/External/spirv-tools` |
| KhronosGroup/SPIRV-Headers (git) | https://github.com/KhronosGroup/SPIRV-Headers | commit `496543121ce6419f23d6fa5d7194ba66c36212d2` | `tools/glslang-src/External/spirv-tools/external/spirv-headers` |
| libsdl-org/SDL (git) | https://github.com/libsdl-org/SDL | commit `5d249570393f7a37e037abf22cd6012a4cc56a71` | `tools/SDL2-src` |
| android-ndk-r29-windows.zip | https://dl.google.com/android/repository/android-ndk-r29-windows.zip | sha1 `ab3bb30fbb9e6903666d60c55d11e78b04e07472` | `tools/downloads/android-ndk-r29-windows.zip` |
| commandlinetools-win-17093898_latest.zip | https://dl.google.com/android/repository/commandlinetools-win-17093898_latest.zip | sha1 `967ec3b35648fec8bb5720e2745b04073767a1ce` | `tools/downloads/commandlinetools-win-17093898_latest.zip` |
| gradle-8.13-bin.zip | https://services.gradle.org/distributions/gradle-8.13-bin.zip | sha256 `20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78` | `tools/downloads/gradle-8.13-bin.zip` |
| OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip | https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip | sha256 `eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87` | `tools/downloads/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip` |
| Android SDK packages platforms;android-36 r2, build-tools;36.0.0, platform-tools r37.0.3 (Android CLI from cmdline-tools 24.0, `--no-metrics`; it checks Google's SHA-1s; SDK terms accepted by the user 2026-12-06) | https://dl.google.com/android/repository/ | see run/gate3-toolchains.md | `toolchains/android-sdk` |
| Android Gradle Plugin 8.13.0 and its dependencies (fetched by Gradle 8.13 over HTTPS, checksums by Gradle) | https://dl.google.com/dl/android/maven2/ (google()), https://repo.maven.apache.org/maven2/ (mavenCentral()) | Gradle-verified | `~/.gradle/caches` |
| RPCS3 `key_vault.h` and `key_vault.cpp` (test of the launcher's import; the user allowed fetching keys this way on 2026-12-25) | https://raw.githubusercontent.com/RPCS3/rpcs3/127867be7ace3eb40b2bdc0ac0b2e75bfedce18b/rpcs3/Crypto/ | sha256 in `android/app/src/main/assets/downloads.txt` | deleted after the test, never committed |
| bylaws/libadrenotools (git) | https://github.com/bylaws/libadrenotools | commit `8fae8ce254dfc1344527e05301e43f37dea2df80` | `tools/adrenotools-src` |
| bylaws/liblinkernsbypass (git, its submodule) | https://github.com/bylaws/liblinkernsbypass | commit `aa3975893d83ef1bc84c321ec60c65fbf1287887` | `tools/adrenotools-src/lib/linkernsbypass` |
