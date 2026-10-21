package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoofsTest {
    @Test
    fun aRoomAndItsWallsAreOneBuilding() {
        val m = GameMap(listOf(
            "ddddddd",
            "d#####d",
            "d#...#d",
            "d#...Dd",
            "d#####d",
            "ddddddd",
        ), Theme.DESERT)
        val r = Roofs(m)
        assertEquals(1, r.count)
        assertEquals(0, r.at(3.5f, 3.5f))
        assertEquals(0, r.at(1.5f, 1.5f)) // the wall's under the roof too
        assertEquals(0, r.at(5.5f, 3.5f)) // and the door
        assertEquals(-1, r.at(0.5f, 0.5f))
        assertEquals(listOf(1, 1, 5, 4), r.bounds.toList())
    }

    @Test
    fun tinyPatchesOfFloorGetNoRoof() {
        val m = GameMap(listOf("ddddd", "dd.dd", "ddddd"), Theme.DESERT)
        assertEquals(0, Roofs(m).count)
    }

    @Test
    fun dustGateHasItsBuildingsRoofed() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        assertTrue(w.roofs.count >= 8)
        // The ledger is indoors; where you start and the parade ground aren't.
        val hq = w.roofs.at(w.map.intelX, w.map.intelY)
        assertTrue(hq >= 0)
        assertEquals(-1, w.roofs.at(w.map.playerX, w.map.playerY))
        assertEquals(-1, w.roofs.at(75.5f, 60.5f))
        // The comms shed is a building of its own.
        val shed = w.roofs.at(w.map.radioX, w.map.radioY)
        assertTrue(shed >= 0)
        assertNotEquals(hq, shed)
    }

    @Test
    fun everyLevelHasOrdersAndHintsOnTheMap() {
        for (lv in Campaign.levels + Campaign.sideMissions) {
            val m = GameMap(lv.rows, lv.theme)
            assertTrue(lv.tasks.any { !it.optional })
            assertTrue(lv.hints.isNotEmpty())
            for (h in lv.hints) assertTrue("${lv.operation}: ${h.label}", h.x in 0f..m.w.toFloat() && h.y in 0f..m.h.toFloat())
            // Some hint covers the intel, without sitting right on it.
            if (!m.hasIntel) continue
            val ih = lv.hints.filter { !it.danger }.minByOrNull { dist(it.x, it.y, m.intelX, m.intelY) }!!
            val d = dist(ih.x, ih.y, m.intelX, m.intelY)
            assertTrue("${lv.operation}: intel hint misses the intel", d < ih.r)
            assertTrue("${lv.operation}: intel hint gives it away", d > 1.5f)
        }
    }

    @Test
    fun doorsWindowsAndWeakWallsInTheOutsideWallShowFromAbove() {
        val m = GameMap(listOf(
            "ddddddddd",
            "d###w###d",
            "d#.....%d",
            "d#.....#d",
            "d###D###d",
            "ddddddddd",
        ), Theme.DESERT)
        val r = Roofs(m)
        fun at(x: Int, y: Int) = r.openings.firstOrNull { it.x == x && it.y == y }
        // The door faces out (south), the window north, the thin wall east.
        assertEquals(0 to 1, at(4, 4)!!.let { it.dx to it.dy })
        assertEquals(0 to -1, at(4, 1)!!.let { it.dx to it.dy })
        assertEquals(1 to 0, at(7, 2)!!.let { it.dx to it.dy })
        assertEquals(3, r.openings.size)
        // Doors are cut out of the roof; windows and weak walls are marked on it.
        assertTrue(Roofs.see(m.tile(4, 4)))
        assertFalse(Roofs.see(m.tile(4, 1)))
        assertFalse(Roofs.see(m.tile(7, 2)))
    }

    @Test
    fun everyRoofedBuildingCanBeSeenToHaveAWayIn() {
        for (lv in Campaign.levels + Campaign.sideMissions) {
            val w = World(lv, seed = 1)
            for (b in 0 until w.roofs.count) {
                assertTrue("${lv.operation}: building $b has no visible way in", w.roofs.openings.any { it.building == b })
            }
        }
    }
}
