package com.breachline.game

import com.breachline.game.core.Mood
import com.breachline.game.core.SoundId
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The made-up voices: every mood, both voices, a sensible length and not silent or clipped flat. */
class BabbleTest {
    @Test
    fun everyMoodMakesAShortClearBurstOfBabble() {
        val dir = System.getenv("SCREENSHOT_DIR")?.let { File(it, "babble").apply { mkdirs() } }
        for (female in listOf(false, true)) for (m in Mood.values()) for (n in 0 until Audio.BABBLE_VARIANTS) {
            val pcm = Synth.babble(female, m, n)
            val seconds = pcm.size / Synth.RATE.toFloat()
            assertTrue("$m $seconds s", seconds in 0.12f..1.6f)
            val peak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
            assertTrue("$m peak $peak", peak > 8000)
            if (dir != null && n == 0) {
                val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVE".toByteArray())
                b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(Synth.RATE).putInt(Synth.RATE * 2)
                    .putShort(2).putShort(16)
                b.put("data".toByteArray()).putInt(pcm.size * 2)
                for (s in pcm) b.putShort(s)
                File(dir, "${if (female) "f" else "m"}_${m.name.lowercase()}.wav").writeBytes(b.array())
            }
        }
    }

    @Test
    fun everySoundIsMadeIncludingTheMenusAndTheArmoury() {
        val dir = System.getenv("SCREENSHOT_DIR")?.let { File(it, "sounds").apply { mkdirs() } }
        for (id in SoundId.values()) {
            val pcm = Synth.make(id)
            assertTrue("$id is empty", pcm.size > Synth.RATE / 100)
            assertTrue("$id is silent", pcm.maxOf { kotlin.math.abs(it.toInt()) } > 300)
            if (dir != null && (id.name.startsWith("UI_") || id.name.startsWith("ATTACH_") || id.name.startsWith("GUN_") || id == SoundId.TAC_PICK)) {
                val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVE".toByteArray())
                b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(Synth.RATE).putInt(Synth.RATE * 2)
                    .putShort(2).putShort(16)
                b.put("data".toByteArray()).putInt(pcm.size * 2)
                for (v in pcm) b.putShort(v)
                File(dir, "${id.name.lowercase()}.wav").writeBytes(b.array())
            }
        }
    }
}
