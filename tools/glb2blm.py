#!/usr/bin/env python3
"""
Converts a GLB (glTF binary) model into the game's compact model format (.blm), and renders preview
images for checking orientation.

    python3 tools/glb2blm.py in.glb out.blm --rot 0,90,0 --length 0.62 [--tex 512] [--preview out.png]

The model is rotated by --rot (X, Y, Z degrees, applied in that order) so that it points along -Z
(barrel forward) with +Y up, scaled so its longest extent is --length metres, and centred on its
bounding box.

.blm layout (whole file deflated with zlib):
    'BLM1', vertexCount:int32, indexCount:int32, texW:int32, texH:int32, bboxMin:3f, bboxMax:3f
    vertices: vertexCount * (pos 3f, normal 3f, uv 2f)
    indices: indexCount * uint32
    texture: texW * texH * 3 bytes RGB (row 0 = top of the image, matching glTF UVs)
"""
import argparse, json, struct, zlib, io, math
import numpy as np
from PIL import Image, ImageDraw

COMP = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NCOMP = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4, 'MAT4': 16}


def read_glb(path):
    data = open(path, 'rb').read()
    magic, version, length = struct.unpack_from('<4sII', data, 0)
    assert magic == b'glTF', 'not a GLB'
    off = 12
    js, binc = None, b''
    while off < length:
        clen, ctype = struct.unpack_from('<I4s', data, off)
        chunk = data[off + 8: off + 8 + clen]
        if ctype == b'JSON':
            js = json.loads(chunk)
        elif ctype == b'BIN\x00':
            binc = chunk
        off += 8 + clen
    return js, binc


def accessor(js, binc, i):
    a = js['accessors'][i]
    bv = js['bufferViews'][a['bufferView']]
    dt = COMP[a['componentType']]
    n = NCOMP[a['type']]
    start = bv.get('byteOffset', 0) + a.get('byteOffset', 0)
    stride = bv.get('byteStride', 0)
    count = a['count']
    item = np.dtype(dt).itemsize * n
    if stride and stride != item:
        raw = np.frombuffer(binc, dtype=np.uint8, count=stride * (count - 1) + item, offset=start)
        rows = np.lib.stride_tricks.as_strided(raw, shape=(count, item), strides=(stride, 1))
        arr = np.frombuffer(rows.copy().tobytes(), dtype=dt).reshape(count, n)
    else:
        arr = np.frombuffer(binc, dtype=dt, count=count * n, offset=start).reshape(count, n)
    arr = arr.astype(np.float64) if dt == np.float32 else arr
    if a.get('normalized'):
        arr = arr / float(np.iinfo(dt).max)
    return arr


