package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Roster
import com.breachline.game.core.SquadAdvice
import com.breachline.game.core.SurrenderBrain
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Tongues
import com.breachline.game.core.Traits
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Guards sound like where they are; a squadmate who speaks their language tells you what they say. */
class LanguagesTest {
    private val ECHO = 10
    private val KNOX = 1

    /** An open yard: a guard at (14.5, 7.5), you 6 m off, squadmate [mate] beside you. */
    private fun world(mate: Int, seed: Long = 3): World {
        val g = Array(15) { y -> CharArray(40) { x -> if (x == 0 || y == 0 || x == 39 || y == 14) '#' else '.' } }
        g[7][14] = 'E'; g[7][8] = 'P'; g[9][8] = 'T'
        val level = Level(number = 88, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = g.map { String(it) },
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f)
        return World(level, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH), seed = seed,
            squad = listOf(Roster.byId(mate)!!))
    }

    private fun guard(w: World) = w.actors.first { it.team != w.playerTeam && it.role in World.FIGHTERS }
    private fun run(w: World, s: Float) { var t = 0f; while (t < s) { w.update(1f / 60f, Input()); w.player.hp = w.player.maxHp; t += 1f / 60f } }
    private fun said(w: World, who: Actor, sit: String) = w.voices.any { it.speaker === who && it.situation == sit }

    @Test
    fun everyMissionHasGuardsFromWhereItIs() {
        val real = VoiceBank.ENEMY_MALE.toSet() + VoiceBank.ENEMY_FEMALE
        for (lv in (Campaign.levels + Campaign.sideMissions)) {
            assertTrue(lv.enemyVoices !== Tongues.ANY, "${lv.operation} has a mix of its own")
            assertTrue((lv.enemyVoices.men + lv.enemyVoices.women).all { it in real }, "${lv.operation}: only voices we have")
        }
        val dust = Campaign.DUST_GATE.enemyVoices.share
        assertTrue(dust.getValue(Tongues.Lang.AR) >= 0.6f, "Dust Gate: mostly Arabic")
        assertTrue(dust.getValue(Tongues.Lang.EN) >= 0.25f, "and a few hired English speakers")
        assertEquals(Tongues.Lang.RU, SquadAdvice.languages(Campaign.level(4)).first(), "Deep Well: Russian")
    }

    @Test
    fun dustGateGuardsSpeakWithTheDesertVoices() {
        val w = World(Campaign.DUST_GATE, seed = 5L)
        val guards = w.actors.filter { it.team != w.playerTeam && it.role in World.FIGHTERS }
        assertTrue(guards.size > 10)
        val voices = guards.map { w.voiceOf(it) }
        assertTrue(voices.all { it in Tongues.DESERT.men + Tongues.DESERT.women })
        val men = guards.filter { !it.female }.map { w.voiceOf(it) }
        assertTrue(men.count { it == "e07-iraq" } > men.size / 2, "most of the men Arabic: ${men.groupingBy { it }.eachCount()}")
        assertEquals(voices, guards.map { w.voiceOf(it) }, "the same voice all mission")
    }

    @Test
    fun echoTellsYouWhatAnArabicSpeakingGuardSaid() {
        val w = world(ECHO)
        val g = guard(w); g.voice = "e07-iraq"
        val echo = w.squadmates().first()
        assertEquals(echo, w.translatorFor(g))
        w.say(g, VoiceLine.NOISE, 1f, 0f)
        run(w, 4f)
        assertTrue(said(w, echo, "translate_noise"), "He heard something. He's coming to look.")
    }

    @Test
    fun nobodyTranslatesEnglishOrALanguageTheSquadDoesNotSpeakOrFromTooFar() {
        val w = world(KNOX)
        val g = guard(w); g.voice = "e07-iraq"
        assertNull(w.translatorFor(g), "Knox doesn't speak Arabic")
        val w2 = world(ECHO)
        val g2 = guard(w2); g2.voice = "e01-us-gravel"
        assertNull(w2.translatorFor(g2), "he speaks English: nothing to translate")
        g2.voice = "e07-iraq"
        w2.squadmates().first().x = 38f
        assertNull(w2.translatorFor(g2), "too far to hear him")
    }

    @Test
    fun aGunIsCalledAtOnce() {
        val w = world(ECHO)
        val g = guard(w); g.voice = "e07-iraq"
        w.say(g, VoiceLine.H_IDLE, 1f, 0f, "surrender_rearm")
        // Urgent, and said as soon as the radio is free (the guard may see her first: her contact call comes first).
        run(w, 4f)
        assertTrue(w.voices.any { it.speaker === w.squadmates().first() && it.situation == "translate_surrender_rearm" && it.line.urgent })
    }

    @Test
    fun youHaveEchoQuestionHimAndSheTellsYouWhatHeSaid() {
        var done = false
        for (seed in 1L..12L) {
            val w = world(ECHO, seed)
            val g = guard(w); g.voice = "e07-iraq"
            g.traits = Traits(nerve = -1f, grade = Traits.Grade.GREEN)
            val before = g.brain
            w.player.facing = kotlin.math.atan2(g.y - w.player.y, g.x - w.player.x)
            w.surrender(g, w.player)
            g.brain = SurrenderBrain(before, false)
            run(w, 15f)
            if (!w.voices.any { it.line == VoiceLine.COMMAND && it.situation.startsWith("question_translate") }) continue
            val echo = w.squadmates().first()
            assertFalse(w.voices.any { it.line == VoiceLine.COMMAND && it.situation == "question" }, "you don't ask him yourself")
            assertTrue(said(w, echo, "ask_prisoner"), "she asks him in Arabic")
            assertTrue(said(w, g, "surrender_talk"), "he answers")
            assertTrue(said(w, echo, "translate_surrender_talk"), "she tells you")
            assertEquals(1, w.stats.questioned)
            done = true
            break
        }
        assertTrue(done, "one of them talked")
    }

    @Test
    fun theAdviceForDustGateIsFlintWhoSpeaksArabicAndBreaches() {
        val tips = SquadAdvice.tips(Campaign.DUST_GATE, Roster.ALL)
        // Flint speaks Arabic and he's the breacher the mud-brick wall wants: first.
        assertEquals("FLINT", tips.first().recruit.callsign)
        assertTrue(tips.first().why.contains("Arabic"))
        assertTrue(tips.size <= Roster.SQUAD_SIZE)
        assertEquals(tips.size, tips.map { it.recruit }.toSet().size, "nobody twice")
        assertNull(SquadAdvice.gap(Campaign.DUST_GATE, Roster.ALL))
        // With Flint gone, Echo speaks it; with both gone, nobody does: it says so.
        assertEquals("ECHO", SquadAdvice.tips(Campaign.DUST_GATE, Roster.ALL.filter { it.callsign != "FLINT" }).first().recruit.callsign)
        assertNotNull(SquadAdvice.gap(Campaign.DUST_GATE, Roster.ALL.filter { it.callsign != "ECHO" && it.callsign != "FLINT" }))
        // Nobody speaks Russian (yet).
        assertTrue(SquadAdvice.gap(Campaign.level(3), Roster.ALL)!!.contains("Russian"))
        // The villa: a Spanish speaker, and the sniper the hills want is Vega, who's both.
        assertEquals("VEGA", SquadAdvice.tips(Campaign.level(101), Roster.ALL).first().recruit.callsign)
        // Every mission suggests someone, and only roles that exist.
        for (lv in (Campaign.levels + Campaign.sideMissions)) assertTrue(SquadAdvice.tips(lv, Roster.ALL).isNotEmpty(), lv.operation)
    }
}
