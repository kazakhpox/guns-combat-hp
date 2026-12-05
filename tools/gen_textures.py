#!/usr/bin/env python3
"""Generates small 2D textures: ammo item icons, muzzle flash sprite and the sniper scope overlay."""
import math
import os
import random

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "zcombat", "textures")


def ammo_icon(name, casing, tip, count, long=False, shell=False):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for i in range(count):
        x = 2 + i * (12 // count) + (1 if count < 3 else 0)
        if shell:
            d.rectangle([x, 4, x + 2, 13], fill=casing)
            d.rectangle([x, 11, x + 2, 13], fill=(181, 141, 61))
            d.line([x, 4, x, 13], fill=tuple(min(255, c + 40) for c in casing))
        else:
            top = 2 if long else 5
            d.rectangle([x, top + 3, x + 2, 13], fill=casing)
            d.rectangle([x, top, x + 2, top + 2], fill=tip)
            d.point((x + 1, top - 1), fill=tip)
            d.line([x, top + 3, x, 13], fill=(230, 200, 120))
            d.line([x, 12, x + 2, 12], fill=(120, 90, 40))
    img.save(os.path.join(ROOT, "item", name + ".png"))


def muzzle_flash():
    size = 64
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    rnd = random.Random(7)
    spikes = [rnd.uniform(0.55, 1.0) for _ in range(9)]
    for y in range(size):
        for x in range(size):
            dx, dy = (x - size / 2 + 0.5) / (size / 2), (y - size / 2 + 0.5) / (size / 2)
            r = math.hypot(dx, dy)
            a = math.atan2(dy, dx)
            idx = (a + math.pi) / (2 * math.pi) * len(spikes)
            i0 = int(idx) % len(spikes)
            i1 = (i0 + 1) % len(spikes)
            f = idx - int(idx)
            star = spikes[i0] * (1 - f) + spikes[i1] * f
            star *= 0.6 + 0.4 * abs(math.cos(a * 4.5))
            v = max(0.0, 1.0 - r / max(star, 0.05))
            core = max(0.0, 1.0 - r / 0.25)
            alpha = min(1.0, v * 1.3 + core)
            rr = 255
            gg = int(170 + 85 * core)
            bb = int(60 + 190 * core)
            px[x, y] = (rr, gg, bb, int(255 * alpha ** 1.2))
    os.makedirs(os.path.join(ROOT, "misc"), exist_ok=True)
    img.save(os.path.join(ROOT, "misc", "muzzle_flash.png"))


def scope():
    size = 256
    img = Image.new("RGBA", (size, size), (0, 0, 0, 255))
    px = img.load()
    c = size / 2
    for y in range(size):
        for x in range(size):
            r = math.hypot(x - c + 0.5, y - c + 0.5) / c
            if r < 0.96:
                edge = max(0.0, (r - 0.82) / 0.14)
                px[x, y] = (0, 0, 0, int(255 * edge ** 2))
    d = ImageDraw.Draw(img)
    d.line([0, c, size, c], fill=(0, 0, 0, 255), width=1)
    d.line([c, 0, c, size], fill=(0, 0, 0, 255), width=1)
    d.line([0, c, c - 40, c], fill=(0, 0, 0, 255), width=3)
    d.line([c + 40, c, size, c], fill=(0, 0, 0, 255), width=3)
    d.line([c, c + 40, c, size], fill=(0, 0, 0, 255), width=3)
    os.makedirs(os.path.join(ROOT, "gui"), exist_ok=True)
    img.save(os.path.join(ROOT, "gui", "scope.png"))


def main():
    os.makedirs(os.path.join(ROOT, "item"), exist_ok=True)
    ammo_icon("pistol_ammo", (181, 141, 61), (150, 110, 60), 3)
    ammo_icon("magnum_ammo", (200, 160, 70), (170, 120, 70), 2)
    ammo_icon("rifle_ammo", (181, 141, 61), (120, 85, 45), 3, long=True)
    ammo_icon("sniper_ammo", (190, 150, 65), (60, 60, 60), 2, long=True)
    ammo_icon("shotgun_shell", (170, 35, 30), None, 3, shell=True)
    muzzle_flash()
    scope()
    print("textures written")


if __name__ == "__main__":
    main()
