package com.breachline.game.core

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * One line of the squad's own talk (see [TalkLines]): the words as spoken, what they mean in English (the
 * subtitle), the first delivery tag ("whispers", "dry"), and, in an exchange, who says it. [clip] names
 * the recording: voice/<speaker>/<clip>.m4a.
 */
class TalkLine(val clip: String, val words: String, val subtitle: String, val tag: String, val who: String = "")

enum class TalkKind { CALM, STORY, PLACE, REACTION, GRIEF }

/** What sets a reaction off. */
enum class Reaction { REVIVE, COVER, HIT, BREACH, COUNT, STILL }

/**
 * An exchange between two squadmates. [place] is the kind of place for [TalkKind.PLACE] ("snow", "night"...),
 * or whose death for [TalkKind.GRIEF]; [bond] is the step of the pair's story for [TalkKind.STORY].
 */
class Talk(val id: String, val kind: TalkKind, val place: String, val bond: Int, val reaction: Reaction?, val lines: List<TalkLine>,
           /** A pair (pair key) whose spark this needs: only in a career where they could fall for each other. */
           val spark: String = "") {
    /** Who's in it, in the order they first speak. */
    val who: List<String> = lines.map { it.who }.distinct()
}

/** What you can ask one squadmate (tap their picture, with the squad panel open). */
enum class Ask(val label: String) {
    /** Go and have a look ahead, alone, and come back to tell you what's there. */
    SCOUT("GO AHEAD"),
    /** Stay here and watch that way (until the next squad order). */
    WATCH("WATCH THERE"),
    /** "You okay?" */
    OKAY("YOU OKAY?"),
    /** Stay at the door by you, watching it, so nobody comes through behind us. */
    DOOR("HOLD DOOR"),
    /** Take the body lying by you somewhere out of sight, then come back. */
    BODY("HIDE BODY"),
}

/**
 * The squad talking: answering when you ask one of them something, chit-chat between two of them in quiet
 * moments (about each other, where they are, the story between some of them, a step further each time the
 * pair has been through more together), reactions to what just happened, and grief. Lines are shown as
 * subtitles and heard in their own voice once recorded (babble until then).
 */
class SquadTalk(private val w: World) {
    private class Queued(val who: Actor, val line: TalkLine, val urgent: Boolean)

    /** Its own dice: what the squad says never changes how the rest of the mission plays out. */
    private val rnd = Random(w.seed xor 0x7A1C3L)
    private val queue = ArrayDeque<Queued>()
    private var nextLineAt = 0f
    private val used = HashSet<String>()
    private var nextChat = FIRST_CHAT + rnd.nextFloat() * 20f
    /** Seconds the squad has stood still with nothing going on (for the "asleep" joke). */
    private var stillFor = 0f
    private var lastPlayerX = 0f
    private var lastPlayerY = 0f
    private var saidHurt = false
    private var saidDog = false
    private var saidBody = false
    private var asked = 0
    /** "I owe you a night": after a save between two who are together, what she'll say once it's quiet. */
    private class Owed(val she: Actor, val how: String, val him: Actor, val at: Float)
    private var owed: Owed? = null
    private var saidOwed = false
    /** Lines of talk spoken so far (for tests). */
    var spoken = 0
        private set
    /** The exchanges played this mission, by id (for tests). */
    val played get() = used.toSet()

    /**
     * HUSH: you've told them to keep it down. No chit-chat, no remarks, no reactions for now. They still
     * answer what you ask, report back, call contacts, and mourn a fallen mate. Nobody says "you can talk
     * again": it lifts by itself (see [hushLifts]) when the reason for it has gone.
     */
    var hushed = false
        private set
    /** Why the last hush lifted (for tests): "time", "left", "fight". */
    var hushEnded: String? = null
        private set
    private var hushAt = 0f
    private var hushX = 0f
    private var hushY = 0f
    private var hushRoof = -1
    private var hushInFight = false

    /** A fight on: the alarm's up, or one of us is shooting it out. */
    private fun fighting() = w.alarm || w.squadmates().any { (it.brain as? TeammateBrain)?.engaged == true }

    /** HUSH, here and now (again if already: that starts it over from here). */
    fun hush() {
        hushed = true
        hushEnded = null
        hushAt = w.time
        hushX = w.player.x; hushY = w.player.y
        hushRoof = w.roofs.at(hushX, hushY)
        hushInFight = fighting()
        queue.removeAll { !it.urgent }
    }

