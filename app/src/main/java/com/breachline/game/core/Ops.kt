package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where a demolition charge goes, and how far along it is. */
class ChargeSite(val x: Float, val y: Float) {
    var progress = 0f
    var planted = false
    var blown = false
}

enum class HvtState { AT_LARGE, CAPTURED, KILLED, ESCAPED }

/**
 * The jobs of a mission beyond grabbing the intel (Night Tide): the hostage to free and bring out, the
 * HVT to find and take alive, and the demolition charges to set and blow. Levels without them simply
 * have none, and only the intel matters.
 */
class Ops(private val w: World) {
    val hostage: Actor? = w.actors.firstOrNull { it.role == Role.HOSTAGE }
    val hvt: Actor? = w.actors.firstOrNull { it.role == Role.HVT }
    val charges = w.map.chargeSites.map { (x, y) -> ChargeSite(x, y) }

    /** You've had a good look at the HVT: he's marked from then on. */
    var hvtIdentified = false
        private set
    private var identifyTime = 0f
    var hvtState = HvtState.AT_LARGE
        private set
    /** 0..1 of cutting the hostage loose. */
    var freeProgress = 0f
        private set
    var detonated = false
        private set
    private var surrenderTimer = 0f

    val hasHostage get() = hostage != null
    val hostageFreed get() = hostage != null && !hostage.captive
    val chargesPlanted get() = charges.count { it.planted }
    val allPlanted get() = charges.isNotEmpty() && charges.all { it.planted }

    /** Everything the boat or helicopter is waiting on is done. */
    fun readyToExfil(): Boolean {
        if (w.level.intelRequired && !w.intelTaken) return false
        if (hostage != null && (hostage.captive || !hostage.alive)) return false
        if (charges.isNotEmpty() && !detonated) return false
        return true
    }

    /** All charges set, none blown yet, and you're far enough from every one of them to set them off. */
    val canDetonate get() = allPlanted && !detonated && w.player.active &&
        charges.all { dist(it.x, it.y, w.player.x, w.player.y) >= SAFE_DISTANCE }

    fun update(dt: Float) {
        val p = w.player
        if (!p.active) return
        // Cut the hostage loose: stand by her a couple of seconds.
        hostage?.takeIf { it.alive && it.captive }?.let { h ->
            if (dist(h.x, h.y, p.x, p.y) < FREE_RANGE) {
                freeProgress = min(1f, freeProgress + dt / FREE_TIME)
                if (freeProgress >= 1f) free(h)
            } else freeProgress = max(0f, freeProgress - dt)
        }
        // The charges: stand at the container a few seconds.
        for ((k, c) in charges.withIndex()) {
            if (c.planted) continue
            if (dist(c.x, c.y, p.x, p.y) < PLANT_RANGE) {
                c.progress = min(1f, c.progress + dt / PLANT_TIME)
                if (c.progress >= 1f) plant(k)
            } else c.progress = max(0f, c.progress - dt * 0.5f)
        }
        hvt?.let { updateHvt(it, dt) }
    }

    private fun free(h: Actor) {
        h.captive = false
        h.brain = EscortBrain()
        h.emote(Emote.OK, w.time)
        w.sound(SoundId.SWITCH, h.x, h.y, 0.8f)
        w.toast("Hostage freed: she'll stay with you. Keep her alive")
        w.markCheckpoint("HOSTAGE FREED")
    }

    private fun plant(k: Int) {
        val c = charges[k]
        c.planted = true
        w.award(Merit.CHARGE)
        w.sound(SoundId.PIN, c.x, c.y, 0.8f)
        val n = chargesPlanted
        w.toast(if (n < charges.size) "Charge set ($n/${charges.size})" else "All charges set: get clear and DETONATE")
        if (n == charges.size) w.markCheckpoint("CHARGES SET")
    }

