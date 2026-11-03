package com.breachline.game.core

import kotlin.math.PI
import kotlin.math.sqrt

const val PI_F = PI.toFloat()
const val TAU = (PI * 2).toFloat()

fun rad(deg: Float): Float = deg * PI_F / 180f
fun deg(rad: Float): Float = rad * 180f / PI_F

/** Signed shortest rotation from angle [a] to angle [b], in (-PI, PI]. */
fun angleDiff(a: Float, b: Float): Float {
    var d = (b - a) % TAU
    if (d > PI_F) d -= TAU
    if (d <= -PI_F) d += TAU
    return d
}

/** Rotates [current] towards [target] by at most [maxStep] radians. */
fun turnTowards(current: Float, target: Float, maxStep: Float): Float {
    val d = angleDiff(current, target)
    return if (d > maxStep) current + maxStep else if (d < -maxStep) current - maxStep else target
}

/** Seconds as m:ss (a countdown on the HUD). */
fun mmss(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    return sqrt(dx * dx + dy * dy)
}

fun dist2(ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    return dx * dx + dy * dy
}
