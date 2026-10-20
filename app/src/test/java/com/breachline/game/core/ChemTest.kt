package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

/** Fire, fuel, water, glass, crates and things that blow up and get thrown around. */
class ChemTest {
    /** A small test range: [rows] with you at P (add an E for a guard). */
    private fun range(vararg rows: String, theme: Theme = Theme.CITY) = World(
        Level(
            number = 99, operation = "TEST", location = "", briefing = emptyList(), rows = rows.toList(), theme = theme,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 4,
    )

    private fun run(w: World, seconds: Float, input: Input = Input()) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, input); t += 1f / 60f }
    }

    private fun idx(w: World, x: Int, y: Int) = y * w.map.w + x

    @Test
    fun fireSpreadsThroughGrassButStopsAtSandAndWater() {
        val w = range(
            "##############",
            "#gggggg~sssss#",
            "#gggggg~sssss#",
            "#gggggg~sssss#",
            "#P.....IX....#",
            "##############",
        )
        w.chem.ignite(idx(w, 1, 1), 1f)
        run(w, 25f)
        var burntGrass = 0
        for (x in 1..6) for (y in 1..3) if (w.chem.burnt[idx(w, x, y)] > 0f) burntGrass++
        assertTrue("grass burnt: $burntGrass", burntGrass >= 12)
        for (x in 7..12) for (y in 1..3) assertEquals("($x,$y)", 0f, w.chem.burnt[idx(w, x, y)])
        // Burns itself out.
        run(w, 40f)
        assertEquals(0, w.chem.burningTiles)
    }

    @Test
    fun shotFuelBarrelLeaksAndEventuallyExplodesThrowingPeople() {
        val w = range(
            "##############",
            "#............#",
            "#P...b..E....#",
            "#............#",
            "#......IX....#",
            "##############",
        )
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        e.brain = null
        val barrel = w.chem.props.single()
        p.facing = 0f
        // Shoot it until it goes up.
        var t = 0f
        while (barrel.alive && t < 20f) {
            p.cooldown = 0f
            w.tryFire(p)
            w.update(1f / 60f, Input())
            t += 1f / 60f
            if (barrel.leak > 0f) assertTrue(w.chem.oil.any { it > 0f } || t < 0.2f)
        }
        assertFalse("barrel still there after $t s", barrel.alive)
        assertTrue("the guard 3 m away should be hurt or dead: hp=${e.hp}", e.hp < 75f)
        // The spilled fuel caught, and the blast threw the guard back.
        run(w, 0.5f)
        assertTrue("thrown back: x=${e.x}", e.x > 8.8f || !e.alive)
        assertTrue(w.chem.burningTiles > 0 || w.chem.burnt.any { it > 0f })
    }

    @Test
    fun aShotGasCylinderTakesOffAndBlowsUp() {
        val w = range(
            "####################",
            "#..................#",
            "#P.q...............#",
            "#..................#",
            "#......IX..........#",
            "####################",
        )
        val gas = w.chem.props.single()
        val sx = gas.x
        val sy = gas.y
        w.player.facing = 0f
        w.tryFire(w.player)
        assertTrue(gas.rocket > 0f)
        run(w, 0.8f)
        assertTrue("flew ${dist(sx, sy, gas.x, gas.y)} m", dist(sx, sy, gas.x, gas.y) > 2f || !gas.alive)
        run(w, 2.5f)
        assertFalse(gas.alive)
    }

    @Test
    fun bulletsShatterGlassAndYouCanClimbThrough() {
        val w = range(
            "##########",
            "#........#",
            "#P...w...#",
            "#....#...#",
            "#..IX#...#",
            "##########",
        )
        assertTrue(w.map.blocks(5, 2, Block.MOVE))
        w.player.facing = 0f
        w.tryFire(w.player)
        assertEquals(Tile.SHATTERED, w.map.tile(5, 2))
        assertFalse(w.map.blocks(5, 2, Block.MOVE))
        assertTrue(w.sounds.any { it.id == SoundId.GLASS })
        assertTrue(w.map.changed.isNotEmpty())
    }

    @Test
    fun cratesBreakUnderFireButMarbleCountersDont() {
        val w = range(
            "##########",
            "#........#",
            "#P..c.=..#",
            "#....=c=.#",
            "#..IX....#",
            "##########",
        )
        w.player.facing = 0f
        var shots = 0
        while (w.map.tile(4, 2) == Tile.CRATE && shots < 60) {
            w.player.cooldown = 0f
            w.player.weapon.mag = 30
            w.player.bloom = 0f
            w.tryFire(w.player)
            shots++
        }
        assertTrue("took $shots shots", w.map.tile(4, 2) != Tile.CRATE)
        assertTrue(w.chem.crateHp[idx(w, 6, 3)] < 0f) // the counter on marble
    }

    @Test
    fun waterPutsOutABurningSoldier() {
        val w = range(
            "##########",
            "#P~~.....#",
            "#........#",
            "#..IX....#",
            "##########",
        )
        val p = w.player
        p.burning = 3f
        val input = Input().apply { moveX = 1f }
        run(w, 0.4f, input)
        assertEquals(0f, p.burning)
        assertTrue(p.alive)
    }

    @Test
    fun fragThrowsABodyAcrossTheFloorAndBlowsDoorsIn() {
        val w = range(
            "##############",
            "#............#",
            "#P....E......#",
            "#......D######",
            "#..IX...#....#",
            "##############",
        )
        val e = w.actors.first { it.team != w.playerTeam }
        e.brain = null
        e.hp = 10f
        w.chem.explode(e.x - 1f, e.y, 5f, 170f, w.player)
        assertFalse(e.alive)
        val body = w.decals.first { it.kind == DecalKind.CORPSE }
        val bx = body.x
        run(w, 1f)
        assertTrue("body slid from $bx to ${body.x}", body.x > bx + 0.5f)
        assertTrue(w.map.doors.single().let { it.destroyed || it.open > 0.5f })
    }

    @Test
    fun incendiarySetsGrassAlightAndBurnsAGuardStandingInIt() {
        val w = World(TestLevels.GLASS_LEDGER, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.INCENDIARY, Tactical.SMOKE), seed = 2)
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        w.actors.filter { it !== p && it !== e }.forEach { it.alive = false }
        e.brain = null
        // Garden grass, north of the player.
        e.x = 5.5f; e.y = 34.5f
        p.x = 5.5f; p.y = 37.2f
        p.facing = -PI_F / 2f
        w.throwGrenade(p, GrenadeKind.FIRE, 2.7f)
        run(w, 6f)
        assertTrue(w.chem.burnt.any { it > 0f })
        assertTrue("guard hp ${e.hp}", e.hp < 100f)
    }

    @Test
    fun smokeBlocksSight() {
        val w = range(
            "##############",
            "#............#",
            "#P.........E.#",
            "#............#",
            "#..IX........#",
            "##############",
        )
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        assertTrue(w.sightClear(p.x, p.y, e.x, e.y))
        w.chem.smokes.add(Smoke(6.5f, 2.5f).apply { life = 10f })
        assertFalse(w.sightClear(p.x, p.y, e.x, e.y))
    }

    @Test
    fun walkingIntoABoxPushesIt() {
        val w = range(
            "############",
            "#..........#",
            "#P.k.......#",
            "#..........#",
            "#..IX......#",
            "############",
        )
        val box = w.chem.props.single()
        val bx = box.x
        run(w, 1.5f, Input().apply { moveX = 1f })
        assertTrue("box moved from $bx to ${box.x}", box.x > bx + 0.5f)
        assertTrue(w.player.x < box.x)
    }

    @Test
    fun onlyAFewGuardsGoToCheckAGunshot() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val p = w.player
        // A shot in the middle of the compound.
        w.emitNoise(30f, 27f, 40f, NoiseKind.SHOT, p)
        val going = w.actors.count { (it.brain as? EnemyBrain)?.state == EnemyBrain.State.INVESTIGATE }
        assertTrue("$going went", going in 1..World.MAX_RESPONDERS)
        assertTrue(floor(p.x) >= 0)
    }
}
