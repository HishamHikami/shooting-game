package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Card
import com.breachline.game.core.Merit
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.siegeline.gfx.MotionEvent
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuidanceTest {
    private class TestPlatform : Platform {
        override val prefs: Prefs = MemoryPrefs()
        override val sound: SoundOut = object : SoundOut {
            override fun load(name: String, pcm: () -> ShortArray) = 0
            override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
            override fun background(work: () -> Unit) {}
            override fun release() {}
        }
        override fun asset(path: String): ByteArray? =
            listOf(File("../app/src/main/assets/$path"), File("app/src/main/assets/$path")).firstOrNull { it.exists() }?.readBytes()
        override fun haptic() {}
    }

    @Test
    fun theChecklistShowsEveryStepIncludingTheExfilAndTicksThemOff() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        var steps = checklist(w)
        val required = steps.filter { !it.task.optional }
        assertTrue(required.last().task.text.startsWith("Exfil"), "the exfil is on the list from the start")
        assertTrue(required.none { it.done })
        // The current step is the one the HUD points at: the ledger.
        assertTrue(steps.single { it.current }.task.text.contains("ledger"))
        // Bonus jobs carry their points.
        assertEquals(Merit.RADIO.points, steps.first { it.task.optional && "radio" in it.task.text }.task.bonus)
        w.intelTaken = true
        steps = checklist(w)
        assertTrue(steps.first().done, "getting in is ticked once you're past it")
        assertTrue(steps.first { "ledger" in it.task.text }.done)
        assertTrue(steps.single { it.current }.task.text.startsWith("Exfil"))
    }

    @Test
    fun aStepDoneRaisesTheBannerAndTheWaypointMovesOn() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val g = Guide(2.75f)
        g.update(w, hints = false)
        assertEquals(w.map.intelX to w.map.intelY, goalPoint(w))
        w.intelTaken = true
        g.update(w, hints = false)
        assertTrue(g.stepDone)
        assertTrue(g.bannerUp(w))
        assertEquals(w.map.extractX to w.map.extractY, goalPoint(w))
    }

    @Test
    fun aSquadmatePointsTheWayWhenYouGetNowhere() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val g = Guide(2.75f)
        g.update(w, hints = true)
        w.toasts.clear()
        w.time += Guide.HINT_AFTER + 1f
        g.update(w, hints = true)
        val hint = w.toasts.lastOrNull()?.text
        assertNotNull(hint)
        assertTrue(" m " in hint && "gold arrow" in hint, hint)
        // With hints off, nothing is said.
        val w2 = World(Campaign.DUST_GATE, seed = 3)
        val g2 = Guide(2.75f)
        g2.update(w2, hints = false)
        w2.toasts.clear()
        w2.time += Guide.HINT_AFTER * 3
        g2.update(w2, hints = false)
        assertTrue(w2.toasts.isEmpty())
        assertEquals("north-east", Guide.compass(1f, -1f))
    }

    @Test
    fun theFirstEnemyOfAKindAndASurrenderGetATipOnce() {
        val w = World(Campaign.DUST_GATE, seed = 3)
        val seen = HashSet<String>()
        assertEquals("mission", Tips.check(w, seen, started = false)?.id)
        seen.add("mission")
        // Nobody close yet.
        val pl = w.player
        val r = w.actors.first { it.role == Role.RIFLEMAN && it.alive }
        r.x = pl.x + 3f; r.y = pl.y
        assertEquals("enemy_rifleman", Tips.check(w, seen, started = true)?.id)
        seen.add("enemy_rifleman")
        r.surrendered = true
        assertEquals("surrender", Tips.check(w, seen, started = true)?.id)
        seen.add("surrender")
        assertNull(Tips.check(w, seen, started = true))
    }

    @Test
    fun aTipPausesTheMissionUntilTappedAndThenNeverComesBack() {
        val g = Game(TestPlatform(), 2.75f, saves = false).apply { resize(2340, 1080) }
        g.settings.level = Campaign.DUST_GATE.number
        g.startMission()
        g.frame(1f / 60f)
        assertEquals("mission", g.tip?.id)
        val t0 = g.world!!.time
        repeat(30) { g.frame(1f / 30f) }
        assertEquals(t0, g.world!!.time, "the mission waits under the tip")
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN, 0, intArrayOf(0), floatArrayOf(1170f), floatArrayOf(540f)))
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_UP, 0, intArrayOf(0), floatArrayOf(1170f), floatArrayOf(540f)))
        assertNull(g.tip)
        assertTrue("mission" in g.settings.seenTips)
        g.frame(1f / 60f)
        assertTrue(g.world!!.time > t0)
        // A new mission: the same tip doesn't come back.
        g.startMission()
        g.frame(1f / 60f)
        assertFalse(g.tip?.id == "mission")
    }

    @Test
    fun nightTideNeverWaitsOnTheBroker() {
        val w = World(Campaign.NIGHT_TIDE, seed = 3)
        // He isn't needed to leave, so he's a bonus, not a mission step: if he gets away, the list
        // still points at the charges and the boat instead of at a man who's gone.
        val broker = checklist(w).single { "broker" in it.task.text }
        assertTrue(broker.task.optional)
        assertFalse(broker.done)
        assertTrue(w.level.tasks.filter { !it.optional }.none { "broker" in it.text })
        assertTrue(checklist(w).single { it.current }.task.text.startsWith("Free the hostage"))
    }

    @Test
    fun aNightMissionExplainsTheDarkOnceAfterTheMission() {
        val seen = hashSetOf("mission")
        val night = World(Campaign.NIGHT_TIDE, seed = 3)
        assertEquals("night", Tips.check(night, seen, started = true)?.id)
        assertEquals("mission", Tips.check(night, HashSet(), started = false)?.id, "the mission comes first")
        seen.add("night")
        assertFalse(Tips.check(night, seen, started = true)?.id == "night")
        // By day there's nothing to say about the dark.
        assertNull(Tips.check(World(Campaign.DUST_GATE, seed = 3), hashSetOf("mission"), started = true))
    }

    @Test
    fun deepWellsCardsStepNeedsOnlyTheCardsThatGetYouDown() {
        val w = World(Campaign.DEEP_WELL, seed = 3)
        fun cards() = checklist(w).single { it.task.text.startsWith("Cards") }
        assertFalse(cards().done)
        w.facility.cards.add(Card.AMBER)
        assertFalse(cards().done)
        // In by the intake or the cargo ramp, you never need the green card.
        w.facility.cards.add(Card.RED)
        assertTrue(cards().done)
        assertFalse(w.facility.has(Card.GREEN))
    }
}
