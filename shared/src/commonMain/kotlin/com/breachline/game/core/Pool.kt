package com.breachline.game.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Eight-ball pool on the bar's table (see [BaseLevel], the BAR): the balls roll, slow on the cloth, bounce off
 * the cushions and each other, and drop in the six pockets. The rules are the bar's, close to the real ones:
 * break, open table, the first clean pot after the break gives you solids or stripes, keep shooting while you
 * pot your own, then the black. A foul (the white down, hitting nothing, or the other group first) hands the
 * other player the white anywhere they like. The black down early, or with a foul, loses the game.
 *
 * Lengths in metres: a seven-foot bar table's playing area, [L] by [WIDTH], from its top left corner.
 */
class PoolGame(seed: Long = 1L, breaker: Int = 0) {
    class Ball(val n: Int) {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var down = false
        val moving get() = !down && (vx != 0f || vy != 0f)
        fun copy() = Ball(n).also { it.x = x; it.y = y; it.vx = vx; it.vy = vy; it.down = down }
    }

    enum class Group { NONE, SOLIDS, STRIPES;
        fun has(n: Int) = when (this) { SOLIDS -> n in 1..7; STRIPES -> n in 9..15; NONE -> false }
        val label get() = when (this) { SOLIDS -> "SOLIDS"; STRIPES -> "STRIPES"; NONE -> "OPEN TABLE" }
    }

    /** What the last shot came to, for the screen and the talk. */
    class Outcome(val shooter: Int, val potted: List<Int>, val foul: String?, val keepsTurn: Boolean, val winner: Int?)

    private val rnd = Random(seed)
    val balls = Array(16) { Ball(it) }
    val cue get() = balls[0]
    val groups = arrayOf(Group.NONE, Group.NONE)
    /** Whose shot: 0 is you (Command), 1 the other player. */
    var turn = breaker
        private set
    var breakShot = true
        private set
    /** The white's to be put anywhere by whoever shoots next (after a foul). */
    var ballInHand = false
        private set
    var winner: Int? = null
        private set

    /** Player [who] puts the cue down mid-game: the other one wins it. */
    fun concede(who: Int) {
        if (winner != null) return
        winner = 1 - who
        rolling = false
    }
    var rolling = false
        private set
    var last: Outcome? = null
        private set

    // What happened during the shot under way.
    private var firstHit = -1
    private val pottedNow = ArrayList<Int>()
    private var cushionsNow = 0

    init { rack() }

    private fun rack() {
        // The fifteen in the triangle, the black in the middle, a solid and a stripe at the back corners.
        val order = ArrayList<Int>()
        val rest = (1..15).filter { it != 8 }.shuffled(rnd).toMutableList()
        val solid = rest.first { it < 8 }; rest.remove(solid)
        val stripe = rest.first { it > 8 }; rest.remove(stripe)
        val dx = 2f * R * 0.8661f + 0.0004f
        val dy = 2f * R + 0.0004f
        var k = 0
        for (i in 0..4) for (j in 0..i) {
            val n = when {
                i == 2 && j == 1 -> 8
                i == 4 && j == 0 -> solid
                i == 4 && j == 4 -> stripe
                else -> rest[k++]
            }
            order += n
            balls[n].x = FOOT_X + i * dx
            balls[n].y = WIDTH / 2f + (j - i / 2f) * dy
        }
        cue.x = HEAD_X; cue.y = WIDTH / 2f
    }

    fun copy(): PoolGame {
        val g = PoolGame(0L, turn)
        for (i in 0..15) { val b = balls[i]; g.balls[i].x = b.x; g.balls[i].y = b.y; g.balls[i].vx = b.vx; g.balls[i].vy = b.vy; g.balls[i].down = b.down }
        g.groups[0] = groups[0]; g.groups[1] = groups[1]
        g.breakShot = breakShot; g.ballInHand = ballInHand; g.winner = winner
        return g
    }

    /** The group [player] is on, and whether they're down to the black. */
    fun group(player: Int) = groups[player]
    fun onTheBlack(player: Int) = groups[player] != Group.NONE && (1..15).none { groups[player].has(it) && !balls[it].down }
    /** Balls [player] still has to pot (their group's, or the black once they're cleared). */
    fun left(player: Int): List<Int> = (1..15).filter { groups[player].has(it) && !balls[it].down }

