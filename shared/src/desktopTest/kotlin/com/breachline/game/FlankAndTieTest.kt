package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Loadout
import com.breachline.game.core.Order
import com.breachline.game.core.Roster
import com.breachline.game.core.Tile
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** FLANK DOOR and OTHER WAY never send anyone onto a live cable; squadmates tie guards who gave up. */
class FlankAndTieTest {
    private fun dustGate(): World {
        val w = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 1L, squad = Roster.ALL.take(3))
        for (a in w.actors) if (a.team != w.playerTeam) { a.hp = 0f; a.alive = false }
        return w
    }

    private fun run(w: World, seconds: Float, until: () -> Boolean = { false }) {
        val inp = Input()
        var t = 0f
        while (t < seconds && !until()) { w.update(1f / 30f, inp); t += 1f / 30f }
    }

    @Test
    fun everyFlankWaitsSomewhereSafeAndGetsThereUnhurt() {
        val probe = dustGate()
        val doors = probe.roofs.openings.filter { probe.map.tile(it.x, it.y) == Tile.DOOR }
        assertTrue(doors.size > 5)
        var tried = 0
        for (o in doors) {
            val w = dustGate()
            val px = o.x + 0.5f + o.dx * 1.5f
            val py = o.y + 0.5f + o.dy * 1.5f
            if (!w.safeSpot(px, py)) continue
            w.player.x = px; w.player.y = py
            for (m in w.squadmates()) { m.x = px + o.dx; m.y = py + o.dy }
            w.command(Order.FLANK)
            val f = w.flank ?: continue
            tried++
            assertTrue(w.safeSpot(f.waitX, f.waitY), "door (${o.x},${o.y}): the flank waits at ${f.waitX},${f.waitY}, on a hazard")
            val hp = f.mate.hp
            run(w, 40f) { dist(f.mate.x, f.mate.y, f.waitX, f.waitY) < 0.6f }
            assertTrue(dist(f.mate.x, f.mate.y, f.waitX, f.waitY) < 0.6f, "door (${o.x},${o.y}): ${f.mate.callsign} never got round to the other door")
            assertEquals(hp, f.mate.hp, "door (${o.x},${o.y}): ${f.mate.callsign} got hurt on the way")
        }
        assertTrue(tried >= 10, "only $tried flanks tried")
    }

    @Test
    fun aDoorWithALiveCableAcrossItIsNoWayInForAFlank() {
        // The barracks: a live cable and its puddle just outside the south door (41,64).
        val w = dustGate()
        w.player.x = 58.5f; w.player.y = 55.5f
        val plan = assertNotNull(w.flankPlan())
        assertTrue(plan.third.x != 41 || plan.third.y != 64, "the flank picked the door behind the live cable")
    }

    @Test
    fun aSquadmateTiesAGuardWhoGaveUp() {
        val w = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 1L, squad = Roster.ALL.take(3))
        val foes = w.actors.filter { it.team != w.playerTeam && it.alive }
        val g = foes.first()
        for (a in foes) if (a !== g) { a.hp = 0f; a.alive = false }
        val mate = w.squadmates().first()
        // You well away; a squadmate a few steps from him.
        w.player.x = g.x + 12f; w.player.y = g.y
        val spot = listOf(2f to 0f, -2f to 0f, 0f to 2f, 0f to -2f).map { (dx, dy) -> g.x + dx to g.y + dy }.first { (x, y) -> w.safeSpot(x, y) }
        for (m in w.squadmates()) { m.x = spot.first; m.y = spot.second }
        w.surrender(g, w.player)
        w.player.x = g.x + 12f
        val before = w.stats.captured
        run(w, 10f) { g.restrained }
        assertTrue(g.restrained, "nobody tied him")
        assertEquals(before + 1, w.stats.captured)
        assertTrue(w.squadmates().any { dist(it.x, it.y, g.x, g.y) < 1.5f }, "tied from across the map")
        assertTrue(mate.alive)
    }
}
