package com.breachline.game

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Just enough of String.format for the game's HUD and menus, on every platform: %d (with 0-padding to
 * a width, and %,d for thousands), %.Nf, %s and %%. Code in this package uses it instead of the JVM's.
 */
fun String.format(vararg args: Any?): String {
    val out = StringBuilder()
    var arg = 0
    var i = 0
    while (i < length) {
        val c = this[i]
        if (c != '%') { out.append(c); i++; continue }
        i++
        if (i < length && this[i] == '%') { out.append('%'); i++; continue }
        var comma = false
        var zero = false
        while (i < length && (this[i] == ',' || this[i] == '0')) { if (this[i] == ',') comma = true else zero = true; i++ }
        var width = 0
        while (i < length && this[i].isDigit()) { width = width * 10 + (this[i] - '0'); i++ }
        var precision = -1
        if (i < length && this[i] == '.') {
            i++
            precision = 0
            while (i < length && this[i].isDigit()) { precision = precision * 10 + (this[i] - '0'); i++ }
        }
        val conv = this[i++]
        val v = args.getOrNull(arg++)
        val s = when (conv) {
            'd' -> {
                val n = (v as Number).toLong()
                val digits = abs(n).toString().let { if (comma) group(it) else it }
                (if (n < 0) "-" else "") + digits
            }
            'f' -> fixed((v as Number).toDouble(), if (precision < 0) 6 else precision)
            else -> v.toString()
        }
        out.append(if (s.length >= width) s else if (zero) pad0(s, width) else " ".repeat(width - s.length) + s)
    }
    return out.toString()
}

private fun pad0(s: String, width: Int) =
    if (s.startsWith("-")) "-" + s.drop(1).padStart(width - 1, '0') else s.padStart(width, '0')

/** 1234567 → 1,234,567. */
private fun group(d: String): String {
    val sb = StringBuilder()
    for ((k, ch) in d.withIndex()) {
        if (k > 0 && (d.length - k) % 3 == 0) sb.append(',')
        sb.append(ch)
    }
    return sb.toString()
}

/** [v] with exactly [decimals] places, rounded half away from zero. */
private fun fixed(v: Double, decimals: Int): String {
    var scale = 1L
    repeat(decimals) { scale *= 10 }
    val n = (abs(v) * scale).roundToLong()
    val whole = n / scale
    val frac = (n % scale).toString().padStart(decimals, '0')
    return (if (v < 0 && n != 0L) "-" else "") + whole + (if (decimals > 0) ".$frac" else "")
}
