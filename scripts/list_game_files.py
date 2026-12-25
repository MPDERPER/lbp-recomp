"""Write the launcher's list of game files: SHA-256, size and path of every file it imports. No game data.

Usage:  list_game_files.py        (from your prepared input/ folder; see README)

Left out: the encrypted EBOOT.BINs (the app runs EBOOT.ELF) and what our own tools leave behind.
PARAM.SFO gets "-" for its hash: dump tools rewrite it, so the launcher reads its title and version instead.
"""
import hashlib
import os

INPUT, OUT = "C:/lbp/input", "C:/lbp/android/app/src/main/assets/game_files.txt"
lines = []
for root in ("disc/PS3_GAME", "hdd0/game/BCUS98208"):
    for folder, _, names in os.walk(f"{INPUT}/{root}"):
        for name in names:
            if name == "EBOOT.BIN" or name.endswith(".dec") or name.startswith("."):
                continue
            full = os.path.join(folder, name)
            with open(full, "rb") as f:
                sha = "-" if name == "PARAM.SFO" else hashlib.file_digest(f, "sha256").hexdigest()
            lines.append((os.path.relpath(full, INPUT).replace(os.sep, "/"), sha, os.path.getsize(full)))
lines.sort()
with open(f"{INPUT}/EBOOT.ELF", "rb") as f:  # last: once it is there, the import is complete
    lines.append(("EBOOT.ELF", hashlib.file_digest(f, "sha256").hexdigest(), os.path.getsize(f.name)))
with open(OUT, "w", encoding="ascii", newline="\n") as f:
    f.writelines(f"{sha} {size} {path}\n" for path, sha, size in lines)
print(f"{len(lines)} files, {sum(size for _, _, size in lines) / 1e9:.2f} GB -> {OUT}")
