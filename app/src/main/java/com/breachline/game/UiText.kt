package com.breachline.game

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min

/**
 * The scale the menu screens draw at: the screen's density, shrunk on screens narrower or shorter (in dp)
 * than the size the menus were laid out for, so everything fits whatever the phone.
 */
fun menuScale(density: Float, w: Float, h: Float): Float =
    density * min(1f, min(w / (MENU_W * density), h / (MENU_H * density)))

private const val MENU_W = 900f
private const val MENU_H = 400f

/**
 * Draws [s] no wider than [maxW] (with the paint's own alignment): the text is shrunk a little if it's too
 * wide, and if that isn't enough it's cut short with "…". Phone fonts differ in width, so labels never
 * spill over the buttons next to them.
 */
fun Canvas.drawFitted(s: String, x: Float, y: Float, maxW: Float, paint: Paint) {
    val size = paint.textSize
    val w = paint.measureText(s)
    if (maxW <= 0f) return
    if (w > maxW) paint.textSize = max(size * 0.78f, size * maxW / w)
    var t = s
    if (paint.measureText(t) > maxW) {
        while (t.length > 1 && paint.measureText("$t…") > maxW) t = t.dropLast(1)
        t = "${t.trimEnd()}…"
    }
    drawText(t, x, y, paint)
    paint.textSize = size
}
