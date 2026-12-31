package com.breachline.game.core

import kotlin.random.Random

/**
 * Bets on an operation: in the moment that calls for it, one of the squad challenges another (or you) and the
 * loser owes the winner a game of pool at the bar. Once an operation, never in a firefight. What it's about
 * comes from what just happened and who's there:
 *  - the squad's first kill: most kills by the end (any two of them);
 *  - a sniper's kill from far off, with both snipers along: the longest shot by the end;
 *  - the squad's first quiet takedown: most takedowns (whispered, the one bet made while the squad is silent);
 *  - someone down, with both medics along: first medic to get anyone back up;
 *  - you, from someone who trusts you (trust 3+), early and quiet: out without an alarm, or more kills than them.
 * Bets you're offered wait for your ACCEPT or PASS ([offer]); you answer in your own voice.
 * Won bets bring the two of them closer (+1 bond), go on the bar's chalkboard, and the loser owes a game
 * ([BaseState.owed]). They don't change what anyone thinks of you.
 */
class Bet(val kind: Kind, val by: String, val against: String) {
    enum class Kind(val label: String) {
        KILLS("most kills"), LONG_SHOT("the longest shot"), TAKEDOWNS("most takedowns"), REVIVES("first to get someone up"),
        UNSEEN("out without an alarm"), COMMAND_KILLS("more kills than you"),
    }
    /** Who won (callsign, or [Base.COMMAND]), once settled; null while it's open or if it came to nothing. */
    var winner: String? = null
    var settled = false
    /** Why it came to nothing ("a draw", "Hawk didn't come home"), if it did. */
    var void: String? = null
    val withCommand get() = against == Base.COMMAND
    val loser get() = winner?.let { if (it == by) against else by }
}

class Bets(private val w: World) {
    /** This operation's bet, once made. */
    var bet: Bet? = null
        private set
    /** A bet waiting for your answer, and till when. */
    var offer: Bet? = null
        private set
    var offerUntil = 0f
        private set
    private var asked = false
    private var lastCombat = -99f
    private var startedAt = -1f
    private val rnd = Random(w.level.number * 131L + 7)

    /** Per callsign (and [Base.COMMAND] for you): kills, takedowns since the bet, the longest kill. */
    private val kills = HashMap<String, Int>()
    private val takedowns = HashMap<String, Int>()
    private val longest = HashMap<String, Float>()
    private var firstSquadKill = true
    private var firstTakedown = true

    /** Trust per callsign, from the save (bets with you come only from those who trust you). */
    var trust: Map<String, Int> = emptyMap()

    private fun name(a: Actor) = if (a === w.player) Base.COMMAND else a.callsign.lowercase()
    private fun mates() = w.squadmates().filter { !it.downed && it.callsign.lowercase() in SQUAD }
    private fun mate(who: String) = w.actors.firstOrNull { it.role == Role.TEAMMATE && it.callsign.lowercase() == who }
    private val quiet get() = !w.alarm && w.time - lastCombat > 8f

    fun onKill(v: Actor, src: Actor, distance: Float) {
        lastCombat = w.time
        val s = name(src)
        kills[s] = (kills[s] ?: 0) + 1
        if (distance > (longest[s] ?: 0f)) longest[s] = distance
        if (src.role != Role.TEAMMATE || bet != null || asked) { if (src.role == Role.TEAMMATE) firstSquadKill = false; return }
        val me = s
        val sniper = src.squadRole == SquadRole.SNIPER
        if (sniper && distance >= LONG_SHOT) {
            val other = mates().firstOrNull { it !== src && it.squadRole == SquadRole.SNIPER }
            if (other != null) { make(Bet(Bet.Kind.LONG_SHOT, other.callsign.lowercase(), me), other, src); return }
        }
        if (firstSquadKill && !w.squadSilent) {
            firstSquadKill = false
            // Someone else who'd rather it was them.
            val rival = rival(src) ?: return
            make(Bet(Bet.Kind.KILLS, rival.callsign.lowercase(), me), rival, src)
        }
    }

    fun onTakedown(by: Actor) {
        val s = name(by)
        takedowns[s] = (takedowns[s] ?: 0) + 1
        if (by.role != Role.TEAMMATE || bet != null || asked || !firstTakedown || w.alarm) { firstTakedown = false; return }
        firstTakedown = false
        val rival = rival(by) ?: return
        make(Bet(Bet.Kind.TAKEDOWNS, rival.callsign.lowercase(), name(by)), rival, by)
    }

    fun onDowned(d: Actor) {
        lastCombat = w.time
        if (bet != null || asked) return
        val medics = mates().filter { it !== d && it.squadRole == SquadRole.MEDIC }
        if (medics.size < 2) return
        make(Bet(Bet.Kind.REVIVES, medics[0].callsign.lowercase(), medics[1].callsign.lowercase()), medics[0], medics[1])
    }

    fun onRevive(by: Actor) {
        val b = bet ?: return
        if (b.kind != Bet.Kind.REVIVES || b.settled) return
        val s = name(by)
        if (s == b.by || s == b.against) { b.winner = s; b.settled = true }
    }

    fun onCombat() { lastCombat = w.time }

    /** [who] bets you now (the screenshots and tests). */
    fun propose(kind: Bet.Kind, who: String) {
        val m = mate(who) ?: return
        asked = true
        offer = Bet(kind, who, Base.COMMAND)
        offerUntil = w.time + 12f
        w.betLine(m, if (kind == Bet.Kind.UNSEEN) "bet_command_unseen" else "bet_command_kills")
    }

