package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Mood
import com.breachline.game.core.Role
import com.breachline.game.core.SoundEvent
import com.breachline.game.core.SoundId
import com.breachline.game.core.Team
import com.breachline.game.core.VoiceEvent
import com.breachline.game.core.clamp
import com.breachline.game.core.dist
import kotlin.concurrent.Volatile
import kotlin.math.max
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
    /**
     * Plays a recorded clip from the app's assets (a voice line, voice/...m4a) on [channel], cutting off
     * whatever that channel was saying: 0 is the squad's radio, the others voices heard in the world.
     * Returns false if it can't (then the game falls back to babble).
     */
    fun playClip(path: String, left: Float, right: Float, channel: Int): Boolean = false
    /** Runs [work] away from the game's own thread (sound takes a moment to make). */
    fun background(work: () -> Unit)
    fun release()
}

/** The game's sound: every clip synthesised at start-up, then played placed (by distance and side) in the world. */
class Audio(private val out: SoundOut, private val voiceIndex: () -> String? = { null }) {
    companion object {
        const val BABBLE_VARIANTS = 3
        /** Voices heard in the world at once (each enemy line takes the next of these channels). */
        const val WORLD_CHANNELS = 3
        /** Your voice, Command's (voice/lines/command.txt). */
        const val COMMAND = "command"
    }

    private val ids = IntArray(SoundId.values().size)
    /** Babble clips by (female, mood, variant). */
    private val babbleIds = HashMap<Int, Int>()
    @Volatile private var ready = false
    /** Options: sound effects and voices on or off. */
    var effects = true
    var voices = true
    /** Real recorded voices (when they're in the app), or babble. */
    var realVoices = true
    private val rnd = Random(3)
    @Volatile private var bank: VoiceBank? = null
    /** When the squad radio is free again (game time), and the next world channel to use. */
    private var radioFreeAt = -99f
    /** Until when you (Command) are speaking, and the squad line that waits for you to finish. */
    private var commandUntil = -99f
    private var waiting: VoiceEvent? = null
    /** Your next lines, while you're still saying one ("Bravo," then the order). */
    private val commandNext = ArrayDeque<VoiceEvent>()
    private var nextWorld = 0

    /** What was last said over the radio, for the subtitle ("VEGA: Contact, front."), and until when. */
    var caption = ""
        private set
    var captionUntil = -99f
        private set

    init {
        out.background {
            for (s in SoundId.values()) ids[s.ordinal] = out.load("sfx_v6_${s.name.lowercase()}") { Synth.make(s) }
            for (female in booleanArrayOf(false, true)) for (m in Mood.values()) for (n in 0 until BABBLE_VARIANTS) {
                babbleIds[key(female, m, n)] = out.load("babble_v1_${if (female) "f" else "m"}_${m.name.lowercase()}_$n") { Synth.babble(female, m, n) }
            }
            bank = VoiceBank(voiceIndex())
            ready = true
        }
    }

    /** A new mission: nothing is still being said. */
    fun resetVoices() { radioFreeAt = -99f; captionUntil = -99f; commandUntil = -99f; waiting = null; commandNext.clear() }

    private fun key(female: Boolean, m: Mood, n: Int) = (if (female) 100 else 0) + m.ordinal * 10 + n

