package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The view opens out as far as the gun in hand allows; opened out, you move slowly and see far ahead. */
class ZoomTest {
    private fun world(primary: WeaponSpec, vararg atts: Attachment) = World(
        Level(
            number = 90, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
            rows = listOf(
                "##################################################",
                "#................................................#",
                "#................................................#",
                "#...P............................................#",
                "#................................................#",
                "##################################################",
            ),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(primary, atts.toList()), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 1,
    ).also { w -> w.squadmates().forEach { it.alive = false } }

    private fun step(w: World, input: Input = Input()) = w.update(1f / 60f, input)

    @Test
    fun eachGunOpensTheViewAsFarAsItsOptics() {
        assertEquals(World.VIEW_WIDTH, Arsenal.VIPER_9.maxView, 0f)
        assertEquals(World.VIEW_WIDTH, Arsenal.MAUL_8.maxView, 0f)
        assertEquals(29f, Arsenal.KESTREL_AR.maxView, 0f)
        assertEquals(32f, Arsenal.KESTREL_AR.with(listOf(Attachment.SCOPE_2X)).maxView, 0f)
        assertEquals(36f, Arsenal.WRAITH_DMR.with(listOf(Attachment.SCOPE_8X)).maxView, 0f)
        assertEquals(38f, Arsenal.HALCYON_338.maxView, 0f)
        assertEquals(40f, Arsenal.LANCE_50.maxView, 0f)
    }

    @Test
    fun theViewButtonStepsOutAndBack() {
        val w = world(Arsenal.LANCE_50)
        val widths = (0 until 3).map { step(w, Input().apply { zoomStep = true }); w.viewWidth }
        assertEquals(listOf(33f, 40f, World.VIEW_WIDTH), widths)
    }

    @Test
    fun aPistolDoesntOpenOut() {
        val w = world(Arsenal.MAUL_8)
        w.player.weaponIndex = 1
        step(w, Input().apply { zoomStep = true })
        step(w, Input().apply { zoomScale = 3f })
        assertEquals(World.VIEW_WIDTH, w.viewWidth, 0f)
    }

    @Test
    fun aPinchStaysWithinWhatTheGunAllows() {
        val w = world(Arsenal.KESTREL_AR, Attachment.SCOPE_2X)
        step(w, Input().apply { zoomScale = 5f })
        assertEquals(32f, w.viewWidth, 0f)
        step(w, Input().apply { zoomScale = 0.01f })
        assertEquals(World.VIEW_WIDTH, w.viewWidth, 0f)
    }

    @Test
    fun openedOutYouWalkSlowlyAndRunningDropsIt() {
        val w = world(Arsenal.HALCYON_338)
        val p = w.player
        step(w, Input().apply { zoomStep = true; zoomStep = true })
        step(w, Input().apply { zoomStep = true })
        assertTrue(w.zoomedOut)
        val x0 = p.x
        val walk = Input().apply { moveX = 0.6f }
        repeat(30) { step(w, walk) }
        val slow = p.x - x0
        assertTrue("slow: $slow", slow < 3.1f * World.ZOOMED_SPEED * 0.5f + 0.05f)
        // Pushing the stick all the way to run puts the scope away.
        val run = Input().apply { moveX = 1f }
        repeat(40) { step(w, run) }
        assertFalse(w.zoomedOut)
        assertTrue(p.sprinting)
    }

    @Test
    fun switchingWeaponsPutsTheViewBack() {
        val w = world(Arsenal.LANCE_50)
        step(w, Input().apply { zoomStep = true })
        assertTrue(w.zoomedOut)
        step(w, Input().apply { switchWeapon = true })
        assertEquals(World.VIEW_WIDTH, w.viewWidth, 0f)
    }

    @Test
    fun pushingTheStickOutToFireDoesntDragTheAim() {
        val w = world(Arsenal.HALCYON_338)
        val p = w.player
        w.releaseToFire = false // pushing the stick out fires
        // Aim straight east, then push out to fire with the thumb drifting 6 degrees.
        val aimIn = Input().apply { aimX = 0.5f; aimY = 0f; aimLen = 0.5f }
        repeat(30) { step(w, aimIn) }
        val drift = rad(6f)
        val fire = Input().apply { aimX = kotlin.math.cos(drift); aimY = kotlin.math.sin(drift); aimLen = 1f }
        repeat(10) { step(w, fire) }
        assertEquals(0f, p.facing, rad(0.5f))
        // A big swing is a new aim.
        val swing = Input().apply { aimX = 0f; aimY = 1f; aimLen = 1f }
        repeat(30) { step(w, swing) }
        assertEquals(PI_F / 2f, p.facing, rad(1f))
    }

    @Test
    fun aCarefulShotWaitsUntilYouAreOnTarget() {
        val w = world(Arsenal.HALCYON_338)
        val p = w.player
        w.releaseToFire = false // pushing the stick out fires
        p.facing = 0f
        // Snap the stick round a quarter turn and push it out at once: no shot until you've turned.
        val fire = Input().apply { aimX = 0f; aimY = 1f; aimLen = 1f }
        step(w, fire)
        assertEquals(p.weapon.spec.magSize, p.weapon.mag)
        repeat(20) { step(w, fire) }
        assertEquals(p.weapon.spec.magSize - 1, p.weapon.mag)
    }

    @Test
    fun whatYouCanSeeYouCanHit() {
        assertTrue(Arsenal.KESTREL_AR.reach >= 40f)
        assertTrue(Arsenal.VIPER_9.reach >= 25f)
        assertEquals(Arsenal.BREAKER_12.range, Arsenal.BREAKER_12.reach, 0f)
    }

    @Test
    fun openedOutYouSeeFurtherAheadButNotToTheSides() {
        val w = world(Arsenal.LANCE_50)
        val p = w.player
        p.facing = 0f
        assertEquals(World.VIEW_RANGE, w.seeRange(p.x + 30f, p.y), 0f)
        step(w, Input().apply { zoomStep = true })
        step(w, Input().apply { zoomStep = true })
        assertTrue(w.seeRange(p.x + 30f, p.y) > 30f)
        assertEquals(World.VIEW_RANGE, w.seeRange(p.x, p.y + 30f), 0f)
    }
}
