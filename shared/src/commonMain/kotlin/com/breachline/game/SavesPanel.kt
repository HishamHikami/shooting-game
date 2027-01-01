package com.breachline.game

import com.breachline.game.core.SoundId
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
        val pad = 18f * d
        var y = safe.top + 30f * d
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = 26f * d; text.letterSpacing = 0.3f; text.color = AMBER
        c.drawText("SIEGELINE", safe.centerX(), y, text)
        y += 20f * d
        text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f; text.color = DIM
        c.drawText("CHOOSE A CAREER", safe.centerX(), y, text)
        y += 16f * d

        val gap = 14f * d
        val cw = (safe.width() - pad * 2 - gap * (Settings.SLOTS - 1)) / Settings.SLOTS
        val top = y
        val bottom = safe.bottom - pad
        val last = settings.lastPlayed()
        cards.forEachIndexed { i, (n, box) ->
            val x0 = safe.left + pad + i * (cw + gap)
            box.set(x0, top, x0 + cw, bottom)
            val s = settings.summary(n)
            p.color = if (s != null) PANEL else 0xFF101210.toInt()
            c.drawRoundRect(box, 10f * d, 10f * d, p)
            if (n == last) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = AMBER
                c.drawRoundRect(box, 10f * d, 10f * d, p); p.style = Paint.Style.FILL
            }
            text.textAlign = Paint.Align.LEFT
            val lx = box.left + 16f * d
            val lw = box.width() - 32f * d
            var ty = box.top + 30f * d
            text.typeface = monoPlain; text.textSize = 10f * d; text.letterSpacing = 0.2f; text.color = DIM
            c.drawText("CAREER $n" + if (n == last) " · LAST PLAYED" else "", lx, ty, text)
            ty += 30f * d
            if (s == null) {
                text.typeface = mono; text.textSize = 18f * d; text.letterSpacing = 0.1f; text.color = TEXT
                c.drawFitted("NEW CAREER", lx, ty, lw, text)
                ty += 20f * d
                text.typeface = monoPlain; text.textSize = 10f * d; text.letterSpacing = 0.04f; text.color = DIM
                c.drawFitted("TEN SOLDIERS. ONE COMMAND.", lx, ty, lw, text)
                erase.first { it.first == n }.second.set(0f, 0f, 0f, 0f)
            } else {
                text.typeface = mono; text.textSize = 18f * d; text.letterSpacing = 0.1f; text.color = AMBER
                c.drawFitted("OP ${s.chapter}", lx, ty, lw, text)
                ty += 26f * d
                text.typeface = monoPlain; text.textSize = 11f * d; text.letterSpacing = 0.04f; text.color = TEXT
                for (line in listOf("${s.chaptersDone} OPERATIONS DONE", "${s.won} WON", "${s.standing} OF 10 STANDING")) {
                    c.drawFitted(line, lx, ty, lw, text); ty += 17f * d
                }
                if (s.midMission) { text.color = LIVE; c.drawFitted("MISSION IN PROGRESS", lx, ty, lw, text) }
                val eb = erase.first { it.first == n }.second
                eb.set(box.left + 12f * d, box.bottom - 40f * d, box.right - 12f * d, box.bottom - 12f * d)
                val sure = confirming == n
                p.color = if (sure) DANGER else 0x22FF6A5A
                c.drawRoundRect(eb, 6f * d, 6f * d, p)
                text.textAlign = Paint.Align.CENTER
                text.typeface = mono; text.textSize = 11f * d; text.letterSpacing = 0.12f; text.color = if (sure) BG else DANGER
                c.drawFitted(if (sure) "TAP AGAIN TO ERASE FOR GOOD" else "ERASE", eb.centerX(), eb.centerY() + 4f * d, eb.width() - 12f * d, text)
            }
        }
    }

    companion object {
        private const val BG = 0xFF0A0C0A.toInt()
        private const val PANEL = 0xFF16140F.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val LIVE = 0xFF8FD18F.toInt()
        private const val DANGER = 0xFFFF6A5A.toInt()
    }
}
