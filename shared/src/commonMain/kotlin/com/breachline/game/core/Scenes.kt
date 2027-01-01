package com.breachline.game.core

/**
 * The Base's conversations. Two kinds: OVERHEAR plays when you walk into a place where everyone in it is
 * there (the squad talking among themselves); TALK is a one-on-one when you go up to someone, with
 * Command's replies to choose from. Command speaks every reply (the player is Command, and Command
 * talks). The words are on the sheets in voice/base, generated into [BaseLines] by voice/tools/base_kt.py.
 */
enum class SceneKind { OVERHEAR, TALK, IDLE, EVENT, REQUEST }

/** A line said in a scene: [who] is a callsign in lower case, or "command" (you). */
class SceneLine(val who: String, val words: String, val subtitle: String, val tag: String, val clip: String)

/** What a choice changes. */
class Effect(val kind: Kind, val who: String, val n: Int = 0) {
    enum class Kind { TRUST, ROMANCE, SECRET, BOND, FADE, SPARK_BOND, MOOD, NEXT, GRUDGE, INTEL, EDGE }
}

/** What a scene needs before it can play. */
class Need(val kind: Kind, val who: String = "", val n: Int = 0) {
    enum class Kind { TRUST, TRUST_BELOW, BOND, SEEN, MOOD, FALLEN, ROMANCE, ROMANCE_BELOW, OUTCOME, SECRET, SINGLE, SPARK, COUPLE, SPARKED }
}

/** One of Command's replies: what you say, what it changes, and what comes back. */
class SceneChoice(val line: SceneLine, val effects: List<Effect>, val reply: List<SceneLine>)

class BaseScene(
    val id: String,
    val kind: SceneKind,
    /** Who's in it (callsigns, lower case). A TALK scene is with the first. */
    val who: List<String>,
    /** Where and when it can happen (empty: anywhere, any time). */
    val places: Set<Place>,
    val times: Set<TimeOfDay>,
    val needs: List<Need>,
    val before: List<SceneLine>,
    val choices: List<SceneChoice>,
    val after: List<SceneLine>,
    /** Whoever it's with comes looking for you when it's ready. */
    val seeks: Boolean = false,
) {
    /** Every line, every branch (for the voice sheets and the tests). */
    fun allLines(): List<SceneLine> = before + choices.flatMap { listOf(it.line) + it.reply } + after
}

object Scenes {
    val ALL: List<BaseScene> by lazy { BaseLines.SCENES + Love.SCENES }

    /** Can [s] play now? [outcomes] is the saved story (mission to a bit per [HvtState]). */
    fun ready(s: BaseScene, st: BaseState, bonds: Map<String, Int>, outcomes: Map<Int, Int>, standing: Collection<String>): Boolean {
        if (s.kind != SceneKind.IDLE && s.id in st.seen) return false
        if (s.who.any { it !in standing }) return false
        if (s.times.isNotEmpty() && st.time !in s.times) return false
        return s.needs.all { n ->
            when (n.kind) {
                Need.Kind.TRUST -> st.trustOf(n.who) >= n.n
                Need.Kind.TRUST_BELOW -> st.trustOf(n.who) < n.n
                Need.Kind.BOND -> {
                    val (a, b) = n.who.split('+')
                    (bonds[SquadTalk.pairKey(a, b)] ?: 0) >= n.n
                }
                Need.Kind.SEEN -> n.who in st.seen
                Need.Kind.MOOD -> st.mood.name.equals(n.who, ignoreCase = true)
                Need.Kind.FALLEN -> st.lastFallen.isNotEmpty() && (n.who.isEmpty() || n.who == st.lastFallen)
                Need.Kind.ROMANCE -> Base.canRomance(n.who, st) && st.romanceOf(n.who) >= n.n
                Need.Kind.ROMANCE_BELOW -> Base.canRomance(n.who, st) && st.romanceOf(n.who) < n.n
                Need.Kind.OUTCOME -> (outcomes[n.n] ?: 0) and (1 shl (HvtState.entries.firstOrNull { it.name.equals(n.who, true) }?.ordinal ?: 31)) != 0
                Need.Kind.SECRET -> n.who in st.secrets
                // Free to start something: not with anyone else.
                Need.Kind.SINGLE -> st.partner().let { it == null || it == n.who }
                // This career's chemistry (who could fall for whom), and the couples it has made.
                Need.Kind.SPARK -> n.who.split('+').let { (a, b) -> SquadTalk.pairKey(a, b) in st.sparks }
                Need.Kind.COUPLE -> n.who.split('+').let { (a, b) -> SquadTalk.pairKey(a, b) in st.couples }
                // Someone with a spark for someone, and not with anyone yet (in the squad or with Command).
                Need.Kind.SPARKED -> st.sparks.any { n.who in it.split('+') } && !Base.inCouple(st, n.who) && st.romanceOf(n.who) < 1
            }
        }
    }

    /** What plays when you walk into [place]: the first scene whose people are all there. */
    fun overheard(place: Place, here: List<String>, st: BaseState, bonds: Map<String, Int>, outcomes: Map<Int, Int>, standing: Collection<String>) =
        ALL.firstOrNull { s ->
            s.kind == SceneKind.OVERHEAR && (s.places.isEmpty() || place in s.places) && s.who.all { it in here } && ready(s, st, bonds, outcomes, standing)
        }