    /** Can the white go at (x, y) (ball in hand)? */
    fun canPlace(x: Float, y: Float) = x in R..(L - R) && y in R..(WIDTH - R) && (1..15).none { !balls[it].down && hypot(balls[it].x - x, balls[it].y - y) < 2f * R + 0.002f }

    fun place(x: Float, y: Float): Boolean {
        if (!ballInHand || rolling || !canPlace(x, y)) return false
        cue.x = x; cue.y = y; cue.down = false
        return true
    }

    /** Hits the white at [angle] (radians), [power] 0..1. */
    fun shoot(angle: Float, power: Float) {
        if (rolling || winner != null) return
        val sp = MAX_SPEED * power.coerceIn(0.03f, 1f)
        cue.vx = cos(angle) * sp; cue.vy = sin(angle) * sp
        firstHit = -1; pottedNow.clear(); cushionsNow = 0
        ballInHand = false
        rolling = true
    }

    /** Moves the balls on by [dt] seconds; when they've all stopped, the shot's settled. */
    fun update(dt: Float) {
        if (!rolling) return
        var t = dt
        while (t > 0f) {
            val h = min(t, STEP)
            physics(h)
            t -= h
            if (balls.none { it.moving }) { settle(); return }
        }
    }

    /** Plays the shot out to the end (for the opponents' thinking and the tests). */
    fun runOut(maxSeconds: Float = 30f) {
        var t = 0f
        while (rolling && t < maxSeconds) { update(0.05f); t += 0.05f }
        if (rolling) { for (b in balls) { b.vx = 0f; b.vy = 0f }; settle() }
    }

    private fun physics(h: Float) {
        for (b in balls) {
            if (!b.moving) continue
            b.x += b.vx * h; b.y += b.vy * h
            // The cloth slows it: a steady drag and a little more the faster it goes.
            val sp = hypot(b.vx, b.vy)
            val ns = sp - (ROLL + DRAG * sp) * h
            if (ns <= STOP) { b.vx = 0f; b.vy = 0f } else { b.vx *= ns / sp; b.vy *= ns / sp }
            // Into a pocket.
            for ((px, py, pr) in POCKETS) if (hypot(b.x - px, b.y - py) < pr) { pot(b); break }
            if (b.down) continue
            cushions(b)
        }
        for (i in 0..15) {
            val a = balls[i]
            if (a.down) continue
            for (j in i + 1..15) {
                val b = balls[j]
                if (b.down) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val d2 = dx * dx + dy * dy
                if (d2 >= 4f * R * R || d2 == 0f) continue
                val d = sqrt(d2)
                val nx = dx / d; val ny = dy / d
                val rel = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny
                // Apart again, half each.
                val push = (2f * R - d) / 2f
                a.x -= nx * push; a.y -= ny * push; b.x += nx * push; b.y += ny * push
                if (rel <= 0f) continue
                val k = rel * (1f + BALL_E) / 2f
                a.vx -= k * nx; a.vy -= k * ny; b.vx += k * nx; b.vy += k * ny
                if (firstHit < 0) { if (i == 0) firstHit = j else if (j == 0) firstHit = i }
            }
        }
    }

    private fun cushions(b: Ball) {
        // Near a pocket's mouth there's no cushion: it goes in, or past and off the table (in, all the same).
        val nearCorner = (b.x < MOUTH || b.x > L - MOUTH) && (b.y < MOUTH || b.y > WIDTH - MOUTH)
        val nearMiddle = abs(b.x - L / 2f) < MIDDLE_MOUTH
        if (b.x < R && !nearCorner) { b.x = R; b.vx = -b.vx * CUSHION_E; b.vy *= CUSHION_SIDE; cushionsNow++ }
        if (b.x > L - R && !nearCorner) { b.x = L - R; b.vx = -b.vx * CUSHION_E; b.vy *= CUSHION_SIDE; cushionsNow++ }
        if (b.y < R && !nearCorner && !nearMiddle) { b.y = R; b.vy = -b.vy * CUSHION_E; b.vx *= CUSHION_SIDE; cushionsNow++ }
        if (b.y > WIDTH - R && !nearCorner && !nearMiddle) { b.y = WIDTH - R; b.vy = -b.vy * CUSHION_E; b.vx *= CUSHION_SIDE; cushionsNow++ }
        if (b.x < -R || b.x > L + R || b.y < -R || b.y > WIDTH + R) pot(b)
    }

