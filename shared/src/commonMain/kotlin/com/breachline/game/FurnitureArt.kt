package com.breachline.game

import com.breachline.game.core.Furn
import com.breachline.game.core.Furnishing
import com.breachline.game.core.GameMap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.Path
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Base's furniture from above, painted into the map's picture with the floors (see [MapArt]). Each piece
 * is drawn in its own frame, a tile to a unit, turned so its front faces the way the map says ([Furnishing.rot]):
 * a bed's head against the wall, a chair facing its table, a truck's cab towards the garage door.
 */
object FurnitureArt {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Paints the furniture that reaches into tiles [x0]..[x1], [y0]..[y1]. */
    fun paint(c: Canvas, m: GameMap, x0: Int, y0: Int, x1: Int, y1: Int) {
        if (m.furniture.isEmpty()) return
        val px = MapArt.PX.toFloat()
        // Flat things first (rugs, mats, the ring), then the rest, so nothing stands under a rug.
        for (pass in 0..1) for (f in m.furniture) {
            if ((f.kind in FLAT) != (pass == 0)) continue
            val reach = if (f.kind == Furn.TREE || f.kind == Furn.PALM || f.kind == Furn.FLAGPOLE || f.kind == Furn.ANTENNA) 2f else 0.5f
            if (f.x + f.w + reach < x0 || f.x - reach > x1 + 1 || f.y + f.h + reach < y0 || f.y - reach > y1 + 1) continue
            c.save()
            c.translate(f.x * px, f.y * px)
            c.scale(px, px)
            if (f.solid && f.kind !in NO_SHADOW) {
                p.style = Paint.Style.FILL
                p.color = 0x48000000
                c.drawRoundRect(0.08f, 0.12f, f.w + 0.1f, f.h + 0.14f, 0.12f, 0.12f, p)
            }
            piece(c, f)
            c.restore()
        }
        p.style = Paint.Style.FILL
    }

    private val FLAT = setOf(Furn.RUG, Furn.MAT, Furn.RING, Furn.STAIRS, Furn.CURTAIN, Furn.OP_LIGHT, Furn.LAUNDRY, Furn.BOOTS)
    private val NO_SHADOW = setOf(Furn.TREE, Furn.PALM, Furn.LAMP, Furn.FLAGPOLE, Furn.ANTENNA, Furn.BOAT, Furn.TARGET, Furn.SCREENS, Furn.TOOL_WALL, Furn.DARTBOARD, Furn.FLAG, Furn.PHOTOS, Furn.CANDLES, Furn.TOWER)

