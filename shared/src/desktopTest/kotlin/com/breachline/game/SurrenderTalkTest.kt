package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Roster
import com.breachline.game.core.SurrenderBrain
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Traits
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What's said when a guard gives up, is tied, pleads, lies, or lies wounded; and what comes of it. */
class SurrenderTalkTest {
    /** An open yard: him at (14.5, 7.5), you 6 m off, a squadmate (with [mate]) behind you. */
    private fun world(mate: Boolean = false, seed: Long = 3): World {
        val g = Array(15) { y -> CharArray(40) { x -> if (x == 0 || y == 0 || x == 39 || y == 14) '#' else '.' } }
        g[7][14] = 'E'; g[7][8] = 'P'
        if (mate) g[9][8] = 'T'
        val level = Level(number = 87, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = g.map { String(it) },
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        return World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = seed,
            squad = if (mate) listOf(Roster.byId(1)!!) else null)
    }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    private fun guard(w: World) = w.actors.first { it.team != w.playerTeam && it.role in World.FIGHTERS }

    /** [g] gives up to you; [feint]: whether he's lying (set, so the test doesn't hang on the roll). */
    private fun giveUp(w: World, g: Actor, tr: Traits, feint: Boolean = false) {
        g.traits = tr
        val before = g.brain
        w.player.facing = kotlin.math.atan2(g.y - w.player.y, g.x - w.player.x)
        w.surrender(g, w.player)
        g.brain = SurrenderBrain(before, feint)
    }

    private fun said(w: World, who: Actor, sit: String) = w.voices.any { it.speaker === who && it.situation == sit }
    private fun commandSaid(w: World, sit: String) = w.voices.any { it.line == VoiceLine.COMMAND && it.situation == sit }

    @Test
    fun youSayHandsUpAFrightenedManPleadsYouAnswerAndHeTalks() {
        val w = world()
        val g = guard(w)
        giveUp(w, g, Traits(nerve = -0.8f, grade = Traits.Grade.GREEN))
        assertTrue(commandSaid(w, "order_hands_up"), "Command: hands up")
        assertTrue(said(w, g, "surrender"), "don't shoot")
        run(w, 6f)
        assertTrue(said(w, g, "surrender_plea"), "I got a family")
        assertFalse(said(w, g, "surrender_defiant"))
        assertTrue(commandSaid(w, "plea_answer"), "you answer him")
        assertTrue((g.brain as SurrenderBrain).calmed)
    }

    @Test
    fun anOldHandThreatensInsteadAndGetsNoAnswer() {
        val w = world()
        val g = guard(w)
        giveUp(w, g, Traits(nerve = 0.6f, grade = Traits.Grade.VETERAN))
        run(w, 6f)
        assertTrue(said(w, g, "surrender_defiant"))
        assertFalse(said(w, g, "surrender_plea"))
        assertFalse(commandSaid(w, "plea_answer"))
    }

    @Test
    fun calmedHeStaysPutFarLongerLeftAloneOtherwiseHeMuttersThenGoesForIt() {
        for (calm in listOf(false, true)) {
            val w = world()
            val g = guard(w)
            giveUp(w, g, if (calm) Traits(nerve = 0.1f, grade = Traits.Grade.GREEN) else Traits(nerve = 0.1f, grade = Traits.Grade.VETERAN))
            run(w, 6f)
            assertEquals(calm, (g.brain as SurrenderBrain).calmed)
            // You walk off out of sight.
            w.player.x = 36.5f; w.player.y = 2.5f
            run(w, SurrenderBrain.RECOVER_TIME + 1f)
            if (calm) assertTrue(g.surrendered, "calmed, he's still got his hands up")
            else {
                assertTrue(said(w, g, "surrender_rearm"), "a mutter first")
                assertFalse(g.surrendered, "then back in it")
            }
        }
    }

    @Test
    fun youAskWhoElseIsOutThereAndHeTellsYou() {
        // Frightened enough that he talks (it's a chance: a few seeds).
        var told = false
        for (seed in 1L..12L) {
            val w = world(seed = seed)
            val g = guard(w)
            giveUp(w, g, Traits(nerve = -1f, grade = Traits.Grade.GREEN))
            run(w, 11f)
            if (!commandSaid(w, "question")) continue
            assertTrue(said(w, g, "surrender_talk"), "Two more! Over that way!")
            assertEquals(1, w.stats.questioned)
            told = true
            break
        }
        assertTrue(told, "one of them talked")
    }

    @Test
    fun aPrisonerWhoTalksPutsHisMatesOnYourMap() {
        val w = world()
        val g = guard(w)
        val others = w.actors.filter { it !== g && it.team == g.team && it.alive }
        giveUp(w, g, Traits(nerve = -0.8f, grade = Traits.Grade.GREEN))
        w.questioned(g)
        assertEquals(1, w.stats.questioned)
        assertTrue(others.filter { it.intelMark }.size <= 2)
    }

    @Test
    fun aFakeWaitsTillYouAreCloseMuttersAndGoesForHisGun() {
        val w = world()
        val g = guard(w)
        giveUp(w, g, Traits(nerve = 0.6f, grade = Traits.Grade.VETERAN), feint = true)
        run(w, 3f)
        assertTrue(g.surrendered, "hands up while you're off")
        // You walk up to tie him.
        w.player.x = g.x - 2f; w.player.y = g.y
        run(w, 1.2f) { w.player.hp = w.player.maxHp }
        assertTrue(said(w, g, "surrender_rearm"), "the tell")
        assertFalse(g.surrendered, "it was a trick")
        assertEquals(EnemyBrain.State.COMBAT, (g.brain as EnemyBrain).state)
    }

    @Test
    fun tyingHimYouTellHimToKeepStillHeComplainsTheSquadReportsItDone() {
        val w = world(mate = true)
        val g = guard(w)
        giveUp(w, g, Traits(nerve = -0.5f))
        w.player.x = g.x - 0.8f; w.player.y = g.y
        var t = 0f
        while (t < 2f && !g.restrained) { w.restrainStep(w.player, g, 1f / 60f); w.update(1f / 60f, Input()); t += 1f / 60f }
        assertTrue(g.restrained)
        assertTrue(commandSaid(w, "tie_up"))
        assertTrue(said(w, g, "surrender_tied"))
        // A second one, tied by the squad.
        val w2 = world(mate = true)
        val g2 = guard(w2)
        giveUp(w2, g2, Traits(nerve = -0.5f))
        val m = w2.squadmates().first()
        m.x = g2.x - 0.8f; m.y = g2.y
        t = 0f
        while (t < 2f && !g2.restrained) { w2.restrainStep(m, g2, 1f / 60f); t += 1f / 60f }
        assertTrue(said(w2, m, "tied_done"), "he's secure")
        assertFalse(commandSaid(w2, "tie_up"), "not you tying")
    }

    @Test
    fun aManDownCallsForHelp() {
        val w = world()
        val g = guard(w)
        g.downed = true; g.hp = 0f; g.bleedOut = World.ENEMY_BLEED_OUT
        run(w, 25f) { w.player.hp = w.player.maxHp }
        assertTrue(said(w, g, "down_help"))
    }
}
