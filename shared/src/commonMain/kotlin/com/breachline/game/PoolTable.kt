package com.breachline.game

import com.breachline.game.core.PoolAi
import com.breachline.game.core.PoolGame
import com.breachline.game.core.SoundId
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.Path
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The bar's pool table, from above, filling the screen: you (Command) against one of the squad, or knocking
 * balls about on your own. Drag anywhere on the cloth to turn the cue round the white (it never jumps to your
 * finger); the wheel on the left turns it a hair at a time. Pull the cue on the right down and let go to
 * shoot: the further back, the harder. With the white in hand, drag it where you want it. Walking away
 * mid-game asks first: it hands them the game. They talk while they play, in the room with you
 * (base_pool_* in the voice sheets).
 */
class PoolTable(
    private val density: Float,
    private val onClick: (SoundId) -> Unit,
    /** Says a line of [who]'s ("command" for you) for [situation]; returns how long it takes. */
    private val say: (who: String, situation: String) -> Float,
    /** A game against someone's over: who, and whether you won. */
    private val onResult: (opponent: String, won: Boolean) -> Unit,
    /** You've put the cue down and walked away. */
    private val onLeave: () -> Unit,
) {
    var game = PoolGame()
        private set
    /** Who you're playing, or null on your own. */
    var opponent: String? = null
        private set
    private var rnd = Random(1)
    private var time = 0f
    private var aim = 0f
    private var power = 0f
    private var lastOutcome: PoolGame.Outcome? = null
    private var recorded = false
    private var message = ""
    private var messageUntil = 0f
    private var talkFree = 0f
    // The other player's turn: thinking, lining it up, then the shot.
    private var think = 0f
    private var planned: PoolAi.Shot? = null
    private var shownAim = 0f
    // Touches.
    private var aimPointer = -1
    private var powerPointer = -1
    private var handPointer = -1
    private var powerStartY = 0f
    private var finePointer = -1
    private var lastX = 0f
    private var lastY = 0f
    /** How far the fine wheel's turned (for drawing its ridges). */
    private var wheel = 0f
    /** "Put the cue down?" is up. */
    var confirmingQuit = false
        private set

    private val table = RectF()
    private var sc = 1f
    private val powerBar = RectF()
    private val fineBar = RectF()
    private val concedeBox = RectF()
    private val stayBox = RectF()
    private val leaveBox = RectF()
    private val againBox = RectF()

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val sans = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val sansPlain = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val path = Path()

    /** Where the cue's pointing (radians). */
    val aimAngle get() = aim
    val yourTurn get() = opponent == null || game.turn == 0
    val over get() = game.winner != null

    /** A new game against [who] (null: on your own); you break the first game, then it alternates. */
    fun start(who: String?, seed: Long, youBreak: Boolean = true, opening: String = "base_pool_yes") {
        opponent = who
        rnd = Random(seed)
        game = PoolGame(seed, if (who == null || youBreak) 0 else 1)
        lastOutcome = null
        recorded = false
        groupsWere = 0
        aim = 0f; power = 0f; think = 0f; planned = null
        confirmingQuit = false
        message = if (who == null) "On your own: break" else if (game.turn == 0) "Your break" else "${who.uppercase()} breaks"
        messageUntil = time + 2.5f
        talkFree = time
        if (who != null) {
            talk("command", "base_pool_offer")
            talk(who, opening, force = true)
        }
    }

    private fun talk(who: String, situation: String, chance: Float = 1f, force: Boolean = false) {
        if (!force && (time < talkFree || rnd.nextFloat() > chance)) return
        val start = max(time, talkFree)
        talkFree = start + say(who, situation) + 0.4f
    }

    /** Shoots for you now (for the tests and screenshots). */
    fun shoot(angle: Float, pow: Float) {
        if (!yourTurn || game.rolling || over) return
        game.shoot(angle, pow)
        onClick(SoundId.UI_CLICK)
    }

    fun update(dt: Float) {
        time += dt
        if (game.rolling) {
            game.update(dt)
            if (!game.rolling) settled()
            return
        }
        if (over || yourTurn) return
        // Their turn: a moment's thought, the white placed if it's in hand, the cue lined up, then the shot.
        val who = opponent ?: return
        think += dt
        if (planned == null && think > 0.7f) {
            if (game.ballInHand) PoolAi.placement(game).let { (x, y) -> game.place(x, y) }
            planned = PoolAi.shot(game, who, rnd)
            shownAim = planned!!.angle + (rnd.nextFloat() - 0.5f) * 0.6f
        }
        val pl = planned ?: return
        shownAim += (pl.angle - shownAim) * min(1f, dt * 4f)
        if (think > 2.1f) {
            game.shoot(pl.angle, pl.power)
            planned = null; think = 0f
        }
    }

    /** A shot's over: what it came to, and what they say about it. */
    private fun settled() {
        val o = game.last ?: return
        if (o === lastOutcome) return
        lastOutcome = o
        val who = opponent
        val mine = o.shooter == 0
        message = when {
            o.winner != null -> if (who == null) "Cleared the table" else if (o.winner == 0) "You win" else "${who.uppercase()} wins"
            o.foul != null -> "Foul: ${o.foul}. " + (if (who == null) "White in hand" else if (game.turn == 0) "White in hand" else "${who.uppercase()} has the white in hand")
            o.potted.any { it != 0 } && game.group(o.shooter) != PoolGame.Group.NONE && lastGroupsNews(o) -> "${if (mine) "You're" else "${who?.uppercase()}'s"} on ${game.group(o.shooter).label.lowercase()}"
            o.keepsTurn -> if (mine) "Shoot again" else "${who?.uppercase()} again"
            else -> if (who == null) "" else if (game.turn == 0) "Your shot" else "${who.uppercase()}'s shot"
        }
        messageUntil = time + 2.6f
        if (o.winner != null && who != null && !recorded) { recorded = true; onResult(who, o.winner == 0) }
        if (who == null) { if (o.winner != null) onClick(SoundId.UI_CONFIRM); return }
        when {
            o.winner == 0 -> { talk(who, "base_pool_lose", force = true); talk("command", "base_pool_win", force = true); onClick(SoundId.UI_CONFIRM) }
            o.winner == 1 -> { talk(who, "base_pool_win", force = true); talk("command", "base_pool_lose", force = true) }
            !mine && o.foul != null -> talk(who, "base_pool_foul", 0.8f)
            !mine && o.keepsTurn -> talk(who, "base_pool_pot", 0.45f).also { talk("command", "base_pool_good", 0.15f) }
            !mine -> talk(who, "base_pool_miss", 0.45f)
            o.foul != null -> talk(who, "base_pool_tease", 0.6f)
            o.keepsTurn -> talk(who, "base_pool_nice", 0.35f)
        }
    }

    private var groupsWere = 0
    private fun lastGroupsNews(o: PoolGame.Outcome): Boolean {
        val now = if (game.group(0) == PoolGame.Group.NONE) 0 else 1
        val news = now != groupsWere
        groupsWere = now
        return news && o.winner == null
    }

    private fun tx(x: Float) = table.left + x * sc
    private fun ty(y: Float) = table.top + y * sc

    fun onTouch(e: MotionEvent) {
        val i = e.actionIndex
        val id = e.getPointerId(i)
        val x = e.getX(i); val y = e.getY(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (confirmingQuit) {
                    if (concedeBox.contains(x, y)) concede()
                    else if (stayBox.contains(x, y)) { onClick(SoundId.UI_BACK); confirmingQuit = false }
                    return
                }
                if (leaveBox.contains(x, y)) { quit(); return }
                if (over) {
                    // The loser breaks the next one.
                    if (againBox.contains(x, y)) { onClick(SoundId.UI_CONFIRM); start(opponent, rnd.nextLong(), youBreak = game.winner != 0) }
                    return
                }
                if (!yourTurn || game.rolling) return
                if (powerBar.contains(x, y)) { powerPointer = id; powerStartY = y; power = 0f; return }
                if (fineBar.contains(x, y)) { finePointer = id; lastY = y; return }
                val cx = tx(game.cue.x); val cy = ty(game.cue.y)
                if (game.ballInHand && hypot(x - cx, y - cy) < max(PoolGame.R * sc * 3f, 26f * density)) { handPointer = id; return }
                if (aimPointer < 0) { aimPointer = id; lastX = x; lastY = y }
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) {
                val pid = e.getPointerId(k); val px = e.getX(k); val py = e.getY(k)
                when (pid) {
                    aimPointer -> { turn(lastX, lastY, px, py); lastX = px; lastY = py }
                    finePointer -> { aim += (py - lastY) / density * FINE; wheel += py - lastY; lastY = py }
                    handPointer -> game.place(((px - table.left) / sc).coerceIn(PoolGame.R, PoolGame.L - PoolGame.R), ((py - table.top) / sc).coerceIn(PoolGame.R, PoolGame.WIDTH - PoolGame.R))
                    powerPointer -> power = ((py - powerStartY) / (powerBar.height() * 0.7f)).coerceIn(0f, 1f)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (id == powerPointer) {
                    powerPointer = -1
                    if (power > 0.03f && e.actionMasked != MotionEvent.ACTION_CANCEL) shoot(aim, power)
                    power = 0f
                }
                if (id == aimPointer) aimPointer = -1
                if (id == finePointer) finePointer = -1
                if (id == handPointer) handPointer = -1
            }
        }
    }

    /**
     * A drag from (x0, y0) to (x1, y1) turns the cue round the white by the angle it sweeps round it, the way
     * you'd walk round the table; close in to the white it turns gently, so it doesn't spin.
     */
    private fun turn(x0: Float, y0: Float, x1: Float, y1: Float) {
        val rx = x0 - tx(game.cue.x); val ry = y0 - ty(game.cue.y)
        val mx = x1 - x0; val my = y1 - y0
        val r = max(hypot(rx, ry), 90f * density)
        aim += (rx * my - ry * mx) / (r * r)
    }

    /** QUIT: on your own you just go; against someone, they get asked first, and it hands them the game. */
    private fun quit() {
        onClick(SoundId.UI_BACK)
        if (over || opponent == null || game.rolling) { onLeave(); return }
        confirmingQuit = true
        aimPointer = -1; powerPointer = -1; finePointer = -1; handPointer = -1; power = 0f
    }

    /** You put the cue down mid-game: it's theirs, and it counts. */
    fun concede() {
        val who = opponent ?: return
        confirmingQuit = false
        onClick(SoundId.UI_CONFIRM)
        if (!recorded && !over) {
            recorded = true
            game.concede(0)
            onResult(who, false)
            talk("command", "base_pool_lose", force = true)
            talk(who, "base_pool_win", force = true)
        }
        message = "You concede. ${who.uppercase()} wins"
        messageUntil = time + 3f
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        p.style = Paint.Style.FILL
        p.color = 0xFF141010.toInt(); c.drawRect(0f, 0f, w, h, p)
        // Room for the names along the top and the power bar on the right.
        val top = safe.top + 58f * d
        val barW = 58f * d
        val fineW = 34f * d
        val availW = safe.width() - 2f * 16f * d - barW - fineW - 2f * 16f * d
        val availH = safe.bottom - top - 14f * d
        val rail = 0.085f
        sc = min(availW / (PoolGame.L + 2f * rail), availH / (PoolGame.WIDTH + 2f * rail))
        val tw = PoolGame.L * sc; val th = PoolGame.WIDTH * sc
        val rp = rail * sc
        val left = safe.left + 16f * d + fineW + 16f * d + rp + (availW - tw - 2f * rp) / 2f
        val tTop = top + rp + (availH - th - 2f * rp) / 2f
        table.set(left, tTop, left + tw, tTop + th)
        // The rails, the cushions, the cloth.
        p.color = 0xFF3A2212.toInt(); c.drawRoundRect(table.left - rp, table.top - rp, table.right + rp, table.bottom + rp, rp * 0.6f, rp * 0.6f, p)
        p.color = 0xFF5A3620.toInt(); c.drawRoundRect(table.left - rp * 0.82f, table.top - rp * 0.82f, table.right + rp * 0.82f, table.bottom + rp * 0.82f, rp * 0.5f, rp * 0.5f, p)
        p.color = 0xFF145A30.toInt(); c.drawRect(table.left - rp * 0.32f, table.top - rp * 0.32f, table.right + rp * 0.32f, table.bottom + rp * 0.32f, p)
        p.shader = com.siegeline.gfx.RadialGradient(table.centerX(), table.centerY(), tw * 0.62f, 0xFF23914D.toInt(), 0xFF155E31.toInt(), com.siegeline.gfx.Shader.TileMode.CLAMP)
        c.drawRect(table, p)
        p.shader = null
        // The diamonds on the rails, the head string and the foot spot.
        p.color = 0xFFE8D8A8.toInt()
        for (k in 1..7) if (k != 4) { val x = table.left + tw * k / 8f; c.drawCircle(x, table.top - rp * 0.62f, 2.2f * d, p); c.drawCircle(x, table.bottom + rp * 0.62f, 2.2f * d, p) }
        for (k in 1..3) { val y = table.top + th * k / 4f; c.drawCircle(table.left - rp * 0.62f, y, 2.2f * d, p); c.drawCircle(table.right + rp * 0.62f, y, 2.2f * d, p) }
        p.color = 0x30FFFFFF; c.drawLine(tx(PoolGame.HEAD_X), table.top, tx(PoolGame.HEAD_X), table.bottom, p)
        c.drawCircle(tx(PoolGame.FOOT_X), ty(PoolGame.WIDTH / 2f), 2f * d, p)
        // The pockets.
        for ((px, py, pr) in PoolGame.POCKETS) {
            p.color = 0xFF0A0806.toInt(); c.drawCircle(tx(px), ty(py), pr * sc * 0.92f, p)
            p.color = 0xFF2A1A10.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; c.drawCircle(tx(px), ty(py), pr * sc * 0.92f, p); p.style = Paint.Style.FILL
        }

        // Aiming: the line from the white to where it meets a ball, the ghost white there, the way the ball goes.
        val aiming = !game.rolling && !over && (yourTurn || planned != null)
        val a = if (yourTurn) aim else shownAim
        if (aiming) {
            val g = game.aim(a)
            val cx = tx(game.cue.x); val cy = ty(game.cue.y)
            p.color = 0xCCFFFFFF.toInt(); p.strokeWidth = 1.4f * d; p.style = Paint.Style.STROKE
            c.drawLine(cx, cy, tx(g.gx), ty(g.gy), p)
            p.strokeWidth = 1.6f * d
            c.drawCircle(tx(g.gx), ty(g.gy), PoolGame.R * sc, p)
            if (g.hit >= 0) {
                // Where the ball goes, and (fainter) where the white glances off to.
                p.color = 0xCCFFFFFF.toInt()
                val b = game.balls[g.hit]
                c.drawLine(tx(b.x), ty(b.y), tx(b.x + g.ox * 0.3f), ty(b.y + g.oy * 0.3f), p)
                val ex = g.gx - b.x; val ey = g.gy - b.y
                val el = hypot(ex, ey).coerceAtLeast(1e-4f)
                // The white leaves at right angles to the line between them.
                val dx = cos(a); val dy = sin(a)
                val side = if (dx * (-ey) + dy * ex > 0f) 1f else -1f
                p.color = 0x55FFFFFF
                c.drawLine(tx(g.gx), ty(g.gy), tx(g.gx - ey / el * side * 0.12f), ty(g.gy + ex / el * side * 0.12f), p)
            }
            p.style = Paint.Style.FILL
        }
        // The balls.
        for (b in game.balls) if (!b.down) ball(c, tx(b.x), ty(b.y), PoolGame.R * sc, b.n)
        // The cue, drawn back from the white by how hard you're pulling.
        if (aiming) {
            val cx = tx(game.cue.x); val cy = ty(game.cue.y)
            val pull = (if (yourTurn) power else ((think - 0.7f) / 1.4f).coerceIn(0f, 1f) * 0.6f) * 0.25f * sc
            val gap = PoolGame.R * sc * 1.5f + pull
            // Kept over the table (it runs out over the rail, never over the controls).
            c.save(); c.clipRect(table.left - rp, table.top - rp, table.right + rp, table.bottom + rp)
            cue(c, cx - cos(a) * gap, cy - sin(a) * gap, -cos(a), -sin(a), 1.45f * sc, 4.6f * d)
            c.restore()
        }
        if (game.ballInHand && yourTurn && !game.rolling) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xCCE8C547.toInt()
            c.drawCircle(tx(game.cue.x), ty(game.cue.y), PoolGame.R * sc * 2.2f, p); p.style = Paint.Style.FILL
        }

        // The power cue on the right: pull it down and let go. The further back, the harder.
        powerBar.set(safe.right - 16f * d - barW, table.top - rp, safe.right - 16f * d, table.bottom + rp)
        panel(c, powerBar)
        val live = yourTurn && !over && !game.rolling
        val travel = powerBar.height() * 0.7f
        // Notches down the side, warming to red at the bottom.
        for (k in 0..10) {
            val f = k / 10f
            val ny = powerBar.top + 22f * d + travel * f
            p.color = when { power >= f && power > 0f -> if (f > 0.8f) 0xFFE0503A.toInt() else 0xFFE8C547.toInt(); else -> 0x40FFFFFF }
            val nw = if (k % 5 == 0) 9f * d else 5f * d
            c.drawRect(powerBar.right - 8f * d - nw, ny - 0.8f * d, powerBar.right - 8f * d, ny + 0.8f * d, p)
        }
        // The cue itself, tip up, sliding down as you pull.
        c.save()
        c.clipRect(powerBar.left + 2f * d, powerBar.top + 6f * d, powerBar.right - 2f * d, powerBar.bottom - 6f * d)
        val tipY = powerBar.top + 22f * d + travel * power
        cue(c, powerBar.centerX() - 6f * d, tipY, 0f, 1f, powerBar.height() * 1.1f, 7f * d, alpha = if (live) 255 else 110)
        c.restore()
        if (live && power == 0f && powerPointer < 0) {
            // A nudge: the arrow pulses down.
            val bob = ((time * 1.6f) % 1f) * 10f * d
            text.textAlign = Paint.Align.CENTER; text.textSize = 14f * d; text.letterSpacing = 0f
            text.color = 0xCCE8C547.toInt()
            c.drawText("↓", powerBar.centerX() + 10f * d, powerBar.top + powerBar.height() * 0.45f + bob, text)
        }
        // The fine wheel on the left: drag it up or down to turn the cue a hair.
        fineBar.set(safe.left + 16f * d, table.top + th * 0.12f, safe.left + 16f * d + fineW, table.bottom - th * 0.12f)
        panel(c, fineBar)
        c.save(); c.clipRect(fineBar.left + 3f * d, fineBar.top + 4f * d, fineBar.right - 3f * d, fineBar.bottom - 4f * d)
        val step = 9f * d
        val off = ((wheel % step) + step) % step
        var ry = fineBar.top - step + off
        while (ry < fineBar.bottom + step) {
            // Ridges, brighter in the middle as if it's a drum.
            val f = 1f - kotlin.math.abs((ry - fineBar.centerY()) / (fineBar.height() / 2f)).coerceIn(0f, 1f)
            p.color = (((40 + 120 * f).toInt()) shl 24) or 0xE8D8A8
            c.drawRect(fineBar.left + 7f * d, ry - 1f * d, fineBar.right - 7f * d, ry + 1f * d, p)
            ry += step
        }
        c.restore()
        text.textAlign = Paint.Align.CENTER; text.textSize = 8.5f * d; text.letterSpacing = 0.12f; text.color = 0xFF8C7A52.toInt()
        c.drawText("FINE", fineBar.centerX(), fineBar.bottom + 13f * d, text)

        // Names, groups, what's left, whose shot.
        val yTop = safe.top + 26f * d
        side(c, safe.left + 16f * d, yTop, "COMMAND", 0, Paint.Align.LEFT)
        side(c, safe.right - 16f * d, yTop, opponent?.uppercase() ?: "", 1, Paint.Align.RIGHT)
        leaveBox.set(w / 2f - 46f * d, safe.top + 8f * d, w / 2f + 46f * d, safe.top + 34f * d)
        button(c, leaveBox, if (over) "LEAVE" else "QUIT", false)
        if (time < messageUntil && message.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER; text.textSize = 14f * d; text.letterSpacing = 0.08f
            val mw = text.measureText(message) + 30f * d
            // Along the bottom of the cloth, out of the way of the play.
            val my = table.bottom - 26f * d
            p.color = 0xAA000000.toInt(); c.drawRoundRect(table.centerX() - mw / 2f, my - 20f * d, table.centerX() + mw / 2f, my + 10f * d, 8f * d, 8f * d, p)
            text.color = 0xFFF4ECD8.toInt(); c.drawText(message, table.centerX(), my, text)
        }
        againBox.setEmpty()
        if (over) {
            againBox.set(table.centerX() - 80f * d, table.centerY() - 19f * d, table.centerX() + 80f * d, table.centerY() + 19f * d)
            button(c, againBox, if (opponent == null) "RACK 'EM AGAIN" else "ANOTHER GAME", true)
        }
        concedeBox.setEmpty(); stayBox.setEmpty()
        if (confirmingQuit) askQuit(c, w, h)
    }

    /** "Put the cue down?": walking away mid-game hands them the win. */
    private fun askQuit(c: Canvas, w: Float, h: Float) {
        val d = density
        val who = opponent?.uppercase() ?: return
        p.color = 0x99000000.toInt(); c.drawRect(0f, 0f, w, h, p)
        val bw = min(360f * d, w - 40f * d); val bh = 150f * d
        val box = RectF(w / 2f - bw / 2f, h / 2f - bh / 2f, w / 2f + bw / 2f, h / 2f + bh / 2f)
        p.color = 0xF2161410.toInt(); c.drawRoundRect(box, 14f * d, 14f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0x88E8C547.toInt()
        c.drawRoundRect(box, 14f * d, 14f * d, p); p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.CENTER
        text.typeface = sans; text.textSize = 17f * d; text.letterSpacing = 0.04f; text.color = 0xFFF4ECD8.toInt()
        c.drawText("Put the cue down?", box.centerX(), box.top + 36f * d, text)
        text.typeface = sansPlain; text.textSize = 13f * d; text.letterSpacing = 0f; text.color = 0xFFB8AC90.toInt()
        c.drawText("$who takes this game if you walk away.", box.centerX(), box.top + 62f * d, text)
        val gap = 10f * d
        val bW = (bw - 3f * gap) / 2f
        stayBox.set(box.left + gap, box.bottom - 54f * d, box.left + gap + bW, box.bottom - 14f * d)
        concedeBox.set(stayBox.right + gap, stayBox.top, box.right - gap, stayBox.bottom)
        button(c, stayBox, "KEEP PLAYING", true)
        button(c, concedeBox, "CONCEDE", false)
        text.typeface = mono
    }

    /** A panel for the side controls. */
    private fun panel(c: Canvas, r: RectF) {
        val d = density
        p.color = 0xFF1C1712.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0x40E8C547
        c.drawRoundRect(r, 12f * d, 12f * d, p); p.style = Paint.Style.FILL
    }

    /**
     * A cue from its tip at (x, y) running back along (ux, uy) for [len]: the blue chalked tip, the white
     * ferrule, the long maple shaft, then the dark wrapped butt with a brass ring.
     */
    private fun cue(c: Canvas, x: Float, y: Float, ux: Float, uy: Float, len: Float, width: Float, alpha: Int = 255) {
        val d = density
        fun seg(f0: Float, f1: Float, w0: Float, col: Int) {
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.BUTT; p.strokeWidth = w0
            p.color = (col and 0xFFFFFF) or (alpha shl 24)
            c.drawLine(x + ux * len * f0, y + uy * len * f0, x + ux * len * f1, y + uy * len * f1, p)
        }
        // A soft shadow under it.
        p.style = Paint.Style.STROKE; p.strokeWidth = width * 1.2f; p.color = (alpha / 4) shl 24
        c.drawLine(x + 2f * d, y + 3f * d, x + ux * len + 2f * d, y + uy * len + 3f * d, p)
        seg(0f, 0.012f, width * 0.62f, 0x3A6EC8)
        seg(0.012f, 0.04f, width * 0.66f, 0xF2EEE4)
        seg(0.04f, 0.38f, width * 0.72f, 0xE2C896)
        seg(0.38f, 0.66f, width * 0.86f, 0xCFAE78)
        seg(0.66f, 0.68f, width * 0.95f, 0xC9A445)
        seg(0.68f, 0.9f, width, 0x2A1A10)
        seg(0.9f, 0.995f, width * 1.06f, 0x4A2C18)
        seg(0.995f, 1f, width * 1.06f, 0x111111)
        // A highlight down one side of the shaft.
        p.strokeWidth = width * 0.16f; p.color = ((alpha * 0.35f).toInt() shl 24) or 0xFFFFFF
        val ox = -uy * width * 0.2f; val oy = ux * width * 0.2f
        c.drawLine(x + ox + ux * len * 0.05f, y + oy + uy * len * 0.05f, x + ox + ux * len * 0.66f, y + oy + uy * len * 0.66f, p)
        p.style = Paint.Style.FILL
    }

    private fun side(c: Canvas, x: Float, y: Float, name: String, who: Int, align: Paint.Align) {
        if (name.isEmpty()) return
        val d = density
        val now = !over && game.turn == who && (opponent != null || who == 0)
        text.textAlign = align; text.textSize = 13f * d; text.letterSpacing = 0.12f
        text.color = if (now) 0xFFE8C547.toInt() else 0xFF8C7A52.toInt()
        val g = game.group(who)
        c.drawText((if (now) "▶ " else "") + name + " · " + (if (game.onTheBlack(who)) "ON THE BLACK" else g.label), x, y, text)
        // What they've still to pot, small.
        val left = if (g == PoolGame.Group.NONE) emptyList() else game.left(who)
        val r = 5.5f * d
        var bx = if (align == Paint.Align.LEFT) x + r else x - r
        for (n in left) { ball(c, bx, y + 14f * d, r, n); bx += if (align == Paint.Align.LEFT) r * 2.4f else -r * 2.4f }
    }

    private fun ball(c: Canvas, x: Float, y: Float, r: Float, n: Int) {
        p.style = Paint.Style.FILL
        p.color = 0x55000000; c.drawCircle(x + r * 0.18f, y + r * 0.22f, r, p)
        val col = COLOURS[if (n == 0) 0 else if (n > 8) n - 8 else n]
        if (n in 9..15) {
            p.color = 0xFFF4F0E4.toInt(); c.drawCircle(x, y, r, p)
            // The stripe: the middle band of the ball.
            path.reset()
            val k = 0.58f
            val steps = 8
            for (s in 0..steps) { val t = -k + 2f * k * s / steps; val xx = kotlin.math.sqrt(1f - t * t); if (s == 0) path.moveTo(x + r * xx, y + r * t) else path.lineTo(x + r * xx, y + r * t) }
            for (s in steps downTo 0) { val t = -k + 2f * k * s / steps; val xx = kotlin.math.sqrt(1f - t * t); path.lineTo(x - r * xx, y + r * t) }
            path.close()
            p.color = col; c.drawPath(path, p)
        } else {
            p.color = col; c.drawCircle(x, y, r, p)
        }
        if (n != 0) {
            p.color = 0xFFF8F4EA.toInt(); c.drawCircle(x, y, r * 0.48f, p)
            text.textAlign = Paint.Align.CENTER; text.textSize = r * 0.72f; text.letterSpacing = 0f; text.color = 0xFF141414.toInt()
            c.drawText(n.toString(), x, y + r * 0.26f, text)
        }
        p.color = 0x66FFFFFF; c.drawCircle(x - r * 0.35f, y - r * 0.38f, r * 0.22f, p)
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        val rr = box.height() / 2f
        p.style = Paint.Style.FILL
        if (main) {
            p.color = 0xFFB8962E.toInt(); c.drawRoundRect(box.left, box.top + 2f * d, box.right, box.bottom + 2f * d, rr, rr, p)
        }
        p.color = if (main) 0xFFE8C547.toInt() else 0xD91A1812.toInt()
        c.drawRoundRect(box, rr, rr, p)
        if (!main) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0x88E8C547.toInt(); c.drawRoundRect(box, rr, rr, p); p.style = Paint.Style.FILL }
        text.typeface = sans; text.textAlign = Paint.Align.CENTER; text.textSize = 13f * d; text.letterSpacing = 0.08f
        text.color = if (main) 0xFF0A0C0A.toInt() else 0xFFE8C547.toInt()
        c.drawText(label, box.centerX(), box.centerY() + 4.5f * d, text)
        text.typeface = mono
    }

    companion object {
        /** The fine wheel: radians per dp dragged. */
        private const val FINE = 0.0015f
        /** The white, then 1–8 (and 9–15 carry 1–7's colours as stripes). */
        private val COLOURS = intArrayOf(
            0xFFF6F3EA.toInt(), 0xFFF0C020.toInt(), 0xFF1E46B4.toInt(), 0xFFD0281E.toInt(), 0xFF5A2A88.toInt(),
            0xFFF07818.toInt(), 0xFF1E7A3A.toInt(), 0xFF7A1E1E.toInt(), 0xFF121212.toInt(),
        )
    }
}
