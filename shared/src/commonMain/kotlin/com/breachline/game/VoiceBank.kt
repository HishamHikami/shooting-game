package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Role
import kotlin.random.Random

/**
 * The recorded voice lines (made with ElevenLabs from the sheets in voice/lines; see voice/README.md).
 * The index (assets/voice/index.tsv) has one row per clip: speaker, situation, take, length in ms, and
 * the English for a line that isn't in English. The clips are assets/voice/<speaker>/<situation>_<take>.m4a.
 */
class VoiceBank(index: String?) {
    class Clip(val path: String, val ms: Int, val subtitle: String)

    private val clips = HashMap<String, List<Clip>>()
    /** Per speaker and situation: the takes still to play before any repeats (shuffled). */
    private val decks = HashMap<String, ArrayDeque<Clip>>()
    private val rnd = Random(11)
    val speakers = HashSet<String>()

    init {
        val rows = HashMap<String, ArrayList<Clip>>()
        index?.lineSequence()?.forEach { l ->
            val f = l.split('\t')
            if (f.size < 4 || l.startsWith("#")) return@forEach
            val ms = f[3].toIntOrNull() ?: return@forEach
            speakers += f[0]
            rows.getOrPut(f[0] + "/" + f[1]) { ArrayList() } += Clip("voice/${f[0]}/${f[1]}_${f[2]}.m4a", ms, f.getOrElse(4) { "" })
        }
        clips.putAll(rows)
    }

    val empty get() = clips.isEmpty()

    /** The one recording [clip] ("<situation>_<take>", as in TalkLine.clip) of [speaker], if it's been made. */
    fun exact(speaker: String, clip: String): Clip? {
        val cut = clip.lastIndexOf('_')
        if (cut < 0) return null
        val path = "voice/$speaker/$clip.m4a"
        return clips["$speaker/${clip.substring(0, cut)}"]?.firstOrNull { it.path == path }
    }

    /** A take of [situation] for [speaker], never the same one twice in a row until all have played. */
    fun pick(speaker: String, situation: String): Clip? {
        val key = "$speaker/$situation"
        val all = clips[key] ?: return null
        val deck = decks.getOrPut(key) { ArrayDeque() }
        if (deck.isEmpty()) deck.addAll(all.shuffled(rnd))
        return deck.removeFirst()
    }

    /**
     * Whose voice [a] speaks with: a squadmate their own (by callsign, or a squad voice of the right sex
     * for one from outside the roster); anyone else, one of the other voices, the same one all mission.
     * A guard's is the one the World gave him from the mission's mix ([Actor.voice]), so he sounds like
     * where he is. You (the player) speak as Command, with lines of your own ([VoiceLine.COMMAND]).
     */
    fun voiceOf(a: Actor): String? {
        if (a.role == Role.DOG || a.role == Role.PLAYER) return null
        a.voice?.let { if (it in speakers) return it }
        if (a.role == Role.TEAMMATE) {
            val own = a.callsign.lowercase()
            if (own in speakers) return own
            val pool = (if (a.female) SQUAD_FEMALE else SQUAD_MALE).filter { it in speakers }
            return pool.getOrNull(a.id % maxOf(1, pool.size))
        }
        val pool = (if (a.female) ENEMY_FEMALE else ENEMY_MALE).filter { it in speakers }
        return pool.getOrNull((a.id * 7 + 3) % maxOf(1, pool.size))
    }

    companion object {
        val SQUAD_MALE = listOf("knox", "rook", "hawk", "drake", "bishop")
        val SQUAD_FEMALE = listOf("vega", "nova", "sable", "wren", "echo", "juno")
        val ENEMY_MALE = listOf("e01-us-gravel", "e02-us-brooklyn", "e03-uk-gravel", "e04-scot", "e05-aus", "e06-za",
            "e07-iraq", "e08-russia", "e09-spain", "e10-india", "e11-brazil")
        val ENEMY_FEMALE = listOf("e12-fr-woman", "e13-us-woman")
    }
}
