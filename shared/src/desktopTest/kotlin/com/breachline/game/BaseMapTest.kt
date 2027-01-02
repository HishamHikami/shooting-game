package com.breachline.game

import com.breachline.game.core.BaseLevel
import com.breachline.game.core.GameMap
import com.breachline.game.core.Pathfinder
import com.breachline.game.core.Place
import com.breachline.game.core.Tile
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The Base you walk round: every place is there, and you can get to everything in it. */
class BaseMapTest {
    private val map = GameMap(BaseLevel.rows, BaseLevel.level.theme, BaseLevel.furniture)
    private val paths = Pathfinder(map)
    private val sx = floor(BaseLevel.START_X).toInt()
    private val sy = floor(BaseLevel.START_Y).toInt()

    private fun reach(x: Float, y: Float, what: String) {
        val tx = floor(x).toInt(); val ty = floor(y).toInt()
        assertTrue(!map.tile(tx, ty).blocksMove, "$what at ($x, $y) stands on ${map.tile(tx, ty)}")
        assertNotNull(paths.find(sx, sy, tx, ty, 60000), "$what at ($x, $y) can't be walked to from the ops room")
    }

    @Test
    fun everyPlaceIsOnTheMapWithSomewhereToStand() {
        for (p in Place.entries) {
            val a = BaseLevel.area(p)
            assertTrue(BaseLevel.placeAt(a.cx, a.cy) == p || BaseLevel.spots[p]?.isNotEmpty() == true, "${p.label} has an area")
            assertTrue((BaseLevel.spots[p]?.size ?: 0) >= 3, "${p.label} has room for a group")
        }
        assertEquals(Place.OPS, BaseLevel.placeAt(BaseLevel.START_X, BaseLevel.START_Y), "you start in the ops room")
    }

    @Test
    fun everySpotAndEverythingYouCanUseCanBeWalkedTo() {
        for ((p, list) in BaseLevel.spots) for ((i, s) in list.withIndex()) {
            reach(s.x, s.y, "${p.label} spot $i")
            assertEquals(p, BaseLevel.placeAt(s.x, s.y), "${p.label} spot $i is in its place")
        }
        for (u in BaseLevel.uses) {
            reach(u.x, u.y, u.use.label)
            assertEquals(u.place, BaseLevel.placeAt(u.x, u.y), "${u.use.label} is in ${u.place.label}")
        }
        reach(BaseLevel.GATE_X, BaseLevel.GATE_Y, "the gate")
    }

    @Test
    fun theFurnitureIsSolidWhereItShouldBe() {
        val bed = BaseLevel.furniture.first { it.kind == com.breachline.game.core.Furn.BED }
        assertEquals(Tile.FIXTURE, map.tile(bed.x.toInt(), bed.y.toInt()), "you can't walk through your bed")
        val rug = BaseLevel.furniture.first { it.kind == com.breachline.game.core.Furn.RUG }
        assertTrue(!map.tile(rug.x.toInt() + 1, rug.y.toInt() + 1).blocksMove, "you walk over a rug")
    }

    @Test
    fun everySoldierHasARoomOfTheirOwnInTheFortressAndNoTwoAreAlike() {
        val owners = BaseLevel.rooms.map { it.owner }.filter { it.isNotEmpty() }
        assertEquals(com.breachline.game.core.Roster.ALL.map { it.callsign.lowercase() }.toSet(), owners.toSet(), "a room for each of the twelve")
        assertEquals(owners.size, owners.toSet().size, "one each")
        val looks = HashSet<String>()
        for (rm in BaseLevel.rooms) {
            assertTrue(rm.spots.size >= 3, "${rm.label} has room for a visitor")
            for ((i, sp) in rm.spots.withIndex()) {
                reach(sp.x, sp.y, "${rm.label} spot $i")
                assertEquals(rm, BaseLevel.roomAt(sp.x, sp.y), "${rm.label} spot $i is in the room")
            }
            if (rm.owner.isEmpty()) continue
            // What's in it, and in what colours: each room its own.
            val inside = BaseLevel.furniture.filter { rm.contains(it.x + it.w / 2f, it.y + it.h / 2f) || (it.kind == com.breachline.game.core.Furn.FLAG && it.x >= rm.l - 1 && it.x < rm.r + 1 && it.y >= rm.t - 1.5f && it.y < rm.b + 1.5f) }
            assertTrue(inside.any { it.kind == com.breachline.game.core.Furn.BED }, "${rm.label} has a bed")
            assertTrue(inside.any { it.kind == com.breachline.game.core.Furn.FLAG }, "${rm.label} has the flag from home")
            val key = inside.map { "${it.kind}:${it.tint}" }.sorted().joinToString()
            assertTrue(looks.add(key), "${rm.label} isn't a copy of another room")
        }
    }
}
