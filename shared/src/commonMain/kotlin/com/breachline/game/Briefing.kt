package com.breachline.game

import com.siegeline.gfx.runInBackground
import kotlin.concurrent.Volatile
import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.ColorMatrix
import com.siegeline.gfx.ColorMatrixColorFilter
import com.siegeline.gfx.DashPathEffect
import com.siegeline.gfx.Paint
import com.siegeline.gfx.PorterDuff
import com.siegeline.gfx.PorterDuffColorFilter
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.MotionEvent
import com.breachline.game.core.Campaign
import com.breachline.game.core.GameMap
import com.breachline.game.core.Level
import com.breachline.game.core.Roofs
import com.breachline.game.core.dist
import kotlin.math.min
import kotlin.math.sin

/**
 * The mission briefing, before you deploy: the orders, what recon has, and a satellite picture of the
 * ground. From up there you see roofs, not rooms, and nobody's marked: only rough circles where
 * intelligence thinks things are, and the two places it knows for certain, where you go in and the LZ.
 */
class Briefing(
    private val density: Float,
    private val onDeploy: () -> Unit,
    private val onLoadout: () -> Unit,
    private val onSquad: () -> Unit,
    private val onBack: () -> Unit,
    /** Who's coming: the squad picked from the roster. */
    private val squad: () -> List<com.breachline.game.core.Recruit>,
    /** How earlier missions ended (mission number to a bit per HvtState): some briefings depend on it. */
    private val outcomes: () -> Map<Int, Int> = { emptyMap() },
    /** The roster still standing (for who's suggested: [com.breachline.game.core.SquadAdvice]). */
    private val standing: () -> List<com.breachline.game.core.Recruit> = { com.breachline.game.core.Roster.ALL },
) {
    private var level: Level? = null
    private var map: GameMap? = null
    /** The satellite picture, painted off the main thread (it's the whole map). */
    @Volatile private var picture: Bitmap? = null
    private var time = 0f

    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dash = DashPathEffect(floatArrayOf(6f, 5f), 0f)

    private val mapBox = RectF()
    private val backBox = RectF()
    private val loadoutBox = RectF()
    private val squadBox = RectF()
    private val deployBox = RectF()

    /** Gets the briefing ready for [lv]; the picture paints in the background unless [now]. */
    fun open(lv: Level, now: Boolean = false) {
        time = 0f
        if (level === lv && picture != null) return
        level = lv
        val m = GameMap(lv.rows, lv.theme)
        map = m
        picture = null
        if (now) picture = satellite(m, lv.surfaceRows)
        else runInBackground { val pic = satellite(m, lv.surfaceRows); if (map === m) picture = pic }
    }

    /** Rows of the map the satellite shows (a level on floors: just the surface). */
    private fun shownRows(lv: Level, m: GameMap) = if (lv.surfaceRows > 0) minOf(lv.surfaceRows, m.h) else m.h

    /** The map from above, roofs on, colour washed out, with a grid every ten metres (only the top [rows], if set). */
    private fun satellite(m: GameMap, rows: Int = 0): Bitmap {
        val px = (PICTURE / maxOf(m.w, m.h)).coerceIn(4f, 16f)
        val ground = MapArt.overview(m, px)
        val c = Canvas(ground)
        val roofs = Roofs(m)
        val shadow = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN) }
        val r = RectF()
        for (b in 0 until roofs.count) {
            val bd = roofs.bounds
            val roof = MapArt.roof(m, roofs, b)
            r.set(bd[b * 4] * px, bd[b * 4 + 1] * px, (bd[b * 4 + 2] + 1) * px, (bd[b * 4 + 3] + 1) * px)
            r.offset(px * 0.4f, px * 0.5f)
            c.drawBitmap(roof, null, r, shadow)
            r.offset(-px * 0.4f, -px * 0.5f)
            c.drawBitmap(roof, null, r, bmpPaint)
            roof.recycle()
        }
        // Washed out and a touch green, like an old reconnaissance print.
        val out = Bitmap.createBitmap(ground.width, ground.height, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val cm = ColorMatrix().apply { setSaturation(0.35f) }
        cm.postConcat(ColorMatrix(floatArrayOf(
            1.05f, 0f, 0f, 0f, -6f,
            0f, 1.1f, 0f, 0f, 0f,
            0f, 0f, 0.95f, 0f, -4f,
            0f, 0f, 0f, 1f, 0f,
        )))
        oc.drawBitmap(ground, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        ground.recycle()
        val grid = Paint().apply { color = 0x30FFFFFF; strokeWidth = 1f }
        var g = 10
        while (g < m.w) { oc.drawLine(g * px, 0f, g * px, out.height.toFloat(), grid); g += 10 }
        g = 10
        while (g < m.h) { oc.drawLine(0f, g * px, out.width.toFloat(), g * px, grid); g += 10 }
        if (rows in 1 until m.h) {
            val top = Bitmap.createBitmap(out, 0, 0, out.width, (rows * px).toInt().coerceIn(1, out.height))
            out.recycle()
            return top
        }
        return out
    }

    fun update(dt: Float) { time += dt }

    /** Taps on the buttons. */
    fun onTouch(e: MotionEvent) {
        if (e.actionMasked != MotionEvent.ACTION_UP || time < 0.3f) return
        when {
            deployBox.contains(e.x, e.y) -> onDeploy()
            loadoutBox.contains(e.x, e.y) -> onLoadout()
            squadBox.contains(e.x, e.y) -> onSquad()
            backBox.contains(e.x, e.y) -> onBack()
        }
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val lv = level ?: return
        val m = map ?: return
        val d = density
        c.drawColor(BG)
        val pad = 14f * d

        // Landscape: the satellite picture on the left, as tall as the screen allows (and no wider than
        // about half of it); the heading, the orders, the intel and the buttons in a column on the right.
        val aspect = shownRows(lv, m).toFloat() / m.w
        var mh = safe.height() - pad * 2
        var mw = mh / aspect
        val maxW = safe.width() * 0.5f
        if (mw > maxW) { mw = maxW; mh = mw * aspect }
        val mx = safe.left + pad
        val my = safe.top + (safe.height() - mh) / 2f
        mapBox.set(mx, my, mx + mw, my + mh)
        drawMap(c, lv, m, mapBox)

        val x = mapBox.right + 18f * d
        val cw = safe.right - pad - x
        var y = safe.top + 26f * d
        // The heading.
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain
        text.textSize = 10.5f * d
        text.letterSpacing = 0.2f
        text.color = DIM
        c.drawFitted(if (lv.side) "MISSION BRIEFING · SIDE MISSION" else "MISSION BRIEFING · LEVEL ${lv.number}", x, y, cw, text)
        y += 26f * d
        text.typeface = mono
        text.textSize = 22f * d
        text.letterSpacing = 0.08f
        text.color = AMBER
        c.drawFitted("OPERATION ${lv.operation}", x, y, cw, text)
        y += 18f * d
        text.typeface = monoPlain
        text.textSize = 10.5f * d
        text.letterSpacing = 0.05f
        text.color = DIM
        c.drawFitted(lv.location.uppercase(), x, y, cw, text)
        y += 16f * d
        // Under the surface: what's down there, as far as intelligence knows.
        if (lv.floors.size > 1) {
            text.textSize = 9.5f * d
            text.letterSpacing = 0.04f
            text.color = AMBER
            c.drawFitted("BELOW · " + lv.floors.drop(1).joinToString(" › ") { it.name.substringAfter("· ") } + (if (lv.warhead != null) " (WARHEAD)" else ""), x, y, cw, text)
            y += 16f * d
        }
        // The key.
        text.textSize = 9.5f * d
        text.letterSpacing = 0.06f
        var kx = x
        fun key(col: Int, label: String, ring: Boolean) {
            p.color = col
            if (ring) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.pathEffect = dash
                c.drawCircle(kx + 5f * d, y - 3.5f * d, 5f * d, p)
                p.style = Paint.Style.FILL; p.pathEffect = null
            } else c.drawCircle(kx + 5f * d, y - 3.5f * d, 4f * d, p)
            text.color = DIM
            c.drawText(label, kx + 14f * d, y, text)
            kx += 14f * d + text.measureText(label) + 12f * d
        }
        key(INSERT, "INSERTION", false)
        key(LZ, "LZ", false)
        key(AMBER, "OBJECTIVE?", true)
        key(DANGER, "THREAT?", true)
        y += 22f * d

        // The buttons, along the bottom of the column.
        val bh = 44f * d
        val by = safe.bottom - pad - bh
        val gap = 8f * d
        val bw = (cw - gap * 3) / 4.7f
        backBox.set(x, by, x + bw * 0.85f, by + bh)
        squadBox.set(backBox.right + gap, by, backBox.right + gap + bw, by + bh)
        loadoutBox.set(squadBox.right + gap, by, squadBox.right + gap + bw * 1.25f, by + bh)
        deployBox.set(loadoutBox.right + gap, by, x + cw, by + bh)
        button(c, backBox, "BACK", false)
        button(c, squadBox, "SQUAD", false)
        button(c, loadoutBox, "LOADOUT", false)
        button(c, deployBox, "DEPLOY ▶", true)

        // Who's going in: you, and the squad you picked.
        val stripH = 62f * d
        val strip = RectF(x, by - 8f * d - stripH, x + cw, by - 8f * d)
        p.color = 0xFF16140F.toInt()
        c.drawRoundRect(strip, 8f * d, 8f * d, p)
        val team = squad()
        // Who's suggested for this one, at the right of the strip (why: on the squad screen).
        val tips = com.breachline.game.core.SquadAdvice.tips(lv, standing())
        val adviceW = if (tips.isEmpty()) 0f else 78f * d
        val slotW = min(if (tips.isEmpty()) 70f * d else 58f * d, (cw - 90f * d - adviceW) / 4f)
        if (tips.isNotEmpty()) {
            val ax = strip.right - adviceW
            text.textAlign = Paint.Align.LEFT
            text.typeface = monoPlain; text.textSize = 8f * d; text.letterSpacing = 0.12f; text.color = DIM
            c.drawFitted("WHO TO TAKE", ax, strip.top + 14f * d, adviceW - 8f * d, text)
            text.typeface = mono; text.textSize = 9f * d; text.letterSpacing = 0.04f
            val picked = team.map { it.id }.toSet()
            tips.forEachIndexed { i, t ->
                text.color = if (t.recruit.id in picked) 0xFF8FD18F.toInt() else AMBER
                c.drawFitted("★ " + t.recruit.callsign, ax, strip.top + 27f * d + i * 11.5f * d, adviceW - 8f * d, text)
            }
        }
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.18f; text.color = DIM
        c.drawText("GOING IN", strip.left + 10f * d, strip.top + 16f * d, text)
        text.typeface = mono; text.textSize = 9.5f * d; text.letterSpacing = 0.06f
        text.color = if (team.size >= com.breachline.game.core.Roster.SQUAD_SIZE) 0xFF8FD18F.toInt() else DANGER
        c.drawText(if (team.isEmpty()) "ALONE" else "${team.size + 1} OF YOU", strip.left + 10f * d, strip.top + 32f * d, text)
        val sx0 = strip.left + 86f * d
        fun member(i: Int, look: com.breachline.game.core.Look, role: com.breachline.game.core.SquadRole?, name: String, cmd: Boolean) {
            val fx = sx0 + i * slotW
            Soldiers.draw(c, look, role, RectF(fx, strip.top + 3f * d, fx + slotW * 0.55f, strip.bottom - 4f * d), time, i * 7 + 3, commander = cmd)
            text.textAlign = Paint.Align.LEFT
            text.typeface = mono; text.textSize = 8.5f * d; text.letterSpacing = 0.04f; text.color = TEXT
            c.drawFitted(name, fx + slotW * 0.55f, strip.centerY() - 1f * d, slotW * 0.45f, text)
            text.typeface = monoPlain; text.textSize = 7.5f * d; text.color = DIM
            c.drawFitted(role?.label ?: "LEAD", fx + slotW * 0.55f, strip.centerY() + 10f * d, slotW * 0.45f, text)
        }
        member(0, com.breachline.game.core.Look.COMMANDER, null, "YOU", true)
        team.forEachIndexed { i, r -> member(i + 1, r.look, r.role, r.callsign, false) }
        val bottom = strip.top - 10f * d

        // The orders: what it takes to win, in order, then the bonus jobs and what they're worth.
        y = section(c, "TO WIN", x, y)
        var n = 1
        // Every step must be read in full: if they don't fit at the usual size, the text gets smaller.
        val steps = lv.tasks.filter { !it.optional }
        var k = 1f
        while (k > 0.74f) {
            text.typeface = monoPlain; text.textSize = 10.5f * d * k; text.letterSpacing = 0f
            val need = steps.sumOf { (wrapText(it.text, text, cw - 30f * d).size * 13.5f * d * k + 3f * d).toDouble() }
            if (y + need.toFloat() - 13.5f * d * k <= bottom) break
            k -= 0.04f
        }
        for (t in steps) {
            text.typeface = mono
            text.textSize = 10.5f * d * k
            text.letterSpacing = 0f
            text.color = AMBER
            c.drawText("%02d".format(n++), x, y, text)
            text.typeface = monoPlain
            text.color = TEXT
            y = wrap(c, t.text, x + 30f * d, y, cw - 30f * d, 13.5f * d * k, bottom) + 3f * d
        }
        val bonus = lv.tasks.filter { it.optional }
        if (bonus.isNotEmpty() && y + 30f * d < bottom) {
            y += 4f * d
            y = section(c, "BONUS · NOT NEEDED TO WIN", x, y, BONUS)
            for (t in bonus) {
                text.typeface = mono
                text.textSize = 10.5f * d
                text.letterSpacing = 0f
                text.color = BONUS
                val pts = if (t.bonus > 0) "+${t.bonus}" else "+"
                c.drawText(pts, x, y, text)
                text.typeface = monoPlain
                text.color = 0xFFB8A27A.toInt()
                y = wrap(c, t.text, x + 40f * d, y, cw - 40f * d, 13.5f * d, bottom) + 3f * d
            }
        }
        y += 6f * d

        // What intelligence has, as much as there's room for.
        if (y + 34f * d < bottom) {
            y = section(c, "INTEL", x, y)
            text.typeface = monoPlain
            text.textSize = 9.5f * d
            text.letterSpacing = 0f
            text.color = DIM
            wrap(c, Campaign.briefingText(lv, outcomes()), x, y, cw, 12.5f * d, bottom)
        }
    }

    private fun drawMap(c: Canvas, lv: Level, m: GameMap, box: RectF) {
        val d = density
        p.color = 0xFF0C100C.toInt()
        c.drawRect(box, p)
        val pic = picture
        if (pic == null) {
            // Still coming down from the satellite.
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono
            text.textSize = 12f * d
            text.color = if ((time * 2.5f).toInt() % 2 == 0) AMBER else DIM
            c.drawText("DOWNLINKING IMAGERY…", box.centerX(), box.centerY(), text)
            text.textAlign = Paint.Align.LEFT
        } else {
            c.drawBitmap(pic, null, box, bmpPaint)
        }
        val k = box.width() / m.w
        fun sx(x: Float) = box.left + x * k
        fun sy(y: Float) = box.top + y * k
        c.save()
        c.clipRect(box)
        placed.clear()
        // The scale bar and north arrow have their corners; the sure things go first.
        val metres = if (m.w < 60) 10 else 20
        placed.add(RectF(box.right - metres * k - 50f * d, box.bottom - 30f * d, box.right, box.bottom))
        placed.add(RectF(box.right - 30f * d, box.top, box.right, box.top + 40f * d))
        val ix = sx(m.playerX)
        val iy = sy(m.playerY)
        val lx = sx(m.extractX)
        val ly = sy(m.extractY)
        // Out the way you came in: one label for both.
        val same = dist(m.playerX, m.playerY, m.extractX, m.extractY) < 4f
        // The markers themselves are kept clear of labels too.
        placed.add(RectF(ix - 8f * d, iy - 8f * d, ix + 8f * d, iy + 8f * d))
        placed.add(RectF(lx - 8f * d, ly - 8f * d, lx + 8f * d, ly + 8f * d))
        label(c, if (same) "INSERTION · LZ" else "INSERTION", ix, iy, INSERT, box, 8f * d)
        if (!same) label(c, "LZ", lx, ly, LZ, box, 8f * d)
        // The rough areas: dashed circles, gently breathing, labelled.
        text.typeface = mono
        text.textSize = 9f * d
        text.letterSpacing = 0.04f
        val rowsShown = shownRows(lv, m)
        for ((i, hn) in lv.hints.withIndex()) {
            // Underground: not on the satellite.
            if (hn.y >= rowsShown) continue
            val col = if (hn.danger) DANGER else AMBER
            val r = hn.r * k * (1f + 0.04f * sin(time * 2f + i))
            p.color = col
            p.alpha = 34
            c.drawCircle(sx(hn.x), sy(hn.y), r, p)
            p.alpha = 220
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            p.pathEffect = dash
            c.drawCircle(sx(hn.x), sy(hn.y), r, p)
            p.pathEffect = null
            p.style = Paint.Style.FILL
            p.alpha = 255
            label(c, hn.label, sx(hn.x), sy(hn.y), col, box, r)
        }
        // The two things known for sure, on top.
        marker(c, lx, ly, LZ)
        marker(c, ix, iy, INSERT)
        c.restore()
        // The frame, a north arrow and a scale bar.
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = DIM
        c.drawRect(box, p)
        p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.CENTER
        text.textSize = 10f * d
        text.color = TEXT
        val nx = box.right - 16f * d
        val ny = box.top + 22f * d
        c.drawText("N", nx, ny, text)
        p.color = TEXT
        c.drawRect(nx - 1f * d, ny + 3f * d, nx + 1f * d, ny + 14f * d, p)
        text.textAlign = Paint.Align.LEFT
        val bar = metres * k
        val bx = box.right - bar - 40f * d
        val bby = box.bottom - 10f * d
        p.color = 0xAA000000.toInt()
        c.drawRect(bx - 4f * d, bby - 16f * d, bx + bar + 34f * d, bby + 5f * d, p)
        p.color = TEXT
        c.drawRect(bx, bby - 2f * d, bx + bar, bby, p)
        c.drawRect(bx, bby - 6f * d, bx + 1.5f * d, bby, p)
        c.drawRect(bx + bar - 1.5f * d, bby - 6f * d, bx + bar, bby, p)
        text.textSize = 9f * d
        c.drawText("$metres m", bx + bar + 5f * d, bby, text)
    }

    private fun marker(c: Canvas, x: Float, y: Float, col: Int) {
        val d = density
        p.color = 0xCC000000.toInt()
        c.drawCircle(x, y, 7f * d, p)
        p.color = col
        c.drawCircle(x, y, 5f * d, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.alpha = (255 * (1f - (time % 1.6f) / 1.6f)).toInt()
        c.drawCircle(x, y, 7f * d + (time % 1.6f) * 8f * d, p)
        p.style = Paint.Style.FILL
        p.alpha = 255
    }

    /** Labels already on the map this frame, so the next one doesn't land on top of them. */
    private val placed = ArrayList<RectF>()

    /**
     * A label on the map, on a dark tag so it reads over anything, kept inside the picture: at [y] if
     * that's clear, else at [alt] (the other side of its circle), else nudged down until it is.
     */
    private fun label(c: Canvas, s: String, x: Float, y: Float, col: Int, box: RectF, r: Float = 0f) {
        val d = density
        text.textAlign = Paint.Align.LEFT
        text.typeface = mono
        text.textSize = 9f * d
        val tw = text.measureText(s)
        fun tag(l0: Float, b0: Float): RectF {
            val l = l0.coerceIn(box.left + 3f * d, box.right - tw - 3f * d)
            val b = b0.coerceIn(box.top + 12f * d, box.bottom - 4f * d)
            return RectF(l - 3f * d, b - 10f * d, l + tw + 3f * d, b + 3f * d)
        }
        // Above the circle, below it, to its right, to its left: the first spot that's clear.
        val gap = r + 4f * d
        val spots = listOf(
            tag(x - tw / 2f, y - gap), tag(x - tw / 2f, y + gap + 9f * d),
            tag(x + gap, y + 4f * d), tag(x - gap - tw, y + 4f * d),
            tag(x - tw / 2f, y - gap - 14f * d), tag(x - tw / 2f, y + gap + 23f * d),
            tag(x + gap, y - 10f * d), tag(x - gap - tw, y + 18f * d),
        )
        // Nowhere clear: the spot that covers the least of the others.
        fun overlap(sp: RectF) = placed.sumOf { o ->
            val w = minOf(sp.right, o.right) - maxOf(sp.left, o.left)
            val h = minOf(sp.bottom, o.bottom) - maxOf(sp.top, o.top)
            if (w > 0f && h > 0f) (w * h).toDouble() else 0.0
        }
        val t = spots.firstOrNull { overlap(it) == 0.0 } ?: spots.minByOrNull { overlap(it) }!!
        placed.add(t)
        p.color = 0xB0000000.toInt()
        c.drawRect(t, p)
        text.color = col
        c.drawText(s, t.left + 3f * d, t.bottom - 3f * d, text)
    }

    private fun section(c: Canvas, title: String, x: Float, y: Float, col: Int = AMBER): Float {
        val d = density
        text.typeface = mono
        text.textSize = 11f * d
        text.letterSpacing = 0.25f
        text.color = col
        c.drawText(title, x, y, text)
        p.color = 0x55E8C547
        val tw = text.measureText(title)
        c.drawRect(x + tw + 8f * d, y - 4f * d, x + tw + 8f * d + 400f * d, y - 3f * d, p)
        return y + 17f * d
    }

    /** Draws [s] word-wrapped to [width]; returns the baseline after the last line. Stops at [bottom]. */
    private fun wrap(c: Canvas, s: String, x: Float, y0: Float, width: Float, lh: Float, bottom: Float = Float.MAX_VALUE): Float {
        var y = y0
        var line = ""
        for (word in s.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(next) > width && line.isNotEmpty()) {
                if (y + lh > bottom) { c.drawText("$line …", x, y, text); return y + lh }
                c.drawText(line, x, y, text)
                y += lh
                line = word
            } else line = next
        }
        if (line.isNotEmpty() && y <= bottom) { c.drawText(line, x, y, text); y += lh }
        return y
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        p.color = if (main) AMBER else 0x22E8C547
        c.drawRoundRect(box, 6f * d, 6f * d, p)
        if (!main) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0x88E8C547.toInt()
            c.drawRoundRect(box, 6f * d, 6f * d, p)
            p.style = Paint.Style.FILL
        }
        text.typeface = mono
        text.textAlign = Paint.Align.CENTER
        text.textSize = 14f * d
        text.letterSpacing = 0.12f
        text.color = if (main) BG else AMBER
        c.drawFitted(label, box.centerX(), box.centerY() + 5f * d, box.width() - 12f * d, text)
        text.textAlign = Paint.Align.LEFT
    }

    companion object {
        /** About how many pixels across the satellite picture is painted. */
        const val PICTURE = 1100f
        private const val BG = 0xFF0A0C0A.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val DANGER = 0xFFFF6A5A.toInt()
        private const val BONUS = 0xFFFFB347.toInt()
        private const val INSERT = 0xFF6AB8FF.toInt()
        private const val LZ = 0xFF7CE08A.toInt()
    }
}
