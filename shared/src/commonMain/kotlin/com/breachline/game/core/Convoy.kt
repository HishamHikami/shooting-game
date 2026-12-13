package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class TruckKind { LEAD, ARMOURED, REAR }

/** One of the convoy's trucks: how far along the road it is, and what's left of it. */
class Truck(val kind: TruckKind, var s: Float) {
    val maxHp = if (kind == TruckKind.ARMOURED) 1600f else 420f
    var hp = maxHp
    var x = 0f
    var y = 0f
    var heading = 0f
    val destroyed get() = hp <= 0f
    /** Who rides in it, out of sight until they get out. */
    val crew = ArrayList<Actor>()
    /** How much of a bullet's damage gets through: the armoured truck shrugs rounds off. */
    val bulletMul get() = if (kind == TruckKind.ARMOURED) 0.04f else 0.5f
}

/** A spot on the road to lay a mine. */
class MineSite(val x: Float, val y: Float) {
    var progress = 0f
    var planted = false
    var blown = false
}

/**
 * The convoy (Whiteout): a lead truck, the armoured truck with the cargo, and a rear truck, driving the
 * road on a timer (sooner if the alarm goes, which it can't once the relay radio's cut). Stop it: a
 * mine under the lead truck, the bridge blown in front of it, the avalanche brought down on the road,
 * or enough rounds into the lead truck's engine.
 * Once it stops, everyone gets out and fights. Cut into the armoured truck's back doors for the cargo,
 * then hold out until the helicopter's at the lake, with reinforcements coming up the road in waves.
 * If it gets through the pass, or the armoured truck's destroyed before you've got the cargo, it's lost.
 */
class Convoy(private val w: World, crews: List<List<Actor>>, private val qrf: List<Actor>) {
    private val path = w.level.convoyPath.map { (x, y) -> x + 0.5f to y + 0.5f }
    private val cum = FloatArray(path.size).also { c -> for (i in 1 until path.size) c[i] = c[i - 1] + dist(path[i - 1].first, path[i - 1].second, path[i].first, path[i].second) }
    val length get() = cum.lastOrNull() ?: 0f
    val active = path.size >= 2

    val trucks = listOf(TruckKind.LEAD, TruckKind.ARMOURED, TruckKind.REAR).mapIndexed { i, k -> Truck(k, -6f - i * GAP) }
    val mines = w.map.mineSites.map { (x, y) -> MineSite(x, y) }

    /** Seconds until it sets off (counts down; -1 once it has). */
    var startIn = w.level.convoyTime
        private set
    val started get() = startIn < 0f
    var stopped = false
        private set
    private var stillFor = 0f
    private var dismountIn = -1f
    var dismounted = false
        private set
    var through = false
        private set
    var avalancheDone = false
        private set

    /** The cargo: cutting into the armoured truck's back doors, then it's yours. */
    var cargoProgress = 0f
        private set
    var cargoSecured = false
        private set
    /** Holding out for the helicopter: seconds left (-1 before it starts), and reinforcement waves sent. */
    var holdLeft = -1f
        private set
    var wavesSent = 0
        private set

    val armoured get() = trucks[1]
    val holdDone get() = cargoSecured && holdLeft == 0f

    init {
        for ((t, c) in trucks.zip(crews)) t.crew.addAll(c)
        place()
    }

    /** Where along the road [s] is, and which way it runs there (before the start: back along the first leg). */
    fun at(s: Float): Triple<Float, Float, Float> {
        if (!active) return Triple(0f, 0f, 0f)
        var i = 0
        while (i < cum.size - 2 && s > cum[i + 1]) i++
        val (ax, ay) = path[i]
        val (bx, by) = path[i + 1]
        val len = max(cum[i + 1] - cum[i], 1e-3f)
        val k = (s - cum[i]) / len
        return Triple(ax + (bx - ax) * k, ay + (by - ay) * k, atan2(by - ay, bx - ax))
    }

    private fun place() {
        for (t in trucks) {
            val (x, y, h) = at(t.s)
            t.x = x; t.y = y; t.heading = h
        }
    }

    /** Is the truck on the map (not still out beyond the edge, or gone through)? */
    fun onMap(t: Truck) = t.s >= -1f && t.s <= length + 1f

