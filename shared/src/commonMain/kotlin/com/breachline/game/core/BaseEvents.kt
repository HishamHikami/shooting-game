package com.breachline.game.core

import kotlin.random.Random

/**
 * One of the Base's headline events (voice/base/events.txt): one for each visit home, chosen from how the
 * last operation went ([trigger]). It's going on as you arrive ([notice] at the top of the screen); walking
 * up to it ([BaseEvents.spotOf]) starts it, and Command's answer changes trust, bonds and the next operation.
 */
class BaseEvent(
    val id: String,
    val trigger: Trigger,
    /** Comes up at most once a chapter. (Every event does; this is the sheet's note for the ones with no cause.) */
    val oncePerChapter: Boolean,
    val arriving: String,
    val scene: BaseScene,
    /** The memorial when it's Knox who fell: Bishop's ask, then his answer to each of the three replies. */
    val knoxFell: List<SceneLine>? = null,
) {
    enum class Trigger { ANY, LOST, LOST_OR_CLOSE, WON, FALLEN, CAPTURED }

    val notice get() = arriving.replaceFirstChar { it.uppercase() }
}

/**
 * Something a soldier asks of Command ("!" over their head): the [ask] (the first reply says yes, the second
 * no), an [errand] round the Base if it's yes, and [done] when it's done ([missed] if it went wrong).
 */
class BaseRequest(val id: String, val giver: String, val errand: String, val ask: BaseScene, val done: BaseScene, val missed: BaseScene? = null) {
    /** Who has to be alive and at the Base for it (Echo's needs Rook too). */
    val who: List<String> get() = (listOf(giver) + done.who).distinct()
}

/** Where a request stands this visit. */
enum class ReqState { OFFERED, ACCEPTED, READY, DONE, DECLINED }

object BaseEvents {
    val EVENTS get() = EventLines.EVENTS
    val REQUESTS get() = EventLines.REQUESTS

    /** Things to do in each part of the day (a talk, a game of pool, the event, a request, the range). */
    const val ACTIONS_PER_TIME = 3
    /** Requests each visit (when there are enough people about). */
    const val MIN_REQUESTS = 2
    const val MAX_REQUESTS = 3

    fun event(id: String) = EVENTS.firstOrNull { it.id == id }
    fun request(id: String) = REQUESTS.firstOrNull { it.id == id }

    /** The helipad, at the far end of the wall walk (and where the wall walk turns round). */
    const val HELIPAD_X = 83.5f
    const val HELIPAD_Y = 71.5f
    /** Just inside the gate. */
    const val GATE_IN_X = 87.5f
    const val GATE_IN_Y = 39.5f
    const val FLAG_X = 70.5f
    const val FLAG_Y = 29f

    /** Where [e] happens: a spot and how close you have to be. */
    fun spotOf(e: BaseEvent): Triple<Float, Float, Float> = when (e.id) {
        "event_memorial" -> Triple(FLAG_X, FLAG_Y, 4.5f)
        "event_the_kid" -> Triple(GATE_IN_X - 1f, GATE_IN_Y, 4f)
        "event_supply_drop" -> Triple(58.5f, 58f, 5f)
        else -> (e.scene.places.firstOrNull() ?: Place.MESS).let { p -> BaseLevel.area(p).let { Triple(it.cx, it.cy, 0f) } }
    }

    /** The place an event is in (null: out in the yard, by a spot). */
    fun placeOf(e: BaseEvent): Place? = when (e.id) {
        "event_memorial", "event_the_kid" -> null
        else -> e.scene.places.firstOrNull() ?: Place.MESS
    }

    /** Everyone with a line in [e] (the ones who have to be there, then the ones who join in if they're about). */
    fun speakers(e: BaseEvent, st: BaseState, standing: Collection<String>): List<String> =
        sceneOf(e, st, standing).allLines().map { it.who }.filter { it != Base.COMMAND && it in standing }.distinct()

    /**
     * The scene as it plays this time: the memorial for Knox has Bishop in his place, and the lines after the
     * replies leave out anyone who's gone.
     */
    fun sceneOf(e: BaseEvent, st: BaseState, standing: Collection<String>): BaseScene {
        val s = e.scene
        val after = s.after.filter { it.who == Base.COMMAND || it.who in standing }
        val alt = e.knoxFell
        if (alt != null && alt.size >= 1 + s.choices.size && st.lastFallen == "knox") {
            return BaseScene(s.id, SceneKind.EVENT, listOf("bishop"), s.places, s.times, s.needs, listOf(alt[0]),
                s.choices.mapIndexed { i, c -> SceneChoice(c.line, c.effects.filter { it.who != "knox" }, listOf(alt[i + 1])) }, after)
        }
        return BaseScene(s.id, SceneKind.EVENT, s.who, s.places, s.times, s.needs, s.before, s.choices, after)
    }

    /** Does [e] fit how the last operation went? */
    fun fits(e: BaseEvent, st: BaseState): Boolean = when (e.trigger) {
        BaseEvent.Trigger.ANY -> true
        BaseEvent.Trigger.LOST -> st.lastOp == "lost"
        BaseEvent.Trigger.LOST_OR_CLOSE -> st.lastOp == "lost" || st.lastOp == "close"
        BaseEvent.Trigger.WON -> st.lastOp == "won" || st.lastOp == "close"
        BaseEvent.Trigger.FALLEN -> st.lastFallen.isNotEmpty()
        BaseEvent.Trigger.CAPTURED -> st.captured
    }

