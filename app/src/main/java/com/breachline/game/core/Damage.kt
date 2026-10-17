package com.breachline.game.core

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Body parts a bullet can hit. */
enum class HitZone(val label: String) { HEAD("HEAD"), TORSO("BODY"), ARM("ARM"), LEG("LEG") }

/** How much of a weapon's damage each body part takes. */
class ZoneTable(val head: Float, val torso: Float, val arm: Float, val leg: Float) {
    fun of(z: HitZone) = when (z) {
        HitZone.HEAD -> head
        HitZone.TORSO -> torso
        HitZone.ARM -> arm
        HitZone.LEG -> leg
    }

    companion object {
        /** The standard body: used by every weapon unless it says otherwise. */
        val STANDARD = ZoneTable(head = 2.5f, torso = 1f, arm = 0.6f, leg = 0.7f)
    }
}

/**
 * A weapon's damage, all in one place so new weapons are just new numbers:
 * damage per bullet (or per pellet) up close, how it falls off with range, how far a headshot
 * is still an instant kill, and (optionally) its own body-part table.
 */
data class DamageProfile(
    /** Damage per bullet or pellet to the body at close range. */
    val base: Float,
    /** Full damage up to here (metres)... */
    val falloffStart: Float,
    /** ...dropping linearly to [minFactor] of it by here. */
    val falloffEnd: Float,
    val minFactor: Float,
    /** Headshots closer than this kill outright; further away they do head-zone damage. */
    val headshotKillRange: Float,
    val zones: ZoneTable = ZoneTable.STANDARD,
)

class Hit(val amount: Float, val lethal: Boolean)

object Damage {
    fun rangeFactor(p: DamageProfile, distance: Float): Float = when {
        distance <= p.falloffStart -> 1f
        distance >= p.falloffEnd -> p.minFactor
        else -> lerp(1f, p.minFactor, (distance - p.falloffStart) / (p.falloffEnd - p.falloffStart))
    }

    fun compute(p: DamageProfile, zone: HitZone, distance: Float): Hit {
        val amount = p.base * rangeFactor(p, distance) * p.zones.of(zone)
        return Hit(amount, zone == HitZone.HEAD && distance <= p.headshotKillRange)
    }

    /** Body shots needed to take 100 health, at [distance], counting every pellet as hitting. */
    fun bodyShotsToKill(spec: WeaponSpec, distance: Float): Int =
        ceil(100f / (compute(spec.damage, HitZone.TORSO, distance).amount * spec.pellets)).toInt()

    /** The damage table that goes in GAME_PLAN.md (a test keeps it in sync with the code). */
    fun table(weapons: List<WeaponSpec>): String {
        val sb = StringBuilder()
        sb.append("| Weapon | Class | Head | Body | Arms | Legs | Full damage to | Lowest (at) | Headshot kills within | Body shots to kill (close / far) |\n")
        sb.append("|---|---|---|---|---|---|---|---|---|---|\n")
        for (w in weapons) {
            val p = w.damage
            fun cell(z: HitZone): String {
                val v = (p.base * p.zones.of(z)).roundToInt()
                return if (w.pellets > 1) "$v ×${w.pellets}" else "$v"
            }
            val head = "kill (${cell(HitZone.HEAD)} beyond)"
            sb.append("| **${w.name}** | ${w.cls.label.lowercase()} | $head | ${cell(HitZone.TORSO)} | ${cell(HitZone.ARM)} | ${cell(HitZone.LEG)} | ")
            sb.append("${p.falloffStart.roundToInt()} m | ${(p.minFactor * 100).roundToInt()}% (${p.falloffEnd.roundToInt()} m) | ")
            sb.append("${p.headshotKillRange.roundToInt()} m | ${bodyShotsToKill(w, 0f)} / ${bodyShotsToKill(w, p.falloffEnd)} |\n")
        }
        return sb.toString()
    }
}