    fun update(dt: Float) {
        if (!active || w.phase != Phase.PLAYING) return
        updateMines(dt)
        if (!started) {
            // The alarm hurries them up, and you're told, so you can still get to the road in time.
            if (w.alarm && startIn > ALARM_START) {
                startIn = ALARM_START
                w.toast("They've warned the convoy: it moves in ${ALARM_START.toInt()} s")
            }
            startIn -= dt
            if (startIn <= 0f) {
                startIn = -1f
                w.toast("The convoy's moving!")
            }
        } else if (!stopped) drive(dt)
        if (dismountIn > 0f) {
            dismountIn -= dt
            if (dismountIn <= 0f) dismount()
        }
        if (!cargoSecured && armoured.destroyed) {
            w.toast("The armoured truck's gone, and the trigger with it")
            w.fail()
            return
        }
        updateCargo(dt)
        updateHold(dt)
        // A shot-up engine smokes; a wreck smoulders.
        for (t in trucks) if (onMap(t) && t.hp < t.maxHp * 0.5f && w.rnd.nextFloat() < dt * 6f) {
            w.particles.add(Particle(t.x + cos(t.heading) * 1.5f, t.y + sin(t.heading) * 1.5f, 0f, -0.5f, 1.4f, PKind.SMOKE, 0.35f))
        }
    }

    private fun drive(dt: Float) {
        val lead = trucks[0]
        val before = lead.s
        for ((i, t) in trucks.withIndex()) {
            if (t.destroyed) continue
            var next = t.s + SPEED * dt
            if (i > 0) next = min(next, trucks[i - 1].s - GAP)
            // Something across the road ahead (a drift, the gorge, a wreck): it can't go on.
            val (px, py, _) = at(next + NOSE)
            if (t.s >= 0f && next + NOSE < length && w.map.blocks(floor(px).toInt(), floor(py).toInt(), Block.MOVE)) next = t.s
            t.s = max(t.s, next)
        }
        place()
        if (lead.s >= length) {
            through = true
            w.toast("The convoy got through the pass")
            w.fail()
            return
        }
        // Stopped: the lead truck's dead, or it hasn't moved for a moment.
        stillFor = if (lead.destroyed || lead.s - before < 0.01f) stillFor + dt else 0f
        if (stillFor > 0.6f && lead.s > 0f) stop()
    }

    /** Once they've stopped for good, the trucks stand on the road like anything else: routes go round them. */
    private fun markSolid() {
        val m = w.map
        for (t in trucks) {
            if (!onMap(t)) continue
            for (k in -1..1) {
                val cx = t.x + cos(t.heading) * k * 1.4f
                val cy = t.y + sin(t.heading) * k * 1.4f
                for (ty in floor(cy - 1.5f).toInt()..floor(cy + 1.5f).toInt()) for (tx in floor(cx - 1.5f).toInt()..floor(cx + 1.5f).toInt()) {
                    if (m.inBounds(tx, ty) && dist(tx + 0.5f, ty + 0.5f, cx, cy) < 1.0f) m.solid[ty * m.w + tx] = true
                }
            }
        }
        w.pathsChanged()
    }

    private fun stop() {
        if (stopped) return
        stopped = true
        w.award(Merit.CONVOY_STOPPED)
        w.toast("Convoy stopped! Get to the armoured truck")
        w.emitNoise(trucks[0].x, trucks[0].y, 30f, NoiseKind.SHOUT, null)
        dismountIn = DISMOUNT_TIME
    }

    /** Everyone out: they come out fighting, towards where you were last seen. */
    private fun dismount() {
        if (dismounted) return
        dismounted = true
        markSolid()
        for (t in trucks) {
            for ((k, a) in t.crew.withIndex()) {
                if (!a.alive) continue
                if (t.destroyed) { a.alive = false; continue }
                // Out of the sides of the truck.
                val side = if (k % 2 == 0) 1f else -1f
                a.x = t.x + cos(t.heading + side * PI_F / 2f) * 1.6f + cos(t.heading) * (k - 1) * 0.8f
                a.y = t.y + sin(t.heading + side * PI_F / 2f) * 1.6f + sin(t.heading) * (k - 1) * 0.8f
                a.boarded = false
                a.facing = t.heading + side * PI_F / 2f
                w.pushOut(a)
                (a.brain as? EnemyBrain)?.onAlarm(w, a, w.player.x, w.player.y, respond = true)
            }
        }
    }

    // ------------------------------------------------------------------ mines

