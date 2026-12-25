#!/usr/bin/env python3
"""Draw assets/icon.png and docs/images/logo.png. Needs Pillow, and a font file for the logo:
python3 tools/make_icon.py path/to/Montserrat-VariableFont.ttf"""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
S = 1024  # Drawn four times too large, then scaled down for smooth edges.
BACK, CREAM = '#12283A', '#F3EFE6'


def icon():
    """Three covers, and a note on the fourth."""
    image = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, S - 1, S - 1), radius=216, fill=BACK)
    edge, gap, small = 148, 48, 236
    big = S - 2 * edge - gap - small
    far = edge + big + gap
    # The large cover is the one that plays.
    draw.rounded_rectangle((edge, edge, edge + big, edge + big), radius=72, fill=CREAM)
    draw.rounded_rectangle((far, edge, far + small, edge + big), radius=64, fill='#F2785C')
    draw.rounded_rectangle((edge, far, edge + big, far + small), radius=64, fill='#3CC6B4')
    draw.rounded_rectangle((far, far, far + small, far + small), radius=64, fill='#F4B942')
    # Two notes under one beam.
    x, y = edge + big / 2 + 43, edge + big / 2 + 6
    stem, left, right, top, foot = 30, x - 78, x + 104, y - 128, y + 92
    draw.polygon([(left - stem, top + 34), (right, top), (right, top + 66), (left - stem, top + 100)], fill=BACK)
    for side, down in ((left, foot + 24), (right, foot - 10)):
        draw.rectangle((side - stem, top + 50, side, down), fill=BACK)
        draw.ellipse((side - 112, down - 44, side, down + 40), fill=BACK)
    return image


def logo(picture, name, line, font):
    """The icon beside the name, on its own background so it reads in light and dark pages."""
    wide, tall, pad = 2560, 640, 112
    image = Image.new('RGBA', (wide, tall), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, wide - 1, tall - 1), radius=96, fill=BACK)
    size = tall - 2 * pad + 60
    image.alpha_composite(picture.resize((size, size), Image.LANCZOS), (pad - 30, (tall - size) // 2))
    big, small = ImageFont.truetype(font, 168), ImageFont.truetype(font, 72)
    big.set_variation_by_axes([700])
    small.set_variation_by_axes([500])
    x = pad + size + 30
    draw.text((x, 322), name, font=big, fill=CREAM, anchor='ls')
    draw.text((x + 6, 454), line, font=small, fill='#A9BCC9', anchor='ls')
    return image.resize((wide // 2, tall // 2), Image.LANCZOS)


drawn = icon()
drawn.resize((256, 256), Image.LANCZOS).save(ROOT / 'assets/icon.png', optimize=True)
if len(sys.argv) > 1:
    logo(drawn, 'Music browser cards', 'Music as a page of your dashboard', sys.argv[1]).save(ROOT / 'docs/images/logo.png', optimize=True)
