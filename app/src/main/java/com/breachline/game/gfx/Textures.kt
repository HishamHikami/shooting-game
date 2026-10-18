package com.breachline.game.gfx

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** Texture layers in the array texture. Surfaces are UV-mapped in metres, so one layer repeat = [Tex.scale] metres. */
enum class Tex(val scale: Float) {
    WHITE(1f), CONCRETE(2f), WOOD(2f), CARPET(2f), MARBLE(2f), GRASS(2f), PATH(2f), ASPHALT(3f), EXTRACT(1f),
    PLASTER(2f), BRICK(2f), CRATE(1f), DESK(1f), HEDGE(1f), CEILING(2f), DOOR(1f), METAL(1f), GLASS(1f), SKIN(1f),
    SAND(3f), DIRT(2f), STUCCO(2f),
}

/** Paints every texture layer procedurally, so the game needs no image files. */
object Textures {
    const val SIZE = 128

    fun build(): Array<IntArray> = Tex.values().map { paint(it) }.toTypedArray()

    private fun rgb(r: Int, g: Int, b: Int, a: Int = 255) =
        (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun shade(c: Int, k: Float) = rgb(
        (((c shr 16) and 255) * k).toInt(), (((c shr 8) and 255) * k).toInt(), ((c and 255) * k).toInt(), (c ushr 24))

    /** Tileable value noise in 0..1. */
    private class Noise(seed: Int, val cells: Int) {
        private val v = FloatArray(cells * cells).also { val r = Random(seed); for (i in it.indices) it[i] = r.nextFloat() }
        fun at(x: Float, y: Float): Float {
            val fx = x * cells
            val fy = y * cells
            val x0 = floor(fx).toInt()
            val y0 = floor(fy).toInt()
            val tx = fx - x0
            val ty = fy - y0
            fun g(i: Int, j: Int) = v[((j % cells + cells) % cells) * cells + ((i % cells + cells) % cells)]
            val sx = tx * tx * (3 - 2 * tx)
            val sy = ty * ty * (3 - 2 * ty)
            val a = g(x0, y0) + (g(x0 + 1, y0) - g(x0, y0)) * sx
            val b = g(x0, y0 + 1) + (g(x0 + 1, y0 + 1) - g(x0, y0 + 1)) * sx
            return a + (b - a) * sy
        }
    }

    private fun fbm(n: List<Noise>, u: Float, v: Float): Float {
        var s = 0f
        var amp = 0.5f
        var tot = 0f
        for (k in n) { s += k.at(u, v) * amp; tot += amp; amp *= 0.5f }
        return s / tot
    }

    private fun paint(t: Tex): IntArray {
        val n = SIZE
        val px = IntArray(n * n)
        val noise = listOf(Noise(t.ordinal * 7 + 1, 4), Noise(t.ordinal * 7 + 2, 8), Noise(t.ordinal * 7 + 3, 16), Noise(t.ordinal * 7 + 4, 32))
        val rnd = Random(t.ordinal * 31 + 5)
        val plankShade = FloatArray(16) { 0.85f + rnd.nextFloat() * 0.3f }
        val plankJoint = FloatArray(16) { rnd.nextFloat() }
        for (y in 0 until n) for (x in 0 until n) {
            val u = x / n.toFloat()
            val v = y / n.toFloat()
            val f = fbm(noise, u, v)
            val fine = noise[3].at(u * 2f, v * 2f)
            px[y * n + x] = when (t) {
                Tex.WHITE, Tex.SKIN -> rgb(255, 255, 255)
                Tex.CONCRETE -> shade(rgb(150, 152, 150), 0.8f + f * 0.35f)
                Tex.WOOD -> {
                    val rows = 8
                    val row = (v * rows).toInt()
                    val inRow = v * rows - row
                    val grain = 0.9f + 0.1f * sin((u * 40f + fine * 6f).toDouble()).toFloat()
                    var c = shade(rgb(140, 96, 60), plankShade[row] * grain * (0.9f + f * 0.2f))
                    if (inRow < 0.06f || abs(u - plankJoint[row]) < 0.006f) c = shade(c, 0.55f)
                    c
                }
                Tex.CARPET -> shade(rgb(70, 84, 108), 0.85f + fine * 0.3f + f * 0.1f)
                Tex.MARBLE -> {
                    val check = ((u * 2).toInt() + (v * 2).toInt()) % 2 == 0
                    val vein = (1f - abs(sin(((u + v) * 9f + f * 7f).toDouble()).toFloat())).let { it * it * it * it * it * it }
                    val base = if (check) rgb(214, 208, 196) else rgb(178, 170, 156)
                    val c = shade(base, 0.95f + f * 0.1f - vein * 0.25f)
                    val edge = (u * 2) % 1f < 0.01f || (v * 2) % 1f < 0.01f
                    if (edge) shade(c, 0.8f) else c
                }
                Tex.GRASS -> {
                    val blade = fine * 0.5f + noise[2].at(u * 4, v * 4) * 0.5f
                    shade(rgb(78, 112, 52), 0.7f + blade * 0.55f + f * 0.1f)
                }
                Tex.PATH -> {
                    val gu = (u * 4) % 1f
                    val gv = (v * 4 + if ((u * 4).toInt() % 2 == 0) 0f else 0.5f) % 1f
                    val gap = gu < 0.05f || gv < 0.05f
                    if (gap) rgb(90, 86, 76) else shade(rgb(176, 166, 144), 0.85f + f * 0.25f)
                }
                Tex.ASPHALT -> shade(rgb(64, 66, 70), 0.8f + fine * 0.35f + f * 0.1f)
                Tex.EXTRACT -> {
                    val stripe = ((u + v) * 4f) % 1f < 0.5f
                    shade(if (stripe) rgb(214, 176, 54) else rgb(64, 66, 70), 0.85f + fine * 0.2f)
                }
                Tex.PLASTER -> shade(rgb(196, 190, 176), 0.88f + f * 0.16f)
                Tex.BRICK -> {
                    val rows = 8
                    val row = (v * rows).toInt()
                    val bu = (u * 4 + if (row % 2 == 0) 0f else 0.5f) % 1f
                    val mortar = (v * rows) % 1f < 0.12f || bu < 0.04f
                    if (mortar) rgb(160, 152, 140) else shade(rgb(146, 82, 62), 0.8f + f * 0.35f + plankShade[row % 16] * 0.1f - 0.1f)
                }
                Tex.CRATE -> {
                    val board = (v * 4) % 1f < 0.06f
                    val frame = u < 0.08f || u > 0.92f || v < 0.08f || v > 0.92f
                    val c = shade(rgb(156, 120, 72), 0.85f + f * 0.25f)
                    if (frame) shade(c, 0.75f) else if (board) shade(c, 0.6f) else c
                }
                Tex.DESK -> shade(rgb(112, 80, 52), 0.9f + 0.1f * sin((u * 30f + fine * 4f).toDouble()).toFloat())
                Tex.HEDGE -> shade(rgb(52, 84, 40), 0.55f + fbm(noise, u * 2, v * 2) * 0.8f)
                Tex.CEILING -> {
                    val grid = (u * 2) % 1f < 0.03f || (v * 2) % 1f < 0.03f
                    if (grid) rgb(150, 150, 146) else shade(rgb(214, 212, 204), 0.94f + fine * 0.08f)
                }
                Tex.DOOR -> {
                    val panel = (u in 0.15f..0.85f) && ((v in 0.1f..0.45f) || (v in 0.55f..0.9f))
                    shade(rgb(120, 84, 54), (if (panel) 0.85f else 1f) * (0.92f + 0.08f * sin((v * 40f + fine * 3f).toDouble()).toFloat()))
                }
                Tex.METAL -> shade(rgb(190, 192, 194), 0.9f + f * 0.12f)
                Tex.GLASS -> rgb(170, 205, 225, 90)
                Tex.SAND -> {
                    // Wind ripples over fine grain.
                    val ripple = 0.5f + 0.5f * sin(((v + f * 0.3f) * 26f).toDouble()).toFloat()
                    shade(rgb(206, 178, 130), 0.86f + ripple * 0.06f + fine * 0.12f + f * 0.08f)
                }
                Tex.DIRT -> {
                    val pebble = noise[3].at(u * 3f, v * 3f) > 0.78f
                    val c = shade(rgb(150, 122, 88), 0.78f + f * 0.3f + fine * 0.1f)
                    if (pebble) shade(c, 0.78f) else c
                }
                // Sand-coloured render, patchy.
                Tex.STUCCO -> shade(rgb(196, 170, 128), 0.86f + f * 0.2f + fine * 0.06f)
            }
        }
        return px
    }
}
