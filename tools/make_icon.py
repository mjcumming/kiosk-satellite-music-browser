#!/usr/bin/env python3
"""Draw assets/icon.png: three covers and a play button. Needs Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw

S = 1024  # Drawn four times too large, then scaled down for smooth edges.
icon = Image.new('RGBA', (S, S), (0, 0, 0, 0))
draw = ImageDraw.Draw(icon)
draw.rounded_rectangle((0, 0, S - 1, S - 1), radius=216, fill='#12283A')
edge, gap = 180, 64
tile = (S - 2 * edge - gap) // 2
spots = [(edge, edge), (edge + tile + gap, edge), (edge, edge + tile + gap), (edge + tile + gap, edge + tile + gap)]
for (x, y), colour in zip(spots, ('#F2785C', '#F4B942', '#3CC6B4', '#F3EFE6')):
    draw.rounded_rectangle((x, y, x + tile, y + tile), radius=64, fill=colour)
x, y = spots[3]
cx, cy, r = x + tile / 2 + 12, y + tile / 2, 76
draw.polygon([(cx - r * 0.75, cy - r), (cx - r * 0.75, cy + r), (cx + r, cy)], fill='#12283A')
icon.resize((256, 256), Image.LANCZOS).save(Path(__file__).resolve().parents[1] / 'assets/icon.png', optimize=True)
