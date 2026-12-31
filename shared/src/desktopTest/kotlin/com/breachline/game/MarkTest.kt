package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Campaign
import com.breachline.game.core.Role
import com.breachline.game.core.World
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MarkTest {
    /** Dust Gate with every hostile moved far off, and the player facing east from an open spot. */
    private fun world(): World {
        val w = World(Campaign.DUST_GATE, seed = 3)
        for (a in w.actors) if (a.team != w.playerTeam) { a.x = 1f; a.y = 1f; a.alive = a.role != Role.DOG && a.alive }
        w.player.facing = 0f
        return w
    }

    /** Puts [a] [d] metres away, [deg] degrees off the way the player faces, where he can be seen. */
    private fun place(w: World, a: Actor, d: Float, deg: Float) {
        val r = Math.toRadians(deg.toDouble()).toFloat()
        a.x = w.player.x + cos(r) * d
        a.y = w.player.y + sin(r) * d
        a.seen = 1f  // in plain view
    }

    private fun hostiles(w: World) = w.actors.filter { it.alive && it.team != w.playerTeam && it.role == Role.RIFLEMAN }

    @Test
    fun lookingHisWayWithin40mIsEnoughToMark() {
        val w = world()
        val g = hostiles(w).first()
        place(w, g, 15f, 30f)
        if (!w.sightClear(w.player.x, w.player.y, g.x, g.y)) error("blocked")
        assertSame(g, w.markCandidate(), "30° off and 15 m: markable without aiming at him")
        place(w, g, 15f, 45f)
        assertNull(w.markCandidate(), "too far to the side")
        place(w, g, 42f, 0f)
        assertNull(w.markCandidate(), "too far away")
    }

    @Test
    fun behindCoverHeCanStillBeMarkedIfYouKnowWhereHeIs() {
        val w = world()
        val g = hostiles(w).first()
        // Find him a spot that way, behind a wall from you.
        val p = w.player
        var spot: Pair<Float, Float>? = null
        loop@ for (deg in 0 until 360 step 5) for (d in 8..30) {
            val r = Math.toRadians(deg.toDouble()).toFloat()
            val x = p.x + cos(r) * d; val y = p.y + sin(r) * d
            if (w.walkable(x, y) && !w.sightClear(p.x, p.y, x, y)) { spot = x to y; p.facing = r; break@loop }
        }
        val (x, y) = spot ?: error("no wall about")
        g.x = x; g.y = y; g.seen = 0f
        for (m in w.squadmates()) { m.x = 1f; m.y = 1f; m.alive = false }  // nobody else sees him
        assertNull(w.markCandidate(), "never seen: nothing to mark")
        g.lastSeenAt = w.time - 5f
        assertSame(g, w.markCandidate(), "seen a moment ago going behind the wall: markable")
        g.lastSeenAt = w.time - 30f
        assertNull(w.markCandidate(), "long gone: you don't know where he is now")
        g.revealTimer = 3f
        assertSame(g, w.markCandidate(), "a scout showed him to you")
    }

    @Test
    fun aSecondTapSwitchesTheMark() {
        val w = world()
        val (a, b) = hostiles(w).take(2)
        place(w, a, 10f, -10f)
        place(w, b, 12f, 15f)
        if (!w.sightClear(w.player.x, w.player.y, a.x, a.y) || !w.sightClear(w.player.x, w.player.y, b.x, b.y)) error("blocked")
        assertTrue(w.mark())
        val first = w.marked
        assertTrue(first === a || first === b)
        assertTrue(w.mark())
        val second = w.marked
        assertTrue(second !== first && (second === a || second === b), "the second tap moves the mark to the other one")
    }
}
