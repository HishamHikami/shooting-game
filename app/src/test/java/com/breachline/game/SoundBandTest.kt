package com.breachline.game

import com.breachline.game.core.SoundId
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp

/** Sounds that must come through a phone's small speaker keep most of their energy above its bass cut-off. */
class SoundBandTest {
    /** Share of the energy left after a high-pass at [hz] (a phone speaker plays little below ~300 Hz). */
    private fun above(pcm: ShortArray, hz: Float): Double {
        val a = 1f - exp(-2f * PI.toFloat() * hz / Synth.RATE)
        var lp = 0f
        var all = 0.0
        var high = 0.0
        for (s in pcm) {
            val x = s / 32768f
            lp += a * (x - lp)
            all += x * x
            high += (x - lp) * (x - lp)
        }
        return high / all
    }

    private fun rms(pcm: ShortArray) = kotlin.math.sqrt(pcm.sumOf { it.toDouble() * it } / pcm.size)

    @Test
    fun aSuppressedShotIsSoftButAudibleOnAPhone() {
        for (id in listOf(SoundId.SHOT_SUPPRESSED, SoundId.SHOT_SUPPRESSED_HEAVY)) {
            val pcm = Synth.make(id)
            val share = above(pcm, 300f)
            println("$id above 300 Hz: ${"%.2f".format(share)} rms ${rms(pcm).toInt()}")
            assertTrue("$id is mostly too deep for a phone: $share", share > 0.6)
            // Shorter than an open shot (no long crack and echo).
            assertTrue(pcm.size < Synth.make(SoundId.SHOT_RIFLE).size)
        }
    }

    @Test
    fun theKillSoundPunchesThroughAPhoneSpeaker() {
        val pcm = Synth.make(SoundId.KILL_CONFIRM)
        val share = above(pcm, 300f)
        println("KILL_CONFIRM above 300 Hz: ${"%.2f".format(share)} rms ${rms(pcm).toInt()}")
        assertTrue("kill sound too deep: $share", share > 0.5)
        assertTrue(rms(pcm) > rms(Synth.make(SoundId.HITMARK)))
    }
}
