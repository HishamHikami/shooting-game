package com.breachline.game

import com.breachline.game.core.Campaign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** While the other chapters are being improved, only chapter 1 can be played. */
class OpenChaptersTest {
    @Test
    fun onlyChapterOneIsOpen() {
        assertEquals(1, Campaign.OPEN_CHAPTERS)
        assertFalse(Campaign.inTheWorks(Campaign.DUST_GATE))
        for (lv in Campaign.levels.drop(1) + Campaign.sideMissions) assertTrue(Campaign.inTheWorks(lv), lv.operation)
        // Not even with every point and every side mission earned.
        for (lv in Campaign.levels.drop(1)) assertTrue(Campaign.inTheWorks(lv) && Campaign.unlocked(lv, Int.MAX_VALUE))
        // The switch for building opens everything.
        assertFalse(Campaign.inTheWorks(Campaign.NIGHT_TIDE, allOpen = true))
    }
}
