"""Paints textures, synthesises sounds, and renders model previews from the exported rig data.

usage: python3 tools/assets.py <export.json> <resources dir> [preview dir]
"""
import json
import math
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np
from PIL import Image, ImageDraw

data = json.load(open(sys.argv[1]))
res = sys.argv[2]
preview = sys.argv[3] if len(sys.argv) > 3 else None
rng = np.random.default_rng(7)
tex_dir = os.path.join(res, "assets/understudy/textures")
os.makedirs(tex_dir + "/entity", exist_ok=True)
os.makedirs(tex_dir + "/block", exist_ok=True)


def faces(x, y, z, w, h, d, u, v):
    """name -> (uv rect, 4 corners as tl,tr,br,bl), Minecraft box-UV layout; front is -z."""
    X, Y, Z = x + w, y + h, z + d
    return {
        "top":    ((u + d, v, w, d),             [(x, y, Z), (X, y, Z), (X, y, z), (x, y, z)]),
        "bottom": ((u + d + w, v, w, d),         [(x, Y, z), (X, Y, z), (X, Y, Z), (x, Y, Z)]),
        "right":  ((u, v + d, d, h),             [(x, y, Z), (x, y, z), (x, Y, z), (x, Y, Z)]),
        "front":  ((u + d, v + d, w, h),         [(x, y, z), (X, y, z), (X, Y, z), (x, Y, z)]),
        "left":   ((u + d + w, v + d, d, h),     [(X, y, z), (X, y, Z), (X, Y, Z), (X, Y, z)]),
        "back":   ((u + 2 * d + w, v + d, w, h), [(X, y, Z), (x, y, Z), (x, Y, Z), (X, Y, Z)]),
    }


BASE = {"dark": (38, 34, 34), "spine": (78, 70, 66), "ribs": (112, 102, 94), "chest": (104, 94, 88),
        "face": (170, 160, 146), "jaw": (128, 116, 106), "limb": (98, 89, 83), "finger": (72, 62, 58),
        "claw": (30, 24, 22), "shell": (38, 26, 20), "head": (26, 18, 15), "abdomen": (52, 32, 22),
        "leg": (22, 15, 12)}


