package com.breachline.game

import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.BlurMaskFilter
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.breachline.game.core.Block
import com.breachline.game.core.GameMap
import com.breachline.game.core.Roofs
import com.breachline.game.core.Theme
import com.breachline.game.core.Tile
import com.breachline.game.core.TAU
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Paints the map (floors, walls, furniture, vehicles, shadows) in square chunks of [CHUNK] tiles, as
 * the camera comes near them (a big map in one bitmap would take far too much memory), then repaints
 * just the tiles that change in play: a smashed crate, a shattered window, scrub burnt to the ground.
 */
object MapArt {
    /** Pixels per metre of the painted map. */
    const val PX = 32
    /** Tiles along each side of a chunk. */
    const val CHUNK = 16

    /** Paints chunk (cx, cy) into [reuse] if given (a spare chunk bitmap), or a new bitmap. */
    fun chunk(m: GameMap, cx: Int, cy: Int, reuse: Bitmap?): Bitmap {
        desert = m.theme == Theme.DESERT
        snow = m.theme == Theme.SNOW
        val bmp = reuse ?: Bitmap.createBitmap(CHUNK * PX, CHUNK * PX, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(-cx * CHUNK * PX.toFloat(), -cy * CHUNK * PX.toFloat())
        val x0 = cx * CHUNK
        val y0 = cy * CHUNK
        paint(c, m, x0, y0, min(m.w - 1, x0 + CHUNK - 1), min(m.h - 1, y0 + CHUNK - 1))
        return bmp
    }

    /** The whole map in one bitmap at [px] pixels per metre (for the briefing's satellite view). */
    fun overview(m: GameMap, px: Float): Bitmap {
        desert = m.theme == Theme.DESERT
        snow = m.theme == Theme.SNOW
        val bmp = Bitmap.createBitmap((m.w * px).toInt().coerceAtLeast(1), (m.h * px).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(px / PX, px / PX)
        paint(c, m, 0, 0, m.w - 1, m.h - 1)
        return bmp
    }

    /** Repaints the tiles around (x, y) on chunk (cx, cy) after it changed. */
    fun repaint(bmp: Bitmap, m: GameMap, cx: Int, cy: Int, x: Int, y: Int) {
        desert = m.theme == Theme.DESERT
        snow = m.theme == Theme.SNOW
        val c = Canvas(bmp)
        c.translate(-cx * CHUNK * PX.toFloat(), -cy * CHUNK * PX.toFloat())
        val x0 = cx * CHUNK
        val y0 = cy * CHUNK
        paint(c, m, max(x0, x - 1), max(y0, y - 1), min(x0 + CHUNK - 1, x + 1), min(y0 + CHUNK - 1, y + 1))
    }

    /** Paints tiles x0..x1, y0..y1 (everything is clipped to that box; neighbours are drawn for their shadows). */
    private fun paint(c: Canvas, m: GameMap, x0: Int, y0: Int, x1: Int, y1: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save()
        c.clipRect(x0 * PX.toFloat(), y0 * PX.toFloat(), (x1 + 1f) * PX, (y1 + 1f) * PX)
        val ax = maxOf(0, x0 - 1)
        val ay = maxOf(0, y0 - 1)
        val bx = minOf(m.w - 1, x1 + 1)
        val by = minOf(m.h - 1, y1 + 1)
        for (y in ay..by) for (x in ax..bx) {
            val t = m.tiles[y * m.w + x]
            val floor = if (t.isFloor) t else m.underlay[y * m.w + x]
            drawFloor(c, p, floor, x, y, Random(x * 7919 + y * 104729), m)
        }

        // Where a blast door will come down: a steel track across the floor, hazard-striped at its ends.
        for (i in m.blastTiles) {
            val x = i % m.w
            val y = i / m.w
            if (x !in ax..bx || y !in ay..by || m.tiles[i] == Tile.BLAST) continue
            val across = m.blocks(x - 1, y, Block.MOVE) || m.blocks(x + 1, y, Block.MOVE) || m.blastTiles.contains(i - 1) || m.blastTiles.contains(i + 1)
            p.color = 0xFF2E3338.toInt()
            if (!across) c.drawRect(x * PX + PX * 0.38f, y * PX.toFloat(), x * PX + PX * 0.62f, (y + 1f) * PX, p)
            else c.drawRect(x * PX.toFloat(), y * PX + PX * 0.38f, (x + 1f) * PX, y * PX + PX * 0.62f, p)
            p.color = 0xFFE3B32A.toInt()
            if (!across) { c.drawRect(x * PX + PX * 0.42f, y * PX + PX * 0.1f, x * PX + PX * 0.58f, y * PX + PX * 0.3f, p) }
            else c.drawRect(x * PX + PX * 0.1f, y * PX + PX * 0.42f, x * PX + PX * 0.3f, y * PX + PX * 0.58f, p)
        }

        // Soft shadows, light coming from the top-left.
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x78000000
            maskFilter = BlurMaskFilter(PX * 0.16f, BlurMaskFilter.Blur.NORMAL)
        }
        for (y in ay..by) for (x in ax..bx) {
            val t = m.tile(x, y)
            val ox = PX * 0.16f
            val oy = PX * 0.22f
            when (t) {
                Tile.WALL, Tile.WINDOW, Tile.THIN_WALL, Tile.CONTAINER -> c.drawRect(x * PX + ox, y * PX + oy, (x + 1) * PX + ox, (y + 1) * PX + oy, shadow)
                Tile.PILLAR -> c.drawCircle((x + 0.5f) * PX + ox, (y + 0.5f) * PX + oy, PX * 0.4f, shadow)
                Tile.CRATE, Tile.HEDGE, Tile.SANDBAG -> c.drawRect(x * PX + ox * 0.6f, y * PX + oy * 0.6f, (x + 1) * PX + ox * 0.6f, (y + 1) * PX + oy * 0.6f, shadow)
                Tile.ROCK -> c.drawCircle((x + 0.5f) * PX + ox * 0.7f, (y + 0.5f) * PX + oy * 0.7f, PX * 0.5f, shadow)
                else -> {}
            }
        }
        drawVans(c, p, m)

        for (y in ay..by) for (x in ax..bx) {
            when (m.tile(x, y)) {
                Tile.CRATE -> drawCover(c, p, m, x, y)
                Tile.ROCK -> drawRock(c, p, m, x, y, Random(x * 613 + y * 211))
                Tile.SANDBAG -> drawSandbags(c, p, m, x, y)
                Tile.HEDGE -> if (snow) drawPine(c, p, x, y, Random(x * 31 + y * 977)) else drawHedge(c, p, x, y, Random(x * 31 + y * 977))
                Tile.DRIFT -> drawDrift(c, p, m, x, y, Random(x * 17 + y * 389))
                Tile.PILLAR -> {
                    p.color = 0xFF464B53.toInt()
                    c.drawCircle((x + 0.5f) * PX, (y + 0.5f) * PX, PX * 0.38f, p)
                    p.color = 0xFF5C626B.toInt()
                    c.drawCircle((x + 0.42f) * PX, (y + 0.42f) * PX, PX * 0.22f, p)
                }
                else -> {}
            }
        }

        // Walls on top, with a lighter rim where they meet a room.
        for (y in ay..by) for (x in ax..bx) {
            val t = m.tile(x, y)
            if (t == Tile.SHATTERED) { drawShattered(c, p, m, x, y); continue }
            if (t == Tile.THIN_WALL) { drawThinWall(c, p, m, x, y); continue }
            if (t == Tile.BLAST) { drawBlast(c, p, m, x, y); continue }
            if (t == Tile.RUBBLE) { drawRubble(c, p, m, x, y); continue }
            if (t == Tile.CONTAINER) { drawContainer(c, p, m, x, y); continue }
            if (t == Tile.FENCE) { drawFence(c, p, m, x, y); continue }
            if (t != Tile.WALL && t != Tile.WINDOW) continue
            p.color = if (desert) 0xFF4E4232.toInt() else 0xFF23272E.toInt()
            c.drawRect(x * PX.toFloat(), y * PX.toFloat(), (x + 1f) * PX, (y + 1f) * PX, p)
            if (t == Tile.WINDOW) {
                p.color = 0xFF2F3640.toInt()
                c.drawRect(x * PX.toFloat(), (y + 0.3f) * PX, (x + 1f) * PX, (y + 0.7f) * PX, p)
                p.color = 0xAA9EC4D8.toInt()
                c.drawRect(x * PX.toFloat(), (y + 0.42f) * PX, (x + 1f) * PX, (y + 0.58f) * PX, p)
                p.color = 0x66FFFFFF
                c.drawRect((x + 0.15f) * PX, (y + 0.44f) * PX, (x + 0.45f) * PX, (y + 0.48f) * PX, p)
            }
        }
        p.color = if (desert) 0xFF8C7656.toInt() else 0xFF4A515C.toInt()
        val e = PX * 0.07f
        for (y in ay..by) for (x in ax..bx) {
            if (m.tile(x, y) != Tile.WALL) continue
            val fx = x * PX.toFloat()
            val fy = y * PX.toFloat()
            if (open(m, x, y - 1)) c.drawRect(fx, fy, fx + PX, fy + e, p)
            if (open(m, x, y + 1)) c.drawRect(fx, fy + PX - e, fx + PX, fy + PX, p)
            if (open(m, x - 1, y)) c.drawRect(fx, fy, fx + e, fy + PX, p)
            if (open(m, x + 1, y)) c.drawRect(fx + PX - e, fy, fx + PX, fy + PX, p)
        }
        FurnitureArt.paint(c, m, ax, ay, bx, by)
        drawExtractLabel(c, m)
        c.restore()
    }

    /** A blown-out window: the frame's ends, broken glass on the sill, and a gap you can climb through. */
    private fun drawShattered(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        val wall = if (desert) 0xFF4E4232.toInt() else 0xFF23272E.toInt()
        val horizontal = m.tile(x - 1, y).let { it == Tile.WALL || it == Tile.WINDOW || it == Tile.SHATTERED } ||
            m.tile(x + 1, y).let { it == Tile.WALL || it == Tile.WINDOW || it == Tile.SHATTERED }
        p.color = 0xFF3A3F47.toInt()
        c.drawRect(l, t, l + PX, t + PX, p)
        p.color = wall
        if (horizontal) {
            c.drawRect(l, t, l + PX, t + PX * 0.18f, p)
            c.drawRect(l, t + PX * 0.82f, l + PX, t + PX, p)
        } else {
            c.drawRect(l, t, l + PX * 0.18f, t + PX, p)
            c.drawRect(l + PX * 0.82f, t, l + PX, t + PX, p)
        }
        val r = Random(x * 131 + y * 71)
        repeat(9) {
            p.color = if (it % 3 == 0) 0xCCE8F4FA.toInt() else 0x889EC4D8.toInt()
            val sx = l + PX * (0.15f + r.nextFloat() * 0.7f)
            val sy = t + PX * (0.15f + r.nextFloat() * 0.7f)
            val s = PX * (0.03f + r.nextFloat() * 0.05f)
            c.drawRect(sx, sy, sx + s, sy + s * 0.6f, p)
        }
    }

    /**
     * A shipping container: each box (a run of container tiles) gets its own paint colour, ribbed
     * along its length, with a dark seam round its edge and the doors at one end.
     */
    private fun drawContainer(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        // The box's top-left corner picks the colour, so the whole box is one colour.
        var ax = x
        var ay = y
        while (m.tile(ax - 1, y) == Tile.CONTAINER && x - ax < 8) ax--
        while (m.tile(ax, ay - 1) == Tile.CONTAINER && y - ay < 8) ay--
        val col = CONTAINER_COLOURS[((ax * 73856093) xor (ay * 19349663)).mod(CONTAINER_COLOURS.size)]
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        p.color = col
        c.drawRect(l, t, l + PX, t + PX, p)
        // Ribs across the short side.
        val tall = m.tile(x, y - 1) == Tile.CONTAINER || m.tile(x, y + 1) == Tile.CONTAINER
        p.color = shade(col, -22)
        for (k in 0 until 5) {
            val o = PX * (0.1f + k * 0.2f)
            if (tall) c.drawRect(l, t + o, l + PX, t + o + 2f, p) else c.drawRect(l + o, t, l + o + 2f, t + PX, p)
        }
        p.color = shade(col, 26)
        for (k in 0 until 5) {
            val o = PX * (0.1f + k * 0.2f) + 2f
            if (tall) c.drawRect(l, t + o, l + PX, t + o + 1.5f, p) else c.drawRect(l + o, t, l + o + 1.5f, t + PX, p)
        }
        // The box's edge.
        p.color = 0xCC15171A.toInt()
        val e = PX * 0.07f
        if (m.tile(x, y - 1) != Tile.CONTAINER) c.drawRect(l, t, l + PX, t + e, p)
        if (m.tile(x, y + 1) != Tile.CONTAINER) c.drawRect(l, t + PX - e, l + PX, t + PX, p)
        if (m.tile(x - 1, y) != Tile.CONTAINER) c.drawRect(l, t, l + e, t + PX, p)
        if (m.tile(x + 1, y) != Tile.CONTAINER) c.drawRect(l + PX - e, t, l + PX, t + PX, p)
    }

    /** Chain-link: posts every few metres, a mesh you can see through, a strand of wire on top. */
    private fun drawFence(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        val horizontal = m.tile(x - 1, y) == Tile.FENCE || m.tile(x + 1, y) == Tile.FENCE
        p.color = 0x99A9B0B6.toInt()
        p.strokeWidth = 1.2f
        val mid = PX * 0.5f
        if (horizontal) {
            var k = 0f
            while (k < PX) {
                c.drawLine(l + k, t + mid - 4f, l + k + 4f, t + mid + 4f, p)
                c.drawLine(l + k + 4f, t + mid - 4f, l + k, t + mid + 4f, p)
                k += 4f
            }
            p.color = 0xFFB8BEC4.toInt(); p.strokeWidth = 1.6f
            c.drawLine(l, t + mid - 4f, l + PX, t + mid - 4f, p)
            if (x % 3 == 0) { p.color = 0xFF5E646B.toInt(); c.drawCircle(l + 3f, t + mid, PX * 0.1f, p) }
        } else {
            var k = 0f
            while (k < PX) {
                c.drawLine(l + mid - 4f, t + k, l + mid + 4f, t + k + 4f, p)
                c.drawLine(l + mid - 4f, t + k + 4f, l + mid + 4f, t + k, p)
                k += 4f
            }
            p.color = 0xFFB8BEC4.toInt(); p.strokeWidth = 1.6f
            c.drawLine(l + mid - 4f, t, l + mid - 4f, t + PX, p)
            if (y % 3 == 0) { p.color = 0xFF5E646B.toInt(); c.drawCircle(l + mid, t + 3f, PX * 0.1f, p) }
        }
    }

    private val CONTAINER_COLOURS = intArrayOf(
        0xFF8E3B2E.toInt(), 0xFF2F5D7C.toInt(), 0xFF3F6B45.toInt(), 0xFFB07A2A.toInt(),
        0xFF6B6F75.toInt(), 0xFF7A3F5E.toInt(), 0xFF2E6E6A.toInt(), 0xFFA8552C.toInt(),
    )

    private fun thinWallColor() = if (desert) 0xFF7C6347.toInt() else 0xFF59606A.toInt()

    private fun runsAcross(m: GameMap, x: Int, y: Int) =
        listOf(m.tile(x - 1, y), m.tile(x + 1, y)).any { it == Tile.WALL || it == Tile.THIN_WALL || it == Tile.RUBBLE || it == Tile.DOOR }

    /** A thin wall: lighter than a real one, laid in courses (mud brick in the desert, plaster board in town). */
    private fun drawThinWall(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        val base = thinWallColor()
        p.color = base
        c.drawRect(l, t, l + PX, t + PX, p)
        val across = runsAcross(m, x, y)
        p.color = shade(base, -22)
        val n = if (desert) 3 else 2
        for (i in 1 until n + 1) {
            if (across) {
                val ly = t + PX * i / (n + 1f)
                c.drawRect(l, ly - 0.8f, l + PX, ly + 0.8f, p)
                val jx = l + PX * (if (i % 2 == 0) 0.3f else 0.7f)
                c.drawRect(jx - 0.8f, ly - PX / (n + 1f), jx + 0.8f, ly, p)
            } else {
                val lx = l + PX * i / (n + 1f)
                c.drawRect(lx - 0.8f, t, lx + 0.8f, t + PX, p)
                val jy = t + PX * (if (i % 2 == 0) 0.3f else 0.7f)
                c.drawRect(lx - PX / (n + 1f), jy - 0.8f, lx, jy + 0.8f, p)
            }
        }
        // A crack or two, so it reads as something that gives.
        val r = Random(x * 53 + y * 97)
        p.color = shade(base, -40)
        p.strokeWidth = 1.4f
        val sx = l + PX * (0.2f + r.nextFloat() * 0.6f)
        val sy = t + PX * (0.2f + r.nextFloat() * 0.6f)
        c.drawLine(sx, sy, sx + PX * 0.18f, sy + PX * 0.12f, p)
        c.drawLine(sx + PX * 0.18f, sy + PX * 0.12f, sx + PX * 0.12f, sy + PX * 0.28f, p)
    }

    /** A thin wall blown open: broken ends on either side and rubble across the gap. */
    private fun drawRubble(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        val base = thinWallColor()
        val r = Random(x * 211 + y * 37)
        p.color = base
        if (runsAcross(m, x, y)) {
            c.drawRect(l, t, l + PX * 0.12f, t + PX, p)
            c.drawRect(l + PX * 0.88f, t, l + PX, t + PX, p)
        } else {
            c.drawRect(l, t, l + PX, t + PX * 0.12f, p)
            c.drawRect(l, t + PX * 0.88f, l + PX, t + PX, p)
        }
        repeat(14) {
            p.color = shade(base, r.nextInt(-30, 20))
            val sx = l + PX * (0.1f + r.nextFloat() * 0.8f)
            val sy = t + PX * (0.1f + r.nextFloat() * 0.8f)
            val s = PX * (0.05f + r.nextFloat() * 0.1f)
            c.drawRect(sx, sy, sx + s, sy + s * (0.5f + r.nextFloat() * 0.5f), p)
        }
    }

    private var desert = false
    private var snow = false

    private fun open(m: GameMap, x: Int, y: Int): Boolean {
        if (!m.inBounds(x, y)) return false
        val t = m.tile(x, y)
        return t != Tile.WALL && t != Tile.WINDOW && t != Tile.THIN_WALL
    }

    private fun shade(color: Int, amount: Int): Int {
        val r = ((color shr 16) and 0xFF) + amount
        val g = ((color shr 8) and 0xFF) + amount
        val b = (color and 0xFF) + amount
        return (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    }

    private fun specks(c: Canvas, p: Paint, x: Int, y: Int, base: Int, n: Int, spread: Int, size: Float, rnd: Random) {
        repeat(n) {
            p.color = shade(base, rnd.nextInt(-spread, spread + 1))
            val sx = x * PX + rnd.nextFloat() * PX
            val sy = y * PX + rnd.nextFloat() * PX
            c.drawRect(sx, sy, sx + size, sy + size, p)
        }
    }

    /** A blast door, down: a thick steel slab, yellow-and-black hazard stripes along it. */
    private fun drawBlast(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val tp = y * PX.toFloat()
        p.color = 0xFF3D434A.toInt()
        c.drawRect(l, tp, l + PX, tp + PX, p)
        c.save()
        c.clipRect(l + PX * 0.12f, tp + PX * 0.12f, l + PX * 0.88f, tp + PX * 0.88f)
        p.color = 0xFFE3B32A.toInt()
        c.drawRect(l, tp, l + PX, tp + PX, p)
        p.color = 0xFF16181A.toInt()
        p.strokeWidth = PX * 0.12f
        var k = -PX.toFloat()
        while (k < PX * 2) { c.drawLine(l + k, tp + PX, l + k + PX, tp, p); k += PX * 0.34f }
        c.restore()
        p.color = 0xFF5A626A.toInt()
        c.drawRect(l, tp, l + PX, tp + PX * 0.1f, p)
    }

    private fun drawFloor(c: Canvas, p: Paint, t: Tile, x: Int, y: Int, rnd: Random, m: GameMap) {
        val l = x * PX.toFloat()
        val tp = y * PX.toFloat()
        val r = l + PX
        val b = tp + PX
        when (t) {
            Tile.WOOD -> {
                val rows = 4
                val h = PX / rows.toFloat()
                for (i in 0 until rows) {
                    p.color = shade(0xFF6E4C30.toInt(), rnd.nextInt(-10, 11))
                    c.drawRect(l, tp + i * h, r, tp + (i + 1) * h, p)
                    p.color = 0x40000000
                    c.drawRect(l, tp + (i + 1) * h - 1.5f, r, tp + (i + 1) * h, p)
                    if (rnd.nextFloat() < 0.4f) {
                        val jx = l + rnd.nextFloat() * PX
                        c.drawRect(jx, tp + i * h, jx + 1.5f, tp + (i + 1) * h, p)
                    }
                }
                specks(c, p, x, y, 0xFF6E4C30.toInt(), 10, 14, 2f, rnd)
            }
            Tile.CARPET -> {
                p.color = 0xFF38455A.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF38455A.toInt(), 60, 8, 2f, rnd)
            }
            Tile.MARBLE -> {
                p.color = if ((x + y) % 2 == 0) 0xFFBDB6A7.toInt() else 0xFFA79F90.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0x22FFFFFF
                p.strokeWidth = 1.2f
                val vx = l + rnd.nextFloat() * PX
                c.drawLine(vx, tp, vx + (rnd.nextFloat() - 0.5f) * PX, b, p)
                p.color = 0x22000000
                c.drawRect(l, tp, r, tp + 1f, p)
                c.drawRect(l, tp, l + 1f, b, p)
            }
            Tile.SAND -> {
                p.color = 0xFFB89A68.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFFB89A68.toInt(), 40, 12, 2f, rnd)
            }
            Tile.PUDDLE -> {
                val under = if (desert) 0xFF8A6E4C.toInt() else 0xFF4F5357.toInt()
                p.color = under
                c.drawRect(l, tp, r, b, p)
                // Water pooled on the ground: dark, with a bright edge where it catches the light.
                p.color = 0xFF2E4A5E.toInt()
                val wet = { dx: Int, dy: Int -> m.tile(x + dx, y + dy) == Tile.PUDDLE }
                val e = PX * 0.12f
                c.drawRoundRect(l + (if (wet(-1, 0)) 0f else e), tp + (if (wet(0, -1)) 0f else e),
                    r - (if (wet(1, 0)) 0f else e), b - (if (wet(0, 1)) 0f else e), PX * 0.2f, PX * 0.2f, p)
                p.color = 0x3399CCEE
                c.drawRect(l + PX * 0.2f, tp + PX * 0.3f, l + PX * 0.6f, tp + PX * 0.36f, p)
                p.color = 0x2299CCEE
                c.drawRect(l + PX * 0.45f, tp + PX * 0.62f, l + PX * 0.8f, tp + PX * 0.67f, p)
            }
            Tile.DIRT -> {
                p.color = 0xFF8A6E4C.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF8A6E4C.toInt(), 45, 14, 2.5f, rnd)
            }
            Tile.GRASS -> {
                p.color = 0xFF46632F.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF46632F.toInt(), 45, 16, 3f, rnd)
            }
            Tile.PATH -> {
                p.color = 0xFF8F8775.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0x30000000
                c.drawRect(l, tp + PX / 2f - 1, r, tp + PX / 2f + 1, p)
                c.drawRect(l + PX / 2f - 1 + (if (y % 2 == 0) PX / 4f else -PX / 4f), tp, l + PX / 2f + 1 + (if (y % 2 == 0) PX / 4f else -PX / 4f), b, p)
                specks(c, p, x, y, 0xFF8F8775.toInt(), 12, 12, 2f, rnd)
            }
            Tile.SNOW -> {
                // Snow: near-white, blue in the hollows, a sparkle here and there.
                p.color = 0xFFE9EEF3.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFFDCE4EC.toInt(), 30, 10, 3f, rnd)
                p.color = 0x22597896
                if (rnd.nextFloat() < 0.4f) c.drawOval(l + rnd.nextFloat() * PX * 0.5f, tp + rnd.nextFloat() * PX * 0.6f,
                    l + PX * (0.4f + rnd.nextFloat() * 0.6f), tp + PX * (0.5f + rnd.nextFloat() * 0.5f), p)
            }
            Tile.ICE -> {
                // A frozen lake: pale blue-grey with cracks and a dusting of snow.
                p.color = 0xFFB9CEDA.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0x66FFFFFF
                if (rnd.nextFloat() < 0.5f) c.drawRect(l, tp + rnd.nextFloat() * PX, r, tp + rnd.nextFloat() * PX + 2f, p)
                p.color = 0x55607D8E; p.strokeWidth = 1.2f
                if (rnd.nextFloat() < 0.35f) c.drawLine(l + rnd.nextFloat() * PX, tp, l + rnd.nextFloat() * PX, b, p)
            }
            Tile.CHASM -> {
                // The gorge: a drop into shadow, lighter rock at its lips.
                p.color = 0xFF1A1E24.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0xFF0B0D10.toInt()
                c.drawRect(l + PX * 0.2f, tp, r - PX * 0.2f, b, p)
                p.color = 0xFF6E747C.toInt()
                val e = PX * 0.18f
                if (m.tile(x - 1, y) != Tile.CHASM) c.drawRect(l, tp, l + e, b, p)
                if (m.tile(x + 1, y) != Tile.CHASM) c.drawRect(r - e, tp, r, b, p)
                if (m.tile(x, y - 1) != Tile.CHASM) c.drawRect(l, tp, r, tp + e, p)
                if (m.tile(x, y + 1) != Tile.CHASM) c.drawRect(l, b - e, r, b, p)
            }
            Tile.WATER -> {
                // Dark harbour water, a few ripples, and a pale line where it laps the quay.
                p.color = 0xFF10222E.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0x2290B8D0
                repeat(2) {
                    val wx = l + rnd.nextFloat() * PX * 0.6f
                    val wy = tp + rnd.nextFloat() * PX
                    c.drawRect(wx, wy, wx + PX * (0.25f + rnd.nextFloat() * 0.3f), wy + 1.5f, p)
                }
                p.color = 0x55C8DCE6
                val e = PX * 0.08f
                if (m.tile(x, y - 1).let { it != Tile.WATER }) c.drawRect(l, tp, r, tp + e, p)
                if (m.tile(x, y + 1).let { it != Tile.WATER }) c.drawRect(l, b - e, r, b, p)
                if (m.tile(x - 1, y).let { it != Tile.WATER }) c.drawRect(l, tp, l + e, b, p)
                if (m.tile(x + 1, y).let { it != Tile.WATER }) c.drawRect(r - e, tp, r, b, p)
            }
            Tile.GRATING -> {
                // Facility floor grating: dark steel bars over the void, a lighter frame every few panels.
                p.color = 0xFF2A2F33.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0xFF4E565C.toInt()
                val bars = 5
                for (k in 0 until bars) {
                    val bx = l + PX * (k + 0.5f) / bars
                    c.drawRect(bx - 1.6f, tp, bx + 1.6f, b, p)
                }
                p.color = 0xFF3C4348.toInt()
                c.drawRect(l, tp + PX * 0.48f, r, tp + PX * 0.52f, p)
                p.color = 0xFF5F686F.toInt()
                if (x % 2 == 0) c.drawRect(l, tp, l + 2f, b, p)
                if (y % 2 == 0) c.drawRect(l, tp, r, tp + 2f, p)
            }
            Tile.LIFT -> {
                // A lift platform or the foot of the stairs: a steel plate with a hazard-striped edge.
                p.color = 0xFF3B4146.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF3B4146.toInt(), 18, 8, 2f, rnd)
                val e = PX * 0.16f
                fun stripes(x0: Float, y0: Float, x1: Float, y1: Float) {
                    c.save()
                    c.clipRect(x0, y0, x1, y1)
                    p.color = 0xFFE3B32A.toInt()
                    c.drawRect(x0, y0, x1, y1, p)
                    p.color = 0xFF1A1A1A.toInt()
                    p.strokeWidth = PX * 0.07f
                    var k = -PX.toFloat()
                    while (k < PX * 2) { c.drawLine(l + k, b, l + k + PX, tp, p); k += PX * 0.22f }
                    c.restore()
                }
                if (m.tile(x - 1, y) != Tile.LIFT) stripes(l, tp, l + e, b)
                if (m.tile(x + 1, y) != Tile.LIFT) stripes(r - e, tp, r, b)
                if (m.tile(x, y - 1) != Tile.LIFT) stripes(l, tp, r, tp + e)
                if (m.tile(x, y + 1) != Tile.LIFT) stripes(l, b - e, r, b)
                p.color = 0x30FFFFFF
                c.drawCircle((x + 0.5f) * PX, (y + 0.5f) * PX, PX * 0.12f, p)
            }
            Tile.VENT -> {
                // An air duct: galvanised steel, a seam every metre, a louvred grille now and then.
                p.color = 0xFF6F777E.toInt()
                c.drawRect(l, tp, r, b, p)
                p.color = 0xFF8A939A.toInt()
                c.drawRect(l + PX * 0.08f, tp + PX * 0.08f, r - PX * 0.08f, b - PX * 0.08f, p)
                p.color = 0xFF545B61.toInt()
                c.drawRect(l, tp, l + 2f, b, p)
                if ((x * 3 + y) % 4 == 0) {
                    p.color = 0xFF3C4247.toInt()
                    for (k in 0 until 4) c.drawRect(l + PX * 0.2f, tp + PX * (0.22f + k * 0.16f), r - PX * 0.2f, tp + PX * (0.28f + k * 0.16f), p)
                }
            }
            Tile.BEDROCK -> {
                // The mountain: dark, rough rock with a few cracks and lighter flecks.
                p.color = 0xFF17191C.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF17191C.toInt(), 22, 14, 3f, rnd)
                p.color = 0x22FFFFFF
                if (rnd.nextFloat() < 0.25f) c.drawLine(l + rnd.nextFloat() * PX, tp + rnd.nextFloat() * PX, l + rnd.nextFloat() * PX, tp + rnd.nextFloat() * PX, p)
            }
            Tile.DECK -> {
                // Steel deck plate: worn paint, weld seams, a raised tread pattern.
                p.color = 0xFF4C5652.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF4C5652.toInt(), 25, 10, 2f, rnd)
                p.color = 0x22FFFFFF
                for (k in 0 until 4) for (j in 0 until 4) {
                    val dx = l + PX * (0.12f + k * 0.25f)
                    val dy = tp + PX * (0.12f + j * 0.25f)
                    if ((k + j) % 2 == 0) c.drawRect(dx, dy, dx + PX * 0.1f, dy + 1.5f, p) else c.drawRect(dx, dy, dx + 1.5f, dy + PX * 0.1f, p)
                }
                p.color = 0x40000000
                if (x % 3 == 0) c.drawRect(l, tp, l + 1.5f, b, p)
                if (y % 2 == 0) c.drawRect(l, tp, r, tp + 1.5f, p)
            }
            Tile.ASPHALT, Tile.EXTRACT -> if (snow && t == Tile.ASPHALT) {
                // A road through the snow: packed and grey, two dark ruts.
                p.color = 0xFFB3B9BF.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFFB3B9BF.toInt(), 30, 10, 2f, rnd)
                p.color = 0x33303A44
                val horiz = m.tile(x - 1, y) == Tile.ASPHALT && m.tile(x + 1, y) == Tile.ASPHALT
                if (horiz) { c.drawRect(l, tp + PX * 0.3f, r, tp + PX * 0.38f, p); c.drawRect(l, tp + PX * 0.62f, r, tp + PX * 0.7f, p) }
                else { c.drawRect(l + PX * 0.3f, tp, l + PX * 0.38f, b, p); c.drawRect(l + PX * 0.62f, tp, l + PX * 0.7f, b, p) }
            } else {
                p.color = 0xFF34363A.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF34363A.toInt(), 40, 9, 2f, rnd)
                if (!desert && y == m.h - 2 && x % 2 == 0) {
                    p.color = 0xAAD8D2B8.toInt()
                    c.drawRect(l + PX * 0.1f, tp + PX * 0.45f, r - PX * 0.1f, tp + PX * 0.55f, p)
                }
                if (t == Tile.EXTRACT) {
                    p.color = 0x66E8C547
                    p.strokeWidth = PX * 0.1f
                    c.save()
                    c.clipRect(l, tp, r, b)
                    var k = -PX.toFloat()
                    while (k < PX * 2) {
                        c.drawLine(l + k, b, l + k + PX, tp, p)
                        k += PX * 0.5f
                    }
                    c.restore()
                }
            }
            else -> {
                p.color = 0xFF5F6266.toInt()
                c.drawRect(l, tp, r, b, p)
                specks(c, p, x, y, 0xFF5F6266.toInt(), 30, 10, 2f, rnd)
                p.color = 0x1A000000
                c.drawRect(l, tp, r, tp + 1f, p)
                c.drawRect(l, tp, l + 1f, b, p)
            }
        }
    }

    private fun drawCover(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val under = m.underlay[y * m.w + x]
        val same = { dx: Int, dy: Int -> m.tile(x + dx, y + dy) == Tile.CRATE }
        val i = PX * 0.1f
        val l = x * PX + if (same(-1, 0)) 0f else i
        val r = (x + 1) * PX - if (same(1, 0)) 0f else i
        val t = y * PX + if (same(0, -1)) 0f else i
        val b = (y + 1) * PX - if (same(0, 1)) 0f else i
        when (under) {
            Tile.WOOD, Tile.CARPET -> { // office desk
                p.color = 0xFF5B4128.toInt(); c.drawRect(l, t, r, b, p)
                p.color = 0xFF6B4D30.toInt(); c.drawRect(l + 2, t + 2, r - 2, b - 4, p)
                p.color = 0xFF1C1F24.toInt()
                c.drawRect(x * PX + PX * 0.3f, y * PX + PX * 0.2f, x * PX + PX * 0.7f, y * PX + PX * 0.32f, p)
                p.color = 0xFFE6E2D6.toInt()
                c.drawRect(x * PX + PX * 0.2f, y * PX + PX * 0.52f, x * PX + PX * 0.42f, y * PX + PX * 0.78f, p)
            }
            Tile.MARBLE -> { // reception counter
                p.color = 0xFF3A3632.toInt(); c.drawRect(l, t, r, b, p)
                p.color = 0xFF57504A.toInt(); c.drawRect(l, t, r, t + PX * 0.18f, p)
            }
            else -> { // wooden crate or sandbag
                p.color = 0xFF846640.toInt(); c.drawRect(l, t, r, b, p)
                p.color = 0xFF6A5132.toInt()
                p.strokeWidth = PX * 0.06f
                c.drawLine(l, t, r, b, p)
                c.drawLine(r, t, l, b, p)
                p.style = Paint.Style.STROKE
                c.drawRect(l + 2, t + 2, r - 2, b - 2, p)
                p.style = Paint.Style.FILL
            }
        }
    }

    /** A boulder: a few overlapping lumps of stone, lit from the top left, run together with its neighbours. */
    private fun drawRock(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int, rnd: Random) {
        val base = if (desert) 0xFF8C7A62.toInt() else 0xFF6E7076.toInt()
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        // Bridge into rock next door so an outcrop reads as one mass.
        p.color = shade(base, -18)
        if (m.tile(x + 1, y) == Tile.ROCK) c.drawRect(l + PX * 0.5f, t + PX * 0.2f, l + PX * 1.5f, t + PX * 0.8f, p)
        if (m.tile(x, y + 1) == Tile.ROCK) c.drawRect(l + PX * 0.2f, t + PX * 0.5f, l + PX * 0.8f, t + PX * 1.5f, p)
        repeat(4) {
            val cx = l + PX * (0.3f + rnd.nextFloat() * 0.4f)
            val cy = t + PX * (0.3f + rnd.nextFloat() * 0.4f)
            val r = PX * (0.26f + rnd.nextFloat() * 0.16f)
            p.color = shade(base, -22)
            c.drawCircle(cx + r * 0.12f, cy + r * 0.15f, r, p)
            p.color = shade(base, rnd.nextInt(-8, 9))
            c.drawCircle(cx, cy, r * 0.92f, p)
            p.color = shade(base, 24)
            c.drawCircle(cx - r * 0.3f, cy - r * 0.32f, r * 0.38f, p)
        }
        // A crack or two.
        p.color = shade(base, -40)
        p.strokeWidth = 1.2f
        val sx = l + PX * (0.3f + rnd.nextFloat() * 0.3f)
        val sy = t + PX * (0.35f + rnd.nextFloat() * 0.3f)
        c.drawLine(sx, sy, sx + PX * 0.2f, sy + PX * 0.08f, p)
    }

    /** A sandbag wall: rows of fat tan bags, laid along the wall's line, staggered. */
    private fun drawSandbags(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int) {
        val l = x * PX.toFloat()
        val t = y * PX.toFloat()
        val across = m.tile(x - 1, y) == Tile.SANDBAG || m.tile(x + 1, y) == Tile.SANDBAG
        val rows = 2
        for (row in 0 until rows) {
            for (k in -1..2) {
                val off = if (row % 2 == 0) 0f else 0.25f
                val a = (k * 0.5f + off)
                if (a < -0.25f || a > 0.95f) continue
                val bx0: Float; val by0: Float; val bx1: Float; val by1: Float
                if (across) {
                    bx0 = l + PX * a; bx1 = bx0 + PX * 0.52f
                    by0 = t + PX * (0.08f + row * 0.43f); by1 = by0 + PX * 0.42f
                } else {
                    by0 = t + PX * a; by1 = by0 + PX * 0.52f
                    bx0 = l + PX * (0.08f + row * 0.43f); bx1 = bx0 + PX * 0.42f
                }
                p.color = 0xFF6E5C3E.toInt()
                c.drawRoundRect(bx0 + 1.5f, by0 + 1.5f, bx1 + 1.5f, by1 + 1.5f, PX * 0.16f, PX * 0.16f, p)
                p.color = if ((row + k) % 2 == 0) 0xFFB39C6E.toInt() else 0xFFA48E62.toInt()
                c.drawRoundRect(bx0, by0, bx1, by1, PX * 0.16f, PX * 0.16f, p)
                p.color = 0x55FFFFFF
                c.drawRoundRect(bx0 + PX * 0.06f, by0 + PX * 0.05f, bx1 - PX * 0.2f, by0 + PX * 0.14f, PX * 0.05f, PX * 0.05f, p)
            }
        }
    }

    /** A pine from above: a dark star of boughs with snow lying on them. */
    private fun drawPine(c: Canvas, p: Paint, x: Int, y: Int, rnd: Random) {
        val cx = (x + 0.5f) * PX + (rnd.nextFloat() - 0.5f) * PX * 0.2f
        val cy = (y + 0.5f) * PX + (rnd.nextFloat() - 0.5f) * PX * 0.2f
        p.color = 0x33000000
        c.drawCircle(cx + PX * 0.12f, cy + PX * 0.16f, PX * 0.55f, p)
        for (k in 0 until 3) {
            val r = PX * (0.55f - k * 0.15f)
            p.color = if (k == 0) 0xFF1F3A2A.toInt() else if (k == 1) 0xFF294A35.toInt() else 0xFF335A40.toInt()
            for (j in 0 until 8) {
                val a = j * TAU / 8 + k * 0.3f
                c.drawCircle(cx + cos(a) * r * 0.55f, cy + sin(a) * r * 0.55f, r * 0.45f, p)
            }
        }
        p.color = 0xCCF2F6FA.toInt()
        repeat(5) {
            val a = rnd.nextFloat() * TAU
            val d = PX * (0.1f + rnd.nextFloat() * 0.3f)
            c.drawCircle(cx + cos(a) * d, cy + sin(a) * d, PX * (0.06f + rnd.nextFloat() * 0.06f), p)
        }
    }

    /** A bank of snow: soft white mounds run together. */
    private fun drawDrift(c: Canvas, p: Paint, m: GameMap, x: Int, y: Int, rnd: Random) {
        repeat(4) {
            val cx = (x + 0.2f + rnd.nextFloat() * 0.6f) * PX
            val cy = (y + 0.2f + rnd.nextFloat() * 0.6f) * PX
            val r = PX * (0.38f + rnd.nextFloat() * 0.2f)
            p.color = 0xFFB6C3CF.toInt()
            c.drawCircle(cx + r * 0.15f, cy + r * 0.2f, r, p)
            p.color = 0xFFF4F7FA.toInt()
            c.drawCircle(cx, cy, r * 0.9f, p)
        }
    }

    private fun drawHedge(c: Canvas, p: Paint, x: Int, y: Int, rnd: Random) {
        repeat(7) {
            p.color = if (it % 2 == 0) 0xFF2D4720.toInt() else 0xFF3A5A2A.toInt()
            c.drawCircle((x + 0.2f + rnd.nextFloat() * 0.6f) * PX, (y + 0.2f + rnd.nextFloat() * 0.6f) * PX, PX * (0.25f + rnd.nextFloat() * 0.15f), p)
        }
    }

    /** Every separate block of van tiles is one vehicle, cab towards the long side's end. */
    private fun drawVans(c: Canvas, p: Paint, m: GameMap) {
        val seen = BooleanArray(m.w * m.h)
        for (y in 0 until m.h) for (x in 0 until m.w) {
            if (m.tile(x, y) != Tile.VAN || seen[y * m.w + x]) continue
            var minX = x; var minY = y; var maxX = x; var maxY = y
            val stack = ArrayList<Int>()
            stack.add(y * m.w + x); seen[y * m.w + x] = true
            while (stack.isNotEmpty()) {
                val cell = stack.removeAt(stack.size - 1)
                val cx = cell % m.w; val cy = cell / m.w
                minX = minOf(minX, cx); minY = minOf(minY, cy); maxX = maxOf(maxX, cx); maxY = maxOf(maxY, cy)
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx; val ny = cy + dy
                    if (m.inBounds(nx, ny) && m.tile(nx, ny) == Tile.VAN && !seen[ny * m.w + nx]) { seen[ny * m.w + nx] = true; stack.add(ny * m.w + nx) }
                }
            }
            drawVan(c, p, minX, minY, maxX, maxY)
        }
    }

    private fun drawVan(c: Canvas, p: Paint, minX: Int, minY: Int, maxX: Int, maxY: Int) {
        val along = maxX - minX >= maxY - minY
        c.save()
        // Draw it lengthways along x, turned a quarter for vehicles parked north-south (cab to the north).
        val cx = (minX + maxX + 1) * PX / 2f
        val cy = (minY + maxY + 1) * PX / 2f
        val len = (if (along) maxX - minX + 1 else maxY - minY + 1) * PX.toFloat()
        val wid = (if (along) maxY - minY + 1 else maxX - minX + 1) * PX.toFloat()
        c.translate(cx, cy)
        if (!along) c.rotate(-90f)
        val r = RectF(-len / 2f + 4f, -wid / 2f + 6f, len / 2f - 4f, wid / 2f - 6f)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x80000000.toInt(); maskFilter = BlurMaskFilter(PX * 0.2f, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawRoundRect(RectF(r.left + 8, r.top + 10, r.right + 8, r.bottom + 10), PX * 0.25f, PX * 0.25f, shadow)
        p.color = 0xFF1A1A1A.toInt()
        for (wx in floatArrayOf(r.left + PX * 0.5f, r.right - PX * 0.7f)) {
            c.drawRect(wx, r.top - 4f, wx + PX * 0.45f, r.top + 4f, p)
            c.drawRect(wx, r.bottom - 4f, wx + PX * 0.45f, r.bottom + 4f, p)
        }
        val body = if (desert) 0xFF7A6A4A.toInt() else 0xFF2F3A2C.toInt()
        val roof = if (desert) 0xFF8E7C58.toInt() else 0xFF3C4A38.toInt()
        p.color = body; c.drawRoundRect(r, PX * 0.25f, PX * 0.25f, p)
        p.color = roof
        c.drawRoundRect(RectF(r.left + 6, r.top + 6, r.right - PX * 0.9f, r.bottom - 6), PX * 0.15f, PX * 0.15f, p)
        p.color = 0xFF1B2733.toInt()
        c.drawRoundRect(RectF(r.right - PX * 0.8f, r.top + 8, r.right - PX * 0.35f, r.bottom - 8), PX * 0.1f, PX * 0.1f, p)
        p.color = 0x22FFFFFF
        for (k in 1..3) c.drawRect(r.left + k * PX * 0.6f, r.top + 8, r.left + k * PX * 0.6f + 2, r.bottom - 8, p)
        c.restore()
    }

    /** Pixels per metre of a painted roof (flat colour, so it needn't be as fine as the map). */
    const val ROOF_PX = 12

    /**
     * Paints building [b]'s roof over its bounds: flat plaster in the desert, tar and gravel in town,
     * a parapet round the edge, and a few vents, water tanks and AC boxes on top.
     */
    fun roof(m: GameMap, roofs: Roofs, b: Int): Bitmap {
        val bx0 = roofs.bounds[b * 4]
        val by0 = roofs.bounds[b * 4 + 1]
        val bw = roofs.bounds[b * 4 + 2] - bx0 + 1
        val bh = roofs.bounds[b * 4 + 3] - by0 + 1
        val px = ROOF_PX.toFloat()
        val bmp = Bitmap.createBitmap(bw * ROOF_PX, bh * ROOF_PX, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        val sand = m.theme == Theme.DESERT
        val r = Random(b * 7717 + 3)
        fun on(x: Int, y: Int) = m.inBounds(x, y) && roofs.building[y * m.w + x] == b
        val snowy = m.theme == Theme.SNOW
        val base = if (sand) 0xFFB59E7E.toInt() else if (snowy) 0xFFE4EAF0.toInt() else 0xFF4A4F57.toInt()
        // Doors, holes and broken windows in the outside wall are left open: you see them from above.
        fun hole(x: Int, y: Int) = m.inBounds(x, y) && roofs.opening[y * m.w + x] && Roofs.see(m.tiles[y * m.w + x])
        for (y in 0 until bh) for (x in 0 until bw) {
            if (!on(bx0 + x, by0 + y) || hole(bx0 + x, by0 + y)) continue
            p.color = base
            c.drawRect(x * px, y * px, (x + 1) * px, (y + 1) * px, p)
        }
        // The parapet: a raised rim along every outer edge, lit from the top-left.
        val e = px * 0.22f
        val lit = if (sand) 0xFFD2BE98.toInt() else if (snowy) 0xFFFFFFFF.toInt() else 0xFF6A717B.toInt()
        val dark = if (sand) 0xFF8A7556.toInt() else if (snowy) 0xFF9AA8B5.toInt() else 0xFF30343A.toInt()
        for (y in 0 until bh) for (x in 0 until bw) {
            val gx = bx0 + x
            val gy = by0 + y
            if (!on(gx, gy) || hole(gx, gy)) continue
            val l = x * px
            val t = y * px
            p.color = lit
            if (!on(gx, gy - 1)) c.drawRect(l, t, l + px, t + e, p)
            if (!on(gx - 1, gy)) c.drawRect(l, t, l + e, t + px, p)
            p.color = dark
            if (!on(gx, gy + 1)) c.drawRect(l, t + px - e, l + px, t + px, p)
            if (!on(gx + 1, gy)) c.drawRect(l + px - e, t, l + px, t + px, p)
        }
        // Windows and weak walls along the edge: glass catching the light, or cracked, patched mud brick.
        for (o in roofs.openings) {
            if (o.building != b) continue
            val tile = m.tiles[o.y * m.w + o.x]
            if (tile != Tile.WINDOW && tile != Tile.THIN_WALL) continue
            val l = (o.x - bx0) * px
            val t = (o.y - by0) * px
            // The strip along the outward edge.
            val sw = px * 0.34f
            val rect = when {
                o.dy < 0 -> RectF(l, t, l + px, t + sw)
                o.dy > 0 -> RectF(l, t + px - sw, l + px, t + px)
                o.dx < 0 -> RectF(l, t, l + sw, t + px)
                else -> RectF(l + px - sw, t, l + px, t + px)
            }
            if (tile == Tile.WINDOW) {
                p.color = 0xFF6F9FBF.toInt(); c.drawRect(rect, p)
                p.color = 0xCCDCEFFA.toInt()
                if (o.dy != 0) c.drawRect(rect.left + px * 0.15f, rect.centerY() - 1f, rect.left + px * 0.55f, rect.centerY() + 0.5f, p)
                else c.drawRect(rect.centerX() - 1f, rect.top + px * 0.15f, rect.centerX() + 0.5f, rect.top + px * 0.55f, p)
            } else {
                p.color = if (sand) 0xFFC9B48C.toInt() else 0xFF7C838C.toInt(); c.drawRect(rect, p)
                p.color = if (sand) 0xFF6E5A40.toInt() else 0xFF2E3238.toInt()
                p.strokeWidth = 1.2f
                c.drawLine(rect.left + rect.width() * 0.2f, rect.top + rect.height() * 0.15f, rect.centerX(), rect.centerY(), p)
                c.drawLine(rect.centerX(), rect.centerY(), rect.right - rect.width() * 0.15f, rect.bottom - rect.height() * 0.2f, p)
                c.drawLine(rect.centerX(), rect.centerY(), rect.left + rect.width() * 0.3f, rect.bottom - rect.height() * 0.1f, p)
            }
        }
        // Clutter on top, only where there's roof all round it.
        val n = (bw * bh / 40).coerceIn(1, 10)
        repeat(n) {
            val x = 1 + r.nextInt(maxOf(1, bw - 3))
            val y = 1 + r.nextInt(maxOf(1, bh - 3))
            if (!(on(bx0 + x, by0 + y) && on(bx0 + x + 1, by0 + y) && on(bx0 + x, by0 + y + 1) && on(bx0 + x + 1, by0 + y + 1) &&
                    on(bx0 + x - 1, by0 + y - 1) && on(bx0 + x + 2, by0 + y + 2))) return@repeat
            val l = x * px
            val t = y * px
            when (r.nextInt(3)) {
                0 -> { // An AC box with its fan.
                    p.color = 0x55000000; c.drawRect(l + 3, t + 4, l + px * 1.4f + 3, t + px + 4, p)
                    p.color = if (sand) 0xFFCFC6B4.toInt() else 0xFF8C939C.toInt(); c.drawRect(l, t, l + px * 1.4f, t + px, p)
                    p.color = 0xFF3A3D42.toInt(); c.drawCircle(l + px * 0.7f, t + px * 0.5f, px * 0.32f, p)
                }
                1 -> { // A water tank.
                    p.color = 0x55000000; c.drawCircle(l + px + 3, t + px + 4, px * 0.8f, p)
                    p.color = if (sand) 0xFF6E7C86.toInt() else 0xFF2E3A44.toInt(); c.drawCircle(l + px, t + px, px * 0.8f, p)
                    p.color = 0x33FFFFFF; c.drawCircle(l + px * 0.8f, t + px * 0.8f, px * 0.35f, p)
                }
                else -> { // A vent stack.
                    p.color = 0x55000000; c.drawRect(l + 2, t + 3, l + px * 0.6f + 2, t + px * 0.6f + 3, p)
                    p.color = 0xFF5A5F66.toInt(); c.drawRect(l, t, l + px * 0.6f, t + px * 0.6f, p)
                    p.color = 0xFF2A2D31.toInt(); c.drawRect(l + 2, t + 2, l + px * 0.6f - 2, t + px * 0.6f - 2, p)
                }
            }
        }
        return bmp
    }

    /** [col] lightened (or darkened, for negative [d]) by [d] on each channel. */
    fun tint(col: Int, d: Int): Int {
        val a = col ushr 24
        val rr = ((col shr 16 and 0xFF) + d).coerceIn(0, 255)
        val gg = ((col shr 8 and 0xFF) + d).coerceIn(0, 255)
        val bb = ((col and 0xFF) + d).coerceIn(0, 255)
        return (a shl 24) or (rr shl 16) or (gg shl 8) or bb
    }

    private fun drawExtractLabel(c: Canvas, m: GameMap) {
        var minX = Int.MAX_VALUE; var maxX = -1; var y0 = 0
        for (y in 0 until m.h) for (x in 0 until m.w) if (m.tile(x, y) == Tile.EXTRACT) {
            minX = minOf(minX, x); maxX = maxOf(maxX, x); y0 = y
        }
        if (maxX < 0) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCE8C547.toInt(); textSize = PX * 0.42f; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.3f
        }
        c.drawText("EXFIL", (minX + maxX + 1) * PX / 2f, (y0 + 1.6f) * PX, p)
    }
}
