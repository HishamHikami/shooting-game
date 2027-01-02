package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.HvtState
import com.breachline.game.core.Phase
import com.breachline.game.core.Recruit
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SquadTalk
import com.breachline.game.core.World

/**
 * What the game remembers between sessions: the chosen mission, the loadout, the last checkpoint,
 * your service record, and the options.
 */
/** The camera's closeness for each VIEW option (CLOSE, NORMAL, WIDE): how much closer than the widest. */
val VIEW_SCALES = floatArrayOf(1.3f, 1.15f, 1f)

class Settings(private val prefs: Prefs) {

    /**
     * The master save: which of the [SLOTS] careers is being played (1-based). Each slot is a whole
     * career of its own: the campaign, the roster and the fallen, the bonds, Command's trust, the Base
     * and the mission checkpoint, and the service record. The options and the loadout are shared.
     */
    var slot = prefs.getInt("slot", 1).coerceIn(1, SLOTS)
        private set

    /** The loadout, encoded (see Loadout.encode). */
    var loadout = prefs.getString("loadout", "") ?: ""
    /** Each weapon's attachments, as customized, whether or not it's equipped (see Build.encode). */
    var builds = prefs.getString("builds", "") ?: ""
    /** The campaign mission chosen on the title screen, and the ones finished. */
    var level = 1
    val completed = HashSet<Int>()
    /** Side missions earned (by how a main mission went: see [Campaign.sideEarnedBy]). */
    val earnedSide = HashSet<Int>()
    /**
     * The story so far: for each mission won, a bit per [HvtState] its target ended in (every way it's
     * been won). Side missions open from it, so one added in an update for an outcome already reached
     * (see Campaign.storyHooks) opens at once.
     */
    val outcomes = HashMap<Int, Int>()
    /** The soldiers picked from the roster for the next operation, by id (see [Roster]). */
    val squadPick = ArrayList<Int>()
    /** The fire teams planned in the ops room, by roster id (anyone not in it goes as ALPHA, with you). */
    val teamPlan = HashMap<Int, com.breachline.game.core.FireTeam>()

    /** The plan for the squad going now: only those picked, everyone else ALPHA. */
    fun teamOf(id: Int) = teamPlan[id] ?: com.breachline.game.core.FireTeam.ALPHA
    /** Soldiers killed for good: id to the mission number they fell in. Only a campaign reset brings them back. */
    val fallen = HashMap<Int, Int>()
    /**
     * How far each pair of soldiers has come together, by [SquadTalk.pairKey] ("knox+rook"): a point for
     * every mission won side by side, two for picking the other up. Their story talk moves on with it.
     */
    val bonds = HashMap<String, Int>()
    /** The last checkpoint of the mission in progress (see Save.encode), or empty. */
    var checkpoint = ""
    /** The Base: Command's trust with each soldier, romance, scenes seen, secrets told (see [BaseState]). */
    var base = com.breachline.game.core.BaseState()

    // Options.
    var sound = prefs.getBoolean("sound", true)
    var voices = prefs.getBoolean("voices", true)
    /** Voices as recorded lines (true) or made-up babble. */
    var realVoices = prefs.getBoolean("realVoices", true)
    var vibration = prefs.getBoolean("vibration", true)
    /** Aiming: fire single and burst shots by lifting the thumb; fine-aim speed; aim assist (0 off, 1 low, 2 high). */
    var releaseToFire = prefs.getBoolean("releaseFire", true)
    var aimSensitivity = prefs.getFloat("aimSens", 1f)
    var aimAssist = prefs.getInt("aimAssist", 2)
    /** Tutorial tips (on until turned off) and which have been shown; squad hints when you're stuck. */
    var tips = prefs.getBoolean("tips", true)
    val seenTips = HashSet<String>().apply { prefs.getString("seenTips", "")!!.split(',').filter { it.isNotEmpty() }.forEach { add(it) } }
    var hints = prefs.getBoolean("hints", true)
    /** How close the camera sits in a mission: 0 CLOSE (default), 1 NORMAL, 2 WIDE. */
    var viewZoom = prefs.getInt("viewZoom", 0)

