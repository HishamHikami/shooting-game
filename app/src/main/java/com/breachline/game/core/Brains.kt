package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

abstract class Brain {
    open fun update(w: World, a: Actor, dt: Float) {}
    open fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {}
    open fun onDamaged(w: World, a: Actor, src: Actor) {}

    /** 0..1 suspicion, shown above hostiles. */
    var awareness = 0f
    open val alerted: Boolean get() = false

    private var path: IntArray? = null
    private var pathIdx = 0
    private var navGoal = -1
    private var repath = 0f
    private var stuck = 0f

    fun resetNav() {
        path = null
        navGoal = -1
    }

    /**
     * Walks along an A* route towards (gx, gy). Returns true once there.
     * When [faceMove] is set the actor turns to look where it walks.
     */
    fun navigate(w: World, a: Actor, gx: Float, gy: Float, speed: Float, dt: Float, faceMove: Boolean = true): Boolean {
        if (dist(a.x, a.y, gx, gy) < 0.35f) return true
        val m = w.map
        val gtx = floor(gx).toInt()
        val gty = floor(gy).toInt()
        val goal = gty * m.w + gtx
        repath -= dt
        if (goal != navGoal || repath <= 0f || path == null) {
            path = w.paths.find(floor(a.x).toInt(), floor(a.y).toInt(), gtx, gty)
            pathIdx = 0
            navGoal = goal
            repath = 1.2f
        }
        val p = path ?: return true
        var tx = gx
        var ty = gy
        while (pathIdx < p.size) {
            val last = pathIdx == p.size - 1
            val wx = if (last) gx else (p[pathIdx] % m.w) + 0.5f
            val wy = if (last) gy else (p[pathIdx] / m.w) + 0.5f
            if (dist(a.x, a.y, wx, wy) < 0.3f) { pathIdx++; continue }
            tx = wx; ty = wy
            break
        }
        // Skip a waypoint when the next one is directly reachable: smoother, less robotic walking.
        if (pathIdx + 1 < p.size) {
            val n = p[pathIdx + 1]
            val nx = (n % m.w) + 0.5f
            val ny = (n / m.w) + 0.5f
            if (m.tile(n % m.w, n / m.w) != Tile.DOOR && m.tile(p[pathIdx] % m.w, p[pathIdx] / m.w) != Tile.DOOR &&
                w.clearPath(a.x, a.y, nx, ny, a.radius * 0.9f)) {
                pathIdx++
                tx = nx; ty = ny
            }
        }
        val dx = tx - a.x
        val dy = ty - a.y
        val len = hypot(dx, dy)
        if (len < 1e-4f) return pathIdx >= p.size
        val step = min(len, speed * dt)
        val bx = a.x
        val by = a.y
        w.moveActor(a, dx / len * step, dy / len * step)
        if (faceMove) a.facing = turnTowards(a.facing, atan2(dy, dx), 7f * dt)
        if (dist(bx, by, a.x, a.y) < step * 0.2f) {
            stuck += dt
            if (stuck > 1.0f) {
                stuck = 0f
                repath = 0f
                w.moveActor(a, (w.rnd.nextFloat() - 0.5f) * 0.2f, (w.rnd.nextFloat() - 0.5f) * 0.2f)
            }
        } else stuck = 0f
        return false
    }

    private var warnedOf: Grenade? = null

    /** Runs from a live frag nearby. Returns true while dodging. */
    protected fun dodgeGrenade(w: World, a: Actor, dt: Float): Boolean {
        val g = w.dangerousGrenade(a.x, a.y) ?: return false
        if (g !== warnedOf) {
            warnedOf = g
            w.say(a, if (a.team == w.playerTeam) VoiceLine.GRENADE else VoiceLine.H_GRENADE, 0.9f, 0f)
        }
        var dx = a.x - g.x
        var dy = a.y - g.y
        val len = hypot(dx, dy).coerceAtLeast(0.01f)
        dx /= len; dy /= len
        a.sprinting = true
        a.facing = turnTowards(a.facing, atan2(dy, dx), 8f * dt)
        w.moveActor(a, dx * 4.2f * dt, dy * 4.2f * dt)
        resetNav()
        return true
    }

    /** Bots pick a fire mode like a person would: single far away, bursts at mid range, auto up close. */
    protected fun shotsFor(w: World, a: Actor, d: Float): Int {
        val ws = a.weapon
        if (ws.spec.modes.size < 2) return 1
        ws.mode = when {
            d > 11f -> FireMode.SINGLE
            d > 6f -> FireMode.BURST
            else -> FireMode.AUTO
        }
        return when (ws.mode) {
            FireMode.SINGLE -> 1
            FireMode.BURST -> 3
            FireMode.AUTO -> 5 + w.rnd.nextInt(4)
        }
    }

    protected fun stunnedWobble(w: World, a: Actor, dt: Float) {
        a.facing += (w.rnd.nextFloat() - 0.5f) * 6f * dt
        w.moveActor(a, cos(a.facing) * 0.4f * dt, sin(a.facing) * 0.4f * dt)
    }
}

