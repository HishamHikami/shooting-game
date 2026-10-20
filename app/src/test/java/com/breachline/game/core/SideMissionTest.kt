package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SideMissionTest {
    private fun run(w: World, s: Float, input: Input = Input()) {
        var t = 0f
        while (t < s && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); t += 1f / 60f }
    }

    private fun wonNightTide(fate: HvtState): World {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        val v = w.ops.hvt!!
        when (fate) {
            HvtState.KILLED -> w.applyDamage(v, 500f, w.player, 1f, 0f)
            HvtState.ESCAPED -> w.ops.onHvtEscaped()
            HvtState.CAPTURED -> { v.surrendered = true; v.restrained = true; w.ops.update(0.1f) }
            HvtState.AT_LARGE -> {}
        }
        w.phase = Phase.WON
        return w
    }

    @Test
    fun howTheBrokerEndsDecidesTheSideMission() {
        assertEquals(listOf(Campaign.ASH_TRAIL), Campaign.sideEarnedBy(wonNightTide(HvtState.KILLED)))
        assertEquals(listOf(Campaign.RIPTIDE), Campaign.sideEarnedBy(wonNightTide(HvtState.ESCAPED)))
        assertEquals(emptyList<Level>(), Campaign.sideEarnedBy(wonNightTide(HvtState.CAPTURED)))
        // Lose the mission and nothing's earned.
        val lost = wonNightTide(HvtState.KILLED).apply { phase = Phase.LOST }
        assertEquals(emptyList<Level>(), Campaign.sideEarnedBy(lost))
    }

    @Test
    fun sideMissionsAreOnlySeenAfterLevelThree() {
        assertFalse(Campaign.sideMissionsVisible(setOf(1, 2), allOpen = false))
        assertTrue(Campaign.sideMissionsVisible(setOf(1, 2, 3), allOpen = false))
        assertFalse(Campaign.sideOpen(Campaign.ASH_TRAIL, emptySet(), allOpen = false))
        assertTrue(Campaign.sideOpen(Campaign.ASH_TRAIL, setOf(Campaign.ASH_TRAIL.number), allOpen = false))
        // They're not in the main campaign, but they can be loaded.
        assertTrue(Campaign.sideMissions.none { it in Campaign.levels })
        assertEquals(Campaign.RIPTIDE, Campaign.level(Campaign.RIPTIDE.number))
        assertTrue(Campaign.sideMissions.all { it.side })
    }

    @Test
    fun theCapturedBrokerComesOutOnTheBoat() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam && it.role != Role.HVT }.forEach { it.alive = false }
        val v = w.ops.hvt!!
        val h = w.ops.hostage!!
        v.surrendered = true; v.restrained = true
        h.captive = false; h.brain = EscortBrain()
        for (c in w.ops.charges) c.planted = true
        w.player.x = 67.5f; w.player.y = 60.5f
        w.update(1f / 60f, Input().apply { detonate = true })
        run(w, 0.2f)
        assertEquals(HvtState.CAPTURED, w.ops.hvtState)
        val p = w.player
        p.x = w.map.extractX; p.y = w.map.extractY
        for ((i, a) in listOf(h, v).withIndex()) { a.x = p.x - 1.5f - i; a.y = p.y; w.pushOut(a) }
        w.squadmates().forEachIndexed { i, m -> m.x = p.x - 2f - i * 0.6f; m.y = p.y + 1f; w.pushOut(m) }
        run(w, 60f)
        assertEquals(Phase.WON, w.phase)
        assertTrue(v.boarded)
        assertEquals(1, w.score.count(Merit.HVT_CAPTURED))
        assertEquals(emptyList<Level>(), Campaign.sideEarnedBy(w))
    }

    @Test
    fun ashTrailBurnsTheEvidenceOnceTheAlarmIsUp() {
        val w = World(Campaign.ASH_TRAIL, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
        val guard = w.actors.first { it.team != w.playerTeam && it.role == Role.RIFLEMAN }
        guard.brain = EnemyBrain(guard.x, guard.y, false)
        run(w, 1f)
        assertEquals(-1f, w.ops.burnLeft, 0f)
        // A guard calls it in.
        w.onGuardAlert(guard)
        run(w, World.RADIO_CALL + 0.5f)
        assertTrue(w.alarm)
        assertTrue(w.ops.burnLeft in 0f..Campaign.ASH_TRAIL.burnTime)
        assertTrue(w.ops.goal()!!.startsWith("THEY'RE BURNING IT"))
        run(w, Campaign.ASH_TRAIL.burnTime + 1f)
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun ashTrailWithTheDriveInHandTheFireDoesntMatter() {
        val w = World(Campaign.ASH_TRAIL, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        w.intelTaken = true
        w.ops.update(0.1f)
        assertTrue(w.ops.readyToExfil())
        assertEquals(-1f, w.ops.burnLeft, 0f)
    }

    @Test
    fun onRiptideTheBrokerMustBeTakenAndMustNotGetAway() {
        val w = World(Campaign.RIPTIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam && it.role != Role.HVT }.forEach { it.alive = false }
        assertFalse(w.ops.readyToExfil())
        assertTrue(w.ops.goal()!!.startsWith("TAKE THE BROKER"))
        // Dead counts.
        w.applyDamage(w.ops.hvt!!, 500f, w.player, 1f, 0f)
        assertTrue(w.ops.readyToExfil())

        val w2 = World(Campaign.RIPTIDE, seed = 3)
        w2.actors.filter { it.team != w2.playerTeam && it.role != Role.HVT }.forEach { it.alive = false }
        w2.emitNoise(w2.ops.hvt!!.x, w2.ops.hvt!!.y, 20f, NoiseKind.SHOT, w2.player)
        run(w2, 60f)
        assertEquals(HvtState.ESCAPED, w2.ops.hvtState)
        assertEquals(Phase.LOST, w2.phase)
    }

    @Test
    fun onRiptideTheBoatTakesYouOffTheBow() {
        val w = World(Campaign.RIPTIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        w.ops.onHvtKilled(w.player)
        val p = w.player
        p.x = w.map.extractX; p.y = w.map.extractY
        w.squadmates().forEachIndexed { i, m -> m.x = p.x - 1.5f - i * 0.7f; m.y = p.y + 0.5f; w.pushOut(m) }
        run(w, 60f)
        assertEquals(Phase.WON, w.phase)
        assertTrue(p.boarded)
    }

    @Test
    fun theSideMissionsStartSafe() {
        for (lv in Campaign.sideMissions) {
            val w = World(lv, seed = 1)
            val p = w.player
            // Nobody close who can see where you come in (on a ship, a guard behind a bulkhead is fine).
            for (e in w.actors.filter { it.team != w.playerTeam && it.alive }) {
                val d = dist(e.x, e.y, p.x, p.y)
                assertTrue("${lv.operation}: ${e.role} at ${e.x},${e.y} sees the start", d > 25f || !w.sightClear(e.x, e.y, p.x, p.y))
            }
            // And a few seconds standing there gets nobody's attention.
            var t = 0f
            while (t < 4f) { w.update(1f / 60f, Input()); t += 1f / 60f }
            assertTrue("${lv.operation}: spotted at the start", w.stats.alerts == 0)
        }
    }
}

class SideMissionSquadTest {
    @Test
    fun everyMissionBringsTheWholeSquad() {
        for (lv in Campaign.levels + Campaign.sideMissions) assertEquals(lv.operation, 3, World(lv, seed = 1).squadmates().size)
    }
}