    /**
     * Why a hush is over, if it is: a couple of minutes gone by ([HUSH_TIME]); you've moved on from where you
     * said it ([HUSH_PLACE] away, or out of the building you were in); or a fight's broken out since, so quiet
     * means nothing (when it's over, they talk again). A guard searching about doesn't lift it: that's when you want it.
     */
    private fun hushLifts(): String? {
        val p = w.player
        return when {
            w.time - hushAt > HUSH_TIME -> "time"
            dist(p.x, p.y, hushX, hushY) > HUSH_PLACE -> "left"
            hushRoof >= 0 && w.roofs.at(p.x, p.y) != hushRoof && dist(p.x, p.y, hushX, hushY) > 4f -> "left"
            !hushInFight && fighting() -> "fight"
            else -> null
        }
    }

    /** Whether an exchange is still being spoken. */
    val busy get() = queue.isNotEmpty()

    private fun mate(name: String): Actor? = w.squadmates().firstOrNull { it.callsign.equals(name, ignoreCase = true) && !it.downed }
    private fun nameOf(a: Actor) = a.callsign.lowercase()

    private fun calm() = w.actors.none { it.alive && it.team != w.playerTeam && it.brain?.alerted == true } &&
        w.squadmates().none { (it.brain as? TeammateBrain)?.engaged == true }

    /** A hostile close to any of us (no chatting with a guard round the corner). */
    private fun guardNear() = w.actors.any { g ->
        g.alive && g.team != w.playerTeam && !g.surrendered && g.role != Role.DOG &&
            (w.squadmates() + w.player).any { dist(it.x, it.y, g.x, g.y) < QUIET_RANGE }
    }

    fun update(dt: Float) {
        val p = w.player
        if (dist(p.x, p.y, lastPlayerX, lastPlayerY) > 0.4f) { stillFor = 0f; lastPlayerX = p.x; lastPlayerY = p.y } else stillFor += dt
        // A fight starts: the chit-chat stops (urgent lines, like grief, still go out).
        if (queue.isNotEmpty() && !queue.first().urgent && !calm()) queue.clear()
        if (queue.isNotEmpty() && w.time >= nextLineAt) {
            val q = queue.removeFirst()
            if (q.who.alive && !q.who.downed) {
                w.speak(q.who, q.line)
                spoken++
                nextLineAt = w.time + lineSeconds(q.line)
            }
        }
        if (hushed) hushLifts()?.let { hushed = false; hushEnded = it; nextChat = max(nextChat, w.time + 12f) }
        owedLine()
        if (queue.isNotEmpty() || hushed) return
        soloRemarks()
        if (w.time < nextChat || !calm() || guardNear() || w.time - w.lastVoiceTime < 8f) return
        nextChat = w.time + CHAT_GAP + rnd.nextFloat() * 30f
        if (stillFor > STILL_TIME) react(Reaction.STILL, null, null)?.let { return }
        pickChat()?.let { play(it) }
    }

    /** How long a line takes to say, roughly (until it's recorded and the clip says). */
    fun lineSeconds(l: TalkLine): Float {
        val words = l.words.split(' ').count { it.isNotBlank() }
        var s = 0.7f + words * 0.36f
        if ("pause" in l.words || l.tag == "pause") s += 0.6f
        return min(7f, s)
    }

