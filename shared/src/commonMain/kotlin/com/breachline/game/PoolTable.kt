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
 * balls about on your own. Drag on the cloth to aim (a line shows where the white goes and where it sends the
 * ball it hits); pull the power bar on the right down and let go to shoot. With the white in hand, drag it
 * where you want it. They talk while they play, in the room with you (base_pool_* in the voice sheets).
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

    private val table = RectF()
    private var sc = 1f
    private val powerBar = RectF()
    private val leaveBox = RectF()
    private val againBox = RectF()

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val path = Path()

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
                if (leaveBox.contains(x, y)) { onClick(SoundId.UI_BACK); onLeave(); return }
                if (over) {
                    // The loser breaks the next one.
                    if (againBox.contains(x, y)) { onClick(SoundId.UI_CONFIRM); start(opponent, rnd.nextLong(), youBreak = game.winner != 0) }
                    return
                }
                if (!yourTurn || game.rolling) return
                if (powerBar.contains(x, y)) { powerPointer = id; powerStartY = y; power = 0f; return }
                val cx = tx(game.cue.x); val cy = ty(game.cue.y)
                if (game.ballInHand && hypot(x - cx, y - cy) < max(PoolGame.R * sc * 3f, 26f * density)) { handPointer = id; return }
                if (table.contains(x, y) || aimPointer < 0) { aimPointer = id; setAim(x, y) }
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) {
                val pid = e.getPointerId(k); val px = e.getX(k); val py = e.getY(k)
                when (pid) {
                    aimPointer -> setAim(px, py)
                    handPointer -> game.place(((px - table.left) / sc).coerceIn(PoolGame.R, PoolGame.L - PoolGame.R), ((py - table.top) / sc).coerceIn(PoolGame.R, PoolGame.WIDTH - PoolGame.R))
                    powerPointer -> power = ((py - powerStartY) / (powerBar.height() * 0.85f)).coerceIn(0f, 1f)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (id == powerPointer) {
                    powerPointer = -1
                    if (power > 0.03f && e.actionMasked != MotionEvent.ACTION_CANCEL) shoot(aim, power)
                    power = 0f
                }
                if (id == aimPointer) aimPointer = -1
                if (id == handPointer) handPointer = -1
            }
        }
    }

    private fun setAim(x: Float, y: Float) {
        val cx = tx(game.cue.x); val cy = ty(game.cue.y)
        if (hypot(x - cx, y - cy) > 4f) aim = atan2(y - cy, x - cx)
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        p.style = Paint.Style.FILL
        p.color = 0xFF141010.toInt(); c.drawRect(0f, 0f, w, h, p)
        // Room for the names along the top and the power bar on the right.
        val top = safe.top + 58f * d
        val barW = 54f * d
        val availW = safe.width() - 2f * 16f * d - barW - 18f * d
        val availH = safe.bottom - top - 14f * d
        val rail = 0.085f
        sc = min(availW / (PoolGame.L + 2f * rail), availH / (PoolGame.WIDTH + 2f * rail))
        val tw = PoolGame.L * sc; val th = PoolGame.WIDTH * sc
        val rp = rail * sc
        val left = safe.left + 16f * d + rp + (availW - tw - 2f * rp) / 2f
        val tTop = top + rp + (availH - th - 2f * rp) / 2f
        table.set(left, tTop, left + tw, tTop + th)
        // The rails, the cushions, the cloth.
        p.color = 0xFF3A2212.toInt(); c.drawRoundRect(table.left - rp, table.top - rp, table.right + rp, table.bottom + rp, rp * 0.6f, rp * 0.6f, p)
        p.color = 0xFF5A3620.toInt(); c.drawRoundRect(table.left - rp * 0.82f, table.top - rp * 0.82f, table.right + rp * 0.82f, table.bottom + rp * 0.82f, rp * 0.5f, rp * 0.5f, p)
        p.color = 0xFF145A30.toInt(); c.drawRect(table.left - rp * 0.32f, table.top - rp * 0.32f, table.right + rp * 0.32f, table.bottom + rp * 0.32f, p)
        p.color = 0xFF1C7A40.toInt(); c.drawRect(table, p)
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
            p.color = 0xAAFFFFFF.toInt(); p.strokeWidth = 1.6f * d; p.style = Paint.Style.STROKE
            c.drawLine(cx, cy, tx(g.gx), ty(g.gy), p)
            c.drawCircle(tx(g.gx), ty(g.gy), PoolGame.R * sc, p)
            if (g.hit >= 0) {
                p.color = 0x88FFE070.toInt()
                val b = game.balls[g.hit]
                c.drawLine(tx(b.x), ty(b.y), tx(b.x + g.ox * 0.35f), ty(b.y + g.oy * 0.35f), p)
            }
            p.style = Paint.Style.FILL
        }
        // The balls.
        for (b in game.balls) if (!b.down) ball(c, tx(b.x), ty(b.y), PoolGame.R * sc, b.n)
        // The cue, drawn back from the white by how hard you're pulling.
        if (aiming) {
            val cx = tx(game.cue.x); val cy = ty(game.cue.y)
            val pull = (if (yourTurn) power else ((think - 0.7f) / 1.4f).coerceIn(0f, 1f) * 0.6f) * 0.25f * sc
            val gap = PoolGame.R * sc * 1.6f + pull
            val len = 1.4f * sc
            val ux = -cos(a); val uy = -sin(a)
            p.strokeWidth = 5f * d; p.color = 0xFFC8A070.toInt()
            c.drawLine(cx + ux * gap, cy + uy * gap, cx + ux * (gap + len), cy + uy * (gap + len), p)
            p.strokeWidth = 7f * d; p.color = 0xFF3A2414.toInt()
            c.drawLine(cx + ux * (gap + len * 0.7f), cy + uy * (gap + len * 0.7f), cx + ux * (gap + len), cy + uy * (gap + len), p)
            p.strokeWidth = 5f * d; p.color = 0xFF5A8AC8.toInt()
            c.drawLine(cx + ux * gap, cy + uy * gap, cx + ux * (gap + 0.025f * sc), cy + uy * (gap + 0.025f * sc), p)
        }
        if (game.ballInHand && yourTurn && !game.rolling) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xCCE8C547.toInt()
            c.drawCircle(tx(game.cue.x), ty(game.cue.y), PoolGame.R * sc * 2.2f, p); p.style = Paint.Style.FILL
        }

        // Power bar.
        powerBar.set(safe.right - 16f * d - barW, table.top, safe.right - 16f * d, table.bottom)
        p.color = 0xFF1E1A14.toInt(); c.drawRoundRect(powerBar, 10f * d, 10f * d, p)
        val fillH = powerBar.height() * power
        p.color = if (power > 0.8f) 0xFFE0503A.toInt() else 0xFFE8C547.toInt()
        c.drawRoundRect(powerBar.left + 5f * d, powerBar.top + 5f * d, powerBar.right - 5f * d, powerBar.top + 5f * d + max(0f, fillH - 10f * d), 7f * d, 7f * d, p)
        text.textAlign = Paint.Align.CENTER; text.textSize = 9.5f * d; text.letterSpacing = 0.1f; text.color = 0xFF8C7A52.toInt()
        // Pull it down from the top, let go to shoot.
        c.drawText(if (yourTurn && !over) "PULL ↓" else "", powerBar.centerX(), powerBar.top - 6f * d, text)
        c.drawText(if (yourTurn && !over && power > 0f) "${(power * 100).toInt()}%" else "", powerBar.centerX(), powerBar.bottom + 12f * d, text)

        // Names, groups, what's left, whose shot.
        val yTop = safe.top + 26f * d
        side(c, safe.left + 16f * d, yTop, "COMMAND", 0, Paint.Align.LEFT)
        side(c, safe.right - 16f * d - barW - 18f * d, yTop, opponent?.uppercase() ?: "", 1, Paint.Align.RIGHT)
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
        p.style = Paint.Style.FILL
        p.color = if (main) 0xFFE8C547.toInt() else 0xCC1A1812.toInt()
        c.drawRoundRect(box, 8f * d, 8f * d, p)
        if (!main) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0x88E8C547.toInt(); c.drawRoundRect(box, 8f * d, 8f * d, p); p.style = Paint.Style.FILL }
        text.textAlign = Paint.Align.CENTER; text.textSize = 12f * d; text.letterSpacing = 0.12f
        text.color = if (main) 0xFF0A0C0A.toInt() else 0xFFE8C547.toInt()
        c.drawText(label, box.centerX(), box.centerY() + 4f * d, text)
    }

    companion object {
        /** The white, then 1–8 (and 9–15 carry 1–7's colours as stripes). */
        private val COLOURS = intArrayOf(
            0xFFF6F3EA.toInt(), 0xFFF0C020.toInt(), 0xFF1E46B4.toInt(), 0xFFD0281E.toInt(), 0xFF5A2A88.toInt(),
            0xFFF07818.toInt(), 0xFF1E7A3A.toInt(), 0xFF7A1E1E.toInt(), 0xFF121212.toInt(),
        )
    }
}
