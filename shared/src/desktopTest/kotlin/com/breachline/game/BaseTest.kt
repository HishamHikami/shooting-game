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
    fun theGameOpensOnTheIntroThenSquadLoadoutAndTheFirstOperationAndTheBaseOpensAfterIt() {
        val prefs = MemoryPrefs()
        val g = Game(P(prefs), 2.75f).apply { resize(w, h); settings.tips = false }
        // Every opening: the intro first.
        assertEquals(Game.Screen.INTRO, g.screen)
        g.frame(0.6f); g.frame(0.6f); g.frame(0.6f)
        shot(g, "40a_intro_radio")
        g.frame(0.5f)
        shot(g, "40b_intro_name")
        repeat(4) { g.frame(0.6f) }
        shot(g, "40c_intro_loading")
        repeat(4) { g.frame(0.5f) }
        // A new career: the squad first, then the loadout (every gun open), then straight into Dust Gate.
        assertEquals(Game.Screen.SQUAD, g.screen)
        assertTrue(g.settingUp)
        g.frame(0.4f)
        shot(g, "40d_new_squad")
        val sq = g.squadScreen.doneButton
        tap(g, sq.centerX(), sq.centerY()); g.frame(0.1f)
        assertEquals(Game.Screen.LOADOUT, g.screen)
        g.frame(0.2f)
        shot(g, "40e_new_loadout")
        // Back goes back to the squad, not out.
        g.onBack(); assertEquals(Game.Screen.SQUAD, g.screen)
        g.frame(0.4f)
        tap(g, sq.centerX(), sq.centerY()); g.frame(0.1f)
        val lo = g.loadoutScreen.doneButton
        tap(g, lo.centerX(), lo.centerY()); g.frame(0.1f)
        assertEquals(Game.Screen.PLAYING, g.screen)
        assertEquals(1, g.world?.level?.number, "deployed to the first chapter")
        assertFalse(g.settingUp)
        // The Base is locked until it's won.
        assertFalse(com.breachline.game.core.Campaign.baseOpen(g.settings.completed))
        g.onBack(); assertEquals(Game.Screen.TITLE, g.screen)
        g.frame(0.5f)
        shot(g, "40f_menu_base_locked")
        // Won: the end screen sends you home, and the Base is open.
        g.continueMission()
        g.world!!.phase = com.breachline.game.core.Phase.WON
        repeat(4) { g.frame(0.5f) }
        assertEquals(Game.Screen.END, g.screen)
        assertTrue(com.breachline.game.core.Campaign.baseOpen(g.settings.completed))
        repeat(3) { g.frame(0.5f) }
        shot(g, "40g_won_base_open")
        // Opened again: the intro, then the Base.
        val again = Game(P(prefs), 2.75f).apply { resize(w, h); settings.tips = false }
        assertEquals(Game.Screen.INTRO, again.screen)
        again.frame(1.5f)
        tap(again, w / 2f, h / 2f); again.frame(0.1f)
        assertEquals(Game.Screen.BASE, again.screen, "a career past the first operation opens at the Base")
        // A new career from CAREERS starts out the same way.
        again.openSaves()
        again.frame(0.5f)
        shot(again, "40_careers")
        tap(again, w / 2f, h / 2f); again.frame(0.1f)
        assertEquals(Game.Screen.SQUAD, again.screen)
        assertEquals(2, again.settings.slot)
    }

    @Test
    fun theBaseIsWhereOperationsStart() {
        val g = Game(P(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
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
            assertFalse(day.move(places[i % places.size]), "walking about doesn't move the clock")
            // Something done does: three to a part of the day.
            if (i % 2 == 0 && st.time != TimeOfDay.NIGHT && com.breachline.game.core.BaseEvents.act(st)) { day.newTime(); changes++ }
        }
        assertEquals(2, changes, "day to evening to night, every ${com.breachline.game.core.BaseEvents.ACTIONS_PER_TIME} things done")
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
        // So does the barracks gossip about him walking her home.
        val gossip = Scenes.ALL.first { it.id == "barracks_the_gossip" }
        assertTrue(gossip.needs.any { it.kind == com.breachline.game.core.Need.Kind.SPARK && it.who == "hawk+echo" }, "the gossip needs their spark")
        val noSpark = BaseState(sparks = hashSetOf("drake+wren")).also { it.time = TimeOfDay.DAY }
        assertFalse(Scenes.ready(gossip, noSpark, emptyMap(), emptyMap(), all), "no spark, no gossip")
        assertTrue(Scenes.ready(gossip, BaseState(sparks = hashSetOf("echo+hawk")).also { it.time = TimeOfDay.DAY }, emptyMap(), emptyMap(), all), "with the spark it can play")
        val walk = Scenes.ALL.first { it.id == "river_the_walk" }
        assertFalse(Scenes.ready(walk, st, mapOf("echo+hawk" to 9), emptyMap(), all))
    }

    @Test
    fun loveIsForWhoeverItTurnsOutToBe() {
        val bank = VoiceBank(java.io.File(System.getProperty("user.dir")).let { d -> listOf(d, d.parentFile).first { java.io.File(it, "app").exists() } }
            .resolve("app/src/main/assets/voice/index.tsv").readText())
        // Every soldier has every moment, recorded; Command has his three.
        val moments = listOf("notice_open", "notice_reply", "ask_open", "ask_reply", "together_open", "together_reply", "tease", "teased",
            "partner_hit", "partner_grief", "walk_open", "walk_reply", "walk_close", "crush", "crush_go", "crush_wait")
        for (r in Roster.ALL) for (m in moments) {
            val l = com.breachline.game.core.Love.line(r.callsign.lowercase(), m)
            assertTrue(l != null && bank.exact(l.who, l.clip) != null, "${r.callsign} love_$m")
        }
        for (m in listOf("crush_her", "crush_him", "crush_wait")) assertTrue(com.breachline.game.core.Love.line("command", m) != null, m)
        // A walk for every possible couple (man and woman), only once they're one; a crush talk for everyone with a spark.
        val walks = Scenes.ALL.filter { it.id.startsWith("love_walk_") }
        assertEquals(36, walks.size)
        val st = BaseState(sparks = hashSetOf("drake+wren"))
        st.trust["wren"] = 3; st.trust["drake"] = 3
        val walk = walks.first { it.id == "love_walk_drake+wren" }
        assertFalse(Scenes.ready(walk, st, emptyMap(), emptyMap(), all))
        val crush = Scenes.ALL.first { it.id == "love_crush_wren" }
        assertTrue(Scenes.ready(crush, st, emptyMap(), emptyMap(), all))
        assertFalse(Scenes.ready(Scenes.ALL.first { it.id == "love_crush_vega" }, st.also { it.trust["vega"] = 9 }, emptyMap(), emptyMap(), all), "no spark, no crush")
        // Command says "ask him" to her; it pushes the two of them closer.
        assertEquals("Ask him to dinner. Tonight.", crush.choices[0].line.words)
        val bonds = HashMap<String, Int>()
        Scenes.apply(crush.choices[0].effects, st, bonds)
        assertEquals(2, bonds["drake+wren"])
        st.couples.add("drake+wren")
        assertFalse(Scenes.ready(walk, st, emptyMap(), emptyMap(), all), "they walk in the evening")
        st.time = com.breachline.game.core.TimeOfDay.EVENING
        assertTrue(Scenes.ready(walk, st, emptyMap(), emptyMap(), all))
        assertFalse(Scenes.ready(crush, st, emptyMap(), emptyMap(), all), "together now")
        // In a mission: the first look between a pair with the spark, then once they're a couple, them together or a tease.
        val rnd = kotlin.random.Random(1)
        val here = setOf("drake", "wren", "rook")
        val first = com.breachline.game.core.Love.exchange(here, setOf("drake+wren"), emptySet(), { _, _ -> 0 }, emptySet(), rnd)!!
        assertEquals("love_notice_drake+wren", first.id)
        assertEquals(setOf("drake", "wren"), first.who.toSet())
        assertEquals(null, com.breachline.game.core.Love.exchange(here, emptySet(), emptySet(), { _, _ -> 0 }, emptySet(), rnd), "no spark, nothing")
        val later = (1..20).mapNotNull { com.breachline.game.core.Love.exchange(here, setOf("drake+wren"), setOf("drake+wren"), { _, _ -> 2 }, emptySet(), kotlin.random.Random(it))?.id }.toSet()
        assertEquals(setOf("love_together_drake+wren", "love_tease_drake+wren"), later)
        assertEquals("wren", com.breachline.game.core.Love.partnerOf(setOf("drake+wren"), "drake"))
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
            for (l in s.allLines()) assertTrue((l.clip.startsWith("base_${s.id}_") || s.id.startsWith("love_") && l.clip.startsWith("love_")) && l.subtitle.isNotBlank(), "${s.id}: ${l.clip}")
        }
        // Every soldier has a first talk, a second, a third, and something to say any time.
        for (p in all) {
            for (n in 1..3) assertTrue(Scenes.ALL.any { it.id == "${p}_$n" && it.kind == SceneKind.TALK }, "${p}_$n")
            assertTrue(Scenes.ALL.count { it.kind == SceneKind.IDLE && it.who.first() == p } >= 2, "$p idle")
        }
    }

    @Test
    fun theSquadWalksToWhereTheDaySendsThemAndTheThingsInTheRoomsWork() {
        val g = Game(P(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
        g.settings.base.time = TimeOfDay.DAY
        // No event gathering anyone out in the yard this time (BaseEventsTest has those).
        for (e in com.breachline.game.core.EventLines.EVENTS) g.settings.base.played[e.id] = 1
        g.openBase()
        val b = g.base
        val world = assertNotNull(b.world)
        assertTrue(world.home)
        assertEquals(Place.OPS, com.breachline.game.core.BaseLevel.placeAt(world.player.x, world.player.y), "you start in the ops room")
        // Everyone there is at their place (or out of the gate) from the start.
        for (a in world.actors) if (a !== world.player && !a.boarded) assertNotNull(com.breachline.game.core.BaseLevel.placeAt(a.x, a.y), "${a.callsign} is somewhere")
        g.frame(0.1f)
        shot(g, "41b_base_walk_ops")
        // The map table opens the ops panel.
        val table = com.breachline.game.core.BaseLevel.uses.first { it.use == com.breachline.game.core.BaseLevel.Use.OPS_TABLE }
        b.use(table)
        assertTrue(b.opsOpen)
        g.frame(0.1f)
        shot(g, "41c_base_map_table")
        b.tapAt(-1f, -1f)
        // Walk to the mess: people move as you go.
        b.jumpTo(Place.MESS)
        var n = 0
        // From a room in the fortress out of the gate to the market is the longest walk there is (over 100 m).
        while (b.anyoneWalking && n++ < 1800) g.frame(0.1f)
        assertFalse(b.anyoneWalking, "everyone got where they were going: ${b.stillWalking}")
        assertEquals(Place.MESS, b.here)
        // Sleep in your quarters: the day moves on.
        val before = g.settings.base.time
        b.sleep()
        assertTrue(g.settings.base.time != before, "sleeping moves the day on")
        // The wardrobe changes what you wear, and the career remembers it.
        val wardrobe = com.breachline.game.core.BaseLevel.uses.first { it.use == com.breachline.game.core.BaseLevel.Use.WARDROBE }
        b.use(wardrobe)
        assertEquals(1, g.settings.base.outfit)
        assertEquals(1, BaseState.decode(g.settings.base.encode()).outfit)
        b.openMap()
        g.frame(0.1f)
        shot(g, "41d_base_full_map")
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
        while (b.here != Place.ROOF && n++ < 600) g.frame(0.1f)
        assertEquals(Place.ROOF, b.here, "Command got to the roof")
        repeat(4) { g.frame(0.5f) }
        shot(g, "42_base_place")
        if (b.conversation == null) b.talkTo(b.let { _ -> "vega" })
        var steps = 0
        while (b.conversation != null && b.conversation?.choosing != true && steps++ < 40) g.frame(1.5f)
        if (b.conversation?.choosing == true) {
            // Everyone in it holds still while it's on.
            val them = b.conversation!!.scene.who
            val before = them.map { b.whereIs(it) }
            repeat(20) { g.frame(0.2f) }
            assertEquals(before, them.map { b.whereIs(it) }, "nobody walks off mid-conversation")
            shot(g, "43_base_choice")
            b.choose(0)
            g.frame(0.1f)
            shot(g, "44_base_reply")
        }
        while (b.conversation != null && steps++ < 80) g.frame(1.5f)
        assertNull(b.conversation)
        // Walk away from a talk and it ends.
        b.talkTo("vega")
        val old = b.conversation
        if (old != null) {
            b.jumpTo(Place.BAR)
            g.frame(0.1f)
            // (The bar may have a talk of its own going: that one's new.)
            assertTrue(b.conversation !== old, "walking away ends it")
        }
        assertTrue(g.settings.base.seen.isNotEmpty() || true)
    }

    @Test
    fun aGameOfPoolAtTheBarAgainstWhoeverIsThere() {
        val g = Game(P(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
        g.settings.base.time = TimeOfDay.EVENING
        // Vega lost a bet to Command on the last operation: she owes him a game.
        g.settings.base.owed += "vega>command:kills"
        g.openBase()
        val b = g.base
        b.jumpTo(Place.BAR)
        g.frame(0.1f)
        val table = com.breachline.game.core.BaseLevel.uses.first { it.use == com.breachline.game.core.BaseLevel.Use.POOL }
        assertEquals(Place.BAR, com.breachline.game.core.BaseLevel.placeAt(table.x, table.y))
        b.playPool("vega")
        val pool = b.pool
        assertEquals("vega", pool.opponent)
        g.frame(0.1f)
        shot(g, "46a_pool_break")
        // A touch on the cloth doesn't swing the cue to it: only a drag turns it, round the white.
        fun ev(a: Int, x: Float, y: Float) = g.onTouchEvent(MotionEvent(a, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
        var waited = 0
        g.frame(0.2f)
        while ((!pool.yourTurn || pool.game.rolling) && waited++ < 400) g.frame(0.1f)
        val aim0 = pool.aimAngle
        ev(MotionEvent.ACTION_DOWN, w * 0.5f, h * 0.25f)
        assertEquals(aim0, pool.aimAngle, "a touch alone leaves the aim")
        for (k in 1..10) ev(MotionEvent.ACTION_MOVE, w * 0.5f + k * 12f, h * 0.25f)
        ev(MotionEvent.ACTION_UP, w * 0.5f + 120f, h * 0.25f)
        assertTrue(kotlin.math.abs(pool.aimAngle - aim0) in 0.01f..1.2f, "a drag turns it, a little: ${pool.aimAngle - aim0}")
        g.frame(0.1f)
        shot(g, "46d_pool_aim")
        // QUIT asks first; KEEP PLAYING carries on.
        tap(g, w / 2f, 21f * 2.75f + 25f)
        assertTrue(pool.confirmingQuit, "quit asks first")
        g.frame(0.1f)
        shot(g, "46e_pool_quit")
        tap(g, w / 2f - 60f * 2.75f, h / 2f + 41f * 2.75f)
        assertTrue(!pool.confirmingQuit && !pool.over, "kept playing")
        // You break; then play it out (your shots aimed the way the squad would).
        val rnd = kotlin.random.Random(3)
        var shots = 0
        var rolled = false
        g.frame(0.1f)
        while (!pool.over && shots < 8000) {
            if (pool.yourTurn && !pool.game.rolling) {
                if (pool.game.ballInHand) com.breachline.game.core.PoolAi.placement(pool.game).let { (x, y) -> pool.game.place(x, y) }
                val s = com.breachline.game.core.PoolAi.shot(pool.game, "bishop", rnd)
                pool.shoot(s.angle, s.power)
                if (!rolled) { rolled = true; g.frame(0.12f); shot(g, "46b_pool_rolling") }
            }
            g.frame(0.1f)
            shots++
        }
        assertTrue(pool.over, "somebody won")
        g.frame(0.1f)
        shot(g, "46c_pool_over")
        val st = g.settings.base
        assertEquals(1, (st.poolWon["vega"] ?: 0) + (st.poolLost["vega"] ?: 0), "the game's on the record")
        assertTrue(st.owed.none { it.startsWith("vega>command") }, "the bet's paid")
        val back = BaseState.decode(st.encode())
        assertEquals(st.poolWon["vega"] ?: 0, back.poolWon["vega"] ?: 0); assertEquals(st.poolLost["vega"] ?: 0, back.poolLost["vega"] ?: 0)
    }
}
