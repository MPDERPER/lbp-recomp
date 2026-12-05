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
