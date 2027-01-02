package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What a crate, door or thin wall costs as cover (rounds come through it), in metres of walking. */
private const val SOFT_COVER = 4f
/** How long a blind burst round the edge of cover shows him. */
private const val BLIND_TIME = 0.45f

/**
 * Someone at the Base, off duty: walks to where they're going ([goTo]) at an easy pace and stays there,
 * facing the way the spot faces (the table, the ring, the river), or whoever is talking to them.
 */
class HomeBrain : Brain() {
    var tx = Float.NaN
        private set
    var ty = 0f
        private set
    private var face = 0f
    var arrived = true
        private set
    /** Turned to face them (Command, in a conversation). */
    var lookAt: Actor? = null
    /** Walking a little faster (out of the gate, back in). */
    var hurry = false
    /** In a conversation: stays where they are (facing [lookAt]) until it's over, then walks on. */
    var hold = false

    fun goTo(x: Float, y: Float, faceTo: Float) {
        tx = x; ty = y; face = faceTo; arrived = false
        resetNav()
    }

    override fun update(w: World, a: Actor, dt: Float) {
        if (tx.isNaN() && lookAt == null) return
        if (!arrived && !hold && !tx.isNaN()) {
            if (navigate(w, a, tx, ty, if (hurry) 2.4f else 1.6f, dt, far = true)) arrived = true
            return
        }
        val target = lookAt?.let { kotlin.math.atan2(it.y - a.y, it.x - a.x) } ?: face
        a.facing = turnTowards(a.facing, target, 5f * dt)
    }
}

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
    fun navigate(w: World, a: Actor, gx0: Float, gy0: Float, speed: Float, dt: Float, faceMove: Boolean = true, around: Int = -1, far: Boolean = false): Boolean {
        // On another floor: make for the lift or stairs on the way (and ride it once there).
        val via = w.floors.waypoint(a, gx0, gy0)
        val gx = via?.first ?: gx0
        val gy = via?.second ?: gy0
        if (via == null && !w.floors.same(a.x, a.y, gx0, gy0)) return true
        if (dist(a.x, a.y, gx, gy) < 0.35f) return via == null
        val m = w.map
        val gtx = floor(gx).toInt()
        val gty = floor(gy).toInt()
        val goal = gty * m.w + gtx
        repath -= dt
        if (goal != navGoal || repath <= 0f || path == null) {
            // Making for a lift can be a long walk across a big map: search further.
            path = w.paths.find(floor(a.x).toInt(), floor(a.y).toInt(), gtx, gty, if (via != null || around >= 0 || far) 40000 else 6000, ducts = a.team == w.playerTeam,
                around = if (around >= 0) w.roofs.building else null, aroundId = around)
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
                w.clearPath(a.x, a.y, nx, ny, a.radius * 0.9f) && !crossesHazard(m, a.x, a.y, nx, ny)) {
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

    /** Does the straight line from (ax, ay) to (bx, by) cross a burning or live tile? */
    private fun crossesHazard(m: GameMap, ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        val d = dist(ax, ay, bx, by)
        if (d < 1e-3f) return false
        var hit = false
        m.forEachOnRay(ax, ay, (bx - ax) / d, (by - ay) / d, d) { tx, ty -> if (m.hazard[ty * m.w + tx]) hit = true }
        return hit
    }

    private var warnedAt = -99f

    // Fighting from cover: a spot hidden from the target, one to lean out from, and which we're at.
    protected var coverX = -1f
        private set
    protected var coverY = -1f
        private set
    private var peekX = -1f
    private var peekY = -1f
    private var coverFor: Actor? = null
    /** Where the target was when the cover was picked: if they move round it, it's time for new cover. */
    private var coverTx = 0f
    private var coverTy = 0f
    /** After finding no cover, don't look again straight away. */
    private var coverRetry = 0f
    private var exposedCheck = 0f
    protected var peeking = false
        private set
    private var phaseTimer = 0f
    /** The spots beside this cover to lean out from (up to 4: either side, near and far), and the one in use. */
    private val peekXs = FloatArray(4)
    private val peekYs = FloatArray(4)
    private var peekN = 0
    private var peekIdx = 0
    /** This lean-out is a blind one: a quick burst round the edge without really looking (see [blindFire]). */
    protected var blindPeek = false
        private set
    /** The last spot [findCover] picked without taking it (for [hidingSpot]). */
    private var foundX = -1f
    private var foundY = -1f
    /** True while fighting from cover (behind it or leaning out). */
    val inCover get() = coverFor != null && coverX >= 0f

    /** Head down behind the cover for [seconds] (hit, or rounds coming close): no leaning out till then. */
    fun duck(seconds: Float) {
        if (!inCover) return
        if (peeking) { peeking = false; blindPeek = false }
        phaseTimer = max(phaseTimer, seconds)
    }

    /** A mate's reloading: lean out and keep watching for [seconds] so he isn't caught with an empty gun. */
    fun holdPeek(seconds: Float, a: Actor) {
        if (!inCover || a.reloading) return
        peeking = true
        blindPeek = false
        phaseTimer = max(phaseTimer, seconds)
    }

    /** Pinned behind cover: stick the gun round the edge and fire a wild burst, barely showing. */
    fun blindFire() {
        if (!inCover || peeking) return
        peeking = true
        blindPeek = true
        phaseTimer = BLIND_TIME
    }

    fun dropCover() {
        coverFor = null
        coverX = -1f
        coverRetry = 0f
    }

    /**
     * Fights [t] from cover near (ax, ay): hides behind something that stops bullets, then leans out to
     * a spot with a clear shot, and back again. Picks new cover when the target moves round this one
     * (hiding behind it no longer hides you). Returns false if there's no cover nearby.
     */
    protected fun takeCover(w: World, a: Actor, t: Actor, ax: Float, ay: Float, dt: Float): Boolean {
        coverRetry -= dt
        exposedCheck -= dt
        var refind = coverFor !== t || coverX < 0f || dist(t.x, t.y, coverTx, coverTy) > 3f
        // Outflanked: from the hiding spot there's a clear line to them.
        if (!refind && !peeking && exposedCheck <= 0f && dist(a.x, a.y, coverX, coverY) < 0.4f) {
            exposedCheck = 0.5f
            refind = w.map.lineClear(coverX, coverY, t.x, t.y, Block.BULLET)
        }
        if (refind) {
            if (coverRetry > 0f && coverFor === t) return false
            coverFor = t
            coverTx = t.x
            coverTy = t.y
            if (!findCover(w, a, t, ax, ay)) {
                coverX = -1f
                coverRetry = 1f
                return false
            }
            peeking = false
            phaseTimer = 0.8f
        }
        // Out of rounds while leaning out: straight back behind it to reload.
        if (peeking && a.reloading) { peeking = false; blindPeek = false; phaseTimer = max(phaseTimer, 0.3f) }
        phaseTimer -= dt
        if (phaseTimer <= 0f) {
            // Stay down while reloading; otherwise alternate. A careful man takes short looks and stays
            // down longer; a careless one hangs out there.
            val c = a.traits.caution
            peeking = !peeking && !a.reloading
            blindPeek = false
            phaseTimer = if (peeking) (1.6f + w.rnd.nextFloat() * 0.8f) * (1f - 0.35f * c) else (0.9f + w.rnd.nextFloat() * 0.6f) * (1f + 0.4f * c)
            // Not out of the same spot every time: after being shot at always, otherwise now and then (a
            // careful man more often), he leans out from the other side or further along.
            if (peeking && peekN > 1 && (a.timeSinceHit < 2.5f || w.time < a.pinnedUntil || w.rnd.nextFloat() < 0.3f + 0.4f * c)) {
                peekIdx = (peekIdx + 1 + w.rnd.nextInt(peekN - 1)) % peekN
                peekX = peekXs[peekIdx]; peekY = peekYs[peekIdx]
            }
        }
        val (gx, gy) = if (peeking) peekX to peekY else coverX to coverY
        a.crouching = true
        val dd = dist(a.x, a.y, gx, gy)
        // The last few centimetres too (the walk stops a little short): half a step off, the edge of it may not hide you.
        if (dd > 0.35f) navigate(w, a, gx, gy, 2.8f, dt, faceMove = false)
        else if (dd > 0.05f) w.moveActor(a, (gx - a.x) / dd * min(dd, 2.8f * dt), (gy - a.y) / dd * min(dd, 2.8f * dt))
        return true
    }

    /** A spot near (ax, ay) hidden from [t], or null if there's none ([nearAnchor]: the nearest to (ax, ay), not to us). */
    protected fun hidingSpot(w: World, a: Actor, t: Actor, ax: Float, ay: Float, nearAnchor: Boolean = false): Pair<Float, Float>? {
        return if (findCover(w, a, t, ax, ay, commit = false, nearAnchor = nearAnchor)) foundX to foundY else null
    }

    /**
     * Cover near (ax, ay) from [t]: somewhere hidden from them, hugging something solid, with a spot beside it
     * to lean out from. Solid walls beat crates and thin walls (rounds come through those); never in a
     * doorway. With [commit] it becomes our cover; without, it's only looked for ([foundX], [foundY]).
     */
    private fun findCover(w: World, a: Actor, t: Actor, ax: Float, ay: Float, commit: Boolean = true, nearAnchor: Boolean = false): Boolean {
        val m = w.map
        var best = Float.MAX_VALUE
        val cx = floor(ax).toInt()
        val cy = floor(ay).toInt()
        var bx = -1f; var by = -1f
        val qx = FloatArray(4); val qy = FloatArray(4); var qn = 0
        val bqx = FloatArray(4); val bqy = FloatArray(4); var bqn = 0
        for (ty in cy - 4..cy + 4) for (tx in cx - 4..cx + 4) {
            if (!m.tile(tx, ty).isFloor || m.tile(tx, ty) == Tile.DOOR || m.hazard.getOrElse(ty * m.w + tx) { true }) continue
            val x = tx + 0.5f
            val y = ty + 0.5f
            val dt = dist(x, y, t.x, t.y)
            if (dt < 3f) continue
            // Not a spot a mate is already using.
            if (w.actors.any { it !== a && it.alive && it.team == a.team && dist(it.x, it.y, x, y) < 0.8f }) continue
            // Hidden: something solid between here and them, close by (hugging it).
            val dx = (t.x - x) / dt
            val dy = (t.y - y) / dt
            val hit = m.castRay(x, y, dx, dy, dt, Block.BULLET)
            if (hit >= dt || hit > 1.6f) continue
            // Rounds punch through crates, doors, vans and thin walls: those are worse than a real wall.
            val soft = w.penetrationCost(m.hitTileX, m.hitTileY) < 1.5f
            // And spots next to it with a clear shot, to lean out to: either side, near and a step further.
            qn = 0
            for ((ox, oy) in listOf(-dy to dx, dy to -dx)) {
                for (k in listOf(0.8f, 1.2f)) {
                    val sx = x + ox * k
                    val sy = y + oy * k
                    val stx = floor(sx).toInt(); val sty = floor(sy).toInt()
                    if (m.blocks(stx, sty, Block.MOVE) || m.tile(stx, sty) == Tile.DOOR) continue
                    if (m.lineClear(sx, sy, t.x, t.y, Block.BULLET)) { qx[qn] = sx; qy[qn] = sy; qn++ }
                }
            }
            if (qn == 0) continue
            // Close to us (or, looking for the next cover along, close to that spot).
            val score = (if (nearAnchor) dist(ax, ay, x, y) + dist(a.x, a.y, x, y) * 0.2f else dist(a.x, a.y, x, y) + dist(ax, ay, x, y) * 0.5f) +
                (if (soft) SOFT_COVER else 0f)
            if (score < best) {
                best = score
                bx = x; by = y
                bqn = qn
                for (i in 0 until qn) { bqx[i] = qx[i]; bqy[i] = qy[i] }
            }
        }
        if (best == Float.MAX_VALUE) return false
        foundX = bx; foundY = by
        if (commit) {
            coverX = bx; coverY = by
            peekN = bqn
            for (i in 0 until bqn) { peekXs[i] = bqx[i]; peekYs[i] = bqy[i] }
            peekIdx = 0
            peekX = bqx[0]; peekY = bqy[0]
        }
        return true
    }

    /** Runs from a live frag, or a barrel or gas bottle about to blow. Returns true while dodging. */
    protected fun dodgeGrenade(w: World, a: Actor, dt: Float): Boolean {
        val (gx, gy) = w.danger(a.x, a.y) ?: return false
        if (w.time - warnedAt > 3f) {
            warnedAt = w.time
            w.say(a, if (a.team == w.playerTeam) VoiceLine.GRENADE else VoiceLine.H_GRENADE, 0.9f, 0f)
        }
        var dx = a.x - gx
        var dy = a.y - gy
        val len = hypot(dx, dy).coerceAtLeast(0.01f)
        dx /= len; dy /= len
        a.sprinting = true
        a.facing = turnTowards(a.facing, atan2(dy, dx), 8f * dt)
        w.moveActor(a, dx * 4.2f * dt, dy * 4.2f * dt)
        resetNav()
        return true
    }

    private var waterX = -1f
    private var waterY = -1f

    /**
     * On fire: nobody stands and fights. Run for the nearest water if there's some close by, otherwise
     * just run (it burns out after a few seconds). Returns true while panicking.
     */
    protected fun burningPanic(w: World, a: Actor, dt: Float): Boolean {
        if (a.burning <= 0f) { waterX = -1f; return false }
        if (waterX < 0f) {
            val m = w.map
            var best = Float.MAX_VALUE
            val cx = floor(a.x).toInt()
            val cy = floor(a.y).toInt()
            for (ty in cy - 9..cy + 9) for (tx in cx - 9..cx + 9) {
                if (m.tile(tx, ty) != Tile.PUDDLE) continue
                val d = dist2(a.x, a.y, tx + 0.5f, ty + 0.5f)
                if (d < best) { best = d; waterX = tx + 0.5f; waterY = ty + 0.5f }
            }
            if (waterX < 0f) { waterX = 0f; waterY = 0f }
            if (a.team != w.playerTeam) w.say(a, VoiceLine.H_HIT, 0.8f, 1.5f) else w.say(a, VoiceLine.HIT, 0.8f, 1.5f)
        }
        a.sprinting = true
        if (waterX > 0f) {
            navigate(w, a, waterX, waterY, 4.3f, dt)
        } else {
            a.facing += (w.rnd.nextFloat() - 0.5f) * 4f * dt
            w.moveActor(a, cos(a.facing) * 3.8f * dt, sin(a.facing) * 3.8f * dt)
        }
        return true
    }

    protected fun stunnedWobble(w: World, a: Actor, dt: Float) {
        a.facing += (w.rnd.nextFloat() - 0.5f) * 6f * dt
        w.moveActor(a, cos(a.facing) * 0.4f * dt, sin(a.facing) * 0.4f * dt)
    }
}

/**
 * A guard. Keeps to a post (or walks a patrol route), gets suspicious, investigates, fights, and
 * searches when it loses you. Only a few guards go to check any one noise; the rest stay put.
 */
class EnemyBrain(
    homeX: Float,
    homeY: Float,
    private val patrols: Boolean,
    /** A loop of points to walk, round and round. */
    private val route: List<Pair<Float, Float>>? = null,
    /** On watch: the way he faces (radians), glancing either side of it now and then; null looks all round. */
    watch: Float? = null,
    /** Off duty, in the barracks or the mess: the man sent out at a change of shift (see [World]). */
    barracks: Boolean = false,
) : Brain() {
    /** His post: where he goes back to, and the way he watches from it. A change of shift moves it. */
    var homeX = homeX
        private set
    var homeY = homeY
        private set
    var watch = watch
        private set
    /** Off duty (see the constructor); swapped at a change of shift. */
    var barracks = barracks
    /** The other half of a pair standing together: he notices if the other one goes missing. */
    var partner: Actor? = null
    private var partnerGone = 0f
    /** Walking over to take someone's post (a change of shift). */
    private var walkingHome = false

    /** A change of shift: go and stand at (x, y), watching [watch]. */
    fun reassign(x: Float, y: Float, watch: Float?) {
        homeX = x
        homeY = y
        this.watch = watch
        partner = null
        goalX = x
        goalY = y
        waitTimer = 0f
        walkingHome = true
        resetNav()
    }

    /** Calm, at his post, and free to be sent elsewhere. */
    val idleAtPost get() = state == State.PATROL && route == null && escort == null && !walkingHome && !everAlerted
    enum class State { PATROL, INVESTIGATE, COMBAT, SEARCH, HOLD }

    /** What a guard does in a fight: hold and shoot (from cover where there is some), or work round the side. */
    enum class Tactic { ENGAGE, FLANK, FALLBACK, RESCUE, RUN }

    var state = State.PATROL
        private set
    override val alerted get() = state == State.COMBAT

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
    private var routeIdx = 0

    /** Where this guard last saw its target. */
    val lastKnown get() = lastKnownX to lastKnownY
    /** Who this guard is fighting (null outside a fight). */
    val fighting: Actor? get() = if (state == State.COMBAT) target?.takeIf { it.alive && !it.downed } else null
    /** Seconds since this fight started. */
    var combatTime = 0f
        private set

    var tactic = Tactic.ENGAGE
        private set
    /** A bodyguard: the man he sticks to (the HVT) while nothing's happening. */
    var escort: Actor? = null
    private var flankX = 0f
    private var flankY = 0f
    private var flankTime = 0f
    private var flankFromX = 0f
    private var flankFromY = 0f

    /** Sent round the side to (x, y), a spot with a shot at the target, while the others keep them pinned. */
    fun flank(w: World, a: Actor, x: Float, y: Float) {
        tactic = Tactic.FLANK
        flankX = x
        flankY = y
        flankTime = 0f
        flankFromX = a.x
        flankFromY = a.y
        dropCover()
        resetNav()
        if (w.say(a, VoiceLine.H_FLANKING, 1f, 0f)) a.emoteText = "FLANK"
    }

    private fun endFlank() {
        tactic = Tactic.ENGAGE
        resetNav()
    }

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        a.crouching = false
        if (a.stunTimer > 0f) {
            stunnedWobble(w, a, dt)
            return
        }
        if (burningPanic(w, a, dt)) return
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
                } else if (navigate(w, a, goalX, goalY, if (urgent) 2.7f else 1.5f, dt)) {
                    if (!workOnFuseBox(w, a, dt)) enterSearch(w, a)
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
            State.HOLD -> holdAngle(w, a, dt)
        }
    }

    /** Holding a corner of this building (its number) with his gun on the door; -1: not. */
    var holdingIn = -1
        private set
    private var holdX = 0f
    private var holdY = 0f
    private var holdDoorX = 0f
    private var holdDoorY = 0f
    private var holdTimer = 0f

    /**
     * Trouble somewhere else, and he's indoors: a careful man doesn't wander out to look. He sets up in a
     * corner of the room with his gun on the door they'd come in by, low, and waits (two at most to a
     * building). True if he does.
     */
    private fun maybeHoldAngle(w: World, a: Actor, x: Float, y: Float): Boolean {
        if (escort != null || state == State.COMBAT || (a.role != Role.RIFLEMAN && a.role != Role.SHOTGUNNER)) return false
        if (a.traits.caution < 0.1f) return false
        val b = w.roofs.at(a.x, a.y)
        if (b < 0) return false
        if (w.actors.count { it !== a && it.alive && (it.brain as? EnemyBrain)?.holdingIn == b } >= 2) return false
        val door = w.roofs.openings.filter { it.building == b && w.map.tile(it.x, it.y) == Tile.DOOR }
            .minByOrNull { dist2(it.x + 0.5f, it.y + 0.5f, x, y) } ?: return false
        // Just inside the door (a shut door blocks the view of its own middle).
        val ox = door.x + 0.5f - door.dx * 0.7f
        val oy = door.y + 0.5f - door.dy * 0.7f
        val m = w.map
        var best = Float.MAX_VALUE
        var bx = 0f; var by = 0f
        for (ty in door.y - 7..door.y + 7) for (tx in door.x - 7..door.x + 7) {
            if (!m.inBounds(tx, ty) || !m.tile(tx, ty).isFloor || m.tile(tx, ty) == Tile.DOOR || m.hazard[ty * m.w + tx]) continue
            val cx = tx + 0.5f; val cy = ty + 0.5f
            if (w.roofs.at(cx, cy) != b) continue
            val d = dist(cx, cy, ox, oy)
            if (d < 3f || d > 7f || !m.lineClear(cx, cy, ox, oy, Block.SIGHT) || !w.floors.same(cx, cy, a.x, a.y)) continue
            if (w.actors.any { it !== a && it.alive && it.team == a.team && dist(it.x, it.y, cx, cy) < 1.5f }) continue
            // Back to a wall, into a corner if there is one; not right in front of the door.
            var walls = 0
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) if (m.tile(tx + dx, ty + dy).blocksMove) walls++
            val inLine = abs((cx - ox) * door.dy - (cy - oy) * door.dx) < 1f
            val score = -walls * 1.2f + abs(d - 4.5f) + (if (inLine) 2.5f else 0f) + dist(a.x, a.y, cx, cy) * 0.15f
            if (score < best) { best = score; bx = cx; by = cy }
        }
        if (best == Float.MAX_VALUE) return false
        state = State.HOLD
        holdingIn = b
        holdX = bx; holdY = by
        holdDoorX = ox; holdDoorY = oy
        holdTimer = 25f + 15f * a.traits.caution
        awareness = max(awareness, 0.29f)
        resetNav()
        return true
    }

    private fun holdAngle(w: World, a: Actor, dt: Float) {
        holdTimer -= dt
        if (holdTimer <= 0f) { holdingIn = -1; enterSearch(w, a); return }
        if (dist(a.x, a.y, holdX, holdY) > 0.4f && navigate(w, a, holdX, holdY, 2.6f, dt)) return
        if (dist(a.x, a.y, holdX, holdY) > 0.4f) return
        a.crouching = true
        val want = atan2(holdDoorY - a.y, holdDoorX - a.x)
        a.facing = turnTowards(a.facing, want + sin(w.time * 0.7f) * 0.15f, 3f * dt)
    }

    /** The fuse box being checked: walk over and put the breaker back on (or find it smashed). */
    private var fixing: FuseBox? = null
    private var fixTimer = 0f

    fun checkFuseBox(w: World, a: Actor, b: FuseBox) {
        if (state == State.COMBAT) return
        investigate(b.x, b.y, false, 0.2f)
        fixing = b
        fixTimer = 0f
    }

    /** At the fuse box: a couple of seconds to get the lights back. True while still working on it. */
    private fun workOnFuseBox(w: World, a: Actor, dt: Float): Boolean {
        val b = fixing ?: return false
        a.facing = turnTowards(a.facing, atan2(b.y - a.y, b.x - a.x), 4f * dt)
        if (b.broken) {
            fixing = null
            w.say(a, VoiceLine.SEARCH, 1f, 0f)
            awareness = max(awareness, 0.29f)
            return false
        }
        fixTimer += dt
        if (fixTimer < FIX_TIME) return true
        w.power.restore(b)
        fixing = null
        return false
    }

    /** Saw a mate killed: go for whoever did it if they're in sight, otherwise rush to the body. */
    fun onWitness(w: World, a: Actor, victim: Actor, killer: Actor?) {
        w.say(a, VoiceLine.H_MAN_DOWN, 1f, 0f)
        w.decals.lastOrNull { it.actor === victim }?.found = true
        if (killer != null && killer.alive && w.canSee(a, killer, rad(80f), 15f)) {
            enterCombat(w, a, killer)
        } else if (state != State.COMBAT) {
            investigate(victim.x, victim.y, true, 0.7f)
        }
    }

    private fun perceive(w: World, a: Actor, step: Float) {
        // Coming across a body puts a guard on edge and sends them to look.
        if (state != State.COMBAT) w.findBody(a)?.let { body ->
            w.say(a, VoiceLine.H_MAN_DOWN, 1f, 0f)
            investigate(body.x, body.y, true, 0.6f)
            return
        }
        var best: Actor? = null
        var bestD = Float.MAX_VALUE
        for (t in w.actors) {
            if (!t.alive || t.team == a.team) continue
            if (!w.canSee(a, t, rad(65f), w.spotRange(t, 15f * a.traits.sightK))) continue
            // In a uniform, at a distance, walking: just another guard.
            if (state != State.COMBAT && w.facility.disguiseRate(a, t) == 0f) continue
            val d = dist(a.x, a.y, t.x, t.y)
            if (t === target) { best = t; bestD = d; break }
            if (d < bestD) { best = t; bestD = d }
        }
        targetVisible = best != null && best === target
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
        if (best.sprinting) rate *= 1.3f
        if (state != State.PATROL || everAlerted) rate *= 1.8f
        if (w.alarm) rate *= 1.5f
        // A shape in a dark room, caught in a flashlight beam: slower to make out.
        if (w.spotRange(best, 15f) < 15f) rate *= 0.5f
        val off = kotlin.math.abs(angleDiff(a.facing, atan2(best.y - a.y, best.x - a.x)))
        if (off > rad(40f)) rate *= 0.6f
        rate *= w.facility.disguiseRate(a, best)
        rate *= a.traits.spotK
        awareness += rate * step
        suspectX = best.x
        suspectY = best.y
        if (awareness >= 1f) {
            enterCombat(w, a, best)
        } else if (awareness > 0.3f && state == State.PATROL) {
            a.emote(Emote.QUESTION, w.time)
            state = State.INVESTIGATE
            goalX = best.x; goalY = best.y
            urgent = false
            resetNav()
        }
    }

    private fun enterCombat(w: World, a: Actor, t: Actor) {
        target = t
        lastKnownX = t.x
        lastKnownY = t.y
        lostTimer = 0f
        awareness = 1f
        if (t === w.player) w.facility.blowDisguise()
        if (state == State.COMBAT) return
        state = State.COMBAT
        holdingIn = -1
        fixing = null
        combatTime = 0f
        tactic = Tactic.ENGAGE
        dropCover()
        a.emote(Emote.ALERT, w.time)
        // His own speed and hand (see [Traits]): a veteran's on you in a blink, a kid fumbles.
        reaction = (if (a.role == Role.SHOTGUNNER) 0.3f else 0.4f + w.rnd.nextFloat() * 0.3f) * a.traits.reactK
        inaccuracy = rad(6f) * a.traits.spreadK
        burstLeft = 0
        burstPause = 0f
        resetNav()
        if (!everAlerted && t.team == w.playerTeam) w.spotted()
        everAlerted = true
        if (t.team == w.playerTeam) w.onGuardAlert(a)
        w.emitNoise(a.x, a.y, 9f, NoiseKind.SHOUT, a)
        if (w.noteFirstAlert()) w.say(a, VoiceLine.INTRUDERS, 1f, 0f) else w.say(a, VoiceLine.SPOTTED, 0.6f)
    }

    private fun enterSearch(w: World, a: Actor) {
        if (everAlerted) w.say(a, VoiceLine.SEARCH, 0.6f)
        tactic = Tactic.ENGAGE
        dropCover()
        state = State.SEARCH
        searchTimer = 3.5f
        searchBase = a.facing
    }

    private fun combat(w: World, a: Actor, dt: Float) {
        val t = target
        if (t == null || !t.alive || t.downed) {
            target = null
            enterSearch(w, a)
            return
        }
        combatTime += dt
        if (!targetVisible) lostTimer += dt
        if (tactic == Tactic.FLANK && flankMove(w, a, t, dt)) return
        // Let go of anyone we were dragging once that's not what we're doing.
        if (tactic != Tactic.RESCUE && a.dragging != null) endRescue(a)
        if (tactic == Tactic.RUN && run(w, a, t, dt)) return
        if (tactic == Tactic.RESCUE && rescueMate(w, a, t, dt)) return
        if (tactic == Tactic.FALLBACK && fallBack(w, a, t, dt)) return
        if (tactic == Tactic.ENGAGE && startFallBack(w, a, t)) return
        if (tactic == Tactic.ENGAGE && startRescue(w, a, t, dt)) return
        val tr = a.traits
        val d = dist(a.x, a.y, t.x, t.y)
        // Riflemen fight from cover when there's some close by: duck behind it, lean out to shoot. While
        // ducked they can't see you, but they know where you were and keep watching for a while (a
        // careful man longer). The heavy doesn't hide: he walks at you, firing.
        if (a.role == Role.HEAVY && targetVisible) {
            shootAt(w, a, t.x, t.y, dt, inaccuracy)
            if (d > 6f) navigate(w, a, t.x, t.y, 2f, dt, faceMove = false)
            return
        }
        moving = false
        val holdFor = 6f + tr.caution * (if (tr.caution >= 0f) 6f else 3f)
        if (a.role != Role.SHOTGUNNER && a.role != Role.HEAVY && d > 3.5f && lostTimer < holdFor) {
            planBound(w, a, t, d, dt)
            val ax = if (boundX >= 0f) boundX else a.x
            val ay = if (boundX >= 0f) boundY else a.y
            if (takeCover(w, a, t, ax, ay, dt)) {
                // On the way to the next cover: a dash, not a stroll.
                if (boundX >= 0f) {
                    moving = !inCoverSpot(a)
                    a.sprinting = moving
                    if (!moving) boundX = -1f
                }
                if (peeking && blindPeek) blindShot(w, a, dt)
                else if (targetVisible) shootAt(w, a, t.x, t.y, dt, inaccuracy)
                else if (peeking) suppress(w, a, dt)
                else maybeBlindFire(w, a, dt)
                maybeThrowFrag(w, a, dt)
                return
            }
            boundX = -1f
        }
        stepOutOfDoorway(w, a, t, dt)
        if (targetVisible) {
            val want = atan2(t.y - a.y, t.x - a.x)
            shootAt(w, a, t.x, t.y, dt, inaccuracy)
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
                    val sx = -sin(want) * strafeDir
                    val sy = cos(want) * strafeDir
                    w.moveActor(a, sx * 1.5f * dt, sy * 1.5f * dt)
                }
            }
        } else {
            maybeThrowFrag(w, a, dt)
            if (lostTimer > 0.5f) {
                // Lost sight of them. A careful man doesn't walk into their guns: if a mate's already going
                // to look, he holds his angle on the spot, low, and lets them come to him.
                if (a.role != Role.SHOTGUNNER && tr.caution > 0.2f && w.actors.any { o ->
                        o !== a && o.alive && o.team == a.team && (o.brain as? EnemyBrain)?.pushing == true && dist(o.x, o.y, a.x, a.y) < 15f
                    }) {
                    pushing = false
                    a.crouching = true
                    a.facing = turnTowards(a.facing, atan2(lastKnownY - a.y, lastKnownX - a.x), 3f * dt)
                    if (lostTimer > holdFor + 10f) { enterSearch(w, a); searchTimer = 6f; awareness = 0.5f }
                    return
                }
                pushing = true
                a.sprinting = a.role == Role.SHOTGUNNER
                // The careful ones go slowly, low.
                if (tr.caution > 0.2f && a.role != Role.SHOTGUNNER) a.crouching = true
                val speed = if (a.role == Role.SHOTGUNNER) 2.8f else 2.8f * (1f - 0.3f * max(0f, tr.caution))
                val there = navigate(w, a, lastKnownX, lastKnownY, speed, dt)
                if (there || lostTimer > holdFor + 1f) {
                    pushing = false
                    enterSearch(w, a)
                    searchTimer = 4f
                    awareness = 0.5f
                }
            }
        }
    }

    /** Going to look where they were last seen (the others may hold back and cover). */
    var pushing = false
        private set
    /** Dashing from one cover to the next. */
    var moving = false
        private set
    /** The next cover we're working up to (or back to); -1: the cover where we are. */
    private var boundX = -1f
    private var boundY = -1f
    private var boundWait = 0f
    private var fellBack = 0
    private var fallX = 0f
    private var fallY = 0f
    private var fallTime = 0f
    private var patched = 0f

    /** At (or beside) the cover we picked: the dash is over. */
    private fun inCoverSpot(a: Actor) = boundX < 0f || dist(a.x, a.y, boundX, boundY) < 4.5f && !a.sprinting || dist(a.x, a.y, boundX, boundY) < 1.2f

    /**
     * Fighting from cover, too far off for his liking (a bold man wants it closer, a careful one keeps his
     * distance): now and then, when none of his mates close by is on the move (one moves, the others
     * cover), he dashes up to cover a few metres nearer.
     */
    private fun planBound(w: World, a: Actor, t: Actor, d: Float, dt: Float) {
        if (boundX >= 0f || a.reloading || w.time < a.pinnedUntil) return
        boundWait -= dt
        if (boundWait > 0f) return
        boundWait = 4f + w.rnd.nextFloat() * 3f + 3f * max(0f, a.traits.caution)
        val want = 9f + 5f * a.traits.caution
        if (d <= want + 2f || !targetVisible && lostTimer > 2f) return
        if (w.actors.any { o -> o !== a && o.alive && o.team == a.team && (o.brain as? EnemyBrain)?.moving == true && dist(o.x, o.y, a.x, a.y) < 12f }) return
        val step = min(5f, d - want)
        val ux = (t.x - a.x) / d; val uy = (t.y - a.y) / d
        val spot = hidingSpot(w, a, t, a.x + ux * step, a.y + uy * step, nearAnchor = true) ?: return
        if (dist(spot.first, spot.second, t.x, t.y) > d - 1.5f) return
        boundX = spot.first; boundY = spot.second
        dropCover()
        moving = true
    }

    /**
     * Badly hurt, a man with sense pulls back out of it: further back, somewhere hidden, patches himself up
     * and comes back into it. The reckless ones (and the heavy) fight on; a veteran may do it twice.
     */
    private fun startFallBack(w: World, a: Actor, t: Actor): Boolean {
        val tr = a.traits
        if (a.role == Role.HEAVY || a.role == Role.SHOTGUNNER || a.hp > a.maxHp * 0.5f) return false
        if (fellBack >= (if (tr.grade == Traits.Grade.VETERAN || tr.caution > 0.4f) 2 else 1)) return false
        if (tr.caution < -0.35f || tr.caution + tr.nerve < -0.7f) return false
        val d = max(0.5f, dist(a.x, a.y, t.x, t.y))
        val ux = (a.x - t.x) / d; val uy = (a.y - t.y) / d
        // Back, or at least aside: somewhere hidden a few steps off, not nearer them.
        val spot = listOf(7f to 0f, 5f to 0f, 9f to 0f, 3f to 5f, 3f to -5f, 0f to 6f, 0f to -6f).firstNotNullOfOrNull { (k, side) ->
            hidingSpot(w, a, t, a.x + ux * k - uy * side, a.y + uy * k + ux * side, nearAnchor = true)
                ?.takeIf { (x, y) -> dist(x, y, t.x, t.y) >= d - 1f && dist(x, y, a.x, a.y) >= 2f }
        } ?: return false
        fellBack++
        fallX = spot.first; fallY = spot.second
        fallTime = 0f
        patched = 0f
        tactic = Tactic.FALLBACK
        dropCover()
        resetNav()
        w.say(a, VoiceLine.COVER_ME, 1f, 0f)
        w.coverMate(a, 4f)
        return true
    }

    /** Pulling back, then patching up. False once it's over (back into the fight). */
    private fun fallBack(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        fallTime += dt
        val d = dist(a.x, a.y, t.x, t.y)
        // Caught anyway, close: nothing for it but to fight.
        if (targetVisible && d < 5f || fallTime > 12f) { endFallBack(); return false }
        if (dist(a.x, a.y, fallX, fallY) > 0.5f && patched == 0f) {
            a.sprinting = true
            if (!navigate(w, a, fallX, fallY, 3.6f, dt, faceMove = true) && fallTime < 7f) return true
        }
        // In cover: head down, a dressing on it.
        a.crouching = true
        a.facing = turnTowards(a.facing, atan2(t.y - a.y, t.x - a.x), 3f * dt)
        if (targetVisible && w.map.lineClear(a.x, a.y, t.x, t.y, Block.BULLET)) { endFallBack(); return false }
        patched += dt
        if (patched < PATCH_TIME * (if (a.traits.grade == Traits.Grade.VETERAN) 0.75f else 1f)) return true
        a.hp = max(a.hp, min(a.maxHp * 0.7f, a.hp + PATCH_HP))
        endFallBack()
        return false
    }

    /** His group's half down: this one's taken it badly (World.onLoss), once. */
    var shaken = false
    /** The mate on the ground we're getting to, dragging into cover, patching up. */
    var rescuing: Actor? = null
        private set
    private var rescueCheck = 0f
    private var rescueTime = 0f
    private var dragX = -1f
    private var dragY = -1f
    private var pullX = 0f
    private var pullY = 0f
    private var runX = 0f
    private var runY = 0f
    private var runTime = 0f

    /**
     * One of his own down close by, bleeding out: a man with the nerve for it goes and gets him (asking for
     * cover as he goes), drags him out of the line of fire and patches him up. One to a man down.
     */
    private fun startRescue(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        rescueCheck -= dt
        if (rescueCheck > 0f) return false
        rescueCheck = 1f
        val tr = a.traits
        if (a.role == Role.HEAVY || a.reloading || a.hp < a.maxHp * 0.5f || tr.nerve < -0.5f || shaken && tr.nerve < 0f) return false
        val d = w.actors.filter { o ->
            o.alive && o.downed && o.team == a.team && !o.boarded && o.draggedBy == null && o.bleedOut > 6f &&
                dist(o.x, o.y, a.x, a.y) < RESCUE_RANGE && w.actors.none { (it.brain as? EnemyBrain)?.rescuing === o }
        }.minByOrNull { dist2(it.x, it.y, a.x, a.y) } ?: return false
        val vet = if (tr.grade == Traits.Grade.VETERAN) 0.2f else 0f
        if (w.rnd.nextFloat() > 0.35f + 0.3f * tr.nerve + vet) return false
        rescuing = d
        rescueTime = 0f
        dragX = -1f
        tactic = Tactic.RESCUE
        dropCover()
        resetNav()
        w.say(a, VoiceLine.COVER_ME, 1f, 0f)
        w.coverMate(a, 6f)
        return true
    }

    /** Getting to him, pulling him into cover, patching him up. False once it's over (back into the fight). */
    private fun rescueMate(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        val d = rescuing
        rescueTime += dt
        if (d == null || !d.alive || !d.downed || a.hp < a.maxHp * 0.35f || rescueTime > 25f ||
            targetVisible && dist(a.x, a.y, t.x, t.y) < 4f) { endRescue(a); return false }
        if (a.dragging !== d) {
            // To him: fast, low.
            if (d.draggedBy != null && d.draggedBy !== a) { endRescue(a); return false }
            if (dist(a.x, a.y, d.x, d.y) > 0.9f) {
                a.sprinting = true
                navigate(w, a, d.x, d.y, 3.8f, dt, faceMove = true)
                return true
            }
            a.dragging = d
            d.draggedBy = a
            w.say(a, VoiceLine.COVER_ME, 1f, 0f, "rescue_grab")
            // Where to: hidden from them, close by. Already out of their sight (or nowhere better): patch him where he lies.
            val exposed = w.map.lineClear(d.x, d.y, t.x, t.y, Block.BULLET)
            val spot = if (exposed) hidingSpot(w, a, t, d.x, d.y, nearAnchor = true) else null
            dragX = spot?.first ?: d.x
            dragY = spot?.second ?: d.y
            // He trails a rope's length behind: pull on past the spot so it's him that ends up in it.
            pullX = dragX; pullY = dragY
            val len = dist(d.x, d.y, dragX, dragY)
            if (len > 0.5f) {
                val px = dragX + (dragX - d.x) / len * (World.DRAG_ROPE + 0.3f)
                val py = dragY + (dragY - d.y) / len * (World.DRAG_ROPE + 0.3f)
                if (w.map.walkable(floor(px).toInt(), floor(py).toInt()) && w.map.lineClear(dragX, dragY, px, py, Block.MOVE)) { pullX = px; pullY = py }
            }
            resetNav()
        }
        if (dragX >= 0f && dist(d.x, d.y, dragX, dragY) > 0.25f && dist(a.x, a.y, pullX, pullY) > 0.2f && rescueTime < 18f) {
            // Backing off with him, the gun towards them.
            a.crouching = true
            navigate(w, a, pullX, pullY, DRAG_SPEED, dt, faceMove = false)
            a.facing = turnTowards(a.facing, atan2(t.y - a.y, t.x - a.x), 3f * dt)
            return true
        }
        dragX = -1f
        a.crouching = true
        a.facing = turnTowards(a.facing, atan2(d.y - a.y, d.x - a.x), 4f * dt)
        w.patchStep(a, d, dt)
        if (!d.downed) { endRescue(a); return false }
        return true
    }

    private fun endRescue(a: Actor) {
        a.dragging?.let { if (it.draggedBy === a) it.draggedBy = null }
        a.dragging = null
        rescuing = null
        dragX = -1f
        tactic = Tactic.ENGAGE
        dropCover()
        resetNav()
    }

    /** Broken: away from them, fast, to somewhere hidden well back; then he fights only if cornered. */
    fun breakAndRun(w: World, a: Actor) {
        val t = target
        a.traits = a.traits.with(caution = 1f, nerve = min(a.traits.nerve, -0.4f))
        if (t == null || state != State.COMBAT) return
        val d = max(0.5f, dist(a.x, a.y, t.x, t.y))
        val ux = (a.x - t.x) / d; val uy = (a.y - t.y) / d
        val spot = listOf(14f to 0f, 11f to 4f, 11f to -4f, 8f to 0f).firstNotNullOfOrNull { (k, side) ->
            hidingSpot(w, a, t, a.x + ux * k - uy * side, a.y + uy * k + ux * side, nearAnchor = true)
                ?.takeIf { (x, y) -> dist(x, y, t.x, t.y) > d + 3f }
        } ?: return
        if (rescuing != null) endRescue(a)
        runX = spot.first; runY = spot.second
        runTime = 0f
        tactic = Tactic.RUN
        w.say(a, VoiceLine.COVER_ME, 1f, 0f, "broken_run")
        dropCover()
        resetNav()
    }

    private fun run(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        runTime += dt
        if (runTime > 15f || dist(a.x, a.y, runX, runY) < 0.6f || targetVisible && dist(a.x, a.y, t.x, t.y) < 4f) {
            tactic = Tactic.ENGAGE
            dropCover()
            return false
        }
        a.sprinting = true
        navigate(w, a, runX, runY, 4f, dt, faceMove = true)
        return true
    }

    private fun endFallBack() {
        tactic = Tactic.ENGAGE
        boundX = -1f
        dropCover()
        resetNav()
    }

    /** In a fight in the open, standing in a doorway (the worst place to be): out of it, to his side. */
    private fun stepOutOfDoorway(w: World, a: Actor, t: Actor, dt: Float) {
        val tx = floor(a.x).toInt(); val ty = floor(a.y).toInt()
        if (w.map.tile(tx, ty) != Tile.DOOR) return
        var bx = 0; var by = 0; var bd = -1f
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = tx + dx; val ny = ty + dy
            if (!w.map.walkable(nx, ny) || w.map.tile(nx, ny) == Tile.DOOR) continue
            val dd = dist(nx + 0.5f, ny + 0.5f, t.x, t.y)
            if (dd > bd) { bd = dd; bx = dx; by = dy }
        }
        if (bd > 0f) w.moveActor(a, bx * 2.5f * dt, by * 2.5f * dt)
    }

    /** Pinned down behind cover, not steady enough to lean out properly: now and then a blind burst. */
    private fun maybeBlindFire(w: World, a: Actor, dt: Float) {
        if (a.reloading || lostTimer > 3f || a.weapon.mag <= 0) return
        val pressed = w.time < a.pinnedUntil || a.timeSinceHit < 1.5f
        if (!pressed || a.traits.nerve > 0.6f) return
        if (w.rnd.nextFloat() < dt * 0.7f) blindFire()
    }

    /** The blind burst itself: round the edge at where they were, wild. */
    private fun blindShot(w: World, a: Actor, dt: Float) {
        val want = atan2(lastKnownY - a.y, lastKnownX - a.x)
        a.facing = turnTowards(a.facing, want, 10f * dt)
        if (w.map.lineClear(a.x, a.y, lastKnownX, lastKnownY, Block.BULLET)) w.tryFire(a, rad(14f))
    }

    /** Turns to (x, y) and shoots in bursts once the reaction time is up. */
    private fun shootAt(w: World, a: Actor, x: Float, y: Float, dt: Float, spread0: Float) {
        // Under suppressing fire: head down, shooting wild. Steady nerves keep it closer; shaky ones
        // barely look, and the worst don't shoot at all unless it's right on top of them.
        val tr = a.traits
        val pinned = w.time < a.pinnedUntil
        if (pinned && tr.nerve < -0.35f && dist(a.x, a.y, x, y) > 5f) return
        val spread = if (pinned) spread0 * (3f - 1.2f * tr.nerve) + rad(8f) * (1f - 0.4f * tr.nerve) else spread0
        val want = atan2(y - a.y, x - a.x)
        a.facing = turnTowards(a.facing, want, 4.5f * (1f + 0.3f * tr.reaction) * dt)
        reaction -= dt
        inaccuracy = max(rad(1f) * tr.spreadK, inaccuracy - rad(3f) * (1f + 0.4f * tr.aim) * dt)
        if (reaction > 0f || kotlin.math.abs(angleDiff(a.facing, want)) >= 0.12f) return
        if (burstLeft > 0) {
            if (w.tryFire(a, spread)) burstLeft--
        } else {
            burstPause -= dt
            if (burstPause <= 0f) {
                burstLeft = when (a.role) { Role.SHOTGUNNER -> 1; Role.HEAVY -> 6 + w.rnd.nextInt(5); else -> 3 + w.rnd.nextInt(3) }
                burstPause = if (a.role == Role.HEAVY) 0.25f + w.rnd.nextFloat() * 0.2f else 0.35f + w.rnd.nextFloat() * 0.45f
            }
        }
    }

    /**
     * Suppressing fire: leaning out with the target out of sight, keep shooting where they were seen a
     * moment ago so they stay down while a mate works round the side.
     */
    private fun suppress(w: World, a: Actor, dt: Float) {
        if (lostTimer > 3f || !w.map.lineClear(a.x, a.y, lastKnownX, lastKnownY, Block.BULLET)) return
        if (w.squadFlanking(a)) w.say(a, VoiceLine.H_SUPPRESS, 0.5f, 4f)
        shootAt(w, a, lastKnownX, lastKnownY, dt, max(inaccuracy, rad(5f)))
    }

    /**
     * Working round the side: runs for the flank spot without stopping to fight, and takes over as an
     * ordinary fighter once there, once it has a shot from a new angle, if the target comes close, or if
     * it takes too long. Returns false once it's over.
     */
    private fun flankMove(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        flankTime += dt
        val moved = dist(a.x, a.y, flankFromX, flankFromY)
        val shot = targetVisible && moved > 3f && w.map.lineClear(a.x, a.y, t.x, t.y, Block.BULLET)
        if (shot || flankTime > 12f || dist(a.x, a.y, t.x, t.y) < 3.5f) {
            endFlank()
            return false
        }
        a.sprinting = true
        if (navigate(w, a, flankX, flankY, 3.4f, dt)) {
            endFlank()
            return false
        }
        // Keep an eye on them on the way, if they're in view.
        if (targetVisible) a.facing = turnTowards(a.facing, atan2(t.y - a.y, t.x - a.x), 3f * dt)
        return true
    }

    /** If the target ducked behind cover, sometimes flush them out with a grenade. */
    private fun maybeThrowFrag(w: World, a: Actor, dt: Float) {
        if (a.frags <= 0 || lostTimer < 1.2f || lostTimer > 5f || a.cooldown > 0f) return
        val d = dist(a.x, a.y, lastKnownX, lastKnownY)
        if (d < 5.5f || d > 13f) return
        if (!w.map.lineClear(a.x, a.y, lastKnownX, lastKnownY, Block.THROWN)) return
        if (w.rnd.nextFloat() > dt * 0.6f) return
        a.frags--
        val ang = atan2(lastKnownY - a.y, lastKnownX - a.x)
        a.facing = ang
        w.throwGrenade(a, GrenadeKind.FRAG, d, ang)
    }

    private fun patrol(w: World, a: Actor, dt: Float) {
        // A bodyguard keeps at his principal's shoulder, watching outwards.
        escort?.takeIf { it.alive && !it.boarded && !it.surrendered }?.let { v ->
            val side = if (a.id % 2 == 0) 1f else -1f
            val gx = v.x + cos(v.facing + side * 2.2f) * 1.6f
            val gy = v.y + sin(v.facing + side * 2.2f) * 1.6f
            if (dist(a.x, a.y, gx, gy) > 0.8f) navigate(w, a, gx, gy, if (dist(a.x, a.y, gx, gy) > 4f) 2.6f else 1.5f, dt)
            else a.facing = turnTowards(a.facing, v.facing + side * 0.9f, 2f * dt)
            return
        }
        if (missedPartner(w, a, dt)) return
        val r = route
        if (r != null && r.isNotEmpty()) {
            if (waitTimer > 0f) {
                waitTimer -= dt
                if (!lookAngle.isNaN()) a.facing = turnTowards(a.facing, lookAngle, 2f * dt)
                return
            }
            val (gx, gy) = r[routeIdx % r.size]
            if (navigate(w, a, gx, gy, 1.25f, dt)) {
                lookAngle = Float.NaN
                routeIdx = (routeIdx + 1) % r.size
                waitTimer = 0.6f + w.rnd.nextFloat() * 1.2f
            }
            return
        }
        if (walkingHome) {
            // Off to take over a post: walk there, then settle in.
            if (navigate(w, a, homeX, homeY, 1.25f, dt)) { walkingHome = false; waitTimer = 2f }
            return
        }
        if (waitTimer > 0f) {
            waitTimer -= dt
            val pal = partner?.takeIf { it.alive }
            if (lookAngle.isNaN() || w.rnd.nextFloat() < dt * 0.4f) lookAngle = when {
                // Chatting with the other one, with a look round now and then.
                pal != null -> if (w.rnd.nextFloat() < 0.75f) atan2(pal.y - a.y, pal.x - a.x) else w.rnd.nextFloat() * TAU
                // On watch: mostly the way he's watching, glancing either side.
                watch != null -> watch!! + (w.rnd.nextFloat() - 0.5f) * 1.8f
                else -> w.rnd.nextFloat() * TAU
            }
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

    /**
     * The one he was standing with has gone (killed, or gone quiet): after a few seconds he notices, calls
     * out, and goes to look where the other one stood. True while that's what he's doing.
     */
    private fun missedPartner(w: World, a: Actor, dt: Float): Boolean {
        val p = partner ?: return false
        val gone = !p.alive || p.surrendered || dist(a.x, a.y, p.x, p.y) > 9f
        if (!gone) { partnerGone = 0f; return false }
        partnerGone += dt
        if (partnerGone < PARTNER_NOTICE) return false
        partner = null
        w.say(a, VoiceLine.SEARCH, 1f, 0f)
        a.emote(Emote.QUESTION, w.time)
        investigate(p.x, p.y, false, 0.25f)
        return true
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
        // Holding his corner: he hears it, and stays put with his gun on the door.
        if (state == State.HOLD) { awareness = max(awareness, 0.29f); return }
        if (state == State.COMBAT) {
            if (!targetVisible && fromSquad && (kind == NoiseKind.SHOT || kind == NoiseKind.KICK)) {
                lastKnownX = x
                lastKnownY = y
                lostTimer = max(lostTimer, 0.6f)
            }
            return
        }
        when (kind) {
            NoiseKind.SHOT, NoiseKind.KICK, NoiseKind.FLASH -> { a.emote(Emote.QUESTION, w.time); investigate(x, y, true, 0.6f) }
            NoiseKind.SHOUT -> {
                a.emote(Emote.QUESTION, w.time)
                val other = source?.brain as? EnemyBrain
                if (other?.target != null) investigate(other.lastKnownX, other.lastKnownY, true, 0.7f)
                else investigate(x, y, true, 0.5f)
            }
            NoiseKind.STEP, NoiseKind.DOOR -> if (fromSquad) {
                a.emote(Emote.QUESTION, w.time)
                awareness = min(0.9f, awareness + 0.3f)
                if (state == State.PATROL) w.say(a, VoiceLine.NOISE, 0.5f)
                investigate(x, y, false, awareness)
            }
        }
    }

    /** When the newest footprint this guard has followed was left (so he only ever follows fresher ones). */
    var trackTime = -1f

    /**
     * Footprints in the snow, fresh ones: he goes to look where they lead (the next print he'll see from
     * there is fresher still, and so he follows the trail).
     */
    fun followTrack(w: World, a: Actor, x: Float, y: Float, time: Float) {
        if (state == State.COMBAT) return
        trackTime = time
        if (state == State.PATROL) {
            a.emote(Emote.QUESTION, w.time)
            w.say(a, VoiceLine.NOISE, 0.5f)
        }
        investigate(x, y, false, 0.25f)
    }

    /** Heard something loud, but others are closer and went to look: stay put, alert, facing it. */
    fun hearDistant(w: World, a: Actor, x: Float, y: Float) {
        if (state == State.COMBAT) return
        a.emote(Emote.QUESTION, w.time)
        awareness = max(awareness, 0.25f)
        lookAngle = atan2(y - a.y, x - a.x)
        if (state == State.PATROL) {
            waitTimer = max(waitTimer, 4f)
            resetNav()
            if (route != null) waitTimer = max(waitTimer, 3f)
        }
        if (w.rnd.nextFloat() < 0.3f) w.say(a, VoiceLine.NOISE, 0.5f)
        maybeHoldAngle(w, a, x, y)
    }

    /** The alarm went out over the radio: go to where the intruders were seen, or tighten up at the post. */
    fun onAlarm(w: World, a: Actor, x: Float, y: Float, respond: Boolean) {
        if (state == State.COMBAT) return
        if (respond) investigate(x, y, true, 0.6f) else hearDistant(w, a, x, y)
    }

    private fun investigate(x: Float, y: Float, urgent: Boolean, minAwareness: Float) {
        if (state == State.HOLD) return
        state = State.INVESTIGATE
        goalX = x
        goalY = y
        this.urgent = urgent || this.urgent
        awareness = max(awareness, minAwareness)
        // Hearing gives a place, not a face: walk there instead of staring.
        if (awareness > 0.3f) awareness = 0.29f
        resetNav()
    }

    override fun onDamaged(w: World, a: Actor, src: Actor) {
        // A soft man hit goes to ground for a moment (behind his cover, if he has some); a hard one
        // fights straight through it.
        if (a.traits.tough < 0.2f && w.rnd.nextFloat() < 0.35f - 0.5f * a.traits.tough) duck(0.7f + 0.6f * w.rnd.nextFloat())
        enterCombat(w, a, src)
        lastKnownX = src.x
        lastKnownY = src.y
        val want = atan2(src.y - a.y, src.x - a.x)
        a.facing = turnTowards(a.facing, want, 0.8f)
    }

    companion object {
        /** Seconds at a fuse box to get the lights back on. */
        const val FIX_TIME = 2.5f
        /** Pulled back hurt: seconds patching himself up, and what it gives back. */
        const val PATCH_TIME = 4f
        const val PATCH_HP = 30f
        /** How far a guard goes to drag in a man down; how fast he pulls him. */
        const val RESCUE_RANGE = 12f
        const val DRAG_SPEED = 1.7f
        /** Seconds before a guard notices the man beside him has gone. */
        const val PARTNER_NOTICE = 7f
    }
}

/**
 * A teammate. Follows you and shoots what it sees, and does what you order: stay close or spread out,
 * hold a spot or push the enemy, go silent (hold fire unless the enemy already knows you're there) or
 * loud. Spread out or holding, it fights from cover: ducks behind something, then leans out to shoot.
 */
class TeammateBrain(private val slot: Int) : Brain() {
    private var target: Actor? = null
    private var reaction = 0f
    private var burstLeft = 0
    private var burstPause = 0f
    private var perceiveTimer = 0f
    private var glanceAngle = 0f
    private var glanceTimer = 0f

    /** Where to stand for HOLD. */
    private var holdX = 0f
    private var holdY = 0f
    /** Seconds until answering an order. */
    private var replyIn = -1f
    /** The order being answered (which reply they give). */
    private var replyTo = Order.ON_ME

    override val alerted get() = target != null
    val engaged get() = target != null

    // A marked target to take down: by gun (a clean shot) or by hand (sneaking up behind him).
    private var task: Actor? = null
    private var taskShoot = false
    private var taskTime = 0f
    // Sneaking up and a guard looks this way: into cover, and wait for him to look elsewhere.
    private var watcher: Actor? = null
    private var hideX = 0f
    private var hideY = 0f
    private var clearFor = 0f
    private var waited = 0f

    /** Lined up for GO (ON MY MARK): in place with a clean shot, holding it till GO. */
    var taskSync = false
        private set
    var syncReady = false
        private set

    fun takeDown(w: World, a: Actor, t: Actor, shoot: Boolean, sync: Boolean = false) {
        task = t
        taskShoot = shoot
        taskSync = sync
        syncReady = false
        taskTime = 0f
        watcher = null
        waited = 0f
        dropCover()
        resetNav()
    }

    /** Someone's called a hostile our way: turn to face him. */
    fun lookTowards(x: Float, y: Float) { glanceAngle = 0f; glanceTimer = 2.5f; lookX = x; lookY = y; looking = true }
    private var lookX = 0f
    private var lookY = 0f
    private var looking = false

    /** Covering [who] (they asked: they're getting a downed mate) until then: we take on whoever's nearest them. */
    private var coverWho: Actor? = null
    private var coverUntil = -1f
    fun coverFor(w: World, who: Actor) { coverWho = who; coverUntil = w.time + 10f; target = null; perceiveTimer = 0f }

    /** Whether we're still after [t]. */
    fun busyWith(t: Actor) = task === t

    fun dropTask() { task = null; taskSync = false; syncReady = false }

    /** Working on a marked target. True while busy with it. */
    private fun doTask(w: World, a: Actor, dt: Float): Boolean {
        val t = task ?: return false
        if (!t.alive || t.surrendered || !w.isMarked(t)) { dropTask(); return false }
        taskTime += dt
        if (taskTime > TASK_TIME) {
            dropTask()
            w.say(a, VoiceLine.CANT_REACH, 1f, 0f)
            if (w.marked === t) w.clearMark() else w.syncMarks.removeAll { it.target === t }
            return false
        }
        val d = dist(a.x, a.y, t.x, t.y)
        val clean = w.sightClear(a.x, a.y, t.x, t.y) && w.map.lineClear(a.x, a.y, t.x, t.y, Block.BULLET)
        // Going in by hand, until he notices: then it's the gun.
        if (!taskShoot && t.brain?.alerted == true && clean) taskShoot = true
        a.crouching = true
        if (!taskShoot) {
            if (holdWhileWatched(w, a, dt)) return true
            val behind = abs(angleDiff(t.facing, atan2(a.y - t.y, a.x - t.x))) > World.TAKEDOWN_BEHIND
            if (d < World.TAKEDOWN_REACH && (behind || t.stunTimer > 0f)) {
                w.takedown(a, t)
                task = null
                w.say(a, VoiceLine.TANGO_DOWN, 1f, 0f)
                return true
            }
            // Round to his back, keeping low.
            val bx = t.x - cos(t.facing) * 0.9f
            val by = t.y - sin(t.facing) * 0.9f
            navigate(w, a, if (d < 3f) bx else t.x, if (d < 3f) by else t.y, SNEAK_SPEED, dt)
            return true
        }
        if (!clean) {
            // No shot from here: close in until there is one.
            syncReady = false
            navigate(w, a, t.x, t.y, 2.4f, dt)
            return true
        }
        val want = atan2(t.y - a.y, t.x - a.x)
        a.facing = turnTowards(a.facing, want, 6f * dt)
        // Lined up for GO: sights on him, holding, till you give it (the clock stops while we wait).
        if (taskSync && w.waiting) {
            taskTime -= dt
            syncReady = true
            return true
        }
        if (abs(angleDiff(a.facing, want)) < 0.02f) w.tryFire(a, 0f)
        return true
    }

    /** Is [g] looking this way, close enough to see us? (Once we're hiding from him, a wall in between doesn't end it.) */
    private fun looking(w: World, a: Actor, g: Actor): Boolean {
        if (!g.alive || g.surrendered || g.role == Role.DOG || g.team == a.team || g.brain?.alerted == true) return false
        val d = dist(g.x, g.y, a.x, a.y)
        if (d > WATCH_RANGE || abs(angleDiff(g.facing, atan2(a.y - g.y, a.x - g.x))) > WATCH_FOV) return false
        return g === watcher || w.sightClear(g.x, g.y, a.x, a.y)
    }

    /**
     * Creeping in, a guard turns this way: stop, get behind the nearest thing that hides us from him
     * (or freeze, crouched, if there's nothing), and wait for him to look elsewhere. True while waiting.
     */
    private fun holdWhileWatched(w: World, a: Actor, dt: Float): Boolean {
        val g = w.actors.firstOrNull { looking(w, a, it) }
        if (g == null) {
            if (watcher == null) return false
            // He's looked away: give it a moment to be sure, then go.
            clearFor += dt
            if (clearFor < 0.6f) { taskTime -= dt; return true }
            watcher = null
            resetNav()
            return false
        }
        clearFor = 0f
        if (g !== watcher) {
            watcher = g
            val spot = hidingSpot(w, a, g, a.x, a.y)
            hideX = spot?.first ?: a.x
            hideY = spot?.second ?: a.y
            resetNav()
            a.emote(Emote.ORDER, w.time)
            a.emoteText = "WAIT"
            w.say(a, VoiceLine.WHISPER_WAIT, 0.7f, 6f)
        }
        // The clock stops while we wait (but not for ever).
        taskTime -= dt
        waited += dt
        if (waited > MAX_WAIT) taskTime = TASK_TIME + 1f
        a.crouching = true
        if (dist(a.x, a.y, hideX, hideY) > 0.3f) navigate(w, a, hideX, hideY, SNEAK_SPEED, dt)
        a.facing = turnTowards(a.facing, atan2(g.y - a.y, g.x - a.x), 4f * dt)
        return true
    }

    /** REGROUP: until when we drop everything and run back to you. */
    private var regroupUntil = -1f

    /** Something you asked of this one alone (see [Ask]): out ahead having a look, or watching a way. */
    enum class Errand { SCOUT_OUT, SCOUT_LOOK, SCOUT_BACK, WATCH, DOOR, BODY_GET, BODY_DRAG, BODY_BACK }
    var errand: Errand? = null
        private set
    private var errandX = 0f
    private var errandY = 0f
    private var errandFace = 0f
    private var errandTime = 0f
    /** Hostiles seen on the last look ahead (for tests). */
    var scouted = 0
        private set

    /** Go and look at (x, y), keeping low, then come back and say what's there. */
    fun scout(w: World, a: Actor, x: Float, y: Float, toward: Float = atan2(y - a.y, x - a.x)) {
        errand = Errand.SCOUT_OUT
        errandX = x
        errandY = y
        errandFace = toward
        errandTime = 0f
        task = null
        regroupUntil = -1f
        resetNav()
        dropCover()
    }

    /** Stay right here, watching [toward], until the next order. */
    fun watchThere(w: World, a: Actor, toward: Float) {
        errand = Errand.WATCH
        errandX = a.x
        errandY = a.y
        errandFace = toward
        resetNav()
        dropCover()
    }

    /** HOLD DOOR (or anywhere): stay at (x, y), watching [toward], until the next order. */
    fun watchAt(w: World, a: Actor, x: Float, y: Float, toward: Float, door: Boolean = false) {
        errand = if (door) Errand.DOOR else Errand.WATCH
        errandX = x; errandY = y
        errandFace = toward
        dropTask()
        resetNav()
        dropCover()
    }

    /** The body we're hiding, and where it's going. */
    private var body: Decal? = null
    private var bodyToX = 0f
    private var bodyToY = 0f

    /** HIDE BODY: go to [b], drag it to [to] (out of the guards' sight), then come back. */
    fun hideBody(w: World, a: Actor, b: Decal, to: Pair<Float, Float>) {
        errand = Errand.BODY_GET
        body = b
        bodyToX = to.first; bodyToY = to.second
        errandTime = 0f
        dropTask()
        resetNav()
        dropCover()
    }

    /** Out on an errand: true while busy with it (a fight still comes first: see [update]). */
    private fun doErrand(w: World, a: Actor, dt: Float, idle: Boolean): Boolean {
        val e = errand ?: return false
        errandTime += dt
        val p = w.player
        when (e) {
            Errand.BODY_GET -> {
                val b = body ?: run { errand = null; return false }
                a.crouching = true
                if (b.found || errandTime > 30f) { errand = Errand.BODY_BACK; resetNav(); return true }
                if (navigate(w, a, b.x, b.y, 2.6f, dt, faceMove = true) || dist(a.x, a.y, b.x, b.y) < 0.9f) { errand = Errand.BODY_DRAG; errandTime = 0f; resetNav() }
            }
            Errand.BODY_DRAG -> {
                val b = body ?: run { errand = null; return false }
                a.crouching = true
                // Backing along with it: the body just behind.
                val there = navigate(w, a, bodyToX, bodyToY, 1.5f, dt, faceMove = true)
                b.x = a.x - cos(a.facing) * 0.8f
                b.y = a.y - sin(a.facing) * 0.8f
                b.vx = 0f; b.vy = 0f
                if (there || dist(a.x, a.y, bodyToX, bodyToY) < 0.7f || errandTime > 40f) { body = null; errand = Errand.BODY_BACK; resetNav() }
            }
            Errand.BODY_BACK -> {
                if (dist(a.x, a.y, p.x, p.y) < 2.5f) { errand = null; return false }
                navigate(w, a, p.x, p.y, 3.2f, dt, faceMove = idle)
            }
            Errand.WATCH, Errand.DOOR -> {
                if (dist(a.x, a.y, errandX, errandY) > 0.5f) navigate(w, a, errandX, errandY, 2.6f, dt, faceMove = idle)
                else if (idle) a.facing = turnTowards(a.facing, errandFace + sin(w.time * 0.5f + slot) * 0.35f, 2.5f * dt)
            }
            Errand.SCOUT_OUT, Errand.SCOUT_LOOK -> {
                a.crouching = true
                // They've seen us: straight back.
                if (w.actors.any { it.alive && it.team != a.team && it.brain?.alerted == true && dist(it.x, it.y, a.x, a.y) < 20f }) {
                    w.talk.sayOwn(a, "scout_seen")
                    errand = Errand.SCOUT_BACK
                    resetNav()
                    return true
                }
                if (e == Errand.SCOUT_OUT) {
                    if (holdWhileWatched(w, a, dt)) return true
                    if (navigate(w, a, errandX, errandY, SNEAK_SPEED, dt, faceMove = true) || errandTime > SCOUT_OUT_TIME) {
                        // There: a look round the way you sent them.
                        errand = Errand.SCOUT_LOOK
                        errandTime = 0f
                    }
                } else {
                    // A slow look round, then what they saw is shown to you for a while.
                    a.facing = turnTowards(a.facing, errandFace + sin(errandTime * 1.6f) * 1.4f, 3f * dt)
                    if (errandTime > SCOUT_LOOK_TIME) {
                        val seen = w.actors.filter {
                            it.alive && it.team != a.team && !it.surrendered && it.role != Role.HOSTAGE &&
                                dist(it.x, it.y, a.x, a.y) < SCOUT_SIGHT && w.floors.same(it.x, it.y, a.x, a.y) && w.sightClear(a.x, a.y, it.x, it.y)
                        }
                        for (g in seen) g.revealTimer = max(g.revealTimer, SCOUT_REVEAL)
                        scouted = seen.size
                        w.talk.sayOwn(a, when (seen.size) { 0 -> "scout_clear"; 1 -> "scout_one"; else -> "scout_few" })
                        errand = Errand.SCOUT_BACK
                        resetNav()
                    }
                }
            }
            Errand.SCOUT_BACK -> {
                if (dist(a.x, a.y, p.x, p.y) < 2.5f) {
                    errand = null
                    if (w.talk.sayOwn(a, "scout_back", gap = 2f)) w.commandSays("scout_back", whisper = false, delay = 2.4f)
                    return false
                }
                navigate(w, a, p.x, p.y, 3.4f, dt, faceMove = idle)
            }
        }
        return true
    }

    /** Takes up our team's standing orders where we are (joining a team, or at the end of a bound). */
    fun takePost(w: World, a: Actor) {
        val o = w.ordersOf(a)
        when (o.move) {
            Order.GO_THERE -> goSpot(w, a, o)
            else -> { holdX = a.x; holdY = a.y }
        }
        resetNav()
        dropCover()
    }

    /** GO THERE: side by side across the spot the team was sent to. */
    /** OTHER WAY: past the point the team goes round by. */
    private var viaPassed = false

    private fun goSpot(w: World, a: Actor, o: World.TeamOrders) {
        viaPassed = false
        val side = (slot % 3 - 1) * 1.3f
        val px = o.goX + cos(o.goFace + PI_F / 2f) * side
        val py = o.goY + sin(o.goFace + PI_F / 2f) * side
        val ok = w.walkable(px, py) && w.map.lineClear(o.goX, o.goY, px, py, Block.MOVE)
        holdX = if (ok) px else o.goX
        holdY = if (ok) py else o.goY
    }

    fun onOrder(w: World, a: Actor, o: Order) {
        // ON MY MARK: just a nod (what's set up from now waits). GO: nothing to answer, they go.
        if (o == Order.ON_MY_MARK) { replyIn = 0.35f + slot * 0.25f + w.rnd.nextFloat() * 0.3f; replyTo = o; return }
        if (o == Order.EXECUTE) return
        // A squad order ends anything asked of one of us alone.
        if (errand == Errand.WATCH || errand == Errand.DOOR || o == Order.REGROUP) { errand = null; body = null }
        when (o) {
            Order.HOLD, Order.COVER, Order.SPREAD, Order.PUSH -> { holdX = a.x; holdY = a.y }
            Order.GO_THERE, Order.OTHER_WAY -> goSpot(w, a, w.ordersOf(a))
            Order.REGROUP -> { regroupUntil = w.time + REGROUP_TIME; dropTask(); target = null }
            else -> Unit
        }
        resetNav()
        dropCover()
        replyIn = 0.35f + slot * 0.25f + w.rnd.nextFloat() * 0.3f
        replyTo = o
    }

    /** Whether we may shoot [t]: always when loud; when silent, only once they know we're here. */
    private fun mayShoot(w: World, a: Actor, t: Actor): Boolean =
        !w.ordersOf(a).silent || t.brain?.alerted == true || w.time - w.lastPlayerShot < 3f || a.timeSinceHit < 3f

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        // The helicopter's down: everyone runs for the door.
        w.heli?.takeIf { it.phase == HeliPhase.BOARDING }?.let { h ->
            a.crouching = false
            a.sprinting = true
            navigate(w, a, h.doorX, h.doorY, 4.4f, dt)
            return
        }
        // Silent, they move crouched, and stay down while they're holding fire on someone.
        a.crouching = w.ordersOf(a).silent && (target?.let { !mayShoot(w, a, it) } ?: true)
        if (replyIn >= 0f) {
            replyIn -= dt
            if (replyIn < 0f && !w.say(a, VoiceLine.ROGER, 1f, 0f, replyTo.voiceKey)) a.emote(Emote.OK, w.time)
        }
        if (a.stunTimer > 0f) {
            stunnedWobble(w, a, dt)
            return
        }
        if (burningPanic(w, a, dt)) return
        if (dodgeGrenade(w, a, dt)) return
        if (a.downed) return
        val guarding = w.ops.hostageGuard === a
        if (rescue(w, a, dt, onlyHostage = guarding)) return
        if (!guarding && w.time < regroupUntil) {
            // Back to you, now: no stopping to fight on the way.
            val p = w.player
            if (dist(a.x, a.y, p.x, p.y) > 2f) {
                a.crouching = false
                a.sprinting = true
                navigate(w, a, p.x, p.y, 4.2f, dt)
                return
            }
            regroupUntil = -1f
        }
        if (!guarding && doTask(w, a, dt)) return
        val sniper = a.squadRole == SquadRole.SNIPER
        perceiveTimer -= dt
        if (perceiveTimer <= 0f) {
            perceiveTimer = 0.1f
            val prev = target
            // The sniper sees much further, through his scope.
            // A marked target is left to whoever was given him.
            target = w.actors.filter {
                it.alive && !it.downed && !it.surrendered && it.team != a.team && it.role != Role.HVT && !w.markedForOther(it, a) &&
                    w.canSee(a, it, PI_F, if (sniper) SNIPER_SIGHT else 14f)
            }
                .minByOrNull { val c = coverWho?.takeIf { w.time < coverUntil }; if (c != null) dist2(c.x, c.y, it.x, it.y) else dist2(a.x, a.y, it.x, it.y) }
            if (target != null && target !== prev) {
                if (prev == null) { a.emote(Emote.ALERT, w.time); if (a.edge) a.edgeShot = true }
                reaction = (0.45f + w.rnd.nextFloat() * 0.3f) * (if (a.nerve > 0) 0.75f else if (a.nerve < 0) 1.4f else 1f)
                if (prev == null && !w.ordersOf(a).silent) w.say(a, VoiceLine.CONTACT, 1f, 5f)
            }
        }
        val t = target
        if (t != null) {
            val want = atan2(t.y - a.y, t.x - a.x)
            a.facing = turnTowards(a.facing, want, 6f * dt)
            reaction -= dt
            val clear = w.map.lineClear(a.x, a.y, t.x, t.y, Block.BULLET)
            if (reaction <= 0f && clear && mayShoot(w, a, t) && kotlin.math.abs(angleDiff(a.facing, want)) < 0.12f) {
                if (burstLeft > 0) {
                    if (w.tryFire(a, if (sniper) 0f else rad(2f))) burstLeft--
                } else {
                    burstPause -= dt
                    if (burstPause <= 0f) {
                        // The sniper: one careful shot at a time. The gunner: long bursts.
                        burstLeft = when (a.squadRole) { SquadRole.SNIPER -> 1; SquadRole.GUNNER -> 6 + w.rnd.nextInt(4); else -> 3 + w.rnd.nextInt(2) }
                        burstPause = if (sniper) 0.9f else 0.3f + w.rnd.nextFloat() * 0.3f
                    }
                }
            }
        } else if (w.suppressFor(a) != null) {
            // SUPPRESS: steady bursts at the spot, nobody needed in sight.
            val s = w.suppressFor(a)!!
            val want = atan2(s.y - a.y, s.x - a.x)
            a.facing = turnTowards(a.facing, want, 6f * dt)
            if (abs(angleDiff(a.facing, want)) < 0.1f) {
                if (burstLeft > 0) { if (w.tryFire(a, rad(4f))) burstLeft-- }
                else { burstPause -= dt; if (burstPause <= 0f) { burstLeft = if (a.squadRole == SquadRole.GUNNER) 6 else 3; burstPause = 0.5f + w.rnd.nextFloat() * 0.4f } }
            }
        } else if (glanceTimer > 0f) {
            glanceTimer -= dt
            if (looking) glanceAngle = atan2(lookY - a.y, lookX - a.x)
            a.facing = turnTowards(a.facing, glanceAngle, 5f * dt)
            if (glanceTimer <= 0f) looking = false
        }
        val idle = t == null && glanceTimer <= 0f
        if (t != null) { lastFoe = t; lastFoeAt = w.time }
        if (!guarding && pullBack(w, a, t ?: lastFoe?.takeIf { it.alive && !it.surrendered && w.time - lastFoeAt < 4f }, dt)) return
        if (!guarding && doErrand(w, a, dt, idle)) return
        if (guarding) {
            // Looking after the hostage: lead her to the safe spot (not too fast for her), then hold it.
            val h = w.ops.hostage
            val lagging = h != null && dist(h.x, h.y, a.x, a.y) > 3.5f
            a.crouching = true
            if (t != null && dist(a.x, a.y, w.ops.guardX, w.ops.guardY) < 1.5f && takeCover(w, a, t, w.ops.guardX, w.ops.guardY, dt)) Unit
            else if (lagging) a.facing = turnTowards(a.facing, atan2(h!!.y - a.y, h.x - a.x), 4f * dt)
            else if (dist(a.x, a.y, w.ops.guardX, w.ops.guardY) > 0.5f) navigate(w, a, w.ops.guardX, w.ops.guardY, 2.2f, dt, faceMove = idle)
            else if (idle) a.facing = turnTowards(a.facing, w.player.facing + PI_F, 2f * dt)
            return
        }
        if (tieUp(w, a, dt, idle)) return
        // A job of our own: the flank, or the breach.
        w.flank?.takeIf { it.mate === a }?.let { f ->
            val (x, y) = if (f.going) f.inX to f.inY else f.waitX to f.waitY
            a.crouching = !f.going
            if (dist(a.x, a.y, x, y) > 0.5f) navigate(w, a, x, y, if (f.going) 3.6f else 3f, dt, faceMove = idle, around = if (f.going) -1 else f.building)
            else if (idle) a.facing = turnTowards(a.facing, atan2(f.inY - a.y, f.inX - a.x), 4f * dt)
            return
        }
        w.breaches.firstOrNull { a in it.mates }?.let { b ->
            val i = b.mates.indexOf(a)
            val (x, y) = if (b.stage < 3) b.stack[i] else b.inside[i]
            if (b.stage < 3) a.crouching = true
            val far = dist(a.x, a.y, x, y) > 0.4f
            if (far) navigate(w, a, x, y, if (b.stage < 3) 3f else 3.8f, dt, faceMove = idle && b.stage < 3)
            if (idle && (!far || b.stage >= 3)) {
                val dx = b.door.x + 0.5f - a.x
                val dy = b.door.y + 0.5f - a.y
                a.facing = turnTowards(a.facing, if (b.stage < 3) atan2(dy, dx) else b.into, 5f * dt)
            }
            return
        }
        // BOUND: our group's on the move (straight there) or covering (from cover where we are).
        w.boundSpot(a)?.let { (spot, moving) ->
            val (x, y) = spot
            if (moving) {
                a.crouching = false
                a.sprinting = dist(a.x, a.y, x, y) > 3f
                if (dist(a.x, a.y, x, y) > 0.5f) navigate(w, a, x, y, 3.8f, dt, faceMove = t == null)
            } else if (t == null || !takeCover(w, a, t, x, y, dt)) {
                if (dist(a.x, a.y, x, y) > 0.6f) navigate(w, a, x, y, 3f, dt, faceMove = idle)
            }
            return
        }
        val ord = w.ordersOf(a)
        // A team you sent off (not ALPHA, not following you) fights where it is, not round you.
        val offOnItsOwn = a.fireTeam != FireTeam.ALPHA && dist(a.x, a.y, w.player.x, w.player.y) > TEAM_NEAR
        when (ord.move) {
            Order.HOLD, Order.COVER, Order.GO_THERE -> if (t != null && takeCover(w, a, t, holdX, holdY, dt)) Unit
                else {
                    // Going the other way round: through that point first.
                    val o = w.ordersOf(a)
                    if (ord.move == Order.GO_THERE && o.via && !viaPassed && dist(a.x, a.y, o.viaX, o.viaY) < 1.8f) { viaPassed = true; resetNav() }
                    if (ord.move == Order.GO_THERE && o.via && !viaPassed) navigate(w, a, o.viaX, o.viaY, 3f, dt, faceMove = idle)
                    else if (dist(a.x, a.y, holdX, holdY) > 0.5f) navigate(w, a, holdX, holdY, 3f, dt, faceMove = idle)
                }
            Order.SPREAD -> if (offOnItsOwn) { if (t == null || !takeCover(w, a, t, holdX, holdY, dt)) { if (dist(a.x, a.y, holdX, holdY) > 0.8f) navigate(w, a, holdX, holdY, 3f, dt, faceMove = idle) } }
                else if (t == null || !takeCover(w, a, t, a.x, a.y, dt)) follow(w, a, dt, idle, spread = true)
            Order.PUSH -> if (offOnItsOwn) { if (t != null && dist(a.x, a.y, t.x, t.y) > 5f) navigate(w, a, t.x, t.y, 3.2f, dt, faceMove = false)
                    else if (t == null && dist(a.x, a.y, holdX, holdY) > 0.8f) navigate(w, a, holdX, holdY, 3f, dt, faceMove = idle) }
                else push(w, a, dt, idle)
            else -> if (t == null || !coverNearYou(w, a, t, dt)) follow(w, a, dt, idle, spread = false)
        }
    }

    /** Pulled back hurt: the spot, and till when at most. */
    private var backX = -1f
    private var backY = -1f
    private var backUntil = -1f
    private var backAgain = -1f
    /** Who we were last trading shots with, and when. */
    private var lastFoe: Actor? = null
    private var lastFoeAt = -99f

    /**
     * Badly hurt in a fight: not trading shots at the end of our strength. We pull back to cover a few
     * steps away from them (asking for cover as we go), stay low there and get our breath back, then come
     * back into it. Not on a flank or a breach (that's a job), and not again straight away.
     */
    private fun pullBack(w: World, a: Actor, t: Actor?, dt: Float): Boolean {
        if (backUntil > w.time) {
            if (a.hp >= a.maxHp * 0.8f || w.flank?.mate === a || w.breaches.any { a in it.mates }) { backUntil = -1f; return false }
            a.crouching = true
            if (dist(a.x, a.y, backX, backY) > 0.4f) {
                a.sprinting = true
                navigate(w, a, backX, backY, 3.8f, dt, faceMove = t == null)
            } else if (t == null) a.facing = turnTowards(a.facing, atan2(w.player.y - a.y, w.player.x - a.x), 3f * dt)
            return true
        }
        if (t == null || a.hp > a.maxHp * 0.35f || w.time < backAgain || w.flank?.mate === a || w.breaches.any { a in it.mates }) return false
        val d = max(0.5f, dist(a.x, a.y, t.x, t.y))
        val ux = (a.x - t.x) / d; val uy = (a.y - t.y) / d
        val spot = listOf(5f to 0f, 3f to 4f, 3f to -4f, 7f to 0f).firstNotNullOfOrNull { (k, side) ->
            hidingSpot(w, a, t, a.x + ux * k - uy * side, a.y + uy * k + ux * side, nearAnchor = true)
                ?.takeIf { (x, y) -> dist(x, y, t.x, t.y) >= d - 1f }
        } ?: return false
        backX = spot.first; backY = spot.second
        backUntil = w.time + PULL_BACK_TIME
        backAgain = w.time + PULL_BACK_TIME + 8f
        dropCover()
        resetNav()
        w.callCover(a)
        return true
    }

    /** The guard with his hands up we're going to tie. */
    var tying: Actor? = null
        private set

    /**
     * A guard's given up and nobody's tied him: with nobody to fight, the nearest of us who's free goes
     * over and ties him (as you would, walking up to him). Not while on a flank or a breach, or far from a
     * spot we were told to hold. True while busy with it.
     */
    private fun tieUp(w: World, a: Actor, dt: Float, idle: Boolean): Boolean {
        if (!idle || w.flank?.mate === a || w.breaches.any { a in it.mates } || w.boundSpot(a) != null) { tying = null; return false }
        val ord = w.ordersOf(a)
        val holding = ord.move == Order.HOLD || ord.move == Order.COVER || ord.move == Order.GO_THERE
        fun free(m: Actor) = m.active && m.dragging == null && m !== w.ops.hostageGuard && w.flank?.mate !== m && w.breaches.none { m in it.mates }
        val g = tying?.takeIf { it.alive && it.surrendered && !it.restrained } ?: w.actors.filter { g ->
            g.alive && g.surrendered && !g.restrained && g.team != a.team &&
                dist(g.x, g.y, a.x, a.y) < (if (holding) TIE_HOLD_REACH else TIE_REACH) && w.floors.same(g.x, g.y, a.x, a.y) &&
                // Ours to do: we're the nearest free one of the squad, and nobody else has it.
                w.squadmates().none { it !== a && (it.brain as? TeammateBrain)?.tying === g } &&
                w.squadmates().filter { free(it) }.minByOrNull { dist2(it.x, it.y, g.x, g.y) } === a
        }.minByOrNull { dist2(it.x, it.y, a.x, a.y) }
        if (g == null) { tying = null; return false }
        tying = g
        a.crouching = false
        if (dist(a.x, a.y, g.x, g.y) > World.GRAB_RANGE * 0.9f) {
            navigate(w, a, g.x, g.y, 3.2f, dt)
            return true
        }
        if (w.restrainStep(a, g, dt)) tying = null
        return true
    }

    /** Where we're pulling a downed mate to (null: patch them up where they are). */
    private var dragToX = -1f
    private var dragToY = -1f
    /** The guard we're pulling them out of sight of, and how long we've spent on the last tug. */
    private var dragThreat: Actor? = null
    private var tugTime = 0f

    /**
     * Someone on our side is down. The nearest of us who's up goes to them (dropping the fight, if it's
     * you who's down). If a guard can see the spot, we pull them into cover first, then patch them up.
     * True while busy with it.
     */
    private fun rescue(w: World, a: Actor, dt: Float, onlyHostage: Boolean = false): Boolean {
        var patient = a.dragging?.takeIf { it.alive && it.downed }
        if (patient == null) {
            if (a.dragging != null) { a.dragging = null; dragToX = -1f }
            patient = w.actors.filter { d ->
                // You, they come for from anywhere, whatever the order (holding a spot too); anyone else, if close.
                d.alive && d.downed && d.team == a.team && (d.draggedBy == null || d.draggedBy === a) && (d === w.player || dist(d.x, d.y, a.x, a.y) < 25f) &&
                    // Ours to get: we're the nearest of the squad who's up (the medic counts as nearer). Her
                    // guard only ever goes for the hostage, and always does.
                    if (onlyHostage) d.role == Role.HOSTAGE
                    else w.squadmates().filter { it.active }.minByOrNull { dist(it.x, it.y, d.x, d.y) - (if (it.squadRole == SquadRole.MEDIC) 12f else 0f) } === a
            }.minByOrNull { dist2(it.x, it.y, a.x, a.y) } ?: return false
            // In a fight, only you (or the hostage you're guarding) are worth dropping it for.
            if (target != null && patient !== w.player && !onlyHostage) return false
        }
        a.crouching = false
        if (a.dragging == null) {
            a.sprinting = true
            if (dist(a.x, a.y, patient.x, patient.y) > 0.8f) {
                navigate(w, a, patient.x, patient.y, 4f, dt)
                return true
            }
            a.dragging = patient
            patient.draggedBy = a
            // With the enemy about: "Cover me!"
            if (w.actors.any { it.alive && it.team != a.team && it.brain?.alerted == true && dist(it.x, it.y, a.x, a.y) < 20f }) w.callCover(a)
            // Any guard who can see them lying there? Drag them out of his sight.
            val threat = w.actors.filter {
                it.alive && !it.downed && !it.surrendered && it.team != a.team &&
                    dist(it.x, it.y, patient.x, patient.y) < 22f && w.sightClear(it.x, it.y, patient.x, patient.y)
            }.minByOrNull { dist2(it.x, it.y, patient.x, patient.y) }
            val spot = threat?.let { hidingSpot(w, a, it, patient.x, patient.y) }
            dragToX = spot?.first ?: -1f
            dragToY = spot?.second ?: -1f
            dragThreat = if (spot != null) threat else null
            tugTime = 0f
            if (spot != null) w.say(a, VoiceLine.PULLING, 1f, 0f)
        }
        a.sprinting = false
        if (dragToX >= 0f && dist(a.x, a.y, dragToX, dragToY) > 0.4f) {
            navigate(w, a, dragToX, dragToY, World.DRAG_SPEED, dt)
            return true
        }
        // We're in cover, but they trail behind on the way: one more tug, past the spot, until they're
        // out of the line of fire too.
        val th = dragThreat
        if (th != null && th.alive && tugTime < 2.5f && w.map.lineClear(th.x, th.y, patient.x, patient.y, Block.BULLET)) {
            tugTime += dt
            val dx = dragToX - patient.x
            val dy = dragToY - patient.y
            val len = hypot(dx, dy).coerceAtLeast(0.01f)
            val tx = dragToX + dx / len * 0.9f
            val ty = dragToY + dy / len * 0.9f
            if (!w.map.blocks(floor(tx).toInt(), floor(ty).toInt(), Block.MOVE)) {
                w.moveActor(a, (tx - a.x).coerceIn(-1f, 1f) * World.DRAG_SPEED * dt, (ty - a.y).coerceIn(-1f, 1f) * World.DRAG_SPEED * dt)
                return true
            }
        }
        a.facing = turnTowards(a.facing, atan2(patient.y - a.y, patient.x - a.x), 5f * dt)
        w.reviveStep(a, patient, dt)
        if (!patient.downed) { a.dragging = null; dragToX = -1f }
        return true
    }

    /** PUSH: close in on the enemy we're fighting, or take point a few metres ahead of you. */
    private fun push(w: World, a: Actor, dt: Float, idle: Boolean) {
        val t = target
        if (t != null) {
            if (dist(a.x, a.y, t.x, t.y) > 5f) navigate(w, a, t.x, t.y, 3.2f, dt, faceMove = false)
            return
        }
        val p = w.player
        val fx = cos(p.facing)
        val fy = sin(p.facing)
        val side = when (slot % 3) { 1 -> -1.4f; 2 -> 1.4f; else -> 0f }
        var gx = p.x + fx * 3.5f - fy * side
        var gy = p.y + fy * 3.5f + fx * side
        if (!w.map.tile(floor(gx).toInt(), floor(gy).toInt()).isFloor || !w.map.lineClear(p.x, p.y, gx, gy, Block.MOVE)) {
            gx = p.x; gy = p.y
        }
        a.sprinting = dist(a.x, a.y, gx, gy) > 4f
        if (dist(a.x, a.y, gx, gy) > 0.8f) navigate(w, a, gx, gy, 3.6f, dt, faceMove = idle)
        else if (idle) a.facing = turnTowards(a.facing, p.facing, 3f * dt)
    }

    /**
     * With you and in a fight: not trading shots stood in the open, but down behind whatever's close by
     * you (a few steps at most); when you move on, up and after you.
     */
    private fun coverNearYou(w: World, a: Actor, t: Actor, dt: Float): Boolean {
        val p = w.player
        if (w.ordersOf(a).silent) return false
        if (inCover && dist(coverX, coverY, p.x, p.y) > FOLLOW_COVER) { dropCover(); return false }
        return takeCover(w, a, t, p.x, p.y, dt) && dist(coverX, coverY, p.x, p.y) <= FOLLOW_COVER
    }

    private fun follow(w: World, a: Actor, dt: Float, idle: Boolean, spread: Boolean) {
        val p = w.player
        if (!p.alive) return
        val fx = cos(p.facing)
        val fy = sin(p.facing)
        // Formation: one on each flank, a third trailing behind. Spread out, the gaps are much wider.
        val wide = if (spread) 2.8f else 1f
        val side = when (slot % 3) { 1 -> -0.9f; 2 -> 0.9f; else -> 0f } * wide
        // The sniper hangs back, where he can see over the rest of you.
        val back = (if (slot % 3 == 0) 2.4f else 1.5f) * (if (spread) 1.6f else 1f) * (if (a.squadRole == SquadRole.SNIPER) 1.35f else 1f)
        val m = w.map
        fun ok(x: Float, y: Float) = m.tile(floor(x).toInt(), floor(y).toInt()).isFloor && m.lineClear(p.x, p.y, x, y, Block.MOVE)
        // If a wall's in the way, pull the spot in towards you rather than giving up on it.
        var sx = p.x
        var sy = p.y
        for (k in floatArrayOf(1f, 0.7f, 0.45f)) {
            val x = p.x - fx * back * k - fy * side * k
            val y = p.y - fy * back * k + fx * side * k
            if (ok(x, y)) { sx = x; sy = y; break }
        }
        if (sx == p.x && sy == p.y && ok(p.x - fx * 1.2f, p.y - fy * 1.2f)) { sx = p.x - fx * 1.2f; sy = p.y - fy * 1.2f }
        val dp = dist(a.x, a.y, p.x, p.y)
        val ds = dist(a.x, a.y, sx, sy)
        if (dp > 2.2f * wide || ds > (if (spread) 0.6f else 1.0f)) {
            var speed = if (dp > 5f * wide) 4.2f else 3.0f
            if (!idle && target != null) speed *= 0.6f
            if (a.crouching) speed = minOf(speed, 2f)
            a.sprinting = dp > 6f * wide && target == null && !w.ordersOf(a).silent
            navigate(w, a, sx, sy, speed, dt, faceMove = idle && dp > 2.5f)
        } else if (idle) {
            // Cover the flank on your side, like a real squad.
            a.facing = turnTowards(a.facing, p.facing + side * 0.6f / wide, 3f * dt)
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
        if (target == null && w.sightClear(a.x, a.y, src.x, src.y)) {
            target = src
            reaction = 0.3f
        } else if (target == null) {
            glanceAngle = atan2(src.y - a.y, src.x - a.x)
            glanceTimer = 2f
        }
    }

    companion object {
        /** Seconds to get a marked target before giving up on him. */
        const val TASK_TIME = 45f
        /** Further from you than this, a team you sent off fights where it is rather than round you. */
        const val TEAM_NEAR = 12f
        /** How far from you a squadmate with you goes for cover in a fight. */
        const val FOLLOW_COVER = 5f
        /** The longest a hurt squadmate stays pulled back before he's back in it. */
        const val PULL_BACK_TIME = 9f
        /** How far a squadmate goes to tie a guard who gave up (following you; holding a spot). */
        const val TIE_REACH = 14f
        const val TIE_HOLD_REACH = 5f
        /** How long a REGROUP sends us running back to you, at most. */
        const val REGROUP_TIME = 8f
        /** Creeping up behind someone. */
        const val SNEAK_SPEED = 1.9f
        /** Scouting ahead: seconds to get there at most, seconds looking round, how far they see, how long what they saw stays shown. */
        const val SCOUT_OUT_TIME = 40f
        const val SCOUT_LOOK_TIME = 3f
        const val SCOUT_SIGHT = 20f
        const val SCOUT_REVEAL = 15f
        /** How far the squad's sniper sees. */
        const val SNIPER_SIGHT = 26f
        /** A guard looking this way within this range and cone makes a sneaking mate stop and hide. */
        const val WATCH_RANGE = 17f
        val WATCH_FOV = rad(75f)
        /** Longest a sneaking mate will wait for a guard to look away before giving up on the target. */
        const val MAX_WAIT = 30f
    }
}

/**
 * A guard with his hands up. Stands still facing whoever has him covered. Left alone for long enough
 * (nobody on your side close by and watching) he picks his gun back up and is back in the fight; once
 * tied up he stays out of it.
 */
class SurrenderBrain(private val before: Brain?, val feint: Boolean = false) : Brain() {
    private var unwatched = 0f
    private var since = -1f
    /** Pleas (or threats) said: at first, and once more when you walk up to him. */
    private var spoke = 0
    /** Command answered his plea: he believes he'll live, and (see [RECOVER_TIME]) stays put far longer. */
    var calmed = false
        private set
    /** When he'll tell what he knows (after Command's answer); -1: not going to. */
    private var talkAt = -1f
    private var muttered = false
    private var feintAt = -1f

    /** A frightened man pleads; an old hand or a steady one threatens. */
    private fun begs(a: Actor) = a.traits.grade != Traits.Grade.VETERAN && (a.traits.grade == Traits.Grade.GREEN || a.traits.nerve < 0.2f)

    override fun update(w: World, a: Actor, dt: Float) {
        a.sprinting = false
        a.crouching = a.restrained
        if (since < 0f) since = w.time
        val watcher = w.actors.filter { it.active && it.team != a.team && dist(it.x, it.y, a.x, a.y) < RECOVER_RANGE && w.sightClear(it.x, it.y, a.x, a.y) }
            .minByOrNull { dist2(it.x, it.y, a.x, a.y) }
        if (!a.restrained && feint && feintStep(w, a, watcher, dt)) return
        // Asked who else is out there, he answers (tied up or not).
        if (talkAt >= 0f && w.time >= talkAt) {
            talkAt = -1f
            w.say(a, VoiceLine.H_SURRENDER, 1f, 0f, "surrender_talk")
            w.questioned(a)
        }
        if (watcher != null) {
            unwatched = 0f
            muttered = false
            if (a.restrained) return
            a.facing = turnTowards(a.facing, atan2(watcher.y - a.y, watcher.x - a.x), 3f * dt)
            plead(w, a)
            return
        }
        if (a.restrained) return
        unwatched += dt
        val recover = RECOVER_TIME * (if (calmed) CALMED_K else 1f)
        // A mutter just before he goes for it: a last warning, if you're near enough to hear.
        if (!muttered && unwatched >= recover - 1.2f) { muttered = true; w.say(a, VoiceLine.H_IDLE, 1f, 0f, "surrender_rearm") }
        if (unwatched < recover) return
        backInIt(w, a)
    }

    private fun plead(w: World, a: Actor) {
        val p = w.player
        val near = p.active && dist(p.x, p.y, a.x, a.y) < 3.5f
        val sit = if (begs(a)) "surrender_plea" else "surrender_defiant"
        if (spoke == 0 && w.time - since > PLEA_AFTER || spoke == 1 && near && w.time - since > PLEA_AFTER + 3f) {
            if (!w.say(a, VoiceLine.H_SURRENDER, 1f, 0f, sit)) return
            spoke++
            // You (Command) answer a plea, if you're there and have him covered yourself: calmer, he stays
            // put, and a frightened man may tell you what he knows.
            if (sit == "surrender_plea" && !calmed && p.active && dist(p.x, p.y, a.x, a.y) < ANSWER_RANGE && w.sightClear(p.x, p.y, a.x, a.y)) {
                calmed = true
                w.commandSays("plea_answer", whisper = false, delay = 1.8f) { a.alive && a.surrendered }
                if (!feint && w.rnd.nextFloat() < 0.5f - 0.4f * a.traits.nerve) {
                    // You ask him who else is out there; he tells you. If he doesn't speak English and one
                    // of the squad speaks his language, you have them ask him, and they tell you what he said.
                    val tr = w.translatorFor(a, World.ASK_RANGE)
                    if (tr != null) {
                        w.commandSays("question_translate", delay = 4f) { a.alive && a.surrendered }
                        w.squadSaysLater(tr, "ask_prisoner", 6.5f)
                        talkAt = w.time + 9f
                    } else {
                        w.commandSays("question", delay = 4f) { a.alive && a.surrendered }
                        talkAt = w.time + 6.5f
                    }
                }
            }
        }
    }

    /**
     * Not really giving up: an old hand waits for one of you to come close or look away, then (with a
     * mutter you may just hear) goes for his gun.
     */
    private fun feintStep(w: World, a: Actor, watcher: Actor?, dt: Float): Boolean {
        if (feintAt >= 0f) {
            if (w.time < feintAt) return true
            backInIt(w, a, watcher)
            return true
        }
        val o = w.actors.filter { it.active && it.team != a.team && w.sightClear(it.x, it.y, a.x, a.y) }.minByOrNull { dist2(it.x, it.y, a.x, a.y) } ?: return false
        val d = dist(o.x, o.y, a.x, a.y)
        val away = abs(angleDiff(o.facing, atan2(a.y - o.y, a.x - o.x))) > rad(100f)
        if (w.time - since < 2f || !(d < FEINT_CLOSE || d < 7f && away)) return false
        feintAt = w.time + FEINT_TELL
        w.say(a, VoiceLine.H_IDLE, 1f, 0f, "surrender_rearm")
        return true
    }

    private fun backInIt(w: World, a: Actor, on: Actor? = null) {
        a.surrendered = false
        a.restrainProgress = 0f
        a.brain = before
        a.emote(Emote.ALERT, w.time)
        val eb = before as? EnemyBrain
        if (on != null) eb?.onDamaged(w, a, on) else eb?.onAlarm(w, a, w.player.x, w.player.y, respond = true)
    }

    companion object {
        /** Seconds unwatched before a guard who gave up changes his mind. */
        const val RECOVER_TIME = 10f
        const val RECOVER_RANGE = 12f
        /** Calmed by Command's answer: that much longer before he'd change his mind. */
        const val CALMED_K = 3f
        /** Seconds after giving up that he pleads (or threatens); how close you answer him from. */
        const val PLEA_AFTER = 3f
        const val ANSWER_RANGE = 10f
        /** A fake: how close one of you gets before he goes for it, and the moment between his mutter and the gun. */
        const val FEINT_CLOSE = 3f
        const val FEINT_TELL = 0.7f
    }
}
