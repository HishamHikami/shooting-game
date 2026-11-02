package com.breachline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.breachline.game.core.Actor
import com.breachline.game.core.SoundEvent
import com.breachline.game.core.SoundId
import com.breachline.game.core.Team
import com.breachline.game.core.VoiceEvent
import com.breachline.game.core.Mood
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
    companion object {
        const val BABBLE_VARIANTS = 3
    }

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
    /** Babble clips by (female, mood, variant). */
    private val babbleIds = HashMap<Int, Int>()
    @Volatile private var ready = false
    /** Options: sound effects and voices on or off. */
    var effects = true
    var voices = true
    private val rnd = Random(3)

    init {
        val dir = context.cacheDir
        Thread {
            for (s in SoundId.values()) {
                val f = File(dir, "sfx_v6_${s.name.lowercase()}.wav")
                if (!f.exists()) writeWav(f, Synth.make(s))
                ids[s.ordinal] = pool.load(f.path, 1)
            }
            for (female in booleanArrayOf(false, true)) for (m in Mood.values()) for (n in 0 until BABBLE_VARIANTS) {
                val f = File(dir, "babble_v1_${if (female) "f" else "m"}_${m.name.lowercase()}_$n.wav")
                if (!f.exists()) writeWav(f, Synth.babble(female, m, n))
                babbleIds[key(female, m, n)] = pool.load(f.path, 1)
            }
            ready = true
        }.start()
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
                pool.play(id, 0.8f, 0.8f, 3, 0, pitch)
            } else {
                val d = dist(listener.x, listener.y, e.speaker.x, e.speaker.y)
                val vol = clamp(1f - d / 24f, 0f, 1f) * 0.85f
                if (vol < 0.05f) continue
                val pan = clamp((e.speaker.x - listener.x) / 14f, -1f, 1f)
                pool.play(id, vol * min(1f, 1f - pan), vol * min(1f, 1f + pan), 2, 0, pitch)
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
            pool.play(ids[e.id.ordinal], l, r, 1, 0, rate)
        }
    }

    /** A sound for the menus and the armoury (not placed in the world). */
    fun ui(id: SoundId = SoundId.UI_CLICK) {
        if (ready && effects) pool.play(ids[id.ordinal], 0.85f, 0.85f, 1, 0, 1f)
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
    /** Length of one ring of the alarm siren (the world plays it again every this many seconds). */
    const val ALARM_CLIP = 1.6f
    private val rnd = Random(11)

    fun make(id: SoundId): ShortArray = when (id) {
        SoundId.SHOT_PISTOL -> shot(0.35f, 0.045f, 0.5f, 150f, 0.6f, 0.9f)
        SoundId.SHOT_SMG -> shot(0.25f, 0.03f, 0.55f, 170f, 0.45f, 0.75f)
        SoundId.SHOT_SHOTGUN -> shot(0.65f, 0.09f, 0.33f, 85f, 0.9f, 1f)
        SoundId.SHOT_RIFLE -> shot(0.35f, 0.04f, 0.45f, 125f, 0.55f, 0.8f)
        SoundId.SHOT_SUPPRESSED -> suppressed(heavy = false)
        SoundId.SHOT_SUPPRESSED_HEAVY -> suppressed(heavy = true)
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
        SoundId.DOOR_OPEN -> creak()
        SoundId.DOOR_KICK -> shot(0.4f, 0.07f, 0.25f, 65f, 1f, 0.9f)
        SoundId.HIT -> shot(0.12f, 0.025f, 0.3f, 220f, 0.7f, 0.5f)
        SoundId.HITMARK -> mix(0.5f, tone(0.05f, 2100f, 0.012f, 0.35f))
        SoundId.KILL_CONFIRM -> killConfirm()
        SoundId.ALARM -> siren()
        SoundId.RADIO_CALL -> radioCall()
        SoundId.LIFT -> liftHum()
        SoundId.KLAXON -> klaxon()
        SoundId.BEEP -> mix(0.6f, tone(0.09f, 1850f, 0.05f, 0.5f), tone(0.09f, 3700f, 0.03f, 0.15f))
        SoundId.HITMARK_KILL -> mix(0.6f, tone(0.05f, 1500f, 0.015f, 0.4f), click(0.012f, 0.5f, 0f), delayed(tone(0.06f, 2600f, 0.02f, 0.35f), 0.055f))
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
        SoundId.WOOD_BREAK -> mix(0.6f, click(0.04f, 0.9f, 0f), click(0.05f, 0.8f, 0.05f), click(0.04f, 0.7f, 0.12f), tone(0.2f, 140f, 0.06f, 0.5f))
        SoundId.KNIFE -> whoosh()
        SoundId.RADIO_CUT -> mix(0.5f, click(0.03f, 0.9f, 0f), tone(0.25f, 2600f, 0.05f, 0.25f), click(0.03f, 0.7f, 0.1f))
        SoundId.SIZZLE -> noise(0.6f, 0.25f, 0.85f, 0.25f)
        SoundId.BARK -> mix(0.6f, tone(0.09f, 520f, 0.05f, 0.45f), noise3(0.08f, 0f, 0.35f), shift(tone(0.1f, 470f, 0.05f, 0.45f), 0.17f), noise3(0.08f, 0.17f, 0.35f))
        SoundId.BITE -> mix(0.6f, click(0.04f, 1f, 0f), click(0.03f, 0.8f, 0.06f), tone(0.12f, 180f, 0.04f, 0.3f))
        SoundId.ARMOR_HIT -> mix(0.5f, tone(0.25f, 1650f, 0.05f, 0.35f), tone(0.2f, 2900f, 0.03f, 0.2f), click(0.02f, 0.8f, 0f))
        SoundId.ZAP -> mix(0.55f, buzz(0.3f, 120f, 0.35f), *(0 until 6).map { click(0.012f, 0.6f, it * 0.045f) }.toTypedArray())
        SoundId.BREAKER -> mix(0.6f, click(0.04f, 1f, 0f), tone(0.12f, 260f, 0.04f, 0.4f), click(0.02f, 0.5f, 0.05f))
        SoundId.POWER_DOWN -> mix(0.4f, sweep(0.9f, 240f, 40f, 0.5f), click(0.03f, 0.7f, 0f))
        SoundId.HELI -> rotor()
        SoundId.BOAT -> outboard()
        // Menus: little square-wave blips, like an old console.
        SoundId.UI_CLICK -> mix(0.35f, blip(0.045f, 1320f, 0f), click(0.01f, 0.4f, 0f))
        SoundId.UI_BACK -> mix(0.35f, blip(0.05f, 880f, 0f), blip(0.06f, 587f, 0.05f))
        SoundId.UI_CONFIRM -> mix(0.35f, blip(0.06f, 523f, 0f), blip(0.06f, 659f, 0.06f), blip(0.12f, 1046f, 0.12f))
        // The armoury: handling metal.
        SoundId.GUN_HANDLE -> mix(0.55f, scrape(0.14f, 0f, 0.5f, 0.25f), click(0.03f, 0.6f, 0.02f), click(0.03f, 0.5f, 0.1f), tone(0.15f, 740f, 0.04f, 0.12f))
        SoundId.GUN_RACK -> mix(0.7f, click(0.035f, 0.9f, 0f), scrape(0.09f, 0.02f, 0.6f, 0.45f), click(0.045f, 1f, 0.16f),
            shift(tone(0.25f, 980f, 0.05f, 0.2f), 0.16f), shift(tone(0.2f, 1610f, 0.03f, 0.12f), 0.16f))
        SoundId.ATTACH_RAIL -> mix(0.6f, scrape(0.11f, 0f, 0.55f, 0.35f), click(0.02f, 0.6f, 0.14f), click(0.02f, 0.6f, 0.2f), click(0.03f, 0.9f, 0.27f))
        SoundId.ATTACH_SCREW -> mix(0.6f, *(0 until 7).map { click(0.012f, 0.35f + it * 0.04f, it * 0.035f) }.toTypedArray(),
            click(0.03f, 0.9f, 0.27f), shift(tone(0.2f, 1240f, 0.04f, 0.15f), 0.27f))
        SoundId.ATTACH_MAG -> mix(0.65f, scrape(0.08f, 0f, 0.45f, 0.4f), click(0.04f, 1f, 0.09f), shift(tone(0.18f, 520f, 0.05f, 0.2f), 0.09f))
        SoundId.ATTACH_CLAMP -> mix(0.6f, click(0.025f, 0.8f, 0f), click(0.03f, 0.95f, 0.08f), shift(tone(0.15f, 1400f, 0.03f, 0.12f), 0.08f))
        SoundId.ATTACH_REMOVE -> mix(0.55f, click(0.03f, 0.7f, 0f), scrape(0.1f, 0.03f, 0.5f, 0.3f), click(0.015f, 0.35f, 0.14f))
        SoundId.TAC_PICK -> mix(0.5f, tone(0.25f, 3100f, 0.05f, 0.22f), shift(tone(0.2f, 2400f, 0.04f, 0.18f), 0.05f), click(0.02f, 0.5f, 0f))
    }

    private fun buf(seconds: Float) = FloatArray((seconds * RATE).toInt())

    /** Vowel formants (Hz): a, e, i, o, u. */
    private val VOWELS = arrayOf(floatArrayOf(800f, 1200f, 2500f), floatArrayOf(500f, 1800f, 2500f),
        floatArrayOf(320f, 2300f, 3000f), floatArrayOf(500f, 900f, 2400f), floatArrayOf(350f, 800f, 2300f))

    /** A two-pole resonator (band-pass), the building block of a vowel. */
    private class Resonator(freq: Float, bw: Float) {
        private val r = exp(-PI * bw / RATE).toFloat()
        private val b1 = (2.0 * r * kotlin.math.cos(2.0 * PI * freq / RATE)).toFloat()
        private val b2 = -r * r
        private val a0 = 1f - r
        private var y1 = 0f
        private var y2 = 0f
        fun step(x: Float): Float {
            val y = a0 * x + b1 * y1 + b2 * y2
            y2 = y1; y1 = y
            return y
        }
    }

    /**
     * Made-up speech, like the Sims: a few syllables of a buzzing voice through vowel formants, with
     * soft consonant bursts in between. The mood sets the pace, the pitch and its rise and fall.
     */
    fun babble(female: Boolean, mood: Mood, variant: Int): ShortArray {
        val r = Random(variant * 977 + mood.ordinal * 31 + if (female) 7 else 0)
        val f0 = (if (female) 220f else 118f) * (0.95f + r.nextFloat() * 0.1f)
        // Syllables, seconds per syllable, pitch lift and loudness.
        val n: Int
        val syl: Float
        val lift: Float
        val energy: Float
        when (mood) {
            Mood.CHAT -> { n = 4 + r.nextInt(3); syl = 0.13f; lift = 1f; energy = 0.7f }
            Mood.ALERT -> { n = 2 + r.nextInt(2); syl = 0.11f; lift = 1.35f; energy = 1f }
            Mood.QUESTION -> { n = 3 + r.nextInt(2); syl = 0.13f; lift = 1.05f; energy = 0.75f }
            Mood.HURT -> { n = 1 + r.nextInt(2); syl = 0.2f; lift = 1.5f; energy = 1f }
            Mood.URGENT -> { n = 3; syl = 0.09f; lift = 1.25f; energy = 0.9f }
            Mood.CHEER -> { n = 3; syl = 0.12f; lift = 1.15f; energy = 0.85f }
        }
        val out = ArrayList<Float>()
        var phase = 0f
        for (k in 0 until n) {
            val t0 = k.toFloat() / maxOf(1, n - 1)
            // The pitch shape over the line.
            val shape = when (mood) {
                Mood.QUESTION -> if (k == n - 1) 1.45f else 1f - 0.05f * k
                Mood.ALERT, Mood.URGENT -> 1.1f - 0.15f * t0
                Mood.HURT -> 1.2f
                Mood.CHEER -> 1f + 0.15f * sin(k * 2.1f)
                Mood.CHAT -> 1f + 0.1f * sin(k * 1.7f + variant)
            }
            val dur = syl * (0.8f + r.nextFloat() * 0.5f)
            val v = VOWELS[if (mood == Mood.HURT) (if (r.nextBoolean()) 0 else 3) else r.nextInt(VOWELS.size)]
            val res = Array(3) { Resonator(v[it] * (if (female) 1.15f else 1f), 70f + it * 40f) }
            // A consonant: a short hiss or tap before most syllables.
            if (r.nextFloat() < 0.75f) {
                val cn = (RATE * (0.015f + r.nextFloat() * 0.025f)).toInt()
                val hp = Resonator(2500f + r.nextFloat() * 3000f, 900f)
                for (i in 0 until cn) out.add(hp.step(rnd.nextFloat() * 2f - 1f) * 0.6f * energy * (1f - i.toFloat() / cn))
            }
            val len = (RATE * dur).toInt()
            for (i in 0 until len) {
                val t = i.toFloat() / len
                val hurtFall = if (mood == Mood.HURT) 1f - 0.45f * t else 1f
                // A sing-song lilt inside each syllable, as in the Sims.
                val lilt = 1f + 0.07f * sin(PI.toFloat() * t) * (if (k % 2 == 0) 1f else -0.6f)
                val f = f0 * lift * shape * hurtFall * lilt
                phase += f / RATE
                if (phase >= 1f) phase -= 1f
                // A glottal buzz: a sharp pulse each period, with a little breath.
                val src = (1f - 2f * phase) * (1f - phase) + (rnd.nextFloat() - 0.5f) * 0.08f
                var y = 0f
                for ((j, rs) in res.withIndex()) y += rs.step(src) * (if (j == 0) 1f else if (j == 1) 0.6f else 0.25f)
                val env = minOf(1f, t / 0.12f) * minOf(1f, (1f - t) / 0.25f)
                out.add(y * env * 6f * energy)
            }
            // A breath between syllables.
            repeat((RATE * (0.01f + r.nextFloat() * 0.03f)).toInt()) { out.add(0f) }
        }
        return pcm(out.toFloatArray())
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

    /**
     * A suppressed shot: not silent, a sharp, soft "pfft" (the gas out of the can: noise kept between
     * about 0.7 and 4 kHz, so a phone speaker plays it but there's no crack), a short hollow body,
     * and the metallic clack of the action cycling just after (bolt back, then home). Everything sits
     * above ~250 Hz: phone speakers can't play the deep thump a real can has.
     */
    private fun suppressed(heavy: Boolean): ShortArray {
        val b = buf(if (heavy) 0.2f else 0.16f)
        var lo = 0f
        var hi = 0f
        val aHi = bandCoef(if (heavy) 3600f else 4200f)
        val aLo = bandCoef(if (heavy) 600f else 750f)
        val decay = if (heavy) 0.024f else 0.017f
        val f0 = if (heavy) 260f else 340f
        var phase = 0.0
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            hi += aHi * (n - hi)
            lo += aLo * (hi - lo)
            val attack = min(1f, t / 0.0015f)
            val puff = (hi - lo) * exp(-t / decay) * attack * 3.2f
            // The body: a short, falling, hollow tone with its overtone.
            val f = f0 * (1f - 0.35f * min(1f, t / 0.05f))
            phase += 2.0 * PI * f / RATE
            val body = (sin(phase).toFloat() + 0.5f * sin(2.0 * phase).toFloat()) * exp(-t / 0.028f) * attack * 0.42f
            b[i] = puff + body
        }
        val back = if (heavy) 0.05f else 0.04f
        return mix(0.9f, b, clack(back, 0.5f, heavy), clack(back + if (heavy) 0.045f else 0.035f, 0.32f, heavy))
    }

    /**
     * The base alarm: one slow rise and fall of a siren (it loops seamlessly), soft-edged and a little
     * distant, like a speaker on a far wall. Kept in the 500 Hz to 2 kHz band a phone plays well.
     */
    private fun siren(): ShortArray {
        val dur = ALARM_CLIP
        val b = buf(dur)
        var phase = 0.0
        var lp = 0f
        val a = bandCoef(2400f)
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val f = 640f + 360f * (0.5f - 0.5f * kotlin.math.cos(2f * PI.toFloat() * t / dur))
            phase += 2.0 * PI * f / RATE
            val v = sin(phase).toFloat() + 0.33f * sin(3.0 * phase).toFloat() + 0.12f * sin(5.0 * phase).toFloat()
            lp += a * (v - lp)
            // Fade the very ends, so one ring runs into the next without a click.
            val edge = min(1f, min(t, dur - t) / 0.015f)
            b[i] = lp * edge * 0.7f
        }
        return mix(0.8f, b)
    }

    /** A guard on the radio: a squelch, a burst of garbled talk through a narrow band, and the squelch tail. */
    private fun radioCall(): ShortArray {
        val b = buf(0.75f)
        var lo = 0f
        var hi = 0f
        val aHi = bandCoef(2800f)
        val aLo = bandCoef(450f)
        var phase = 0.0
        // Syllables: a few bursts of talk, each its own pitch.
        val syll = FloatArray(6) { 0.1f + it * 0.095f + rnd.nextFloat() * 0.02f }
        val pitch = FloatArray(6) { 170f + rnd.nextFloat() * 90f }
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val n = rnd.nextFloat() * 2f - 1f
            hi += aHi * (n - hi)
            lo += aLo * (hi - lo)
            val hiss = hi - lo
            val squelch = (if (t < 0.07f) 1f else 0f) + (if (t > 0.66f) exp(-(t - 0.66f) / 0.02f) else 0f)
            var talk = 0f
            for (k in syll.indices) {
                val d = t - syll[k]
                if (d in 0f..0.085f) {
                    phase += 2.0 * PI * pitch[k] / RATE
                    val env = sin(PI * d / 0.085f).toFloat()
                    // A buzzy voice (pulse-like) heard through the radio's narrow band.
                    talk += (sin(phase).toFloat() + 0.6f * sin(2.0 * phase).toFloat() + 0.5f * sin(3.0 * phase).toFloat() +
                        0.4f * sin(5.0 * phase).toFloat()) * env * 0.35f
                }
            }
            b[i] = hiss * squelch * 2.2f + talk + hiss * 0.25f * (if (t in 0.07f..0.66f) 1f else 0f)
        }
        return mix(0.8f, b)
    }

    /** A lift setting off: the gate's clunk, then a motor humming up (with its overtones, for a phone). */
    private fun liftHum(): ShortArray {
        val b = buf(1.2f)
        var phase = 0.0
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val f = 110f + 40f * min(1f, t / 0.8f)
            phase += 2.0 * PI * f / RATE
            val swell = min(1f, t / 0.25f) * min(1f, (1.2f - t) / 0.2f)
            b[i] = (sin(phase).toFloat() * 0.3f + sin(3.0 * phase).toFloat() * 0.35f + sin(5.0 * phase).toFloat() * 0.18f) * swell * 0.6f
        }
        return mix(0.7f, b, click(0.03f, 0.9f, 0f), clack(0.02f, 0.4f, true))
    }

    /** A lockdown horn: two harsh, buzzy tones back and forth, twice. */
    private fun klaxon(): ShortArray {
        val b = buf(1.3f)
        var phase = 0.0
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val f = if ((t / 0.32f).toInt() % 2 == 0) 560f else 420f
            phase += 2.0 * PI * f / RATE
            // A buzzy horn: odd harmonics, gated into four blasts.
            val v = sin(phase).toFloat() + 0.45f * sin(3.0 * phase).toFloat() + 0.25f * sin(5.0 * phase).toFloat()
            val gate = if ((t % 0.32f) < 0.27f) 1f else 0f
            val edge = min(1f, min(t, 1.3f - t) / 0.01f)
            b[i] = v * gate * edge * 0.6f
        }
        return mix(0.85f, b)
    }

    /** A one-pole low-pass coefficient for a cut-off of [hz]. */
    private fun bandCoef(hz: Float) = 1f - exp(-2f * PI.toFloat() * hz / RATE)

    /** Steel on steel: a tick and a few bright, quickly dying partials, [at] seconds in. */
    private fun clack(at: Float, gain: Float, heavy: Boolean): FloatArray {
        val b = buf(at + 0.04f)
        val start = (at * RATE).toInt()
        val parts = if (heavy) floatArrayOf(1850f, 2900f, 4300f) else floatArrayOf(2300f, 3500f, 5200f)
        for (i in start until b.size) {
            val t = (i - start).toFloat() / RATE
            var v = 0f
            for ((k, hz) in parts.withIndex()) v += sin(2.0 * PI * hz * t).toFloat() * (1f - k * 0.25f)
            val tick = if (i - start < 40) rnd.nextFloat() * 2f - 1f else 0f
            b[i] = (v * 0.4f * exp(-t / 0.007f) + tick * 0.6f) * gain
        }
        return b
    }

    /**
     * Your shot put a man down: a punch you feel (a falling tone with its overtones, so a phone speaker
     * carries it), a crunch of impact, and two bright ticks to confirm it.
     */
    private fun killConfirm(): ShortArray {
        val b = buf(0.32f)
        var phase = 0.0
        var lo = 0f
        var hi = 0f
        val aHi = bandCoef(3000f)
        val aLo = bandCoef(600f)
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val f = 210f - 120f * min(1f, t / 0.14f)
            phase += 2.0 * PI * f / RATE
            val attack = min(1f, t / 0.002f)
            val punch = (sin(phase).toFloat() + 0.7f * sin(2.0 * phase).toFloat() + 0.45f * sin(3.0 * phase).toFloat()) *
                exp(-t / 0.075f) * attack * 0.55f
            val n = rnd.nextFloat() * 2f - 1f
            hi += aHi * (n - hi)
            lo += aLo * (hi - lo)
            val crunch = (hi - lo) * exp(-t / 0.03f) * attack * 2.6f
            b[i] = punch + crunch
        }
        return mix(0.95f, b, tone(0.05f, 1750f, 0.016f, 0.32f), delayed(tone(0.07f, 2650f, 0.022f, 0.3f), 0.06f))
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

    /** A short burst of rough noise starting at [at] (the breath in a bark). */
    private fun noise3(dur: Float, at: Float, gain: Float): FloatArray {
        val b = buf(at + dur)
        val start = (at * RATE).toInt()
        var y = 0f
        for (i in start until b.size) {
            val t = (i - start).toFloat() / RATE
            y += 0.5f * (rnd.nextFloat() * 2f - 1f - y)
            b[i] = y * exp(-t / (dur * 0.4f)) * gain
        }
        return b
    }

    /** Mains hum gone wrong: a harsh square-ish buzz with a crackle. */
    private fun buzz(dur: Float, hz: Float, gain: Float): FloatArray {
        val b = buf(dur)
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val sq = if (sin(2.0 * PI * hz * t) > 0.0) 1f else -1f
            val env = min(1f, t / 0.005f) * min(1f, (dur - t) / 0.05f)
            b[i] = (sq * 0.6f + (rnd.nextFloat() * 2f - 1f) * 0.4f) * env * gain
        }
        return b
    }

    /** A tone sliding from [from] to [to] Hz and fading: something powering down. */
    private fun sweep(dur: Float, from: Float, to: Float, gain: Float): FloatArray {
        val b = buf(dur)
        var phase = 0.0
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            val hz = from + (to - from) * (t / dur)
            phase += 2.0 * PI * hz / RATE
            b[i] = sin(phase).toFloat() * (1f - t / dur) * min(1f, t / 0.01f) * gain
        }
        return b
    }

    /** [b], starting [at] seconds in. */
    private fun delayed(b: FloatArray, at: Float): FloatArray {
        val n = (at * RATE).toInt()
        return FloatArray(n + b.size) { if (it < n) 0f else b[it - n] }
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

    /** Half a second of rotor: deep blade thumps over a turbine whine (played over and over while it's near). */
    /** An outboard engine: a buzzing two-stroke drone with the hull slapping the water. */
    private fun outboard(): ShortArray {
        val b = buf(0.45f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.04f * (rnd.nextFloat() * 2f - 1f - y)
            val buzz = sin(2.0 * PI * 92.0 * t).toFloat() * 0.35f + sin(2.0 * PI * 184.0 * t).toFloat() * 0.2f
            val slap = exp(-((t * 3.1f) % 1f) / 0.05f)
            b[i] = buzz * (0.7f + 0.3f * sin(2.0 * PI * 11.0 * t).toFloat()) + y * 6f * slap
        }
        return pcm(b)
    }

    private fun rotor(): ShortArray {
        val b = buf(0.45f)
        var y = 0f
        for (i in b.indices) {
            val t = i.toFloat() / RATE
            y += 0.06f * (rnd.nextFloat() * 2f - 1f - y)
            // Four blade passes in 0.45 s.
            val ph = (t * 8.9f) % 1f
            val thump = exp(-ph / 0.08f)
            val whine = sin(2.0 * PI * 1450.0 * t).toFloat() * 0.04f
            b[i] = y * 9f * (0.25f + thump) + sin(2.0 * PI * 55.0 * t).toFloat() * thump * 0.6f + whine
        }
        return pcm(b)
    }

    /** A square-wave blip starting at [at] seconds, like an old console's menu beep. */
    private fun blip(dur: Float, hz: Float, at: Float): FloatArray {
        val b = buf(at + dur)
        val start = (at * RATE).toInt()
        for (i in start until b.size) {
            val t = (i - start).toFloat() / RATE
            val sq = if (sin(2.0 * PI * hz * t) >= 0) 1f else -1f
            b[i] = sq * 0.25f * minOf(1f, t / 0.003f) * minOf(1f, (dur - t) / 0.012f)
        }
        return b
    }

    /** Metal sliding on metal, starting at [at] seconds: filtered noise with a gritty texture. */
    private fun scrape(dur: Float, at: Float, lp: Float, gain: Float): FloatArray {
        val b = buf(at + dur)
        val start = (at * RATE).toInt()
        var y = 0f
        for (i in start until b.size) {
            val t = (i - start).toFloat() / RATE
            y += lp * (rnd.nextFloat() * 2f - 1f - y)
            val grit = if (rnd.nextFloat() < 0.02f) 2f else 1f
            b[i] = y * grit * gain * 3f * sin(PI * t / dur).toFloat()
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
