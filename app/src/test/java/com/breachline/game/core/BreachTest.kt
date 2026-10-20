package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rounds punch through doors and thin walls by calibre; doors get shot off, kicked in, or blown with a charge. */
class BreachTest {
    private fun world(middle: String, primary: WeaponSpec = Arsenal.VALKYRIE_762, tac: Tactical = Tactical.FRAG, playerRow: Int = 2) = World(
        Level(
            number = 96, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
            rows = listOf(
                "##########",
                "#........#",
                if (playerRow == 2) "#...P....#" else "#........#",
                if (playerRow == 3) "#...P....#" else "#........#",
                middle,
                "#........#",
                "#...E....#",
                "#........#",
                "##########",
            ),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(primary), Build(Arsenal.VIPER_9), tac, Tactical.FLASH),
        seed = 1,
    ).also { w ->
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
        w.player.facing = PI_F / 2f // facing south, at the guard
    }

    private fun guard(w: World) = w.actors.single { it.team != w.playerTeam }

    /**
     * The most damage one shot straight at the guard does, out of a few (so the weapon's spread can't
     * make it miss); or with [weakest], the least of the shots that hit (hit zones make shots vary).
     */
    private fun shot(w: World, weapon: Int = 0, tries: Int = 6, weakest: Boolean = false): Float {
        val p = w.player
        val e = guard(w)
        p.weaponIndex = weapon
        var best = 0f
        var least = Float.MAX_VALUE
        repeat(tries) {
            p.cooldown = 0f
            p.bloom = 0f
            p.weapon.mag = p.weapon.spec.magSize
            e.hp = e.maxHp
            e.alive = true
            assertTrue(w.tryFire(p))
            best = maxOf(best, e.maxHp - e.hp)
            if (e.maxHp - e.hp > 0f) least = minOf(least, e.maxHp - e.hp)
        }
        return if (weakest) (if (least == Float.MAX_VALUE) 0f else least) else best
    }

    @Test
    fun aRifleRoundGoesThroughADoorAndLosesSomeOfItsPunch() {
        val open = shot(world("##########"))
        // (A wall in the way: nothing gets through.)
        assertEquals(0f, open, 0f)
        val through = shot(world("####D#####"), weakest = true)
        val clear = shot(world("#........#"), weakest = true)
        assertTrue("7.62 should get through a door", through > 0f)
        assertTrue("but weaker than in the open: $through vs $clear", through < clear)
    }

    @Test
    fun aPistolRoundStopsAtADoor() {
        // One shot: a few more and the door itself comes apart.
        assertEquals(0f, shot(world("####D#####"), weapon = 1, tries = 1), 0f)
        assertTrue(shot(world("#........#"), weapon = 1) > 0f)
    }

    @Test
    fun thinWallsStopLightRoundsButNotTheFifty() {
        assertEquals(0f, shot(world("####%#####", Arsenal.KESTREL_AR)), 1f)
        assertTrue(shot(world("####%#####", Arsenal.LANCE_50)) > 50f)
        // A real wall stops even the .50.
        assertEquals(0f, shot(world("##########", Arsenal.LANCE_50)), 0f)
    }

    @Test
    fun aCloseShotgunBlastTakesTheDoorOff() {
        val w = world("####D#####", Arsenal.BREAKER_12, playerRow = 3)
        val door = w.map.door(4, 4)!!
        shot(w, tries = 1)
        assertTrue(door.destroyed)
    }

    @Test
    fun kickingADoorFloorsWhoeverIsBehindIt() {
        val w = world("####D#####")
        val e = guard(w)
        e.x = 4.5f; e.y = 5.3f
        val p = w.player
        p.x = 4.5f; p.y = 3.6f
        p.sprinting = true
        w.openDoor(w.map.door(4, 4)!!, p)
        assertTrue(e.stunTimer > 1f)
        assertTrue(e.hp < e.maxHp)
        assertTrue("thrown away from the door", e.kvy > 0f)
    }

    @Test
    fun aBreachingChargeBlowsAHoleAndStunsTheRoomBeyond() {
        val w = world("####%#####", tac = Tactical.BREACH, playerRow = 3)
        val p = w.player
        val e = guard(w)
        assertNull("sealed off before", w.paths.find(4, 3, 4, 6))
        val input = Input()
        input.tac1 = true
        w.update(1f / 60f, input)
        assertEquals(1, w.tactical1Left)
        assertTrue(w.grenades.any { it.kind == GrenadeKind.BREACH })
        // Step aside and wait for it.
        p.x = 2.5f
        repeat(((BREACH_FUSE + 0.2f) * 60).toInt()) { w.update(1f / 60f, Input()) }
        assertEquals(Tile.RUBBLE, w.map.tile(4, 4))
        assertNotNull("a way through now", w.paths.find(4, 3, 4, 6))
        assertTrue(e.stunTimer > 0.5f || !e.alive)
        assertTrue(e.hp < e.maxHp)
        assertTrue("you stood aside: ${p.hp}", p.hp > p.maxHp * 0.9f)
    }

    @Test
    fun aChargeNeedsADoorOrThinWall() {
        val w = world("#........#", tac = Tactical.BREACH)
        val input = Input()
        input.tac1 = true
        w.update(1f / 60f, input)
        assertEquals(2, w.tactical1Left)
        assertFalse(w.grenades.any { it.kind == GrenadeKind.BREACH })
    }

    @Test
    fun aBlastRightAgainstAThinWallKnocksAHoleInIt() {
        val w = world("####%#####")
        w.chem.explode(4.5f, 3.55f, 4f, 0f, null)
        assertEquals(Tile.RUBBLE, w.map.tile(4, 4))
        assertEquals(Tile.WALL, w.map.tile(2, 4))
    }
}
