# Reports

## Gate 0: check and prepare (2026-12-05)

### What ran
- **Repo:** `git init`, with repo-local `core.autocrlf=false` and `core.longpaths=true`, a `.gitignore`, and a pre-commit hook.
  - Hook proof: a 4-byte `\x7FELF` file was refused ("refused 'hooktest.bin': starts with ELF magic"). A 300 KB text file and a 5-byte text file both passed.
- **Downloads:** `scripts/prepare_inputs.sh` fetches RPCS3, 7zr and the PS3 system software. All are logged in `INSTALLED.md`.
- **Your updates:** you supplied the 11 BCUS98208 update PKGs. The script checks each one's own SHA-1 and its content ID, installs them oldest first, and requires the game to end on APP_VER 01.30. It then decrypts the EBOOT and libsre.
- **Identity:** `scripts/identity.sh` writes `versions/profiles.json`.
- **Reference log:** `scripts/reference_log.sh 180` produced `input/rpcs3.log`.
- **Research:** three readers, each checked by an independent skeptic, covered upstream LBP fixes, other LBP ports, and RACiT triage.
- **Pins:** `PINS.md`, generated from git by `scripts/write_pins.sh`.

### Deviations from the prompt (all decided with you)
- **Sony's update list** (`a0.ww.np.dl.playstation.net`) fails TLS: it is signed by Sony's private CA. That was a hard stop.
  - You supplied the PKGs. Each is checked by its built-in SHA-1 (`scripts/pkg_check.py`), by `-BCUS98208_` in its content ID, and by APP_VER rising with every install.
  - A PSN-edition PKG (NPUA80472) was refused.
- **The firmware PUP** is linked over plain HTTP from Sony's HTTPS page. You approved the download.
  - Its MD5, `a2b60b6ac1d2e49e230144345616927c`, equals the hash in the folder name of the link.
  - Installed: firmware 4.93.
- **Your first disc copy was still disc-encrypted:** `USRDIR/EBOOT.BIN` started `72 8a 7f ca`, and RPCS3 reported "Not an ELF". It was replaced with your own decrypted dump: `EBOOT.BIN` now starts `SCE\0` and the audio starts `FSB4`.

### EBOOT identity
| | TITLE_ID | APP_VER |
|---|---|---|
| Disc PARAM.SFO | BCUS98208 | 01.18 |
| Update PARAM.SFO (after 01.19 to 01.28, then 01.30) | BCUS98208 | 01.30 |

- `input/EBOOT.ELF` SHA-256: `686ad6a29d92cf71e7eca9a18765018580a0a3baa89e2f6b24c76c1a98c70ab9`. This is profile `BCUS98208-1.30` in `versions/profiles.json`.
- `input/libsre.prx` decrypted from firmware 4.93. It starts with `\x7FELF`.

### Reference-log map (`input/rpcs3.log`, 2,456 lines, 2 min 50 s)
- **GPU:** `RSX: Vulkan: Renderer initialized on device 'NVIDIA GeForce RTX 5080'` (driver 621.47.0.0). The log shows Vulkan SDK revision 341. The Vulkan API version is not logged.
- **Boot:** `SYS: Updates found at /dev_hdd0/game/BCUS98208/`, then `Version: APP_VER=01.30`. Boot path `/dev_hdd0/game/BCUS98208/`. Networking: `Internet enabled: Disconnected`, `PSN status: Disconnected`.
- **System modules imported by the EBOOT (34):** cellAudio, cellCamera, cellFiber, cellGame, cellGameExec, cellGcmSys, cellHttp, cellHttpUtil, cellImeJpUtility, cellJpgDec, cellKey2char, cellMic, cellMusicUtility, cellNetCtl, cellPhotoDecodeUtil, cellPhotoImportUtil, cellPhotoUtility, cellRtc, cellSaveData, cellSearchUtility, cellSpurs, cellSsl, cellSysmodule, cellSysutil, cellSysutilAvconfExt, cellUserInfo, sceNp, sceNp2, sceNpCommerce2, sceNpTrophy, sysPrxForUser, sys_fs, sys_io and sys_net. Library loaded: `liblv2.sprx`.
- **SPU:**
  - 8 SPU executables were hashed at load. One of them is `binkspu.elf` (image addr 0x7a4380, size 0x19324), the Bink movie task.
  - SPU thread-group and SPURS-taskset creation is **not** in the log. See the limits below.
- **TODO and unimplemented:** only `RSX TODO: Vertex textures are currently not implemented for the shader interpreter` (twice). There are 0 fatal errors. The 4 errors are all `Performance Sensor is too sleepy` (host timing). There are 34 warnings.
- **How far it got:** RPCS3 initialised the renderer and booted the 1.30 EBOOT. After about 20 s the log holds only 100% CPU samples until the 180 s stop. I have no evidence of a first frame, a logo or a game thread.
- **Limits:**
  - `--no-gui` ignored the GUI log level (`level=7` was set), so there are no Notice or Trace lines and no thread or SPURS detail.
  - Whether the 100% CPU was shader/PPU compilation or the game itself is not established: no new cache files were found afterwards.
  - **For a deeper log:** play to a level in RPCS3's GUI (`tools/rpcs3/rpcs3.exe`, with the log level set to Trace in the GUI), then tell me and I'll re-read it.

### Existing LBP work
- **Upstream ps3recomp (`e85647a3`)** already has about 230 LBP-driven commits, mostly @sagemono's. They cover:
  - **SPU job modules (WWS):** lifting 89 modules, entry seeding, job-done HLE (`LBP_HLE_JOBDONE`), interrupts, DMA-list stalls, `bi`/`iret` fixes.
  - **SPURS:** 7-argument `cellSpursCreateTask`, the event-flag protocol (the FMOD deadlock), planted taskset contexts, job-chain ABI.
  - **cellGame:** content root and dir creation.
  - **cellAudio:** BE float PCM, port detection.
  - **FMOD:** all 8 plugins and overlays.
  - **Bink:** DMA speedup, movie clock, YUV quad.
  - **Offline NetCtl/NP:** real offline codes, `sys_net` model.
  - **Savedata:** AutoSave data loss, SDATA/EDAT, `PS3_HDD0_ROOT`.
  - **RSX:** deswizzle, DXT/G8B8, fences.
  - **PPU lifter:** more than 64k functions.

  The in-tree `lbp/` port was removed in `e2815326` (2026-09-21) because its tables were title-keyed.
- **@sagemono's port** targeted **BCUS98148** (LBP1, NA, not GOTY). It was Windows/D3D12 only and has no public repo of its own.
- **zeropaulsy** works on **LBP2 BCUS98245**. Their fork (MIT) has Vulkan work that upstream lacks: pipeline cache, scissored clears, `depth_as_color`.
- **benjidotsh/LittleBigRecomp** is a public LBP1 port of **BCES00141** for macOS/Metal; it plays the Introduction level. The port repo has no licence. Its MIT fork has 4 platform-neutral fixes beyond upstream: the G8B8 lane order (font glyphs), `PARAM.SFO` written on AutoLoad, `O_EXCL`, and loopback sockets with `sys_net_get_sockinfo`. **Plan: pull these, with attribution, in Gate 1.**
- No LBP port for Android exists, and none targets BCUS98208.

### Optional Discord message (draft, not sent)
> Hi sagemono! I'm porting LittleBigPlanet GOTY (BCUS98208, update 1.30) to Android (Vulkan, ARM64) with ps3recomp, starting from your LBP fixes that are already upstream. Thanks for those. From git history your port looks like it targeted BCUS98148; is that right? I'm happy to bring your LBP work to Android and send back any platform-neutral fixes I find. Would you be up for comparing notes?

### RACiT reuse list
- **A, generic Android plumbing to reuse:**
  - `scripts/setup_android.sh`: the pin/patch pattern, with the ps3recomp pin changed to `e85647a3`.
  - `scripts/build-android.ps1`: CMake/NDK/strip/`jniLibs`/gradle.
  - `android/build.gradle`: AGP 8.13.0.
  - `android/app/build.gradle`: IDs to change, and signing secrets kept out of the file.
  - `android/app/src/main/cpp/CMakeLists.txt`: flags `-march=armv8-a -moutline-atomics …`, `-Bsymbolic`, `max-page-size=16384`.
  - The manifest's shape: Vulkan `0x400003`, a `:game` process, landscape.
  - `patches/sdl2-android.patch`: SDL 2.32.10.
  - In `ps3recomp-android.patch`: the `__ANDROID__` blocks, the Android `win32_compat.h` condvar wait, and `touch_controls.c/.h`.
- **B, Ratchet-specific, don't copy:** the launcher Java (Acit, WeaponIcons, LevelMap, Companion…, OnlineUpdate), self-update, `RACACIT_*` tuning and profiling hooks, game-function spins in `sys_timer.c`, and the "fire and aim" button.
- **C, already fixed upstream:** the SPU interpreter executor hunk (orbi, xorhi, xorbi, mpyui, bgx and others) and the `ri10` decode.
- **Toolchains RACiT pins:** NDK r29, SDK 36 with build-tools 36.0.0, Gradle 8.13, JDK 17, minSdk 29.
- **Caveat:** RACiT's patch is 49,818 lines against an older ps3recomp. Against `e85647a3`, 52 of its 118 files apply and 66 fail, so Gate 3 will port pieces by hand, not apply it whole.

### Estimate: upstream versus missing
- **Covered upstream:** most of what LBP1 needs to reach loading and audio on Windows. That is the SPU and SPURS job system, FMOD, Bink, savedata, offline network, and the >64k-function PPU lift, all driven by the same engine through BCUS98148.
- **Missing:**
  1. Game glue for BCUS98208 1.30. sagemono's was for another serial and was removed.
  2. The 4 benjidotsh fixes.
  3. Vulkan backend features (zeropaulsy) that the Thor will need.
  4. The whole Android build path. Upstream has no `__ANDROID__` code at all, and its aarch64 fiber backend is Apple-only.
  5. About 10 `LBP_*` environment gates whose right values for this EBOOT are unknown.
- **Honest risk:** the SPU job system is where LBP has needed the deepest fixes. If BCUS98208's job modules differ from BCUS98148's, that is "needs someone who knows the Cell SPU" territory.

### Blocking
Nothing blocks Gate 1. It needs only `input/EBOOT.ELF` and `input/libsre.prx`, and both are ready.

### Not checked
- Whether the benjidotsh and zeropaulsy commits apply cleanly to `e85647a3`.
- The PUP's internal signatures, beyond RPCS3 accepting the install.
- The `Missing 111939 bytes from PKG total files size` warning on the 01.22 install (RPCS3 still reported success).
- What RPCS3 was doing during its 100% CPU minutes.

## Gate 1: lift (2026-12-06)

### What ran
- `scripts/setup_windows.sh`: Python 3.12 venv in `tools/venv` with ps3recomp's requirements plus ziglang, cmake and ninja. It checks that ps3recomp is at the `PINS.md` pin. Package versions are now in `PINS.md`.
- `scripts/pipeline.sh`: refuses any EBOOT whose SHA-256 is not in `versions/profiles.json`, then runs only upstream ps3recomp tools. Each stage logs to `run/lift/`. The full run ended `exit 0` (`run/pipeline.log`).

### Results
| Stage | Result (quoted from the logs) |
|---|---|
| ppu_loader | 6,796 function descriptors; 401 firmware imports from 34 libraries (matches the 34 in the reference log) |
| ppu_lifter | "Wrote 140 source chunks", "29180 functions lifted", "16087 unique call targets" |
| gen_hle_nids | "1244 NID handlers from 93 module(s)" |
| extract_spu_images | "Extracted 23 SPU image(s), 480,156 bytes total." |
| build_spu_workloads | "25/25 candidates registered; complete=True" (23 from the EBOOT, 2 from libsre) |
| extract_jobmods | patch.sdat (update): 46 modules; data.sdat (disc): 43 modules |
| lift_jobmods | "Lifted 89 module(s), 95 total unsupported instruction(s)" |

89 job modules is the same count upstream's LBP work reports.

### Lifter errors
- **PPU, 2 warnings:**
  - `func_0074B21C has no continuation at 0x0084B6E0; emitting halt`
  - `func_0084B6B0 has no continuation at 0x0084B6E0; emitting halt`

  Both end at the same address. If the game ever runs past it, the lifted code halts there instead of continuing. Gate 2 will show whether it does.
- **SPU, 95 unsupported instructions:** all in one job module, `jobmod_7afe4dc16148_e0A28`, inside one seeded function, `spu_func_0000C364` (LS 0xC364–0xD5A8).
  - The module ends at 0xDB90, so this range sits in the image's tail.
  - The function's words decode as `.word` and double-precision ops (`dfcmgt`, `dftsv`) that LBP's SPU code doesn't use. That looks like data, not code.
  - Nothing in the module calls or branches into the range. Its only reference is the dispatch table entry.
  - **Conclusion:** most likely data that the lifter seeded as a function, and harmless. Not proven: an indirect jump to 0xC364 at run time would print `[spu] INVALID-OP` and stop that job. Left as is, with no ps3recomp patch.

### Deviations
- Python runs with `-E -s -X utf8` instead of `-I`. `-I` breaks the ps3recomp tools' imports of their sibling modules (`No module named 'spu_elf'`).
- `data.sdat` exists only on the disc, so a stage 6b reads it from `input/disc`. Lifting patch.sdat alone found only 46 modules.
- libsre's PPU code is not lifted (`game/prx/` is empty): upstream runs SPURS as HLE. Its SPU images are registered.
- The benjidotsh and zeropaulsy fixes were not pulled. Gate 1 lifts with upstream as is; they come in when Gate 2 shows they're needed.
- Vulkan-Headers, glslang, zlib and SDL2 are left for Gate 2.
- `patches/ps3recomp-lbp.patch` does not exist yet: no ps3recomp change was needed.

### Output (ignored by git; rebuilt by `scripts/pipeline.sh`)
`game/src/recomp` is 1.6 GB (142 files), `game/spu` is 39 MB, and `out` is 2.5 MB.

### Not checked
- Whether anything compiles. That's Gate 2.
- Whether job modules or SPU images exist that are loaded from places other than the EBOOT, libsre, patch.sdat and data.sdat.

## Gate 2: first boot on a Windows Vulkan build (2026-12-06)

