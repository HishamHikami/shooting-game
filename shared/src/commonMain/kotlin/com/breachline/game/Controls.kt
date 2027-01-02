package com.breachline.game

import com.siegeline.gfx.Canvas
import com.siegeline.gfx.DashPathEffect
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.MotionEvent
import com.breachline.game.core.Ask
import com.breachline.game.core.FireMode
import com.breachline.game.core.Input
import com.breachline.game.core.Order
import com.breachline.game.core.FireTeam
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

    // Squad orders: a SQUAD button at the top right opens the order chips, on both sides of the screen.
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
    /** TAKE GUN: on the left, beside LIGHT and above VIEW, out of the middle of the view. */
    private val gunBtn = RectF()
    /** How tall the squad's pictures are along the top of the open orders. */
    private val CARD_H get() = 74f * density
    private var wantGun = false
    private var wantUniform = false
    private var wantDetonate = false
    var squadOpen = false
    /** The minimap (tap: the whole map) and whether the whole map is open (any tap closes it). */
    var miniBox: RectF? = null
    var mapOpen = false
    private val chips = (ON_THE_MOVE + SET_UP + TOGETHER + Order.REGROUP_ALL + Order.OTHER_WAY).map { it to RectF() }
    /** ALL · ALPHA · BRAVO · CHARLIE under the pictures, when the squad's split: who your orders go to. */
    private val teamTabs = (listOf<FireTeam?>(null) + FireTeam.values()).map { it to RectF() }
    /** The team badge on each picture (tap: into the next team). */
    private val badges = ArrayList<Pair<Int, RectF>>()
    /** GO, under MARK, while something's waiting for it (ON MY MARK). */
    private val goBtn = RectF()
    private var wantTeam: Int? = null
    private var wantAssign: Pair<Int, FireTeam>? = null
    private var waitingNow = false
    private var teamsNow = emptyList<FireTeam>()
    private var orderTeamNow: FireTeam? = null
    private val mateTeams = HashMap<Int, FireTeam>()
    /** With a freed hostage: one more chip above SILENT, to hand her to a squadmate or get her back. */
    private val hostageChip = RectF()
    /** How wide the order chips came out: their text is set a little smaller on narrow ones. */
    private var chipW = 0f
    private var hostageShown = false
    private var wantHostage = false
    private var wantOrder: Order? = null
    /**
     * With the squad panel open, each squadmate's picture along the top (by actor id): tap one for what you
     * can ask them alone ([Ask]), shown under it.
     */
    private val mateCards = ArrayList<Pair<Int, RectF>>()
    private var askingId = -1
    private val askChips = Ask.values().map { it to RectF() }
    private var wantAsk: Pair<Int, Ask>? = null
    /** HUSH, beside the pictures: the whole squad stops chatting for now (it lifts by itself; tapped again, it starts over). */
    private val hushChip = RectF()
    private var wantHush: Boolean? = null
    private var clock = 0f
    private var hushedNow = false
    /** Whether anyone's away on their own job (REGROUP ALL is live), as last drawn. */
    private var splitNow = false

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
     * The fold of a half-open foldable (iPhone Duo), in screen pixels, or null when there's none: the
     * weapon card and its buttons stay off it.
     */
    var fold: RectF? = null

    /** Where the bottom row goes: its middle and height, the weapon card's width, and VIEW's and MODE's. */
    class Row(val mid: Float, val cy: Float, val card: Float, val side: Float, val gap: Float) {
        val left get() = mid - card / 2f - gap - side
        val right get() = mid + card / 2f + gap + side
    }

    /**
     * The bottom row between the thumbs. On an ordinary phone held sideways it sits where it always has.
     * On a shorter or squarer screen (iPhone Duo, closed or open) that spacing would put VIEW over the move
     * stick, so the row is fitted between the left stick and the buttons round the right one, a little
     * narrower if need be. If even that's too tight (the phone held upright), it moves up above the sticks.
     * A fold down the middle (the phone half open, like a book) keeps it on the roomier side.
     */
    fun bottomRow(r: Float, br: Float): Row {
        val d = density
        val cy = height - safeB - 14f * d - br * 0.8f
        // Clear of the left stick, and of CROUCH, the lowest of the buttons round the right one.
        var lo = move.homeX + r + 8f * d
        var hi = aim.homeX - r - br * 2.6f
        val f = fold?.takeIf { it.height() > it.width() && it.top < cy + br && it.bottom > cy - br }
        if (f != null && f.left < hi && f.right > lo) {
            // The buttons' touch areas reach a little past them (br * 0.3): those stay off the fold too.
            val m = 6f * d + br * 0.3f
            if (f.left - lo >= hi - f.right) hi = f.left - m else lo = f.right + m
        }
        val mid0 = (move.homeX + r + aim.homeX - r - br * 3.2f) / 2f
        val card0 = min(170f * d, (aim.homeX - move.homeX) * 0.36f)
        val usual = Row(mid0, cy, card0, 68f * d, 10f * d)
        if (usual.left >= lo && usual.right <= hi) return usual
        fun fit(from: Float, to: Float, y: Float): Row? {
            var side = 68f * d
            var gap = 10f * d
            var card = (to - from) - 2f * (side + gap)
            if (card < 120f * d) { side = 56f * d; gap = 6f * d; card = (to - from) - 2f * (side + gap) }
            if (card < 80f * d) return null
            return Row((from + to) / 2f, y, min(card, 170f * d), side, gap)
        }
        fit(lo, hi, cy)?.let { return it }
        // Above the sticks and the buttons round the right one, across the screen.
        val up = aim.homeY - r - br * 2.45f - 14f * d - br * 0.8f
        var a = safeL + 12f * d
        var b = width - safeR - 12f * d
        val g = fold?.takeIf { it.height() > it.width() && it.left < b && it.right > a }
        if (g != null) { val m = 6f * d + br * 0.3f; if (g.left - a >= b - g.right) b = g.left - m else a = g.right + m }
        return fit(a, b, up) ?: Row((a + b) / 2f, up, 80f * d, 56f * d, 6f * d)
    }

    /**
     * Landscape, held in both hands like a console shooter: the move stick under the left thumb, the
     * aim stick under the right one with the action buttons in an arc above it (reload, crouch and the
     * two tacticals), the weapon card between the thumbs at the bottom, MARK and SQUAD at the top
     * corners under the HUD (the squad orders open beside the sticks), and TAKEDOWN in the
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
        // Spaced so no two buttons (or a button and the stick's ring) touch: a thumb finds each one cleanly.
        val arc = r + br * 1.62f
        fun onArc(deg: Float) = (ax + arc * kotlin.math.cos(deg * PI_180)) to (ay - arc * kotlin.math.sin(deg * PI_180))
        onArc(180f).let { (x, y) -> place(Btn.CROUCH, x, y + br * 0.3f) }
        onArc(139f).let { (x, y) -> place(Btn.RELOAD, x, y) }
        onArc(99f).let { (x, y) -> place(Btn.TAC1, x, y) }
        onArc(60f).let { (x, y) -> place(Btn.TAC2, x, y) }
        // Between the thumbs, along the bottom: the view, the weapon in hand (tap to switch), its fire
        // mode; the weapon light just above the card.
        val row = bottomRow(r, br)
        val mid = row.mid
        val cardW = row.card
        val cy = row.cy
        place(Btn.SWITCH, mid, cy, cardW)
        place(Btn.VIEW, mid - cardW / 2f - row.gap - row.side / 2f, cy, row.side)
        place(Btn.MODE, mid + cardW / 2f + row.gap + row.side / 2f, cy, row.side)
        place(Btn.LIGHT, mid, cy - br * 1.75f, 84f * d)
        // MARK at the top left, under the HUD.
        val bw = 116f * d
        val bh = 42f * d
        val y0 = safeT + 92f * d
        markBtn.set(safeL + 10f * d, y0, safeL + 10f * d + bw, y0 + bh)
        // SQUAD under the minimap, in the top right corner.
        val sy = maxOf(y0, (miniBox?.bottom ?: 0f) + 6f * d)
        squadBtn.set(width - safeR - 10f * d - bw, sy, width - safeR - 10f * d, sy + bh)
        takedownBtn.set(width / 2f - 84f * d, cy - br * 3.9f - 26f * d, width / 2f + 84f * d, cy - br * 3.9f + 26f * d)
        // TAKE GUN to the left of LIGHT (above VIEW), as wide as there's room for short of the move stick.
        buttons.first { it.id == Btn.LIGHT }.let { l ->
            val right = l.cx - l.w / 2f - l.r * 0.3f - 8f * d
            val left = maxOf(right - 150f * d, move.homeX + move.radius + 8f * d)
            gunBtn.set(left, l.cy - 22f * d, right, l.cy + 22f * d)
        }
        // SQUAD opens the orders in two short columns right beside the thumbs. Next to the aim stick: the
        // ones you give on the move (the left thumb stays on the move stick; the right one slides over from
        // aim for a moment). Next to the move stick: the ones you set up (how to shoot, where to go, the
        // door jobs, the hostage). The buttons they cover hide while they're open.
        val gap = 5f * d
        val cw = 96f * d
        chipW = cw
        fun column(orders: List<Order?>, left: Float, bottom: Float) {
            // Below the squad's pictures (they sit along the top while the orders are open).
            val ch = minOf(34f * d, (bottom - (markBtn.top + CARD_H + 8f * d)) / orders.size - gap)
            for ((i, o) in orders.withIndex()) {
                val b = bottom - (orders.size - 1 - i) * (ch + gap)
                val r = if (o == null) hostageChip else chips.first { it.first == o }.second
                r.set(left, b - ch, left + cw, b)
            }
        }
        val bottom = move.homeY + move.radius
        column(ON_THE_MOVE, aim.homeX - aim.radius - 10f * d - cw, bottom)
        // REGROUP ALL beside REGROUP, on its left; the ones you do together beside the rest.
        fun beside(o: Order, of: Order) {
            val r = chips.first { it.first == of }.second
            chips.first { it.first == o }.second.set(r.left - gap - cw, r.top, r.left - gap, r.bottom)
        }
        beside(Order.REGROUP_ALL, Order.REGROUP)
        beside(Order.SUPPRESS, Order.PUSH)
        beside(Order.BOUND, Order.SPREAD)
        beside(Order.ON_MY_MARK, Order.HOLD)
        goBtn.set(markBtn.left, markBtn.bottom + 8f * d, markBtn.right, markBtn.bottom + 8f * d + markBtn.height())
        // The hostage order on top, when there is one: the others stay nearest the thumb.
        column(listOf(null) + SET_UP, move.homeX + move.radius + 10f * d, bottom)
        // OTHER WAY to the right of GO THERE (a team sent somewhere, the long way round).
        chips.first { it.first == Order.GO_THERE }.second.let { g -> chips.first { it.first == Order.OTHER_WAY }.second.set(g.right + gap, g.top, g.right + gap + cw, g.bottom) }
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
        if (!solo && squadBtn.contains(x, y)) { squadOpen = !squadOpen; return }
        if (!solo && !squadOpen && markBtn.contains(x, y)) { wantMark = true; return }
        if (!squadOpen && waitingNow && goBtn.contains(x, y)) { wantOrder = Order.EXECUTE; return }
        if (takedownShown && takedownBtn.contains(x, y)) { wantTakedown = true; return }
        if (detonateShown && takedownBtn.contains(x, y)) { wantDetonate = true; return }
        if (uniformShown && takedownBtn.contains(x, y)) { wantUniform = true; return }
        if (gunShown && gunBtn.contains(x, y)) { wantGun = true; return }
        if (squadOpen && hostageShown && hostageChip.contains(x, y)) { wantHostage = true; squadOpen = false; return }
        if (squadOpen) {
            if (askingId >= 0) askChips.firstOrNull { it.second.contains(x, y) }?.let { (a, _) ->
                wantAsk = askingId to a; askingId = -1; squadOpen = false; return
            }
            badges.firstOrNull { it.second.contains(x, y) }?.let { (id, _) ->
                wantAssign = id to (mateTeams[id] ?: FireTeam.ALPHA).next; askingId = -1; return
            }
            if (teamsNow.isNotEmpty()) teamTabs.firstOrNull { !it.second.isEmpty && it.second.contains(x, y) }?.let { (t, _) ->
                wantTeam = t?.ordinal ?: -1; askingId = -1; return
            }
            mateCards.firstOrNull { it.second.contains(x, y) }?.let { (id, _) -> askingId = if (askingId == id) -1 else id; return }
            if (!hushChip.isEmpty && hushChip.contains(x, y)) { wantHush = true; askingId = -1; squadOpen = false; return }
            askingId = -1
            chips.firstOrNull { it.second.contains(x, y) }?.let { (o, _) ->
                // REGROUP ALL only does something when the squad's split.
                if (o == Order.REGROUP_ALL && !splitNow) return
                // OTHER WAY is for a team you've sent off: greyed until BRAVO or CHARLIE is picked.
                if (o == Order.OTHER_WAY && (orderTeamNow == null || orderTeamNow == FireTeam.ALPHA)) return
                // ON MY MARK, once on, is the GO.
                wantOrder = if (o == Order.ON_MY_MARK && waitingNow) Order.EXECUTE else o; squadOpen = false; return
            }
            // A thumb coming down on the move stick picks it up (the orders stay open); anywhere else closes them.
            val r = move.radius
            if (!move.active && hypot(x - move.homeX, y - move.homeY) < r * 1.3f) {
                move.begin(id, x.coerceIn(safeL + r * 0.9f, width / 2f - r * 0.5f), y.coerceIn(safeT + r * 1.1f, height - safeB - r * 0.9f))
                return
            }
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
        wantAsk?.let { input.ask = it }
        wantAsk = null
        wantHush?.let { input.hush = it }
        wantHush = null
        wantTeam?.let { input.team = it }
        wantTeam = null
        wantAssign?.let { input.assign = it }
        wantAssign = null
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

    /** On the firing range: no squad to order and nobody to mark, so no SQUAD or MARK. */
    private var solo = false

    fun draw(c: Canvas, w: World, dt: Float) {
        clock += dt
        solo = w.practice
        if (!solo) drawSquad(c, w)
        drawMates(c, w)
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
        // The buttons under the order columns hide while they're open.
        if (!squadOpen) for (b in buttons) {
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
        if (!solo) drawMarkButton(c, w, target, aimed)
        drawTakedown(c, w)
    }

    private fun drawMarkButton(c: Canvas, w: World, target: com.breachline.game.core.Actor?, aimed: Boolean) {
        val d = density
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
    }

    private fun drawTakedown(c: Canvas, w: World) {
        val d = density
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
            c.drawRoundRect(gunBtn, 12f * d, 12f * d, fill)
            text.textSize = 14f * d
            text.color = 0xFFF4F8E8.toInt()
            c.drawFitted("TAKE GUN", gunBtn.centerX(), gunBtn.centerY() - 1f * d, gunBtn.width() - 10f * d, text)
            text.textSize = 9f * d
            text.color = 0xD0F4F8E8.toInt()
            c.drawFitted("${body.weapons[0].spec.name} · FOR YOUR ${w.player.weapon.spec.name}", gunBtn.centerX(),
                gunBtn.centerY() + 12f * d, gunBtn.width() - 10f * d, text)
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
        waitingNow = w.waiting
        teamsNow = if (w.teamsSplit) w.teamsInUse else emptyList()
        orderTeamNow = w.orderTeam
        val shown = w.ordersOf(w.orderTeam ?: FireTeam.ALPHA)
        val state = (w.orderTeam?.let { "${it.label} · " } ?: "") + "${shown.move.label} · ${if (shown.silent) "SILENT" else "LOUD"}"
        c.drawFitted(state, squadBtn.centerX(), squadBtn.top + 33f * density, squadBtn.width() - 8f * density, text)
        // GO under MARK while something's waiting for it.
        if (w.waiting && !squadOpen) {
            fill.color = 0xF2FFB04A.toInt()
            c.drawRoundRect(goBtn, 10f * density, 10f * density, fill)
            text.textSize = 15f * density
            text.color = 0xFF1A1004.toInt()
            c.drawText("GO", goBtn.centerX(), goBtn.centerY() - 1f * density, text)
            text.textSize = 8.5f * density
            val n = w.syncMarks.size + w.breaches.count { it.waitGo }
            c.drawText(if (n == 0) "ALL AT ONCE" else "$n WAITING", goBtn.centerX(), goBtn.centerY() + 12f * density, text)
        }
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
            text.textSize = chipText()
            text.color = 0xFFCFF0CF.toInt()
            val fit = hostageChip.width() - 8f * density
            c.drawFitted(if (guard == null) "GUARD HER" else "BRING HER", hostageChip.centerX(), hostageChip.centerY() - 1f * density, fit, text)
            text.textSize = 8.5f * density
            text.color = 0xAACFF0CF.toInt()
            c.drawFitted(if (guard == null) "HOSTAGE" else "HOSTAGE · ${guard.callsign}", hostageChip.centerX(), hostageChip.centerY() + 11f * density, fit, text)
        }
        for ((o, r) in chips) {
            val active = when (o) {
                Order.FLANK -> w.flank != null
                Order.BREACH -> w.breach != null
                Order.REGROUP, Order.REGROUP_ALL, Order.BOUND -> o == Order.BOUND && w.bound != null
                Order.ON_MY_MARK -> w.waiting
                Order.OTHER_WAY -> w.orderTeam?.let { w.ordersOf(it).via && w.ordersOf(it).move == Order.GO_THERE && !w.ordersOf(it).inPosition } == true
                Order.SUPPRESS -> w.suppressing.isNotEmpty()
                Order.SILENT, Order.LOUD -> (o == Order.SILENT) == w.squadSilent
                else -> w.squadMove == o
            }
            // The door jobs need a door: greyed out, with what they need, when there isn't one.
            val need = when (o) {
                Order.FLANK -> if (!active && w.flankPlan() == null) "2 WAYS IN" else null
                Order.BREACH -> if (!active && w.breachDoor() == null) "AT A DOOR" else null
                Order.REGROUP_ALL -> if (!w.split) "NONE AWAY" else null
                Order.OTHER_WAY -> if (w.orderTeam == null || w.orderTeam == FireTeam.ALPHA) "PICK A TEAM" else null
                else -> null
            }
            fill.color = if (active) 0xF26AB8FF.toInt() else 0xF20E141C.toInt()
            c.drawRoundRect(r, 8f * density, 8f * density, fill)
            stroke.color = if (need != null) 0x556AB8FF else 0xAA6AB8FF.toInt()
            stroke.strokeWidth = 1.2f * density
            c.drawRoundRect(r, 8f * density, 8f * density, stroke)
            text.textSize = chipText()
            text.color = when {
                active -> 0xFF0A1420.toInt()
                need != null -> 0x80E6F0FF.toInt()
                else -> 0xFFE6F0FF.toInt()
            }
            val fit = r.width() - 8f * density
            if (o == Order.ON_MY_MARK && active) {
                c.drawFitted("GO", r.centerX(), r.centerY() - 1f * density, fit, text)
                text.textSize = 8.5f * density
                c.drawFitted("ALL AT ONCE", r.centerX(), r.centerY() + 11f * density, fit, text)
            } else if (o == Order.REGROUP_ALL) {
                // Too long for one line: REGROUP over ALL (or, greyed, that nobody's away).
                c.drawFitted("REGROUP", r.centerX(), r.centerY() - 1f * density, fit, text)
                text.textSize = 8.5f * density
                text.color = if (need == null) 0xCCE6F0FF.toInt() else 0x80FFD27A.toInt()
                c.drawFitted(if (need == null) "ALL · EVERYONE" else "ALL · NONE AWAY", r.centerX(), r.centerY() + 11f * density, fit, text)
            } else if (need == null) c.drawFitted(o.label, r.centerX(), r.centerY() + 4.5f * density, fit, text)
            else {
                c.drawFitted(o.label, r.centerX(), r.centerY() - 1f * density, fit, text)
                text.textSize = 8.5f * density
                text.color = 0x80FFD27A.toInt()
                c.drawText(need, r.centerX(), r.centerY() + 11f * density, text)
            }
        }
    }

    /** The squadmates' pictures along the top while the squad panel is open, and what you can ask the one tapped. */
    private fun drawMates(c: Canvas, w: World) {
        mateCards.clear()
        hushedNow = w.talk.hushed
        splitNow = w.split
        hushChip.setEmpty()
        if (!squadOpen) { askingId = -1; return }
        val d = density
        val mates = w.squadmates()
        if (mates.isEmpty()) return
        val cw = 68f * d
        val ch = CARD_H
        val gap = 8f * d
        val left = width / 2f - (mates.size * cw + (mates.size - 1) * gap) / 2f
        val top = markBtn.top
        badges.clear()
        mateTeams.clear()
        for ((i, m) in mates.withIndex()) {
            val r = RectF(left + i * (cw + gap), top, left + i * (cw + gap) + cw, top + ch)
            mateCards += m.id to r
            mateTeams[m.id] = m.fireTeam
            val open = m.id == askingId
            fill.color = if (open) 0xEE1E2A3A.toInt() else 0xCC0E141C.toInt()
            c.drawRoundRect(r, 8f * d, 8f * d, fill)
            stroke.color = if (open) 0xFF6AB8FF.toInt() else 0x886AB8FF.toInt()
            stroke.strokeWidth = 1.2f * d
            c.drawRoundRect(r, 8f * d, 8f * d, stroke)
            Soldiers.draw(c, m.look, m.squadRole, RectF(r.left + 8f * d, r.top + 4f * d, r.right - 8f * d, r.bottom - 18f * d), clock, m.id, kia = false)
            text.textSize = 10f * d
            text.color = if (m.downed) 0xFFFF6A5A.toInt() else 0xFFE6F0FF.toInt()
            c.drawFitted(if (m.downed) "DOWN" else m.callsign, r.centerX(), r.bottom - 6f * d, cw - 6f * d, text)
            // Their fire team, top left (tap: into the next team; ALPHA's with you).
            val bg = RectF(r.left + 3f * d, r.top + 3f * d, r.left + 3f * d + 18f * d, r.top + 3f * d + 16f * d)
            badges += m.id to RectF(bg.left - 4f * d, bg.top - 4f * d, bg.right + 6f * d, bg.bottom + 6f * d)
            fill.color = m.fireTeam.color.toInt()
            c.drawRoundRect(bg, 4f * d, 4f * d, fill)
            text.textSize = 10f * d
            text.color = 0xFF0A1420.toInt()
            c.drawText(m.fireTeam.letter.toString(), bg.centerX(), bg.centerY() + 3.5f * d, text)
            // Out on their own: a small note of what they're doing.
            (m.brain as? com.breachline.game.core.TeammateBrain)?.errand?.let { e ->
                text.textSize = 8f * d
                text.color = 0xCCFFD27A.toInt()
                val note = when (e) {
                    com.breachline.game.core.TeammateBrain.Errand.WATCH -> "WATCHING"
                    com.breachline.game.core.TeammateBrain.Errand.DOOR -> "AT THE DOOR"
                    com.breachline.game.core.TeammateBrain.Errand.BODY_GET, com.breachline.game.core.TeammateBrain.Errand.BODY_DRAG -> "BODY"
                    com.breachline.game.core.TeammateBrain.Errand.BODY_BACK -> "COMING BACK"
                    else -> "AHEAD"
                }
                c.drawText(note, r.centerX() + 8f * d, r.top + 11f * d, text)
            }
        }
        // HUSH to the right of the last picture: lit while it holds.
        mateCards.lastOrNull()?.second?.let { last ->
            hushChip.set(last.right + gap, last.top + 10f * d, last.right + gap + 96f * d, last.bottom - 10f * d)
            fill.color = if (hushedNow) 0xF26AB8FF.toInt() else 0xF20E141C.toInt()
            c.drawRoundRect(hushChip, 8f * d, 8f * d, fill)
            stroke.color = 0xAA6AB8FF.toInt()
            c.drawRoundRect(hushChip, 8f * d, 8f * d, stroke)
            text.textSize = chipText()
            text.color = if (hushedNow) 0xFF0A1420.toInt() else 0xFFE6F0FF.toInt()
            c.drawFitted(if (hushedNow) "HUSHED" else "HUSH", hushChip.centerX(), hushChip.centerY() - 1f * d, 88f * d, text)
            text.textSize = 8.5f * d
            text.color = if (hushedNow) 0xCC0A1420.toInt() else 0x99E6F0FF.toInt()
            c.drawFitted(if (hushedNow) "FOR NOW" else "NO CHATTER", hushChip.centerX(), hushChip.centerY() + 12f * d, 88f * d, text)
        }
        // Split: who your orders go to, under the pictures (not while you're asking one of them something).
        teamTabs.forEach { it.second.setEmpty() }
        if (w.teamsSplit && askingId < 0) {
            // Under the pictures, two by two (ALL and ALPHA on top), in the open space between the two columns of
            // orders: clear of MARK and of every chip, however wide the screen is.
            val shownTabs = listOf<FireTeam?>(null) + w.teamsInUse
            val g = 6f * d
            val leftCol = chips.filter { it.first in SET_UP }.maxOf { it.second.right }.let { if (hostageShown) maxOf(it, hostageChip.right) else it }
            val rightCol = chips.filter { it.first in TOGETHER || it.first == Order.REGROUP_ALL }.minOf { it.second.left }
            val freeL = leftCol + 8f * d
            val freeR = rightCol - 8f * d
            val tw = minOf(80f * d, (freeR - freeL - g) / 2f)
            val th = 30f * d
            val cx = (freeL + freeR) / 2f
            val y0 = (mateCards.maxOfOrNull { it.second.bottom } ?: top) + 10f * d
            for ((i, t) in shownTabs.withIndex()) {
                val r = teamTabs.first { it.first == t }.second
                val side = i % 2; val rowN = i / 2
                val x0 = cx - tw - g / 2f + side * (tw + g)
                r.set(x0, y0 + rowN * (th + g), x0 + tw, y0 + rowN * (th + g) + th)
                val on = w.orderTeam == t
                val col = t?.color?.toInt() ?: 0xFFE6F0FF.toInt()
                fill.color = if (on) col else 0xF20E141C.toInt()
                c.drawRoundRect(r, 8f * d, 8f * d, fill)
                stroke.color = col
                c.drawRoundRect(r, 8f * d, 8f * d, stroke)
                text.textSize = 11.5f * d
                text.color = if (on) 0xFF0A1420.toInt() else col
                val n = if (t == null) w.squadmates().size else w.members(t).size
                val name = if (tw < 74f * d) (t?.letter?.toString() ?: "ALL") else (t?.label ?: "ALL")
                c.drawFitted("$name $n", r.centerX(), r.centerY() + 4f * d, tw - 8f * d, text)
            }
        }
        val card = mateCards.firstOrNull { it.first == askingId }?.second
        if (card == null) { askingId = -1; askChips.forEach { it.second.setEmpty() }; return }
        val aw = 112f * d
        val ah = 32f * d
        for ((i, pair) in askChips.withIndex()) {
            val (a, r) = pair
            r.set(card.centerX() - aw / 2f, card.bottom + 6f * d + i * (ah + 5f * d), card.centerX() + aw / 2f, card.bottom + 6f * d + i * (ah + 5f * d) + ah)
            fill.color = 0xF20E141C.toInt()
            c.drawRoundRect(r, 8f * d, 8f * d, fill)
            stroke.color = 0xAAFFD27A.toInt()
            c.drawRoundRect(r, 8f * d, 8f * d, stroke)
            text.textSize = chipText()
            text.color = 0xFFFFE6B0.toInt()
            c.drawFitted(a.label, r.centerX(), r.centerY() + 4.5f * d, aw - 8f * d, text)
        }
    }

    private fun chipText() = 12.5f * density * minOf(1f, chipW / (104f * density)).coerceAtLeast(0.76f)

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
        /** Beside the aim stick, top to bottom: the orders you give on the move. ON ME isn't one: REGROUP
         *  brings them back to you and keeps them there. */
        private val ON_THE_MOVE = listOf(Order.PUSH, Order.SPREAD, Order.HOLD, Order.COVER, Order.REGROUP)
        /** Beside the ones on the move: what you do together (SUPPRESS by PUSH, BOUND by SPREAD, ON MY MARK by HOLD). */
        private val TOGETHER = listOf(Order.SUPPRESS, Order.BOUND, Order.ON_MY_MARK)
        /** Beside the move stick, top to bottom: the orders you set up before you go. */
        private val SET_UP = listOf(Order.SILENT, Order.LOUD, Order.GO_THERE, Order.FLANK, Order.BREACH)
    }
}
