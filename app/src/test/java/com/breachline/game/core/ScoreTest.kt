package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** You're scored as a leader: the job, the squad and prisoners count far more than kills. */
class ScoreTest {
    private fun world() = World(
        Level(
            number = 92, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
            rows = listOf(
                "####################",
                "#..................#",
                "#........E.........#",
                "#..................#",
                "#..................#",
                "#..................#",
                "#........P.........#",
                "#.......TTT........#",
                "####################",
            ),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 3,
    )

    private fun guard(w: World) = w.actors.single { it.team != w.playerTeam }

    @Test
    fun killingAPrisonerCostsYouAndIsNoKill() {
        val w = world()
        val g = guard(w)
        w.surrender(g, w.player)
        w.applyDamage(g, 500f, w.player, 0f, 0f)
        assertEquals(1, w.score.count(Merit.PRISONER_KILLED))
        assertEquals(0, w.score.count(Merit.KILL))
        assertTrue(w.score.total < 0)
    }

    @Test
    fun takingHimAliveIsWorthMoreThanKillingHim() {
        val w = world()
        val g = guard(w)
        w.surrender(g, w.player)
        val p = w.player
        p.x = g.x; p.y = g.y + 0.8f
        repeat(((World.RESTRAIN_TIME + 0.2f) * 60).toInt()) { w.update(1f / 60f, Input()); p.x = g.x; p.y = g.y + 0.8f }
        assertEquals(1, w.score.count(Merit.CAPTURE))
        assertTrue(Merit.CAPTURE.points > Merit.KILL.points * 5)
    }

    @Test
    fun ordersCountButNotForSpammingThem() {
        val w = world()
        repeat(30) { w.command(Order.SPREAD) }
        assertEquals(Score.MAX_ORDERS, w.score.count(Merit.ORDER))
    }

    @Test
    fun hurtingYourOwnSquadCosts() {
        val w = world()
        val m = w.squadmates().first()
        w.applyDamage(m, 10f, w.player, 0f, 0f)
        assertEquals(1, w.score.count(Merit.FRIENDLY_FIRE))
        // Not once per pellet: one penalty for one mistake.
        w.applyDamage(m, 10f, w.player, 0f, 0f)
        assertEquals(1, w.score.count(Merit.FRIENDLY_FIRE))
    }

    @Test
    fun aSquadmateDownAndBackUp() {
        val w = world()
        guard(w).alive = false
        val m = w.squadmates().first()
        w.applyDamage(m, m.hp + 10f, null, 0f, 0f)
        assertEquals(1, w.score.count(Merit.SQUAD_DOWN))
        val p = w.player
        p.x = m.x + 0.6f; p.y = m.y
        w.squadmates().filter { it !== m }.forEach { it.brain = null }
        repeat(((World.REVIVE_TIME + 0.3f) * 60).toInt()) { w.update(1f / 60f, Input()) }
        assertEquals(1, w.score.count(Merit.REVIVE))
    }

    @Test
    fun theScoreSurvivesACheckpoint() {
        val w = world()
        w.award(Merit.CAPTURE)
        w.award(Merit.FRIENDLY_FIRE)
        val s = Save.decode(w.snapshot("TEST").encode())!!
        val back = Score().apply { load(s.score) }
        assertEquals(w.score.total, back.total)
    }

    @Test
    fun aCleanWinScoresTheMissionTheSquadAndStayingUnseen() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        val p = w.player
        w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
        w.squadmates().forEach { it.x = w.map.extractX; it.y = w.map.extractY + 1f }
        p.x = w.map.intelX + 0.6f; p.y = w.map.intelY
        repeat(6 * 60) { w.update(1f / 60f, Input()) }
        p.x = w.map.extractX; p.y = w.map.extractY
        w.squadmates().forEach { it.x = w.map.extractX; it.y = w.map.extractY + 1f }
        var t = 0f
        while (w.phase == Phase.PLAYING && t < 60f) { w.update(1f / 60f, Input()); t += 1f / 60f }
        assertEquals(Phase.WON, w.phase)
        assertEquals(1, w.score.count(Merit.INTEL))
        assertEquals(1, w.score.count(Merit.EXFIL))
        assertEquals(3, w.score.count(Merit.SQUAD_HOME))
        assertEquals(1, w.score.count(Merit.GHOST))
        assertTrue(w.score.total >= Score.SILVER)
    }
}
