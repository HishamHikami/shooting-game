package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostageGuardTest {
    private fun run(w: World, s: Float, input: Input = Input()) {
        var t = 0f
        while (t < s && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); t += 1f / 60f }
    }

    /** Night Tide, no guards, the hostage freed and with you in the warehouse office, the squad beside you. */
    private fun freed(): World {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        val h = w.ops.hostage!!
        val p = w.player
        p.x = h.x - 0.8f; p.y = h.y
        w.squadmates().forEachIndexed { i, m -> m.x = h.x - 3f; m.y = h.y - 1f + i; w.pushOut(m) }
        run(w, Ops.FREE_TIME + 0.3f)
        assertTrue(w.ops.hostageFreed)
        return w
    }

    @Test
    fun aSquadmateTakesHerSomewhereSafeAndStaysWithHer() {
        val w = freed()
        val h = w.ops.hostage!!
        w.update(1f / 60f, Input().apply { hostageOrder = true })
        val g = w.ops.hostageGuard
        assertNotNull(g)
        // The medic gets the job when there is one.
        assertEquals(SquadRole.MEDIC, g!!.squadRole)
        // You walk off; they stay put at the spot, her beside him.
        run(w, 6f, Input().apply { moveY = -1f })
        run(w, 6f)
        assertTrue("guard at his spot", dist(g.x, g.y, w.ops.guardX, w.ops.guardY) < 1.5f)
        assertTrue("she's with him", dist(h.x, h.y, g.x, g.y) < 3f)
        assertTrue("not following you", dist(h.x, h.y, w.player.x, w.player.y) > 6f)
        // Marked targets aren't his job while he's guarding.
        // Bring her back: they both come to you.
        w.update(1f / 60f, Input().apply { hostageOrder = true })
        assertNull(w.ops.hostageGuard)
        run(w, 15f)
        assertTrue("she came back", dist(h.x, h.y, w.player.x, w.player.y) < 3f)
    }

    @Test
    fun theSafeSpotIsHiddenFromTheGuardsRoundAbout() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        val h = w.ops.hostage!!
        h.captive = false
        h.brain = EscortBrain()
        // You've cleared the room she was held in.
        w.actors.filter { it.team != w.playerTeam && dist(it.x, it.y, h.x, h.y) < 8f }.forEach { it.alive = false }
        h.x = 60.5f; h.y = 88.5f // and she's out in the yard
        fun watchers(x: Float, y: Float) = w.actors.count {
            it.alive && it.team != w.playerTeam && it.role != Role.HVT && dist(it.x, it.y, x, y) < 30f && w.sightClear(it.x, it.y, x, y)
        }
        assertTrue("someone can see her where she is", watchers(h.x, h.y) > 0)
        assertTrue(w.ops.guardHostage())
        assertTrue(watchers(w.ops.guardX, w.ops.guardY) < watchers(h.x, h.y))
        assertTrue(dist(w.ops.guardX, w.ops.guardY, h.x, h.y) <= Ops.SAFE_SEARCH)
    }

    @Test
    fun ifHerGuardGoesDownSheHidesUntilYouCome() {
        val w = freed()
        val h = w.ops.hostage!!
        w.ops.guardHostage()
        val g = w.ops.hostageGuard!!
        run(w, 3f, Input().apply { moveY = -1f })
        run(w, 4f)
        w.applyDamage(g, 120f, null, 1f, 0f)
        run(w, 0.2f)
        assertNull(w.ops.hostageGuard)
        assertTrue(w.ops.hostageWaiting)
        val before = h.x to h.y
        run(w, 3f)
        assertEquals(before.first, h.x, 0.3f)
        // You get to her: she follows you again.
        w.player.x = h.x + 1f; w.player.y = h.y; w.pushOut(w.player)
        run(w, 0.3f)
        assertFalse(w.ops.hostageWaiting)
    }

    @Test
    fun withoutAFreedHostageThereIsNothingToGuard() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        assertFalse(w.ops.guardHostage())
        val dg = World(Campaign.DUST_GATE, seed = 3)
        assertFalse(dg.ops.guardHostage())
    }
}