    /** You ACCEPT (true) or PASS (false) the bet you're offered. */
    fun answer(yes: Boolean) {
        val o = offer ?: return
        offer = null
        w.commandSays(if (yes) "bet_command_accept" else "bet_command_decline", whisper = false)
        val m = mate(o.by)
        if (m != null) w.betLine(m, if (yes) "bet_command_yes" else "bet_command_no", delay = 1.6f)
        if (yes) { bet = o; startCounts() }
    }

    fun update() {
        if (w.phase != Phase.PLAYING) return
        if (startedAt < 0f) startedAt = w.time
        if (offer != null && w.time > offerUntil) answer(false)
        // Early on, quiet, nobody's bet yet: someone who trusts you might bet you.
        if (bet == null && !asked && offer == null && quiet && !w.squadSilent && w.time - startedAt > 25f && rnd.nextFloat() < 0.004f) {
            val who = mates().filter { (trust[it.callsign.lowercase()] ?: 0) >= 3 }.shuffled(rnd).firstOrNull() ?: return
            val kind = if (w.stats.alerts == 0 && !w.alarm) Bet.Kind.UNSEEN else Bet.Kind.COMMAND_KILLS
            asked = true
            offer = Bet(kind, who.callsign.lowercase(), Base.COMMAND)
            offerUntil = w.time + 12f
            w.betLine(who, if (kind == Bet.Kind.UNSEEN) "bet_command_unseen" else "bet_command_kills")
        }
        val b = bet ?: return
        if (b.kind == Bet.Kind.UNSEEN && !b.settled && w.alarm) { b.winner = b.by; b.settled = true }
    }

    /** At the end: who won (anything left open is decided now). */
    fun settle(won: Boolean): Bet? {
        offer = null
        val b = bet ?: return null
        if (b.settled) return b
        b.settled = true
        val gone = listOf(b.by, b.against).filter { it != Base.COMMAND }.firstOrNull { mate(it)?.alive != true }
        if (gone != null) { b.void = "${gone.replaceFirstChar { it.uppercase() }} didn't come home"; return b }
        when (b.kind) {
            Bet.Kind.UNSEEN -> b.winner = if (won && !w.alarm) Base.COMMAND else b.by
            Bet.Kind.REVIVES -> b.void = "nobody else went down"
            else -> {
                val score: (String) -> Float = { who -> when (b.kind) {
                    Bet.Kind.LONG_SHOT -> longest[who] ?: 0f
                    Bet.Kind.TAKEDOWNS -> (takedowns[who] ?: 0).toFloat()
                    else -> (kills[who] ?: 0).toFloat()
                } }
                val a = score(b.by); val c = score(b.against)
                if (a == c) b.void = "a draw" else b.winner = if (a > c) b.by else b.against
            }
        }
        return b
    }

    /** What the end screen says about it. */
    fun summary(): String? {
        val b = bet ?: return null
        fun n(s: String) = if (s == Base.COMMAND) "YOU" else s.uppercase()
        b.void?.let { return "BET · ${n(b.by)} V ${n(b.against)} ON ${b.kind.label.uppercase()} · OFF: ${it.uppercase()}" }
        val win = b.winner ?: return null
        val lose = b.loser ?: return null
        val detail = when (b.kind) {
            Bet.Kind.LONG_SHOT -> " (${(longest[win] ?: 0f).toInt()} M)"
            Bet.Kind.KILLS, Bet.Kind.COMMAND_KILLS -> " (${kills[win] ?: 0} TO ${kills[lose] ?: 0})"
            Bet.Kind.TAKEDOWNS -> " (${takedowns[win] ?: 0} TO ${takedowns[lose] ?: 0})"
            else -> ""
        }
        return "BET · ${n(win)} WON ${b.kind.label.uppercase()}$detail · ${n(lose)} ${if (lose == Base.COMMAND) "OWE" else "OWES"} A GAME OF POOL"
    }

    private fun startCounts() {
        // Counting starts now: what came before the bet doesn't count (but for the longest shot, the one that started it).
        val b = bet ?: return
        if (b.kind == Bet.Kind.LONG_SHOT) return
        kills.clear(); takedowns.clear()
    }

    private fun make(b: Bet, challenger: Actor, other: Actor) {
        if (w.squadSilent && b.kind != Bet.Kind.TAKEDOWNS) return
        asked = true
        bet = b
        startCounts()
        val (offer, take) = when (b.kind) {
            Bet.Kind.LONG_SHOT -> "bet_long_offer" to "bet_long_take"
            Bet.Kind.TAKEDOWNS -> "bet_takedown_offer" to "bet_takedown_take"
            Bet.Kind.REVIVES -> "bet_revive_offer" to "bet_revive_take"
            else -> "bet_kills_offer" to "bet_kills_take"
        }
        w.betLine(challenger, offer, delay = 1.2f)
        w.betLine(other, take, delay = 4.2f)
    }

    /** Someone to challenge [a]: closest to them first (friends bet), else anyone. */
    private fun rival(a: Actor): Actor? {
        val others = mates().filter { it !== a }
        if (others.isEmpty()) return null
        return others.maxByOrNull { (w.bonds[SquadTalk.pairKey(it.callsign.lowercase(), a.callsign.lowercase())] ?: 0) + rnd.nextFloat() * 2f }
    }

    companion object {
        private val SQUAD = Roster.ALL.map { it.callsign.lowercase() }.toSet()
        /** A kill from this far (metres) is a long shot. */
        const val LONG_SHOT = 25f
    }
}
