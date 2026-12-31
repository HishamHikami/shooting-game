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

    /** The loadout, encoded (see Loadout.encode). */
    var loadout = prefs.getString("loadout", "") ?: ""
    /** Each weapon's attachments, as customized, whether or not it's equipped (see Build.encode). */
    var builds = prefs.getString("builds", "") ?: ""
    /** The campaign mission chosen on the title screen, and the ones finished. */
    var level = prefs.getInt("level", 1)
    val completed = ints("completed")
    /** Side missions earned (by how a main mission went: see [Campaign.sideEarnedBy]). */
    val earnedSide = ints("side")
    /**
     * The story so far: for each mission won, a bit per [HvtState] its target ended in (every way it's
     * been won). Side missions open from it, so one added in an update for an outcome already reached
     * (see Campaign.storyHooks) opens at once.
     */
    val outcomes = pairs("outcomes")
    /** The soldiers picked from the roster for the next operation, by id (see [Roster]). */
    val squadPick = ArrayList<Int>().apply {
        val saved = prefs.getString("squad", null)
        if (saved == null) addAll(Roster.DEFAULT_PICK)
        else saved.split(',').mapNotNull { it.toIntOrNull() }.forEach { add(it) }
    }
    /** Soldiers killed for good: id to the mission number they fell in. Only a campaign reset brings them back. */
    val fallen = pairs("fallen")
    /**
     * How far each pair of soldiers has come together, by [SquadTalk.pairKey] ("knox+rook"): a point for
     * every mission won side by side, two for picking the other up. Their story talk moves on with it.
     */
    val bonds = HashMap<String, Int>().apply {
        prefs.getString("bonds", "")!!.split(',').filter { ':' in it }.forEach {
            val (k, v) = it.split(':')
            v.toIntOrNull()?.let { n -> put(k, n) }
        }
    }
    /** The last checkpoint of the mission in progress (see Save.encode), or empty. */
    var checkpoint = prefs.getString("checkpoint", "") ?: ""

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
    var missionsWon = prefs.getInt("won", 0)
    var deaths = prefs.getInt("deaths", 0)
    var kills = prefs.getInt("kills", 0)
    var takedowns = prefs.getInt("takedowns", 0)
    var blastKills = prefs.getInt("blastKills", 0)
    /** Best time (seconds) and most stars, per mission number. */
    val bestTime = pairs("best")
    val stars = pairs("stars")
    /** Best score per mission number. */
    val bestScore = pairs("score")
    /** Career points: your best score on every mission, added up. Missions open as it grows. */
    val career get() = Campaign.careerScore(bestScore)

    init {
        // Saves from before outcomes were kept: rebuild what we can (the side missions earned say how
        // their mission ended; a won mission without a target was simply done), then open anything the
        // outcomes now earn.
        for (n in earnedSide) Campaign.sideMissions.firstOrNull { it.number == n }?.let { sm ->
            sm.trigger?.let { addOutcome(sm.sideOf, it) }
        }
        for (n in completed) Campaign.level(n).takeIf { it.number == n && !Campaign.hasTarget(it) }?.let { addOutcome(n, HvtState.AT_LARGE) }
        Campaign.earnedFrom(outcomes).forEach { earnedSide.add(it.number) }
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

    private fun ints(key: String) = HashSet<Int>().apply {
        prefs.getString(key, "")!!.split(',').mapNotNull { it.toIntOrNull() }.forEach { add(it) }
    }

    private fun pairs(key: String) = HashMap<Int, Int>().apply {
        prefs.getString(key, "")!!.split(',').filter { ':' in it }.forEach {
            val (k, v) = it.split(':')
            k.toIntOrNull()?.let { n -> v.toIntOrNull()?.let { put(n, it) } }
        }
    }

    private fun HashMap<Int, Int>.text() = entries.joinToString(",") { "${it.key}:${it.value}" }

    /** Adds a finished mission (won or lost) to the service record. */
    fun record(w: World, starsWon: Int) {
        kills += w.stats.kills
        takedowns += w.stats.takedowns
        blastKills += w.stats.environmentKills
        for ((k, n) in w.bondGains) bonds[k] = (bonds[k] ?: 0) + n
        if (w.phase == Phase.WON) {
            val home = w.actors.filter { it.role == Role.TEAMMATE && it.alive }.map { it.callsign.lowercase() }
            for (i in home.indices) for (j in i + 1 until home.size) SquadTalk.pairKey(home[i], home[j]).let { bonds[it] = (bonds[it] ?: 0) + 1 }
            missionsWon++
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
        missionsWon = 0; deaths = 0; kills = 0; takedowns = 0; blastKills = 0
        checkpoint = ""
        level = 1
        save()
    }

    fun save() {
        prefs.edit()
            .putString("loadout", loadout).putString("builds", builds)
            .putInt("level", level).putString("completed", completed.joinToString(",")).putString("side", earnedSide.joinToString(","))
            .putString("outcomes", outcomes.text())
            .putString("checkpoint", checkpoint)
            .putString("squad", squadPick.joinToString(",")).putString("fallen", fallen.text())
            .putString("bonds", bonds.entries.joinToString(",") { "${it.key}:${it.value}" })
            .putBoolean("sound", sound).putBoolean("voices", voices).putBoolean("realVoices", realVoices).putBoolean("vibration", vibration)
            .putBoolean("releaseFire", releaseToFire).putFloat("aimSens", aimSensitivity).putInt("aimAssist", aimAssist)
            .putBoolean("tips", tips).putString("seenTips", seenTips.joinToString(",")).putBoolean("hints", hints).putInt("viewZoom", viewZoom)
            .putInt("won", missionsWon).putInt("deaths", deaths).putInt("kills", kills)
            .putInt("takedowns", takedowns).putInt("blastKills", blastKills)
            .putString("best", bestTime.text()).putString("stars", stars.text()).putString("score", bestScore.text())
            .apply()
    }
}