    /** Sets the charges off: the shipment goes up, and everyone for a long way hears it. */
    fun detonate() {
        if (!canDetonate) return
        detonated = true
        for (c in charges) {
            c.blown = true
            w.blastActive = true
            w.chem.explode(c.x, c.y, 5f, 220f, w.player, fireRadius = 2.5f)
            w.blastActive = false
            // The container it was stuck to is a burnt-out wreck you can climb through.
            val cx = floor(c.x).toInt()
            val cy = floor(c.y).toInt()
            for (ty in cy - 3..cy + 3) for (tx in cx - 3..cx + 3) {
                if (w.map.tile(tx, ty) == Tile.CONTAINER && dist(tx + 0.5f, ty + 0.5f, c.x, c.y) < 3.2f) {
                    w.map.setTile(tx, ty, Tile.RUBBLE)
                }
            }
            w.emitNoise(c.x, c.y, 45f, NoiseKind.KICK, w.player)
        }
        w.pathsChanged()
        w.shake = min(1f, w.shake + 0.6f)
        w.toast("Shipment destroyed")
    }

    // ------------------------------------------------------------------ the HVT

    private fun updateHvt(h: Actor, dt: Float) {
        if (!h.alive || hvtState != HvtState.AT_LARGE) return
        val p = w.player
        // A good look at him (him in your sights, not too far, in plain view) and you know it's him.
        if (!hvtIdentified) {
            val d = dist(h.x, h.y, p.x, p.y)
            val onHim = abs(angleDiff(p.facing, atan2(h.y - p.y, h.x - p.x))) < IDENTIFY_CONE
            if (h.seen > 0.6f && d < IDENTIFY_RANGE && onHim) {
                identifyTime += dt
                if (identifyTime >= IDENTIFY_TIME) identify()
            } else identifyTime = max(0f, identifyTime - dt)
        }
        // Tied up: he's yours, and comes with you.
        if (h.restrained) {
            hvtState = HvtState.CAPTURED
            if (!hvtIdentified) identify()
            h.brain = EscortBrain()
            w.toast("Broker in custody: bring him to the boat")
            w.markCheckpoint("BROKER IN CUSTODY")
            return
        }
        if (h.surrendered) return
        // At gunpoint, his guards gone or far off: he gives up.
        surrenderTimer -= dt
        if (surrenderTimer > 0f) return
        surrenderTimer = 0.5f
        val guarded = w.actors.any { it !== h && it.active && it.team == h.team && dist(it.x, it.y, h.x, h.y) < GUARDED_RANGE }
        if (guarded) return
        val threat = w.actors.filter { it.active && it.team == w.playerTeam }.firstOrNull { t ->
            val d = dist(t.x, t.y, h.x, h.y)
            d < SURRENDER_RANGE && abs(angleDiff(t.facing, atan2(h.y - t.y, h.x - t.x))) < rad(20f) && w.sightClear(t.x, t.y, h.x, h.y)
        } ?: return
        if (w.rnd.nextFloat() < 0.6f) w.surrender(h, threat)
    }

    private fun identify() {
        if (hvtIdentified) return
        hvtIdentified = true
        w.toast("That's the broker: take him alive")
    }

    /** Called as the HVT dies. */
    fun onHvtKilled(by: Actor?) {
        if (hvtState != HvtState.AT_LARGE && hvtState != HvtState.CAPTURED) return
        hvtState = HvtState.KILLED
        hvtIdentified = true
        if (by?.team == w.playerTeam) w.award(Merit.HVT_KILLED)
        w.toast("The broker's dead. Not what we wanted, but it'll do")
    }

    /** The HVT made it aboard his ship: gone. */
    fun onHvtEscaped() {
        val h = hvt ?: return
        if (hvtState != HvtState.AT_LARGE) return
        hvtState = HvtState.ESCAPED
        h.boarded = true
        w.award(Merit.HVT_ESCAPED)
        w.toast("The broker got aboard his ship: he's gone")
    }

