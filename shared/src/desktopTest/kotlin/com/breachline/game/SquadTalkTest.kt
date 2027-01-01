package com.breachline.game

import com.breachline.game.core.Ask
import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SquadTalk
import com.breachline.game.core.TalkKind
import com.breachline.game.core.TalkLines
import com.breachline.game.core.TeammateBrain
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The squad talking: asked something, among themselves in quiet moments, reacting, grieving. */
class SquadTalkTest {
    private fun squad(vararg ids: Int) = ids.map { Roster.byId(it)!! }

    /** Dust Gate with nobody else about (every hostile gone), so it stays quiet. */
    private fun quiet(vararg ids: Int): World {
        val w = World(Campaign.DUST_GATE, seed = 2, squad = squad(*ids))
        for (a in w.actors) if (a.team != w.playerTeam) { a.alive = false; a.hp = 0f }
        return w
    }

    private fun run(w: World, seconds: Float, input: Input = Input(), each: (World) -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 30f, input); input.clearEdges(); t += 1f / 30f; each(w) }
    }

    @Test
    fun everyoneHasEveryLineTheGameAsksFor() {
        val needed = listOf("ask_go", "ask_go_push", "scout_one", "scout_few", "scout_clear", "scout_seen", "scout_back", "ask_job",
            "ask_okay_fine", "ask_okay_hurt", "ask_okay_sad", "ask_okay_good", "to_boss",
            "react_headshot", "react_close", "react_boom", "react_dog", "react_body",
            "team_join", "rep_position", "rep_holding", "rep_clear", "rep_ready", "bound_move", "bound_cover",
            "lead_follow", "lead_hold", "lead_down", "lead_cover", "lead_relay", "warn_other")
        for (r in Roster.ALL) for (s in needed) assertTrue(TalkLines.solo[r.callsign.lowercase()]?.get(s)?.isNotEmpty() == true, "${r.callsign}: no $s")
        val names = Roster.ALL.map { it.callsign.lowercase() }.toSet()
        for (t in TalkLines.talks) {
            assertTrue(t.lines.isNotEmpty(), t.id)
            for (l in t.lines) assertTrue(l.who in names, "${t.id}: ${l.who} isn't in the squad")
            if (t.kind != TalkKind.GRIEF) assertTrue(t.who.size >= 2, "${t.id}: an exchange needs two")
        }
        // Every pair of the ten has something to say to each other.
        for (i in names) for (j in names) if (i < j) assertTrue(TalkLines.talks.any { (it.kind == TalkKind.CALM || it.kind == TalkKind.STORY) && i in it.who && j in it.who }, "$i and $j")
    }

    @Test
    fun inAQuietMomentTwoOfThemChat() {
        val w = quiet(1, 2, 4)
        val seen = ArrayList<String>()
        run(w, 150f) { x -> x.voices.filter { it.line == VoiceLine.TALK }.forEach { seen += it.talk!!.subtitle } }
        assertTrue(w.talk.played.isNotEmpty(), "an exchange in two and a half quiet minutes")
        assertTrue(seen.size >= 2, "both sides of it: $seen")
        // Each said by the one it's written for.
        val t = TalkLines.talks.first { it.id == w.talk.played.first() }
        assertTrue(t.who.all { n -> w.squadmates().any { it.callsign.lowercase() == n } })
    }

    @Test
    fun hushHoldsForAWhileThenLiftsByItself() {
        val w = quiet(1, 2, 4)
        run(w, 0.1f, Input().apply { hush = true })
        assertTrue(w.talk.hushed)
        assertEquals("HUSH", w.player.emoteText)
        val said = ArrayList<String>()
        run(w, 100f) { x -> x.voices.filter { it.talk != null || it.line == VoiceLine.IDLE }.forEach { said += it.situation } }
        assertTrue(said.isEmpty(), "quiet for a minute and a half: $said")
        assertTrue(w.talk.hushed)
        // They still answer when you ask one of them.
        val m = w.squadmates()[0]
        run(w, 0.1f, Input().apply { ask = m.id to Ask.OKAY })
        assertEquals(m, w.lastTalkBy)
        // Nobody has to say "talk freely": after a couple of minutes it lifts, and they chat again.
        run(w, 150f)
        assertTrue(!w.talk.hushed && w.talk.hushEnded == "time", "${w.talk.hushEnded}")
        assertTrue(w.talk.played.isNotEmpty(), "and chat again")
    }

    @Test
    fun hushLiftsOnceYouveMovedOnOrAFightBreaksOut() {
        val w = quiet(1, 2, 4)
        run(w, 0.1f, Input().apply { hush = true })
        w.player.x += com.breachline.game.core.SquadTalk.HUSH_PLACE + 2f
        run(w, 0.2f)
        assertEquals("left", w.talk.hushEnded, "moved on from where you said it")
        val f = quiet(1, 2, 4)
        run(f, 0.1f, Input().apply { hush = true })
        f.raiseAlarmAt(f.player.x, f.player.y)
        run(f, 0.2f)
        assertEquals("fight", f.talk.hushEnded, "the alarm's up: quiet means nothing now")
    }

    @Test
    fun afterASaveSheSaysSheOwesHimANightButOnlyIfTheyreTogether() {
        // Not together: nothing.
        val apart = quiet(7, 8, 1)  // Drake, Wren, Knox
        val drake = apart.actors.first { it.callsign == "DRAKE" }; val wren = apart.actors.first { it.callsign == "WREN" }
        apart.talk.onSave(drake, wren)
        val said = ArrayList<String>()
        run(apart, 12f) { w -> w.voices.forEach { e -> e.talk?.let { said += it.clip } } }
        assertTrue(said.none { it.startsWith("love_") }, "$said")
        // Together this career: he saved her, so once it's quiet she says it, and he answers.
        val w = quiet(7, 8, 1)
        w.couples = setOf("drake+wren")
        val d = w.actors.first { it.callsign == "DRAKE" }; val wr = w.actors.first { it.callsign == "WREN" }
        w.talk.onSave(d, wr)
        val heard = ArrayList<Pair<String, String>>()
        run(w, 20f) { x -> x.voices.forEach { e -> e.talk?.let { heard += e.speaker.callsign to it.clip } } }
        assertTrue(heard.any { it.first == "WREN" && it.second.startsWith("love_saved_") }, "$heard")
        assertTrue(heard.any { it.first == "DRAKE" && it.second.startsWith("love_answer_") }, "$heard")
        // Once a mission.
        w.talk.onSave(wr, d)
        val again = ArrayList<String>()
        run(w, 15f) { x -> x.voices.forEach { e -> e.talk?.let { again += it.clip } } }
        assertTrue(again.none { it.startsWith("love_saving_") }, "$again")
        // A grenade between them, both still standing: nearer the blast took it for the other.
        val g = quiet(7, 8, 1)
        g.couples = setOf("drake+wren")
        val gd = g.actors.first { it.callsign == "DRAKE" }; val gw = g.actors.first { it.callsign == "WREN" }
        gw.x = gd.x + 2f; gw.y = gd.y
        g.talk.onGrenade(gd.x - 1f, gd.y, 3f)
        val boom = ArrayList<String>()
        run(g, 20f) { x -> x.voices.forEach { e -> e.talk?.let { boom += it.clip } } }
        assertTrue(boom.any { it.startsWith("love_saved_") }, "he was nearer: he saved her ($boom)")
        // With Command: she saves you, and you answer in your own voice.
        val c = quiet(2, 1, 3)  // Vega
        c.commandPartner = "vega"
        c.talk.onSave(c.actors.first { it.callsign == "VEGA" }, c.player)
        val lines = ArrayList<String>()
        run(c, 20f) { x -> x.voices.forEach { e -> lines += (e.talk?.clip ?: e.situation) } }
        assertTrue(lines.any { it.startsWith("love_saving_") } && "love_answer" in lines, "$lines")
    }

    @Test
    fun theStoryBetweenTwoMovesOnWithWhatTheyveBeenThrough() {
        val w = quiet(3, 4, 1)  // Rook, Nova, Knox
        assertEquals(0, w.talk.bondStep("rook", "nova"))
        w.bonds = mapOf(SquadTalk.pairKey("rook", "nova") to 7)
        assertEquals(2, w.talk.bondStep("rook", "nova"))
        repeat(200) {
            val t = w.talk.pickChat() ?: return@repeat
            if (t.kind == TalkKind.STORY && "rook" in t.who && "nova" in t.who) assertEquals(2, t.bond, t.id)
        }
        // Picking the other up counts double.
        w.bondUp("nova", "rook", 2)
        assertEquals(2, w.bondGains[SquadTalk.pairKey("rook", "nova")])
        assertEquals(0, SquadTalk.stepFor(2)); assertEquals(1, SquadTalk.stepFor(3)); assertEquals(2, SquadTalk.stepFor(7))
    }

    @Test
    fun askedToGoAheadTheyLookAndComeBackWithWhatTheySaw() {
        val w = quiet(1, 2, 4)
        val p = w.player
        // Face down the road from the start, and put a guard where the scout will see him.
        val mate = w.squadmates().first()
        val s = (1..360 step 15).map { Math.toRadians(it.toDouble()).toFloat() }.maxBy { a ->
            w.map.castRay(p.x, p.y, cos(a), sin(a), World.SCOUT_RANGE, com.breachline.game.core.Block.MOVE)
        }
        p.facing = s
        val d = w.map.castRay(p.x, p.y, cos(s), sin(s), World.SCOUT_RANGE, com.breachline.game.core.Block.MOVE)
        val g = w.actors.first { it.role == Role.RIFLEMAN }
        g.alive = true; g.hp = 100f
        g.x = p.x + cos(s) * (d - 1.5f); g.y = p.y + sin(s) * (d - 1.5f)
        val input = Input().apply { ask = mate.id to Ask.SCOUT }
        val said = ArrayList<String>()
        var t = 0f
        while (t < 60f) {
            w.update(1f / 30f, input); input.clearEdges(); t += 1f / 30f
            w.voices.filter { it.speaker === mate && it.talk != null }.forEach { said += it.situation }
            if (said.contains("scout_back") || said.contains("scout_seen")) break
        }
        assertTrue("ask_go" in said, "says they'll go: $said")
        assertTrue(said.any { it.startsWith("scout_") }, "reports: $said")
        if ("scout_seen" !in said) assertTrue(g.revealTimer > 0f || !g.alive, "and the guard they saw is shown to you")
    }

    @Test
    fun goAheadGoesOutThatWayNotJustToTheNearestWall() {
        val w = quiet(1, 2, 4)
        val p = w.player
        val mate = w.squadmates().first()
        // Somewhere with a wall close in front, and open ground beyond it within reach.
        var tried = 0
        for (a in 0 until 360 step 10) {
            val s = Math.toRadians(a.toDouble()).toFloat()
            val near = w.map.castRay(p.x, p.y, cos(s), sin(s), World.SCOUT_RANGE, com.breachline.game.core.Block.MOVE)
            if (near > 6f) continue
            val (x, y) = w.scoutSpot(mate, s)
            if (dist(p.x, p.y, x, y) <= near + 0.5f) continue
            tried++
            assertTrue(dist(p.x, p.y, x, y) > near + 3f, "past the wall ${near}m ahead, out that way")
            val off = kotlin.math.abs(com.breachline.game.core.angleDiff(s, kotlin.math.atan2(y - p.y, x - p.x)))
            assertTrue(off < Math.toRadians(25.0), "still the way you were facing")
        }
        assertTrue(tried > 0, "found a wall to look past")
    }

    @Test
    fun askedIfTheyreOkayTheySayHowTheyAre() {
        val w = quiet(1, 2, 4)
        val m = w.squadmates()[1]
        m.hp = 30f
        run(w, 0.1f, Input().apply { ask = m.id to Ask.OKAY })
        assertEquals("hurt", w.talk.mood(m))
        assertEquals("ask_okay_hurt", w.lastTalk?.clip?.substringBeforeLast('_'))
        assertEquals(m, w.lastTalkBy)
    }

    @Test
    fun askedToWatchTheyStayUntilTheNextOrder() {
        val w = quiet(1, 2, 4)
        val m = w.squadmates()[0]
        run(w, 0.1f, Input().apply { ask = m.id to Ask.WATCH })
        val (x, y) = m.x to m.y
        w.player.x += 6f
        run(w, 5f)
        assertTrue(com.breachline.game.core.dist(m.x, m.y, x, y) < 1f, "stays put")
        assertEquals(TeammateBrain.Errand.WATCH, (m.brain as TeammateBrain).errand)
        // REGROUP is for the ones with you: a watcher keeps watching. REGROUP ALL brings them back too.
        assertTrue(w.split)
        run(w, 0.1f, Input().apply { order = com.breachline.game.core.Order.REGROUP })
        assertEquals(TeammateBrain.Errand.WATCH, (m.brain as TeammateBrain).errand)
        run(w, 0.1f, Input().apply { order = com.breachline.game.core.Order.REGROUP_ALL })
        assertNull((m.brain as TeammateBrain).errand)
        assertTrue(!w.split)
        run(w, 12f)
        assertTrue(dist(m.x, m.y, w.player.x, w.player.y) < 4f, "back with you")
    }

    @Test
    fun whenOneOfThemDiesTheOneClosestToThemSaysSomething() {
        val w = quiet(5, 10, 1)  // Hawk, Echo, Knox
        val hawk = w.squadmates().first { it.callsign == "HAWK" }
        w.applyDamage(hawk, 500f, null, 1f, 0f)
        if (hawk.downed) { hawk.bleedOut = 0.01f }
        val said = ArrayList<String>()
        run(w, 8f) { x -> x.voices.filter { it.talk != null }.forEach { said += "${it.speaker.callsign}:${it.situation}" } }
        assertTrue(!hawk.alive, "gone")
        assertTrue(said.any { it.startsWith("ECHO:talk_grief_echo_for_hawk") }, "Echo: $said")
    }
}