    private fun updateMines(dt: Float) {
        val p = w.player
        for (m in mines) {
            if (m.blown) continue
            if (!m.planted) {
                if (p.active && dist(m.x, m.y, p.x, p.y) < Ops.PLANT_RANGE) {
                    m.progress = min(1f, m.progress + dt / MINE_TIME)
                    if (m.progress >= 1f) {
                        m.planted = true
                        w.award(Merit.MINE)
                        w.sound(SoundId.PIN, m.x, m.y, 0.8f)
                        w.toast("Mine laid")
                    }
                } else m.progress = max(0f, m.progress - dt * 0.5f)
                continue
            }
            // A truck drives over it.
            val t = trucks.firstOrNull { onMap(it) && !it.destroyed && dist(it.x, it.y, m.x, m.y) < MINE_REACH } ?: continue
            m.blown = true
            w.blastActive = true
            w.chem.explode(m.x, m.y, 4f, 260f, p)
            w.blastActive = false
            hit(t, MINE_DAMAGE)
        }
    }

    // ------------------------------------------------------------------ damage

    private fun hit(t: Truck, dmg: Float) {
        if (t.destroyed) return
        t.hp -= dmg
        if (!t.destroyed) return
        // A wreck, burning. Anyone still inside doesn't get out.
        w.sound(SoundId.EXPLOSION, t.x, t.y)
        w.chem.igniteAt(t.x, t.y, 0.9f)
        repeat(12) {
            val a = w.rnd.nextFloat() * TAU
            val s = 2f + w.rnd.nextFloat() * 4f
            w.particles.add(Particle(t.x, t.y, cos(a) * s, sin(a) * s, 0.5f, PKind.FIRE, 0.4f))
        }
        if (!dismounted) for (a in t.crew) a.alive = false
        if (t.kind == TruckKind.LEAD && started && !stopped) stop()
    }

    /** A blast at (x, y): trucks nearby take it, and one on the avalanche shelf brings the snow down. */
    fun blast(x: Float, y: Float, radius: Float, damage: Float) {
        if (!active) return
        for (t in trucks) {
            if (!onMap(t)) continue
            val d = dist(t.x, t.y, x, y)
            if (d > radius + TRUCK_HALF) continue
            val k = 1f - (d / (radius + TRUCK_HALF)).coerceIn(0f, 1f)
            hit(t, damage * k * (if (t.kind == TruckKind.ARMOURED) 0.7f else 1.6f))
        }
        if (!avalancheDone && w.map.avalancheX >= 0f && dist(x, y, w.map.avalancheX, w.map.avalancheY) < AVALANCHE_TRIGGER) avalanche()
    }

    /** A round into a truck. */
    fun shot(t: Truck, dmg: Float) {
        hit(t, dmg * t.bulletMul)
    }

    /** How far along a shot from (ox, oy) in direction (dx, dy) it meets a truck (and which), or null. */
    fun rayHit(ox: Float, oy: Float, dx: Float, dy: Float, maxT: Float): Pair<Truck, Float>? {
        if (!active) return null
        var best: Pair<Truck, Float>? = null
        for (t in trucks) {
            if (!onMap(t)) continue
            for (k in -1..1) {
                val cx = t.x + cos(t.heading) * k * 1.4f
                val cy = t.y + sin(t.heading) * k * 1.4f
                val fx = cx - ox
                val fy = cy - oy
                val along = fx * dx + fy * dy
                if (along < 0f) continue
                val perp2 = fx * fx + fy * fy - along * along
                if (perp2 > TRUCK_R * TRUCK_R) continue
                val hitT = max(0f, along - kotlin.math.sqrt(TRUCK_R * TRUCK_R - perp2))
                if (hitT < maxT && (best == null || hitT < best.second)) best = t to hitT
            }
        }
        return best
    }

    /** Keeps [a] out of the trucks: each is three overlapping circles along its length. */
    fun pushOut(a: Actor) {
        if (!active) return
        for (t in trucks) {
            if (!onMap(t)) continue
            for (k in -1..1) {
                val cx = t.x + cos(t.heading) * k * 1.4f
                val cy = t.y + sin(t.heading) * k * 1.4f
                val dx = a.x - cx
                val dy = a.y - cy
                val d = hypot(dx, dy)
                val minD = TRUCK_R + a.radius
                if (d >= minD || d < 1e-4f) continue
                a.x = cx + dx / d * minD
                a.y = cy + dy / d * minD
            }
        }
    }

