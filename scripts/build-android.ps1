# Gate 3 Android build: libmain.so (the game) + libSDL2.so + libc++_shared.so -> APK. Modelled on RACiT's
# scripts/build-android.ps1 (MIT). Run scripts/build_windows.sh once first: it pins the sources
# (SDL2, glslang, Vulkan-Headers) and the same patch is applied here.
#   powershell -NoProfile -ExecutionPolicy Bypass -File C:\lbp\scripts\build-android.ps1 [-Jobs 4] [-NoApk]
#   1 SDL2 (shared) and glslang (static) for arm64-v8a into tools\sdl2-android, tools\glslang-android
#   2 apply patches\ps3recomp-lbp.patch, configure game\ into game\build-android
#   3 build libmain.so; strip it and libSDL2.so, copy them and libc++_shared.so to jniLibs\arm64-v8a
#   4 gradle assembleDebug (Gradle's own debug key; never commit a keystore)
param([int]$Jobs = 4, [switch]$NoApk, [switch]$Record)
$ErrorActionPreference = 'Continue'   # native tools write to stderr; failures are checked by exit code
Set-Location C:\lbp
$Ndk   = 'C:\lbp\toolchains\android-ndk-r29'
$Tc    = "$Ndk\build\cmake\android.toolchain.cmake"
$Cmake = 'C:\lbp\tools\venv\Scripts\cmake.exe'
$Ninja = 'C:\lbp\tools\venv\Scripts\ninja.exe'
$Strip = "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe"
$Jni   = 'C:\lbp\android\app\src\main\jniLibs\arm64-v8a'
$Common = @('-G', 'Ninja', "-DCMAKE_MAKE_PROGRAM=$Ninja", "-DCMAKE_TOOLCHAIN_FILE=$Tc",
            '-DANDROID_ABI=arm64-v8a', '-DANDROID_PLATFORM=android-29', '-DANDROID_STL=c++_shared',
            '-DCMAKE_BUILD_TYPE=Release', '-DCMAKE_OBJECT_PATH_MAX=240')

function Stop-Build($why) { Write-Host "STOP: $why"; exit 1 }
function Invoke-Logged($log, [string[]]$cmd) {
    & $cmd[0] $cmd[1..($cmd.Count - 1)] 2>&1 | ForEach-Object { if ($_ -is [System.Management.Automation.ErrorRecord]) { $_.Exception.Message } else { "$_" } } | Out-File -Encoding utf8 $log
    if ($LASTEXITCODE -ne 0) { Get-Content $log -Tail 30; Stop-Build "failed, see $log" }
}

foreach ($p in $Tc, $Cmake, 'C:\lbp\tools\SDL2-src\CMakeLists.txt', 'C:\lbp\tools\glslang-src\CMakeLists.txt', 'C:\lbp\tools\adrenotools-src\lib\linkernsbypass\CMakeLists.txt') {
    if (-not (Test-Path $p)) { Stop-Build "missing $p (scripts\setup_toolchains.sh, scripts\build_windows.sh)" }
}

Write-Host '== 1 SDL2 and glslang for arm64-v8a'
if (-not (Test-Path 'tools\sdl2-android\lib\cmake\SDL2\SDL2Config.cmake')) {
    Invoke-Logged 'run\sdl2-android-config.log' (@($Cmake, '-S', 'tools\SDL2-src', '-B', 'tools\sdl2-android-build') + $Common +
        @('-DCMAKE_INSTALL_PREFIX=C:/lbp/tools/sdl2-android', '-DSDL_SHARED=ON', '-DSDL_STATIC=OFF', '-DSDL_TEST=OFF'))
    Invoke-Logged 'run\sdl2-android-build.log' @($Cmake, '--build', 'tools\sdl2-android-build', '-j', "$Jobs", '--target', 'install')
}
if (-not (Test-Path 'tools\glslang-android\lib\cmake\glslang\glslang-config.cmake')) {
    Invoke-Logged 'run\glslang-android-config.log' (@($Cmake, '-S', 'tools\glslang-src', '-B', 'tools\glslang-android-build') + $Common +
        @('-DCMAKE_INSTALL_PREFIX=C:/lbp/tools/glslang-android', '-DENABLE_OPT=ON', '-DENABLE_HLSL=ON',
          '-DENABLE_GLSLANG_BINARIES=OFF', '-DGLSLANG_TESTS=OFF', '-DBUILD_SHARED_LIBS=OFF',
          '-DSPIRV_SKIP_TESTS=ON', '-DSPIRV_SKIP_EXECUTABLES=ON'))
    Invoke-Logged 'run\glslang-android-build.log' @($Cmake, '--build', 'tools\glslang-android-build', '-j', "$Jobs", '--target', 'install')
}

# The loader for a graphics driver of the player's own. Shared, as the game opens it only when there is one.
if (-not (Test-Path 'tools\adrenotools-android\libadrenotools.so')) {
    Invoke-Logged 'run\adrenotools-config.log' (@($Cmake, '-S', 'tools\adrenotools-src', '-B', 'tools\adrenotools-android') + $Common +
        @('-DBUILD_SHARED_LIBS=ON', '-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384'))
}
Invoke-Logged 'run\adrenotools-build.log' @($Cmake, '--build', 'tools\adrenotools-android', '-j', "$Jobs", '--target', 'adrenotools', 'main_hook', 'hook_impl')