### Milestones
- [x] **Reaches `main()` and the first HLE calls.** From `run/logs/boot-20261206-004018.log`:
  - `[cellGame] title id from PARAM.SFO ('C:/lbp/input/disc/PS3_GAME/PARAM.SFO'): 'BCUS98208'`
  - `[boot] dispatching entry OPD 0x0085C050 (stack top 0x0FF00000)`
  - then `cellSysmodule` LoadModule ×24, `sceNpTrophy`, `cellGame` BootCheck/DataCheck, `cellGcmSys` Init, and reads of `patch8.farc` … `patch.sdat`, `data.farc` and `data.sdat`.
- [x] **First flip: the first screen is drawn.**
  - Log: `[rsx] Vulkan backend init OK -- window open` on `NVIDIA GeForce RTX 5080 (type 2, api 1.4.357)`, with `guest programs: on (HLSL -> SPIR-V through glslang)`. Then the game's own shaders compiled (`[rsx engine] pipeline … guest vp 31, fp 48 … -> ok`), and the second run shows `[RSX FPS] display=57.26 guest=57.26`.
  - Screenshots: `run/shots/boot-20s.png`, `boot-45s.png` and `boot-80s.png`. They show the startup notice screen (yellow sunburst, divider, three lines of text). D3D12 was never used.

### What the first screen shows is wrong
- **The text is unreadable blocky glyphs.** This matches the G8B8 lane-order bug (font textures) that benjidotsh's fork fixed, from the Gate 0 list. Not yet pulled.
- **It never moves on.** The image is identical at 20 s and 80 s. The likely cause is in the log, 14 times: `[cellSpurs] wid=… PM NOT LIFTED (fp=0x1755B9CC1F95E680 size=11520) -- workload will not run`. All `Wws_Job` workloads (SKIN, NORMALS, SPLUID0/1, MAIN_JOB_ASYNC0/1, …) share one SPURS policy module at EA `0x848700`.
  - It is a raw SPU blob, not an embedded ELF, so Gate 1's `extract_spu_images` could not find it.
  - Upstream's route: capture it with `SPU_DUMP_MISS=<dir>`, then lift it. `build_spu_workloads.py --help` gives this module as its own example: `--extra-funcs pm_wwsjob=0xA2C` (it is entered through an interrupt vector).
  - That is the first Gate 3 task.

### What was built
- **`game/`:** ps3recomp's `templates/project` (MIT), with five LBP edits:
  1. `main.cpp`: Vulkan, not D3D12, when `PS3RECOMP_RSX_VULKAN` is on (`#if defined(_WIN32) && !defined(PS3RECOMP_RSX_VULKAN)`).
  2. `main.cpp`: `cellGame_init_from_paramsfo` on the **disc** PARAM.SFO. The update's SFO has category GD, which the runtime does not map.
  3. `CMakeLists.txt`: globs `spu/jobmods/*/spu_recomp.c`, so the 89 job modules link. Configure: `Lifted SPU: 114 image(s)`.
  4. `CMakeLists.txt`: links `d3d12 dxgi d3dcompiler_47` explicitly (zig ignores `#pragma comment(lib)`).
  5. `CMakeLists.txt`: a 256 MB main-thread stack (the guest PPU runs on the host main thread).
- **`windows/toolchain/`:** RACiT's zig toolchain files, copied unchanged, with RACiT's MIT licence in `LICENSE.RACiT`. Plus `spirv-tools-zig.cmake` (below).
- **`scripts/build_windows.sh`:**
  - pins Vulkan-Headers `c4685086`, glslang `2fbed5e1`, and the SPIRV-Tools `ef96ed76` / SPIRV-Headers `49654312` that glslang's `known_good.json` names (all logged in `INSTALLED.md`);
  - builds glslang with SPIRV-Tools;
  - applies `patches/ps3recomp-lbp.patch`;
  - configures with Ninja, Release, `-DPS3RECOMP_RSX_VULKAN=ON`, and builds with `-j4`.
- **Build:** about 11 minutes of compiling at `-j4` (`.ninja_log`); slowest file `ppu_recomp_078.cpp`, about 1 min. `lbp.exe` is 210 MB.
- **`scripts/run_windows.sh [SECONDS]`:** makes a fresh copy of `input/hdd0` in `run/hdd0` and sets `PS3_VFS_ROOT`, `PS3_HDD0_ROOT`, `PS3RECOMP_VK_WINDOW=1` and `PS3RECOMP_VK_GUEST_PROGRAMS=1`, plus `PS3_DEV_FLASH`, `PS3_HDD1_ROOT`, the FPS line and an HLE trace.
- **`scripts/shot_window.ps1 <name>`:** System.Drawing capture of the window into `run/shots/`.

### Fixes needed on the way (each tried once, each worked)
1. **SPIRV-Tools links every target with `-static` on Windows without MSVC, and zig refuses `-static` on its (unused) DLL.** `windows/toolchain/spirv-tools-zig.cmake` clears that one target's flags through `CMAKE_PROJECT_spirv-tools_INCLUDE`. SPIRV-Tools is not edited. RACiT's alternative, glslang without SPIRV-Tools, was not taken: ps3recomp's `docs/BUILDING.md` says it can silently emit invalid SPIR-V.
2. **ps3recomp: `rsx_vulkan_backend.c:3045` calls `rsx_present_thread_now`, which `rsx_present_thread.h` defines only outside Windows.** Upstream never builds Vulkan for Windows. `patches/ps3recomp-lbp.patch` adds a Windows `timespec_get` version; it is the only ps3recomp change so far. The present thread itself stays off on Windows, as upstream intends.
3. **zig makes `-Wdate-time` an error** (`rsx_shader_spirv.cpp:127` uses `__DATE__`). The build passes `-Wno-error=date-time`.
4. A slip of mine, not a blocker: the first `known_good.json` reader used the wrong key (`repo` instead of `subrepo`).

