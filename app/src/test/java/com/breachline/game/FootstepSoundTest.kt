package com.breachline.game

import com.breachline.game.core.SoundId
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class FootstepSoundTest {
    private val floors = listOf(SoundId.STEP_CARPET, SoundId.STEP_WOOD, SoundId.STEP_CONCRETE, SoundId.STEP_GRASS, SoundId.STEP_MARBLE)

    /** Rough spectral centroid in Hz (how "bright" a sound is). */
    private fun centroid(pcm: ShortArray): Double {
        var num = 0.0
        var den = 0.0
        for (f in 50..6000 step 50) {
            var re = 0.0
            var im = 0.0
            for (i in pcm.indices) {
                val a = 2 * PI * f * i / Synth.RATE
                re += pcm[i] * cos(a); im += pcm[i] * sin(a)
            }
            val m = sqrt(re * re + im * im)
            num += f * m; den += m
        }
        return num / den
    }

    /** Share of energy below 150 Hz: the "knock" the old footstep had. */
    private fun lowShare(pcm: ShortArray): Double {
        var low = 0.0
        var all = 0.0
        for (f in 25..6000 step 25) {
            var re = 0.0
            var im = 0.0
            for (i in pcm.indices) {
                val a = 2 * PI * f * i / Synth.RATE
                re += pcm[i] * cos(a); im += pcm[i] * sin(a)
            }
            val e = re * re + im * im
            all += e
            if (f < 150) low += e
        }
        return low / all
    }

    @Test
    fun footstepsAreQuietSoftAndSoundDifferentOnEachFloor() {
        val c = floors.map { centroid(Synth.make(it)) }
        println("footstep brightness (Hz): " + floors.zip(c).joinToString { "${it.first}=${it.second.toInt()}" })
        for (id in floors) {
            val pcm = Synth.make(id)
            val peak = pcm.maxOf { abs(it.toInt()) } / 32000.0
            assertTrue("$id peak $peak", peak in 0.25..0.4)
            assertTrue("$id has a low knock: ${lowShare(pcm)}", lowShare(pcm) < 0.2)
        }
        // Carpet is the dullest, and every floor is clearly apart from the others.
        assertTrue(c.first() == c.min())
        val sorted = c.sorted()
        for (i in 1 until sorted.size) assertTrue("too similar: $sorted", sorted[i] > sorted[i - 1] * 1.1)
    }
}
