package com.breachline.game

import com.breachline.game.core.BaseDay
import com.breachline.game.core.BaseMap
import com.breachline.game.core.Campaign
import com.breachline.game.core.Conversation
import com.breachline.game.core.Effect
import com.breachline.game.core.Place
import com.breachline.game.core.Roster
import com.breachline.game.core.SceneKind
import com.breachline.game.core.SceneLine
import com.breachline.game.core.Scenes
import com.breachline.game.core.SoundId
import com.breachline.game.core.TimeOfDay
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.max
import kotlin.math.min

/**
 * The Base screen. On the left, the map: the base's places and the town's, with who's in each right now
 * (they move as you go about). On the right, where you are: the groups there and what they're doing; tap
 * someone to talk. Walking in on people plays what they're saying to each other. The ops room is where
 * operations start: pick the operation, pick who goes, DEPLOY.
 */
class BasePanel(
    private val settings: Settings,
    private val density: Float,
    private val onClick: (SoundId) -> Unit,
    /** Says a line (Command's voice for "command"); returns how long it takes, in seconds. */
    private val say: (SceneLine) -> Float,
    private val onSquad: () -> Unit,
    private val onDeploy: () -> Unit,
    private val onMenu: () -> Unit,
) {
    private var time = 0f
    private var day: BaseDay? = null
    var here = Place.OPS
        private set
    private var talk: Conversation? = null
    private var lineLeft = 0f
    private var fade = 0f
    private var idlePick = 0

    /** Someone on the map: where they are, where they're walking to, and which place they're in or bound for. */
    private class Walker(var x: Float, var y: Float, var place: Place?) {
        val path = ArrayDeque<Pair<Float, Float>>()
        var gone = false
        val walking get() = path.isNotEmpty()
    }
    private val walkers = HashMap<String, Walker>()
    private var me = Walker(0f, 0f, Place.OPS)
    /** Where Command is walking to (on arrival, that place's scene plays). */
    private var heading: Place? = null
    private val mapArea = RectF()
    private var ms = 1f
    private var mx = 0f
    private var my = 0f
    private val people = HashMap<String, RectF>()
    private val choiceBoxes = ArrayList<RectF>()
    private val opRows = ArrayList<Pair<Int, RectF>>()
    private val menuBox = RectF()
    private val squadBox = RectF()
    private val deployBox = RectF()
    private val talkBox = RectF()

    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun standing() = Roster.ALL.filter { it.id !in settings.fallen }.map { it.callsign.lowercase() }

    /** Into the Base (from the menu, or back from the squad screen with [fresh] false). */
    fun open(fresh: Boolean = true) {
        time = 0f
        if (fresh || day == null) {
            val b = settings.base
            if (fresh) b.newVisit()
            day = BaseDay(b, settings.bonds, standing(), b.visits * 7919L + settings.slot)
            here = Place.OPS
            heading = null
            talk = null
            walkers.clear()
            val d = day!!
            for (p in d.people) {
                val pl = d.where[p]
                val (x, y) = if (pl != null) BaseMap.spot(pl, d.at(pl).indexOf(p)) else BaseMap.GATE_OUT
                walkers[p] = Walker(x, y, pl).also { it.gone = pl == null }
            }
            val (x, y) = BaseMap.mine(Place.OPS)
            me = Walker(x, y, Place.OPS)
            settings.save()
        }
    }

    /** Sends everyone whose place has changed walking to it (and those away out through the gate). */
    private fun retarget() {
        val d = day ?: return
        for (p in d.people) {
            val w = walkers.getOrPut(p) { Walker(BaseMap.GATE_OUT.first, BaseMap.GATE_OUT.second, null).also { it.gone = true } }
            val pl = d.where[p]
            if (pl == w.place) continue
            w.path.clear()
            if (pl == null) {
                // Off out of the gate: calling home, asleep in town, out of reach.
                w.place?.let { w.path += BaseMap.door(it) }
                w.path += BaseMap.YARD; w.path += BaseMap.GATE_OUT
            } else {
                if (w.gone) { w.x = BaseMap.GATE_OUT.first; w.y = BaseMap.GATE_OUT.second; w.gone = false }
                w.path.addAll(BaseMap.route(w.x, w.y, w.place, pl, d.at(pl).indexOf(p)))
            }
            w.place = pl
        }
    }

    /** Command walks to [place]; when he gets there, it's as if he'd gone (see [goTo]). */
    fun walkTo(place: Place) {
        val d = day ?: return
        if (place == here || !place.openAt(d.time) || talk != null) return
        heading = place
        me.path.clear()
        me.path.addAll(BaseMap.route(me.x, me.y, me.place, place, 0).dropLast(1)); me.path += BaseMap.mine(place)
        me.place = place
    }

    /** Is anyone (or Command) still walking? (For the tests and screenshots.) */
    val walking get() = me.walking || walkers.values.any { it.walking }

    /** Goes to [place] (for the screen and the screenshots): people move, and anything said there plays. */
    fun goTo(place: Place) {
        val d = day ?: return
        if (place == here || !place.openAt(d.time)) return
        talk = null
        d.seeker = Scenes.seeker(settings.base, settings.bonds, settings.outcomes, standing())
        d.move(place)
        here = place
        heading = null
        me.place = place
        if (!me.walking) { val (x, y) = BaseMap.mine(place); if (me.x != x || me.y != y) me.path += x to y }
        retarget()
        if (!here.openAt(d.time)) here = Place.OPS
        Scenes.overheard(here, d.at(here), settings.base, settings.bonds, settings.outcomes, standing())?.let { start(Conversation(it)) }
        settings.save()
    }

    /** Talks to [who] (for the screen and the screenshots). */
    fun talkTo(who: String) {
        if (talk != null) return
        Scenes.talkWith(who, here, settings.base, settings.bonds, settings.outcomes, standing(), idlePick++)?.let { start(Conversation(it)) }
    }

    /** The conversation playing, if any. */
    val conversation get() = talk

    /** Picks Command's reply [i] in the conversation (for the screen and the tests). */
    fun choose(i: Int) {
        val t = talk ?: return
        if (!t.choosing) return
        val c = t.scene.choices[i]
        if (c.effects.any { it.kind == Effect.Kind.FADE }) fade = 2.5f
        t.choose(i, settings.base, settings.bonds)
        settings.save()
        speak()
    }

    private fun start(c: Conversation) {
        talk = c
        speak()
    }

    private fun speak() {
        val t = talk ?: return
        val l = t.line
        if (l == null) { if (t.done) end(); return }
        lineLeft = say(l) + 0.35f
    }

    private fun end() {
        val t = talk ?: return
        Scenes.finish(t.scene, settings.base)
        talk = null
        settings.save()
    }

    private fun advance() {
        val t = talk ?: return
        if (t.choosing) return
        t.next()
        if (t.done) end() else speak()
    }

    fun update(dt: Float) {
        time += dt
        fade = max(0f, fade - dt)
        for (w in walkers.values) step(w, dt, 9f)
        if (step(me, dt, 12f)) heading?.let { goTo(it) }
        val t = talk ?: return
        if (t.choosing) return
        lineLeft -= dt
        if (lineLeft <= 0f) advance()
    }

    /** Moves [w] along its path; true the moment it arrives. */
    private fun step(w: Walker, dt: Float, speed: Float): Boolean {
        if (w.path.isEmpty()) return false
        var left = speed * dt
        while (left > 0f && w.path.isNotEmpty()) {
            val (tx, ty) = w.path.first()
            val dx = tx - w.x; val dy = ty - w.y
            val d = kotlin.math.sqrt(dx * dx + dy * dy)
            if (d <= left) { w.x = tx; w.y = ty; w.path.removeFirst(); left -= d }
            else { w.x += dx / d * left; w.y += dy / d * left; left = 0f }
        }
        if (w.path.isEmpty() && w.place == null) w.gone = true
        return w.path.isEmpty()
    }

    /** False if the touch wasn't for us. */
    fun onTouch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return true
        val x = e.x; val y = e.y
        val t = talk
        if (t != null) {
            if (t.choosing) choiceBoxes.forEachIndexed { i, b -> if (b.contains(x, y)) { onClick(SoundId.UI_CONFIRM); choose(i); return true } }
            else if (talkBox.contains(x, y)) advance()
            return true
        }
        if (menuBox.contains(x, y)) { onClick(SoundId.UI_BACK); onMenu(); return true }
        if (here == Place.OPS) {
            if (squadBox.contains(x, y)) { onClick(SoundId.UI_CONFIRM); onSquad(); return true }
            if (deployBox.contains(x, y)) {
                val lv = Campaign.level(settings.level)
                if (Campaign.inTheWorks(lv) || (!lv.side && !Campaign.unlocked(lv, settings.career))) { onClick(SoundId.UI_BACK); return true }
                onClick(SoundId.UI_CONFIRM); onDeploy(); return true
            }
            opRows.firstOrNull { it.second.contains(x, y) }?.let { (n, _) ->
                settings.level = n; settings.save(); onClick(SoundId.UI_CLICK); return true
            }
        }
        people.entries.firstOrNull { it.value.contains(x, y) }?.let { onClick(SoundId.UI_CLICK); talkTo(it.key); return true }
        if (mapArea.contains(x, y)) {
            val pl = BaseMap.placeAt((x - mx) / ms, (y - my) / ms) ?: return true
            val d = day ?: return true
            if (pl.openAt(d.time) && pl != here) { onClick(SoundId.UI_CLICK); walkTo(pl) } else if (pl != here) onClick(SoundId.UI_BACK)
        }
        return true
    }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        val dy = day ?: return
        val night = dy.time == TimeOfDay.NIGHT
        c.drawColor(if (night) 0xFF07080C.toInt() else if (dy.time == TimeOfDay.EVENING) 0xFF0E0A08.toInt() else BG)
        val pad = 14f * d

        // Heading.
        var y = safe.top + 24f * d
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f; text.color = DIM
        c.drawText("THE BASE · VISIT ${settings.base.visits} · ${dy.time.label}", safe.left + pad, y, text)
        y += 24f * d
        text.typeface = mono; text.textSize = 20f * d; text.letterSpacing = 0.08f; text.color = AMBER
        c.drawText(here.label, safe.left + pad, y, text)
        menuBox.set(safe.right - pad - 92f * d, safe.top + 10f * d, safe.right - pad, safe.top + 42f * d)
        button(c, menuBox, "MENU", false)

        // The map, on the left: the compound, the gate, the town.
        val mapTop = y + 12f * d
        val mapBottom = safe.bottom - pad
        mapArea.set(safe.left + pad, mapTop, safe.left + pad + (safe.width() - pad * 2) * 0.56f, mapBottom)
        drawMap(c, dy)

        // Where you are, on the right.
        val px = mapArea.right + 14f * d
        val panel = RectF(px, mapTop, safe.right - pad, mapBottom)
        p.color = PANEL
        c.drawRoundRect(panel, 10f * d, 10f * d, p)
        text.typeface = monoPlain; text.textSize = 10f * d; text.letterSpacing = 0.02f; text.color = TEXT
        var ty = panel.top + 18f * d
        c.drawFitted(here.blurb, panel.left + 12f * d, ty, panel.width() - 24f * d, text)
        ty += 10f * d
        people.clear()
        if (here == Place.OPS) ty = ops(c, panel, ty)
        val groups = dy.groups(here)
        val convoTop = if (talk != null) panel.bottom - 128f * d else panel.bottom
        if (groups.isEmpty() && here != Place.OPS) {
            text.color = DIM; text.textAlign = Paint.Align.CENTER
            c.drawText("NOBODY HERE RIGHT NOW", panel.centerX(), panel.centerY(), text)
        }
        // The groups, side by side: a figure each, and what they're doing.
        val gTop = ty + 6f * d
        val gBottom = min(convoTop - 8f * d, gTop + 150f * d)
        if (groups.isNotEmpty() && gBottom - gTop > 50f * d) {
            val n = groups.sumOf { it.who.size }
            val fw = min(76f * d, (panel.width() - 24f * d) / n)
            var fx = panel.left + 12f * d
            for (g in groups) {
                val gx = fx
                for (who in g.who) {
                    val r = Roster.ALL.first { it.callsign.lowercase() == who }
                    val fig = RectF(fx, gTop + 4f * d, fx + fw - 4f * d, gBottom - 28f * d)
                    Soldiers.draw(c, r.look, r.role, fig, time, r.id)
                    people[who] = RectF(fx, gTop, fx + fw, gBottom)
                    text.textAlign = Paint.Align.CENTER
                    text.typeface = mono; text.textSize = 10f * d; text.letterSpacing = 0.08f
                    text.color = if (who == dy.seeker) LIVE else TEXT
                    c.drawFitted(r.callsign, fig.centerX(), gBottom - 15f * d, fw - 4f * d, text)
                    if (who == dy.seeker && Scenes.talkWith(who, here, settings.base, settings.bonds, settings.outcomes, standing(), 0)?.seeks == true) {
                        p.color = LIVE; c.drawCircle(fig.right - 6f * d, fig.top + 6f * d, 5f * d, p)
                    }
                    fx += fw
                }
                text.textAlign = Paint.Align.LEFT
                text.typeface = monoPlain; text.textSize = 8.5f * d; text.letterSpacing = 0.02f; text.color = DIM
                c.drawFitted(g.doing.uppercase(), gx + 2f * d, gBottom - 3f * d, fx - gx - 4f * d, text)
            }
        }
        val away = dy.away()
        if (away.isNotEmpty() && talk == null) {
            text.textAlign = Paint.Align.LEFT
            text.typeface = monoPlain; text.textSize = 8.5f * d; text.letterSpacing = 0.04f; text.color = DIM
            c.drawFitted("AWAY: " + away.joinToString(" · ") { it.uppercase() }, panel.left + 12f * d, panel.bottom - 10f * d, panel.width() - 24f * d, text)
        }
        talk?.let { conversation(c, RectF(panel.left + 8f * d, convoTop, panel.right - 8f * d, panel.bottom - 8f * d), it) }

        // A fade to black, for when it goes further.
        if (fade > 0f) {
            val a = if (fade > 1.5f) (2.5f - fade) else min(1f, fade / 1.5f)
            p.color = 0xFF000000.toInt(); p.alpha = (255 * a.coerceIn(0f, 1f)).toInt()
            c.drawRect(0f, 0f, w, h, p); p.alpha = 255
        }
    }

    /** The ops room: the operations open now, the squad, DEPLOY. Returns where the groups can start. */
    private fun ops(c: Canvas, panel: RectF, top: Float): Float {
        val d = density
        var y = top + 8f * d
        opRows.clear()
        val ops = (Campaign.levels + Campaign.sideMissions.filter { Campaign.sideOpen(it, settings.earnedSide) && Campaign.sideMissionsVisible(settings.completed) })
        text.textAlign = Paint.Align.LEFT
        for (lv in ops.take(4)) {
            val row = RectF(panel.left + 10f * d, y, panel.left + panel.width() * 0.62f, y + 22f * d)
            val sel = lv.number == settings.level
            val shut = Campaign.inTheWorks(lv) || (!lv.side && !Campaign.unlocked(lv, settings.career))
            p.color = if (sel) 0xFF2B2513.toInt() else 0xFF1C1A14.toInt()
            c.drawRoundRect(row, 5f * d, 5f * d, p)
            text.typeface = mono; text.textSize = 10f * d; text.letterSpacing = 0.06f
            text.color = if (shut) DIM else if (sel) AMBER else TEXT
            val tag = if (Campaign.inTheWorks(lv)) " · IN THE WORKS" else if (lv.number in settings.completed) " ✓" else ""
            c.drawFitted("OP ${lv.operation}$tag", row.left + 8f * d, row.centerY() + 4f * d, row.width() - 16f * d, text)
            if (!shut) opRows += lv.number to row
            y += 26f * d
        }
        val bx = panel.left + panel.width() * 0.64f
        val squad = settings.squad()
        squadBox.set(bx, top + 8f * d, panel.right - 10f * d, top + 44f * d)
        button(c, squadBox, "SQUAD · ${squad.size}", false)
        deployBox.set(bx, top + 50f * d, panel.right - 10f * d, top + 86f * d)
        val lv = Campaign.level(settings.level)
        button(c, deployBox, if (Campaign.inTheWorks(lv)) "IN THE WORKS" else "DEPLOY", !Campaign.inTheWorks(lv))
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.04f; text.color = DIM
        c.drawFitted(squad.joinToString(" · ") { it.callsign }, bx, top + 102f * d, panel.right - 10f * d - bx, text)
        return max(y, top + 108f * d)
    }

    /** The Base from above, with everyone where they are (or walking), and you. */
    private fun drawMap(c: Canvas, dy: BaseDay) {
        val d = density
        val a = mapArea
        ms = min(a.width() / BaseMap.W, a.height() / BaseMap.H)
        mx = a.left + (a.width() - BaseMap.W * ms) / 2f
        my = a.top + (a.height() - BaseMap.H * ms) / 2f
        fun X(v: Float) = mx + v * ms
        fun Y(v: Float) = my + v * ms
        fun box(b: BaseMap.Box) = RectF(X(b.l), Y(b.t), X(b.r), Y(b.b))
        val t = dy.time
        // Ground: sand in the compound, dust outside, the road, the river.
        p.color = 0xFF6E5E44.toInt(); c.drawRoundRect(RectF(X(0f), Y(0f), X(BaseMap.W), Y(BaseMap.H)), 8f * d, 8f * d, p)
        p.color = 0xFF8A7656.toInt(); c.drawRect(box(BaseMap.WALL), p)
        p.color = 0xFF55504A.toInt(); c.drawRect(X(101f), Y(41f), X(130f), Y(49f), p)
        c.drawRect(X(122f), Y(0f), X(130f), Y(BaseMap.H), p)
        p.color = 0xFF2F5A73.toInt(); c.drawRect(X(BaseMap.W - 4f), Y(0f), X(BaseMap.W), Y(BaseMap.H), p)
        p.color = 0xFF3E6E86.toInt(); c.drawRect(X(BaseMap.W - 3f), Y(0f), X(BaseMap.W - 1.5f), Y(BaseMap.H), p)
        // The yard's paths.
        p.color = 0xFF9A8664.toInt()
        c.drawRect(X(31f), Y(42f), X(101f), Y(48f), p)
        c.drawRect(X(61f), Y(27f), X(67f), Y(61f), p)
        c.drawRect(X(31f), Y(27f), X(67f), Y(31f), p)
        c.drawRect(X(31f), Y(58f), X(97f), Y(61f), p)
        // Palms and scrub.
        for ((tx, ty) in listOf(34f to 54f, 98f to 6f, 64f to 85f, 106f to 70f, 110f to 18f, 145f to 12f, 150f to 78f, 104f to 32f)) {
            p.color = 0xFF3F5A2E.toInt(); c.drawCircle(X(tx), Y(ty), 2.2f * ms, p)
            p.color = 0xFF56763C.toInt(); c.drawCircle(X(tx - 0.6f), Y(ty - 0.6f), 1.3f * ms, p)
        }
        // The wall, with the gate open in the east side.
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f * ms; p.color = 0xFFB9A57E.toInt()
        val wl = BaseMap.WALL
        c.drawLine(X(wl.l), Y(wl.t), X(wl.r), Y(wl.t), p); c.drawLine(X(wl.l), Y(wl.b), X(wl.r), Y(wl.b), p)
        c.drawLine(X(wl.l), Y(wl.t), X(wl.l), Y(wl.b), p)
        c.drawLine(X(wl.r), Y(wl.t), X(wl.r), Y(BaseMap.GATE.first - 4f), p); c.drawLine(X(wl.r), Y(BaseMap.GATE.first + 4f), X(wl.r), Y(wl.b), p)
        p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.CENTER
        text.typeface = monoPlain; text.textSize = 8f * d; text.letterSpacing = 0.25f; text.color = 0xCCE6DCC4.toInt()
        c.drawText("GATE", X(105f), Y(39f), text)
        c.drawText("TOWN", X(126f), Y(BaseMap.H - 2f), text)

        // The places.
        for ((pl, b) in BaseMap.BOX) {
            val r = box(b)
            val open = pl.openAt(t)
            val fill = when (pl) {
                Place.RANGE -> 0xFF7C6A48.toInt(); Place.ROOF -> 0xFF5B5550.toInt(); Place.RIVER -> 0xFF5E7A52.toInt()
                Place.MARKET -> 0xFF7E5E3E.toInt(); Place.BAR -> 0xFF5A3A30.toInt(); Place.GARAGE -> 0xFF4E5254.toInt()
                Place.MEDBAY -> 0xFF9C9A90.toInt(); Place.OPS -> 0xFF4C5A46.toInt(); else -> 0xFFA08C68.toInt()
            }
            p.color = fill; c.drawRoundRect(r, 2f * d, 2f * d, p)
            // A roof's ridge, the range's lanes, the tank, the stalls.
            when (pl) {
                Place.RANGE -> { p.color = 0xFF5C4E36.toInt(); for (k in 0..4) c.drawRect(X(b.l + 2f + k * 5.4f), Y(b.t + 2f), X(b.l + 3f + k * 5.4f), Y(b.b - 2f), p) }
                Place.ROOF -> { p.color = 0xFF8A9AA6.toInt(); c.drawCircle(X(b.cx + 3f), Y(b.t + 5f), 3.2f * ms, p) }
                Place.MARKET -> { for (k in 0..3) { p.color = if (k % 2 == 0) 0xFFB0463A.toInt() else 0xFFD9B26A.toInt(); c.drawRect(X(b.l + 2f + k * 6.5f), Y(b.t + 2f), X(b.l + 7f + k * 6.5f), Y(b.t + 6f), p) } }
                Place.RIVER -> {}
                else -> { p.color = 0x22000000; c.drawRect(r.left, r.centerY() - 0.4f * ms, r.right, r.centerY() + 0.4f * ms, p) }
            }
            // Lit windows when it's dark and the place is open.
            if (t != TimeOfDay.DAY && open && pl != Place.RANGE && pl != Place.RIVER && pl != Place.ROOF) {
                p.color = 0xFFF2C76A.toInt()
                for (k in 0..2) c.drawRect(X(b.l + 3f + k * (b.r - b.l - 8f) / 2f), Y(b.t + 1.2f), X(b.l + 5f + k * (b.r - b.l - 8f) / 2f), Y(b.t + 2.4f), p)
            }
            if (!open) { p.color = 0x99000000.toInt(); c.drawRoundRect(r, 2f * d, 2f * d, p) }
            if (pl == here || pl == heading) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = if (pl == here) AMBER else 0x99E8C547.toInt()
                c.drawRoundRect(r, 2f * d, 2f * d, p); p.style = Paint.Style.FILL
            }
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono; text.textSize = 8.5f * d; text.letterSpacing = 0.06f
            text.color = if (!open) 0xFF7A705C.toInt() else if (pl == here) AMBER else 0xFFF4ECD8.toInt()
            c.drawFitted(pl.label, r.centerX(), r.bottom - 3f * d, r.width() - 4f * d, text)
            if (!open) { text.typeface = monoPlain; text.textSize = 7f * d; c.drawText("CLOSED", r.centerX(), r.top + 10f * d, text) }
        }

        // The squad, where they are or on the way, and you.
        for ((who, w) in walkers) {
            if (w.gone) continue
            val r = Roster.ALL.first { it.callsign.lowercase() == who }
            val bob = if (w.walking) kotlin.math.sin(time * 12f + r.id) * 0.25f else 0f
            person(c, X(w.x), Y(w.y + bob), r.look.uniform, r.look.skin, if (who == dy.seeker) LIVE else null)
            if (w.walking) {
                text.textAlign = Paint.Align.CENTER; text.typeface = monoPlain; text.textSize = 7f * d; text.letterSpacing = 0.04f
                text.color = 0xEEF4ECD8.toInt()
                c.drawText(r.callsign, X(w.x), Y(w.y) - 2.6f * ms, text)
            }
        }
        person(c, X(me.x), Y(me.y), 0xFF1E2226.toInt(), 0xFFC99A76.toInt(), LIVE)
        text.textAlign = Paint.Align.CENTER; text.typeface = mono; text.textSize = 7.5f * d; text.color = LIVE
        c.drawText("YOU", X(me.x), Y(me.y) - 2.6f * ms, text)

        // Evening and night darken it all.
        if (t != TimeOfDay.DAY) {
            p.color = if (t == TimeOfDay.NIGHT) 0x8808101E.toInt() else 0x44301808
            c.drawRoundRect(RectF(X(0f), Y(0f), X(BaseMap.W), Y(BaseMap.H)), 8f * d, 8f * d, p)
        }
    }

    /** Someone from above: a body in their colours, a head, and a ring if they're marked. */
    private fun person(c: Canvas, x: Float, y: Float, body: Int, skin: Int, ring: Int?) {
        val r = 1.5f * ms
        p.color = 0x55000000; c.drawCircle(x + 0.3f * ms, y + 0.4f * ms, r, p)
        p.color = body; c.drawCircle(x, y, r, p)
        p.color = skin; c.drawCircle(x, y - 0.2f * ms, r * 0.55f, p)
        if (ring != null) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * density; p.color = ring; c.drawCircle(x, y, r + 1.2f * density, p); p.style = Paint.Style.FILL }
    }

    private fun conversation(c: Canvas, box: RectF, t: Conversation) {
        val d = density
        talkBox.set(box)
        p.color = 0xF0100D08.toInt()
        c.drawRoundRect(box, 8f * d, 8f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0x88E8C547.toInt()
        c.drawRoundRect(box, 8f * d, 8f * d, p); p.style = Paint.Style.FILL
        choiceBoxes.clear()
        text.textAlign = Paint.Align.LEFT
        if (t.choosing) {
            text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.2f; text.color = DIM
            c.drawText("COMMAND · YOUR ANSWER", box.left + 12f * d, box.top + 16f * d, text)
            val n = t.scene.choices.size
            val ch = (box.height() - 28f * d - 6f * d * (n - 1)) / n
            t.scene.choices.forEachIndexed { i, choice ->
                val b = RectF(box.left + 10f * d, box.top + 22f * d + i * (ch + 6f * d), box.right - 10f * d, box.top + 22f * d + i * (ch + 6f * d) + ch)
                choiceBoxes += b
                p.color = 0x33E8C547
                c.drawRoundRect(b, 6f * d, 6f * d, p)
                text.typeface = mono; text.textSize = 11f * d; text.letterSpacing = 0.02f; text.color = AMBER
                wrap(c, "\u201C${choice.line.subtitle}\u201D", b.left + 10f * d, b.top + 17f * d, b.width() - 20f * d, 13f * d, b.bottom - 4f * d)
            }
            return
        }
        val l = t.line ?: return
        val name = if (l.who == "command") "COMMAND" else l.who.uppercase()
        text.typeface = mono; text.textSize = 11f * d; text.letterSpacing = 0.2f
        text.color = if (l.who == "command") LIVE else AMBER
        c.drawText(name, box.left + 12f * d, box.top + 20f * d, text)
        text.typeface = monoPlain; text.textSize = 12f * d; text.letterSpacing = 0f; text.color = TEXT
        wrap(c, l.subtitle, box.left + 12f * d, box.top + 40f * d, box.width() - 24f * d, 15f * d, box.bottom - 18f * d)
        text.textAlign = Paint.Align.RIGHT
        text.typeface = monoPlain; text.textSize = 8.5f * d; text.letterSpacing = 0.2f; text.color = DIM
        c.drawText("TAP TO GO ON", box.right - 12f * d, box.bottom - 8f * d, text)
    }

    private fun wrap(c: Canvas, s: String, x: Float, y0: Float, maxW: Float, lh: Float, bottom: Float): Float {
        var y = y0
        var line = ""
        for (word in s.split(' ')) {
            val t = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(t) > maxW && line.isNotEmpty()) {
                if (y > bottom) return y
                c.drawText(line, x, y, text); y += lh; line = word
            } else line = t
        }
        if (line.isNotEmpty() && y <= bottom) { c.drawText(line, x, y, text); y += lh }
        return y
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        p.color = if (main) AMBER else 0x22E8C547
        c.drawRoundRect(box, 6f * d, 6f * d, p)
        text.typeface = mono; text.textAlign = Paint.Align.CENTER; text.textSize = 12f * d; text.letterSpacing = 0.12f
        text.color = if (main) BG else AMBER
        c.drawFitted(label, box.centerX(), box.centerY() + 4f * d, box.width() - 10f * d, text)
    }

    companion object {
        private const val BG = 0xFF0A0C0A.toInt()
        private const val PANEL = 0xFF16140F.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val LIVE = 0xFF8FD18F.toInt()
    }
}
