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

/** Where a round lands, and what that does to the damage. */
enum class HitZone(val mul: Float) { HEAD(2f), TORSO(1f), ARM(0.75f), LEG(0.75f) }

object Damage {
    /**
     * Where a round that passes [off] of the way from the middle of someone to their edge (0..1) lands:
     * dead centre can be the head, the edges are arms, and some of the rest goes low into the legs.
     */
    fun zone(off: Float, roll: Float): HitZone = when {
        off < 0.35f && roll < 0.2f -> HitZone.HEAD
        off > 0.7f -> if (roll < 0.55f) HitZone.ARM else HitZone.LEG
        roll > 0.82f -> HitZone.LEG
        else -> HitZone.TORSO
    }

    fun rangeFactor(p: DamageProfile, distance: Float): Float = when {
        distance <= p.falloffStart -> 1f
        distance >= p.falloffEnd -> p.minFactor
        else -> lerp(1f, p.minFactor, (distance - p.falloffStart) / (p.falloffEnd - p.falloffStart))
    }

    fun at(p: DamageProfile, distance: Float) = p.base * rangeFactor(p, distance)
}
