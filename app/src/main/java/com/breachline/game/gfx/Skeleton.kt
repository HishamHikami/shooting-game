package com.breachline.game.gfx

import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A character's bones: names, parents (always listed before their children), the inverse bind matrices
 * that take the mesh into each bone's space, and the rest pose (local translation and rotation).
 */
class Skeleton(
    val names: List<String>,
    val parent: IntArray,
    val invBind: FloatArray,
    val restT: FloatArray,
    val restR: FloatArray,
) {
    val n get() = names.size
    fun find(vararg candidates: String): Int {
        for (c in candidates) {
            val i = names.indexOfFirst { it.equals(c, ignoreCase = true) || it.endsWith(":$c", ignoreCase = true) }
            if (i >= 0) return i
        }
        return -1
    }
}

/** An animation baked at a fixed frame rate: per frame, per bone, local translation (3) and rotation (4). */
class Clip(val name: String, val fps: Float, val frames: Int, val t: FloatArray, val r: FloatArray) {
    val duration get() = (frames - 1) / fps
}

/** One character's current pose: local bone transforms, then their model-space results and skin matrices. */
class Pose(n: Int) {
    val t = FloatArray(n * 3)
    val r = FloatArray(n * 4)
    /** Model-space rotation (quaternion) and position of each bone. */
    val gq = FloatArray(n * 4)
    val gp = FloatArray(n * 3)
    /** What the shader gets: model-space bone matrix × inverse bind matrix. */
    val skin = FloatArray(n * 16)
}

object Anim {
    /** The clip's pose at [time] seconds into it (looping, or held on the last frame). */
    fun sample(sk: Skeleton, clip: Clip, time: Float, loop: Boolean, out: Pose) {
        val n = sk.n
        val f = if (loop) ((time * clip.fps) % (clip.frames - 1)).let { if (it < 0) it + clip.frames - 1 else it }
        else min(time * clip.fps, (clip.frames - 1).toFloat())
        val f0 = f.toInt().coerceIn(0, clip.frames - 1)
        val f1 = min(f0 + 1, clip.frames - 1)
        val k = f - f0
        for (j in 0 until n) {
            val a = (f0 * n + j)
            val b = (f1 * n + j)
            for (c in 0 until 3) out.t[j * 3 + c] = clip.t[a * 3 + c] + (clip.t[b * 3 + c] - clip.t[a * 3 + c]) * k
            slerp(clip.r, a * 4, clip.r, b * 4, k, out.r, j * 4)
        }
    }

    /** Mixes [b] into [a] by [k] (0 = all a, 1 = all b). */
    fun blend(a: Pose, b: Pose, k: Float, n: Int) {
        for (j in 0 until n) {
            for (c in 0 until 3) a.t[j * 3 + c] += (b.t[j * 3 + c] - a.t[j * 3 + c]) * k
            slerp(a.r, j * 4, b.r, j * 4, k, a.r, j * 4)
        }
    }

    /** Model-space bone rotations and positions from the local pose. */
    fun globals(sk: Skeleton, p: Pose) {
        val tmp = FloatArray(3)
        for (j in 0 until sk.n) {
            val par = sk.parent[j]
            if (par < 0) {
                for (c in 0 until 4) p.gq[j * 4 + c] = p.r[j * 4 + c]
                for (c in 0 until 3) p.gp[j * 3 + c] = p.t[j * 3 + c]
            } else {
                qmul(p.gq, par * 4, p.r, j * 4, p.gq, j * 4)
                rotate(p.gq, par * 4, p.t[j * 3], p.t[j * 3 + 1], p.t[j * 3 + 2], tmp)
                for (c in 0 until 3) p.gp[j * 3 + c] = p.gp[par * 3 + c] + tmp[c]
            }
        }
    }

    /** The matrices the skinning shader needs. */
    fun skin(sk: Skeleton, p: Pose) {
        val m = FloatArray(16)
        val out = FloatArray(16)
        for (j in 0 until sk.n) {
            matrix(p.gq, j * 4, p.gp[j * 3], p.gp[j * 3 + 1], p.gp[j * 3 + 2], m)
            for (c in 0 until 4) for (r in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += m[k * 4 + r] * sk.invBind[j * 16 + c * 4 + k]
                out[c * 4 + r] = s
            }
            out.copyInto(p.skin, j * 16)
        }
    }

