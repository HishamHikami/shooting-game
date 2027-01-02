package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Look
import com.breachline.game.core.Order
import com.breachline.game.core.Role
import com.breachline.game.core.Tactical
import com.breachline.game.core.Team
import com.breachline.game.core.Theme
import com.breachline.game.core.VoiceEvent
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.World
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The recorded voices: every line the game asks for is in the sheets and the app, and how they're played. */
class VoiceTest {
    private fun repo(path: String) = listOf(File("../$path"), File(path)).first { it.exists() || it.parentFile?.exists() == true }

    /** The situations in a voice sheet (voice/lines/<speaker>.txt). */
    private fun situations(speaker: String) =
        repo("voice/lines/$speaker.txt").readLines().filter { it.startsWith("## ") }.map { it.removePrefix("## ").trim() }.toSet()

    /**
     * Lines written on a sheet in voice/proposed and waiting for approval (and recording): who says them, and
     * the "## key". Till then the game says nothing for them, so they may be missing from the sheets and the app.
     */
    private val proposed: Set<Pair<String, String>> by lazy {
        val out = HashSet<Pair<String, String>>()
        val dir = repo("voice/proposed")
        for (f in dir.listFiles().orEmpty().filter { it.name.endsWith(".txt") }) {
            var key: String? = null
            val sheetSpeaker = f.readLines().firstOrNull()?.removePrefix("# ")?.substringBefore(' ')?.lowercase()
            for (l in f.readLines()) {
                if (l.startsWith("## ")) { key = l.removePrefix("## ").substringBefore(' ').trim(); continue }
                val k = key ?: continue
                val who = Regex("^([a-z]+): ").find(l)?.groupValues?.get(1)
                if (who != null) out += who to k else if (l.isNotBlank() && !l.startsWith("#") && sheetSpeaker != null) out += sheetSpeaker to k
            }
        }
        out
    }

    private val squadAsks = VoiceLine.values().filter { !it.hostile && it != VoiceLine.ORDER && it != VoiceLine.TALK && it != VoiceLine.COMMAND }.map { it.key }.toSet() +
        // REGROUP ALL: they answer as to REGROUP. GO: nothing to answer, they go.
        Order.values().filter { it != Order.REGROUP_ALL && it != Order.EXECUTE }.map { it.voiceKey } +
        // Done tying a prisoner.
        listOf("tied_done")
    private val enemyAsks = VoiceLine.values().filter { it.hostile }.map { it.key }.toSet() +
        // Giving up and being taken (SurrenderBrain), down and calling, dragging a mate in, breaking.
        listOf("surrender_plea", "surrender_defiant", "surrender_tied", "surrender_rearm", "surrender_talk", "broken_run", "down_help", "rescue_grab")

    @Test
    fun everyLineTheGameSaysIsInEverySheet() {
        for (s in VoiceBank.SQUAD_MALE + VoiceBank.SQUAD_FEMALE) {
            val missing = squadAsks - situations(s) - proposed.filter { it.first == s }.map { it.second }.toSet()
            assertTrue(missing.isEmpty(), "$s has no lines for $missing")
        }
        for (s in VoiceBank.ENEMY_MALE + VoiceBank.ENEMY_FEMALE) {
            val missing = enemyAsks - situations(s)
            assertTrue(missing.isEmpty(), "$s has no lines for $missing")
        }
    }

    @Test
    fun whoeverSpeaksAGuardsLanguageCanPutItIntoEnglish() {
        val translators = com.breachline.game.core.Tongues.SQUAD.filter { (_, l) -> l.any { it in com.breachline.game.core.Tongues.ENEMY.values } }.keys.map { it.lowercase() }
        assertTrue("echo" in translators && "sable" in translators)
        for (s in translators) for (k in com.breachline.game.core.World.TRANSLATED.map { "translate_$it" } + "ask_prisoner")
            assertTrue(k in situations(s) || (s to k) in proposed, "$s/$k: neither on their sheet nor waiting on one")
        for (k in listOf("question_translate", "question_translate_whisper"))
            assertTrue(("command" to k) in proposed || k in situations("command"), "command/$k")
    }