    /** The exchange to have now: a place one first, then a pair's story at its step, then plain chit-chat. */
    internal fun pickChat(): Talk? {
        val here = w.squadmates().filter { !it.downed }.map { nameOf(it) }.toSet()
        if (here.size < 2) return null
        val places = placeTags()
        fun ok(t: Talk) = t.id !in used && (t.spark.isEmpty() || t.spark in w.sparks) && t.who.all { it in here } && t.who.size >= 2 &&
            t.who.mapNotNull { mate(it) }.let { m -> m.size == t.who.size && m.zipWithNext().all { (a, b) -> dist(a.x, a.y, b.x, b.y) < TALK_RANGE } }
        val all = TalkLines.talks
        val place = all.filter { it.kind == TalkKind.PLACE && it.place in places && ok(it) }
        val story = all.filter { it.kind == TalkKind.STORY && it.bond == bondStep(it.who[0], it.who[1]) && ok(it) }
            .filter { s -> used.none { u -> u.startsWith(s.id.dropLast(1)) } }
        val chat = all.filter { it.kind == TalkKind.CALM && ok(it) }
        // Love, for whoever it is this career (two of them close enough to talk).
        val close = here.filter { n -> mate(n)?.let { m -> w.squadmates().any { o -> o !== m && dist(o.x, o.y, m.x, m.y) < TALK_RANGE } } == true }.toSet()
        Love.exchange(close, w.sparks, w.couples, ::bondStep, used, rnd)?.let { if (rnd.nextFloat() < 0.5f) return it }
        return when {
            place.isNotEmpty() && rnd.nextFloat() < 0.5f -> place.random(rnd)
            story.isNotEmpty() && rnd.nextFloat() < 0.6f -> story.random(rnd)
            chat.isNotEmpty() -> chat.random(rnd)
            place.isNotEmpty() -> place.random(rnd)
            story.isNotEmpty() -> story.random(rnd)
            else -> null
        }
    }

    private val hasWater by lazy {
        var n = 0
        for (y in 0 until w.map.h) for (x in 0 until w.map.w) if (w.map.tile(x, y) == Tile.WATER) n++
        n > 40
    }

    /** The kinds of place this is, for the place talk. */
    fun placeTags(): Set<String> {
        val s = HashSet<String>()
        val underground = w.level.floors.isNotEmpty()
        if (!underground) s += when (w.level.theme) {
            Theme.SNOW -> "snow"
            Theme.DESERT -> "desert"
            Theme.CITY -> "city"
        }
        if (w.level.night) s += "night"
        if (w.level.rain) s += "rain"
        if (w.level.boatExfil || hasWater) s += "water"
        if (underground) s += "underground"
        if (w.power.boxes.any { !it.live }) s += "dark"
        return s
    }

    /** The step [a] and [b]'s story has reached: 0, 1 or 2 (see [World.bonds]). */
    fun bondStep(a: String, b: String): Int = stepFor(w.bonds[pairKey(a, b)] ?: 0)

    fun play(t: Talk, urgent: Boolean = false) {
        val speakers = t.who.associateWith { mate(it) }
        if (speakers.values.any { it == null }) return
        used += t.id
        if (queue.isEmpty()) nextLineAt = max(nextLineAt, w.time + 0.4f)
        for (l in t.lines) queue.addLast(Queued(speakers[l.who]!!, l, urgent))
    }

    /** A pair's reaction to [how], if the two in it are both here (and for who's involved, when that matters). */
    fun react(how: Reaction, a: Actor?, b: Actor?): Talk? {
        if (queue.isNotEmpty() || hushed) return null
        val t = TalkLines.talks.firstOrNull { t ->
            t.kind == TalkKind.REACTION && t.reaction == how && t.id !in used && (t.spark.isEmpty() || t.spark in w.sparks) && t.who.all { mate(it) != null } && when (how) {
                // Who did it to whom is in the id: nova_patches_rook is Nova reviving Rook.
                Reaction.REVIVE -> a != null && b != null && t.id.startsWith(nameOf(a) + "_") && t.id.endsWith("_" + nameOf(b))
                Reaction.COVER -> a != null && b != null && t.id.startsWith(nameOf(a) + "_") && t.id.endsWith("_" + nameOf(b))
                Reaction.HIT -> a != null && t.id.contains("_" + nameOf(a) + "_")
                Reaction.COUNT -> a != null && nameOf(a) in t.who
                Reaction.BREACH, Reaction.STILL -> true
            }
        } ?: return null
        play(t)
        return t
    }

    /** Two who are together: a couple in the squad (this career's), or Command and the woman he's with. */
    private fun together(a: Actor, b: Actor): Boolean = when {
        a === w.player -> b.role == Role.TEAMMATE && w.commandPartner == nameOf(b)
        b === w.player -> a.role == Role.TEAMMATE && w.commandPartner == nameOf(a)
        else -> a.role == Role.TEAMMATE && b.role == Role.TEAMMATE && pairKey(nameOf(a), nameOf(b)) in w.couples
    }

    /** [saver] just saved [saved]: if they're together, she'll have something to say about it, later. */
    fun onSave(saver: Actor, saved: Actor) {
        if (saidOwed || owed != null || saver === saved || !together(saver, saved)) return
        val she = listOf(saver, saved).firstOrNull { it !== w.player && it.female } ?: return
        if (TalkLines.solo[nameOf(she)]?.containsKey("love_saved") != true) return
        owed = Owed(she, if (she === saver) "saving" else "saved", if (she === saver) saved else saver, w.time)
    }

