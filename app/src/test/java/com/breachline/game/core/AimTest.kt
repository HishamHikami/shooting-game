package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Aiming: lift to fire, fine and sticky aim, a spread that tightens as you steady, assist and hit marks. */
class AimTest {
    private fun world(primary: WeaponSpec = Arsenal.KESTREL_AR, guard: Boolean = false) = World(
        Level(
            number = 91, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
            rows = listOf(
                "##################################",
                "#................................#",
                "#................................#",
                "#...P..............${if (guard) "E" else "."}.............#",
                "#................................#",
                "#................................#",
                "##################################",
            ),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(primary), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 1,
    ).also { w ->
        w.squadmates().forEach { it.alive = false }
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
    }

    private fun step(w: World, input: Input = Input()) = w.update(1f / 60f, input)
    private fun stick(angle: Float, len: Float) = Input().apply { aimX = cos(angle) * len; aimY = sin(angle) * len; aimLen = len }
    private fun lift(angle: Float) = Input().apply { aimRelease = true; releaseX = cos(angle); releaseY = sin(angle) }

    @Test
    fun singleShotsFireWhenTheThumbLifts() {
        val w = world()
        val p = w.player
        p.weapon.mode = FireMode.SINGLE
        // Full push, held: nothing goes off while you line up.
        repeat(40) { step(w, stick(0.3f, 1f)) }
        assertEquals(0, w.stats.shots)
        step(w, lift(0.3f))
        assertEquals(1, w.stats.shots)
        assertEquals(0.3f, p.facing, rad(0.5f))
        repeat(10) { step(w) }
        assertEquals(1, w.stats.shots)
    }

    @Test
    fun automaticFiresPastTheRingAndLettingGoDoesntAddAShot() {
        val w = world()
        val p = w.player
        p.weapon.mode = FireMode.AUTO
        repeat(30) { step(w, stick(0f, 1f)) }
        val fired = w.stats.shots
        assertTrue(fired > 2)
        // Spraying, you can still steer it a little (the drift lock is only for the moment you push out).
        repeat(30) { step(w, stick(rad(4f) * (it + 1) / 30f, 1f)) }
        assertTrue(p.facing > rad(1f))
        val sprayed = w.stats.shots
        step(w, lift(0f))
        repeat(5) { step(w) }
        assertEquals(sprayed, w.stats.shots)
        // Aimed without reaching the ring, letting go fires one.
        repeat(20) { step(w, stick(0f, 0.5f)) }
        step(w, lift(0f))
        repeat(5) { step(w) }
        assertEquals(sprayed + 1, w.stats.shots)
    }

    @Test
    fun aSlowThumbMoveTurnsYouLessThanAQuickSwing() {
        val w = world()
        val p = w.player
        p.weapon.mode = FireMode.SINGLE
        repeat(20) { step(w, stick(0f, 0.8f)) }
        // Ten degrees over a second, slowly.
        repeat(60) { step(w, stick(rad(10f) * (it + 1) / 60f, 0.8f)) }
        repeat(20) { step(w, stick(rad(10f), 0.8f)) }
        assertTrue("fine: ${deg(p.facing)}", p.facing in rad(3f)..rad(6.5f))
        // A quick swing goes all the way.
        repeat(5) { step(w, stick(rad(10f) + rad(60f) * (it + 1) / 5f, 0.8f)) }
        repeat(30) { step(w, stick(rad(70f), 0.8f)) }
        assertEquals(rad(70f), p.facing, rad(0.5f))
    }

    @Test
    fun holdingStillTightensTheSpreadAndMovingOpensIt() {
        val w = world()
        val p = w.player
        step(w, stick(0f, 0.5f))
        val loose = w.spreadOf(p)
        repeat(40) { step(w, stick(0f, 0.5f)) }
        val steady = w.spreadOf(p)
        assertTrue("$loose -> $steady", steady < loose * 0.5f)
        repeat(30) { step(w, stick(0f, 0.5f).apply { moveY = 1f }) }
        assertTrue(w.spreadOf(p) > steady * 1.8f)
        // A shot shakes you off it.
        repeat(40) { step(w, stick(0f, 0.5f)) }
        val before = p.steady
        w.tryFire(p)
        assertTrue(p.steady < before)
    }

    @Test
    fun aTapSnapsOntoTheHostileInSightAndFires() {
        val w = world(guard = true)
        val p = w.player
        val g = w.actors.first { it.team != w.playerTeam }
        p.facing = 0.4f
        repeat(10) { step(w) } // see him
        assertNotNull(w.snapTarget(p))
        step(w, Input().apply { aimTap = true })
        assertEquals(1, w.stats.shots)
        assertEquals(atan2(g.y - p.y, g.x - p.x), p.facing, rad(0.5f))
    }

    @Test
    fun highAssistSettlesOntoHimAndOffLeavesTheAimAlone() {
        for (level in AimAssist.entries) {
            val w = world(guard = true)
            w.aimAssistLevel = level
            val p = w.player
            val g = w.actors.first { it.team != w.playerTeam }
            val at = atan2(g.y - p.y, g.x - p.x)
            p.facing = at + rad(4f)
            repeat(10) { step(w) }
            repeat(40) { step(w, stick(at + rad(4f), 0.5f)) }
            val off = deg(abs(angleDiff(p.facing, at)))
            when (level) {
                AimAssist.OFF -> assertEquals(4f, off, 0.3f)
                AimAssist.LOW -> assertTrue("low $off", off in 0.5f..3.5f)
                AimAssist.HIGH -> assertEquals(0f, off, 0.2f)
            }
        }
    }

    @Test
    fun yourHitsAndKillsAreMarkedWhereTheyLand() {
        val w = world(Arsenal.HALCYON_338, guard = true)
        val p = w.player
        val g = w.actors.first { it.team != w.playerTeam }
        w.applyDamage(g, 1f, p, 1f, 0f, zone = HitZone.TORSO)
        assertEquals(HitKind.HIT, w.hitMarks.last().kind)
        w.applyDamage(g, 1f, p, 1f, 0f, zone = HitZone.HEAD)
        assertEquals(HitKind.HEAD, w.hitMarks.last().kind)
        w.applyDamage(g, 999f, p, 1f, 0f, zone = HitZone.TORSO)
        assertEquals(HitKind.KILL, w.hitMarks.last().kind)
        assertTrue(w.sounds.any { it.id == SoundId.HITMARK_KILL })
        assertFalse(g.alive)
        repeat(30) { step(w) }
        assertTrue(w.hitMarks.isEmpty())
    }
}
