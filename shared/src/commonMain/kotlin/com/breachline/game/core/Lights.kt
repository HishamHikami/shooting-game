package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A lamp post: lights the ground round it while its fuse box is live. */
class Lamp(val x: Float, val y: Float, val box: Int)

/**
 * A searchlight on a tower. It sweeps back and forth across the yard; anyone of yours caught in its
 * beam is seen at once and the guards nearest are sent there. Shoot the lamp out, or cut its power.
 */
class Searchlight(val x: Float, val y: Float, val base: Float, val box: Int) {
    var angle = base
    var broken = false
    /** Seconds until it can raise the alarm again. */
    var cooldown = 0f
}

/**
 * Light at night (levels with [Level.night]): lamp posts and searchlights outdoors, and the rooms whose
 * fuse box is live indoors. Out of the light, a guard makes you out only at a few metres; in it, as
 * far as he'd see by day.
 */
class Lights(private val w: World) {
    private val map = w.map
    val lamps: List<Lamp>
    val searchlights: List<Searchlight>
    private var sweep = 0f
    private var scanTimer = 0f

    init {
        fun nearestBox(x: Float, y: Float) = w.power.boxes.indices.minByOrNull { dist2(w.power.boxes[it].x, w.power.boxes[it].y, x, y) } ?: -1
        lamps = map.lamps.map { (x, y) -> Lamp(x, y, nearestBox(x, y)) }
        searchlights = map.searchlights.map { (x, y) ->
            // Aimed down the longest open view from the tower.
            var toward = 0f
            var best = -1f
            for (k in 0 until 48) {
                val ang = k * TAU / 48
                val d = map.castRay(x, y, cos(ang), sin(ang), RANGE, Block.SIGHT)
                if (d > best + 0.5f) { best = d; toward = ang }
            }
            Searchlight(x, y, toward, nearestBox(x, y))
        }
    }

    private fun powered(box: Int) = box < 0 || w.power.boxes[box].live

    fun lampOn(l: Lamp) = powered(l.box)

    fun beamOn(s: Searchlight) = !s.broken && powered(s.box)

    /** Is (x, y) in the beam of searchlight [s]? */
    fun inBeam(s: Searchlight, x: Float, y: Float): Boolean {
        if (!beamOn(s)) return false
        val d = dist(s.x, s.y, x, y)
        if (d > RANGE || d < 0.6f) return false
        if (abs(angleDiff(s.angle, atan2(y - s.y, x - s.x))) > BEAM_HALF) return false
        return w.sightClear(s.x, s.y, x, y)
    }

    /** Is (x, y) lit: under a lamp, in a beam, or in a room with the power on? */
    fun lit(x: Float, y: Float): Boolean {
        if (!w.level.night) return true
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        if (map.inBounds(tx, ty)) {
            val c = w.power.circuit[ty * map.w + tx]
            if (c >= 0) return w.power.boxes[c].live
        }
        for (l in lamps) if (lampOn(l) && dist2(l.x, l.y, x, y) < LAMP_R * LAMP_R) return true
        for (s in searchlights) if (inBeam(s, x, y)) return true
        return w.chem.fireAt(x, y) > 0.1f
    }

    fun update(dt: Float) {
        // By day a searchlight's beam is nothing to worry about.
        if (searchlights.isEmpty() || !w.level.night) return
        sweep += dt
        for ((k, s) in searchlights.withIndex()) {
            s.cooldown -= dt
            s.angle = s.base + sin(sweep * SWEEP_SPEED + k * 1.7f) * SWEEP
        }
        scanTimer -= dt
        if (scanTimer > 0f) return
        scanTimer = 0.15f
        for (s in searchlights) {
            if (s.cooldown > 0f || !beamOn(s)) continue
            val caught = w.actors.firstOrNull { it.active && it.team == w.playerTeam && inBeam(s, it.x, it.y) } ?: continue
            s.cooldown = ALARM_GAP
            // The tower crew call it in: the nearest guards come to look, everyone else is on edge.
            w.spotted()
            if (caught === w.player || caught.team == w.playerTeam) w.toast("Caught in the searchlight!")
            w.actors.filter { it.alive && it.team != w.playerTeam && it.brain is EnemyBrain && it.brain?.alerted != true }
                .sortedBy { dist2(it.x, it.y, caught.x, caught.y) }
                .forEachIndexed { i, g -> (g.brain as EnemyBrain).onAlarm(w, g, caught.x, caught.y, respond = i < World.MAX_RESPONDERS) }
            w.emitNoise(s.x, s.y, 6f, NoiseKind.SHOUT, null)
        }
    }

    /** A round that stopped on tile (tx, ty): if that's a searchlight's tower head, the lamp's gone. */
    fun shoot(tx: Int, ty: Int, by: Actor): Boolean {
        val s = searchlights.firstOrNull { !it.broken && floor(it.x).toInt() == tx && floor(it.y).toInt() == ty } ?: return false
        s.broken = true
        w.sound(SoundId.GLASS, s.x, s.y, 0.9f)
        repeat(12) {
            val a = w.rnd.nextFloat() * TAU
            val sp = 2f + w.rnd.nextFloat() * 3f
            w.particles.add(Particle(s.x, s.y, cos(a) * sp, sin(a) * sp, 0.35f, PKind.SPARK, 0.1f))
        }
        if (by.team == w.playerTeam) {
            w.award(Merit.SEARCHLIGHT)
            w.toast("Searchlight out")
        }
        w.emitNoise(s.x, s.y, 8f, NoiseKind.KICK, by)
        return true
    }

    val state get() = searchlights.map { it.broken }

    fun load(broken: List<Boolean>) {
        for ((k, b) in broken.withIndex()) searchlights.getOrNull(k)?.broken = b
    }

    companion object {
        const val LAMP_R = 5.5f
        /** How far a searchlight's beam reaches, and how wide it is each side. */
        const val RANGE = 24f
        val BEAM_HALF = rad(8f)
        const val SWEEP = 0.85f
        const val SWEEP_SPEED = 0.35f
        /** Seconds between a searchlight's calls. */
        const val ALARM_GAP = 6f
        /** How far a guard makes you out in the dark (his flashlight's beam). */
        const val NIGHT_SIGHT = 9f
    }
}