    /** The hostage died: the mission's over. */
    fun onHostageKilled() {
        w.toast("The hostage is dead")
        w.fail()
    }

    // ------------------------------------------------------------------ the HUD

    /** The main objective line. */
    fun goal(): String? {
        val h = hostage
        return when {
            h != null && h.captive -> "FREE THE HOSTAGE · WAREHOUSE"
            charges.isNotEmpty() && !allPlanted -> "SET THE CHARGES · CRANE YARD ($chargesPlanted/${charges.size})"
            charges.isNotEmpty() && !detonated -> if (canDetonate) "DETONATE THE CHARGES" else "GET CLEAR OF THE CHARGES (${SAFE_DISTANCE.toInt()} m), THEN DETONATE"
            else -> null
        }
    }

    /** A second line: the HVT. */
    fun sideLine(): Pair<String, Int>? {
        if (hvt == null) return null
        return when (hvtState) {
            HvtState.AT_LARGE -> (if (hvtIdentified) "THE BROKER: TAKE HIM ALIVE" else "FIND THE BROKER · OFFICE OR SHIP") to 0x99FFFFFF.toInt()
            HvtState.CAPTURED -> "BROKER IN CUSTODY ✓" to 0xFF8FD18F.toInt()
            HvtState.KILLED -> "BROKER DEAD" to 0xFFE8C547.toInt()
            HvtState.ESCAPED -> "BROKER ESCAPED ✗" to 0xFFFF6A5A.toInt()
        }
    }

    /** Where the objective pointer points, while one of these jobs is the main one. */
    fun goalPoint(): Pair<Float, Float>? {
        val h = hostage
        if (h != null && h.captive) return h.x to h.y
        if (charges.isNotEmpty() && !allPlanted) return charges.filter { !it.planted }.minByOrNull { dist2(it.x, it.y, w.player.x, w.player.y) }!!.let { it.x to it.y }
        return null
    }

    // ------------------------------------------------------------------ checkpoints

    /** freed, HVT state, identified, charges set (bits), blown. */
    val state get() = listOf(if (hostageFreed) 1 else 0, hvtState.ordinal, if (hvtIdentified) 1 else 0,
        charges.foldIndexed(0) { i, acc, c -> if (c.planted) acc or (1 shl i) else acc }, if (detonated) 1 else 0)

    fun load(s: List<Int>) {
        if (s.size < 5) return
        hostage?.let { h -> if (s[0] == 1 && h.alive) { h.captive = false; h.brain = EscortBrain() } }
        hvtState = HvtState.values().getOrElse(s[1]) { HvtState.AT_LARGE }
        hvtIdentified = s[2] == 1
        for ((i, c) in charges.withIndex()) c.planted = s[3] and (1 shl i) != 0
        detonated = s[4] == 1
        for (c in charges) c.blown = detonated
        hvt?.let { h ->
            if (hvtState == HvtState.CAPTURED && h.alive) h.brain = EscortBrain()
            if (hvtState == HvtState.ESCAPED) h.boarded = true
        }
    }

    companion object {
        const val FREE_RANGE = 1.6f
        const val FREE_TIME = 2f
        const val PLANT_RANGE = 1.3f
        const val PLANT_TIME = 3f
        /** How far from every charge you must be to set them off. */
        const val SAFE_DISTANCE = 15f
        const val IDENTIFY_RANGE = 22f
        val IDENTIFY_CONE = rad(12f)
        const val IDENTIFY_TIME = 0.8f
        const val SURRENDER_RANGE = 7f
        /** A bodyguard this close keeps the HVT from giving up. */
        const val GUARDED_RANGE = 7f
    }
}

/**
 * Someone you're bringing out (the freed hostage, the captured HVT): stays close behind you, ducks
 * when you do or when there's shooting, waits where they are while you're down, and runs for the boat
 * or helicopter door once it's in.
 */
