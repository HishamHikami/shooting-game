package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A security keycard: each opens the readers of its colour. */
enum class Card(val label: String, val color: Int) {
    GREEN("GREEN", 0xFF5CD66A.toInt()),
    AMBER("AMBER", 0xFFFFB347.toInt()),
    RED("RED", 0xFFFF4A3A.toInt()),
}

/** A keycard lying where you can pick it up (on a desk, or dropped by the man who had it). */
class CardDrop(val x: Float, val y: Float, val card: Card) {
    var taken = false
}

/** An alarm button on a wall: whoever holds it down raises the alarm. Shoot it and it's dead. */
class AlarmPanel(val x: Float, val y: Float) {
    var broken = false
    /** 0..1: someone pressing it. */
    var press = 0f
}

/**
 * The security of a facility like Site 9 (levels with cards, blast doors, alarm panels or a main
 * breaker; for any other level this does nothing).
 *
 * - Keycards: some guards carry one, some lie on desks. Take one off a man who's down, dead, or tied
 *   up, or pick it up. Lifts and doors with a reader open only to the card they want.
 * - Lockdown: once the alarm's up, blast doors slam across the corridors; crawl round by the air ducts.
 * - The main breaker: cut it and every light on the floor goes, and the blast doors fail open. The
 *   backup generator brings it all back after a minute, unless it's been wrecked too.
 * - Alarm panels: a scientist who sees you runs for the nearest, and holding it raises the alarm.
 */
class Facility(private val w: World) {
    private val map = w.map
    private val level = w.level

    /** The cards you hold. */
    val cards = HashSet<Card>()
    val drops = level.cardPickups.map { (x, y, c) -> CardDrop(x + 0.5f, y + 0.5f, c) }.toMutableList()
    /** Who carries which card (until it's taken off him). */
    val holders = HashMap<Actor, Card>()
    private var holdersSet = false

    val panels = map.alarmPanels.map { (x, y) -> AlarmPanel(x, y) }
    private val blast = map.blastTiles.toList()
    var lockdown = false
        private set
    /** Are the blast doors down right now (in a lockdown, with the power on)? */
    var sealed = false
        private set

    private val main: FuseBox? = level.mainPower?.let { (x, y) -> box(x, y) }
    private val backup: FuseBox? = level.backupPower?.let { (x, y) -> box(x, y) }
    /** The boxes the main breaker feeds: every one on its floor but the backup generator's own. */
    private val fed: List<FuseBox> = main?.let { m ->
        w.power.boxes.filter { it !== backup && w.floors.same(it.x, it.y, m.x, m.y) }
    } ?: emptyList()
    /** The power's out: seconds until the backup generator takes over (if it can). */
    var blackout = false
        private set
    var backupIn = 0f
        private set
    /** The main breaker's dead and the backup generator's carrying the load. */
    var onBackup = false
        private set

    private var nagAt = -10f

    private fun box(x: Int, y: Int) = w.power.boxes.minByOrNull { dist2(it.x, it.y, x + 0.5f, y + 0.5f) }

    val active get() = level.cardHolders.isNotEmpty() || drops.isNotEmpty() || blast.isNotEmpty() || panels.isNotEmpty() || main != null

    // ------------------------------------------------------------------ cards

    fun has(c: Card) = c in cards

    /** The card a link's reader wants, if any. */
    fun cardFor(l: Floors.Link): Card? = level.cardLinks[l.id]

    /** Can our side ride [l]? (A reader wants a card you don't have, or an air shaft wants you crouched.) */
    fun mayRide(l: Floors.Link, a: Actor?): Boolean {
        val c = cardFor(l)
        if (c != null && !has(c)) return false
        if (l.id in level.crawlLinks && a === w.player && !a.crouching) return false
        return true
    }

    /** Why you can't ride [l], for the HUD. */
    fun whyNot(l: Floors.Link): String? {
        val c = cardFor(l)
        if (c != null && !has(c)) return "Reader: needs the ${c.label} card"
        if (l.id in level.crawlLinks && !w.player.crouching) return "Crouch to climb into the shaft"
        return null
    }

