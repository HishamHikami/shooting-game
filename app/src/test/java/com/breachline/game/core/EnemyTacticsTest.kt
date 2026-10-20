package com.breachline.game.core

import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards fight from cover, keep you pinned, and send someone round the side. */
class EnemyTacticsTest {
    private fun range(vararg rows: String) = World(
        Level(
            number = 97, operation = "TEST", location = "", briefing = emptyList(), rows = rows.toList(), theme = Theme.CITY,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 4,
    )

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        val input = Input()
        while (t < seconds) { w.update(1f / 60f, input); each(); t += 1f / 60f }
    }

    private fun guards(w: World) = w.actors.filter { it.team != w.playerTeam }

    @Test
    fun aGuardDucksBehindCoverAndLeansOutToShoot() {
        val w = range(
            "####################",
            "#..................#",
            "#.......E..........#",
            "#.......cc.........#",
            "#..................#",
            "#..................#",
            "#..................#",
            "#..................#",
            "#..................#",
            "#........P.........#",
            "#..................#",
            "####################",
        )
        val p = w.player
        p.hp = 1e6f
        val e = guards(w).single()
        e.brain!!.onDamaged(w, e, p)
        var hidden = false
        var shot = false
        run(w, 6f) {
            if (e.crouching && !w.map.lineClear(e.x, e.y, p.x, p.y, Block.BULLET)) hidden = true
            if (e.muzzleFlash > 0f) shot = true
        }
        assertTrue("never hid behind the crates", hidden)
        assertTrue("never leaned out to shoot", shot)
    }

    @Test
    fun withYouDugInOneGuardGoesRoundTheSide() {
        val w = range(
            "##########################",
            "#........................#",
            "#.......E.......E........#",
            "#........................#",
            "#...cccccccccccccccccc...#",
            "#...c................c...#",
            "#...c................c...#",
            "#...c.......P........c...#",
            "#........................#",
            "#........................#",
            "#........................#",
            "##########################",
        )
        val p = w.player
        p.hp = 1e6f
        p.crouching = true
        val gs = guards(w)
        for (g in gs) g.brain!!.onDamaged(w, g, p)
        var flanked = false
        var sideShot = false
        var twoAtOnce = false
        run(w, 14f) {
            p.hp = 1e6f
            val flankers = gs.count { it.alive && (it.brain as EnemyBrain).tactic == EnemyBrain.Tactic.FLANK }
            if (flankers > 0) flanked = true
            if (flankers > 1) twoAtOnce = true
            // A shot from round the open side of the pocket (or inside it), not over the crates.
            if (gs.any { it.alive && it.y > 5f && w.map.lineClear(it.x, it.y, p.x, p.y, Block.BULLET) }) sideShot = true
        }
        assertTrue("nobody was sent round the side", flanked)
        assertTrue("one at a time", !twoAtOnce)
        assertTrue("the flanker never got a shot from the side", sideShot)
    }

    @Test
    fun aLoneGuardDoesntFlank() {
        val w = range(
            "##########################",
            "#........................#",
            "#..........E.............#",
            "#........................#",
            "#........................#",
            "#.........ccccc..........#",
            "#...........P............#",
            "#........................#",
            "##########################",
        )
        w.player.hp = 1e6f
        val e = guards(w).single()
        e.brain!!.onDamaged(w, e, w.player)
        run(w, 10f) { assertTrue((e.brain as EnemyBrain).tactic == EnemyBrain.Tactic.ENGAGE) }
    }
}