/**
 * A guard. [patrols] lets a posted guard wander near its post; a [route] makes it walk those points round
 * and round. When something happens, only a few of the nearest guards go to look, each to a different
 * spot around it and setting off at slightly different moments; the rest hold their ground and watch
 * that way, so they never arrive as one crowd.
 */
class EnemyBrain(
    private val homeX: Float,
    private val homeY: Float,
    private val patrols: Boolean,
    private val route: List<Pair<Float, Float>>? = null,
) : Brain() {
    enum class State { PATROL, INVESTIGATE, COMBAT, SEARCH }

    var state = State.PATROL
        private set
    override val alerted get() = state == State.COMBAT

    /** Who they're fighting, or null when not in combat. */
    val hunting: Actor? get() = if (state == State.COMBAT) target else null
    /** Whether they can see who they're fighting right now. */
    val seesTarget get() = state == State.COMBAT && targetVisible
    /** Seconds until they finish radioing the alarm in; 0 when they aren't calling it in. */
    var radioTimer = 0f
        private set

    private var target: Actor? = null
    private var lastKnownX = 0f
    private var lastKnownY = 0f
    private var lostTimer = 0f
    private var reaction = 0f
    private var burstLeft = 0
    private var burstPause = 0f
    private var inaccuracy = 0f
    private var strafeTimer = 0f
    private var strafeDir = 0f
    private var perceiveTimer = 0f
    private var targetVisible = false
    private var suspectX = 0f
    private var suspectY = 0f

    private var goalX = homeX
    private var goalY = homeY
    private var urgent = false
    private var waitTimer = 1f + homeX % 3f
    private var lookAngle = Float.NaN
    private var searchTimer = 0f
    private var searchBase = 0f
    private var everAlerted = false
    /** Waiting a moment before setting off to look (so responders don't move in step). */
    private var setOff = 0f
    /** Holding the post and watching a spot instead of going there. */
    private var watchX = 0f
    private var watchY = 0f
    private var watchTimer = 0f
    private var routeIdx = 0

    // ---- in a fight: how they move between shooting, cover and falling back

    enum class Tactic { ENGAGE, TO_COVER, HIDE, PEEK, FALL_BACK }
    /** What they're doing in a fight: out shooting, going to cover, hidden, popping out, or falling back. */
    var tactic = Tactic.ENGAGE
        private set
    private var tacticTimer = 0f
    /** Where they hide, and where they shoot from (the same spot behind low cover; a step aside at a wall). */
    private var hideX = 0f
    private var hideY = 0f
    private var peekX = 0f
    private var peekY = 0f
    private var lowCover = false
    /** Times they've popped out from this spot; after a few they push up, move or stay, by temperament. */
    private var peeks = 0
    private var decideTimer = 0f
    /** How keen this guard is to push forward rather than hold (0.25..0.75, fixed per guard). */
    private val aggression = 0.25f + (((homeX * 7f + homeY * 13f).toInt() % 50 + 50) % 50) / 100f

    /** The spot this guard is going to or using as cover (NaN when none), so others pick their own. */
    val coverSpotX get() = if (tactic == Tactic.ENGAGE) Float.NaN else hideX
    val coverSpotY get() = if (tactic == Tactic.ENGAGE) Float.NaN else hideY

    /** Whether this guard is on its way to (or chasing someone near) a spot within [r] of (x, y). */
    fun headingFor(x: Float, y: Float, r: Float): Boolean = when (state) {
        State.INVESTIGATE -> urgent && dist(goalX, goalY, x, y) < r
        State.COMBAT -> !targetVisible && dist(lastKnownX, lastKnownY, x, y) < r
        else -> false
    }

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        if (a.stunTimer > 0f) {
            stunnedWobble(w, a, dt)
            return
        }
        // Calling it in takes a few seconds: kill them first and nobody else knows.
        if (radioTimer > 0f) {
            radioTimer -= dt
            if (radioTimer <= 0f) {
                radioTimer = 0f
                if (state == State.COMBAT) w.raiseAlarm(a, lastKnownX, lastKnownY) else w.raiseAlarm(a, a.x, a.y)
            }
        }
        if (dodgeGrenade(w, a, dt)) return
        perceiveTimer -= dt
        if (perceiveTimer <= 0f) {
            perceiveTimer = 0.1f
            perceive(w, a, 0.1f)
        }
        when (state) {
            State.COMBAT -> combat(w, a, dt)
            State.INVESTIGATE -> {
                if (awareness > 0.3f) {
                    a.facing = turnTowards(a.facing, atan2(suspectY - a.y, suspectX - a.x), 3f * dt)
                } else if (setOff > 0f) {
                    setOff -= dt
                    a.facing = turnTowards(a.facing, atan2(goalY - a.y, goalX - a.x), 4f * dt)
                } else if (navigate(w, a, goalX, goalY, if (urgent) 2.7f else 1.5f, dt)) {
                    enterSearch(w, a)
                }
            }
            State.SEARCH -> {
                searchTimer -= dt
                a.facing = turnTowards(a.facing, searchBase + sin(searchTimer * 1.7f) * 1.3f, 2.5f * dt)
                if (searchTimer <= 0f) {
                    state = State.PATROL
                    waitTimer = 1f
                    resetNav()
                }
            }
            State.PATROL -> patrol(w, a, dt)
        }
    }

    private fun perceive(w: World, a: Actor, step: Float) {
        var best: Actor? = null
        var bestD = Float.MAX_VALUE
        for (t in w.actors) {
            if (!t.alive || t.team == a.team) continue
            if (!w.canSee(a, t, rad(65f), 15f)) continue
            val d = dist(a.x, a.y, t.x, t.y)
            if (t === target) { best = t; bestD = d; break }
            if (d < bestD) { best = t; bestD = d }
        }
        targetVisible = best != null && best === target
        lookForBodies(w, a)
        if (state == State.COMBAT) {
            if (best != null) {
                if (target == null || !target!!.alive) target = best
                if (best === target) {
                    lastKnownX = best.x
                    lastKnownY = best.y
                    lostTimer = 0f
                    targetVisible = true
                }
            }
            return
        }
        if (best == null) {
            awareness = max(0f, awareness - 0.15f * step)
            return
        }
        var rate = when {
            bestD < 3f -> 4f
            bestD < 7f -> 1.8f
            else -> 0.9f
        }
        if (best.crouching) rate *= 0.55f
        if (best.prone) rate *= 0.3f
        if (best.sprinting) rate *= 1.3f
        if (best.inCover && !best.peeking) rate *= 0.5f // pressed flat against the wall
        if (state != State.PATROL || everAlerted) rate *= 1.8f
        val off = kotlin.math.abs(angleDiff(a.facing, atan2(best.y - a.y, best.x - a.x)))
        if (off > rad(40f)) rate *= 0.6f
        awareness += rate * step
        suspectX = best.x
        suspectY = best.y
        if (awareness >= 1f) {
            enterCombat(w, a, best)
        } else if (awareness > 0.3f && state == State.PATROL) {
            state = State.INVESTIGATE
            goalX = best.x; goalY = best.y
            urgent = false
            setOff = 0f
            resetNav()
        }
    }

    /** A fallen comrade in view: go and look, and radio it in. */
    private fun lookForBodies(w: World, a: Actor) {
        for (b in w.actors) {
            if (b.alive || b.team != a.team || b.id in w.foundBodies) continue
            if (w.canSee(a, b, rad(65f), 12f)) w.bodyFound(a, b)
        }
    }

    fun onBodyFound(w: World, a: Actor, body: Actor) {
        everAlerted = true
        if (!w.alarm && radioTimer <= 0f) radioTimer = RADIO_TIME * w.difficulty.reaction
        if (state != State.COMBAT) investigate(w, a, body.x, body.y, true, 0.5f, spread = false)
    }

    /** The alarm is up: everyone is on edge; a few of the nearest go to look, the rest hold and watch. */
    fun onAlarm(w: World, a: Actor, x: Float, y: Float) {
        everAlerted = true
        radioTimer = 0f
        if (state == State.COMBAT) return
        if (dist(a.x, a.y, x, y) < 22f && w.isNearestResponder(a, x, y)) investigate(w, a, x, y, true, 0.5f)
        else watch(x, y, 30f)
    }

    /** Stay at the post, facing the trouble. */
    private fun watch(x: Float, y: Float, time: Float) {
        if (state == State.INVESTIGATE) return
        watchX = x; watchY = y
        watchTimer = time
        state = State.PATROL
        waitTimer = 0f
        resetNav()
    }

    private fun enterCombat(w: World, a: Actor, t: Actor) {
        target = t
        lastKnownX = t.x
        lastKnownY = t.y
        lostTimer = 0f
        awareness = 1f
        if (state == State.COMBAT) return
        state = State.COMBAT
        reaction = (if (a.role == Role.SHOTGUNNER) 0.3f else 0.4f + w.rnd.nextFloat() * 0.3f) * w.difficulty.reaction
        inaccuracy = rad(6f)
        burstLeft = 0
        burstPause = 0f
        resetNav()
        tactic = Tactic.ENGAGE
        decideTimer = 0.3f + w.rnd.nextFloat() * 0.6f
        if (t.team == w.playerTeam) w.stats.alerts++
        everAlerted = true
        if (!w.alarm && radioTimer <= 0f) radioTimer = RADIO_TIME * w.difficulty.reaction
        w.emitNoise(a.x, a.y, 9f, NoiseKind.SHOUT, a)
        w.say(a, VoiceLine.SPOTTED, 0.8f, 0f)
    }

    companion object {
        /** Seconds a guard needs to radio the alarm in after spotting you or finding a body. */
        const val RADIO_TIME = 3f
        /** At most this many guards go to look at the same thing; the rest hold and watch. */
        const val MAX_RESPONDERS = 3
        /** Below this share of health a guard falls back rather than fights in the open. */
        const val HURT = 0.45f
    }

    private fun enterSearch(w: World, a: Actor) {
        if (everAlerted) w.say(a, VoiceLine.SEARCH, 0.6f)
        state = State.SEARCH
        searchTimer = 3.5f
        searchBase = a.facing
    }

    private fun combat(w: World, a: Actor, dt: Float) {
        val t = target
        if (t == null || !t.alive) {
            target = null
            leaveCoverPose(a)
            tactic = Tactic.ENGAGE
            enterSearch(w, a)
            return
        }
        val d = dist(a.x, a.y, t.x, t.y)
        if (targetVisible) lostTimer = 0f else lostTimer += dt
        when (tactic) {
            Tactic.ENGAGE -> engage(w, a, t, d, dt)
            Tactic.TO_COVER, Tactic.FALL_BACK -> {
                // Run for it: a hurt guard just runs; otherwise they keep shooting on the move.
                val falling = tactic == Tactic.FALL_BACK
                a.sprinting = falling
                leaveCoverPose(a)
                val shooting = targetVisible && !falling
                if (shooting) shoot(w, a, t, d, dt, rad(3f))
                if (navigate(w, a, hideX, hideY, if (falling) 3.6f else 2.8f, dt, faceMove = !shooting)) {
                    tactic = Tactic.HIDE
                    tacticTimer = if (falling) 3f + w.rnd.nextFloat() * 2f else 0.8f + w.rnd.nextFloat() * 1.2f
                    peeks = 0
                }
                if (tacticTimer > -20f) tacticTimer -= dt
                if (tacticTimer < -8f) tactic = Tactic.ENGAGE // couldn't get there: just fight
            }
            Tactic.HIDE -> {
                // Down behind it, facing the trouble; reload while hidden.
                coverPose(a, hidden = true)
                a.facing = turnTowards(a.facing, atan2(lastKnownY - a.y, lastKnownX - a.x), 4f * dt)
                if (a.weapon.mag < a.weapon.spec.magSize / 2 && !a.reloading) w.startReload(a)
                maybeThrow(w, a, t, dt)
                tacticTimer -= dt
                if (d < 2.5f && targetVisible) { tactic = Tactic.ENGAGE; leaveCoverPose(a) } // they're right on top of us
                else if (tacticTimer <= 0f && !a.reloading) {
                    // Out again to shoot, or after a few rounds, move: push up, or leave cover to hunt.
                    val hurt = a.hp < a.maxHp * HURT
                    if (peeks >= 2 + (if (hurt) 3 else 0) && w.rnd.nextFloat() < aggression && !hurt) {
                        if (!takeCover(w, a, t, closer = true)) { tactic = Tactic.ENGAGE; leaveCoverPose(a) }
                    } else if (lostTimer > 6f + (1f - aggression) * 6f) {
                        tactic = Tactic.ENGAGE; leaveCoverPose(a) // they've gone quiet: go and look
                    } else {
                        tactic = Tactic.PEEK
                        tacticTimer = 0.9f + w.rnd.nextFloat() * 1.3f * (if (hurt) 0.5f else 1f)
                        peeks++
                    }
                }
            }
            Tactic.PEEK -> {
                coverPose(a, hidden = false)
                if (!lowCover && dist(a.x, a.y, peekX, peekY) > 0.3f) navigate(w, a, peekX, peekY, 2.2f, dt, faceMove = false)
                if (targetVisible) shoot(w, a, t, d, dt, 0f)
                else a.facing = turnTowards(a.facing, atan2(lastKnownY - a.y, lastKnownX - a.x), 4f * dt)
                tacticTimer -= dt
                if (tacticTimer <= 0f) {
                    if (!lowCover) navigate(w, a, hideX, hideY, 2.2f, dt)
                    tactic = Tactic.HIDE
                    tacticTimer = 1.0f + w.rnd.nextFloat() * 1.6f
                }
            }
        }
    }

    /** In the open: shoot, close in or keep distance, and now and then decide to take cover or fall back. */
    private fun engage(w: World, a: Actor, t: Actor, d: Float, dt: Float) {
        leaveCoverPose(a)
        decideTimer -= dt
        if (decideTimer <= 0f) {
            decideTimer = 2f + w.rnd.nextFloat() * 2.5f
            if (decide(w, a, t, d)) return
        }
        if (targetVisible) {
            shoot(w, a, t, d, dt, 0f)
            if (a.role == Role.SHOTGUNNER) {
                if (d > 2.2f) {
                    a.sprinting = true
                    navigate(w, a, t.x, t.y, 3.5f, dt, faceMove = false)
                }
            } else if (d > 11f) {
                navigate(w, a, t.x, t.y, 2.6f, dt, faceMove = false)
            } else {
                strafeTimer -= dt
                if (strafeTimer <= 0f) {
                    strafeTimer = 0.6f + w.rnd.nextFloat() * 0.8f
                    strafeDir = (w.rnd.nextInt(3) - 1).toFloat()
                }
                if (strafeDir != 0f) {
                    val want = atan2(t.y - a.y, t.x - a.x)
                    w.moveActor(a, -sin(want) * strafeDir * 1.5f * dt, cos(want) * strafeDir * 1.5f * dt)
                }
            }
        } else {
            maybeThrow(w, a, t, dt)
            if (lostTimer > 0.5f) {
                a.sprinting = a.role == Role.SHOTGUNNER
                // Each to its own side of where they were last seen, not all to the same spot.
                spreadPoint(w, a, lastKnownX, lastKnownY)
                val there = navigate(w, a, spreadX, spreadY, 2.8f, dt)
                if (there || lostTimer > 7f) {
                    enterSearch(w, a)
                    searchTimer = 4f
                    awareness = 0.5f
                }
            }
        }
    }

    /** Pick what to do next in a fight. Returns true if they set off somewhere. */
    private fun decide(w: World, a: Actor, t: Actor, d: Float): Boolean {
        if (a.hp < a.maxHp * HURT) return fallBack(w, a, t)
        if (a.role == Role.SHOTGUNNER) {
            // Blind them, then rush in.
            if (targetVisible && d in 4f..10f && a.flashes > 0 && w.rnd.nextFloat() < 0.6f) throwAt(w, a, t.x, t.y, GrenadeKind.FLASH)
            return false
        }
        // Most of the time a rifleman fights from cover; the keen ones sometimes stay out and press.
        if (w.rnd.nextFloat() < 0.85f - aggression * 0.4f) return takeCover(w, a, t, closer = false)
        return false
    }

    /** Badly hurt: break off and run to cover further away, calling for help. */
    private fun fallBack(w: World, a: Actor, t: Actor): Boolean {
        if (!findCover(w, a, t, minFromTarget = dist(a.x, a.y, t.x, t.y) + 3f, radius = 11f)) return false
        tactic = Tactic.FALL_BACK
        tacticTimer = 0f
        resetNav()
        w.say(a, VoiceLine.COVER_ME, 0.8f, 0f)
        return true
    }

    private fun takeCover(w: World, a: Actor, t: Actor, closer: Boolean): Boolean {
        val dNow = dist(a.x, a.y, t.x, t.y)
        val ok = if (closer) findCover(w, a, t, maxFromTarget = dNow - 2.5f, minFromTarget = 3f, radius = 8f)
        else findCover(w, a, t, minFromTarget = 3.5f, radius = 6.5f)
        if (!ok) return false
        tactic = Tactic.TO_COVER
        tacticTimer = 0f
        resetNav()
        return true
    }

    /**
     * Looks for a spot near the guard that bullets from [t] can't reach (behind a wall, crate, vehicle or
     * hedge), not taken by another guard, at the right distance from the target. Prefers spots it can
     * shoot from: over low cover, or by stepping round the edge of a wall.
     */
    private fun findCover(
        w: World, a: Actor, t: Actor, minFromTarget: Float = 0f, maxFromTarget: Float = 99f, radius: Float = 6.5f,
    ): Boolean {
        val m = w.map
        val ax = floor(a.x).toInt()
        val ay = floor(a.y).toInt()
        val r = radius.toInt()
        var best = Float.MAX_VALUE
        for (dy in -r..r) for (dx in -r..r) {
            val x = ax + dx
            val y = ay + dy
            if (!m.tile(x, y).isFloor || m.tile(x, y) == Tile.DOOR) continue
            val cx = x + 0.5f
            val cy = y + 0.5f
            val fromMe = dist(a.x, a.y, cx, cy)
            if (fromMe > radius) continue
            val fromT = dist(t.x, t.y, cx, cy)
            if (fromT < minFromTarget || fromT > maxFromTarget) continue
            if (m.lineClear(t.x, t.y, cx, cy, Block.BULLET)) continue // they can shoot us there
            if (w.coverTaken(a, cx, cy)) continue
            // What hides it: the tile next to it on the target's side.
            val sx = cx + (t.x - cx) / fromT * 0.9f
            val sy = cy + (t.y - cy) / fromT * 0.9f
            val h = m.coverHeight(floor(sx).toInt(), floor(sy).toInt())
            val low = h in 0.5f..1.3f
            var px = cx
            var py = cy
            var canShoot = low
            if (!low) for ((ox, oy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val nx = x + ox; val ny = y + oy
                if (!m.tile(nx, ny).isFloor) continue
                if (m.lineClear(nx + 0.5f, ny + 0.5f, t.x, t.y, Block.BULLET)) { px = nx + 0.5f; py = ny + 0.5f; canShoot = true; break }
            }
            // Running towards them to get there is bad; short trips and spots to shoot from are good.
            val toward = dist(a.x, a.y, t.x, t.y) - fromT
            val score = fromMe * 1.0f + (if (canShoot) 0f else 3f) + (if (toward > 0f && minFromTarget < 4f) toward * 0.4f else 0f) +
                (if (low) 0f else 0.5f)
            if (score < best && w.paths.find(ax, ay, x, y, 400) != null) {
                best = score
                hideX = cx; hideY = cy; peekX = px; peekY = py; lowCover = low
            }
        }
        return best < Float.MAX_VALUE
    }

    /** Ducked behind low cover (hidden) or up to shoot; at a wall they just stand behind it. */
    private fun coverPose(a: Actor, hidden: Boolean) {
        if (lowCover) {
            a.inCover = true
            a.coverLow = true
            a.peeking = !hidden
            a.crouching = hidden
        } else {
            a.crouching = false
            a.inCover = false
        }
    }

    private fun leaveCoverPose(a: Actor) {
        a.inCover = false
        a.peeking = false
        a.crouching = false
    }

    /** Aim at the exposed part of the target and fire in bursts. */
    private fun shoot(w: World, a: Actor, t: Actor, d: Float, dt: Float, extra: Float) {
        // Aim where they're exposed: a head leaning round a corner, not the body behind it.
        val want = atan2(w.headY(t) - a.y, w.headX(t) - a.x)
        a.facing = turnTowards(a.facing, want, 4.5f * dt)
        reaction -= dt
        inaccuracy = max(rad(1f), inaccuracy - rad(3f) * dt)
        if (reaction <= 0f && kotlin.math.abs(angleDiff(a.facing, want)) < 0.12f) {
            if (burstLeft > 0) {
                a.pitch = w.aimPitch(a, t, w.chestHeight(t) - 0.1f)
                if (w.tryFire(a, inaccuracy + extra)) burstLeft--
            } else {
                burstPause -= dt
                if (burstPause <= 0f) {
                    burstLeft = shotsFor(w, a, d)
                    burstPause = 0.35f + w.rnd.nextFloat() * 0.45f
                }
            }
        }
    }

    /**
     * Grenades: a frag or a flashbang at the target (or where they were last seen) when they've ducked out
     * of sight, are hiding behind cover, or now and then from our own cover; only at a sensible distance
     * and when the throw isn't blocked.
     */
    private fun maybeThrow(w: World, a: Actor, t: Actor, dt: Float) {
        if (a.cooldown > 0f || (a.frags <= 0 && a.flashes <= 0)) return
        // When: they ducked out of sight, they're hiding behind something, or we're the ones in cover.
        val worthIt = (lostTimer in 1.0f..8f) || (targetVisible && t.inCover) || tactic == Tactic.HIDE
        if (!worthIt) return
        val tx = if (targetVisible) t.x else lastKnownX
        val ty = if (targetVisible) t.y else lastKnownY
        val d = dist(a.x, a.y, tx, ty)
        if (d < 5f || d > 14f) return
        if (!w.map.lineClear(a.x, a.y, tx, ty, Block.THROWN)) return
        if (w.rnd.nextFloat() > dt * 0.35f) return
        // Flashbangs before pushing in; frags to flush someone out.
        val flash = a.flashes > 0 && (a.frags <= 0 || w.rnd.nextFloat() < 0.5f)
        throwAt(w, a, tx, ty, if (flash) GrenadeKind.FLASH else GrenadeKind.FRAG)
        if (flash && w.rnd.nextFloat() < aggression + 0.2f) {
            // Use the flash: go in while they're blinded.
            tactic = Tactic.ENGAGE
            leaveCoverPose(a)
            decideTimer = 3f
            lostTimer = max(lostTimer, 0.6f)
        }
    }

    private fun throwAt(w: World, a: Actor, x: Float, y: Float, kind: GrenadeKind) {
        if (kind == GrenadeKind.FLASH) a.flashes-- else a.frags--
        val ang = atan2(y - a.y, x - a.x)
        a.facing = ang
        w.throwGrenade(a, kind, dist(a.x, a.y, x, y), ang)
    }

    private fun patrol(w: World, a: Actor, dt: Float) {
        if (watchTimer > 0f) {
            // Back to the post, then keep an eye on where the trouble was.
            watchTimer -= dt
            if (dist(a.x, a.y, homeX, homeY) > 1.2f && route == null) { navigate(w, a, homeX, homeY, 2.2f, dt); return }
            val toward = atan2(watchY - a.y, watchX - a.x)
            a.facing = turnTowards(a.facing, toward + sin(w.time * 0.9f + homeX) * 0.5f, 2.5f * dt)
            return
        }
        if (route != null) { walkRoute(w, a, dt); return }
        if (waitTimer > 0f) {
            waitTimer -= dt
            if (lookAngle.isNaN() || w.rnd.nextFloat() < dt * 0.4f) lookAngle = w.rnd.nextFloat() * TAU
            a.facing = turnTowards(a.facing, lookAngle, 1.4f * dt)
            if (waitTimer <= 0f && patrols) pickPatrolPoint(w)
            if (!patrols && waitTimer <= 0f) waitTimer = 3f + w.rnd.nextFloat() * 3f
            return
        }
        if (navigate(w, a, goalX, goalY, 1.25f, dt)) {
            waitTimer = 2f + w.rnd.nextFloat() * 2.5f
            lookAngle = Float.NaN
        }
    }

    /** Round the route: a short pause and a look about at each point. */
    private fun walkRoute(w: World, a: Actor, dt: Float) {
        val r = route ?: return
        if (waitTimer > 0f) {
            waitTimer -= dt
            if (lookAngle.isNaN()) lookAngle = a.facing + (w.rnd.nextFloat() - 0.5f) * 2f
            a.facing = turnTowards(a.facing, lookAngle, 1.6f * dt)
            return
        }
        val (gx, gy) = r[routeIdx % r.size]
        if (navigate(w, a, gx, gy, 1.25f, dt)) {
            routeIdx = (routeIdx + 1) % r.size
            waitTimer = 1f + w.rnd.nextFloat() * 1.5f
            lookAngle = Float.NaN
        }
    }

    private fun pickPatrolPoint(w: World) {
        val m = w.map
        repeat(8) {
            val x = floor(homeX).toInt() + w.rnd.nextInt(-5, 6)
            val y = floor(homeY).toInt() + w.rnd.nextInt(-4, 5)
            if (m.inBounds(x, y) && m.tile(x, y).isFloor &&
                w.paths.find(floor(homeX).toInt(), floor(homeY).toInt(), x, y, 300) != null) {
                goalX = x + 0.5f
                goalY = y + 0.5f
                resetNav()
                return
            }
        }
        goalX = homeX
        goalY = homeY
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        val fromSquad = source != null && source.team != a.team
        if (state == State.COMBAT) {
            if (!targetVisible && fromSquad && (kind == NoiseKind.SHOT || kind == NoiseKind.KICK)) {
                lastKnownX = x
                lastKnownY = y
                lostTimer = max(lostTimer, 0.6f)
            }
            return
        }
        when (kind) {
            NoiseKind.SHOT, NoiseKind.KICK, NoiseKind.FLASH -> respond(w, a, x, y, 0.6f)
            NoiseKind.SHOUT -> {
                val other = source?.brain as? EnemyBrain
                if (other?.target != null) respond(w, a, other.lastKnownX, other.lastKnownY, 0.7f)
                else respond(w, a, x, y, 0.5f)
            }
            NoiseKind.STEP, NoiseKind.DOOR -> if (fromSquad) {
                awareness = min(0.9f, awareness + 0.3f)
                if (state == State.PATROL) w.say(a, VoiceLine.NOISE, 0.5f)
                investigate(w, a, x, y, false, awareness, spread = false)
            }
        }
    }

    private var spreadX = 0f
    private var spreadY = 0f

    /** This guard's own spot a couple of metres round (x, y), on its own side, reachable from it. */
    private fun spreadPoint(w: World, a: Actor, x: Float, y: Float) {
        spreadX = x; spreadY = y
        val ang = a.id * 2.4f
        val r = 1.6f + (a.id % 3) * 0.9f
        val m = w.map
        for (k in 0 until 6) {
            val tx = x + cos(ang + k * 1.05f) * r
            val ty = y + sin(ang + k * 1.05f) * r
            if (m.tile(floor(tx).toInt(), floor(ty).toInt()).isFloor && m.lineClear(x, y, tx, ty, Block.MOVE)) {
                spreadX = tx; spreadY = ty
                return
            }
        }
    }

    /** Go and look if enough others aren't already on their way; otherwise hold and watch. */
    private fun respond(w: World, a: Actor, x: Float, y: Float, minAwareness: Float) {
        if (state == State.INVESTIGATE && urgent) return
        if (w.respondersNear(x, y, 7f, a) >= MAX_RESPONDERS) {
            everAlerted = true
            awareness = max(awareness, 0.2f)
            watch(x, y, 15f)
        } else investigate(w, a, x, y, true, minAwareness)
    }

    /**
     * Head for (x, y) to look. With [spread], each guard picks its own spot a couple of metres round it
     * (different sides, so they come at it from different directions) and sets off after a short pause.
     */
    private fun investigate(w: World, a: Actor, x: Float, y: Float, urgent: Boolean, minAwareness: Float, spread: Boolean = true) {
        state = State.INVESTIGATE
        if (spread && urgent) {
            spreadPoint(w, a, x, y)
            goalX = spreadX; goalY = spreadY
            setOff = 0.2f + w.rnd.nextFloat() * 1.3f
        } else {
            goalX = x; goalY = y
            setOff = 0f
        }
        watchTimer = 0f
        this.urgent = urgent || this.urgent
        awareness = max(awareness, minAwareness)
        // Hearing gives a place, not a face: walk there instead of staring.
        if (awareness > 0.3f) awareness = 0.29f
        resetNav()
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        val wasFighting = state == State.COMBAT
        enterCombat(w, a, src)
        lastKnownX = src.x
        lastKnownY = src.y
        val want = atan2(src.y - a.y, src.x - a.x)
        a.facing = turnTowards(a.facing, want, 0.8f)
        if (!a.alive) return
        // Hit: badly hurt, they break off; caught in the open, most dive for cover; popping out, they duck.
        when {
            a.hp < a.maxHp * HURT && tactic != Tactic.FALL_BACK -> fallBack(w, a, src)
            tactic == Tactic.PEEK -> { tactic = Tactic.HIDE; tacticTimer = 1.5f + w.rnd.nextFloat() }
            tactic == Tactic.ENGAGE && wasFighting && a.role != Role.SHOTGUNNER && w.rnd.nextFloat() < 0.7f -> takeCover(w, a, src, closer = false)
        }
    }
}

