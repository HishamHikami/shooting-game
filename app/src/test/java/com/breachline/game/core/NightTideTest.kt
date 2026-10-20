package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightTideTest {
    /** Night Tide with nobody hostile left standing (unless [keep] says so). */
    private fun quiet(seed: Long = 3, keep: (Actor) -> Boolean = { false }): World {
        val w = World(Campaign.NIGHT_TIDE, seed = seed)
        w.actors.filter { it.team != w.playerTeam && !keep(it) }.forEach { it.alive = false }
        return w
    }

    private fun run(w: World, seconds: Float, input: Input = Input()) {
        var t = 0f
        while (t < seconds && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); t += 1f / 60f }
    }

    @Test
    fun theLevelHasEverythingItNeeds() {
        val w = World(Campaign.NIGHT_TIDE, seed = 1)
        assertNotNull(w.ops.hostage)
        assertNotNull(w.ops.hvt)
        assertEquals(3, w.ops.charges.size)
        assertEquals(2, w.lights.searchlights.size)
        assertTrue(w.lights.lamps.size > 10)
        assertEquals(2, w.actors.count { (it.brain as? EnemyBrain)?.escort === w.ops.hvt })
        assertTrue(w.ops.hostage!!.captive)
        assertFalse(w.ops.hostage!!.active)
        assertTrue(Campaign.NIGHT_TIDE.night && Campaign.NIGHT_TIDE.rain && Campaign.NIGHT_TIDE.boatExfil)
    }

    @Test
    fun aCaptiveHostageIsNobodysTarget() {
        val w = World(Campaign.NIGHT_TIDE, seed = 2)
        val h = w.ops.hostage!!
        val guard = w.actors.first { it.team != w.playerTeam && it.brain is EnemyBrain }
        guard.x = h.x + 2f; guard.y = h.y; w.pushOut(guard)
        guard.facing = kotlin.math.atan2(h.y - guard.y, h.x - guard.x)
        assertFalse(w.canSee(guard, h, PI_F, 20f))
    }

    @Test
    fun cutTheHostageLooseAndSheFollows() {
        val w = quiet()
        val h = w.ops.hostage!!
        val p = w.player
        p.x = h.x + 0.6f; p.y = h.y; w.pushOut(p)
        run(w, Ops.FREE_TIME + 0.3f)
        assertTrue(w.ops.hostageFreed)
        assertTrue(h.active)
        assertTrue(h.brain is EscortBrain)
        // Walk off a few metres: she comes along.
        val input = Input().apply { moveX = -1f }
        run(w, 2f, input)
        run(w, 3f)
        assertTrue("she kept up", dist(h.x, h.y, p.x, p.y) < 3f)
    }

    @Test
    fun theHostageDyingLosesTheMission() {
        val w = quiet()
        val h = w.ops.hostage!!
        h.captive = false
        h.brain = EscortBrain()
        w.applyDamage(h, 500f, null, 1f, 0f)
        run(w, 0.1f)
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun chargesAreSetOneByOneAndOnlyBlownFromAfar() {
        val w = quiet()
        val p = w.player
        for (c in w.ops.charges) {
            p.x = c.x; p.y = c.y; w.pushOut(p)
            run(w, Ops.PLANT_TIME + 0.2f)
            assertTrue(c.planted)
        }
        assertEquals(3 * Merit.CHARGE.points, w.score.count(Merit.CHARGE) * Merit.CHARGE.points)
        assertTrue(w.ops.allPlanted)
        // Still standing by the last one: too close.
        assertFalse(w.ops.canDetonate)
        w.update(1f / 60f, Input().apply { detonate = true })
        assertFalse(w.ops.detonated)
        // From the road, well clear.
        p.x = 67.5f; p.y = 60.5f
        assertTrue(w.ops.canDetonate)
        w.update(1f / 60f, Input().apply { detonate = true })
        assertTrue(w.ops.detonated)
        // The containers are wrecks.
        val c = w.ops.charges.first()
        var wrecked = 0
        for (ty in c.y.toInt() - 3..c.y.toInt() + 3) for (tx in c.x.toInt() - 3..c.x.toInt() + 3) if (w.map.tile(tx, ty) == Tile.RUBBLE) wrecked++
        assertTrue(wrecked > 4)
    }

    @Test
    fun theBoatOnlyComesOnceTheJobsAreDoneAndWaitsForTheHostage() {
        val w = quiet()
        val p = w.player
        val h = w.ops.hostage!!
        p.x = w.map.extractX; p.y = w.map.extractY
        run(w, 1f)
        assertEquals(null, w.heli)
        // Jobs done: she's free and with us, the shipment's gone.
        h.captive = false
        h.brain = EscortBrain()
        h.x = p.x - 1.5f; h.y = p.y; w.pushOut(h)
        for (c in w.ops.charges) c.planted = true
        p.x = 67.5f; p.y = 60.5f
        w.update(1f / 60f, Input().apply { detonate = true })
        assertTrue(w.ops.detonated)
        p.x = w.map.extractX; p.y = w.map.extractY
        h.x = p.x - 1.5f; h.y = p.y; w.pushOut(h)
        w.squadmates().forEachIndexed { i, m -> m.x = p.x - 2f - i * 0.6f; m.y = p.y + 1f; w.pushOut(m) }
        val seen = HashSet<HeliPhase>()
        var t = 0f
        while (w.phase == Phase.PLAYING && t < 60f) {
            w.update(1f / 60f, Input())
            w.heli?.let { seen.add(it.phase) }
            t += 1f / 60f
        }
        assertTrue(w.heli!!.boat)
        assertEquals(Phase.WON, w.phase)
        assertTrue(h.boarded)
        assertEquals(1, w.score.count(Merit.HOSTAGE))
        assertTrue(seen.contains(HeliPhase.BOARDING))
    }

    @Test
    fun theBrokerGivesUpWhenHisGuardsAreGoneAndComesAlong() {
        val w = quiet { it.role == Role.HVT }
        val v = w.ops.hvt!!
        val p = w.player
        // Face him from a few metres, in plain view.
        p.x = v.x - 4f; p.y = v.y; w.pushOut(p)
        val input = Input().apply { aimX = 1f; aimY = 0f; aimLen = 0.5f }
        var t = 0f
        while (!v.surrendered && t < 10f) {
            input.aimX = v.x - p.x; input.aimY = v.y - p.y
            val l = kotlin.math.hypot(input.aimX, input.aimY); input.aimX /= l; input.aimY /= l
            w.update(1f / 60f, input); t += 1f / 60f
        }
        assertTrue(v.surrendered)
        assertTrue(w.ops.hvtIdentified)
        // Tie him: he's ours, and follows.
        p.x = v.x - 0.6f; p.y = v.y
        run(w, World.RESTRAIN_TIME + 0.5f)
        assertEquals(HvtState.CAPTURED, w.ops.hvtState)
        assertTrue(v.brain is EscortBrain)
    }

    @Test
    fun ifItGoesLoudTheBrokerRunsForTheShipAndGetsAway() {
        val w = quiet { it.role == Role.HVT }
        val v = w.ops.hvt!!
        w.emitNoise(v.x, v.y, 20f, NoiseKind.SHOT, w.player)
        run(w, 90f)
        assertEquals(HvtState.ESCAPED, w.ops.hvtState)
        assertEquals(1, w.score.count(Merit.HVT_ESCAPED))
    }

    @Test
    fun killingTheBrokerStillCountsForSomething() {
        val w = quiet { it.role == Role.HVT }
        w.applyDamage(w.ops.hvt!!, 500f, w.player, 1f, 0f)
        assertEquals(HvtState.KILLED, w.ops.hvtState)
        assertEquals(1, w.score.count(Merit.HVT_KILLED))
    }

    @Test
    fun inTheDarkGuardsOnlySeeYouUpClose() {
        val w = quiet()
        val p = w.player
        // A dark corner of the container yard, away from lamps and beams.
        val spot = (0 until w.map.w * w.map.h).map { (it % w.map.w) + 0.5f to (it / w.map.w) + 0.5f }
            .first { (x, y) -> w.map.tile(x.toInt(), y.toInt()) == Tile.ASPHALT && y > 30f && y < 100f && !w.lights.lit(x, y) }
        p.x = spot.first; p.y = spot.second
        w.setLight(false, quiet = true)
        assertEquals(Lights.NIGHT_SIGHT, w.spotRange(p, 15f), 1e-3f)
        // Under a lamp: seen as by day.
        val lamp = w.lights.lamps.first()
        p.x = lamp.x + 1f; p.y = lamp.y
        assertEquals(15f, w.spotRange(p, 15f), 1e-3f)
        // Cut the power and the lamp goes out.
        w.power.cut(w.power.boxes[lamp.box], p, smashed = false)
        assertFalse(w.lights.lit(lamp.x + 1f, lamp.y))
    }

    @Test
    fun aSearchlightBeamCallsTheGuardsAndCanBeShotOut() {
        val w = World(Campaign.NIGHT_TIDE, seed = 5)
        val s = w.lights.searchlights.first()
        val p = w.player
        // Stand in the middle of its beam.
        w.lights.update(0f)
        var put = false
        for (r in 8..18) {
            val x = s.x + kotlin.math.cos(s.angle) * r
            val y = s.y + kotlin.math.sin(s.angle) * r
            if (!w.map.walkable(x.toInt(), y.toInt()) || !w.lights.inBeam(s, x, y)) continue
            p.x = x; p.y = y; put = true; break
        }
        assertTrue(put)
        val before = w.stats.alerts
        w.lights.update(0.2f)
        assertTrue(w.stats.alerts > before)
        // Shoot the lamp: it's out.
        assertTrue(w.lights.shoot(s.x.toInt(), s.y.toInt(), p))
        assertFalse(w.lights.beamOn(s))
        assertEquals(1, w.score.count(Merit.SEARCHLIGHT))
    }

    @Test
    fun rainMuffledFootstepsDontCarry() {
        val dry = World(Campaign.DUST_GATE, seed = 1)
        val wet = World(Campaign.NIGHT_TIDE, seed = 1)
        assertFalse(dry.level.rain)
        assertTrue(wet.level.rain)
        assertTrue(World.RAIN_MUFFLE < 0.7f)
    }

    @Test
    fun aCheckpointKeepsTheJobsDone() {
        val w = quiet()
        val h = w.ops.hostage!!
        val p = w.player
        p.x = h.x + 0.6f; p.y = h.y; w.pushOut(p)
        run(w, Ops.FREE_TIME + 0.3f)
        val c = w.ops.charges[1]
        c.planted = true
        w.lights.searchlights[0].broken = true
        val back = World.fromSave(Save.decode(w.snapshot("TEST").encode())!!)
        assertTrue(back.ops.hostageFreed)
        assertTrue(back.ops.hostage!!.brain is EscortBrain)
        assertTrue(back.ops.charges[1].planted)
        assertFalse(back.ops.charges[0].planted)
        assertTrue(back.lights.searchlights[0].broken)
    }

    @Test
    fun everyoneStartsSafe() {
        val w = World(Campaign.NIGHT_TIDE, seed = 1)
        val p = w.player
        for (e in w.actors.filter { it.team != w.playerTeam && it.alive }) {
            assertTrue("${e.role} at ${e.x},${e.y} too close to the start", dist(e.x, e.y, p.x, p.y) > 20f)
        }
    }
}

class UnlockTest {
    @Test
    fun missionsOpenByCareerPointsNotByFinishingTheOneBefore() {
        val first = Campaign.levels.first()
        val second = Campaign.NIGHT_TIDE
        assertEquals(0, first.unlockScore)
        assertTrue(Campaign.unlocked(first, 0, allOpen = false))
        assertFalse(Campaign.unlocked(second, 0, allOpen = false))
        // Best scores on any missions count, added up; a negative best doesn't take points away.
        val career = Campaign.careerScore(mapOf(1 to 1500, 2 to -300))
        assertEquals(1500, career)
        assertFalse(Campaign.unlocked(second, career, allOpen = false))
        assertTrue(Campaign.unlocked(second, Campaign.careerScore(mapOf(1 to second.unlockScore)), allOpen = false))
        // While we're building, everything's open.
        assertTrue(Campaign.unlocked(second, 0, allOpen = true))
    }
}
