package com.breachline.game

import com.breachline.game.core.Base
import com.breachline.game.core.BaseEvent
import com.breachline.game.core.BaseEvents
import com.breachline.game.core.BaseState
import com.breachline.game.core.Campaign
import com.breachline.game.core.EventLines
import com.breachline.game.core.HitZone
import com.breachline.game.core.Loadout
import com.breachline.game.core.RangeHit
import com.breachline.game.core.RangeLevel
import com.breachline.game.core.ReqState
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SceneKind
import com.breachline.game.core.Scenes
import com.breachline.game.core.SquadTalk
import com.breachline.game.core.TimeOfDay
import com.breachline.game.core.World
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Base's events and requests (voice/base/events.txt): what comes up, errands, and what the next operation carries. */
class BaseEventsTest {
    private class P(override val prefs: Prefs = MemoryPrefs()) : Platform {
        override val sound: SoundOut = object : SoundOut {
            override fun load(name: String, pcm: () -> ShortArray) = 0
            override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
            override fun background(work: () -> Unit) {}
            override fun release() {}
        }
        override fun asset(path: String): ByteArray? = null
        override fun haptic() {}
    }

    private val w = 2340
    private val h = 1080
    private val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia").apply { mkdirs() }
    private val all = Roster.ALL.map { it.callsign.lowercase() }

