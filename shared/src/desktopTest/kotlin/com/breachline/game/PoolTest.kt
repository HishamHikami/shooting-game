package com.breachline.game

import com.breachline.game.core.PoolAi
import com.breachline.game.core.PoolGame
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pool at the bar: the balls behave, the rules hold, and the squad can finish a game. */
class PoolTest {
    private fun sane(g: PoolGame) {
        for (b in g.balls) if (!b.down) {
            assertTrue(b.x in 0f..PoolGame.L && b.y in 0f..PoolGame.WIDTH, "ball ${b.n} on the table (${b.x}, ${b.y})")
            for (o in g.balls) if (o.n > b.n && !o.down) assertTrue(hypot(o.x - b.x, o.y - b.y) > PoolGame.R * 1.9f, "balls ${b.n} and ${o.n} apart")
        }
    }

    @Test
    fun aStraightPotDropsAndKeepsTheTurn() {
        val g = PoolGame(3L)
        // Clear the table but for the white and one ball lined up on the corner pocket.
        for (b in g.balls) if (b.n != 0 && b.n != 1 && b.n != 9) b.down = true
        g.balls[9].x = 0.4f; g.balls[9].y = 0.9f
        g.shoot(0f, 0.1f); g.runOut() // the break, played gently; it's done with
        val solid = g.balls[1]
        solid.x = 1.6f; solid.y = 0.6f; solid.down = false
        g.cue.x = 1.2f; g.cue.y = 0.2f; g.cue.down = false
        val shooter = g.turn
        val a = kotlin.math.atan2(solid.y - g.cue.y, solid.x - g.cue.x)
        // Aim through the ball's middle along the line to the far corner (both on the same line).
        val toPocket = kotlin.math.atan2(PoolGame.WIDTH - solid.y, PoolGame.L - solid.x)
        assertTrue(kotlin.math.abs(a - toPocket) < 0.05f, "lined up")
        g.shoot(a, 0.45f); g.runOut()
        val o = assertNotNull(g.last)
        assertTrue(1 in o.potted, "the one went down: ${o.potted}")
        assertNull(o.foul)
        assertEquals(PoolGame.Group.SOLIDS, g.group(shooter), "a solid gives solids")
        assertEquals(shooter, g.turn, "pot your own, shoot again")
    }

    @Test
    fun theWhiteDownIsAFoulAndTheOtherPlayerGetsItInHand() {
        val g = PoolGame(4L)
        g.shoot(0f, 0.6f); g.runOut()
        for (b in g.balls) if (b.n != 0) b.down = true
        g.cue.x = PoolGame.L - 0.2f; g.cue.y = PoolGame.WIDTH - 0.2f
        val shooter = g.turn
        g.shoot(kotlin.math.atan2(0.2f, 0.2f), 0.5f); g.runOut()
        assertNotNull(g.last?.foul)
        assertEquals(1 - shooter, g.turn)
        assertTrue(g.ballInHand)
        assertTrue(g.place(0.5f, 0.5f), "ball in hand goes where you put it")
    }

    @Test
    fun twoOfTheSquadPlayAWholeGameToTheBlack() {
        var finished = 0
        for (seed in 1L..6L) {
            val g = PoolGame(seed, (seed % 2).toInt())
            val rnd = Random(seed)
            val who = arrayOf("vega", "rook")
            var shots = 0
            while (g.winner == null && shots < 200) {
                if (g.ballInHand) PoolAi.placement(g).let { (x, y) -> assertTrue(g.place(x, y), "placed") }
                val s = PoolAi.shot(g, who[g.turn], rnd)
                g.shoot(s.angle, s.power); g.runOut()
                sane(g)
                shots++
            }
            if (g.winner != null) finished++
        }
        assertTrue(finished >= 5, "games end with someone on the black: $finished of 6")
    }
}