def paint(rig_name):
    rig = data["rigs"][rig_name]
    img = np.zeros((rig["th"], rig["tw"], 4), np.uint8)
    glow = np.zeros_like(img)
    for bone in rig["bones"]:
        for box in bone["boxes"]:
            x, y, z, w, h, d, u, v, skin = box
            for face, ((fu, fv, fw, fh), _) in faces(x, y, z, w, h, d, u, v).items():
                if fw <= 0 or fh <= 0:
                    continue
                c = np.array(BASE[skin], float)
                px = c + rng.normal(0, 6, (fh, fw, 1)) + rng.normal(0, 2, (fh, fw, 3))
                # blotches, like old skin
                for _ in range(max(1, fw * fh // 14)):
                    bx, by = rng.integers(0, fw), rng.integers(0, fh)
                    px[by:by + 2, bx:bx + 2] *= rng.uniform(0.78, 1.1)
                yy = np.linspace(0, 1, fh)[:, None, None]
                px *= 1.06 - 0.18 * yy
                if skin == "ribs" and face in ("front", "left", "right"):
                    for row in range(1, fh, 2):
                        px[row, :] *= 0.55
                    if face == "front":
                        px[:, fw // 2] = c * 1.1
                if skin in ("spine", "chest", "ribs") and face == "back":
                    for row in range(0, fh, 2):
                        px[row, fw // 2 - (1 if fw > 2 else 0):fw // 2 + 1] = c * 1.3
                if skin == "limb":  # darkened joints
                    px[:2] *= 0.7
                    px[-2:] *= 0.7
                if skin == "finger" or skin == "claw":
                    px[-1:] *= 0.6
                if skin == "abdomen" and face in ("top", "left", "right"):
                    for row in range(1, fh, 2):
                        px[row, :] *= 0.6
                if skin == "face" and face == "front":
                    # hollow sockets, faint pupils, a mouth that is slightly too wide
                    for ex in (0, 4):
                        px[2:5, ex:ex + 2] = (14, 9, 9)
                        px[1, ex:ex + 2] *= 0.7
                        gx = ex + (1 if ex == 0 else 0)
                        img_eye = (fv + 3, fu + gx)
                        glow[img_eye] = (226, 222, 196, 255)
                    px[5:7, 2:4] *= 0.82
                    px[7, 0:6] = (46, 24, 24)
                if skin == "jaw" and face in ("top", "front"):
                    px[0, :] = (40, 18, 18)
                    px[0, ::2] = (188, 176, 150)
                if skin == "head" and face == "front":
                    glow_px = (120, 20, 10, 255)
                    glow[fv, fu] = glow_px
                    glow[fv, fu + fw - 1] = glow_px
                img[fv:fv + fh, fu:fu + fw, :3] = np.clip(px, 0, 255)
                img[fv:fv + fh, fu:fu + fw, 3] = 255
    return img, glow


textures = {}
for name in ("understudy", "mite"):
    img, glow = paint(name)
    Image.fromarray(img).save(f"{tex_dir}/entity/{name}.png")
    Image.fromarray(glow).save(f"{tex_dir}/entity/{name}_eyes.png")
    lit = img.copy()
    lit[glow[..., 3] > 0] = glow[glow[..., 3] > 0]
    textures[name] = lit

# Tally marks: four strokes and a slash.
for n in range(1, 6):
    t = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    g = ImageDraw.Draw(t)
    for i in range(min(n, 4)):
        g.line([(3 + i * 3, 3 + (i % 2)), (4 + i * 3, 12 - (i % 3 == 0))], fill=(34, 6, 6, 235))
    if n == 5:
        g.line([(1, 10), (15, 5)], fill=(52, 9, 9, 240))
    t.save(f"{tex_dir}/block/tally_{n}.png")

# Mod icon: two eyes in the dark.
icon = Image.new("RGBA", (128, 128), (9, 8, 10, 255))
g = ImageDraw.Draw(icon)
for cx in (46, 80):
    g.ellipse([cx - 4, 55, cx + 4, 61], fill=(226, 222, 196, 255))
icon.save(os.path.join(res, "assets/understudy/icon.png"))

# ---------- sounds ----------
SR = 44100
snd_dir = os.path.join(res, "assets/understudy/sounds")
os.makedirs(snd_dir, exist_ok=True)


def lowpass(x, cutoff):
    a = math.exp(-2 * math.pi * cutoff / SR)
    out = np.empty_like(x)
    acc = 0.0
    for i, s in enumerate(x):
        acc = (1 - a) * s + a * acc
        out[i] = acc
    return out


def save(name, x, level):
    x = x / (np.abs(x).max() + 1e-9) * level
    fade = int(SR * 0.01)
    x[:fade] *= np.linspace(0, 1, fade)
    x[-fade:] *= np.linspace(1, 0, fade)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        path = f.name
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-c:a", "libvorbis", "-q:a", "3",
                    f"{snd_dir}/{name}.ogg"], check=True)
    os.unlink(path)


def t_(sec):
    return np.arange(int(SR * sec)) / SR


for k in range(3):  # slow wet breathing, in then out
    t = t_(2.6 + k * 0.3)
    n = len(t)
    env = np.interp(t / t[-1], [0, .2, .42, .52, .7, 1], [0, .8, 0, 0, 1, 0])
    air = lowpass(rng.standard_normal(n), 900 - k * 120) - lowpass(rng.standard_normal(n), 120)
    rattle = 0.6 + 0.4 * np.sign(np.sin(2 * np.pi * (23 + k * 4) * t)) * (t / t[-1] > 0.5)
    save(f"breath{k + 1}", air * env * rattle, 0.45)

for k in range(3):  # throat clicks
    t = t_(1.2)
    x = np.zeros(len(t))
    at = 0.05
    gap = 0.11 - k * 0.015
    while at < 1.0:
        i = int(at * SR)
        m = int(0.018 * SR)
        x[i:i + m] += np.sin(2 * np.pi * (310 + 90 * k) * t[:m]) * np.exp(-t[:m] * 320)
        at += gap
        gap *= 0.90 + 0.05 * k
        gap = max(gap, 0.025)
    save(f"click{k + 1}", lowpass(x, 2500), 0.55)

for k in range(3):  # insect chitter
    t = t_(0.45)
    x = np.zeros(len(t))
    for _ in range(26 + k * 6):
        i = rng.integers(0, len(t) - 300)
        x[i:i + 220] += rng.standard_normal(220) * np.exp(-np.arange(220) / 30)
    save(f"chitter{k + 1}", x - lowpass(x, 1500), 0.4)

t = t_(3.5)  # death: a long falling groan breaking into wet clicks
f = 140 * np.exp(-t * 0.35) + 4 * np.sin(2 * np.pi * 7 * t)
phase = 2 * np.pi * np.cumsum(f) / SR
voice = np.sin(phase) + 0.5 * np.sin(2.01 * phase) + 0.3 * np.sin(3.98 * phase)
noise = lowpass(rng.standard_normal(len(t)), 700)
save("death", (voice + noise * 2) * np.interp(t, [0, .1, 2.2, 3.5], [0, 1, .5, 0]), 0.8)

# ---------- previews ----------


def rot(rx, ry, rz):
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rz @ Ry @ Rx  # ModelPart's rotationZYX


def world_quads(rig_name, pose):
    rig = data["rigs"][rig_name]
    mats, quads = {}, []
    for bone in rig["bones"]:
        o = pose.get(bone["name"], [0] * 6)
        R = rot(*[bone["rot"][i] + o[i] for i in range(3)])
        T = np.array([bone["pivot"][i] + o[3 + i] for i in range(3)], float)
        if bone["parent"]:
            PR, PT = mats[bone["parent"]]
            R, T = PR @ R, PR @ T + PT
        mats[bone["name"]] = (R, T)
        for box in bone["boxes"]:
            x, y, z, w, h, d, u, v, _ = box
            for name, (uv, corners) in faces(x, y, z, w, h, d, u, v).items():
                quads.append(([R @ np.array(c, float) + T for c in corners], uv))
    return quads


def render(rig_name, pose, size=(360, 520), yaw=0.55, scale=7.2, floor=24.0, pitch=0.12):
    W, H = size
    canvas = np.zeros((H, W, 3), float)
    canvas[:] = np.linspace(58, 26, H)[:, None, None]
    zbuf = np.full((H, W), np.inf)
    view = rot(pitch, 0, 0) @ rot(0, yaw, 0)
    tex = textures[rig_name]

    def project(p):
        q = view @ (p - np.array([0, floor, 0]))
        return np.array([W / 2 + q[0] * scale, H * 0.92 + q[1] * scale, q[2]])

    for r in range(-30, 31, 10):  # floor grid
        for a, b in (((r, floor, -30), (r, floor, 30)), ((-30, floor, r), (30, floor, r))):
            for s in np.linspace(0, 1, 300):
                q = project(np.array(a) * (1 - s) + np.array(b) * s)
                xi, yi = int(q[0]), int(q[1])
                if 0 <= xi < W and 0 <= yi < H:
                    canvas[yi, xi] = (74, 70, 70)

    for corners, (u, v, uw, uh) in world_quads(rig_name, pose):
        if uw <= 0 or uh <= 0:
            continue
        pts = [project(c) for c in corners]
        n = np.cross(corners[1] - corners[0], corners[3] - corners[0])
        n = view @ (n / (np.linalg.norm(n) + 1e-9))
        shade = 0.62 + 0.38 * abs(float(n @ np.array([-0.4, -0.6, -0.69])))
        for tri, uvs in (((0, 1, 2), ((0, 0), (1, 0), (1, 1))), ((0, 2, 3), ((0, 0), (1, 1), (0, 1)))):
            P = np.array([pts[i] for i in tri])
            x0, y0 = np.floor(P[:, :2].min(0)).astype(int)
            x1, y1 = np.ceil(P[:, :2].max(0)).astype(int)
            x0, y0, x1, y1 = max(x0, 0), max(y0, 0), min(x1, W - 1), min(y1, H - 1)
            if x1 < x0 or y1 < y0:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1 + 1) + .5, np.arange(y0, y1 + 1) + .5)
            (ax, ay), (bx, by), (cx, cy) = P[:, :2]
            den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if abs(den) < 1e-9:
                continue
            l0 = ((by - cy) * (gx - cx) + (cx - bx) * (gy - cy)) / den
            l1 = ((cy - ay) * (gx - cx) + (ax - cx) * (gy - cy)) / den
            l2 = 1 - l0 - l1
            inside = (l0 >= -1e-6) & (l1 >= -1e-6) & (l2 >= -1e-6)
            z = l0 * P[0, 2] + l1 * P[1, 2] + l2 * P[2, 2]
            tu = l0 * uvs[0][0] + l1 * uvs[1][0] + l2 * uvs[2][0]
            tv = l0 * uvs[0][1] + l1 * uvs[1][1] + l2 * uvs[2][1]
            tx = np.clip((u + tu * uw).astype(int), u, u + uw - 1)
            ty = np.clip((v + tv * uh).astype(int), v, v + uh - 1)
            col = tex[ty, tx]
            yy, xx = gy.astype(int), gx.astype(int)
            ok = inside & (z < zbuf[yy, xx]) & (col[..., 3] > 0)
            zbuf[yy[ok], xx[ok]] = z[ok]
            canvas[yy[ok], xx[ok]] = col[..., :3][ok] * shade
    return Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8))