    private fun pot(b: Ball) {
        b.down = true; b.vx = 0f; b.vy = 0f
        pottedNow += b.n
    }

    private fun settle() {
        rolling = false
        val me = turn
        val wasBreak = breakShot
        breakShot = false
        val potted = pottedNow.toList()
        val scratch = 0 in potted
        val objects = potted.filter { it != 0 }
        val mine = groups[me]
        val clearedBefore = mine != Group.NONE && (1..15).none { mine.has(it) && !balls[it].down && it !in potted }
            && objects.none { mine.has(it) }
        val foul: String? = when {
            scratch -> "The white's down"
            firstHit < 0 -> "Hit nothing"
            !wasBreak && mine == Group.NONE && firstHit == 8 -> "Hit the black first"
            !wasBreak && mine != Group.NONE && !clearedBefore && !mine.has(firstHit) -> "Hit the wrong ball first"
            !wasBreak && mine != Group.NONE && clearedBefore && firstHit != 8 -> "Had to hit the black"
            else -> null
        }
        var win: Int? = null
        if (8 in objects) {
            if (wasBreak) {
                // The black down on the break: it comes back up on its spot.
                respot(8)
            } else win = if (clearedBefore && foul == null) me else 1 - me
        }
        // The first clean pot after the break gives the groups.
        if (win == null && foul == null && !wasBreak && mine == Group.NONE) {
            val first = objects.firstOrNull { it != 8 }
            if (first != null) {
                groups[me] = if (first < 8) Group.SOLIDS else Group.STRIPES
                groups[1 - me] = if (first < 8) Group.STRIPES else Group.SOLIDS
            }
        }
        val own = groups[me]
        val keeps = win == null && foul == null && objects.any { it != 8 && (own == Group.NONE || own.has(it)) }
        if (scratch) { cue.down = false; cue.vx = 0f; cue.vy = 0f; cue.x = HEAD_X; cue.y = WIDTH / 2f; nudgeClear(cue) }
        if (win != null) winner = win
        else if (!keeps) turn = 1 - me
        ballInHand = win == null && foul != null
        last = Outcome(me, potted, foul, keeps, win)
    }

    private fun respot(n: Int) {
        val b = balls[n]
        b.down = false; b.vx = 0f; b.vy = 0f
        b.x = FOOT_X; b.y = WIDTH / 2f
        nudgeClear(b)
    }

    private fun nudgeClear(b: Ball) {
        var k = 0
        while (k < 60 && balls.any { it !== b && !it.down && hypot(it.x - b.x, it.y - b.y) < 2f * R }) { b.x += 2f * R * (if (b.x > L / 2f) 1f else -1f); if (b.x !in R..(L - R)) b.x = L / 2f; k++ }
    }

    /**
     * Where a shot at [angle] goes first: the white's resting place at the contact ([gx], [gy]), the ball it
     * hits ([hit], or -1 for a cushion) and the way that ball is sent.
     */
    class Aim(val gx: Float, val gy: Float, val hit: Int, val ox: Float, val oy: Float)

    fun aim(angle: Float): Aim {
        val dx = cos(angle); val dy = sin(angle)
        var best = Float.MAX_VALUE; var hit = -1
        for (i in 1..15) {
            val b = balls[i]
            if (b.down) continue
            val fx = cue.x - b.x; val fy = cue.y - b.y
            val bq = fx * dx + fy * dy
            val c = fx * fx + fy * fy - 4f * R * R
            val disc = bq * bq - c
            if (disc < 0f) continue
            val t = -bq - sqrt(disc)
            if (t > 0f && t < best) { best = t; hit = i }
        }
        // Or the cushion.
        val tx = if (dx > 0f) (L - R - cue.x) / dx else if (dx < 0f) (R - cue.x) / dx else Float.MAX_VALUE
        val ty = if (dy > 0f) (WIDTH - R - cue.y) / dy else if (dy < 0f) (R - cue.y) / dy else Float.MAX_VALUE
        val wall = min(tx, ty)
        if (hit < 0 || wall < best) return Aim(cue.x + dx * wall, cue.y + dy * wall, -1, 0f, 0f)
        val gx = cue.x + dx * best; val gy = cue.y + dy * best
        val b = balls[hit]
        val ox = b.x - gx; val oy = b.y - gy; val ol = hypot(ox, oy)
        return Aim(gx, gy, hit, ox / ol, oy / ol)
    }

