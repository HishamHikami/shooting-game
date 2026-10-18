package com.breachline.game.core

/**
 * A weapon's damage, all in one place so new weapons are just new numbers: damage per bullet
 * (or per pellet) up close, and how it falls off with range.
 */
data class DamageProfile(
    /** Damage per bullet or pellet at close range. */
    val base: Float,
    /** Full damage up to here (metres)... */
    val falloffStart: Float,
    /** ...dropping linearly to [minFactor] of it by here. */
    val falloffEnd: Float,
    val minFactor: Float,
)

object Damage {
    fun rangeFactor(p: DamageProfile, distance: Float): Float = when {
        distance <= p.falloffStart -> 1f
        distance >= p.falloffEnd -> p.minFactor
        else -> lerp(1f, p.minFactor, (distance - p.falloffStart) / (p.falloffEnd - p.falloffStart))
    }

    fun at(p: DamageProfile, distance: Float) = p.base * rangeFactor(p, distance)
}
