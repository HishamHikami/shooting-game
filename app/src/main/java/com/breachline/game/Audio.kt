package com.breachline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.breachline.game.core.Actor
import com.breachline.game.core.SoundEvent
import com.breachline.game.core.SoundId
import com.breachline.game.core.Team
import com.breachline.game.core.VoiceEvent
import com.breachline.game.core.VoiceLine
import com.breachline.game.core.clamp
import com.breachline.game.core.dist
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Every sound is synthesised at start-up, written as a small WAV and played through SoundPool. */
class Audio(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(16)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val ids = IntArray(SoundId.values().size)
    private val voiceIds = HashMap<String, Int>()
    @Volatile private var ready = false
    /** Options: sound effects and voices on or off. */
    var effects = true
    var voices = true
    private val rnd = Random(3)

    init {
        val dir = context.cacheDir
        val assets = context.assets
        Thread {
            for (s in SoundId.values()) {
                val f = File(dir, "sfx_v3_${s.name.lowercase()}.wav")
                if (!f.exists()) writeWav(f, Synth.make(s))
                ids[s.ordinal] = pool.load(f.path, 1)
            }
            for (line in VoiceLine.values()) for (female in booleanArrayOf(false, true)) {
                val name = line.file(female)
                if (voiceIds.containsKey(name)) continue
                try {
                    assets.openFd("voice/$name.ogg").use { voiceIds[name] = pool.load(it, 1) }
                } catch (_: Exception) {
                    // A missing line just stays silent.
                }
            }
            ready = true
        }.start()
    }

    /** Squad lines come over the radio (always clear); hostile lines are heard from where they stand. */
    fun playVoices(events: List<VoiceEvent>, listener: Actor, playerTeam: Team) {
        if (!ready || !voices) return
        for (e in events) {
            val id = voiceIds[e.line.file(e.speaker.female)] ?: continue
            if (e.speaker.team == playerTeam) {
                pool.play(id, 0.95f, 0.95f, 3, 0, 1f)
            } else {
                val d = dist(listener.x, listener.y, e.speaker.x, e.speaker.y)
                val vol = clamp(1f - d / 24f, 0f, 1f) * 0.9f
                if (vol < 0.05f) continue
                val pan = clamp((e.speaker.x - listener.x) / 14f, -1f, 1f)
                pool.play(id, vol * min(1f, 1f - pan), vol * min(1f, 1f + pan), 2, 0, 1f)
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
            val rate = (if (d > 12f) 0.86f else 1f) * (0.95f + rnd.nextFloat() * 0.1f)
            pool.play(ids[e.id.ordinal], l, r, 1, 0, rate)
        }
    }

    /** A menu click. */
    fun ui() {
        if (ready && effects) pool.play(ids[SoundId.SWITCH.ordinal], 0.7f, 0.7f, 1, 0, 1f)
    }

    fun release() = pool.release()

    private fun writeWav(f: File, pcm: ShortArray) {
        val rate = Synth.RATE
        val data = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVE".toByteArray())
        data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
            .putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(pcm.size * 2)
        for (s in pcm) data.putShort(s)
        FileOutputStream(f).use { it.write(data.array()) }
    }
}

private object Synth {
    const val RATE = 22050
    private val rnd = Random(11)

    fun make(id: SoundId): ShortArray = when (id) {
        SoundId.SHOT_PISTOL -> shot(0.35f, 0.045f, 0.5f, 150f, 0.6f, 0.9f)
        SoundId.SHOT_SMG -> shot(0.25f, 0.03f, 0.55f, 170f, 0.45f, 0.75f)
        SoundId.SHOT_SHOTGUN -> shot(0.65f, 0.09f, 0.33f, 85f, 0.9f, 1f)
        SoundId.SHOT_RIFLE -> shot(0.35f, 0.04f, 0.45f, 125f, 0.55f, 0.8f)
        SoundId.RELOAD_PISTOL -> mix(0.7f, click(0.02f, 0.5f, 0f), click(0.025f, 0.6f, 0.45f), click(0.02f, 0.8f, 0.95f))
        SoundId.RELOAD_SMG -> mix(0.7f, click(0.03f, 0.5f, 0f), click(0.03f, 0.6f, 0.7f), click(0.02f, 0.8f, 1.5f), click(0.02f, 0.7f, 1.62f))
        SoundId.RELOAD_RIFLE -> mix(0.7f, click(0.03f, 0.6f, 0f), click(0.035f, 0.6f, 0.9f), click(0.025f, 0.9f, 1.9f), click(0.02f, 0.8f, 2.05f))
        SoundId.SHELL_IN -> mix(0.55f, click(0.03f, 0.6f, 0f), shift(tone(0.05f, 600f, 0.015f, 0.3f), 0.02f))
        SoundId.PUMP -> mix(0.7f, click(0.04f, 0.8f, 0f), click(0.04f, 0.9f, 0.16f))
        SoundId.EXPLOSION -> explosion()
        SoundId.PIN -> mix(0.45f, tone(0.06f, 3200f, 0.02f, 0.25f), shift(click(0.02f, 0.5f, 0f), 0.08f))
        SoundId.BOUNCE -> mix(0.5f, tone(0.12f, 1500f, 0.03f, 0.35f), tone(0.12f, 2300f, 0.02f, 0.2f))
        SoundId.WHIZ -> whiz()
        SoundId.EMPTY -> mix(0.1f, click(0.015f, 0.5f, 0f))
        SoundId.STEP -> noise(0.09f, 0.025f, 0.12f, 0.35f)
        SoundId.DOOR_OPEN -> creak()
        SoundId.DOOR_KICK -> shot(0.4f, 0.07f, 0.25f, 65f, 1f, 0.9f)
        SoundId.HIT -> shot(0.12f, 0.025f, 0.3f, 220f, 0.7f, 0.5f)
        SoundId.HITMARK -> mix(0.5f, tone(0.05f, 2100f, 0.012f, 0.35f))
        SoundId.HURT -> shot(0.2f, 0.05f, 0.2f, 90f, 1f, 0.7f)
        SoundId.FLASH_BANG -> flash()
        SoundId.PICKUP -> mix(0.5f, tone(0.18f, 880f, 0.08f, 0.4f), shift(tone(0.3f, 1320f, 0.12f, 0.4f), 0.12f))
        SoundId.SWITCH -> mix(0.3f, click(0.02f, 0.5f, 0f), click(0.025f, 0.4f, 0.14f))
        SoundId.THROW -> whoosh()
        SoundId.DEATH -> shot(0.25f, 0.06f, 0.15f, 70f, 1f, 0.6f)
        SoundId.GLASS -> glass()
        SoundId.CLANG -> mix(0.55f, tone(0.4f, 420f, 0.12f, 0.4f), tone(0.4f, 1130f, 0.07f, 0.3f), tone(0.3f, 1870f, 0.04f, 0.2f), click(0.02f, 0.6f, 0f))
        SoundId.HISS -> hiss()
        SoundId.IGNITE -> whoomp()
        SoundId.SPLASH -> splash()
        SoundId.WOOD_BREAK -> mix(0.6f, click(0.04f, 0.9f, 0f), click(0.05f, 0.8f, 0.05f), click(0.04f, 0.7f, 0.12f), tone(0.2f, 140f, 0.06f, 0.5f))
        SoundId.KNIFE -> whoosh()
        SoundId.RADIO_CUT -> mix(0.5f, click(0.03f, 0.9f, 0f), tone(0.25f, 2600f, 0.05f, 0.25f), click(0.03f, 0.7f, 0.1f))
        SoundId.SIZZLE -> noise(0.6f, 0.25f, 0.85f, 0.25f)
    }

    private fun buf(seconds: Float) = FloatArray((seconds * RATE).toInt())

    private fun shot(dur: Float, decay: Float, lp: Float, thumpHz: Float, thump: Float, gain: Float): ShortArray {
        val b = buf(dur)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            y += lp * (n - y)
            val env = exp(-t / decay)
            val tail = exp(-t / (decay * 4f)) * 0.25f
            val body = sin(2.0 * PI * thumpHz * t * (1f - t)).toFloat() * exp(-t / (decay * 1.6f)) * thump
            b[i] = (y * (env + tail) * 1.6f + body) * gain
        }
        return pcm(b)
    }

    private fun noise(dur: Float, decay: Float, lp: Float, gain: Float): ShortArray {
        val b = buf(dur)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += lp * (rnd.nextFloat() * 2f - 1f - y)
            b[i] = y * exp(-t / decay) * gain * 3f
        }
        return pcm(b)
    }

    private fun click(dur: Float, gain: Float, at: Float): FloatArray {
        val b = buf(at + dur)
        val start = (at * RATE).toInt()
        var prev = 0f
        for (i in start until b.size) {
            val t = (i - start).toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            val hp = n - prev
            prev = n
            b[i] = (hp * 0.5f + sin(2.0 * PI * 1800.0 * t).toFloat() * 0.5f) * exp(-t / (dur * 0.3f)) * gain
        }
        return b
    }

    private fun tone(dur: Float, hz: Float, decay: Float, gain: Float): FloatArray {
        val b = buf(dur)
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val attack = min(1f, t / 0.004f)
            b[i] = sin(2.0 * PI * hz * t).toFloat() * exp(-t / decay) * attack * gain
        }
        return b
    }

    private fun shift(a: FloatArray, by: Float): FloatArray {
        val off = (by * RATE).toInt()
        val b = FloatArray(a.size + off)
        a.copyInto(b, off)
        return b
    }

    private fun creak(): ShortArray {
        val b = buf(0.5f)
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val f = 260f + 160f * t + 25f * sin(2.0 * PI * 23.0 * t).toFloat()
            val env = sin(PI * t / 0.5).toFloat()
            val saw = ((t * f) % 1f) * 2f - 1f
            b[i] = saw * env * 0.12f * (0.6f + 0.4f * rnd.nextFloat())
        }
        return pcm(b)
    }

    private fun flash(): ShortArray {
        val b = buf(1.8f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.4f * (rnd.nextFloat() * 2f - 1f - y)
            val bang = y * exp(-t / 0.18f) * 2.2f + sin(2.0 * PI * 55.0 * t).toFloat() * exp(-t / 0.25f)
            val ring = sin(2.0 * PI * 3100.0 * t).toFloat() * 0.12f * exp(-t / 0.9f) * min(1f, t / 0.05f)
            b[i] = bang + ring
        }
        return pcm(b)
    }

    private fun explosion(): ShortArray {
        val b = buf(2.2f)
        var y = 0f
        var y2 = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            y += 0.35f * (n - y)
            y2 += 0.04f * (n - y2)
            val crack = y * exp(-t / 0.06f) * 1.8f
            val rumble = y2 * exp(-t / 0.7f) * 6f
            val boom = sin(2.0 * PI * 48.0 * t * (1f - t * 0.2f)).toFloat() * exp(-t / 0.35f) * 1.1f
            b[i] = crack + rumble + boom
        }
        return pcm(b)
    }

    private fun whiz(): ShortArray {
        val b = buf(0.22f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.6f * (rnd.nextFloat() * 2f - 1f - y)
            val env = sin(PI * t / 0.22).toFloat().let { it * it }
            val tone = sin(2.0 * PI * (2400.0 - 3000.0 * t) * t).toFloat() * 0.3f
            b[i] = (y * 0.8f + tone) * env
        }
        return pcm(b)
    }

    private fun whoosh(): ShortArray {
        val b = buf(0.3f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.08f * (rnd.nextFloat() * 2f - 1f - y)
            b[i] = y * sin(PI * t / 0.3).toFloat() * 2.5f
        }
        return pcm(b)
    }

    /** Breaking glass: bright, bell-like shards over a crash. */
    private fun glass(): ShortArray {
        val b = buf(0.7f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            val hp = n - y
            y = n
            var tinkle = 0f
            for (k in 0 until 5) {
                val start = k * 0.06f
                if (t > start) tinkle += sin(2.0 * PI * (2800.0 + k * 830.0) * t).toFloat() * exp(-(t - start) / 0.05f) * 0.2f
            }
            b[i] = hp * exp(-t / 0.05f) * 0.9f + tinkle
        }
        return pcm(b)
    }

    /** Gas escaping a broken valve. */
    private fun hiss(): ShortArray {
        val b = buf(0.4f)
        var prev = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            b[i] = (n - prev) * 0.5f * min(1f, t / 0.02f) * min(1f, (0.4f - t) / 0.1f)
            prev = n
        }
        return pcm(b)
    }

    /** Fuel catching: a soft low rush. */
    private fun whoomp(): ShortArray {
        val b = buf(0.9f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.05f * (rnd.nextFloat() * 2f - 1f - y)
            val env = min(1f, t / 0.08f) * exp(-t / 0.35f)
            val crackle = if (rnd.nextFloat() < 0.002f) 0.6f else 0f
            b[i] = y * env * 5f + crackle * exp(-t / 0.5f)
        }
        return pcm(b)
    }

    private fun splash(): ShortArray {
        val b = buf(0.25f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.3f * (rnd.nextFloat() * 2f - 1f - y)
            val bubble = sin(2.0 * PI * (500.0 + 900.0 * t) * t).toFloat() * exp(-t / 0.04f) * 0.4f
            b[i] = (y * 1.5f + bubble) * exp(-t / 0.07f)
        }
        return pcm(b)
    }

    private fun mix(gain: Float, vararg parts: FloatArray): ShortArray {
        val len = parts.maxOf { it.size }
        val b = FloatArray(len)
        for (p in parts) for (i in p.indices) b[i] += p[i]
        for (i in b.indices) b[i] *= gain / 0.5f
        return pcm(b)
    }

    private fun pcm(b: FloatArray): ShortArray {
        var peak = 0f
        for (v in b) peak = max(peak, kotlin.math.abs(v))
        val norm = if (peak > 1f) 1f / peak else 1f
        return ShortArray(b.size) { (clamp(b[it] * norm, -1f, 1f) * 32000f).toInt().toShort() }
    }
}
