"""First-person viewmodel solver for the generated weapons.

Mirrors the mod's first-person render chain (FirstPersonRenderer -> BedrockModel -> ArmRenderer) for the default
70 degree FOV at 16:9 and projects model points to the screen (x, y in 0..1 from the top-left, plus depth). It is
used to find poses that look right from the eye instead of guessing angles:

    python3 tools/viewmodel_fit.py report machete glock      # where hands, elbows and the tip land on screen
    python3 tools/viewmodel_fit.py guns [glock ...]          # gun arm rotations + hip height (ARM_ROT in gen_models)
    python3 tools/viewmodel_fit.py melee [machete ...]       # melee hold pose (view block in the weapon json)

Melee attacks do not need it: gen_models.py authors them directly as camera-space poses, and in first person the
melee arms reach back to the shoulders on their own (arm IK), so the arm rotations below only matter for guns.

Requires numpy and scipy. Results are printed; copy them into tools/gen_models.py or the weapon json by hand.
"""
import importlib.util
import json
import math
import os
import sys

import numpy as np
from scipy.optimize import minimize

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location("gen_models", os.path.join(ROOT, "tools", "gen_models.py"))
g = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(g)

TAN = math.tan(math.radians(35))  # half of the 70 degree hand FOV
ASPECT = 16 / 9
GUNS = ["glock", "deagle", "sw29", "m4a4", "ak47", "m249", "remington870", "kar98k", "awp"]
MELEE = ["combat_knife", "machete", "fire_axe", "baseball_bat"]


# ------------------------------------------------------------------------------------------------ projection model
def T(x, y, z):
    m = np.eye(4)
    m[:3, 3] = (x, y, z)
    return m


