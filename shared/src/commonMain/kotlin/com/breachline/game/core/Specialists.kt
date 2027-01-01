package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A sniper on overwatch. He doesn't move: he sweeps a narrow arc with his scope, sees much further
 * than anyone else, and the laser on his rifle shows exactly where he's looking. Once he's on you he
 * needs a moment to steady his aim (the laser locks and brightens) before he fires, so you have time
 * to move.
 */
class SniperBrain(private val baseAngle: Float) : Brain() {
    var target: Actor? = null
        private set
    /** 0..1, how steady his aim on the target is: he fires at 1. */
    var lock = 0f
        private set
    private var lostTimer = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var sweep = 0f
    private var cooldown = 0f
    private var perceiveTimer = 0f
    private var lookAngle = Float.NaN
    private var lookTimer = 0f

    override val alerted get() = target != null

    /** Where he's moving to for a clear shot, and until when he tries it. */
    private var shiftTo: Pair<Float, Float>? = null
    private var shiftUntil = 0f

    /** Would a bullet from him reach [t]? */
    private fun shotClear(w: World, a: Actor, t: Actor) = w.map.lineClear(a.x, a.y, t.x, t.y, Block.BULLET)

    /** A spot within a few metres he can stand on with a clear shot at [t], nearest first (null: none). */
    private fun clearSpot(w: World, a: Actor, t: Actor): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null
        var bestD = Float.MAX_VALUE
        val cx = kotlin.math.floor(a.x).toInt()
        val cy = kotlin.math.floor(a.y).toInt()
        for (dy in -SHIFT..SHIFT) for (dx in -SHIFT..SHIFT) {
            val x = cx + dx
            val y = cy + dy
            if (x < 0 || y < 0 || x >= w.map.w || y >= w.map.h || w.map.tile(x, y).blocksMove) continue
            val px = x + 0.5f
            val py = y + 0.5f
            // Clear from anywhere near the middle of the tile, so stopping a little short still leaves the shot.
            val margin = 0.35f
            if (!w.map.lineClear(px - margin, py, t.x, t.y, Block.BULLET) || !w.map.lineClear(px + margin, py, t.x, t.y, Block.BULLET) ||
                !w.map.lineClear(px, py - margin, t.x, t.y, Block.BULLET) || !w.map.lineClear(px, py + margin, t.x, t.y, Block.BULLET) ||
                !w.map.lineClear(a.x, a.y, px, py, Block.MOVE)) continue
            val d = dist2(px, py, a.x, a.y)
            if (d < bestD) { bestD = d; best = px to py }
        }
        return best
    }

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        a.crouching = true
        cooldown -= dt
        if (a.stunTimer > 0f) {
            lock = 0f
            stunnedWobble(w, a, dt)
            return
        }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        perceiveTimer -= dt
        if (perceiveTimer <= 0f) {
            perceiveTimer = 0.1f
            val seen = w.actors.filter { it.active && it.team != a.team && w.canSee(a, it, SCOPE_FOV, w.spotRange(it, SIGHT)) }
            // Of those he can see, one he can actually hit first (crates and sandbags let the eye over, not a bullet).
            val t = target?.takeIf { it in seen }
                ?: seen.filter { shotClear(w, a, it) }.minByOrNull { dist2(it.x, it.y, a.x, a.y) }
                ?: seen.minByOrNull { dist2(it.x, it.y, a.x, a.y) }
            if (t != null) {
                if (target == null) {
                    a.emote(Emote.ALERT, w.time)
                    w.say(a, VoiceLine.SPOTTED, 0.8f)
                    if (t.team == w.playerTeam) { w.spotted(); w.onGuardAlert(a) }
                }
                if (t !== target) lock = 0f
                target = t
                lastX = t.x; lastY = t.y
                lostTimer = 0f
            } else if (target != null) {
                lostTimer += 0.1f
                if (lostTimer > 6f) { target = null; lookAngle = atan2(lastY - a.y, lastX - a.x); lookTimer = 4f }
            }
        }
        val t = target
        if (t != null && lostTimer == 0f) {
            val clear = shotClear(w, a, t)
            if (!clear) {
                // Something low (crates, a rail) is in the way of the bullet: shift along the perch to a spot
                // with a clear line, laser still on him; never waste a shot into the cover.
                if (shiftTo == null || w.time > shiftUntil) { shiftTo = clearSpot(w, a, t); shiftUntil = w.time + 3f }
                shiftTo?.let { (sx, sy) -> navigate(w, a, sx, sy, 1.6f, dt, faceMove = false) }
            } else shiftTo = null
            val want = atan2(t.y - a.y, t.x - a.x)
            // Slow and deliberate: the laser creeps onto you.
            a.facing = turnTowards(a.facing, want, 1.4f * dt)
            // A quicker, steadier man settles his aim sooner.
            lock = if (abs(angleDiff(a.facing, want)) < 0.04f) lock + dt / (AIM_TIME * a.traits.reactK) else max(0f, lock - dt)
            if (!clear) lock = min(lock, 0.9f)
            if (lock >= 1f && cooldown <= 0f && w.tryFire(a)) {
                cooldown = 2.4f
                lock = 0.35f
            }
            return
        }
        lock = max(0f, lock - dt * 2f)
        if (t != null) {
            // Lost them: keep the scope on where they were.
            a.facing = turnTowards(a.facing, atan2(lastY - a.y, lastX - a.x), 1.4f * dt)
            return
        }
        if (lookTimer > 0f) {
            lookTimer -= dt
            a.facing = turnTowards(a.facing, lookAngle, 1.6f * dt)
            return
        }
        sweep += dt
        a.facing = turnTowards(a.facing, baseAngle + sin(sweep * 0.35f) * SWEEP, 0.8f * dt)
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        if (target != null || source?.team == a.team) return
        if (kind == NoiseKind.STEP) return
        lookAngle = atan2(y - a.y, x - a.x)
        lookTimer = 5f
        a.emote(Emote.QUESTION, w.time)
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        if (target == null) { lookAngle = atan2(src.y - a.y, src.x - a.x); lookTimer = 6f }
    }

    companion object {
        /** How far (tiles) the sniper shifts along his perch for a clear shot. */
        const val SHIFT = 3
        /** How far he sees through the scope, and how narrow a slice. */
        const val SIGHT = 28f
        val SCOPE_FOV = rad(20f)
        /** Seconds to steady his aim before the shot. */
        const val AIM_TIME = 1.6f
        /** How far either side of his post's direction he sweeps. */
        const val SWEEP = 0.7f
        /** How far his laser reaches. */
        const val LASER = 30f
    }
}

