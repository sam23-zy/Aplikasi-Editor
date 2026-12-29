"""Checks that every native library in an APK can load on a phone with 16 KB memory pages.

Google Play needs this for apps that target Android 15 and later. A library passes when it is
stored uncompressed, its data starts on a 16 KB boundary in the zip, and each of its loadable
ELF segments is aligned to at least 16 KB.

Usage: check-16kb.py <apk>   (prints each problem; exits 1 if there is any)
"""
import struct
import sys
import zipfile

PAGE = 16384
PT_LOAD = 1


def _data_offset(apk_file, info):
    """Where the entry's bytes start: after its local header, whose name and extra lengths are its own."""
    apk_file.seek(info.header_offset)
    local = apk_file.read(30)
    if len(local) != 30 or local[:4] != b"PK\x03\x04":
        raise ValueError(f"{info.filename}: no local file header")
    name_length, extra_length = struct.unpack("<HH", local[26:30])
    return info.header_offset + 30 + name_length + extra_length


def _load_alignments(elf):
    """The p_align of every PT_LOAD segment, for ELF32 or ELF64 in either byte order."""
    if len(elf) < 16 or elf[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    wide = elf[4] == 2
    order = "<" if elf[5] == 1 else ">"
    if wide:
        phoff, = struct.unpack_from(order + "Q", elf, 32)
        phentsize, phnum = struct.unpack_from(order + "HH", elf, 54)
    else:
        phoff, = struct.unpack_from(order + "I", elf, 28)
        phentsize, phnum = struct.unpack_from(order + "HH", elf, 42)
    alignments = []
    for index in range(phnum):
        start = phoff + index * phentsize
        p_type, = struct.unpack_from(order + "I", elf, start)
        if p_type != PT_LOAD:
            continue
        if wide:
            p_align, = struct.unpack_from(order + "Q", elf, start + 48)
        else:
            p_align, = struct.unpack_from(order + "I", elf, start + 28)
        alignments.append(p_align)
    return alignments


def problems(apk_path):
    found = []
    with zipfile.ZipFile(apk_path) as apk, open(apk_path, "rb") as raw:
        for info in apk.infolist():
            name = info.filename
            if not (name.startswith("lib/") and name.endswith(".so")):
                continue
            if info.compress_type != zipfile.ZIP_STORED:
                found.append(f"{name}: compressed; native libraries must be stored uncompressed")
                continue
            offset = _data_offset(raw, info)
            if offset % PAGE:
                found.append(f"{name}: data offset {offset} is not a multiple of {PAGE}")
            try:
                alignments = _load_alignments(apk.read(info))
            except (ValueError, struct.error) as error:
                found.append(f"{name}: unreadable ELF ({error})")
                continue
            for alignment in alignments:
                if alignment < PAGE:
                    found.append(f"{name}: LOAD segment aligned to {alignment}, below {PAGE}")
    return found


def main(argv):
    if len(argv) != 2:
        print("usage: check-16kb.py <apk>", file=sys.stderr)
        return 2
    found = problems(argv[1])
    for problem in found:
        print(problem)
    if not found:
        print("16 KB check: every native library is stored, aligned and 16 KB ready")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