    /**
     * A grenade went off between two who are together and they both lived: whoever was nearer the blast
     * took it for the other (if it was him, he saved her; if her, she saved him).
     */
    fun onGrenade(x: Float, y: Float, radius: Float) {
        val near = (w.squadmates() + w.player).filter { it.alive && !it.downed && dist(it.x, it.y, x, y) < radius + 1.5f }
        for (a in near) for (b in near) if (a !== b && a !== w.player && a.female && dist(a.x, a.y, b.x, b.y) < 4f && together(a, b)) {
            if (dist(b.x, b.y, x, y) <= dist(a.x, a.y, x, y)) onSave(b, a) else onSave(a, b)
            return
        }
    }

    /** Once the shooting's stopped (a few seconds on, within the minute), she says it and he answers. Once a mission. */
    private fun owedLine() {
        val o = owed ?: return
        if (w.time - o.at > 45f || !o.she.alive || o.she.downed || !o.him.alive) { owed = null; return }
        if (hushed || queue.isNotEmpty() || !calm() || w.time - o.at < 3f) return
        owed = null
        saidOwed = true
        val l = TalkLines.solo[nameOf(o.she)]?.get("love_${o.how}")?.randomOrNull(rnd)?.let { TalkLine(it.clip, it.words, it.subtitle, it.tag, nameOf(o.she)) } ?: return
        queue.addLast(Queued(o.she, l, false))
        nextLineAt = max(nextLineAt, w.time + 0.3f)
        if (o.him === w.player) w.commandSays("love_answer", whisper = false, delay = 0.3f + lineSeconds(l) + 1f)
        else TalkLines.solo[nameOf(o.him)]?.get("love_answer")?.randomOrNull(rnd)?.let {
            queue.addLast(Queued(o.him, TalkLine(it.clip, it.words, it.subtitle, it.tag, nameOf(o.him)), false))
        }
    }

    // ------------------------------------------------------------------ hooks from the world

    fun onRevive(downed: Actor, by: Actor) {
        if (downed.role == Role.TEAMMATE && by.role == Role.TEAMMATE) w.bondUp(nameOf(by), nameOf(downed), 2)
        onSave(by, downed)
        react(Reaction.REVIVE, by, downed)
    }

    fun onHit(v: Actor) {
        if (v.role != Role.TEAMMATE) return
        // Their partner, close by: that comes first.
        Love.partnerOf(w.couples, nameOf(v))?.let { mate(it) }?.takeIf { dist(it.x, it.y, v.x, v.y) < 15f && w.time - it.lastSpoke > 6f }?.let { p ->
            Love.line(nameOf(p), "partner_hit")?.let { queue.addFirst(Queued(p, it, true)); nextLineAt = min(nextLineAt, w.time + 0.3f); return }
        }
        if (rnd.nextFloat() < 0.5f) react(Reaction.HIT, v, null)
    }

    fun onBreach() { react(Reaction.BREACH, null, null) }

    fun onKill(v: Actor, src: Actor?) {
        if (src == null || v.team == w.playerTeam) return
        // Someone close to the one they're with: that's a save.
        (w.squadmates() + w.player).filter { it !== src && !it.downed && dist(it.x, it.y, v.x, v.y) < 5f }.forEach { onSave(src, it) }
        if (src.role == Role.TEAMMATE) {
            // Shot someone close to a mate: covering them.
            w.squadmates().firstOrNull { it !== src && dist(it.x, it.y, v.x, v.y) < 5f }?.let { other ->
                if (react(Reaction.COVER, src, other) == null && dist(src.x, src.y, other.x, other.y) < 8f) react(Reaction.COUNT, src, other)
            }
            return
        }
        if (src !== w.player || queue.isNotEmpty() || hushed || rnd.nextFloat() > 0.4f) return
        val near = w.squadmates().filter { !it.downed }.randomOrNull(rnd) ?: return
        val sit = when {
            w.blastActive || v.burning > 0f -> "react_boom"
            dist(v.x, v.y, w.player.x, w.player.y) < 2.5f -> "react_close"
            v.lastZone == HitZone.HEAD -> "react_headshot"
            !saidBody && w.squadSilent -> { saidBody = true; "react_body" }
            else -> return
        }
        sayOwn(near, sit, gap = 8f)
    }

