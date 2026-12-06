#!/usr/bin/env python3
"""
Generates Blockbench Bedrock geometry (.geo.json) and animation (.animation.json) files
for every Z-Combat weapon, plus the shared material palette texture.

All geometry is authored in *editor space* (the space Blockbench shows and the mod renders):
  +X = right, +Y = up, -Z = forward (barrel / blade direction), units = pixels (1/16 block).
When written to the Bedrock file, the coordinates are converted exactly like Blockbench does
(origin.x = -(x + size.x), pivot.x = -pivot.x, rotation = [-rx, -ry, rz]; animation
rotation = [-x, -y, z], position = [-x, y, z]). The mod's parser applies the inverse.

Bone conventions understood by the renderer:
  right_arm / left_arm : hand anchor; the player's arm is drawn from this point backwards (+Z)
  aim_point            : point on the line of sight, centred on screen when aiming (ADS)
  muzzle               : muzzle flash origin

Run from the repository root:  python3 tools/gen_models.py
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "zcombat")
GEO_DIR = os.path.join(ROOT, "models", "geo")
ANIM_DIR = os.path.join(ROOT, "animations")
TEX_DIR = os.path.join(ROOT, "textures", "item")

TEX_SIZE = 128
TILE = 16

# --------------------------------------------------------------------------------------------
# Material palette (one 16x16 tile per material)
# --------------------------------------------------------------------------------------------
MATERIALS = [
    ("gunmetal", (52, 56, 62)),
    ("polymer", (30, 30, 33)),
    ("wood", (122, 74, 38)),
    ("dark_wood", (78, 46, 24)),
    ("steel", (138, 143, 150)),
    ("dark_steel", (74, 78, 84)),
    ("tan", (168, 149, 107)),
    ("olive", (77, 86, 52)),
    ("brass", (181, 141, 61)),
    ("chrome", (196, 200, 207)),
    ("rubber", (40, 37, 32)),
    ("red", (168, 40, 34)),
    ("blade", (186, 191, 197)),
    ("leather", (90, 68, 51)),
    ("lens", (40, 90, 80)),
    ("yellow", (205, 170, 50)),
    ("bat_wood", (193, 154, 107)),
    ("white", (230, 230, 225)),
    ("rust", (124, 74, 42)),
    ("tape", (50, 50, 55)),
]
MAT_INDEX = {name: i for i, (name, _) in enumerate(MATERIALS)}


def tile_origin(mat):
    i = MAT_INDEX[mat]
    return (i % (TEX_SIZE // TILE)) * TILE, (i // (TEX_SIZE // TILE)) * TILE


def gen_palette():
    rnd = random.Random(1337)
    img = Image.new("RGBA", (TEX_SIZE, TEX_SIZE), (255, 0, 255, 255))
    px = img.load()
    for name, (r, g, b) in MATERIALS:
        u0, v0 = tile_origin(name)
        grain = name in ("wood", "dark_wood", "bat_wood")
        for y in range(TILE):
            for x in range(TILE):
                n = rnd.uniform(-0.07, 0.07)
                if grain:
                    n += 0.08 * math.sin((x * 0.9 + math.sin(y * 0.7) * 1.5))
                if name in ("blade", "chrome", "steel"):
                    n += 0.06 * math.sin((x + y) * 0.5)
                shade = 1.0 + n - 0.12 * (y / TILE)
                if x == 0 or y == 0 or x == TILE - 1 or y == TILE - 1:
                    shade *= 0.82  # subtle edge darkening, visible on large faces
                px[u0 + x, v0 + y] = (
                    max(0, min(255, int(r * shade))),
                    max(0, min(255, int(g * shade))),
                    max(0, min(255, int(b * shade))),
                    255,
                )
    os.makedirs(TEX_DIR, exist_ok=True)
    img.save(os.path.join(TEX_DIR, "weapon_palette.png"))


# --------------------------------------------------------------------------------------------
# Geometry builder (editor space)
# --------------------------------------------------------------------------------------------
class Model:
    def __init__(self, name):
        self.name = name
        self.bones = {}
        self.order = []

    def bone(self, name, parent=None, pivot=(0, 0, 0), rot=None):
        self.bones[name] = {"name": name, "parent": parent, "pivot": list(pivot), "rot": rot, "cubes": []}
        self.order.append(name)
        return name

    def box(self, bone, frm, to, mat, rot=None, pivot=None, inflate=0.0):
        x0, y0, z0 = frm
        x1, y1, z1 = to
        assert x1 > x0 and y1 > y0 and z1 > z0, (self.name, bone, frm, to)
        self.bones[bone]["cubes"].append({
            "from": [x0, y0, z0], "size": [x1 - x0, y1 - y0, z1 - z0], "mat": mat,
            "rot": rot, "pivot": pivot, "inflate": inflate,
        })

    def rot_box(self, bone, center, size, mat, rot):
        """Box rotated around its own centre."""
        cx, cy, cz = center
        sx, sy, sz = size
        self.box(bone, (cx - sx / 2, cy - sy / 2, cz - sz / 2), (cx + sx / 2, cy + sy / 2, cz + sz / 2), mat,
                 rot=rot, pivot=center)

    def octa(self, bone, center, diameter, z0, z1, mat):
        """Octagonal prism along Z (scopes, cylinders) made of two crossed boxes."""
        cx, cy = center
        s = diameter * 0.83
        cz = (z0 + z1) / 2
        self.box(bone, (cx - s / 2, cy - s / 2, z0), (cx + s / 2, cy + s / 2, z1), mat)
        self.rot_box(bone, (cx, cy, cz), (s, s, z1 - z0), mat, (0, 0, 45))

    def arc(self, bone, top_center, seg_len, angles, width, depth, mat):
        """Curved magazine: chain of segments, each tilted forward by angle (deg)."""
        cx, cy, cz = top_center
        for a in angles:
            r = math.radians(a)
            dx, dy, dz = 0.0, -math.cos(r), -math.sin(r)
            mx, my, mz = cx + dx * seg_len / 2, cy + dy * seg_len / 2, cz + dz * seg_len / 2
            self.rot_box(bone, (mx, my, mz), (width, seg_len + 0.15, depth), mat, (a, 0, 0))
            cx, cy, cz = cx + dx * seg_len, cy + dy * seg_len, cz + dz * seg_len

    # -- export ------------------------------------------------------------------------------
    def to_bedrock(self):
        bones = []
        for name in self.order:
            b = self.bones[name]
            px, py, pz = b["pivot"]
            out = {"name": name, "pivot": [r4(-px), r4(py), r4(pz)]}
            if b["parent"]:
                out["parent"] = b["parent"]
            if b["rot"]:
                rx, ry, rz = b["rot"]
                out["rotation"] = [r4(-rx), r4(-ry), r4(rz)]
            cubes = []
            for c in b["cubes"]:
                x, y, z = c["from"]
                sx, sy, sz = c["size"]
                cube = {"origin": [r4(-(x + sx)), r4(y), r4(z)], "size": [r4(sx), r4(sy), r4(sz)]}
                if c["inflate"]:
                    cube["inflate"] = c["inflate"]
                if c["rot"]:
                    rx, ry, rz = c["rot"]
                    cpx, cpy, cpz = c["pivot"]
                    cube["pivot"] = [r4(-cpx), r4(cpy), r4(cpz)]
                    cube["rotation"] = [r4(-rx), r4(-ry), r4(rz)]
                cube["uv"] = face_uvs(c["mat"], sx, sy, sz)
                cubes.append(cube)
            if cubes:
                out["cubes"] = cubes
            bones.append(out)
        return {
            "format_version": "1.12.0",
            "minecraft:geometry": [{
                "description": {
                    "identifier": "geometry." + self.name,
                    "texture_width": TEX_SIZE,
                    "texture_height": TEX_SIZE,
                    "visible_bounds_width": 4,
                    "visible_bounds_height": 3,
                    "visible_bounds_offset": [0, 0.5, 0],
                },
                "bones": bones,
            }],
        }


def r4(v):
    v = round(float(v), 4)
    return int(v) if v == int(v) else v


def face_uvs(mat, sx, sy, sz):
    u0, v0 = tile_origin(mat)

    def f(w, h):
        w = max(1.0, min(14.0, w))
        h = max(1.0, min(14.0, h))
        return {"uv": [u0 + 1, v0 + 1], "uv_size": [r4(w), r4(h)]}

    return {
        "north": f(sx, sy), "south": f(sx, sy),
        "east": f(sz, sy), "west": f(sz, sy),
        "up": f(sx, sz), "down": f(sx, sz),
    }


# Arm bone rotations (right, left) fitted so the forearms run into the lower screen corners in first person,
# like a hand-animated viewmodel. Recompute with tools/viewmodel_fit.py after changing a model or its view.
ARM_ROT = {
    "glock": ((46.2, 70.1, 0), (42.0, -63.7, 0)),
    "deagle": ((42.1, 66.5, 0), (3.6, -35.2, 0)),
    "sw29": ((49.2, 69.7, 0), (34.5, -62.5, 0)),
    "m4a4": ((3.3, 15.5, 0), (61.3, -11.9, 0)),
    "ak47": ((33.5, 54.7, 0), (60.7, -12.5, 0)),
    "m249": ((18.6, 30.9, 0), (57.4, -13.7, 0)),
    "remington870": ((48.2, 63.0, 0), (62.1, -12.8, 0)),
    "kar98k": ((54.8, 62.8, 0), (62.7, -13.6, 0)),
    "awp": ((46.8, 61.8, 0), (60.4, -14.7, 0)),
    "combat_knife": ((34.2, 22.7, 0), None),
    "machete": ((41.9, 37.1, 0), None),
    "fire_axe": ((39.7, 47.8, 0), (63.4, -16.4, 0)),
    "baseball_bat": ((39.4, 48.6, 0), (64.9, -12.2, 0)),
}


def gun_base(name, grip_pivot, right_hand, left_hand, aim, muzzle, right_rot=(20, 8, 0), left_rot=(29, -20, 0),
             left_parent="root"):
    m = Model(name)
    m.bone("root")
    m.bone("body", "root")
    m.bone("aim_point", "root", aim)
    m.bone("muzzle", "root", muzzle)
    if name in ARM_ROT:
        right_rot, left_rot = ARM_ROT[name]
    m.bone("right_arm", "root", right_hand, right_rot)
    m._left = (left_hand, left_rot, left_parent)
    return m


def notch_sight(m, bone, half, y0, y_notch, y1, z0, z1, mat, gap=0.18):
    """Rear sight with a U-notch on the centre line, so the line of sight passes through to the front post."""
    m.box(bone, (-half, y0, z0), (half, y_notch, z1), mat)
    m.box(bone, (-half, y_notch, z0), (-gap, y1, z1), mat)
    m.box(bone, (gap, y_notch, z0), (half, y1, z1), mat)


def add_left_arm(m):
    hand, rot, parent = m._left
    m.bone("left_arm", parent, hand, rot)


# --------------------------------------------------------------------------------------------
# Guns
# --------------------------------------------------------------------------------------------
def glock():
    m = gun_base("glock", None, (0, -1.8, 0.5), (-1.3, -2.9, -0.6), (0, 2.7, 0.6), (0, 1.65, -5.8),
                 right_rot=(25, 10, 0), left_rot=(32, -28, 0))
    b = "body"
    m.box(b, (-0.75, 0.0, -5.0), (0.75, 1.0, 0.6), "polymer")
    m.box(b, (-0.8, -4.0, -0.6), (0.8, 0.2, 1.3), "polymer", rot=(-18, 0, 0), pivot=(0, 0, 0.4))
    m.box(b, (-0.3, -1.3, -2.8), (0.3, -1.0, -0.4), "polymer")
    m.box(b, (-0.3, -1.3, -3.0), (0.3, 0.0, -2.7), "polymer")
    m.bone("trigger", "root", (0, -0.2, -1.6))
    m.box("trigger", (-0.15, -1.0, -1.8), (0.15, 0.0, -1.5), "dark_steel")
    m.bone("slide", "root", (0, 1.6, 0))
    m.box("slide", (-0.8, 1.0, -5.6), (0.8, 2.3, 1.0), "gunmetal")
    m.box("slide", (-0.45, 2.2, -2.4), (0.45, 2.36, -1.0), "steel")
    notch_sight(m, "slide", 0.55, 2.3, 2.55, 2.85, 0.4, 0.8, "polymer")
    m.box("slide", (-0.15, 2.3, -5.4), (0.15, 2.7, -5.1), "white")
    for i in range(3):
        m.box("slide", (-0.82, 1.2, 0.05 + i * 0.3), (0.82, 2.1, 0.15 + i * 0.3), "dark_steel")
    m.box(b, (-0.4, 1.35, -5.7), (0.4, 2.0, -5.6), "dark_steel")
    m.bone("magazine", "root", (0, 0, 0.4), (-18, 0, 0))
    m.box("magazine", (-0.85, -4.4, -0.7), (0.85, -4.0, 1.4), "polymer")
    m.box("magazine", (-0.6, -4.0, -0.4), (0.6, -0.5, 1.1), "gunmetal")
    add_left_arm(m)
    return m


def deagle():
    m = gun_base("deagle", None, (0, -2.0, 0.6), (-1.4, -3.1, -0.5), (0, 3.35, 1.0), (0, 1.9, -7.5),
                 right_rot=(25, 10, 0), left_rot=(32, -28, 0))
    b = "body"
    m.box(b, (-0.9, 0.0, -6.5), (0.9, 1.2, 1.0), "dark_steel")
    m.box(b, (-0.95, -4.6, -0.7), (0.95, 0.2, 1.6), "rubber", rot=(-15, 0, 0), pivot=(0, 0, 0.5))
    m.box(b, (-0.3, -1.5, -3.2), (0.3, -1.2, -0.4), "dark_steel")
    m.box(b, (-0.3, -1.5, -3.4), (0.3, 0.0, -3.1), "dark_steel")
    m.box(b, (-0.45, 1.5, -7.4), (0.45, 2.3, -7.3), "polymer")
    m.bone("trigger", "root", (0, -0.2, -1.9))
    m.box("trigger", (-0.15, -1.2, -2.1), (0.15, 0.0, -1.8), "steel")
    m.bone("slide", "root", (0, 2.0, 0))
    m.box("slide", (-1.0, 1.2, -7.3), (1.0, 2.9, 1.2), "chrome")
    m.box("slide", (-0.55, 2.9, -7.3), (0.55, 3.1, -1.5), "chrome")
    notch_sight(m, "slide", 0.6, 2.9, 3.15, 3.5, 0.6, 1.0, "polymer")
    m.box("slide", (-0.2, 2.9, -7.0), (0.2, 3.3, -6.6), "polymer")
    for i in range(4):
        m.box("slide", (-1.02, 1.4, -0.2 + i * 0.3), (1.02, 2.7, -0.1 + i * 0.3), "steel")
    m.bone("magazine", "root", (0, 0, 0.5), (-15, 0, 0))
    m.box("magazine", (-1.0, -5.0, -0.8), (1.0, -4.6, 1.7), "polymer")
    m.box("magazine", (-0.7, -4.6, -0.5), (0.7, -0.5, 1.3), "steel")
    add_left_arm(m)
    return m


def sw29():
    m = gun_base("sw29", None, (0, -1.8, 1.0), (-1.3, -2.9, 0.0), (0, 3.35, 0.8), (0, 1.9, -10.6),
                 right_rot=(25, 10, 0), left_rot=(32, -28, 0))
    b = "body"
    m.box(b, (-0.8, 0.0, -2.2), (0.8, 2.6, 0.8), "steel")
    m.box(b, (-0.6, 2.6, -2.2), (0.6, 3.0, 0.8), "steel")
    m.box(b, (-0.5, 1.4, -10.5), (0.5, 2.4, -2.2), "steel")
    m.box(b, (-0.35, 0.9, -6.0), (0.35, 1.4, -2.2), "steel")
    m.box(b, (-0.3, 2.4, -10.5), (0.3, 2.7, -2.2), "steel")
    m.box(b, (-0.15, 2.7, -10.2), (0.15, 3.3, -9.4), "steel")
    m.box(b, (-0.16, 2.95, -10.0), (0.16, 3.2, -9.7), "red")
    notch_sight(m, b, 0.5, 3.0, 3.15, 3.5, 0.2, 0.8, "polymer")
    m.box(b, (-0.35, 1.55, -10.6), (0.35, 2.25, -10.5), "polymer")
    m.box(b, (-0.9, -4.2, -0.2), (0.9, 0.2, 1.8), "wood", rot=(-25, 0, 0), pivot=(0, 0, 0.8))
    m.box(b, (-0.3, -1.0, -1.8), (0.3, -0.7, 0.4), "steel")
    m.box(b, (-0.3, -1.0, -2.0), (0.3, 0.0, -1.7), "steel")
    m.bone("trigger", "root", (0, -0.2, -1.0))
    m.box("trigger", (-0.15, -0.9, -1.2), (0.15, 0.0, -0.9), "steel")
    m.bone("hammer", "root", (0, 2.6, 0.9))
    m.box("hammer", (-0.25, 2.4, 0.7), (0.25, 3.1, 1.2), "dark_steel")
    m.bone("cylinder", "root", (0, 1.6, -0.85))
    m.octa("cylinder", (0, 1.6), 2.6, -2.0, 0.3, "steel")
    m.box("cylinder", (-0.25, 1.35, -2.1), (0.25, 1.85, 0.4), "dark_steel")
    add_left_arm(m)
    return m


def m4a4():
    m = gun_base("m4a4", None, (0, -1.9, 0.6), (0, -1.0, -10.5), (0, 3.45, 1.9), (0, 1.5, -19.6))
    b = "body"
    m.box(b, (-0.9, -0.6, -4.5), (0.9, 1.1, 3.0), "gunmetal")
    m.box(b, (-0.9, 1.1, -6.0), (0.9, 2.6, 3.0), "gunmetal")
    m.box(b, (-0.55, 2.6, -6.0), (0.55, 2.95, 3.0), "polymer")
    m.box(b, (-0.55, 1.0, 3.0), (0.55, 2.1, 7.0), "polymer")
    m.box(b, (-0.8, -0.8, 5.0), (0.8, 2.4, 10.0), "polymer")
    m.box(b, (-0.75, -1.3, 6.5), (0.75, -0.8, 10.0), "polymer")
    m.box(b, (-0.85, -1.35, 9.9), (0.85, 2.45, 10.3), "rubber")
    m.box(b, (-0.7, -3.8, -0.2), (0.7, 0.0, 1.4), "polymer", rot=(-20, 0, 0), pivot=(0, -0.3, 0.6))
    m.box(b, (-0.3, -1.0, -2.6), (0.3, -0.7, -0.2), "polymer")
    m.box(b, (-0.95, -0.9, -4.4), (0.95, -0.6, -1.8), "gunmetal")
    m.box(b, (-1.2, 0.2, -14.0), (1.2, 2.7, -6.0), "polymer")
    m.box(b, (-0.9, 2.7, -13.8), (0.9, 2.85, -6.2), "dark_steel")
    m.box(b, (-1.3, 0.1, -6.4), (1.3, 2.8, -6.0), "dark_steel")
    m.box(b, (-0.35, 1.15, -18.0), (0.35, 1.85, -14.0), "dark_steel")
    m.box(b, (-0.5, 0.7, -15.5), (0.5, 2.0, -14.7), "polymer")
    m.box(b, (-0.25, 2.0, -15.3), (0.25, 3.4, -14.9), "polymer")
    m.box(b, (-0.5, 1.0, -19.4), (0.5, 2.0, -18.0), "polymer")
    notch_sight(m, b, 0.6, 2.95, 3.25, 3.75, 1.3, 2.5, "polymer")
    m.box(b, (0.9, 1.8, 0.5), (1.4, 2.3, 1.5), "gunmetal")
    m.box(b, (0.9, 1.5, -3.2), (0.95, 2.4, -0.6), "dark_steel")
    m.bone("bolt", "root", (0, 2.4, 3.0))
    m.box("bolt", (-0.4, 2.3, 2.8), (0.4, 2.6, 3.6), "polymer")
    m.box("bolt", (-0.9, 2.3, 3.2), (0.9, 2.55, 3.6), "polymer")
    m.bone("magazine", "root", (0, -0.6, -3.1))
    m.arc("magazine", (0, -0.6, -3.1), 2.4, [4, 10, 16], 1.4, 2.2, "gunmetal")
    m.rot_box("magazine", (0, -7.5, -4.85), (1.6, 0.4, 2.4), "polymer", (18, 0, 0))
    m.bone("trigger", "root", (0, -0.3, -1.4))
    m.box("trigger", (-0.15, -0.9, -1.6), (0.15, -0.3, -1.3), "dark_steel")
    add_left_arm(m)
    return m


def ak47():
    m = gun_base("ak47", None, (0, -1.9, 1.0), (0, -0.9, -9.5), (0, 3.25, -5.8), (0, 1.35, -17.9))
    b = "body"
    m.box(b, (-0.9, -0.4, -6.0), (0.9, 2.0, 2.5), "dark_steel")
    m.box(b, (-0.85, 2.0, -4.5), (0.85, 2.5, 2.5), "dark_steel")
    m.box(b, (-0.6, 2.0, -6.6), (0.6, 2.9, -5.2), "dark_steel")
    notch_sight(m, b, 0.5, 2.9, 3.1, 3.35, -6.2, -5.4, "dark_steel")
    m.box(b, (-1.15, 0.0, -12.5), (1.15, 1.9, -6.0), "wood")
    m.box(b, (-0.55, 2.0, -12.5), (0.55, 2.8, -6.6), "dark_steel")
    m.box(b, (-0.75, 2.05, -11.5), (0.75, 3.0, -6.6), "wood")
    m.box(b, (-0.35, 1.0, -17.0), (0.35, 1.7, -12.5), "steel")
    m.box(b, (-0.5, 1.0, -13.6), (0.5, 2.8, -12.5), "dark_steel")
    m.box(b, (-0.3, 1.0, -16.5), (0.3, 3.22, -15.8), "dark_steel")
    m.box(b, (-0.5, 2.6, -16.4), (-0.3, 3.3, -15.9), "dark_steel")
    m.box(b, (0.3, 2.6, -16.4), (0.5, 3.3, -15.9), "dark_steel")
    m.box(b, (-0.45, 0.9, -17.8), (0.45, 1.8, -17.0), "dark_steel")
    m.box(b, (-0.75, -0.6, 2.5), (0.75, 1.8, 5.0), "wood")
    m.box(b, (-0.8, -2.2, 5.0), (0.8, 1.6, 11.0), "wood", rot=(-5, 0, 0), pivot=(0, 1.5, 2.5))
    m.box(b, (-0.85, -2.3, 10.8), (0.85, 1.7, 11.3), "steel", rot=(-5, 0, 0), pivot=(0, 1.5, 2.5))
    m.box(b, (-0.7, -3.8, 0.2), (0.7, 0.0, 1.8), "dark_wood", rot=(-18, 0, 0), pivot=(0, -0.3, 1.0))
    m.box(b, (-0.3, -1.0, -2.3), (0.3, -0.7, 0.3), "dark_steel")
    m.bone("bolt", "root", (0.9, 1.5, -1.5))
    m.box("bolt", (0.9, 1.3, -1.8), (1.8, 1.7, -1.2), "steel")
    m.box("bolt", (0.9, 1.1, -1.6), (0.95, 1.9, 2.0), "steel")
    m.bone("magazine", "root", (0, -0.4, -3.5))
    m.arc("magazine", (0, -0.4, -3.4), 2.6, [10, 20, 30], 1.4, 2.4, "rust")
    m.bone("trigger", "root", (0, -0.3, -1.0))
    m.box("trigger", (-0.15, -0.9, -1.2), (0.15, -0.3, -0.9), "dark_steel")
    add_left_arm(m)
    return m


def m249():
    m = gun_base("m249", None, (0, -1.9, 0.4), (0, -1.6, -8.5), (0, 3.75, 2.0), (0, 1.0, -21.9),
                 left_rot=(30, -20, 0))
    b = "body"
    m.box(b, (-1.1, -0.5, -5.0), (1.1, 2.6, 3.0), "gunmetal")
    m.box(b, (-0.8, -0.6, 3.0), (0.8, 2.4, 6.0), "polymer")
    m.box(b, (-0.9, -1.4, 6.0), (0.9, 2.5, 11.0), "polymer")
    m.box(b, (-0.95, -1.5, 10.8), (0.95, 2.6, 11.3), "rubber")
    m.box(b, (-0.7, -3.8, -0.4), (0.7, 0.0, 1.2), "polymer", rot=(-20, 0, 0), pivot=(0, -0.3, 0.4))
    m.box(b, (-0.3, -1.1, -2.4), (0.3, -0.8, 0.0), "polymer")
    m.box(b, (-1.2, -0.3, -11.0), (1.2, 2.0, -5.0), "polymer")
    m.box(b, (-0.8, 2.0, -12.0), (0.8, 2.5, -5.0), "dark_steel")
    m.box(b, (-0.4, 0.6, -20.5), (0.4, 1.4, -11.0), "dark_steel")
    m.box(b, (-0.4, -0.3, -15.0), (0.4, 0.4, -11.0), "dark_steel")
    m.box(b, (-0.3, 2.5, -10.5), (0.3, 3.5, -9.5), "polymer")
    m.box(b, (-0.3, 3.2, -10.5), (0.3, 3.5, -6.5), "polymer")
    m.box(b, (-0.25, 1.4, -19.6), (0.25, 3.72, -19.0), "polymer")
    m.box(b, (-0.5, 0.4, -19.8), (0.5, 1.6, -18.8), "polymer")
    m.box(b, (-0.5, 0.5, -21.8), (0.5, 1.5, -20.5), "polymer")
    m.box(b, (-0.9, -0.6, -20.3), (0.9, 0.6, -19.8), "polymer")
    m.box(b, (-0.9, -0.6, -19.8), (-0.5, -0.2, -13.0), "polymer")
    m.box(b, (0.5, -0.6, -19.8), (0.9, -0.2, -13.0), "polymer")
    notch_sight(m, b, 0.5, 2.6, 3.55, 4.0, 1.5, 2.4, "polymer")
    m.bone("cover", "root", (0, 3.2, 1.5))
    m.box("cover", (-1.1, 2.6, -4.5), (1.1, 3.2, 1.5), "gunmetal")
    m.box("cover", (-0.5, 3.2, -4.3), (0.5, 3.5, 1.3), "polymer")
    m.bone("bolt", "root", (1.1, 1.4, -2.0))
    m.box("bolt", (1.1, 1.2, -2.5), (1.9, 1.6, -1.8), "steel")
    m.bone("magazine", "root", (0, -0.5, -3.0))
    m.box("magazine", (-2.4, -5.0, -5.0), (0.8, -0.5, -1.4), "olive")
    m.box("magazine", (-2.5, -4.0, -4.2), (-2.4, -2.5, -2.2), "tan")
    m.box("magazine", (-1.6, -0.6, -4.0), (-1.1, 2.4, -2.2), "brass")
    m.bone("trigger", "root", (0, -0.3, -1.2))
    m.box("trigger", (-0.15, -1.0, -1.4), (0.15, -0.3, -1.1), "dark_steel")
    add_left_arm(m)
    return m


def remington870():
    m = gun_base("remington870", None, (0, -0.6, 3.2), (0, -1.0, -10.5), (0, 2.7, 1.0), (0, 1.8, -21.1),
                 right_rot=(15, 10, 0), left_rot=(28, -18, 0), left_parent="pump")
    b = "body"
    m.box(b, (-0.9, -0.2, -4.0), (0.9, 2.4, 2.0), "gunmetal")
    m.box(b, (-0.5, 1.3, -21.0), (0.5, 2.3, -4.0), "dark_steel")
    m.box(b, (-0.25, 2.3, -21.0), (0.25, 2.5, -4.0), "dark_steel")
    m.box(b, (-0.15, 2.5, -20.8), (0.15, 2.8, -20.5), "brass")
    m.box(b, (-0.45, 0.2, -17.5), (0.45, 1.2, -4.0), "dark_steel")
    m.box(b, (-0.5, 0.15, -18.2), (0.5, 1.25, -17.5), "dark_steel")
    m.box(b, (-0.55, 0.15, -17.7), (0.55, 2.35, -17.2), "dark_steel")
    m.box(b, (-0.75, -0.8, 2.0), (0.75, 1.9, 4.5), "wood")
    m.box(b, (-0.85, -2.6, 4.5), (0.85, 1.6, 12.0), "wood", rot=(-4, 0, 0), pivot=(0, 1.6, 4.5))
    m.box(b, (-0.9, -2.7, 11.8), (0.9, 1.7, 12.4), "rubber", rot=(-4, 0, 0), pivot=(0, 1.6, 4.5))
    m.box(b, (-0.3, -1.2, -1.0), (0.3, -0.9, 1.5), "gunmetal")
    m.box(b, (-0.3, -1.2, -1.2), (0.3, -0.2, -0.9), "gunmetal")
    m.box(b, (-0.6, -0.25, -3.5), (0.6, -0.2, -1.0), "polymer")
    m.box(b, (0.9, 1.0, -3.0), (0.92, 1.9, -0.8), "polymer")
    m.bone("trigger", "root", (0, -0.2, 0.3))
    m.box("trigger", (-0.15, -0.9, 0.1), (0.15, -0.2, 0.4), "dark_steel")
    m.bone("pump", "root", (0, 0.6, -11))
    m.box("pump", (-1.1, -0.6, -14.0), (1.1, 1.4, -7.0), "wood")
    for i in range(5):
        m.box("pump", (-1.12, -0.3, -13.4 + i * 1.3), (1.12, 1.1, -13.1 + i * 1.3), "dark_wood")
    m.box("pump", (-0.35, 0.3, -7.0), (-0.2, 0.6, -3.5), "dark_steel")
    m.box("pump", (0.2, 0.3, -7.0), (0.35, 0.6, -3.5), "dark_steel")
    add_left_arm(m)
    return m


def kar98k():
    m = gun_base("kar98k", None, (0, -0.4, 2.6), (0, -1.0, -12.0), (0, 2.92, -5.5), (0, 1.75, -24.1),
                 right_rot=(15, 10, 0), left_rot=(28, -18, 0))
    b = "body"
    m.box(b, (-0.85, -2.8, 4.0), (0.85, 1.4, 12.0), "wood", rot=(-5, 0, 0), pivot=(0, 1.4, 4.0))
    m.box(b, (-0.9, -2.9, 11.8), (0.9, 1.5, 12.3), "steel", rot=(-5, 0, 0), pivot=(0, 1.4, 4.0))
    m.box(b, (-0.7, -1.2, 1.0), (0.7, 1.4, 4.0), "wood")
    m.box(b, (-0.7, -2.0, 0.6), (0.7, -0.6, 2.2), "wood", rot=(-25, 0, 0), pivot=(0, -0.6, 1.4))
    m.box(b, (-1.0, -0.6, -17.0), (1.0, 1.6, 1.0), "wood")
    m.box(b, (-0.7, 1.6, -14.0), (0.7, 2.3, -6.0), "wood")
    m.box(b, (-0.75, 1.0, -6.0), (0.75, 2.5, 1.0), "dark_steel")
    m.box(b, (-0.35, 1.4, -24.0), (0.35, 2.1, -6.0), "dark_steel")
    m.box(b, (-1.05, -0.65, -17.3), (1.05, 2.4, -16.7), "steel")
    m.box(b, (-1.05, -0.65, -11.5), (1.05, 2.4, -11.0), "steel")
    m.box(b, (-0.4, 2.1, -23.8), (-0.25, 3.0, -23.0), "dark_steel")
    m.box(b, (0.25, 2.1, -23.8), (0.4, 3.0, -23.0), "dark_steel")
    m.box(b, (-0.1, 2.1, -23.6), (0.1, 2.9, -23.3), "steel")
    notch_sight(m, b, 0.55, 2.3, 2.75, 3.05, -6.6, -4.6, "dark_steel")
    m.box(b, (-0.3, -1.0, -2.5), (0.3, -0.7, 0.3), "steel")
    m.box(b, (-0.6, -0.8, -4.5), (0.6, -0.6, -1.5), "steel")
    m.bone("trigger", "root", (0, -0.3, -1.0))
    m.box("trigger", (-0.15, -0.9, -1.2), (0.15, -0.3, -0.9), "steel")
    m.bone("bolt", "root", (0, 2.5, 0))
    m.box("bolt", (-0.45, 2.2, -4.0), (0.45, 2.8, 1.2), "steel")
    m.box("bolt", (0.45, 2.2, 0.2), (2.2, 2.6, 0.6), "steel")
    m.box("bolt", (2.0, 1.4, 0.1), (2.7, 2.3, 0.8), "steel")
    m.box("bolt", (-0.35, 2.1, 1.2), (0.35, 2.7, 2.2), "steel")
    add_left_arm(m)
    return m


def awp():
    m = gun_base("awp", None, (0, -1.6, 1.8), (0, -1.6, -10.0), (0, 4.3, 5.0), (0, 1.25, -29.1),
                 right_rot=(18, 8, 0), left_rot=(28, -18, 0))
    b = "body"
    m.box(b, (-1.1, -0.4, -6.0), (1.1, 2.2, 2.0), "olive")
    m.box(b, (-1.1, -0.8, -14.0), (1.1, 1.8, -6.0), "olive")
    m.box(b, (-0.9, 0.8, 2.0), (0.9, 2.4, 11.0), "olive")
    m.box(b, (-0.9, -2.8, 6.0), (0.9, -0.8, 11.0), "olive")
    m.box(b, (-0.7, -3.6, 1.0), (0.7, 0.0, 2.6), "olive", rot=(-15, 0, 0), pivot=(0, -0.3, 1.8))
    m.box(b, (-0.9, -3.6, 2.6), (0.9, -2.8, 6.0), "olive")
    m.box(b, (-0.8, 2.4, 4.0), (0.8, 3.0, 9.0), "olive")
    m.box(b, (-1.0, -2.9, 10.9), (1.0, 3.0, 11.5), "rubber")
    m.box(b, (-0.6, 2.2, -5.5), (0.6, 2.7, 1.5), "polymer")
    m.box(b, (-0.45, 0.8, -27.0), (0.45, 1.7, -14.0), "polymer")
    m.box(b, (-0.7, 0.6, -29.0), (0.7, 1.9, -27.0), "polymer")
    m.box(b, (-0.71, 1.0, -28.6), (0.71, 1.5, -28.0), "dark_steel")
    m.box(b, (-0.9, -1.2, -14.0), (0.9, -0.8, -12.5), "polymer")
    m.box(b, (-0.3, -1.0, -2.0), (0.3, -0.7, 0.6), "polymer")
    m.bone("trigger", "root", (0, -0.3, -0.6))
    m.box("trigger", (-0.15, -0.9, -0.8), (0.15, -0.3, -0.5), "steel")
    m.bone("scope", "root", (0, 4.3, 0))
    s = "scope"
    m.box(s, (-0.7, 2.7, -4.5), (0.7, 3.6, -3.8), "polymer")
    m.box(s, (-0.7, 2.7, 0.0), (0.7, 3.6, 0.7), "polymer")
    m.octa(s, (0, 4.3), 1.6, -6.0, 2.5, "polymer")
    m.octa(s, (0, 4.3), 2.6, -9.5, -6.0, "polymer")
    m.octa(s, (0, 4.3), 2.2, 2.5, 5.0, "polymer")
    m.box(s, (-0.35, 5.0, -2.6), (0.35, 5.8, -1.6), "polymer")
    m.box(s, (0.7, 3.95, -2.6), (1.5, 4.65, -1.6), "polymer")
    m.box(s, (-0.9, 3.4, -9.56), (0.9, 5.2, -9.5), "lens")
    m.box(s, (-0.7, 3.6, 5.0), (0.7, 5.0, 5.06), "lens")
    m.bone("bolt", "root", (0, 2.2, 0))
    m.box("bolt", (-0.5, 1.8, -1.0), (0.5, 2.4, 2.4), "steel")
    m.box("bolt", (0.5, 1.8, 1.4), (2.2, 2.2, 1.8), "polymer")
    m.box("bolt", (1.9, 1.2, 1.2), (2.8, 2.2, 2.0), "polymer")
    m.bone("magazine", "root", (0, -0.4, -3.0))
    m.box("magazine", (-0.8, -2.4, -4.6), (0.8, -0.4, -1.4), "polymer")
    add_left_arm(m)
    return m


# --------------------------------------------------------------------------------------------
# Melee (blade points +Y, hand at the origin)
# --------------------------------------------------------------------------------------------
def melee_base(name, left_hand=None):
    m = Model(name)
    m.bone("root")
    m.bone("body", "root")
    right_rot, left_rot = ARM_ROT.get(name, ((60, 8, 0), (60, -10, 0)))
    m.bone("right_arm", "root", (0, 0, 0), right_rot)
    if left_hand is not None:
        m.bone("left_arm", "root", left_hand, left_rot or (60, -10, 0))
    return m


def combat_knife():
    m = melee_base("combat_knife")
    b = "body"
    m.box(b, (-0.6, -2.2, -0.6), (0.6, 2.0, 0.6), "rubber")
    m.box(b, (-0.7, -2.6, -0.7), (0.7, -2.2, 0.7), "dark_steel")
    m.box(b, (-0.7, 2.0, -1.3), (0.7, 2.4, 1.3), "dark_steel")
    m.box(b, (-0.2, 2.4, -0.9), (0.2, 8.0, 0.8), "blade")
    m.box(b, (-0.21, 5.0, 0.5), (0.21, 8.0, 0.81), "dark_steel")
    m.rot_box(b, (0, 8.4, -0.15), (0.4, 1.3, 1.0), "blade", (-25, 0, 0))
    return m


def machete():
    m = melee_base("machete")
    b = "body"
    m.box(b, (-0.6, -2.8, -0.7), (0.6, 2.2, 0.7), "rubber")
    m.box(b, (-0.6, 2.2, -1.0), (0.6, 2.6, 1.0), "dark_steel")
    m.box(b, (-0.15, 2.6, -1.6), (0.15, 15.0, 0.6), "blade")
    m.box(b, (-0.16, 2.6, -1.75), (0.16, 15.0, -1.55), "chrome")
    m.box(b, (-0.15, 11.0, -2.3), (0.15, 15.5, 0.4), "blade")
    m.box(b, (-0.16, 11.0, -2.45), (0.16, 15.5, -2.25), "chrome")
    return m


def fire_axe():
    m = melee_base("fire_axe", left_hand=(0, -4.5, 0))
    b = "body"
    m.box(b, (-0.6, -7.0, -0.7), (0.6, 20.0, 0.7), "bat_wood")
    m.box(b, (-0.65, -7.0, -0.75), (0.65, 1.5, 0.75), "tape")
    m.box(b, (-0.7, 18.0, -4.5), (0.7, 21.0, 1.5), "red")
    m.box(b, (-0.5, 17.0, -6.0), (0.5, 22.0, -4.5), "blade")
    m.box(b, (-0.5, 18.8, 1.5), (0.5, 20.2, 5.5), "red")
    m.box(b, (-0.3, 19.0, 5.5), (0.3, 19.8, 6.5), "blade")
    return m


def baseball_bat():
    m = melee_base("baseball_bat", left_hand=(0, -3.8, 0))
    b = "body"
    m.box(b, (-0.9, -6.4, -0.9), (0.9, -5.8, 0.9), "bat_wood")
    m.box(b, (-0.5, -5.8, -0.5), (0.5, 4.0, 0.5), "bat_wood")
    m.box(b, (-0.55, -5.8, -0.55), (0.55, 1.0, 0.55), "tape")
    m.box(b, (-0.7, 4.0, -0.7), (0.7, 9.0, 0.7), "bat_wood")
    m.box(b, (-0.9, 9.0, -0.9), (0.9, 14.0, 0.9), "bat_wood")
    m.box(b, (-1.1, 14.0, -1.1), (1.1, 22.0, 1.1), "bat_wood")
    m.box(b, (-1.0, 22.0, -1.0), (1.0, 22.4, 1.0), "bat_wood")
    nails = [(16.0, 0), (17.5, 45), (19.0, 90), (20.5, 135), (15.2, 120), (21.3, 30)]
    for y, a in nails:
        m.rot_box(b, (0, y, 0), (0.18, 0.18, 3.6), "steel", (0, a, 0))
    return m


# --------------------------------------------------------------------------------------------
# Animations (editor space values: rotation in degrees, position in pixels)
# --------------------------------------------------------------------------------------------
class Anim:
    def __init__(self, name, length, loop=False):
        self.name = name
        self.length = length
        self.loop = loop
        self.bones = {}
        self.sounds = []

    def sound(self, t, effect):
        self.sounds.append((t, effect if ":" in effect else "zcombat:" + effect))
        return self

    def key(self, bone, channel, t, value, lerp=None):
        ch = self.bones.setdefault(bone, {}).setdefault(channel, {})
        ch[t] = (list(value), lerp)
        return self

    def track(self, bone, channel, frames, lerp=None):
        for t, v in frames:
            self.key(bone, channel, t, v, lerp)
        return self

    def to_bedrock(self):
        bones = {}
        for bone, chans in self.bones.items():
            out = {}
            for ch, frames in chans.items():
                kf = {}
                for t in sorted(frames):
                    v, lerp = frames[t]
                    if ch == "rotation":
                        v = [-v[0], -v[1], v[2]]
                    elif ch == "position":
                        v = [-v[0], v[1], v[2]]
                    v = [r4(x) + 0 for x in v]
                    key = fmt_time(t)
                    if lerp:
                        kf[key] = {"post": v, "lerp_mode": lerp}
                    else:
                        kf[key] = v
                out[ch] = kf
            bones[bone] = out
        a = {"animation_length": r4(self.length), "bones": bones}
        if self.sounds:
            a["sound_effects"] = {fmt_time(t): {"effect": e} for t, e in sorted(self.sounds)}
        if self.loop:
            a["loop"] = True
        return a


def fmt_time(t):
    return ("%.4f" % t).rstrip("0").rstrip(".") if t else "0.0"


Z = (0, 0, 0)
CR = "catmullrom"


def a_draw(length=0.6):
    a = Anim("draw", length)
    a.track("root", "rotation", [(0, (-40, 20, -25)), (length * 0.6, (3, -2, 2)), (length, Z)], CR)
    a.track("root", "position", [(0, (2, -12, 4)), (length * 0.6, (0, 0.4, 0)), (length, Z)], CR)
    a.sound(0.0, "draw_gun")
    return a


def a_inspect(length=3.2):
    a = Anim("inspect", length)
    a.track("root", "rotation", [(0, Z), (0.5, (8, 35, -30)), (1.4, (10, 38, -28)), (1.9, (-12, -28, 38)),
                                 (2.7, (-14, -30, 40)), (length, Z)], CR)
    a.track("root", "position", [(0, Z), (0.5, (-2, 2, -1)), (1.4, (-2, 2.2, -1)), (1.9, (2, 1, 0)),
                                 (2.7, (2, 1.2, 0)), (length, Z)], CR)
    return a


def a_slide_fire():
    a = Anim("fire", 0.15)
    a.track("slide", "position", [(0, Z), (0.03, (0, 0, 2.0)), (0.13, Z)])
    a.track("trigger", "rotation", [(0, (15, 0, 0)), (0.1, Z)])
    return a


def a_bolt_fire(bolt_travel=1.5):
    a = Anim("fire", 0.1)
    a.track("bolt", "position", [(0, Z), (0.025, (0, 0, bolt_travel)), (0.08, Z)])
    a.track("trigger", "rotation", [(0, (15, 0, 0)), (0.08, Z)])
    return a


def a_mag_reload(length, left_to_mag, root_rot=(8, -12, 22), slide=None, bolt=None, mag_drop=14):
    """Generic magazine reload. left_to_mag: left hand offset (px) that reaches the magazine well."""
    L = length
    lx, ly, lz = left_to_mag
    a = Anim("reload", L)
    a.track("root", "rotation", [(0, Z), (0.12 * L, root_rot), (0.85 * L, root_rot), (L, Z)], CR)
    a.track("root", "position", [(0, Z), (0.12 * L, (0, 1, 0)), (0.85 * L, (0, 1, 0)), (L, Z)], CR)
    a.track("magazine", "position", [(0, Z), (0.15 * L, Z), (0.3 * L, (0, -mag_drop, 0)),
                                     (0.48 * L, (0, -mag_drop, 0)), (0.6 * L, (0, -3.5, 0)),
                                     (0.68 * L, Z), (L, Z)])
    a.track("left_arm", "position", [(0, Z), (0.14 * L, (lx, ly, lz)), (0.28 * L, (lx, ly - mag_drop, lz + 3)),
                                     (0.45 * L, (lx, ly - mag_drop, lz + 3)), (0.6 * L, (lx, ly - 3.5, lz)),
                                     (0.68 * L, (lx, ly, lz)), (0.74 * L, (lx, ly + 0.8, lz)), (0.8 * L, (lx, ly, lz)),
                                     (0.95 * L, Z)], CR)
    a.sound(0.22 * L, "mag_out").sound(0.66 * L, "mag_in")
    if slide:
        a.sound(0.84 * L, "slide_release")
        a.track("slide", "position", [(0, Z), (0.82 * L, Z), (0.85 * L, (0, 0, 2.0)), (0.88 * L, Z)])
    if bolt:
        a.sound(0.85 * L, "bolt_back").sound(0.89 * L, "bolt_forward")
        a.track("bolt", "position", [(0, Z), (0.82 * L, Z), (0.86 * L, (0, 0, bolt)), (0.9 * L, Z)])
    return a


def a_m249_reload(length=5.7):
    L = length
    a = Anim("reload", L)
    rr = (6, -15, 18)
    a.track("root", "rotation", [(0, Z), (0.08 * L, rr), (0.9 * L, rr), (L, Z)], CR)
    a.track("cover", "rotation", [(0, Z), (0.12 * L, Z), (0.2 * L, (75, 0, 0)), (0.75 * L, (75, 0, 0)), (0.82 * L, Z)], CR)
    a.track("magazine", "position", [(0, Z), (0.25 * L, Z), (0.38 * L, (0, -16, 0)), (0.5 * L, (0, -16, 0)),
                                     (0.62 * L, Z)])
    left = [(0, Z), (0.1 * L, (0, 4, 8)), (0.18 * L, (0, 7, 9)), (0.24 * L, (0, -2, 5)), (0.38 * L, (-1, -16, 6)),
            (0.5 * L, (-1, -16, 6)), (0.62 * L, (-1, -3, 5)), (0.7 * L, (0, 4, 8)), (0.76 * L, (0, 7, 9)),
            (0.82 * L, (0, 4, 9)), (0.95 * L, Z)]
    a.track("left_arm", "position", left, CR)
    a.track("bolt", "position", [(0, Z), (0.86 * L, Z), (0.89 * L, (0, 0, 3)), (0.92 * L, Z)])
    a.sound(0.16 * L, "belt_open").sound(0.33 * L, "mag_out").sound(0.6 * L, "mag_in").sound(0.8 * L, "belt_open")
    a.sound(0.88 * L, "bolt_back").sound(0.91 * L, "bolt_forward")
    return a


def a_revolver_fire():
    a = Anim("fire", 0.2)
    a.track("hammer", "rotation", [(0, (35, 0, 0)), (0.03, Z)])
    a.track("cylinder", "rotation", [(0, Z), (0.12, (0, 0, 45))])
    a.track("trigger", "rotation", [(0, (20, 0, 0)), (0.12, Z)])
    return a


def a_revolver_reload(length=3.5):
    L = length
    a = Anim("reload", L)
    rr = (35, -10, 30)
    a.track("root", "rotation", [(0, Z), (0.12 * L, rr), (0.85 * L, rr), (L, Z)], CR)
    a.track("root", "position", [(0, Z), (0.12 * L, (0, 2, -1)), (0.85 * L, (0, 2, -1)), (L, Z)], CR)
    a.track("cylinder", "position", [(0, Z), (0.12 * L, Z), (0.2 * L, (-2.6, -0.6, 0)), (0.78 * L, (-2.6, -0.6, 0)),
                                     (0.85 * L, Z)])
    a.track("cylinder", "rotation", [(0, Z), (0.2 * L, (0, 0, -20)), (0.7 * L, (0, 0, -20)), (0.78 * L, (0, 0, -90)),
                                     (0.85 * L, Z)])
    a.track("left_arm", "position", [(0, Z), (0.18 * L, (-1, 3, 0)), (0.3 * L, (-1, 3.4, 1)), (0.4 * L, (-1, -10, 4)),
                                     (0.55 * L, (-1, -10, 4)), (0.68 * L, (-1.5, 2, 3)), (0.72 * L, (-1.5, 2.2, 2)),
                                     (0.8 * L, (-1, 3, 0)), (0.95 * L, Z)], CR)
    a.sound(0.16 * L, "cylinder_open").sound(0.62 * L, "shell_insert").sound(0.83 * L, "cylinder_close")
    return a


def a_pump_cycle(length=0.55):
    a = Anim("cycle", length)
    a.track("pump", "position", [(0, Z), (0.35 * length, (0, 0, 4.0)), (0.7 * length, Z)])
    a.track("root", "rotation", [(0, Z), (0.3 * length, (4, 0, -6)), (length, Z)], CR)
    a.sound(0.0, "pump_back").sound(0.4 * length, "pump_forward")
    return a


def a_tube_reload(tilt=(-8, 0, -35), port=(0, 0.8, 8.0), arm="left_arm"):
    px, py, pz = port
    start = Anim("reload_start", 0.4)
    start.track("root", "rotation", [(0, Z), (0.4, tilt)], CR)
    start.track("root", "position", [(0, Z), (0.4, (0, 1.5, -1))], CR)
    insert = Anim("reload_insert", 0.5)
    insert.track("root", "rotation", [(0, tilt), (0.5, tilt)])
    insert.track("root", "position", [(0, (0, 1.5, -1)), (0.5, (0, 1.5, -1))])
    insert.track(arm, "position", [(0, Z), (0.15, (px, py - 6, pz - 3)), (0.28, (px, py - 1.5, pz)),
                                   (0.34, (px, py, pz - 0.8)), (0.5, Z)], CR)
    insert.sound(0.3, "shell_insert")
    end = Anim("reload_end", 0.4)
    if arm == "left_arm" and port == (0, 0.8, 8.0):
        end.track("pump", "position", [(0, Z), (0.15, (0, 0, 4.0)), (0.3, Z)])
        end.sound(0.02, "pump_back").sound(0.2, "pump_forward")
    end.track("root", "rotation", [(0, tilt), (0.4, Z)], CR)
    end.track("root", "position", [(0, (0, 1.5, -1)), (0.4, Z)], CR)
    return [start, insert, end]


def a_bolt_cycle(length, knob_rel, hand, travel=4.5, up_deg=70):
    """Bolt action: right hand leaves the grip, lifts the bolt, pulls it back and returns."""
    L = length
    kx, ky, kz = knob_rel  # knob position relative to bolt pivot (editor space px)
    hx, hy, hz = hand
    r = math.radians(up_deg)
    ux, uy = kx * math.cos(r) - ky * math.sin(r), kx * math.sin(r) + ky * math.cos(r)
    pivot_y = 0  # knob_rel already relative
    d_closed = (kx - hx, ky - hy, kz - hz)
    d_open = (ux - hx, uy - hy, kz - hz)
    d_back = (ux - hx, uy - hy, kz - hz + travel)
    a = Anim("cycle", L)
    a.track("bolt", "rotation", [(0, Z), (0.14 * L, Z), (0.25 * L, (0, 0, up_deg)), (0.78 * L, (0, 0, up_deg)),
                                 (0.88 * L, Z)])
    a.track("bolt", "position", [(0, Z), (0.28 * L, Z), (0.45 * L, (0, 0, travel)), (0.55 * L, (0, 0, travel)),
                                 (0.72 * L, Z)])
    a.track("right_arm", "position", [(0, Z), (0.14 * L, d_closed), (0.25 * L, d_open), (0.28 * L, d_open),
                                      (0.45 * L, d_back), (0.55 * L, d_back), (0.72 * L, d_open), (0.78 * L, d_open),
                                      (0.88 * L, d_closed), (L, Z)])
    a.track("root", "rotation", [(0, Z), (0.25 * L, (3, -4, -12)), (0.75 * L, (3, -4, -12)), (L, Z)], CR)
    a.sound(0.3 * L, "bolt_back").sound(0.62 * L, "bolt_forward")
    return a


def a_bolt_tube_reload(knob_rel, hand, travel=4.5, up_deg=70, tilt=(-6, 0, -25), port=(0, 4.5, 10.0)):
    anims = a_tube_reload(tilt, port)
    start, insert, end = anims
    start.track("bolt", "rotation", [(0, Z), (0.15, (0, 0, up_deg)), (0.4, (0, 0, up_deg))])
    start.track("bolt", "position", [(0, Z), (0.15, Z), (0.35, (0, 0, travel)), (0.4, (0, 0, travel))])
    insert.track("bolt", "rotation", [(0, (0, 0, up_deg)), (0.5, (0, 0, up_deg))])
    insert.track("bolt", "position", [(0, (0, 0, travel)), (0.5, (0, 0, travel))])
    end.track("bolt", "rotation", [(0, (0, 0, up_deg)), (0.2, (0, 0, up_deg)), (0.32, Z)])
    end.track("bolt", "position", [(0, (0, 0, travel)), (0.18, Z)])
    start.sound(0.1, "bolt_back")
    end.sound(0.1, "bolt_forward")
    return anims


# Root keyframes of the melee swings, solved in screen space with tools/viewmodel_fit.py: the hand and blade follow
# the slash as seen from the eye (wind-up at the right edge, a sweep across the screen, follow-through off the other
# edge, recovery from below), while the forearms keep pointing back to the shoulders. Each entry is (position, rotation)
# for: wind-up, three strike keys, follow-through, recovery.
SWING_KEYS = {
    "combat_knife": {
        "swing": [
            ((3.9, 7.4, 1.7), (22.3, -4.1, -19.7)),
            ((0.8, 5.8, 0.9), (14.4, -41.8, 28.0)),
            ((-9.1, 0.4, 0.3), (5.3, -64.6, 103.0)),
            ((-14.8, -5.0, 1.7), (13.0, -69.1, 110.4)),
            ((-16.0, -8.6, 3.2), (24.1, -71.9, 110.4)),
            ((1.8, -7.0, 0.2), (-20.0, -24.1, 57.4)),
        ],
        "swing_alt": [
            ((-13.7, -1.3, 3.2), (31.0, -12.7, 53.3)),
            ((-11.6, 0.3, 1.4), (10.3, 14.8, 24.4)),
            ((-2.4, 3.8, -0.4), (-8.1, 19.1, -35.6)),
            ((5.3, 4.2, -0.2), (-4.9, 14.5, -57.6)),
            ((9.8, 3.1, 0.4), (0.5, 11.1, -69.5)),
            ((4.6, -6.0, -0.1), (-27.3, -13.3, -24.7)),
        ],
    },
    "machete": {
        "swing": [
            ((5.1, 8.5, 1.1), (13.2, -18.7, -27.5)),
            ((0.8, 6.7, 0.4), (2.7, -47.7, 23.0)),
            ((-11.3, 1.9, 0.4), (60.4, -103.4, 47.0)),
            ((-18.4, -4.0, 1.8), (68.7, -96.2, 51.1)),
            ((-20.1, -8.0, 3.6), (73.3, -89.4, 55.9)),
            ((0.2, -6.8, 3.0), (-22.9, -30.1, 36.7)),
        ],
        "swing_alt": [
            ((-16.7, 0.2, 3.0), (22.7, -21.3, 46.5)),
            ((-13.8, 1.8, 0.7), (-0.4, -1.0, 21.1)),
            ((-2.0, 4.8, -1.7), (-17.0, -0.8, -40.1)),
            ((7.4, 4.5, -1.1), (-10.5, -5.9, -62.1)),
            ((12.5, 2.8, -0.1), (-3.3, -9.5, -74.6)),
            ((4.4, -7.2, 1.2), (-42.5, -23.3, -37.7)),
        ],
    },
    "fire_axe": {  # overhead chop
        "swing": [
            ((-0.4, 12.0, 2.8), (2.3, -9.1, -13.0)),
            ((-3.7, 10.3, 0.8), (-9.4, -11.8, 0.0)),
            ((-4.6, 0.4, -4.4), (-33.3, -11.7, 10.5)),
            ((-3.4, -6.3, -3.8), (-42.5, -13.5, 5.8)),
            ((-2.0, -16.0, -4.0), (-110.0, -14.0, 4.0)),  # head buried below the screen
            ((8.9, -6.6, -0.9), (-34.0, -35.2, -24.0)),
        ],
    },
    "baseball_bat": {  # two-handed horizontal swing
        "swing": [
            ((4.0, 9.4, 5.1), (5.2, -7.8, -28.1)),
            ((1.4, 7.5, 1.7), (-12.1, -21.7, -0.8)),
            ((-8.7, 2.0, -1.2), (-21.5, -20.1, 39.9)),
            ((-22.6, -7.8, 0.5), (-12.3, -38.9, 110.9)),
            ((-25.0, -12.0, 3.6), (0.5, -46.4, 111.8)),
            ((2.2, -5.5, 0.8), (-37.7, -32.4, 7.2)),
        ],
    },
}

# Camera moves that accompany a swing (editor axes: +X lifts the view, +Y turns it left, +Z rolls it left), for the
# same keys as SWING_KEYS. The view leans back with the wind-up, follows the blade across and dips on impact.
SWING_CAMERA = {
    "slash": [(1.0, -2.0, -2.5), (0.6, -1.0, -1.0), (-0.8, 2.2, 3.5), (-0.6, 3.0, 3.5), (-0.3, 2.6, 2.4), (0.2, 0.8, 0.6)],
    "chop": [(3.0, -0.8, -2.0), (2.0, -0.3, -1.0), (-3.5, 0.6, 1.4), (-4.0, 0.8, 1.6), (-2.6, 0.6, 1.0), (-0.4, 0.2, 0.2)],
}


def swing_anim(name, keys, camera, cam_scale, windup, swing, recovery, dip=True):
    """Melee swing: idle, wind-up, strike (the server hits at the start of the strike), follow-through, recovery."""
    w, s, r = windup / 20.0, swing / 20.0, recovery / 20.0
    L = w + s + r
    times = [w * 0.85, w + s * 0.2, w + s * 0.55, w + s * 0.9, w + s + r * 0.2, w + s + r * 0.6]
    a = Anim(name, L)
    a.key("root", "position", 0, Z, CR).key("root", "rotation", 0, Z, CR)
    a.key("camera", "rotation", 0, Z, CR)
    for t, (pos, rot), cam in zip(times, keys, camera):
        a.key("root", "position", t, pos, CR).key("root", "rotation", t, rot, CR)
        a.key("camera", "rotation", t, tuple(v * cam_scale for v in cam), CR)
    if dip:
        # Drop the follow-through pose below the screen before recovering, so the blade does not cut back across.
        pos, rot = keys[4]
        a.key("root", "position", w + s + r * 0.38, (pos[0] * 0.7, pos[1] - 14, pos[2]), CR)
        a.key("root", "rotation", w + s + r * 0.38, rot, CR)
    a.key("root", "position", L, Z, CR).key("root", "rotation", L, Z, CR)
    a.key("camera", "rotation", L, Z, CR)
    return a


def mirror_camera(cam):
    return [(x, -y, -z) for x, y, z in cam]


def melee_anims(name, windup, swing, recovery, cam_scale, chop=False):
    keys = SWING_KEYS[name]
    cam = SWING_CAMERA["chop" if chop else "slash"]
    anims = [swing_anim("swing", keys["swing"], cam, cam_scale, windup, swing, recovery, dip=not chop)]
    if "swing_alt" in keys:  # backhand, alternates with the forehand
        anims.append(swing_anim("swing_alt", keys["swing_alt"], mirror_camera(cam), cam_scale, windup, swing, recovery))
    shove = Anim("shove", 0.5)
    shove.track("root", "rotation", [(0, Z), (0.12, (-20, 10, -10)), (0.5, Z)], CR)
    shove.track("root", "position", [(0, Z), (0.12, (-2, 0, -7)), (0.5, Z)], CR)
    draw = a_draw(0.5)
    draw.sounds = [(0.0, "zcombat:draw_blade")]
    return [draw, a_inspect(2.6), shove] + anims


def gun_shove():
    shove = Anim("shove", 0.5)
    shove.track("root", "rotation", [(0, Z), (0.12, (-15, 25, -20)), (0.5, Z)], CR)
    shove.track("root", "position", [(0, Z), (0.12, (-4, 0, -6)), (0.5, Z)], CR)
    return shove


def write_anims(model_name, anims):
    data = {"format_version": "1.8.0", "animations": {}}
    for a in anims:
        data["animations"][a.name] = a.to_bedrock()
    os.makedirs(ANIM_DIR, exist_ok=True)
    with open(os.path.join(ANIM_DIR, model_name + ".animation.json"), "w") as f:
        json.dump(data, f, indent=1)


def write_model(m):
    os.makedirs(GEO_DIR, exist_ok=True)
    with open(os.path.join(GEO_DIR, m.name + ".geo.json"), "w") as f:
        json.dump(m.to_bedrock(), f, indent=1)


def main():
    gen_palette()
    guns = {
        "glock": (glock, [a_draw(0.45), a_inspect(), a_slide_fire(), gun_shove(),
                          a_mag_reload(2.2, (1.3, -2.2, 1.3), slide=True, mag_drop=12)]),
        "deagle": (deagle, [a_draw(0.6), a_inspect(), a_slide_fire(), gun_shove(),
                            a_mag_reload(2.2, (1.4, -2.6, 1.4), slide=True, mag_drop=12)]),
        "sw29": (sw29, [a_draw(0.6), a_inspect(), a_revolver_fire(), gun_shove(), a_revolver_reload(3.5)]),
        "m4a4": (m4a4, [a_draw(0.7), a_inspect(), a_bolt_fire(0.0), gun_shove(),
                        a_mag_reload(3.1, (0, -6.5, 7.0), bolt=3.0)]),
        "ak47": (ak47, [a_draw(0.7), a_inspect(), a_bolt_fire(2.0), gun_shove(),
                        a_mag_reload(2.5, (0, -6.5, 6.0), bolt=2.5)]),
        "m249": (m249, [a_draw(0.9), a_inspect(), a_bolt_fire(0.0), gun_shove(), a_m249_reload(5.7)]),
        "remington870": (remington870, [a_draw(0.7), a_inspect(), gun_shove(), a_pump_cycle(0.55),
                                        *a_tube_reload()]),
        "kar98k": (kar98k, [a_draw(0.7), a_inspect(), gun_shove(),
                            a_bolt_cycle(1.1, (2.35, -0.65, 0.45), (0, -0.4 - 2.5, 2.6)),
                            *a_bolt_tube_reload((2.35, -0.65, 0.45), (0, -2.9, 2.6), port=(0, 4.0, 11.0))]),
        "awp": (awp, [a_draw(0.8), a_inspect(), gun_shove(),
                      a_bolt_cycle(1.45, (2.35, -0.5, 1.6), (0, -1.6 - 2.2, 1.8)),
                      a_mag_reload(3.6, (0, -1.4, 7.0), mag_drop=10)]),
    }
    melee = {
        # (windup, swing, recovery ticks as in the weapon json, camera strength, overhead chop)
        "combat_knife": (combat_knife, (2, 2, 4, 0.6, False)),
        "machete": (machete, (4, 3, 7, 0.9, False)),
        "fire_axe": (fire_axe, (8, 3, 10, 1.2, True)),
        "baseball_bat": (baseball_bat, (5, 3, 7, 1.3, False)),
    }
    for name, (fn, anims) in guns.items():
        write_model(fn())
        write_anims(name, anims)
    for name, (fn, timing) in melee.items():
        write_model(fn())
        write_anims(name, melee_anims(name, *timing))
    print("generated", len(guns) + len(melee), "models")


if __name__ == "__main__":
    main()
