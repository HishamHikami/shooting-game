#!/usr/bin/env python3
"""
Converts a rigged, animated character GLB (Meshy/Higgsfield auto-rig) into the game's skinned model
format (.bls): mesh with bone weights, skeleton, and animations baked at 30 fps.

    python3 tools/glb2skin.py soldier.glb out.bls --clip walk=soldier.glb --clip idle=idle.glb ... [--tex 512]

Every --clip GLB must use the same skeleton (bones are matched by name). The armature's scale (usually
0.01, centimetres to metres) is folded into the bone translations so the game works in metres.

.bls layout (whole file deflated with zlib), little-endian:
    'BLS1', vertexCount, jointCount, clipCount, texSize (int32)
    vertices: vertexCount * (pos 3f, normal 3f, uv 2f, joints 4f, weights 4f)   (triangle list)
    joints: per joint: parent int32 (-1 = root), name (uint8 length + utf-8), inverse bind 16f
            (column-major), rest translation 3f, rest rotation 4f (x, y, z, w)
    clips: per clip: name (uint8 length + utf-8), fps f, frames int32,
           frames * joints * (translation 3f, rotation 4f)
    texture: texSize * texSize * 3 bytes RGB
"""
import argparse, io, struct, zlib, sys, os
import numpy as np
from PIL import Image
sys.path.insert(0, os.path.dirname(__file__))
from glb2blm import read_glb, accessor, node_matrix

FPS = 30.0


def qmul(a, b):
    ax, ay, az, aw = a; bx, by, bz, bw = b
    return np.array([aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx,
                     aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz])


def qrot(q, v):
    x, y, z, w = q
    c = np.cross([x, y, z], v)
    return v + 2 * (w * c + np.cross([x, y, z], c))


