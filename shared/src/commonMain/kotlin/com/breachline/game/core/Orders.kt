package com.breachline.game.core

/**
 * Orders you give your squad (you lead, they follow). Labels are kept short: they're the buttons, and
 * what shows in the bubble over your head when you give one.
 *  - SILENT / LOUD: hold fire unless the enemy already knows you're there (and move crouched), or fire at will.
 *  - ON ME / SPREAD / HOLD / PUSH: stay close; fan out wide and fight from cover; stay put and defend
 *    from cover; go after the enemy.
 */
enum class Order(val label: String) {
    SILENT("SILENT"), LOUD("LOUD"), ON_ME("ON ME"), SPREAD("SPREAD"), HOLD("HOLD"), PUSH("PUSH");

    /** Whether this sets how the squad moves (the others set how it shoots). */
    val movement get() = this != SILENT && this != LOUD
}

/**
 * What each of your squad is for. SNIPER hangs back and sees far, with precise single shots; POINTMAN
 * moves fast and does the knife work; MEDIC patches people up faster and goes to them first; GUNNER
 * lays down fire with a machine gun. You bring a sniper rifle and the gunner takes the sniper's place.
 */
enum class SquadRole(val label: String) {
    SNIPER("SNIPER"), POINTMAN("POINT"), MEDIC("MEDIC"), GUNNER("GUNNER");

    /** The suppressed gun each role carries. */
    val gun: WeaponSpec get() = when (this) {
        SNIPER -> Arsenal.WRAITH_DMR.with(listOf(Attachment.SCOPE_8X, Attachment.SUPPRESSOR)).copy(spread = rad(0.6f))
        POINTMAN -> Arsenal.SPECTER_V.with(listOf(Attachment.SUPPRESSOR))
        MEDIC -> Arsenal.KESTREL_AR.with(listOf(Attachment.SUPPRESSOR))
        GUNNER -> Arsenal.BRUTE_249.with(listOf(Attachment.SUPPRESSOR))
    }

    companion object {
        /** The squad that comes with you: no second sniper if you're the sniper. */
        fun squadFor(primary: WeaponSpec): List<SquadRole> =
            if (primary.cls == WeaponClass.SNIPER) listOf(POINTMAN, MEDIC, GUNNER) else listOf(SNIPER, POINTMAN, MEDIC)
    }
}
