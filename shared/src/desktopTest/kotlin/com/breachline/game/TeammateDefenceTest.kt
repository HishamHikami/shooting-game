package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Block
import com.breachline.game.core.Build
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Roster
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Traits
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertTrue

/** The squad's own habits in a fight (see TeammateBrain): out of the open, back in to reload, pulling back hurt. */
class TeammateDefenceTest {
    private fun world(put: (Array<CharArray>) -> Unit): World {
        val g = Array(15) { y -> CharArray(26) { x -> if (x == 0 || y == 0 || x == 25 || y == 14) '#' else '.' } }
        put(g)
        val level = Level(number = 87, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = g.map { String(it) },
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        return World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = 3,
            squad = listOf(Roster.byId(1)!!))
    }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    /** Nobody dies here: this is about where they stand. */
    private fun keep(w: World, foe: Actor, mateHp: Float? = null) {
        w.player.hp = w.player.maxHp
        foe.hp = foe.maxHp
        val m = w.squadmates().first()
        m.hp = mateHp?.let { minOf(m.hp, it) } ?: m.maxHp
        m.legWound = false; m.armWound = false
    }

    private fun setUp(): Triple<World, Actor, Actor> {
        // Walls on your side to fight from (and more further back), him out in the open; you at the back, out of it.
        val w = world { g ->
            for (y in 3..11 step 4) { g[y][11] = '#' }
            g[5][4] = '#'; g[9][4] = '#'
            g[7][21] = 'E'; g[7][7] = 'P'; g[7][9] = 'T'
        }
        val foe = w.actors.first { it.team != w.playerTeam && it.role in World.FIGHTERS }
        foe.traits = Traits(caution = 0.6f)
        val m = w.squadmates().first()
        (foe.brain as EnemyBrain).onDamaged(w, foe, m)
        return Triple(w, foe, m)
    }

    @Test
    fun leaningOutWithAnEmptyGunHeGetsBackBehindItToReload() {
        // Fighting from the wall by you: caught leaning out when his magazine runs dry, he's back behind it with the reload.
        val (w2, foe2, m2) = setUp()
        var t = 0f
        while (t < 12f && !(m2.brain!!.inCover && w2.map.lineClear(m2.x, m2.y, foe2.x, foe2.y, Block.BULLET))) { w2.update(1f / 60f, Input()); keep(w2, foe2); t += 1f / 60f }
        assertTrue(t < 12f, "he fought from the wall, leaning out")
        m2.weapon.mag = 1
        w2.startReload(m2)
        assertTrue(m2.reloading)
        var back = false
        run(w2, 0.8f) { keep(w2, foe2); if (!w2.map.lineClear(m2.x, m2.y, foe2.x, foe2.y, Block.BULLET)) back = true }
        assertTrue(back, "back behind it with the reload")
    }

    @Test
    fun badlyHurtHePullsBackThenComesBackIntoIt() {
        val (w, foe, m) = setUp()
        run(w, 3f) { keep(w, foe) }
        val d0 = dist(m.x, m.y, foe.x, foe.y)
        m.hp = m.maxHp * 0.3f
        var farthest = d0
        var hidden = false
        run(w, 6f) {
            keep(w, foe, m.maxHp * 0.3f)
            farthest = maxOf(farthest, dist(m.x, m.y, foe.x, foe.y))
            if (farthest > d0 + 2f && !w.map.lineClear(m.x, m.y, foe.x, foe.y, Block.BULLET)) hidden = true
        }
        println("pullback: from $d0 to $farthest, hidden $hidden")
        assertTrue(farthest > d0 + 2f, "he pulled back")
        assertTrue(hidden, "to cover")
        // Patched up (the medic, or a pack): back in it.
        m.hp = m.maxHp
        run(w, 12f) { keep(w, foe) }
        assertTrue(dist(m.x, m.y, foe.x, foe.y) < farthest - 1f, "back in the fight")
    }
}
