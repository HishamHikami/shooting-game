package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Where a sound sits for the listener: stereo volumes, and whether it should sound muffled. */
class Heard(val left: Float, val right: Float, val muffled: Boolean)

object Hearing {
    /**
     * Pans a sound at (x, y) for a listener at (lx, ly) looking along [facing]: louder in the ear
     * on the sound's side, quieter with distance, muffled when it's behind you or behind a wall.
     */
    fun place(lx: Float, ly: Float, facing: Float, x: Float, y: Float, volume: Float, range: Float, map: GameMap): Heard? {
        val dx = x - lx
        val dy = y - ly
        val d = sqrt(dx * dx + dy * dy)
        if (d > range) return null
        var vol = volume * (1f - d / range).let { it * sqrt(it) }
        if (d < 0.4f) return Heard(vol, vol, false)
        val rel = angleDiff(facing, atan2(dy, dx)) // + is to your right
        val side = sin(rel)
        val front = cos(rel)
        val throughWall = !map.lineClear(lx, ly, x, y, Block.SIGHT)
        if (throughWall) vol *= 0.6f
        val behind = front < -0.3f
        if (behind) vol *= 0.85f
        if (vol < 0.015f) return null
        val l = vol * if (side > 0f) 1f - 0.8f * side else 1f
        val r = vol * if (side < 0f) 1f + 0.8f * side else 1f
        return Heard(l, r, throughWall || behind)
    }
}
