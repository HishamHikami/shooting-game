package com.breachline.game.core

/**
 * Love in the squad, for whoever it turns out to be. No couple is scripted (see [Base.rollSparks]): every
 * soldier has the same moments in their own voice ("love_<moment>" in voice/lines), none names the other one,
 * and the game puts one soldier's half next to their partner's. Man and woman only (the owner's rule).
 */
object Love {
    private fun name(r: Recruit) = r.callsign.lowercase()
    private val men get() = Roster.ALL.filter { !it.female }.map(::name)
    private val women get() = Roster.ALL.filter { it.female }.map(::name)

    /** [who]'s line for a love moment ("notice_open", "walk_close"...), said by them. */
    fun line(who: String, moment: String): TalkLine? =
        TalkLines.solo[who]?.get("love_$moment")?.firstOrNull()?.let { TalkLine(it.clip, it.words, it.subtitle, it.tag, who) }

    private fun scene(who: String, moment: String): SceneLine? = line(who, moment)?.let { SceneLine(who, it.words, it.subtitle, it.tag, it.clip) }

    /**
     * The Base's love scenes: every possible couple out for a walk (when they are one), and every soldier's
     * talk with Command about the one they like (when there's a spark and they're not together yet).
     */
    val SCENES: List<BaseScene> by lazy {
        val out = ArrayList<BaseScene>()
        for (m in men) for (f in women) {
            val k = SquadTalk.pairKey(m, f)
            // Whoever comes first alphabetically starts the walk.
            val (a, b) = k.split('+')
            val lines = listOfNotNull(scene(a, "walk_open"), scene(b, "walk_reply"), scene(a, "walk_close"))
            if (lines.size < 3) continue
            out += BaseScene("love_walk_$k", SceneKind.OVERHEAR, listOf(a, b), setOf(Place.RIVER, Place.ROOF),
                setOf(TimeOfDay.EVENING, TimeOfDay.NIGHT), listOf(Need(Need.Kind.COUPLE, k)), lines, emptyList(), emptyList())
        }
        for (r in Roster.ALL) {
            val who = name(r)
            val crush = scene(who, "crush") ?: continue
            val go = scene(who, "crush_go") ?: continue
            val wait = scene(who, "crush_wait") ?: continue
            val ask = scene("command", if (r.female) "crush_him" else "crush_her") ?: continue
            val easy = scene("command", "crush_wait") ?: continue
            out += BaseScene("love_crush_$who", SceneKind.TALK, listOf(who), emptySet(), emptySet(),
                listOf(Need(Need.Kind.TRUST, who, 3), Need(Need.Kind.SPARKED, who)), listOf(crush),
                listOf(
                    SceneChoice(ask, listOf(Effect(Effect.Kind.SPARK_BOND, who, 2), Effect(Effect.Kind.TRUST, who, 1)), listOf(go)),
                    SceneChoice(easy, listOf(Effect(Effect.Kind.TRUST, who, 1)), listOf(wait)),
                ), emptyList())
        }
        out
    }

    /** [who]'s partner in the squad this career, if any. */
    fun partnerOf(couples: Set<String>, who: String): String? =
        couples.firstOrNull { who in it.split('+') }?.split('+')?.firstOrNull { it != who }

    /**
     * A love exchange for a mission, between two of [here] (callsigns) with a spark: the first look, asking
     * them out once they've been through a little, or the two of them together once they're a couple; or a
     * third teasing a couple. Null if there's none to have (or it's been had, per [used]).
     */
    fun exchange(here: Set<String>, sparks: Set<String>, couples: Set<String>, step: (String, String) -> Int,
                 used: Set<String>, rnd: kotlin.random.Random): Talk? {
        val options = ArrayList<Talk>()
        for (k in sparks) {
            val (a, b) = k.split('+')
            if (a !in here || b !in here) continue
            val couple = k in couples
            val moment = when { couple -> "together"; step(a, b) == 0 -> "notice"; else -> "ask" }
            val id = "love_${moment}_$k"
            if (id !in used) {
                val (x, y) = if (rnd.nextBoolean()) a to b else b to a
                val o = line(x, "${moment}_open"); val r = line(y, "${moment}_reply")
                if (o != null && r != null) options += Talk(id, TalkKind.STORY, "", 0, null, listOf(o, r), spark = k)
            }
            if (couple && "love_tease_$k" !in used) {
                val third = here.filter { it != a && it != b }.randomOrNull(rnd) ?: continue
                val t = line(third, "tease"); val back = line(if (rnd.nextBoolean()) a else b, "teased")
                if (t != null && back != null) options += Talk("love_tease_$k", TalkKind.STORY, "", 0, null, listOf(t, back), spark = k)
            }
        }
        return options.randomOrNull(rnd)
    }
}
