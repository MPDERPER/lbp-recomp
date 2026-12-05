"""Check a PS3 .pkg's header and its built-in SHA-1 (no external hash list needed).

Usage:  pkg_check.py <file.pkg>     prints content_id and the digest result; exit 1 on any failure
        pkg_check.py --selftest

Layout (big-endian): magic 7F 'PKG' at 0, total_size u64 at 0x18, content_id char[0x24] at 0x30.
The last 0x20 bytes hold a SHA-1 of everything before them (then 12 padding bytes).
"""
import hashlib
import struct
import sys

FOOTER = 0x20


def check(data: bytes) -> str:
    if data[:4] != b"\x7fPKG":
        raise ValueError("not a PKG (bad magic)")
    total = struct.unpack_from(">Q", data, 0x18)[0]
    if total != len(data):
        raise ValueError(f"header size {total} != file size {len(data)} (truncated or padded)")
    want = data[-FOOTER:-FOOTER + 20]
    got = hashlib.sha1(data[:-FOOTER]).digest()
    if got != want:
        raise ValueError(f"built-in SHA-1 mismatch: file says {want.hex()}, contents hash to {got.hex()}")
    return data[0x30:0x30 + 0x24].split(b"\0", 1)[0].decode("ascii")


def _selftest() -> None:
    cid = b"UP9000-BCUS98208_00-TESTTESTTESTTEST"
    body = bytearray(0x100)
    body[:4] = b"\x7fPKG"
    body[0x30:0x30 + len(cid)] = cid
    size = len(body) + FOOTER
    struct.pack_into(">Q", body, 0x18, size)
    pkg = bytes(body) + hashlib.sha1(body).digest() + bytes(12)
    assert check(pkg) == cid.decode()
    bad = bytearray(pkg)
    bad[0x80] ^= 1
    try:
        check(bytes(bad))
        raise AssertionError("corrupted PKG accepted")
    except ValueError:
        pass
    print("pkg_check.py selftest ok")


if __name__ == "__main__":
    if sys.argv[1:] == ["--selftest"]:
        _selftest()
        sys.exit(0)
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with open(sys.argv[1], "rb") as f:
        data = f.read()
    try:
        cid = check(data)
    except ValueError as e:
        sys.exit(f"{sys.argv[1]}: {e}")
    print(f"content_id={cid}")
    print(f"built-in SHA-1 ok: {data[-FOOTER:-FOOTER + 20].hex()}")
