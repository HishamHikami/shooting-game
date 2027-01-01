package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Block
import com.breachline.game.core.Build
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.HitZone
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Traits
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rest of how hostiles hold up: the vest, blind fire, men down and dragged in, and breaking. */
class EnemyExtrasTest {
    private fun world(seed: Long = 3, put: (Array<CharArray>) -> Unit): World {
        val g = Array(17) { y -> CharArray(26) { x -> if (x == 0 || y == 0 || x == 25 || y == 16) '#' else '.' } }
        put(g)
        val level = Level(number = 87, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = g.map { String(it) },
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        return World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = seed)
    }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    private fun foes(w: World) = w.actors.filter { it.team != w.playerTeam && it.role in World.FIGHTERS }
    private fun set(e: Actor, tr: Traits) { e.traits = tr; e.maxHp = tr.hp; e.hp = tr.hp }
    private fun immortal(w: World) { w.player.hp = w.player.maxHp; w.player.legWound = false; w.player.armWound = false }
    private fun fight(w: World, e: Actor) = (e.brain as EnemyBrain).onDamaged(w, e, w.player).also { e.hp = e.maxHp }

    @Test
    fun aVestUnderHisShirtTakesSomeOffABodyHit() {
        val w = world { g -> g[4][20] = 'E'; g[12][20] = 'E'; g[8][3] = 'P' }
        val (bare, vested) = foes(w)
        set(bare, Traits()); set(vested, Traits(vest = true))
        w.applyDamage(bare, 30f, w.player, 1f, 0f, zone = HitZone.TORSO)
        w.applyDamage(vested, 30f, w.player, 1f, 0f, zone = HitZone.TORSO)
        assertTrue(vested.hp > bare.hp + 3f, "vest soaked some: ${vested.hp} vs ${bare.hp}")
        // Not the legs.
        val b2 = bare.hp; val v2 = vested.hp
        w.applyDamage(bare, 10f, w.player, 1f, 0f, zone = HitZone.LEG)
        w.applyDamage(vested, 10f, w.player, 1f, 0f, zone = HitZone.LEG)
        assertEquals(b2 - bare.hp, v2 - vested.hp, 0.01f)
    }

    @Test
    fun pinnedTooShakyToLeanOutHeFiresBlindRoundTheEdge() {
        // Far off behind a wall, and under fire all the time: too shaky to lean out and aim (he won't
        // at this range), but now and then the gun comes round the edge for a wild burst.
        val w = world { g -> g[8][17] = '#'; g[8][20] = 'E'; g[8][4] = 'P' }
        val e = foes(w).first()
        set(e, Traits(nerve = -0.6f, caution = 0.3f))
        fight(w, e)
        run(w, 2f) { immortal(w) }
        val start = e.weapon.mag + e.weapon.reserve
        run(w, 20f) { immortal(w); e.pinnedUntil = w.time + 1f; e.hp = e.maxHp }
        val fired = start - (e.weapon.mag + e.weapon.reserve)
        println("blind: $fired rounds")
        assertTrue(fired > 0, "blind bursts")
    }

    /** A world where [hurt] went down from a round (it's a chance: tries seeds till one does). */
    private fun downed(put: (Array<CharArray>) -> Unit, prep: (World) -> Unit = {}): Pair<World, Actor> {
        for (seed in 1L..40L) {
            val w = world(seed, put)
            prep(w)
            val hurt = foes(w).first()
            set(hurt, Traits(tough = 1f))
            run(w, 0.5f) { immortal(w) }
            w.applyDamage(hurt, hurt.hp + 5f, w.player, 1f, 0f, zone = HitZone.TORSO, pen = 1f)
            if (hurt.alive && hurt.downed) return w to hurt
        }
        error("nobody went down in 40 tries")
    }

