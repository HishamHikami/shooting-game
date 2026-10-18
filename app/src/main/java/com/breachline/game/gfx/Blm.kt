package com.breachline.game.gfx

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * A generated 3D model (weapon) converted by tools/glb2blm.py: triangles with normals and UVs, and its
 * colour texture. Expanded on load into the renderer's normal vertex layout so it draws with the same
 * shader as everything else.
 */
class Blm(
    /** Triangle list in [MeshBuilder] layout (15 floats per vertex). */
    val vertices: FloatArray,
    val texSize: Int,
    /** RGBA, texSize x texSize. */
    val texture: ByteBuffer,
    val min: FloatArray,
    val max: FloatArray,
) {
    val vertexCount get() = vertices.size / MeshBuilder.STRIDE

    companion object {
        fun parse(compressed: ByteArray): Blm {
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
            require(String(magic) == "BLM1") { "not a BLM model" }
            val vCount = b.int
            val iCount = b.int
            val tw = b.int
            val th = b.int
            val min = FloatArray(3) { b.float }
            val max = FloatArray(3) { b.float }
            val src = FloatArray(vCount * 8) { b.float }
            val idx = IntArray(iCount) { b.int }
            val stride = MeshBuilder.STRIDE
            val v = FloatArray(iCount * stride)
            for ((k, i) in idx.withIndex()) {
                val s = i * 8
                val o = k * stride
                v[o] = src[s]; v[o + 1] = src[s + 1]; v[o + 2] = src[s + 2]
                v[o + 3] = src[s + 3]; v[o + 4] = src[s + 4]; v[o + 5] = src[s + 5]
                v[o + 6] = 1f; v[o + 7] = 1f; v[o + 8] = 1f      // white albedo: the texture gives the colour
                v[o + 9] = 0f; v[o + 10] = 0f; v[o + 11] = 0f    // no baked light: lit like other moving things
                v[o + 12] = src[s + 6]; v[o + 13] = src[s + 7]; v[o + 14] = 0f
            }
            require(tw == th) { "square textures only" }
            val rgba = ByteBuffer.allocateDirect(tw * th * 4).order(ByteOrder.nativeOrder())
            for (p in 0 until tw * th) {
                rgba.put(b.get()); rgba.put(b.get()); rgba.put(b.get()); rgba.put(255.toByte())
            }
            rgba.position(0)
            return Blm(v, tw, rgba, min, max)
        }
    }
}
