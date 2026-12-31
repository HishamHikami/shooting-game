package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.World
import kotlin.test.Test

/** MARK only ever offers a hostile you know about (seen, seen a moment ago, shown by a scout, in the squad's sight): never one you couldn't know is there. */
class MarkVisibleTest {
    @Test
    fun noMarkingWhatYouCantSee() {
        for (lv in listOf(Campaign.RIPTIDE, Campaign.NIGHT_TIDE)) {
            val w = World(lv, seed = 2)
            val input = Input()
            repeat(60) { w.update(1f / 60f, input) }
            val p = w.player
            var phantoms = 0
            val reasons = HashMap<String, Int>()
            val where = ArrayList<String>()
            for (y in 2 until w.map.h - 2 step 3) for (x in 2 until w.map.w - 2 step 3) {
                if (w.map.tile(x, y).blocksMove) continue
                p.x = x + 0.5f; p.y = y + 0.5f
                for (deg in 0 until 360 step 45) {
                    p.facing = Math.toRadians(deg.toDouble()).toFloat()
                    w.update(1f / 60f, input); w.update(1f / 60f, input); w.update(1f / 60f, input)
                    p.x = x + 0.5f; p.y = y + 0.5f; p.facing = Math.toRadians(deg.toDouble()).toFloat()
                    val t = w.markPreview() ?: continue
                    val r = when {
                        t.boarded -> "boarded"
                        !w.known(t) -> "not known"
                        else -> null
                    } ?: continue
                    phantoms++
                    reasons[r] = (reasons[r] ?: 0) + 1
                    if (where.size < 6) where.add("player $x,$y facing $deg -> ${t.role} at ${t.x.toInt()},${t.y.toInt()} ($r)")
                }
            }
            kotlin.test.assertEquals(0, phantoms, "${lv.operation}: ${where.joinToString("; ")}")
        }
    }
}
