package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun everySideMissionHasAShortcutHintedWithAQuestionMark() {
        // docs/LEVEL_DESIGN.md: a shortcut that costs something (a charge's noise, a crawl), marked "?".
        for (lv in Campaign.sideMissions) {
            val m = GameMap(lv.rows, lv.theme)
            val ways = (0 until m.h).flatMap { y -> (0 until m.w).filter { x -> m.tile(x, y) == Tile.THIN_WALL || m.tile(x, y) == Tile.VENT }.map { x -> x to y } }
            assertTrue("${lv.operation}: no thin wall to breach and nothing to crawl through", ways.isNotEmpty())
            assertTrue("${lv.operation}: no shortcut hinted with a ?", lv.hints.any { h ->
                !h.danger && h.label.endsWith("?") && ways.any { (x, y) -> dist(h.x, h.y, x + 0.5f, y + 0.5f) < h.r + 3f }
            })
        }
    }

    /** [rows] with each (x, y) in [at] walled up. */
    private fun walled(rows: List<String>, vararg at: Pair<Int, Int>) = rows.mapIndexed { y, row ->
        String(row.toCharArray().also { r -> for ((x, wy) in at) if (wy == y) r[x] = '#' })
    }

    @Test
    fun ashTrailsServiceGateIsAWayInOfItsOwn() {
        val lv = Campaign.ASH_TRAIL
        val front = arrayOf(48 to 52, 49 to 52, 50 to 52, 26 to 12, 27 to 12)
        val m = GameMap(walled(lv.rows, *front), lv.theme)
        assertEquals(Tile.DOOR, m.tile(78, 26))
        // With the front gate and the gap in the wall shut, the service gate still gets you to the safe...
        assertNotNull(Pathfinder(m).find(85, 26, m.intelX.toInt(), m.intelY.toInt(), 40000))
        // ...and it's the only other way in.
        val shut = GameMap(walled(lv.rows, *front, 78 to 26), lv.theme)
        assertNull(Pathfinder(shut).find(85, 26, shut.intelX.toInt(), shut.intelY.toInt(), 40000))
    }

    @Test
    fun aCrawlTakesYouUnderTheWireAtColdTrailAndIntoTheSuiteOnRiptide() {
        fun steps(lv: Level, sx: Int, sy: Int, gx: Int, gy: Int, crawl: Boolean) =
            Pathfinder(GameMap(lv.rows, lv.theme)).find(sx, sy, gx, gy, 40000, ducts = crawl)?.size ?: Int.MAX_VALUE
        // The culvert under the border fence: crouched, straight through; standing, the long way round by the gate.
        assertEquals(Tile.VENT, GameMap(Campaign.COLD_TRAIL.rows, Theme.SNOW).tile(128, 27))
        assertTrue(steps(Campaign.COLD_TRAIL, 126, 27, 130, 27, crawl = true) * 3 < steps(Campaign.COLD_TRAIL, 126, 27, 130, 27, crawl = false))
        // The air duct from the south deck into the owner's suite.
        assertEquals(Tile.VENT, GameMap(Campaign.RIPTIDE.rows, Theme.CITY).tile(33, 34))
        assertTrue(steps(Campaign.RIPTIDE, 33, 35, 33, 33, crawl = true) * 3 < steps(Campaign.RIPTIDE, 33, 35, 33, 33, crawl = false))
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