class TeammateBrain(private val slot: Int) : Brain() {
    private var target: Actor? = null
    private var reaction = 0f
    private var burstLeft = 0
    private var burstPause = 0f
    private var perceiveTimer = 0f
    private var glanceAngle = 0f
    private var glanceTimer = 0f

    override val alerted get() = target != null
    val engaged get() = target != null

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        if (a.stunTimer > 0f) {
            stunnedWobble(w, a, dt)
            return
        }
        if (dodgeGrenade(w, a, dt)) return
        perceiveTimer -= dt
        if (perceiveTimer <= 0f) {
            perceiveTimer = 0.1f
            val prev = target
            // Weapons tight while nobody knows you're here: an unsuppressed rifle would give the squad away.
            target = if (!w.weaponsFree) null
            else w.actors.filter { it.alive && it.team != a.team && w.canSee(a, it, PI_F, 14f) }
                .minByOrNull { dist2(a.x, a.y, it.x, it.y) }
            if (target != null && target !== prev) {
                reaction = 0.45f + w.rnd.nextFloat() * 0.3f
                if (prev == null) w.say(a, VoiceLine.CONTACT, 1f, 5f)
            }
        }
        val t = target
        if (t != null) {
            val want = atan2(t.y - a.y, t.x - a.x)
            a.facing = turnTowards(a.facing, want, 6f * dt)
            reaction -= dt
            if (reaction <= 0f && kotlin.math.abs(angleDiff(a.facing, want)) < 0.12f) {
                if (burstLeft > 0) {
                    a.pitch = w.aimPitch(a, t, w.chestHeight(t) - 0.1f)
                    if (w.tryFire(a, rad(2f))) burstLeft--
                } else {
                    burstPause -= dt
                    if (burstPause <= 0f) {
                        burstLeft = shotsFor(w, a, dist(a.x, a.y, t.x, t.y))
                        burstPause = 0.3f + w.rnd.nextFloat() * 0.3f
                    }
                }
            }
        } else if (glanceTimer > 0f) {
            glanceTimer -= dt
            a.facing = turnTowards(a.facing, glanceAngle, 5f * dt)
        }
        follow(w, a, dt, t == null && glanceTimer <= 0f)
    }

    private fun follow(w: World, a: Actor, dt: Float, idle: Boolean) {
        val p = w.player
        if (!p.alive) return
        // Follow your lead: get low when you do.
        a.crouching = p.crouching || p.prone
        val fx = cos(p.facing)
        val fy = sin(p.facing)
        // Formation: one on each flank, a third trailing behind.
        val side = when (slot % 3) { 1 -> -0.9f; 2 -> 0.9f; else -> 0f }
        val back = if (slot % 3 == 0) 2.4f else 1.5f
        var sx = p.x - fx * back - fy * side
        var sy = p.y - fy * back + fx * side
        val m = w.map
        if (!m.tile(floor(sx).toInt(), floor(sy).toInt()).isFloor || !m.lineClear(p.x, p.y, sx, sy, Block.MOVE)) {
            sx = p.x - fx * 1.2f
            sy = p.y - fy * 1.2f
            if (!m.tile(floor(sx).toInt(), floor(sy).toInt()).isFloor || !m.lineClear(p.x, p.y, sx, sy, Block.MOVE)) {
                sx = p.x; sy = p.y
            }
        }
        val dp = dist(a.x, a.y, p.x, p.y)
        val ds = dist(a.x, a.y, sx, sy)
        if (dp > 2.2f || ds > 1.0f) {
            var speed = if (dp > 5f) 4.2f else 3.0f
            if (!idle && target != null) speed *= 0.6f
            if (a.crouching) speed = min(speed, 1.7f)
            // Only run (loud, and kicks doors) once the shooting has started or you're running too.
            a.sprinting = dp > 6f && target == null && !a.crouching && (w.weaponsFree || p.sprinting)
            if (!a.sprinting && !a.crouching) speed = min(speed, 3.0f)
            navigate(w, a, sx, sy, speed, dt, faceMove = idle && dp > 2.5f)
        } else if (idle) {
            // Cover the flank on your side, like a real squad.
            a.facing = turnTowards(a.facing, p.facing + side * 0.6f, 3f * dt)
        }
    }

    override fun onNoise(w: World, a: Actor, x: Float, y: Float, kind: NoiseKind, source: Actor?) {
        if (target != null || source == null || source.team == a.team) return
        if (kind == NoiseKind.SHOT || kind == NoiseKind.SHOUT || kind == NoiseKind.KICK) {
            glanceAngle = atan2(y - a.y, x - a.x)
            glanceTimer = 1.5f
        }
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        if (target == null && w.map.lineClear(a.x, a.y, src.x, src.y, Block.SIGHT)) {
            target = src
            reaction = 0.3f
        } else if (target == null) {
            glanceAngle = atan2(src.y - a.y, src.x - a.x)
            glanceTimer = 2f
        }
    }
}
