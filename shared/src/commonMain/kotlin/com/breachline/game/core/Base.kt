package com.breachline.game.core

import kotlin.random.Random

/**
 * The Base: where the squad lives between operations, and where you (Command) get to know them. All ten
 * soldiers still standing are here, moving between the places on their own: friends go together, rivals
 * end up in the ring, the last mission sets the mood, and some go into town. Operations start from the
 * ops room.
 */
enum class TimeOfDay(val label: String) { DAY("DAY"), EVENING("EVENING"), NIGHT("NIGHT") }

enum class Place(val label: String, val blurb: String, val town: Boolean, vararg val open: TimeOfDay) {
    OPS("OPS ROOM", "The radio, the map table and your desk. Operations start here.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    BARRACKS("BARRACKS", "Bunks, lockers, photos taped inside the doors.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    MESS("MESS HALL", "Long tables, bad coffee, the card game that never ends.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    GYM("GYM", "Weights, a sparring ring, the smell of old canvas.", false, TimeOfDay.DAY, TimeOfDay.NIGHT),
    RANGE("RANGE", "Paper targets and empty brass.", false, TimeOfDay.DAY),
    GARAGE("GARAGE", "Trucks, tools, and whatever Drake is building.", false, TimeOfDay.DAY, TimeOfDay.EVENING),
    MEDBAY("MED BAY", "Clean, bright, and too quiet.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    ROOF("ROOFTOP", "The water tank, two plastic chairs, the whole sky.", false, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    BAR("THE BAR", "In town. Cheap beer, loud music, a pool table.", true, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    MARKET("MARKET", "In town. Stalls, spices, a café with a phone line home.", true, TimeOfDay.DAY),
    RIVER("RIVERBANK", "In town. Where people go to walk, or not to be found.", true, TimeOfDay.EVENING),
    /** Command's own room: the bed, the wardrobe, the desk. Nobody comes in but the one he's with. */
    QUARTERS("YOUR QUARTERS", "Your room: the bed, the wardrobe, the desk, a shower that works on a good day.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT),
    ARMORY("ARMORY", "Racks of rifles, the bench where they're cleaned, the smell of gun oil.", false, TimeOfDay.DAY, TimeOfDay.EVENING),
    /** The keep at the back of the compound: a room of their own for each of the ten (see [BaseLevel.rooms]). */
    KEEP("THE FORTRESS", "Thick walls, a door that shuts, a room of their own and the things they brought from home.", false, TimeOfDay.DAY, TimeOfDay.EVENING, TimeOfDay.NIGHT);

    fun openAt(t: TimeOfDay) = t in open
}

/** How the last operation went, which sets the mood at the Base. */
enum class BaseMood { NONE, GOOD, ROUGH, LOST, GRIEF }

/**
 * What the Base remembers, saved with the career: Command's trust with each soldier (by callsign, lower
 * case), romance with Command (by callsign: 0 none, 1 something there, 2 together, -1 over), the scenes
 * already played, the secrets told to you, how many visits, the mood from the last operation, and the
 * time of day.
 */
class BaseState(
    val trust: HashMap<String, Int> = HashMap(),
    val romance: HashMap<String, Int> = HashMap(),
    val seen: HashSet<String> = HashSet(),
    val secrets: HashSet<String> = HashSet(),
    var visits: Int = 0,
    var mood: BaseMood = BaseMood.NONE,
    /** Who fell on the last operation (callsign), for the grief scenes; empty if no one. */
    var lastFallen: String = "",
    var time: TimeOfDay = TimeOfDay.DAY,
    /** Moves made since the time of day last changed. */
    var beats: Int = 0,
    /** Who you've passed the time with this visit (a word with someone builds a little trust, once a visit). */
    val today: HashSet<String> = HashSet(),
    /**
     * This career's chemistry: the pairs (a man and a woman of the squad, [SquadTalk.pairKey]) who could fall
     * for each other. Rolled when the career starts, different every time: nothing about who loves whom is
     * scripted. A pair with a spark becomes a couple once they've been through enough together ([couples]).
     */
    val sparks: HashSet<String> = Base.rollSparks(),
    /** The couples so far this career (pair keys). */
    val couples: HashSet<String> = HashSet(),
    /** What Command wears round the Base (see [Base.OUTFITS]): picked at the wardrobe in his quarters. */
    var outfit: Int = 0,
    /** Pool at the bar against each of them: Command's wins and losses (by callsign). */
    val poolWon: HashMap<String, Int> = HashMap(),
    val poolLost: HashMap<String, Int> = HashMap(),
    /** Bets lost on operations and not yet settled at the pool table: "loser>winner:kind" (winner may be "command"). */
    val owed: ArrayList<String> = ArrayList(),
    /** Bets won, by pair: "winner>loser" to how many times (the chalkboard in the bar). */
    val betTally: HashMap<String, Int> = HashMap(),
    /** How the last operation went: "won", "close" (won, someone badly hurt), "lost", or "" (none yet). */
    var lastOp: String = "",
    /** The last operation took a target alive (the prisoner). */
    var captured: Boolean = false,
    /** Events and requests played, to the chapter they played in (each comes up at most once a chapter). */
    val played: HashMap<String, Int> = HashMap(),
    /** This visit's headline event ([BaseEvents]), and whether it's played. */
    var event: String = "",
    var eventDone: Boolean = false,
    /** This visit's requests and where each stands. */
    val requests: LinkedHashMap<String, ReqState> = LinkedHashMap(),
    /** How far along each errand is (steps, or Vega's score). */
    val steps: HashMap<String, Int> = HashMap(),
    /** What the next operation carries from the Base: steady (+1) or shaken (-1), by callsign or "squad". */
    val next: HashMap<String, Int> = HashMap(),
    /** Pairs who won't cover each other on the next operation (until settled). */
    val grudges: HashSet<String> = HashSet(),
    /** The next operation starts with one guard marked on the map. */
    var intel: Boolean = false,
    /** Soldiers whose first shot of each fight is steadier on the next operation. */
    val edge: HashSet<String> = HashSet(),
) {
    fun trustOf(who: String) = trust[who] ?: 0
    fun trustStep(who: String) = trustStepFor(trustOf(who))
    fun romanceOf(who: String) = romance[who] ?: 0

    /** A soldier Command can be with: at most one at a time. */
    fun partner(): String? = romance.entries.firstOrNull { it.value >= 2 }?.key

    fun encode(): String = listOf(
        trust.entries.joinToString(";") { "${it.key}:${it.value}" },
        romance.entries.joinToString(";") { "${it.key}:${it.value}" },
        seen.joinToString(";"),
        secrets.joinToString(";"),
        visits.toString(), mood.name, lastFallen, time.name, beats.toString(),
        today.joinToString(";"),
        sparks.joinToString(";"), couples.joinToString(";"), outfit.toString(),
        (poolWon.keys + poolLost.keys).toSet().joinToString(";") { "$it:${poolWon[it] ?: 0}:${poolLost[it] ?: 0}" },
        owed.joinToString(";"),
        betTally.entries.joinToString(";") { "${it.key}:${it.value}" },
        lastOp, if (captured) "1" else "0",
        played.entries.joinToString(";") { "${it.key}:${it.value}" },
        event, if (eventDone) "1" else "0",
        requests.entries.joinToString(";") { "${it.key}:${it.value.name}" },
        steps.entries.joinToString(";") { "${it.key}:${it.value}" },
        next.entries.joinToString(";") { "${it.key}:${it.value}" },
        grudges.joinToString(";"), if (intel) "1" else "0", edge.joinToString(";"),
    ).joinToString("|")

    /** Who owes whom a game of pool (see [owed]). */
    fun owedGames(): List<Triple<String, String, String>> = owed.mapNotNull { o ->
        val (pair, kind) = o.split(':').let { (it.getOrNull(0) ?: return@mapNotNull null) to (it.getOrNull(1) ?: "") }
        val (loser, winner) = pair.split('>').let { (it.getOrNull(0) ?: return@mapNotNull null) to (it.getOrNull(1) ?: return@mapNotNull null) }
        Triple(loser, winner, kind)
    }

    /** A new visit to the Base: nobody's been talked to yet. */
    fun newVisit() { visits++; today.clear() }

    companion object {
        /** Trust points to steps: 0 strangers, 1 at 3 points, 2 at 7 (the same steps as the pairs' bonds). */
        fun trustStepFor(points: Int) = when { points >= 7 -> 2; points >= 3 -> 1; else -> 0 }

        fun decode(s: String): BaseState {
            val st = BaseState()
            if (s.isBlank()) return st
            val f = s.split('|')
            fun map(i: Int, into: HashMap<String, Int>) = f.getOrNull(i)?.split(';')?.filter { ':' in it }?.forEach {
                val (k, v) = it.split(':'); v.toIntOrNull()?.let { n -> into[k] = n }
            }
            map(0, st.trust); map(1, st.romance)
            f.getOrNull(2)?.split(';')?.filter { it.isNotEmpty() }?.forEach { st.seen.add(it) }
            f.getOrNull(3)?.split(';')?.filter { it.isNotEmpty() }?.forEach { st.secrets.add(it) }
            st.visits = f.getOrNull(4)?.toIntOrNull() ?: 0
            st.mood = BaseMood.entries.firstOrNull { it.name == f.getOrNull(5) } ?: BaseMood.NONE
            st.lastFallen = f.getOrNull(6) ?: ""
            st.time = TimeOfDay.entries.firstOrNull { it.name == f.getOrNull(7) } ?: TimeOfDay.DAY
            st.beats = f.getOrNull(8)?.toIntOrNull() ?: 0
            f.getOrNull(9)?.split(';')?.filter { it.isNotEmpty() }?.forEach { st.today.add(it) }
            // (A save from before careers had chemistry keeps the sparks just rolled for it.)
            f.getOrNull(10)?.let { v -> st.sparks.clear(); v.split(';').filter { '+' in it }.forEach { st.sparks.add(it) } }
            f.getOrNull(11)?.split(';')?.filter { '+' in it }?.forEach { st.couples.add(it) }
            st.outfit = f.getOrNull(12)?.toIntOrNull() ?: 0
            f.getOrNull(13)?.split(';')?.forEach { e ->
                val p = e.split(':'); if (p.size == 3) { p[1].toIntOrNull()?.let { st.poolWon[p[0]] = it }; p[2].toIntOrNull()?.let { st.poolLost[p[0]] = it } }
            }
            f.getOrNull(14)?.split(';')?.filter { '>' in it }?.forEach { st.owed.add(it) }
            map(15, st.betTally)
            st.lastOp = f.getOrNull(16) ?: ""
            st.captured = f.getOrNull(17) == "1"
            map(18, st.played)
            st.event = f.getOrNull(19) ?: ""
            st.eventDone = f.getOrNull(20) == "1"
            f.getOrNull(21)?.split(';')?.filter { ':' in it }?.forEach { e ->
                val (k, v) = e.split(':'); ReqState.entries.firstOrNull { it.name == v }?.let { st.requests[k] = it }
            }
            map(22, st.steps); map(23, st.next)
            f.getOrNull(24)?.split(';')?.filter { '+' in it }?.forEach { st.grudges.add(it) }
            st.intel = f.getOrNull(25) == "1"
            f.getOrNull(26)?.split(';')?.filter { it.isNotEmpty() }?.forEach { st.edge.add(it) }
            return st
        }
    }
}

/** A few soldiers in one place, together: what they're doing there. */
class Group(val place: Place, val who: List<String>, val doing: String)

/**
 * Who's where right now. Rolled on arrival and moved on as you go from place to place: nobody is fixed to
 * a spot. Tastes say where each one likes to be at each time of day; bonds pull friends together; the
 * last operation's mood sends people to the roof, the bar or the kitchen; some are away.
 */
class BaseDay(private val state: BaseState, private val bonds: Map<String, Int>, standing: List<String>, seed: Long) {
    private val rnd = Random(seed)
    /** Everyone at the Base (the fallen aren't). */
    val people: List<String> = standing
    /** Where each one is; null means away (calling home, asleep, out of reach). */
    val where = HashMap<String, Place?>()
    /** People held where they are by an event or an errand (their place, or null out in the yard): nobody moves them. */
    val pinned = HashMap<String, Place?>()

    val time get() = state.time

    init { roll(everyone = true) }

    fun at(place: Place): List<String> = people.filter { where[it] == place }

    fun away(): List<String> = people.filter { where[it] == null }

    /** The groups in [place], by who's closest to whom. */
    fun groups(place: Place): List<Group> {
        val here = at(place).toMutableList()
        val out = ArrayList<Group>()
        while (here.isNotEmpty()) {
            val a = here.removeAt(0)
            val mates = here.filter { b -> bond(a, b) >= 3 || couple(a, b) }.take(2)
            here.removeAll(mates)
            val who = listOf(a) + mates
            out += Group(place, who, doing(place, who))
        }
        return out
    }

    /**
     * You go to [place]: people move (about a third of them each time). The clock moves with what you do
     * ([BaseEvents.act]), not with walking about. Returns true if the time of day changed (it doesn't here).
     */
    fun move(place: Place): Boolean {
        roll(everyone = false)
        // Someone who has something to say to you comes looking (see [seeker]).
        seeker?.let { s -> if (s !in pinned && rnd.nextFloat() < 0.5f && place.openAt(state.time)) where[s] = place }
        return false
    }

    /** Command sleeps till the next part of the day (night turns to morning); everyone's moved on by then. */
    fun sleep() {
        state.beats = 0
        state.time = TimeOfDay.entries[(state.time.ordinal + 1) % TimeOfDay.entries.size]
        roll(everyone = true)
    }

    /** A soldier the conversations say is waiting to talk to Command; set by the screen each move. */
    var seeker: String? = null

    /** The time of day changed (something done, not sleep): everyone moves on. */
    fun newTime() = roll(everyone = true)

    private fun roll(everyone: Boolean) {
        val t = state.time
        val order = people.shuffled(rnd)
        for (p in order) {
            if (p in pinned) { where[p] = pinned[p]; continue }
            if (!everyone && where.containsKey(p) && rnd.nextFloat() > MOVE_CHANCE) {
                // Staying put, unless the place has closed.
                if (where[p]?.openAt(t) != false) continue
            }
            where[p] = pick(p, t)
        }
    }

    /** Where [who] goes: their tastes, pulled towards friends already somewhere, pushed by the mood. */
    private fun pick(who: String, t: TimeOfDay): Place? {
        if (rnd.nextFloat() < AWAY_CHANCE) return null
        // Bishop cooks for everyone when it gets bad.
        if (who == "bishop" && (state.mood == BaseMood.LOST || state.mood == BaseMood.GRIEF) && Place.MESS.openAt(t) && rnd.nextFloat() < 0.8f) return Place.MESS
        val w = HashMap<Place, Float>()
        for (pl in Place.entries) if (pl.openAt(t) && pl != Place.OPS && pl != Place.QUARTERS) w[pl] = 0.3f
        // Command's room: only the one he's with, and only once it's dark.
        if (who == state.partner() && t != TimeOfDay.DAY) w[Place.QUARTERS] = 0.9f
        TASTES[who]?.get(t)?.forEach { (pl, n) -> if (pl.openAt(t)) w[pl] = (w[pl] ?: 0f) + n }
        // Their own room in the fortress: more so as it gets late.
        w[Place.KEEP] = (w[Place.KEEP] ?: 0f) + when (t) { TimeOfDay.DAY -> 0.2f; TimeOfDay.EVENING -> 0.6f; TimeOfDay.NIGHT -> 1.6f }
        for ((other, pl) in where) if (pl != null && other != who && pl.openAt(t)) {
            val pull = when { couple(who, other) -> 3f; bond(who, other) >= 7 -> 1.6f; bond(who, other) >= 3 -> 0.8f; else -> 0f }
            w[pl] = (w[pl] ?: 0f) + pull
        }
        // A pool game owed on a bet: the two of them end up at the bar to settle it (Command's are settled with him).
        if (Place.BAR.openAt(t) && state.owedGames().any { (l, wn, _) -> wn != Base.COMMAND && (l == who || wn == who) }) w[Place.BAR] = (w[Place.BAR] ?: 0f) + 2.2f
        when (state.mood) {
            BaseMood.GOOD -> listOf(Place.BAR, Place.MESS).forEach { if (it.openAt(t)) w[it] = (w[it] ?: 0f) + 1.2f }
            BaseMood.ROUGH -> listOf(Place.MEDBAY, Place.GYM).forEach { if (it.openAt(t)) w[it] = (w[it] ?: 0f) + 1f }
            BaseMood.LOST, BaseMood.GRIEF -> {
                listOf(Place.ROOF, Place.BARRACKS, Place.KEEP).forEach { if (it.openAt(t)) w[it] = (w[it] ?: 0f) + 1.2f }
                if (Place.BAR.openAt(t)) w[Place.BAR] = (w[Place.BAR] ?: 0f) + 0.8f
            }
            BaseMood.NONE -> {}
        }
        val total = w.values.sum()
        var r = rnd.nextFloat() * total
        for ((pl, n) in w) { r -= n; if (r <= 0f) return pl }
        return w.keys.firstOrNull()
    }

    private fun bond(a: String, b: String) = bonds[SquadTalk.pairKey(a, b)] ?: 0

    /** A couple among the squad, this career (see [Base.updateCouples]). */
    private fun couple(a: String, b: String) = SquadTalk.pairKey(a, b) in state.couples

    /** What each of them does in their own room, on their own. */
    private val ALONE_IN_ROOM = mapOf(
        "knox" to "push-ups, then the boots, then the push-ups",
        "vega" to "cleaning the rifle she keeps on the wall",
        "rook" to "the TV loud, a cold one",
        "nova" to "reading, very still",
        "hawk" to "at the telescope by the window",
        "sable" to "in the hammock, eyes shut, not asleep",
        "drake" to "taking something apart at his bench",
        "wren" to "knitting by the lamp",
        "bishop" to "cooking something on the hotplate",
        "echo" to "the radio low, a book in another language",
        "flint" to "making cardamom coffee, the small cups lined up",
        "juno" to "karaoke on her phone, badly, on purpose",
    )

    private fun doing(place: Place, who: List<String>): String {
        val alone = who.size == 1
        val t = state.time
        return when (place) {
            Place.OPS -> "waiting for you"
            Place.BARRACKS -> if (t == TimeOfDay.NIGHT) (if (alone) "can't sleep" else "talking in whispers") else if (alone) "writing a letter" else "playing music off a phone"
            Place.MESS -> if (who.contains("bishop") && (state.mood == BaseMood.LOST || state.mood == BaseMood.GRIEF)) "cooking for everyone"
                else if (alone) "a coffee, alone" else if (t == TimeOfDay.DAY) "eating, arguing" else "playing cards for base pay"
            Place.GYM -> if (alone) "working off the last mission" else "sparring"
            Place.RANGE -> if (alone) "shooting alone" else "a contest, money on it"
            Place.GARAGE -> if (who.contains("drake")) "building something that might explode" else "fixing a truck"
            Place.MEDBAY -> if (alone) "getting stitched up" else "the medics talking shop"
            Place.ROOF -> if (alone) "smoking, looking at nothing" else if (t == TimeOfDay.NIGHT) "under the stars" else "watching the sunset"
            Place.BAR -> if (!alone && state.owedGames().any { (l, wn, _) -> l in who && wn in who }) "settling a bet at the pool table"
                else if (alone) "drinking alone" else if (t == TimeOfDay.NIGHT) "the last round" else "drinks and pool"
            Place.MARKET -> if (alone) "calling home" else "shopping"
            Place.RIVER -> if (alone) "walking" else "a walk, just the two of them"
            Place.QUARTERS -> "waiting for you"
            Place.ARMORY -> if (alone) "cleaning a rifle" else "stripping guns, talking shop"
            Place.KEEP -> if (alone) (ALONE_IN_ROOM[who.first()] ?: "in their room") else "in ${who.first().replaceFirstChar { it.uppercase() }}'s room"
        }
    }

    companion object {
        /** Things done in a part of the day (see [BaseEvents.ACTIONS_PER_TIME], which the Base uses). */
        const val BEATS_PER_TIME = BaseEvents.ACTIONS_PER_TIME
        const val MOVE_CHANCE = 0.35f
        const val AWAY_CHANCE = 0.08f

        private val D = TimeOfDay.DAY
        private val E = TimeOfDay.EVENING
        private val N = TimeOfDay.NIGHT

        /** Where each one likes to be, by time of day: tastes, not fixed spots. */
        val TASTES: Map<String, Map<TimeOfDay, List<Pair<Place, Float>>>> = mapOf(
            "knox" to mapOf(D to listOf(Place.RANGE to 1.5f, Place.GYM to 1f), E to listOf(Place.ROOF to 1f, Place.MESS to 0.8f), N to listOf(Place.ROOF to 1.2f, Place.BARRACKS to 1f)),
            "vega" to mapOf(D to listOf(Place.RANGE to 2f), E to listOf(Place.ROOF to 1.5f, Place.BAR to 0.6f), N to listOf(Place.ROOF to 1.5f)),
            "rook" to mapOf(D to listOf(Place.MESS to 1.5f, Place.GARAGE to 1f), E to listOf(Place.BAR to 1.8f, Place.MESS to 1f), N to listOf(Place.BAR to 1.2f, Place.MESS to 0.8f)),
            "nova" to mapOf(D to listOf(Place.MEDBAY to 2f), E to listOf(Place.MEDBAY to 1f, Place.MESS to 1f), N to listOf(Place.MEDBAY to 1f, Place.BARRACKS to 1f)),
            "hawk" to mapOf(D to listOf(Place.RANGE to 1.5f, Place.MARKET to 0.8f), E to listOf(Place.ROOF to 1.5f, Place.RIVER to 0.8f), N to listOf(Place.ROOF to 1.5f)),
            "sable" to mapOf(D to listOf(Place.GYM to 2f, Place.RANGE to 0.8f), E to listOf(Place.BAR to 1.2f, Place.GYM to 0.8f), N to listOf(Place.GYM to 1f, Place.BAR to 1f)),
            "drake" to mapOf(D to listOf(Place.GARAGE to 2.5f), E to listOf(Place.GARAGE to 1.2f, Place.BAR to 1.5f), N to listOf(Place.BAR to 1.5f, Place.GYM to 0.6f)),
            "wren" to mapOf(D to listOf(Place.MEDBAY to 1.5f, Place.MARKET to 1f), E to listOf(Place.RIVER to 1f, Place.MESS to 1f), N to listOf(Place.BARRACKS to 1.2f, Place.ROOF to 0.6f)),
            "bishop" to mapOf(D to listOf(Place.MESS to 2f, Place.BARRACKS to 1f), E to listOf(Place.MESS to 1.5f, Place.BAR to 0.8f), N to listOf(Place.BARRACKS to 1.5f, Place.MESS to 0.6f)),
            "echo" to mapOf(D to listOf(Place.MARKET to 1.5f), E to listOf(Place.BAR to 1.5f, Place.RIVER to 0.8f), N to listOf(Place.ROOF to 1f, Place.BAR to 1f)),
            "flint" to mapOf(D to listOf(Place.GARAGE to 1.5f, Place.ARMORY to 1f), E to listOf(Place.MESS to 1.2f, Place.ROOF to 1f), N to listOf(Place.ROOF to 1.2f, Place.BARRACKS to 1f)),
            "juno" to mapOf(D to listOf(Place.RANGE to 1.5f, Place.GYM to 1f), E to listOf(Place.BAR to 1.8f, Place.MESS to 0.8f), N to listOf(Place.BAR to 1.2f, Place.BARRACKS to 1f)),
        )
    }
}

object Base {
    /** Command in the bets and the pool games (everyone else by callsign). */
    const val COMMAND = "command"

    /**
     * An operation's bet, settled ([Bets.settle]): the loser owes the winner a game of pool, the win goes on the
     * bar's chalkboard, and two of the squad who bet each other are a little closer for it ([bonds]).
     */
    fun settleBet(state: BaseState, bonds: HashMap<String, Int>, b: Bet) {
        val win = b.winner ?: return
        val lose = b.loser ?: return
        state.owed += "$lose>$win:${b.kind.name.lowercase()}"
        while (state.owed.size > 12) state.owed.removeAt(0)
        state.betTally["$win>$lose"] = (state.betTally["$win>$lose"] ?: 0) + 1
        if (win != COMMAND && lose != COMMAND) SquadTalk.pairKey(win, lose).let { bonds[it] = (bonds[it] ?: 0) + 1 }
    }

    /** A game of pool between Command and [who] is over: the record, and any bet between them is paid. */
    fun poolPlayed(state: BaseState, who: String, commandWon: Boolean) {
        if (commandWon) state.poolWon[who] = (state.poolWon[who] ?: 0) + 1 else state.poolLost[who] = (state.poolLost[who] ?: 0) + 1
        val i = state.owed.indexOfFirst { o -> o.substringBefore(':').let { it == "$who>$COMMAND" || it == "$COMMAND>$who" } }
        if (i >= 0) state.owed.removeAt(i)
    }

    /** A visit's start: two of the squad who ended up at the bar together settle what's owed between them. */
    fun settleAtTheBar(state: BaseState, atTheBar: Collection<String>) {
        state.owed.removeAll { o ->
            val (l, w) = o.substringBefore(':').split('>').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
            w != COMMAND && l != COMMAND && l in atTheBar && w in atTheBar
        }
    }

    /** What Command can wear round the Base: his fatigues, off duty, his dress uniform. */
    val OUTFITS: List<Pair<String, Look>> = listOf(
        "FATIGUES" to Look.COMMANDER,
        "OFF DUTY" to Look(0xFF4A5662.toInt(), 0xFF3E4852.toInt(), 0xFF3C4429.toInt(), 0xFFC99A76.toInt(), 3, false, 0xFF2A211B.toInt(), 1, 0),
        "DRESS UNIFORM" to Look(0xFF2E3828.toInt(), 0xFF262E22.toInt(), 0xFF6A1E1E.toInt(), 0xFFC99A76.toInt(), 1, false, 0xFF2A211B.toInt(), 1, 0),
    )

    /**
     * Couples within the squad are never scripted: each career rolls its own chemistry ([rollSparks]), and a
     * pair with a spark becomes a couple at [COUPLE_BOND] points of bond (missions together, saving each
     * other), if neither is with anyone yet. Man and woman only (the owner's rule: no romance between two of
     * the same sex, Command included).
     */
    const val COUPLE_BOND = 7
    /** The chance that a given man and woman of the squad have a spark, in a career. */
    const val SPARK_CHANCE = 0.15f

    private fun callsigns(female: Boolean) = Roster.ALL.filter { it.female == female }.map { it.callsign.lowercase() }

    /** A new career's chemistry: each man-woman pair by chance, and always at least one. */
    fun rollSparks(rnd: kotlin.random.Random = kotlin.random.Random.Default): HashSet<String> {
        val pairs = callsigns(false).flatMap { m -> callsigns(true).map { f -> SquadTalk.pairKey(m, f) } }
        val out = pairs.filter { rnd.nextFloat() < SPARK_CHANCE }.toHashSet()
        if (out.isEmpty()) out.add(pairs[rnd.nextInt(pairs.size)])
        return out
    }

    fun inCouple(st: BaseState, who: String) = st.couples.any { who in it.split('+') }

    /** After an operation: pairs with a spark who've been through enough together become couples. */
    fun updateCouples(st: BaseState, bonds: Map<String, Int>) {
        for (k in st.sparks.sortedByDescending { bonds[it] ?: 0 }) {
            if ((bonds[k] ?: 0) < COUPLE_BOND || k in st.couples) continue
            val (a, b) = k.split('+')
            // Not someone already with another, or with Command.
            if (inCouple(st, a) || inCouple(st, b) || st.romanceOf(a) >= 1 || st.romanceOf(b) >= 1) continue
            st.couples.add(k)
        }
    }

    /** Command is a man, so only the women can be romanced, and only those not with someone in the squad. */
    fun canRomance(who: String, st: BaseState): Boolean {
        val r = Roster.ALL.firstOrNull { it.callsign.lowercase() == who } ?: return false
        return r.female && !inCouple(st, who)
    }

    /**
     * Trust with Command grows from time together: every operation won and come home from (a point each
     * for those who went), and a word at the Base (a point, once a visit). The talks themselves add more.
     */
    fun afterMissionTrust(state: BaseState, cameHome: List<String>) { for (c in cameHome) state.trust[c] = state.trustOf(c) + 1 }

    /** Sets the Base's mood from how an operation ended (called when it's recorded). */
    fun afterMission(state: BaseState, won: Boolean, fellCallsign: String?, hurt: Boolean, captured: Boolean = false) {
        state.lastOp = when { !won -> "lost"; hurt -> "close"; else -> "won" }
        state.captured = captured
        // What the Base gave this operation is spent.
        state.next.clear(); state.edge.clear(); state.grudges.clear(); state.intel = false
        state.mood = when {
            fellCallsign != null -> BaseMood.GRIEF
            !won -> BaseMood.LOST
            hurt -> BaseMood.ROUGH
            else -> BaseMood.GOOD
        }
        state.lastFallen = fellCallsign ?: ""
        state.time = TimeOfDay.EVENING
        state.beats = 0
    }
}
