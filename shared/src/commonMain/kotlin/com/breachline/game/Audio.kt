package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Mood
import com.breachline.game.core.SoundEvent
import com.breachline.game.core.SoundId
import com.breachline.game.core.Team
import com.breachline.game.core.VoiceEvent
import com.breachline.game.core.clamp
import com.breachline.game.core.dist
import kotlin.concurrent.Volatile
import kotlin.math.min
import kotlin.random.Random

/** What a platform does with sound: keep a clip ready, and play it. */
interface SoundOut {
    /**
     * Gets a clip ready to play: [name] is a stable key (a platform may keep the clip, as a file, between
     * runs) and [pcm] makes its samples if it has to. Returns the handle to play it by.
     */
    fun load(name: String, pcm: () -> ShortArray): Int
    /** Plays a clip at a volume per ear (0..1), a priority, and a speed (1 = as made; lower is deeper). */
    fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float)
    /** Runs [work] away from the game's own thread (sound takes a moment to make). */
    fun background(work: () -> Unit)
    fun release()
}

/** The game's sound: every clip synthesised at start-up, then played placed (by distance and side) in the world. */
class Audio(private val out: SoundOut) {
    companion object {
        const val BABBLE_VARIANTS = 3
    }

    private val ids = IntArray(SoundId.values().size)
    /** Babble clips by (female, mood, variant). */
    private val babbleIds = HashMap<Int, Int>()
    @Volatile private var ready = false
    /** Options: sound effects and voices on or off. */
    var effects = true
    var voices = true
    private val rnd = Random(3)

    init {
        out.background {
            for (s in SoundId.values()) ids[s.ordinal] = out.load("sfx_v6_${s.name.lowercase()}") { Synth.make(s) }
            for (female in booleanArrayOf(false, true)) for (m in Mood.values()) for (n in 0 until BABBLE_VARIANTS) {
                babbleIds[key(female, m, n)] = out.load("babble_v1_${if (female) "f" else "m"}_${m.name.lowercase()}_$n") { Synth.babble(female, m, n) }
            }
            ready = true
        }
    }

    private fun key(female: Boolean, m: Mood, n: Int) = (if (female) 100 else 0) + m.ordinal * 10 + n

    /**
     * Voices are babble, not words (like the Sims): the tone fits the line. Everyone has their own pitch.
     * Squad babble comes over the radio (always clear); hostiles are heard from where they stand.
     */
    fun playVoices(events: List<VoiceEvent>, listener: Actor, playerTeam: Team) {
        if (!ready || !voices) return
        for (e in events) {
            val id = babbleIds[key(e.speaker.female, e.line.mood, rnd.nextInt(BABBLE_VARIANTS))] ?: continue
            val pitch = 0.9f + (e.speaker.id % 5) * 0.05f
            if (e.speaker.team == playerTeam) {
                out.play(id, 0.8f, 0.8f, 3, pitch)
            } else {
                val d = dist(listener.x, listener.y, e.speaker.x, e.speaker.y)
                val vol = clamp(1f - d / 24f, 0f, 1f) * 0.85f
                if (vol < 0.05f) continue
                val pan = clamp((e.speaker.x - listener.x) / 14f, -1f, 1f)
                out.play(id, vol * min(1f, 1f - pan), vol * min(1f, 1f + pan), 2, pitch)
            }
        }
    }

    fun play(events: List<SoundEvent>, listener: Actor) {
        if (!ready || !effects) return
        for (e in events) {
            val d = dist(listener.x, listener.y, e.x, e.y)
            val vol = e.volume * clamp(1f - d / 38f, 0f, 1f)
            if (vol < 0.02f) continue
            val pan = clamp((e.x - listener.x) / 14f, -1f, 1f)
            val l = vol * min(1f, 1f - pan)
            val r = vol * min(1f, 1f + pan)
            // Far-off sounds come out lower and duller.
            // (The alarm keeps one steady pitch, ring after ring.)
            val rate = if (e.id == SoundId.ALARM) 1f else (if (d > 12f) 0.86f else 1f) * (0.95f + rnd.nextFloat() * 0.1f)
            out.play(ids[e.id.ordinal], l, r, 1, rate)
        }
    }

    /** A sound for the menus and the armoury (not placed in the world). */
    fun ui(id: SoundId = SoundId.UI_CLICK) {
        if (ready && effects) out.play(ids[id.ordinal], 0.85f, 0.85f, 1, 1f)
    }

    fun release() = out.release()
}

/** [pcm] as a WAV file's bytes (mono, 16-bit, [Synth.RATE]). */
fun wavBytes(pcm: ShortArray): ByteArray {
    val rate = Synth.RATE
    val b = ByteArray(44 + pcm.size * 2)
    var k = 0
    fun str(s: String) { for (ch in s) b[k++] = ch.code.toByte() }
    fun i32(v: Int) { b[k++] = v.toByte(); b[k++] = (v shr 8).toByte(); b[k++] = (v shr 16).toByte(); b[k++] = (v shr 24).toByte() }
    fun i16(v: Int) { b[k++] = v.toByte(); b[k++] = (v shr 8).toByte() }
    str("RIFF"); i32(36 + pcm.size * 2); str("WAVE")
    str("fmt "); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
    str("data"); i32(pcm.size * 2)
    for (s in pcm) i16(s.toInt())
    return b
}
