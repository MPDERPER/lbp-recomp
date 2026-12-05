"""Minimal PS3 PARAM.SFO reader.

Usage:  sfo.py <PARAM.SFO> [KEY]    print all KEY=VALUE lines, or just one value
        sfo.py --selftest
"""
import struct
import sys


def read_sfo(data: bytes) -> dict:
    if data[:4] != b"\0PSF":
        raise ValueError("not a PARAM.SFO (bad magic)")
    key_table, data_table, count = struct.unpack_from("<III", data, 8)
    out = {}
    for i in range(count):
        key_off, fmt, length, _max_len, data_off = struct.unpack_from("<HHIII", data, 20 + 16 * i)
        end = data.index(b"\0", key_table + key_off)
        key = data[key_table + key_off:end].decode("ascii")
        raw = data[data_table + data_off:data_table + data_off + length]
        if fmt == 0x0404:  # u32
            out[key] = struct.unpack("<I", raw)[0]
        else:  # 0x0004 utf8-special, 0x0204 utf8 (NUL-terminated)
            out[key] = raw.split(b"\0", 1)[0].decode("utf-8")
    return out


def _selftest() -> None:
    keys = b"APP_VER\0TITLE_ID\0VERSION\0\0"
    vals = [b"01.30\0\0\0", b"BCUS98208\0\0\0", struct.pack("<I", 7)]
    fmts = [0x0204, 0x0204, 0x0404]
    key_offs = [0, 8, 17]
    hdr_len = 20 + 16 * 3
    data_table = hdr_len + len(keys)
    entries, blob, off = b"", b"", 0
    for ko, f, v in zip(key_offs, fmts, vals):
        entries += struct.pack("<HHIII", ko, f, len(v), len(v), off)
        blob += v
        off += len(v)
    sfo = b"\0PSF" + struct.pack("<IIII", 0x101, hdr_len, data_table, 3) + entries + keys + blob
    got = read_sfo(sfo)
    assert got == {"APP_VER": "01.30", "TITLE_ID": "BCUS98208", "VERSION": 7}, got
    try:
        read_sfo(b"nope" + bytes(32))
        raise AssertionError("bad magic accepted")
    except ValueError:
        pass
    print("sfo.py selftest ok")


if __name__ == "__main__":
    if sys.argv[1:] == ["--selftest"]:
        _selftest()
        sys.exit(0)
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    with open(sys.argv[1], "rb") as f:
        sfo = read_sfo(f.read())
    if len(sys.argv) == 3:
        if sys.argv[2] not in sfo:
            sys.exit(f"key {sys.argv[2]} not in {sys.argv[1]}")
        print(sfo[sys.argv[2]])
    else:
        for k, v in sfo.items():
            print(f"{k}={v}")
