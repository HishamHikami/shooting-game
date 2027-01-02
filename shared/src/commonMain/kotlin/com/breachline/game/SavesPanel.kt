package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Roster
import com.breachline.game.core.SoundId
import kotlin.math.min
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface

/**
 * The master save, before the menu: three careers, each one a whole game of its own (the campaign, the
 * squad and the fallen, the Base and everyone's trust, the checkpoint). Tap one to play it, or an empty
 * one to start a new career. ERASE wipes one, after a second tap to be sure.
 */
class SavesPanel(
    private val settings: Settings,
    private val density: Float,
    private val onClick: (SoundId) -> Unit,
) {
    private var time = 0f
    private val cards = (1..Settings.SLOTS).map { it to RectF() }
    private val erase = (1..Settings.SLOTS).map { it to RectF() }
    /** The slot whose ERASE was tapped once and waits for the second tap. */
    private var confirming = 0
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()

    fun open() { time = 0f; confirming = 0 }

    fun update(dt: Float) { time += dt }

    /** The slot picked, or 0. */
    fun onTouch(e: MotionEvent): Int {
        if (e.actionMasked != MotionEvent.ACTION_UP) return 0
        erase.firstOrNull { (n, b) -> settings.summary(n) != null && b.contains(e.x, e.y) }?.let { (n, _) ->
            if (confirming == n) { settings.deleteSlot(n); confirming = 0; onClick(SoundId.UI_BACK) }
            else { confirming = n; onClick(SoundId.UI_CLICK) }
            return 0
        }
        val (n, _) = cards.firstOrNull { it.second.contains(e.x, e.y) } ?: return 0
        confirming = 0
        onClick(SoundId.UI_CONFIRM)
        return n
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        c.drawColor(BG)
        // A faint grid behind it all, like the ops table.
        p.color = 0x0DE8C547; p.strokeWidth = 1f * d
        var gx = safe.left; while (gx < safe.right) { c.drawLine(gx, 0f, gx, h, p); gx += 36f * d }
        var gy = 0f; while (gy < h) { c.drawLine(0f, gy, w, gy, p); gy += 36f * d }

        val pad = 18f * d
        var y = safe.top + 30f * d
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = 24f * d; text.letterSpacing = 0.3f; text.color = AMBER
        c.drawText("SIEGELINE", safe.centerX(), y, text)
        y += 19f * d
        text.typeface = monoPlain; text.textSize = 10f * d; text.letterSpacing = 0.18f; text.color = DIM
        c.drawFitted("CHOOSE A CAREER · EACH ONE IS A WHOLE GAME OF ITS OWN", safe.centerX(), y, safe.width() - pad * 2, text)
        y += 14f * d

        val gap = 14f * d
        val cw = (safe.width() - pad * 2 - gap * (Settings.SLOTS - 1)) / Settings.SLOTS
        val top = y
        val bottom = safe.bottom - pad
        val last = settings.lastPlayed()
        cards.forEachIndexed { i, (n, box) ->
            val x0 = safe.left + pad + i * (cw + gap)
            box.set(x0, top, x0 + cw, bottom)
            val s = settings.summary(n)
            val isLast = n == last
            val r = 12f * d
            p.color = if (s != null) PANEL else EMPTY
            c.drawRoundRect(box, r, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = (if (isLast) 2f else 1f) * d
            p.color = if (isLast) AMBER else if (s != null) EDGE else EDGE_DIM
            c.drawRoundRect(box, r, r, p); p.style = Paint.Style.FILL

            val lx = box.left + 16f * d
            val lw = box.width() - 32f * d
            var ty = box.top + 26f * d
            // Header: CAREER n, and a LAST PLAYED tag on the right.
            text.textAlign = Paint.Align.LEFT
            text.typeface = mono; text.textSize = 10f * d; text.letterSpacing = 0.2f; text.color = if (s != null) TEXT else DIM
            c.drawText("CAREER $n", lx, ty, text)
            if (isLast) {
                text.textSize = 8.5f * d; text.letterSpacing = 0.14f
                val tag = "LAST PLAYED"
                val tw = text.measureText(tag) + 14f * d
                tmp.set(box.right - 16f * d - tw, ty - 12f * d, box.right - 16f * d, ty + 4f * d)
                p.color = AMBER; c.drawRoundRect(tmp, 8f * d, 8f * d, p)
                text.textAlign = Paint.Align.CENTER; text.color = BG
                c.drawText(tag, tmp.centerX(), ty - 1f * d, text)
                text.textAlign = Paint.Align.LEFT
            }
            ty += 12f * d
            p.color = EDGE_DIM; c.drawRect(lx, ty, lx + lw, ty + 1f * d, p)

            val btnH = 40f * d
            val play = erase.first { it.first == n }.second
            if (s == null) {
                play.set(0f, 0f, 0f, 0f)
                // A big "+" in the middle, then what it is.
                val cx = box.centerX()
                val cy = ty + (box.bottom - btnH - 24f * d - ty) * 0.42f
                val rad = min(34f * d, lw * 0.2f)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = EDGE
                c.drawCircle(cx, cy, rad, p); p.style = Paint.Style.FILL
                p.color = DIM
                c.drawRect(cx - rad * 0.45f, cy - 1.5f * d, cx + rad * 0.45f, cy + 1.5f * d, p)
                c.drawRect(cx - 1.5f * d, cy - rad * 0.45f, cx + 1.5f * d, cy + rad * 0.45f, p)
                text.textAlign = Paint.Align.CENTER
                text.typeface = mono; text.textSize = 15f * d; text.letterSpacing = 0.12f; text.color = TEXT
                c.drawFitted("NEW CAREER", cx, cy + rad + 30f * d, lw, text)
                text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.06f; text.color = DIM
                c.drawFitted("${Roster.ALL.size} SOLDIERS. YOU ARE COMMAND.", cx, cy + rad + 48f * d, lw, text)
                button(c, box, btnH, "START", isLast || last == null && n == 1)
            } else {
                ty += 24f * d
                text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.18f; text.color = DIM
                c.drawText(if (s.chaptersDone >= Campaign.levels.size) "CAMPAIGN DONE · REPLAY" else "NEXT OPERATION", lx, ty, text)
                ty += 22f * d
                text.typeface = mono; text.textSize = 17f * d; text.letterSpacing = 0.08f; text.color = AMBER
                c.drawFitted("OP ${s.chapter}", lx, ty, lw, text)
                ty += 14f * d
                // Campaign progress.
                val total = Campaign.levels.size.coerceAtLeast(1)
                p.color = TRACK; tmp.set(lx, ty, lx + lw, ty + 5f * d); c.drawRoundRect(tmp, 3f * d, 3f * d, p)
                p.color = AMBER; tmp.set(lx, ty, lx + lw * s.chaptersDone / total, ty + 5f * d)
                if (s.chaptersDone > 0) c.drawRoundRect(tmp, 3f * d, 3f * d, p)
                ty += 18f * d
                text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.1f; text.color = DIM
                c.drawFitted("${s.chaptersDone} OF $total OPERATIONS DONE", lx, ty, lw, text)

                // The squad going in next, with you in front.
                val figTop = ty + 10f * d
                val stats = 44f * d
                val figBottom = box.bottom - btnH - 24f * d - stats - (if (s.midMission) 18f * d else 0f)
                if (figBottom - figTop > 40f * d) {
                    val people = listOf(null) + s.squad.mapNotNull { Roster.byId(it) }
                    val fw = min(lw / people.size, (figBottom - figTop) * 0.85f)
                    val fx0 = box.centerX() - fw * people.size / 2f
                    people.forEachIndexed { j, rc ->
                        tmp.set(fx0 + j * fw, figTop, fx0 + (j + 1) * fw, figBottom)
                        if (rc == null) Soldiers.draw(c, Soldiers.COMMANDER, null, tmp, time, 0, commander = true)
                        else Soldiers.draw(c, rc.look, rc.role, tmp, time, rc.id)
                    }
                }
                // Three numbers side by side.
                val sy = box.bottom - btnH - 24f * d - (if (s.midMission) 18f * d else 0f)
                val third = lw / 3f
                val fallen = Roster.ALL.size - s.standing
                listOf(Triple("${s.won}", "WON", TEXT),
                    Triple("${s.standing}/${Roster.ALL.size}", "STANDING", TEXT),
                    Triple("$fallen", "FALLEN", if (fallen > 0) DANGER else TEXT)).forEachIndexed { j, (v, label, col) ->
                    val cx = lx + third * (j + 0.5f)
                    text.textAlign = Paint.Align.CENTER
                    text.typeface = mono; text.textSize = 15f * d; text.letterSpacing = 0.02f; text.color = col
                    c.drawFitted(v, cx, sy - 16f * d, third - 6f * d, text)
                    text.typeface = monoPlain; text.textSize = 8f * d; text.letterSpacing = 0.14f; text.color = DIM
                    c.drawFitted(label, cx, sy - 2f * d, third - 6f * d, text)
                }
                if (s.midMission) {
                    text.textAlign = Paint.Align.CENTER
                    text.typeface = mono; text.textSize = 9.5f * d; text.letterSpacing = 0.12f; text.color = LIVE
                    c.drawFitted("● MISSION IN PROGRESS", box.centerX(), sy + 14f * d, lw, text)
                }
                button(c, box, btnH, if (isLast) "CONTINUE  ›" else "PLAY  ›", isLast)

                // ERASE: a small text button in the header's row, under the line; red when it waits for a second tap.
                val sure = confirming == n
                text.textAlign = Paint.Align.RIGHT
                text.typeface = mono; text.textSize = 9f * d; text.letterSpacing = 0.12f
                val label = if (sure) "TAP AGAIN TO ERASE" else "ERASE"
                val ew = min(text.measureText(label) + 16f * d, lw)
                play.set(box.right - 12f * d - ew, box.top + 48f * d, box.right - 12f * d, box.top + 70f * d)
                if (sure) { p.color = DANGER; c.drawRoundRect(play, 6f * d, 6f * d, p) }
                text.color = if (sure) BG else DANGER_DIM
                c.drawFitted(label, play.right - 8f * d, play.centerY() + 3.5f * d, ew - 12f * d, text)
            }
        }
    }

    /** The card's main button along its bottom; filled amber for the one to play. */
    private fun button(c: Canvas, box: RectF, hgt: Float, label: String, main: Boolean) {
        val d = density
        tmp.set(box.left + 12f * d, box.bottom - 12f * d - hgt, box.right - 12f * d, box.bottom - 12f * d)
        if (main) { p.color = AMBER; c.drawRoundRect(tmp, 8f * d, 8f * d, p) }
        else {
            p.color = 0x14E8C547; c.drawRoundRect(tmp, 8f * d, 8f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = AMBER
            c.drawRoundRect(tmp, 8f * d, 8f * d, p); p.style = Paint.Style.FILL
        }
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = 13f * d; text.letterSpacing = 0.16f; text.color = if (main) BG else AMBER
        c.drawFitted(label, tmp.centerX(), tmp.centerY() + 4.5f * d, tmp.width() - 16f * d, text)
    }

    companion object {
        private const val BG = 0xFF0A0C0A.toInt()
        private const val PANEL = 0xFF16140F.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val LIVE = 0xFF8FD18F.toInt()
        private const val DANGER = 0xFFFF6A5A.toInt()
        private const val DANGER_DIM = 0xFFB0584C.toInt()
        private const val EMPTY = 0xFF0F110E.toInt()
        private const val EDGE = 0xFF4A4230.toInt()
        private const val EDGE_DIM = 0xFF262319.toInt()
        private const val TRACK = 0xFF2A261B.toInt()
    }
}
