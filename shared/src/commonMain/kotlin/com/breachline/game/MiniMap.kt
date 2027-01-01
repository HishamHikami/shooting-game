package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.GameMap
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.breachline.game.core.dist
import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.Path
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.runInBackground
import kotlin.concurrent.Volatile
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The minimap at the top middle of the screen and, tapped, the whole map. North is up. It shows you, your
 * squad, where you're headed, and the hostiles you've picked up: the ones the threat arrows show (onto
 * you, getting suspicious, or seen by your squad), plus any you hear: a shot fired within earshot, or an
 * alerted guard on the move close by. A contact stays where he was last picked up, fading, for a few
 * seconds after you lose him.
 */
class MiniMap(private val density: Float) {
    /** Where the minimap is on screen (Controls opens the full map on a tap here). */
    val box = RectF()

    private class Contact(var x: Float, var y: Float, var at: Float, var level: Int)
    private val contacts = HashMap<Actor, Contact>()

    private var world: World? = null
    @Volatile private var picture: Bitmap? = null
    /** Pixels per metre in [picture]. */
    private var px = 1f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val arrow = Path()
    private val src = com.siegeline.gfx.Rect()
    private val dst = RectF()

    /** Places the minimap: in the top right corner of the safe area, over the SQUAD button. */
    fun layout(width: Float, safeTop: Float, safeRight: Float = 0f) {
        val d = density
        val s = 104f * d
        val r = width - safeRight - 10f * d
        box.set(r - s, safeTop + 6f * d, r, safeTop + 6f * d + s)
    }

    /** Keeps the contacts up to date; once a frame while a mission runs. */
    fun update(w: World) {
        if (world !== w) {
            world = w
            contacts.clear()
            picture = null
            val m = w.map
            px = (1100f / max(m.w, m.h)).coerceIn(3f, 8f)
            val scale = px
            runInBackground { val pic = MapArt.overview(m, scale); if (world === w) picture = pic }
        }
        val p0 = w.player
        for ((a, level) in w.threats) note(a, level, w.time)
        for (a in w.actors) {
            if (!a.alive || a.surrendered || a.team == w.playerTeam) continue
            // Intel from the Base: this one's on the map from the start.
            if (a.intelMark) { note(a, 1, w.time); continue }
            val d = dist(a.x, a.y, p0.x, p0.y)
            val heard = when {
                // A shot carries: you hear where it came from.
                a.muzzleFlash > 0f && d < HEAR_SHOTS -> 2
                // An alerted guard moving nearby: boots, kit, shouting.
                a.brain?.alerted == true && a.speed > 0.8f && d < HEAR_MOVING -> 1
                else -> 0
            }
            if (heard > 0) note(a, heard, w.time)
        }
        // Forget the dead and the ones gone quiet a while ago.
        contacts.entries.removeAll { (a, c) -> !a.alive || a.surrendered || w.time - c.at > FADE }
    }

    /** What the map shows for [a]: 2 onto you, 1 heard or suspicious, null not shown (for tests). */
    fun contactLevel(a: Actor): Int? = contacts[a]?.level

    private fun note(a: Actor, level: Int, now: Float) {
        val c = contacts[a]
        if (c == null) contacts[a] = Contact(a.x, a.y, now, level)
        else {
            // Within the same moment, the stronger reason wins; later, the latest one.
            c.level = if (now - c.at < 0.2f) max(c.level, level) else level
            c.x = a.x; c.y = a.y; c.at = now
        }
    }

    /** The minimap: about [RADIUS] metres around you. */
    fun draw(c: Canvas, w: World) {
        val d = density
        val m = w.map
        val pl = w.player
        p.color = Renderer.PANEL; p.alpha = Renderer.PANEL_ALPHA
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.alpha = 255
        c.save()
        c.clipRect(box.left + 2f * d, box.top + 2f * d, box.right - 2f * d, box.bottom - 2f * d)
        val k = box.width() / (RADIUS * 2f)   // screen pixels per metre
        val cx = box.centerX()
        val cy = box.centerY()
        fun sx(x: Float) = cx + (x - pl.x) * k
        fun sy(y: Float) = cy + (y - pl.y) * k
        drawPicture(c, m, sx(0f), sy(0f), k)
        drawMarkers(c, w, k, ::sx, ::sy, small = true)
        c.restore()
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = 0x99E8D9A8.toInt()
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL
        text.textSize = 8f * d
        text.color = 0xCCE8D9A8.toInt()
        c.drawOutlined("N", box.centerX(), box.top + 10f * d, text, 1.2f * d)
        text.textSize = 7.5f * d
        text.color = 0x99FFFFFF.toInt()
        c.drawOutlined("TAP: MAP & TASKS", box.centerX(), box.bottom - 4f * d, text, 1.2f * d)
    }

