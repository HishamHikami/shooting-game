package com.breachline.game

import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Campaign
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Role
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Traits
import com.breachline.game.core.World
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every hostile his own man: abilities rolled per guard, hidden, and they make a real difference. */
class EnemyTraitsTest {
    private fun foes(w: World) = w.actors.filter { it.team != w.playerTeam && it.role in World.FIGHTERS }

    @Test
    fun eachGuardIsRolledOnHisOwnAndTheSameSeedGivesTheSameMen() {
        val a = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 7L)
        val b = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 7L)
        val fa = foes(a); val fb = foes(b)
        assertTrue(fa.size > 10)
        for ((x, y) in fa.zip(fb)) {
            assertEquals(x.traits.aim, y.traits.aim); assertEquals(x.maxHp, y.maxHp); assertEquals(x.traits.grade, y.traits.grade)
        }
        // Not one man copied: health and aim vary, and there's more than one kind of man.
        assertTrue(fa.map { it.maxHp }.distinct().size > fa.size / 2, "health varies")
        assertTrue(fa.map { it.traits.aim }.distinct().size > fa.size / 2, "aim varies")
        assertTrue(fa.map { it.traits.grade }.toSet().size >= 2, "a mix of men")
        assertTrue(fa.all { it.maxHp in 80f..125f && it.hp == it.maxHp })
        // Your side stays as it was.
        assertTrue(a.actors.filter { it.team == a.playerTeam }.all { it.traits === Traits.AVERAGE })
    }

    @Test
    fun laterOperationsBringMoreVeteransAndFewerGreenOnes() {
        fun share(level: Level, grade: Traits.Grade): Float {
            val rnd = Random(1)
            return (0 until 4000).count { Traits.roll(rnd, level, Role.RIFLEMAN).grade == grade } / 4000f
        }
        val first = Campaign.DUST_GATE
        val last = Campaign.levels.last()
        assertTrue(share(last, Traits.Grade.VETERAN) > share(first, Traits.Grade.VETERAN) + 0.05f)
        assertTrue(share(last, Traits.Grade.GREEN) < share(first, Traits.Grade.GREEN) - 0.05f)
        // A veteran can still have a weakness: some of them see poorly or shoot badly.
        val rnd = Random(2)
        val vets = (0 until 4000).map { Traits.roll(rnd, last, Role.RIFLEMAN) }.filter { it.grade == Traits.Grade.VETERAN }
        assertTrue(vets.any { it.awareness < 0f } && vets.any { it.aim < 0f })
        // The heavy is never a green kid.
        assertTrue((0 until 500).none { Traits.roll(rnd, first, Role.HEAVY).grade == Traits.Grade.GREEN })
    }

    /** One guard, you standing in the open 10 m off: how many times he hits you in 8 s. */
    private fun hitsBy(tr: Traits, seed: Long): Int {
        val rows = listOf("#".repeat(22)) + List(5) { "#" + ".".repeat(20) + "#" } +
            listOf("#....P..........E....#") + List(5) { "#" + ".".repeat(20) + "#" } + listOf("#".repeat(22))
        val level = Level(number = 88, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        val w = World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = seed)
        val e = w.actors.first { it.role == Role.RIFLEMAN }
        e.traits = tr; e.maxHp = tr.hp; e.hp = tr.hp
        (e.brain as EnemyBrain).onAlarm(w, e, w.player.x, w.player.y, respond = true)
        var hits = 0
        var t = 0f
        while (t < 8f) {
            w.update(1f / 60f, Input())
            if (w.player.hp < w.player.maxHp) { hits++; w.player.hp = w.player.maxHp; w.player.legWound = false; w.player.armWound = false }
            t += 1f / 60f
        }
        return hits
    }

    @Test
    fun aVeteranOutshootsAGreenKid() {
        val vet = Traits(aim = 0.8f, reaction = 0.8f, tough = 0.5f, nerve = 0.6f, caution = 0f, awareness = 0.6f, grade = Traits.Grade.VETERAN)
        val kid = Traits(aim = -0.8f, reaction = -0.8f, tough = -0.5f, nerve = -0.6f, caution = 0f, awareness = -0.6f, grade = Traits.Grade.GREEN)
        val v = (1L..4L).sumOf { hitsBy(vet, it) }
        val k = (1L..4L).sumOf { hitsBy(kid, it) }
        println("hits: veteran $v, green $k")
        assertTrue(v > k * 1.3f, "veteran $v vs green $k")
    }
}
