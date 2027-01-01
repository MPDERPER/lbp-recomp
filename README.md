# lbp-recomp

**LittleBigPlanet Game of the Year Edition** (PS3) as a native Android app: a static recompilation with Vulkan graphics, controller and touch controls, and a launcher that sets everything up from your own disc copy. No emulator and no PC program needed to play. It is built on [ps3recomp](https://github.com/sp00nznet/ps3recomp) and modelled on [RACiT](https://github.com/HighDrexler/RACiT).

> **No game files are included, and none will be.** You need your own copy of the game, dumped from your own disc. This project is unofficial and not affiliated with Sony Interactive Entertainment or Media Molecule. LittleBigPlanet is their trademark.

**[Download the latest version](https://github.com/MPDERPER/lbp-recomp/releases/latest)** (an APK for Android)

## This is an early test version

The app is tested on **one device, the AYN Thor** (Android 13). Yours may behave differently; please [tell us](https://github.com/MPDERPER/lbp-recomp/issues/new/choose).

| Part of the game | State |
|---|---|
| Introduction level | can be finished, at the game's own 30 fps on the Thor |
| Pod and story map | work, 30 fps on the Thor |
| First Steps (first story level) | its first part runs at 28-30 fps on the Thor; not played to its end yet |
| All later levels, Create mode | not tested |
| Playing together on one device | a second player can join with Start; tested with simulated controllers only, please tell us how real ones do |
| Online: community levels, playing together | off |
| Costume and level packs | the packs of this edition are part of the disc; packs sold apart in the PlayStation Store are not supported yet |
| Typing text with a keyboard | does not work |

## What you need

- **An Android device** with Android 10 or newer, a 64-bit ARMv8.2 processor (roughly a Snapdragon 855 or newer) and Vulkan. The app tells you if the processor is too old.
- **Your own disc copy** of the US *Game of the Year Edition*, disc number **`BCUS98208`**. Other versions, such as the European ones, `BCUS98148` (the first US release) or a digital copy, do not work. The copy must be **decrypted**: one `.iso`, or the folder `PS3_GAME`. Please don't ask where to get one.
- **About 8.5 GB of free space** in the device's own storage, besides your disc copy. The copy can be on a memory card or a USB stick, and you can delete it afterwards.
- **Internet, once**, for the game's official update (0.4 GB, from Sony). After that the game is offline.

## Install and play

1. Download the `.apk` file from the [release page](https://github.com/MPDERPER/lbp-recomp/releases/latest) and open it on your device. Android asks you to allow installing apps from your browser or file manager. Play Protect may warn that it does not know the app.
2. Put your disc copy in a new folder on the device, a memory card or a USB stick.
3. Open **LBP Recomp**, tap **Choose folder** and pick that folder.
4. Wait for the copy. The app checks every file, gets update 1.30 from Sony and unpacks it. If it stops, choose the folder again: it goes on where it was.
5. Tap **Play**. The first start pauses now and then while your device prepares its graphics; the next ones are smoother.

## Settings

| Setting | Choices | What it does |
|---|---|---|
| Picture | 0.5x, 0.75x, **1x**, 1.25x, 1.5x, 2x | The picture's height, from 360 to 1440 rows; it is always 1280 wide. Higher is sharper, but warmer and maybe slower. Close the game first. |
| Shape | **True shape**, Fill the screen | The game is 16:9. Fill the screen stretches it over the black bars of a wider or squarer screen. |
| Smoke | **On**, Off | Off is less work for the processor when things go up in smoke. For devices where the game is in slow motion. |
| Graphics driver | **This device's own**, or a driver file | For Snapdragon (Adreno) phones: a zip with a Turnip driver, the same kind that emulators use. It can cure a wrong picture, and be faster or slower. On Mali it is an experiment. PowerVR phones (such as the Pixel 11 Pro) have no such drivers. A driver is a program: only use one from people you trust. |
| Game language | **This device's language**, or one from a list | The game's words and its story teller. It changes the next time the game starts. The launcher stays in English. |
| Numbers on the screen | **Off**, Simple, Everything | Simple shows the frame rate and how busy the processor and the graphics chip are. Everything adds frame times, clocks, memory, heat and the busiest parts of the game. Full speed is 30 frames per second. |
| Second screen | **Off**, On | For devices with two screens, such as the Thor: score, prizes in the level, lives lost, checkpoints, your trophies, and touch controls for Sackboy's moods, arms and the Popit. |
| Touch controls | **Automatic**, Always, Off | Automatic hides them while a controller is connected. |
| Size, Visibility, Toward the middle | sliders | How the touch buttons look and where they sit. |

**Your saves** are copied to `Documents/LittleBigPlanet` each time you leave the game; the newest eight are kept. **Saves** in the menu can put one back, also after you removed the app.

## When something goes wrong

- **Slow, or too warm:** choose 0.75x or 0.5x. If that changes nothing, the processor is the limit, not the graphics chip: the game then runs in slow motion, because it counts in frames. From version 0.3.0 the launcher suggests a lower resolution by itself when the graphics chip was the limit, and the log names the one that was.
- **It stops right after you chose a driver file:** open the launcher again. It offers to go back to the device's own driver.
- **"Needs BCUS98208", "still encrypted" or "not the same as the original":** the app names the file. It needs an unchanged, decrypted copy of that exact disc.
- **Anything else:** [open an issue](https://github.com/MPDERPER/lbp-recomp/issues/new/choose) with your device, its Android version, what you saw, and the log: before you start the game again, open the launcher, tap **About**, then **Save log** (from version 0.2.0). The file is in `Documents/LittleBigPlanet`. Reports from other devices help most now, also when everything works.

## Progress

The live bars are on the [milestones page](https://github.com/MPDERPER/lbp-recomp/milestones). Each gate's full report, with log quotes, is in [`REPORTS.md`](REPORTS.md).

| Gate | What it proves | Progress |
|---|---|---|
| 0 | Inputs: the dump is BCUS98208, update 1.30 is installed, the EBOOT is decrypted, RPCS3 reference log | `██████████` done |
| 1 | Lift: PPU code, SPU images and SPURS job modules turned into C | `██████████` done |
| 2 | First boot: Windows Vulkan build draws the first screen | `██████████` done |
| 3 | Android APK on the AYN Thor, then past "Loading…" to a story level | `██████████` done |
| 4 | Settings, six resolutions, a launcher that imports a dump, saves that outlive the app | `██████████` done |
| — | Public playtest of 0.1.0: phones and other handhelds | `░░░░░░░░░░` 0 of 1 |
| — | Contributor setup: a clone that builds on any PC; fixes sent upstream | `░░░░░░░░░░` 0 of 2 |

## How it works

1. `scripts/prepare_inputs.sh` checks your dump. It installs your update packages in RPCS3, which is used as a tool only, and decrypts the 1.30 EBOOT with it.
2. `scripts/pipeline.sh` lifts the EBOOT's PowerPC code, its SPU programs and the game's SPURS jobs into C. The result goes to `game/src/recomp/` and is never committed.
3. That C is compiled together with the ps3recomp runtime and our patch, `patches/ps3recomp-lbp.patch`, into `lbp.exe` or the APK's `libmain.so`.
4. At run time the program reads your disc folder and update folder, much as the PS3 did.

The app unpacks the official update with keys that it reads once from RPCS3's public source code and does not keep.

Much of the code was written with an AI assistant (Claude), and tested by hand and by script on the Thor.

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
3. `powershell -File scripts/build-android.ps1`. With a recording of your own play (`-Record`, explained in the script) the game needs about 8 % less processor time. The app needs an ARMv8.2 phone with dotprod and rcpc, roughly Snapdragon 855 or newer.
4. `adb install -r` the APK and launch it once.
5. Open the app. It asks for a folder with a decrypted copy of your own disc: one `.iso`, or the folder `PS3_GAME`. It downloads the official update from Sony (0.4 GB) and unpacks it, with keys it reads from RPCS3's public source code and does not keep. It checks every file, copies them (7.6 GB) and shows Play. For development, `scripts/push_android.sh` does the same over USB, and `scripts/run_android.sh` starts the game and saves its log.

## Contributing

Issues and pull requests are welcome. The [help wanted](https://github.com/MPDERPER/lbp-recomp/issues?q=is%3Aopen+label%3A%22help+wanted%22) label marks where help matters most. A few rules keep the project clean:
- **No game or system files, ever:** no EBOOTs, PARAM.SFO, firmware, keys, RAPs, `.dkey` files, saves or screenshots of copyrighted content. `scripts/check_game_data.sh` runs on every push and pull request and refuses binaries, files over 1 MB and PS3 file types. To run it before each commit, too: `cp scripts/check_game_data.sh .git/hooks/pre-commit`.
- **No RPCS3 code.** RPCS3 is GPL. Quoting its logs to compare behaviour is fine.
- **Never ask or tell where to get a dump.** Issues that do are closed.
- Changes to ps3recomp go into `patches/ps3recomp-lbp.patch`. Game code goes in `game/`, the Android app in `android/`.
- Contributions are accepted under this repo's MIT licence. Keep upstream notices intact.

## Licence and credits

MIT; see [`LICENSE`](LICENSE). The project includes work from ps3recomp (Ned Heller / sp00nznet), RACiT (HighDrexler) and benjidotsh's ps3recomp fork, all under MIT. [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) lists which parts come from where.
