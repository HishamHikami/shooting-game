package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Block
import com.breachline.game.core.Build
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Role
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Tile
import com.breachline.game.core.Traits
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How hostiles look after themselves in a fight (see EnemyBrain): cover, peeks, falling back, holding angles. */
class EnemyDefenceTest {
    /** A walled yard [w] x [h]; [put] places the rest by (x, y) -> char. */
    private fun world(w: Int, h: Int, seed: Long = 3, put: (Array<CharArray>) -> Unit): World {
        val g = Array(h) { y -> CharArray(w) { x -> if (x == 0 || y == 0 || x == w - 1 || y == h - 1) '#' else '.' } }
        put(g)
        val level = Level(number = 87, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = g.map { String(it) },
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        return World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = seed)
    }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    private fun guard(w: World, tr: Traits): Actor {
        val e = w.actors.first { it.team != w.playerTeam && it.role in World.FIGHTERS }
        e.traits = tr; e.maxHp = tr.hp; e.hp = tr.hp
        return e
    }

    private fun fight(w: World, e: Actor) = (e.brain as EnemyBrain).onDamaged(w, e, w.player).also { e.hp = e.maxHp }

    private fun immortal(w: World) { w.player.hp = w.player.maxHp; w.player.legWound = false; w.player.armWound = false }

    @Test
    fun heLeansOutFromMoreThanOneSpot() {
        // A wall between you and him, open at both ends: he can lean out either side of it.
        val w = world(24, 15) { g ->
            g[7][12] = '#'
            g[7][15] = 'E'; g[7][4] = 'P'
        }
        val e = guard(w, Traits(caution = 0.6f))
        fight(w, e)
        val spots = HashSet<Pair<Int, Int>>()
        run(w, 30f) {
            immortal(w)
            // Show him he's being shot at now and then.
            if ((w.time * 10).toInt() % 40 == 0) e.timeSinceHit = 0f
            if (w.map.lineClear(e.x, e.y, w.player.x, w.player.y, Block.BULLET)) spots += floor(e.x).toInt() to floor(e.y).toInt()
            e.hp = e.maxHp
        }
        assertTrue(spots.map { it.second }.let { ys -> ys.any { it < 7 } && ys.any { it > 7 } }, "leant out both sides: $spots")
    }

    @Test
    fun heTakesAWallOverACrate() {
        // A crate right by him, a solid wall a couple of steps further: he goes behind the wall.
        val w = world(26, 15) { g ->
            g[7][14] = 'c'
            for (y in 3..5) g[y][14] = '#'
            g[7][16] = 'E'; g[6][4] = 'P'
        }
        val e = guard(w, Traits())
        fight(w, e)
        run(w, 3f) { immortal(w); e.hp = e.maxHp }
        val behindWall = floor(e.y).toInt() in 2..6
        assertTrue(behindWall, "took the wall, not the crate (he's at ${e.x},${e.y})")
    }

    /** A yard with scattered walls to hide behind; him at the east end, you at the west. */
    private fun yard(seed: Long = 3) = world(24, 17, seed) { g ->
        for ((x, y) in listOf(7 to 5, 7 to 11, 10 to 8, 13 to 4, 13 to 12, 16 to 7, 18 to 10)) { g[y][x] = '#'; g[y + 1][x] = '#' }
        g[8][19] = 'E'; g[8][4] = 'P'
    }

    private fun hurtAndWatch(tr: Traits): Pair<Boolean, Float> {
        val w = yard()
        val e = guard(w, tr)
        fight(w, e)
        run(w, 2f) { immortal(w) }
        e.hp = e.maxHp * 0.4f
        val d0 = dist(e.x, e.y, w.player.x, w.player.y)
        var fellBack = false
        run(w, 14f) {
            immortal(w)
            if ((e.brain as EnemyBrain).tactic == EnemyBrain.Tactic.FALLBACK) fellBack = true
        }
        return fellBack to (e.hp / e.maxHp)
    }

    @Test
    fun badlyHurtACarefulManPullsBackAndPatchesUp() {
        val (fellBack, hp) = hurtAndWatch(Traits(caution = 0.6f, nerve = 0.2f))
        assertTrue(fellBack, "he pulled back")
        assertTrue(hp > 0.55f, "and patched himself up (${hp})")
    }

    @Test
    fun aRecklessManFightsOnHurt() {
        val (fellBack, hp) = hurtAndWatch(Traits(caution = -0.8f, nerve = 0f))
        assertTrue(!fellBack, "he never pulled back")
        assertTrue(hp < 0.45f)
    }