    // Service record.
    var missionsWon = 0
    var deaths = 0
    var kills = 0
    var takedowns = 0
    var blastKills = 0
    /** Best time (seconds) and most stars, per mission number. */
    val bestTime = HashMap<Int, Int>()
    val stars = HashMap<Int, Int>()
    /** Best score per mission number. */
    val bestScore = HashMap<Int, Int>()
    /** Career points: your best score on every mission, added up. Missions open as it grows. */
    val career get() = Campaign.careerScore(bestScore)

    init {
        migrate()
        loadCareer()
    }

    /** The prefs key of a career value in [n] (the current slot by default). */
    private fun k(key: String, n: Int = slot) = "s$n.$key"

    /**
     * Saves from before the master save kept one career with no slot: it becomes slot 1, once.
     */
    private fun migrate() {
        if (prefs.getBoolean("slotsMade", false)) return
        val e = prefs.edit()
        for (key in CAREER_STRINGS) prefs.getString(key, null)?.let { e.putString(k(key, 1), it) }
        for (key in CAREER_INTS) if (prefs.getInt(key, Int.MIN_VALUE) != Int.MIN_VALUE) e.putInt(k(key, 1), prefs.getInt(key, 0))
        val had = CAREER_STRINGS.any { prefs.getString(it, null) != null } || CAREER_INTS.any { prefs.getInt(it, Int.MIN_VALUE) != Int.MIN_VALUE }
        if (had) e.putBoolean(k("used", 1), true)
        e.putBoolean("slotsMade", true).apply()
    }

    /** Reads the current slot's career into memory. */
    private fun loadCareer() {
        level = prefs.getInt(k("level"), 1)
        fillInts(completed, "completed"); fillInts(earnedSide, "side")
        fillPairs(outcomes, "outcomes"); fillPairs(fallen, "fallen")
        squadPick.clear()
        val saved = prefs.getString(k("squad"), null)
        if (saved == null) squadPick.addAll(Roster.DEFAULT_PICK)
        else saved.split(',').mapNotNull { it.toIntOrNull() }.forEach { squadPick.add(it) }
        teamPlan.clear()
        prefs.getString(k("teams"), "")!!.split(',').filter { ':' in it }.forEach {
            val (id, t) = it.split(':')
            val team = com.breachline.game.core.FireTeam.values().firstOrNull { f -> f.letter.toString() == t }
            if (team != null) id.toIntOrNull()?.let { n -> teamPlan[n] = team }
        }
        bonds.clear()
        prefs.getString(k("bonds"), "")!!.split(',').filter { ':' in it }.forEach {
            val (a, v) = it.split(':')
            v.toIntOrNull()?.let { n -> bonds[a] = n }
        }
        checkpoint = prefs.getString(k("checkpoint"), "") ?: ""
        base = com.breachline.game.core.BaseState.decode(prefs.getString(k("base"), "") ?: "")
        missionsWon = prefs.getInt(k("won"), 0); deaths = prefs.getInt(k("deaths"), 0); kills = prefs.getInt(k("kills"), 0)
        takedowns = prefs.getInt(k("takedowns"), 0); blastKills = prefs.getInt(k("blastKills"), 0)
        fillPairs(bestTime, "best"); fillPairs(stars, "stars"); fillPairs(bestScore, "score")
        // Saves from before outcomes were kept: rebuild what we can (the side missions earned say how
        // their mission ended; a won mission without a target was simply done), then open anything the
        // outcomes now earn.
        for (n in earnedSide) Campaign.sideMissions.firstOrNull { it.number == n }?.let { sm ->
            sm.trigger?.let { addOutcome(sm.sideOf, it) }
        }
        for (n in completed) Campaign.level(n).takeIf { it.number == n && !Campaign.hasTarget(it) }?.let { addOutcome(n, HvtState.AT_LARGE) }
        Campaign.earnedFrom(outcomes).forEach { earnedSide.add(it.number) }
    }