    @Test
    fun commandHasALineForEveryMomentHeSpeaks() {
        val bank = VoiceBank(repo("app/src/main/assets/voice/index.tsv").readText())
        // Lines still on a sheet waiting for approval aren't recorded yet.
        val waiting = proposed.filter { it.first == "command" }.map { it.second }.toSet()
        val moments = com.breachline.game.core.Order.values().map { it.voiceKey }.filter { it !in waiting } + listOf("ask_scout", "ask_watch", "ask_okay", "ask_door", "ask_body") +
            listOf("fine", "hurt", "sad", "good").map { "okay_$it" } +
            listOf("mission_start", "hush", "mark", "detonate", "man_down", "alarm", "radio_cut", "intel", "extract",
                "mission_done", "mission_failed", "answer_boss", "scout_back", "order_hands_up", "tie_up", "plea_answer", "question", "question_whisper") +
            com.breachline.game.core.Roster.ALL.map { "kia_" + it.callsign.lowercase() }
        for (m in moments) assertNotNull(bank.pick("command", m), "command/$m")
        // Whispered, for every order (the movement ones and the jobs) and every ask but SILENT and LOUD.
        // The team play lines too (or, for a new one, on a sheet waiting).
        for (k in listOf("ask_door", "ask_body", "mark_sync") + com.breachline.game.core.FireTeam.values().flatMap { listOf("call_" + it.key, "team_" + it.key) })
            assertTrue(k in waiting || bank.pick("command", k) != null, "command/$k: neither recorded nor on a sheet")
        for (m in moments.filter { (it.startsWith("order_") || it.startsWith("ask_")) && it != "order_silent" && it != "order_loud" })
            assertNotNull(bank.pick("command", m + "_whisper"), "command/${m}_whisper")
    }

    @Test
    fun youSpeakWhenYouGiveAnOrderAndWhisperWhenSilent() {
        val w = com.breachline.game.core.World(seed = 3L)
        w.command(com.breachline.game.core.Order.SPREAD)
        assertEquals("order_spread", w.voices.last { it.line == VoiceLine.COMMAND }.situation)
        w.command(com.breachline.game.core.Order.SILENT)
        w.command(com.breachline.game.core.Order.HOLD)
        assertEquals("order_hold_whisper", w.voices.last { it.line == VoiceLine.COMMAND }.situation)
    }

    @Test
    fun everyClipIsPackedIntoTheApp() {
        val index = repo("app/src/main/assets/voice/index.tsv")
        val bank = VoiceBank(index.readText())
        val rows = index.readLines().filter { !it.startsWith("#") && it.isNotBlank() }
        val sheetLines = File(repo("voice/lines/knox.txt").parentFile.path).listFiles()!!.filter { it.name.endsWith(".txt") }
            .sumOf { f -> f.readLines().count { it.isNotBlank() && !it.startsWith("#") } }
        // And each line of the conversations (voice/talk: "NAME: words").
        val talkLines = File(repo("voice/talk/calm.txt").parentFile.path).listFiles()!!.filter { it.name.endsWith(".txt") }
            .sumOf { f -> f.readLines().count { Regex("^[A-Z]+: ").containsMatchIn(it) } }
        // And the Base's (voice/base), Command's included (Damyen).
        val baseLines = com.breachline.game.core.BaseLines.SCENES.sumOf { sc -> sc.allLines().size }
        // And the events and requests (voice/base/events.txt), Bishop's memorial lines for Knox included.
        val eventLines = com.breachline.game.core.EventLines.EVENTS.sumOf { it.scene.allLines().size + (it.knoxFell?.size ?: 0) } +
            com.breachline.game.core.EventLines.REQUESTS.sumOf { r -> listOfNotNull(r.ask, r.done, r.missed).sumOf { it.allLines().size } }
        assertEquals(sheetLines + talkLines + baseLines + eventLines, rows.size, "one clip per line in the sheets")
        for (sc in com.breachline.game.core.Scenes.ALL) for (l in sc.allLines()) assertNotNull(bank.exact(l.who, l.clip), "${l.who}/${l.clip}")
        // Every line the game's talk can say has its clip.
        for ((who, sits) in com.breachline.game.core.TalkLines.solo) for (l in sits.values.flatten()) assertNotNull(bank.exact(who, l.clip), "$who/${l.clip}")
        for (t in com.breachline.game.core.TalkLines.talks) for (l in t.lines) assertNotNull(bank.exact(l.who, l.clip), "${l.who}/${l.clip}")
        for (r in rows) {
            val f = r.split('\t')
            val clip = repo("app/src/main/assets/voice/${f[0]}/${f[1]}_${f[2]}.m4a")
            assertTrue(clip.length() > 1000, "$clip is there")
            assertTrue(f[3].toInt() in 250..12000, "$clip is a sensible length (${f[3]} ms)")
            assertTrue(f[4].isNotBlank(), "$clip has a caption")
        }
        for (s in VoiceBank.SQUAD_MALE + VoiceBank.SQUAD_FEMALE) for (k in squadAsks) if ((s to k) !in proposed) assertNotNull(bank.pick(s, k), "$s/$k")
        for (s in VoiceBank.ENEMY_MALE + VoiceBank.ENEMY_FEMALE) for (k in enemyAsks) assertNotNull(bank.pick(s, k), "$s/$k")
    }

    private val index = """
        # speaker	situation	take	ms	caption
        knox	contact	1	900	Contact. Front.
        knox	contact	2	800	Enemy. Eyes up.
        knox	contact	3	700	Two of them. Left.
        knox	roger	1	600	Copy.
        vega	roger	1	600	Copy that.
        vega	grenade	1	500	Grenade!
        vega	order_hold	1	700	Holding.
        e05-aus	spotted	1	800	Oi! There!
        e05-aus	idle	1	1500	Bloody cold.
    """.trimIndent()