    /** The whole map over the game, as large as fits [safe]; tap anywhere to close it. */
    fun drawFull(c: Canvas, w: World, width: Float, height: Float, safe: RectF) {
        val d = density
        val m = w.map
        // The game carries on underneath and shows through.
        p.color = Renderer.PANEL; p.alpha = Renderer.PANEL_ALPHA
        c.drawRect(0f, 0f, width, height, p)
        p.alpha = 255
        val pad = 14f * d
        // The checklist down the right; the map takes the rest.
        val panelW = min(300f * d, safe.width() * 0.38f)
        val panel = RectF(safe.right - pad - panelW, safe.top + 34f * d, safe.right - pad, safe.bottom - 26f * d)
        drawChecklist(c, w, panel)
        val area = RectF(safe.left + pad, safe.top + 34f * d, panel.left - 14f * d, safe.bottom - 26f * d)
        val k = min(area.width() / m.w, area.height() / m.h)
        val mw = m.w * k
        val mh = m.h * k
        val left = area.centerX() - mw / 2f
        val top = area.centerY() - mh / 2f
        dst.set(left, top, left + mw, top + mh)
        c.save()
        c.clipRect(dst)
        drawPicture(c, m, left, top, k)
        drawMarkers(c, w, k, { x -> left + x * k }, { y -> top + y * k }, small = false)
        c.restore()
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = 0x99E8D9A8.toInt()
        c.drawRect(dst, p)
        p.style = Paint.Style.FILL
        // Title and the key.
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * d
        text.color = 0xFFE8C547.toInt()
        c.drawOutlined("MAP · OP ${w.level.operation}", safe.left + pad, safe.top + 22f * d, text, 1.2f * d)
        text.textAlign = Paint.Align.RIGHT
        text.textSize = 10f * d
        text.color = 0xAAFFFFFF.toInt()
        c.drawOutlined("TAP ANYWHERE TO CLOSE", safe.right - pad, safe.top + 22f * d, text, 1.2f * d)
        // The key, each mark in its own colour.
        val key = listOf(
            "▲" to 0xFFFFFFFF.toInt() to "YOU",
            "●" to 0xFF6AB8FF.toInt() to "SQUAD",
            "●" to 0xFFFF4A3A.toInt() to "HOSTILE ONTO YOU",
            "●" to 0xFFFFB347.toInt() to "HEARD OR SUSPICIOUS",
            "◆" to 0xFFE8C547.toInt() to "OBJECTIVE",
        )
        text.textAlign = Paint.Align.LEFT
        text.textSize = 9.5f * d
        val gap = 14f * d
        val total = key.sumOf { (mark, label) -> (text.measureText(mark.first + " " + label) + gap).toDouble() }.toFloat() - gap
        var kx = area.centerX() - total / 2f
        val ky = safe.bottom - 8f * d
        for ((mark, label) in key) {
            text.color = mark.second
            c.drawOutlined(mark.first + " ", kx, ky, text, 1.2f * d)
            kx += text.measureText(mark.first + " ")
            text.color = 0xAAFFFFFF.toInt()
            c.drawOutlined(label, kx, ky, text, 1.2f * d)
            kx += text.measureText(label) + gap
        }
        text.textAlign = Paint.Align.CENTER
    }

