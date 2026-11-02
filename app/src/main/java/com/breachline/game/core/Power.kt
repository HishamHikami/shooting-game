package com.breachline.game.core

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A fuse box on a wall. It powers the lights of the building around it, and any live cable on its circuit. */
class FuseBox(val x: Float, val y: Float) {
    var on = true
    /** Shot to pieces: off for good. */
    var broken = false
    /** 0..1: you, pulling the breaker. */
    var progress = 0f
    /** No power coming to it (the facility's main breaker is off): dark, whatever its own switch says. */
    var outage = false
    val live get() = on && !broken && !outage
}

/**
 * Electricity. Every indoor tile belongs to the circuit of the nearest fuse box in its building; cut
 * the box and those rooms go dark, where guards see only a few metres by flashlight. A live cable on
 * the floor shocks anyone who touches it, and so does any water it's lying in, until its circuit is cut.
 */
class Power(private val w: World) {
    private val map = w.map
    private val n = map.w * map.h
    val boxes = map.fuseBoxes.map { (x, y) -> FuseBox(x, y) }
    /** Which box lights each tile: -1 for none (outdoors, or a building with no box). */
    val circuit = IntArray(n) { -1 }
    /** Which box feeds each live cable tile. */
    private val wireBox = HashMap<Int, Int>()
    /** Tiles that shock anyone who steps on them: a live cable, and water it's touching. */
    val shocking = BooleanArray(n)
    var anyShocking = false
        private set
    /** Changes whenever a circuit goes on or off, for the renderer. */
    var version = 0
        private set
    private var sparkTimer = 0f
    private val lastZap = HashMap<Actor, Float>()
    /** Boxes you've already been given points for cutting. */
    private val scored = HashSet<Int>()

    init {
        buildCircuits()
        for (i in map.wires) {
            val x = i % map.w + 0.5f
            val y = i / map.w + 0.5f
            boxes.indices.minByOrNull { dist2(boxes[it].x, boxes[it].y, x, y) }?.let { wireBox[i] = it }
        }
        refresh()
    }

    private fun indoor(t: Tile) = t == Tile.WOOD || t == Tile.CARPET || t == Tile.MARBLE || t == Tile.CONCRETE || t == Tile.PILLAR ||
        t == Tile.DOOR || t == Tile.CRATE || t == Tile.SHATTERED || t == Tile.RUBBLE || t == Tile.GRATING || t == Tile.LIFT

