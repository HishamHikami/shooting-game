package com.breachline.game.gfx

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Column-major 4x4 matrices in plain float arrays (OpenGL layout). */
object Mat4 {
    fun identity(m: FloatArray = FloatArray(16)): FloatArray {
        m.fill(0f)
        m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f
        return m
    }

    /** out = a * b (out may not alias a or b). */
    fun mul(out: FloatArray, a: FloatArray, b: FloatArray): FloatArray {
        for (c in 0 until 4) for (r in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
            out[c * 4 + r] = s
        }
        return out
    }

    fun perspective(m: FloatArray, fovY: Float, aspect: Float, near: Float, far: Float): FloatArray {
        val f = 1f / tan(fovY / 2f)
        m.fill(0f)
        m[0] = f / aspect
        m[5] = f
        m[10] = (far + near) / (near - far)
        m[11] = -1f
        m[14] = 2f * far * near / (near - far)
        return m
    }

    fun lookAt(m: FloatArray, ex: Float, ey: Float, ez: Float, cx: Float, cy: Float, cz: Float, ux: Float, uy: Float, uz: Float): FloatArray {
        var fx = cx - ex; var fy = cy - ey; var fz = cz - ez
        var l = sqrt(fx * fx + fy * fy + fz * fz)
        fx /= l; fy /= l; fz /= l
        var sx = fy * uz - fz * uy; var sy = fz * ux - fx * uz; var sz = fx * uy - fy * ux
        l = sqrt(sx * sx + sy * sy + sz * sz)
        sx /= l; sy /= l; sz /= l
        val vx = sy * fz - sz * fy; val vy = sz * fx - sx * fz; val vz = sx * fy - sy * fx
        m[0] = sx; m[1] = vx; m[2] = -fx; m[3] = 0f
        m[4] = sy; m[5] = vy; m[6] = -fy; m[7] = 0f
        m[8] = sz; m[9] = vz; m[10] = -fz; m[11] = 0f
        m[12] = -(sx * ex + sy * ey + sz * ez)
        m[13] = -(vx * ex + vy * ey + vz * ez)
        m[14] = fx * ex + fy * ey + fz * ez
        m[15] = 1f
        return m
    }
}

/** A small matrix stack for building model transforms of body parts. */
class Xform {
    val m = Mat4.identity()
    private val tmp = FloatArray(16)
    private val op = FloatArray(16)
    private val stack = ArrayList<FloatArray>()

    fun reset(): Xform { Mat4.identity(m); stack.clear(); return this }
    fun push(): Xform { stack.add(m.copyOf()); return this }
    fun pop(): Xform { stack.removeAt(stack.size - 1).copyInto(m); return this }

    private fun apply() { Mat4.mul(tmp, m, op); tmp.copyInto(m) }

    fun translate(x: Float, y: Float, z: Float): Xform {
        Mat4.identity(op); op[12] = x; op[13] = y; op[14] = z; apply(); return this
    }

    fun scale(x: Float, y: Float, z: Float): Xform {
        Mat4.identity(op); op[0] = x; op[5] = y; op[10] = z; apply(); return this
    }

    /** Rotation about +Y (right-handed). */
    fun rotY(a: Float): Xform {
        Mat4.identity(op); val c = cos(a); val s = sin(a)
        op[0] = c; op[2] = -s; op[8] = s; op[10] = c; apply(); return this
    }

    fun rotX(a: Float): Xform {
        Mat4.identity(op); val c = cos(a); val s = sin(a)
        op[5] = c; op[6] = s; op[9] = -s; op[10] = c; apply(); return this
    }

    fun rotZ(a: Float): Xform {
        Mat4.identity(op); val c = cos(a); val s = sin(a)
        op[0] = c; op[1] = s; op[4] = -s; op[5] = c; apply(); return this
    }
}
