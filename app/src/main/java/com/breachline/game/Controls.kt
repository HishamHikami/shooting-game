package com.breachline.game

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import com.breachline.game.core.Input
import com.breachline.game.core.World
import kotlin.math.hypot
import kotlin.math.min

/** Floating thumb sticks and buttons, all inside the bottom panel. */
class Controls(private val density: Float) {
    class Stick {
        var homeX = 0f
        var homeY = 0f
        var baseX = 0f
        var baseY = 0f
        var knobX = 0f
        var knobY = 0f
        var radius = 1f
        var pointer = -1
        val active get() = pointer >= 0
        var downAt = 0L
        var maxPush = 0f
        var vx = 0f
        var vy = 0f

        fun begin(id: Int, x: Float, y: Float) {
            pointer = id
            downAt = System.nanoTime()
            maxPush = 0f
            baseX = x; baseY = y
            knobX = x; knobY = y
            vx = 0f; vy = 0f
        }

        fun drag(x: Float, y: Float) {
            var dx = x - baseX
            var dy = y - baseY
            val len = hypot(dx, dy)
            // If the thumb slides far past the rim, let the base follow it.
            if (len > radius * 1.35f) {
                val k = (len - radius * 1.35f) / len
                baseX += dx * k; baseY += dy * k
                dx = x - baseX; dy = y - baseY
            }
            val l2 = hypot(dx, dy)
            val clampK = if (l2 > radius) radius / l2 else 1f
            knobX = baseX + dx * clampK
            knobY = baseY + dy * clampK
            vx = (knobX - baseX) / radius
            vy = (knobY - baseY) / radius
            maxPush = maxOf(maxPush, hypot(vx, vy))
        }

        fun release() {
            pointer = -1
            baseX = homeX; baseY = homeY
            knobX = homeX; knobY = homeY
            vx = 0f; vy = 0f
        }
    }

    enum class Btn { SWITCH, RELOAD, CROUCH, FLASH }

    class Button(val id: Btn) {
        var cx = 0f
        var cy = 0f
        var r = 1f
        var w = 0f
        var pressed = 0f
        fun hit(x: Float, y: Float): Boolean =
            if (w > 0f) x in cx - w / 2 - r * 0.3f..cx + w / 2 + r * 0.3f && y in cy - r * 1.3f..cy + r * 1.3f
            else hypot(x - cx, y - cy) < r * 1.3f
    }

    val move = Stick()
    val aim = Stick()
    val buttons = Btn.values().map { Button(it) }
    var crouch = false
    private var wantReload = false
    private var wantSwitch = false
    private var wantFlash = false
    private var wantTapFire = false

