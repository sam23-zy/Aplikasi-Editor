#!/usr/bin/env python3
"""Writes a tiny TrueType font for tests: one glyph, a square, for the letter A.

Usage: python3 tools/fonts/make_test_font.py <output.ttf>

The font has only the tables a font loader needs (OS/2, cmap, glyf, head, hhea, hmtx, loca, maxp,
name, post), so the file stays under 2 KB and needs nothing outside the standard library.
"""
import struct
import sys

UNITS_PER_EM = 1000
ASCENT = 800
DESCENT = 200


def checksum(data: bytes) -> int:
    data += b"\0" * (-len(data) % 4)
    return sum(struct.unpack(f">{len(data) // 4}I", data)) & 0xFFFFFFFF


def square_glyph() -> bytes:
    points = [(50, 0), (550, 0), (550, 700), (50, 700)]
    header = struct.pack(">hhhhh", 1, 50, 0, 550, 700)
    body = struct.pack(">HH", len(points) - 1, 0)  # end of the one contour; no instructions
    body += bytes([0x01] * len(points))  # each point on the curve, coordinates as 16-bit deltas
    x = y = 0
    xs, ys = b"", b""
    for px, py in points:
        xs += struct.pack(">h", px - x)
        ys += struct.pack(">h", py - y)
        x, y = px, py
    glyph = header + body + xs + ys
    return glyph + b"\0" * (-len(glyph) % 4)


def cmap() -> bytes:
    seg_count = 2
    end = [0x41, 0xFFFF]
    start = [0x41, 0xFFFF]
    delta = [(1 - 0x41) & 0xFFFF, 1]
    sub = struct.pack(">HHHHHHH", 4, 32, 0, seg_count * 2, 4, 1, 0)
    sub += struct.pack(">2H", *end) + struct.pack(">H", 0) + struct.pack(">2H", *start)
    sub += struct.pack(">2H", *delta) + struct.pack(">2H", 0, 0)
    assert len(sub) == 32
    return struct.pack(">HHHHI", 0, 1, 3, 1, 12) + sub


def name() -> bytes:
    strings = [(1, "FRAMEFLOW Test"), (2, "Regular"), (4, "FRAMEFLOW Test Regular"), (6, "FrameflowTest-Regular")]
    encoded = [(nid, text.encode("utf-16-be")) for nid, text in strings]
    header_size = 6 + 12 * len(encoded)
    records, storage = b"", b""
    for nid, data in encoded:
        records += struct.pack(">HHHHHH", 3, 1, 0x409, nid, len(data), len(storage))
        storage += data
    return struct.pack(">HHH", 0, len(encoded), header_size) + records + storage


def os2() -> bytes:
    data = struct.pack(">HhHHH", 4, 550, 400, 5, 0)
    data += struct.pack(">10h", 650, 600, 0, 75, 650, 600, 0, 350, 50, 250)
    data += struct.pack(">h", 0) + bytes(10)  # family class, panose
    data += struct.pack(">4I", 1, 0, 0, 0)  # Basic Latin
    data += b"FFST" + struct.pack(">HHH", 0x40, 0x41, 0x41)
    data += struct.pack(">hhhHH", ASCENT, -DESCENT, 0, ASCENT, DESCENT)
    data += struct.pack(">2I", 1, 0)  # Latin 1 code page
    data += struct.pack(">hhHHH", 500, 700, 0, 0x20, 1)
    assert len(data) == 96
    return data


def build() -> bytes:
    glyph = square_glyph()
    tables = {
        b"OS/2": os2(),
        b"cmap": cmap(),
        b"glyf": glyph,
        b"head": struct.pack(
            ">IIIIHHqqhhhhHHhhh",
            0x00010000, 0x00010000, 0, 0x5F0F3CF5, 0x000B, UNITS_PER_EM, 0, 0,
            50, 0, 550, 700, 0, 8, 2, 0, 0,
        ),
        b"hhea": struct.pack(">IhhhHhhhhhh4hhH", 0x00010000, ASCENT, -DESCENT, 0, 600, 0, 0, 550, 1, 0, 0, 0, 0, 0, 0, 0, 2),
        b"hmtx": struct.pack(">HhHh", 500, 0, 600, 50),
        b"loca": struct.pack(">3H", 0, 0, len(glyph) // 2),
        b"maxp": struct.pack(">IHHHHHHHHHHHHHH", 0x00010000, 2, 4, 1, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0),
        b"name": name(),
        b"post": struct.pack(">IIhhIIIII", 0x00030000, 0, -100, 50, 0, 0, 0, 0, 0),
    }
    count = len(tables)
    power = 1
    while power * 2 <= count:
        power *= 2
    search_range = power * 16
    entry_selector = power.bit_length() - 1
    header = struct.pack(">IHHHH", 0x00010000, count, search_range, entry_selector, count * 16 - search_range)
    offset = len(header) + 16 * count
    directory, body = b"", b""
    head_offset = 0
    for tag in sorted(tables):
        data = tables[tag]
        if tag == b"head":
            head_offset = offset + len(body)
        directory += struct.pack(">4sIII", tag, checksum(data), offset + len(body), len(data))
        body += data + b"\0" * (-len(data) % 4)
    font = bytearray(header + directory + body)
    # head.checkSumAdjustment makes the whole file sum to the magic number.
    adjustment = (0xB1B0AFBA - checksum(bytes(font))) & 0xFFFFFFFF
    font[head_offset + 8:head_offset + 12] = struct.pack(">I", adjustment)
    return bytes(font)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with open(sys.argv[1], "wb") as out:
        out.write(build())
