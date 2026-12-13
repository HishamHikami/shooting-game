package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteoutTest {
    private fun run(w: World, s: Float, input: Input = Input()) {
        var t = 0f
        while (t < s && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); t += 1f / 60f }
    }

    /** Whiteout with no guards about (the convoy's crews and the reinforcements still ride in). */
    private fun quiet(seed: Long = 3): World {
        val w = World(Campaign.WHITEOUT, seed = seed)
        w.actors.filter { it.team != w.playerTeam && !it.boarded }.forEach { it.alive = false }
        return w
    }

    /** Skip ahead to the convoy setting off. */
    private fun go(w: World) {
        while (!w.convoy.started && w.phase == Phase.PLAYING) w.update(0.1f, Input())
    }

    @Test
    fun theConvoyIsReady() {
        val w = World(Campaign.WHITEOUT, seed = 1)
        assertTrue(w.convoy.active)
        assertEquals(3, w.convoy.trucks.size)
        assertEquals(3, w.map.mineSites.size)
        assertTrue(w.map.avalancheTiles.isNotEmpty())
        assertEquals(1, w.ops.charges.size)
        assertTrue(w.convoy.trucks.all { it.crew.isNotEmpty() && it.crew.all { a -> a.boarded } })
        assertTrue(w.ops.hvt!!.boarded)
        assertFalse(w.ops.readyToExfil())
        assertTrue(w.ops.goal()!!.startsWith("SET THE AMBUSH"))
    }

    @Test
    fun leftAloneItGetsThroughAndTheMissionIsLost() {
        val w = quiet()
        go(w)
        run(w, 90f)
        assertTrue(w.convoy.through)
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun theAlarmHurriesItUp() {
        val w = quiet()
        w.convoy.update(0.1f)
        val before = w.convoy.startIn
        val g = w.actors.first { it.team != w.playerTeam && it.boarded }
        g.boarded = false
        w.onGuardAlert(g)
        run(w, World.RADIO_CALL + 0.5f)
        assertTrue(w.alarm)
        assertTrue(before > Convoy.ALARM_START + 10f)
        assertTrue(w.convoy.startIn <= Convoy.ALARM_START || w.convoy.started)
        // You're told, so you know to make for the road.
        assertTrue(w.toasts.any { it.text.startsWith("They've warned the convoy") })
    }

    @Test
    fun withTheRelayCutNobodyCanWarnTheConvoy() {
        val w = quiet()
        w.convoy.update(0.1f)
        w.cutRadio(w.player)
        val before = w.convoy.startIn
        val g = w.actors.first { it.team != w.playerTeam && it.boarded }
        g.boarded = false
        w.onGuardAlert(g)
        run(w, World.RADIO_CALL + 0.5f)
        assertFalse(w.alarm)
        assertTrue(w.convoy.startIn > before - World.RADIO_CALL - 1f)
    }

    @Test
    fun aMineUnderTheLeadTruckStopsItAndEveryoneGetsOut() {
        val w = quiet()
        val m = w.convoy.mines[1]
        w.player.x = m.x; w.player.y = m.y + 3f
        w.player.x = m.x; w.player.y = m.y
        run(w, Convoy.MINE_TIME + 0.3f)
        assertTrue(m.planted)
        w.player.x = 60.5f; w.player.y = 60.5f
        go(w)
        run(w, 40f)
        assertTrue(m.blown)
        assertTrue(w.convoy.trucks[0].destroyed)
        assertTrue(w.convoy.stopped)
        assertFalse(w.convoy.armoured.destroyed)
        run(w, 2f)
        assertTrue(w.convoy.dismounted)
        // The armoured truck's crew and the commander are out.
        assertTrue(w.convoy.armoured.crew.all { !it.boarded })
        assertEquals(1, w.score.count(Merit.CONVOY_STOPPED))
    }

    @Test
    fun theAvalancheBuriesTheRoadAndStopsIt() {
        val w = quiet()
        go(w)
        run(w, 6f)
        w.chem.explode(w.map.avalancheX, w.map.avalancheY, 4f, 200f, w.player)
        assertTrue(w.convoy.avalancheDone)
        assertTrue(w.map.avalancheTiles.any { w.map.tiles[it] == Tile.DRIFT })
        run(w, 40f)
        assertTrue(w.convoy.stopped)
        assertFalse(w.convoy.through)
        assertFalse(w.convoy.armoured.destroyed)
        assertEquals(1, w.score.count(Merit.AVALANCHE))
    }

    @Test
    fun theBridgeBlownAheadOfItStopsIt() {
        val w = quiet()
        val c = w.ops.charges.first()
        w.player.x = c.x; w.player.y = c.y
        run(w, Ops.PLANT_TIME + 0.3f)
        assertTrue(c.planted)
        w.player.x = 80.5f; w.player.y = 60.5f
        assertTrue(w.ops.canDetonate)
        w.update(1f / 60f, Input().apply { detonate = true })
        assertTrue((96..112).any { w.map.tile(it, 80) == Tile.CHASM })
        go(w)
        run(w, 60f)
        assertTrue(w.convoy.stopped)
        assertFalse(w.convoy.through)
        assertFalse(w.convoy.armoured.destroyed)
    }

    @Test
    fun shootingUpTheLeadTruckStopsIt() {
        val w = quiet()
        go(w)
        run(w, 4f)
        val lead = w.convoy.trucks[0]
        while (!lead.destroyed) w.convoy.shot(lead, 40f)
        run(w, 2f)
        assertTrue(w.convoy.stopped)
        // The armoured truck barely notices rounds.
        val arm = w.convoy.armoured
        repeat(200) { w.convoy.shot(arm, 40f) }
        assertFalse(arm.destroyed)
    }

    @Test
    fun destroyingTheArmouredTruckBeforeTheCargoIsOutLosesIt() {
        val w = quiet()
        go(w)
        run(w, 12f)
        val arm = w.convoy.armoured
        w.convoy.blast(arm.x, arm.y, 5f, 99999f)
        run(w, 0.2f)
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun cutTheCargoOutThenHoldUntilTheHelicopter() {
        val w = quiet()
        go(w)
        run(w, 4f)
        val lead = w.convoy.trucks[0]
        while (!lead.destroyed) w.convoy.shot(lead, 40f)
        run(w, 3f)
        // Everyone who got out: gone (this is about the cargo).
        w.actors.filter { it.team != w.playerTeam && !it.boarded }.forEach { it.alive = false }
        w.player.x = w.convoy.doorX; w.player.y = w.convoy.doorY
        run(w, Convoy.CUT_TIME + 0.3f)
        assertTrue(w.convoy.cargoSecured)
        assertTrue(w.ops.goal()!!.startsWith("HOLD OUT"))
        assertFalse(w.ops.readyToExfil())
        run(w, 15f)
        assertTrue("first wave in", w.convoy.wavesSent >= 1)
        w.actors.filter { it.team != w.playerTeam && !it.boarded }.forEach { it.alive = false }
        w.player.x = w.convoy.doorX; w.player.y = w.convoy.doorY
        var t = 0f
        while (t < Campaign.WHITEOUT.holdTime && w.phase == Phase.PLAYING) {
            w.actors.filter { it.team != w.playerTeam && !it.boarded }.forEach { it.alive = false }
            w.update(0.05f, Input()); t += 0.05f
        }
        assertTrue(w.convoy.holdDone)
        assertEquals(3, w.convoy.wavesSent)
        assertTrue(w.ops.readyToExfil())
        assertEquals(1, w.score.count(Merit.HELD))
    }

    @Test
    fun withTheRelayCutFewerComeAndLater() {
        val w = quiet()
        w.cutRadio(w.player)
        go(w)
        run(w, 4f)
        val lead = w.convoy.trucks[0]
        while (!lead.destroyed) w.convoy.shot(lead, 40f)
        run(w, 3f)
        w.actors.filter { it.team != w.playerTeam && !it.boarded }.forEach { it.alive = false }
        w.player.x = w.convoy.doorX; w.player.y = w.convoy.doorY
        run(w, Convoy.CUT_TIME + 0.3f)
        run(w, 15f)
        assertEquals("no wave yet", 0, w.convoy.wavesSent)
    }

    @Test
    fun footprintsLeadAGuardToYou() {
        val w = quiet()
        val p = w.player
        // A guard on patrol, and you walk across the snow in front of him and away.
        val g = w.actors.first { it.team != w.playerTeam && it.boarded && it.role == Role.RIFLEMAN }
        w.squadmates().forEach { it.alive = false }
        p.x = 64.5f; p.y = 46.5f
        val input = Input().apply { moveY = 1f }
        var t = 0f
        while (t < 3f) { w.update(1f / 60f, input); t += 1f / 60f }
        p.x = 80.5f; p.y = 20.5f // gone, far off
        // Then he comes by, looking that way.
        g.boarded = false
        g.x = 60.5f; g.y = 50.5f; g.facing = 0f
        g.brain = EnemyBrain(g.x, g.y, patrols = false)
        assertTrue(w.prints.size > 3)
        run(w, 3f)
        val eb = g.brain as EnemyBrain
        assertTrue("he follows the trail", eb.trackTime > 0f)
    }

    @Test
    fun aWhiteoutCutsEveryonesSight() {
        val w = World(Campaign.WHITEOUT, seed = 1)
        assertEquals(0f, w.blizzard, 0f)
        w.time = World.BLIZZARD_PERIOD - World.BLIZZARD_LENGTH / 2f
        assertEquals(1f, w.blizzard, 1e-3f)
        assertEquals(World.BLIZZARD_SIGHT, w.weatherRange(20f), 1e-3f)
        assertEquals(0f, World(Campaign.DUST_GATE, seed = 1).apply { time = 60f }.blizzard, 0f)
    }

    @Test
    fun aCheckpointKeepsTheConvoy() {
        val w = quiet()
        w.convoy.mines[0].planted = true
        go(w)
        run(w, 4f)
        val lead = w.convoy.trucks[0]
        while (!lead.destroyed) w.convoy.shot(lead, 40f)
        run(w, 3f)
        val back = World.fromSave(Save.decode(w.snapshot("TEST").encode())!!)
        assertTrue(back.convoy.started)
        assertTrue(back.convoy.stopped)
        assertTrue(back.convoy.dismounted)
        assertTrue(back.convoy.trucks[0].destroyed)
        assertTrue(back.convoy.mines[0].planted)
        assertEquals(w.convoy.armoured.s, back.convoy.armoured.s, 0.01f)
        assertTrue(back.convoy.armoured.crew.filter { it.alive }.all { !it.boarded })
    }
}
