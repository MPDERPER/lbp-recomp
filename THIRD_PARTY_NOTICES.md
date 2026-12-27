# Third-party notices

This repo is MIT (see `LICENSE`). Parts of it come from the MIT projects below, whose notices follow verbatim.

## ps3recomp

https://github.com/sp00nznet/ps3recomp, pinned in `PINS.md`. Covers:
- `game/`: started from ps3recomp's `templates/project` (`guest_arena.h` unchanged; `main.cpp` and `CMakeLists.txt` edited);
- `patches/ps3recomp-lbp.patch`: changes to ps3recomp, carrying its source as context. It includes two fixes from benjidotsh/ps3recomp (Benjamin Janssens; same licence): the G8B8 lane order and `cellFsRename`.

```
MIT License

Copyright (c) 2026 Ned Heller / sp00nznet

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## RACiT

https://github.com/HighDrexler/RACiT. Covers:
- `windows/toolchain/` (zig toolchain files, copied unchanged; `LICENSE.RACiT` beside them);
- `scripts/lift_policy_modules.py` (adapted) and `scripts/lift_overlays.py` (portions);
- `android/app/src/main/java/com/lbp/recomp/TouchLayout.java` and `TouchPad.java`: the on-screen pad's layout, sizes, colours and stick feel, rewritten in Java from `libs/input/touch_controls.c` in its Android patch;
- `android/app/src/main/java/com/lbp/recomp/IsoImage.java`: the disc image reader, copied; only the package name changed;
- modelled on RACiT, without copying beyond a few lines: `scripts/build-android.ps1`, the Android entry in `game/main.cpp`, the import of the player's own copy (`GameImport.java`, `LauncherActivity.java`), the settings file (`Settings.java`), and the swapchain change and the internal resolution in the patch.

```
MIT License

Copyright (c) 2026 HighDrexler

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Not in this repo

The build fetches SDL2 (zlib), glslang, SPIRV-Tools, Vulkan-Headers and, for Android, libadrenotools with liblinkernsbypass (both BSD-2-Clause) into `tools/` (`INSTALLED.md`). Binaries built from them need those licences shipped beside them. The Android app shows them, and LLVM's for `libc++_shared.so`, under About.
