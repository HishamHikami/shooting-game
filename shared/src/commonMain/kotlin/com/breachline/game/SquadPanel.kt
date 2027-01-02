package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Recruit
import com.breachline.game.core.FireTeam
import com.breachline.game.core.Roster
import com.breachline.game.core.Level
import com.breachline.game.core.SquadAdvice
import com.breachline.game.core.Tongues
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.min

/**
 * The squad screen: the ten soldiers of the roster as cards, and who's coming on the next operation.
 * Tap a soldier to see them and to bring or leave them (three at most). The fallen stay on the wall,
 * greyed out, stamped KIA. DONE goes back to where it was opened from. Opened for a mission, it
 * suggests who to take there and why ([SquadAdvice]).
 */
class SquadPanel(
    private val settings: Settings,
    private val density: Float,
    private val onClick: (com.breachline.game.core.SoundId) -> Unit,
) {
    private var time = 0f
    /** The soldier shown on the right. */
    private var focus = Roster.ALL.first().id
    private var notice = ""
    private var noticeAt = -99f

    private val cards = Roster.ALL.map { it to RectF() }
    private val doneBox = RectF()
    /** Where the finishing button is (for the tests). */
    internal val doneButton get() = doneBox
    /** SPLIT FOR ME / ONE TEAM, above DONE. */
    private val splitBox = RectF()
    /** The team badge in the corner of each picked card (tap: the next team). */
    private val badges = Roster.ALL.map { it to RectF() }
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** What the finishing button says: DONE, or NEXT: LOADOUT when starting a new career. */
    var doneLabel = "DONE"

    /** The operation they're being picked for (its advice), if known. */
    private var mission: Level? = null

    fun open(mission: Level? = null) {
        this.mission = mission?.takeIf { it.number > 0 }
        time = 0f
        tips = this.mission?.let { m -> SquadAdvice.tips(m, Roster.ALL.filter { alive(it) }) }.orEmpty()
        notice = ""
        focus = settings.squadPick.firstOrNull { it !in settings.fallen } ?: Roster.ALL.first().id
        // Opened for a mission: show the first one suggested, and why.
        tips.firstOrNull()?.let { focus = it.recruit.id }
    }

    fun update(dt: Float) { time += dt }

    private fun alive(r: Recruit) = r.id !in settings.fallen
    private fun picked(r: Recruit) = r.id in settings.squadPick && alive(r)

    /** True when DONE is tapped. */
    fun onTouch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return false
        if (doneBox.contains(e.x, e.y)) { onClick(com.breachline.game.core.SoundId.UI_CONFIRM); return true }
        if (splitBox.contains(e.x, e.y)) {
            val squad = settings.squad()
            if (squad.any { settings.teamOf(it.id) != FireTeam.ALPHA }) squad.forEach { settings.teamPlan.remove(it.id) }
            else settings.teamPlan.putAll(FireTeam.suggest(squad))
            onClick(com.breachline.game.core.SoundId.UI_CONFIRM)
            settings.save()
            return false
        }
        badges.firstOrNull { (r, b) -> picked(r) && b.contains(e.x, e.y) }?.let { (r, _) ->
            settings.teamPlan[r.id] = settings.teamOf(r.id).next
            onClick(com.breachline.game.core.SoundId.UI_CONFIRM)
            settings.save()
            return false
        }
        val (r, _) = cards.firstOrNull { it.second.contains(e.x, e.y) } ?: return false
        focus = r.id
        if (!alive(r)) {
            say("${r.callsign} IS GONE · ONLY A CAMPAIGN RESET BRINGS THEM BACK")
            onClick(com.breachline.game.core.SoundId.UI_BACK)
            return false
        }
        if (picked(r)) {
            settings.squadPick.remove(r.id)
            onClick(com.breachline.game.core.SoundId.UI_BACK)
        } else if (settings.squad().size >= Roster.SQUAD_SIZE) {
            say("SQUAD FULL · TAP ONE OF YOUR THREE TO LEAVE THEM BEHIND")
            onClick(com.breachline.game.core.SoundId.UI_BACK)
            return false
        } else {
            settings.squadPick.removeAll { it in settings.fallen }
            settings.squadPick.add(r.id)
            onClick(com.breachline.game.core.SoundId.UI_CONFIRM)
        }
        settings.save()
        return false
    }

    private fun say(s: String) { notice = s; noticeAt = time }

    /** Who's suggested for [mission] (worked out as it's drawn). */
    private var tips: List<SquadAdvice.Tip> = emptyList()
    /** The callsigns suggested, for the tests. */
    internal val suggested get() = tips.map { it.recruit.callsign }

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        val d = density
        c.drawColor(BG)
        val pad = 14f * d
        val squad = settings.squad()
        val left = Roster.ALL.count { alive(it) }
        val standing = Roster.ALL.filter { alive(it) }
        tips = mission?.let { SquadAdvice.tips(it, standing) }.orEmpty()

        // Heading.
        var y = safe.top + 24f * d
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f; text.color = DIM
        c.drawText("THE ROSTER · $left OF ${Roster.ALL.size} STANDING", safe.left + pad, y, text)
        mission?.let { m ->
            // Who's suggested for this one (and, if it applies, that nobody speaks the guards' language).
            val who = if (tips.isEmpty()) "" else "★ FOR ${m.operation}: " + tips.joinToString(" · ") { it.recruit.callsign }
            val gap = SquadAdvice.gap(m, standing)?.uppercase()
            val used = text.measureText("THE ROSTER · $left OF ${Roster.ALL.size} STANDING")
            text.textAlign = Paint.Align.RIGHT; text.color = LIVE; text.letterSpacing = 0.06f
            val room = (safe.width() - pad * 2) * 0.68f - 12f * d - used - 24f * d
            c.drawFitted(listOfNotNull(who.ifEmpty { null }, gap).joinToString(" · "), safe.left + pad + (safe.width() - pad * 2) * 0.68f - 12f * d, y, room, text)
            text.textAlign = Paint.Align.LEFT; text.letterSpacing = 0.2f
        }
        y += 24f * d
        text.typeface = mono; text.textSize = 20f * d; text.letterSpacing = 0.08f; text.color = AMBER
        c.drawText("PICK YOUR SQUAD", safe.left + pad, y, text)
        text.textAlign = Paint.Align.RIGHT
        text.typeface = monoPlain; text.textSize = 11f * d; text.letterSpacing = 0.06f
        text.color = if (squad.size == Roster.SQUAD_SIZE) LIVE else DANGER
        val teams = squad.groupBy { settings.teamOf(it.id) }
        val plan = if (teams.keys.any { it != FireTeam.ALPHA }) " · " + FireTeam.values().filter { it in teams }.joinToString(" ") { "${it.letter}${teams[it]!!.size}" } else ""
        val status = when {
            left == 0 -> "NO ONE LEFT · YOU GO IN ALONE"
            left < Roster.SQUAD_SIZE && squad.size == left -> "ONLY $left LEFT · THEY ALL COME$plan"
            else -> "${squad.size} / ${Roster.SQUAD_SIZE} PICKED$plan"
        }
        val split = safe.left + (safe.width() - pad * 2) * 0.68f + pad
        c.drawText(status, split - 12f * d, y, text)
        y += 12f * d

        // The cards: half the roster across, two rows.
        val across = (Roster.ALL.size + 1) / 2
        val gridTop = y
        val gridBottom = safe.bottom - pad
        val gap = 8f * d
        val cw = (split - 12f * d - safe.left - pad - gap * (across - 1)) / across
        val ch = (gridBottom - gridTop - gap) / 2f
        cards.forEachIndexed { i, (r, box) ->
            val x0 = safe.left + pad + (i % across) * (cw + gap)
            val y0 = gridTop + (i / across) * (ch + gap)
            box.set(x0, y0, x0 + cw, y0 + ch)
            card(c, r, box)
        }

        // The soldier in focus, big, with who they are.
        val r = Roster.byId(focus) ?: Roster.ALL.first()
        val px = split + 6f * d
        val pw = safe.right - pad - px
        val panel = RectF(px, safe.top + pad, safe.right - pad, gridBottom)
        p.color = PANEL
        c.drawRoundRect(panel, 10f * d, 10f * d, p)
        val doneH = 44f * d
        doneBox.set(panel.left + 10f * d, panel.bottom - 10f * d - doneH, panel.right - 10f * d, panel.bottom - 10f * d)
        val tip = tips.firstOrNull { it.recruit.id == r.id }
        val fig = RectF(panel.left + 10f * d, panel.top + 8f * d, panel.right - 10f * d, panel.top + panel.height() * (if (tip != null) 0.3f else 0.42f))
        Soldiers.draw(c, r.look, r.role, fig, time, r.id, kia = !alive(r))
        if (!alive(r)) stamp(c, fig.centerX(), fig.centerY(), 16f * d)
        var ty = fig.bottom + 22f * d
        text.textAlign = Paint.Align.LEFT
        text.typeface = mono; text.textSize = 17f * d; text.letterSpacing = 0.1f; text.color = if (alive(r)) AMBER else DIM
        c.drawFitted(r.callsign, px + 12f * d, ty, pw - 24f * d, text)
        ty += 16f * d
        text.typeface = monoPlain; text.textSize = 10f * d; text.letterSpacing = 0.04f; text.color = TEXT
        c.drawFitted("${r.name} · ${r.country}".uppercase(), px + 12f * d, ty, pw - 24f * d, text)
        ty += 18f * d
        text.typeface = mono; text.textSize = 10.5f * d; text.letterSpacing = 0.12f; text.color = LIVE
        c.drawFitted(r.role.label, px + 12f * d, ty, pw - 24f * d, text)
        ty += 14f * d
        if (tip != null) {
            // Why they're suggested for this operation, first.
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0f; text.color = LIVE
            ty = wrap(c, "★ ${tip.why}", px + 12f * d, ty, pw - 24f * d, 12.5f * d, doneBox.top - 50f * d) + 4f * d
        }
        text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0f; text.color = DIM
        ty = wrap(c, r.role.job, px + 12f * d, ty, pw - 24f * d, 12.5f * d, doneBox.top - 50f * d) + 4f * d
        val langs = Tongues.SQUAD[r.callsign].orEmpty()
        if (langs.isNotEmpty()) {
            text.typeface = mono; text.color = DIM
            ty = wrap(c, "SPEAKS " + (listOf("English") + langs.map { it.label }).joinToString(", ").uppercase(), px + 12f * d, ty, pw - 24f * d, 12.5f * d, doneBox.top - 50f * d) + 2f * d
            text.typeface = monoPlain
        }
        text.color = TEXT
        val fell = settings.fallen[r.id]
        val about = if (fell != null) "Killed in action, Operation ${Campaign.level(fell).operation}. ${r.bio}" else r.bio
        wrap(c, about, px + 12f * d, ty, pw - 24f * d, 12.5f * d, doneBox.top - 48f * d)
        splitBox.set(doneBox.left, doneBox.top - 8f * d - 34f * d, doneBox.right, doneBox.top - 8f * d)
        val isSplit = squad.any { settings.teamOf(it.id) != FireTeam.ALPHA }
        if (squad.size >= 2) button(c, splitBox, if (isSplit) "ONE TEAM" else "SPLIT FOR ME", false) else splitBox.setEmpty()
        button(c, doneBox, doneLabel, true)

        // A notice along the bottom for a moment.
        if (time - noticeAt < 2.4f && notice.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono; text.textSize = 11f * d; text.letterSpacing = 0.06f
            val nw = min(split - safe.left - pad * 2, text.measureText(notice) + 28f * d)
            val cx = (safe.left + split) / 2f
            val nb = RectF(cx - nw / 2f, gridBottom - 34f * d, cx + nw / 2f, gridBottom - 6f * d)
            p.color = 0xF0140C04.toInt(); c.drawRoundRect(nb, 6f * d, 6f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = DANGER
            c.drawRoundRect(nb, 6f * d, 6f * d, p); p.style = Paint.Style.FILL
            text.color = TEXT
            c.drawFitted(notice, cx, nb.centerY() + 4f * d, nw - 16f * d, text)
        }
        p.alpha = 255
    }

    private fun card(c: Canvas, r: Recruit, box: RectF) {
        val d = density
        val live = alive(r)
        val on = picked(r)
        val focused = r.id == focus
        p.color = if (on) 0xFF2B2513.toInt() else PANEL
        c.drawRoundRect(box, 8f * d, 8f * d, p)
        if (on || focused) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = (if (on) 2.5f else 1.5f) * d
            p.color = if (on) AMBER else 0x66E8C547
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            p.style = Paint.Style.FILL
        }
        val fig = RectF(box.left + 6f * d, box.top + 6f * d, box.right - 6f * d, box.bottom - 30f * d)
        Soldiers.draw(c, r.look, r.role, fig, time, r.id, kia = !live)
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = 11f * d; text.letterSpacing = 0.1f
        text.color = if (live) TEXT else DIM
        c.drawFitted(r.callsign, box.centerX(), box.bottom - 17f * d, box.width() - 8f * d, text)
        text.typeface = monoPlain; text.textSize = 8.5f * d; text.letterSpacing = 0.08f
        text.color = if (live) LIVE else DIM
        c.drawFitted(if (live) r.role.label else "FELL · OP ${Campaign.level(settings.fallen[r.id] ?: 1).operation}",
            box.centerX(), box.bottom - 6f * d, box.width() - 8f * d, text)
        if (!live) stamp(c, box.centerX(), fig.centerY(), 12f * d)
        if (live && tips.any { it.recruit.id == r.id }) {
            text.typeface = mono; text.textSize = 8f * d; text.letterSpacing = 0.1f; text.color = LIVE
            c.drawFitted("★ SUGGESTED", box.centerX(), box.bottom - 28f * d, box.width() - 8f * d, text)
        }
        if (on) {
            // Their place in the squad, in the corner.
            val n = settings.squad().indexOfFirst { it.id == r.id } + 1
            p.color = AMBER
            c.drawCircle(box.right - 13f * d, box.top + 13f * d, 9f * d, p)
            text.typeface = mono; text.textSize = 10.5f * d; text.letterSpacing = 0f; text.color = BG
            c.drawText("$n", box.right - 13f * d, box.top + 17f * d, text)
            // Their fire team, top left: tap for the next. ALPHA's with you.
            val t = settings.teamOf(r.id)
            val bg = badges.first { it.first.id == r.id }.second
            bg.set(box.left + 4f * d, box.top + 4f * d, box.left + 4f * d + 26f * d, box.top + 4f * d + 22f * d)
            p.color = t.color.toInt()
            c.drawRoundRect(bg, 5f * d, 5f * d, p)
            text.typeface = mono; text.textSize = 11f * d; text.color = BG
            c.drawText(t.letter.toString(), bg.centerX(), bg.centerY() + 4f * d, text)
        } else badges.first { it.first.id == r.id }.second.setEmpty()
    }

    /** A red KIA stamp, tilted. */
    private fun stamp(c: Canvas, x: Float, y: Float, size: Float) {
        val d = density
        c.save()
        c.translate(x, y)
        c.rotate(-12f)
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = size; text.letterSpacing = 0.2f; text.color = DANGER
        val tw = text.measureText("KIA") + 14f * d
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = DANGER
        c.drawRect(-tw / 2f, -size * 0.85f, tw / 2f, size * 0.45f, p)
        p.style = Paint.Style.FILL
        c.drawText("KIA", 0f, size * 0.25f, text)
        c.restore()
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
        text.typeface = mono; text.textAlign = Paint.Align.CENTER; text.textSize = 14f * d; text.letterSpacing = 0.12f
        text.color = if (main) BG else AMBER
        c.drawText(label, box.centerX(), box.centerY() + 5f * d, text)
    }

    companion object {
        private const val BG = 0xFF0A0C0A.toInt()
        private const val PANEL = 0xFF16140F.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val LIVE = 0xFF8FD18F.toInt()
        private const val DANGER = 0xFFFF6A5A.toInt()
    }
}