    /** The card a door's reader wants (none while the power's out: the readers fail open). */
    fun cardFor(d: Door): Card? = if (blackout) null else level.cardDoors[d.x to d.y]

    /** Will [d] open for [a]? Guards carry what they need; you need the card. */
    fun opens(d: Door, a: Actor): Boolean {
        val c = cardFor(d) ?: return true
        if (a.team != w.playerTeam) return true
        if (has(c)) return true
        if (a === w.player && w.time - nagAt > 2.5f) {
            nagAt = w.time
            w.toast("Locked: needs the ${c.label} card")
        }
        return false
    }

    private fun take(c: Card, x: Float, y: Float) {
        if (cards.add(c)) {
            w.toast("${c.label} keycard taken")
            w.sound(SoundId.PICKUP, x, y, 0.8f)
            w.award(Merit.KEYCARD)
        }
    }

    // ------------------------------------------------------------------ alarm and lockdown

    /** The alarm's gone up: down come the blast doors (unless the power's out). */
    fun onAlarm() {
        if (blast.isEmpty() || lockdown) return
        lockdown = true
        w.toast("LOCKDOWN: blast doors down. Take the ducts")
        w.sound(SoundId.KLAXON, w.player.x, w.player.y, 0.6f)
        if (!blackout) seal(true)
    }

    private fun seal(down: Boolean) {
        sealed = down
        for (i in blast) {
            val x = i % map.w
            val y = i / map.w
            map.setTile(x, y, if (down) Tile.BLAST else map.underlay[i])
            if (down) for (a in w.actors) if (a.alive && floor(a.x).toInt() == x && floor(a.y).toInt() == y) w.pushOut(a)
            w.sound(SoundId.CLANG, x + 0.5f, y + 0.5f, 0.6f)
        }
        w.mapVersion++
    }

    /** Is someone hiding in an air duct (where nobody outside can see them)? */
    fun inDuct(a: Actor) = map.tile(floor(a.x).toInt(), floor(a.y).toInt()) == Tile.VENT

    /** Can [a] be in a duct tile? Only our side, and you only crouched. */
    fun mayCrawl(a: Actor) = a.team == w.playerTeam && (a !== w.player || a.crouching)

    // ------------------------------------------------------------------ the main breaker

    private fun updatePower(dt: Float) {
        val m = main ?: return
        val mainDead = !m.on || m.broken
        val backupOk = backup != null && !backup.broken && backup.on
        if (!mainDead) {
            onBackup = false
            if (blackout) endBlackout("Power's back")
            return
        }
        // Running on the backup generator: fine until that goes too.
        if (onBackup) {
            if (backupOk) return
            onBackup = false
            startBlackout(-1f, "Backup's gone: power out for good")
            return
        }
        if (!blackout) {
            startBlackout(if (backupOk) BACKUP_TIME else -1f,
                if (backupOk) "Power out: doors open. Backup in ${BACKUP_TIME.toInt()} s"
                else "Power out for good: doors open")
            return
        }
        if (backupIn > 0f) {
            if (!backupOk) {
                backupIn = -1f
                w.toast("Backup generator wrecked")
                return
            }
            backupIn -= dt
            if (backupIn <= 0f) {
                onBackup = true
                endBlackout("Backup power's on")
            }
        }
    }

    private fun startBlackout(backupSeconds: Float, text: String) {
        blackout = true
        backupIn = backupSeconds
        w.power.setOutage(fed, true)
        if (sealed) seal(false)
        w.toast(text)
    }

    private fun endBlackout(text: String) {
        blackout = false
        backupIn = 0f
        w.power.setOutage(fed, false)
        if (lockdown) seal(true)
        w.toast(if (lockdown) "$text: blast doors down" else text)
    }

    // ------------------------------------------------------------------ the frame

