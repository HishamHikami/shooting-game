package com.breachline.game.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A page of the disarm code: [half] 0 gives panels 1-2 of the order, 1 gives 3-4. */
class CodeDoc(val x: Float, val y: Float, val half: Int) {
    var taken = false
}

/** A truck in the motor pool: stand at it a moment to disable it. */
class PoolTruck(val x: Float, val y: Float) {
    var disabled = false
    var progress = 0f
}

enum class SiloState { IDLE, ARMING, SAFE }

/**
 * The warhead at the bottom of Site 9 (levels with [Level.warhead]).
 *
 * Step into the hangar and the director starts the arming countdown. Four access panels on the
 * warhead have to be opened in the right order (a few seconds' work each): the security chief's papers
 * give the first half of the order and the lead scientist (his notes, or the man himself, taken alive)
 * the second; open a wrong one and the clock jumps. Disarmed, you carry its core out (sidearm only, no
 * sprinting), the hangar fills with gas from the warhead outwards, the facility locks down, and the
 * ladder up the silo shaft is the way out. On the surface the reinforcements come up the road unless
 * the trucks were disabled; with the radar down, the helicopter can land right at the silo hatch.
 */
class Silo(private val w: World) {
    private val level = w.level
    val active = level.warhead != null
    val wx = (level.warhead?.first ?: 0) + 0.5f
    val wy = (level.warhead?.second ?: 0) + 0.5f

    var state = SiloState.IDLE
        private set
    /** Seconds left on the arming clock. */
    var countdown = ARM_TIME
        private set
    /** The four panels round the warhead (north, east, south, west) and the order they must be opened in. */
    val panels: List<Pair<Float, Float>> = listOf(wx to wy - PANEL_OFF, wx + PANEL_OFF to wy, wx to wy + PANEL_OFF, wx - PANEL_OFF to wy)
    val order: List<Int> = (0..3).shuffled(kotlin.random.Random(w.seed xor 0x5115L))
    val opened = BooleanArray(4)
    val progress = FloatArray(4)
    /** How many of the order you've got right so far. */
    val done get() = opened.count { it }
    var wrong = 0
        private set
    /** Which halves of the code you know. */
    val known = BooleanArray(2)
    val docs = level.codeDocs.map { (x, y, h) -> CodeDoc(x + 0.5f, y + 0.5f, h) }
    val trucks = level.trucks.map { (x, y) -> PoolTruck(x + 0.5f, y + 0.5f) }
    /** You've got the core (the warhead's safe). */
    val carrying get() = state == SiloState.SAFE
    private var qrfSent = false

    /** The purge: which tiles the gas has reached, and the edge it spreads from. */
    val gas = BooleanArray(w.map.w * w.map.h)
    private var front = ArrayList<Int>()
    private var gasTimer = 0f
    private var coughAt = -9f

    private var lastX = 0f
    private var lastY = 0f

    /** The radar's power is out: the helicopter can come in to the silo hatch. */
    val radarDown get() = level.radarBox?.let { (x, y) -> w.power.boxes.minByOrNull { dist2(it.x, it.y, x + 0.5f, y + 0.5f) }?.live == false } ?: false
    val trucksOut get() = trucks.count { it.disabled }

    /** Panel [i]'s place in the order (1-4), if the pages you hold say. */
    fun knownPlace(i: Int): Int? {
        val k = order.indexOf(i)
        return if (known[k / 2]) k + 1 else null
    }

    fun update(dt: Float) {
        if (!active || w.phase != Phase.PLAYING) return
        val p = w.player
        val moved = dist(p.x, p.y, lastX, lastY) / max(dt, 1e-4f)
        lastX = p.x; lastY = p.y
        if (p.active) {
            for (d in docs) if (!d.taken && dist(d.x, d.y, p.x, p.y) < 1.2f) { d.taken = true; learn(d.half, "the papers") }
            updateTrucks(p, moved, dt)
        }
        // The lead scientist, taken alive, gives up the rest of it.
        if (!known[1] && w.actors.any { it.role == Role.SCIENTIST && it.callsign == LEAD && it.alive && it.restrained }) learn(1, "Dr. Voss")
        when (state) {
            SiloState.IDLE -> if (p.active && inHangar(p)) startArming()
            SiloState.ARMING -> {
                // The last half minute, beeping (twice a second in the last ten).
                val before = countdown
                countdown -= dt
                val step = if (countdown < 10f) 0.5f else 1f
                if (countdown < 30f && floor(before / step) != floor(countdown / step)) w.sound(SoundId.BEEP, wx, wy, 0.7f)
                if (countdown <= 0f) {
                    countdown = 0f
                    w.toast("It's armed. The warhead's live")
                    w.fail()
                    return
                }
                if (p.active) workPanels(p, moved, dt)
            }
            SiloState.SAFE -> {
                spreadGas(dt)
                // On the surface with the core: the reinforcements arrive (unless the trucks are out).
                if (!qrfSent && w.floors.name(p.x, p.y) == "SURFACE") sendQrf()
            }
        }
    }

