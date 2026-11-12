package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.HvtState
import com.breachline.game.core.Input
import com.breachline.game.core.Merit
import com.breachline.game.core.Pathfinder
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BranchingSideMissionsTest {
    private fun ended(lvNumber: Int, how: HvtState): List<Int> {
        val w = World(Campaign.level(lvNumber), seed = 3)
        w.phase = Phase.WON
        w.ops.load(listOf(0, how.ordinal, 1, 0, 0))
        return Campaign.sideEarnedBy(w).map { it.number }
    }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds && w.phase == Phase.PLAYING) { w.update(1f / 30f, Input()); each(); t += 1f / 30f }
    }

    @Test
    fun theCommandersFateDecidesTheNextMissionWhetherAtWhiteoutOrColdTrail() {
        val wo = Campaign.WHITEOUT.number
        val ct = Campaign.COLD_TRAIL.number
        assertEquals(listOf(ct), ended(wo, HvtState.ESCAPED))
        assertEquals(listOf(Campaign.SAFE_HOUSE.number), ended(wo, HvtState.CAPTURED))
        assertEquals(listOf(Campaign.DEAD_DROP.number), ended(wo, HvtState.KILLED))
        assertEquals(listOf(Campaign.SAFE_HOUSE.number), ended(ct, HvtState.CAPTURED))
        assertEquals(listOf(Campaign.DEAD_DROP.number), ended(ct, HvtState.KILLED))
        // The old branch is untouched.
        assertEquals(listOf(Campaign.ASH_TRAIL.number), ended(Campaign.NIGHT_TIDE.number, HvtState.KILLED))
    }

    @Test
    fun bothNewMapsCanBeCrossedToTheObjectiveAndTheLz() {
        for (lv in listOf(Campaign.SAFE_HOUSE, Campaign.DEAD_DROP)) {
            val w = World(lv, seed = 3)
            val pf = Pathfinder(w.map)
            val p = w.player
            assertTrue(w.map.hasIntel, lv.operation)
            assertNotNull(pf.find(p.x.toInt(), p.y.toInt(), w.map.intelX.toInt(), w.map.intelY.toInt(), 40000), "${lv.operation}: to the intel")
            assertNotNull(pf.find(p.x.toInt(), p.y.toInt(), w.map.extractX.toInt(), w.map.extractY.toInt(), 40000), "${lv.operation}: to the LZ")
            // Standing still at the start, nothing moves you.
            run(w, 5f)
            assertTrue(dist(p.x, p.y, p.lastX, p.lastY) < 0.01f && dist(p.x, p.y, w.map.playerX, w.map.playerY) < 0.6f, "${lv.operation}: you stay put")
        }
    }

    @Test
    fun civiliansScreamAndKillingOneCosts() {
        val w = World(Campaign.SAFE_HOUSE, seed = 3)
        val civ = w.actors.filter { it.role == Role.SCIENTIST }
        assertTrue(civ.size >= 10, "the town has people in it")
        assertTrue(civ.all { it.callsign == "CIVILIAN" })
        // You walk up armed in the lamplight: they scream, and a guard close by comes to look.
        val c = civ.first { dist(it.x, it.y, 48.5f, 46.5f) < 2f }
        val p = w.player
        p.x = c.x - 3f; p.y = c.y; p.lastX = p.x; p.lastY = p.y; p.facing = 1.6f
        w.voices.clear()
        run(w, 1f) { p.x = c.x - 3f; p.y = c.y }
        assertTrue(w.voices.isNotEmpty(), "they shout")
        // Shooting one is a penalty.
        w.applyDamage(c, 999f, p, 1f, 0f)
        assertEquals(1, w.score.count(Merit.CIVILIAN_KILLED))
    }

    @Test
    fun theSafeHousePapersBurnOnceTheAlarmGoesUp() {
        val w = World(Campaign.SAFE_HOUSE, seed = 3)
        w.raiseAlarmAt(w.player.x, w.player.y)
        run(w, Campaign.SAFE_HOUSE.burnTime + 2f) { w.player.hp = w.player.maxHp }
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun theCourierRunsForHisCarWhenItGoesLoud() {
        val w = World(Campaign.DEAD_DROP, seed = 3)
        val courier = w.actors.first { it.role == Role.HVT }
        assertTrue(dist(courier.x, courier.y, w.map.intelX, w.map.intelY) < 5f, "he waits by the drop")
        w.raiseAlarmAt(w.player.x, w.player.y)
        run(w, 90f) { w.player.hp = w.player.maxHp }
        assertEquals(HvtState.ESCAPED, w.ops.hvtState)
        assertEquals(Phase.PLAYING, w.phase, "losing him isn't losing the mission")
    }
}