    fun update(dt: Float) {
        if (!active) return
        if (!holdersSet) assignHolders()
        val p = w.player
        if (p.alive && !p.downed) {
            for (d in drops) if (!d.taken && dist(d.x, d.y, p.x, p.y) < PICK_RANGE) { d.taken = true; take(d.card, d.x, d.y) }
            val it = holders.entries.iterator()
            while (it.hasNext()) {
                val (a, c) = it.next()
                val down = !a.alive || a.downed || a.restrained || a.captive
                if (down && dist(a.x, a.y, p.x, p.y) < PICK_RANGE) { it.remove(); take(c, a.x, a.y) }
            }
        }
        for (pn in panels) if (!pn.broken) pn.press = max(0f, pn.press - dt * 0.5f)
        if (w.alarm && !lockdown) onAlarm()
        updatePower(dt)
    }

    /** Each card goes to the guard posted nearest the tile the level names. */
    private fun assignHolders() {
        holdersSet = true
        for ((x, y, c) in level.cardHolders) {
            w.actors.filter { it.alive && it.team != w.playerTeam && it.role != Role.DOG && it !in holders }
                .minByOrNull { dist2(it.x, it.y, x + 0.5f, y + 0.5f) }
                ?.takeIf { dist(it.x, it.y, x + 0.5f, y + 0.5f) < 2.5f }
                ?.let { holders[it] = c }
        }
    }

    /** Someone holding an alarm panel down: it goes off once it's held long enough. */
    fun press(pn: AlarmPanel, by: Actor, dt: Float): Boolean {
        if (pn.broken) return false
        pn.press = min(1f, pn.press + dt / PRESS_TIME + dt * 0.5f)
        if (pn.press < 1f) return false
        pn.press = 0f
        if (!w.alarm) w.raiseAlarm(by)
        return true
    }

    /** A round hits a panel: it's dead. */
    fun shootPanel(pn: AlarmPanel, by: Actor) {
        if (pn.broken) return
        pn.broken = true
        pn.press = 0f
        w.sound(SoundId.CLANG, pn.x, pn.y, 0.7f)
        repeat(10) {
            val a = w.rnd.nextFloat() * TAU
            w.particles.add(Particle(pn.x, pn.y, cos(a) * 3f, sin(a) * 3f, 0.3f, PKind.SPARK, 0.08f))
        }
        if (by === w.player) w.toast("Alarm panel smashed")
    }

    /** The nearest working panel on [a]'s floor. */
    fun nearestPanel(a: Actor): AlarmPanel? = panels.filter { !it.broken && w.floors.same(it.x, it.y, a.x, a.y) }
        .minByOrNull { dist2(it.x, it.y, a.x, a.y) }

    // ------------------------------------------------------------------ checkpoints

    /** cards | drops taken | holders (actor id:card) | panels broken | lockdown, blackout, backup seconds. */
    fun encode(): String {
        if (!active) return ""
        if (!holdersSet) assignHolders()
        return listOf(
            cards.joinToString(".") { it.ordinal.toString() },
            drops.joinToString(".") { if (it.taken) "1" else "0" },
            holders.entries.joinToString(".") { "${it.key.id}:${it.value.ordinal}" },
            panels.joinToString(".") { if (it.broken) "1" else "0" },
            "${if (lockdown) 1 else 0},${if (blackout) 1 else 0},$backupIn,${if (onBackup) 1 else 0}",
        ).joinToString("|")
    }

    fun decode(text: String) {
        val f = text.split('|')
        if (f.size < 5) return
        fun parts(s: String) = s.split('.').filter { it.isNotEmpty() }
        cards.clear()
        parts(f[0]).forEach { Card.values().getOrNull(it.toInt())?.let { c -> cards.add(c) } }
        parts(f[1]).forEachIndexed { k, t -> drops.getOrNull(k)?.taken = t == "1" }
        holders.clear()
        for (h in parts(f[2])) {
            val (id, c) = h.split(':')
            w.actors.firstOrNull { it.id == id.toInt() }?.let { holders[it] = Card.values()[c.toInt()] }
        }
        holdersSet = true
        parts(f[3]).forEachIndexed { k, b -> panels.getOrNull(k)?.broken = b == "1" }
        val st = f[4].split(',')
        lockdown = st[0] == "1"
        blackout = st[1] == "1"
        backupIn = st.getOrNull(2)?.toFloatOrNull() ?: 0f
        onBackup = st.getOrNull(3) == "1"
        w.power.setOutage(fed, blackout)
        sealed = false
        if (lockdown && !blackout) seal(true)
    }

