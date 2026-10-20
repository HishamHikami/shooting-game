package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hit zones and wounds; your side goes down instead of dying and can be dragged and revived; guards give up. */
class WoundsTest {
    private fun world(vararg rows: String) = World(
        Level(
            number = 94, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows.toList(),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 5,
    )

    private val yard = arrayOf(
        "####################",
        "#..................#",
        "#.....E............#",
        "#..................#",
        "#..................#",
        "#..................#",
        "#......P...........#",
        "#..................#",
        "#....ccccc.........#",
        "#..................#",
        "#..................#",
        "#.......TTT........#",
        "#..................#",
        "####################",
    )

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    private fun guards(w: World) = w.actors.filter { it.team != w.playerTeam }

    @Test
    fun headshotsOnlyNearTheMiddleAndLimbsAtTheEdges() {
        assertEquals(HitZone.HEAD, Damage.zone(0.1f, 0.05f))
        assertEquals(HitZone.TORSO, Damage.zone(0.1f, 0.5f))
        assertEquals(HitZone.TORSO, Damage.zone(0.5f, 0.05f))
        assertEquals(HitZone.ARM, Damage.zone(0.9f, 0.1f))
        assertEquals(HitZone.LEG, Damage.zone(0.9f, 0.9f))
        assertEquals(2f, HitZone.HEAD.mul, 0f)
    }

    @Test
    fun aLegWoundMakesYouLimp() {
        val w = world(*yard)
        val p = w.player
        val x0 = p.x
        w.moveActor(p, 0.5f, 0f)
        val sound = p.x - x0
        w.applyDamage(p, 10f, null, 0f, 0f, zone = HitZone.LEG)
        assertTrue(p.legWound)
        val x1 = p.x
        w.moveActor(p, 0.5f, 0f)
        assertEquals(sound * World.LIMP, p.x - x1, 0.01f)
    }

    @Test
    fun aSquadmateGoesDownThenBleedsOut() {
        val w = world(*yard)
        guards(w).forEach { it.alive = false }
        val m = w.squadmates().first()
        w.squadmates().filter { it !== m }.forEach { it.alive = false }
        w.applyDamage(m, m.hp + 10f, null, 0f, 0f)
        assertTrue(m.alive && m.downed)
        // You stay away; nobody else is left to help.
        w.player.x = 17.5f; w.player.y = 1.5f
        run(w, World.BLEED_OUT + 0.5f) { w.player.x = 17.5f; w.player.y = 1.5f }
        assertFalse(m.alive)
    }

    @Test
    fun overkillIsStillDead() {
        val w = world(*yard)
        val m = w.squadmates().first()
        w.applyDamage(m, m.hp + World.OVERKILL + 5f, null, 0f, 0f)
        assertFalse(m.alive)
    }

    @Test
    fun youCanPatchUpADownedMate() {
        val w = world(*yard)
        guards(w).forEach { it.alive = false }
        val m = w.squadmates().first()
        w.squadmates().filter { it !== m }.forEach { it.alive = false }
        w.applyDamage(m, m.hp + 10f, null, 0f, 0f)
        m.brain = null
        val p = w.player
        p.x = m.x + 0.6f; p.y = m.y
        run(w, World.REVIVE_TIME + 0.3f)
        assertFalse(m.downed)
        assertEquals(World.REVIVE_HP, m.hp, 0.5f)
        assertEquals(1, w.stats.revives)
    }

    @Test
    fun movingWithADownedMateDragsThemAlong() {
        val w = world(*yard)
        guards(w).forEach { it.alive = false }
        val m = w.squadmates().first()
        w.squadmates().filter { it !== m }.forEach { it.alive = false }
        w.applyDamage(m, m.hp + 10f, null, 0f, 0f)
        val p = w.player
        p.x = m.x + 0.6f; p.y = m.y
        w.update(1f / 60f, Input())
        assertTrue(p.dragging === m)
        val input = Input()
        input.moveY = -0.7f
        val y0 = m.y
        repeat(90) { w.update(1f / 60f, input) }
        assertTrue("pulled along: ${m.y} vs $y0", m.y < y0 - 1f)
        assertTrue(m.downed)
    }

    @Test
    fun theSquadDragsYouIntoCoverAndGetsYouUp() {
        val w = world(*yard)
        val e = guards(w).single()
        e.hp = 1e6f
        e.brain!!.onDamaged(w, e, w.player)
        val p = w.player
        w.applyDamage(p, p.hp + 10f, null, 0f, 0f)
        assertTrue(p.downed)
        assertEquals(Phase.PLAYING, w.phase)
        var hiddenWhenPatched: Boolean? = null
        run(w, 20f) {
            e.stunTimer = 5f // he can see, but he's not shooting
            e.hp = 1e6f
            if (hiddenWhenPatched == null && p.reviveProgress > 0f) hiddenWhenPatched = !w.map.lineClear(e.x, e.y, p.x, p.y, Block.BULLET)
        }
        assertFalse("back up", p.downed)
        assertTrue(p.alive)
        assertEquals(true, hiddenWhenPatched)
    }

    @Test
    fun withNobodyLeftToComeYouDie() {
        val w = world(*yard)
        w.squadmates().forEach { it.alive = false }
        w.applyDamage(w.player, w.player.hp + 10f, null, 0f, 0f)
        assertFalse(w.player.alive)
        assertEquals(Phase.LOST, w.phase)
    }

    private val standoff = arrayOf(
        "####################",
        "#..................#",
        "#........E.........#",
        "#..................#",
        "#..................#",
        "#..................#",
        "#........P.........#",
        "#..................#",
        "####################",
    )

    @Test
    fun aLoneWoundedGuardAtGunpointGivesUpAndCanBeTied() {
        val w = world(*standoff)
        val e = guards(w).single()
        val p = w.player
        e.hp = 40f
        e.brain!!.onDamaged(w, e, p)
        p.facing = -PI_F / 2f
        run(w, 6f) { p.hp = 100f; p.facing = -PI_F / 2f }
        assertTrue(e.surrendered)
        assertEquals(0, w.hostilesLeft)
        p.x = e.x; p.y = e.y + 0.8f
        run(w, World.RESTRAIN_TIME + 0.3f) { p.x = e.x; p.y = e.y + 0.8f }
        assertTrue(e.restrained)
        assertEquals(1, w.stats.captured)
        // A checkpoint remembers he's tied up.
        val saved = Save.decode(w.snapshot("TEST").encode())!!
        assertEquals(4 or 8, saved.actors.single { it.id == e.id }.flags and 12)
    }

    @Test
    fun aGuardWithFriendsAroundDoesntGiveUp() {
        val w = world(
            "####################",
            "#..................#",
            "#........EE........#",
            "#..................#",
            "#..................#",
            "#..................#",
            "#........P.........#",
            "#..................#",
            "####################",
        )
        val p = w.player
        guards(w).forEach { it.hp = 50f; it.brain!!.onDamaged(w, it, p) }
        run(w, 6f) { p.hp = 100f; p.facing = -PI_F / 2f }
        assertTrue(guards(w).none { it.surrendered })
    }

    @Test
    fun leftAloneHePicksHisGunBackUp() {
        val w = world(
            "####################",
            "#........E.........#",
            "#..................#",
            "#..................#",
            "#########D##########",
            "#........P.........#",
            "####################",
        )
        val e = guards(w).single()
        val p = w.player
        w.surrender(e, p)
        assertTrue(e.surrendered)
        w.squadmates().forEach { it.alive = false }
        // You go through the door and leave him to it.
        p.hp = 1e6f
        run(w, SurrenderBrain.RECOVER_TIME + 1f) { p.x = 15.5f; p.y = 5.5f }
        assertFalse("back in the fight", e.surrendered)
        assertTrue(e.brain is EnemyBrain)
    }
}