    /** What the save screen shows of slot [n], without loading it; null if it's empty. */
    fun summary(n: Int): SlotSummary? {
        if (!prefs.getBoolean(k("used", n), false)) return null
        val done = prefs.getString(k("completed", n), "")!!.split(',').mapNotNull { it.toIntOrNull() }.toSet()
        val fellIds = prefs.getString(k("fallen", n), "")!!.split(',').filter { ':' in it }
            .mapNotNull { it.substringBefore(':').toIntOrNull() }.toSet()
        val chapter = Campaign.levels.firstOrNull { it.number !in done } ?: Campaign.levels.last()
        val pick = prefs.getString(k("squad", n), null)?.split(',')?.mapNotNull { it.toIntOrNull() } ?: Roster.DEFAULT_PICK
        return SlotSummary(n, chapter.operation, done.count { d -> Campaign.levels.any { it.number == d } },
            prefs.getInt(k("won", n), 0), Roster.ALL.size - fellIds.size, prefs.getString(k("checkpoint", n), "")!!.isNotEmpty(),
            prefs.getInt(k("order", n), 0), pick.filter { it !in fellIds }.take(Roster.SQUAD_SIZE))
    }

    /** The slot played most recently, or null if every slot is empty. */
    fun lastPlayed(): Int? = (1..SLOTS).mapNotNull { summary(it) }.maxByOrNull { it.order }?.slot

    /** Plays slot [n]: a new career if it's empty. */
    fun useSlot(n: Int) {
        slot = n.coerceIn(1, SLOTS)
        val order = (1..SLOTS).maxOf { prefs.getInt(k("order", it), 0) } + 1
        prefs.edit().putInt("slot", slot).putBoolean(k("used"), true).putInt(k("order"), order).apply()
        loadCareer()
        save()
    }

    /** Wipes slot [n] for good. If it's the one in play, it starts over empty. */
    fun deleteSlot(n: Int) {
        val e = prefs.edit()
        for (key in CAREER_STRINGS + "base") e.putString(k(key, n), "")
        for (key in CAREER_INTS) e.putInt(k(key, n), 0)
        e.putString(k("squad", n), Roster.DEFAULT_PICK.joinToString(","))
        e.putInt(k("level", n), 1).putInt(k("order", n), 0).putBoolean(k("used", n), false).apply()
        if (n == slot) loadCareer()
    }

    private fun fillInts(set: HashSet<Int>, key: String) {
        set.clear()
        prefs.getString(k(key), "")!!.split(',').mapNotNull { it.toIntOrNull() }.forEach { set.add(it) }
    }

    private fun fillPairs(map: HashMap<Int, Int>, key: String) {
        map.clear()
        prefs.getString(k(key), "")!!.split(',').filter { ':' in it }.forEach {
            val (a, v) = it.split(':')
            a.toIntOrNull()?.let { n -> v.toIntOrNull()?.let { map[n] = it } }
        }
    }

    private fun addOutcome(level: Int, how: HvtState) { outcomes[level] = (outcomes[level] ?: 0) or (1 shl how.ordinal) }

    /** The picked soldiers still alive, in order: who goes in on the next operation. */
    fun squad(): List<Recruit> = squadPick.filter { it !in fallen }.mapNotNull { Roster.byId(it) }.take(Roster.SQUAD_SIZE)

    /** Marks [id] as killed in mission [mission], for good, and takes them off the picked squad. */
    fun markFallen(id: Int, mission: Int) {
        if (id in fallen) return
        fallen[id] = mission
        squadPick.remove(id)
        save()
    }

    private fun HashMap<Int, Int>.text() = entries.joinToString(",") { "${it.key}:${it.value}" }

