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
    fun aMarkedTargetIsStalkedAndTakenDownByHandNotShotFromWhereTheyStand() {
        val w = world(yard)
        val g = w.actors.filter { it.team != w.playerTeam }.minByOrNull { it.y }!!
        g.brain = null
        // The other guard stands looking at the wall, out of it.
        val other = w.actors.first { it.team != w.playerTeam && it !== g }
        other.brain = null
        other.facing = 0f
        g.facing = -kotlin.math.PI.toFloat() / 2f // and he's looking north, away from us
        val p = w.player
        p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
        g.seen = 1f // in plain view: you can only mark who you can see
        assertTrue(w.markCandidate() === g)
        w.update(1f / 60f, Input().apply { mark = true })
        assertTrue(w.marked === g)
        val mate = w.markedBy!!
        val (sx, sy) = mate.x to mate.y
        // A moment later he's on his way, and the target's still standing: nobody fired from the start.
        run(w, 1.5f) {
            p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
            g.facing = kotlin.math.atan2(g.y - mate.y, g.x - mate.x) // looking away from him
        }
        assertTrue("not shot on the spot", g.alive)
        assertTrue("moving up", dist(mate.x, mate.y, sx, sy) > 0.5f)
        var shots = 0
        run(w, 30f) {
            p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
            g.facing = kotlin.math.atan2(g.y - mate.y, g.x - mate.x) // looking away from him
            if (mate.muzzleFlash > 0.01f) shots++
        }
        assertFalse("taken down", g.alive)
        assertEquals("by hand, not a shot", 0, shots)
        assertEquals(1, w.score.count(Merit.MARKED_KILL))
        assertNull(w.marked)
    }

    @Test
    fun aGuardWhoIsAlreadyFightingIsShotFromCover() {
        val w = world(yard)
        val g = w.actors.filter { it.team != w.playerTeam }.minByOrNull { it.y }!!
        val p = w.player
        // He's onto us.
        (g.brain as EnemyBrain).onDamaged(w, g, p)
        g.brain = object : Brain() { override val alerted get() = true }
        p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x)
        g.seen = 1f // in plain view: you can only mark who you can see
        w.update(1f / 60f, Input().apply { mark = true })
        assertEquals(SquadRole.SNIPER, w.markedBy?.squadRole)
    }

    @Test
    fun suppressedShotsSoundDifferent() {
        val w = world(yard)
        val p = w.player
        p.weapons[p.weaponIndex] = WeaponState(Arsenal.KESTREL_AR.with(listOf(Attachment.SUPPRESSOR)))
        w.tryFire(p)
        assertTrue(w.sounds.any { it.id == SoundId.SHOT_SUPPRESSED_HEAVY })
        assertFalse(w.sounds.any { it.id == SoundId.SHOT_RIFLE })
        w.sounds.clear()
        p.weapons[p.weaponIndex] = WeaponState(Arsenal.KESTREL_AR)
        p.cooldown = 0f
        w.tryFire(p)
        assertTrue(w.sounds.any { it.id == SoundId.SHOT_RIFLE })
        w.sounds.clear()
        p.weapons[p.weaponIndex] = WeaponState(Arsenal.VIPER_9.with(listOf(Attachment.SUPPRESSOR)))
        p.cooldown = 0f
        w.tryFire(p)
        assertTrue(w.sounds.any { it.id == SoundId.SHOT_SUPPRESSED })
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
        g.seen = 1f // in plain view: you can only mark who you can see
        w.update(1f / 60f, Input().apply { mark = true })
        val who = w.markedBy
        assertNotNull(who)
        run(w, 25f) { p.facing = kotlin.math.atan2(g.y - p.y, g.x - p.x); g.facing = -PI_F / 2f }
        assertFalse("taken down", g.alive)
        assertEquals(1, w.score.count(Merit.MARKED_KILL))
    }

    @Test
    fun aSneakingMateHidesWhileAGuardLooksHisWayAndGoesWhenHeLooksAway() {
        val w = world(listOf(
            "##########################",
            "#........................#",
            "#..........E.............#",
            "#...................E....#",
            "#.....c..................#",
            "#####D####.......#########",
            "#...TTT..#.......#.......#",
            "#........#...P...#.......#",
            "##########################",
        ))
        val (target, watcherG) = w.actors.filter { it.team != w.playerTeam }.sortedBy { it.y }
        target.brain = null
        watcherG.brain = null
        target.facing = -PI_F / 2f
        val p = w.player
        // Look at the target and mark him; the second guard is watching the doorway the mate comes out of.
        fun watchDoor() { watcherG.facing = kotlin.math.atan2(5.5f - watcherG.y, 5.5f - watcherG.x) }
        p.facing = kotlin.math.atan2(target.y - p.y, target.x - p.x)
        watchDoor()
        // Sneaking: the squad holds fire.
        w.command(Order.SILENT)
        target.seen = 1f // in plain view: you can only mark who you can see
        w.update(1f / 60f, Input().apply { mark = true })
        val mate = w.markedBy!!
        var closest = Float.MAX_VALUE
        run(w, 12f) {
            watchDoor(); target.facing = -PI_F / 2f
            p.facing = kotlin.math.atan2(target.y - p.y, target.x - p.x)
            closest = minOf(closest, dist(mate.x, mate.y, target.x, target.y))
        }
        assertTrue("he waited: still alive", target.alive)
        assertTrue("didn't push on towards him ($closest)", closest > 3f)
        assertTrue(mate.crouching)
        // The watcher turns away: the mate goes in.
        run(w, 20f) {
            watcherG.facing = 0f; target.facing = -PI_F / 2f
            p.facing = kotlin.math.atan2(target.y - p.y, target.x - p.x)
        }
        assertFalse("taken down once nobody was looking", target.alive)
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