    /** The mission's orders: what to do now, then every step (ticked when done), then the bonus jobs and their points. */
    private fun drawChecklist(c: Canvas, w: World, box: RectF) {
        val d = density
        p.color = Renderer.PANEL; p.alpha = Renderer.PANEL_ALPHA
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.alpha = 255
        val x = box.left + 12f * d
        val tw = box.width() - 24f * d
        var y = box.top + 20f * d
        fun head(s: String, col: Int) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10f * d
            text.letterSpacing = 0.15f
            text.color = col
            c.drawOutlined(s, x, y, text, 1.2f * d)
            text.letterSpacing = 0f
            y += 15f * d
        }
        fun line(mark: String, markCol: Int, s: String, col: Int, size: Float, extra: String? = null) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = size
            text.color = markCol
            c.drawOutlined(mark, x, y, text, 1.2f * d)
            val ex = extra?.let { text.measureText(it) + 6f * d } ?: 0f
            text.color = col
            val lines = wrapText(s, text, tw - 18f * d - ex)
            for ((i, l) in lines.withIndex()) {
                c.drawOutlined(l, x + 18f * d, y, text, 1.2f * d)
                if (i == 0 && extra != null) {
                    text.textAlign = Paint.Align.RIGHT
                    text.color = 0xFFE8C547.toInt()
                    c.drawOutlined(extra, box.right - 12f * d, y, text, 1.2f * d)
                    text.textAlign = Paint.Align.LEFT
                    text.color = col
                }
                y += size * 1.3f
            }
            y += 4f * d
        }
        head("NOW", 0xFFE8C547.toInt())
        line("▶", 0xFFE8C547.toInt(), currentGoal(w), 0xFFFFFFFF.toInt(), 12f * d)
        y += 4f * d
        val steps = checklist(w)
        head("MISSION · TO WIN", 0xFF8CC8FF.toInt())
        for (st in steps.filter { !it.task.optional }) {
            when {
                st.done -> line("✓", 0xFF8FD18F.toInt(), st.task.text, 0x80FFFFFF.toInt(), 10.5f * d)
                st.current -> line("▶", 0xFFE8C547.toInt(), st.task.text, 0xFFFFFFFF.toInt(), 10.5f * d)
                else -> line("○", 0x80FFFFFF.toInt(), st.task.text, 0xB0FFFFFF.toInt(), 10.5f * d)
            }
        }
        val bonus = steps.filter { it.task.optional }
        if (bonus.isNotEmpty()) {
            y += 4f * d
            head("BONUS · NOT NEEDED TO WIN", 0xFFFFB347.toInt())
            for (st in bonus) {
                val pts = if (st.task.bonus > 0) "+${st.task.bonus}" else null
                if (st.done) line("✓", 0xFF8FD18F.toInt(), st.task.text, 0x80FFFFFF.toInt(), 10.5f * d, pts)
                else line("○", 0xFFFFB347.toInt(), st.task.text, 0xB0FFFFFF.toInt(), 10.5f * d, pts)
            }
        }
    }

    /** The painted map with its top-left corner at ([x0], [y0]) and [k] screen pixels per metre. */
    private fun drawPicture(c: Canvas, m: GameMap, x0: Float, y0: Float, k: Float) {
        val pic = picture
        if (pic == null) return
        src.set(0, 0, pic.width, pic.height)
        dst.set(x0, y0, x0 + pic.width / px * k, y0 + pic.height / px * k)
        // See-through: the game underneath still shows.
        bmpPaint.alpha = PICTURE_ALPHA
        c.drawBitmap(pic, src, dst, bmpPaint)
        bmpPaint.alpha = 255
    }

    private fun drawMarkers(c: Canvas, w: World, k: Float, sx: (Float) -> Float, sy: (Float) -> Float, small: Boolean) {
        val d = density
        val dot = (if (small) 3.2f else 4.5f) * d
        // Where you're headed.
        objective(w)?.let { (ox, oy) ->
            val x = sx(ox); val y = sy(oy)
            val r = (if (small) 4.5f else 6.5f) * d
            val pulse = 1f + 0.15f * sin(w.time * 4f)
            p.color = 0xFFE8C547.toInt()
            arrow.rewind()
            arrow.moveTo(x, y - r * pulse); arrow.lineTo(x + r * pulse, y); arrow.lineTo(x, y + r * pulse); arrow.lineTo(x - r * pulse, y); arrow.close()
            c.drawPath(arrow, p)
        }
        // Your squad.
        for (a in w.actors) {
            if (a.role != Role.TEAMMATE || !a.alive) continue
            p.color = 0xFF6AB8FF.toInt()
            c.drawCircle(sx(a.x), sy(a.y), dot * 0.9f, p)
        }
        // Hostiles you've picked up, fading once you lose them.
        for ((a, ct) in contacts) {
            val age = w.time - ct.at
            val fresh = age < 0.25f
            val alpha = if (fresh) 255 else (255 * (1f - age / FADE)).toInt().coerceIn(40, 200)
            val x = if (fresh) a.x else ct.x
            val y = if (fresh) a.y else ct.y
            p.color = 0xCC000000.toInt()
            c.drawCircle(sx(x), sy(y), dot * 1.35f, p)
            p.color = if (ct.level >= 2) 0xFFFF4A3A.toInt() else 0xFFFFB347.toInt()
            p.alpha = alpha
            c.drawCircle(sx(x), sy(y), dot, p)
            p.alpha = 255
            if (fresh && a.muzzleFlash > 0f) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.2f * d
                p.color = 0xFFFF4A3A.toInt()
                c.drawCircle(sx(x), sy(y), dot * 2.2f, p)
                p.style = Paint.Style.FILL
            }
        }
        // You: an arrow the way you face.
        val pl = w.player
        val x = sx(pl.x); val y = sy(pl.y)
        val r = (if (small) 6f else 8f) * d
        c.save()
        c.translate(x, y)
        c.rotate(pl.facing * 57.29578f)
        p.color = 0xCC000000.toInt()
        c.drawCircle(0f, 0f, r * 0.9f, p)
        p.color = 0xFFFFFFFF.toInt()
        arrow.rewind()
        arrow.moveTo(r, 0f); arrow.lineTo(-r * 0.6f, -r * 0.6f); arrow.lineTo(-r * 0.25f, 0f); arrow.lineTo(-r * 0.6f, r * 0.6f); arrow.close()
        c.drawPath(arrow, p)
        c.restore()
    }

    private fun objective(w: World): Pair<Float, Float>? = goalPoint(w)

    companion object {
        /** Metres from you to the edge of the minimap. */
        const val RADIUS = 30f
        /** How far a shot is heard, and an alerted guard on the move. */
        const val HEAR_SHOTS = 55f
        const val HEAR_MOVING = 16f
        /** Seconds a contact stays on the map after you lose him. */
        const val FADE = 5f
        /** How solid the map picture is (out of 255): the game shows through the rest. */
        const val PICTURE_ALPHA = 150
    }
}