    /** Adds a finished mission (won or lost) to the service record. */
    fun record(w: World, starsWon: Int) {
        kills += w.stats.kills
        takedowns += w.stats.takedowns
        blastKills += w.stats.environmentKills
        for ((k, n) in w.bondGains) bonds[k] = (bonds[k] ?: 0) + n
        w.bets.settle(w.phase == Phase.WON)?.let { com.breachline.game.core.Base.settleBet(base, bonds, it) }
        // The Base takes its mood from how it went: who fell, a loss, a hard win or a clean one.
        com.breachline.game.core.Base.afterMission(base, w.phase == Phase.WON,
            w.fallen.lastOrNull()?.let { id -> Roster.byId(id)?.callsign?.lowercase() },
            w.actors.any { it.role == Role.TEAMMATE && it.alive && it.hp < it.maxHp * 0.6f },
            captured = w.ops.hvtState == com.breachline.game.core.HvtState.CAPTURED)
        if (w.phase == Phase.WON) {
            val home = w.actors.filter { it.role == Role.TEAMMATE && it.alive }.map { it.callsign.lowercase() }
            for (i in home.indices) for (j in i + 1 until home.size) SquadTalk.pairKey(home[i], home[j]).let { bonds[it] = (bonds[it] ?: 0) + 1 }
            missionsWon++
            com.breachline.game.core.Base.afterMissionTrust(base, home)
            com.breachline.game.core.Base.updateCouples(base, bonds)
            completed.add(w.level.number)
            addOutcome(w.level.number, w.ops.hvtState)
            for (sm in Campaign.earnedFrom(outcomes)) earnedSide.add(sm.number)
            val t = w.time.toInt()
            if (t < (bestTime[w.level.number] ?: Int.MAX_VALUE)) bestTime[w.level.number] = t
            if (starsWon > (stars[w.level.number] ?: 0)) stars[w.level.number] = starsWon
            if (w.score.total > (bestScore[w.level.number] ?: Int.MIN_VALUE)) bestScore[w.level.number] = w.score.total
            checkpoint = ""
        } else deaths++
        save()
    }

    /**
     * Wipes the campaign: missions, side missions, the record, the checkpoint, and the fallen (the whole
     * roster is back). The loadout and the options stay.
     */
    fun resetProgress() {
        completed.clear(); earnedSide.clear(); outcomes.clear(); bestTime.clear(); stars.clear(); bestScore.clear()
        fallen.clear(); squadPick.clear(); squadPick.addAll(Roster.DEFAULT_PICK); bonds.clear()
        base = com.breachline.game.core.BaseState()
        missionsWon = 0; deaths = 0; kills = 0; takedowns = 0; blastKills = 0
        checkpoint = ""
        level = 1
        save()
    }

    fun save() {
        prefs.edit()
            .putString("loadout", loadout).putString("builds", builds)
            .putInt(k("level"), level).putString(k("completed"), completed.joinToString(",")).putString(k("side"), earnedSide.joinToString(","))
            .putString(k("outcomes"), outcomes.text())
            .putString(k("checkpoint"), checkpoint)
            .putString(k("squad"), squadPick.joinToString(","))
            .putString(k("teams"), teamPlan.entries.joinToString(",") { "${it.key}:${it.value.letter}" }).putString(k("fallen"), fallen.text())
            .putString(k("bonds"), bonds.entries.joinToString(",") { "${it.key}:${it.value}" })
            .putString(k("base"), base.encode())
            .putBoolean(k("used"), prefs.getBoolean(k("used"), false) || completed.isNotEmpty() || checkpoint.isNotEmpty() || missionsWon > 0 || deaths > 0 || base.visits > 0)
            .putBoolean("sound", sound).putBoolean("voices", voices).putBoolean("realVoices", realVoices).putBoolean("vibration", vibration)
            .putBoolean("releaseFire", releaseToFire).putFloat("aimSens", aimSensitivity).putInt("aimAssist", aimAssist)
            .putBoolean("tips", tips).putString("seenTips", seenTips.joinToString(",")).putBoolean("hints", hints).putInt("viewZoom", viewZoom)
            .putInt(k("won"), missionsWon).putInt(k("deaths"), deaths).putInt(k("kills"), kills)
            .putInt(k("takedowns"), takedowns).putInt(k("blastKills"), blastKills)
            .putString(k("best"), bestTime.text()).putString(k("stars"), stars.text()).putString(k("score"), bestScore.text())
            .apply()
    }

    companion object {
        /** How many careers the master save holds. */
        const val SLOTS = 3
        private val CAREER_STRINGS = listOf("completed", "side", "outcomes", "squad", "fallen", "bonds", "checkpoint", "best", "stars", "score", "teams")
        private val CAREER_INTS = listOf("level", "won", "deaths", "kills", "takedowns", "blastKills")
    }
}

/** One slot of the master save, as the save screen shows it. */
class SlotSummary(val slot: Int, val chapter: String, val chaptersDone: Int, val won: Int, val standing: Int, val midMission: Boolean, val order: Int,
                  val squad: List<Int> = emptyList())
