"""Draws FRAMEFLOW Studio's Play Store icon and feature graphic from the launcher icon's own vector.

    python3 -I tools/store_graphics.py

writes fastlane/metadata/android/en-US/images/icon.png (512 x 512, RGBA) and featureGraphic.png
(1024 x 500, RGB). The mark is the launcher icon's three rounded clips, read from its vector, so the
store and the phone show the same thing; the same files come out every time.
"""
import os
import re
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FOREGROUND = os.path.join(ROOT, "app", "src", "main", "res", "drawable", "ic_launcher_foreground.xml")
FONTS = os.path.join(ROOT, "core", "designsystem", "src", "main", "res", "font")
IMAGES = os.path.join(ROOT, "fastlane", "metadata", "android", "en-US", "images")
ANDROID = "{http://schemas.android.com/apk/res/android}"

BACKGROUND = "#0B0B0C"
TEXT = "#F4F4F5"
SECONDARY = "#A1A1AA"

# A launcher shows the inner 72 of the icon's 108 units; the rest is bleed for its mask.
VIEWPORT = 108
SHOWN = 72
# Shapes are drawn this many times larger, then shrunk, for smooth edges.
SUPERSAMPLE = 4

ICON_SIZE = 512
FEATURE_SIZE = (1024, 500)
# The feature graphic: the mark, a gap, and the words, centred as one group (161 px each side).
FEATURE_MARK_HEIGHT = 180
FEATURE_MARK_LEFT = 162
# Where the words start; nothing of the accent is drawn from here on.
FEATURE_TEXT_LEFT = 412
NAME_SIZE = 72
TAGLINE_SIZE = 32
LINE_GAP = 20
TAGLINE = "Video \u00b7 Photo \u00b7 AI"

_TOKEN = re.compile(r"[MmHhVvAaZz]|-?(?:\d+\.?\d*|\.\d+)(?:[eE]-?\d+)?")


def clips_from_vector(xml_path):
    """Each path of the vector as (x0, y0, x1, y1, radius, colour): its bounds, its corner radius
    and its fill. The paths are rounded rectangles written as an absolute M and relative h, v and
    a commands, closed by z."""
    clips = []
    for path in ET.parse(xml_path).getroot().iter("path"):
        tokens = _TOKEN.findall(path.get(ANDROID + "pathData"))
        x = y = 0.0
        xs, ys = [], []
        radius = 0.0
        index = 0
        while index < len(tokens):
            command = tokens[index]
            index += 1
            if command == "M":
                x, y = float(tokens[index]), float(tokens[index + 1])
                index += 2
            elif command == "h":
                x += float(tokens[index])
                index += 1
            elif command == "v":
                y += float(tokens[index])
                index += 1
            elif command == "a":
                radius = radius or float(tokens[index])
                x += float(tokens[index + 5])
                y += float(tokens[index + 6])
                index += 7
            elif command in "zZ":
                continue
            else:
                raise ValueError(f"Unexpected path command {command!r} in {xml_path}")
            xs.append(x)
            ys.append(y)
        clips.append((min(xs), min(ys), max(xs), max(ys), radius, path.get(ANDROID + "fillColor").upper()))
    return clips


def _draw_clips(draw, clips, scale, left, top):
    """Draws [clips] with each unit [scale] pixels wide, unit (0, 0) at ([left], [top])."""
    for x0, y0, x1, y1, radius, colour in clips:
        box = (left + x0 * scale, top + y0 * scale, left + x1 * scale, top + y1 * scale)
        draw.rounded_rectangle(box, radius=radius * scale, fill=colour)


def draw_icon(out):
    """The 512 x 512 store icon: the mark on the launcher's background, framed as a launcher shows it."""
    size = ICON_SIZE * SUPERSAMPLE
    image = Image.new("RGBA", (size, size), BACKGROUND)
    scale = size / SHOWN
    inset = (VIEWPORT - SHOWN) / 2
    _draw_clips(ImageDraw.Draw(image), clips_from_vector(FOREGROUND), scale, -inset * scale, -inset * scale)
    image.resize((ICON_SIZE, ICON_SIZE), Image.Resampling.BOX).save(out, optimize=True)


def draw_feature_graphic(out):
    """The 1024 x 500 feature graphic: the mark, then "FRAMEFLOW" over "Video · Photo · AI"."""
    width, height = FEATURE_SIZE
    big = Image.new("RGB", (width * SUPERSAMPLE, height * SUPERSAMPLE), BACKGROUND)
    clips = clips_from_vector(FOREGROUND)
    top_unit = min(clip[1] for clip in clips)
    bottom_unit = max(clip[3] for clip in clips)
    left_unit = min(clip[0] for clip in clips)
    scale = FEATURE_MARK_HEIGHT * SUPERSAMPLE / (bottom_unit - top_unit)
    mark_top = (height * SUPERSAMPLE - FEATURE_MARK_HEIGHT * SUPERSAMPLE) / 2
    _draw_clips(ImageDraw.Draw(big), clips, scale, FEATURE_MARK_LEFT * SUPERSAMPLE - left_unit * scale, mark_top - top_unit * scale)
    image = big.resize(FEATURE_SIZE, Image.Resampling.BOX)

    # The words are drawn at their own size, FreeType smoothing their edges, as a block centred on
    # the mark: the name's capitals, the gap, then the tagline.
    draw = ImageDraw.Draw(image)
    name = ImageFont.truetype(os.path.join(FONTS, "geist_semibold.ttf"), NAME_SIZE)
    tagline = ImageFont.truetype(os.path.join(FONTS, "geist_regular.ttf"), TAGLINE_SIZE)
    _, name_top, _, name_bottom = name.getbbox("FRAMEFLOW", anchor="ls")
    _, tag_top, _, tag_bottom = tagline.getbbox(TAGLINE, anchor="ls")
    block = (name_bottom - name_top) + LINE_GAP + (tag_bottom - tag_top)
    top = (height - block) / 2
    draw.text((FEATURE_TEXT_LEFT, top - name_top), "FRAMEFLOW", font=name, fill=TEXT, anchor="ls")
    tag_baseline = top + (name_bottom - name_top) + LINE_GAP - tag_top
    draw.text((FEATURE_TEXT_LEFT, tag_baseline), TAGLINE, font=tagline, fill=SECONDARY, anchor="ls")
    image.save(out, optimize=True)


def main():
    os.makedirs(IMAGES, exist_ok=True)
    icon = os.path.join(IMAGES, "icon.png")
    feature = os.path.join(IMAGES, "featureGraphic.png")
    draw_icon(icon)
    draw_feature_graphic(feature)
    for path in (icon, feature):
        print(os.path.relpath(path, ROOT))


if __name__ == "__main__":
    main()
