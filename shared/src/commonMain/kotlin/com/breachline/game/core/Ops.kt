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

/** What became of a mission's target. Saved by ordinal (checkpoints, Settings.outcomes): add new ones at the end only. */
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

    /** The squadmate keeping the hostage safe (null: she's with you), and the spot they're holding. */
    var hostageGuard: Actor? = null
        private set
    var guardX = 0f
        private set
    var guardY = 0f
        private set
    /** Her guard went down: she stays hidden where she is until you come for her. */
    var hostageWaiting = false

    val hasHostage get() = hostage != null
    val hostageFreed get() = hostage != null && !hostage.captive
    val chargesPlanted get() = charges.count { it.planted }
    val allPlanted get() = charges.isNotEmpty() && charges.all { it.planted }

    /** Who the HVT is, for messages ("the broker"), and in capitals for the HUD. */
    private val name get() = w.level.hvtName
    private val NAME get() = w.level.hvtName.removePrefix("the ").uppercase()

    /** Seconds left before the evidence is burnt (levels with [Level.burnTime], once the alarm's up). */
    var burnLeft = -1f
        private set

    /** Everything the boat or helicopter is waiting on is done. */
    fun readyToExfil(): Boolean {
        if (w.level.intelRequired && !w.intelTaken) return false
        if (w.level.hvtRequired && hvt != null && hvtState == HvtState.AT_LARGE) return false
        if (hostage != null && (hostage.captive || !hostage.alive)) return false
        if (w.level.chargesRequired && charges.isNotEmpty() && !detonated) return false
        if (w.convoy.active && !w.convoy.holdDone) return false
        if (w.silo.active && !w.silo.carrying) return false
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
        updateBurn(dt)
        hostageGuard?.let { g ->
            if (!g.active) {
                hostageGuard = null
                hostageWaiting = true
                w.toast(if (g.alive) "${g.callsign} is down: the hostage is on her own. Get to her" else "${g.callsign} is gone: get to the hostage")
            }
        }
        hostage?.let { h -> if (hostageWaiting && dist(h.x, h.y, p.x, p.y) < 4f) { hostageWaiting = false; w.toast("She's with you again") } }
    }

    /**
     * Hands the freed hostage to a squadmate (the medic if there is one, else whoever's nearest her),
     * who takes her somewhere safe nearby (out of sight of the guards round about, out of the light,
     * under a roof if there's one, tucked in against a wall) and holds there to protect her.
     */
    fun guardHostage(): Boolean {
        val h = hostage ?: return false
        if (!hostageFreed || !h.active) return false
        val g = w.squadmates().filter { it.active && it !== w.markedBy && it.dragging == null }
            .minByOrNull { dist(it.x, it.y, h.x, h.y) - (if (it.squadRole == SquadRole.MEDIC) 6f else 0f) }
        if (g == null) { w.toast("Nobody free to look after her"); return false }
        val (sx, sy) = safeSpot(h.x, h.y)
        hostageGuard = g
        guardX = sx; guardY = sy
        hostageWaiting = false
        (g.brain as? TeammateBrain)?.onOrder(w, g, Order.HOLD)
        g.brain?.let { it.dropCover(); it.resetNav() }
        w.player.emote(Emote.ORDER, w.time)
        w.player.emoteText = "GUARD HER"
        w.say(g, VoiceLine.ON_IT, 1f, 0f)
        w.toast("${g.callsign} is taking the hostage somewhere safe")
        return true
    }

    /** Her guard brings her back to you. */
    fun recallHostage() {
        val g = hostageGuard ?: return
        hostageGuard = null
        hostageWaiting = false
        w.player.emote(Emote.ORDER, w.time)
        w.player.emoteText = "BRING HER"
        w.say(g, VoiceLine.ROGER, 1f, 0f)
        w.toast("${g.callsign} is bringing the hostage back to you")
    }

    /** The best place within reach of (x, y) to keep someone hidden. */
    private fun safeSpot(x: Float, y: Float): Pair<Float, Float> {
        val m = w.map
        val known = w.actors.filter { it.alive && it.team != w.playerTeam && !it.surrendered && it.role != Role.HVT }
        var best = x to y
        var bestScore = Float.MAX_VALUE
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        for (ty in cy - SAFE_SEARCH..cy + SAFE_SEARCH) for (tx in cx - SAFE_SEARCH..cx + SAFE_SEARCH) {
            if (!m.inBounds(tx, ty) || !m.tile(tx, ty).isFloor || m.hazard[ty * m.w + tx]) continue
            val px = tx + 0.5f
            val py = ty + 0.5f
            val d = dist(px, py, x, y)
            if (d > SAFE_SEARCH) continue
            var score = d * 0.3f
            for (g in known) {
                val gd = dist(g.x, g.y, px, py)
                if (gd < 30f && w.sightClear(g.x, g.y, px, py)) score += 20f + (30f - gd)
            }
            if (w.roofs.at(px, py) >= 0) score -= 4f
            if (w.level.night && w.lights.lit(px, py)) score += 6f
            var walls = 0
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) if (m.blocks(tx + dx, ty + dy, Block.MOVE)) walls++
            score -= walls * 1.5f
            if (score >= bestScore) continue
            // Measured by the walk there, not as the crow flies: no long way round.
            val path = w.paths.find(cx, cy, tx, ty, 400) ?: continue
            if (path.size > SAFE_SEARCH * 2) continue
            score += (path.size - d) * 0.3f
            if (score < bestScore) { bestScore = score; best = px to py }
        }
        return best
    }

    /**
     * Once the alarm's raised, they start burning the evidence: get to it before the clock runs out,
     * or it's ashes and the mission's lost. Cut the radio first and the alarm never goes out.
     */
    private fun updateBurn(dt: Float) {
        if (w.level.burnTime <= 0f || w.intelTaken) { if (w.intelTaken) burnLeft = -1f; return }
        if (burnLeft < 0f) {
            if (!w.alarm) return
            burnLeft = w.level.burnTime
            w.toast("They're burning the evidence! ${w.level.burnTime.toInt()} s")
        }
        burnLeft -= dt
        if (burnLeft > 0f) return
        burnLeft = 0f
        val i = w.map.index(w.map.intelX, w.map.intelY)
        w.chem.spill(w.map.intelX, w.map.intelY, 1.5f, 0.9f)
        w.chem.ignite(i, 1f)
        w.toast("Too late: the evidence is ashes")
        w.fail()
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
        w.commandSays("detonate", whisper = false)
        for (c in charges) {
            c.blown = true
            w.blastActive = true
            w.chem.explode(c.x, c.y, 5f, 220f, w.player, fireRadius = 2.5f)
            w.blastActive = false
            // At the pass the charge is under the bridge: it comes down.
            if (w.convoy.active) { w.convoy.collapseBridge(c.x, c.y); continue }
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
        if (!w.convoy.active) w.toast("Shipment destroyed")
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
            w.toast("${name.replaceFirstChar { it.uppercase() }} in custody: bring him out with you")
            w.markCheckpoint("$NAME IN CUSTODY")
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
        w.toast("That's $name: take him alive")
    }

    /** Called as the HVT dies. */
    fun onHvtKilled(by: Actor?) {
        if (hvtState != HvtState.AT_LARGE && hvtState != HvtState.CAPTURED) return
        hvtState = HvtState.KILLED
        hvtIdentified = true
        if (by?.team == w.playerTeam) w.award(Merit.HVT_KILLED)
        w.toast("${name.replaceFirstChar { it.uppercase() }}'s dead. Not what we wanted, but it'll do")
    }

    /** The HVT made it aboard his ship: gone. */
    fun onHvtEscaped() {
        val h = hvt ?: return
        if (hvtState != HvtState.AT_LARGE) return
        hvtState = HvtState.ESCAPED
        h.boarded = true
        w.award(Merit.HVT_ESCAPED)
        w.toast("${name.replaceFirstChar { it.uppercase() }} got away")
        if (w.level.hvtEscapeFails) w.fail()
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
        w.convoy.goal()?.let { return it }
        return when {
            burnLeft > 0f -> "THEY'RE BURNING IT! GET TO THE SAFE · ${kotlin.math.ceil(burnLeft).toInt()} s"
            h != null && h.captive -> "FREE THE HOSTAGE · WAREHOUSE"
            w.level.chargesRequired && charges.isNotEmpty() && !allPlanted -> "SET THE CHARGES · CRANE YARD ($chargesPlanted/${charges.size})"
            w.level.chargesRequired && charges.isNotEmpty() && !detonated -> if (canDetonate) "DETONATE THE CHARGES" else "GET CLEAR OF THE CHARGES (${SAFE_DISTANCE.toInt()} m), THEN DETONATE"
            w.level.trekRoute.isNotEmpty() && hvt != null && hvtState == HvtState.AT_LARGE -> {
                val b = hvt?.brain as? HvtBrain
                val e = b?.engine ?: -1f
                if (e >= 0f) "STOP HIM · THE SNOWMOBILE'S STARTING · ${kotlin.math.ceil(e).toInt()} s"
                else "CATCH THE $NAME · ${b?.remaining(hvt!!)?.toInt() ?: 0} m FROM THE BORDER"
            }
            w.level.hvtRequired && hvt != null && hvtState == HvtState.AT_LARGE -> "TAKE THE $NAME · ${w.level.hvtWhere}"
            else -> null
        }
    }

    /** A second line: the HVT. */
    fun sideLine(): Pair<String, Int>? {
        if (hvt == null) return null
        return when (hvtState) {
            HvtState.AT_LARGE -> if (w.level.hvtRequired) null else (if (hvtIdentified) "THE $NAME: TAKE HIM ALIVE" else "FIND THE $NAME · ${w.level.hvtWhere}") to 0x99FFFFFF.toInt()
            HvtState.CAPTURED -> "$NAME IN CUSTODY ✓" to 0xFF8FD18F.toInt()
            HvtState.KILLED -> "$NAME DEAD" to 0xFFE8C547.toInt()
            HvtState.ESCAPED -> "$NAME ESCAPED ✗" to 0xFFFF6A5A.toInt()
        }
    }

    /** Where the objective pointer points, while one of these jobs is the main one. */
    fun goalPoint(): Pair<Float, Float>? {
        val h = hostage
        w.convoy.goalPoint()?.let { return it }
        if (h != null && h.captive) return h.x to h.y
        if (w.level.chargesRequired && charges.isNotEmpty() && !allPlanted) return charges.filter { !it.planted }.minByOrNull { dist2(it.x, it.y, w.player.x, w.player.y) }!!.let { it.x to it.y }
        return null
    }

    // ------------------------------------------------------------------ checkpoints

    /** freed, HVT state, identified, charges set (bits), blown. */
    val state get() = listOf(if (hostageFreed) 1 else 0, hvtState.ordinal, if (hvtIdentified) 1 else 0,
        charges.foldIndexed(0) { i, acc, c -> if (c.planted) acc or (1 shl i) else acc }, if (detonated) 1 else 0,
        // On the run: how far along his route he'd got.
        (hvt?.brain as? HvtBrain)?.leg ?: 0)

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
            if (s.size > 5) (h.brain as? HvtBrain)?.restore(s[5], -1f)
        }
    }

    companion object {
        const val FREE_RANGE = 1.6f
        /** How far (tiles) to look for somewhere safe to keep the hostage. */
        const val SAFE_SEARCH = 12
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
        val g = if (a.role == Role.HOSTAGE) w.ops.hostageGuard else null
        val p = g ?: w.player
        val underFire = a.timeSinceHit < 4f || w.underFire
        a.crouching = p.crouching || underFire || g != null
        // Her guard's down: stay hidden until you come.
        if (a.role == Role.HOSTAGE && w.ops.hostageWaiting) { a.crouching = true; return }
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
class HvtBrain(private val homeX: Float, private val homeY: Float, private val shipX: Float, private val shipY: Float,
    private val roams: Boolean = true,
    /** On the run: the points he walks through to get away (see [Level.trekRoute]). */
    private val trek: List<Pair<Float, Float>> = emptyList(),
    private val trekSpeed: Float = 1.05f,
    private val trekRest: Float = 7f,
    private val trekEngine: Float = 25f) : Brain() {
    private var fleeing = false
    /** On the run: the point he's making for, how long he rests there, and the getaway's countdown (-1: not yet). */
    var leg = 0
        private set
    private var rest = 0f
    var engine = -1f
        private set

    /** How far he still has to go, along his route, to get away (0 once he's there). */
    fun remaining(a: Actor): Float {
        if (trek.isEmpty() || leg >= trek.size) return 0f
        var d = dist(a.x, a.y, trek[leg].first, trek[leg].second)
        for (i in leg until trek.size - 1) d += dist(trek[i].first, trek[i].second, trek[i + 1].first, trek[i + 1].second)
        return d
    }

    /** The point he's making for, the one he came from: where the trail leads. */
    fun state(): Triple<Int, Float, Float> = Triple(leg, rest, engine)
    fun restore(leg: Int, engine: Float) { this.leg = leg.coerceIn(0, trek.size); this.engine = engine }
    /** Is there a getaway at all? (No escape point on the map: he only has his post.) */
    private val canEscape = trek.isNotEmpty() || shipX != homeX || shipY != homeY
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
        // On the run, far ahead of his rearguard, he only bolts for trouble close by (his guards onto you
        // within earshot), not for an alarm a ridge away.
        val alarmed = if (trek.isEmpty()) w.alarm
            else w.alarm && w.actors.any { it.alive && it.team == a.team && it.brain?.alerted == true && dist(it.x, it.y, a.x, a.y) < TREK_HEARING }
        if (!fleeing && (alarmed || w.actors.any { it.alive && it.team == a.team && it.role == Role.RIFLEMAN &&
                (it.brain as? EnemyBrain)?.escort === a && it.brain?.alerted == true })) flee(w, a)
        if (trek.isNotEmpty()) { onTheRun(w, a, dt); return }
        if (fleeing && !canEscape) {
            // Nowhere to run (no getaway on this map, like the director at the bottom of the silo): he
            // holds out at his post, down behind his desk, watching the way you'll come.
            a.crouching = true
            val p = w.player
            a.facing = turnTowards(a.facing, atan2(p.y - a.y, p.x - a.x), 2f * dt)
            return
        }
        if (fleeing) {
            a.sprinting = true
            if (navigate(w, a, shipX, shipY, 4.2f, dt)) {
                aboardTimer += dt
                if (aboardTimer > 1.5f) w.ops.onHvtEscaped()
            }
            return
        }
        if (wait > 0f || !roams) {
            wait -= dt
            return
        }
        val (gx, gy) = if (toShip) shipX to shipY else homeX to homeY
        if (navigate(w, a, gx, gy, 1.3f, dt)) {
            toShip = !toShip
            wait = if (toShip) HOME_WAIT else SHIP_WAIT
        }
    }

    /** Walking his route to the getaway, resting now and then; running it once it's gone loud. */
    private fun onTheRun(w: World, a: Actor, dt: Float) {
        if (engine >= 0f) {
            // At the snowmobile, getting it going: it coughs and turns over, loud.
            a.facing = turnTowards(a.facing, atan2(shipY - a.y, shipX - a.x), 4f * dt)
            val before = engine
            engine -= dt
            if ((before * 2f).toInt() != (engine * 2f).toInt()) w.emitNoise(a.x, a.y, 18f, NoiseKind.STEP, a)
            if (engine <= 0f) w.ops.onHvtEscaped()
            return
        }
        if (!fleeing && rest > 0f) {
            // A rest: a look back down the trail.
            rest -= dt
            val back = trek.getOrNull(leg - 2) ?: (homeX to homeY)
            a.facing = turnTowards(a.facing, atan2(back.second - a.y, back.first - a.x), 1.5f * dt)
            return
        }
        a.sprinting = fleeing
        val (gx, gy) = trek[leg.coerceAtMost(trek.size - 1)]
        if (navigate(w, a, gx, gy, if (fleeing) 3.6f else trekSpeed, dt)) {
            if (leg >= trek.size - 1) {
                engine = if (fleeing) trekEngine * 0.5f else trekEngine
                leg = trek.size
                w.toast("He's at the snowmobile, starting it: stop him!")
            } else {
                leg++
                if (!fleeing) rest = trekRest
            }
        }
    }

    private fun flee(w: World, a: Actor) {
        if (fleeing) return
        fleeing = true
        resetNav()
        a.emote(Emote.ALERT, w.time)
        w.say(a, VoiceLine.H_HIT, 1f, 0f)
        if (w.ops.hvtIdentified) w.toast("${w.level.hvtName.replaceFirstChar { it.uppercase() }}'s making a run for it: stop him!")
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
        /** On the run: how close his people must be, onto you, for him to bolt. */
        const val TREK_HEARING = 30f
    }
}
