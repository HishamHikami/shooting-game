package com.breachline.game.core

/**
 * Orders you give your squad (you lead, they follow). Labels are kept short: they're the buttons, and
 * what shows in the bubble over your head when you give one.
 *  - SILENT / LOUD: hold fire unless the enemy already knows you're there (and move crouched), or fire at will.
 *  - FOLLOW (where REGROUP leaves them) / SPREAD / HOLD / PUSH: stay close; fan out wide and fight from cover; stay put and defend
 *    from cover; go after the enemy.
 *  - COVER ME: stay where they are and shoot anyone shooting at you (loud), while you move up alone.
 *  - GO THERE: move to the spot you're looking at (up to 25 m), spread out and hold it.
 *  - REGROUP: the ones with you drop everything and come straight back to you, then stay close. Anyone
 *    off on a job of their own (round the other door, out ahead, watching a way, after a marked man,
 *    guarding the hostage) keeps at it.
 *  - REGROUP ALL: everyone, wherever they are and whatever they're doing, back to you (the hostage
 *    comes too). Only when someone's away: otherwise it's greyed out.
 *  - ON MY MARK: from now on, what's set up waits for GO: a breach stacks up and holds, marked men
 *    are lined up (one each) but not taken, a flank waits at its door. GO: all of it at once.
 *  - BOUND: two groups (two fire teams, or the squad in halves) leapfrog the way you're looking:
 *    one moves while the other covers, then they swap, as far as 30 m.
 *  - OTHER WAY: the team picked (not yours) goes the long way round, by another way in.
 *  - SUPPRESS: keep firing at the spot you're looking at for a while, so whoever's there keeps their
 *    head down (and shoots badly) while someone else moves.
 *
 * With fire teams (see [FireTeam]), an order goes to the team picked (or ALL).
 *  - FLANK DOOR: near a building with another way in, one of them goes round to it and waits; he goes in
 *    when you do, when you open fire, or when they're onto you inside.
 *  - BREACH: at a closed door, the squad stacks up either side, opens it, throws a flashbang in, and
 *    clears the room.
 */
enum class Order(val label: String) {
    SILENT("SILENT"), LOUD("LOUD"), ON_ME("FOLLOW"), SPREAD("SPREAD"), HOLD("HOLD"), PUSH("PUSH"),
    COVER("COVER ME"), GO_THERE("GO THERE"), REGROUP("REGROUP"), FLANK("FLANK DOOR"), BREACH("BREACH"),
    REGROUP_ALL("REGROUP ALL"),
    ON_MY_MARK("ON MY MARK"), EXECUTE("GO"), BOUND("BOUND"), SUPPRESS("SUPPRESS"),
    /** A team (BRAVO or CHARLIE) goes where it's going, or where you're looking, by another way than the direct one. */
    OTHER_WAY("OTHER WAY");

    /** Whether this sets how the squad moves from now on (SILENT and LOUD set how it shoots; the rest are jobs). */
    val movement get() = this == ON_ME || this == SPREAD || this == HOLD || this == PUSH || this == COVER || this == GO_THERE

    /** The voice sheet a squadmate answers this order from. */
    val voiceKey get() = "order_" + when (this) { ON_ME -> "follow"; GO_THERE -> "go"; else -> name.lowercase() }
}

/**
 * The squad split into fire teams. ALPHA is the team with you (you lead it); BRAVO and CHARLIE go where
 * you send them, each led by its best-placed soldier (see [World.teamLeader]). Planned in the ops room, or
 * changed in the field. With nobody split off, everyone's ALPHA and it plays as one squad.
 */
enum class FireTeam(val label: String, val color: Long) {
    ALPHA("ALPHA", 0xFF6AB8FF), BRAVO("BRAVO", 0xFFFFB04A), CHARLIE("CHARLIE", 0xFF9BE07A);

    val key get() = name.lowercase()
    val letter get() = label[0]
    /** The next team, round again: what a tap on a soldier's team badge moves them to. */
    val next get() = values()[(ordinal + 1) % values().size]

    companion object {
        /**
         * A split to start from, by role: you keep the sniper and the medic with you (ALPHA); BRAVO is led by the
         * pointman (or the breacher) and takes the rest, half the squad; with six or more, CHARLIE as well. Two or
         * fewer: all with you.
         */
        fun suggest(squad: List<Recruit>): Map<Int, FireTeam> {
            if (squad.size <= 2) return squad.associate { it.id to ALPHA }
            val teams = if (squad.size >= 6) 3 else 2
            val leads = squad.sortedBy { when (it.role) { SquadRole.POINTMAN -> 0; SquadRole.BREACHER -> 1; SquadRole.GUNNER -> 2; SquadRole.MEDIC -> 4; SquadRole.SNIPER -> 5 } }
            val out = LinkedHashMap<Int, FireTeam>()
            val size = IntArray(teams).also { it[0] = 1 }  // you're in ALPHA
            // One leader for each team sent off, then the sniper and medic with you, the rest to the smallest team.
            for (i in 1 until teams) leads.getOrNull(i - 1)?.let { out[it.id] = values()[i]; size[i]++ }
            for (r in leads.filter { it.id !in out }.sortedBy { if (it.role == SquadRole.SNIPER || it.role == SquadRole.MEDIC) 0 else 1 }) {
                val t = if (r.role == SquadRole.SNIPER || r.role == SquadRole.MEDIC) 0 else size.indices.minByOrNull { size[it] }!!
                out[r.id] = values()[t]; size[t]++
            }
            return out
        }
    }
}

/**
 * What each of your squad is for. SNIPER hangs back and sees far, with precise single shots; POINTMAN
 * moves fast and does the knife work; MEDIC patches people up faster and goes to them first; GUNNER
 * lays down fire with a machine gun; BREACHER leads the way through doors with a shotgun and extra flashbangs.
 * In the campaign you pick your squad from the [Roster]; otherwise you bring a sniper rifle and the gunner
 * takes the sniper's place.
 */
enum class SquadRole(val label: String) {
    SNIPER("SNIPER"), POINTMAN("POINT"), MEDIC("MEDIC"), GUNNER("GUNNER"), BREACHER("BREACHER");

    /** The suppressed gun each role carries. */
    val gun: WeaponSpec get() = when (this) {
        SNIPER -> Arsenal.WRAITH_DMR.with(listOf(Attachment.SCOPE_8X, Attachment.SUPPRESSOR)).copy(spread = rad(0.6f))
        POINTMAN -> Arsenal.SPECTER_V.with(listOf(Attachment.SUPPRESSOR))
        MEDIC -> Arsenal.KESTREL_AR.with(listOf(Attachment.SUPPRESSOR))
        GUNNER -> Arsenal.BRUTE_249.with(listOf(Attachment.SUPPRESSOR))
        BREACHER -> Arsenal.MAUL_8.with(listOf(Attachment.SUPPRESSOR))
    }

    /** What the role is for, in a few words (the squad screen). */
    val job: String get() = when (this) {
        SNIPER -> "Sees furthest; precise single shots from cover"
        POINTMAN -> "Fast and quiet; first in, first on a flank"
        MEDIC -> "Revives the downed twice as fast, goes to them first"
        GUNNER -> "Machine gun: pins them down, holds a corridor"
        BREACHER -> "Leads every breach; brings two extra flashbangs"
    }

    companion object {
        /** The squad that comes with you: no second sniper if you're the sniper. */
        fun squadFor(primary: WeaponSpec): List<SquadRole> =
            if (primary.cls == WeaponClass.SNIPER) listOf(POINTMAN, MEDIC, GUNNER) else listOf(SNIPER, POINTMAN, MEDIC)
    }
}