    @Test
    fun indoorsACarefulManHoldsACornerOnTheDoor() {
        // A room with one door; trouble outside.
        val w = world(30, 18) { g ->
            for (y in 1 until g.size - 1) for (x in 1 until g[0].size - 1) g[y][x] = if (x in 11..21 && y in 5..12) ',' else 'd'
            for (x in 10..22) { g[4][x] = '#'; g[13][x] = '#' }
            for (y in 4..13) { g[y][10] = '#'; g[y][22] = '#' }
            g[8][10] = 'D'
            g[9][17] = 'E'; g[8][3] = 'P'
        }
        assertTrue(w.roofs.at(16.5f, 9.5f) >= 0, "the room is a building")
        val e = guard(w, Traits(caution = 0.7f))
        val b = e.brain as EnemyBrain
        b.hearDistant(w, e, 3f, 8f)
        assertEquals(EnemyBrain.State.HOLD, b.state)
        // Keep you out of his sight: far off behind the wall.
        run(w, 8f) { immortal(w) }
        assertEquals(EnemyBrain.State.HOLD, b.state)
        assertTrue(e.crouching, "low")
        assertTrue(w.map.lineClear(e.x, e.y, 11.2f, 8.5f, Block.SIGHT), "gun on the door")
        assertTrue(dist(e.x, e.y, 10.5f, 8.5f) in 2.5f..7.5f, "back from it, not in it")
        assertTrue(w.map.tile(floor(e.x).toInt(), floor(e.y).toInt()) != Tile.DOOR)
        // A careless one goes out to look instead.
        val w2 = world(30, 18) { g ->
            for (y in 1 until g.size - 1) for (x in 1 until g[0].size - 1) g[y][x] = if (x in 11..21 && y in 5..12) ',' else 'd'
            for (x in 10..22) { g[4][x] = '#'; g[13][x] = '#' }
            for (y in 4..13) { g[y][10] = '#'; g[y][22] = '#' }
            g[8][10] = 'D'
            g[9][17] = 'E'; g[8][3] = 'P'
        }
        val e2 = guard(w2, Traits(caution = -0.5f))
        (e2.brain as EnemyBrain).hearDistant(w2, e2, 3f, 8f)
        assertTrue((e2.brain as EnemyBrain).state != EnemyBrain.State.HOLD)
    }

    @Test
    fun aBoldManWorksUpCoverToCoverACarefulOneKeepsHisDistance() {
        fun closest(tr: Traits): Float {
            val w = yard(5)
            val e = guard(w, tr)
            fight(w, e)
            var near = 99f
            run(w, 25f) { immortal(w); e.hp = e.maxHp; near = minOf(near, dist(e.x, e.y, w.player.x, w.player.y)) }
            return near
        }
        val bold = closest(Traits(caution = -0.6f))
        val careful = closest(Traits(caution = 0.8f))
        println("closest: bold $bold, careful $careful")
        assertTrue(bold < 11f, "the bold one moved up ($bold)")
        assertTrue(careful > bold + 3f, "the careful one kept back ($careful vs $bold)")
    }

    @Test
    fun roundsCrackingPastPinHim() {
        val w = world(24, 11) { g -> g[5][17] = 'E'; g[5][4] = 'P' }
        val e = guard(w, Traits())
        fight(w, e)
        run(w, 2f) { immortal(w) }
        // You fire just past him.
        val p = w.player
        val before = e.pinnedUntil
        p.facing = kotlin.math.atan2(e.y + 0.7f - p.y, e.x - p.x)
        repeat(40) {
            p.facing = kotlin.math.atan2(e.y + 0.9f - p.y, e.x - p.x)
            w.tryFire(p)
            w.update(1f / 60f, Input()); immortal(w)
        }
        assertTrue(e.pinnedUntil > before, "head down")
    }

    @Test
    fun whenOneReloadsTheManNextToHimLeansOutToCoverHim() {
        val w = world(24, 15) { g ->
            g[5][13] = '#'; g[9][13] = '#'
            g[5][16] = 'E'; g[9][16] = 'E'; g[7][4] = 'P'
        }
        val foes = w.actors.filter { it.team != w.playerTeam && it.role in World.FIGHTERS }
        for (e in foes) { e.traits = Traits(caution = 0.6f); (e.brain as EnemyBrain).onDamaged(w, e, w.player); e.hp = e.maxHp }
        var t = 0f
        while (t < 10f && !foes.all { it.brain!!.inCover && !it.brain!!.let { b -> (b as EnemyBrain).moving } }) { w.update(1f / 60f, Input()); immortal(w); t += 1f / 60f }
        val (a, b) = foes
        assertTrue(a.brain!!.inCover && b.brain!!.inCover, "both in cover")
        // He's down to his last rounds: reload.
        a.weapon.mag = 1
        // His mate's got his head down (he'd stay down for 5 s)...
        b.brain!!.duck(5f)
        run(w, 1.2f) { immortal(w) }
        assertTrue(!w.map.lineClear(b.x, b.y, w.player.x, w.player.y, Block.BULLET), "his mate's down behind his cover")
        w.startReload(a)
        var covered = false
        run(w, 1.2f) { immortal(w); if (w.map.lineClear(b.x, b.y, w.player.x, w.player.y, Block.BULLET)) covered = true }
        assertTrue(covered, "his mate leant out and watched while he reloaded")
    }
}
