package com.breachline.game.core

import org.junit.Assert.assertEquals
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
            val ih = lv.hints.filter { !it.danger }.minByOrNull { dist(it.x, it.y, m.intelX, m.intelY) }!!
            val d = dist(ih.x, ih.y, m.intelX, m.intelY)
            assertTrue("${lv.operation}: intel hint misses the intel", d < ih.r)
            assertTrue("${lv.operation}: intel hint gives it away", d > 1.5f)
        }
    }
}