    @Test
    fun takesDontRepeatUntilAllHavePlayed() {
        val bank = VoiceBank(index)
        val three = List(3) { bank.pick("knox", "contact")!!.path }
        assertEquals(3, three.toSet().size)
        assertNull(bank.pick("knox", "nothing"))
    }

    private class Fake : SoundOut {
        val clips = ArrayList<Pair<String, Int>>()
        var babble = 0
        override fun load(name: String, pcm: () -> ShortArray) = 0
        override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) { babble++ }
        override fun playClip(path: String, left: Float, right: Float, channel: Int): Boolean { clips += path to channel; return true }
        override fun background(work: () -> Unit) = work()
        override fun release() {}
    }

    private fun actor(id: Int, role: Role, team: Team, name: String, female: Boolean, x: Float = 0f) =
        Actor(id, role, team, x, 0f, name, female, Look.random(Random(id)))

    @Test
    fun theRadioCarriesOneSquadLineAtATimeAndUrgentOnesCutIn() {
        val out = Fake()
        val audio = Audio(out) { index }
        val you = actor(1, Role.PLAYER, Team.BLUE, "GHOST", false)
        val knox = actor(2, Role.TEAMMATE, Team.BLUE, "KNOX", false)
        val vega = actor(3, Role.TEAMMATE, Team.BLUE, "VEGA", true)
        audio.playVoices(listOf(VoiceEvent(knox, VoiceLine.CONTACT)), you, Team.BLUE, 10f)
        assertEquals(0, out.clips.single().second, "on the radio channel")
        assertTrue(out.clips.single().first.startsWith("voice/knox/contact_"))
        assertTrue(audio.caption.startsWith("KNOX: "))
        // Vega's reply while Knox is still talking: dropped.
        audio.playVoices(listOf(VoiceEvent(vega, VoiceLine.ROGER)), you, Team.BLUE, 10.3f)
        assertEquals(1, out.clips.size)
        // A grenade cuts in.
        audio.playVoices(listOf(VoiceEvent(vega, VoiceLine.GRENADE)), you, Team.BLUE, 10.4f)
        assertEquals("voice/vega/grenade_1.m4a", out.clips.last().first)
        // Later, an order reply comes from the order's own lines.
        audio.playVoices(listOf(VoiceEvent(vega, VoiceLine.ROGER, Order.HOLD.voiceKey)), you, Team.BLUE, 20f)
        assertEquals("voice/vega/order_hold_1.m4a", out.clips.last().first)
        assertEquals("VEGA: Holding.", audio.caption)
        // You don't talk (no babble either).
        audio.playVoices(listOf(VoiceEvent(you, VoiceLine.ORDER)), you, Team.BLUE, 30f)
        assertEquals(3, out.clips.size, "Knox, the grenade and the reply (Vega's dropped line never played)")
        assertEquals(0, out.babble)
    }

    @Test
    fun enemiesAreHeardWhereTheyStandEachWithOneVoice() {
        val out = Fake()
        val audio = Audio(out) { index }
        val you = actor(1, Role.PLAYER, Team.BLUE, "GHOST", false)
        val near = actor(7, Role.RIFLEMAN, Team.RED, "", false, x = 5f)
        val far = actor(8, Role.RIFLEMAN, Team.RED, "", false, x = 60f)
        val bank = VoiceBank(index)
        assertEquals(bank.voiceOf(near), bank.voiceOf(near), "the same voice every time")
        audio.playVoices(listOf(VoiceEvent(near, VoiceLine.SPOTTED), VoiceEvent(far, VoiceLine.SPOTTED)), you, Team.BLUE, 1f)
        assertEquals(1, out.clips.size, "the far one is out of earshot")
        assertNotEquals(0, out.clips.single().second, "not on the radio")
        assertEquals("", audio.caption, "no subtitle for them")
        // Real voices off: babble.
        audio.realVoices = false
        audio.playVoices(listOf(VoiceEvent(near, VoiceLine.SPOTTED)), you, Team.BLUE, 5f)
        assertEquals(1, out.babble)
    }

    @Test
    fun squadmatesAnswerAnOrderWithItsOwnLines() {
        val w = World(
            Level(number = 89, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY,
                rows = listOf("##########", "#dddddddd#", "#dddPdddd#", "#ddTTTddd#", "#dddddddd#", "##########"),
                intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f),
            Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = 3,
        )
        val said = ArrayList<VoiceEvent>()
        repeat(180) { w.update(1f / 60f, Input()); said += w.voices; w.voices.clear() }
        assertTrue(said.any { it.line == VoiceLine.MISSION_START }, "someone says let's go")
        said.clear()
        w.command(Order.HOLD)
        repeat(120) { w.update(1f / 60f, Input()); said += w.voices; w.voices.clear() }
        assertTrue(said.any { it.situation == "order_hold" }, "a reply to HOLD: ${said.map { it.situation }}")
    }
}