    companion object {
        const val PICK_RANGE = 1.3f
        /** Seconds someone has to hold an alarm panel. */
        const val PRESS_TIME = 1.2f
        /** Seconds from the main breaker going until the backup generator takes over. */
        const val BACKUP_TIME = 60f
    }
}

/**
 * A scientist at his bench. He's no fighter: catch sight of you and he runs for the nearest alarm
 * panel to raise it; corner him (or point a gun at him close up) and he gives up. A shot nearby sends
 * him running too. Once the alarm's up he just hides.
 */
class ScientistBrain(private val postX: Float, private val postY: Float) : Brain() {
    private var fleeing = false
    private var wander = 0f
    private var wx = postX
    private var wy = postY
    private var panel: AlarmPanel? = null

    override val alerted get() = fleeing

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = fleeing
        a.crouching = false
        val threat = w.actors.filter { it.active && it.team == w.playerTeam && w.floors.same(it.x, it.y, a.x, a.y) &&
            w.canSee(a, it, if (fleeing) PI_F else rad(55f), if (w.lights.lit(it.x, it.y)) 13f else 4f) && !w.facility.inDuct(it) }
            .minByOrNull { dist2(it.x, it.y, a.x, a.y) }
        if (threat != null) {
            val d = dist(threat.x, threat.y, a.x, a.y)
            // A gun on him up close, or someone right on top of him: hands up.
            val aimed = abs(angleDiff(threat.facing, atan2(a.y - threat.y, a.x - threat.x))) < rad(20f)
            if (d < 2.2f || (aimed && d < SURRENDER_RANGE)) { w.surrender(a, threat); return }
            if (!fleeing) panic(w, a)
        }
        if (fleeing) {
            if (w.alarm) {
                // Nothing left to do but get away from you.
                val p = w.player
                val ang = atan2(a.y - p.y, a.x - p.x)
                navigate(w, a, a.x + cos(ang) * 3f, a.y + sin(ang) * 3f, 3.6f, dt)
                return
            }
            val pn = panel?.takeIf { !it.broken } ?: w.facility.nearestPanel(a).also { panel = it }
            if (pn == null) { awareness = 1f; return }
            if (dist(a.x, a.y, pn.x, pn.y) < 0.9f) {
                a.facing = turnTowards(a.facing, atan2(pn.y - a.y, pn.x - a.x), 8f * dt)
                w.facility.press(pn, a, dt)
            } else navigate(w, a, pn.x, pn.y, 3.8f, dt)
            return
        }
        // At work: potter about the bench.
        wander -= dt
        if (wander <= 0f) {
            wander = 3f + w.rnd.nextFloat() * 4f
            val ang = w.rnd.nextFloat() * TAU
            wx = postX + cos(ang) * 1.5f
            wy = postY + sin(ang) * 1.5f
            if (!w.map.walkable(floor(wx).toInt(), floor(wy).toInt())) { wx = postX; wy = postY }
        }
        navigate(w, a, wx, wy, 1.1f, dt)
    }

    private fun panic(w: World, a: Actor) {
        fleeing = true
        awareness = 1f
        a.emote(Emote.ALERT, w.time)
        w.say(a, VoiceLine.INTRUDERS, 1f, 0f)
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        if (!fleeing && (kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.SHOUT) && source?.team != a.team) panic(w, a)
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        if (!fleeing) panic(w, a)
    }

    companion object {
        const val SURRENDER_RANGE = 7f
    }
}
