package com.breachline.game.core

/**
 * The languages in the game: what each enemy voice speaks, what the squad speaks, and which enemy voices
 * a mission's guards have (so a desert compound sounds like one, not like an airport).
 */
object Tongues {
    enum class Lang(val label: String) {
        EN("English"), AR("Arabic"), RU("Russian"), ES("Spanish"), HI("Hindi"), PT("Portuguese"), FR("French"),
        PIDGIN("Nigerian Pidgin"), JA("Japanese"), PL("Polish"), SV("Swedish"), TL("Tagalog"),
    }

    /** What each enemy voice (voice/lines/e*.txt) speaks. */
    val ENEMY: Map<String, Lang> = mapOf(
        "e01-us-gravel" to Lang.EN, "e02-us-brooklyn" to Lang.EN, "e03-uk-gravel" to Lang.EN, "e04-scot" to Lang.EN,
        "e05-aus" to Lang.EN, "e06-za" to Lang.EN, "e07-iraq" to Lang.AR, "e08-russia" to Lang.RU,
        "e09-spain" to Lang.ES, "e10-india" to Lang.HI, "e11-brazil" to Lang.PT, "e12-fr-woman" to Lang.FR,
        "e13-us-woman" to Lang.EN,
    )

    /** What each squadmate speaks besides English (by callsign): well enough to tell you what a guard said. */
    val SQUAD: Map<String, Set<Lang>> = mapOf(
        "KNOX" to setOf(Lang.PIDGIN), "VEGA" to setOf(Lang.ES), "ROOK" to setOf(Lang.PL), "NOVA" to setOf(Lang.JA),
        "HAWK" to setOf(Lang.HI), "SABLE" to setOf(Lang.FR), "DRAKE" to emptySet(), "WREN" to setOf(Lang.SV),
        "BISHOP" to setOf(Lang.ES), "ECHO" to setOf(Lang.AR),
        "FLINT" to setOf(Lang.AR), "JUNO" to setOf(Lang.TL),
    )

    fun speaks(callsign: String, lang: Lang) = lang == Lang.EN || lang in SQUAD[callsign.uppercase()].orEmpty()

    /**
     * The enemy voices on a mission: each guard is dealt one of [men] (or [women]) and keeps it all
     * mission. A voice listed more than once turns up that much more often.
     */
    class Mix(val men: List<String>, val women: List<String>) {
        /** How much of the mission's men speak each language, 0..1. */
        val share: Map<Lang, Float> get() = men.groupingBy { ENEMY[it] ?: Lang.EN }.eachCount().mapValues { it.value / men.size.toFloat() }
    }

    /** Every voice, evenly (missions without a setting of their own: the range, tests). */
    val ANY = Mix(ENEMY.keys.filter { !it.contains("woman") }, listOf("e12-fr-woman", "e13-us-woman"))

    /** The desert compound: mostly local Arabic-speaking fighters, with a few hired English-speaking hands. */
    val DESERT = Mix(List(6) { "e07-iraq" } + listOf("e01-us-gravel", "e03-uk-gravel", "e06-za"), listOf("e13-us-woman"))

    /** Port Harrow and the broker's freighter: a dockside crew from everywhere, mostly English-speaking. */
    val HARBOUR = Mix(listOf("e03-uk-gravel", "e03-uk-gravel", "e04-scot", "e04-scot", "e02-us-brooklyn", "e05-aus",
        "e11-brazil", "e10-india", "e08-russia"), listOf("e12-fr-woman", "e13-us-woman"))
    val SHIP = Mix(listOf("e11-brazil", "e11-brazil", "e10-india", "e10-india", "e03-uk-gravel", "e04-scot", "e08-russia", "e05-aus"),
        listOf("e12-fr-woman"))

    /** The lieutenant's villa in the hills: the broker's own people, mostly Spanish-speaking. */
    val VILLA = Mix(listOf("e09-spain", "e09-spain", "e09-spain", "e09-spain", "e11-brazil", "e03-uk-gravel", "e02-us-brooklyn"),
        listOf("e12-fr-woman"))

    /** Kerem Pass, the town below it and the ridge: mostly Russian-speaking, with a few hired hands. */
    val MOUNTAIN = Mix(List(5) { "e08-russia" } + listOf("e06-za", "e01-us-gravel"), listOf("e13-us-woman"))

    /** Site 9 under Vorsk Ridge: the men who were meant to scrap it, Russian-speaking. */
    val SILO = Mix(List(6) { "e08-russia" } + listOf("e03-uk-gravel"), listOf("e13-us-woman"))

    /** The Varna railway yard at dawn. */
    val RAILWAY = Mix(listOf("e08-russia", "e08-russia", "e08-russia", "e06-za", "e03-uk-gravel"), listOf("e12-fr-woman"))
}
