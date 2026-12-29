"""Tests for store_graphics: the clips read from the launcher icon, and the two images drawn from them."""
import os
import tempfile
import unittest

from PIL import Image

import store_graphics

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FOREGROUND = os.path.join(ROOT, "app", "src", "main", "res", "drawable", "ic_launcher_foreground.xml")
ACCENT = (0xE8, 0xB1, 0x4A)


def is_accent(pixel):
    """A pixel of the accent, or a blend of it with the dark background at an anti-aliased edge."""
    red, green, blue = pixel[:3]
    return red > 60 and blue < red * 0.5 and green > blue * 1.5


class StoreGraphicsTest(unittest.TestCase):
    def test_three_clips_are_read(self):
        self.assertEqual(
            [(34, 35, 46, 73, 4, "#F4F4F5"), (49, 35, 75, 43, 4, "#E8B14A"), (49, 50, 67, 58, 4, "#F4F4F5")],
            store_graphics.clips_from_vector(FOREGROUND),
        )

    def test_icon_is_512_rgba_with_the_mark_on_the_background(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "icon.png")
            store_graphics.draw_icon(path)
            image = Image.open(path)
            self.assertEqual(((512, 512), "RGBA"), (image.size, image.mode))
            self.assertEqual((0x0B, 0x0B, 0x0C, 255), image.getpixel((4, 4)))
            # The inner 72 of 108 units fill the 512 pixels: unit x maps to (x - 18) * 512 / 72.
            def at(x, y):
                return image.getpixel((round((x - 18) * 512 / 72), round((y - 18) * 512 / 72)))
            self.assertEqual((0xF4, 0xF4, 0xF5, 255), at(40, 54), "the stem")
            self.assertEqual(ACCENT + (255,), at(62, 39), "the top clip")
            self.assertEqual((0xF4, 0xF4, 0xF5, 255), at(58, 54), "the middle clip")

    def test_feature_graphic_is_1024_by_500_rgb_with_the_accent_only_in_the_mark(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "featureGraphic.png")
            store_graphics.draw_feature_graphic(path)
            image = Image.open(path)
            self.assertEqual(((1024, 500), "RGB"), (image.size, image.mode))
            accents = [x for x in range(1024) for y in range(0, 500, 2) if is_accent(image.getpixel((x, y)))]
            self.assertTrue(accents, "the mark's top clip is drawn")
            words = store_graphics.FEATURE_TEXT_LEFT
            self.assertLess(max(accents), words, "no accent where the words are")
            light = [x for x in range(words, 1024) for y in range(0, 500, 2) if image.getpixel((x, y))[0] > 200]
            self.assertTrue(light, "the name is drawn")

    def test_feature_graphic_keeps_clear_of_its_edges(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "featureGraphic.png")
            store_graphics.draw_feature_graphic(path)
            image = Image.open(path)
            drawn = [(x, y) for x in range(0, 1024, 2) for y in range(0, 500, 2) if max(image.getpixel((x, y))) > 0x30]
            xs, ys = [x for x, _ in drawn], [y for _, y in drawn]
            self.assertGreaterEqual(min(xs), 96, "left margin")
            self.assertLessEqual(max(xs), 1024 - 96, "right margin")
            self.assertGreaterEqual(min(ys), 96, "top margin")
            self.assertLessEqual(max(ys), 500 - 96, "bottom margin")

    def test_drawing_twice_gives_the_same_files(self):
        with tempfile.TemporaryDirectory() as folder:
            first, second = os.path.join(folder, "a.png"), os.path.join(folder, "b.png")
            store_graphics.draw_feature_graphic(first)
            store_graphics.draw_feature_graphic(second)
            with open(first, "rb") as a, open(second, "rb") as b:
                self.assertEqual(a.read(), b.read())


if __name__ == "__main__":
    unittest.main()