    private fun inHangar(a: Actor): Boolean {
        val r = level.hangar
        return r.size >= 4 && a.x >= r[0] && a.x < r[2] + 1 && a.y >= r[1] && a.y < r[3] + 1
    }

    private fun startArming() {
        state = SiloState.ARMING
        countdown = ARM_TIME
        w.toast("The director's arming it: ${(ARM_TIME / 60).toInt()}:00 to disarm")
        w.sound(SoundId.KLAXON, w.player.x, w.player.y, 0.6f)
        w.markCheckpoint("THE HANGAR")
    }

    private fun learn(half: Int, from: String) {
        if (known[half]) return
        known[half] = true
        w.award(Merit.CODE)
        w.sound(SoundId.PICKUP, w.player.x, w.player.y, 0.7f)
        w.toast(if (half == 0) "Code, first half (panels 1-2): $from" else "Code, second half (panels 3-4): $from")
    }

    private fun workPanels(p: Actor, moved: Float, dt: Float) {
        for (i in 0..3) {
            if (opened[i]) continue
            val (x, y) = panels[i]
            if (dist(p.x, p.y, x, y) < PANEL_REACH && moved < 0.6f) {
                progress[i] = min(1f, progress[i] + dt / PANEL_TIME)
                if (progress[i] >= 1f) attempt(i)
            } else progress[i] = max(0f, progress[i] - dt)
        }
    }

    private fun attempt(i: Int) {
        progress[i] = 0f
        if (order[done] == i) {
            opened[i] = true
            w.sound(SoundId.ATTACH_SCREW, wx, wy, 0.8f)
            if (done == 4) disarm() else w.toast("Panel open: ${done} of 4")
        } else {
            wrong++
            countdown = max(1f, countdown - WRONG_COST)
            w.sound(SoundId.EMPTY, wx, wy, 1f)
            w.sound(SoundId.KLAXON, wx, wy, 0.4f)
            w.toast("Wrong panel: -${WRONG_COST.toInt()} s")
        }
    }

    /** All four open: safe. Take the core and get out before the gas does. */
    private fun disarm() {
        state = SiloState.SAFE
        w.award(Merit.WARHEAD_SAFE)
        if (wrong == 0) w.award(Merit.CLEAN_DISARM)
        val p = w.player
        // Sidearm only, with the core in your arms.
        if (p.weapons.size > 1) p.weaponIndex = 1
        w.floors.links.firstOrNull { it.id == '7' }?.let { it.open = true; it.lockedText = "" }
        w.toast("Disarmed: core's yours. Gas! Up the silo ladder")
        w.sound(SoundId.HISS, wx, wy, 1f)
        w.raiseAlarmAt(wx, wy)
        startGas()
        w.markCheckpoint("WARHEAD SAFE")
    }

    // ------------------------------------------------------------------ the purge

    private fun startGas() {
        val i = w.map.index(wx, wy)
        gas[i] = true
        front = arrayListOf(i)
    }

    /** The gas creeps out a tile at a time through anything open (doors, ducts) on the hangar floor. */
    private fun spreadGas(dt: Float) {
        if (front.isEmpty() && !gas.any { it }) startGas()
        gasTimer += dt
        val m = w.map
        val floor0 = w.floors.regionAt(wx, wy)
        while (gasTimer >= GAS_STEP && front.isNotEmpty()) {
            gasTimer -= GAS_STEP
            val next = ArrayList<Int>()
            for (i in front) {
                val x = i % m.w
                val y = i / m.w
                for ((dx, dy) in STEPS) {
                    val nx = x + dx
                    val ny = y + dy
                    if (!m.inBounds(nx, ny)) continue
                    val ni = ny * m.w + nx
                    if (gas[ni] || w.floors.region[ni] != floor0) continue
                    val t = m.tiles[ni]
                    if (t.blocksMove && t != Tile.DOOR && t != Tile.CHASM && t != Tile.CRATE) continue
                    gas[ni] = true
                    next.add(ni)
                }
            }
            front = next
        }
        // Anyone in it chokes.
        for (a in w.actors) {
            if (!a.alive || a.boarded) continue
            val i = m.index(a.x, a.y)
            if (i !in gas.indices || !gas[i]) continue
            w.applyDamage(a, GAS_DPS * dt, null, 0f, 0f, quiet = true)
            if (a === w.player && w.time - coughAt > 1.2f) {
                coughAt = w.time
                w.sound(SoundId.HURT, a.x, a.y, 0.5f)
                w.toast("Gas! Get out")
            }
        }
    }

