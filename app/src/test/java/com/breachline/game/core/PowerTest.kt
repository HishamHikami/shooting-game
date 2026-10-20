package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fuse boxes light the rooms; cut one and it's dark. Live cables make water deadly. */
class PowerTest {
    private fun world() = World(
        Level(
            number = 95, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
            rows = listOf(
                "################",
                "#F.....E.......#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#..............#",
                "#......P.......#",
                "######D#########",
                "#dddddddddd~~zd#",
                "#dddddddddddddd#",
                "################",
            ),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 2,
    ).also { w -> w.squadmates().forEach { it.x = 13.5f; it.y = 13.5f; it.brain = null } }

    private fun guard(w: World) = w.actors.single { it.team != w.playerTeam }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    @Test
    fun theBoxLightsItsBuildingButNotOutside() {
        val w = world()
        val pw = w.power
        assertEquals(0, pw.circuit[w.map.index(10.5f, 9.5f)])
        assertEquals(-1, pw.circuit[w.map.index(5.5f, 12.5f)])
        assertFalse(pw.dark(10.5f, 9.5f))
        pw.cut(pw.boxes[0], null, smashed = false)
        assertTrue(pw.dark(10.5f, 9.5f))
        assertFalse("outside is daylight", pw.dark(5.5f, 12.5f))
    }

    @Test
    fun standingAtTheBoxPullsTheBreakerQuietly() {
        val w = world()
        val p = w.player
        p.x = 1.5f; p.y = 2.4f
        run(w, Power.CUT_TIME + 0.2f) { p.x = 1.5f; p.y = 2.4f }
        val b = w.power.boxes[0]
        assertFalse(b.on)
        assertFalse(b.broken)
    }

    @Test
    fun inTheDarkGuardsOnlySeeAsFarAsAFlashlight() {
        val w = world()
        val p = w.player
        assertEquals(15f, w.spotRange(p, 15f), 0f)
        w.power.load(listOf(false to false))
        assertEquals(Power.DARK_SIGHT, w.spotRange(p, 15f), 0f)
        // Firing a loud gun lights you up for a moment.
        p.muzzleFlash = 0.06f
        assertEquals(15f, w.spotRange(p, 15f), 0f)
    }

    @Test
    fun aGuardStaringAtYouAcrossALitRoomSpotsYouButNotInTheDark() {
        fun awarenessAfter(dark: Boolean): Float {
            val w = world()
            val e = guard(w)
            e.brain = EnemyBrain(e.x, e.y, patrols = false)
            if (dark) w.power.load(listOf(false to false))
            run(w, 1.5f) { e.facing = PI_F / 2f }
            return if ((e.brain as EnemyBrain).state == EnemyBrain.State.PATROL) e.brain!!.awareness else 1f
        }
        val lit = awarenessAfter(dark = false)
        val dark = awarenessAfter(dark = true)
        assertTrue("lit $lit", lit > 0.3f)
        assertTrue("dark $dark", dark < 0.05f)
    }

    @Test
    fun theNearestGuardPutsTheLightsBackOn() {
        val w = world()
        val p = w.player
        p.x = 3.5f; p.y = 13.5f // outside, out of sight
        val b = w.power.boxes[0]
        w.power.cut(b, p, smashed = false)
        assertFalse(b.on)
        run(w, 15f) { p.x = 3.5f; p.y = 13.5f }
        assertTrue("the guard flipped it back", b.on)
    }

    @Test
    fun aSmashedBoxStaysOff() {
        val w = world()
        val p = w.player
        p.x = 3.5f; p.y = 13.5f
        val b = w.power.boxes[0]
        w.power.cut(b, p, smashed = true)
        run(w, 15f) { p.x = 3.5f; p.y = 13.5f }
        assertFalse(b.on)
        assertTrue(w.power.dark(10.5f, 9.5f))
    }

    @Test
    fun aLiveCableMakesTheWaterDeadlyUntilThePowerIsCut() {
        val w = world()
        val pw = w.power
        assertTrue(pw.shocking[w.map.index(13.5f, 12.5f)])
        assertTrue("the water it's lying in", pw.shocking[w.map.index(11.5f, 12.5f)])
        assertTrue("guards and squad route round it", w.map.hazard[w.map.index(11.5f, 12.5f)])
        val m = guard(w)
        m.brain = null
        m.x = 11.5f; m.y = 12.5f
        run(w, 1f) { m.x = 11.5f; m.y = 12.5f }
        assertTrue("shocked: ${m.hp}", m.hp < m.maxHp - 25f)
        pw.cut(pw.boxes[0], null, smashed = false)
        assertFalse(pw.shocking[w.map.index(11.5f, 12.5f)])
        val hp = m.hp
        run(w, 1f) { m.x = 11.5f; m.y = 12.5f }
        assertEquals(hp, m.hp, 0.01f)
    }

    @Test
    fun aCheckpointRemembersTheLights() {
        val w = world()
        w.power.cut(w.power.boxes[0], null, smashed = true)
        val s = Save.decode(w.snapshot("TEST").encode())!!
        assertEquals(listOf(false to true), s.power)
    }
}
