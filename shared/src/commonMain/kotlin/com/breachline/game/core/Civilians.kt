package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A townsperson (levels with [Level.civilians]): goes about near home. See you armed close by, hear a
 * shot, or get hurt, and they panic: shout (guards near enough come to look) and run from you, back
 * indoors if they can. A gun on them up close and they freeze, crouched in fear. Killing one costs you.
 */
class CivilianBrain(private val homeX: Float, private val homeY: Float) : Brain() {
    private var fleeing = false
    private var calm = 0f
    private var wander = 0f
    private var wx = homeX
    private var wy = homeY
    /** Frozen with fear (a gun on them up close): how much longer. */
    private var cower = 0f

    override val alerted get() = false

    override fun update(w: World, a: Actor, dt: Float) {
        a.crouching = false
        a.sprinting = fleeing
        if (a.stunTimer > 0f) { stunnedWobble(w, a, dt); return }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        val threat = w.actors.filter { it.active && it.team == w.playerTeam && w.canSee(a, it, rad(70f), if (w.lights.lit(it.x, it.y)) 10f else 4f) }
            .minByOrNull { dist2(it.x, it.y, a.x, a.y) }
        if (threat != null) {
            val d = dist(threat.x, threat.y, a.x, a.y)
            val aimed = abs(angleDiff(threat.facing, atan2(a.y - threat.y, a.x - threat.x))) < rad(20f)
            if (d < 2f || (aimed && d < SURRENDER_RANGE)) cower = COWER
            if (!fleeing) panic(w, a)
            calm = CALM_DOWN
        }
        if (cower > 0f) {
            // Frozen, crouched, facing you.
            cower -= dt
            a.crouching = true
            if (!fleeing) panic(w, a)
            threat?.let { a.facing = turnTowards(a.facing, atan2(it.y - a.y, it.x - a.x), 4f * dt) }
            return
        }
        if (fleeing) {
            // Away from you, then home, then they settle (if nothing else happens).
            calm -= dt
            val p = w.player
            if (dist(p.x, p.y, a.x, a.y) < 9f) {
                val ang = atan2(a.y - p.y, a.x - p.x)
                navigate(w, a, a.x + cos(ang) * 4f, a.y + sin(ang) * 4f, 3.6f, dt)
            } else if (dist(a.x, a.y, homeX, homeY) > 1f) navigate(w, a, homeX, homeY, 3.2f, dt)
            if (calm <= 0f) { fleeing = false; resetNav() }
            return
        }
        // Going about: a few steps here and there near home.
        wander -= dt
        if (wander <= 0f) {
            wander = 3f + w.rnd.nextFloat() * 5f
            val ang = w.rnd.nextFloat() * TAU
            wx = homeX + cos(ang) * 2f
            wy = homeY + sin(ang) * 2f
            if (!w.map.walkable(floor(wx).toInt(), floor(wy).toInt())) { wx = homeX; wy = homeY }
        }
        navigate(w, a, wx, wy, 1.0f, dt)
    }

    private fun panic(w: World, a: Actor) {
        fleeing = true
        calm = CALM_DOWN
        a.emote(Emote.ALERT, w.time)
        w.say(a, VoiceLine.INTRUDERS, 1f, 0f)
        w.squadmates().filter { dist(it.x, it.y, a.x, a.y) < 12f }.minByOrNull { dist(it.x, it.y, a.x, a.y) }
            ?.let { w.say(it, VoiceLine.CIVILIAN, 0.8f, 0f) }
        // A scream: guards close enough come to see.
        w.emitNoise(a.x, a.y, SCREAM, NoiseKind.SHOUT, a)
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        if (!fleeing && (kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.FLASH) && source?.team != a.team) panic(w, a)
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) { if (!fleeing) panic(w, a) }

    companion object {
        const val SURRENDER_RANGE = 6f
        const val SCREAM = 13f
        const val CALM_DOWN = 12f
        const val COWER = 4f
    }
}
