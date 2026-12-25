# lbp-recomp

A static recompilation of **LittleBigPlanet Game of the Year Edition** (PS3, North America disc `BCUS98208`, update 1.30) into native Windows and Android (arm64, Vulkan) programs. It is built on [ps3recomp](https://github.com/sp00nznet/ps3recomp) and modelled on [RACiT](https://github.com/HighDrexler/RACiT).

> **No game files are included, and none will be.** You need your own copy of the game, dumped from your own disc. This project is unofficial and not affiliated with Sony Interactive Entertainment or Media Molecule. LittleBigPlanet is their trademark.

## Progress

The live bars are on the [milestones page](https://github.com/MPDERPER/lbp-recomp/milestones). Each gate's full report, with log quotes, is in [`REPORTS.md`](REPORTS.md).

| Gate | What it proves | Progress |
|---|---|---|
| 0 | Inputs: the dump is BCUS98208, update 1.30 is installed, the EBOOT is decrypted, RPCS3 reference log | `██████████` done |
| 1 | Lift: PPU code, SPU images and SPURS job modules turned into C | `██████████` done |
| 2 | First boot: Windows Vulkan build draws the first screen | `██████████` done |
| 3 | Android APK on the AYN Thor, then past "Loading…" to a story level | `██████████` done |
| 4 | Settings, double resolution, a launcher that imports a dump, saves that outlive the app | `██████████` done |
| — | Public playtest: phones and other handhelds, once 0.1.0 is released | `░░░░░░░░░░` 0 of 1 |
| — | Contributor setup: a clone that builds on any PC; fixes sent upstream | `░░░░░░░░░░` 0 of 2 |

**Where it stands (2026-12-25):** on the AYN Thor the introduction level runs at the game's own 30 fps and can be finished, the Pod opens, and the first story level, First Steps, runs at 28-30 fps as far as it was tried (its first part), all at stock clocks. An earlier version of this line said the picture was correct; it was not (missing stickers, opaque Pod windows, a broken Sackboy with the Popit open). Fixes for these are in the app's code now, tested on the Thor and on Windows, see the end of [`REPORTS.md`](REPORTS.md). Nobody has played First Steps to its end yet. Flickering stickers in the introduction level are fixed too; smoke is still calculated from empty pictures, which shows nowhere in this level as far as we can see. The app needs more than a third less battery power in this level than the day before and the chip stays clearly cooler. Windows runs the introduction level at about 30 fps, up to and including the Popit part; the fix for boots that quit while loading was not tested there separately; the project owner signed that check off, and their own playthrough of the introduction level on the Thor, on 2026-12-25 ([#7](https://github.com/MPDERPER/lbp-recomp/issues/7)). Touch controls work on the Thor, also inside a story level. The app copies your save to `Documents/LittleBigPlanet` each time you leave the game, and Settings can put a copy back. No other device has been tested: that is the public playtest after 0.1.0. Later levels are untested.

## How it works

1. `scripts/prepare_inputs.sh` checks your dump. It installs your update packages in RPCS3, which is used as a tool only, and decrypts the 1.30 EBOOT with it.
2. `scripts/pipeline.sh` lifts the EBOOT's PowerPC code, its SPU programs and the game's SPURS jobs into C. The result goes to `game/src/recomp/` and is never committed.
3. That C is compiled together with the ps3recomp runtime and our patch, `patches/ps3recomp-lbp.patch`, into `lbp.exe` or the APK's `libmain.so`.
4. At run time the program reads your disc folder and update folder, much as the PS3 did.

## Building it from your own dump

You need:
- Windows 10/11 x64, Git for Windows (Git Bash), and Python 3.12 from `winget install -e --id Python.Python.3.12`;
- a Vulkan GPU, and disk space: here the dump took 7.7 GB, the lifted C 1.6 GB and the Windows build 1.9 GB, plus the tools; the Android build adds 4.1 GB plus its toolchains;
- your own **decrypted folder dump** of the BCUS98208 disc in `input/disc/PS3_GAME/`;
- the game's official update packages, up to 1.30, in `input/updates/`, with Sony's file names.

Then, in Git Bash:

```bash
git -c core.autocrlf=false clone https://github.com/MPDERPER/lbp-recomp C:/lbp   # the scripts assume C:\lbp for now
cd /c/lbp
git -c core.autocrlf=false clone https://github.com/sp00nznet/ps3recomp tools/ps3recomp
git -C tools/ps3recomp checkout "$(sed -nE 's/^\| ps3recomp \|.*`([0-9a-f]{40})` \|$/\1/p' PINS.md)"
bash scripts/prepare_inputs.sh   # RPCS3 + PS3 system software from official sites; installs your PKGs; decrypts the EBOOT
bash scripts/setup_windows.sh    # Python venv and build tools
bash scripts/pipeline.sh         # refuses an EBOOT whose SHA-256 is not the 1.30 one, then lifts (a few minutes)
bash scripts/build_windows.sh    # fetches pinned SDL2/glslang/Vulkan-Headers, applies the patch, builds lbp.exe (about 11 min of compiling at -j4)
bash scripts/run_windows.sh 300
```

For Android, continue with:
1. `scripts/setup_toolchains.sh`.
2. `powershell -File scripts/sdk_packages.ps1`. Running it accepts Google's Android SDK terms, so read them first.
3. `powershell -File scripts/build-android.ps1`. The app needs an ARMv8.2 phone with dotprod and rcpc, roughly Snapdragon 855 or newer.
4. `adb install -r` the APK and launch it once.
5. Open the app. It asks for a folder with a decrypted copy of your own disc: one `.iso`, or the folder `PS3_GAME`. It downloads the official update from Sony (0.4 GB) and unpacks it, with keys it reads from RPCS3's public source code and does not keep. It checks every file, copies them (7.6 GB) and shows Play. For development, `scripts/push_android.sh` does the same over USB, and `scripts/run_android.sh` starts the game and saves its log.

There are no prebuilt downloads yet.

## Contributing

Issues and pull requests are welcome. The [help wanted](https://github.com/MPDERPER/lbp-recomp/issues?q=is%3Aopen+label%3A%22help+wanted%22) label marks where help matters most. A few rules keep the project clean:
- **No game or system files, ever:** no EBOOTs, PARAM.SFO, firmware, keys, RAPs, `.dkey` files, saves or screenshots of copyrighted content. `scripts/check_game_data.sh` runs on every push and pull request and refuses binaries, files over 1 MB and PS3 file types. To run it before each commit, too: `cp scripts/check_game_data.sh .git/hooks/pre-commit`.
- **No RPCS3 code.** RPCS3 is GPL. Quoting its logs to compare behaviour is fine.
- **Never ask or tell where to get a dump.** Issues that do are closed.
- Changes to ps3recomp go into `patches/ps3recomp-lbp.patch`. Game code goes in `game/`, the Android app in `android/`.
- Contributions are accepted under this repo's MIT licence. Keep upstream notices intact.

## Licence and credits

MIT; see [`LICENSE`](LICENSE). The project includes work from ps3recomp (Ned Heller / sp00nznet), RACiT (HighDrexler) and benjidotsh's ps3recomp fork, all under MIT. [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) lists which parts come from where.
