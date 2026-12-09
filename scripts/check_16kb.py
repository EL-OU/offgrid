#!/usr/bin/env python3
"""Fails if any 64-bit native library in an APK/AAB is not 16 KB page-size compatible.

Checks (per Google's guidance):
 1. ELF: every PT_LOAD segment of arm64-v8a / x86_64 .so files has p_align >= 16 KB.
 2. APK zip: uncompressed .so entries start at a 16 KB-aligned file offset.
"""
import struct, sys, zipfile

PAGE = 16 * 1024

def elf_load_aligns(data):
    if data[:4] != b"\x7fELF" or data[4] != 2:  # 64-bit only
        return []
    endian = "<" if data[5] == 1 else ">"
    phoff, = struct.unpack_from(endian + "Q", data, 0x20)
    phentsize, phnum = struct.unpack_from(endian + "HH", data, 0x36)
    out = []
    for i in range(phnum):
        off = phoff + i * phentsize
        p_type, = struct.unpack_from(endian + "I", data, off)
        if p_type == 1:  # PT_LOAD
            p_align, = struct.unpack_from(endian + "Q", data, off + 0x30)
            out.append(p_align)
    return out

def main(path):
    bad = []
    is_apk = path.endswith(".apk")
    with zipfile.ZipFile(path) as z, open(path, "rb") as raw:
        for info in z.infolist():
            name = info.filename
            if not name.endswith(".so") or not any(a in name for a in ("arm64-v8a", "x86_64")):
                continue
            aligns = elf_load_aligns(z.read(name))
            if any(a < PAGE for a in aligns):
                bad.append(f"{name}: LOAD alignment {min(aligns)} < 16384")
            if is_apk and info.compress_type == zipfile.ZIP_STORED:
                raw.seek(info.header_offset)
                hdr = raw.read(30)
                n, m = struct.unpack("<HH", hdr[26:30])
                data_off = info.header_offset + 30 + n + m
                if data_off % PAGE:
                    bad.append(f"{name}: zip offset {data_off} not 16 KB aligned")
            print(f"ok? {name}  aligns={sorted(set(aligns))}")
    if bad:
        print("\n16 KB page-size check FAILED:\n  " + "\n  ".join(bad)); sys.exit(1)
    print("\n16 KB page-size check passed.")

if __name__ == "__main__":
    main(sys.argv[1])
