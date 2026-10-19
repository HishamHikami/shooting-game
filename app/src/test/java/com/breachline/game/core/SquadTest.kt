package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** You lead; the squad follows your orders. */
class SquadTest {
    private fun range(vararg rows: String) = World(
        Level(
            number = 98, operation = "TEST", location = "", briefing = emptyList(), rows = rows.toList(), theme = Theme.CITY,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 6,
    )

    private val field = arrayOf(
        "##########################",
        "#........................#",
        "#..........E.............#",
        "#........................#",
        "#.......ccc..............#",
        "#........................#",
        "#..........T.T...........#",
        "#...........P............#",
        "#...........T............#",
        "#..........IX............#",
        "#........................#",
        "#........................#",
        "#........................#",
        "##########################",
    )

    private fun run(w: World, seconds: Float, input: Input = Input(), each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, input); each(); t += 1f / 60f }
    }

    @Test
    fun anOrderShowsOverYourHeadAndTheSquadAnswers() {
        val w = range(*field)
        w.actors.first { it.team != w.playerTeam }.alive = false
        w.command(Order.SPREAD)
        assertEquals(Emote.ORDER, w.player.emote)
        assertEquals("SPREAD", w.player.emoteText)
        run(w, 1.5f)
        assertTrue(w.squadmates().all { it.emote == Emote.OK })
        assertEquals(Order.SPREAD, w.squadMove)
    }

    @Test
    fun silentMeansHoldFireUntilYouOpenUp() {
        val w = range(*field)
        val e = w.actors.first { it.team != w.playerTeam }
        e.brain = null
        e.hp = 9999f
        w.command(Order.SILENT)
        var fired = false
        run(w, 2.5f) { if (w.squadmates().any { it.muzzleFlash > 0f }) fired = true }
        assertFalse("the squad fired while silent", fired)
        assertTrue(w.squadmates().all { it.crouching })
        // You fire: now they join in.
        w.player.facing = kotlin.math.atan2(e.y - w.player.y, e.x - w.player.x)
        w.tryFire(w.player)
        run(w, 2f) { if (w.squadmates().any { it.muzzleFlash > 0f }) fired = true }
        assertTrue("the squad never joined in", fired)
    }

    @Test
    fun holdStaysAndSpreadFansOut() {
        val w = range(*field)
        w.actors.first { it.team != w.playerTeam }.alive = false
        w.command(Order.HOLD)
        val start = w.squadmates().map { it.x to it.y }
        run(w, 2.5f, Input().apply { moveX = 1f })
        w.squadmates().forEachIndexed { i, m -> assertTrue("mate $i wandered", dist(m.x, m.y, start[i].first, start[i].second) < 1f) }

        fun spreadAfter(o: Order): Float {
            val v = range(*field)
            v.actors.first { it.team != v.playerTeam }.alive = false
            v.command(o)
            run(v, 4f)
            return v.squadmates().map { dist(it.x, it.y, v.player.x, v.player.y) }.average().toFloat()
        }
        val close = spreadAfter(Order.ON_ME)
        val wide = spreadAfter(Order.SPREAD)
        assertTrue("on me $close, spread $wide", wide > close + 0.8f)
    }

    @Test
    fun holdingTheyFightFromCover() {
        val w = range(*field)
        val e = w.actors.first { it.team != w.playerTeam }
        e.brain = null
        e.hp = 99999f
        w.command(Order.HOLD)
        var hidden = false
        var shot = false
        run(w, 6f) {
            for (m in w.squadmates()) {
                if (!w.map.lineClear(m.x, m.y, e.x, e.y, Block.BULLET)) hidden = true
                if (m.muzzleFlash > 0f) shot = true
            }
        }
        assertTrue("nobody took cover", hidden)
        assertTrue("nobody shot", shot)
    }

    @Test
    fun pushTakesPointAheadOfYou() {
        val w = range(*field)
        w.actors.first { it.team != w.playerTeam }.alive = false
        w.player.facing = -PI_F / 2f
        w.command(Order.PUSH)
        run(w, 3f)
        assertTrue(w.squadmates().count { it.y < w.player.y - 1f } >= 2)
    }
}