def node_matrix(node):
    if 'matrix' in node:
        return np.array(node['matrix'], dtype=np.float64).reshape(4, 4).T
    t = np.array(node.get('translation', [0, 0, 0]), dtype=np.float64)
    r = node.get('rotation', [0, 0, 0, 1])
    s = np.array(node.get('scale', [1, 1, 1]), dtype=np.float64)
    x, y, z, w = r
    R = np.array([
        [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
        [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
        [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
    M = np.eye(4)
    M[:3, :3] = R * s
    M[:3, 3] = t
    return M


def load_meshes(js, binc):
    """All triangles in world space: positions, normals, uvs, indices, and the base-colour image."""
    scene = js['scenes'][js.get('scene', 0)]
    P, N, U, I = [], [], [], []
    image = None
    base = 0

    def visit(ni, parent):
        nonlocal base, image
        node = js['nodes'][ni]
        M = parent @ node_matrix(node)
        if 'mesh' in node:
            for prim in js['meshes'][node['mesh']]['primitives']:
                at = prim['attributes']
                p = accessor(js, binc, at['POSITION'])
                n = accessor(js, binc, at['NORMAL']) if 'NORMAL' in at else None
                uv = accessor(js, binc, at['TEXCOORD_0']) if 'TEXCOORD_0' in at else np.zeros((len(p), 2))
                idx = accessor(js, binc, prim['indices']).reshape(-1) if 'indices' in prim else np.arange(len(p))
                pw = (M[:3, :3] @ p.T).T + M[:3, 3]
                if n is None:
                    n = np.zeros_like(p)
                nw = (np.linalg.inv(M[:3, :3]).T @ n.T).T
                nw /= np.maximum(np.linalg.norm(nw, axis=1, keepdims=True), 1e-9)
                P.append(pw); N.append(nw); U.append(uv); I.append(idx.astype(np.int64) + base)
                base += len(p)
                if image is None and 'material' in prim:
                    mat = js['materials'][prim['material']]
                    pbr = mat.get('pbrMetallicRoughness', {})
                    if 'baseColorTexture' in pbr:
                        tex = js['textures'][pbr['baseColorTexture']['index']]
                        img = js['images'][tex['source']]
                        bv = js['bufferViews'][img['bufferView']]
                        o = bv.get('byteOffset', 0)
                        image = Image.open(io.BytesIO(binc[o:o + bv['byteLength']])).convert('RGB')
                    elif 'baseColorFactor' in pbr:
                        c = [int(255 * min(1, max(0, v))) for v in pbr['baseColorFactor'][:3]]
                        image = Image.new('RGB', (4, 4), tuple(c))
        for ch in node.get('children', []):
            visit(ch, M)

    for ni in scene['nodes']:
        visit(ni, np.eye(4))
    if image is None:
        image = Image.new('RGB', (4, 4), (90, 90, 90))
    return np.vstack(P), np.vstack(N), np.vstack(U), np.concatenate(I), image


def rot_matrix(rx, ry, rz):
    a, b, c = (math.radians(v) for v in (rx, ry, rz))
    X = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    Y = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    Z = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return Z @ Y @ X


def preview(P, N, U, I, img, path, size=420):
    """Three flat-shaded orthographic views (side from +X, top from +Y, front from -Z) for checking orientation."""
    tex = np.asarray(img.resize((64, 64)))
    tris = I.reshape(-1, 3)
    views = [((2, 1), 0, 'side: -Z (muzzle) points left'), ((2, 0), 1, 'top'), ((0, 1), 2, 'front (looking down the barrel)')]
    out = Image.new('RGB', (size * 3, size + 24), (235, 235, 235))
    lo = P.min(0); hi = P.max(0)
    scale = (size - 30) / max(hi - lo)
    for vi, ((ax, ay), depth_axis, label) in enumerate(views):
        im = Image.new('RGB', (size, size), (250, 250, 250))
        d = ImageDraw.Draw(im)
        cen = (lo + hi) / 2
        zc = P[tris].mean(1)[:, depth_axis]
        sign = -1 if depth_axis == 2 else 1
        order = np.argsort(zc * sign)
        light = np.array([0.4, 0.8, 0.45]); light /= np.linalg.norm(light)
        for t in order:
            tri = tris[t]
            pts = [((P[k][ax] - cen[ax]) * scale * (-1 if vi != 2 and ax == 2 else 1) + size / 2,
                    size / 2 - (P[k][ay] - cen[ay]) * scale * (1 if ay == 1 else -1)) for k in tri]
            n = N[tri].mean(0)
            uv = U[tri].mean(0)
            c = tex[int(np.clip(uv[1], 0, 0.999) * 64), int(np.clip(uv[0], 0, 0.999) * 64)]
            k = 0.45 + 0.55 * max(0.0, float(np.dot(n, light)))
            d.polygon(pts, fill=tuple(int(v * k) for v in c))
        out.paste(im, (vi * size, 24))
        ImageDraw.Draw(out).text((vi * size + 6, 6), label, fill=(0, 0, 0))
    out.save(path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('src'); ap.add_argument('dst')
    ap.add_argument('--rot', default='0,0,0')
    ap.add_argument('--length', type=float, required=True)
    ap.add_argument('--tex', type=int, default=512)
    ap.add_argument('--preview')
    a = ap.parse_args()
    js, binc = read_glb(a.src)
    P, N, U, I, img = load_meshes(js, binc)
    R = rot_matrix(*[float(v) for v in a.rot.split(',')])
    P = (R @ P.T).T
    N = (R @ N.T).T
    lo, hi = P.min(0), P.max(0)
    P = (P - (lo + hi) / 2) * (a.length / max(hi - lo))
    lo, hi = P.min(0), P.max(0)
    w = min(a.tex, img.width)
    img = img.resize((w, w), Image.LANCZOS)
    buf = io.BytesIO()
    buf.write(b'BLM1')
    buf.write(struct.pack('<4i', len(P), len(I), w, w))
    buf.write(struct.pack('<6f', *lo, *hi))
    V = np.hstack([P, N, U]).astype('<f4')
    buf.write(V.tobytes())
    buf.write(I.astype('<u4').tobytes())
    buf.write(np.asarray(img, dtype=np.uint8).tobytes())
    open(a.dst, 'wb').write(zlib.compress(buf.getvalue(), 9))
    print(f'{a.dst}: {len(P)} verts, {len(I) // 3} tris, tex {w}, size {(hi - lo).round(3)} m, '
          f'{len(open(a.dst, "rb").read()) // 1024} KB')
    if a.preview:
        preview(P, N, U, I, img, a.preview)


if __name__ == '__main__':
    main()