class EscortBrain : Brain() {
    private var holdX = Float.NaN
    private var holdY = Float.NaN

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        w.heli?.takeIf { it.phase == HeliPhase.BOARDING }?.let { h ->
            a.crouching = false
            a.sprinting = true
            navigate(w, a, h.doorX, h.doorY, 4.2f, dt)
            return
        }
        if (a.stunTimer > 0f) { stunnedWobble(w, a, dt); return }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        val p = w.player
        val underFire = a.timeSinceHit < 4f || w.underFire
        a.crouching = p.crouching || underFire
        if (!p.active) {
            // Wait, keeping low, until you're back up.
            a.crouching = true
            return
        }
        // A spot a little behind you.
        val bx = p.x - cos(p.facing) * FOLLOW
        val by = p.y - sin(p.facing) * FOLLOW
        val d = dist(a.x, a.y, p.x, p.y)
        if (d < FOLLOW + 0.4f && !holdX.isNaN()) {
            a.facing = turnTowards(a.facing, atan2(p.y - a.y, p.x - a.x), 3f * dt)
            return
        }
        val gx = if (w.map.walkable(floor(bx).toInt(), floor(by).toInt())) bx else p.x
        val gy = if (w.map.walkable(floor(bx).toInt(), floor(by).toInt())) by else p.y
        val speed = when {
            a.crouching -> 1.7f
            p.sprinting || d > 5f -> 4.3f
            else -> 3.0f
        }
        a.sprinting = speed > 4f
        if (navigate(w, a, gx, gy, speed, dt)) { holdX = gx; holdY = gy } else holdX = Float.NaN
    }

    companion object {
        /** How far behind you they keep. */
        const val FOLLOW = 1.4f
    }
}

/**
 * The HVT. He goes about his business between his office and the ship, with his bodyguards round
 * him. If it goes loud (shots near him, the alarm, his guards in a fight, or he's hurt) he bolts for
 * the ship, and if he gets aboard he's gone.
 */
class HvtBrain(private val homeX: Float, private val homeY: Float, private val shipX: Float, private val shipY: Float) : Brain() {
    private var fleeing = false
    private var toShip = true
    private var wait = 8f
    private var aboardTimer = 0f

    override val alerted get() = fleeing

    override fun update(w: World, a: Actor, dt: Float) {
        a.crouching = false
        a.sprinting = false
        if (a.stunTimer > 0f) { stunnedWobble(w, a, dt); return }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        if (!fleeing && (w.alarm || w.actors.any { it.alive && it.team == a.team && it.role == Role.RIFLEMAN &&
                (it.brain as? EnemyBrain)?.escort === a && it.brain?.alerted == true })) flee(w, a)
        if (fleeing) {
            a.sprinting = true
            if (navigate(w, a, shipX, shipY, 4.2f, dt)) {
                aboardTimer += dt
                if (aboardTimer > 1.5f) w.ops.onHvtEscaped()
            }
            return
        }
        if (wait > 0f) {
            wait -= dt
            return
        }
        val (gx, gy) = if (toShip) shipX to shipY else homeX to homeY
        if (navigate(w, a, gx, gy, 1.3f, dt)) {
            toShip = !toShip
            wait = if (toShip) HOME_WAIT else SHIP_WAIT
        }
    }

    private fun flee(w: World, a: Actor) {
        if (fleeing) return
        fleeing = true
        resetNav()
        a.emote(Emote.ALERT, w.time)
        w.say(a, VoiceLine.H_HIT, 1f, 0f)
        if (w.ops.hvtIdentified) w.toast("The broker's running for the ship: stop him!")
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        if (source?.team == a.team) return
        if (kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.FLASH) flee(w, a)
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) = flee(w, a)

    companion object {
        /** Seconds he spends in his office, and aboard, before going back the other way. */
        const val HOME_WAIT = 30f
        const val SHIP_WAIT = 20f
    }
}