def qmat(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def slerp(a, b, k):
    if np.dot(a, b) < 0: b = -b
    q = a + (b - a) * k
    return q / np.linalg.norm(q)


def parents_of(js):
    p = {}
    for i, n in enumerate(js['nodes']):
        for c in n.get('children', []): p[c] = i
    return p


def armature_transform(js, root_joint):
    """Uniform scale, rotation and translation of everything above the root bone."""
    par = parents_of(js)
    M = np.eye(4)
    i = root_joint
    while i in par:
        i = par[i]
        M = node_matrix(js['nodes'][i]) @ M
    s = np.cbrt(abs(np.linalg.det(M[:3, :3])))
    R = M[:3, :3] / s
    # Rotation matrix to quaternion.
    w = np.sqrt(max(0, 1 + R[0, 0] + R[1, 1] + R[2, 2])) / 2
    if w > 1e-6:
        q = np.array([(R[2, 1] - R[1, 2]) / (4 * w), (R[0, 2] - R[2, 0]) / (4 * w), (R[1, 0] - R[0, 1]) / (4 * w), w])
    else:
        q = np.array([0, 0, 0, 1.0])
    return s, q / np.linalg.norm(q), M[:3, 3]


def skeleton(js):
    sk = js['skins'][0]
    joints = sk['joints']
    par = parents_of(js)
    names = [js['nodes'][j]['name'] for j in joints]
    jset = set(joints)
    # Order so every parent comes before its children.
    order, seen = [], set()

    def add(j):
        if j in seen: return
        p = par.get(j)
        if p in jset: add(p)
        seen.add(j); order.append(j)
    for j in joints: add(j)
    parent = [order.index(par[j]) if par.get(j) in jset else -1 for j in order]
    remap = {joints.index(j): k for k, j in enumerate(order)}
    roots = [j for j in order if par.get(j) not in jset]
    return order, [js['nodes'][j]['name'] for j in order], parent, remap, roots[0]


def rest_trs(node):
    return (np.array(node.get('translation', [0, 0, 0]), dtype=float),
            np.array(node.get('rotation', [0, 0, 0, 1]), dtype=float))


def locals_of(js, binc, names, arm, frames=None):
    """Bakes the GLB's first animation (or just its rest pose) for bones [names] at 30 fps."""
    name_to_node = {js['nodes'][i].get('name'): i for i in range(len(js['nodes']))}
    by_node = {}
    if frames is None and js.get('animations'):
        a = js['animations'][0]
        for ch in a['channels']:
            sm = a['samplers'][ch['sampler']]
            by_node.setdefault(ch['target']['node'], {})[ch['target']['path']] = (
                accessor(js, binc, sm['input']).ravel(), accessor(js, binc, sm['output']))
        end = max(t[-1] for d in by_node.values() for (t, v) in d.values())
        frames = int(round(end * FPS)) + 1
    frames = frames or 1
    out = np.zeros((frames, len(names), 7))
    for j, nm in enumerate(names):
        ni = name_to_node[nm]
        rt, rr = rest_trs(js['nodes'][ni])
        tr = by_node.get(ni, {})
        for f in range(frames):
            T, Rq = rt.copy(), rr.copy()
            if 'translation' in tr: T = interp(*tr['translation'], f / FPS, False)
            if 'rotation' in tr: Rq = interp(*tr['rotation'], f / FPS, True)
            out[f, j, :3] = T; out[f, j, 3:] = Rq
    fold_armature(out, arm, root_index=0)
    return out


def global_rots(trs, parent):
    g = np.zeros(trs.shape[:2] + (4,))
    for j in range(trs.shape[1]):
        for f in range(trs.shape[0]):
            g[f, j] = trs[f, j, 3:] if parent[j] < 0 else qmul(g[f, parent[j]], trs[f, j, 3:])
    return g


def qinv(q):
    return np.array([-q[0], -q[1], -q[2], q[3]])


def global_positions(trs, parent):
    """Model-space joint positions of a one-frame pose."""
    g = global_rots(trs, parent)[0]
    p = np.zeros((trs.shape[1], 3))
    for j in range(trs.shape[1]):
        p[j] = trs[0, j, :3] if parent[j] < 0 else p[parent[j]] + qrot(g[parent[j]], trs[0, j, :3])
    return p


def between(a, b):
    """The shortest rotation (quaternion) turning direction a onto direction b."""
    a = a / max(np.linalg.norm(a), 1e-9); b = b / max(np.linalg.norm(b), 1e-9)
    c = np.cross(a, b); w = 1 + np.dot(a, b)
    if w < 1e-6: return np.array([0.0, 1.0, 0.0, 0.0])
    q = np.array([c[0], c[1], c[2], w]); return q / np.linalg.norm(q)


def sample_clip(path, names, parent, base_rest):
    """
    Bakes a clip GLB and retargets it onto the base skeleton through world-space rotations: each bone
    turns from its rest pose exactly as the clip's bone turns from the clip's rest pose. Clips rigged
    separately from the same A-pose mesh have slightly different bone axes; this keeps them exact.
    A different body (another generated soldier) can rest with its limbs at other angles, so each base
    bone is first turned to point the way the clip's rest bone points.
    """
    js, binc = read_glb(path)
    root = next(i for i, n in enumerate(js['nodes']) if n.get('name') == names[0])
    arm = armature_transform(js, root)
    anim = locals_of(js, binc, names, arm)
    rest = locals_of(js, binc, names, arm, frames=1)
    g_anim = global_rots(anim, parent)
    g_rest = global_rots(rest, parent)[0]
    g_base = global_rots(base_rest, parent)[0]
    frames = anim.shape[0]
    out = np.zeros_like(anim)
    hip_scale = base_rest[0, 0, 1] / max(rest[0, 0, 1], 1e-6)
    p_rest = global_positions(rest, parent)
    p_base = global_positions(base_rest, parent)
    align = []
    for j in range(len(names)):
        kids = [k for k in range(len(names)) if parent[k] == j]
        align.append(between(p_base[kids[0]] - p_base[j], p_rest[kids[0]] - p_rest[j]) if kids and parent[j] >= 0
                     else np.array([0.0, 0.0, 0.0, 1.0]))
    for f in range(frames):
        gb = [None] * len(names)
        for j in range(len(names)):
            d = qmul(g_anim[f, j], qinv(g_rest[j]))
            gb[j] = qmul(d, qmul(align[j], g_base[j]))
            local = gb[j] if parent[j] < 0 else qmul(qinv(gb[parent[j]]), gb[j])
            out[f, j, 3:] = local / np.linalg.norm(local)
            out[f, j, :3] = base_rest[0, j, :3]
        out[f, 0, :3] = anim[f, 0, :3] * hip_scale
    return frames, out


def interp(t, v, time, rot):
    if time <= t[0]: return v[0].astype(float)
    if time >= t[-1]: return v[-1].astype(float)
    i = np.searchsorted(t, time) - 1
    k = (time - t[i]) / (t[i + 1] - t[i])
    if rot: return slerp(v[i].astype(float), v[i + 1].astype(float), k)
    return v[i] + (v[i + 1] - v[i]) * k


def fold_armature(trs, arm, root_index):
    """Scales every translation into metres and puts the armature's rotation/offset on the root bone."""
    s, qa, ta = arm
    trs[..., :3] *= s
    for f in range(trs.shape[0]):
        trs[f, root_index, :3] = ta + qrot(qa, trs[f, root_index, :3])
        trs[f, root_index, 3:] = qmul(qa, trs[f, root_index, 3:])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('src'); ap.add_argument('dst')
    ap.add_argument('--clip', action='append', default=[])
    ap.add_argument('--tex', type=int, default=512)
    a = ap.parse_args()
    js, binc = read_glb(a.src)
    order, names, parent, remap, root = skeleton(js)
    arm = armature_transform(js, root)
    nj = len(names)

    # Mesh (skinned meshes ignore their node transform).
    prim = next(n for n in js['nodes'] if 'skin' in n and 'mesh' in n)
    p = js['meshes'][prim['mesh']]['primitives'][0]
    at = p['attributes']
    P = accessor(js, binc, at['POSITION']); N = accessor(js, binc, at['NORMAL'])
    U = accessor(js, binc, at['TEXCOORD_0'])
    J = accessor(js, binc, at['JOINTS_0']).astype(np.int64)
    W = accessor(js, binc, at['WEIGHTS_0']).astype(np.float64)
    J = np.vectorize(lambda k: remap[int(k)])(J)
    W = W / np.maximum(W.sum(1, keepdims=True), 1e-9)
    I = accessor(js, binc, p['indices']).ravel().astype(np.int64)
    V = np.hstack([P, N, U, J.astype(np.float64), W])[I]

    # Rest pose in metres; inverse bind = inverse of the rest-pose bone transform (bind pose == rest pose).
    rest = np.zeros((1, nj, 7))
    for j, ni in enumerate(order):
        T, R = rest_trs(js['nodes'][ni]); rest[0, j, :3] = T; rest[0, j, 3:] = R
    fold_armature(rest, arm, root_index=0)
    gq = [None] * nj; gp = [None] * nj
    ibm = []
    for j in range(nj):
        t, q = rest[0, j, :3], rest[0, j, 3:]
        if parent[j] < 0: gq[j], gp[j] = q, t
        else: gq[j] = qmul(gq[parent[j]], q); gp[j] = gp[parent[j]] + qrot(gq[parent[j]], t)
        M = np.eye(4); M[:3, :3] = qmat(gq[j]); M[:3, 3] = gp[j]
        ibm.append(np.linalg.inv(M))

    # Texture.
    mat = js['materials'][p['material']]
    tex = js['textures'][mat['pbrMetallicRoughness']['baseColorTexture']['index']]
    bv = js['bufferViews'][js['images'][tex['source']]['bufferView']]
    img = Image.open(io.BytesIO(binc[bv.get('byteOffset', 0): bv.get('byteOffset', 0) + bv['byteLength']])).convert('RGB')
    w = min(a.tex, img.width)
    img = img.resize((w, w), Image.LANCZOS)

    clips = []
    for spec in a.clip:
        nm, path = spec.split('=', 1)
        frames, data = sample_clip(path, names, parent, rest)
        clips.append((nm, frames, data))
        print(f'  clip {nm}: {frames} frames ({frames / FPS:.2f} s)')

    buf = io.BytesIO()
    buf.write(b'BLS1'); buf.write(struct.pack('<4i', len(V), nj, len(clips), w))
    buf.write(V.astype('<f4').tobytes())
    for j in range(nj):
        nb = names[j].encode()
        buf.write(struct.pack('<i', parent[j])); buf.write(struct.pack('<B', len(nb))); buf.write(nb)
        buf.write(ibm[j].T.astype('<f4').tobytes())
        buf.write(rest[0, j].astype('<f4').tobytes())
    for nm, frames, data in clips:
        nb = nm.encode()
        buf.write(struct.pack('<B', len(nb))); buf.write(nb)
        buf.write(struct.pack('<fi', FPS, frames)); buf.write(data.astype('<f4').tobytes())
    buf.write(np.asarray(img, dtype=np.uint8).tobytes())
    open(a.dst, 'wb').write(zlib.compress(buf.getvalue(), 9))
    lo, hi = P.min(0), P.max(0)
    print(f'{a.dst}: {len(V) // 3} tris, {nj} bones, {len(clips)} clips, tex {w}, '
          f'size {np.round(hi - lo, 2)}, {os.path.getsize(a.dst) // 1024} KB')
    print('bones:', ' '.join(names))


if __name__ == '__main__':
    main()