    fun gasAt(x: Float, y: Float): Boolean {
        val i = w.map.index(x, y)
        return i in gas.indices && gas[i]
    }

    // ------------------------------------------------------------------ the surface

    private fun updateTrucks(p: Actor, moved: Float, dt: Float) {
        for (t in trucks) {
            if (t.disabled) continue
            if (dist(p.x, p.y, t.x, t.y) < TRUCK_REACH && moved < 0.6f) {
                t.progress = min(1f, t.progress + dt / TRUCK_TIME)
                if (t.progress >= 1f) {
                    t.disabled = true
                    w.sound(SoundId.ATTACH_REMOVE, t.x, t.y, 0.8f)
                    w.toast(if (trucksOut >= TRUCKS_NEEDED) "Trucks out: no reinforcements" else "Truck disabled ($trucksOut of $TRUCKS_NEEDED)")
                    if (trucksOut == TRUCKS_NEEDED) w.award(Merit.TRUCKS)
                }
            } else t.progress = max(0f, t.progress - dt)
        }
    }

    private fun sendQrf() {
        qrfSent = true
        if (trucksOut >= TRUCKS_NEEDED) return
        val (sx, sy) = w.map.qrfSpawns.firstOrNull() ?: return
        var k = 0
        for (a in w.actors) {
            if (a.team == w.playerTeam || !a.boarded || !a.alive || a.role == Role.HVT) continue
            a.boarded = false
            a.x = sx + (k % 3) * 0.8f
            a.y = sy + (k / 3) * 0.8f
            a.brain = EnemyBrain(a.x, a.y, patrols = false).also { it.onAlarm(w, a, w.player.x, w.player.y, respond = true) }
            k++
        }
        if (k > 0) w.toast("Trucks coming up the road: reinforcements")
    }

    /** Can the helicopter come in here, at the silo hatch (the radar's down)? */
    fun hatchLz(x: Float, y: Float): Boolean {
        val (hx, hy) = level.hatchLz ?: return false
        return carrying && radarDown && dist(x, y, hx + 0.5f, hy + 0.5f) < 4f
    }

    // ------------------------------------------------------------------ the HUD

    fun goal(): String? {
        if (!active) return null
        val clock = "%d:%02d".format(countdown.toInt() / 60, countdown.toInt() % 60)
        return when (state) {
            SiloState.IDLE -> null
            SiloState.ARMING -> "DISARM IT · $clock · PANELS ${done}/4"
            SiloState.SAFE -> when {
                w.floors.name(w.player.x, w.player.y) != "SURFACE" -> "GET THE CORE OUT · THE SILO LADDER"
                radarDown -> "EXTRACT · THE SILO HATCH (OR THE LZ)"
                else -> null
            }
        }
    }

    // ------------------------------------------------------------------ checkpoints

    fun encode(): String {
        if (!active) return ""
        return listOf(state.ordinal, countdown, opened.joinToString("") { if (it) "1" else "0" }, wrong,
            known.joinToString("") { if (it) "1" else "0" }, docs.joinToString("") { if (it.taken) "1" else "0" },
            trucks.joinToString("") { if (it.disabled) "1" else "0" }, if (qrfSent) 1 else 0).joinToString(",")
    }

    fun decode(text: String) {
        val f = text.split(',')
        if (f.size < 8) return
        state = SiloState.values()[f[0].toInt()]
        countdown = f[1].toFloat()
        f[2].forEachIndexed { k, c -> if (k < 4) opened[k] = c == '1' }
        wrong = f[3].toInt()
        f[4].forEachIndexed { k, c -> if (k < 2) known[k] = c == '1' }
        f[5].forEachIndexed { k, c -> docs.getOrNull(k)?.taken = c == '1' }
        f[6].forEachIndexed { k, c -> trucks.getOrNull(k)?.disabled = c == '1' }
        qrfSent = f[7] == "1"
        if (state == SiloState.SAFE) {
            w.floors.links.firstOrNull { it.id == '7' }?.let { it.open = true; it.lockedText = "" }
            startGas()
        }
    }

    companion object {
        const val LEAD = "DR. VOSS"
        /** Seconds to disarm it, once it's being armed. */
        const val ARM_TIME = 180f
        const val WRONG_COST = 30f
        const val PANEL_TIME = 4f
        const val PANEL_OFF = 1.3f
        const val PANEL_REACH = 0.75f
        /** Seconds for the gas to creep one more tile, and what it does to you. */
        const val GAS_STEP = 0.75f
        const val GAS_DPS = 9f
        const val TRUCK_TIME = 2.5f
        const val TRUCK_REACH = 2.6f
        const val TRUCKS_NEEDED = 3
        /** Reinforcements waiting down the road. */
        const val QRF = 6
        private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    }
}