    /** A squadmate killed for good: the one closest to them says something (after the KIA call). */
    fun onKia(v: Actor) {
        if (v.role != Role.TEAMMATE) return
        val name = nameOf(v)
        // Their partner says it, before anyone.
        Love.partnerOf(w.couples, name)?.let { mate(it) }?.let { p ->
            Love.line(nameOf(p), "partner_grief")?.let { queue.clear(); nextLineAt = w.time + 2.5f; queue.addLast(Queued(p, it, true)); return }
        }
        val g = TalkLines.talks.firstOrNull { it.kind == TalkKind.GRIEF && it.place == name && it.who.all { s -> mate(s) != null } }
        queue.clear()
        nextLineAt = w.time + 2.5f
        if (g != null) play(g, urgent = true)
        else w.squadmates().filter { !it.downed }.randomOrNull(rnd)?.let { m ->
            line(m, "ask_okay_sad")?.let { queue.addLast(Queued(m, it, true)) }
        }
    }

    /** Remarks of their own: the first dog, and you badly hurt. */
    private fun soloRemarks() {
        val p = w.player
        if (!saidDog && w.actors.any { it.role == Role.DOG && it.alive && it.seen > 0.6f }) {
            saidDog = true
            w.squadmates().randomOrNull(rnd)?.let { sayOwn(it, "react_dog") }
        }
        if (p.alive && p.hp < p.maxHp * 0.35f) {
            if (!saidHurt && calm()) {
                saidHurt = true
                w.squadmates().minByOrNull { dist(it.x, it.y, p.x, p.y) }?.let { if (sayOwn(it, "to_boss")) w.commandSays("answer_boss", whisper = false, delay = 2.8f) }
            }
        } else if (p.hp > p.maxHp * 0.7f) saidHurt = false
    }

    /** One of [m]'s own lines for [situation], or null if they have none. */
    fun line(m: Actor, situation: String): TalkLine? = TalkLines.solo[nameOf(m)]?.get(situation)?.randomOrNull(rnd)

    /** [m] says one of their own lines for [situation]. */
    fun sayOwn(m: Actor, situation: String, gap: Float = 0f): Boolean {
        if (gap > 0f && w.time - m.lastSpoke < gap) return false
        val l = line(m, situation) ?: return false
        w.speak(m, l)
        spoken++
        return true
    }

    /** You asked [m] something. */
    fun answer(m: Actor, ask: Ask) {
        when (ask) {
            Ask.SCOUT -> sayOwn(m, if (asked++ == 0) "ask_go" else "ask_go_push")
            Ask.WATCH, Ask.DOOR, Ask.BODY -> sayOwn(m, "ask_job")
            Ask.OKAY -> sayOwn(m, "ask_okay_" + mood(m))
        }
    }

    /** How [m] is: hurt, grieving, pleased with how it's going, or just fine. */
    fun mood(m: Actor): String = when {
        m.hp < m.maxHp * 0.6f -> "hurt"
        w.actors.any { it.role == Role.TEAMMATE && !it.alive } -> "sad"
        w.stats.alerts == 0 && (w.stats.kills + w.stats.squadKills + w.stats.takedowns) > 0 -> "good"
        else -> "fine"
    }

    companion object {
        /** How long a HUSH lasts at most. */
        const val HUSH_TIME = 120f
        /** How far you move on from where you said HUSH before it lifts. */
        const val HUSH_PLACE = 35f
        /** Seconds into a mission before the first chit-chat, and roughly between them after that. */
        const val FIRST_CHAT = 35f
        const val CHAT_GAP = 45f
        /** No chit-chat with a hostile this close to any of us. */
        const val QUIET_RANGE = 14f
        /** The two talking have to be about this close together. */
        const val TALK_RANGE = 12f
        /** Seconds standing still before someone makes a joke of it. */
        const val STILL_TIME = 40f

        fun pairKey(a: String, b: String) = if (a < b) "$a+$b" else "$b+$a"

        /** Bond points to the step of a pair's story: missions finished together (1 each) and saving each other (2). */
        fun stepFor(points: Int) = when {
            points >= 7 -> 2
            points >= 3 -> 1
            else -> 0
        }
    }
}