Write-Host '== 2 patch ps3recomp, configure game'
$Patch = 'C:\lbp\patches\ps3recomp-lbp.patch'
git -C tools\ps3recomp apply --check $Patch 2>$null
if ($LASTEXITCODE -eq 0) { git -C tools\ps3recomp apply $Patch }
else {
    git -C tools\ps3recomp apply --reverse --check $Patch 2>$null
    if ($LASTEXITCODE -ne 0) { Stop-Build 'patches\ps3recomp-lbp.patch neither applies nor is applied' }
}
# RACiT's flag set. -O1 for the huge lifted PPU TUs as on Windows; the SPU sources set -O2 themselves.
# -mtune and the capture limit take 1 % off the processor cycles of First Steps (two runs each, REPORTS.md 0.4.0).
$Flags = '-march=armv8.2-a+fp16+dotprod+rcpc -fomit-frame-pointer -fno-math-errno -fno-stack-protector -Wno-error=date-time -mtune=cortex-a715 -mllvm -capture-tracking-max-uses-to-explore=100000'
# A recorded run tells the compiler which code is busy: 8 % fewer cycles. To record: build with -Record, play a few minutes,
# pull files/pgo.profraw and delete it there, then llvm-profdata merge -o out\lbp.profdata pgo.profraw
# The profile describes the player's own game, so it stays out of git like the rest of out\. Without it the build is just slower.
$Link = ''
if ($Record) { $Flags += ' -fprofile-generate -mllvm -disable-vp=true -DLBP_PGO_GEN'; $Link = ' -fprofile-generate' }
elseif (Test-Path 'out\lbp.profdata') {
    $Flags += ' -fprofile-use=C:/lbp/out/lbp.profdata -mllvm -pgso=false -Wno-profile-instr-unprofiled -Wno-profile-instr-out-of-date -Wno-backend-plugin'
}
else { Write-Host 'no out\lbp.profdata: building without a recorded run' }
Invoke-Logged 'run\game-android-config.log' (@($Cmake, '-S', 'game', '-B', 'game\build-android') + $Common +
    @('-DPS3RECOMP_RSX_VULKAN=ON', '-DPS3RECOMP_BUILD_TESTS=OFF',
      '-DPS3RECOMP_VULKAN_INCLUDE_DIR=C:/lbp/tools/Vulkan-Headers/include',
      '-DSDL2_DIR=C:/lbp/tools/sdl2-android/lib/cmake/SDL2',
      '-Dglslang_DIR=C:/lbp/tools/glslang-android/lib/cmake/glslang',
      # The NDK toolchain finds packages only under CMAKE_FIND_ROOT_PATH; glslang's config finds SPIRV-Tools itself.
      '-DCMAKE_FIND_ROOT_PATH=C:/lbp/tools/glslang-android;C:/lbp/tools/sdl2-android',
      "-DCMAKE_C_FLAGS=$Flags -DSPU_FLOAT_RZ_ONLY -DSPU_LS_NO_DIAG", "-DCMAKE_CXX_FLAGS=$Flags",
      '-DCMAKE_CXX_FLAGS_RELEASE=-O1 -DNDEBUG', '-DCMAKE_C_FLAGS_RELEASE=-O2 -DNDEBUG',
      ('-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-Bsymbolic -Wl,-z,max-page-size=16384' + $Link)))
Select-String -Path 'run\game-android-config.log' -Pattern 'Lifted SPU|glslang|Vulkan|SDL2|fiber' | ForEach-Object { $_.Line }

Write-Host "== 3 build libmain.so (-j$Jobs)"
Invoke-Logged 'run\build-android.log' @($Cmake, '--build', 'game\build-android', '-j', "$Jobs")
New-Item -ItemType Directory -Force $Jni | Out-Null
& $Strip --strip-unneeded -o "$Jni\libmain.so" 'game\build-android\libmain.so'
& $Strip --strip-unneeded -o "$Jni\libSDL2.so" 'tools\sdl2-android\lib\libSDL2.so'
Copy-Item -Force "$Ndk\toolchains\llvm\prebuilt\windows-x86_64\sysroot\usr\lib\aarch64-linux-android\libc++_shared.so" $Jni
foreach ($so in 'libadrenotools.so', 'src\hook\libmain_hook.so', 'src\hook\libhook_impl.so') {
    & $Strip --strip-unneeded -o "$Jni\$(Split-Path -Leaf $so)" "tools\adrenotools-android\$so"
    if ($LASTEXITCODE -ne 0) { Stop-Build "strip $so" }
}
Get-ChildItem $Jni | ForEach-Object { '{0,-20} {1,8:N1} MB' -f $_.Name, ($_.Length / 1MB) }
if ($NoApk) { exit 0 }

Write-Host '== 4 gradle assembleDebug'
$env:JAVA_HOME = 'C:\lbp\toolchains\jdk-17'
$env:ANDROID_HOME = 'C:\lbp\toolchains\android-sdk'
# Debug packaging patches the previous APK in place and keeps its dead space (208 MB grew to 407 MB): start fresh.
Remove-Item -Force -ErrorAction SilentlyContinue 'android\app\build\outputs\apk\debug\app-debug.apk'
Push-Location android
Invoke-Logged 'C:\lbp\run\gradle-android.log' @('C:\lbp\toolchains\gradle-8.13\bin\gradle.bat', '--no-daemon', 'assembleDebug')
Pop-Location
Get-Item 'android\app\build\outputs\apk\debug\*.apk' | ForEach-Object { '{0} {1:N1} MB' -f $_.FullName, ($_.Length / 1MB) }
