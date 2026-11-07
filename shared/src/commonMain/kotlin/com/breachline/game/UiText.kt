package com.breachline.game

import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import kotlin.math.max

/**
 * Draws [s] no wider than [maxW] (with the paint's own alignment): the text is shrunk a little if it's too
 * wide, and if that isn't enough it's cut short with "…". Phone fonts differ in width, so labels never
 * spill over the buttons next to them.
 */
fun Canvas.drawFitted(s: String, x: Float, y: Float, maxW: Float, paint: Paint, outline: Float = 0f) {
    val size = paint.textSize
    val w = paint.measureText(s)
    if (maxW <= 0f) return
    if (w > maxW) paint.textSize = max(size * 0.78f, size * maxW / w)
    var t = s
    if (paint.measureText(t) > maxW) {
        while (t.length > 1 && paint.measureText("$t…") > maxW) t = t.dropLast(1)
        t = "${t.trimEnd()}…"
    }
    if (outline > 0f) drawOutlined(t, x, y, paint, outline) else drawText(t, x, y, paint)
    paint.textSize = size
}

/**
 * [s] with a thin dark edge all round, so it reads over anything: on the see-through panels, the game
 * shows underneath.
 */
fun Canvas.drawOutlined(s: String, x: Float, y: Float, paint: Paint, width: Float) {
    val col = paint.color
    val a = (col ushr 24) and 0xFF
    paint.color = ((a * 0.85f).toInt() shl 24)
    for ((dx, dy) in OUTLINE) drawText(s, x + dx * width, y + dy * width, paint)
    paint.color = col
    drawText(s, x, y, paint)
}

private val OUTLINE = listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f, 0.7f to 0.7f, -0.7f to 0.7f, 0.7f to -0.7f, -0.7f to -0.7f)

/** Splits [s] into lines no wider than [maxW] in [paint], breaking between words. */
fun wrapText(s: String, paint: Paint, maxW: Float): List<String> {
    val out = ArrayList<String>()
    var line = ""
    for (word in s.split(' ').filter { it.isNotEmpty() }) {
        val next = if (line.isEmpty()) word else "$line $word"
        if (paint.measureText(next) <= maxW || line.isEmpty()) line = next
        else { out.add(line); line = word }
    }
    if (line.isNotEmpty()) out.add(line)
    return out
}
