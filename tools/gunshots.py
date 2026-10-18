#!/usr/bin/env python3
"""
Renders side-on pictures of the generated weapon models (.blm) for the loadout and customize screens.

    python3 tools/gunshots.py app/src/main/assets/models app/src/main/assets/weapons

Each picture shows the model from its right-hand side, muzzle to the right, lit like a studio shot, on a
transparent background. The scale is the same for every picture, PPM pixels per metre, with MARGIN
pixels all round, so the game can put attachment pictures on a gun at the right size and place: a point
on the model at fractions (fz, fy) of its bounding box (fz 0 = muzzle, fy 0 = bottom, see GunModels) is at
    x = MARGIN + (1 - fz) * length * PPM,   y = MARGIN + (1 - fy) * height * PPM.
Keep PPM and MARGIN in step with WeaponPictures.kt.
"""
import os, struct, sys, zlib
import numpy as np
from PIL import Image

PPM = 1400
MARGIN = 10
SS = 2  # supersampling


def load_blm(path):
    d = zlib.decompress(open(path, 'rb').read())
    assert d[:4] == b'BLM1'
    vc, ic, tw, th = struct.unpack_from('<4i', d, 4)
    mn = np.array(struct.unpack_from('<3f', d, 20)); mx = np.array(struct.unpack_from('<3f', d, 32))
    o = 44
    v = np.frombuffer(d, '<f4', vc * 8, o).reshape(vc, 8); o += vc * 32
    idx = np.frombuffer(d, '<i4', ic, o).reshape(-1, 3); o += ic * 4
    tex = np.frombuffer(d, np.uint8, tw * th * 3, o).reshape(th, tw, 3).astype(np.float32) / 255
    return v, idx, tex, mn, mx


def render(path, out):
    v, idx, tex, mn, mx = load_blm(path)
    s = PPM * SS
    m = MARGIN * SS
    W = int(np.ceil((mx[2] - mn[2]) * s)) + 2 * m
    H = int(np.ceil((mx[1] - mn[1]) * s)) + 2 * m
    # Seen from +X: the back of the gun (max z) on the left, the muzzle (min z) on the right.
    X = m + (mx[2] - v[:, 2]) * s
    Y = m + (mx[1] - v[:, 1]) * s
    Z = v[:, 0]
    N = v[:, 3:6]
    UV = v[:, 6:8]
    col = np.zeros((H, W, 3), np.float32)
    alpha = np.zeros((H, W), np.float32)
    zb = np.full((H, W), -1e9, np.float32)
    light = np.array([0.55, 0.75, -0.35]); light /= np.linalg.norm(light)
    th, tw = tex.shape[:2]
    for a, b, c in idx:
        xs = X[[a, b, c]]; ys = Y[[a, b, c]]
        x0, x1 = int(max(0, np.floor(xs.min()))), int(min(W - 1, np.ceil(xs.max())))
        y0, y1 = int(max(0, np.floor(ys.min()))), int(min(H - 1, np.ceil(ys.max())))
        if x1 < x0 or y1 < y0: continue
        den = (ys[1] - ys[2]) * (xs[0] - xs[2]) + (xs[2] - xs[1]) * (ys[0] - ys[2])
        if abs(den) < 1e-9: continue
        px, py = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        w0 = ((ys[1] - ys[2]) * (px - xs[2]) + (xs[2] - xs[1]) * (py - ys[2])) / den
        w1 = ((ys[2] - ys[0]) * (px - xs[2]) + (xs[0] - xs[2]) * (py - ys[2])) / den
        w2 = 1 - w0 - w1
        inside = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
        if not inside.any(): continue
        z = w0 * Z[a] + w1 * Z[b] + w2 * Z[c]
        sub = zb[y0:y1 + 1, x0:x1 + 1]
        win = inside & (z > sub)
        if not win.any(): continue
        sub[win] = z[win]
        u = (w0 * UV[a, 0] + w1 * UV[b, 0] + w2 * UV[c, 0])[win] % 1
        t = (w0 * UV[a, 1] + w1 * UV[b, 1] + w2 * UV[c, 1])[win] % 1
        n = (w0[..., None] * N[a] + w1[..., None] * N[b] + w2[..., None] * N[c])[win]
        n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-6)
        albedo = tex[np.minimum((t * th).astype(int), th - 1), np.minimum((u * tw).astype(int), tw - 1)]
        diff = np.clip(n @ light, 0, 1)
        rim = np.clip(n[:, 1], 0, 1) * 0.12
        shade = (0.42 + 0.8 * diff + rim)[:, None]
        col[y0:y1 + 1, x0:x1 + 1][win] = np.clip(albedo * shade, 0, 1)
        alpha[y0:y1 + 1, x0:x1 + 1][win] = 1
    rgba = np.dstack([col, alpha])
    img = Image.fromarray((rgba * 255).astype(np.uint8), 'RGBA')
    img = img.resize((W // SS, H // SS), Image.LANCZOS)
    img.save(out, 'WEBP', quality=88, method=6)
    print(f'{out}: {img.size[0]}x{img.size[1]}, {os.path.getsize(out) // 1024} KB')


def main():
    src, dst = sys.argv[1], sys.argv[2]
    os.makedirs(dst, exist_ok=True)
    for f in sorted(os.listdir(src)):
        if f.endswith('.blm') and f not in ('frag.blm', 'canister.blm'):
            render(os.path.join(src, f), os.path.join(dst, f[:-4] + '.webp'))


if __name__ == '__main__':
    main()
