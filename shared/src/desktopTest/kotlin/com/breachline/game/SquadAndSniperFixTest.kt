package com.breachline.game

import com.breachline.game.core.Arsenal
import com.breachline.game.core.Block
import com.breachline.game.core.Build
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Order
import com.breachline.game.core.Role
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SquadAndSniperFixTest {
    private fun world(rows: List<String>) = World(
        Level(
            number = 89, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 3,
    )

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    /** A sniper with crates between him and you: he never fires into them, he shifts for a clear shot. */
    @Test
    fun theSniperNeverWastesShotsOnCoverAndMovesForAClearOne() {
        val rows = listOf(
            "###############",
            "#......N......#",
            "#.............#",
            "#.............#",
            "#.....ccc.....#",
        ) + List(9) { "#.............#" } + listOf(
            "#......P......#",
            "#.............#",
            "###############",
        )
        val w = world(rows)
        val s = w.actors.first { it.role == Role.SNIPER }
        val p = w.player
        val (x0, y0) = s.x to s.y
        var blockedShots = 0
        var clearShots = 0
        var rounds = s.weapon.mag
        run(w, 20f) {
            // A round gone from his magazine is a shot.
            if (s.weapon.mag < rounds) {
                if (w.map.lineClear(s.x, s.y, p.x, p.y, Block.BULLET)) clearShots++ else blockedShots++
            }
            rounds = s.weapon.mag
            p.hp = p.maxHp  // keep you standing for the test
        }
        assertEquals(0, blockedShots, "no shot into the crates")
        assertTrue(dist(s.x, s.y, x0, y0) > 1f, "he moved along his perch")
        assertTrue(clearShots > 0, "and from there took his shot")
    }

    /** The squad holding a spot far away: when you go down, the nearest still comes for you. */
    @Test
    fun aSquadOnHoldStillComesToReviveYou() {
        val rows = listOf("#".repeat(60)) +
            List(3) { "#" + ".".repeat(58) + "#" } +
            listOf("#....P" + ".".repeat(53) + "#", "#...TTT" + ".".repeat(52) + "#") +
            List(3) { "#" + ".".repeat(58) + "#" } + listOf("#".repeat(60))
        val w = world(rows)
        w.command(Order.HOLD)
        run(w, 1f)
        val p = w.player
        // Walk off 40 m east, then go down there.
        p.x += 40f
        p.downed = true; p.hp = 0f; p.bleedOut = World.BLEED_OUT; p.reviveProgress = 0f
        assertTrue(w.squadmates().all { dist(it.x, it.y, p.x, p.y) > 30f })
        var t = 0f
        while (t < World.BLEED_OUT - 1f && p.downed) { w.update(1f / 60f, Input()); t += 1f / 60f }
        assertFalse(p.downed, "a squadmate came the 40 m and got you up")
    }
}