    /**
     * Two-bone IK: turns [upper] and [lower] so that the palm (point [palm], in [hand]'s bone space) reaches
     * (tx, ty, tz) in model space, bending towards the pole direction (px, py, pz). Updates the pose's globals.
     */
    fun reach(sk: Skeleton, p: Pose, upper: Int, lower: Int, hand: Int, palm: FloatArray, tx: Float, ty: Float, tz: Float, px: Float, py: Float, pz: Float) {
        if (upper < 0 || lower < 0 || hand < 0) return
        val s = vec(p.gp, upper); val e = vec(p.gp, lower); val h = end(p, hand, palm)
        val l1 = dist(s, e); val l2 = dist(e, h)
        var dx = tx - s[0]; var dy = ty - s[1]; var dz = tz - s[2]
        val dl = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        dx /= dl; dy /= dl; dz /= dl
        val d = dl.coerceIn(abs(l1 - l2) + 1e-3f, (l1 + l2) * 0.999f)
        val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
        val hh = sqrt(max(0f, l1 * l1 - along * along))
        var qx = px; var qy = py; var qz = pz
        val dot = qx * dx + qy * dy + qz * dz
        qx -= dot * dx; qy -= dot * dy; qz -= dot * dz
        val ql = sqrt(qx * qx + qy * qy + qz * qz).coerceAtLeast(1e-5f)
        val e2 = floatArrayOf(s[0] + dx * along + qx / ql * hh, s[1] + dy * along + qy / ql * hh, s[2] + dz * along + qz / ql * hh)
        turn(sk, p, upper, floatArrayOf(e[0] - s[0], e[1] - s[1], e[2] - s[2]), floatArrayOf(e2[0] - s[0], e2[1] - s[1], e2[2] - s[2]))
        globals(sk, p)
        val e3 = vec(p.gp, lower); val h3 = end(p, hand, palm)
        val t2 = floatArrayOf(s[0] + dx * d - e3[0], s[1] + dy * d - e3[1], s[2] + dz * d - e3[2])
        turn(sk, p, lower, floatArrayOf(h3[0] - e3[0], h3[1] - e3[1], h3[2] - e3[2]), t2)
        globals(sk, p)
    }

    /**
     * Crouches the posed body: the hips go down to [hipY] (if they're higher) and back a little, the body
     * leans forward by [lean] radians, and each leg ([legs]: thigh, shin, foot, for both sides) bends at
     * the knee so its foot stays where the clip put it, flat as before. [k] eases it in (0 = off, 1 = full).
     */
    fun crouch(sk: Skeleton, p: Pose, hips: Int, legs: IntArray, hipY: Float, lean: Float, k: Float) {
        if (k <= 0f || hips < 0 || legs.any { it < 0 }) return
        val sides = legs.size / 3
        val feet = FloatArray(sides * 3)
        val feetQ = FloatArray(sides * 4)
        for (s in 0 until sides) {
            val f = legs[s * 3 + 2]
            for (c in 0 until 3) feet[s * 3 + c] = p.gp[f * 3 + c]
            for (c in 0 until 4) feetQ[s * 4 + c] = p.gq[f * 4 + c]
        }
        val drop = max(0f, p.t[hips * 3 + 1] - hipY) * k
        p.t[hips * 3 + 1] -= drop
        p.t[hips * 3 + 2] -= drop * 0.35f
        // Lean forward: a turn about the body's sideways (X) axis, in model space.
        val a = lean * k * 0.5f
        val q = floatArrayOf(sin(a), 0f, 0f, kotlin.math.cos(a))
        val r = p.r.copyOfRange(hips * 4, hips * 4 + 4)
        qmul(q, 0, r, 0, p.r, hips * 4)
        globals(sk, p)
        val none = FloatArray(3)
        for (s in 0 until sides) {
            val up = legs[s * 3]; val low = legs[s * 3 + 1]; val f = legs[s * 3 + 2]
            // Knees forward and a little out.
            val out = if (p.gp[up * 3] > p.gp[hips * 3]) 0.25f else -0.25f
            reach(sk, p, up, low, f, none, feet[s * 3], feet[s * 3 + 1], feet[s * 3 + 2], out, 0f, 1f)
            // The foot keeps its own turn rather than following the shin.
            val par = sk.parent[f]
            val inv = floatArrayOf(-p.gq[par * 4], -p.gq[par * 4 + 1], -p.gq[par * 4 + 2], p.gq[par * 4 + 3])
            qmul(inv, 0, feetQ, s * 4, p.r, f * 4)
            globals(sk, p)
        }
    }

    /** Model-space position of [off] given in bone [j]'s space. */
    fun end(p: Pose, j: Int, off: FloatArray): FloatArray {
        val r = FloatArray(3)
        rotate(p.gq, j * 4, off[0], off[1], off[2], r)
        return floatArrayOf(p.gp[j * 3] + r[0], p.gp[j * 3 + 1] + r[1], p.gp[j * 3 + 2] + r[2])
    }

    /** Rotates bone [j] in model space so that direction [from] points along [to]. */
    private fun turn(sk: Skeleton, p: Pose, j: Int, from: FloatArray, to: FloatArray) {
        val q = between(from, to)
        val g = FloatArray(4)
        qmul(q, 0, p.gq, j * 4, g, 0)
        val par = sk.parent[j]
        if (par < 0) { g.copyInto(p.r, j * 4); return }
        val inv = floatArrayOf(-p.gq[par * 4], -p.gq[par * 4 + 1], -p.gq[par * 4 + 2], p.gq[par * 4 + 3])
        qmul(inv, 0, g, 0, p.r, j * 4)
    }