    companion object {
        const val L = 1.98f
        const val WIDTH = 0.99f
        const val R = 0.0286f
        const val HEAD_X = L * 0.25f
        const val FOOT_X = L * 0.72f
        const val MAX_SPEED = 6.2f
        private const val STEP = 1f / 300f
        private const val ROLL = 0.32f
        private const val DRAG = 0.12f
        private const val STOP = 0.012f
        private const val BALL_E = 0.94f
        private const val CUSHION_E = 0.76f
        private const val CUSHION_SIDE = 0.94f
        private const val MOUTH = 0.075f
        private const val MIDDLE_MOUTH = 0.055f
        /** The pockets: where, and how near a ball's middle must come to drop. */
        val POCKETS = listOf(
            Triple(0f, 0f, 0.062f), Triple(L, 0f, 0.062f), Triple(0f, WIDTH, 0.062f), Triple(L, WIDTH, 0.062f),
            Triple(L / 2f, -0.012f, 0.058f), Triple(L / 2f, WIDTH + 0.012f, 0.058f),
        )
    }
}

/**
 * How someone plays: how far off their aim drifts (degrees), how hard they hit, whether they'd rather leave
 * you stuck than take a long chance.
 */
class PoolStyle(val aimError: Float, val power: Float, val safety: Boolean)

/** The squad at the table: each the way they are. */
object PoolPlayers {
    val STYLES = mapOf(
        "knox" to PoolStyle(0.9f, 1.0f, false),
        "vega" to PoolStyle(0.35f, 0.95f, true),     // barely misses
        "rook" to PoolStyle(1.7f, 1.4f, false),      // hits everything hard, pots by luck
        "nova" to PoolStyle(0.7f, 0.9f, true),
        "hawk" to PoolStyle(0.5f, 0.85f, true),      // patient, plays safe
        "sable" to PoolStyle(0.8f, 1.1f, false),
        "drake" to PoolStyle(1.3f, 1.3f, false),
        "wren" to PoolStyle(1.0f, 0.85f, true),
        "bishop" to PoolStyle(0.75f, 0.9f, true),    // slow and steady
        "echo" to PoolStyle(0.6f, 1.0f, false),
        "flint" to PoolStyle(0.55f, 0.9f, true),     // works out every angle first
        "juno" to PoolStyle(1.2f, 1.2f, false),      // hits hard and laughs when it goes in
    )
    private val DEFAULT = PoolStyle(1f, 1f, false)
    fun style(who: String) = STYLES[who] ?: DEFAULT
}

/** The other player's thinking: where to put the white, and the shot. */
object PoolAi {
    class Shot(val angle: Float, val power: Float)

    private class Candidate(val angle: Float, val power: Float, val cost: Float)

    /** The pots [g]'s player to move could go for, easiest first (no error in them). */
    private fun candidates(g: PoolGame): List<Candidate> {
        val me = g.turn
        val targets = when {
            g.onTheBlack(me) -> listOf(8)
            g.group(me) == PoolGame.Group.NONE -> (1..15).filter { it != 8 }
            else -> g.left(me)
        }.filter { !g.balls[it].down }
        val r = PoolGame.R
        val out = ArrayList<Candidate>()
        val cx = g.cue.x; val cy = g.cue.y
        for (t in targets) {
            val b = g.balls[t]
            for ((px, py, _) in PoolGame.POCKETS) {
                val tpx = px - b.x; val tpy = py - b.y; val tpl = hypot(tpx, tpy)
                val dx = tpx / tpl; val dy = tpy / tpl
                // Into a middle pocket only from a decent angle.
                if (abs(px - PoolGame.L / 2f) < 0.01f && abs(dy) < 0.45f) continue
                val gx = b.x - dx * 2f * r; val gy = b.y - dy * 2f * r
                val ax = gx - cx; val ay = gy - cy; val al = hypot(ax, ay)
                if (al < 0.001f) continue
                val cut = (ax * dx + ay * dy) / al
                if (cut < 0.2f) continue
                if (!clear(g, cx, cy, gx, gy, setOf(0, t)) || !clear(g, b.x, b.y, px, py, setOf(0, t))) continue
                val cost = al + tpl * 1.6f + (1f - cut) * 2.5f
                val power = (0.18f + (al + tpl / max(cut, 0.3f)) * 0.17f).coerceIn(0.16f, 0.85f)
                out += Candidate(atan2(ay, ax), power, cost)
            }
        }
        return out.sortedBy { it.cost }
    }

