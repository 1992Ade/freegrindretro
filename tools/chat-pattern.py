#!/usr/bin/env python3
"""Draws Resources/chat-pattern@3x.png: the textured background of conversations.

A white shape on transparency (the app tints it with the background colour), 360 points square
at 3x, that repeats without a visible seam: the notification mask mixed with the app's own icons,
scattered at random, turned, of slightly different sizes. Run it again after changing an icon.
"""
import os
import random
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "Resources")
MASK = os.path.join(HERE, "..", "android", "app", "src", "main", "res", "drawable-xxxhdpi", "ic_notify.png")
ICONS = ["heart", "bubble", "pin", "sticker", "star", "plane", "image", "tab-fire", "splash", "camera-turn"]
SCALE = 3
TILE = 360 * SCALE       # points × scale


def shape(path, size):
    a = Image.open(path).convert("RGBA").split()[3]
    a = a.crop(a.getbbox())
    s = size / max(a.size)
    return a.resize((max(1, round(a.width * s)), max(1, round(a.height * s))), Image.LANCZOS)


def main():
    rnd = random.Random(11)
    # Scattered at random with no holes and nobody on top of another: a Poisson-disc draw that
    # wraps around the edges (so the tile repeats without a seam), tried until nothing more fits.
    gap = 27 * SCALE
    def dist2(a, b):
        dx = min(abs(a[0] - b[0]), TILE - abs(a[0] - b[0])); dy = min(abs(a[1] - b[1]), TILE - abs(a[1] - b[1]))
        return dx * dx + dy * dy
    points = []
    for _ in range(60000):
        q = (rnd.uniform(0, TILE), rnd.uniform(0, TILE))
        if all(dist2(q, p) >= gap * gap for p in points):
            points.append(q)
    # Each drawing differs from its neighbours (never the same one side by side); the mask about
    # one time in four, the icons in turn.
    kinds = ["mask"] + ICONS
    chosen = []
    used = {k: 0 for k in kinds}
    for n, q in enumerate(points):
        near = {chosen[m] for m, p in enumerate(points[:n]) if dist2(q, p) < (gap * 2.2) ** 2}
        free = [k for k in kinds if k not in near] or kinds
        if "mask" in free and used["mask"] < 0.25 * (n + 1):
            pick = "mask"
        else:
            pool = [k for k in free if k != "mask"] or free
            low = min(used[k] for k in pool)
            pick = rnd.choice([k for k in pool if used[k] == low])
        used[pick] += 1
        chosen.append(pick)
    # The last ones drawn also neighbour the first ones across the edge: checked again.
    for n, q in enumerate(points):
        near = {chosen[m] for m, p in enumerate(points) if m != n and dist2(q, p) < (gap * 2.2) ** 2}
        if chosen[n] in near:
            free = [k for k in kinds if k not in near and k != "mask"]
            if free:
                chosen[n] = rnd.choice(free)
    tile = Image.new("L", (TILE, TILE), 0)
    for (x, y), kind in zip(points, chosen):
        # About 19 pt, the mask a little smaller than its box (it fills it more than an icon), ±20 %,
        # turned anywhere up to 45°.
        size = (17 if kind == "mask" else 19) * SCALE * rnd.uniform(0.8, 1.2)
        m = shape(MASK, size) if kind == "mask" else shape(os.path.join(RES, "ic-%s@3x.png" % kind), size)
        m = m.rotate(rnd.uniform(-45, 45), expand=True, resample=Image.BICUBIC)
        left, top = int(x - m.width / 2), int(y - m.height / 2)
        for dx in (-TILE, 0, TILE):          # what goes past an edge comes back on the other side
            for dy in (-TILE, 0, TILE):
                tile.paste(255, (left + dx, top + dy), m)
    # The gaps too wide between two drawings get small circles, filled or empty, of varying size
    # (as on other messaging apps' backgrounds), where there is room for one with a margin.
    import numpy as np
    from scipy import ndimage
    from PIL import ImageDraw
    margin = 5 * SCALE
    for _ in range(400):
        a = np.array(tile) > 0
        big = np.tile(a, (3, 3))                      # wraps around the edges
        dist = ndimage.distance_transform_edt(~big)[TILE:2 * TILE, TILE:2 * TILE]
        r = rnd.uniform(2.2, 5.0) * SCALE
        room = np.argwhere(dist > r + margin)
        if not len(room):
            r = 2.2 * SCALE
            room = np.argwhere(dist > r + margin)
            if not len(room):
                break
        y, x = room[rnd.randrange(len(room))]
        filled = rnd.random() < 0.5
        dot = Image.new("L", (int(2 * r) + 4, int(2 * r) + 4), 0)
        d = ImageDraw.Draw(dot)
        box = (2, 2, 2 + 2 * r, 2 + 2 * r)
        if filled:
            d.ellipse(box, fill=255)
        else:
            d.ellipse(box, outline=255, width=max(3, int(0.9 * SCALE)))
        left, top = int(x - r - 2), int(y - r - 2)
        for dx in (-TILE, 0, TILE):
            for dy in (-TILE, 0, TILE):
                tile.paste(255, (left + dx, top + dy), dot)
    out = Image.new("RGBA", (TILE, TILE), (255, 255, 255, 0))
    out.putalpha(tile)
    out.save(os.path.join(RES, "chat-pattern@3x.png"), optimize=True)
    print(len(points), "drawings")


if __name__ == "__main__":
    main()