def lowest(rig_name, pose):
    return max(c[1] for quad, _ in world_quads(rig_name, pose) for c in quad)


if preview:
    os.makedirs(preview, exist_ok=True)
    names = ["idle", "observe", "stare", "walk", "stalk", "crouch", "windup", "strike", "kneel", "dead"]
    sheet = Image.new("RGB", (360 * 5, 520 * 2))
    for i, n in enumerate(names):
        im = render("understudy", data["poses"][n], scale=6.6, yaw=0.75 if n not in ("stare",) else 0.0)
        ImageDraw.Draw(im).text((10, 8), n, fill=(230, 230, 230))
        sheet.paste(im, ((i % 5) * 360, (i // 5) * 520))
        print(n, "lowest point", round(float(lowest("understudy", data["poses"][n])), 2))
    sheet.save(preview + "/understudy_poses.png")
    render("mite", data["poses"]["mite"], size=(420, 300), scale=30, yaw=2.4, pitch=0.6).save(preview + "/mite.png")
    print("mite lowest", round(float(lowest("mite", data["poses"]["mite"])), 2))
    for prefix in ("walk", "death"):
        frames = [render("understudy", data["poses"][f"{prefix}_{f}"], scale=6.6, yaw=1.0) for f in range(36)]
        frames[0].save(f"{preview}/{prefix}.gif", save_all=True, append_images=frames[1:],
                       duration=100 if prefix == "walk" else 200, loop=0)
