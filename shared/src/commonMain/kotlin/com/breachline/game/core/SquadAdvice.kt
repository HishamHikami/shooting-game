package com.breachline.game.core

/**
 * Who's worth bringing on a mission, and why: someone who speaks the language most of the guards there
 * speak (they tell you what the guards say, and can question a prisoner for you), then the roles the
 * ground calls for ([Level.squadTips]). Only the standing; never more than a squad.
 */
object SquadAdvice {
    class Tip(val recruit: Recruit, val why: String)

    /** The languages a quarter or more of the guards here speak, other than English, most spoken first. */
    fun languages(level: Level): List<Tongues.Lang> =
        level.enemyVoices.share.filter { it.key != Tongues.Lang.EN && it.value >= 0.25f }.entries.sortedByDescending { it.value }.map { it.key }

    fun tips(level: Level, standing: List<Recruit>): List<Tip> {
        val out = ArrayList<Tip>()
        val roles = level.squadTips.map { it.first }
        for (lang in languages(level)) {
            val speakers = standing.filter { Tongues.speaks(it.callsign, lang) && out.none { t -> t.recruit == it } }
            val r = speakers.firstOrNull { it.role in roles } ?: speakers.firstOrNull() ?: continue
            out += Tip(r, "Speaks ${lang.label}, like most of the guards here: tells you what they say, and can question a prisoner for you.")
        }
        for ((role, why) in level.squadTips) {
            if (out.size >= Roster.SQUAD_SIZE) break
            if (out.any { it.recruit.role == role }) continue
            val r = standing.firstOrNull { it.role == role && out.none { t -> t.recruit == it } } ?: continue
            out += Tip(r, why)
        }
        return out.take(Roster.SQUAD_SIZE)
    }

    /** A warning when most guards speak a language nobody standing does (else null). */
    fun gap(level: Level, standing: List<Recruit>): String? {
        val none = languages(level).filter { lang -> standing.none { Tongues.speaks(it.callsign, lang) } }
        if (none.isEmpty()) return null
        return "Most guards here speak ${none.joinToString(" and ") { it.label }}: nobody in the squad does."
    }
}
