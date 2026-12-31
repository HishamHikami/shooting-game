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
            "react_headshot", "react_close", "react_boom", "react_dog", "react_body")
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
    fun hushStopsTheChatterUntilYouSayTalkFreely() {
        val w = quiet(1, 2, 4)
        run(w, 0.1f, Input().apply { hush = true })
        assertTrue(w.talk.hushed)
        assertEquals("HUSH", w.player.emoteText)
        val said = ArrayList<String>()
        run(w, 150f) { x -> x.voices.filter { it.talk != null || it.line == VoiceLine.IDLE }.forEach { said += it.situation } }
        assertTrue(said.isEmpty(), "quiet for two and a half minutes: $said")
        // They still answer when you ask one of them.
        val m = w.squadmates()[0]
        run(w, 0.1f, Input().apply { ask = m.id to Ask.OKAY })
        assertEquals(m, w.lastTalkBy)
        run(w, 0.1f, Input().apply { hush = false })
        run(w, 150f)
        assertTrue(w.talk.played.isNotEmpty(), "and chat again once allowed")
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
        run(w, 0.1f, Input().apply { order = com.breachline.game.core.Order.REGROUP })
        assertNull((m.brain as TeammateBrain).errand)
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