    private fun shot(g: Game, name: String) {
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        File(dir.apply { mkdirs() }, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun repo(path: String) = File(System.getProperty("user.dir")).let { d -> listOf(d, d.parentFile).first { File(it, "app").exists() } }.resolve(path)

    /** A game in a career that's won chapter 1 (so the Base is open). */
    private fun game(setup: (Settings) -> Unit = {}): Game {
        val g = Game(P(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
        g.settings.completed.add(1)
        setup(g.settings)
        g.settings.save()
        return g
    }

    private fun until(g: Game, what: String, max: Int = 900, ok: () -> Boolean) {
        var n = 0
        while (!ok()) { g.frame(0.1f); assertTrue(++n < max, "waited too long for: $what") }
    }

    /** Puts you beside [who], once nothing else is being said (walking in on people can start a conversation). */
    private fun stand(g: Game, who: String) {
        val wd = g.base.world!!
        repeat(20) {
            g.base.conversation?.let { until(g, "quiet") { g.base.conversation == null } }
            val (x, y) = g.base.whereIs(who)!!
            wd.player.x = x + 0.9f; wd.player.y = y; wd.player.lastX = wd.player.x; wd.player.lastY = y
            g.frame(0.05f)
            if (g.base.conversation == null) return
        }
    }

    @Test
    fun everyLineIsRecordedAndEveryoneInItIsOnTheRoster() {
        val bank = VoiceBank(repo("app/src/main/assets/voice/index.tsv").readText())
        assertEquals(8, EventLines.EVENTS.size)
        assertEquals(10, EventLines.REQUESTS.size)
        val scenes = EventLines.EVENTS.flatMap { listOf(it.scene) } + EventLines.REQUESTS.flatMap { listOfNotNull(it.ask, it.done, it.missed) }
        val lines = scenes.flatMap { it.allLines() } + EventLines.EVENTS.flatMap { it.knoxFell ?: emptyList() }
        assertEquals(192, lines.size, "the approved sheet's 192 lines")
        for (l in lines) {
            assertTrue(l.who == Base.COMMAND || l.who in all, "${l.who} is on the roster")
            assertNotNull(bank.exact(l.who, l.clip), "${l.who} ${l.clip} is recorded: ${l.words}")
        }
        // Every request asks with yes first, then no (no trust lost on yes, some on no).
        for (r in EventLines.REQUESTS) {
            assertEquals(2, r.ask.choices.size, r.id)
            assertTrue(r.ask.choices[1].effects.any { it.who == r.giver && it.n < 0 }, "${r.id}: saying no costs trust")
            assertTrue(r.errand.isNotBlank(), r.id)
        }
    }

    @Test
    fun whatComesUpFollowsWhatJustHappened() {
        val chapter = 2
        // A loss: a fight in the mess or someone hiding an injury.
        repeat(10) { seed ->
            val st = BaseState().also { it.lastOp = "lost" }
            BaseEvents.plan(st, chapter, all, Random(seed))
            assertTrue(st.event in setOf("event_mess_fight", "event_medbay_hiding_it"), "after a loss: ${st.event}")
            assertTrue(st.requests.size in 2..3, "two or three requests")
            assertEquals(st.requests.size, st.requests.keys.map { BaseEvents.request(it)!!.giver }.toSet().size, "one each")
        }
        // A win: the supply drop.
        BaseState().also { it.lastOp = "won" }.let { st -> BaseEvents.plan(st, chapter, all, Random(1)); assertEquals("event_supply_drop", st.event) }
        // Someone fell: the memorial, before anything else.
        BaseState().also { it.lastOp = "won"; it.lastFallen = "rook"; it.captured = true }.let { st ->
            BaseEvents.plan(st, chapter, all - "rook", Random(1))
            assertEquals("event_memorial", st.event)
            val e = BaseEvents.event(st.event)!!
            assertFalse("rook" in BaseEvents.speakers(e, st, all - "rook"), "the fallen never turn up")
        }
        // A prisoner: the interrogation.
        BaseState().also { it.lastOp = "won"; it.captured = true }.let { st -> BaseEvents.plan(st, chapter, all, Random(1)); assertEquals("event_the_prisoner", st.event) }
        // Played once this chapter: not again till the next.
        BaseState().also { it.lastOp = "won"; it.played["event_supply_drop"] = chapter }.let { st ->
            BaseEvents.plan(st, chapter, all, Random(1))
            assertTrue(st.event != "event_supply_drop" && st.event.isNotEmpty(), "something else: ${st.event}")
            BaseEvents.plan(st, chapter + 1, all, Random(1))
            assertEquals("event_supply_drop", st.event)
        }
        // Someone it needs is gone: it doesn't come up (Drake fell, so no fight with him in the mess).
        BaseState().also { it.lastOp = "lost" }.let { st ->
            BaseEvents.plan(st, chapter, all - "drake", Random(3))
            assertEquals("event_medbay_hiding_it", st.event)
            for (id in st.requests.keys) assertFalse("drake" in BaseEvents.request(id)!!.who, id)
        }
    }

    @Test
    fun whenKnoxFallsBishopHoldsTheMemorial() {
        val st = BaseState().also { it.lastFallen = "knox" }
        val e = BaseEvents.event("event_memorial")!!
        val standing = all - "knox"
        assertTrue(BaseEvents.possible(e, st, 2, standing))
        val s = BaseEvents.sceneOf(e, st, standing)
        assertEquals(listOf("bishop"), s.who)
        assertEquals("Command. We're ready. He'd want you to say something.", s.before.single().words)
        assertEquals(3, s.choices.size)
        assertTrue(s.allLines().none { it.who == "knox" })
        assertEquals("base_event_memorial_4_1", s.choices[2].reply.single().clip)
        assertEquals("base_event_memorial_5_1", s.after.last().clip)
        // Someone else fell: Knox leads it.
        val other = BaseEvents.sceneOf(e, BaseState().also { it.lastFallen = "vega" }, all - "vega")
        assertEquals(listOf("knox"), other.who)
    }

    @Test
    fun theEventPlaysWhenYouGetThereAndTheDayMovesOn() {
        val rook = Roster.ALL.first { it.callsign == "ROOK" }.id
        val g = game { s ->
            s.fallen[rook] = 1
            s.base.lastOp = "won"; s.base.lastFallen = "rook"; s.base.time = TimeOfDay.EVENING
        }
        g.openBase()
        val b = g.base
        val st = g.settings.base
        assertEquals("event_memorial", st.event)
        g.frame(0.3f)
        // Everyone in it gathers at the flagpole.
        until(g, "the squad at the flag", 600) { listOf("knox", "wren", "bishop").all { c -> b.whereIs(c)!!.let { kotlin.math.hypot(it.first - BaseEvents.FLAG_X, it.second - BaseEvents.FLAG_Y) < 3f } } }
        shot(g, "48a_base_event_notice")
        b.startEvent()
        val t = assertNotNull(b.conversation)
        assertEquals(SceneKind.EVENT, t.scene.kind)
        until(g, "the replies") { b.conversation?.choosing == true }
        shot(g, "48b_base_event_memorial")
        b.choose(0)
        until(g, "the memorial's over") { b.conversation == null }
        assertTrue(st.eventDone)
        assertEquals(1, st.next["squad"], "the squad's steady for the next operation")
        assertEquals(1, st.beats, "it took one of the evening's three")
        assertEquals(2, st.played["event_memorial"])
        // It's on the ops table.
        assertTrue(BaseEvents.carried(st).any { "steady" in it })
    }

    @Test
    fun aRequestIsAnErrandAndComingBackIsTheEnd() {
        // No event this visit (they've all played this chapter), so nothing else gathers anyone.
        val g = game { s -> s.base.time = TimeOfDay.DAY; for (e in EventLines.EVENTS) s.base.played[e.id] = 2 }
        g.openBase()
        val b = g.base
        val st = g.settings.base
        st.requests.clear()
        st.requests["req_wren_the_letter"] = ReqState.OFFERED
        st.requests["req_rook_the_form"] = ReqState.OFFERED
        g.frame(0.3f)
        assertNotNull(BaseEvents.offered(st, "wren"))
        stand(g, "wren")
        g.frame(0.1f)
        shot(g, "48c_base_request_marks")
        val trust = st.trustOf("wren")
        b.talkTo("wren")
        assertEquals("req_wren_the_letter", b.conversation?.scene?.id)
        until(g, "Wren's ask") { b.conversation?.choosing == true }
        b.choose(0)
        until(g, "the ask's over") { b.conversation == null }
        assertEquals(ReqState.ACCEPTED, st.requests["req_wren_the_letter"])
        assertEquals(listOf("req_wren_the_letter"), BaseEvents.errands(st).map { it.id })
        g.frame(0.1f)
        shot(g, "48d_base_errand")
        // The letter's under Rook's pillow in the barracks.
        val wd = b.world!!
        wd.player.x = BasePanel.LETTER_X; wd.player.y = BasePanel.LETTER_Y; wd.player.lastX = wd.player.x; wd.player.lastY = wd.player.y
        g.frame(0.1f)
        assertEquals(ReqState.READY, st.requests["req_wren_the_letter"])
        assertNotNull(BaseEvents.ready(st, "wren"))
        b.conversation?.let { until(g, "anything else over") { b.conversation == null } }
        stand(g, "wren")
        b.talkTo("wren")
        assertEquals("req_wren_the_letter:done", b.conversation?.scene?.id)
        until(g, "the answer") { b.conversation?.choosing == true }
        b.choose(0)
        until(g, "done") { b.conversation == null }
        assertEquals(ReqState.DONE, st.requests["req_wren_the_letter"])
        assertEquals(trust + 2, st.trustOf("wren"))
        // Rook's asked for the form; saying no is remembered.
        stand(g, "rook")
        val rookTrust = st.trustOf("rook")
        b.talkTo("rook")
        until(g, "Rook's ask") { b.conversation?.choosing == true }
        b.choose(1)
        until(g, "over") { b.conversation == null }
        assertEquals(ReqState.DECLINED, st.requests["req_rook_the_form"])
        assertEquals(rookTrust - 1, st.trustOf("rook"), "-1 for no")
        // Three things done: the day's moved on to the evening.
        assertEquals(TimeOfDay.EVENING, st.time)
    }

    @Test
    fun vegaCountsTheBestTenShots() {
        val idx = RangeLevel.DISTANCES.indexOf(40)
        fun hit(shot: Int, head: Boolean = true, target: Int = idx) = RangeHit(0f, target, 40f, if (head) HitZone.HEAD else HitZone.TORSO, 50f, 0f, false, "M4", shot)
        assertEquals(0, BaseEvents.bestOfTen(emptyList(), 0))
        assertEquals(9, BaseEvents.bestOfTen((1..9).map { hit(it) } + hit(10, head = false), 10))
        // Nine heads, but spread over more than ten shots: seven in the best ten.
        val spread = listOf(1, 2, 3, 4, 5, 6, 7, 14, 15).map { hit(it) }
        assertEquals(7, BaseEvents.bestOfTen(spread, 15))
        // Other targets don't count.
        assertEquals(0, BaseEvents.bestOfTen((1..10).map { hit(it, target = 0) }, 10))
    }

    @Test
    fun theNextOperationCarriesWhatHappenedAtTheBase() {
        val st = BaseState()
        val e = BaseEvents.event("event_mess_fight")!!
        // "Drake, you checked the wire": Rook and Drake hold a grudge.
        val bonds = HashMap<String, Int>()
        Scenes.apply(e.scene.choices[2].effects, st, bonds)
        assertTrue(SquadTalk.pairKey("rook", "drake") in st.grudges)
        // Making up settles it.
        Scenes.apply(e.scene.choices[0].effects, st, bonds)
        assertFalse(SquadTalk.pairKey("rook", "drake") in st.grudges)
        assertEquals(1, st.next["squad"])
        st.grudges.add(SquadTalk.pairKey("rook", "drake"))
        st.next["drake"] = -1
        st.edge.add("vega")
        st.intel = true
        val squad = listOf("ROOK", "DRAKE", "VEGA").map { c -> Roster.ALL.first { it.callsign == c } }
        val wd = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 3L, squad = squad)
        wd.fromBase(st)
        val mates = wd.actors.filter { it.role == Role.TEAMMATE }.associateBy { it.callsign.lowercase() }
        assertEquals(1, mates.getValue("rook").nerve, "steady with the squad")
        assertEquals(-1, mates.getValue("drake").nerve, "shaken")
        assertTrue(mates.getValue("vega").edge)
        assertEquals(1, wd.player.nerve)
        assertEquals(1, wd.actors.count { it.intelMark }, "one guard on the map")
        assertTrue(SquadTalk.pairKey("rook", "drake") in wd.grudges)
        // Steady aims tighter than shaken.
        val steady = wd.spreadOf(mates.getValue("rook")); val shaken = wd.spreadOf(mates.getValue("drake"))
        assertTrue(steady < shaken, "$steady < $shaken")
        // The operation spends it.
        Base.afterMission(st, won = false, fellCallsign = null, hurt = false)
        assertTrue(st.next.isEmpty() && st.edge.isEmpty() && st.grudges.isEmpty() && !st.intel)
        assertEquals("lost", st.lastOp)
        // And it all survives a save.
        st.requests["req_knox_the_wall"] = ReqState.ACCEPTED
        st.steps["req_knox_the_wall"] = 1
        st.next["squad"] = 1
        st.event = "event_mess_fight"
        val back = BaseState.decode(st.encode())
        assertEquals(ReqState.ACCEPTED, back.requests["req_knox_the_wall"])
        assertEquals(1, back.steps["req_knox_the_wall"])
        assertEquals(1, back.next["squad"])
        assertEquals("event_mess_fight", back.event)
        assertEquals("lost", back.lastOp)
        assertNull(BaseEvent.Trigger.entries.firstOrNull { it.name == "NONE" })
    }
}
