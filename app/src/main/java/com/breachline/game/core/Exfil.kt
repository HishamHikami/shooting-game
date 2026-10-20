package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

enum class HeliPhase { INBOUND, LANDING, BOARDING, DEPART }

/**
 * The extraction helicopter. Called when you reach the exfil zone with the intel: it flies in from
 * the nearest map edge while you hold the landing zone, comes down (the rotor wash kicks up dust and
 * shoves loose things away), everyone runs to the door and climbs in, and it lifts off and flies away.
 */
class Helicopter(var x: Float, var y: Float, val lzX: Float, val lzY: Float) {
    /** Which way the nose points: in nose first, then it turns round as it lifts off and leaves nose first. */
    var heading = atan2(lzY - y, lzX - x)
    private val outbound = heading + PI_F
    var phase = HeliPhase.INBOUND
    /** 0 = on the ground, 1 = flying height. */
    var alt = 1f
    /** Main rotor angle, for drawing. */
    var rotor = 0f
    var timer = 0f
    private var speed = 0f
    private var soundCd = 0f
    /** Everyone who's climbed in. */
    val aboard = HashSet<Actor>()

    /** Where to climb in: the open side door. */
    val doorX get() = x + cos(heading + PI_F / 2f) * 1.25f
    val doorY get() = y + sin(heading + PI_F / 2f) * 1.25f

    /** Seconds until it touches down (rough), for the HUD. */
    val eta get() = if (phase == HeliPhase.INBOUND) dist(x, y, lzX, lzY) / 14f + 2.2f else if (phase == HeliPhase.LANDING) alt * 2.2f else 0f

    fun update(w: World, dt: Float) {
        timer += dt
        rotor += dt * (if (phase == HeliPhase.BOARDING) 22f else 30f)
        soundCd -= dt
        if (soundCd <= 0f) {
            w.sound(SoundId.HELI, x, y, 1f)
            soundCd = 0.45f
        }
        when (phase) {
            HeliPhase.INBOUND -> {
                val d = dist(x, y, lzX, lzY)
                speed = min(16f, d * 1.1f + 2f)
                val step = min(d, speed * dt)
                if (d > 1e-3f) { x += (lzX - x) / d * step; y += (lzY - y) / d * step }
                if (d < 0.3f) { phase = HeliPhase.LANDING; timer = 0f }
            }
            HeliPhase.LANDING -> {
                alt = (alt - dt / 2.2f).coerceAtLeast(0f)
                if (alt <= 0f) {
                    phase = HeliPhase.BOARDING
                    timer = 0f
                    w.toast("Board the helicopter!")
                }
            }
            HeliPhase.BOARDING -> {
                for (a in w.actors) {
                    if (!a.alive || a.team != w.playerTeam || a in aboard) continue
                    if (dist(a.x, a.y, doorX, doorY) < 0.9f) board(w, a)
                }
                val waiting = w.actors.any { it.alive && it.team == w.playerTeam && it !in aboard }
                // Wait for everyone, but not for ever once you're in.
                if (w.player in aboard && (!waiting || timer > 18f)) {
                    phase = HeliPhase.DEPART
                    timer = 0f
                    w.toasts.clear()
                    w.toast("Wheels up!")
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
        if (alt < 0.7f) rotorWash(w, dt)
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
        /** A helicopter on its way to the landing zone at (lzX, lzY), coming in from the nearest map edge. */
        fun inbound(map: GameMap, lzX: Float, lzY: Float): Helicopter {
            val edges = listOf(0f to -1f to lzY, 0f to 1f to map.h - lzY, -1f to 0f to lzX, 1f to 0f to map.w - lzX)
            val (dir, _) = edges.minByOrNull { it.second }!!
            val (dx, dy) = dir
            val far = 40f
            val len = hypot(dx, dy)
            return Helicopter(lzX + dx / len * far, lzY + dy / len * far, lzX, lzY)
        }
    }
}