    /** What [who] says when you go up to them: a conversation waiting, or something small. */
    fun talkWith(who: String, place: Place, st: BaseState, bonds: Map<String, Int>, outcomes: Map<Int, Int>, standing: Collection<String>, pick: Int): BaseScene? {
        ALL.firstOrNull { s -> s.kind == SceneKind.TALK && s.who.first() == who && (s.places.isEmpty() || place in s.places) && ready(s, st, bonds, outcomes, standing) }
            ?.let { return it }
        val idle = ALL.filter { it.kind == SceneKind.IDLE && it.who.first() == who && ready(it, st, bonds, outcomes, standing) }
        return if (idle.isEmpty()) null else idle[pick.mod(idle.size)]
    }

    /** Someone with a conversation ready that sends them looking for you. */
    fun seeker(st: BaseState, bonds: Map<String, Int>, outcomes: Map<Int, Int>, standing: Collection<String>): String? =
        ALL.firstOrNull { it.kind == SceneKind.TALK && it.seeks && ready(it.copyAnywhere(), st, bonds, outcomes, standing) }?.who?.first()

    private fun BaseScene.copyAnywhere() = BaseScene(id, kind, who, emptySet(), emptySet(), needs, before, choices, after, seeks)

    /**
     * A scene is over: it won't play again (small talk can), and a word with someone builds a point of
     * trust, once a visit.
     */
    fun finish(s: BaseScene, st: BaseState) {
        if (s.kind == SceneKind.EVENT || s.kind == SceneKind.REQUEST) return
        if (s.kind != SceneKind.IDLE) st.seen.add(s.id)
        if (s.kind != SceneKind.OVERHEAR) {
            val who = s.who.first()
            if (st.today.add(who)) st.trust[who] = st.trustOf(who) + 1
        }
    }

    /** Applies what a choice changes. */
    fun apply(effects: List<Effect>, st: BaseState, bonds: MutableMap<String, Int>) {
        for (e in effects) when (e.kind) {
            Effect.Kind.TRUST -> st.trust[e.who] = st.trustOf(e.who) + e.n
            Effect.Kind.ROMANCE -> if (Base.canRomance(e.who, st)) {
                val now = st.romanceOf(e.who) + e.n
                st.romance[e.who] = now.coerceIn(-1, 2)
                // Together with one means not with anyone else.
                if (now >= 2) for (k in st.romance.keys.toList()) if (k != e.who && st.romance[k]!! > 0) st.romance[k] = 0
            }
            Effect.Kind.SECRET -> st.secrets.add(e.who)
            Effect.Kind.BOND -> {
                val (a, b) = e.who.split('+')
                val k = SquadTalk.pairKey(a, b)
                bonds[k] = (bonds[k] ?: 0) + e.n
                // Making up settles a grudge.
                if (e.n > 0) st.grudges.remove(k)
            }
            Effect.Kind.FADE -> {}
            // The squad's mood: a lift (or a knock) for the whole Base.
            Effect.Kind.MOOD -> st.mood = if (e.n > 0) when (st.mood) {
                BaseMood.LOST -> BaseMood.ROUGH; BaseMood.ROUGH, BaseMood.NONE -> BaseMood.GOOD; else -> st.mood
            } else when (st.mood) {
                BaseMood.GOOD -> BaseMood.NONE; BaseMood.NONE -> BaseMood.ROUGH; else -> st.mood
            }
            // Carried into the next operation (see [BaseEvents.carried] and World.fromBase).
            Effect.Kind.NEXT -> st.next[e.who] = e.n
            Effect.Kind.GRUDGE -> e.who.split('+').let { (a, b) -> st.grudges.add(SquadTalk.pairKey(a, b)) }
            Effect.Kind.INTEL -> st.intel = true
            Effect.Kind.EDGE -> st.edge.add(e.who)
            // A push towards the one they like: whoever [who] has a spark with (this career).
            Effect.Kind.SPARK_BOND -> for (k in st.sparks) if (e.who in k.split('+') && k !in st.couples) bonds[k] = (bonds[k] ?: 0) + e.n
        }
    }
}

/**
 * A scene being played: the lines before the choice, then Command's replies to pick from (if any), then
 * the reply and the lines after. [next] moves on; [choose] picks a reply.
 */
class Conversation(val scene: BaseScene) {
    private var queue = ArrayDeque(scene.before)
    var line: SceneLine? = queue.removeFirstOrNull()
        private set
    /** True while the replies are up and nothing else plays. */
    var choosing = false
        private set
    private var chosen = false
    /** The reply picked (-1: none yet, or none to pick). */
    var picked = -1
        private set
    val done get() = line == null && !choosing

    init { if (line == null) settle() }

    fun next() {
        if (choosing) return
        line = queue.removeFirstOrNull()
        if (line == null) settle()
    }

    private fun settle() {
        if (!chosen && scene.choices.isNotEmpty()) { choosing = true; return }
        if (queue.isEmpty() && !chosen) { chosen = true; queue = ArrayDeque(scene.after); line = queue.removeFirstOrNull() }
    }

    /** Picks Command's reply [i]: says it, applies it, and plays what comes back. */
    fun choose(i: Int, st: BaseState, bonds: MutableMap<String, Int>) {
        if (!choosing) return
        val c = scene.choices[i]
        choosing = false
        chosen = true
        picked = i
        Scenes.apply(c.effects, st, bonds)
        queue = ArrayDeque(listOf(c.line) + c.reply + scene.after)
        line = queue.removeFirstOrNull()
    }
}
