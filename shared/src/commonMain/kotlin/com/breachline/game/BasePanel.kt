package com.breachline.game

import com.breachline.game.core.BaseDay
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

    private val tiles = Place.entries.map { it to RectF() }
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
            talk = null
            settings.save()
        }
    }

    /** Goes to [place] (for the screen and the screenshots): people move, and anything said there plays. */
    fun goTo(place: Place) {
        val d = day ?: return
        if (place == here || !place.openAt(d.time)) return
        talk = null
        d.seeker = Scenes.seeker(settings.base, settings.bonds, settings.outcomes, standing())
        d.move(place)
        here = place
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
        val t = talk ?: return
        if (t.choosing) return
        lineLeft -= dt
        if (lineLeft <= 0f) advance()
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
        tiles.firstOrNull { it.second.contains(x, y) }?.let { (pl, _) ->
            val d = day ?: return true
            if (pl.openAt(d.time)) { onClick(SoundId.UI_CLICK); goTo(pl) } else onClick(SoundId.UI_BACK)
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

        // The map, on the left: the base above, the town below.
        val mapW = (safe.width() - pad * 2) * 0.42f
        val mapTop = y + 12f * d
        val mapBottom = safe.bottom - pad
        val base = Place.entries.filter { !it.town }
        val town = Place.entries.filter { it.town }
        val cols = 3
        val gap = 6f * d
        val tw = (mapW - gap * (cols - 1)) / cols
        val rowsBase = (base.size + cols - 1) / cols
        val label = 16f * d
        val th = (mapBottom - mapTop - label - gap * (rowsBase)) / (rowsBase + 1)
        tiles.forEach { (pl, box) ->
            val list = if (pl.town) town else base
            val i = list.indexOf(pl)
            val x0 = safe.left + pad + (i % cols) * (tw + gap)
            val y0 = if (pl.town) mapBottom - th else mapTop + (i / cols) * (th + gap)
            box.set(x0, y0, x0 + tw, y0 + th)
            tile(c, pl, box, dy)
        }
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.3f; text.color = DIM
        c.drawText("TOWN", safe.left + pad, mapBottom - th - 5f * d, text)

        // Where you are, on the right.
        val px = safe.left + pad + mapW + 14f * d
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

    private fun tile(c: Canvas, pl: Place, box: RectF, dy: BaseDay) {
        val d = density
        val open = pl.openAt(dy.time)
        p.color = if (pl == here) 0xFF2B2513.toInt() else if (open) PANEL else 0xFF0F100E.toInt()
        c.drawRoundRect(box, 7f * d, 7f * d, p)
        if (pl == here) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = AMBER
            c.drawRoundRect(box, 7f * d, 7f * d, p); p.style = Paint.Style.FILL
        }
        text.textAlign = Paint.Align.LEFT
        text.typeface = mono; text.textSize = 9.5f * d; text.letterSpacing = 0.08f
        text.color = if (!open) 0xFF4A4436.toInt() else if (pl == here) AMBER else TEXT
        c.drawFitted(pl.label, box.left + 7f * d, box.top + 14f * d, box.width() - 14f * d, text)
        if (!open) {
            text.typeface = monoPlain; text.textSize = 8f * d; text.color = 0xFF4A4436.toInt()
            c.drawText("CLOSED", box.left + 7f * d, box.bottom - 7f * d, text)
            return
        }
        // A dot for each person there.
        val who = dy.at(pl)
        var x = box.left + 10f * d
        for (wh in who) {
            val r = Roster.ALL.first { it.callsign.lowercase() == wh }
            p.color = r.look.uniform
            c.drawCircle(x, box.bottom - 10f * d, 4.5f * d, p)
            if (wh == dy.seeker) { p.color = LIVE; c.drawCircle(x, box.bottom - 17f * d, 2f * d, p) }
            x += 11f * d
            if (x > box.right - 6f * d) break
        }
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