    // ---- quaternion helpers (x, y, z, w)

    private fun abs(v: Float) = if (v < 0) -v else v
    private fun vec(a: FloatArray, j: Int) = floatArrayOf(a[j * 3], a[j * 3 + 1], a[j * 3 + 2])
    private fun dist(a: FloatArray, b: FloatArray): Float {
        val x = a[0] - b[0]; val y = a[1] - b[1]; val z = a[2] - b[2]
        return sqrt(x * x + y * y + z * z)
    }

    fun qmul(a: FloatArray, ao: Int, b: FloatArray, bo: Int, out: FloatArray, oo: Int) {
        val ax = a[ao]; val ay = a[ao + 1]; val az = a[ao + 2]; val aw = a[ao + 3]
        val bx = b[bo]; val by = b[bo + 1]; val bz = b[bo + 2]; val bw = b[bo + 3]
        out[oo] = aw * bx + ax * bw + ay * bz - az * by
        out[oo + 1] = aw * by - ax * bz + ay * bw + az * bx
        out[oo + 2] = aw * bz + ax * by - ay * bx + az * bw
        out[oo + 3] = aw * bw - ax * bx - ay * by - az * bz
    }

    fun rotate(q: FloatArray, o: Int, vx: Float, vy: Float, vz: Float, out: FloatArray) {
        val x = q[o]; val y = q[o + 1]; val z = q[o + 2]; val w = q[o + 3]
        // v + 2w(q × v) + 2 q × (q × v)
        val cx = y * vz - z * vy; val cy = z * vx - x * vz; val cz = x * vy - y * vx
        val ccx = y * cz - z * cy; val ccy = z * cx - x * cz; val ccz = x * cy - y * cx
        out[0] = vx + 2f * (w * cx + ccx); out[1] = vy + 2f * (w * cy + ccy); out[2] = vz + 2f * (w * cz + ccz)
    }

    private fun between(a: FloatArray, b: FloatArray): FloatArray {
        val al = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).coerceAtLeast(1e-6f)
        val bl = sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]).coerceAtLeast(1e-6f)
        val ax = a[0] / al; val ay = a[1] / al; val az = a[2] / al
        val bx = b[0] / bl; val by = b[1] / bl; val bz = b[2] / bl
        var x = ay * bz - az * by; var y = az * bx - ax * bz; var z = ax * by - ay * bx
        var w = 1f + ax * bx + ay * by + az * bz
        if (w < 1e-5f) { x = 0f; y = 1f; z = 0f; w = 0f }
        val l = sqrt(x * x + y * y + z * z + w * w)
        return floatArrayOf(x / l, y / l, z / l, w / l)
    }

    private fun slerp(a: FloatArray, ao: Int, b: FloatArray, bo: Int, k: Float, out: FloatArray, oo: Int) {
        var bx = b[bo]; var by = b[bo + 1]; var bz = b[bo + 2]; var bw = b[bo + 3]
        val ax = a[ao]; val ay = a[ao + 1]; val az = a[ao + 2]; val aw = a[ao + 3]
        var cos = ax * bx + ay * by + az * bz + aw * bw
        if (cos < 0f) { cos = -cos; bx = -bx; by = -by; bz = -bz; bw = -bw }
        val wa: Float
        val wb: Float
        if (cos > 0.9995f) { wa = 1f - k; wb = k } else {
            val th = acos(cos)
            val st = sin(th)
            wa = sin((1f - k) * th) / st; wb = sin(k * th) / st
        }
        var x = ax * wa + bx * wb; var y = ay * wa + by * wb; var z = az * wa + bz * wb; var w = aw * wa + bw * wb
        val l = sqrt(x * x + y * y + z * z + w * w).coerceAtLeast(1e-6f)
        out[oo] = x / l; out[oo + 1] = y / l; out[oo + 2] = z / l; out[oo + 3] = w / l
    }

    /** Column-major matrix from rotation q and translation (x, y, z). */
    private fun matrix(q: FloatArray, o: Int, px: Float, py: Float, pz: Float, m: FloatArray) {
        val x = q[o]; val y = q[o + 1]; val z = q[o + 2]; val w = q[o + 3]
        m[0] = 1 - 2 * (y * y + z * z); m[1] = 2 * (x * y + z * w); m[2] = 2 * (x * z - y * w); m[3] = 0f
        m[4] = 2 * (x * y - z * w); m[5] = 1 - 2 * (x * x + z * z); m[6] = 2 * (y * z + x * w); m[7] = 0f
        m[8] = 2 * (x * z + y * w); m[9] = 2 * (y * z - x * w); m[10] = 1 - 2 * (x * x + y * y); m[11] = 0f
        m[12] = px; m[13] = py; m[14] = pz; m[15] = 1f
    }
}
