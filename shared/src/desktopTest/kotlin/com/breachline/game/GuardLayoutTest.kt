package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Role
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Dust Gate's guards: different every run, but always guarding something, and never a bad start. */
class GuardLayoutTest {
    private fun hostiles(w: World) = w.actors.filter { it.team != w.playerTeam && it.role != Role.DOG }

    private fun run(w: World, seconds: Float) {
        var t = 0f
        while (t < seconds) { w.update(1f / 30f, Input()); t += 1f / 30f }
    }

    @Test
    fun everyRunPostsTheGuardsDifferently() {
        val layouts = (1L..12L).map { seed -> hostiles(World(Campaign.DUST_GATE, seed = seed)).map { floor(it.x).toInt() to floor(it.y).toInt() }.toSet() }
        for (i in layouts.indices) for (j in i + 1 until layouts.size) {
            val same = layouts[i].intersect(layouts[j]).size
            assertTrue(same < layouts[i].size * 0.75f, "runs $i and $j have $same of ${layouts[i].size} guards in the same spots")
        }
    }

    @Test
    fun everyGuardStandsSomewhereSensibleAndTheStartIsSafe() {
        for (seed in 1L..25L) {
            val w = World(Campaign.DUST_GATE, seed = seed)
            val p = w.player
            val hs = hostiles(w)
            assertTrue(hs.size in 26..42, "seed $seed: ${hs.size} guards")
            assertEquals(2, hs.count { it.role == Role.SNIPER }, "the two towers are always manned")
            assertEquals(2, hs.count { it.role == Role.HANDLER }, "two dog handlers")
            assertTrue(hs.count { it.role == Role.HEAVY } == 2, "a heavy in the HQ hall and one in the motor pool")
            for (e in hs) {
                assertTrue(w.walkable(e.x, e.y), "seed $seed: ${e.role} at ${e.x},${e.y} is in a wall")
                assertTrue(dist(e.x, e.y, p.x, p.y) > 25f || !w.sightClear(e.x, e.y, p.x, p.y), "seed $seed: ${e.role} at ${e.x},${e.y} sees the start")
            }
            // The ledger is always guarded: someone in the commander's office.
            assertTrue(hs.any { it.x in 75f..84f && it.y in 23f..31f }, "seed $seed: nobody in the commander's office")
            run(w, 4f)
            assertEquals(0, w.stats.alerts, "seed $seed: spotted at the start")
        }
    }

    @Test
    fun everyPatrolRoundCanBeWalked() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        for (p in Campaign.DUST_GATE.patrols) {
            for (k in p.points.indices) {
                val (ax, ay) = p.points[k]
                val (bx, by) = p.points[(k + 1) % p.points.size]
                assertTrue(w.walkable(ax + 0.5f, ay + 0.5f), "${p.name}: $ax,$ay is in a wall")
                assertNotNull(w.paths.find(ax, ay, bx, by, 60000), "${p.name}: no way from $ax,$ay to $bx,$by")
            }
        }
    }

    @Test
    fun whenOneOfAPairGoesMissingTheOtherNoticesAndGoesToLook() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val a = assertNotNull(hostiles(w).firstOrNull { (it.brain as? EnemyBrain)?.partner != null }, "a pair somewhere")
        val b = (a.brain as EnemyBrain).partner!!
        b.hp = 0f; b.alive = false
        w.voices.clear()
        var heard = false
        var t = 0f
        while (t < 10f) { w.update(1f / 30f, Input()); t += 1f / 30f; if (w.voices.any { it.speaker === a && it.line == VoiceLine.SEARCH }) heard = true }
        assertTrue(heard, "he calls out")
        assertTrue((a.brain as EnemyBrain).state != EnemyBrain.State.PATROL, "and goes to look")
    }

    @Test
    fun theShiftChangesWhileNobodyKnowsYoureThere() {
        val w = World(Campaign.DUST_GATE, seed = 5)
        run(w, World.SHIFT_FIRST + 32f)
        assertTrue(w.shiftChanges >= 1, "a change of shift")
        // Other missions keep the guards marked on their map, as before.
        val n = World(Campaign.NIGHT_TIDE, seed = 1)
        assertEquals(n.map.enemySpawns.size, n.actors.count { it.team != n.playerTeam && it.role != Role.DOG && !it.boarded })
    }
}
