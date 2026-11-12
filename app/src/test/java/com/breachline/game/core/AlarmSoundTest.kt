package com.breachline.game.core

import com.breachline.game.Synth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** In every mission with a radio: you hear a guard calling you in, then the alarm wailing until the radio's destroyed. */
class AlarmSoundTest {
    private fun run(w: World, seconds: Float) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); t += 1f / 60f }
    }

    private fun count(w: World, id: SoundId) = w.sounds.count { it.id == id }.also { w.sounds.clear() }

    @Test
    fun everyMissionWithARadioHasItsAlarmHeard() {
        val withRadio = (Campaign.levels + Campaign.sideMissions).filter { World(it, seed = 1).radioUp }
        // Night Tide has no radio (no alarm to raise); every other mission does.
        assertEquals(listOf(Campaign.DUST_GATE, Campaign.WHITEOUT, Campaign.DEEP_WELL, Campaign.ASH_TRAIL, Campaign.RIPTIDE, Campaign.COLD_TRAIL, Campaign.SAFE_HOUSE, Campaign.DEAD_DROP).map { it.number },
            withRadio.map { it.number })
        for (lv in withRadio) {
            val w = World(lv, seed = 1)
            // Nobody shoots the caller or moves about: just the call and the alarm.
            w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
            val g = w.actors.first { it.team != w.playerTeam && it.alive && it.role != Role.DOG }
            w.sounds.clear()
            w.onGuardAlert(g)
            run(w, World.RADIO_CALL - 0.2f)
            assertTrue("${lv.operation}: no alarm yet", !w.alarm)
            assertTrue("${lv.operation}: he's heard on the radio", count(w, SoundId.RADIO_CALL) >= 3)
            run(w, 0.5f)
            assertTrue("${lv.operation}: alarm raised", w.alarm)
            w.sounds.clear()
            // It keeps ringing: one ring per siren clip, soft and heard where you are.
            run(w, World.ALARM_PERIOD * 5f)
            val rings = w.sounds.filter { it.id == SoundId.ALARM }
            assertTrue("${lv.operation}: ${rings.size} rings", rings.size in 5..6)
            assertTrue(rings.all { it.volume <= 0.3f && it.x == w.player.x && it.y == w.player.y })
            w.sounds.clear()
            // Destroy the radio and it falls silent.
            w.cutRadio(w.player)
            run(w, World.ALARM_PERIOD * 3f)
            assertEquals("${lv.operation}: silenced", 0, count(w, SoundId.ALARM))
        }
    }

    @Test
    fun theSirenClipIsOneRingLongAndPlaysOnAPhone() {
        assertEquals(World.ALARM_PERIOD, Synth.ALARM_CLIP, 0f)
        val pcm = Synth.make(SoundId.ALARM)
        assertEquals((Synth.ALARM_CLIP * Synth.RATE).toInt(), pcm.size)
        // Starts and ends quiet, so one ring runs into the next without a click.
        assertTrue(kotlin.math.abs(pcm.first().toInt()) < 500 && kotlin.math.abs(pcm.last().toInt()) < 500)
    }
}
