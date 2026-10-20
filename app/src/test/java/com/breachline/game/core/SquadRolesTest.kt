package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Squad roles, marking a target for the squad, and taking a guard down from behind. */
class SquadRolesTest {
    private fun world(rows: List<String>, primary: WeaponSpec = Arsenal.HORNET_MX) = World(
        Level(
            number = 89, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(primary, listOf(Attachment.SUPPRESSOR)), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 3,
    )

    private val yard = listOf(
        "##############################",
        "#............................#",
        "#..........E.................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#..........P.................#",
        "#.........TTT................#",
        "#............................#",
        "#.........................E..#",
        "##############################",
    )

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    @Test
    fun theSquadHasRolesAndNoSecondSniperIfYouAreOne() {
        val w = world(yard)
        assertEquals(listOf(SquadRole.SNIPER, SquadRole.POINTMAN, SquadRole.MEDIC), w.squadmates().map { it.squadRole })
        assertEquals(Arsenal.WRAITH_DMR.id, w.squadmates().first { it.squadRole == SquadRole.SNIPER }.weapon.spec.id)
        assertTrue(w.squadmates().all { it.weapon.spec.suppressed })
        val s = world(yard, Arsenal.HALCYON_338)
        assertFalse(s.squadmates().any { it.squadRole == SquadRole.SNIPER })
        assertTrue(s.squadmates().any { it.squadRole == SquadRole.GUNNER })
    }

    @Test
    fun youCanTakeDownAGuardFromBehindWithAnyWeapon() {
        val w = world(yard)
        val (g, far) = w.actors.filter { it.team != w.playerTeam }.sortedBy { it.y }
        w.squadmates().forEach { it.brain = null }
        g.brain = EnemyBrain(g.x, g.y, patrols = false)
        far.brain = EnemyBrain(far.x, far.y, patrols = false)
        g.facing = -PI_F / 2f // looking north, away from you
        far.facing = 0f
        val p = w.player
        p.x = g.x; p.y = g.y + 2.5f
        assertNull("too far", w.takedownTarget())
        p.y = g.y + 1f
        assertTrue(w.takedownTarget() === g)
        // Not from the front.
        g.facing = PI_F / 2f
        assertNull(w.takedownTarget())
        g.facing = -PI_F / 2f
        w.update(1f / 60f, Input().apply { takedown = true })
        assertFalse(g.alive)
        assertEquals(1, w.score.count(Merit.TAKEDOWN))
        run(w, 1f)
        assertFalse("nobody further off heard it", far.brain!!.alerted)
    }

    @Test
    fun aMarkedTargetInTheOpenIsShotByTheSniper() {
        val w = world(yard)
        val g = w.actors.filter { it.team != w.playerTeam }.minByOrNull { it.y }!!
        g.brain = null
        val p = w.player
        p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
        assertTrue(w.markCandidate() === g)
        w.update(1f / 60f, Input().apply { mark = true })
        assertTrue(w.marked === g)
        assertEquals(SquadRole.SNIPER, w.markedBy?.squadRole)
        run(w, 6f) { p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x) }
        assertFalse(g.alive)
        assertEquals(1, w.score.count(Merit.MARKED_KILL))
        assertNull(w.marked)
    }

    @Test
    fun withNoShotAMateSneaksUpBehindHim() {
        val w = world(listOf(
            "##########################",
            "#........................#",
            "#..........E.............#",
            "#........................#",
            "#........................#",
            "#####D####.......#########",
            "#...TTT..#.......#.......#",
            "#........#...P...#.......#",
            "##########################",
        ))
        val g = w.actors.single { it.team != w.playerTeam }
        g.brain = null
        g.facing = -PI_F / 2f
        val p = w.player
        p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
        w.update(1f / 60f, Input().apply { mark = true })
        val who = w.markedBy
        assertNotNull(who)
        run(w, 25f) { p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x); g.facing = -PI_F / 2f }
        assertFalse("taken down", g.alive)
        assertEquals(1, w.score.count(Merit.MARKED_KILL))
    }

    @Test
    fun theMedicPatchesPeopleUpFaster() {
        val w = world(yard)
        val medic = w.squadmates().first { it.squadRole == SquadRole.MEDIC }
        val other = w.squadmates().first { it.squadRole == SquadRole.POINTMAN }
        val down = w.squadmates().first { it.squadRole == SquadRole.SNIPER }
        w.applyDamage(down, down.hp + 10f, null, 0f, 0f)
        w.reviveStep(other, down, 0.5f)
        val slow = down.reviveProgress
        down.reviveProgress = 0f
        w.reviveStep(medic, down, 0.5f)
        assertTrue(down.reviveProgress > slow * 1.5f)
    }

    @Test
    fun playingLoudIsntPunished() {
        val w = world(yard)
        // Seen, over and over: no points lost for it (and the alarm isn't a penalty either).
        repeat(5) { w.spotted() }
        assertEquals(0, w.score.total)
        assertTrue(Merit.values().none { it.points < 0 && ("Alarm" in it.label || "Spotted" in it.label) })
    }
}
