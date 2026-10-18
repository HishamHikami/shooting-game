package com.breachline.game.gfx

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds triangle lists. Vertex layout (15 floats): position 3, normal 3, albedo colour 3,
 * baked light 3, uv 2, texture layer 1.
 */
class MeshBuilder(initial: Int = 1 shl 16) {
    var data = FloatArray(initial)
        private set
    var floats = 0
        private set
    val vertexCount get() = floats / STRIDE

    /** Returns baked light for a point and normal; default is no baked light (dynamic objects). */
    var light: (Float, Float, Float, Float, Float, Float) -> Triple<Float, Float, Float> = { _, _, _, _, _, _ -> NO_LIGHT }

    fun clear() { floats = 0 }

    private fun ensure(n: Int) {
        if (floats + n > data.size) data = data.copyOf(maxOf(data.size * 2, floats + n))
    }

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, color: Int, u: Float, v: Float, layer: Tex) {
        ensure(STRIDE)
        val l = light(x, y, z, nx, ny, nz)
        val d = data
        var i = floats
        d[i++] = x; d[i++] = y; d[i++] = z
        d[i++] = nx; d[i++] = ny; d[i++] = nz
        d[i++] = ((color shr 16) and 255) / 255f; d[i++] = ((color shr 8) and 255) / 255f; d[i++] = (color and 255) / 255f
        d[i++] = l.first; d[i++] = l.second; d[i++] = l.third
        d[i++] = u; d[i++] = v; d[i++] = layer.ordinal.toFloat()
        floats = i
    }

    /**
     * A flat rectangle o, o+u, o+u+v, o+v facing along normal n, split into [su] x [sv] cells so baked
     * light can vary across it. Winding is fixed up automatically. UVs are in metres / tex.scale,
     * or 0..1 across the face when [unitUv] is set.
     */
    fun face(
        ox: Float, oy: Float, oz: Float,
        ux: Float, uy: Float, uz: Float,
        vx: Float, vy: Float, vz: Float,
        nx: Float, ny: Float, nz: Float,
        color: Int, tex: Tex, unitUv: Boolean = false, su: Int = 1, sv: Int = 1,
    ) {
        val cx = uy * vz - uz * vy
        val cy = uz * vx - ux * vz
        val cz = ux * vy - uy * vx
        val flip = cx * nx + cy * ny + cz * nz < 0f
        val ul = sqrt(ux * ux + uy * uy + uz * uz)
        val vl = sqrt(vx * vx + vy * vy + vz * vz)
        for (j in 0 until sv) for (i in 0 until su) {
            val a0 = i / su.toFloat(); val a1 = (i + 1) / su.toFloat()
            val b0 = j / sv.toFloat(); val b1 = (j + 1) / sv.toFloat()
            val corners = arrayOf(floatArrayOf(a0, b0), floatArrayOf(a1, b0), floatArrayOf(a1, b1), floatArrayOf(a0, b1))
            val order = if (flip) intArrayOf(0, 3, 2, 0, 2, 1) else intArrayOf(0, 1, 2, 0, 2, 3)
            for (k in order) {
                val a = corners[k][0]
                val b = corners[k][1]
                val px = ox + ux * a + vx * b
                val py = oy + uy * a + vy * b
                val pz = oz + uz * a + vz * b
                val tu: Float
                val tv: Float
                if (unitUv) { tu = a; tv = 1f - b } else {
                    // World-space mapping along the face's own axes, so textures line up between tiles.
                    tu = (px * ux + py * uy + pz * uz) / ul / tex.scale
                    tv = -(px * vx + py * vy + pz * vz) / vl / tex.scale
                }
                vertex(px, py, pz, nx, ny, nz, color, tu, tv, tex)
            }
        }
    }

    /** Axis-aligned box from (x0,y0,z0) to (x1,y1,z1). */
    fun box(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        color: Int, tex: Tex, unitUv: Boolean = false, bottom: Boolean = false,
    ) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        face(x0, y1, z0, dx, 0f, 0f, 0f, 0f, dz, 0f, 1f, 0f, color, tex, unitUv)            // top
        if (bottom) face(x0, y0, z0, dx, 0f, 0f, 0f, 0f, dz, 0f, -1f, 0f, color, tex, unitUv)
        face(x0, y0, z0, dx, 0f, 0f, 0f, dy, 0f, 0f, 0f, -1f, color, tex, unitUv)            // -z
        face(x0, y0, z1, dx, 0f, 0f, 0f, dy, 0f, 0f, 0f, 1f, color, tex, unitUv)             // +z
        face(x0, y0, z0, 0f, 0f, dz, 0f, dy, 0f, -1f, 0f, 0f, color, tex, unitUv)            // -x
        face(x1, y0, z0, 0f, 0f, dz, 0f, dy, 0f, 1f, 0f, 0f, color, tex, unitUv)             // +x
    }

    fun toArray(): FloatArray = data.copyOf(floats)

    companion object {
        const val STRIDE = 15
        val NO_LIGHT = Triple(0f, 0f, 0f)

        /** A unit cube centred on the origin with 0..1 UVs per face, used for every moving part. */
        fun unitCube(): FloatArray {
            val b = MeshBuilder(1024)
            b.box(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, -1, Tex.WHITE, unitUv = true, bottom = true)
            return b.toArray()
        }

        fun approx(a: Float, b: Float) = abs(a - b) < 1e-4f

        /** One triangle with per-vertex normals, wound so it faces outward along its normals. */
        private fun MeshBuilder.tri(p: Array<FloatArray>, n: Array<FloatArray>, uv: Array<FloatArray>) {
            val ax = p[1][0] - p[0][0]; val ay = p[1][1] - p[0][1]; val az = p[1][2] - p[0][2]
            val bx = p[2][0] - p[0][0]; val by = p[2][1] - p[0][1]; val bz = p[2][2] - p[0][2]
            val cx = ay * bz - az * by; val cy = az * bx - ax * bz; val cz = ax * by - ay * bx
            val nx = n[0][0] + n[1][0] + n[2][0]; val ny = n[0][1] + n[1][1] + n[2][1]; val nz = n[0][2] + n[1][2] + n[2][2]
            val order = if (cx * nx + cy * ny + cz * nz < 0f) intArrayOf(0, 2, 1) else intArrayOf(0, 1, 2)
            for (k in order) vertex(p[k][0], p[k][1], p[k][2], n[k][0], n[k][1], n[k][2], -1, uv[k][0], uv[k][1], Tex.WHITE)
        }

        /**
         * A smooth sphere of diameter 1 centred on the origin (scaled into heads, joints and the like),
         * or just its top half when [dome] is set (helmets, caps, hair).
         */
        fun sphere(seg: Int = 16, rings: Int = 10, dome: Boolean = false): FloatArray {
            val b = MeshBuilder(seg * rings * 6 * STRIDE + 64)
            val r0 = if (dome) rings / 2 else 0
            fun pt(i: Int, j: Int): FloatArray {
                val th = Math.PI * j / rings
                val ph = 2 * Math.PI * i / seg
                return floatArrayOf((sin(th) * cos(ph)).toFloat() * 0.5f, cos(th).toFloat() * 0.5f, (sin(th) * sin(ph)).toFloat() * 0.5f)
            }
            fun nrm(v: FloatArray) = floatArrayOf(v[0] * 2f, v[1] * 2f, v[2] * 2f)
            val rEnd = if (dome) rings / 2 else rings
            for (j in 0 until rEnd) for (i in 0 until seg) {
                val a = pt(i, j); val c = pt(i + 1, j); val d = pt(i + 1, j + 1); val e = pt(i, j + 1)
                val uv = { k: Int, l: Int -> floatArrayOf(k / seg.toFloat(), l / rings.toFloat()) }
                b.tri(arrayOf(a, c, d), arrayOf(nrm(a), nrm(c), nrm(d)), arrayOf(uv(i, j), uv(i + 1, j), uv(i + 1, j + 1)))
                b.tri(arrayOf(a, d, e), arrayOf(nrm(a), nrm(d), nrm(e)), arrayOf(uv(i, j), uv(i + 1, j + 1), uv(i, j + 1)))
            }
            if (r0 > 0 || dome) {
                // Close the dome's underside so it looks solid from below.
                val ring = rEnd
                for (i in 0 until seg) {
                    val a = pt(i, ring); val c = pt(i + 1, ring)
                    val down = floatArrayOf(0f, -1f, 0f)
                    b.tri(arrayOf(floatArrayOf(0f, a[1], 0f), c, a), arrayOf(down, down, down),
                        arrayOf(floatArrayOf(0.5f, 0.5f), floatArrayOf(0f, 0f), floatArrayOf(1f, 0f)))
                }
            }
            return b.toArray()
        }

        /**
         * A smooth tapered cylinder along +x from x = -0.5 (radius 0.5) to x = 0.5 (radius 0.5 * [taper]),
         * with closed ends: arms, legs, necks and the torso.
         */
        fun frustum(taper: Float, seg: Int = 14): FloatArray {
            val b = MeshBuilder(seg * 12 * STRIDE + 64)
            val r0 = 0.5f
            val r1 = 0.5f * taper
            // Side normals lean along the axis by the slope of the taper.
            val slope = (r0 - r1)
            val nl = sqrt(1f + slope * slope)
            fun ring(i: Int, x: Float, r: Float): FloatArray {
                val ph = 2 * Math.PI * i / seg
                return floatArrayOf(x, (cos(ph) * r).toFloat(), (sin(ph) * r).toFloat())
            }
            fun side(i: Int): FloatArray {
                val ph = 2 * Math.PI * i / seg
                return floatArrayOf(slope / nl, (cos(ph) / nl).toFloat(), (sin(ph) / nl).toFloat())
            }
            for (i in 0 until seg) {
                val a = ring(i, -0.5f, r0); val c = ring(i + 1, -0.5f, r0); val d = ring(i + 1, 0.5f, r1); val e = ring(i, 0.5f, r1)
                val u0 = i / seg.toFloat(); val u1 = (i + 1) / seg.toFloat()
                b.tri(arrayOf(a, c, d), arrayOf(side(i), side(i + 1), side(i + 1)), arrayOf(floatArrayOf(u0, 0f), floatArrayOf(u1, 0f), floatArrayOf(u1, 1f)))
                b.tri(arrayOf(a, d, e), arrayOf(side(i), side(i + 1), side(i)), arrayOf(floatArrayOf(u0, 0f), floatArrayOf(u1, 1f), floatArrayOf(u0, 1f)))
                // End caps.
                val back = floatArrayOf(-1f, 0f, 0f)
                val front = floatArrayOf(1f, 0f, 0f)
                val z = floatArrayOf(0.5f, 0.5f)
                b.tri(arrayOf(floatArrayOf(-0.5f, 0f, 0f), a, c), arrayOf(back, back, back), arrayOf(z, z, z))
                b.tri(arrayOf(floatArrayOf(0.5f, 0f, 0f), d, e), arrayOf(front, front, front), arrayOf(z, z, z))
            }
            return b.toArray()
        }
    }
}