    /**
     * Says what was said: in each speaker's own recorded voice when the clips are in the app (see [speak]),
     * otherwise babble, not words (like the Sims), the tone fitting the line, everyone with their own pitch.
     * Squad babble comes over the radio (always clear); hostiles are heard from where they stand.
     */
    fun playVoices(events: List<VoiceEvent>, listener: Actor, playerTeam: Team, now: Float = 0f) {
        if (!ready || !voices) return
        val bank = bank?.takeIf { realVoices && !it.empty }
        if (bank != null && now >= commandUntil && commandNext.isNotEmpty()) sayCommand(bank, commandNext.removeFirst(), now)
        if (bank != null && now >= commandUntil) waiting?.let { waiting = null; speak(bank, it, listener, playerTeam, now) }
        for (e in events) {
            // You, Command, in your own voice (with real voices off, the order bubble is enough).
            if (e.line == com.breachline.game.core.VoiceLine.COMMAND) { if (bank != null) sayCommand(bank, e, now); continue }
            if (bank != null && speak(bank, e, listener, playerTeam, now)) continue
            // You don't talk, with real voices on: your orders show over your head and the squad answers.
            if (bank != null && e.speaker.role == Role.PLAYER) continue
            // The squad's own talk isn't all recorded yet: babble, with the words as a subtitle.
            e.talk?.let { t ->
                if (now < radioFreeAt && e.speaker.team == playerTeam) return@let
                caption = "${e.speaker.callsign}: ${t.subtitle}"
                captionUntil = now + max(1.8f, 0.8f + t.subtitle.length * 0.06f)
            }
            val id = babbleIds[key(e.speaker.female, e.mood, rnd.nextInt(BABBLE_VARIANTS))] ?: continue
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

    /** You say [e]: Command's line for the moment (its whisper if asked for and there is one), over anything on the radio. */
    private fun sayCommand(bank: VoiceBank, e: VoiceEvent, now: Float) {
        // Still speaking: it follows on (one or two behind at most).
        if (now < commandUntil) { if (commandNext.size < 2) commandNext.addLast(e); return }
        // A line still waiting to be recorded falls back to the one it builds on (REGROUP ALL: "regroup").
        val s = e.situation
        val clip = bank.pick(COMMAND, s) ?: bank.pick(COMMAND, s.removeSuffix("_whisper"))
            ?: bank.pick(COMMAND, s.replace("_all", "")) ?: bank.pick(COMMAND, s.removeSuffix("_whisper").replace("_all", "")) ?: return
        if (!out.playClip(clip.path, 0.95f, 0.95f, 0)) return
        commandUntil = now + clip.ms / 1000f + 0.2f
        radioFreeAt = commandUntil
        caption = "YOU: ${clip.subtitle}"
        captionUntil = now + max(1.6f, clip.ms / 1000f + 0.8f)
    }

    /**
     * Says [e] with the speaker's own recorded voice. The squad is on the radio: one at a time (a new line
     * waits its turn and is dropped if the radio's busy, unless it's urgent and cuts in), always clear, with
     * the words as a subtitle. Anyone else is heard from where they stand. False if there's no clip for it.
     */
    private fun speak(bank: VoiceBank, e: VoiceEvent, listener: Actor, playerTeam: Team, now: Float): Boolean {
        val voice = bank.voiceOf(e.speaker) ?: return false
        if (e.speaker.team == playerTeam && e.speaker.role == Role.TEAMMATE) {
            // While you're talking they wait (the last of them answers when you've finished).
            if (now < commandUntil) { waiting = e; return true }
            if (now < radioFreeAt && !e.line.urgent) return true
            val clip = (if (e.talk != null) bank.exact(voice, e.talk.clip) else bank.pick(voice, e.situation) ?: bank.pick(voice, e.line.key))
                ?: return false
            if (!out.playClip(clip.path, 0.9f, 0.9f, 0)) return false
            radioFreeAt = now + clip.ms / 1000f + 0.25f
            caption = "${e.speaker.callsign}: ${e.talk?.subtitle ?: clip.subtitle}"
            captionUntil = now + max(1.6f, clip.ms / 1000f + 0.8f)
            return true
        }
        val d = dist(listener.x, listener.y, e.speaker.x, e.speaker.y)
        val vol = clamp(1f - d / 26f, 0f, 1f)
        if (vol < 0.05f) return true
        val clip = bank.pick(voice, e.situation) ?: bank.pick(voice, e.line.key) ?: return false
        val pan = clamp((e.speaker.x - listener.x) / 14f, -1f, 1f) * 0.8f
        val ch = 1 + nextWorld++ % WORLD_CHANNELS
        return out.playClip(clip.path, vol * min(1f, 1f - pan), vol * min(1f, 1f + pan), ch)
    }

    /**
     * Says a line at the Base: in the speaker's recorded voice if the clip is in the app (Command's under
     * voice/command), otherwise babble in their pitch, with the words on screen. Returns how long the line
     * takes to say, in seconds, so the scene can move on.
     */
    fun sayLine(l: com.breachline.game.core.SceneLine): Float {
        val words = 0.9f + l.subtitle.length * 0.055f
        if (!ready) return words
        val bank = bank?.takeIf { realVoices && !it.empty }
        val clip = bank?.exact(l.who, l.clip)
        if (voices && clip != null && out.playClip(clip.path, 0.9f, 0.9f, 0)) return clip.ms / 1000f
        if (!voices) return words
        val r = com.breachline.game.core.Roster.ALL.firstOrNull { it.callsign.lowercase() == l.who }
        val female = r?.female ?: false
        val mood = com.breachline.game.core.moodOf(l.tag)
        val id = babbleIds[key(female, mood, rnd.nextInt(BABBLE_VARIANTS))] ?: return words
        // Command is deeper and slower than anyone.
        val pitch = if (r == null) 0.78f else 0.9f + (r.id % 5) * 0.05f
        out.play(id, 0.8f, 0.8f, 3, pitch)
        return words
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