    @Test
    fun hitButNotCleanlyHeCanGoDownAndBleedOutAndTheKillIsYours() {
        val (w, hurt) = downed({ g -> g[8][18] = 'E'; g[8][4] = 'P' })
        assertEquals(0, w.hostilesLeft, "down is out of the fight")
        assertEquals(0, w.stats.kills)
        run(w, World.ENEMY_BLEED_OUT + 1f) { immortal(w) }
        assertFalse(hurt.alive, "bled out")
        assertEquals(1, w.stats.kills, "yours")
    }

    @Test
    fun aMateDragsTheManDownIntoCoverAndPatchesHimUp() {
        // Him out in the open in your sights, his mate behind a wall a few steps off.
        val (w, hurt) = downed({ g ->
            for (y in 9..10) g[y][17] = '#'
            g[5][18] = 'E'; g[10][19] = 'E'; g[7][4] = 'P'
        }) { w ->
            val (_, mate) = foes(w)
            set(mate, Traits(nerve = 0.6f))
            for (e in foes(w)) fight(w, e)
        }
        val mate = foes(w).first { it !== hurt }
        val x0 = hurt.x; val y0 = hurt.y
        var dragged = false
        var hidden = false
        var upHp = -1f
        run(w, 25f) {
            immortal(w); mate.hp = mate.maxHp
            if (hurt.draggedBy === mate) dragged = true
            if (hurt.downed && !w.map.lineClear(hurt.x, hurt.y, w.player.x, w.player.y, Block.BULLET)) hidden = true
            if (upHp < 0f && hurt.alive && !hurt.downed) upHp = hurt.hp
        }
        println("drag: moved ${dist(x0, y0, hurt.x, hurt.y)}")
        assertTrue(dragged, "his mate got to him and pulled him")
        assertTrue(w.voices.any { it.speaker === mate && it.situation == "rescue_grab" }, "I got you! Hang on!")
        assertTrue(hidden, "out of your line of fire")
        assertTrue(hurt.alive && !hurt.downed, "patched up and back on his feet")
        assertTrue(upHp > 0f && upHp < hurt.maxHp * 0.5f, "not fresh, though: $upHp")
        assertTrue(dist(x0, y0, hurt.x, hurt.y) > 1f, "pulled, not patched where he lay")
    }

    @Test
    fun halfTheGroupDownTheGreenBreakTheOldHandsDigIn() {
        val w = world { g ->
            for (y in 3..4) g[y][16] = '#'
            for (y in 12..13) g[y][16] = '#'
            g[4][19] = 'E'; g[7][20] = 'E'; g[10][20] = 'E'; g[13][19] = 'E'; g[8][3] = 'P'
        }
        val (a, b, green, vet) = foes(w)
        set(green, Traits(nerve = -0.7f, grade = Traits.Grade.GREEN))
        set(vet, Traits(nerve = 0.5f, caution = 0.2f, grade = Traits.Grade.VETERAN))
        for (e in foes(w)) fight(w, e)
        run(w, 1f) { immortal(w) }
        val vetCaution = vet.traits.caution
        // Two of them dropped outright.
        w.applyDamage(a, 999f, w.player, 1f, 0f)
        assertFalse((green.brain as EnemyBrain).shaken, "one down isn't half")
        w.applyDamage(b, 999f, w.player, 1f, 0f)
        val gb = green.brain as EnemyBrain
        assertTrue(gb.shaken && (vet.brain as EnemyBrain).shaken)
        assertTrue(green.surrendered || gb.tactic == EnemyBrain.Tactic.RUN || green.traits.caution > 0.1f, "the green one's broken (or near it)")
        assertEquals(vetCaution + 0.4f, vet.traits.caution, 0.01f, "the veteran digs in")
        val from = dist(green.x, green.y, w.player.x, w.player.y)
        run(w, 3f) { immortal(w) }
        if (gb.tactic == EnemyBrain.Tactic.RUN) {
            assertTrue(dist(green.x, green.y, w.player.x, w.player.y) > from, "running")
            assertTrue(w.voices.any { it.speaker === green && it.situation == "broken_run" }, "I ain't dyin' here")
        }
    }
}