    private fun fill(color: Int) { p.style = Paint.Style.FILL; p.color = color }
    private fun line(color: Int, w: Float) { p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = w }
    private fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) { fill(color); c.drawRect(l, t, r, b, p) }
    private fun rr(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) { fill(color); c.drawRoundRect(l, t, r, b, rad, rad, p) }
    private fun dot(c: Canvas, x: Float, y: Float, rad: Float, color: Int) { fill(color); c.drawCircle(x, y, rad, p) }
    private fun ln(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, w: Float) { line(color, w); c.drawLine(x0, y0, x1, y1, p); p.style = Paint.Style.FILL }

    /**
     * Turns the frame so the piece's front faces down (the way each is drawn below), and returns its size
     * in that frame: width across the front, depth front to back.
     */
    private fun orient(c: Canvas, f: Furnishing): Pair<Float, Float> {
        val side = f.rot == 1 || f.rot == 3
        val lw = if (side) f.h else f.w
        val lh = if (side) f.w else f.h
        c.translate(f.w / 2f, f.h / 2f)
        c.rotate(when (f.rot) { 0 -> 180f; 1 -> -90f; 3 -> 90f; else -> 0f })
        c.translate(-lw / 2f, -lh / 2f)
        return lw to lh
    }

    private fun piece(c: Canvas, f: Furnishing) {
        val w = f.w
        val h = f.h
        when (f.kind) {
            Furn.BED -> { val (a, b) = orient(c, f); bed(c, a, b, 0xFF5B3A24.toInt(), colour(f, 0xFF2F4A6B.toInt()), double = a > 1.5f) }
            Furn.BUNK -> {
                val (a, b) = orient(c, f)
                bed(c, a, b, 0xFF5E646B.toInt(), 0xFF56613A.toInt(), double = false)
                // The top bunk's rails and the ladder at the foot.
                ln(c, 0.04f, 0.04f, 0.04f, b - 0.04f, 0xFF8A9098.toInt(), 0.05f); ln(c, a - 0.04f, 0.04f, a - 0.04f, b - 0.04f, 0xFF8A9098.toInt(), 0.05f)
                for (k in 0..2) ln(c, a * 0.6f, b - 0.12f - k * 0.0f, a - 0.05f, b - 0.12f, 0xFF9AA0A8.toInt(), 0.04f)
            }
            Furn.MED_BED -> {
                val (a, b) = orient(c, f)
                rr(c, 0f, 0f, a, b, 0.08f, 0xFFB8BEC4.toInt())
                rr(c, 0.07f, 0.07f, a - 0.07f, b - 0.07f, 0.06f, 0xFFF2F4F2.toInt())
                rr(c, 0.15f, 0.1f, a - 0.15f, b * 0.24f, 0.08f, 0xFFFFFFFF.toInt())
                rr(c, 0.07f, b * 0.38f, a - 0.07f, b - 0.07f, 0.05f, 0xFF9CC3D8.toInt())
                ln(c, 0.02f, b * 0.3f, 0.02f, b * 0.9f, 0xFF7C848C.toInt(), 0.04f); ln(c, a - 0.02f, b * 0.3f, a - 0.02f, b * 0.9f, 0xFF7C848C.toInt(), 0.04f)
            }
            Furn.LOCKER -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.04f, 0xFF6E7A70.toInt())
                ln(c, w / 2f, 0.08f, w / 2f, h - 0.08f, 0xFF4C564E.toInt(), 0.03f)
                for (k in 0..2) { ln(c, 0.15f, 0.2f + k * 0.08f, w / 2f - 0.08f, 0.2f + k * 0.08f, 0xFF56605A.toInt(), 0.02f); ln(c, w / 2f + 0.08f, 0.2f + k * 0.08f, w - 0.15f, 0.2f + k * 0.08f, 0xFF56605A.toInt(), 0.02f) }
                dot(c, w / 2f - 0.08f, h * 0.6f, 0.03f, 0xFFC8CCC4.toInt()); dot(c, w / 2f + 0.08f, h * 0.6f, 0.03f, 0xFFC8CCC4.toInt())
            }
            Furn.TABLE -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.06f, 0xFF7A5634.toInt())
                for (k in 1..4) ln(c, 0.1f, k * h / 5f, w - 0.1f, k * h / 5f, 0x30000000, 0.02f)
                rr(c, w * 0.2f, h * 0.3f, w * 0.38f, h * 0.55f, 0.02f, 0xFFE8E2D0.toInt())
                dot(c, w * 0.7f, h * 0.45f, 0.1f, 0xFFD8D4CC.toInt()); dot(c, w * 0.7f, h * 0.45f, 0.06f, 0xFF4A2E1A.toInt())
            }
            Furn.CHAIR -> {
                val (a, b) = orient(c, f)
                rr(c, 0.2f, 0.25f, a - 0.2f, b - 0.15f, 0.08f, if (f.tint == 1) 0xFF3C3C40.toInt() else 0xFF5A4030.toInt())
                rr(c, 0.18f, 0.12f, a - 0.18f, 0.3f, 0.05f, 0xFF3E2C20.toInt())
            }
            Furn.STOOL -> { dot(c, w / 2f, h / 2f, 0.3f, 0xFF3A2A20.toInt()); dot(c, w / 2f, h / 2f, 0.25f, 0xFF9A2A24.toInt()); dot(c, w / 2f - 0.06f, h / 2f - 0.06f, 0.1f, 0x40FFFFFF) }
            Furn.DESK -> {
                rr(c, 0.03f, 0.03f, w - 0.03f, h - 0.03f, 0.05f, 0xFF6A4A2E.toInt())
                rect(c, w * 0.12f, h * 0.2f, w * 0.42f, h * 0.62f, 0xFF22262A.toInt())
                rect(c, w * 0.14f, h * 0.24f, w * 0.40f, h * 0.5f, 0xFF3A6E9A.toInt())
                rect(c, w * 0.5f, h * 0.25f, w * 0.68f, h * 0.7f, 0xFFEDE8DA.toInt())
                rect(c, w * 0.53f, h * 0.3f, w * 0.71f, h * 0.75f, 0xFFF6F2E6.toInt())
                dot(c, w * 0.85f, h * 0.3f, 0.12f, 0xFFE8C860.toInt()); dot(c, w * 0.85f, h * 0.3f, 0.06f, 0xFFFFF4C0.toInt())
                dot(c, w * 0.82f, h * 0.72f, 0.08f, 0xFFDAD6CC.toInt())
            }
            Furn.MAP_TABLE -> {
                rr(c, 0f, 0f, w, h, 0.1f, 0xFF3B2A1C.toInt())
                rect(c, 0.15f, 0.15f, w - 0.15f, h - 0.15f, 0xFF2E4A34.toInt())
                rect(c, 0.3f, 0.25f, w - 0.3f, h - 0.25f, 0xFFD8C8A0.toInt())
                // The map on it: a river, roads, contours, the pins.
                line(0xFF6A8AA8.toInt(), 0.05f); path.reset(); path.moveTo(0.3f, h * 0.7f); path.quadTo(w * 0.35f, h * 0.3f, w * 0.6f, h * 0.55f); path.quadTo(w * 0.8f, h * 0.8f, w - 0.3f, h * 0.35f); c.drawPath(path, p)
                line(0x667A6040, 0.025f); c.drawOval(w * 0.55f, h * 0.25f, w * 0.85f, h * 0.6f, p); c.drawOval(w * 0.62f, h * 0.33f, w * 0.78f, h * 0.52f, p)
                ln(c, 0.3f, h * 0.4f, w - 0.3f, h * 0.45f, 0xFF8A5A3A.toInt(), 0.03f)
                for ((px, py) in listOf(0.3f to 0.45f, 0.62f to 0.4f, 0.45f to 0.65f)) dot(c, w * px, h * py, 0.07f, 0xFFC0302A.toInt())
                dot(c, w * 0.75f, h * 0.62f, 0.07f, 0xFF2A5AC0.toInt())
                rect(c, w * 0.15f, h * 0.78f, w * 0.4f, h * 0.84f, 0xFFE0D8B0.toInt())
            }
            Furn.RADIO -> {
                rr(c, 0f, 0f, w, h, 0.05f, 0xFF4A4E52.toInt())
                for (k in 0 until (w / 1.3f).toInt().coerceAtLeast(1)) {
                    val x = 0.15f + k * 1.3f
                    rect(c, x, 0.12f, x + 1.0f, h - 0.15f, 0xFF262A2C.toInt())
                    dot(c, x + 0.25f, h / 2f, 0.1f, 0xFF6A6E70.toInt()); dot(c, x + 0.55f, h / 2f, 0.07f, 0xFF6A6E70.toInt())
                    dot(c, x + 0.82f, 0.3f, 0.04f, 0xFF60E070.toInt()); dot(c, x + 0.82f, 0.5f, 0.04f, 0xFFE0A040.toInt())
                }
                line(0xFF1A1A1A.toInt(), 0.05f); c.drawArc(w - 0.7f, 0.1f, w - 0.25f, 0.6f, 180f, 180f, false, p); p.style = Paint.Style.FILL
            }
            Furn.SCREENS -> {
                val n = (w / 1.4f).toInt().coerceAtLeast(1)
                for (k in 0 until n) {
                    val x = 0.1f + k * (w - 0.2f) / n
                    rect(c, x, 0.2f, x + (w - 0.2f) / n - 0.1f, h - 0.25f, 0xFF15181C.toInt())
                    rect(c, x + 0.05f, 0.25f, x + (w - 0.2f) / n - 0.15f, h - 0.32f, if (k % 2 == 0) 0xFF2A5A7E.toInt() else 0xFF2E6A4E.toInt())
                }
            }
            Furn.WARDROBE -> {
                val wood = colour(f, 0xFF74512F.toInt())
                rr(c, 0f, 0f, w, h, 0.05f, darker(wood))
                rect(c, 0.08f, 0.08f, w - 0.08f, h - 0.08f, wood)
                for (k in 1 until 3) ln(c, k * w / 3f, 0.08f, k * w / 3f, h - 0.08f, 0xFF4A3220.toInt(), 0.03f)
                for (k in 1 until 3) { dot(c, k * w / 3f - 0.08f, h * 0.7f, 0.035f, 0xFFD8C080.toInt()); dot(c, k * w / 3f + 0.08f, h * 0.7f, 0.035f, 0xFFD8C080.toInt()) }
            }
            Furn.RUG -> {
                rr(c, 0f, 0f, w, h, 0.05f, colour(f, 0xFF7A2A26.toInt()))
                line(0xFFD8B070.toInt(), 0.06f); c.drawRect(0.2f, 0.2f, w - 0.2f, h - 0.2f, p)
                line(0xFF2A3A5A.toInt(), 0.05f); c.drawRect(0.35f, 0.35f, w - 0.35f, h - 0.35f, p)
                p.style = Paint.Style.FILL
                path.reset(); path.moveTo(w / 2f, 0.6f); path.lineTo(w - 0.8f, h / 2f); path.lineTo(w / 2f, h - 0.6f); path.lineTo(0.8f, h / 2f); path.close()
                fill(0xFFB8803A.toInt()); c.drawPath(path, p)
                for (x in 0..(w * 4).toInt()) { ln(c, x / 4f, 0f, x / 4f, -0.1f, 0xFFD8C8A0.toInt(), 0.03f); ln(c, x / 4f, h, x / 4f, h + 0.1f, 0xFFD8C8A0.toInt(), 0.03f) }
            }
            Furn.FOOTLOCKER -> {
                rr(c, 0.05f, 0.1f, w - 0.05f, h - 0.1f, 0.05f, 0xFF4E5A34.toInt())
                for (x in listOf(0.08f, w - 0.18f)) { rect(c, x, 0.12f, x + 0.1f, 0.22f, 0xFFA0A090.toInt()); rect(c, x, h - 0.22f, x + 0.1f, h - 0.12f, 0xFFA0A090.toInt()) }
                rect(c, w / 2f - 0.08f, h - 0.25f, w / 2f + 0.08f, h - 0.12f, 0xFFC8C0A0.toInt())
            }
            Furn.NIGHTSTAND -> {
                rr(c, 0.1f, 0.1f, w - 0.1f, h - 0.1f, 0.05f, 0xFF6A4A2E.toInt())
                dot(c, 0.4f, 0.4f, 0.17f, 0xFFE8D8A8.toInt()); dot(c, 0.4f, 0.4f, 0.08f, 0xFFFFF6D0.toInt())
                rect(c, 0.6f, 0.55f, 0.85f, 0.85f, 0xFF2A2A2A.toInt()); rect(c, 0.63f, 0.58f, 0.82f, 0.82f, 0xFFB8A890.toInt())
            }
            Furn.SHOWER -> {
                rect(c, 0f, 0f, w, h, 0xFFB8D0D8.toInt())
                for (k in 1 until (w * 4).toInt()) ln(c, k / 4f, 0f, k / 4f, h, 0x30406070, 0.015f)
                for (k in 1 until (h * 4).toInt()) ln(c, 0f, k / 4f, w, k / 4f, 0x30406070, 0.015f)
                dot(c, w / 2f, h / 2f, 0.08f, 0xFF7A8A90.toInt())
                dot(c, w - 0.25f, 0.25f, 0.1f, 0xFFC0C8CC.toInt())
                line(0xFFE8F0F4.toInt(), 0.05f); c.drawLine(0.05f, h - 0.05f, w - 0.05f, h - 0.05f, p); p.style = Paint.Style.FILL
            }
            Furn.TOILET -> {
                rr(c, 0.2f, 0.05f, w - 0.2f, 0.32f, 0.05f, 0xFFF0F0EE.toInt())
                fill(0xFFF4F4F2.toInt()); c.drawOval(0.22f, 0.25f, w - 0.22f, h - 0.08f, p)
                fill(0xFFC8D4DA.toInt()); c.drawOval(0.32f, 0.38f, w - 0.32f, h - 0.2f, p)
            }
            Furn.SINK -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.08f, 0xFFDCDCD8.toInt())
                fill(0xFFB8C8D0.toInt()); c.drawOval(0.2f, 0.22f, w - 0.2f, h - 0.2f, p)
                dot(c, w / 2f, 0.15f, 0.05f, 0xFF9AA0A4.toInt())
            }
            Furn.SOFA, Furn.ARMCHAIR -> {
                val (a, b) = orient(c, f)
                val col = colour(f, if (f.kind == Furn.SOFA) 0xFF4A5A6A.toInt() else 0xFF7A4A34.toInt())
                rr(c, 0.05f, 0.05f, a - 0.05f, b - 0.05f, 0.15f, darker(col))
                rr(c, 0.05f, 0.05f, a - 0.05f, 0.32f, 0.1f, darker(darker(col)))
                rr(c, 0.05f, 0.1f, 0.25f, b - 0.05f, 0.08f, darker(col)); rr(c, a - 0.25f, 0.1f, a - 0.05f, b - 0.05f, 0.08f, darker(col))
                val n = if (f.kind == Furn.SOFA) (a / 1.2f).toInt().coerceAtLeast(2) else 1
                for (k in 0 until n) { val l = 0.27f + k * (a - 0.54f) / n; rr(c, l + 0.02f, 0.34f, l + (a - 0.54f) / n - 0.02f, b - 0.1f, 0.08f, col) }
            }
            Furn.TV -> {
                rect(c, w * 0.1f, 0.35f, w * 0.9f, 0.6f, 0xFF101214.toInt())
                rect(c, w * 0.12f, 0.38f, w * 0.88f, 0.52f, 0xFF2A4A6A.toInt())
                rect(c, w * 0.4f, 0.6f, w * 0.6f, 0.75f, 0xFF222222.toInt())
            }
            Furn.PLANT -> {
                dot(c, w / 2f, h / 2f, 0.32f, 0xFF7A4A2A.toInt())
                for (k in 0 until 6) { val a = k * 1.047f; dot(c, w / 2f + cos(a) * 0.2f, h / 2f + sin(a) * 0.2f, 0.17f, if (k % 2 == 0) 0xFF3E7A3A.toInt() else 0xFF56943E.toInt()) }
                dot(c, w / 2f, h / 2f, 0.14f, 0xFF6AA850.toInt())
            }
            Furn.SHELF, Furn.BOTTLES -> {
                rr(c, 0f, 0.05f, w, h - 0.05f, 0.03f, 0xFF5A3E26.toInt())
                val bottles = f.kind == Furn.BOTTLES
                val cols = intArrayOf(0xFF3A7A3A.toInt(), 0xFF8A5A2A.toInt(), 0xFFC8B880.toInt(), 0xFF2A4A8A.toInt(), 0xFFA03030.toInt(), 0xFFD8D8D0.toInt())
                var x = 0.12f
                var k = 0
                while (x < w - 0.15f) {
                    if (bottles) dot(c, x + 0.08f, h / 2f + (if (k % 2 == 0) -0.12f else 0.12f), 0.08f, cols[(k * 7) % cols.size])
                    else rect(c, x, 0.2f, x + 0.12f + (k % 3) * 0.04f, h - 0.2f, cols[(k * 5) % cols.size])
                    x += if (bottles) 0.19f else 0.22f + (k % 3) * 0.04f
                    k++
                }
            }
            Furn.FILES -> {
                rr(c, 0.05f, 0f, w - 0.05f, h, 0.04f, 0xFF7A8088.toInt())
                for (k in 1 until (h * 2).toInt()) ln(c, 0.1f, k * 0.5f, w - 0.1f, k * 0.5f, 0xFF5A6068.toInt(), 0.03f)
                for (k in 0 until (h * 2).toInt()) rect(c, w / 2f - 0.1f, k * 0.5f + 0.2f, w / 2f + 0.1f, k * 0.5f + 0.27f, 0xFFC8CCD0.toInt())
            }
            Furn.LONG_TABLE -> {
                rr(c, 0f, 0.05f, w, h - 0.05f, 0.08f, 0xFF8A8E92.toInt())
                rect(c, 0.05f, 0.1f, w - 0.05f, h - 0.1f, 0xFF9EA2A6.toInt())
                var x = 0.5f
                var k = 0
                while (x < w - 0.3f) {
                    rect(c, x - 0.25f, 0.15f, x + 0.2f, 0.45f, 0xFF6A7078.toInt())
                    dot(c, x - 0.03f, 0.3f, 0.1f, 0xFFF0EEE8.toInt())
                    if (k % 2 == 0) { rect(c, x - 0.05f, 0.55f, x + 0.35f, 0.85f, 0xFF6A7078.toInt()); dot(c, x + 0.15f, 0.7f, 0.1f, 0xFFF0EEE8.toInt()) }
                    dot(c, x + 0.32f, 0.3f, 0.05f, 0xFF7A4A2A.toInt())
                    x += 1.1f; k++
                }
            }
            Furn.BENCH -> {
                rr(c, 0f, 0.2f, w, h - 0.2f, 0.05f, 0xFF6E4E30.toInt())
                ln(c, 0.05f, h / 2f, w - 0.05f, h / 2f, 0xFF4E3420.toInt(), 0.03f)
            }
            Furn.COUNTER -> {
                rect(c, 0f, 0.03f, w, h - 0.03f, 0xFF9AA0A4.toInt())
                rect(c, 0f, 0.03f, w, 0.12f, 0xFFB8BEC2.toInt())
                dot(c, 0.6f, 0.5f, 0.22f, 0xFF4A4E52.toInt()); dot(c, 0.6f, 0.5f, 0.17f, 0xFF7A7E82.toInt())
                rect(c, 1.3f, 0.25f, 1.9f, 0.75f, 0xFFB08A5A.toInt())
                if (w > 3f) { dot(c, w - 1f, 0.5f, 0.18f, 0xFFE0DCD0.toInt()); dot(c, w - 1.5f, 0.45f, 0.12f, 0xFFD06040.toInt()) }
            }
            Furn.STOVE -> {
                rect(c, 0f, 0.03f, w, h - 0.03f, 0xFF2A2C2E.toInt())
                for (k in 0..3) { val x = 0.3f + (k % 2) * (w - 0.6f); val y = if (k < 2) 0.3f else h - 0.3f; dot(c, x, y, 0.17f, 0xFF4A4C4E.toInt()); dot(c, x, y, 0.09f, 0xFF1A1A1A.toInt()) }
                dot(c, 0.3f, 0.3f, 0.2f, 0xFF8A8E92.toInt()); dot(c, 0.3f, 0.3f, 0.15f, 0xFFB09060.toInt())
            }
            Furn.FRIDGE -> {
                rr(c, 0.03f, 0.03f, w - 0.03f, h - 0.03f, 0.05f, 0xFFE8EAEA.toInt())
                ln(c, w * 0.45f, 0.08f, w * 0.45f, h - 0.08f, 0xFFB8BCBC.toInt(), 0.03f)
                ln(c, w * 0.4f, h * 0.7f, w * 0.4f, h * 0.9f, 0xFF8A8E8E.toInt(), 0.04f)
            }
            Furn.COFFEE -> {
                rr(c, 0.15f, 0.1f, w - 0.15f, h - 0.15f, 0.06f, 0xFF1E1E20.toInt())
                dot(c, w / 2f, h * 0.6f, 0.17f, 0xFF4A3A2A.toInt()); dot(c, w / 2f, h * 0.6f, 0.11f, 0xFF2A1A10.toInt())
                dot(c, w * 0.75f, 0.25f, 0.04f, 0xFFE04040.toInt())
            }
            Furn.BAR_COUNTER -> {
                rr(c, 0f, 0f, w, h, 0.08f, 0xFF3A2216.toInt())
                rect(c, 0.05f, 0.08f, w - 0.05f, h - 0.25f, 0xFF5A3420.toInt())
                ln(c, 0.05f, h - 0.15f, w - 0.05f, h - 0.15f, 0xFFC8A050.toInt(), 0.05f)
                var x = 0.6f
                var k = 0
                while (x < w - 0.3f) {
                    if (k % 3 == 0) { dot(c, x, 0.4f, 0.09f, 0xCCE0E8F0.toInt()); dot(c, x, 0.4f, 0.05f, 0xFFD8A030.toInt()) }
                    else if (k % 3 == 1) dot(c, x, 0.35f, 0.06f, 0xCCE8F0F4.toInt())
                    x += 0.7f; k++
                }
                for (k2 in 0..2) dot(c, w * 0.4f + k2 * 0.25f, 0.2f, 0.05f, 0xFFB8B8C0.toInt())
            }
            Furn.POOL_TABLE -> {
                rr(c, 0f, 0f, w, h, 0.12f, 0xFF4A2A18.toInt())
                rect(c, 0.2f, 0.2f, w - 0.2f, h - 0.2f, 0xFF1E6A3A.toInt())
                for ((px, py) in listOf(0.2f to 0.2f, w / 2f to 0.17f, w - 0.2f to 0.2f, 0.2f to h - 0.2f, w / 2f to h - 0.17f, w - 0.2f to h - 0.2f)) dot(c, px, py, 0.1f, 0xFF0A0A0A.toInt())
                val balls = intArrayOf(0xFFE8D020.toInt(), 0xFF2040C0.toInt(), 0xFFC02020.toInt(), 0xFF602080.toInt(), 0xFFE07020.toInt(), 0xFF207040.toInt(), 0xFF101010.toInt())
                var k = 0
                for (row in 0..2) for (i in 0..row) { dot(c, w * 0.68f + row * 0.15f, h / 2f + (i - row / 2f) * 0.15f, 0.07f, balls[k % balls.size]); k++ }
                dot(c, w * 0.28f, h / 2f, 0.07f, 0xFFF4F4F0.toInt())
                ln(c, w * 0.05f, h * 0.85f, w * 0.26f, h * 0.53f, 0xFFC8A070.toInt(), 0.05f)
            }
            Furn.BOOTH -> {
                rr(c, 0.05f, 0f, w - 0.05f, 0.7f, 0.12f, 0xFF7A2420.toInt())
                rr(c, 0.05f, h - 0.7f, w - 0.05f, h, 0.12f, 0xFF7A2420.toInt())
                rr(c, 0.15f, 0.12f, w - 0.15f, 0.55f, 0.1f, 0xFF962E28.toInt()); rr(c, 0.15f, h - 0.55f, w - 0.15f, h - 0.12f, 0.1f, 0xFF962E28.toInt())
                rr(c, 0.2f, 0.85f, w - 0.2f, h - 0.85f, 0.06f, 0xFF4A3020.toInt())
                dot(c, w * 0.4f, h / 2f, 0.1f, 0xCCE0E8F0.toInt()); dot(c, w * 0.65f, h / 2f + 0.1f, 0.08f, 0xFFD8A030.toInt())
            }
            Furn.JUKEBOX -> {
                rr(c, 0.1f, 0.1f, w - 0.1f, h - 0.1f, 0.3f, 0xFF5A2A4A.toInt())
                line(0xFFE8B040.toInt(), 0.06f); c.drawArc(0.2f, 0.2f, w - 0.2f, h - 0.2f, 180f, 180f, false, p)
                line(0xFF40C0E0.toInt(), 0.05f); c.drawArc(0.32f, 0.32f, w - 0.32f, h - 0.32f, 180f, 180f, false, p)
                p.style = Paint.Style.FILL
            }
            Furn.DARTBOARD -> {
                dot(c, w / 2f, h / 2f, 0.35f, 0xFF1A1A1A.toInt()); dot(c, w / 2f, h / 2f, 0.28f, 0xFFD8C8A0.toInt())
                dot(c, w / 2f, h / 2f, 0.2f, 0xFFB02020.toInt()); dot(c, w / 2f, h / 2f, 0.13f, 0xFF208040.toInt()); dot(c, w / 2f, h / 2f, 0.05f, 0xFFB02020.toInt())
            }
            Furn.ROUND_TABLE -> {
                val r = minOf(w, h) / 2f - 0.05f
                dot(c, w / 2f, h / 2f, r, 0xFF6E4C2E.toInt()); dot(c, w / 2f, h / 2f, r * 0.85f, 0xFF7E5A38.toInt())
                if (r > 0.6f) {
                    // The card game that never ends.
                    for (k in 0 until 5) { c.save(); c.rotate(k * 25f - 50f, w / 2f, h / 2f); rect(c, w / 2f - 0.1f, h / 2f - 0.55f, w / 2f + 0.1f, h / 2f - 0.27f, 0xFFF4F0E6.toInt()); c.restore() }
                    dot(c, w / 2f + 0.25f, h / 2f + 0.2f, 0.1f, 0xFFC03030.toInt()); dot(c, w / 2f + 0.35f, h / 2f + 0.1f, 0.1f, 0xFF3050C0.toInt())
                } else dot(c, w / 2f, h / 2f, 0.08f, 0xCCE0E8F0.toInt())
            }
            Furn.CAFE_TABLE -> {
                dot(c, w / 2f, h / 2f, 0.32f, 0xFFE8E4DA.toInt())
                dot(c, w / 2f + 0.1f, h / 2f, 0.07f, 0xFF6A3A1A.toInt())
            }
            Furn.RING -> {
                rect(c, 0f, 0f, w, h, 0xFF5A6A7A.toInt())
                rect(c, 0.5f, 0.5f, w - 0.5f, h - 0.5f, 0xFF8AA0B4.toInt())
                for ((k, col) in listOf(0xFFC02828.toInt(), 0xFFF0F0F0.toInt(), 0xFF2848C0.toInt()).withIndex()) {
                    line(col, 0.05f); val i = 0.5f + k * 0.12f; c.drawRect(i, i, w - i, h - i, p)
                }
                p.style = Paint.Style.FILL
                dot(c, w / 2f, h / 2f, 0.6f, 0x22FFFFFF)
            }
            Furn.POST -> { dot(c, w / 2f, h / 2f, 0.4f, if (((f.x + f.y).toInt()) % 2 == 0) 0xFFC02828.toInt() else 0xFF2848C0.toInt()); dot(c, w / 2f, h / 2f, 0.2f, 0xFFE8E8E8.toInt()) }
            Furn.WEIGHTS -> {
                rect(c, 0.1f, 0f, w - 0.1f, h, 0xFF2A2C2E.toInt())
                var y = 0.4f
                var k = 0
                while (y < h - 0.2f) { val r = 0.22f + (k % 3) * 0.06f; dot(c, w / 2f, y, r, 0xFF151515.toInt()); dot(c, w / 2f, y, 0.06f, 0xFF8A8A8A.toInt()); y += 0.75f; k++ }
            }
            Furn.BENCH_PRESS -> {
                rr(c, 0.3f, 0.25f, w - 0.3f, h - 0.25f, 0.1f, 0xFF1E1E20.toInt())
                ln(c, 0.05f, h / 2f, w - 0.05f, h / 2f, 0xFFB8BCC0.toInt(), 0.06f)
                for (x in listOf(0.15f, w - 0.15f)) rr(c, x - 0.08f, 0.05f, x + 0.08f, h - 0.05f, 0.04f, 0xFF101010.toInt())
            }
            Furn.DUMBBELLS -> {
                rect(c, 0f, 0.3f, w, h - 0.2f, 0xFF2A2C2E.toInt())
                var x = 0.3f
                while (x < w - 0.2f) { ln(c, x - 0.15f, 0.55f, x + 0.15f, 0.55f, 0xFFA0A4A8.toInt(), 0.05f); dot(c, x - 0.15f, 0.55f, 0.08f, 0xFF101010.toInt()); dot(c, x + 0.15f, 0.55f, 0.08f, 0xFF101010.toInt()); x += 0.5f }
            }
            Furn.PUNCH_BAG -> {
                dot(c, w / 2f, h / 2f, 0.36f, 0xFF6A1A16.toInt()); dot(c, w / 2f, h / 2f, 0.3f, 0xFF9A2A22.toInt())
                dot(c, w / 2f - 0.08f, h / 2f - 0.08f, 0.12f, 0x30FFFFFF); dot(c, w / 2f, h / 2f, 0.05f, 0xFF888888.toInt())
            }
            Furn.TREADMILL -> {
                rr(c, 0.15f, 0.05f, w - 0.15f, h - 0.05f, 0.08f, 0xFF3A3C3E.toInt())
                rect(c, 0.25f, 0.5f, w - 0.25f, h - 0.15f, 0xFF151515.toInt())
                rr(c, 0.1f, 0.05f, w - 0.1f, 0.4f, 0.05f, 0xFF5A5C5E.toInt()); rect(c, 0.35f, 0.12f, w - 0.35f, 0.3f, 0xFF3A7AAA.toInt())
            }
            Furn.MAT -> {
                rect(c, 0f, 0f, w, h, 0xFF2E5A8A.toInt())
                for (k in 1 until w.toInt()) ln(c, k.toFloat(), 0f, k.toFloat(), h, 0xFF22466E.toInt(), 0.03f)
                ln(c, 0f, h / 2f, w, h / 2f, 0xFF22466E.toInt(), 0.03f)
            }
            Furn.CURTAIN -> {
                line(0xFF9AC0A8.toInt(), 0.09f)
                var x = 0.05f
                path.reset(); path.moveTo(x, h / 2f)
                while (x < w - 0.1f) { path.quadTo(x + 0.12f, h / 2f - 0.12f, x + 0.25f, h / 2f); path.quadTo(x + 0.37f, h / 2f + 0.12f, x + 0.5f, h / 2f); x += 0.5f }
                c.drawPath(path, p); p.style = Paint.Style.FILL
            }
            Furn.CABINET -> {
                rr(c, 0.05f, 0f, w - 0.05f, h, 0.04f, 0xFFE4E6E6.toInt())
                for (k in 0 until h.toInt()) rect(c, 0.15f, k + 0.12f, w - 0.15f, k + 0.88f, 0xFFB8D4E0.toInt())
                rect(c, w / 2f - 0.05f, 0.25f, w / 2f + 0.05f, 0.55f, 0xFFD02828.toInt()); rect(c, w / 2f - 0.15f, 0.35f, w / 2f + 0.15f, 0.45f, 0xFFD02828.toInt())
            }
            Furn.IV_STAND -> {
                dot(c, w / 2f, h / 2f, 0.2f, 0x50000000); dot(c, w / 2f, h / 2f, 0.06f, 0xFF9AA0A6.toInt())
                rr(c, w / 2f - 0.1f, h / 2f - 0.22f, w / 2f + 0.1f, h / 2f - 0.04f, 0.04f, 0xCCD8ECF4.toInt())
            }
            Furn.OP_LIGHT -> {
                dot(c, w / 2f, h / 2f, minOf(w, h) / 2f, 0x30FFFFF0); dot(c, w / 2f, h / 2f, 0.35f, 0xFFD8DCDC.toInt())
                for (k in 0 until 3) dot(c, w / 2f + cos(k * 2.09f) * 0.17f, h / 2f + sin(k * 2.09f) * 0.17f, 0.09f, 0xFFFFFCE8.toInt())
            }
            Furn.TRUCK -> { val (a, b) = orient(c, f); truck(c, a, b, if (f.tint == 1) 0xFF9A8A62.toInt() else 0xFF56613A.toInt()) }
            Furn.JEEP -> { val (a, b) = orient(c, f); jeep(c, a, b, if (f.tint == 1) 0xFF6A6E72.toInt() else 0xFF5E6A3E.toInt()) }
            Furn.WORKBENCH -> {
                rr(c, 0f, 0f, w, h, 0.05f, 0xFF7A5A36.toInt())
                for (k in 1..3) ln(c, 0.05f, k * h / 4f, w - 0.05f, k * h / 4f, 0x28000000, 0.02f)
                rect(c, 0.2f, 0.15f, 0.55f, 0.45f, 0xFF5A5E62.toInt())
                ln(c, 0.8f, 0.3f, 1.4f, 0.55f, 0xFFB0B4B8.toInt(), 0.06f); dot(c, 1.45f, 0.58f, 0.08f, 0xFFB0B4B8.toInt())
                if (w > 3f) { rect(c, w * 0.55f, h * 0.2f, w * 0.75f, h * 0.7f, 0xFF3A3E42.toInt()); for (k in 0..3) dot(c, w * 0.85f + (k % 2) * 0.15f, h * 0.3f + (k / 2) * 0.25f, 0.05f, 0xFFC8A040.toInt()) }
            }
            Furn.TOOL_WALL -> {
                rect(c, 0f, 0.4f, w, h, 0xFF8A6A44.toInt())
                for (x in 0 until (w * 3).toInt()) dot(c, x / 3f + 0.15f, 0.7f, 0.025f, 0xFF5A4428.toInt())
                var x = 0.3f
                var k = 0
                while (x < w - 0.3f) {
                    when (k % 3) {
                        0 -> ln(c, x, 0.5f, x, 0.9f, 0xFFB8BCC0.toInt(), 0.06f)
                        1 -> { ln(c, x, 0.55f, x, 0.9f, 0xFF5A3A20.toInt(), 0.05f); rect(c, x - 0.1f, 0.5f, x + 0.1f, 0.6f, 0xFF707478.toInt()) }
                        else -> dot(c, x, 0.7f, 0.12f, 0xFFC03028.toInt())
                    }
                    x += 0.55f; k++
                }
            }
            Furn.DRUMS -> {
                var y = 0.5f
                var k = 0
                while (y < h) { val col = if (k % 2 == 0) 0xFF2A4A8A.toInt() else 0xFF8A2A22.toInt(); dot(c, w / 2f, y, 0.42f, darker(col)); dot(c, w / 2f, y, 0.34f, col); dot(c, w / 2f + 0.15f, y - 0.1f, 0.05f, 0xFF222222.toInt()); y += 1f; k++ }
            }
            Furn.TYRES -> {
                var y = 0.5f
                while (y < h) { dot(c, w / 2f, y, 0.44f, 0xFF161616.toInt()); dot(c, w / 2f, y, 0.22f, 0xFF4A4A4A.toInt()); dot(c, w / 2f, y, 0.12f, 0xFF262626.toInt()); y += 1f }
            }
            Furn.HOIST -> {
                ln(c, 0.1f, h - 0.1f, w / 2f, 0.15f, 0xFFD8A820.toInt(), 0.1f); ln(c, w - 0.1f, h - 0.1f, w / 2f, 0.15f, 0xFFD8A820.toInt(), 0.1f)
                ln(c, 0.1f, h - 0.1f, w - 0.1f, h - 0.1f, 0xFFD8A820.toInt(), 0.1f)
                rr(c, w * 0.25f, h * 0.35f, w * 0.75f, h * 0.8f, 0.06f, 0xFF4A4E52.toInt())
                for (k in 0..3) dot(c, w * 0.33f + k * w * 0.11f, h * 0.48f, 0.06f, 0xFF2A2C2E.toInt())
            }
            Furn.PROJECT -> {
                rr(c, 0f, 0f, w, h, 0.05f, 0xFF6A6E72.toInt())
                // A drone in pieces, wires everywhere: whatever Drake is building.
                val cx = w * 0.45f; val cy = h / 2f
                for (k in 0..3) { val a = 0.785f + k * 1.571f; ln(c, cx, cy, cx + cos(a) * 0.55f, cy + sin(a) * 0.55f, 0xFF2A2C2E.toInt(), 0.07f); dot(c, cx + cos(a) * 0.55f, cy + sin(a) * 0.55f, 0.18f, 0x88A0A8B0.toInt()) }
                rr(c, cx - 0.2f, cy - 0.15f, cx + 0.2f, cy + 0.15f, 0.05f, 0xFFC86A20.toInt())
                line(0xFFD03030.toInt(), 0.03f); path.reset(); path.moveTo(cx + 0.2f, cy); path.quadTo(w * 0.8f, h * 0.1f, w - 0.25f, h * 0.6f); c.drawPath(path, p)
                line(0xFF3060D0.toInt(), 0.03f); path.reset(); path.moveTo(cx + 0.2f, cy + 0.05f); path.quadTo(w * 0.75f, h * 0.95f, w - 0.3f, h * 0.7f); c.drawPath(path, p)
                p.style = Paint.Style.FILL
                rect(c, w - 0.45f, h * 0.5f, w - 0.1f, h * 0.85f, 0xFF2A2C2E.toInt())
            }
            Furn.TARGET -> {
                rect(c, 0.05f, h * 0.45f, w - 0.05f, h * 0.55f, 0xFF6A4A2A.toInt())
                dot(c, w / 2f, h / 2f, 0.38f, 0xFFF0ECE0.toInt()); dot(c, w / 2f, h / 2f, 0.28f, 0xFF1A1A1A.toInt())
                dot(c, w / 2f, h / 2f, 0.19f, 0xFFF0ECE0.toInt()); dot(c, w / 2f, h / 2f, 0.1f, 0xFFC02020.toInt())
                for ((dx, dy) in listOf(0.06f to -0.12f, -0.15f to 0.05f, 0.2f to 0.18f)) dot(c, w / 2f + dx, h / 2f + dy, 0.025f, 0xFF000000.toInt())
            }
            Furn.SHOOTING_BENCH -> {
                rr(c, 0f, 0.1f, w, h - 0.1f, 0.05f, 0xFF8A8478.toInt())
                rr(c, w * 0.3f, 0.15f, w * 0.7f, 0.45f, 0.1f, 0xFFB09A6A.toInt())
                for (k in 0..5) dot(c, 0.2f + k * 0.27f, h - 0.25f - (k % 2) * 0.1f, 0.03f, 0xFFD8B040.toInt())
            }
            Furn.AMMO -> {
                var y = 0.05f
                while (y < h - 0.1f) { rr(c, 0.1f, y, w - 0.1f, y + 0.42f, 0.03f, 0xFF4A5A2E.toInt()); rect(c, w / 2f - 0.15f, y + 0.15f, w / 2f + 0.15f, y + 0.25f, 0xFFD8C060.toInt()); y += 0.5f }
            }
            Furn.RACK -> {
                val (a, b) = orient(c, f)
                rect(c, 0f, 0f, a, b, 0xFF5A3E26.toInt())
                var x = 0.25f
                while (x < a - 0.15f) { ln(c, x, 0.1f, x, b - 0.1f, 0xFF1E2022.toInt(), 0.09f); dot(c, x, b * 0.7f, 0.07f, 0xFF3A3C3E.toInt()); x += 0.35f }
            }
            Furn.WATER_TANK -> {
                dot(c, w / 2f, h / 2f, minOf(w, h) / 2f - 0.05f, 0xFF9AA4AC.toInt())
                line(0xFF7A848C.toInt(), 0.05f); for (k in 1..3) c.drawCircle(w / 2f, h / 2f, k * 0.35f, p)
                p.style = Paint.Style.FILL
                dot(c, w / 2f + 0.3f, h / 2f - 0.3f, 0.25f, 0xFF6A747C.toInt())
            }
            Furn.PLASTIC_CHAIR -> {
                val (a, b) = orient(c, f)
                rr(c, 0.15f, 0.2f, a - 0.15f, b - 0.12f, 0.12f, 0xFFF0F0EC.toInt())
                rr(c, 0.12f, 0.08f, a - 0.12f, 0.3f, 0.1f, 0xFFDCDCD6.toInt())
            }
            Furn.ANTENNA -> {
                line(0x88A0A8B0.toInt(), 0.025f)
                for (k in 0..3) { val a = 0.785f + k * 1.571f; c.drawLine(w / 2f, h / 2f, w / 2f + cos(a) * 1.4f, h / 2f + sin(a) * 1.4f, p) }
                p.style = Paint.Style.FILL
                dot(c, w / 2f, h / 2f, 0.18f, 0xFF6A7078.toInt()); dot(c, w / 2f, h / 2f, 0.06f, 0xFFE04030.toInt())
            }
            Furn.COOLER -> {
                rr(c, 0.15f, 0.2f, w - 0.15f, h - 0.2f, 0.06f, 0xFF2A6AB0.toInt())
                rr(c, 0.15f, 0.2f, w - 0.15f, h * 0.45f, 0.06f, 0xFFE8ECEE.toInt())
            }
            Furn.STAIRS -> {
                val (a, b) = orient(c, f)
                val n = (b * 3).toInt()
                for (k in 0 until n) rect(c, 0f, k * b / n, a, (k + 1) * b / n - 0.04f, mix(0xFF8A8E92.toInt(), 0xFF4A4E52.toInt(), k / n.toFloat()))
                ln(c, 0.05f, 0f, 0.05f, b, 0xFF3A3E42.toInt(), 0.08f); ln(c, a - 0.05f, 0f, a - 0.05f, b, 0xFF3A3E42.toInt(), 0.08f)
            }
            Furn.FLAGPOLE -> {
                dot(c, w / 2f, h / 2f, 0.35f, 0xFFB8B0A0.toInt()); dot(c, w / 2f, h / 2f, 0.12f, 0xFFD8D8D8.toInt())
                // The flag stirring in the wind.
                path.reset(); path.moveTo(w / 2f, h / 2f); path.quadTo(w / 2f + 0.6f, h / 2f - 0.25f, w / 2f + 1.3f, h / 2f - 0.05f)
                path.lineTo(w / 2f + 1.3f, h / 2f + 0.6f); path.quadTo(w / 2f + 0.6f, h / 2f + 0.4f, w / 2f, h / 2f + 0.6f); path.close()
                fill(0xFF2A4A3A.toInt()); c.drawPath(path, p)
                dot(c, w / 2f + 0.65f, h / 2f + 0.25f, 0.13f, 0xFFE8C547.toInt())
            }
            Furn.GUARD_BOOTH -> {
                rect(c, 0f, 0f, w, h, 0xFF8A8270.toInt())
                for (k in 0 until (w * 4).toInt()) ln(c, k / 4f, 0f, k / 4f, h, 0x30000000, 0.03f)
                rect(c, 0f, h - 0.15f, w, h, 0xFF5A5446.toInt())
                rect(c, w - 0.2f, h * 0.2f, w, h * 0.8f, 0xFF7AA8C8.toInt())
            }
            Furn.BARRIER -> {
                rect(c, 0.2f, 0f, w - 0.2f, h, 0xFFF0F0E8.toInt())
                var y = 0f
                while (y < h) { rect(c, 0.2f, y, w - 0.2f, y + 0.5f, 0xFFC02020.toInt()); y += 1f }
                dot(c, w / 2f, 0.3f, 0.3f, 0xFF3A3A3A.toInt())
            }
            Furn.PALM -> {
                dot(c, w / 2f + 0.3f, h / 2f + 0.4f, 1.1f, 0x30000000)
                for (k in 0 until 7) {
                    val a = k * 0.898f + 0.3f
                    c.save(); c.rotate(a * 57.3f, w / 2f, h / 2f)
                    fill(if (k % 2 == 0) 0xFF3E6A2E.toInt() else 0xFF527E36.toInt()); c.drawOval(w / 2f, h / 2f - 0.17f, w / 2f + 1.3f, h / 2f + 0.17f, p)
                    c.restore()
                }
                dot(c, w / 2f, h / 2f, 0.18f, 0xFF7A5A34.toInt())
            }
            Furn.TREE -> {
                dot(c, w / 2f + 0.35f, h / 2f + 0.45f, 1.35f, 0x30000000)
                for (k in 0 until 6) { val a = k * 1.047f; dot(c, w / 2f + cos(a) * 0.6f, h / 2f + sin(a) * 0.6f, 0.75f, if (k % 2 == 0) 0xFF2E5A2A.toInt() else 0xFF3A6A30.toInt()) }
                dot(c, w / 2f, h / 2f, 0.85f, 0xFF4A7A36.toInt()); dot(c, w / 2f - 0.25f, h / 2f - 0.25f, 0.4f, 0xFF5E8E42.toInt())
            }
            Furn.GENERATOR -> {
                rr(c, 0.05f, 0.1f, w - 0.05f, h - 0.1f, 0.06f, 0xFF4E5A3A.toInt())
                for (k in 0..4) ln(c, 0.25f, 0.3f + k * 0.15f, w * 0.55f, 0.3f + k * 0.15f, 0xFF3A4428.toInt(), 0.04f)
                dot(c, w * 0.78f, h * 0.3f, 0.14f, 0xFF2A2A2A.toInt()); rect(c, w * 0.65f, h * 0.6f, w * 0.9f, h * 0.8f, 0xFFD8B030.toInt())
            }
            Furn.LAMP -> { dot(c, w / 2f, h / 2f, 0.6f, 0x18FFE8A0); dot(c, w / 2f, h / 2f, 0.14f, 0xFF3A3E42.toInt()); dot(c, w / 2f, h / 2f, 0.07f, 0xFFF4E8B0.toInt()) }
            Furn.STALL -> {
                val cols = intArrayOf(0xFFB0363A.toInt(), 0xFF2A6A9A.toInt(), 0xFF3A7A3A.toInt(), 0xFFC89A2A.toInt())
                val col = cols[f.tint % cols.size]
                rect(c, 0f, 0f, w, h * 0.75f, 0xFFF0EAD8.toInt())
                var x = 0f
                var k = 0
                while (x < w) { if (k % 2 == 0) rect(c, x, 0f, minOf(w, x + 0.5f), h * 0.75f, col); x += 0.5f; k++ }
                ln(c, 0f, h * 0.75f, w, h * 0.75f, darker(col), 0.06f)
                // The goods along the front.
                val goods = intArrayOf(0xFFE07020.toInt(), 0xFFD0C030.toInt(), 0xFF70A030.toInt(), 0xFFB02020.toInt(), 0xFF8A5A2A.toInt())
                var gx = 0.2f
                var i = 0
                while (gx < w - 0.1f) { dot(c, gx, h * 0.88f, 0.1f, goods[(i + f.tint) % goods.size]); gx += 0.24f; i++ }
            }
            Furn.PHONE -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.08f, 0xFF2A4A8A.toInt())
                rect(c, 0.15f, 0.15f, w - 0.15f, h - 0.15f, 0xFF7AA8C8.toInt())
                rect(c, 0.3f, h * 0.3f, w - 0.3f, h * 0.5f, 0xFF1A1A1A.toInt())
                rect(c, 0.1f, 0.05f, w - 0.1f, 0.3f, 0xFFE8E8E0.toInt())
            }
            Furn.FOUNTAIN -> {
                dot(c, w / 2f, h / 2f, minOf(w, h) / 2f, 0xFFB8AC90.toInt()); dot(c, w / 2f, h / 2f, minOf(w, h) / 2f - 0.3f, 0xFF4A86A8.toInt())
                line(0x80D8F0F8.toInt(), 0.04f); c.drawCircle(w / 2f, h / 2f, 0.8f, p); c.drawCircle(w / 2f, h / 2f, 0.5f, p); p.style = Paint.Style.FILL
                dot(c, w / 2f, h / 2f, 0.3f, 0xFFC8BCA0.toInt()); dot(c, w / 2f, h / 2f, 0.12f, 0xFFE8F4F8.toInt())
            }
            Furn.PARK_BENCH -> {
                val (a, b) = orient(c, f)
                for (k in 0..3) rect(c, 0.1f, 0.15f + k * 0.18f, a - 0.1f, 0.28f + k * 0.18f, 0xFF7A5634.toInt())
                rect(c, 0.05f, 0.1f, 0.15f, b - 0.15f, 0xFF2A2C2E.toInt()); rect(c, a - 0.15f, 0.1f, a - 0.05f, b - 0.15f, 0xFF2A2C2E.toInt())
            }
            Furn.BOAT -> {
                path.reset(); path.moveTo(w / 2f, 0f); path.quadTo(w + 0.1f, h * 0.35f, w * 0.85f, h); path.lineTo(w * 0.15f, h); path.quadTo(-0.1f, h * 0.35f, w / 2f, 0f); path.close()
                fill(0xFF6A4628.toInt()); c.drawPath(path, p)
                path.reset(); path.moveTo(w / 2f, 0.25f); path.quadTo(w - 0.05f, h * 0.38f, w * 0.78f, h - 0.12f); path.lineTo(w * 0.22f, h - 0.12f); path.quadTo(0.05f, h * 0.38f, w / 2f, 0.25f); path.close()
                fill(0xFF8A6238.toInt()); c.drawPath(path, p)
                for (k in 1..2) rect(c, 0.1f, k * h / 3f, w - 0.1f, k * h / 3f + 0.12f, 0xFF5A3A20.toInt())
            }
            Furn.CRATES -> {
                for (k in 0 until (w.toInt() * h.toInt())) {
                    val x = (k % w.toInt()).toFloat(); val y = (k / w.toInt()).toFloat()
                    rect(c, x + 0.05f, y + 0.05f, x + 0.95f, y + 0.95f, 0xFF8A6A42.toInt())
                    ln(c, x + 0.1f, y + 0.1f, x + 0.9f, y + 0.9f, 0xFF6A5132.toInt(), 0.04f); ln(c, x + 0.9f, y + 0.1f, x + 0.1f, y + 0.9f, 0xFF6A5132.toInt(), 0.04f)
                    line(0xFF6A5132.toInt(), 0.04f); c.drawRect(x + 0.08f, y + 0.08f, x + 0.92f, y + 0.92f, p); p.style = Paint.Style.FILL
                }
            }
            Furn.HOUSE_ROOF -> rect(c, 0f, 0f, w, h, 0xFF8A5A3A.toInt())
            Furn.FLAG -> flag(c, w, h, f.tint)
            Furn.GUITAR -> {
                val (a, b) = orient(c, f)
                rect(c, a / 2f - 0.05f, 0.05f, a / 2f + 0.05f, b * 0.55f, 0xFF3A2414.toInt())
                rr(c, a / 2f - 0.09f, 0f, a / 2f + 0.09f, 0.14f, 0.03f, 0xFF2A1A10.toInt())
                fill(0xFFB8742E.toInt()); c.drawOval(a / 2f - 0.26f, b * 0.45f, a / 2f + 0.26f, b * 0.98f, p)
                fill(0xFFC8843A.toInt()); c.drawOval(a / 2f - 0.2f, b * 0.32f, a / 2f + 0.2f, b * 0.62f, p)
                dot(c, a / 2f, b * 0.66f, 0.07f, 0xFF2A1A10.toInt())
                ln(c, a / 2f, 0.05f, a / 2f, b * 0.9f, 0xFFE8E0C8.toInt(), 0.012f)
            }
            Furn.TROPHIES -> {
                rr(c, 0f, 0f, w, h, 0.04f, 0xFF5A3E26.toInt())
                var x = 0.2f; var k = 0
                while (x < w - 0.15f) {
                    val gold = if (k % 3 == 1) 0xFFC0C4C8.toInt() else 0xFFE0B848.toInt()
                    rect(c, x - 0.08f, h * 0.62f, x + 0.08f, h * 0.8f, 0xFF3A2A1A.toInt())
                    dot(c, x, h * 0.4f, 0.11f, gold); rect(c, x - 0.02f, h * 0.45f, x + 0.02f, h * 0.64f, gold)
                    x += 0.34f; k++
                }
            }
            Furn.TELESCOPE -> {
                for (k in 0..2) { val a = k * 2.09f + 0.5f; ln(c, w / 2f, h / 2f, w / 2f + cos(a) * 0.4f, h / 2f + sin(a) * 0.4f, 0xFF3A3A3A.toInt(), 0.05f) }
                c.save(); c.translate(w / 2f, h / 2f); c.rotate(-35f)
                rr(c, -0.1f, -0.5f, 0.1f, 0.3f, 0.05f, 0xFFD8D4C8.toInt())
                rect(c, -0.12f, -0.52f, 0.12f, -0.42f, 0xFF2A2A2A.toInt())
                c.restore()
                dot(c, w / 2f, h / 2f, 0.07f, 0xFF2A2A2A.toInt())
            }
            Furn.HAMMOCK -> {
                val (a, b) = orient(c, f)
                ln(c, a / 2f, 0f, a / 2f, 0.25f, 0xFF8A7A5A.toInt(), 0.03f); ln(c, a / 2f, b - 0.25f, a / 2f, b, 0xFF8A7A5A.toInt(), 0.03f)
                fill(0xFFC0563A.toInt()); c.drawOval(0.08f, 0.2f, a - 0.08f, b - 0.2f, p)
                for (k in 1..4) ln(c, 0.15f, 0.2f + k * (b - 0.4f) / 5f, a - 0.15f, 0.2f + k * (b - 0.4f) / 5f, 0xFFE8C060.toInt(), 0.05f)
                rr(c, a * 0.25f, 0.3f, a * 0.75f, 0.6f, 0.1f, 0xFFEAE6DC.toInt())
            }
            Furn.CHESS -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.06f, 0xFF4A3220.toInt())
                val s = (minOf(w, h) - 0.3f) / 8f
                for (i in 0..7) for (j in 0..7) rect(c, 0.15f + i * s, 0.15f + j * s, 0.15f + (i + 1) * s, 0.15f + (j + 1) * s, if ((i + j) % 2 == 0) 0xFFE8DCC0.toInt() else 0xFF6A4A2E.toInt())
                for ((i, j) in listOf(1 to 1, 3 to 2, 5 to 1, 6 to 6, 2 to 5, 4 to 6)) dot(c, 0.15f + (i + 0.5f) * s, 0.15f + (j + 0.5f) * s, s * 0.32f, if (j < 4) 0xFF1A1A1A.toInt() else 0xFFF8F4EC.toInt())
            }
            Furn.PHOTOS -> {
                val cols = intArrayOf(0xFF8AA8C8.toInt(), 0xFFC8A070.toInt(), 0xFF7A9A6A.toInt(), 0xFFB87A6A.toInt())
                var x = 0.1f; var k = 0
                while (x < w - 0.25f) {
                    val t = if (k % 2 == 0) 0.1f else 0.3f
                    rect(c, x, t, x + 0.34f, t + 0.42f, 0xFFF4F0E4.toInt())
                    rect(c, x + 0.04f, t + 0.04f, x + 0.3f, t + 0.32f, cols[(k + f.tint) % cols.size])
                    x += 0.42f; k++
                }
            }
            Furn.LAUNDRY -> {
                rr(c, 0.05f, 0.2f, w * 0.6f, h * 0.7f, 0.15f, 0xFF5A6670.toInt())
                rr(c, w * 0.35f, h * 0.45f, w - 0.05f, h - 0.1f, 0.12f, 0xFF8A3A30.toInt())
                rr(c, w * 0.15f, h * 0.55f, w * 0.55f, h - 0.15f, 0.1f, 0xFFD8D0B8.toInt())
            }
            Furn.BOOKCASE -> {
                rr(c, 0f, 0f, w, h, 0.03f, 0xFF4A3220.toInt())
                val cols = intArrayOf(0xFF8A2E2A.toInt(), 0xFF2E4A6A.toInt(), 0xFF3E5A34.toInt(), 0xFFC8A050.toInt(), 0xFF5A3A5A.toInt(), 0xFFD8D0C0.toInt())
                var x = 0.08f; var k = f.tint
                while (x < w - 0.08f) { val bw = 0.07f + (k % 3) * 0.025f; rect(c, x, 0.1f, minOf(x + bw, w - 0.08f), h - 0.1f, cols[k % cols.size]); x += bw + 0.015f; k += 5 }
            }
            Furn.CANDLES -> {
                for ((x, y) in listOf(0.3f to 0.35f, 0.62f to 0.5f, 0.4f to 0.7f)) {
                    dot(c, x * w, y * h, 0.22f, 0x30FFC860); dot(c, x * w, y * h, 0.08f, 0xFFF0E8D8.toInt()); dot(c, x * w, y * h, 0.035f, 0xFFFFB030.toInt())
                }
            }
            Furn.BOOTS -> {
                var x = 0.12f
                while (x < w - 0.2f) {
                    rr(c, x, 0.15f, x + 0.16f, h - 0.15f, 0.07f, 0xFF2A2420.toInt()); rr(c, x + 0.2f, 0.15f, x + 0.36f, h - 0.15f, 0.07f, 0xFF2A2420.toInt())
                    x += 0.5f
                }
            }
            Furn.HOTPLATE -> {
                rr(c, 0.05f, 0.05f, w - 0.05f, h - 0.05f, 0.05f, 0xFFB8B4AC.toInt())
                dot(c, w * 0.3f, h / 2f, 0.2f, 0xFF2A2A2A.toInt()); dot(c, w * 0.72f, h / 2f, 0.2f, 0xFF2A2A2A.toInt())
                dot(c, w * 0.3f, h / 2f, 0.25f, 0xFF6A6A6A.toInt()); dot(c, w * 0.3f, h / 2f, 0.2f, 0xFF8A4A2A.toInt())
                ln(c, w * 0.3f, h / 2f, w * 0.3f - 0.45f, h / 2f + 0.1f, 0xFF2A2A2A.toInt(), 0.06f)
            }
            Furn.TOWER -> {
                // The top of a corner tower: stone, battlements round the edge, a hatch.
                rect(c, 0f, 0f, w, h, 0xFF8C7A5E.toInt())
                rect(c, 0.5f, 0.5f, w - 0.5f, h - 0.5f, 0xFF6E5E46.toInt())
                var k = 0f
                while (k < w) { rect(c, k, 0f, minOf(k + 0.5f, w), 0.45f, 0xFFA8946E.toInt()); rect(c, k, h - 0.45f, minOf(k + 0.5f, w), h, 0xFFA8946E.toInt()); k += 1f }
                k = 0f
                while (k < h) { rect(c, 0f, k, 0.45f, minOf(k + 0.5f, h), 0xFFA8946E.toInt()); rect(c, w - 0.45f, k, w, minOf(k + 0.5f, h), 0xFFA8946E.toInt()); k += 1f }
                rr(c, w / 2f - 0.4f, h / 2f - 0.4f, w / 2f + 0.4f, h / 2f + 0.4f, 0.05f, 0xFF4A3A26.toInt())
            }
        }
    }

    /** A tint that's a colour (opaque) rather than a variant number. */
    private fun colour(f: Furnishing, otherwise: Int) = if ((f.tint ushr 24) != 0) f.tint else otherwise

    /** A flag pinned to the wall, by home country (see [BaseLevel] for which is whose). */
    private fun flag(c: Canvas, w: Float, h: Float, n: Int) {
        rect(c, 0f, 0f, w, h, 0xFF2A2A2A.toInt())
        val l = 0.04f; val t = 0.04f; val r = w - 0.04f; val b = h - 0.04f
        fun v(vararg cols: Int) { val s = (r - l) / cols.size; cols.forEachIndexed { i, col -> rect(c, l + i * s, t, l + (i + 1) * s, b, col) } }
        fun hz(vararg cols: Pair<Int, Float>) { var y = t; for ((col, k) in cols) { rect(c, l, y, r, y + (b - t) * k, col); y += (b - t) * k } }
        val red = 0xFFC8282E.toInt(); val white = 0xFFF4F4F0.toInt(); val green = 0xFF1E8A4A.toInt()
        when (n) {
            0 -> v(0xFF008751.toInt(), white, 0xFF008751.toInt())                                   // Nigeria
            1 -> hz(0xFFAA151B.toInt() to 0.25f, 0xFFF1BF00.toInt() to 0.5f, 0xFFAA151B.toInt() to 0.25f) // Spain
            2 -> hz(white to 0.5f, 0xFFDC143C.toInt() to 0.5f)                                     // Poland
            3 -> { rect(c, l, t, r, b, white); dot(c, (l + r) / 2f, (t + b) / 2f, (b - t) * 0.3f, 0xFFBC002D.toInt()) } // Japan
            4 -> { hz(0xFFFF9933.toInt() to 1f / 3, white to 1f / 3, 0xFF138808.toInt() to 1f / 3); line(0xFF000080.toInt(), 0.02f); c.drawCircle((l + r) / 2f, (t + b) / 2f, (b - t) * 0.12f, p); p.style = Paint.Style.FILL } // India
            5 -> { v(0xFF00853F.toInt(), 0xFFFDEF42.toInt(), 0xFFE31B23.toInt()); dot(c, (l + r) / 2f, (t + b) / 2f, (b - t) * 0.12f, 0xFF00853F.toInt()) } // Senegal
            6 -> v(0xFF169B62.toInt(), white, 0xFFFF883E.toInt())                                   // Ireland
            7 -> { rect(c, l, t, r, b, 0xFF006AA7.toInt()); val cx = l + (r - l) * 0.36f; rect(c, cx - 0.06f, t, cx + 0.06f, b, 0xFFFECC00.toInt()); rect(c, l, (t + b) / 2f - 0.06f, r, (t + b) / 2f + 0.06f, 0xFFFECC00.toInt()) } // Sweden
            8 -> { v(0xFF006847.toInt(), white, 0xFFCE1126.toInt()); dot(c, (l + r) / 2f, (t + b) / 2f, (b - t) * 0.1f, 0xFF8A6A3A.toInt()) } // Mexico
            9 -> { hz(red to 0.25f, white to 0.5f, red to 0.25f); dot(c, (l + r) / 2f, (t + b) / 2f, (b - t) * 0.14f, green) } // Lebanon
            10 -> { rect(c, l, t, r, b, 0xFF006C35.toInt()); rect(c, l + (r - l) * 0.2f, t + (b - t) * 0.3f, l + (r - l) * 0.8f, t + (b - t) * 0.42f, white)
                rect(c, l + (r - l) * 0.25f, t + (b - t) * 0.62f, l + (r - l) * 0.75f, t + (b - t) * 0.68f, white) } // Saudi Arabia
            11 -> { hz(0xFF0038A8.toInt() to 0.5f, 0xFFCE1126.toInt() to 0.5f)
                path.reset(); path.moveTo(l, t); path.lineTo(l + (b - t) * 0.86f, (t + b) / 2f); path.lineTo(l, b); path.close()
                fill(white); c.drawPath(path, p); dot(c, l + (b - t) * 0.3f, (t + b) / 2f, (b - t) * 0.1f, 0xFFFCD116.toInt()) } // Philippines
            else -> rect(c, l, t, r, b, red)
        }
    }

    /** A bed seen from above, head at the top: the frame, the mattress, the pillow, the blanket turned down. */
    private fun bed(c: Canvas, a: Float, b: Float, frame: Int, blanket: Int, double: Boolean) {
        rr(c, 0f, 0f, a, b, 0.08f, frame)
        rr(c, 0.08f, 0.08f, a - 0.08f, b - 0.08f, 0.06f, 0xFFEAE6DC.toInt())
        if (double && a > 1.5f) { rr(c, 0.18f, 0.14f, a / 2f - 0.06f, b * 0.2f, 0.08f, 0xFFFFFFFF.toInt()); rr(c, a / 2f + 0.06f, 0.14f, a - 0.18f, b * 0.2f, 0.08f, 0xFFFFFFFF.toInt()) }
        else rr(c, 0.15f, 0.12f, a - 0.15f, b * 0.24f, 0.08f, 0xFFFFFFFF.toInt())
        rr(c, 0.08f, b * 0.34f, a - 0.08f, b - 0.08f, 0.05f, blanket)
        rect(c, 0.08f, b * 0.34f, a - 0.08f, b * 0.42f, 0xFFF2EEE4.toInt())
        ln(c, a * 0.3f, b * 0.55f, a * 0.7f, b * 0.75f, 0x28000000, 0.04f)
    }

    /** A truck from above, cab at the bottom: the bonnet, the windscreen, the canvas over the back. */
    private fun truck(c: Canvas, a: Float, b: Float, col: Int) {
        for ((x, y) in listOf(-0.05f to b * 0.12f, a - 0.15f to b * 0.12f, -0.05f to b * 0.42f, a - 0.15f to b * 0.42f, -0.05f to b * 0.82f, a - 0.15f to b * 0.82f))
            rr(c, x, y, x + 0.2f, y + 0.55f, 0.06f, 0xFF151515.toInt())
        rr(c, 0.1f, 0f, a - 0.1f, b * 0.66f, 0.08f, darker(col))
        for (k in 1..5) ln(c, 0.15f, k * b * 0.11f, a - 0.15f, k * b * 0.11f, darker(darker(col)), 0.05f)
        rr(c, 0.15f, b * 0.68f, a - 0.15f, b * 0.85f, 0.08f, col)
        rect(c, 0.3f, b * 0.69f, a - 0.3f, b * 0.75f, 0xFF4A6A82.toInt())
        rr(c, 0.25f, b * 0.85f, a - 0.25f, b - 0.02f, 0.1f, col)
        ln(c, a * 0.5f, b * 0.87f, a * 0.5f, b - 0.08f, darker(col), 0.04f)
        dot(c, 0.4f, b - 0.08f, 0.07f, 0xFFF0E8B0.toInt()); dot(c, a - 0.4f, b - 0.08f, 0.07f, 0xFFF0E8B0.toInt())
    }

    /** A jeep from above, bonnet at the bottom: the seats, the spare wheel on the back. */
    private fun jeep(c: Canvas, a: Float, b: Float, col: Int) {
        for ((x, y) in listOf(-0.05f to b * 0.12f, a - 0.15f to b * 0.12f, -0.05f to b * 0.7f, a - 0.15f to b * 0.7f))
            rr(c, x, y, x + 0.2f, y + 0.5f, 0.06f, 0xFF151515.toInt())
        rr(c, 0.08f, 0.1f, a - 0.08f, b - 0.05f, 0.18f, col)
        rect(c, 0.2f, b * 0.2f, a - 0.2f, b * 0.6f, darker(col))
        rr(c, 0.25f, b * 0.42f, a / 2f - 0.05f, b * 0.56f, 0.05f, 0xFF2A2A2A.toInt()); rr(c, a / 2f + 0.05f, b * 0.42f, a - 0.25f, b * 0.56f, 0.05f, 0xFF2A2A2A.toInt())
        rect(c, 0.2f, b * 0.6f, a - 0.2f, b * 0.65f, 0xFF4A6A82.toInt())
        dot(c, a / 2f, 0.12f, 0.25f, 0xFF151515.toInt()); dot(c, a / 2f, 0.12f, 0.12f, 0xFF4A4A4A.toInt())
    }

    private fun darker(c: Int): Int {
        val r = ((c shr 16) and 255) * 3 / 4; val g = ((c shr 8) and 255) * 3 / 4; val b = (c and 255) * 3 / 4
        return (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt() shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
}
