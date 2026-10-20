package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2

class FlashlightTest {
    @Test
    fun theSwitchTurnsYourLightAndYourSquadsOnAndOff() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        assertTrue("on at night to start", w.player.lightOn)
        assertTrue(w.squadmates().all { it.lightOn })
        w.update(1f / 60f, Input().apply { light = true })
        assertFalse(w.player.lightOn)
        assertTrue(w.squadmates().none { it.lightOn })
        w.update(1f / 60f, Input().apply { light = true })
        assertTrue(w.player.lightOn)
        // By day you start with it off.
        assertFalse(World(Campaign.DUST_GATE, seed = 3).player.lightOn)
    }

    @Test
    fun inTheDarkYourLightGivesYouAway() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        val p = w.player
        val spot = (0 until w.map.w * w.map.h).map { (it % w.map.w) + 0.5f to (it / w.map.w) + 0.5f }
            .first { (x, y) -> w.map.tile(x.toInt(), y.toInt()) == Tile.ASPHALT && y in 30f..100f && !w.lights.lit(x, y) }
        p.x = spot.first; p.y = spot.second
        w.setLight(true, quiet = true)
        assertEquals(15f, w.spotRange(p, 15f), 1e-3f)
        w.setLight(false, quiet = true)
        assertEquals(Lights.NIGHT_SIGHT, w.spotRange(p, 15f), 1e-3f)
    }

    @Test
    fun inADarkRoomToo() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val box = w.power.boxes.first()
        w.power.cut(box, null, smashed = false)
        val i = w.power.circuit.indexOfFirst { it == 0 }
        val p = w.player
        p.x = i % w.map.w + 0.5f; p.y = i / w.map.w + 0.5f
        assertTrue(w.power.dark(p.x, p.y))
        assertEquals(Power.DARK_SIGHT, w.spotRange(p, 15f), 1e-3f)
        w.setLight(true, quiet = true)
        assertEquals(15f, w.spotRange(p, 15f), 1e-3f)
    }

    /** A guard 13 m off in the dark, looking your way: with your light on he sees you; off, he doesn't. */
    private fun seenFromAfar(lightOn: Boolean): Boolean {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        val p = w.player
        val g = w.actors.first { it.team != w.playerTeam && it.brain is EnemyBrain && it.role == Role.RIFLEMAN }
        w.actors.filter { it.team != w.playerTeam && it !== g }.forEach { it.alive = false }
        w.squadmates().forEach { it.alive = false }
        w.lights.searchlights.forEach { it.broken = true }
        // A dark open stretch of the container yard's lane.
        val (x, y) = (0 until w.map.w * w.map.h).map { (it % w.map.w) + 0.5f to (it / w.map.w) + 0.5f }
            .first { (x, y) ->
                y in 30f..100f && x + 13f < w.map.w &&
                    (0..13).all { k -> w.map.tile((x + k).toInt(), y.toInt()) == Tile.ASPHALT && !w.lights.lit(x + k, y) }
            }
        p.x = x; p.y = y
        g.x = x + 13f; g.y = y
        g.brain = EnemyBrain(g.x, g.y, patrols = false)
        g.facing = atan2(p.y - g.y, p.x - g.x)
        w.setLight(lightOn, quiet = true)
        var t = 0f
        while (t < 4f) {
            g.facing = atan2(p.y - g.y, p.x - g.x)
            w.update(1f / 60f, Input().apply { crouch = false })
            t += 1f / 60f
        }
        return (g.brain as EnemyBrain).awareness > 0.25f || g.brain!!.alerted
    }

    @Test
    fun aGuardLookingYourWaySpotsYourLightButNotYou() {
        assertTrue(seenFromAfar(lightOn = true))
        assertFalse(seenFromAfar(lightOn = false))
    }
}
