package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deep Well: a surface and three floors under the mountain, joined by lifts and stairs. */
class DeepWellTest {
    private fun world() = World(Campaign.DEEP_WELL, seed = 1)

    private fun run(w: World, seconds: Float, input: Input = Input(), each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); each(); t += 1f / 60f }
    }

    /** Hostiles out of it, so a test isn't a firefight. */
    private fun quiet(w: World) = w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }

    private fun link(w: World, id: Char) = w.floors.links.first { it.id == id }

    /** Puts the player on the end of link [id] on floor named [floor]. */
    private fun standOn(w: World, id: Char, floor: String) {
        val l = link(w, id)
        val p = w.player
        if (w.floors.name(l.ax, l.ay) == floor) { p.x = l.ax; p.y = l.ay } else { p.x = l.bx; p.y = l.by }
        assertEquals(floor, w.floors.name(p.x, p.y))
    }

    @Test
    fun aBigMapOnFourFloorsJoinedBySevenLinks() {
        val w = world()
        assertTrue(w.map.w * w.map.h >= 2 * 150 * 120)
        assertTrue(w.floors.multi)
        assertEquals(setOf("SURFACE", "LEVEL 1 · SECURITY", "LEVEL 2 · LABS", "LEVEL 3 · HANGAR"),
            w.floors.links.flatMap { listOf(w.floors.name(it.ax, it.ay), w.floors.name(it.bx, it.by)) }.toSet())
        assertEquals("1234567".toList(), w.floors.links.map { it.id })
        for (l in w.floors.links) assertNotEquals("link ${l.id} joins two floors", l.regionA, l.regionB)
        // Three ways in from the surface.
        assertEquals(setOf('1', '2', '3'), w.floors.links.filter { l ->
            listOf(w.floors.name(l.ax, l.ay), w.floors.name(l.bx, l.by)) == listOf("SURFACE", "LEVEL 1 · SECURITY") ||
                listOf(w.floors.name(l.bx, l.by), w.floors.name(l.ax, l.ay)) == listOf("SURFACE", "LEVEL 1 · SECURITY")
        }.map { it.id }.toSet())
        assertTrue(w.actors.count { it.team != w.playerTeam } >= 40)
        assertEquals("SURFACE", w.floors.name(w.player.x, w.player.y))
    }

    @Test
    fun standingStillOnTheLiftTakesYouAndTheSquadDown() {
        val w = world()
        quiet(w)
        standOn(w, '1', "SURFACE")
        val p = w.player
        w.squadmates().forEachIndexed { i, m -> m.x = p.x + 1f + i * 0.6f; m.y = p.y + 2f }
        // Walking across it does nothing.
        run(w, 0.5f, Input().apply { moveX = 1f })
        assertEquals("SURFACE", w.floors.name(p.x, p.y))
        standOn(w, '1', "SURFACE")
        run(w, Floors.RIDE_TIME + 0.2f)
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(p.x, p.y))
        assertTrue(w.floors.fade > 0f)
        for (m in w.squadmates()) assertEquals("LEVEL 1 · SECURITY", w.floors.name(m.x, m.y))
        // Nobody comes out on top of anyone else.
        val all = w.squadmates() + p
        for (a in all) for (b in all) if (a !== b) assertTrue(dist(a.x, a.y, b.x, b.y) > 0.5f)
    }

    @Test
    fun aMateLeftBehindFindsHisWayDownByTheLifts() {
        val w = world()
        quiet(w)
        val mate = w.squadmates().first()
        w.squadmates().drop(1).forEach { it.alive = false }
        // You're down in the hangar; he's up in the trees.
        standOn(w, '6', "LEVEL 3 · HANGAR")
        w.player.x += 2f
        run(w, 150f) { }
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(mate.x, mate.y))
        assertTrue(dist(mate.x, mate.y, w.player.x, w.player.y) < 6f)
    }

    @Test
    fun aShotOnTheSurfaceIsntHeardUnderTheMountain() {
        val w = world()
        val below = w.actors.filter { it.team != w.playerTeam && w.floors.name(it.x, it.y) == "LEVEL 1 · SECURITY" }
        assertTrue(below.isNotEmpty())
        // Right over their heads.
        w.player.x = 60.5f; w.player.y = 55.5f
        w.sounds.clear()
        w.emitNoise(w.player.x, w.player.y, 200f, NoiseKind.SHOT, w.player)
        w.sound(SoundId.SHOT_RIFLE, 60.5f, 90.5f)
        assertTrue(w.sounds.isEmpty())
        run(w, 0.5f)
        assertTrue(below.none { it.brain?.alerted == true })
    }

    @Test
    fun theSiloLadderStaysShutUntilTheWayOutsOpen() {
        val w = world()
        quiet(w)
        assertFalse(link(w, '7').open)
        standOn(w, '7', "LEVEL 3 · HANGAR")
        run(w, Floors.RIDE_TIME * 2f)
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(w.player.x, w.player.y))
        assertTrue(w.toasts.any { it.text.contains("sealed") })
    }

    @Test
    fun fromTheTreesToTheHangarAndBackOutByTheLifts() {
        val w = world()
        quiet(w)
        val p = w.player
        // Down: the portal, the freight lift, the hangar lift.
        for ((id, floor) in listOf('1' to "SURFACE", '4' to "LEVEL 1 · SECURITY", '6' to "LEVEL 2 · LABS")) {
            standOn(w, id, floor)
            run(w, Floors.RIDE_TIME + 0.2f)
        }
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(p.x, p.y))
        assertNotNull(w.floors.firstStep(w.floors.regionAt(p.x, p.y), w.floors.regionAt(9f, 46f)))
    }
}
