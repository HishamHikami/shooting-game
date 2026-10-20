package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nobody is waiting for you where a mission starts, and anyone onto you is marked even off screen. */
class StartTest {
    @Test
    fun youCanStandAtTheStartOfEveryMissionUnseen() {
        for (lv in Campaign.levels) {
            val w = World(lv, seed = 4)
            val p = w.player
            repeat(6 * 60) { w.update(1f / 60f, Input()) }
            assertEquals(lv.operation, p.maxHp, p.hp, 0f)
            assertEquals(lv.operation, 0, w.stats.alerts)
            assertFalse(lv.operation, w.underFire)
            for (a in w.actors) if (a.team != w.playerTeam) assertFalse("${lv.operation}: ${a.role} at ${a.x},${a.y}", a.brain?.alerted == true)
        }
    }

    private fun world(vararg rows: String) = World(
        Level(
            number = 91, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows.toList(),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 2,
    ).also { w -> w.squadmates().forEach { it.alive = false } }

    @Test
    fun aGuardOntoYouIsMarkedButNotOneBehindAWall() {
        val w = world(
            "##############################",
            "#............................#",
            "#.E.......................P..#",
            "#............................#",
            "#############.################",
            "#.E..........................#",
            "##############################",
        )
        val (a, b) = w.actors.filter { it.team != w.playerTeam }.sortedBy { it.y }
        a.brain!!.onDamaged(w, a, w.player)
        b.brain!!.onDamaged(w, b, w.player)
        repeat(12) { w.update(1f / 60f, Input()); w.player.hp = 100f }
        assertEquals(2, w.threats[a])
        assertTrue(w.underFire)
        assertFalse("behind the wall: no marker", b in w.threats)
    }
}
