#!/usr/bin/env python3
"""Lift LBP's raw SPURS policy module(s) out of the EBOOT and register them.

Adapted from RACiT's scripts/lift_policy_modules.py (MIT, Copyright (c) 2026 HighDrexler); see
THIRD_PARTY_NOTICES.md.

A SPURS policy module (PM) is raw SPU code, not an ELF, so extract_spu_images.py misses it.
cellSpurs loads a PM at LS 0xA00 and finds its lifted code by spu_workload_fingerprint over the
PM's bytes (runtime/spu/spu_workload.c). For each PM this script:
  1. slices it out of the EBOOT by guest address + size (from the boot log's
     "PM NOT LIFTED (fp=... size=...)" / "AddWorkload(... pm=..., size=...)" lines),
  2. checks its fingerprint equals the one the runtime logged,
  3. wraps it as an SPU ELF at 0xA00 (ps3recomp wrap_spu_elf.py) and lifts it with a unique prefix,
  4. writes game/spu/policy_modules.c registering each lift under that fingerprint.

Usage: lift_policy_modules.py [EBOOT.ELF]   (run with the tools/venv Python, from C:\\lbp)
"""
import os, struct, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PS3R = os.path.join(ROOT, "tools", "ps3recomp", "tools")
SPU_DIR = os.path.join(ROOT, "game", "spu")
OUT_RAW = os.path.join(ROOT, "out", "policy_modules")

# name, guest address, size, fingerprint the runtime logged, extra entries, image id (100s; 200+ are job modules,
# 300+ overlays), LS base: SPURS loads a PM at 0xA00; a jobchain job binary (JOBCRT header) is PIC and the
# runtime places it at LS 0 (runtime/spu/spurs_job.c), entered at its first word.
MODULES = [
    # "Wws_Job" SPURS job manager. 0xA2C is entered through the interrupt vector, so no branch
    # reaches it (ps3recomp build_spu_workloads.py --help gives this exact example).
    ("pm_wwsjob", 0x00848700, 11520, 0x1755B9CC1F95E680, "0xA2C", 100, 0xA00),
    # Raw SPURS job (JOBCRT Ver13) in the EBOOT; dropped at "Loading..." until lifted (boot log: dispatch MISS).
    ("job_7bd900", 0x007BD900, 190752, 0x080AFC0306F87CE0, "", 101, 0x0),
]


def fnv1a64(data):
    # Must match runtime/spu/spu_workload.c: its offset basis is 1469598103934665603,
    # not the standard FNV-1a 14695981039346656037.
    h = 1469598103934665603
    for b in data:
        h ^= b
        h = (h * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h


def read_guest(elf_path, addr, size):
    d = open(elf_path, "rb").read()
    phoff, = struct.unpack(">Q", d[0x20:0x28])
    phentsize, phnum = struct.unpack(">HH", d[0x36:0x3A])
    for i in range(phnum):
        p = d[phoff + i * phentsize: phoff + (i + 1) * phentsize]
        ptype, _, off, vaddr, _, filesz, _, _ = struct.unpack(">IIQQQQQQ", p)
        if ptype == 1 and vaddr <= addr and addr + size <= vaddr + filesz:
            return d[off + addr - vaddr: off + addr - vaddr + size]
    sys.exit(f"0x{addr:X}+{size} is not inside a loaded segment")


def main():
    elf = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "input", "EBOOT.ELF")
    py = [sys.executable, "-E", "-s", "-X", "utf8"]
    os.makedirs(OUT_RAW, exist_ok=True)
    regs, decls = [], []
    for name, addr, size, want_fp, extra, img, base in MODULES:
        raw = read_guest(elf, addr, size)
        fp = fnv1a64(raw)
        if fp != want_fp:
            sys.exit(f"{name}: fingerprint 0x{fp:016X} != runtime's 0x{want_fp:016X} (wrong EBOOT or address)")
        bin_p = os.path.join(OUT_RAW, name + ".bin")
        elf_p = os.path.join(OUT_RAW, name + ".elf")
        open(bin_p, "wb").write(raw)
        subprocess.run(py + [os.path.join(PS3R, "wrap_spu_elf.py"), bin_p, "--out", elf_p,
                             "--base", hex(base), "--entry", hex(base)], check=True)
        dst = os.path.join(SPU_DIR, name)
        os.makedirs(dst, exist_ok=True)
        prefix = name + "_"
        r = subprocess.run(py + [os.path.join(PS3R, "spu_lifter.py"), "--auto-functions", elf_p,
                                 "--base", hex(base)] + (["--extra-funcs", extra] if extra else []) + [
                                 "--symbol-prefix", prefix, "--output", dst],
                           capture_output=True, text=True)
        log = r.stdout + r.stderr
        open(os.path.join(OUT_RAW, name + ".lift.log"), "w").write(log)
        if r.returncode:
            sys.exit(f"{name}: lifter failed, see out/policy_modules/{name}.lift.log")
        c = os.path.join(dst, "spu_recomp.c")
        src = open(c).read()
        for h in ("spu_context.h", "spu_helpers.h"):   # bare includes, as build_spu_workloads does
            src = src.replace(f'"../../runtime/spu/{h}"', f'"{h}"')
        open(c, "w").write(src)
        entry = f"{prefix}spu_func_{base:08X}"
        decls += [f"extern void {entry}(spu_context*);", f"extern void {prefix}spu_recomp_register(void);"]
        regs.append(f"    spu_begin_image({img}); {prefix}spu_recomp_register();\n"
                    f'    spu_workload_register_img(0x{fp:016X}ULL, {entry}, {img}, "{name}");')
        tail = log.strip().splitlines()[-1] if log.strip() else ""
        print(f"{name}: 0x{addr:X} size {size} fp 0x{fp:016X} image {img} -> game/spu/{name}  [{tail}]")
    with open(os.path.join(SPU_DIR, "policy_modules.c"), "w") as f:
        f.write("/* Generated by scripts/lift_policy_modules.py -- raw SPURS policy modules. */\n"
                '#include "spu_workload.h"\n\nextern void spu_begin_image(int image_id);\n\n'
                + "\n".join(decls) + "\n\nvoid lbp_pm_register_all(void)\n{\n"
                + "\n".join(regs) + "\n    spu_begin_image(0);\n}\n\n"
                "__attribute__((constructor)) static void lbp_pm_register_ctor(void)\n"
                "{\n    lbp_pm_register_all();\n}\n")


if __name__ == "__main__":
    main()
