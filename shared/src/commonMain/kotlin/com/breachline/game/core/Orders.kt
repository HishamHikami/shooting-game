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
 *  - FLANK DOOR: near a building with another way in, one of them goes round to it and waits; he goes in
 *    when you do, when you open fire, or when they're onto you inside.
 *  - BREACH: at a closed door, the squad stacks up either side, opens it, throws a flashbang in, and
 *    clears the room.
 */
enum class Order(val label: String) {
    SILENT("SILENT"), LOUD("LOUD"), ON_ME("FOLLOW"), SPREAD("SPREAD"), HOLD("HOLD"), PUSH("PUSH"),
    COVER("COVER ME"), GO_THERE("GO THERE"), REGROUP("REGROUP"), FLANK("FLANK DOOR"), BREACH("BREACH"),
    REGROUP_ALL("REGROUP ALL");

    /** Whether this sets how the squad moves from now on (SILENT and LOUD set how it shoots; the rest are jobs). */
    val movement get() = this == ON_ME || this == SPREAD || this == HOLD || this == PUSH || this == COVER || this == GO_THERE

    /** The voice sheet a squadmate answers this order from. */
    val voiceKey get() = "order_" + when (this) { ON_ME -> "follow"; GO_THERE -> "go"; else -> name.lowercase() }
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
