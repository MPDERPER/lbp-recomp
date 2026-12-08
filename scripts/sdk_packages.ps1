# Gate 3 step 1b: Android SDK packages via Google's own tool (it verifies Google's checksums).
# cmdline-tools 24.0 replaced sdkmanager with the Android CLI (android.exe): it prints the SDK terms
# (https://developer.android.com/studio/terms) and records acceptance itself, with no y/n prompt.
# The licence is a hard stop, so RUN THIS ONLY ONCE THE USER HAS ACCEPTED THE TERMS
# (they did on 2026-12-06). android.exe, not sdkmanager.bat: cmd splits 'platforms;android-36' at the ;.
#   powershell -NoProfile -ExecutionPolicy Bypass -File C:\lbp\scripts\sdk_packages.ps1
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'C:\lbp\toolchains\jdk-17'
$sdk = 'C:\lbp\toolchains\android-sdk'
& "$sdk\cmdline-tools\latest\bin\android.exe" --no-metrics "--sdk=$sdk" sdk install 'platforms;android-36' 'build-tools;36.0.0' 'platform-tools'
if ($LASTEXITCODE -ne 0) { throw "android sdk install failed (exit $LASTEXITCODE)" }
& "$sdk\platform-tools\adb.exe" devices -l
