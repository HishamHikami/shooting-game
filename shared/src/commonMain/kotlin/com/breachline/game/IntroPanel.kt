package com.breachline.game

import com.breachline.game.core.SoundId
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * What plays every time the game opens, before anything else: a dark map table, a radio coming on, the
 * name stamped down, then LOADING with where the career picks up. Sound effects only, no music. A tap
 * after the first moment skips to the end. When it's [done], the game goes on to the career (see
 * [Game.startCareer]).
 */
class IntroPanel(private val density: Float, private val sound: (SoundId) -> Unit) {
    var time = 0f
        private set
    val done get() = time >= LENGTH
    /** Where the career picks up, under the loading bar ("CAREER 1 · OP DUST GATE"). */
    var heading = ""

    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val sans = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private var cues = 0

    fun open() { time = 0f; cues = 0 }

    fun update(dt: Float) {
        time += dt
        // The sounds, each once, at their moment.
        val at = listOf(0.5f to SoundId.RADIO_CALL, 1.7f to SoundId.DOOR_KICK, 3.3f to SoundId.SWITCH)
        while (cues < at.size && time >= at[cues].first) { if (time - at[cues].first < 0.5f) sound(at[cues].second); cues++ }
    }

    /** A tap: past the first moment, straight to the end of it. */
    fun skip() {
        if (time < 0.8f) return
        cues = 3
        time = max(time, LENGTH)
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        c.drawColor(0xFF07090A.toInt())
        val t = time
        // The map table: contour lines and a grid, fading up.
        val grid = ((t - 0.2f) / 1.2f).coerceIn(0f, 1f)
        if (grid > 0f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d
            p.color = ((26 * grid).toInt() shl 24) or 0xE8C547
            val step = 48f * d
            var x = (w / 2f) % step
            while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
            var y = (h / 2f) % step
            while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
            // Contours round a hill off to one side.
            p.color = ((34 * grid).toInt() shl 24) or 0x8FD18F
            for (k in 1..7) {
                val r = k * 46f * d + sin(t * 0.6f + k) * 3f * d
                c.drawOval(w * 0.72f - r * 1.4f, h * 0.38f - r, w * 0.72f + r * 1.4f, h * 0.38f + r, p)
            }
            p.style = Paint.Style.FILL
        }
        // A radar sweep crossing the table once.
        if (t in 0.4f..2.0f) {
            val sx = (t - 0.4f) / 1.6f * w
            for (k in 0 until 18) {
                p.color = ((max(0, 70 - k * 4)) shl 24) or 0xE8C547
                c.drawRect(sx - k * 6f * d, 0f, sx - k * 6f * d + 6f * d, h, p)
            }
        }
        // The radio line, top left.
        if (t > 0.5f) {
            text.textAlign = Paint.Align.LEFT
            text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f
            text.color = 0xFF8FD18F.toInt()
            val line = "COMMAND NET · OPEN"
            val n = min(line.length, ((t - 0.5f) * 30f).toInt())
            c.drawText(line.take(n) + if ((t * 3f).toInt() % 2 == 0) "_" else "", safe.left + 20f * d, safe.top + 26f * d, text)
        }
        // The name, stamped down: big, then settling.
        if (t > 1.7f) {
            val k = ((t - 1.7f) / 0.18f).coerceIn(0f, 1f)
            val scale = 1.35f - 0.35f * k
            val shake = if (t < 2.0f) sin(t * 90f) * 3f * d * (1f - (t - 1.7f) / 0.3f) else 0f
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono; text.letterSpacing = 0.32f
            text.textSize = 46f * d * scale
            text.color = (((255 * k).toInt()) shl 24) or 0xE8C547
            c.drawText("SIEGELINE", w / 2f + shake, h * 0.47f, text)
            // A rule under it, drawn out from the middle.
            val rule = ((t - 1.9f) / 0.6f).coerceIn(0f, 1f) * 170f * d
            p.color = 0xAAE8C547.toInt()
            c.drawRect(w / 2f - rule, h * 0.47f + 16f * d, w / 2f + rule, h * 0.47f + 17.5f * d, p)
        }
        if (t > 2.5f) {
            val a = ((t - 2.5f) / 0.6f).coerceIn(0f, 1f)
            text.textAlign = Paint.Align.CENTER
            text.typeface = sans; text.textSize = 13f * d; text.letterSpacing = 0.45f
            text.color = (((200 * a).toInt()) shl 24) or 0xF4ECD8
            c.drawText("YOU ARE COMMAND", w / 2f, h * 0.47f + 42f * d, text)
        }
        // Loading, and where the career picks up.
        if (t > 3.3f) {
            val f = ((t - 3.3f) / (LENGTH - 3.3f)).coerceIn(0f, 1f)
            val bw = min(320f * d, w * 0.4f)
            val by = safe.bottom - 46f * d
            p.color = 0x33FFFFFF
            c.drawRoundRect(w / 2f - bw / 2f, by, w / 2f + bw / 2f, by + 3f * d, 1.5f * d, 1.5f * d, p)
            p.color = 0xFFE8C547.toInt()
            c.drawRoundRect(w / 2f - bw / 2f, by, w / 2f - bw / 2f + bw * f, by + 3f * d, 1.5f * d, 1.5f * d, p)
            text.textAlign = Paint.Align.CENTER
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.25f
            text.color = 0xFF8C7A52.toInt()
            c.drawText(if (f < 1f) "LOADING" else "READY", w / 2f, by - 10f * d, text)
            if (heading.isNotEmpty()) {
                text.color = 0xFFB8AC90.toInt()
                c.drawText(heading, w / 2f, by + 22f * d, text)
            }
        }
        if (t > 1.2f && t < LENGTH) {
            text.textAlign = Paint.Align.RIGHT
            text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.2f; text.color = 0x668C7A52
            c.drawText("TAP TO SKIP", safe.right - 20f * d, safe.bottom - 14f * d, text)
        }
    }

    companion object {
        /** How long it runs, in seconds (a tap skips to the end). */
        const val LENGTH = 5.6f
    }
}
