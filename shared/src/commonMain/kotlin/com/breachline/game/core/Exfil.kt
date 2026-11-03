package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

enum class HeliPhase { INBOUND, LANDING, BOARDING, DEPART }

/**
 * The extraction helicopter (or, with [boat], a fast boat that comes in across the water to a jetty:
 * the same in, wait, board, away, but on the water and with no landing). Called when you reach the exfil zone with the intel: it flies in from
 * the nearest map edge while you hold the landing zone, comes down (the rotor wash kicks up dust and
 * shoves loose things away), everyone runs to the door and climbs in, and it lifts off and flies away.
 */
class Helicopter(var x: Float, var y: Float, val lzX: Float, val lzY: Float, val boat: Boolean = false) {
    /** Which way the nose points: in nose first, then it turns round as it lifts off and leaves nose first. */
    var heading = atan2(lzY - y, lzX - x)
    private val outbound = heading + PI_F
    var phase = HeliPhase.INBOUND
    /** 0 = on the ground, 1 = flying height. */
    var alt = if (boat) 0f else 1f
    /** Main rotor angle, for drawing. */
    var rotor = 0f
    var timer = 0f
    private var speed = 0f
    private var soundCd = 0f
    /** Everyone who's climbed in. */
    val aboard = HashSet<Actor>()

    /** Where to climb in: the open side door. */
    val doorX get() = if (boat) x + cos(heading) * BOW else x + cos(heading + PI_F / 2f) * 1.25f
    val doorY get() = if (boat) y + sin(heading) * BOW else y + sin(heading + PI_F / 2f) * 1.25f

    /** Seconds until it touches down (rough), for the HUD. */
    val eta get() = if (phase == HeliPhase.INBOUND) dist(x, y, lzX, lzY) / 14f + (if (boat) 0f else 2.2f) else if (phase == HeliPhase.LANDING) alt * 2.2f else 0f

    fun update(w: World, dt: Float) {
        timer += dt
        rotor += dt * (if (phase == HeliPhase.BOARDING) 22f else 30f)
        soundCd -= dt
        if (soundCd <= 0f) {
            w.sound(if (boat) SoundId.BOAT else SoundId.HELI, x, y, 1f)
            soundCd = 0.45f
        }
        when (phase) {
            HeliPhase.INBOUND -> {
                val d = dist(x, y, lzX, lzY)
                speed = min(if (boat) 12f else 16f, d * 1.1f + 2f)
                val step = min(d, speed * dt)
                if (d > 1e-3f) { x += (lzX - x) / d * step; y += (lzY - y) / d * step }
                if (d < 0.3f) { phase = HeliPhase.LANDING; timer = 0f }
            }
            HeliPhase.LANDING -> {
                alt = (alt - dt / 2.2f).coerceAtLeast(0f)
                if (alt <= 0f) {
                    phase = HeliPhase.BOARDING
                    timer = 0f
                    w.toast(if (boat) "Get in the boat!" else "Board the helicopter!")
                }
            }
            HeliPhase.BOARDING -> {
                for (a in w.actors) {
                    if (!a.alive || !comes(w, a) || a in aboard) continue
                    if (dist(a.x, a.y, doorX, doorY) < 0.9f) board(w, a)
                }
                val waiting = w.actors.any { it.alive && comes(w, it) && it !in aboard }
                // Wait for everyone, but not for ever once you're in; never without the hostage, though.
                val hostageLeft = w.actors.any { it.role == Role.HOSTAGE && it.alive && it !in aboard }
                if (w.player in aboard && !hostageLeft && (!waiting || timer > 18f)) {
                    phase = HeliPhase.DEPART
                    timer = 0f
                    w.toasts.clear()
                    w.toast(if (boat) "Go, go!" else "Wheels up!")
                }
            }
            HeliPhase.DEPART -> {
                alt = min(1f, timer / 2.2f)
                if (timer > 0.6f) heading = turnTowards(heading, outbound, 1.6f * dt)
                if (timer > 1.6f) {
                    speed = min(24f, speed + 9f * dt)
                    x += cos(heading) * speed * dt
                    y += sin(heading) * speed * dt
                }
            }
        }
        if (boat) wake(w, dt) else if (alt < 0.7f) rotorWash(w, dt)
    }

    /** Who gets on: your side, and a prisoner you're bringing out. */
    private fun comes(w: World, a: Actor) = (a.team == w.playerTeam && !a.captive) || (a.role == Role.HVT && a.restrained)

    /** Spray off the bow while it's moving. */
    private fun wake(w: World, dt: Float) {
        if (speed < 1f || phase == HeliPhase.BOARDING) return
        repeat((dt * 30f + w.rnd.nextFloat()).toInt()) {
            val side = if (w.rnd.nextBoolean()) 1f else -1f
            val bx = x - cos(heading) * 1.6f
            val by = y - sin(heading) * 1.6f
            if (w.particles.size < 480) w.particles.add(Particle(bx, by,
                cos(heading + side * 2.5f) * 2f, sin(heading + side * 2.5f) * 2f, 0.7f, PKind.WATER, 0.18f))
        }
    }

    private fun board(w: World, a: Actor) {
        aboard.add(a)
        a.boarded = true
        a.x = x; a.y = y
        a.emote(Emote.OK, w.time)
    }

    /** The downdraft: dust everywhere, and loose things pushed away from under the rotor. */
    private fun rotorWash(w: World, dt: Float) {
        val k = 1f - alt / 0.7f
        repeat((dt * 40f * k + w.rnd.nextFloat()).toInt()) {
            val ang = w.rnd.nextFloat() * TAU
            val r = 1.5f + w.rnd.nextFloat() * 3f
            if (w.particles.size < 480) w.particles.add(Particle(x + cos(ang) * r, y + sin(ang) * r,
                cos(ang) * (3f + w.rnd.nextFloat() * 3f), sin(ang) * (3f + w.rnd.nextFloat() * 3f), 0.8f, PKind.DUST, 0.3f))
        }
        for (p in w.chem.props) {
            if (!p.alive) continue
            val d = dist(p.x, p.y, x, y)
            if (d > 5.5f || d < 0.05f) continue
            val push = 60f * k * (1f - d / 5.5f) / p.mass
            p.vx += (p.x - x) / d * push * dt * 10f
            p.vy += (p.y - y) / d * push * dt * 10f
        }
    }

    companion object {
        /** How far past the landing zone the boat stops, and how far forward its bow is. */
        const val BERTH = 3.8f
        const val BOW = 2.3f

        /** A helicopter on its way to the landing zone at (lzX, lzY), coming in from the nearest map edge. */
        fun inbound(map: GameMap, lzX: Float, lzY: Float, boat: Boolean = false): Helicopter {
            val edges = listOf(0f to -1f to lzY, 0f to 1f to map.h - lzY, -1f to 0f to lzX, 1f to 0f to map.w - lzX)
            val (dir, _) = edges.minByOrNull { it.second }!!
            val (dx, dy) = dir
            val far = 40f
            val len = hypot(dx, dy)
            // A boat noses in at the end of the jetty, out on the water, bow to the planks.
            val sx = if (boat) lzX + dx / len * BERTH else lzX
            val sy = if (boat) lzY + dy / len * BERTH else lzY
            return Helicopter(sx + dx / len * far, sy + dy / len * far, sx, sy, boat)
        }
    }
}
