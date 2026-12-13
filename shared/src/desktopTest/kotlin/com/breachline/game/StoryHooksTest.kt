package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.HvtState
import com.breachline.game.core.Input
import com.breachline.game.core.Phase
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rules in docs/STORY.md: every way a mission can end leads somewhere, now or in a later update. */
class StoryHooksTest {
    @Test
    fun everyOutcomeOpensASideMissionOrIsAFiledLead() {
        for (lv in Campaign.levels + Campaign.sideMissions) for (how in Campaign.outcomes(lv)) {
            val opens = Campaign.leadsTo(lv.number, how).isNotEmpty()
            val hook = Campaign.hook(lv.number, how) != null
            assertTrue(opens || hook, "OP ${lv.operation} ending $how leads nowhere: give it a side mission or a StoryHook")
            assertFalse(opens && hook, "OP ${lv.operation} ending $how has a mission now: take its StoryHook off the list")
        }
        // Every hook is an ending that can really happen.
        for (h in Campaign.storyHooks) {
            val lv = Campaign.level(h.level)
            assertEquals(h.level, lv.number, "hook for a mission that doesn't exist")
            assertTrue(h.outcome in Campaign.outcomes(lv), "OP ${lv.operation} can't end ${h.outcome}")
        }
    }

    @Test
    fun outcomesAreSavedAndAMissionAddedLaterOpensForThemAtOnce() {
        // A save from before outcomes were kept: Ash Trail earned means the broker died at Night Tide.
        val old = MemoryPrefs().apply { edit().putString("side", "101").putString("completed", "1,2").apply() }
        val s = Settings(old)
        assertTrue(s.outcomes[2]!! and (1 shl HvtState.KILLED.ordinal) != 0)
        assertTrue(s.outcomes[1]!! and (1 shl HvtState.AT_LARGE.ordinal) != 0, "Dust Gate (no target) done")
        s.save()
        // An outcome on file opens whatever's built on it, on the next start.
        val prefs = MemoryPrefs().apply { edit().putString("outcomes", "3:${1 shl HvtState.ESCAPED.ordinal}").apply() }
        assertTrue(Campaign.COLD_TRAIL.number in Settings(prefs).earnedSide)
    }

    @Test
    fun aTargetWithNowhereToRunHoldsOutInsteadOfVanishing() {
        val w = World(Campaign.DEEP_WELL, seed = 3)
        val h = w.ops.hvt!!
        w.raiseAlarmAt(h.x, h.y)
        var t = 0f
        while (t < 20f && w.phase == Phase.PLAYING) { w.update(1f / 30f, Input()); t += 1f / 30f }
        assertEquals(HvtState.AT_LARGE, w.ops.hvtState)
        assertFalse(h.boarded)
    }

    @Test
    fun deepWellsBriefingSaysHowSite9WasFound() {
        val dw = Campaign.DEEP_WELL
        val wo = Campaign.WHITEOUT.number
        val ct = Campaign.COLD_TRAIL.number
        fun bit(st: HvtState) = 1 shl st.ordinal
        fun lead(outcomes: Map<Int, Int>) = Campaign.briefingText(dw, outcomes).substringBefore(":")
        assertEquals("The convoy's papers gave it away", lead(emptyMap()))
        assertEquals("The convoy's papers gave it away", lead(mapOf(wo to bit(HvtState.AT_LARGE))))
        assertEquals("The Kerem Pass commander talked", lead(mapOf(wo to bit(HvtState.CAPTURED))))
        assertEquals("The Kerem Pass commander's codebook gave it away", lead(mapOf(wo to bit(HvtState.KILLED))))
        assertEquals("The Kerem Pass commander ran, and we followed him", lead(mapOf(wo to bit(HvtState.ESCAPED))))
        // Got away at Whiteout, then taken at Cold Trail: he talked.
        assertEquals("The Kerem Pass commander talked", lead(mapOf(wo to bit(HvtState.ESCAPED), ct to bit(HvtState.CAPTURED))))
        // The rest of the briefing stays, and other missions' briefings are as written.
        assertTrue("Site 9" in Campaign.briefingText(dw, emptyMap()))
        assertEquals(Campaign.WHITEOUT.briefing.joinToString(" "), Campaign.briefingText(Campaign.WHITEOUT, mapOf(wo to bit(HvtState.KILLED))))
    }
}