def R(axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    m = np.eye(4)
    i, j = {"x": (1, 2), "y": (2, 0), "z": (0, 1)}[axis]
    m[i, i] = c
    m[i, j] = -s
    m[j, i] = s
    m[j, j] = c
    return m


def S(s):
    m = np.eye(4)
    m[0, 0] = m[1, 1] = m[2, 2] = s
    return m


def bone_tf(pivot, rot):
    """BedrockModel.applyTransform: translate(pivot) -> Rz -> Ry -> Rx (editor values, pixels and degrees)."""
    px, py, pz = [v / 16 for v in pivot]
    rx, ry, rz = (0, 0, 0) if rot is None else rot
    return T(px, py, pz) @ R("z", rz) @ R("y", ry) @ R("x", rx)


def proj(p):
    x, y, z = p[:3]
    if z > -0.01:
        return None
    return 0.5 + x / (-z * TAN * ASPECT) / 2, 0.5 - y / (-z * TAN) / 2, -z


def weapon_matrix(view):
    hip = view["hip_offset"]
    hr = view.get("hip_rotation", [0, 0, 0])
    return T(*hip) @ R("y", hr[1]) @ R("x", hr[0]) @ R("z", hr[2]) @ S(view["fp_scale"])


def bone_world(model, name, M):
    chain = []
    b = name
    while b:
        chain.insert(0, b)
        b = model.bones[b]["parent"]
    m = M.copy()
    for bn in chain:
        bb = model.bones[bn]
        m = m @ bone_tf(bb["pivot"], bb["rot"])
        if bn != name:
            px, py, pz = bb["pivot"]
            m = m @ T(-px / 16, -py / 16, -pz / 16)
    return m


def arm_points(anchor, right=True):
    """ArmRenderer: anchor * Rx(-90) * T(centre, -10px, 0); the hand is at the bone pivot, the shoulder behind it."""
    A = anchor @ R("x", -90) @ T((1 if right else -1) / 16, -10 / 16, 0)
    xc = -1 if right else 1
    return {n: A @ np.array([xc / 16, y / 16, 0, 1]) for n, y in (("hand", 10), ("wrist", 8), ("elbow", 4), ("shoulder", -2))}


def load_view(name):
    with open(os.path.join(ROOT, "src", "main", "resources", "data", "zcombat", "weapons", name + ".json")) as f:
        return json.load(f)["view"]


def top_y(model):
    return max(c["from"][1] + c["size"][1] for b in model.bones.values() for c in b["cubes"])


def fmt(p):
    return "off-screen/behind" if p is None else f"({p[0]:.2f},{p[1]:.2f}) d={p[2]:.2f}"


def report(name):
    model = getattr(g, name)()
    M = weapon_matrix(load_view(name))
    if "muzzle" in model.bones:
        tip = bone_world(model, "muzzle", M) @ np.array([0, 0, 0, 1])
    else:
        tip = M @ np.array([0, top_y(model) / 16, 0, 1])
    print(name, "tip", fmt(proj(tip)))
    for side in ("right_arm", "left_arm"):
        if side in model.bones:
            pts = arm_points(bone_world(model, side, M), side == "right_arm")
            print("   ", side, {k: fmt(proj(v)) for k, v in pts.items()})


# ------------------------------------------------------------------------------------------------ gun arms
def fit_gun(name):
    """Arm rotations so the forearms run into the lower screen corners; also nudges the hip height."""
    view = load_view(name)
    pistol = name in ("glock", "deagle", "sw29")

    def evaluate(x):
        m = getattr(g, name)()
        m.bones["right_arm"]["rot"] = (x[1], x[2], (m.bones["right_arm"]["rot"] or (0, 0, 0))[2])
        m.bones["left_arm"]["rot"] = (x[3], x[4], (m.bones["left_arm"]["rot"] or (0, 0, 0))[2])
        v = dict(view)
        v["hip_offset"] = [view["hip_offset"][0], x[0], view["hip_offset"][2]]
        M = weapon_matrix(v)
        ra = arm_points(bone_world(m, "right_arm", M), True)
        la = arm_points(bone_world(m, "left_arm", M), False)
        return {"r_hand": ra["hand"], "r_elbow": ra["elbow"], "l_hand": la["hand"], "l_elbow": la["elbow"]}, m

    def cost(x):
        pts, _ = evaluate(x)
        targets = {"r_hand": (None, 0.90, 4), "r_elbow": (0.90, 1.30, 1), "l_elbow": (0.50, 1.35, 1 if pistol else 0.3)}
        c = 0.0
        for k, (tx, ty, w) in targets.items():
            p = proj(pts[k])
            if p is None:
                return 1e6
            c += w * ((0 if tx is None else (p[0] - tx) ** 2) + (p[1] - ty) ** 2)
        c += 2.0 * (x[0] - view["hip_offset"][1]) ** 2
        for hand, elbow in (("r_hand", "r_elbow"), ("l_hand", "l_elbow")):  # elbow in front of the eye, behind the hand
            hd, ed = -pts[hand][2], -pts[elbow][2]
            c += 20 * max(0, 0.25 - ed) ** 2 + 20 * max(0, ed - hd) ** 2
        c += 1e-4 * (max(0, abs(x[2]) - 60) ** 2 + max(0, abs(x[4]) - 60) ** 2)  # arm yaw within +-60 degrees
        return c

    m0 = getattr(g, name)()
    x0 = [view["hip_offset"][1]] + list(m0.bones["right_arm"]["rot"][:2]) + list(m0.bones["left_arm"]["rot"][:2])
    best = min((minimize(cost, np.array(s, float), method="Powell", options={"maxiter": 20000})
                for s in (x0, [x0[0], 50, 30, 50, -20], [x0[0], 70, 45, 60, -35])), key=lambda r: r.fun)
    pts, m = evaluate(best.x)
    print(f"{name} cost={best.fun:.4f} hip_offset.y={best.x[0]:.3f} right_rot={[round(a, 1) for a in m.bones['right_arm']['rot']]}"
          f" left_rot={[round(a, 1) for a in m.bones['left_arm']['rot']]}")
    print("   ", {k: fmt(proj(p)) for k, p in pts.items()})


# ------------------------------------------------------------------------------------------------ melee hold pose
MELEE_HOLD = {
    "machete": {"targets": {"r_hand": (0.70, 0.80, 3), "tip": (0.80, 0.28, 1), "r_elbow": (0.86, 1.22, 1)}},
    "combat_knife": {"targets": {"r_hand": (0.70, 0.80, 3), "tip": (0.77, 0.52, 1), "r_elbow": (0.86, 1.22, 1)}},
    "fire_axe": {"left": True, "hand_depth": 0.6, "targets": {"r_hand": (0.64, 0.74, 3), "l_hand": (0.62, 0.90, 1),
                                                              "tip": (0.78, 0.20, 1), "r_elbow": (0.82, 1.2, 1), "l_elbow": (0.50, 1.3, 1)}},
    "baseball_bat": {"left": True, "hand_depth": 0.6, "targets": {"r_hand": (0.64, 0.74, 3), "l_hand": (0.62, 0.90, 1),
                                                                  "tip": (0.78, 0.20, 1), "r_elbow": (0.82, 1.2, 1), "l_elbow": (0.50, 1.3, 1)}},
}


def fit_melee(name):
    """hip_offset, hip_rotation and arm rotations for a melee weapon's idle hold."""
    spec = MELEE_HOLD[name]
    view = load_view(name)

    def evaluate(x):
        v = dict(view)
        v["hip_offset"] = list(x[0:3])
        v["hip_rotation"] = list(x[3:6])
        m = getattr(g, name)()
        m.bones["right_arm"]["rot"] = (x[6], x[7], 0)
        if spec.get("left"):
            m.bones["left_arm"]["rot"] = (x[8], x[9], 0)
        M = weapon_matrix(v)
        ra = arm_points(bone_world(m, "right_arm", M), True)
        pts = {"r_hand": ra["hand"], "r_elbow": ra["elbow"], "tip": M @ np.array([0, top_y(m) / 16, 0, 1])}
        if "left_arm" in m.bones:
            la = arm_points(bone_world(m, "left_arm", M), False)
            pts["l_hand"], pts["l_elbow"] = la["hand"], la["elbow"]
        return pts, v, m

    def cost(x):
        pts, _, _ = evaluate(x)
        c = 0.0
        for key, (tx, ty, w) in spec["targets"].items():
            p = proj(pts[key])
            if p is None:
                return 1e6
            c += w * ((p[0] - tx) ** 2 + (p[1] - ty) ** 2)
        hd, td = -pts["r_hand"][2], -pts["tip"][2]
        c += 2.0 * max(0, hd + 0.12 - td) ** 2  # blade leans away from the camera
        c += 4.0 * (hd - spec.get("hand_depth", 0.55)) ** 2
        c += 1e-5 * float(np.sum(np.square(x[3:6])))
        return c

    x0 = list(view["hip_offset"]) + list(view.get("hip_rotation", [0, 0, 0])) + [60, 8] + ([60, -10] if spec.get("left") else [])
    best = min((minimize(cost, np.array(s, float), method="Powell", options={"maxiter": 20000, "xtol": 1e-4, "ftol": 1e-9})
                for s in (x0, x0[:6] + [30, 30] + x0[8:], x0[:6] + [80, 40] + x0[8:])), key=lambda r: r.fun)
    pts, v, m = evaluate(best.x)
    print(f"{name} cost={best.fun:.5f} hip_offset={[round(a, 3) for a in v['hip_offset']]} hip_rotation={[round(a, 1) for a in v['hip_rotation']]}")
    print(f"    right_rot={[round(a, 1) for a in m.bones['right_arm']['rot']]}"
          + (f" left_rot={[round(a, 1) for a in m.bones['left_arm']['rot']]}" if spec.get("left") else ""))
    print("   ", {k: fmt(proj(p)) for k, p in pts.items()})


def main():
    if len(sys.argv) < 2 or sys.argv[1] not in ("report", "guns", "melee"):
        print(__doc__)
        return
    cmd, args = sys.argv[1], sys.argv[2:]
    if cmd == "report":
        for n in args or GUNS + MELEE:
            report(n)
    elif cmd == "guns":
        for n in args or GUNS:
            fit_gun(n)
    else:
        for n in args or MELEE:
            fit_melee(n)


if __name__ == "__main__":
    main()
