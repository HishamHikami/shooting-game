package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertTrue

class NightTideStartTest {
    /** The insertion is a walled corner: standing still there, nobody spots you for the first half minute. */
    @Test
    fun nobodySeesYouAtTheInsertion() {
        for (seed in 1L..6L) {
            val w = World(Campaign.NIGHT_TIDE, seed = seed)
            val input = Input()
            var t = 0f
            while (t < 30f) {
                w.update(1f / 60f, input)
                t += 1f / 60f
                assertTrue(w.threats.isEmpty(), "seed $seed: spotted at the insertion after %.1f s by %s".format(t, w.threats.keys.map { it.role }))
            }
        }
    }
}
