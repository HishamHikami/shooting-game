package com.breachline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.breachline.game.core.Actor
import com.breachline.game.core.Block
import com.breachline.game.core.GameMap
import com.breachline.game.core.Hearing
import com.breachline.game.core.angleDiff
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 3D-ish sound. Effects are synthesised at start-up (each in a clear and a muffled version) and
 * voices come from assets. Everything is panned by where it is relative to where you're looking,
 * so on headphones footsteps on your left are in your left ear. Sounds behind you or behind a wall
 * play muffled, and louder actions (running, gunfire) carry further.
 */
class Audio(context: Context, private val settings: Settings? = null) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(20)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val clear = IntArray(SoundId.values().size)
    private val muffled = IntArray(SoundId.values().size)
    private val voiceIds = HashMap<String, Int>()
    @Volatile private var ready = false
    private val rnd = Random(3)

    init {
        val dir = context.cacheDir
        val assets = context.assets
        Thread {
            for (s in SoundId.values()) {
                val pcm = Synth.make(s)
                val f = File(dir, "sfx_v6_${s.name.lowercase()}.wav")
                if (!f.exists()) writeWav(f, pcm)
                clear[s.ordinal] = pool.load(f.path, 1)
                val m = File(dir, "sfx_v6_${s.name.lowercase()}_m.wav")
                if (!m.exists()) writeWav(m, Synth.muffle(pcm))
                muffled[s.ordinal] = pool.load(m.path, 1)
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

    /** How far each kind of sound carries, in metres. */
    private fun range(id: SoundId): Float = when (id) {
        SoundId.STEP_CONCRETE, SoundId.STEP_WOOD, SoundId.STEP_CARPET, SoundId.STEP_MARBLE, SoundId.STEP_GRASS -> 18f
        SoundId.SHOT_PISTOL, SoundId.SHOT_SMG, SoundId.SHOT_RIFLE, SoundId.SHOT_SHOTGUN, SoundId.SHOT_SNIPER -> 45f
        SoundId.SHOT_SUPPRESSED, SoundId.TAKEDOWN -> 12f
        SoundId.EXPLOSION, SoundId.FLASH_BANG -> 60f
        SoundId.DOOR_KICK -> 30f
        SoundId.DOOR_OPEN, SoundId.RELOAD_PISTOL, SoundId.RELOAD_SMG, SoundId.RELOAD_RIFLE, SoundId.SHELL_IN,
        SoundId.PUMP, SoundId.PIN, SoundId.BOUNCE -> 14f
        else -> 22f
    }

    private fun place(x: Float, y: Float, volume: Float, maxRange: Float, listener: Actor, map: GameMap) =
        Hearing.place(listener.x, listener.y, listener.facing, x, y, volume, maxRange, map)

    fun play(events: List<SoundEvent>, listener: Actor, map: GameMap) {
        if (!ready) return
        for (e in events) {
            val pl = place(e.x, e.y, e.volume, range(e.id), listener, map) ?: continue
            val step = e.id.name.startsWith("STEP")
            // Distant gunfire comes out a little lower; footsteps keep their pitch so they never sound like shots.
            val far = !step && dist(listener.x, listener.y, e.x, e.y) > 15f
            val rate = (if (far) 0.9f else 1f) * (0.95f + rnd.nextFloat() * 0.1f)
            val id = if (pl.muffled) muffled[e.id.ordinal] else clear[e.id.ordinal]
            val priority = if (step) 0 else 1
            val vol = if (step) settings?.footstepVolume ?: 1f else settings?.effectsVolume ?: 1f
            if (vol <= 0.01f) continue
            pool.play(id, pl.left * vol, pl.right * vol, priority, 0, rate)
        }
    }

    /** Squad lines come over the radio (always clear); hostile voices come from where they stand. */
    fun playVoices(events: List<VoiceEvent>, listener: Actor, playerTeam: Team, map: GameMap) {
        if (!ready) return
        val vol = settings?.voiceVolume ?: 1f
        if (vol <= 0.01f) return
        for (e in events) {
            val id = voiceIds[e.line.file(e.speaker.female)] ?: continue
            if (e.speaker.team == playerTeam) {
                pool.play(id, 0.95f * vol, 0.95f * vol, 3, 0, 1f)
            } else {
                val pl = place(e.speaker.x, e.speaker.y, 1f, 26f, listener, map) ?: continue
                pool.play(id, pl.left * vol, pl.right * vol, 2, 0, 1f)
            }
        }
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

internal object Synth {
    const val RATE = 22050
    private val rnd = Random(11)

    /** The same sound heard through a wall or from behind: high frequencies rolled off. */
    fun muffle(pcm: ShortArray): ShortArray {
        val out = ShortArray(pcm.size)
        var y1 = 0f
        var y2 = 0f
        for (i in pcm.indices) {
            y1 += 0.16f * (pcm[i] - y1)
            y2 += 0.16f * (y1 - y2)
            out[i] = (y2 * 0.95f).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    fun make(id: SoundId): ShortArray = when (id) {
        SoundId.SHOT_PISTOL -> shot(0.35f, 0.045f, 0.5f, 150f, 0.6f, 0.9f)
        SoundId.SHOT_SMG -> shot(0.25f, 0.03f, 0.55f, 170f, 0.45f, 0.75f)
        SoundId.SHOT_SHOTGUN -> shot(0.65f, 0.09f, 0.33f, 85f, 0.9f, 1f)
        SoundId.SHOT_RIFLE -> shot(0.35f, 0.04f, 0.45f, 125f, 0.55f, 0.8f)
        SoundId.SHOT_SUPPRESSED -> suppressed()
        SoundId.SHOT_SNIPER -> mix(0.5f, shot(0.8f, 0.06f, 0.5f, 85f, 1f, 1f).map { it / 32000f }.toFloatArray(),
            shift(click(0.03f, 0.5f, 0f), 0.55f), shift(click(0.03f, 0.6f, 0f), 0.75f)) // the bolt worked after the shot
        SoundId.KNIFE -> knifeSwish()
        SoundId.SMOKE_HISS -> hiss()
        SoundId.DECOY -> mix(0.55f, tone(0.07f, 1500f, 0.03f, 0.45f), shift(tone(0.07f, 1500f, 0.03f, 0.45f), 0.16f), shift(click(0.02f, 0.4f, 0f), 0.32f))
        SoundId.TAKEDOWN -> takedown()
        SoundId.RELOAD_PISTOL -> mix(0.7f, click(0.02f, 0.5f, 0f), click(0.025f, 0.6f, 0.45f), click(0.02f, 0.8f, 0.95f))
        SoundId.RELOAD_SMG -> mix(0.7f, click(0.03f, 0.5f, 0f), click(0.03f, 0.6f, 0.7f), click(0.02f, 0.8f, 1.5f), click(0.02f, 0.7f, 1.62f))
        SoundId.RELOAD_RIFLE -> mix(0.7f, click(0.03f, 0.6f, 0f), click(0.035f, 0.6f, 0.9f), click(0.025f, 0.9f, 1.9f), click(0.02f, 0.8f, 2.05f))
        SoundId.SHELL_IN -> mix(0.55f, click(0.03f, 0.6f, 0f), shift(tone(0.05f, 600f, 0.015f, 0.3f), 0.02f))
        SoundId.PUMP -> mix(0.7f, click(0.04f, 0.8f, 0f), click(0.04f, 0.9f, 0.16f))
        SoundId.EXPLOSION -> explosion()
        SoundId.PIN -> mix(0.45f, tone(0.06f, 3200f, 0.02f, 0.25f), shift(click(0.02f, 0.5f, 0f), 0.08f))
        SoundId.BOUNCE -> mix(0.5f, tone(0.12f, 1500f, 0.03f, 0.35f), tone(0.12f, 2300f, 0.02f, 0.2f))
        SoundId.WHIZ -> whiz()
        SoundId.AMMO -> mix(0.5f, click(0.02f, 0.5f, 0f), click(0.02f, 0.45f, 0.06f), click(0.02f, 0.5f, 0.11f), click(0.025f, 0.6f, 0.2f))
        SoundId.WEAPON_DROP -> mix(0.6f, click(0.04f, 0.9f, 0f), tone(0.25f, 620f, 0.05f, 0.25f), shift(tone(0.2f, 910f, 0.04f, 0.2f), 0.09f), click(0.03f, 0.6f, 0.12f))
        SoundId.HEADSHOT -> mix(0.55f, tone(0.18f, 1850f, 0.05f, 0.45f), tone(0.22f, 2780f, 0.06f, 0.3f), click(0.02f, 0.8f, 0f))
        SoundId.EMPTY -> mix(0.1f, click(0.015f, 0.5f, 0f))
        SoundId.STEP_CONCRETE -> footstep(Floor.CONCRETE)
        SoundId.STEP_WOOD -> footstep(Floor.WOOD)
        SoundId.STEP_CARPET -> footstep(Floor.CARPET)
        SoundId.STEP_MARBLE -> footstep(Floor.MARBLE)
        SoundId.STEP_GRASS -> footstep(Floor.GRASS)
        SoundId.MODE_CLICK -> mix(0.4f, click(0.015f, 0.6f, 0f), click(0.012f, 0.4f, 0.05f))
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
    }

    private fun buf(seconds: Float) = FloatArray((seconds * RATE).toInt())

    /** A suppressed pistol: a dull, short "thup" and the slide cycling, no crack. */
    private fun suppressed(): ShortArray {
        val b = buf(0.2f)
        var y = 0f
        var y2 = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            y += 0.18f * (n - y)
            y2 += 0.3f * (y - y2)
            val body = sin(2.0 * PI * 120f * t).toFloat() * exp(-t / 0.018f) * 0.5f
            b[i] = y2 * exp(-t / 0.014f) * 2.2f + body
        }
        val slide = click(0.012f, 0.35f, 0.035f)
        for (i in slide.indices) if (i < b.size) b[i] += slide[i]
        return pcm(b.map { it * 0.6f }.toFloatArray())
    }

    /** A quick scuffle and a muffled strike. */
    private fun takedown(): ShortArray {
        val b = buf(0.45f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.08f * (rnd.nextFloat() * 2f - 1f - y)
            val scuffle = y * exp(-t / 0.12f) * 1.6f
            val hitT = t - 0.12f
            val strike = if (hitT > 0f) sin(2.0 * PI * 85f * hitT).toFloat() * exp(-hitT / 0.05f) * 0.7f else 0f
            b[i] = (scuffle + strike) * 0.7f
        }
        return pcm(b)
    }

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

    private enum class Floor { CONCRETE, WOOD, CARPET, MARBLE, GRASS }

    /** Two-pole band-pass filter state, for giving footsteps a body (wood) or a click (marble). */
    private class BandPass(freq: Float, q: Float) {
        private val w = (2.0 * PI * freq / RATE).toFloat()
        private val alpha = sin(w) / (2f * q)
        private val b0 = alpha
        private val a0 = 1f + alpha
        private val a1 = -2f * cos(w)
        private val a2 = 1f - alpha
        private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f
        fun next(x: Float): Float {
            val y = (b0 * x - b0 * x2 - a1 * y1 - a2 * y2) / a0
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    /**
     * A footstep: a soft heel strike, then the toe rolling down, with a texture for the floor.
     * No tone in it (that made the old one sound like a knock or a distant shot), and quiet:
     * the loudest part is about a third of full scale.
     */
    private fun footstep(f: Floor): ShortArray {
        val b = buf(if (f == Floor.GRASS) 0.2f else 0.14f)
        var lp = 0f
        var hp = 0f
        var prev = 0f
        val body = when (f) {
            Floor.WOOD -> BandPass(320f, 2.5f)
            Floor.MARBLE -> BandPass(2600f, 4f)
            Floor.CONCRETE -> BandPass(1400f, 0.9f)
            Floor.CARPET -> BandPass(420f, 1.2f)
            Floor.GRASS -> BandPass(3500f, 0.8f)
        }
        val toe = 0.055f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            lp += 0.12f * (n - lp)
            hp = n - prev
            prev = n
            // Heel and toe envelopes.
            val heel = exp(-t / 0.012f)
            val roll = if (t > toe) exp(-(t - toe) / 0.018f) * 0.6f else 0f
            val strike = heel + roll
            val v = when (f) {
                Floor.CONCRETE -> lp * strike * 0.9f + body.next(hp) * strike * 0.5f
                Floor.WOOD -> lp * strike * 0.35f + body.next(n) * (exp(-t / 0.045f) + roll) * 0.9f + hp * strike * 0.12f
                Floor.CARPET -> body.next(lp) * strike * 0.9f
                Floor.MARBLE -> lp * strike * 0.4f + body.next(hp) * (exp(-t / 0.008f) + roll * 0.8f) * 1.4f
                Floor.GRASS -> {
                    val crackle = if (rnd.nextFloat() < 0.04f) 1f else 0.25f
                    body.next(hp) * crackle * (exp(-t / 0.07f) + roll * 0.7f) * 0.9f + lp * strike * 0.25f
                }
            }
            b[i] = v
        }
        var peak = 0f
        for (v in b) peak = max(peak, kotlin.math.abs(v))
        val k = if (peak > 0f) 0.35f / peak else 1f
        for (i in b.indices) b[i] *= k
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

    /** A short, sharp blade swish. */
    private fun knifeSwish(): ShortArray {
        val b = buf(0.16f)
        var y = 0f
        var prev = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            y += 0.35f * (n - y)
            val hp = y - prev
            prev = y
            b[i] = hp * sin(PI * t / 0.16).toFloat() * 3f
        }
        return pcm(b)
    }

    /** A smoke grenade's long hiss. */
    private fun hiss(): ShortArray {
        val b = buf(1.8f)
        var prev = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            val hp = n - prev
            prev = n
            b[i] = hp * 0.35f * min(1f, t / 0.05f) * exp(-t / 0.9f)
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
