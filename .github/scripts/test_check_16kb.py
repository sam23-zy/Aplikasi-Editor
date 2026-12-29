"""Tests for check-16kb.py: aligned, compressed and misaligned native libraries in an APK."""
import importlib.util
import os
import struct
import tempfile
import unittest
import zipfile

_HERE = os.path.dirname(os.path.abspath(__file__))
_SPEC = importlib.util.spec_from_file_location("check_16kb", os.path.join(_HERE, "check-16kb.py"))
check = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(check)

PAGE = 16384


def elf64(p_align):
    """A minimal little-endian ELF64 shared object with one PT_LOAD segment of alignment p_align."""
    header = struct.pack(
        "<4sBBBBB7sHHIQQQIHHHHHH",
        b"\x7fELF", 2, 1, 1, 0, 0, b"\0" * 7,
        3, 62, 1, 0, 64, 0, 0, 64, 56, 1, 0, 0, 0,
    )
    program = struct.pack("<IIQQQQQQ", 1, 5, 0, 0, 0, 0x100, 0x100, p_align)
    return header + program + b"\0" * 64


def write_apk(path, so_bytes, compress=False, data_offset=PAGE):
    """An APK-like zip holding lib/arm64-v8a/libx.so, with its data starting at data_offset when stored."""
    with zipfile.ZipFile(path, "w") as apk:
        name = "lib/arm64-v8a/libx.so"
        if compress:
            apk.writestr(zipfile.ZipInfo(name), so_bytes, compress_type=zipfile.ZIP_DEFLATED)
            return
        # Pad with a stored file first so the library's data lands exactly at data_offset.
        filler_name = "a.txt"
        header = 30 + len(filler_name)
        filler_size = data_offset - header - (30 + len(name))
        apk.writestr(zipfile.ZipInfo(filler_name), b"x" * filler_size, compress_type=zipfile.ZIP_STORED)
        apk.writestr(zipfile.ZipInfo(name), so_bytes, compress_type=zipfile.ZIP_STORED)


class Check16KbTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.apk = os.path.join(self.dir, "app.apk")

    def test_aligned_stored_library_passes(self):
        write_apk(self.apk, elf64(PAGE))
        self.assertEqual([], check.problems(self.apk))

    def test_compressed_library_fails(self):
        write_apk(self.apk, elf64(PAGE), compress=True)
        found = check.problems(self.apk)
        self.assertEqual(1, len(found), found)
        self.assertIn("compressed", found[0])

    def test_misaligned_offset_fails(self):
        write_apk(self.apk, elf64(PAGE), data_offset=4096)
        found = check.problems(self.apk)
        self.assertEqual(1, len(found), found)
        self.assertIn("offset", found[0])

    def test_small_segment_alignment_fails(self):
        write_apk(self.apk, elf64(4096))
        found = check.problems(self.apk)
        self.assertEqual(1, len(found), found)
        self.assertIn("4096", found[0])


if __name__ == "__main__":
    unittest.main()
