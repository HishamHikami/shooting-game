package com.breachline.game.core

import kotlin.random.Random

/**
 * What kind of fighter one guard is. Every hostile is his own man: some shoot straight and some don't,
 * some are quick and some slow, some take a hit and keep going, some dive for cover at the first round
 * past their ear. Nothing on him shows it (same uniforms, same guns): you find out by fighting him.
 *
 * Each ability runs -1 (poor) .. 0 (ordinary) .. +1 (as good as they come).
 */
class Traits(
    /** How straight he shoots: his spread, and how fast it settles once he's on you. */
    val aim: Float = 0f,
    /** How quickly he gets a first shot off, and how fast he turns onto you. */
    val reaction: Float = 0f,
    /** How much he takes (his health), and whether a hit sends him to ground or he fights through it. */
    val tough: Float = 0f,
    /** Under fire: returns it, or keeps his head down (and shoots wild); how soon he gives up or breaks. */
    val nerve: Float = 0f,
    /** Patient and careful (short looks out, moves his peek, holds an angle) or careless and bold. */
    val caution: Float = 0f,
    /** How far he sees and hears, and how fast he makes out what he's looking at. */
    val awareness: Float = 0f,
    /** Under his shirt, a soft vest: nothing to see, it takes a little off a hit to the body. */
    val vest: Boolean = false,
    /** What he came out as, rolled before the rest (for tests and tuning; the game never shows it). */
    val grade: Grade = Grade.REGULAR,
) {
    enum class Grade { GREEN, REGULAR, VETERAN }

    /** The same man, changed by what he's been through (shaken, or dug in). */
    fun with(caution: Float = this.caution, nerve: Float = this.nerve) =
        Traits(aim, reaction, tough, nerve, caution, awareness, vest, grade)

    /** Health: 80 for the frailest up to 125 for the hardest. */
    val hp get() = 100f + tough * (if (tough >= 0f) 25f else 20f)
    /** Multiplies his spread: 0.7 (the best shot) .. 1.35 (the worst). */
    val spreadK get() = 1f - aim * (if (aim >= 0f) 0.3f else 0.35f)
    /** Multiplies his reaction time: 0.6 .. 1.45. */
    val reactK get() = 1f - reaction * (if (reaction >= 0f) 0.4f else 0.45f)
    /** Multiplies how far he sees: 0.82 .. 1.18. */
    val sightK get() = 1f + awareness * 0.18f
    /** Multiplies how quickly he makes someone out: 0.65 .. 1.35. */
    val spotK get() = 1f + awareness * 0.35f

    companion object {
        /** Everyone on your side, and anyone not rolled: ordinary in every way. */
        val AVERAGE = Traits()

        /** Vest soak: this much of a body hit. */
        const val VEST_SOAK = 0.2f

        /**
         * One guard of [role] on [level]: first what he is (green, regular or a veteran: more veterans and
         * fewer green ones in the later operations; a bodyguard ([escort]) is picked men), then each ability
         * round that, one by one, so a veteran can still be half-blind and a green kid a crack shot.
         */
        fun roll(rnd: Random, level: Level, role: Role, escort: Boolean = false): Traits {
            val step = stage(level)
            var vet = (0.12f + 0.05f * step).coerceAtMost(0.4f)
            var green = (0.26f - 0.04f * step).coerceAtLeast(0.08f)
            if (escort) { vet += 0.3f; green *= 0.3f }
            // The heavy is a veteran or a regular, never a kid; the sniper's a trained shot.
            if (role == Role.HEAVY || role == Role.SNIPER) green = 0f
            val r = rnd.nextFloat()
            val grade = when { r < green -> Grade.GREEN; r < green + vet -> Grade.VETERAN; else -> Grade.REGULAR }
            val mean = when (grade) { Grade.GREEN -> -0.5f; Grade.REGULAR -> 0f; Grade.VETERAN -> 0.5f }
            fun one(bias: Float = 0f): Float {
                // Roughly bell-shaped round the mean: the sum of three draws.
                val s = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat()) / 3f - 0.5f
                return (mean + bias + s * 1.3f).coerceIn(-1f, 1f)
            }
            val aim = one(if (role == Role.SNIPER) 0.3f else 0f)
            val reaction = one(if (role == Role.SHOTGUNNER) 0.15f else 0f)
            val tough = one(if (role == Role.HEAVY) 0.35f else 0f)
            val nerve = one(if (role == Role.HEAVY) 0.3f else 0f)
            // A shotgunner is the pushy kind; a sniper the patient kind.
            val caution = one(when (role) { Role.SHOTGUNNER -> -0.4f; Role.SNIPER -> 0.4f; else -> 0f })
            val awareness = one()
            val vestChance = when (grade) { Grade.GREEN -> 0.05f; Grade.REGULAR -> 0.12f; Grade.VETERAN -> 0.25f }
            val vest = role != Role.HEAVY && rnd.nextFloat() < vestChance
            return Traits(aim, reaction, tough, nerve, caution, awareness, vest, grade)
        }

        /** How far into the campaign [level] is: 0 for the first operation, side missions by their place. */
        fun stage(level: Level): Int = when {
            level.number in 1..99 -> level.number - 1
            level.number in 101..199 -> 1 + (level.number - 101) / 2
            else -> 1
        }
    }
}