    /** Spreads out from all the boxes at once through the rooms: each tile goes to the box that reaches it first. */
    private fun buildCircuits() {
        val depth = IntArray(n) { -1 }
        val queue = ArrayDeque<Int>()
        for ((k, b) in boxes.withIndex()) {
            val i = floor(b.y).toInt() * map.w + floor(b.x).toInt()
            circuit[i] = k
            depth[i] = 0
            queue.add(i)
        }
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            if (depth[i] >= CIRCUIT_REACH) continue
            val x = i % map.w
            val y = i / map.w
            for ((dx, dy) in NEIGHBOURS) {
                val nx = x + dx
                val ny = y + dy
                if (!map.inBounds(nx, ny)) continue
                val ni = ny * map.w + nx
                if (depth[ni] >= 0 || !indoor(map.tiles[ni])) continue
                depth[ni] = depth[i] + 1
                circuit[ni] = circuit[i]
                queue.add(ni)
            }
        }
    }

    /** Is (x, y) in a room whose lights are out? */
    fun dark(x: Float, y: Float): Boolean {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        if (!map.inBounds(tx, ty)) return false
        return darkAt(ty * map.w + tx)
    }

    fun darkAt(i: Int): Boolean {
        val c = circuit[i]
        return c >= 0 && !boxes[c].live
    }

    /** Works out which tiles are live: cables on a working circuit, and the water they lie in. */
    private fun refresh() {
        java.util.Arrays.fill(shocking, false)
        anyShocking = false
        val queue = ArrayDeque<Int>()
        for ((i, b) in wireBox) {
            if (!boxes[b].live) continue
            shocking[i] = true
            anyShocking = true
            queue.add(i)
        }
        // Through any water touching a live cable, and on through the water.
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            val x = i % map.w
            val y = i / map.w
            for ((dx, dy) in NEIGHBOURS) {
                val nx = x + dx
                val ny = y + dy
                if (!map.inBounds(nx, ny)) continue
                val ni = ny * map.w + nx
                if (shocking[ni] || map.tiles[ni] != Tile.PUDDLE) continue
                shocking[ni] = true
                queue.add(ni)
            }
        }
        for (i in 0 until n) map.hazard[i] = shocking[i] || (map.hazard[i] && w.chem.fireAtIndex(i) > 0.1f)
        version++
    }

    /** Pulls the breaker ([smashed] = shot to pieces: for good). The rooms on its circuit go dark. */
    fun cut(b: FuseBox, by: Actor?, smashed: Boolean) {
        val was = b.live
        if (smashed) b.broken = true
        b.on = false
        b.progress = 0f
        if (smashed) {
            w.sound(SoundId.CLANG, b.x, b.y, 0.8f)
            repeat(14) {
                val a = w.rnd.nextFloat() * TAU
                val s = 2f + w.rnd.nextFloat() * 3f
                w.particles.add(Particle(b.x, b.y, cos(a) * s, sin(a) * s, 0.35f, PKind.SPARK, 0.1f))
            }
        }
        if (!was) return
        if (by?.team == w.playerTeam && boxes.indexOf(b) !in scored) { scored.add(boxes.indexOf(b)); w.award(Merit.LIGHTS) }
        refresh()
        w.sound(SoundId.POWER_DOWN, b.x, b.y)
        if (smashed) w.emitNoise(b.x, b.y, 9f, NoiseKind.KICK, by) else w.sound(SoundId.BREAKER, b.x, b.y, 0.8f)
        w.onPowerCut(boxes.indexOf(b), by, smashed)
    }

    /** A guard putting the breaker back on (can't be done once it's smashed). */
    fun restore(b: FuseBox) {
        if (b.broken || b.on) return
        b.on = true
        refresh()
        w.sound(SoundId.BREAKER, b.x, b.y, 0.8f)
    }

    /** Cuts (or brings back) the supply to [which] boxes: a blackout, not their own breakers. */
    fun setOutage(which: List<FuseBox>, out: Boolean) {
        var changed = false
        for (b in which) if (b.outage != out) { b.outage = out; changed = true }
        if (changed) refresh()
    }

    /** Puts the state back from a checkpoint. */
    fun load(state: List<Pair<Boolean, Boolean>>) {
        for ((k, s) in state.withIndex()) boxes.getOrNull(k)?.let { it.on = s.first; it.broken = s.second }
        refresh()
    }

    val state get() = boxes.map { it.on to it.broken }

    fun update(dt: Float) {
        if (!anyShocking) return
        sparkTimer -= dt
        if (sparkTimer <= 0f) {
            sparkTimer = 0.25f
            for ((i, b) in wireBox) {
                if (!boxes[b].live || w.rnd.nextFloat() > 0.5f) continue
                val x = i % map.w + 0.3f + w.rnd.nextFloat() * 0.4f
                val y = i / map.w + 0.3f + w.rnd.nextFloat() * 0.4f
                val a = w.rnd.nextFloat() * TAU
                w.particles.add(Particle(x, y, cos(a) * 1.5f, sin(a) * 1.5f, 0.2f, PKind.SPARK, 0.06f))
            }
        }
        for (a in w.actors) {
            if (!a.alive || a.boarded) continue
            val tx = floor(a.x).toInt()
            val ty = floor(a.y).toInt()
            if (!map.inBounds(tx, ty) || !shocking[ty * map.w + tx]) continue
            // Locked up by the current: can barely move, and it burns.
            a.stunTimer = maxOf(a.stunTimer, 0.35f)
            w.applyDamage(a, SHOCK_DPS * dt, null, 0f, 0f, quiet = true)
            if (w.time - (lastZap[a] ?: -99f) > 0.3f) {
                lastZap[a] = w.time
                a.hitFlash = 0.12f
                a.emote(Emote.DOWN, w.time)
                w.sound(SoundId.ZAP, a.x, a.y, 0.8f)
                repeat(4) {
                    val ang = w.rnd.nextFloat() * TAU
                    w.particles.add(Particle(a.x, a.y, cos(ang) * 2.5f, sin(ang) * 2.5f, 0.2f, PKind.SPARK, 0.07f))
                }
            }
        }
    }

    companion object {
        /** How many steps through the rooms one fuse box's circuit reaches. */
        const val CIRCUIT_REACH = 60
        /** Damage per second standing in a live cable or electrified water. */
        const val SHOCK_DPS = 45f
        /** How far a guard sees you in a dark room (by flashlight, in the direction he's looking). */
        const val DARK_SIGHT = 7f
        /** Seconds at a fuse box to pull the breaker. */
        const val CUT_TIME = 1.2f
        private val NEIGHBOURS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    }
}
