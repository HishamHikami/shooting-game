package com.breachline.game.core
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.hypot
/**
 * Night Tide played start to finish on foot (no guards): walk to the hostage and cut her loose, set
 * each charge, get clear and DETONATE, walk her to the jetty and board the boat.
 */
class NightTideWalkthroughTest {
    private fun walk(w: World, gx: Float, gy: Float, label: String, maxT: Float = 120f) {
        val p = w.player
        var t = 0f
        var path = w.paths.find(floor(p.x).toInt(), floor(p.y).toInt(), floor(gx).toInt(), floor(gy).toInt())
        var idx = 0
        while (t < maxT && w.phase == Phase.PLAYING) {
            if (hypot(gx - p.x, gy - p.y) < 0.5f) break
            assertTrue("$label: no route", path != null)
            path!!
            var tx = gx; var ty = gy
            while (idx < path.size) {
                val wx = path[idx] % w.map.w + 0.5f; val wy = path[idx] / w.map.w + 0.5f
                if (hypot(wx - p.x, wy - p.y) < 0.4f && idx < path.size - 1) { idx++; continue }
                tx = if (idx == path.size - 1) gx else wx; ty = if (idx == path.size - 1) gy else wy; break
            }
            val d = hypot(tx - p.x, ty - p.y).coerceAtLeast(1e-3f)
            w.update(1f / 60f, Input().apply { moveX = (tx - p.x) / d * 0.85f; moveY = (ty - p.y) / d * 0.85f })
            t += 1f / 60f
        }
        assertTrue("$label: got there (at ${p.x},${p.y} for $gx,$gy, phase ${w.phase}, hp ${p.hp}, t $t)", hypot(gx - p.x, gy - p.y) < 0.6f)
    }
    private fun idle(w: World, s: Float) { var t = 0f; while (t < s && w.phase == Phase.PLAYING) { w.update(1f/60f, Input()); t += 1f/60f } }
    @Test fun theWholeMissionCanBeDoneOnFoot() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        val h = w.ops.hostage!!
        walk(w, h.x - 0.8f, h.y, "to the hostage"); idle(w, Ops.FREE_TIME + 0.5f)
        assertTrue(w.ops.hostageFreed)
        for ((i, c) in w.ops.charges.withIndex()) {
            walk(w, c.x, c.y, "to charge $i"); idle(w, Ops.PLANT_TIME + 0.3f)
            assertTrue("charge $i set", c.planted)
            assertTrue("she kept up", hypot(h.x - w.player.x, h.y - w.player.y) < 3f)
        }
        assertFalse("too close to blow them", w.ops.canDetonate)
        walk(w, 67.5f, 55.5f, "clear of the charges"); idle(w, 1f)
        assertTrue(w.ops.canDetonate)
        w.update(1f / 60f, Input().apply { detonate = true })
        assertTrue(w.ops.detonated)
        assertTrue(w.ops.readyToExfil())
        walk(w, w.map.extractX, w.map.extractY, "to the jetty")
        idle(w, 40f)
        assertEquals(Phase.WON, w.phase)
        assertTrue(h.boarded)
        assertEquals(1, w.score.count(Merit.HOSTAGE))
    }

    /** Ash Trail on foot: up the road, through the gate, to the safe, then up to the pad on the ridge. */
    @Test fun ashTrailCanBeDoneOnFoot() {
        val w = World(Campaign.ASH_TRAIL, seed = 3)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        walk(w, w.map.intelX + 0.8f, w.map.intelY, "to the safe")
        idle(w, Campaign.ASH_TRAIL.intelTime + 0.5f)
        assertTrue(w.intelTaken)
        walk(w, w.map.extractX, w.map.extractY, "to the pad")
        idle(w, 40f)
        assertEquals(Phase.WON, w.phase)
    }

    /** Riptide on foot: from the stern into the suite, then forward along the deck to the boat. */
    @Test fun riptideCanBeDoneOnFoot() {
        val w = World(Campaign.RIPTIDE, seed = 3)
        w.actors.filter { it.team != w.playerTeam && it.role != Role.HVT }.forEach { it.alive = false }
        val v = w.ops.hvt!!
        walk(w, v.x - 1.2f, v.y, "to the broker")
        // Tie him up (he's given up at gunpoint).
        w.surrender(v, w.player)
        walk(w, v.x - 0.6f, v.y, "beside him")
        idle(w, World.RESTRAIN_TIME + 0.5f)
        assertEquals(HvtState.CAPTURED, w.ops.hvtState)
        walk(w, w.map.extractX, w.map.extractY, "to the boat")
        idle(w, 40f)
        assertEquals(Phase.WON, w.phase)
        assertTrue(v.boarded)
    }

    /**
     * Whiteout on foot: down from the trees to lay a mine on the road, clear of it while the convoy comes
     * and stops on it, to the armoured truck's doors, hold for the helicopter, then out over the lake.
     * (The guards are cleared away as they come: this is about the route and the jobs.)
     */
    @Test fun whiteoutCanBeDoneOnFoot() {
        val w = World(Campaign.WHITEOUT, seed = 3)
        fun clear() = w.actors.filter { it.team != w.playerTeam && !it.boarded && it.role != Role.HVT }.forEach { it.alive = false }
        clear()
        val mine = w.convoy.mines[1]
        walk(w, mine.x, mine.y, "to the mine spot", maxT = 200f)
        idle(w, Convoy.MINE_TIME + 0.3f)
        assertTrue(mine.planted)
        assertFalse("still time before the convoy", w.convoy.started)
        // Somewhere off the road, a few metres back from the mine.
        val (cx, cy) = (0 until w.map.w * w.map.h).map { (it % w.map.w) to (it / w.map.w) }
            .filter { (x, y) -> w.map.tile(x, y) == Tile.SNOW && y < 74 && kotlin.math.abs(x - 88) < 8 }
            .minByOrNull { (x, y) -> kotlin.math.abs(y - 72) + kotlin.math.abs(x - 86) }!!
        walk(w, cx + 0.5f, cy + 0.5f, "clear of the road")
        var t = 0f
        while (!w.convoy.dismounted && t < 400f && w.phase == Phase.PLAYING) { w.update(1f / 30f, Input()); t += 1f / 30f }
        assertTrue(w.convoy.stopped)
        assertFalse(w.convoy.armoured.destroyed)
        clear()
        walk(w, w.convoy.doorX, w.convoy.doorY, "to the armoured truck's doors")
        t = 0f
        while (!w.convoy.cargoSecured && t < 10f) { clear(); w.update(1f / 30f, Input()); t += 1f / 30f }
        assertTrue(w.convoy.cargoSecured)
        t = 0f
        while (!w.convoy.holdDone && t < 120f && w.phase == Phase.PLAYING) { clear(); w.update(1f / 30f, Input()); t += 1f / 30f }
        assertTrue(w.convoy.holdDone)
        walk(w, w.map.extractX + 3.5f, w.map.extractY, "to the lake", maxT = 200f)
        t = 0f
        while (w.phase == Phase.PLAYING && t < 60f) { clear(); w.update(1f / 30f, Input()); t += 1f / 30f }
        assertEquals(Phase.WON, w.phase)
        assertEquals(1, w.score.count(Merit.TRIGGER))
    }
}