/**
 * The handler's dog. It follows him at heel, and it doesn't need to see you: it smells anyone of your
 * side close by, in the dark, through smoke, behind it. It barks and points, which brings the handler
 * (and anyone else who hears it); then it runs you down and bites.
 */
class DogBrain(val handler: Actor) : Brain() {
    var target: Actor? = null
        private set
    private var scent: Actor? = null
    private var pointing = 0f
    private var barkCd = 0f
    private var biteCd = 0f
    private var sniffTimer = 0f

    override val alerted get() = target != null

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        barkCd -= dt
        biteCd -= dt
        if (a.stunTimer > 0f) {
            stunnedWobble(w, a, dt)
            return
        }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        sniffTimer -= dt
        if (sniffTimer <= 0f) {
            sniffTimer = 0.2f
            scent = w.actors.filter { it.active && it.team != a.team }
                .filter { val d = dist(it.x, it.y, a.x, a.y); d < SCENT && (d < 3.5f || w.map.lineClear(a.x, a.y, it.x, it.y, Block.SIGHT)) }
                .minByOrNull { dist2(it.x, it.y, a.x, a.y) }
        }
        target?.let { t -> if (!t.active) target = null }
        val t = target
        if (t != null) { attack(w, a, t, dt); return }
        val s = scent
        val hb = handler.brain as? EnemyBrain
        if (s != null) {
            // Point and bark until the handler's on it, or they come too close, or he's gone.
            a.facing = turnTowards(a.facing, atan2(s.y - a.y, s.x - a.x), 8f * dt)
            bark(w, a)
            if (pointing == 0f && hb != null && handler.alive && !hb.alerted) hb.onAlarm(w, handler, s.x, s.y, respond = true)
            pointing += dt
            if (pointing > POINT_TIME || dist(a.x, a.y, s.x, s.y) < 4f || !handler.active || hb?.alerted == true) {
                target = s
                a.emote(Emote.ALERT, w.time)
            }
            return
        }
        pointing = 0f
        // At heel.
        if (handler.active && dist(a.x, a.y, handler.x, handler.y) > HEEL) {
            val far = dist(a.x, a.y, handler.x, handler.y) > 4f
            a.sprinting = far
            navigate(w, a, handler.x, handler.y, if (far) 4.5f else 2.2f, dt)
        } else if (handler.active) {
            a.facing = turnTowards(a.facing, handler.facing, 3f * dt)
        }
    }

    private fun attack(w: World, a: Actor, t: Actor, dt: Float) {
        a.sprinting = true
        val d = dist(a.x, a.y, t.x, t.y)
        if (d > BITE_REACH) {
            navigate(w, a, t.x, t.y, RUN, dt)
            if (w.rnd.nextFloat() < dt * 0.8f) bark(w, a)
            return
        }
        a.facing = turnTowards(a.facing, atan2(t.y - a.y, t.x - a.x), 10f * dt)
        if (biteCd > 0f) return
        biteCd = 0.9f
        val nx = (t.x - a.x) / max(d, 0.05f)
        val ny = (t.y - a.y) / max(d, 0.05f)
        w.sound(SoundId.BITE, t.x, t.y)
        t.stunTimer = max(t.stunTimer, 0.35f)
        w.applyDamage(t, BITE, a, nx, ny, zone = if (w.rnd.nextFloat() < 0.6f) HitZone.LEG else HitZone.ARM)
    }

    private fun bark(w: World, a: Actor) {
        if (barkCd > 0f) return
        barkCd = 1.1f + w.rnd.nextFloat() * 0.5f
        w.sound(SoundId.BARK, a.x, a.y)
        a.emote(Emote.ALERT, w.time)
        w.emitNoise(a.x, a.y, BARK_RANGE, NoiseKind.SHOUT, a)
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        if (src.team != a.team) target = src
    }

    companion object {
        /** How far it smells someone. */
        const val SCENT = 9f
        const val HEEL = 1.4f
        /** Seconds it points and barks before going for them on its own. */
        const val POINT_TIME = 2.5f
        const val RUN = 5.2f
        const val BITE_REACH = 0.7f
        const val BITE = 22f
        const val BARK_RANGE = 14f
    }
}