    private var width = 1f
    private var panelTop = 0f
    private var height = 1f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }
    private val panelPaint = Paint()
    private val tmpRect = RectF()

    fun layout(w: Int, h: Int, top: Float) {
        width = w.toFloat()
        height = h.toFloat()
        panelTop = top
        val ph = height - top
        val r = min(width * 0.15f, ph * 0.27f)
        move.radius = r
        aim.radius = r
        move.homeX = width * 0.25f; move.homeY = top + ph * 0.62f
        aim.homeX = width * 0.75f; aim.homeY = top + ph * 0.62f
        move.release(); aim.release()
        val br = min(width * 0.065f, ph * 0.11f)
        fun place(id: Btn, x: Float, y: Float, wide: Float = 0f) = buttons.first { it.id == id }.apply {
            cx = x; cy = y; this.r = br; this.w = wide
        }
        place(Btn.SWITCH, width * 0.5f, top + ph * 0.13f, width * 0.36f)
        place(Btn.RELOAD, width * 0.92f, top + ph * 0.24f)
        place(Btn.CROUCH, width * 0.08f, top + ph * 0.24f)
        place(Btn.FLASH, width * 0.5f, top + ph * 0.80f)
        panelPaint.shader = LinearGradient(0f, top, 0f, height, 0xFF10141A.toInt(), 0xFF07090C.toInt(), Shader.TileMode.CLAMP)
        dashed.pathEffect = DashPathEffect(floatArrayOf(6f * density, 6f * density), 0f)
    }

    fun onTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    if (id == move.pointer) move.drag(e.getX(i), e.getY(i))
                    if (id == aim.pointer) aim.drag(e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> { move.release(); aim.release() }
        }
    }

    private fun down(id: Int, x: Float, y: Float) {
        // A little grace above the panel so a thumb landing high still counts.
        if (y < panelTop - 24f * density) return
        for (b in buttons) if (b.hit(x, y)) {
            b.pressed = 1f
            when (b.id) {
                Btn.SWITCH -> wantSwitch = true
                Btn.RELOAD -> wantReload = true
                Btn.FLASH -> wantFlash = true
                Btn.CROUCH -> crouch = !crouch
            }
            return
        }
        val clampedY = maxOf(y, panelTop + move.radius * 0.6f)
        if (x < width / 2f && !move.active) move.begin(id, x, clampedY)
        else if (x >= width / 2f && !aim.active) aim.begin(id, x, clampedY)
    }

    private fun up(id: Int) {
        if (id == move.pointer) move.release()
        if (id == aim.pointer) {
            val quick = System.nanoTime() - aim.downAt < 250_000_000L
            if (quick && aim.maxPush < 0.3f) wantTapFire = true
            aim.release()
        }
    }

    fun fill(input: Input) {
        input.moveX = move.vx
        input.moveY = move.vy
        input.aimX = aim.vx
        input.aimY = aim.vy
        input.aimLen = if (aim.active) hypot(aim.vx, aim.vy) else 0f
        input.crouch = crouch
        if (wantReload) input.reload = true
        if (wantSwitch) input.switchWeapon = true
        if (wantFlash) input.flash = true
        if (wantTapFire) input.tapFire = true
        wantReload = false; wantSwitch = false; wantFlash = false; wantTapFire = false
    }

    fun reset() {
        move.release(); aim.release()
        crouch = false
    }

    fun draw(c: Canvas, w: World, dt: Float) {
        c.drawRect(0f, panelTop, width, height, panelPaint)
        fill.color = 0x14FFFFFF
        c.drawRect(0f, panelTop, width, panelTop + 1.5f * density, fill)

        drawStick(c, move, "MOVE", false, 0f)
        val firing = aim.active && (w.onTarget || hypot(aim.vx, aim.vy) >= World.FIRE_THRESHOLD)
        drawStick(c, aim, "AIM · AUTO-FIRE", firing, World.FIRE_THRESHOLD)

        val p = w.player
        val ws = p.weapon
        for (b in buttons) {
            b.pressed = maxOf(0f, b.pressed - dt * 5f)
            when (b.id) {
                Btn.SWITCH -> {
                    tmpRect.set(b.cx - b.w / 2, b.cy - b.r * 0.8f, b.cx + b.w / 2, b.cy + b.r * 0.8f)
                    fill.color = if (b.pressed > 0f) 0x33FFFFFF else 0x14FFFFFF
                    c.drawRoundRect(tmpRect, b.r, b.r, fill)
                    stroke.color = 0x30FFFFFF; stroke.strokeWidth = 1.2f * density
                    c.drawRoundRect(tmpRect, b.r, b.r, stroke)
                    text.textSize = b.r * 0.5f
                    text.color = 0xFFE8D9A8.toInt()
                    c.drawText(ws.spec.name, b.cx, b.cy - b.r * 0.08f, text)
                    text.textSize = b.r * 0.42f
                    text.color = if (ws.mag == 0) 0xFFFF6A5A.toInt() else 0xCCFFFFFF.toInt()
                    val ammo = if (p.reloading) "RELOADING" else "${ws.mag} / ${ws.reserve}"
                    c.drawText(ammo, b.cx, b.cy + b.r * 0.45f, text)
                    // Small dots: which of the three weapons is in hand.
                    for (k in p.weapons.indices) {
                        fill.color = if (k == p.weaponIndex) 0xFFE8D9A8.toInt() else 0x40FFFFFF
                        c.drawCircle(b.cx - b.w / 2 + b.r * 0.6f + k * b.r * 0.32f, b.cy, b.r * 0.09f, fill)
                    }
                }
                else -> {
                    val on = (b.id == Btn.CROUCH && crouch)
                    fill.color = when {
                        b.pressed > 0f -> 0x40FFFFFF
                        on -> 0x40E8D9A8
                        else -> 0x14FFFFFF
                    }
                    c.drawCircle(b.cx, b.cy, b.r, fill)
                    stroke.color = if (on) 0xAAE8D9A8.toInt() else 0x30FFFFFF
                    stroke.strokeWidth = 1.2f * density
                    c.drawCircle(b.cx, b.cy, b.r, stroke)
                    if (b.id == Btn.RELOAD && p.reloading) {
                        stroke.color = 0xFFE8D9A8.toInt(); stroke.strokeWidth = 3f * density
                        val k = 1f - p.reloadTimer / ws.spec.reloadTime
                        tmpRect.set(b.cx - b.r, b.cy - b.r, b.cx + b.r, b.cy + b.r)
                        c.drawArc(tmpRect, -90f, 360f * k, false, stroke)
                    }
                    text.textSize = b.r * 0.38f
                    text.color = 0xCCFFFFFF.toInt()
                    val label = when (b.id) {
                        Btn.RELOAD -> "RELOAD"
                        Btn.CROUCH -> if (crouch) "CROUCHED" else "CROUCH"
                        Btn.FLASH -> "FLASH ${w.flashbangs}"
                        else -> ""
                    }
                    c.drawText(label, b.cx, b.cy + text.textSize * 0.35f, text)
                }
            }
        }
    }

    private fun drawStick(c: Canvas, s: Stick, label: String, hot: Boolean, ring: Float) {
        fill.color = if (s.active) 0x30000000 else 0x18000000
        c.drawCircle(s.baseX, s.baseY, s.radius, fill)
        stroke.strokeWidth = 1.5f * density
        stroke.color = if (s.active) 0x40FFFFFF else 0x22FFFFFF
        c.drawCircle(s.baseX, s.baseY, s.radius, stroke)
        if (ring > 0f) {
            dashed.strokeWidth = 1.2f * density
            dashed.color = if (hot) 0x90FF6A5A.toInt() else 0x30FF6A5A
            c.drawCircle(s.baseX, s.baseY, s.radius * ring, dashed)
        }
        fill.color = when {
            hot -> 0xCCFF6A5A.toInt()
            s.active -> 0x80FFFFFF.toInt()
            else -> 0x30FFFFFF
        }
        c.drawCircle(s.knobX, s.knobY, s.radius * 0.38f, fill)
        if (!s.active) {
            text.textSize = s.radius * 0.17f
            text.color = 0x50FFFFFF
            c.drawText(label, s.homeX, s.homeY + s.radius + text.textSize * 1.4f, text)
        }
    }
}
