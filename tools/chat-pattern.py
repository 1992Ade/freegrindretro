#!/usr/bin/env python3
"""Draws Resources/chat-pattern@3x.png: the textured background of conversations.

A white shape on transparency (the app tints it with the background colour), 360 points square
at 3x, that repeats without a visible seam: the notification mask mixed with the app's own icons,
staggered, a little turned, of slightly different sizes. Run it again after changing an icon.
"""
import os
import random
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "Resources")
MASK = os.path.join(HERE, "..", "android", "app", "src", "main", "res", "drawable-xxxhdpi", "ic_notify.png")
ICONS = ["heart", "bubble", "pin", "star", "plane", "tab-fire", "note", "splash", "camera-turn", "gif"]
SCALE = 3
TILE = 360 * SCALE       # points × scale
CELLS = 6                # per side: the spacing of the preview


def shape(path, size):
    a = Image.open(path).convert("RGBA").split()[3]
    a = a.crop(a.getbbox())
    s = size / max(a.size)
    return a.resize((max(1, round(a.width * s)), max(1, round(a.height * s))), Image.LANCZOS)


def main():
    rnd = random.Random(7)
    step = TILE // CELLS
    tile = Image.new("L", (TILE, TILE), 0)
    k = 0
    for r in range(CELLS):
        for c in range(CELLS):
            logo = (r + c) % 3 == 0
            # Smaller than the first try: about 30 pt for an icon, 38 pt for the mask, ±15 %.
            size = (38 if logo else 30) * SCALE * rnd.uniform(0.85, 1.15)
            m = shape(MASK, size) if logo else shape(os.path.join(RES, "ic-%s@3x.png" % ICONS[k % len(ICONS)]), size)
            if not logo:
                k += 1
            m = m.rotate(rnd.uniform(-25, 25), expand=True, resample=Image.BICUBIC)
            x = c * step + (step // 2 if r % 2 else 0) + rnd.randint(-6, 6) * SCALE + (step - m.width) // 2
            y = r * step + rnd.randint(-6, 6) * SCALE + (step - m.height) // 2
            for dx in (-TILE, 0, TILE):          # what goes past an edge comes back on the other side
                for dy in (-TILE, 0, TILE):
                    tile.paste(255, (x + dx, y + dy), m)
    out = Image.new("RGBA", (TILE, TILE), (255, 255, 255, 0))
    out.putalpha(tile)
    out.save(os.path.join(RES, "chat-pattern@3x.png"), optimize=True)


if __name__ == "__main__":
    main()
