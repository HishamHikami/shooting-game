package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.HvtBrain
import com.breachline.game.core.HvtState
import com.breachline.game.core.Input
import com.breachline.game.core.Pathfinder
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.Save
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ColdTrailTest {
    private val lv = Campaign.COLD_TRAIL

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds && w.phase == Phase.PLAYING) { w.update(1f / 30f, Input()); each(); t += 1f / 30f }
    }

    @Test
    fun itIsEarnedWhenTheWhiteoutCommanderEscapes() {
        assertTrue(lv in Campaign.sideMissions)
        assertEquals(Campaign.WHITEOUT.number, lv.sideOf)
        assertEquals(HvtState.ESCAPED, lv.trigger)
        assertEquals(lv, Campaign.level(lv.number))
    }

    @Test
    fun hisWholeRouteCanBeWalkedAndEveryoneCanReachTheHut() {
        val w = World(lv, seed = 5)
        val pf = Pathfinder(w.map)
        val pts = lv.trekRoute
        for ((a, b) in pts.zipWithNext()) assertNotNull(pf.find(a.first, a.second, b.first, b.second, 40000), "route $a -> $b")
        val p = w.player
        assertNotNull(pf.find(p.x.toInt(), p.y.toInt(), 143, 17, 40000), "you can reach the snowmobile")
        assertNotNull(pf.find(p.x.toInt(), p.y.toInt(), 108, 8, 40000), "you can reach the LZ")
        assertEquals(1, w.actors.count { it.role == Role.HVT })
        assertEquals(3, w.actors.count { it.role == Role.TEAMMATE } .coerceAtMost(3))
    }

    @Test
    fun heWalksHisRouteLeavingATrailAndGetsAwayIfNobodyStopsHim() {
        val w = World(lv, seed = 5)
        val h = w.actors.first { it.role == Role.HVT }
        val b = h.brain as HvtBrain
        val start = b.remaining(h)
        // You and the squad sit tight, far behind.
        run(w, 40f) { w.player.hp = w.player.maxHp }
        assertTrue(b.leg > 0, "he's moving along his route")
        assertTrue(w.trail.size > 20, "leaving tracks in the snow")
        assertTrue(b.remaining(h) < start)
        assertTrue(w.ops.goal()!!.contains("FROM THE BORDER"), w.ops.goal())
        run(w, 600f) { w.player.hp = w.player.maxHp; w.actors.filter { it.role == Role.TEAMMATE }.forEach { it.hp = it.maxHp } }
        assertEquals(HvtState.ESCAPED, w.ops.hvtState)
        assertEquals(Phase.LOST, w.phase, "he got away: the mission's lost")
    }

    @Test
    fun cornerHimAloneAndHeGivesUp() {
        val w = World(lv, seed = 5)
        val h = w.actors.first { it.role == Role.HVT }
        // His bodyguards are down.
        w.actors.filter { it.role == Role.RIFLEMAN && dist(it.x, it.y, h.x, h.y) < 4f }.forEach { w.applyDamage(it, 999f, w.player, 0f, 1f) }
        val p = w.player
        p.x = h.x - 3f; p.y = h.y; p.lastX = p.x; p.lastY = p.y; p.facing = 0f
        var t = 0f
        while (!h.surrendered && t < 20f) {
            p.x = h.x - 3f; p.y = h.y; p.facing = 0f
            w.update(1f / 30f, Input()); t += 1f / 30f
        }
        assertTrue(h.surrendered, "at gunpoint with his guards gone, he gives up")
    }

    @Test
    fun aCheckpointRemembersHowFarHeGot() {
        val w = World(lv, seed = 5)
        val h = w.actors.first { it.role == Role.HVT }
        run(w, 60f) { w.player.hp = w.player.maxHp }
        val leg = (h.brain as HvtBrain).leg
        assertTrue(leg >= 2)
        val back = World.fromSave(Save.decode(w.snapshot("X").encode())!!)
        val h2 = back.actors.first { it.role == Role.HVT }
        assertEquals(leg, (h2.brain as HvtBrain).leg)
        assertTrue(dist(h2.x, h2.y, h.x, h.y) < 0.1f)
    }
}
