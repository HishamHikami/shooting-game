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
        assertTrue("$label: got there", hypot(gx - p.x, gy - p.y) < 0.6f)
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
}