    private fun clear(g: PoolGame, x0: Float, y0: Float, x1: Float, y1: Float, skip: Set<Int>): Boolean {
        val dx = x1 - x0; val dy = y1 - y0; val l2 = dx * dx + dy * dy
        if (l2 == 0f) return true
        for (b in g.balls) {
            if (b.down || b.n in skip) continue
            val t = (((b.x - x0) * dx + (b.y - y0) * dy) / l2).coerceIn(0f, 1f)
            if (hypot(x0 + dx * t - b.x, y0 + dy * t - b.y) < 2f * PoolGame.R * 0.98f) return false
        }
        return true
    }

    /** Does this shot, played clean, keep the turn without a foul (or win)? */
    private fun works(g: PoolGame, angle: Float, power: Float): Boolean {
        val s = g.copy()
        val me = s.turn
        s.shoot(angle, power)
        s.runOut()
        val o = s.last ?: return false
        return o.winner == me || (o.winner == null && o.foul == null && o.keepsTurn)
    }

    /** The shot [who] plays now (the break, a pot they fancy, or something safe). */
    fun shot(g: PoolGame, who: String, rnd: Random): Shot {
        val st = PoolPlayers.style(who)
        if (g.breakShot) {
            // Full into the front of the pack.
            val a = atan2(PoolGame.WIDTH / 2f - g.cue.y + (rnd.nextFloat() - 0.5f) * 0.02f, PoolGame.FOOT_X - g.cue.x)
            return Shot(a, (0.92f * st.power).coerceIn(0.7f, 1f))
        }
        val cands = candidates(g)
        val pick = cands.take(6).firstOrNull { works(g, it.angle, it.power) }
            ?: cands.firstOrNull()?.takeIf { !st.safety || it.cost < 1.6f }
        if (pick != null) {
            val err = gauss(rnd) * st.aimError * (PI.toFloat() / 180f)
            return Shot(pick.angle + err, (pick.power * st.power * (0.92f + rnd.nextFloat() * 0.16f)).coerceIn(0.12f, 1f))
        }
        // Nothing on: a soft touch on one of theirs, so it isn't a foul.
        val me = g.turn
        val legal = when {
            g.onTheBlack(me) -> listOf(8)
            g.group(me) == PoolGame.Group.NONE -> (1..15).filter { it != 8 }
            else -> g.left(me)
        }.filter { !g.balls[it].down }
        val near = legal.filter { clear(g, g.cue.x, g.cue.y, g.balls[it].x, g.balls[it].y, setOf(0, it)) }
            .minByOrNull { hypot(g.balls[it].x - g.cue.x, g.balls[it].y - g.cue.y) }
            ?: legal.minByOrNull { hypot(g.balls[it].x - g.cue.x, g.balls[it].y - g.cue.y) }
        if (near == null) return Shot(rnd.nextFloat() * 6.283f, 0.5f)
        val b = g.balls[near]
        return Shot(atan2(b.y - g.cue.y, b.x - g.cue.x) + gauss(rnd) * st.aimError * 0.01f, 0.32f * st.power)
    }

    /** Where to put the white with ball in hand: wherever leaves the easiest pot. */
    fun placement(g: PoolGame): Pair<Float, Float> {
        var best: Pair<Float, Float>? = null; var bestCost = Float.MAX_VALUE
        for (i in 1..13) for (j in 1..6) {
            val x = PoolGame.L * i / 14f; val y = PoolGame.WIDTH * j / 7f
            if (!g.canPlace(x, y)) continue
            val s = g.copy()
            s.cue.x = x; s.cue.y = y
            val c = candidates(s).firstOrNull()?.cost ?: continue
            if (c < bestCost) { bestCost = c; best = x to y }
        }
        return best ?: (PoolGame.HEAD_X to PoolGame.WIDTH / 2f).let { p -> if (g.canPlace(p.first, p.second)) p else (PoolGame.L * 0.1f to PoolGame.WIDTH * 0.15f) }
    }

    private fun gauss(rnd: Random): Float {
        val u = max(1e-6f, rnd.nextFloat()); val v = rnd.nextFloat()
        return sqrt(-2f * kotlin.math.ln(u)) * cos(2f * PI.toFloat() * v)
    }
}
