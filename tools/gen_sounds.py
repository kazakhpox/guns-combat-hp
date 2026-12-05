#!/usr/bin/env python3
"""
Procedurally synthesizes placeholder sound effects (gunshots, mechanical clicks, melee swings)
so the mod ships without any third-party audio. Requires numpy and ffmpeg (libvorbis).
Replace any file in assets/zcombat/sounds/ with a real recording of the same name to upgrade it.

Run from the repository root:  python3 tools/gen_sounds.py
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "zcombat", "sounds")
rng = np.random.default_rng(42)


def t(d):
    return np.arange(int(SR * d)) / SR


def noise(d):
    return rng.uniform(-1, 1, int(SR * d))


def lowpass(x, cutoff):
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.zeros_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - a) * v + a * acc
        y[i] = acc
    return y


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def env(d, attack, decay):
    tt = t(d)
    e = np.exp(-tt / decay)
    a = np.clip(tt / max(attack, 1e-5), 0, 1)
    return e * a


def pad(x, d):
    n = int(SR * d)
    return np.pad(x, (0, max(0, n - len(x))))[:n]


def mix(*parts):
    n = max(len(p) for p in parts)
    out = np.zeros(n)
    for p in parts:
        out[:len(p)] += p
    return out


def delay(x, sec):
    return np.concatenate([np.zeros(int(SR * sec)), x])


def gunshot(d=0.9, crack=6000, body=1200, boom_hz=70, crack_decay=0.012, body_decay=0.06, boom_decay=0.12,
            tail=0.25, tail_gain=0.25):
    c = highpass(noise(d), crack) * env(d, 0.0005, crack_decay) * 1.0
    b = lowpass(noise(d), body) * env(d, 0.001, body_decay) * 1.6
    tt = t(d)
    sweep = boom_hz * (1 + 1.5 * np.exp(-tt / 0.02))
    boom = np.sin(2 * np.pi * np.cumsum(sweep) / SR) * env(d, 0.001, boom_decay) * 0.9
    tl = lowpass(noise(d), 600) * env(d, 0.02, tail) * tail_gain
    return mix(c, b, boom, tl)


def click(freq=3500, d=0.05, decay=0.006, gain=0.8):
    x = highpass(noise(d), freq) * env(d, 0.0002, decay)
    tt = t(d)
    ring = np.sin(2 * np.pi * freq * 0.6 * tt) * env(d, 0.0002, decay * 1.5) * 0.4
    return (x + ring) * gain


def clack(d=0.12, decay=0.02, lp=2500, gain=1.0):
    x = lowpass(noise(d), lp) * env(d, 0.0005, decay)
    return x * gain + click(4000, d, 0.004, 0.5)


def whoosh(d=0.35, lo=500, hi=2500, gain=0.7):
    tt = t(d)
    shape = np.sin(np.pi * np.clip(tt / d, 0, 1)) ** 2
    x = lowpass(highpass(noise(d), lo), hi) * shape
    return x * gain


def thud(d=0.25, hz=90, gain=1.0):
    tt = t(d)
    s = np.sin(2 * np.pi * hz * tt * (1 + 0.5 * np.exp(-tt / 0.02))) * env(d, 0.001, 0.05)
    n = lowpass(noise(d), 1500) * env(d, 0.0005, 0.03)
    return (s + n * 0.8) * gain


def tone(hz, d, decay, gain=0.5):
    tt = t(d)
    return np.sin(2 * np.pi * hz * tt) * env(d, 0.001, decay) * gain


def save(name, x):
    x = np.asarray(x, dtype=np.float64)
    peak = np.max(np.abs(x)) or 1.0
    x = x / peak * 0.92
    pcm = (x * 32767).astype(np.int16)
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, name + ".ogg")
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes(pcm.tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", "4", path],
                       check=True)
        os.unlink(tmp.name)


def main():
    # gunshots
    save("glock_fire", gunshot(0.6, crack=5000, body=1800, boom_hz=110, body_decay=0.04, boom_decay=0.06, tail=0.15))
    save("deagle_fire", gunshot(1.0, crack=4500, body=1300, boom_hz=70, body_decay=0.07, boom_decay=0.14, tail=0.3,
                                tail_gain=0.35))
    save("sw29_fire", gunshot(1.1, crack=4000, body=1100, boom_hz=60, body_decay=0.08, boom_decay=0.16, tail=0.35,
                              tail_gain=0.4))
    save("m4a4_fire", gunshot(0.7, crack=6500, body=1500, boom_hz=85, body_decay=0.045, boom_decay=0.08, tail=0.2))
    save("ak47_fire", gunshot(0.8, crack=5500, body=1200, boom_hz=75, body_decay=0.055, boom_decay=0.1, tail=0.22,
                              tail_gain=0.3))
    save("m249_fire", gunshot(0.7, crack=6000, body=1300, boom_hz=80, body_decay=0.05, boom_decay=0.09, tail=0.2))
    save("remington870_fire", gunshot(1.2, crack=3000, body=900, boom_hz=55, crack_decay=0.02, body_decay=0.1,
                                      boom_decay=0.2, tail=0.4, tail_gain=0.45))
    save("kar98k_fire", gunshot(1.4, crack=7000, body=1000, boom_hz=60, body_decay=0.07, boom_decay=0.15, tail=0.5,
                                tail_gain=0.4))
    save("awp_fire", gunshot(1.6, crack=7500, body=900, boom_hz=50, body_decay=0.09, boom_decay=0.2, tail=0.6,
                             tail_gain=0.5))
    save("distant_fire", lowpass(gunshot(1.2, crack=3000, body=700, boom_hz=50, tail=0.5, tail_gain=0.6), 900))
    # mechanics
    save("dry_fire", click(5000, 0.06, 0.004, 1.0))
    save("mag_out", mix(clack(0.15, 0.02, 2200), delay(click(3000, 0.05, 0.004, 0.4), 0.05)))
    save("mag_in", mix(clack(0.2, 0.025, 1800, 1.2), delay(click(4500, 0.05, 0.005, 0.8), 0.03)))
    save("slide_release", mix(clack(0.2, 0.03, 3000, 1.2), delay(click(3800, 0.06, 0.006), 0.02)))
    save("bolt_back", mix(clack(0.18, 0.03, 2600), delay(lowpass(noise(0.12), 3000) * env(0.12, 0.01, 0.04) * 0.6, 0.02)))
    save("bolt_forward", mix(lowpass(noise(0.1), 3000) * env(0.1, 0.01, 0.03) * 0.5, delay(clack(0.2, 0.03, 2600, 1.3), 0.06)))
    save("pump_back", mix(clack(0.2, 0.04, 1600, 1.2), delay(lowpass(noise(0.1), 2000) * env(0.1, 0.005, 0.03) * 0.5, 0.02)))
    save("pump_forward", mix(lowpass(noise(0.08), 2000) * env(0.08, 0.005, 0.02) * 0.5, delay(clack(0.2, 0.04, 1600, 1.4), 0.05)))
    save("shell_insert", mix(clack(0.15, 0.02, 2000, 0.9), delay(click(2800, 0.05, 0.006, 0.5), 0.04)))
    save("cylinder_open", mix(click(3000, 0.08, 0.008), delay(clack(0.15, 0.02, 2400, 0.8), 0.05)))
    save("cylinder_close", clack(0.2, 0.03, 2400, 1.3))
    save("belt_open", mix(clack(0.25, 0.04, 1500, 1.2), delay(click(2500, 0.08, 0.01), 0.06)))
    save("draw_gun", mix(lowpass(noise(0.25), 2500) * env(0.25, 0.04, 0.08) * 0.6, delay(click(3500, 0.06, 0.006, 0.7), 0.18)))
    # melee
    save("swing_light", whoosh(0.25, 900, 4000, 0.8))
    save("swing_heavy", whoosh(0.45, 300, 1800, 1.0))
    save("melee_hit", mix(thud(0.3, 85, 1.0), lowpass(noise(0.08), 4000) * env(0.08, 0.0005, 0.01) * 0.5))
    save("blade_hit", mix(thud(0.25, 120, 0.7), highpass(noise(0.15), 2500) * env(0.15, 0.0005, 0.03) * 0.8))
    save("shove", mix(whoosh(0.25, 300, 1500, 0.5), delay(thud(0.2, 70, 0.8), 0.08)))
    save("draw_blade", mix(highpass(noise(0.35), 3000) * np.sin(np.pi * t(0.35) / 0.35) * 0.5,
                           delay(tone(2600, 0.3, 0.12, 0.3), 0.25)))
    # feedback
    save("hitmarker", mix(tone(1900, 0.08, 0.02, 0.6), click(5000, 0.04, 0.003, 0.4)))
    save("headshot", mix(tone(2600, 0.25, 0.08, 0.6), tone(3900, 0.25, 0.05, 0.3), click(6000, 0.03, 0.002, 0.4)))
    save("kill_confirm", mix(tone(1500, 0.15, 0.05, 0.5), delay(tone(2200, 0.2, 0.06, 0.5), 0.06)))
    save("bullet_impact", mix(highpass(noise(0.12), 2000) * env(0.12, 0.0005, 0.015), thud(0.15, 150, 0.4)))
    print("sounds written to", os.path.abspath(OUT))


if __name__ == "__main__":
    main()