### Deviations
- **No SDL2 and no zlib.** Upstream's Windows Vulkan path uses its own Win32 window, XInput and WASAPI. `PS3RECOMP_WIN_USE_SDL2` exists only in RACiT's patch.
- **Lifted PPU code at `-O1`** (`CMAKE_CXX_FLAGS_RELEASE`), the level the template's comments rely on. Plain Release would give `-O3`.
- **The runtime wrote `input/disc/PS3_GAME/USRDIR/data.sdat.dec`** (its decrypted copy of `data.sdat`) next to the dump. It is inside `C:\lbp`, ignored by git, and nothing was overwritten. It could be redirected later.
- **The game checks the save folder `BCUS98148_USER1`** (`DataCheck(type=3, dir='BCUS98148_USER1')`). That name comes from the game itself (GOTY shares LBP1's save ID); nothing here is keyed to BCUS98148.

### Known risks
- **The zig build ignores `__declspec(thread)` in `vm_watch.c:179-180`,** so its fault-retry counters are shared across threads. (`sys_timer.c:307` has the same problem, but it is off by default.)
- **The Gate 1 PPU halts at `0x0084B6E0` and the 95 unsupported SPU words were not hit in these runs.** They didn't need to be, since the game stays on the first screen.

### Not checked
- Audio. No sound was checked.
- Input.
- Anything past the notice screen.
- The other 3 benjidotsh fixes and the zeropaulsy Vulkan fixes.

## Gate 3: Android APK (2026-12-08): blocked at "Loading…"

The APK builds and runs on the AYN Thor and reaches the same point as Windows: the intro movie, then "Loading…" forever. Gate 3 is **not passed**. Touch controls (step 6) and profiling (step 8) are gated by the spec on later milestones, so neither was started.

### Result
| | |
|---|---|
| **APK** | `android/app/build/outputs/apk/debug/app-debug.apk`: 221,235,901 bytes (211.0 MB). arm64-v8a only, debug-signed. |
| **Windows (RTX 5080)** | Intro movie, then "Loading…". `run/logs/boot-20261208-233702.log` |
| **AYN Thor (Adreno 740)** | Intro movie, then "Loading…". `run/logs/android-20261208-234214.log` (the game's own log), `run/logcat.txt`, `run/shots/android-20261208-234214.png` |
| **Xiaomi phone** | Not connected; not run. |
| **Retroid Pocket 5/6, Odin 3** | Not available; not run. |
| **Touch controls** | Not built. The spec starts them "once the Pod or menu responds to the Thor's gamepad", and there is no menu yet. No screenshots. |
| **FPS** | Not in-game. On the "Loading…" screen, Thor: `I lbp     : [RSX FPS] display=54.63 guest=54.63 avg_ms=18.42 p95_ms=30.66` (logcat), last sample `display=52.96 … p95_ms=33.78`. Windows: `display=53.81 … p95_ms=33.76`. A p95 near 33 ms means some frames take two vsyncs. |

### Milestones on the Thor
- [x] **Installs and launches on the 1920×1080 screen, landscape, full screen.** Logcat: `START u0 {flg=0x10000000 cmp=com.lbp.recomp/.LbpActivity}`. `scripts/run_android.sh` picks the 1920×1080 display for `am start --display`.
- [x] **Reads the dump from the app's files folder.** Line 9: `[cellGame] title id from PARAM.SFO ('/storage/emulated/0/Android/data/com.lbp.recomp/files/disc/PS3_GAME/PARAM.SFO'): 'BCUS98208'`
- [x] **Vulkan on Adreno.** Line 21: `[RSX vulkan] device 0: Adreno (TM) 740 (type 1, api 1.3.128)`, then line 28: `[rsx] Vulkan backend init OK -- window open`.
- [x] **The Thor's built-in controls appear as a game controller, mapped the PS3 way.** Line 751: `[cellPad] SDL controller connected on port 0: Odin Controller (instance 0) (no rumble)`.
  - With `PAD_LOG=1`, the bottom face button gave line 25021, `[cellPad] port0 buttons 0x4000` (CELL_PAD_CTRL_CROSS), and the right one gave line 26188, `0x2000` (CIRCLE). SDL maps by position, so ✕ sits where it does on a DualShock.
  - Only those two were pressed. The user said to assume the rest work.
- [x] **Intro movie.** Line 9339: `[sys_fs] open OK: …/files/disc/PS3_GAME/USRDIR/gamedata/videos/lbpintro.bik`
- [ ] **Past "Loading…".** No. This is the same blocker as on Windows (below).

### Next blocker: "Loading…" after the intro (both platforms, parked by the user)
- **What happens:** the game keeps drawing at about 53 fps and reads the pad, but it never starts the next step.
- **What RPCS3 does at this point:** `run/rpcs3-gui.log`, a GUI run, since `--no-gui` ignores log levels.
  - It creates the profile in `func_0038033C`: `cellGameDataCheck` at lr `0x380434`, `CreateGameData` at `0x3805B4`, `ContentPermit` at `0x3805E0`.
  - Nothing calls that function directly. It is reached only through function pointers (`func_00391C40` ← `func_003C1834` or the stub `func_00548464`).
  - RPCS3 then loads `voiceover.fsb` and `lb2.fsb`. Our build never calls it.
- **Ruled out:** six hypotheses, which is past the stuck rule's three.
  1. NpId compares.
  2. A SPURS workload poll.
  3. netctl.
  4. The save AutoLoad return code. This was a real bug and is fixed (below), but it was not the hang.
  5. Controller connect. The user replugged it; the log shows the reconnects, and the screen still said "Loading…".
  6. Music/search init callbacks. They are now answered, but delivery is not confirmed, because the sysutil drain logs nothing.
- **Next steps:**
  - Find the condition that selects `func_00391C40` from its pointer table.
  - Rerun with `PS3_HLE_UNRESOLVED=fail`, so the 13 imports still faked `CELL_OK` (each called once) fail and show themselves.

### What was built
- **Toolchains (step 1):**
  - `scripts/setup_toolchains.sh` installs NDK r29, cmdline-tools 24.0, Gradle 8.13 and Temurin 17. Each archive is checked against its vendor's published checksum.
  - `scripts/sdk_packages.ps1` installs android-36, build-tools 36.0.0 and platform-tools 37.0.3 through Google's own CLI, after the user accepted the SDK terms on 2026-12-06.
  - All are logged in `INSTALLED.md`. `PINS.md` lists them; `write_pins.sh` reads them from the installed `source.properties`.
- **Android patch parts (step 2)**, in `patches/ps3recomp-lbp.patch`:
  1. `CMakeLists.txt`: the `aarch64` fiber backend is the default on Android arm64, because Bionic has no ucontext.
  2. `host_fiber_aarch64.S`: ELF symbol names next to Apple's.
  3. `win32_compat.c`: `sched_setaffinity`, because Bionic has no `pthread_setaffinity_np`.
  4. `rsx_vulkan_backend.c`: the swapchain asks for the IDENTITY transform and a landscape extent. This follows RACiT's `vk_swapchain_geometry` (MIT, HighDrexler).
- **`scripts/build-android.ps1` (step 3):** modelled on RACiT's (MIT).
  - Builds SDL2 (shared) and glslang (static) for arm64-v8a.
  - Applies the patch.
  - Builds `game/` into `libmain.so`, copies the three `.so` files into `jniLibs`, and runs Gradle `assembleDebug`.
- **App (step 4):**
  - `android/`: applicationId `com.lbp.recomp`, minSdk 29, targetSdk 36. `LbpActivity` extends SDL's `SDLActivity`.
  - SDL's Java (zlib licence) is built straight from the pinned `tools/SDL2-src` and is not copied.
  - `game/main.cpp` adds an Android entry:
    - files live in the app's external files folder;
    - stdout and stderr go to `files/log.txt` and to logcat (tag `lbp`);
    - `files/env.txt` overrides the defaults;
    - the game runs on a 256 MB-stack thread.
  - `game/guest_arena.h` is ps3recomp's template file (MIT, upstream `81b361d4`), unchanged. It maps the guest arena 4 GB aligned on POSIX.
- **Running (step 5):**
  - `scripts/push_android.sh` copies the dump into the app's folder. It creates the folders with `adb shell mkdir`, because `adb push` cannot create folders there.
  - `scripts/run_android.sh [SECONDS]` launches the app, then saves logcat, `log.txt` and a screenshot of the game's display.

### Fixes needed on the way (since Gate 2)
Already in `c0713f1`:
1. The raw Wws_Job SPURS policy module is lifted (`lift_policy_modules.py`, adapted from RACiT). `PM NOT LIFTED` is gone.
2. FMOD's 20 SPU plugin ELFs are lifted as relocatable overlays (`lift_overlays.py`). Fixes the mixer hang on event flag `0x0094F600`.
3. `cellFsRename`, after benjidotsh `72ac44e1`. Fixes "Profile is Corrupt".
4. The G8B8 font lane order, after benjidotsh `ed4efb6c`.
5. SDL2 GameController pad backend on Windows.

New in this commit:
1. **`lift_policy_modules.py` also lifts a raw SPURS job (JOBCRT Ver13) from the EBOOT.** Before this, it was dropped at "Loading…" with `dispatch MISS`. The latest Windows log has 0 misses.
2. **`cellSaveDataAutoLoad`/`AutoLoad2`:** a callback that reports `ERR_NODATA` now returns `CBRESULT`, as the RPCS3 log of this boot shows. Upstream returned `CELL_OK` for flOw, and LBP then read a profile it never wrote.
3. **`cellKbRead` and `cellKey2CharGetChar` registered.** While faked, they returned garbage, and the game called `abort()` right after the intro movie.
4. **`cellMusicInitialize2` and `cellSearchInitialize`** now queue their INITIALIZE_RESULT callback (new files `cellMusicUtility.c`, `cellSearchUtility.c`).
5. **`PAD_LOG=1`** prints port 0's button mask on change, to check a handheld's mapping.

### Deviations
- **The flOw `CELL_OK` compat in AutoLoad is gone for every title, not just LBP.** This repo builds only LBP.
- **Only the debug APK, arm64 only.** No release signing yet.
- **cmdline-tools 24.0 records the SDK licence itself, with no prompt.** So `sdk_packages.ps1` was run only after the user accepted the terms.

### Known risks
- **About 1 in 2 Windows runs quits early** with `sys_process_exit(0)` at about 1,570 log lines. Cause unknown.
- **`cellKey2Char`'s signatures are off:** `Open` gets a pointer where it expects an arrangement number. `GetChar` always answers "no characters", so keyboard text entry will not work.
- **The job lift still has 404 `.word` TODOs** (unsupported SPU words). None is known to have been hit.
- **Logcat's buffer rolls over in long runs.** `files/log.txt` on the device is the complete record.

### Not checked
- The Xiaomi phone, the Retroid Pocket 5/6 and the Odin 3. Only the Thor ran.
- Thor buttons other than ✕ and ○.
- Audio on Android.
- Steps 6 and 8, and the Xiaomi `deviceidle` whitelist (no Xiaomi device).

## Gate 3, continued (2026-12-11): past "Loading…" on Windows, intro movie at 1x

Not committed yet; the Thor has not run these changes.

### Fixed
1. **Intro movie at 2x.**
   - **Cause:** LBP's flip commands wait on GCM label 0x41 (semaphore acquire), which its own vblank handler `func_0037A498` releases every second vblank. Our FIFO walker skipped acquires, so flips ran at our 60 Hz tick, and Bink shows one movie frame per flip.
   - **Fix:** `GCM_SEMA_ACQUIRE=1` and `GCM_SEMA_ACQUIRE_MS=2000` are now defaults, in `scripts/run_windows.sh` and in the Android `setenv` block of `game/main.cpp`. These are existing runtime switches.
   - **Result:** the movie's audio port is now open about 70 s (it was about 35 s; the file is 75 s).
2. **"Loading…" never clears (issue #6).**
   - **Cause:** LBP runs even offline single-player through its network session layer. It binds UDP `0.0.0.0:3658` and sends its session messages to `127.0.0.1:3658`, i.e. to itself. Our offline `sys_net` model dropped every send and answered every receive with EWOULDBLOCK.
   - **Consequences:**
     - The net manager (`func_0011C698`, sequence 2) waited 30 s at op 0x03 for a reply, then tore the session down.
     - The routing word `T+0x984` was never set.
     - Message 0x10 was never sent, so the Loading flag `0x8C2FB5` stayed 0.
   - **Fix** (`runtime/ppu/ppu_sysprx.cpp`, in `patches/ps3recomp-lbp.patch`): an in-process loopback. Datagrams sent to 127/8 on a port a socket here has bound are queued and returned by `recvfrom`/`recv`, and `select` reports those fds readable. No host socket is opened, so online stays off.
   - **Result:** the flag is set (`func_001109B8`). The second `cellGameDataCheck`, `CreateGameData`, the `littlefart1` profile save and `voiceover.fsb` follow, in the same order as RPCS3. After 150 s Sackboy is standing in the first level (`run/shots/loopback-150s.png`).

### Ruled out on the way
- Pad input: auto-pressed Cross/Start changed nothing.
- The NpId mismatch: `GetNpId` returns `PS3Player` while status is OFFLINE, and the game handles that.

### Deviations
- `sceNpManagerGetNpId` still succeeds while offline; LBP expects `SCE_NP_ERROR_OFFLINE` there and then uses `OfflinePlayer`. It is left alone because LBP copes with it.

### Known risks
- **A 2 s acquire timeout fires 12 times during boot** (label 0x41 before the vblank handler is set up). That adds up to about 24 s of drain stalls before the movie. The cost was not measured.
- **The loopback only covers `sendto`/`recvfrom`/`recv`/`select`, not `poll` or `recvmsg`.** LBP does not use those for this socket.

### On the Thor (2026-12-11)
- **The Thor also gets past "Loading…".** The `littlefart1` profile is saved, and Sackboy is in the first level (`run/shots/android-20261211-192508.png`).
- **The level runs at about 1.5 fps on the Thor.** Windows manages about 4 fps.
- **The semaphore default is not the cause.** With `GCM_SEMA_ACQUIRE=0`, Windows is still at 3.7–4.3 fps. In-level performance is the next blocker.
- **Android only:** acquires on labels 0x4E0, 0x4F0 and 0x500 give up after 2 s, 12 times in 200 s. Windows never waits on those labels after boot.
- `env.txt` on the Thor has `PAD_AUTOPRESS=1`, so the movie was skipped there and its speed was not checked on Android.

### Not checked
- The intro movie's speed on the Thor.
- Gameplay past the first level's start: input, audio.

## Gate 3, continued (2026-12-12/13): in-level speed, depth read on the GPU

### What the texture-cache counters showed
- In the first level on Windows, per 60 frames: 26,648 texture binds, all cache hits, 0 misses, 0 evictions.
- **But 5,076 re-uploads (about 36 GB), 5,071 of them because the texture had been rewritten.**
- One texture caused all of them. LBP reads its 2560×720 Z24S8 depth buffer (`0x01EC0000`, pitch 10240) as a linear A8R8G8B8 texture about 86 times a frame. A 768×768 depth at `0x01C80000` is read the same way.
- Each read went through guest memory. The engine waited for the GPU, read the depth back, converted it on the CPU, wrote it to guest memory, then decoded and uploaded the texture again.
- ps3recomp already avoids this on Metal: the `depth_as_color` backend hook converts on the GPU (ps3recomp PR #499, n0madic). **The Vulkan backend had no such hook.**

### Fixed
- **`depth_as_color` for Vulkan** (`libs/video/rsx_vulkan_backend.c` and the new `libs/video/vulkan/rsx_vk_depth_argb.comp`, in `patches/ps3recomp-lbp.patch`).
  - It runs in command order on the GPU: copy the depth aspect to a buffer, run a compute shader that writes the same texels the CPU path produced, then copy them into a pooled snapshot image.
  - It covers D32 depth formats read as A8R8G8B8. Anything else still goes through guest memory.
  - **Rounding check:** the shader rounds `d * 0xFFFFFF` exactly, using two 32-bit halves. A C mirror of it matched the engine's double-precision formula on all 1,065,353,216 floats in [0, 1), plus 1.0, NaN and negative values.
  - The shader's SPIR-V header was generated with a `glslangValidator` built locally from the pinned `tools/glslang-src`. Nothing was downloaded.

### Results
| | Before | After |
|---|---|---|
| Windows (RTX 5080), first level | 3.9 fps | **24.4–27.9 fps** |
| Thor, first level (mean of in-level samples) | 1.40 fps | **2.35 fps** |

- **Windows picture:** same as the old path (`PS3RECOMP_ENG_DEPTH_VIA_GUEST=1`). Screenshots in `run/shots/series-*.png`.
- **Thor picture:** correct (`run/shots/thor-dac-level.png`).
- **The cardboard arrow is a prop that pops in after a few seconds.** It looked missing at first because, at 25 fps, the screenshot was taken at an earlier moment of the level. A series of screenshots over time settled it.
- **Nothing else reads the depth's guest bytes.** I checked four ways, which together justify skipping the store:
  - no texture lands inside a depth;
  - no NV3089 blit reads from a depth;
  - only the two depth reads above use those addresses;
  - with the pages set to no-access during a run, nothing touched them.

### Ruled out on the way
- **Black frames on the Thor (two runs):** the Thor was in "Only bottom screen" mode, so `screencap` of the top display was black. With the top screen back on, the frame is correct.
  - `PS3RECOMP_VK_DUMP` (the renderer's own frame dump) checks the picture without depending on the display.

### Known issues
- **The Thor is still at about 2.4 fps.** Its bottleneck is elsewhere; the next step is to profile it.
- **On Windows the game sometimes exits about 1 s after start** (the main thread calls `sys_ppu_thread_exit` right after pad polling begins). It happened 4 times in about 12 runs, with or without `PAD_AUTOPRESS`. Not investigated; rerunning gets past it.
- **On the Thor, `PAD_AUTOPRESS` restarts the level** (it pulses Start and Cross in the level). The Thor's `env.txt` now holds only `PAD_LOG=1` and `PS3RECOMP_VK_FPS=1`.

### Not checked
- The Vulkan validation layer. It is not installed and would need a download.
- Depth formats other than D32: they still take the guest-memory path.

### Draw batching on by default, views die after the flush (2026-12-13)

A 20 s `simpleperf` profile on the Thor in the first level summed to about one core across all threads: the threads were waiting, not computing. Every draw was its own submit plus a fence wait (`VK_DRAW_BATCH` was off). With it on, the batch still averaged 3.3 draws per submission. A flush-reason probe showed 98% of flushes came from `vk_eng_release` destroying the views of the previous depth conversion (`eng_zdepth_as_color` swaps one in every time the depth changes). Those views are now queued and destroyed by `vk_eng_flush` after its wait.

| Thor, first level | fps (in-level samples) |
|---|---|
| before (c68e1cc) | ~2.35 |
| `VK_DRAW_BATCH=1` | 3.3–5.0 |
| plus deferred view destroys | 4.8–7.9 (most ~6) |

Windows: unchanged at 25–30 fps, picture correct. Thor: picture correct (`run/shots/thor-deadviews.png`).
Not checked: the Vulkan validation layer (not installed); a level other than the first.

### Render area bounded by the scissor (2026-12-13)

An off-CPU profile at ~6 fps: the main PPU thread spends 47% of its time in a 300 us poll of `cellGcmGetFlipStatus` (guest `0x0037A894`), and the RSX thread 35% in the present's fence wait, i.e. the GPU needs ~50-60 ms a frame. The engine records one render pass per draw with `renderArea` = the whole surface (2560x720 for LBP's main target); on a tiler each pass loads and stores its render area. Bounding it by the draw's scissor (which already clips the draw) gives the Thor ~8 fps (in-level samples 6.2-9.6). Picture unchanged on the Thor and on Windows.
The present thread (`PS3RECOMP_RSX_PRESENT_THREAD=1`) was tried: 5-8 fps, no gain, left off.
Next: keep one render pass open across consecutive draws to the same targets.

### GPU time is the depth read, not the render passes (2026-12-16)

GPU timestamps per kind of work (Thor, first level, per 5 s): depth_as_color ~2150 ms over ~1900 conversions (~1.1 ms each), all draw passes ~115 ms, clears and the rest ~4 ms. LBP draws an object (LEQUAL, depth write, full-screen scissor) and reads the 2560x720 depth back as A8R8G8B8 about 45 times a frame, so every read converts the whole depth again. Ruled out with measurements: merging consecutive draws into one render pass (slower on Adreno: 5.8-7.1 fps), dropping the barrier between passes (no change), converting only the area written since the last read (the writers' scissor covers >=90% of the target in 98.5% of conversions).
Of a conversion, the compute pass was 60%: it now moves four texels per invocation with 16-byte loads and stores (same rounding function, bit-identical), 0.70 -> 0.32 ms, a conversion 1.16 -> 0.86 ms.

| Thor, first level | fps (in-level samples) |
|---|---|
| render area = scissor (cad23e9) | ~8.5 |
| vectorized conversion | 9.0-10.4 |

Picture unchanged on Windows and the Thor. Next: the depth read without a conversion (the reading draw samples the depth itself), or the CPU side of the frame (~60 ms).

### Stopped: the CPU side of the frame (2026-12-16) - 3 hypotheses failed

Ceiling test (each depth read reuses the last conversion, stale picture, test only): 12.7-17.6 fps, so depth reads cost ~35 ms of a ~105 ms frame and ~70 ms is CPU-side.
Profile at that ceiling (simpleperf on+off CPU, 10 s): no thread is busy (busiest SPU thread 35% on-CPU, main PPU thread 12%, RSX thread 6%). The main PPU thread is blocked 50% in `cellGcm_fifo_recycle` (waiting for the walker to take the ring's wrap jump, polled with Sleep(1)) and 35% in its flip-status poll (guest 0x0037A894); the RSX thread is asleep 89%; SPU threads idle 69-91% in `spu_taskset_wait_signal`. Guest 0x0037F27C spins ~560k usleep calls/s on the minimum of seven 16-bit SPU progress counters.
Failed hypotheses (Thor fps, first level, all ~9-10 like the baseline 8.9-11.5):
1. Walker wake-up latency: `PS3RECOMP_GCM_PPU_PUT_KICK=1` 9.4-11.4.
2. Whole-ring flushes serialising PPU and walker: `GCM_FIFO_SEGMENT=32768` 7.3-9.8; with put-kick 7.8-10.8.
3. Vblank/flip handler delivery blocked behind the main thread: `GCM_HANDLER_THREAD=1` 8.4-11.4.
Not yet known: what the walker is waiting for while the main thread waits on it (an acquire on label 0x41, whose value LBP's vblank handler writes, is the next thing to trace, e.g. with PS3_FTRACE), and whether flips are quantised to 33 ms.

### Frame trace: GPU work now overlaps the SPU job chain (2026-12-16) - Thor ~9.5 -> ~14.5 fps

`PS3_FTRACE` (ps3recomp's who-waits-for-whom timeline) on the Thor, plus two temporary spans (Vulkan present, flip marked done), gave each frame as a serial chain:
1. the RSX walker blocks on an ACQUIRE of label 0x4E0 for ~85 ms; `PS3RECOMP_SPU_PUT_WATCH=200004E0` shows SPU 0 running the SPURS policy module (image 100) writes it when LBP's SPU job chain ends;
2. only then the flip's present, ~73 ms: the frame's draws and ~45 depth conversions, recorded during a 10 ms drain before the acquire, sat unsubmitted in the batch until the present;
3. the flip is marked done, the main thread (waiting on flip status) starts the next frame.
Fix: when the walker blocks on an ACQUIRE it hands the GPU what it has recorded (`rsx_draw_engine_flush()`, which existed and was unused). The GPU work now runs while the SPUs do; the present takes 4-10 ms.

| Thor, first level | fps (in-level samples) |
|---|---|
| before (04a5686) | 8.9-11.5 |
| flush on a blocked acquire | 13.5-15.9 |

Picture unchanged on the Thor (Windows not run this round, by request).
Also ruled out on the way (all ~9-10 fps): `SPURS_IDLE_MAX=0`, `PS3RECOMP_SPURS_WORKER_WAKE=1`, both. The SPU job chain (~70 ms a frame, five policy-module threads each ~20% busy, in two bursts) is now the frame's critical path.

### After the flush: the SPU job chain is the frame (2026-12-17)

At ~14.5 fps the frame is the RSX's wait on label 0x4E0 (~70 ms, LBP's SPURS job chain) plus a 4-10 ms present. Tried on the Thor, none moved it (all 13.9-17.0 fps like the baseline): `PS3RECOMP_SPURS_WORKER_WAKE=1`, with `SPURS_IDLE_MAX=0`; pinning every game thread to cpu3-7 with `taskset` (threads did wander onto the A510 cores before). Cores run at ~2.3 of 2.8 GHz and the X3 at ~2.5 of 3.2 GHz during the level.
What the chain looks like (trace with temporary SPU spans, an older slower build): ~370 policy-module runs a frame, median 0.04 ms, at least one lane busy ~58 ms of the wait; the job workers use only ~11% of a core each and the whole process ~1.4 cores. So the chain is a long series of small dependent links, not computation. Next: one run with both the SPU spans and an on/off-CPU profile, to see what each link waits on.

### The in-level freezes: a ring-wrap deadlock (2026-12-21)

Every 6-7 s the level froze for 2 s or ~5 s (fps samples of 0.5-5). A label probe showed each freeze starts with the walker's `get` at the end of the 4 MB command ring (0x3E....-0x3F....): LBP's buffer-full callback (`cellGcm_fifo_recycle`) writes a JUMP to the ring start and waited until the walker took it, while the walker sat on an ACQUIRE of label 0x4D0 (==2) or 0x410 (==1) that LBP's main thread sets (guest 0x007A4A2C) only after that callback returns. The 2 s no-progress bound of the recycle wait or the acquire's own 2000 ms bound broke it, sometimes one after the other.
Fix: the recycle stops waiting when the walker sits on the acquire it blocked on and is in the back half of the ring (the title then has half a ring before it could reach unread commands; every later wrap still waits as before).

Thor at stock clocks (an underclock was on in some earlier Thor runs, from about 2026-12-17; numbers before this entry may be low), first level, ~140 s window, alternating runs:

| | FPS samples | freezes (<3 fps) | fps outside freezes |
|---|---|---|---|
| before (652b765) | 90, 91 | 16, 18 | 13.9, 14.2 |
| ring-wrap fix | 162, 157, 155 | 0, 0, 0 | 14.8, 14.7, 14.8 |

Correction (2026-12-21): this entry and the message of 815dcd3 first derived "~1.75x the frames" from the number of FPS lines, but the line prints about once a second, not per N frames. Measured properly (`scripts/fps_level.py`, total frames / total time, freezes included) the fix took the true average from 8.0-8.1 to 14.7-14.8 fps (~1.8x). Picture unchanged on the Thor (Windows not run, by request).
Also ruled out with stock or under-clock A/Bs: `SPU_DMA_REPEAT_BACKOFF_MS=29000` (no repeat episodes happen in the level), `PS3RECOMP_GCM_FLIP_PACING=adaptive`, `SPURS_IDLE_PROBE=0` (slower).

### The blocked-acquire flush no longer waits for the GPU (2026-12-21) - Thor ~14.8 -> ~16 fps

A trace with temporary spans (each SPURS policy-module run with its wall and CPU time, each dispatch, each vblank tick, the flush) showed:
- policy-module runs are CPU-bound (wall ~= CPU), so no sleep inside them (rules out the DMA repeat back-off);
- the flush added at the blocked ACQUIRE (652b765) was submit-and-wait: the walker sat ~77 ms per frame in a GPU fence wait, on the thread that also ticks the vblank (0-1 ticks during it, then a burst), and the 0x4E0 acquire could only end after it.
Fix: a new flush reason, RSX_BE_FLUSH_KICK, used only by that flush; the Vulkan backend submits the batch and returns (`vk_eng_flush_async`). The command buffer, fence, rings, descriptor pool and deferred views stay owned by it until `vk_eng_settle()` waits; every former "flush if pending" site, the batched draw before it takes ring space, the staging upload and `vk_submit_and_wait` settle first. Flush now <1 ms, vblank ticks keep running (5-6 per wait).

| Thor, stock clocks, ~140 s | FPS samples | freezes (<3 fps) | fps outside freezes |
|---|---|---|---|
| ring-wrap fix (815dcd3) | 162, 157, 155, 161 | 0, 0, 0, 0 | 14.7-14.8 |
| async kick | 150, 154, 157 | 1, 0, 1 | 16.0, 15.5, 16.4 |

Picture unchanged on the Thor. Not run: Windows (by request; the engine change applies there too), the Vulkan validation layer. The occasional single sub-3 fps sample is not yet explained.
Still open: per frame the SPUs are idle 26-41 ms of the ~75-90 ms (traced) 0x4E0 wait while the main thread waits on flip status; no PPU thread runs then either, and probing more often (`SPURS_IDLE_MAX` 0/1/2: 10.6/15.3/15.1 fps) does not find the work sooner, so the next job list really becomes ready later. What releases it is the next thing to find. (Wrong: see the next entry. The work was ready; the scheduler did not look.)

### LBP's job lists start on time: real SPURS admission (2026-12-21) - Thor ~15.7 -> ~21 fps

The 20-28 ms per frame with idle SPUs was the scheduler. LBP's 14 SPURS workloads are WWS job queues (MAIN, PRE_SKIN, ... SPLUID0/1, MAIN_JOB_ASYNC0/1). It sets SPLUID's ready count to 8 about 15 ms into a frame. By default ps3recomp spends one count per admission, so eight empty runs used it up within 0.2 ms, before the list could run. After that only idle probes find it: all backed-off queues fall due on the same 16th pass, there are 5 lanes, so a queue can wait three rounds. The earlier entries missed this because the gap analysis dropped runs under 0.2 ms, and because the back-off switches were tested while the walker still blocked on the GPU.
`SPURS_IDLE_PROBE=0` leaves the count alone, as the real kernel does; the job manager clears it itself (ps3recomp added the mode for Resistance 3, which uses the same job manager). `PS3RECOMP_GCM_FLIP_PACING=adaptive` completes a flip when it executes instead of on the next 60 Hz tick. Both are now Android defaults in `game/main.cpp`.

Thor, stock clocks, first level, true average (freezes included):

| | fps | median frame | stalls > 1 s |
|---|---|---|---|
| before (1386198) | 16.0, 15.3 | 62 ms | 0, 1 |
| back-off 1 / 2 (`SPURS_IDLE_MAX`) | 18.0 / 18.8 | 54 / 51 ms | 1 / 1 |
| real admission | 19.9 | 51 ms | 0 |
| real admission + adaptive flips | 20.9, 21.0 | 48 ms | 0, 0 |

No further gain from `PS3RECOMP_SPURS_WORKER_WAKE` (20.8), `PS3RECOMP_SPURS_STORE_WAKE` (20.9) or `PS3RECOMP_GCM_PPU_PUT_KICK` (21.2). Picture correct in the level and the intro movie.
Not checked: the build with these as defaults (the Thor lost its connection during that run; the numbers come from the same switches in env.txt), Windows (its defaults are unchanged), levels other than the first.
Known issue: 1 of ~45 Thor runs quit by itself during boot with a clean `sys_process_exit(0)`, the same as the intermittent quit on Windows. Not yet investigated.

### Why some boots quit while loading (2026-12-21) - fixed, proven on the Thor (2026-12-22)

34 of 205 logged boots with a finished loader thread ended in a clean `sys_process_exit(0)` a second or so in, on Windows and on the Thor. In 32 of them LBP never opened its update files (`patch5`-`patch8.farc`, `patch.sdat`), so the 1.30 executable ran on the unpatched disc data.
- The loader's *Caches* step (guest 0x00076954) mounts the update only if the byte at 0x009626B0 is set. *BootCheck* (0x00379ABC) sets it at once when `cellGameBootCheck` reports the PATCH attribute; otherwise a JobManagerWorker job (0x00379EC0) sets it whenever its `cellGameDataCheck` is done.
- ps3recomp always reported no attributes, so the two threads raced. The worker's first 10 ms poll (lr 0x0037A0D0) shows who won: worker first in 119 of 119 good boots, loader first in 32 of 32 boots without the update. The other 2 early quits had the update mounted and have another cause.
Fix: `PS3_GAME_BOOT_PATCH=1` (ps3recomp `cellGame.c`, off by default; on in `game/main.cpp` and `scripts/run_windows.sh`, because this port is always built from the 1.30 update) reports the PATCH attribute, and `cellGamePatchCheck` opens the update's directory. The loader then sets the flag itself.
Checked: ps3recomp's `test_game_patchcheck.c`, extended for a patched boot, passes; the APK builds.
Proven on the Thor with a test build that delays the worker's check by 300 ms, so the loader always wins the race (temporary switch, not in the source). Boots alternated, 45 s each:

| | boots | result |
|---|---|---|
| `PS3_GAME_BOOT_PATCH=0` | 2 | both quit with `sys_process_exit(0)`, no update file opened |
| `PS3_GAME_BOOT_PATCH=1` | 2 | both opened `patch5`-`patch8.farc` and `patch.sdat` and played the intro |

The clean build then ran 230 s into the first level: 21.0 fps true average, median frame 48.1 ms, no stall over 1 s, picture correct. That run used no switches, so it also covers the SPURS and flip defaults of 8ff3d90, which had only been measured through env.txt. (The fps here are too high: see the next entry.)
Not checked: Windows (the PC was in use). The 2 quits with the update mounted are still unexplained.

### Correction: every fps number above is too high (2026-12-22)

`[RSX FPS]` counts host presents, not the game's frames, and since Gate 2 `frame_clock` in `game/main.cpp` presented most frames twice: it left the flip-pending flag set, so its next pass presented the same frame again. Found by counting flips in a frame trace (58 in 5 s, 11.6 fps) next to an fps line of ~20.
Fixed: the pending flag is taken with the flip, so one flip is one present and `scripts/fps_level.py` counts game frames. The fix itself does not make the game faster (12.4 -> 12.7 fps).

| Thor, stock clocks, first level | reported | game frames |
|---|---|---|
| ring-wrap entry, "before" (652b765) | 8.0-8.1 | ~4.8 (292 flips in a 60 s trace) |
| async kick | ~16 | ~9.2 (46 flips in 5 s) |
| real admission + adaptive flips (8ff3d90) | 20.9-21.0 | 12.1-12.4 (flip counter in 7 logs) |

Numbers without a flip count next to them, Windows included, are unverified: up to 2x too high. The steps were real, and the last one was measured again with the fixed counter: `SPURS_IDLE_PROBE=1` with fixed flips 8.8 fps, real admission alone 10.5, with adaptive flips 12.7. An earlier remark that tracing doubles the frame time was the same error.

### The depth is converted once a pass, not once a draw (2026-12-22) - Thor 13.8 -> 20.5 fps

A trace of every fence wait showed the level was limited by the GPU: the batch kicked at the 0x4E0 acquire ran ~66 ms of an ~80 ms frame, and the walker waited for it. A log of two frames showed why: 63 conversions of the 2560x720 depth to A8R8G8B8 a frame. LBP lays down all depth in one pass, then draws the scene over it (LEQUAL, depth writes on) with a shader that reads that same depth. Each draw counted as a depth write, so the next one converted the whole depth again, although it held the same values.
Fix: ps3recomp's opt-in rule for colour targets, `PS3RECOMP_ENG_FEEDBACK_PER_PASS=1` (draws of one pass share one copy), now covers the depth conversion too. A depth clear, a texture cache invalidate (0x1FD8) from the game and a new target set each end the sharing. On by default on Android only.

| Thor, stock clocks, same build, alternating | fps | median frame |
|---|---|---|
| off | 13.8, 13.8 | 69 ms |
| on | 20.6, 20.3 | 48 ms |

Checked: `test_rsx_draw_engine.c`, extended for this, run on the Thor both ways: the new checks fail without the fix and all pass with it. The level picture with it on differs less from off (54.5 dB PSNR) than two runs of the same setting differ from each other (42-44 dB).
Also tried: `PS3RECOMP_VK_DIRECT_PRESENT=1`, no more frames, left off.
Not checked: Windows (the PC was in use; its defaults are unchanged), the Vulkan validation layer, and any scene but the opening of the first level. An object drawn in the second pass but missing from the first would not show in the depth that later draws of that pass read.

### SPU floats run natively (2026-12-22) - Thor 20.4 -> 24.4 fps

`SPU_FLOAT_RZ=1` (ps3recomp opt-in, arm64) runs SPU code in round-toward-zero with flush-to-zero, so single-precision maths needs no emulation. While the GPU was the limit it changed nothing (12.7 fps both ways, although SPU time fell from 142 to 103 ms a frame). With the depth fix in:

| Thor, stock clocks, same build, alternating | fps | median frame |
|---|---|---|
| off | 20.4, 20.3 | 49 ms |
| on | 24.3, 24.4 | 41 ms |

On by default on Android now. ps3recomp's `test_spu_float_exact.c`, run on the Thor: 446,840,832 lanes bit-identical in both modes, and no mismatch in double precision.
The final build, no switches set, ran 193 s in the first level: 24.0 fps (4634 frames), median frame 41.9 ms, worst 0.4 s; 25.0 fps in the first 30 s, ~23.6 after two minutes (the slow drop is unexplained). The picture was compared at 73 s: on against off 46.4 dB, two runs of off 41.6 dB.
After ~3 minutes without input the game leaves the level and plays `goty_level_being_created.bik` at 30 fps, picture correct. `scripts/fps_level.py` now stops counting there; it would have made the run above 25.0 fps.
Not checked: sound, the controls inside a level, levels after the first.

### Only the native SPU float path is compiled in (2026-12-22) - Thor 24.5 -> ~25.2 fps

With the depth fix and native floats in, a new trace showed the GPU wait down from ~40 to under 2 ms a frame. The five SPU lanes are now the limit: busy for ~35 ms of a 41 ms frame, 106 ms of SPU work a frame.
Every SPU float operation still carried both paths and read FPCR to choose. The Android build now defines `SPU_FLOAT_RZ_ONLY` (C sources only): the choice is constant, and `spu_float_mode_enter` always sets the mode, so the two cannot disagree. `SPU_FLOAT_RZ=0` has no effect in that build. A function of the hottest job went from 19139 to 9346 lines of disassembly, the APK from 211 to 207 MB.
Thor, alternating builds, ~73 s in the level: 25.4 and 25.2 fps, against 24.5 for the build before. Picture correct.

Next: ~25% less SPU time a frame is needed for 30 fps.
- Check which cores the SPU threads run on. The Thor has 3 slow cores (capacity 280, against 855 and 1024 for the 5 fast ones) and nothing pins the threads, so a lane may sit on a slow core. Not measured yet: the first attempt failed.
- Then the hottest job, `jobmod_a091e6316980_eC798` (about half of SPU time in the profile taken before these fixes).
- Still unchecked: sound, controls in a level, later levels, Windows with these changes.

### Some starts ran at 19 fps, others at 25: the RSX thread on a slow core (2026-12-23) - fixed

The same build gave 25.2 fps yesterday and 19.2 and 18.4 today. Each run is flat from start to finish: ~26 or ~19, nothing between (2 of 7 starts today were slow). Sampling each thread's core during a slow run: the RSX thread was on the slow cores (0-2, capacity 280) 80% of the time, the SPU lanes almost never, and the fastest core was nearly idle. Moving threads live with `taskset`, all within one run:

| placement (one run, ~15 s each) | fps | RSX thread busy |
|---|---|---|
| RSX and audio threads on slow cores | 20.4, 19.4 | 50-54% |
| only the RSX thread kept to fast cores | 25.0 | 22% |
| RSX and main thread kept to fast cores | 24.2 | 23% |
| RSX, main, SPU and audio threads kept to fast cores | 23.3 | 22% |

In another run, one SPU lane pinned to each fast core gave 21.8, against 25.8 for that run's default (a fast start). So only the RSX thread is touched: `keep_off_slow_cores()` in `game/main.cpp` leaves out the cores with the lowest `cpu_capacity`, and does nothing on a device whose cores are all alike. The kernel (5.15) keeps the setting when the game goes to the background and back.
After it: 5 fresh starts gave 24.9-25.6, and none of the 5 runs since was slow either. The A/B runs of 2026-12-22 were all fast starts, so their comparisons hold.

### The game came back black after leaving it (2026-12-23) - fixed

Android destroys the window when the game leaves the screen. The next swapchain failed with `VK_ERROR_SURFACE_LOST_KHR` and the backend dropped its window for good: the game ran on at 25 fps and showed nothing. `vk_swapchain_lost` now makes a surface for the new window and keeps trying until it exists.
Checked on the Thor: Home and back, twice in one run and once in each of two more: picture back, ~25 fps at once, and the game pauses while away.
Also fixed there: the swapchain was remade every frame (4199 times in 150 s), after a device idle, because Android answers `VK_SUBOPTIMAL_KHR` to every present on the Thor's sideways panel. It is made 2 times now. No fps gain (25.3 against 25.4).
That second change first shipped with a mistake (`e1ded9c`): it ignored `SUBOPTIMAL` altogether, and half of the returns (4 of 8) came back squashed to 95% of the width. The window is 1920x1025 for a moment while the status bar leaves, and no other event reports that it grew. Now `SUBOPTIMAL` counts when the surface size differs from the swapchain: 0 of 8 squashed, with the small size seen 8 times in that run.
Not checked: Windows (PC in use; only the shared window check moved into one function there), the Vulkan validation layer, turning the device's screen off, other devices.

### The introduction level runs at the game's own frame rate (2026-12-23) - Thor 26.1 -> 30 fps

Correction first: what this file calls "the first level" up to here is the introduction level, before the Pod. The first story level, First Steps, comes below.

LBP shows one frame per two screen refreshes, so 29.97 fps is its ceiling on a PS3 too. What closed the gap:
- SPURS: a worker takes its next requested job itself, and a dispatch wakes one worker, not five.
- DMA: every command looked up its engine under one lock shared by all SPU threads. The lookup is remembered per thread now (`SPU_MFC_LOOKUP_CACHE=1`).
- SPU floats: a stretch of single-precision operations runs on the ARM core's own instructions, with one range check at its end and an exact repeat if that fails (`spu_lifter.py`).
- Our screen clock ticked at 62.5 Hz, not 59.94, so the game ran 4% fast.

Checked: 44,748 converted SPU functions, 40 made-up states each, give the same bits as the exact operations, and a planted bug is found. The introduction level can be finished with scripted presses, and the Pod opens after it.
Also fixed: the video on the level's TVs filled only a quarter of the screen. The TV shows a 640x360 part of a 1280x720 surface, and the whole surface was bound.

### First Steps, the first story level (2026-12-23) - Thor 17.5 -> 27.5 fps

Same savegame, same spot, stock clocks. Each row adds to the one above:

| Change | fps |
|---|---|
| before | 17.4-17.5 |
| the screen clock has a thread of its own | 22.4-22.8 |
| draw batches are submitted without waiting for the one before | 23.0-23.5 |
| direct present (`PS3RECOMP_VK_DIRECT_PRESENT=1`) | 23.6-24.0 |
| the SPURS ready count is stored without the instance lock | 25.5-26.0 |
| a zero sleep really sleeps, and a store of the put word wakes the drawing thread | 27.5 |

- The screen clock ran on the drawing thread. Beats that fell into a long drawing pass came late and reached the game as one, so its frames waited for a beat that should have been there.
- LBP's main thread waits for SPU jobs in a loop of `sys_timer_usleep(0)`. That call returned at once, so the thread spun for 20 of every 39 ms, mostly on the fastest core, and the SPU threads ran on the others. It now gives the core away for ~55 us. Four variants, alternating every 2 s within one run, 13 windows each: +2.0 fps (+-0.2) for the sleep alone, +2.5 with the wake-up as well, +1.3 with a 200 us sleep.
- Keeping the SPU registers in C variables across a converted function changed nothing measurable here. It stays, because the exactness test passes and later steps build on it.

Checked: `test_vulkan_draw_batch` on the Thor gives the same picture for all 6 batch sizes, and 3 versions broken on purpose fail. The SPURS scheduler tests pass 5 times each, and the sleep test passes in both modes. The picture in First Steps is correct.

A review of all this found, and these are fixed:
- The lock-free ready count could be lost where the scheduler lowers the count itself. That is the default admission, so Windows, not the Android app. A new check in `test_spurs_scheduler.c` fails 3 of 3 times without the fix and passes with it.
- About every 2 s one frame came a screen refresh early in scenes that run at the game's cap (31 and 30 fps in turn, where 29.97 is the cap). So the frame rates above can be up to 0.5 fps too high. The 2 s bound on a blocked wait counted from the first wait for a value, not from the current one. This is in ps3recomp itself. `test_gcm_flip_stream.c` has a case for it.
- Eight of ps3recomp's GCM tests no longer linked since our change of 2026-12-16 (one missing stand-in). They link and pass on this PC again.
- `test_vulkan_draw_batch` never filled a batch or a ring, as its header claims. It does now, and passes on this PC (RTX 5080). Not rerun on the Thor yet.
- Four comments about SPU diagnostics and two about batches said things that are no longer true.

Also in the code, but not measured yet: the Android build leaves most debug probes out of the SPU runtime, and lifted code sets DMA parameters without a call.

Not checked: any of the fixes and the last change on the Thor, leaving the app and coming back since the screen clock has its own thread, finishing First Steps, sound by ear, playing by hand, later levels, other devices, Windows, the Vulkan validation layer.

### The introduction level, looked at closely (2026-12-23)

Correction first: "picture correct" in the entries above was wrong. It meant that nothing stood out in the screenshots I took. Compared with footage of a real PS3, three things were broken:

| What was wrong | Why | Fix |
|---|---|---|
| Stickers missing, all but the last | the game clears its sticker sheet tile by tile; we cleared the whole sheet | clear only the rectangle asked for |
| The Pod's windows were opaque | glass is drawn into one of a pixel's two samples; we drew it into both | the sample mask is applied in the pixel shader |
| Popit open: Sackboy a stretched shape over the screen | ps3recomp pretends a PlayStation Eye is attached. The game writes its 1.2 MB picture over the triangle lists of Sackboy and the Pod | no camera (`PS3_CAMERA=0`) |

Speed on the Thor, stock clocks, scripted buttons, frames counted by the game's own flips:

| Part of the level | before | after |
|---|---|---|
| Popit open, a screenshot every 3 s in both runs | 17.9-21.7 fps | 27.3-29.0 fps |
| Popit open, no screenshots | not measured | 29.3-30.0 fps |
| 100-253 s of the level, 10 s blocks | 28.5-30.0 fps | 29.3-30.0 fps |
| hitches while a TV video plays | 114-132 ms, about every 3 s | 56-73 ms |

- The hitches: when a frame runs long, the game updates its video twice in one frame and polls for a picture that has not been sent to the graphics chip yet. It gives up after 1000 sleeps of 30 us. Android makes each of those about 90 us long. `PS3RECOMP_USLEEP_SPIN_US=31` makes them exact.
- Built shaders are saved now, also between starts (Android; on Windows only when started with `scripts/run_windows.sh`, and without the driver's part).
- The converted SPU code in this build against the exact reference, on the Thor, 44,748 functions: 40 inputs each, none differ, 24 not comparable because a time-out fell differently. Followed through their jumps with 2 inputs each: 6 looked different, but repeated alone all 6 are the same in both builds (each build had its time-out on another input); 232 not comparable.
- Leaving the game and coming back, 6 times in the Pod: same process, full picture, still moving, 30 fps afterwards.

Later the same evening:

- The switches are part of the app now. Those that every platform needs are in one place, `lbp_defaults` in `game/main.cpp`; before, half of them were set on Android only.
- That was also why Windows ran the level at 17 fps with freezes of 6-7 s (waits on a label that "gave up after 2000 ms"). Without any switch set by hand it now runs the tutorial at 25-30 fps while the PC was also compiling, longest frame 936 ms at the level start, no wait gives up, and the pictures of the Popit part are right.
- Leaving and returning 4 times inside the level on the Thor: same process, full moving picture, 30 fps afterwards.
- New textures and render targets no longer wait for the GPU (two waits each before). Level start on the Thor: 223 and 245 ms in two runs with all shaders saved, 272 ms in one that still built a few, against 278-293 ms in three runs before. The 417 ms given earlier came from a run that still had to build some shaders. `test_vulkan_draw_batch.c` covers it and fails on the old way.
- The hitches during TV videos: LBP's "game host" thread asks for a 33.3 ms wait and got 34 ms or more, so now and then a frame found no game tick and a later frame did two updates. `hle_net_select` now returns after 16 ms at most. Result on the Thor: no frame with two updates in 130 s (3 in 10 s before), 3 frames without a tick (3 in 10 s before). 10 of 3,889 frames took longer than 50 ms, the longest 66 ms, for other reasons. 10 s blocks from 152 to 274 s: 29.7-30.0 fps, before 29.3-30.0. One run each.

On 2026-12-24/25, on the Thor, scripted buttons, stock clocks:

- The very first start, no shaders saved: longest stop 2.0 s, before 3.1 s (one run now, two before). HLSL legalisation was most of our own part and is skipped now unless the validator refuses the module; the register files are cleared with lists instead of loops. Translation of 147 shader pairs 515 ms, before 2,086 ms; the driver's part 1,850 ms, before 1,613 ms. On the PC all 140 dumped LBP shaders draw bit-identical pictures (random inputs).
- With that build: the tutorial up to and including the Popit part looked right in 28 pictures (single pictures could not show the flicker below), 29.8-30.0 fps from 81 to 243 s, graphics chip 32-37 % busy at 401 MHz (33-38 % before). The end of the tutorial and the Pod are right too, windows see-through, 29.5-30.0 fps with a picture every 5 s. The Pod's first visit ever, with its shaders still to build, stopped for 766 ms.
- An independent review of the evening's commit found no fault in the picture or the timing. Fixed from it: the test for rectangle clears never ran the batched path the game uses; the saved shader file was rewritten 22 times a run with nothing new in it. The review's last step, a second reviewer trying to refute the findings, was not run.

Still open: about 2 s at the level start on the very first start, most of it the graphics driver. Later starts can still meet a few new ones there: while a level loads, the game draws with placeholder textures without gamma, and gamma is part of the shader text, so the mix depends on timing (14 of 95 pixel shaders differ only in that). 172 ms around the first picture of the Pod (242-261 ms before; one run). `PS3RECOMP_USLEEP_SPIN_US` also made the 10 us waits for jobs spin, about 1.7 ms of one core a frame (they sleep since the heat round below).

Flicker, 2026-12-25. The user played the level by hand on the Thor and recorded it: 29.7-30.0 fps, but textures flickered. "Looked right in 28 pictures" above missed that. There were three faults, each measured before and after with the same scripted run:

| What you saw | Why | Before | After |
|---|---|---|---|
| Stickers gone or scrambled for 1-7 frames | the game copies the table that says where each sticker lies to graphics memory; our texture cache was not told and noticed up to 7 frames later | 112 of 160 table changes late (PC) | 0 of 267 (PC) |
| All stickers scrambled for one frame | the game refilled that table for the next frame before we had made the copy. It has a wait for this, switched off | 7 of 295 copies (PC) | 0 of 281 (PC), 0 of 308 (Thor) |
| The picture of two frames ago for one frame | a flip that landed in the last 4 KB of the 4 MB command list was shown at once, before its frame was drawn | 13 in 280 s (PC) | 0 (PC and Thor) |

- The purple floor is right: two pictures from a real PS3 on the LittleBigPlanet wiki show the same strip in the same places.
- Also fixed: two 64 KB maps that the SPUs rewrite were noticed late in 29 of 258 changes and are now checked in full every frame; the quick check of large textures looked at one column only when the row length divided its step; a straight copy of the same size after a table copy would have gone into the table (found by reading, never seen).
- Each fix has a test that fails without it, except the game's own wait, which only the measurement covers, and the 2368-byte step, tested with one letter 40 rows high.
- Windows, final build: the level from 61 to 212 s at 29.2-30.0 fps, longest frame 154 ms at the level start, five pictures right. One earlier run had a single stop of 1.6 s that did not come back in later runs; cause unknown.
- Thor, final build: the whole tutorial and the Pod at 28.8-30.0 fps, recorder on; longest frame 223 ms at the level start, 213 ms at the Pod, after that 66 ms. Nothing gave up waiting. In that recording a script that looks for flicker still points at 42 places, some in the intro film; the 12 looked at by eye are all normal movement, and no old picture is shown again.
- The game sometimes logs "LIBAUDIO DROPOUT", on both devices, several at the same instant. The sound queue never ran empty while measured, and a higher priority for the sound thread did not help, so nothing was changed.

Known and left open: the smoke. The game's SPUs calculate it from two 128x72 pictures that the graphics chip draws, of what stands in the way and of what moves, and we do not hand those back: the SPUs read zeros (logged: no writes, about 20 MB/s of reads in that memory). Handing them back works, on the PC and the Thor, but waiting for the graphics chip costs 4-9 ms of every frame on the Thor: 27.1-29.3 fps in most of the level instead of 29.2-30.0. In the tutorial the result is used three times in a run, about 4 s each, and in the recordings of those moments no smoke can be seen, with or without the fix. So it is not in the app. Levels with visible smoke or fire need it, copied one frame late without waiting. Not compared with a real PS3.

Not checked: sound by ear in these runs, the fixes played by hand.

### Heat and CPU load (2026-12-25) - Thor 3.2 -> 2.0 cores busy, about 91 -> 74 C at the hottest sensor

The CPU was never at 100 %. In the introduction level the whole chip was 53-57 % busy and the graphics chip 32 %. The rings on the Thor's second screen show clock speed, not load. The CPU clocks on this Thor stay high even with no game running; see "Why the clocks never drop" below. That is not ours to change; everything below was measured with it.

Same scripted run, power taken from the battery (the USB cable feeds a part that is not in these numbers, so the difference counts, not the absolute value):

| Introduction level, 30 fps | battery power | cores the game keeps busy | hottest sensor at the end |
|---|---|---|---|
| before, 60 s | 6.15 W | 3.14 | 87 C |
| + no smoke calculation when there is no smoke, fewer wake-ups, no debug log | 4.30 and 4.36 W | 2.31 | 77 and 75 C |
| + vector maths with NEON, newer ARM instructions, thread variables looked up once per run | 3.83 W | 2.20 | 72 C |
| + small ones: job waits sleep, no double barrier, smaller tables | 3.88 W | 2.16 | 73 C |
| before, the whole level (215 s) | 7.03 W | 3.35 | 80-96, on average 91 C |
| after, the whole level (215 s) | 4.37 W | 2.21 | 64-87, on average 74 C |

One run each, except where two numbers stand; start temperatures differed by up to 17 C, the older build started warmer. In the calm part of the level (100-118 s) the load is 1.90 cores, 3.19 before.

- The smoke was the largest single cost: 75 SPU jobs in every frame, also with no smoke anywhere. The game asks itself "is smoke on?" (`func_0019198C`) and has a complete way to skip it. `lbp_smoke_on` in `game/main.cpp` now answers no after 30 frames without a dissolving object, a waiting puff or a cell to draw, and yes again at once. The log says `[smoke] on` and `off`; it came on 3 times in the tutorial, as the measurements before said it should.
- The thread that hands out SPU jobs was woken for every finished job, also when nothing could start. It is woken now only when a free SPU can start something. `test_spurs_ready_count.c` covers the rule.
- vperm, the float adds and multiplies and the float compares ran byte by byte. The NEON versions give the same bits in 2 million random and special cases on the Thor (`test_vmx_neon.cpp`; it fails on a version with one wrong sign of zero).
- The app is built for ARMv8.2 with fp16, dotprod and rcpc now (the brief's option). Phones without them, roughly before Snapdragon 855, stop with an illegal instruction. The launcher has to check this and say so.
- An independent review of the change found no hang and no picture fault. Fixed from it: two reads of the processor's own counter may swap, which could have given an SPU a random time; the counter also runs on while the device sleeps, which is left as it is.

Picture and speed with this build: the whole tutorial and the Pod recorded, 72 pictures looked at, all right; 30.0 fps in nearly every 10 s block, 28.5 at the level start (207 ms) and 28.7 at the Pod (386 ms, 215 ms in the run before). The flicker script points at 43 places, 40 before, normal movement when last looked at one by one.

One run in between was slow, 26-28 fps with 2.7 cores busy, just after somebody touched the second screen; two more runs directly after each other, without cooling, were at 30 fps again. Cause unknown.

Not checked: smoke that can really be seen (none in the tutorial), other levels, playing by hand, the Windows version of this change (it builds, not started yet), battery life on its own without the cable.

#### Why the clocks never drop (2026-12-25), read only, nothing changed on the device

With the game closed and the chip about 10 % busy, every sample was the same: cores 0-2 at 2016 MHz, 3-6 at 2707, core 7 at 1843, graphics 401, memory 4224. There are two separate holds.

1. Proven: AYN's own system service `pservice`. Every 10 s it writes lowest allowed clocks, also in the lowest mode, "Standard" (`cpu_init boot_completed cpugpumode=0` in the log, the values in its program code, the change times of the files):

| Mode | cores 0-2 | cores 3-6 | core 7 | graphics | memory |
|---|---|---|---|---|---|
| 0 Standard (set now) | 902 MHz | 1651 | 1843 | 401 | 4224, its top |
| 1 | 1229 | 2054 | 2477 | 550 | 4224 |
| 2 | 2016, the top | 2803, the top | 3187, the top | 615 | 4224 |
| Qualcomm's boot script, for comparison | 557 | 538 | 749 | - | - |

That explains core 7, the graphics chip and the memory in full. The graphics chip is not stuck: 401 MHz is the lowest it may go, it may go up to 680, and the game never needed more.

2. Proven later the same day: AYN's own panel on the second screen, the one with the clock rings (`com.odin.dualscreen.assistant`). While it is visible, Qualcomm's performance driver carries a request for the highest normal clock on cores 0-6 (`msm_performance/cpu_min_freq` 2016 and 2707 MHz). After a restart the request was gone for as long as the panel stayed hidden. Then the user opened and closed it while a script noted both, with the background video running all the time:

| Panel | Opened | Closed | Cores 3-6, open | closed |
|---|---|---|---|---|
| already open | - | 17:40:54 | 2707 MHz | 1651 |
| 1 | 17:41:01 | 17:41:09 | 2707 | 1651 |
| 2 | 17:41:27 | 17:41:31 | 2707 | 1651 |

How the panel causes it, by itself or through the display software, is not known. Ruled out on the way: ClusterTune (on Stock, no minimum set, and the request stayed when it was stopped), o2ptweaks, Qualcomm's Performance Mode app, the boot scripts, the Wi-Fi helper.

The panel was very likely open during the measurements above, since the high clocks were there in all of them. With it closed the game may run cooler; not measured yet.

### Touch controls (2026-12-25) - built, tested on the Thor, not yet on a phone

An on-screen PS3 pad: left stick, d-pad, the four face buttons, L1-L3, R1-R3, Select and Start. It shows itself while no controller is connected and hides while one is. `LBP_TOUCH=0` in `env.txt` turns it off, `2` shows it always.

- **Not a port of RACiT's C code, as the plan said.** RACiT draws its pad inside the Vulkan backend. Here it is an Android view on top of the game (`TouchPad.java`, rules in `TouchLayout.java`), so the drawing code is untouched and a hidden pad draws nothing. Layout, sizes, colours and stick feel are RACiT's (MIT, credited). `cellPad_set_touch` in the patch hands the state to the game as one 64-bit value.
- **Changed for LittleBigPlanet:** R1 (grab) sits by the right thumb. The right half of the screen is a stick that stays where the thumb holds it, not a camera drag, because the game uses it to move and turn objects. The "fire and aim" button is gone.

| Check | Result |
|---|---|
| Every button tapped on the Thor (`LBP_TOUCH=2`), 150 ms and the shortest tap `input` makes | 16 of 16 arrive with the right code, both times |
| In the game | START opens the pause menu, the drawn stick follows the finger |
| Built-in controls connected, automatic mode | "Odin Controller" on port 0, pad hidden |
| Speed in the Pod, pad shown / hidden | 29.8-30.2 / 29.8 fps |
| `scripts/test_touch.sh` (layout and finger rules, on the PC) | 213 checks pass, at 4:3, 16:9 and 20:9 |
| The six `test_pad_*` tests, run on the Thor | pass |

Two reviewers read the code; their four findings are fixed: a tap between two pad reads was lost, a remote or a keyboard with only direction keys counted as a controller and would have hidden the pad, a thumb landing between two buttons became the right stick, and a resting thumb redrew the pad for nothing.

Not checked: a real phone (the pad's size under real thumbs, several fingers at once outside the PC test, the back gesture at the screen edge), playing a level by touch, and power use with the pad shown. Size and opacity settings come with Gate 4.

**Signed off by the project owner on 2026-12-25, not tested by these scripts:** their own playthrough of the introduction level on the Thor, and the Windows check of the fix for boots that quit while loading.

### Gate 3: finished (2026-12-25)

Decided by the project owner on 2026-12-25: a test on other devices is no longer part of this gate. It becomes the milestone "Public playtest", which starts when 0.1.0 is released. So **only the AYN Thor has been tested**, and everything below is about the Thor unless it says otherwise.

| What the plan asked for in the Gate 3 report | Answer |
|---|---|
| APK size | 222,237,441 bytes (212 MB), arm64 only, debug-signed |
| Furthest point | the introduction level from start to end, the Pod, and the first part of the first story level, First Steps |
| Touch controls | they work, also inside a story level (below) |
| Frame rate | introduction level 30 fps, First Steps 28-30 fps (below); the game's own limit is 29.97 |
| Next blocker | none for Gate 4 |

**The last check: First Steps with the current app** (`8b344a3`), stock clocks, scripted buttons, starting from a kept savegame:

| | before (2026-12-23) | now |
|---|---|---|
| First Steps, standing at the start | 27.5 fps | 30.0 fps |
| Walking to the King and his speech bubble, 10 s blocks | not measured | 29.9-30.0 fps, longest frame 57 ms |
| The same with the touch pad on screen | not measured | 29.7-30.0 fps, longest frame 55 ms |
| Next to the King, bubble closed, jumping, touch pad on screen | not measured | 28.1 and 29.1 fps, with four screenshots taken in that time; not measured without them |
| Level start | not noted | one stop of about 0.46 s, in all three runs |

The heat work of 2026-12-25 is the likely reason for the gain; the steps were not measured one by one here. No wait gave up, no missing SPU code and no crash in the three logs.

**Sackboy by touch:** with the built-in controls left alone and the pad forced on (`LBP_TOUCH=2`), a drag on the drawn stick walked Sackboy from the start ring to the King. Circle closed the bubble, and cross made him jump, twice (pictures, and `port0 buttons 0x2000` and `0x4000` in the log). The save and `env.txt` on the Thor were put back, checksums equal.

**Against the plan, step by step:** steps 1-7 are done, apart from the parts that need the Xiaomi. Step 8: profiled with `simpleperf`, and the ARMv8.2 build is in. RACiT's `android_spu_fast.py` was not ported; our own changes to the SPU lifter and the scheduler (above) brought the game to its frame limit without it. The comparison with a phone moves to the public playtest.

Not checked, and not claimed: any device other than the Thor, First Steps beyond the King, later levels, a real thumb on the touch pad, battery life without the cable. Known and left open: about 2 s at the very first level start ever, smoke calculated from empty pictures (not visible in the introduction level), and the high clocks while AYN's panel is open on the second screen.

## Gate 4 - launcher, settings, saves

### Launcher, part 1: the player's own copy (2026-12-25) - built, tested on the Thor

The app now opens in a launcher. Without a game it explains what to bring and has one button, "Choose folder". It finds the disc copy (`PS3_GAME`), the installed 1.30 update and the decrypted `EBOOT.elf` anywhere in that folder, copies them and shows "Play". The app holds no game files: `game_files.txt` is a list of 256 names, sizes and SHA-256 sums, made by `scripts/list_game_files.py`.

- **Every file is checked** against that list while it is copied, and only gets its real name once it was right. So a damaged dump is reported by file name, and a stopped import goes on where it was. `PARAM.SFO` is checked by title and version instead, because dump tools rewrite it.
- **Saves are never touched:** the list only names files in `disc/PS3_GAME` and `hdd0/game/BCUS98208`; saves are in `BCUS98148_USER1`.
- **No PS3 firmware needed.** The game never opened `/dev_flash`, and the app decrypts `data.sdat` itself. The EBOOT does have to be decrypted by the player, with RPCS3.
- **Older processors** (no fp16, dotprod or rcpc) get a message instead of a crash.

| Check | Result |
|---|---|
| `scripts/test_import.sh`, on the PC | 25 checks pass; finds all 256 files in the real `input/` |
| Full import on the Thor, in a separate test app with its own folder | 256 files, 7.6 GB, about 20 s of copying in two parts |
| Stop halfway, choose the folder again | 143 finished files kept, no half file, went on to the end |
| New game from only what was imported, no `dev_flash`, no `env.txt` | film, introduction level; in a second run the Pod |
| Running game: Back, Home, app icon, Home, icon, Play | same process, still in the level |
| The real app over the old one | "Your game is ready", Play starts it, save and `env.txt` checksums unchanged |

Two reviewers read the code; their eight findings are fixed. The ones that mattered: on Android 16 a back gesture would have closed the game, a game left through Home could be closed by opening the launcher, and an `EBOOT.elf` left where RPCS3 writes it (in the update's `USRDIR`) was not found.

Not checked: a phone, a memory card or USB stick, Android 16, and the message for older processors on a real one. Not built: copying while the app is in the background.

Correction: this section first said the app holds no keys. That was wrong. ps3recomp's own code (`libs/filesystem/edat.c`, `runtime/ppu/sdata_decrypt.h`) contains published Sony keys for SDAT/EDAT files, and `libmain.so` has needed them since Gate 3 to read `data.sdat`.

### Launcher, part 2: no PC needed (2026-12-25) - built, tested on the Thor

Part 1 asked for two things only RPCS3 on a PC can make: the installed update and the decrypted program. Now the player brings only the disc copy, as one decrypted disc image (`.iso`) or as the folder `PS3_GAME`. The app does the rest once, during the import:

1. It downloads the official 1.30 update from Sony's server. Seven of the eleven packages hold every file that is still used: 361 MB instead of 467.
2. It reads the keys to unpack them from RPCS3's public source code on GitHub, at one fixed version. They stay in memory and are never saved. **The owner decided this on 2026-12-25**, over building the keys into the app or leaving the decryption to another app; it lifts the project rule "never download keys" for this one purpose.
3. It unpacks the packages, decrypts the program and `patch.sdat`, and checks everything against `game_files.txt`.

PS3 firmware is still not needed. The disc still has to be copied and decrypted by the player, which takes a PC with a suitable drive or a modified PS3; no app can do that part. For comparison: RACiT 0.5 still asks for an `EBOOT.elf` made with RPCS3.

- **Downloads are pinned.** `downloads.txt` has an address, a size and a SHA-256 for each. Sony serves the packages over plain HTTP only, so `network.xml` allows that for this one server, and the SHA-256 is what protects them. The addresses come from Sony's own update list. Ordinary systems do not trust that list's certificate; it was fetched with certificate checks on, against the Sony root certificates in the PS3 firmware.
- **The game itself stays offline.** The app now has internet permission, so three places in ps3recomp that ignored the offline setting (web requests, name lookup, own address) now obey it.
- Packages already in the chosen folder are used instead of a download, and so are an installed update and `EBOOT.elf` when they are right.

| Check | Result |
|---|---|
| Sony's real packages with the real keys, on the PC | program, `patch.sdat` and all other update files have the known SHA-256 (`PARAM.SFO` has none) |
| `scripts/test_import.sh`: made-up keys, packages, program and disc images; bad, missing and cut-off files | 44 checks pass |
| Thor, separate test app, folder with only a 7.3 GB `.iso` | complete game in about 93 s, 361 MB download included |
| The game from that import | opening film plays; its process has no internet connection at all |

Three reviewers read the code. Their findings that could stop a player or send them the wrong way are fixed, such as an incomplete installed update blocking the import although the app could download the right one. Left alone: two crafted disc images that could hang or crash the import, because the player picks their own file.

**To decide before any release:** the APK carries the keys named in the correction above. They could be left out if the import also decrypted `data.sdat`. The import's own decryption has a legal risk too: on 2026-12-03 Bandai Namco had Tekken 6 recompilations reported on GitHub partly for unlocking the game's program.

Not checked: a phone, a memory card or USB stick, mobile data, and an image made by a common dump tool (the test image was made by Windows from the same disc copy).

### Settings file and touch settings (2026-12-25) - built, tested on the Thor

The launcher has a "Settings" button now. It opens a screen for the touch controls, with the pad beside it exactly as the game draws it, because it is the same code (`TouchPad.java`):

| Setting | Range | Normal |
|---|---|---|
| Touch controls | Automatic (hidden while a controller is connected), Always, Off | Automatic |
| Size | 70-130 % | 100 % |
| Visibility | 20-100 % | 100 % |
| Toward the middle | 0-12 % of the screen's width; Select and Start stay | 0 % |

- **One file:** `settings.txt` in the app's files folder, `NAME=value` lines, after RACiT's model. The launcher writes it, the game reads it whenever it comes to the front, so a change shows without restarting the game. A value that makes no sense becomes the nearest allowed or the normal one; lines the app does not know are kept.
- **Large buttons:** from about 110 % the touch areas of neighbours overlap. A thumb between two buttons used to press both then; now the nearer one counts.
- `LBP_TOUCH` in `env.txt` still wins, for the test scripts.

| Check | Result |
|---|---|
| `scripts/test_touch.sh`, on the PC | 1,261 layout checks at 3 screen shapes, 3 sizes and both ends of the shift, and 11 for the file, pass |
| On the Thor, screen used with the controller and by touch | every setting changes the preview and the file |
| Game started with Always, 130 %, 50 %, 8 % | drawn like the preview |
| Home, other values, Play | same game process, new size at once |
| The same with Off | pad gone |
| Save and `env.txt` | checksums unchanged |

Two reviewers read the code; their six findings are fixed:
- With the buttons far in, a thumb just right of the middle got the left stick instead of the right one.
- On a 4:3 screen the edge of a large stick did nothing, or pressed the d-pad.
- "Settings" is hidden during an import: its screen could go dark and stop the copy.
- Changes are saved at once, not on leaving, so the game sees them on a second screen too, and an old copy of the screen cannot overwrite newer values. A double tap opens the screen once.
- The three choices stand below each other, so none is cut off with large text.

The second-screen, 4:3 and large-text cases are fixed from reading and, for the pad, by test; they were not seen on a device.

Not built: hiding single button groups and raising the lower buttons, which RACiT has. Not checked: another device, a small phone screen, and playing a level with a changed size.

### Double resolution (2026-12-25) - built, tested on the PC and the Thor

*Replaced later the same day by six sizes that change only the height: see "Six resolutions" below. The numbers here are of the old way, which drew 2560 wide.*

Settings has a "Picture" part with one choice: normal (1280 x 720, as on the PS3) or double (1280 x 1440). It is off by default and is used the next time the game starts; the screen says to close a game that is still open first, because Play goes back to it.

- **How:** the engine keeps thinking in the game's sizes. Only the Vulkan layer makes every picture it draws into twice as large each way, and scales drawing areas, clears and copies to match. After RACiT's `RACACIT_RES_SCALE` (MIT); here `PS3RECOMP_VK_RES_SCALE`, which the app sets from `LBP_RESOLUTION` in `settings.txt`.
- **Why 1280 and not 2560 wide:** the engine draws 2560 x 1440, but the game's own last step rounds every picture to 1280 columns. Measured on a picture from the Thor: the two columns inside one game pixel are identical, the two rows are not. So double is sharper from top to bottom only. An earlier version of this report and of the settings screen said 2560 x 1440; that was wrong.
- **Why no 75 % or 150 %:** LBP keeps two samples per pixel side by side in one wide picture, draws glass into one of them, and reads "the other one" a fixed step aside. At 50, 75 and 150 % that step hits the wrong sample: stripes on the pod's windows (seen on the PC). Whole factors work, so the engine takes nothing else (1 to 4).

| First Steps on the Thor, stock clocks, with the glass fix below | Normal | Double |
|---|---|---|
| Speed, standing | 30.0 fps | 29.9-30.0 fps |
| Speed, walking to the King | 29.9-30.0 fps | 25.2-30.0 fps |
| GPU clock and load | 401 MHz, 51-55 % | 680 MHz (its maximum), 79-86 % |
| Power, standing / walking | 6.2 / 8.6 W | 10.3 / 9.8 W |
| Hottest sensor, standing / walking | 87 / 93 C | 95 / 94 C |
| Longest stop, at the start of the level | 0.4 s | 0.5 s |

One run each, double after normal, so part of its heat may be left over from the first run. The first start at double stops for about 2 s while its shaders are built. So double is for stronger devices; on the Thor normal stays the right choice.

**The pod's glass was wrong, at normal size too.** This report first said "same picture, sharper" at double. Pictures from the Thor showed that the reflection in the pod's windows differed between the sizes.

- **Cause:** the game marks its glass with stencil 1 and reads that mark back as the blue byte of the depth picture, to step half a sample aside to the glass's own direction. The engine always gave 0 there. So at normal size the glass mixed its own direction with that of what is behind it: a reflection in shards, at half its distance. At double it looked right only by luck.
- **Fix:** the depth picture now carries the stencil, it is made again after a draw or a clear that changes only the stencil, and the pixel position at 2 to 4 times the size is counted from the middle of the game's pixel.
- **Result on the Thor:** the reflection is whole and in the same place at both sizes.
- **Left as it is:** the fallback through guest memory and the Metal backend still give 0. LBP on the Thor uses neither for this.

| Check | Result |
|---|---|
| ps3recomp's shader test, with new cases | 131 of 131 |
| Its drawing test, now also at 2 and 3 times the size: pixels written, cleared, copied and read back, and a rectangle that must land in the right place | pass; it fails when the scaling of the viewport or the scissor is taken out |
| The same test: stencil 1 and 7 read back from the depth picture | failed before the fix, passes now |
| Its engine test, both modes, with new cases for stencil-only draws and clears | the new cases failed before the fix, all pass now |
| Pod, story map and the start of First Steps on the Thor, normal and double | looked at side by side: same picture, glass included |
| `settings.txt` test | 12 of 12 |
| Save and `env.txt` on the Thor | checksums unchanged |

A reviewer read the glass fix and found that a change of only the stencil was missed; that is fixed and tested. The speed runs used the final engine code; after them only the text of the setting changed.

Not checked: later levels, the Popit and stickers at double resolution, and other devices.

### Saves in a stable place (2026-12-25) - built, tested on the Thor

The game keeps its save in the app's own folder. Android keeps that through an update of the app, but deletes it when the app is removed. That will happen to early players: a release signed with another key cannot be installed over a test version.

- **A copy each time you leave the game:** a zip in `Documents/LittleBigPlanet`, which Android leaves alone. The eight newest are kept, as RACiT's launcher does. If the game ended too fast, the launcher makes the copy the next time it opens. It needs no permission.
- **"Put a copy back" in Settings** opens the file picker in that folder. The copy is unpacked and checked whole before anything is replaced, the save it replaces gets a copy first, and it refuses while the game is still open. After a cut-off restore the old save comes back.
- **The save fits every installation:** it depends on nothing that differs between devices (the console id is always zero).

| Check | Result |
|---|---|
| `scripts/test_touch.sh`, new `SavesTest` on the PC: round trip, a copy cut off at more than 100 places, a wrong bit, other zips, paths that climb out, a kill between the two renames, a save during the copy, a wrong clock | 184 checks pass; 11 deliberate faults in the code are all caught |
| Remove the app and install it again, with a small separate app on the Thor | the copies stay; the save put back is the same byte for byte |
| Ten saves in that app, one dated 2031 | the last eight made are kept, the real app's copy is left alone |
| The real game: play First Steps, Home | five seconds later the newest save is in `Documents`, byte for byte |
| "Put a copy back" while the game is open | "Close the game first." |
| "Put a copy back" in the real app, then Play | the game reads that save and opens the Pod |
| The owner's save and `env.txt` afterwards | checksums unchanged |

Two reviewers found nine problems, all fixed before these last runs of the real game. A third look found one more: after a change of time zone the same save got a second copy. That one-line fix is on the Thor too: opened twice, the launcher made one copy of a changed save and no second one. The change of time zone itself was not tried. The ones that mattered most: with a wrong clock the newest copy could have been the one thrown away, and Play during a restore could have mixed two saves.

Limits: swiping the game away within about two seconds of leaving it means no copy until the launcher is opened again. Eight copies are eight changed saves, not eight days. After a new installation Android hides the older copies from the app itself, so they are never deleted automatically and only the file picker shows them. The offline trophy list (`gamedata/trophies`) is not in the copy. Not checked: another device, Android versions other than 13, and a real power cut.

### Gate 4: finished (2026-12-25)

| Asked for | Result |
|---|---|
| A settings file | `settings.txt`, with a settings screen; `env.txt` still wins for development |
| Touch settings in the same file | on, automatic, off; size; visibility; toward the middle |
| Resolution scale | normal, or double (1280 x 1440); normal is the right choice on the Thor |
| A launcher that imports a dump | the player's own disc copy is enough; no PC, no PC-made files |
| Saves in a stable place | copies in `Documents/LittleBigPlanet`, and a button to put one back |

The Thor's second screen was left alone, as asked. Everything was tested on the Thor only; other devices are the public playtest after 0.1.0.

## After Gate 4 - toward 0.1.0

### Launcher look (2026-12-25) - built, tested on the Thor

The launcher is now a real main menu in the look the owner chose ("B, paper"): torn, stitched paper buttons for Play, Settings, Saves, Your game and About.

- **No game art in the app or in git.** The paper and the cardboard are drawn by code (`Paper.java`). The big picture and the logo are read from the player's own imported copy, as RACiT's launcher does. Before the import there is only paper.
- **First start:** a welcome screen with three steps. How an import ended is shown in yellow.
- **Saves** has its own page; "Put a copy back" moved there from Settings. **About** has the credits and the licences of everything in the APK, which the build collects (`notices` in `build.gradle`).

| Check on the Thor | Result |
|---|---|
| Controller and touch, also touch first and then the controller | every button reached; Back closes a page and returns to its button |
| Import in a small separate app: a folder without a game, a damaged file, 5 GB of real files stopped halfway, continued, and left with Home | clear messages, goes on where it stopped, ends in the menu |
| "Put a copy back" in that app | the save is the same byte for byte |
| "Put a copy back" while the game is open | "Close the game first." |
| Play | the game starts and plays its intro |
| That app told it is on a phone 360 dp high, with normal and with double-size letters | everything readable; it scrolls when it does not fit. With double-size letters one long word breaks |
| `scripts/test_touch.sh`, `scripts/test_import.sh` | pass (1261, 12, 184 and 44 checks) |
| The owner's save, save copies and `env.txt` afterwards | unchanged |

Two reviewers and a checker found ten separate problems, all fixed. The ones that mattered most: a crash when Android had closed the launcher behind the folder picker, Play or a second restore during a restore, and a controller that got stuck after touching a page open.

Not checked: a real phone or tablet, Android versions other than 13, a screen reader, and the frame rate again (the game's own code did not change; the app is now marked as a game for Android).

### Six resolutions, and Settings in paper (2026-12-25) - built, tested on the Thor

Settings now offers 0.5x, 0.75x, 1x, 1.25x, 1.5x and 2x: 360, 540, 720, 900, 1080 and 1440 rows. The picture is always 1280 wide. 1x stays the normal choice.

- **Why only the height:** LBP keeps two samples of each pixel side by side and reads one a fixed step beside the other. A width in between mixed them up, which gave the stripes in the pod's windows at 50, 75 and 150 %. The game's last step also makes every picture 1280 columns wide, so extra width was never visible. With the width left alone, that cause is gone.
- **What follows from it:** 2x draws half the pixels it drew before for the same 1280 x 1440, so it should be lighter than in the table above. That is expected, not measured.
- **How:** `PS3RECOMP_VK_RES_SCALE` takes 0.5 to 4 in steps of a quarter. The picture is still shown in 16:9. `settings.txt` holds a percentage (`LBP_RESOLUTION=150`); an older `2` still means double.
- **Settings has the launcher's look:** the choices and sliders are paper too. The chosen one is coloured, the others are cream. Seen once on the Thor with a touch; not tried with a controller or on a small screen.

| Check | Result |
|---|---|
| Drawing test on the Thor at 0.5, 0.75, 1.25, 1.5 and 2: pixels written, cleared, copied, read back, and a rectangle in the right place | pass |
| Shader test, `settings.txt` test | 131 of 131, 13 of 13 |
| The Pod on the Thor at all six sizes | 30 fps at each; window reflections whole, no stripes |

Not checked at the new sizes: levels, shadows, stickers, power and heat. Settings with a controller or on a small screen.

### Version 0.1.0 (2026-12-25) - built, for the public playtest

- The app is called **LBP Recomp**, has its own icon (drawn for it, nothing from the game) and shows its version in About. It is a release build, so no longer open to a debugger.
- **Signed with the build PC's own debug key**, so it installs over the test versions and keeps the save. The same key is needed for every later version: without it players would have to remove the app first.
- README: what works, what you need, how to install, settings and help. A form for bug reports.
- **Left out:** choosing your own graphics driver.

| Check on the Thor | Result |
|---|---|
| Installed over the version before | menu, save and settings are still there |
| Play at 1x: intro, title, Pod | right picture, 30 fps |
| `scripts/test_touch.sh`, `scripts/test_import.sh` | pass (1261, 13, 184 and 44 checks) |
| The whole history: game data, personal data | none found |
| The owner's save and `env.txt` afterwards | checksums unchanged |

Not checked with this exact build: a first start with a new import (that code did not change since its own test), levels, and every other device.

### Version 0.2.0 (2026-12-27) - fixes for the first two reports, tested on the Thor

**Issue 18, Pixel 11 Pro (PowerVR): everything lit is black, material pictures are empty**

- **Cause:** almost all of the game's textures are DXT (BC1 to BC3). Adreno chips read that format, many PowerVR and Mali chips do not, and then the engine dropped the texture. Only what uses other formats was left: text, eyes, glowing edges.
- **Proof:** with `PS3RECOMP_VK_NO_BC=1`, a new test switch that hides the format, the story map looks like the player's pictures.
- **Fix:** on such a chip the textures are unpacked to plain pixels when they are uploaded. A chip that has only BC1 to BC3, without the rest of the family, is now recognised too. Devices that can read them do what they did before.
- **Price:** four to eight times the memory per texture.

| Check on the Thor, in the same scenes | Read by the chip | Unpacked by us |
|---|---|---|
| Pod, story map, start of First Steps | right | the same picture |
| Speed in First Steps, standing | 30 fps | 30 fps |
| Graphics memory in First Steps | 514 MB | 691 MB |
| Longest frame while loading | 0.4 s | 0.7 s |

The drawing test now compares both ways for random BC1, BC2 and BC3 blocks, also at 5x3 pixels: at most 1 step of 255 apart.

**Slow motion on the same phone: not fixed.** The game counts in frames, so below 30 fps it plays in slow motion. A lower resolution changed nothing there, so the processor is the likely limit, not the graphics chip. Not proven: there is no log from that phone.

**Issue 19, Adreno 619 (Snapdragon 750G): slow, wrong pictures.** That processor is weaker than the one the README asks for. The report has no picture and no log, so the cause of the wrong pictures is unknown. For this and later reports:

- **About > Save log** puts the last game's log in `Documents/LittleBigPlanet`.
- The log now names the driver version and the features the engine asks for, and has the frame rate once a second.
- The bug form asks for the log and a picture.

Not checked: a real PowerVR or Mali device, the material pictures in the Popit (they use the same code), and later levels.

### Version 0.3.0 (2026-12-27) - your own graphics driver, and a speed review for weaker devices

**Own driver.** Settings > Graphics driver > Choose a driver file takes a zip with a Turnip driver, the kind emulators use. It is unpacked into the app's own storage and loaded with [libadrenotools](https://github.com/bylaws/libadrenotools). If the game stops while it uses such a driver, or the driver does not work on the device, the launcher says so and offers the device's own. For PowerVR no such drivers exist; there the page says so. Mali is an experiment: not tested.

| Check on the Thor | Result |
|---|---|
| "Turnip Gen8 patched V41", chosen by the owner | the log says `using device 0: Turnip Adreno (TM) 740`; same picture in the story map and First Steps |
| Leave the game and come back | works, with both drivers |
| A file that is no driver | refused with a reason; the driver from before stays |
| Force the game to stop with an own driver | the launcher offers the device's own driver |
| `DriverTest` | paths that lead outside the folder, a too big zip, a wrong chip, a missing library: all refused |

**Less work for the graphics chip.** First Steps, standing at the start, 1x, the device's own driver, clock at 401 of 680 MHz. The new log line `gpu_busy` gives the load:

| Build | busy | with Turnip |
|---|---|---|
| 0.2.0's way of drawing | 48 % | 39 % |
| + draws that follow each other on the same picture share one render pass | 29 % | 24 % |
| + depth is read as colour in one draw, not through three buffers (the release build) | 22 % | 16 % |
| the same at 0.5x | 15 % | not measured |

30 fps in every row, and the same picture. The drawing test compares both ways of drawing pixel by pixel, and now checks 768 depth values against exact arithmetic.

**Less work for the drawing thread.** Finding duplicate vertices takes half the time it did (14 % of the thread before, 7 % now): vertex numbers that lie close together are their own place in the table, so no hash and fewer waits for memory. The search for a texture view (4 % of the thread) now remembers where it was. New tests: 20,000 random cases against a plain search.

**The log tells which chip was the limit.** Once a second the frame rate has `gpu_busy`; every 10 seconds a `[phone]` line has the clocks, the heat status and the busiest threads, which now have names. The log also has a third of the lines it had. After a game in which the graphics chip was the limit for 20 seconds or more, the launcher offers a lower resolution.

**For weaker processors.** The debug build tied to three small and two middle cores of the Thor, as a rough stand-in for a cheaper phone, runs First Steps at 22 to 26 fps with the graphics chip at 16 to 19 %. So there the processor is the limit, and a lower resolution does not help. For such devices:

- **Settings > Smoke > Off**: the game never calculates its smoke. In the introduction level that was about 0.7 of a core in the moments with smoke, by the earlier measurements. Not measured again.
- The app tells Android 13 and newer that a frame is due every 33 ms, so that the clocks can follow. The Thor accepts it and runs as before; the gain on other phones is unknown.

**Tried and not kept**

| Idea | Measured |
|---|---|
| Brightness curve of the textures by the chip instead of the shader | 1 point of `gpu_busy` at most |
| Put the busiest 9,000 functions next to each other in the program | 3 % more processor cycles, 2.5 times the misses on code pages (two runs each) |
| Fetch vertices into the cache ahead of time | no gain |

**Also fixed:** formats that a chip cannot filter are read without filtering instead of not at all (a run with that forced: right picture, a bit coarser); a pipeline that a driver refuses is named in the log and not tried again every frame; saved pipelines are used only with the driver that made them.

**The PowerVR phone of issue 18 (Pixel 11 Pro).** Its 0.2.0 log and pictures: textures right, bubbles with a blocky pattern, 12 to 22 fps at 0.5x. From four separate reads of the log and the code:

| Found | Fixed |
|---|---|
| Glass drops every second pixel column first and reads its textures after that. Vulkan does not say which texture size is then used, so a chip may take any. The likely cause of the bubbles; Adreno hides it | all dropping happens at the very end. In the 473 pixel shaders of a run no texture read is left after a drop; 83 were changed |
| Below 1x the place of a pixel was not converted for ordinary targets (308 shaders in that run), on every device | converted, with a test |
| The black bars beside the picture could be painted over it on screens that are not 16:9 | the picture waits for them |
| Every pass waited for all earlier work before it could start its vertices, which costs tile-based chips time | it waits only for what it reads |
| A window with more than 8 images stayed black | 16 |
| The deadline hint could miss the game's main thread, and left out the SPURS coordinators | both are in it, by number |

**Less work for the processor.** First Steps, 30 fps, 10 seconds, two runs each. "Slow cores" is the test on three small and two middle cores:

| Build | processor cycles | slow cores |
|---|---|---|
| before | 61.2 and 61.3 billion | 25.2 and 25.8 fps |
| + the drawing thread wakes when the SPUs write the label it waits for, fewer thread-local lookups | 59.4 and 59.1 | 26.6 (one run) |
| + a jump that only switches SPU interrupts goes straight on, not through the dispatcher (2,163 places) | 56.4 and 56.4 | 27.8 (one run) |

On the slow cores the game's main thread waits 20 of 37 ms for the SPU programs, so that work is what counts there. The count of live reservation holders (`PS3RECOMP_SPU_LIVE_HOLDERS=1`) gave nothing and stays off.

Checked: shader test (137 checks), drawing test, SPU tests for calls, interrupts, DMA and the converter's exact results on the Thor, 96 seconds of walking and jumping in First Steps at 0.5x with the device's own driver at 30 fps. `test_spu_coherency` stops with a bus error on the Thor, before and after these changes: its made-up memory is not aligned to 8 bytes.

A review of the first part of this version by two separate readers found ten problems, all fixed. The worst: with touch controls set to Off, adding a driver switched it off again at once.

Not checked: any device other than the Thor, so also the Adreno 619 of issue 19 and whether the bubbles and the speed are better on the PowerVR phone of issue 18; a prize bubble on the Thor with this build; the deadline hint on a device whose clocks move; Mali drivers; smoke switched off in a scene that has smoke; the Windows build of this version; levels after the start of First Steps.

### Version 0.4.0 (2026-12-31) - language, numbers on the screen, and fixes from player reports

**New.** Game language (16, or the device's own), numbers on the screen (Off, Simple, Everything), a picture that fills screens that are not 16:9. A second player on the same device already worked and is now in the README: tested with two simulated pads (`PAD_PORTS=2`), not with real ones.

**Found and fixed**

| Report | Cause | Fix | Checked |
|---|---|---|---|
| Issue 21: the x2 of the score bubbles never leaves | with Smoke off, `func_0019198C` was skipped whole. It draws the smoke, and it also counts the x2 away | only the smoke is skipped | on the Thor with Smoke off: five bubbles in a row give the x2, it shows and leaves |
| Issue 18: empty prize bubbles | glass reads a copy of the scene. A solid draw after that copy did not make it old, so what was drawn inside the bubble was missing | a solid draw retires the copy | `test_rsx_draw_engine.c`; no prize bubble was reached on the Thor |
| Issue 19: a driver file is refused | a zip with everything in one folder was not accepted, and the message left after seconds | accepted; the message stays until closed | `DriverTest` |
| A Mali-G68 phone "has glitches" (no log, no picture) | not known. The game draws surfaces twice and needs both to land on the same depth; Vulkan only promises that for positions marked `Invariant` | marked | the picture on the Thor is the same. Not proven on Mali |
| Adreno 6xx drivers that ignore the colour write mask | known driver bug | a way around it, used only on those drivers; `PS3RECOMP_VK_MASK_IGNORED=1` forces it | see below |

**Less memory traffic.** Passes with no depth of their own used a scratch depth that was read from memory at the start and written back at the end, though nothing ever looks at it. They now start at the far plane and drop it. That matters on chips that draw in tiles (Adreno, Mali, PowerVR). The gain on such a phone is not measured.

**Ideas from other recomps, measured in First Steps** (30 fps in all, 10 seconds, two runs each):

| Idea | Processor cycles | Kept |
|---|---|---|
| before | 57.0 and 56.8 billion | |
| RACiT's `-mtune=cortex-a715` and a higher capture-tracking limit | 56.4 and 56.3 | yes |
| those, plus RACiT's test for NaN first in PPU float math and its one-register shuffle for the SPU | 56.8 and 56.5 | no: no gain on top |
| `-O2` for the PPU code (an earlier pair: 56.7 and 56.6 before) | 56.9 and 56.7 | no |
| **a build that learned from a recorded run** (`-fprofile-use`, as RACiT does), with the flags | 51.6 and 52.0 | **yes** |

The recording was about four minutes of the start, the Pod, the map, First Steps and the Popit menu, so levels that use other code may gain less; that is not measured. 20 % fewer misses in the instruction cache is where the gain comes from. In 0.3.0 putting the busiest functions next to each other made it slower; the profile also splits each function in busy and idle parts.

On three small and two middle cores of the Thor, the rough stand-in for a cheaper phone, First Steps goes from 27.6 to 30.0 fps (one run each). `scripts/build-android.ps1 -Record` builds the recorder; the profile stays out of git, as it describes the game's code.

Turnip switches with an own driver, one run each: `IR3_SHADER_DEBUG=nopreamble` and `TU_DEBUG=sysmem` change nothing (graphics chip 16 %), `TU_DEBUG=gmem` makes it worse (26 %). Turnip already picks well for this game, so none is set.

**Checked on the Thor with the release file or the same code:** drawing test in both modes; 30 fps in First Steps with the player's own driver (graphics chip 16 %) and the device's own (22 %); the same picture with both, and with the colour-mask workaround forced; eight languages (English, Spanish, French, German, Russian, Japanese, Korean, traditional Chinese); all settings on their page; both overlays; leaving the game and coming back three times. PC tests: touch layout, settings, saves, drivers, import.

**Not checked:** any other device, so also Mali, PowerVR, Adreno 6xx and a phone whose clocks move; a prize bubble; "Fill the screen" on a screen that is not 16:9; the other eight languages; two real controllers; the bubble x2 with Smoke on in this build (that path is the game's own code); levels after the start of First Steps; the Windows build.