    /**
     * The avalanche: the snow on the shelf comes down across the road. Whatever's under it is buried
     * (a truck there is wrecked), and the road is blocked by the drift.
     */
    fun avalanche() {
        if (avalancheDone || w.map.avalancheTiles.isEmpty()) return
        avalancheDone = true
        val m = w.map
        var x0 = m.w; var y0 = m.h; var x1 = -1; var y1 = -1
        for (i in m.avalancheTiles) { val x = i % m.w; val y = i / m.w; x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
        for (y in y0..y1) for (x in x0..x1) {
            if (m.tile(x, y).blocksMove && m.tile(x, y) != Tile.HEDGE) continue
            // Not every tile: a ragged bank, but always right across the road.
            if (w.rnd.nextFloat() < 0.8f || m.tile(x, y) == Tile.ASPHALT) m.setTile(x, y, Tile.DRIFT)
        }
        w.pathsChanged()
        for (a in w.actors) {
            if (!a.alive || a.boarded) continue
            if (a.x >= x0 && a.x < x1 + 1 && a.y >= y0 && a.y < y1 + 1) w.applyDamage(a, 999f, null, 0f, 1f)
        }
        var hitAny = false
        for (t in trucks) if (onMap(t) && t.x >= x0 - 1 && t.x < x1 + 2 && t.y >= y0 - 1 && t.y < y1 + 2) { hit(t, 99999f); hitAny = true }
        if (started && !stopped) w.award(Merit.AVALANCHE)
        else if (hitAny) w.award(Merit.AVALANCHE)
        w.shake = min(1f, w.shake + 0.8f)
        w.sound(SoundId.EXPLOSION, (x0 + x1) / 2f, (y0 + y1) / 2f)
        w.emitNoise((x0 + x1) / 2f, (y0 + y1) / 2f, 40f, NoiseKind.KICK, null)
        repeat(60) {
            val px = x0 + w.rnd.nextFloat() * (x1 - x0 + 1)
            val py = y0 + w.rnd.nextFloat() * (y1 - y0 + 1)
            w.particles.add(Particle(px, py, (w.rnd.nextFloat() - 0.5f) * 3f, 2f + w.rnd.nextFloat() * 3f, 1.5f, PKind.SMOKE, 0.8f))
        }
        w.toast("Avalanche!")
    }

    /** The bridge charge went off at (x, y): the deck over the gorge falls in, and whatever's on it. */
    fun collapseBridge(x: Float, y: Float) {
        val m = w.map
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        val gone = ArrayList<Int>()
        for (ty in cy - BRIDGE_REACH..cy + BRIDGE_REACH) for (tx in cx - BRIDGE_REACH..cx + BRIDGE_REACH) {
            if (m.tile(tx, ty) != Tile.DECK) continue
            // Deck over the drop: next to the gorge on either side along its length.
            if ((tx - BRIDGE_REACH..tx + BRIDGE_REACH).none { m.tile(it, ty) == Tile.CHASM } &&
                (ty - 2..ty + 2).none { m.tile(tx, it) == Tile.CHASM }) continue
            gone.add(ty * m.w + tx)
        }
        if (gone.isEmpty()) return
        for (i in gone) m.setTile(i % m.w, i / m.w, Tile.CHASM)
        w.pathsChanged()
        for (a in w.actors) if (a.alive && !a.boarded && m.tile(floor(a.x).toInt(), floor(a.y).toInt()) == Tile.CHASM) w.applyDamage(a, 999f, null, 0f, 1f)
        for (t in trucks) if (onMap(t) && m.tile(floor(t.x).toInt(), floor(t.y).toInt()) == Tile.CHASM) hit(t, 99999f)
        w.toast("The bridge is down. To cross the gorge on foot, use a footbridge, far north or far south")
    }

    // ------------------------------------------------------------------ the cargo and the hold

    /** Where to stand to cut into the armoured truck: its back doors. */
    val doorX get() = armoured.x - cos(armoured.heading) * 2.7f
    val doorY get() = armoured.y - sin(armoured.heading) * 2.7f

    private fun updateCargo(dt: Float) {
        if (cargoSecured || !stopped || armoured.destroyed) return
        val p = w.player
        if (p.active && dist(p.x, p.y, doorX, doorY) < CUT_RANGE) {
            if (cargoProgress == 0f) w.toast("Cutting the doors… stay with it")
            cargoProgress = min(1f, cargoProgress + dt / CUT_TIME)
            if (cargoProgress >= 1f) {
                cargoSecured = true
                w.award(Merit.TRIGGER)
                w.sound(SoundId.PICKUP, p.x, p.y)
                w.toast("Trigger secured! Hold out: the helicopter's on its way")
                holdLeft = w.level.holdTime
                w.markCheckpoint("TRIGGER SECURED")
            }
        } else cargoProgress = max(0f, cargoProgress - dt * 0.3f)
    }

    /** With the radio on the ridge cut, they can't call in as many, or as soon. */
    private val relayCut get() = w.map.radioX >= 0f && !w.radioUp

    private fun waveTimes() = if (relayCut) floatArrayOf(30f, 70f) else floatArrayOf(8f, 40f, 70f)

    private fun updateHold(dt: Float) {
        if (holdLeft < 0f || holdLeft == 0f) return
        holdLeft = max(0f, holdLeft - dt)
        val elapsed = w.level.holdTime - holdLeft
        val times = waveTimes()
        if (wavesSent < times.size && elapsed >= times[wavesSent]) sendWave()
        if (holdLeft == 0f) {
            w.award(Merit.HELD)
            w.toast("The helicopter's at the lake: get there!")
        }
    }

    /** Reinforcements up the road: from one end, then the other. */
    private fun sendWave() {
        val n = if (relayCut) WAVE_SIZE - 1 else WAVE_SIZE
        val spawns = w.map.qrfSpawns.ifEmpty { listOf(path.first()) }
        val (sx, sy) = spawns[wavesSent % spawns.size]
        val group = qrf.filter { it.alive && it.boarded }.take(n)
        for ((k, a) in group.withIndex()) {
            a.x = sx + (k % 2) * 1.2f - 0.6f
            a.y = sy + (k / 2) * 1.2f
            a.boarded = false
            w.pushOut(a)
            (a.brain as? EnemyBrain)?.onAlarm(w, a, w.player.x, w.player.y, respond = true)
        }
        wavesSent++
        if (group.isNotEmpty()) w.toast("Reinforcements coming up the road!")
    }

    // ------------------------------------------------------------------ HUD

    fun goal(): String? {
        if (!active) return null
        return when {
            !started -> "SET THE AMBUSH · CONVOY IN ${mmss(startIn.toInt())}"
            !stopped -> "STOP THE CONVOY!"
            !cargoSecured -> "CUT INTO THE ARMOURED TRUCK"
            holdLeft > 0f -> "HOLD OUT · HELICOPTER IN ${kotlin.math.ceil(holdLeft).toInt()} s"
            else -> null
        }
    }

    fun goalPoint(): Pair<Float, Float>? {
        if (!active) return null
        return when {
            !started -> mines.filter { !it.planted }.minByOrNull { dist2(it.x, it.y, w.player.x, w.player.y) }?.let { it.x to it.y }
            !stopped -> armoured.x to armoured.y
            !cargoSecured -> doorX to doorY
            else -> null
        }
    }

    // ------------------------------------------------------------------ checkpoints

    val state: List<Float>
        get() = listOf(startIn, if (stopped) 1f else 0f, if (dismounted) 1f else 0f, if (avalancheDone) 1f else 0f,
            cargoProgress, if (cargoSecured) 1f else 0f, holdLeft, wavesSent.toFloat()) +
            trucks.flatMap { listOf(it.s, it.hp) } +
            mines.map { (if (it.planted) 1f else 0f) + (if (it.blown) 2f else 0f) }

    fun load(s: List<Float>) {
        if (s.size < 8 + trucks.size * 2) return
        startIn = s[0]; stopped = s[1] > 0f; dismounted = s[2] > 0f; avalancheDone = s[3] > 0f
        cargoProgress = s[4]; cargoSecured = s[5] > 0f; holdLeft = s[6]; wavesSent = s[7].toInt()
        for ((i, t) in trucks.withIndex()) { t.s = s[8 + i * 2]; t.hp = s[9 + i * 2] }
        for ((i, m) in mines.withIndex()) s.getOrNull(8 + trucks.size * 2 + i)?.let { m.planted = it.toInt() and 1 != 0; m.blown = it.toInt() and 2 != 0 }
        place()
        if (dismounted) markSolid()
        // Whoever's out of the trucks is back in the fight where they stood.
        for (a in trucks.flatMap { it.crew } + qrf) if (a.alive && !a.boarded && a.role != Role.HVT) a.brain = EnemyBrain(a.x, a.y, false)
    }

    companion object {
        const val SPEED = 5f
        /** Road between one truck and the next. */
        const val GAP = 7.5f
        /** How far ahead of a truck's middle the road must be clear. */
        const val NOSE = 2.8f
        /**
         * Seconds from the alarm until it sets off (if it hasn't already). Long enough to get from the
         * relay down to the shelf or a mine spot: at 20 s an early alarm all but lost the mission.
         */
        const val ALARM_START = 45f
        const val DISMOUNT_TIME = 1.2f
        const val TRUCK_R = 1.0f
        const val TRUCK_HALF = 2.2f
        const val MINE_TIME = 3f
        const val MINE_REACH = 1.6f
        const val MINE_DAMAGE = 900f
        const val AVALANCHE_TRIGGER = 4f
        const val BRIDGE_REACH = 9
        const val CUT_RANGE = 1.4f
        const val CUT_TIME = 5f
        const val WAVE_SIZE = 4
    }
}
