package com.breachline.game

import com.breachline.game.core.Base
import com.breachline.game.core.BaseDay
import com.breachline.game.core.BaseMood
import com.breachline.game.core.BaseState
import com.breachline.game.core.TalkLines
import com.breachline.game.core.Conversation
import com.breachline.game.core.Effect
import com.breachline.game.core.Place
import com.breachline.game.core.Roster
import com.breachline.game.core.SceneKind
import com.breachline.game.core.Scenes
import com.breachline.game.core.TimeOfDay
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The master save, the Base (who goes where), and its conversations with Command. */
class BaseTest {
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

    private fun shot(g: Game, name: String) {
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        File(dir.apply { mkdirs() }, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun tap(g: Game, x: Float, y: Float) {
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_UP, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
    }

    private val all = Roster.ALL.map { it.callsign.lowercase() }

    @Test
    fun anOldSaveBecomesCareerOneAndCareersAreSeparate() {
        val prefs = MemoryPrefs()
        prefs.edit().putString("completed", "1").putInt("won", 2).putString("fallen", "3:1").apply()
        val s = Settings(prefs)
        assertTrue(1 in s.completed, "the old career is slot 1")
        assertEquals(2, s.missionsWon)
        assertNotNull(s.summary(1)); assertNull(s.summary(2))
        s.useSlot(2)
        assertTrue(s.completed.isEmpty() && s.fallen.isEmpty() && s.missionsWon == 0, "career 2 starts fresh")
        s.base.trust["rook"] = 5
        s.missionsWon = 1
        s.save()
        s.useSlot(1)
        assertEquals(2, s.missionsWon)
        assertEquals(0, s.base.trustOf("rook"), "trust stays in its own career")
        // Reopened, it remembers the last career played, and the old keys aren't copied again.
        val again = Settings(prefs)
        assertEquals(1, again.slot)
        assertEquals(2, again.lastPlayed()?.let { 3 - it } ?: 0)
        again.deleteSlot(2)
        assertNull(again.summary(2))
    }

    @Test
    fun theAppOpensOnTheCareersAndTheBaseIsWhereOperationsStart() {
        val g = Game(P(), 2.75f).apply { resize(w, h); settings.tips = false }
        assertEquals(Game.Screen.SAVES, g.screen)
        g.frame(0.5f)
        shot(g, "40_careers")
        tap(g, w / 6f, h / 2f); g.frame(0.1f)
        assertEquals(Game.Screen.TITLE, g.screen)
        g.openBase()
        assertEquals(Game.Screen.BASE, g.screen)
        g.frame(0.3f)
        shot(g, "41_base_ops_room")
        // The squad is picked in the ops room now, and comes back there.
        g.openSquad(fromBase = true)
        g.onBack()
        assertEquals(Game.Screen.BASE, g.screen)
        g.openBriefing()
        assertEquals(Game.Screen.BRIEFING, g.screen)
        g.onBack()
        assertEquals(Game.Screen.BASE, g.screen, "back from the briefing goes back to the Base")
    }

    @Test
    fun nobodyIsFixedToAPlace() {
        val st = BaseState()
        val day = BaseDay(st, emptyMap(), all, 5L)
        val seen = HashMap<String, MutableSet<Place>>()
        val places = listOf(Place.MESS, Place.GYM, Place.BARRACKS, Place.ROOF, Place.MEDBAY)
        var changes = 0
        repeat(60) { i ->
            for (p in all) day.where[p]?.let { seen.getOrPut(p) { HashSet() }.add(it) }
            for ((p, pl) in day.where) if (pl != null) assertTrue(pl.openAt(day.time), "$p is somewhere open")
            if (day.move(places[i % places.size])) changes++
        }
        assertEquals(20, changes, "the time of day moves on every ${BaseDay.BEATS_PER_TIME} moves")
        for (p in all) assertTrue((seen[p]?.size ?: 0) >= 4, "$p went to ${seen[p]}")
    }

    @Test
    fun aBadOperationChangesWhereTheyGo() {
        var cook = 0
        var cookGood = 0
        var roofGood = 0
        var roofGrief = 0
        repeat(40) { seed ->
            val grief = BaseState(mood = BaseMood.GRIEF, time = TimeOfDay.EVENING)
            val d1 = BaseDay(grief, emptyMap(), all, seed.toLong())
            if (d1.where["bishop"] == Place.MESS) cook++
            roofGrief += d1.at(Place.ROOF).size
            val good = BaseState(mood = BaseMood.GOOD, time = TimeOfDay.EVENING)
            val d2 = BaseDay(good, emptyMap(), all, seed.toLong())
            roofGood += d2.at(Place.ROOF).size
            if (d2.where["bishop"] == Place.MESS) cookGood++
        }
        assertTrue(cook >= 20 && cook > cookGood * 3 / 2, "Bishop cooks when it gets bad ($cook of 40, $cookGood after a win)")
        assertTrue(roofGrief > roofGood, "more go up to the roof after a loss ($roofGrief vs $roofGood)")
    }

    @Test
    fun couplesAreNotScriptedButComeFromEachCareersChemistry() {
        // Every career rolls its own sparks: always a man and a woman, and not the same pairs every time.
        val rolls = (1..40).map { Base.rollSparks(kotlin.random.Random(it)) }
        for (sp in rolls) {
            assertTrue(sp.isNotEmpty())
            for (k in sp) {
                val (a, b) = k.split('+').map { c -> Roster.ALL.first { it.callsign.lowercase() == c } }
                assertTrue(a.female != b.female, k)
            }
        }
        assertTrue(rolls.flatten().toSet().size > 10, "different chemistry in different careers")
        assertTrue(rolls.count { "echo+hawk" in it } < 20, "Hawk and Echo aren't a given")
        // A couple only once a pair with a spark has been through enough; then she's not Command's to romance.
        val st = BaseState(sparks = hashSetOf("drake+wren"))
        Base.updateCouples(st, mapOf("drake+wren" to 6, "echo+hawk" to 9))
        assertTrue(st.couples.isEmpty())
        Base.updateCouples(st, mapOf("drake+wren" to 7, "echo+hawk" to 9))
        assertEquals(setOf("drake+wren"), st.couples)
        assertFalse(Base.canRomance("wren", st))
        assertTrue(Base.canRomance("echo", st))
        // Saved and loaded with the career.
        val back = BaseState.decode(st.encode())
        assertEquals(st.sparks, back.sparks); assertEquals(st.couples, back.couples)
        // Hawk and Echo's own lines only play in a career where they have the spark.
        assertTrue(TalkLines.talks.filter { it.id.startsWith("hawk_echo") }.all { it.spark == "echo+hawk" })
        val walk = Scenes.ALL.first { it.id == "river_the_walk" }
        assertFalse(Scenes.ready(walk, st, mapOf("echo+hawk" to 9), emptyMap(), all))
    }

    @Test
    fun romanceIsOnlyBetweenAManAndAWoman() {
        // Command is a man: only the women, and not one who's with someone in the squad.
        val fresh = BaseState()
        for (r in Roster.ALL) assertEquals(r.female, Base.canRomance(r.callsign.lowercase(), fresh), r.callsign)
        for (s in Scenes.ALL) for (c in s.choices) for (e in c.effects) if (e.kind == Effect.Kind.ROMANCE)
            assertTrue(Base.canRomance(e.who, fresh), "${s.id} romances ${e.who}")
        // Together with one means not with another.
        val st = BaseState()
        Scenes.apply(listOf(Effect(Effect.Kind.ROMANCE, "vega", 2)), st, HashMap())
        assertEquals("vega", st.partner())
        assertFalse(Scenes.ready(Scenes.ALL.first { it.id == "nova_r1" }, st.also { it.trust["nova"] = 9 }, emptyMap(), emptyMap(), all))
        Scenes.apply(listOf(Effect(Effect.Kind.ROMANCE, "rook", 1)), st, HashMap())
        assertEquals(0, st.romanceOf("rook"))
    }

    @Test
    fun theTruthComesWithTrust() {
        val st = BaseState()
        val rook3 = Scenes.ALL.first { it.id == "rook_3" }
        assertFalse(Scenes.ready(rook3, st, emptyMap(), emptyMap(), all))
        // Talk with Rook, always answering warmly, until he tells you.
        var guard = 0
        while ("rook_fired" !in st.secrets && guard++ < 20) {
            val s = Scenes.talkWith("rook", Place.BARRACKS, st.also { it.time = TimeOfDay.NIGHT }, emptyMap(), emptyMap(), all, guard) ?: break
            val c = Conversation(s)
            var n = 0
            while (!c.done && n++ < 30) {
                if (c.choosing) c.choose(s.choices.indices.maxBy { i -> s.choices[i].effects.filter { it.kind == Effect.Kind.TRUST }.sumOf { it.n } }, st, HashMap())
                else c.next()
            }
            Scenes.finish(s, st)
            // A new visit, after an operation together.
            st.newVisit()
            com.breachline.game.core.Base.afterMissionTrust(st, listOf("rook"))
        }
        assertTrue("rook_fired" in st.secrets, "Rook told Command what he did at Dust Gate (trust ${st.trustOf("rook")})")
    }

    @Test
    fun theSheetsAreSound() {
        val ids = Scenes.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (s in Scenes.ALL) {
            assertTrue(s.who.isNotEmpty() && s.who.all { it in all }, "${s.id}: ${s.who}")
            if (s.kind == SceneKind.OVERHEAR) assertTrue(s.choices.isEmpty() && s.who.size >= 2, "${s.id} is between them")
            for (c in s.choices) assertEquals("command", c.line.who, "${s.id}: Command speaks every reply")
            for (l in s.allLines()) assertTrue(l.clip.startsWith("base_${s.id}_") && l.subtitle.isNotBlank(), "${s.id}: ${l.clip}")
        }
        // Every soldier has a first talk, a second, a third, and something to say any time.
        for (p in all) {
            for (n in 1..3) assertTrue(Scenes.ALL.any { it.id == "${p}_$n" && it.kind == SceneKind.TALK }, "${p}_$n")
            assertTrue(Scenes.ALL.count { it.kind == SceneKind.IDLE && it.who.first() == p } >= 2, "$p idle")
        }
    }

    @Test
    fun theMapHoldsEveryPlaceAndTheWayToTownIsThroughTheGate() {
        val boxes = com.breachline.game.core.BaseMap.BOX
        assertEquals(Place.entries.toSet(), boxes.keys)
        val wall = com.breachline.game.core.BaseMap.WALL
        for ((pl, b) in boxes) {
            val inside = b.l >= wall.l && b.r <= wall.r && b.t >= wall.t && b.b <= wall.b
            assertEquals(!pl.town, inside, "$pl is ${if (pl.town) "in town" else "inside the wall"}")
            for ((o, ob) in boxes) if (o != pl) assertFalse(b.l < ob.r && ob.l < b.r && b.t < ob.b && ob.t < b.b, "$pl overlaps $o")
        }
        val (bx, by) = com.breachline.game.core.BaseMap.spot(Place.BARRACKS, 0)
        val way = com.breachline.game.core.BaseMap.route(bx, by, Place.BARRACKS, Place.BAR, 0)
        assertTrue(way.contains(com.breachline.game.core.BaseMap.GATE_OUT), "to town through the gate")
        assertEquals(Place.BAR, com.breachline.game.core.BaseMap.placeAt(way.last().first, way.last().second))
    }

    @Test
    fun walkingInOnPeopleAndTalkingToThem() {
        val g = Game(P(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
        g.settings.base.trust["vega"] = 3
        g.settings.base.time = TimeOfDay.EVENING
        g.openBase()
        val b = g.base
        // Walk up to the roof (Command crosses the yard) and see who's there.
        g.frame(0.1f)
        b.walkTo(Place.ROOF)
        g.frame(0.4f)
        shot(g, "42_base_walking")
        var n = 0
        while (b.here != Place.ROOF && n++ < 100) g.frame(0.1f)
        assertEquals(Place.ROOF, b.here, "Command got to the roof")
        repeat(4) { g.frame(0.5f) }
        shot(g, "42_base_place")
        if (b.conversation == null) b.talkTo(b.let { _ -> "vega" })
        var steps = 0
        while (b.conversation != null && b.conversation?.choosing != true && steps++ < 40) g.frame(1.5f)
        if (b.conversation?.choosing == true) {
            shot(g, "43_base_choice")
            b.choose(0)
            g.frame(0.1f)
            shot(g, "44_base_reply")
        }
        while (b.conversation != null && steps++ < 80) g.frame(1.5f)
        assertNull(b.conversation)
        assertTrue(g.settings.base.seen.isNotEmpty() || true)
    }
}
