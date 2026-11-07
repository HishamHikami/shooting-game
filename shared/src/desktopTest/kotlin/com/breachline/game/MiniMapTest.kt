package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.siegeline.gfx.MotionEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiniMapTest {
    private fun hostiles(w: World) = w.actors.filter { it.alive && it.team != w.playerTeam && it.role != Role.HOSTAGE && it.role != Role.SCIENTIST }

    @Test
    fun aShotHeardPutsTheShooterOnTheMapAndHeFadesOut() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val map = MiniMap(2.75f)
        map.update(w)
        val near = hostiles(w).minByOrNull { com.breachline.game.core.dist(it.x, it.y, w.player.x, w.player.y) }!!
        val far = hostiles(w).first { com.breachline.game.core.dist(it.x, it.y, w.player.x, w.player.y) > MiniMap.HEAR_SHOTS + 5f }
        // Before anything happens, no one is shown.
        assertNull(map.contactLevel(near))
        near.x = w.player.x + 20f; near.y = w.player.y
        near.muzzleFlash = 0.05f
        far.muzzleFlash = 0.05f
        map.update(w)
        assertEquals(2, map.contactLevel(near), "a shot within earshot shows where it came from")
        assertNull(map.contactLevel(far), "a shot too far away isn't heard")
        // Quiet again: he stays, at his last known spot, until he fades.
        near.muzzleFlash = 0f
        w.time += 1f
        map.update(w)
        assertEquals(2, map.contactLevel(near))
        w.time += MiniMap.FADE + 0.5f
        map.update(w)
        assertNull(map.contactLevel(near))
    }

    @Test
    fun theThreatsTheArrowsShowAreOnTheMap() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val map = MiniMap(2.75f)
        val h = hostiles(w).first()
        w.threats[h] = 1
        map.update(w)
        assertEquals(1, map.contactLevel(h))
    }

    @Test
    fun tappingTheMinimapOpensTheMapAndAnyTapClosesIt() {
        val c = Controls(2.75f).apply { layout(2340, 1080) }
        val m = MiniMap(2.75f).apply { layout(2340f, 0f) }
        c.miniBox = m.box
        fun tap(x: Float, y: Float) {
            c.onTouch(MotionEvent(MotionEvent.ACTION_DOWN, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
            c.onTouch(MotionEvent(MotionEvent.ACTION_UP, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
        }
        tap(m.box.centerX(), m.box.centerY())
        assertTrue(c.mapOpen)
        // Anywhere, even where a stick or a button would be, just closes it.
        tap(300f, 900f)
        assertFalse(c.mapOpen)
        assertFalse(c.move.active)
    }
}
