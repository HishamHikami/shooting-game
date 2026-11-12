package com.breachline.game

import com.siegeline.gfx.Canvas
import com.siegeline.gfx.DashPathEffect
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.MotionEvent
import com.breachline.game.core.FireMode
import com.breachline.game.core.Input
import com.breachline.game.core.Order
import com.breachline.game.core.World
import com.breachline.game.core.maxView
import kotlin.math.hypot
import kotlin.math.min

private const val PI_180 = 0.017453292f

/** Floating thumb sticks and buttons over the map, laid out for a phone held sideways in both hands. */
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
        var vx = 0f
        var vy = 0f
        /** When the thumb came down (ms) and how far it has strayed (0..1 of the radius): tap or drag. */
        var downAt = 0L
        var strayed = 0f

        fun begin(id: Int, x: Float, y: Float) {
            pointer = id
            downAt = com.siegeline.gfx.Gfx.backend.uptimeMillis()
            strayed = 0f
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
            strayed = maxOf(strayed, hypot(vx, vy))
        }

        fun release() {
            pointer = -1
            baseX = homeX; baseY = homeY
            knobX = homeX; knobY = homeY
            vx = 0f; vy = 0f
        }
    }

    enum class Btn { SWITCH, MODE, RELOAD, CROUCH, TAC1, TAC2, VIEW, LIGHT }

    class Button(val id: Btn) {
        var cx = 0f
        var cy = 0f
        var r = 1f
        var w = 0f
        var pressed = 0f
        fun hit(x: Float, y: Float): Boolean =
            if (w > 0f) x in cx - w / 2 - r * 0.3f..cx + w / 2 + r * 0.3f && y in cy - r * 0.85f..cy + r * 0.85f
            else hypot(x - cx, y - cy) < r * 1.3f
    }

    val move = Stick()
    val aim = Stick()
    val buttons = Btn.values().map { Button(it) }
    var crouch = false
    private var wantReload = false
    private var wantSwitch = false
    private var wantTac1 = false
    private var wantTac2 = false
    private var wantMode = false
    private var wantView = false
    private var wantLight = false
    /** Two fingers on the map: a pinch opens the view out or in. */
    private val pinch = HashMap<Int, Pair<Float, Float>>()
    private var pinchScale = 1f

    // Squad orders: a SQUAD button at the top left, under MARK, opens a small grid of order chips.
    private val squadBtn = RectF()
    // MARK (top left): mark the hostile you're aiming at for the squad. TAKEDOWN (just
    // above the panel, only when you're behind an unaware guard).
    private val markBtn = RectF()
    private val takedownBtn = RectF()
    private var takedownShown = false
    private var wantMark = false
    private var wantTakedown = false
    /** DETONATE takes TAKEDOWN's place once the charges are set and you're clear of them. */
    private var detonateShown = false
    private var uniformShown = false
    /** TAKE GUN, in the same place, standing over a body with a gun you don't carry. */
    private var gunShown = false
    private var wantGun = false
    private var wantUniform = false
    private var wantDetonate = false
    var squadOpen = false
    /** The right edge of the order chips (messages move clear of them while they're open). */
    val ordersRight get() = hostageChip.right + 6f * density
    /** The minimap (tap: the whole map) and whether the whole map is open (any tap closes it). */
    var miniBox: RectF? = null
    var mapOpen = false
    private val chips = CHIP_ORDER.map { it to RectF() }
    /** With a freed hostage: one more chip beside BREACH, to hand her to a squadmate or get her back. */
    private val hostageChip = RectF()
    private var hostageShown = false
    private var wantHostage = false
    private var wantOrder: Order? = null

    private var width = 1f
    private var height = 1f
    /** Safe edges (notch, rounded corners, home bar): nothing is placed under them. */
    private var safeL = 0f
    private var safeR = 0f
    private var safeT = 0f
    private var safeB = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }
    private val tmpRect = RectF()

    /**
     * Landscape, held in both hands like a console shooter: the move stick under the left thumb, the
     * aim stick under the right one with the action buttons in an arc above it (reload, crouch and the
     * two tacticals), the weapon card between the thumbs at the bottom, MARK and SQUAD at the top
     * left under the HUD (the squad orders open beside them, for the left thumb), and TAKEDOWN in the
     * middle where the eye already is. All over the map.
     */
    fun layout(w: Int, h: Int, left: Float = 0f, top: Float = 0f, right: Float = 0f, bottom: Float = 0f) {
        width = w.toFloat()
        height = h.toFloat()
        safeL = left; safeT = top; safeR = right; safeB = bottom
        val d = density
        val r = min(height * 0.18f, 74f * d)
        move.radius = r
        aim.radius = r
        move.homeX = safeL + 26f * d + r * 1.05f; move.homeY = height - safeB - 20f * d - r
        aim.homeX = width - safeR - 26f * d - r * 1.05f; aim.homeY = height - safeB - 20f * d - r
        move.release(); aim.release()
        val br = min(height * 0.066f, 27f * d)
        fun place(id: Btn, x: Float, y: Float, wide: Float = 0f) = buttons.first { it.id == id }.apply {
            cx = x; cy = y; this.r = br; this.w = wide
        }
        // An arc above and to the left of the aim stick, where the right thumb reaches without letting go.
        val ax = aim.homeX
        val ay = aim.homeY
        val arc = r + br * 1.45f
        fun onArc(deg: Float) = (ax + arc * kotlin.math.cos(deg * PI_180)) to (ay - arc * kotlin.math.sin(deg * PI_180))
        onArc(178f).let { (x, y) -> place(Btn.CROUCH, x, y + br * 0.4f) }
        onArc(140f).let { (x, y) -> place(Btn.RELOAD, x, y) }
        onArc(103f).let { (x, y) -> place(Btn.TAC1, x, y) }
        onArc(66f).let { (x, y) -> place(Btn.TAC2, x, y) }
        // Between the thumbs, along the bottom: the view, the weapon in hand (tap to switch), its fire
        // mode; the weapon light just above the card.
        val mid = (move.homeX + r + aim.homeX - r - br * 3.2f) / 2f
        val cardW = min(170f * d, (aim.homeX - move.homeX) * 0.36f)
        val cy = height - safeB - 14f * d - br * 0.8f
        place(Btn.SWITCH, mid, cy, cardW)
        place(Btn.VIEW, mid - cardW / 2f - 10f * d - 34f * d, cy, 68f * d)
        place(Btn.MODE, mid + cardW / 2f + 10f * d + 34f * d, cy, 68f * d)
        place(Btn.LIGHT, mid, cy - br * 1.75f, 84f * d)
        // MARK and SQUAD sit together at the top left, under the left thumb. The order chips open to the
        // right of them, in rows of three (firing and regroup, moving, holding, the door jobs): clear of the
        // minimap above, the move stick below, you in the middle and every button over the right thumb.
        val bw = 116f * d
        val bh = 42f * d
        val y0 = safeT + 92f * d
        markBtn.set(safeL + 10f * d, y0, safeL + 10f * d + bw, y0 + bh)
        squadBtn.set(markBtn.left, markBtn.bottom + 6f * d, markBtn.right, markBtn.bottom + 6f * d + bh)
        takedownBtn.set(width / 2f - 84f * d, cy - br * 3.9f - 26f * d, width / 2f + 84f * d, cy - br * 3.9f + 26f * d)
        val gap = 6f * d
        val rows = (CHIP_ORDER.size + 2) / 3
        val gx = squadBtn.right + 2f * gap
        val gTop = maxOf(y0, (miniBox?.bottom ?: 0f) + gap)
        val gBottom = move.homeY - move.radius - 4f * d
        // Narrower when the chips would reach down to you in the middle of the screen (a phone); on a
        // taller screen they stop well above you and take their full width.
        val reachesYou = gTop + rows * (34f * d + gap) > height / 2f - 20f * d
        val gRight = if (reachesYou) minOf(width / 2f - 44f * d, gx + 3 * 104f * d) else gx + 2 * gap + 3 * 108f * d
        val cw = (gRight - gx - 2 * gap) / 3f
        val ch = minOf(34f * d, (gBottom - gTop) / rows - gap)
        for ((i, o) in CHIP_ORDER.withIndex()) {
            val l = gx + (i % 3) * (cw + gap)
            val t = gTop + (i / 3) * (ch + gap)
            chips.first { it.first == o }.second.set(l, t, l + cw, t + ch)
        }
        // The hostage order fills the rest of the last row, next to BREACH.
        val lastRow = gTop + (rows - 1) * (ch + gap)
        hostageChip.set(gx + (cw + gap), lastRow, gRight, lastRow + ch)
        dashed.pathEffect = DashPathEffect(floatArrayOf(6f * d, 6f * d), 0f)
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
                // Pinching on the map: fingers apart brings the view in, together opens it out.
                if (pinch.size == 2) {
                    val (a, b) = pinch.keys.toList()
                    val ia = e.findPointerIndex(a)
                    val ib = e.findPointerIndex(b)
                    if (ia >= 0 && ib >= 0) {
                        val (ax, ay) = pinch[a]!!
                        val (bx, by) = pinch[b]!!
                        val before = hypot(ax - bx, ay - by)
                        val now = hypot(e.getX(ia) - e.getX(ib), e.getY(ia) - e.getY(ib))
                        if (before > 1f && now > 1f) pinchScale *= before / now
                        pinch[a] = e.getX(ia) to e.getY(ia)
                        pinch[b] = e.getX(ib) to e.getY(ib)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                pinch.remove(e.getPointerId(e.actionIndex))
                up(e.getPointerId(e.actionIndex))
            }
            MotionEvent.ACTION_CANCEL -> { move.release(); aim.release(); pinch.clear() }
        }
    }

    private fun down(id: Int, x: Float, y: Float) {
        if (mapOpen) { mapOpen = false; return }
        if (miniBox?.contains(x, y) == true) { mapOpen = true; squadOpen = false; move.release(); aim.release(); return }
        if (squadBtn.contains(x, y)) { squadOpen = !squadOpen; return }
        if (!squadOpen && markBtn.contains(x, y)) { wantMark = true; return }
        if (takedownShown && takedownBtn.contains(x, y)) { wantTakedown = true; return }
        if (detonateShown && takedownBtn.contains(x, y)) { wantDetonate = true; return }
        if (uniformShown && takedownBtn.contains(x, y)) { wantUniform = true; return }
        if (gunShown && takedownBtn.contains(x, y)) { wantGun = true; return }
        if (squadOpen && hostageShown && hostageChip.contains(x, y)) { wantHostage = true; squadOpen = false; return }
        if (squadOpen) {
            chips.firstOrNull { it.second.contains(x, y) }?.let { (o, _) -> wantOrder = o; squadOpen = false; return }
            squadOpen = false; return
        }
        for (b in buttons) if (b.hit(x, y)) {
            b.pressed = 1f
            when (b.id) {
                Btn.SWITCH -> wantSwitch = true
                Btn.RELOAD -> wantReload = true
                Btn.MODE -> wantMode = true
                Btn.TAC1 -> wantTac1 = true
                Btn.TAC2 -> wantTac2 = true
                Btn.CROUCH -> crouch = !crouch
                Btn.VIEW -> wantView = true
                Btn.LIGHT -> wantLight = true
            }
            return
        }
        // The top middle of the map is for two fingers pinching the view; anywhere else, a thumb on the
        // left half picks up the move stick where it lands, one on the right half the aim stick.
        if (y < height * 0.34f && x > width * 0.3f && x < width * 0.7f) { if (pinch.size < 2) pinch[id] = x to y; return }
        val r = move.radius
        val sy = y.coerceIn(safeT + r * 1.1f, height - safeB - r * 0.9f)
        if (x < width / 2f && !move.active) move.begin(id, x.coerceIn(safeL + r * 0.9f, width / 2f - r * 0.5f), sy)
        else if (x >= width / 2f && !aim.active) aim.begin(id, x.coerceIn(width / 2f + r * 0.5f, width - safeR - r * 0.9f), sy)
    }

    private fun up(id: Int) {
        if (id == move.pointer) move.release()
        if (id == aim.pointer) {
            val held = (com.siegeline.gfx.Gfx.backend.uptimeMillis() - aim.downAt) / 1000f
            if (held < World.TAP_TIME && aim.strayed < 0.3f) wantTap = true
            else { wantRelease = true; releaseX = aim.vx; releaseY = aim.vy }
            aim.release()
        }
    }

    private var wantTap = false
    private var wantRelease = false
    private var releaseX = 0f
    private var releaseY = 0f
    /** Set from the options: single and burst fire when the thumb lifts. */
    var releaseToFire = true

    fun fill(input: Input) {
        input.moveX = move.vx
        input.moveY = move.vy
        input.aimX = aim.vx
        input.aimY = aim.vy
        input.aimLen = if (aim.active) hypot(aim.vx, aim.vy) else 0f
        if (wantRelease) { input.aimRelease = true; input.releaseX = releaseX; input.releaseY = releaseY }
        if (wantTap) input.aimTap = true
        wantRelease = false; wantTap = false
        input.crouch = crouch
        if (wantReload) input.reload = true
        if (wantSwitch) input.switchWeapon = true
        if (wantTac1) input.tac1 = true
        if (wantTac2) input.tac2 = true
        if (wantMode) input.cycleMode = true
        if (wantView) input.zoomStep = true
        if (wantLight) input.light = true
        wantLight = false
        if (wantMark) input.mark = true
        if (wantTakedown) input.takedown = true
        if (wantDetonate) input.detonate = true
        if (wantHostage) input.hostageOrder = true
        if (wantUniform) input.uniform = true
        wantUniform = false
        if (wantGun) input.takeGun = true
        wantGun = false
        wantMark = false; wantTakedown = false; wantDetonate = false; wantHostage = false
        input.zoomScale = pinchScale
        pinchScale = 1f
        wantView = false
        wantOrder?.let { input.order = it }
        wantOrder = null
        wantReload = false; wantSwitch = false; wantTac1 = false; wantTac2 = false; wantMode = false
    }

    fun reset() {
        move.release(); aim.release()
        wantRelease = false; wantTap = false
        crouch = false
        squadOpen = false
        mapOpen = false
        pinch.clear(); pinchScale = 1f
    }

    fun draw(c: Canvas, w: World, dt: Float) {
        drawSquad(c, w)
        drawMarkAndTakedown(c, w)
        drawStick(c, move, "MOVE", false, 0f)
        // With release-to-fire, only an automatic gun fires past the ring: the ring's shown for it alone.
        val ws = w.player.weapon
        val ringFires = !releaseToFire || (ws.mode == FireMode.AUTO && !ws.spec.melee)
        val firing = ringFires && aim.active && hypot(aim.vx, aim.vy) >= World.FIRE_THRESHOLD
        val label = when {
            ws.spec.melee -> if (releaseToFire) "AIM · LIFT TO STAB" else "AIM · STAB"
            !releaseToFire -> "AIM · FIRE"
            ws.mode == FireMode.AUTO -> "AIM · PUSH TO FIRE"
            else -> "AIM · LIFT TO FIRE"
        }
        drawStick(c, aim, label, firing, if (ringFires) World.FIRE_THRESHOLD else 0f)

        val p = w.player
        for (b in buttons) {
            b.pressed = maxOf(0f, b.pressed - dt * 5f)
            when (b.id) {
                Btn.SWITCH -> {
                    tmpRect.set(b.cx - b.w / 2, b.cy - b.r * 0.8f, b.cx + b.w / 2, b.cy + b.r * 0.8f)
                    fill.color = if (b.pressed > 0f) 0x66FFFFFF else 0x990A0D12.toInt()
                    c.drawRoundRect(tmpRect, b.r, b.r, fill)
                    stroke.color = 0x66FFFFFF; stroke.strokeWidth = 1.2f * density
                    c.drawRoundRect(tmpRect, b.r, b.r, stroke)
                    text.textSize = b.r * 0.5f
                    text.color = 0xFFE8D9A8.toInt()
                    c.drawText(ws.spec.name, b.cx, b.cy - b.r * 0.08f, text)
                    text.textSize = b.r * 0.42f
                    text.color = if (ws.mag == 0 && !ws.spec.melee) 0xFFFF6A5A.toInt() else 0xCCFFFFFF.toInt()
                    val ammo = when {
                        ws.spec.melee -> "SILENT"
                        p.reloading -> "RELOADING"
                        else -> "${ws.mag} / ${ws.reserve}"
                    }
                    c.drawText(ammo, b.cx, b.cy + b.r * 0.45f, text)
                    // Small dots: which weapon is in hand.
                    for (k in p.weapons.indices) {
                        fill.color = if (k == p.weaponIndex) 0xFFE8D9A8.toInt() else 0x40FFFFFF
                        c.drawCircle(b.cx - b.w / 2 + b.r * 0.6f + k * b.r * 0.32f, b.cy, b.r * 0.09f, fill)
                    }
                }
                Btn.VIEW -> {
                    // How far the view opens out with this gun: dim if it doesn't.
                    tmpRect.set(b.cx - b.w / 2, b.cy - b.r * 0.62f, b.cx + b.w / 2, b.cy + b.r * 0.62f)
                    val can = ws.spec.maxView > World.VIEW_WIDTH + 0.5f
                    fill.color = when { b.pressed > 0f -> 0x66FFFFFF; w.zoomedOut -> 0x40E8D9A8; else -> 0x990A0D12.toInt() }
                    c.drawRoundRect(tmpRect, b.r, b.r, fill)
                    stroke.color = if (w.zoomedOut) 0xAAE8D9A8.toInt() else 0x66FFFFFF
                    stroke.strokeWidth = 1.2f * density
                    c.drawRoundRect(tmpRect, b.r, b.r, stroke)
                    text.textSize = b.r * 0.34f
                    text.color = if (can) 0xCCFFFFFF.toInt() else 0x50FFFFFF
                    c.drawText("VIEW ${w.viewWidth.toInt()}m", b.cx, b.cy + text.textSize * 0.35f, text)
                }
                Btn.LIGHT -> {
                    // Weapon light: lit up when it's on.
                    tmpRect.set(b.cx - b.w / 2, b.cy - b.r * 0.55f, b.cx + b.w / 2, b.cy + b.r * 0.55f)
                    fill.color = when { b.pressed > 0f -> 0x66FFFFFF; p.lightOn -> 0x55FFE6A8; else -> 0x990A0D12.toInt() }
                    c.drawRoundRect(tmpRect, b.r, b.r, fill)
                    stroke.color = if (p.lightOn) 0xCCFFE6A8.toInt() else 0x66FFFFFF
                    stroke.strokeWidth = 1.2f * density
                    c.drawRoundRect(tmpRect, b.r, b.r, stroke)
                    text.textSize = b.r * 0.32f
                    text.color = if (p.lightOn) 0xFFFFF0C8.toInt() else 0xAAFFFFFF.toInt()
                    c.drawText(if (p.lightOn) "LIGHT ON" else "LIGHT OFF", b.cx, b.cy + text.textSize * 0.35f, text)
                }
                Btn.MODE -> {
                    tmpRect.set(b.cx - b.w / 2, b.cy - b.r * 0.62f, b.cx + b.w / 2, b.cy + b.r * 0.62f)
                    val modes = ws.spec.modes.size > 1
                    fill.color = if (b.pressed > 0f) 0x66FFFFFF else 0x990A0D12.toInt()
                    c.drawRoundRect(tmpRect, b.r, b.r, fill)
                    stroke.color = 0x66FFFFFF; stroke.strokeWidth = 1.2f * density
                    c.drawRoundRect(tmpRect, b.r, b.r, stroke)
                    text.textSize = b.r * 0.34f
                    text.color = if (modes) 0xCCFFFFFF.toInt() else 0x50FFFFFF
                    c.drawText(if (ws.spec.melee) "KNIFE" else ws.mode.label, b.cx, b.cy + text.textSize * 0.35f, text)
                }
                else -> {
                    val on = (b.id == Btn.CROUCH && crouch)
                    val empty = (b.id == Btn.TAC1 && w.tactical1Left == 0) || (b.id == Btn.TAC2 && w.tactical2Left == 0)
                    fill.color = when {
                        b.pressed > 0f -> 0x66FFFFFF
                        on -> 0x40E8D9A8
                        else -> 0x990A0D12.toInt()
                    }
                    c.drawCircle(b.cx, b.cy, b.r, fill)
                    stroke.color = if (on) 0xAAE8D9A8.toInt() else 0x66FFFFFF
                    stroke.strokeWidth = 1.2f * density
                    c.drawCircle(b.cx, b.cy, b.r, stroke)
                    if (b.id == Btn.RELOAD && p.reloading) {
                        stroke.color = 0xFFE8D9A8.toInt(); stroke.strokeWidth = 3f * density
                        val k = 1f - p.reloadTimer / p.reloadTotal
                        tmpRect.set(b.cx - b.r, b.cy - b.r, b.cx + b.r, b.cy + b.r)
                        c.drawArc(tmpRect, -90f, 360f * k, false, stroke)
                    }
                    text.textSize = b.r * 0.38f
                    text.color = if (empty) 0x50FFFFFF else 0xCCFFFFFF.toInt()
                    val label = when (b.id) {
                        Btn.RELOAD -> "RELOAD"
                        Btn.CROUCH -> if (crouch) "CROUCHED" else "CROUCH"
                        Btn.TAC1 -> w.tactical1.label
                        Btn.TAC2 -> w.tactical2.label
                        else -> ""
                    }
                    // Long names (INCENDIARY) shrink to fit the button.
                    val tw = text.measureText(label)
                    if (tw > b.r * 1.75f) text.textSize *= b.r * 1.75f / tw
                    if (b.id == Btn.TAC1 || b.id == Btn.TAC2) {
                        c.drawText(label, b.cx, b.cy - text.textSize * 0.15f, text)
                        text.textSize = b.r * 0.34f
                        c.drawText("× ${if (b.id == Btn.TAC1) w.tactical1Left else w.tactical2Left}", b.cx, b.cy + text.textSize * 1.15f, text)
                    } else c.drawText(label, b.cx, b.cy + text.textSize * 0.35f, text)
                }
            }
        }
    }

    /** MARK, lit when your aim is on a hostile; TAKEDOWN, big and only when it's on offer. */
    private fun drawMarkAndTakedown(c: Canvas, w: World) {
        val d = density
        val target = if (w.squadmates().isEmpty()) null else w.markPreview()
        val aimed = target != null
        fill.color = if (aimed) 0xCC3A1414.toInt() else 0x99000000.toInt()
        c.drawRoundRect(markBtn, 10f * d, 10f * d, fill)
        stroke.color = if (aimed) 0xFFFF5A4A.toInt() else 0x60FF5A4A
        stroke.strokeWidth = 1.5f * d
        c.drawRoundRect(markBtn, 10f * d, 10f * d, stroke)
        text.textSize = 13f * d
        text.color = if (aimed) 0xFFFF8A7A.toInt() else 0x80FF8A7A.toInt()
        c.drawText("MARK", markBtn.centerX(), markBtn.top + 18f * d, text)
        text.textSize = 9.5f * d
        text.color = 0xAAFFFFFF.toInt()
        val who = w.markedBy
        val metres = target?.let { com.breachline.game.core.dist(it.x, it.y, w.player.x, w.player.y).toInt() }
        val sub = when {
            who != null && target != null -> "TAP: SWITCH · ${metres}m"
            who != null -> "${who.callsign} ON IT"
            target != null -> "TAP TO MARK · ${metres}m"
            else -> "LOOK AT A HOSTILE"
        }
        c.drawText(sub, markBtn.centerX(), markBtn.top + 33f * d, text)

        takedownShown = w.takedownTarget() != null
        detonateShown = !takedownShown && w.ops.canDetonate
        if (detonateShown) { uniformShown = false; gunShown = false }
        if (detonateShown) {
            val pulse = 0.85f + 0.15f * kotlin.math.sin(w.time * 6f)
            fill.color = 0xE0C8321E.toInt()
            fill.alpha = (224 * pulse).toInt()
            c.drawRoundRect(takedownBtn, 14f * d, 14f * d, fill)
            fill.alpha = 255
            text.textSize = 17f * d
            text.color = 0xFFFFF0E0.toInt()
            c.drawText("DETONATE", takedownBtn.centerX(), takedownBtn.centerY() + 6f * d, text)
            return
        }
        uniformShown = !takedownShown && w.facility.uniformCandidate() != null && w.facility.changing <= 0f
        if (uniformShown) {
            fill.color = 0xE04A7BB0.toInt()
            c.drawRoundRect(takedownBtn, 14f * d, 14f * d, fill)
            text.textSize = 15f * d
            text.color = 0xFFF0F6FF.toInt()
            c.drawText("TAKE UNIFORM", takedownBtn.centerX(), takedownBtn.centerY() + 5f * d, text)
            gunShown = false
            return
        }
        val body = if (takedownShown) null else w.gunCandidate()
        gunShown = body != null
        if (body != null) {
            fill.color = 0xE05A6B3A.toInt()
            c.drawRoundRect(takedownBtn, 14f * d, 14f * d, fill)
            text.textSize = 15f * d
            text.color = 0xFFF4F8E8.toInt()
            c.drawText("TAKE GUN", takedownBtn.centerX(), takedownBtn.centerY() - 1f * d, text)
            text.textSize = 10f * d
            text.color = 0xD0F4F8E8.toInt()
            c.drawFitted("${body.weapons[0].spec.name} · FOR YOUR ${w.player.weapon.spec.name}", takedownBtn.centerX(),
                takedownBtn.centerY() + 14f * d, takedownBtn.width() - 12f * d, text)
            return
        }
        if (!takedownShown) return
        fill.color = 0xE0E8C547.toInt()
        c.drawRoundRect(takedownBtn, 14f * d, 14f * d, fill)
        text.textSize = 17f * d
        text.color = 0xFF1A1408.toInt()
        c.drawText("TAKEDOWN", takedownBtn.centerX(), takedownBtn.centerY() + 6f * d, text)
    }

    /** The SQUAD button (showing the standing orders) and, when open, the order chips. */
    private fun drawSquad(c: Canvas, w: World) {
        val anyone = w.squadmates().isNotEmpty()
        fill.color = if (squadOpen) 0xCC1E2A3A.toInt() else 0x99000000.toInt()
        c.drawRoundRect(squadBtn, 10f * density, 10f * density, fill)
        stroke.color = if (squadOpen) 0xFF6AB8FF.toInt() else 0x806AB8FF.toInt()
        stroke.strokeWidth = 1.5f * density
        c.drawRoundRect(squadBtn, 10f * density, 10f * density, stroke)
        text.textSize = 13f * density
        text.color = if (anyone) 0xFF8CC8FF.toInt() else 0x60FFFFFF
        c.drawText("SQUAD", squadBtn.centerX(), squadBtn.top + 18f * density, text)
        text.textSize = 9.5f * density
        text.color = if (anyone) 0xCCFFFFFF.toInt() else 0x50FFFFFF
        val state = "${w.squadMove.label} · ${if (w.squadSilent) "SILENT" else "LOUD"}"
        c.drawText(state, squadBtn.centerX(), squadBtn.top + 33f * density, text)
        if (!squadOpen) { hostageShown = false; return }
        val h = w.ops.hostage
        hostageShown = h != null && w.ops.hostageFreed && h.alive
        if (hostageShown) {
            val guard = w.ops.hostageGuard
            fill.color = 0xCC1A2A1E.toInt()
            c.drawRoundRect(hostageChip, 8f * density, 8f * density, fill)
            stroke.color = 0xAA8FD18F.toInt()
            stroke.strokeWidth = 1.2f * density
            c.drawRoundRect(hostageChip, 8f * density, 8f * density, stroke)
            text.textSize = 12.5f * density
            text.color = 0xFFCFF0CF.toInt()
            c.drawFitted(if (guard == null) "HOSTAGE: GUARD HER" else "HOSTAGE: ${guard.callsign}, BRING HER",
                hostageChip.centerX(), hostageChip.centerY() + 4.5f * density, hostageChip.width() - 10f * density, text)
        }
        for ((o, r) in chips) {
            val active = when (o) {
                Order.FLANK -> w.flank != null
                Order.BREACH -> w.breach != null
                Order.REGROUP -> false
                Order.SILENT, Order.LOUD -> (o == Order.SILENT) == w.squadSilent
                else -> w.squadMove == o
            }
            // The door jobs need a door: greyed out, with what they need, when there isn't one.
            val need = when (o) {
                Order.FLANK -> if (!active && w.flankPlan() == null) "2 WAYS IN" else null
                Order.BREACH -> if (!active && w.breachDoor() == null) "AT A DOOR" else null
                else -> null
            }
            fill.color = if (active) 0xF26AB8FF.toInt() else 0xF20E141C.toInt()
            c.drawRoundRect(r, 8f * density, 8f * density, fill)
            stroke.color = if (need != null) 0x556AB8FF else 0xAA6AB8FF.toInt()
            stroke.strokeWidth = 1.2f * density
            c.drawRoundRect(r, 8f * density, 8f * density, stroke)
            text.textSize = 12.5f * density
            text.color = when {
                active -> 0xFF0A1420.toInt()
                need != null -> 0x80E6F0FF.toInt()
                else -> 0xFFE6F0FF.toInt()
            }
            val fit = r.width() - 8f * density
            if (need == null) c.drawFitted(o.label, r.centerX(), r.centerY() + 4.5f * density, fit, text)
            else {
                c.drawFitted(o.label, r.centerX(), r.centerY() - 1f * density, fit, text)
                text.textSize = 8.5f * density
                text.color = 0x80FFD27A.toInt()
                c.drawText(need, r.centerX(), r.centerY() + 11f * density, text)
            }
        }
    }

    private fun drawStick(c: Canvas, s: Stick, label: String, hot: Boolean, ring: Float) {
        fill.color = if (s.active) 0x44000000 else 0x2C000000
        c.drawCircle(s.baseX, s.baseY, s.radius, fill)
        stroke.strokeWidth = 1.5f * density
        stroke.color = if (s.active) 0x66FFFFFF else 0x40FFFFFF
        c.drawCircle(s.baseX, s.baseY, s.radius, stroke)
        if (ring > 0f) {
            dashed.strokeWidth = 1.2f * density
            dashed.color = if (hot) 0x90FF6A5A.toInt() else 0x30FF6A5A
            c.drawCircle(s.baseX, s.baseY, s.radius * ring, dashed)
        }
        fill.color = when {
            hot -> 0xCCFF6A5A.toInt()
            s.active -> 0x80FFFFFF.toInt()
            else -> 0x55FFFFFF
        }
        c.drawCircle(s.knobX, s.knobY, s.radius * 0.38f, fill)
        if (!s.active) {
            text.textSize = s.radius * 0.17f
            text.color = 0x99FFFFFF.toInt()
            c.drawText(label, s.homeX, s.homeY + s.radius * 0.66f, text)
        }
    }

    companion object {
        /** The order chips, in rows of three. ON ME isn't one: REGROUP brings them back to you and keeps them there. */
        private val CHIP_ORDER = listOf(Order.SILENT, Order.LOUD, Order.REGROUP, Order.SPREAD, Order.HOLD, Order.PUSH,
            Order.COVER, Order.GO_THERE, Order.FLANK, Order.BREACH)
    }
}