    /** Could [e] come up this visit: it fits, it hasn't this chapter, and everyone it needs is alive and at the Base. */
    fun possible(e: BaseEvent, st: BaseState, chapter: Int, present: Collection<String>): Boolean =
        fits(e, st) && st.played[e.id] != chapter && sceneOf(e, st, present).who.all { it in present }

    /**
     * A new visit: the headline event (what just happened comes first: someone fell, a prisoner, then how it
     * went, then whatever else), and two or three requests from whoever's about. [present] are those at the
     * Base (alive, not away).
     */
    fun plan(st: BaseState, chapter: Int, present: Collection<String>, rnd: Random) {
        st.event = ""
        st.eventDone = false
        st.requests.clear()
        val ok = EVENTS.filter { possible(it, st, chapter, present) }
        val tiers = listOf(
            ok.filter { it.trigger == BaseEvent.Trigger.FALLEN },
            ok.filter { it.trigger == BaseEvent.Trigger.CAPTURED },
            ok.filter { it.trigger == BaseEvent.Trigger.LOST || it.trigger == BaseEvent.Trigger.LOST_OR_CLOSE || it.trigger == BaseEvent.Trigger.WON },
            ok.filter { it.trigger == BaseEvent.Trigger.ANY },
        )
        tiers.firstOrNull { it.isNotEmpty() }?.let { st.event = it[rnd.nextInt(it.size)].id }
        val givers = HashSet<String>()
        val reqs = REQUESTS.filter { r -> r.who.all { it in present } && st.played[r.id] != chapter }.shuffled(rnd)
        val n = MIN_REQUESTS + rnd.nextInt(MAX_REQUESTS - MIN_REQUESTS + 1)
        for (r in reqs) {
            if (st.requests.size >= n) break
            if (!givers.add(r.giver)) continue
            st.requests[r.id] = ReqState.OFFERED
        }
    }

    /** The headline event this visit, if it hasn't played. */
    fun pending(st: BaseState): BaseEvent? = if (st.eventDone) null else event(st.event)

    /** Is it the right time of day for [e]? */
    fun inTime(e: BaseEvent, t: TimeOfDay) = e.scene.times.isEmpty() || t in e.scene.times

    /** [who]'s request waiting for an answer now ("!" over their head): it's the right time of day for it. */
    fun offered(st: BaseState, who: String): BaseRequest? = st.requests.entries.firstOrNull { (id, s) ->
        s == ReqState.OFFERED && request(id)?.let { it.giver == who && (it.ask.times.isEmpty() || st.time in it.ask.times) } == true
    }?.let { request(it.key) }

    /** [who]'s errand done and waiting for them to hear it. */
    fun ready(st: BaseState, who: String): BaseRequest? = st.requests.entries.firstOrNull { (id, s) ->
        s == ReqState.READY && request(id)?.giver == who
    }?.let { request(it.key) }

    /** The errands on (said yes to, not done yet). */
    fun errands(st: BaseState): List<BaseRequest> = st.requests.entries.filter { it.value == ReqState.ACCEPTED }.mapNotNull { request(it.key) }

    /** Something done in this part of the day: after [ACTIONS_PER_TIME], the next part (night stays night). Returns true if the time changed. */
    fun act(st: BaseState): Boolean {
        st.beats++
        if (st.beats < ACTIONS_PER_TIME) return false
        if (st.time == TimeOfDay.NIGHT) { st.beats = ACTIONS_PER_TIME; return false }
        st.beats = 0
        st.time = TimeOfDay.entries[st.time.ordinal + 1]
        return true
    }

    /** Night's used up: lights out, the next operation's waiting. */
    fun dayOver(st: BaseState) = st.time == TimeOfDay.NIGHT && st.beats >= ACTIONS_PER_TIME

    /** Vega's challenge: the most head hits on the 40 m target in any ten shots in a row on the range. */
    fun bestOfTen(hits: List<RangeHit>, shots: Int): Int {
        val idx = RangeLevel.DISTANCES.indexOf(40)
        val heads = hits.filter { it.target == idx && it.zone == HitZone.HEAD && it.shot > 0 }.map { it.shot }.toSet()
        if (heads.isEmpty()) return 0
        var best = 0
        for (s in 1..max(1, shots - 9)) best = maxOf(best, heads.count { it in s until s + 10 })
        return best
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b

    /** What the next operation carries from the Base, in words (the ops table and the briefing). */
    fun carried(st: BaseState): List<String> {
        val out = ArrayList<String>()
        if ((st.next["squad"] ?: 0) > 0) out += "The squad's steady."
        for ((k, v) in st.next) if (k != "squad") out += "${k.uppercase()} " + (if (v > 0) "is steady." else "is shaken.")
        for (e in st.edge) out += "${e.uppercase()} has an edge: the first shot of each fight is steadier."
        for (g in st.grudges) out += g.split('+').joinToString(" and ") { it.uppercase() } + " won't cover each other."
        if (st.intel) out += "Intel: one guard's marked on the map."
        return out
    }
}
