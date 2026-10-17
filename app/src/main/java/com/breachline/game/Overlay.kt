package com.breachline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Everything 2D, drawn over the 3D view: the HUD in the top part and the thumb controls in the
 * bottom panel. Also owns all touch handling.
 */
class Overlay(
    context: Context,
    private val shared: SharedInput,
    private val snapshot: () -> HudSnapshot?,
    private val onStart: () -> Unit,
) : View(context) {
    private val d = resources.displayMetrics.density
    var split = 0f
        private set
    var topInset = 0f

    // ---------------------------------------------------------------- controls

    private class Stick {
        var homeX = 0f; var homeY = 0f; var baseX = 0f; var baseY = 0f; var knobX = 0f; var knobY = 0f
        var radius = 1f
        var pointer = -1
        val active get() = pointer >= 0
        var vx = 0f; var vy = 0f
        fun begin(id: Int, x: Float, y: Float) { pointer = id; baseX = x; baseY = y; knobX = x; knobY = y; vx = 0f; vy = 0f }
        fun drag(x: Float, y: Float) {
            var dx = x - baseX; var dy = y - baseY
            val len = hypot(dx, dy)
            if (len > radius * 1.3f) { val k = (len - radius * 1.3f) / len; baseX += dx * k; baseY += dy * k; dx = x - baseX; dy = y - baseY }
            val l2 = hypot(dx, dy)
            val c = if (l2 > radius) radius / l2 else 1f
            knobX = baseX + dx * c; knobY = baseY + dy * c
            vx = (knobX - baseX) / radius; vy = (knobY - baseY) / radius
        }
        fun release() { pointer = -1; baseX = homeX; baseY = homeY; knobX = homeX; knobY = homeY; vx = 0f; vy = 0f }
    }

    private enum class Btn { FIRE, ADS, RELOAD, CROUCH, SWITCH, MODE, FRAG, FLASH }

    private class Button(val id: Btn) {
        var cx = 0f; var cy = 0f; var r = 1f; var w = 0f
        var pressed = 0f
        fun hit(x: Float, y: Float) =
            if (w > 0f) x in cx - w / 2 - r * 0.2f..cx + w / 2 + r * 0.2f && y in cy - r * 1.1f..cy + r * 1.1f
            else hypot(x - cx, y - cy) < r * 1.2f
    }

    private val move = Stick()
    private val buttons = Btn.values().map { Button(it) }
    private fun btn(id: Btn) = buttons.first { it.id == id }
    private var lookPointer = -1
    private var firePointer = -1
    private var lastX = HashMap<Int, Float>()
    private var lastY = HashMap<Int, Float>()
    private var crouch = false
    private var ads = false

    // ---------------------------------------------------------------- paints

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL) }
    private val panelPaint = Paint()
    private var redVignette: Paint? = null
    private var vignette: Paint? = null
    private val rect = RectF()
    private val path = Path()

    /** Redraw every frame (off in screenshot tests). */
    var animate = true

    init {
        isFocusable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        split = h * 0.665f
        val ph = h - split
        val wf = w.toFloat()
        move.radius = min(wf * 0.15f, ph * 0.26f)
        move.homeX = wf * 0.24f; move.homeY = split + ph * 0.62f
        move.release()
        fun place(id: Btn, x: Float, y: Float, r: Float, wide: Float = 0f) = btn(id).apply { cx = x; cy = y; this.r = r; this.w = wide }
        val small = min(wf * 0.062f, ph * 0.1f)
        place(Btn.FIRE, wf * 0.8f, split + ph * 0.6f, min(wf * 0.12f, ph * 0.2f))
        place(Btn.ADS, wf * 0.57f, split + ph * 0.5f, small * 1.1f)
        place(Btn.RELOAD, wf * 0.93f, split + ph * 0.13f, small)
        place(Btn.CROUCH, wf * 0.07f, split + ph * 0.13f, small)
        place(Btn.SWITCH, wf * 0.43f, split + ph * 0.13f, small, wf * 0.42f)
        place(Btn.MODE, wf * 0.76f, split + ph * 0.13f, small * 0.85f, wf * 0.16f)
        place(Btn.FRAG, wf * 0.47f, split + ph * 0.84f, small)
        place(Btn.FLASH, wf * 0.63f, split + ph * 0.84f, small)
        panelPaint.shader = LinearGradient(0f, split, 0f, h.toFloat(), 0xFF10141A.toInt(), 0xFF07090C.toInt(), Shader.TileMode.CLAMP)
        val r = max(wf, split) * 0.75f
        redVignette = Paint().apply {
            shader = RadialGradient(wf / 2, split / 2, r, intArrayOf(0, 0, 0xFFB0100A.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        vignette = Paint().apply {
            shader = RadialGradient(wf / 2, split / 2, r, intArrayOf(0, 0, 0x90000000.toInt()), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
    }

    fun resetControls() {
        move.release()
        lookPointer = -1
        firePointer = -1
        crouch = false
        ads = false
        shared.edit { moveX = 0f; moveY = 0f; fireHeld = false; this.crouch = false; this.ads = false }
    }

    // ---------------------------------------------------------------- touch

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val snap = snapshot() ?: return true
        when (snap.screen) {
            Screen.TITLE -> if (e.actionMasked == MotionEvent.ACTION_UP && snap.screenTime > 0.4f) start()
            Screen.END -> if (e.actionMasked == MotionEvent.ACTION_UP && snap.screenTime > 1.2f) start()
            Screen.PLAYING -> playTouch(e)
        }
        return true
    }

    private fun start() {
        resetControls()
        onStart()
    }

    private fun playTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                var look = 0f
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    val y = e.getY(i)
                    if (id == move.pointer) move.drag(x, y)
                    if (id == lookPointer || id == firePointer) look += x - (lastX[id] ?: x)
                    lastX[id] = x; lastY[id] = y
                }
                val sens = 0.0058f / d * (if (ads) 0.5f else 1f)
                shared.edit { moveX = move.vx; moveY = move.vy; lookDelta += look * sens }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> resetControls()
        }
    }

    private fun down(id: Int, x: Float, y: Float) {
        lastX[id] = x; lastY[id] = y
        for (b in buttons) if (b.hit(x, y)) {
            b.pressed = 1f
            when (b.id) {
                Btn.FIRE -> { firePointer = id; shared.edit { fireHeld = true; firePressed = true } }
                Btn.ADS -> { ads = !ads; shared.edit { this.ads = this@Overlay.ads } }
                Btn.CROUCH -> { crouch = !crouch; shared.edit { this.crouch = this@Overlay.crouch } }
                Btn.RELOAD -> shared.edit { reload = true }
                Btn.SWITCH -> { ads = false; shared.edit { switchWeapon = true; this.ads = false } }
                Btn.MODE -> shared.edit { cycleMode = true }
                Btn.FRAG -> shared.edit { frag = true }
                Btn.FLASH -> shared.edit { flash = true }
            }
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }
        if (y > split && x < width * 0.45f && !move.active) {
            move.begin(id, x, max(y, split + move.radius * 0.6f))
        } else if (lookPointer < 0) {
            lookPointer = id
        }
    }

    private fun up(id: Int) {
        if (id == move.pointer) { move.release(); shared.edit { moveX = 0f; moveY = 0f } }
        if (id == lookPointer) lookPointer = -1
        if (id == firePointer) { firePointer = -1; shared.edit { fireHeld = false } }
        lastX.remove(id); lastY.remove(id)
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(c: Canvas) {
        val s = snapshot()
        if (s != null) when (s.screen) {
            Screen.TITLE -> drawTitle(c, s)
            Screen.PLAYING -> { drawHud(c, s); drawPanel(c, s) }
            Screen.END -> { drawHud(c, s); drawPanel(c, s); drawEnd(c, s) }
        } else {
            c.drawColor(Color.BLACK)
        }
        if (animate) postInvalidateOnAnimation()
    }

    private fun cx() = width / 2f
    private fun cy() = split / 2f

    private fun drawHud(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        c.drawRect(0f, 0f, w, split, vignette!!)

        // Markers above heads: squad callsigns in blue, spotted enemies in red.
        for (m in s.markers) {
            if (m.y < 0 || m.y > split) continue
            if (m.enemy) {
                p.color = 0xFFFF4A3A.toInt()
                path.reset()
                val sz = 7f * d
                path.moveTo(m.x, m.y + sz); path.lineTo(m.x - sz, m.y - sz * 0.4f); path.lineTo(m.x + sz, m.y - sz * 0.4f); path.close()
                c.drawPath(path, p)
            } else {
                p.color = 0xFF6AB8FF.toInt()
                c.drawCircle(m.x, m.y, 4f * d, p)
                text.textAlign = Paint.Align.CENTER
                text.textSize = 10f * d
                text.color = 0xD06AB8FF.toInt()
                c.drawText(m.label, m.x, m.y - 8f * d, text)
            }
        }

        // Crosshair: four ticks that open up with spread; a dot when aiming down sights.
        if (s.alive && !s.ads) {
            val g = max(6f * d, s.crosshairGap)
            val l = 9f * d
            stroke.strokeWidth = 2f * d
            stroke.color = 0xDDFFFFFF.toInt()
            c.drawLine(cx() - g - l, cy(), cx() - g, cy(), stroke)
            c.drawLine(cx() + g, cy(), cx() + g + l, cy(), stroke)
            c.drawLine(cx(), cy() - g - l, cx(), cy() - g, stroke)
            c.drawLine(cx(), cy() + g, cx(), cy() + g + l, stroke)
            p.color = 0xDDFFFFFF.toInt()
            c.drawCircle(cx(), cy(), 1.5f * d, p)
        }
        if (s.hitMarker > 0f) {
            val k = 10f * d
            stroke.strokeWidth = 2.5f * d
            stroke.color = Color.argb((255 * s.hitMarker / 0.15f).toInt().coerceIn(0, 255), 255, 255, 255)
            c.drawLine(cx() - k, cy() - k, cx() - k * 0.4f, cy() - k * 0.4f, stroke)
            c.drawLine(cx() + k, cy() - k, cx() + k * 0.4f, cy() - k * 0.4f, stroke)
            c.drawLine(cx() - k, cy() + k, cx() - k * 0.4f, cy() + k * 0.4f, stroke)
            c.drawLine(cx() + k, cy() + k, cx() + k * 0.4f, cy() + k * 0.4f, stroke)
        }

        // Direction ring: unseen gunfire (red), squad fire (blue), live grenades (flashing).
        val ringR = min(w, split) * 0.3f
        rect.set(cx() - ringR, cy() - ringR, cx() + ringR, cy() + ringR)
        stroke.strokeCap = Paint.Cap.ROUND
        for (ind in s.indicators) {
            val deg = Math.toDegrees(ind.angle.toDouble()).toFloat() - 90f
            when (ind.kind) {
                HudIndicator.GRENADE -> {
                    val blink = 0.5f + 0.5f * sin(s.time * 16f)
                    val ix = cx() + cos(Math.toRadians(deg.toDouble())).toFloat() * ringR
                    val iy = cy() + sin(Math.toRadians(deg.toDouble())).toFloat() * ringR
                    p.color = Color.argb((140 + 115 * blink).toInt(), 255, 60, 40)
                    c.drawCircle(ix, iy, 13f * d, p)
                    text.textAlign = Paint.Align.CENTER; text.textSize = 13f * d; text.color = Color.WHITE
                    c.drawText("!", ix, iy + 5f * d, text)
                }
                else -> {
                    stroke.strokeWidth = 5f * d
                    stroke.color = if (ind.kind == HudIndicator.ENEMY) 0xFFFF5A4A.toInt() else 0xFF6AB8FF.toInt()
                    stroke.alpha = (230 * ind.alpha).toInt()
                    c.drawArc(rect, deg - 9f, 18f, false, stroke)
                }
            }
        }
        if (s.damageTimer > 0f && s.alive) {
            val deg = Math.toDegrees(s.damageAngle.toDouble()).toFloat() - 90f
            stroke.strokeWidth = 9f * d
            stroke.color = 0xFFFF2A1A.toInt()
            stroke.alpha = (230 * s.damageTimer).toInt()
            val rr = ringR * 1.15f
            rect.set(cx() - rr, cy() - rr, cx() + rr, cy() + rr)
            c.drawArc(rect, deg - 20f, 40f, false, stroke)
        }
        stroke.alpha = 255

        // Health shows as red at the edges.
        val hurt = 1f - s.hp / 100f
        val pulse = if (s.timeSinceHit < 0.3f) (0.3f - s.timeSinceHit) * 2f else 0f
        val red = min(1f, hurt * 0.85f + pulse)
        if (red > 0.01f) { redVignette!!.alpha = (255 * red).toInt(); c.drawRect(0f, 0f, w, split, redVignette!!) }

        // Top strip: objective with a direction arrow, hostiles, squad.
        val top = topInset + 8f * d
        p.color = 0x8C000000.toInt()
        c.drawRect(0f, 0f, w, top + 44f * d, p)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * d
        text.color = 0xFFE8C547.toInt()
        val obj = if (!s.intelTaken) "SECURE THE INTEL · TOP FLOOR" else "EXTRACT · BACK TO THE VAN"
        c.save()
        c.translate(22f * d, top + 10f * d)
        c.rotate(Math.toDegrees(s.objectiveAngle.toDouble()).toFloat())
        path.reset(); path.moveTo(0f, -8f * d); path.lineTo(6f * d, 6f * d); path.lineTo(0f, 3f * d); path.lineTo(-6f * d, 6f * d); path.close()
        p.color = 0xFFE8C547.toInt()
        c.drawPath(path, p)
        c.restore()
        c.drawText(obj, 36f * d, top + 14f * d, text)
        plain.textAlign = Paint.Align.LEFT
        plain.textSize = 11f * d
        plain.color = 0xB0FFFFFF.toInt()
        c.drawText("%dm · %d:%02d".format(s.objectiveDist.toInt(), (s.time / 60).toInt(), (s.time % 60).toInt()), 36f * d, top + 30f * d, plain)
        text.textAlign = Paint.Align.RIGHT
        text.color = 0xFFFF8A7A.toInt()
        c.drawText("HOSTILES ${s.hostilesLeft}", w - 12f * d, top + 14f * d, text)
        text.textSize = 11f * d
        var x = w - 12f * d
        for (m in s.squad.asReversed()) {
            text.color = if (m.alive) 0xFF8CC8FF.toInt() else 0x60FFFFFF
            val label = if (m.alive) "${m.name} ${m.hp}" else "${m.name} KIA"
            c.drawText(label, x, top + 30f * d, text)
            x -= text.measureText(label) + 10f * d
        }

        // Callouts.
        text.textAlign = Paint.Align.CENTER
        text.textSize = 14f * d
        var ty = top + 74f * d
        for ((msg, life) in s.toasts) {
            val a = min(1f, life / 0.4f)
            p.color = Color.argb((150 * a).toInt(), 0, 0, 0)
            val tw = text.measureText(msg)
            rect.set(cx() - tw / 2 - 10f * d, ty - 16f * d, cx() + tw / 2 + 10f * d, ty + 7f * d)
            c.drawRoundRect(rect, 6f * d, 6f * d, p)
            text.color = Color.argb((255 * a).toInt(), 255, 255, 255)
            c.drawText(msg, cx(), ty, text)
            ty += 28f * d
        }
        if (s.reloading && s.alive) {
            text.textSize = 12f * d; text.color = 0xDDE8D9A8.toInt()
            c.drawText("RELOADING", cx(), cy() + 48f * d, text)
        } else if (s.mag == 0 && s.reserve > 0 && s.alive) {
            text.textSize = 12f * d; text.color = 0xFFFF6A5A.toInt()
            c.drawText("RELOAD", cx(), cy() + 48f * d, text)
        }
        if (s.whiteout > 0f) { p.color = Color.argb((255 * min(1f, s.whiteout)).toInt(), 255, 255, 255); c.drawRect(0f, 0f, w, split, p) }
        if (!s.alive) { p.color = Color.argb((200 * min(1f, s.deathTime / 1.5f)).toInt(), 20, 0, 0); c.drawRect(0f, 0f, w, split, p) }
    }

    private fun drawPanel(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        c.drawRect(0f, split, w, height.toFloat(), panelPaint)
        p.color = 0x18FFFFFF
        c.drawRect(0f, split, w, split + 1.5f * d, p)

        // Move stick.
        p.color = if (move.active) 0x30000000 else 0x18000000
        c.drawCircle(move.baseX, move.baseY, move.radius, p)
        stroke.strokeWidth = 1.5f * d
        stroke.color = if (move.active) 0x40FFFFFF else 0x22FFFFFF
        c.drawCircle(move.baseX, move.baseY, move.radius, stroke)
        p.color = if (move.active) 0x80FFFFFF.toInt() else 0x30FFFFFF
        c.drawCircle(move.knobX, move.knobY, move.radius * 0.38f, p)
        if (!move.active) {
            text.textAlign = Paint.Align.CENTER; text.textSize = move.radius * 0.16f; text.color = 0x50FFFFFF
            c.drawText("MOVE", move.homeX, move.homeY + move.radius + text.textSize * 1.3f, text)
            c.drawText("DRAG HERE TO LOOK", w * 0.8f, height - 10f * d, text)
        }

        for (b in buttons) {
            b.pressed = max(0f, b.pressed - 0.08f)
            when (b.id) {
                Btn.SWITCH -> {
                    rect.set(b.cx - b.w / 2, b.cy - b.r * 0.85f, b.cx + b.w / 2, b.cy + b.r * 0.85f)
                    p.color = if (b.pressed > 0f) 0x33FFFFFF else 0x14FFFFFF
                    c.drawRoundRect(rect, b.r, b.r, p)
                    stroke.strokeWidth = 1.2f * d; stroke.color = 0x30FFFFFF
                    c.drawRoundRect(rect, b.r, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER
                    text.textSize = b.r * 0.5f; text.color = 0xFFE8D9A8.toInt()
                    c.drawText(s.weaponName, b.cx, b.cy - b.r * 0.08f, text)
                    text.textSize = b.r * 0.44f
                    text.color = if (s.mag == 0) 0xFFFF6A5A.toInt() else 0xCCFFFFFF.toInt()
                    c.drawText(if (s.reloading) "RELOADING" else "${s.mag} / ${s.reserve}", b.cx, b.cy + b.r * 0.48f, text)
                }
                Btn.MODE -> {
                    rect.set(b.cx - b.w / 2, b.cy - b.r * 0.8f, b.cx + b.w / 2, b.cy + b.r * 0.8f)
                    p.color = when {
                        !s.canSwitchMode -> 0x08FFFFFF
                        b.pressed > 0f -> 0x40FFFFFF
                        else -> 0x14FFFFFF
                    }
                    c.drawRoundRect(rect, b.r, b.r, p)
                    stroke.color = if (s.canSwitchMode) 0x40FFFFFF else 0x14FFFFFF
                    c.drawRoundRect(rect, b.r, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER; text.textSize = b.r * 0.42f
                    text.color = if (s.canSwitchMode) 0xFFE8D9A8.toInt() else 0x60FFFFFF
                    c.drawText(s.mode, b.cx, b.cy + text.textSize * 0.35f, text)
                }
                else -> {
                    val on = (b.id == Btn.CROUCH && s.crouch) || (b.id == Btn.ADS && s.ads) || (b.id == Btn.FIRE && firePointer >= 0)
                    val empty = (b.id == Btn.FRAG && s.frags == 0) || (b.id == Btn.FLASH && s.flashes == 0)
                    p.color = when {
                        b.id == Btn.FIRE -> if (on) 0x90FF4A3A.toInt() else 0x40FF4A3A
                        on -> 0x40E8D9A8
                        b.pressed > 0f -> 0x40FFFFFF
                        else -> 0x14FFFFFF
                    }
                    c.drawCircle(b.cx, b.cy, b.r, p)
                    stroke.strokeWidth = 1.5f * d
                    stroke.color = when {
                        b.id == Btn.FIRE -> 0xA0FF6A5A.toInt()
                        on -> 0xAAE8D9A8.toInt()
                        else -> 0x30FFFFFF
                    }
                    c.drawCircle(b.cx, b.cy, b.r, stroke)
                    if (b.id == Btn.RELOAD && s.reloading) {
                        stroke.color = 0xFFE8D9A8.toInt(); stroke.strokeWidth = 3f * d
                        rect.set(b.cx - b.r, b.cy - b.r, b.cx + b.r, b.cy + b.r)
                        c.drawArc(rect, -90f, 360f * s.reloadProgress, false, stroke)
                    }
                    text.textAlign = Paint.Align.CENTER
                    text.textSize = if (b.id == Btn.FIRE) b.r * 0.3f else b.r * 0.36f
                    text.color = if (empty) 0x50FFFFFF else 0xDDFFFFFF.toInt()
                    val label = when (b.id) {
                        Btn.FIRE -> "FIRE"
                        Btn.ADS -> "AIM"
                        Btn.RELOAD -> "RELOAD"
                        Btn.CROUCH -> if (s.crouch) "CROUCHED" else "CROUCH"
                        Btn.FRAG -> "FRAG ${s.frags}"
                        Btn.FLASH -> "FLASH ${s.flashes}"
                        else -> ""
                    }
                    c.drawText(label, b.cx, b.cy + text.textSize * 0.35f, text)
                }
            }
        }
    }

    private fun drawTitle(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = 0x99000000.toInt()
        c.drawRect(0f, 0f, w, h, p)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFE8D9A8.toInt()
        text.textSize = 46f * d
        text.letterSpacing = 0.18f
        c.drawText("BREACH LINE", w / 2, h * 0.17f + topInset, text)
        plain.textAlign = Paint.Align.CENTER
        plain.color = 0xC0FFFFFF.toInt()
        plain.textSize = 14f * d
        plain.letterSpacing = 0.12f
        c.drawText("OPERATION GLASS LEDGER", w / 2, h * 0.17f + topInset + 28f * d, plain)
        plain.letterSpacing = 0.02f
        val lines = listOf(
            "Kestrel Embassy. Hostiles hold the building.",
            "Fight through it with your squad, take the intel",
            "from the top floor and get back to the van.",
            "",
            "Wear headphones: footsteps and gunfire",
            "tell you where the enemy is.",
        )
        var y = h * 0.58f
        for (l in lines) {
            plain.color = if (l.startsWith("Wear") || l.startsWith("tell")) 0xFFE8C547.toInt() else 0xDDFFFFFF.toInt()
            c.drawText(l, w / 2, y, plain)
            y += 21f * d
        }
        plain.color = 0x90FFFFFF.toInt()
        plain.textSize = 12f * d
        c.drawText("LEFT THUMB: MOVE  ·  RIGHT THUMB: LOOK + FIRE", w / 2, h * 0.84f, plain)
        val blink = 0.55f + 0.45f * sin(s.screenTime * 3.5f)
        text.textSize = 20f * d
        text.letterSpacing = 0.25f
        text.color = Color.argb((255 * blink).toInt(), 232, 217, 168)
        c.drawText("TAP TO DEPLOY", w / 2, h * 0.92f, text)
        text.letterSpacing = 0.06f
    }

    private fun drawEnd(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        val a = min(1f, s.screenTime / 0.5f)
        p.color = Color.argb((215 * a).toInt(), 5, 7, 10)
        c.drawRect(0f, 0f, w, height.toFloat(), p)
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0.16f
        text.textSize = 34f * d
        text.color = if (s.won) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
        val top = height * 0.24f
        c.drawText(if (s.won) "MISSION COMPLETE" else "K.I.A.", w / 2, top, text)
        val rows = listOf(
            "TIME" to "%d:%02d".format((s.time / 60).toInt(), (s.time % 60).toInt()),
            "YOUR KILLS" to "${s.kills}",
            "SQUAD KILLS" to "${s.squadKills}",
            "ACCURACY" to "${s.accuracy}%",
            "TIMES SPOTTED" to "${s.alerts}",
            "SQUAD ALIVE" to "${s.squadAlive} / ${s.squadTotal}",
            "INTEL" to if (s.intelTaken) "SECURED" else "LOST",
        )
        plain.textSize = 16f * d
        plain.letterSpacing = 0.08f
        var y = top + 60f * d
        for ((k, v) in rows) {
            plain.textAlign = Paint.Align.LEFT; plain.color = 0x99FFFFFF.toInt()
            c.drawText(k, w / 2 - 120f * d, y, plain)
            plain.textAlign = Paint.Align.RIGHT; plain.color = Color.WHITE
            c.drawText(v, w / 2 + 120f * d, y, plain)
            y += 30f * d
        }
        if (s.won) {
            val stars = 1 + (if (s.alerts <= 4) 1 else 0) + (if (s.squadAlive == s.squadTotal && s.time < 300f) 1 else 0)
            text.textSize = 30f * d; text.color = 0xFFE8C547.toInt()
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars), w / 2, y + 30f * d, text)
        }
        if (s.screenTime > 1.2f) {
            val blink = 0.55f + 0.45f * sin(s.screenTime * 3.5f)
            text.textSize = 18f * d; text.letterSpacing = 0.25f
            text.color = Color.argb((255 * blink).toInt(), 232, 217, 168)
            c.drawText("TAP TO REDEPLOY", w / 2, height * 0.88f, text)
        }
        text.letterSpacing = 0.06f
        plain.letterSpacing = 0f
        stroke.strokeCap = Paint.Cap.BUTT
    }
}
