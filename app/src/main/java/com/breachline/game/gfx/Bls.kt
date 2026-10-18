package com.breachline.game.gfx

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * A generated, rigged and animated character converted by tools/glb2skin.py: a mesh with bone weights,
 * its skeleton, animation clips by name, and its colour texture.
 */
class Bls(
    /** Triangle list, [STRIDE] floats per vertex: position 3, normal 3, uv 2, bone indices 4, weights 4. */
    val vertices: FloatArray,
    val skeleton: Skeleton,
    val clips: Map<String, Clip>,
    val texSize: Int,
    val texture: ByteBuffer,
) {
    val vertexCount get() = vertices.size / STRIDE

    companion object {
        const val STRIDE = 16

        fun parse(compressed: ByteArray): Bls {
            val inf = Inflater()
            inf.setInput(compressed)
            val out = ByteArrayOutputStream(compressed.size * 3)
            val chunk = ByteArray(1 shl 16)
            while (!inf.finished()) {
                val n = inf.inflate(chunk)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                out.write(chunk, 0, n)
            }
            inf.end()
            val b = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            require(String(magic) == "BLS1") { "not a BLS character" }
            val nv = b.int
            val nj = b.int
            val nc = b.int
            val ts = b.int
            val v = FloatArray(nv * STRIDE) { b.float }
            fun name(): String { val l = b.get().toInt() and 255; return String(ByteArray(l).also { b.get(it) }) }
            val names = ArrayList<String>()
            val parent = IntArray(nj)
            val ibm = FloatArray(nj * 16)
            val rt = FloatArray(nj * 3)
            val rr = FloatArray(nj * 4)
            for (j in 0 until nj) {
                parent[j] = b.int
                names.add(name())
                for (k in 0 until 16) ibm[j * 16 + k] = b.float
                for (k in 0 until 3) rt[j * 3 + k] = b.float
                for (k in 0 until 4) rr[j * 4 + k] = b.float
            }
            val clips = HashMap<String, Clip>()
            repeat(nc) {
                val nm = name()
                val fps = b.float
                val frames = b.int
                val t = FloatArray(frames * nj * 3)
                val r = FloatArray(frames * nj * 4)
                for (f in 0 until frames) for (j in 0 until nj) {
                    val i = f * nj + j
                    for (k in 0 until 3) t[i * 3 + k] = b.float
                    for (k in 0 until 4) r[i * 4 + k] = b.float
                }
                clips[nm] = Clip(nm, fps, frames, t, r)
            }
            val rgba = ByteBuffer.allocateDirect(ts * ts * 4).order(ByteOrder.nativeOrder())
            for (p in 0 until ts * ts) { rgba.put(b.get()); rgba.put(b.get()); rgba.put(b.get()); rgba.put(255.toByte()) }
            rgba.position(0)
            return Bls(v, Skeleton(names, parent, ibm, rt, rr), clips, ts, rgba)
        }
    }
}
