package com.breachline.game.core

/**
 * What earns (or costs) points in a mission. You're scored as a squad leader, not a gunman: getting
 * the job done, bringing everyone home, taking prisoners and staying unseen are worth far more than
 * kills, and some things cost you (killing a prisoner most of all). Playing loud isn't punished:
 * the alarm and being seen cost nothing; staying unseen just earns its own bonus.
 */
enum class Merit(val label: String, val points: Int, val group: MeritGroup) {
    // The mission.
    INTEL("Ledger downloaded", 1000, MeritGroup.MISSION),
    EXFIL("Extracted", 1000, MeritGroup.MISSION),
    RADIO("Radio cut", 300, MeritGroup.MISSION),
    LIGHTS("Power cut", 100, MeritGroup.MISSION),
    // Leading the squad.
    SQUAD_HOME("Squadmate brought home", 300, MeritGroup.LEADERSHIP),
    REVIVE("Squadmate revived by you", 250, MeritGroup.LEADERSHIP),
    SQUAD_REVIVE("Squadmate revived by the squad", 120, MeritGroup.LEADERSHIP),
    ORDER("Order given", 15, MeritGroup.LEADERSHIP),
    SQUAD_KILL("Squad kill on your call", 40, MeritGroup.LEADERSHIP),
    MARKED_KILL("Marked target taken down", 150, MeritGroup.LEADERSHIP),
    // How it was done.
    GHOST("Never spotted", 800, MeritGroup.TACTICS),
    CAPTURE("Hostile captured", 300, MeritGroup.TACTICS),
    TAKEDOWN("Silent takedown", 120, MeritGroup.TACTICS),
    BREACH("Breach", 60, MeritGroup.TACTICS),
    ENVIRONMENT("Fire or blast kill", 80, MeritGroup.TACTICS),
    HEADSHOT("Headshot", 30, MeritGroup.TACTICS),
    KILL("Hostile killed", 40, MeritGroup.TACTICS),
    // What it cost.
    PRISONER_KILLED("Killed a prisoner", -500, MeritGroup.PENALTY),
    SQUAD_KIA("Squadmate killed", -500, MeritGroup.PENALTY),
    SQUAD_DOWN("Squadmate down", -60, MeritGroup.PENALTY),
    YOU_DOWN("You went down", -150, MeritGroup.PENALTY),
    FRIENDLY_FIRE("Hurt your own squad", -150, MeritGroup.PENALTY),
    // Night Tide.
    HOSTAGE("Hostage rescued", 1000, MeritGroup.MISSION),
    HVT_CAPTURED("HVT captured alive", 800, MeritGroup.MISSION),
    HVT_KILLED("HVT killed", 200, MeritGroup.MISSION),
    CHARGE("Demolition charge set", 150, MeritGroup.MISSION),
    MANIFEST("Manifest downloaded", 300, MeritGroup.MISSION),
    SEARCHLIGHT("Searchlight out", 100, MeritGroup.TACTICS),
    HVT_ESCAPED("The HVT got away", -500, MeritGroup.PENALTY),
    // Whiteout.
    CONVOY_STOPPED("Convoy stopped", 500, MeritGroup.MISSION),
    TRIGGER("Trigger secured", 1000, MeritGroup.MISSION),
    HELD("Held until the helicopter", 400, MeritGroup.MISSION),
    AVALANCHE("Avalanche on the convoy", 250, MeritGroup.TACTICS),
    MINE("Mine laid", 60, MeritGroup.TACTICS),
    // Deep Well.
    KEYCARD("Keycard taken", 80, MeritGroup.TACTICS),
    SECURITY_ROOM("Security room taken", 300, MeritGroup.MISSION),
    CODE("Disarm code found", 150, MeritGroup.MISSION),
    WARHEAD_SAFE("Warhead disarmed", 1500, MeritGroup.MISSION),
    CLEAN_DISARM("No wrong panel", 500, MeritGroup.TACTICS),
    TRUCKS("Trucks disabled", 250, MeritGroup.TACTICS),
    SCIENTIST_KILLED("Killed an unarmed scientist", -400, MeritGroup.PENALTY),
    // The squad (kept last: checkpoints store merits by position).
    NO_ONE_LEFT("No one left behind", 500, MeritGroup.LEADERSHIP),
    CIVILIAN_KILLED("Killed a civilian", -600, MeritGroup.PENALTY),
}

enum class MeritGroup(val label: String) { MISSION("MISSION"), LEADERSHIP("LEADERSHIP"), TACTICS("TACTICS"), PENALTY("PENALTIES") }

/** The running score of a mission: how many of each merit, and a short list of recent ones to show. */
class Score {
    val counts = IntArray(Merit.values().size)
    /** Recent awards, newest last, for the little popups (merit, world time). */
    val recent = ArrayList<Pair<Merit, Float>>()

    val total get() = Merit.values().sumOf { counts[it.ordinal] * it.points }

    fun count(m: Merit) = counts[m.ordinal]

    fun add(m: Merit, time: Float) {
        // Orders count for something, but not for spamming them.
        if (m == Merit.ORDER && counts[m.ordinal] >= MAX_ORDERS) return
        counts[m.ordinal]++
        recent.add(m to time)
        if (recent.size > 6) recent.removeAt(0)
    }

    /** Puts saved counts back (from a checkpoint). */
    fun load(saved: List<Int>) {
        for (i in counts.indices) counts[i] = saved.getOrElse(i) { 0 }
    }

    companion object {
        /** Orders that score, per mission. */
        const val MAX_ORDERS = 10
        /** The score for each medal (stars) on a mission: one for finishing, then these. */
        const val SILVER = 2800
        const val GOLD = 4000
    }
}
