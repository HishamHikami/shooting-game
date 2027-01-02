package com.breachline.game

import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.BitmapShader
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RadialGradient
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Shader
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.MotionEvent
import com.breachline.game.core.Campaign
import com.breachline.game.core.Roster
import com.breachline.game.core.Loadout
import com.breachline.game.core.Save
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The home screen, styled like an old arcade/console game: amber phosphor text on a dark CRT with
 * scanlines, a double-ruled frame, numbered orders and a blinking cursor. Pages: the main menu,
 * mission select, service record, field manual and options.
 */
class Menu(
    private val baseDensity: Float,
    private val settings: Settings,
    private val renderer: Renderer,
    private val onContinue: () -> Unit,
    private val onPlay: () -> Unit,
    private val onLoadout: () -> Unit,
    private val onSquad: () -> Unit,
    /** Into the Base: where the squad lives, and where operations start. */
    private val onBase: () -> Unit = {},
    /** A career that hasn't won its first operation yet: pick the squad, the loadout, and deploy. */
    private val onCampaign: () -> Unit = {},
    /** Back to the master save, to play another career. */
    private val onSaves: () -> Unit = {},
    private val onOptionsChanged: () -> Unit,
    private val onClick: (SoundId) -> Unit,
) {
    enum class Page(val title: String) {
        MAIN("MAIN MENU"), MISSIONS("SELECT MISSION"), SIDE("SIDE MISSIONS"), RECORD("SERVICE RECORD"), MANUAL("FIELD MANUAL"), OPTIONS("OPTIONS")
    }

    var page = Page.MAIN
        private set
    private var density = baseDensity
    private var time = 0f
    /** The row last tapped, drawn highlighted. */
    private var cursor = 0
    private var confirmReset = false

    /**
     * A menu order. With a [stamp] (SOON, LOCKED) it's shown but not available yet: greyed out with the
     * stamp across it, and tapping it only says why.
     */
    private class Row(val label: String, val sub: String?, val enabled: Boolean, val stamp: String? = null, val action: () -> Unit) {
        val soon get() = stamp != null
    }

    /** How a side mission is earned, in a few words: what has to become of the HVT, in which mission. */
    private fun sideHow(lv: com.breachline.game.core.Level): String =
        // Ways that share a deed are said once: "TAKE THE COMMANDER ALIVE IN OP A OR B".
        (listOf(lv.sideOf to lv.trigger) + lv.alsoEarnedBy).filter { it.first > 0 }.groupBy { (n, st) ->
            val who = Campaign.level(n).hvtName.uppercase()
            when (st) {
                com.breachline.game.core.HvtState.KILLED -> "KILL $who"
                com.breachline.game.core.HvtState.ESCAPED -> "LET $who GET AWAY"
                com.breachline.game.core.HvtState.CAPTURED -> "TAKE $who ALIVE"
                else -> "END"
            }
        }.entries.joinToString(" · OR ") { (deed, ways) ->
            "$deed IN OP " + ways.joinToString(" OR ") { Campaign.level(it.first).operation }
        }.ifEmpty { "END A MISSION A CERTAIN WAY" }

    /** A short notice under the frame (e.g. "coming soon"), and when it was shown. */
    private var notice = ""
    private var noticeAt = -99f
    private class Hit(val box: RectF, val action: () -> Unit)
    private val hits = ArrayList<Hit>()

    private var backdrop: World? = null
    private val full = RectF()

    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var scan: Paint? = null
    private var vignette: Paint? = null
    private var shaderH = 0f

    /** Is [lv] open to play? If not, says how many career points it takes. */
    private fun open(lv: com.breachline.game.core.Level): Boolean {
        if (Campaign.inTheWorks(lv)) {
            notice = "OP ${lv.operation} IS BEING IMPROVED. ONLY OP ${Campaign.level(1).operation} IS OPEN FOR NOW."
            noticeAt = time
            return false
        }
        if (lv.side) {
            if (Campaign.sideMissionsVisible(settings.completed) && Campaign.sideOpen(lv, settings.earnedSide)) return true
            notice = "THAT SIDE MISSION ISN'T OPEN TO YOU YET."
            noticeAt = time
            return false
        }
        if (Campaign.unlocked(lv, settings.career)) return true
        notice = "OP ${lv.operation} OPENS AT %,d CAREER PTS. YOU HAVE %,d.".format(lv.unlockScore, settings.career)
        noticeAt = time
        return false
    }

    /**
     * The operation to go on to when there's no mission in progress: the first main mission not yet
     * won, then any side mission earned and not yet won.
     */
    /** The VOICES option: 0 real recorded voices, 1 babble, 2 off. */
    private fun voiceMode() = if (!settings.voices) 2 else if (settings.realVoices) 0 else 1

    private fun nextOp(): com.breachline.game.core.Level? =
        Campaign.levels.firstOrNull { it.number !in settings.completed }
            ?: Campaign.sideMissions.firstOrNull { it.number !in settings.completed && Campaign.sideOpen(it, settings.earnedSide) }

    /** Back out of a page; false if already on the main menu. */
    fun back(): Boolean {
        if (page == Page.MAIN) return false
        page = Page.MAIN
        cursor = 0
        confirmReset = false
        return true
    }

    fun go(pg: Page) {
        page = pg
        cursor = if (pg == Page.MISSIONS) Campaign.levels.indexOfFirst { it.number == settings.level }.coerceAtLeast(0) else -1
        confirmReset = false
    }

    // ---------------------------------------------------------------- pages

    private fun rows(): List<Row> = when (page) {
        Page.MAIN -> {
            val save = Save.decode(settings.checkpoint)
            val lv = Campaign.level(settings.level)
            val lo = Loadout.decode(settings.loadout)
            // What you can use now first (the main order at the top); the locked and coming-soon ones
            // after them, still listed so you know they're there.
            (listOf(
                // CONTINUE: back to the checkpoint of a mission in progress; with none, on to the next
                // operation not yet done.
                nextOp().let { next ->
                    when {
                        save != null -> Row("CONTINUE", "OP ${Campaign.level(save.level).operation} · ${save.name}", true) {
                            if (open(Campaign.level(save.level))) onContinue()
                        }
                        // The Base is locked until the first operation's won: straight into it.
                        next != null && !Campaign.baseOpen(settings.completed) -> Row("DEPLOY", "OP ${next.operation} · PICK THE SQUAD, THEN THE LOADOUT", true) {
                            onCampaign()
                        }
                        // Nothing in progress: the next operation starts from the Base's ops room.
                        next != null -> Row("CONTINUE", "TO THE BASE · NEXT: OP ${next.operation}", true) {
                            settings.level = next.number
                            settings.save()
                            onBase()
                        }
                        else -> Row("CONTINUE", "EVERY OPERATION COMPLETE", false) {}
                    }
                },
                // The squad lives at the Base; every operation is picked and manned there.
                if (Campaign.baseOpen(settings.completed)) Row("THE BASE", "THE SQUAD · OPERATIONS START HERE", true) { onBase() }
                else Row("THE BASE", "OPENS ONCE YOU'VE WON OP ${Campaign.level(Campaign.BASE_AFTER).operation}", true, stamp = "LOCKED") {
                    notice = "THE BASE OPENS ONCE YOU'VE WON OP ${Campaign.level(Campaign.BASE_AFTER).operation}."
                    noticeAt = time
                },
                // Online 1 vs 1 isn't built yet: the order is on the list so players know it's coming.
                Row("PLAY ONLINE", "1 VS 1 · SQUAD AGAINST SQUAD", true, stamp = "SOON") {
                    notice = "ONLINE 1 VS 1 IS COMING SOON. STAND BY, SOLDIER."
                    noticeAt = time
                },
                Row("SELECT MISSION", "${settings.completed.count { n -> Campaign.levels.any { it.number == n } }} OF ${Campaign.levels.size} COMPLETE", true) { go(Page.MISSIONS) },
            ) + listOf(
                // Always on the list, so you know they're there: locked, and how they open, until then.
                if (Campaign.OPEN_CHAPTERS < Campaign.SIDE_AFTER && !Campaign.ALL_OPEN)
                    Row("SIDE MISSIONS", "BEING IMPROVED · BACK SOON", true, stamp = "IN THE WORKS") {
                        notice = "SIDE MISSIONS ARE BEING IMPROVED. ONLY OP ${Campaign.level(1).operation} IS OPEN FOR NOW."
                        noticeAt = time
                    }
                else if (Campaign.sideMissionsVisible(settings.completed))
                    Row("SIDE MISSIONS", "${Campaign.sideMissions.count { Campaign.sideOpen(it, settings.earnedSide) }} OPEN · EARNED BY HOW THINGS WENT", true) { go(Page.SIDE) }
                else Row("SIDE MISSIONS", "AFTER OP ${Campaign.level(Campaign.SIDE_AFTER).operation} · EARNED BY HOW YOUR OPERATIONS END", true, stamp = "LOCKED") {
                    notice = "SIDE MISSIONS OPEN ONCE YOU'VE WON OP ${Campaign.level(Campaign.SIDE_AFTER).operation}. WHICH ONES DEPENDS ON WHAT BECOMES OF YOUR TARGETS."
                    noticeAt = time
                },
            ) + listOf(
                Row("LOADOUT", "${lo.primary.weapon.name} · ${lo.secondary.weapon.name}", true) { onLoadout() },
                Row("SERVICE RECORD", "${settings.missionsWon} WON · ${settings.kills} KILLS", true) { go(Page.RECORD) },
                Row("FIELD MANUAL", "HOW TO PLAY · CONTROLS · THE SQUAD", true) { go(Page.MANUAL) },
                Row("OPTIONS", "SOUND · AIM · TIPS AND HINTS", true) { go(Page.OPTIONS) },
                Row("CAREERS", "CAREER ${settings.slot} OF ${Settings.SLOTS} · SWITCH OR START ANOTHER", true) { onSaves() },
            )).let { all -> listOf(all.first()) + all.drop(1).sortedBy { it.soon } }
        }
        Page.MISSIONS -> Campaign.levels.map { lv ->
            val done = lv.number in settings.completed
            val st = settings.stars[lv.number] ?: 0
            val best = settings.bestScore[lv.number]?.let { " · BEST %,d".format(it) } ?: ""
            if (Campaign.inTheWorks(lv)) {
                Row("OP ${lv.operation}", "BEING IMPROVED · BACK SOON", true, stamp = "IN THE WORKS") { open(lv) }
            } else if (!Campaign.unlocked(lv, settings.career)) {
                Row("OP ${lv.operation}", "NEEDS %,d CAREER PTS · YOU HAVE %,d".format(lv.unlockScore, settings.career), true, stamp = "LOCKED") { open(lv) }
            } else Row("OP ${lv.operation}" + if (done) " ✓" else "",
                (if (done) "★".repeat(st) + "☆".repeat(3 - st) + " · " else "") + lv.location.uppercase() + best, true) {
                settings.level = lv.number
                settings.save()
            }
        }
        // Side missions: only the ones earned show what they are; the rest stay classified.
        Page.SIDE -> Campaign.sideMissions.map { lv ->
            val done = lv.number in settings.completed
            val st = settings.stars[lv.number] ?: 0
            if (!Campaign.sideOpen(lv, settings.earnedSide)) {
                Row("OP ??????", sideHow(lv), true, stamp = "CLASSIFIED") {
                    notice = "THIS ONE OPENS IF YOU ${sideHow(lv)}, AND WIN."
                    noticeAt = time
                }
            } else Row("OP ${lv.operation}" + if (done) " ✓" else "",
                (if (done) "★".repeat(st) + "☆".repeat(3 - st) + " · " else "") + lv.location.uppercase(), true) {
                settings.level = lv.number
                settings.save()
            }
        }
        Page.OPTIONS -> listOf(
            Row("SOUND EFFECTS", if (settings.sound) "[ON]  off" else " on  [OFF]", true) { settings.sound = !settings.sound; settings.save(); onOptionsChanged() },
            Row("VOICES", listOf("REAL", "BABBLE", "OFF").mapIndexed { i, n -> if (i == voiceMode()) "[$n]" else n.lowercase() }.joinToString("  "), true) {
                when (voiceMode()) {
                    0 -> settings.realVoices = false
                    1 -> settings.voices = false
                    else -> { settings.voices = true; settings.realVoices = true }
                }
                settings.save(); onOptionsChanged()
            },
            Row("VIBRATION", if (settings.vibration) "[ON]  off" else " on  [OFF]", true) { settings.vibration = !settings.vibration; settings.save(); onOptionsChanged() },
            Row("FIRE", if (settings.releaseToFire) "[LIFT THUMB]  push out" else " lift thumb  [PUSH OUT]", true) {
                settings.releaseToFire = !settings.releaseToFire; settings.save(); onOptionsChanged()
            },
            Row("AIM SPEED", AIM_SPEEDS.joinToString("  ") { (n, v) -> if (v == settings.aimSensitivity) "[$n]" else n.lowercase() }, true) {
                val i = AIM_SPEEDS.indexOfFirst { it.second == settings.aimSensitivity }
                settings.aimSensitivity = AIM_SPEEDS[(i + 1) % AIM_SPEEDS.size].second; settings.save(); onOptionsChanged()
            },
            Row("AIM ASSIST", listOf("OFF", "LOW", "HIGH").mapIndexed { i, n -> if (i == settings.aimAssist) "[$n]" else n.lowercase() }.joinToString("  "), true) {
                settings.aimAssist = (settings.aimAssist + 1) % 3; settings.save(); onOptionsChanged()
            },
            Row("VIEW", listOf("CLOSE", "NORMAL", "WIDE").mapIndexed { i, n -> if (i == settings.viewZoom) "[$n]" else n.lowercase() }.joinToString("  "), true) {
                settings.viewZoom = (settings.viewZoom + 1) % 3; settings.save(); onOptionsChanged()
            },
            Row("TUTORIAL TIPS", if (settings.tips) "[ON]  off" else " on  [OFF]", true) {
                // Turning them back on shows every tip again.
                settings.tips = !settings.tips
                if (settings.tips) settings.seenTips.clear()
                settings.save(); onOptionsChanged()
            },
            Row("SQUAD HINTS", if (settings.hints) "[ON]  off" else " on  [OFF]", true) {
                settings.hints = !settings.hints; settings.save(); onOptionsChanged()
            },
            Row(if (confirmReset) "TAP AGAIN TO ERASE ALL" else "RESET CAMPAIGN", if (confirmReset) "EVERY MISSION, THE RECORD · THE FALLEN RETURN" else "START OVER · BRINGS BACK THE FALLEN", true) {
                if (confirmReset) { settings.resetProgress(); confirmReset = false } else confirmReset = true
            },
            Row("◀ BACK", null, true) { back() },
        )
        Page.RECORD, Page.MANUAL -> listOf(Row("◀ BACK", null, true) { back() })
    }

    // ---------------------------------------------------------------- drawing

    private val amber = 0xFFFFB347.toInt()
    private val cream = 0xFFF4E6C4.toInt()
    private val dim = 0xFF8A6A3A.toInt()
    private val red = 0xFFE8473B.toInt()

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF, dt: Float) {
        time += dt
        // Landscape: about 720 x 360 dp of room; a smaller screen shrinks everything to fit.
        density = baseDensity * min(1f, min(safe.width() / (720f * baseDensity), safe.height() / (350f * baseDensity)))
        val d = density
        hits.clear()
        full.set(0f, 0f, w, h)
        val lv = Campaign.level(settings.level)
        if (backdrop?.level !== lv) backdrop = World(lv, seed = 1)
        renderer.drawBackdrop(c, backdrop!!, full, time)
        // A warm, dark CRT.
        c.drawColor(0xE60A0704.toInt())
        prepareShaders(w, h)

        // Two sides: the box art on the left (the title, or on the mission pages the chosen mission's
        // briefing), the framed orders on the right.
        val split = safe.left + safe.width() * 0.37f
        val lx = (safe.left + split) / 2f
        val missionPage = page == Page.MISSIONS || page == Page.SIDE
        val big = page == Page.MAIN
        var y = safe.top + (if (big) 0.17f else 0.1f) * safe.height()
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0.3f
        text.textSize = 9.5f * d
        text.color = dim
        c.drawFitted("★ ★ ★   TACTICAL OPERATIONS   ★ ★ ★", lx, y, split - safe.left - 24f * d, text)
        y += (if (big) 52f else 34f) * d
        text.letterSpacing = 0.12f
        text.textSize = (if (big) 48f else 30f) * d
        for (word in listOf("SIEGE", "LINE")) {
            text.color = red
            c.drawText(word, lx + 3f * d, y + 3f * d, text)
            text.color = amber
            c.drawText(word, lx, y, text)
            y += (if (big) 50f else 32f) * d
        }
        // A thin rule with the year, like an old box (the big title only).
        if (big) {
            val ruleW = (split - safe.left) * 0.42f
            p.color = dim
            c.drawRect(lx - ruleW, y - 26f * d, lx - 40f * d, y - 25f * d, p)
            c.drawRect(lx + 40f * d, y - 26f * d, lx + ruleW, y - 25f * d, p)
            text.textSize = 10f * d
            text.letterSpacing = 0.2f
            text.color = dim
            c.drawText("MCMLXXXIX", lx, y - 22f * d, text)
        } else y -= 10f * d

        if (missionPage) {
            // The chosen mission, told on the left while the list is on the right.
            val ml = Campaign.level(settings.level)
            text.textAlign = Paint.Align.LEFT
            text.letterSpacing = 0.12f
            text.textSize = 13f * d
            text.color = amber
            val bx = safe.left + 18f * d
            val bw = split - bx - 10f * d
            var by = y + 4f * d
            c.drawFitted("OP ${ml.operation}", bx, by, bw, text)
            by += 16f * d
            text.typeface = monoPlain
            text.textSize = 9.5f * d
            text.letterSpacing = 0f
            text.color = dim
            c.drawFitted(ml.location.uppercase(), bx, by, bw, text)
            by += 16f * d
            text.textSize = 10.5f * d
            text.color = cream
            for (l in wrapText(Campaign.briefingText(ml, settings.outcomes), text, bw)) {
                if (by > safe.bottom - 12f * d) break
                c.drawText(l, bx, by, text)
                by += 14.5f * d
            }
            text.typeface = mono
        } else {
            // Medals, and the attract-screen prompt.
            val medals = settings.stars.values.sum()
            text.textAlign = Paint.Align.CENTER
            text.textSize = 10.5f * d
            text.letterSpacing = 0.15f
            text.color = dim
            c.drawText("MEDALS ★ $medals/${Campaign.levels.size * 3}  ·  v0.3", lx, y + 6f * d, text)
            if (sin(time * 4f) > -0.2f) {
                text.color = cream
                text.textSize = 12f * d
                c.drawText("TAP AN ORDER, SOLDIER", lx, y + 30f * d, text)
            }
            drawTicker(c, RectF(safe.left + 14f * d, safe.bottom - 48f * d, split - 6f * d, safe.bottom - 16f * d))
        }

        // The frame on the right.
        val frame = RectF(split + 8f * d, safe.top + 18f * d, safe.right - 14f * d, safe.bottom - 14f * d)
        p.style = Paint.Style.FILL
        p.color = 0xB0000000.toInt()
        c.drawRect(frame, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f * d
        p.color = amber
        c.drawRect(frame, p)
        p.strokeWidth = 1f * d
        p.color = dim
        c.drawRect(frame.left + 5f * d, frame.top + 5f * d, frame.right - 5f * d, frame.bottom - 5f * d, p)
        p.style = Paint.Style.FILL
        // The page name as a tab on the top rule.
        text.textAlign = Paint.Align.CENTER
        text.textSize = 12f * d
        text.letterSpacing = 0.2f
        val label = "[ ${page.title} ]"
        val lw = text.measureText(label) + 16f * d
        p.color = 0xFF0A0704.toInt()
        c.drawRect(frame.centerX() - lw / 2f, frame.top - 8f * d, frame.centerX() + lw / 2f, frame.top + 8f * d, p)
        text.color = amber
        c.drawText(label, frame.centerX(), frame.top + 4.5f * d, text)

        val inner = RectF(frame.left + 12f * d, frame.top + 16f * d, frame.right - 12f * d, frame.bottom - 10f * d)
        when (page) {
            Page.RECORD -> drawRecord(c, inner)
            Page.MANUAL -> drawManual(c, inner)
            Page.MISSIONS, Page.SIDE -> {
                // The list, with BACK and DEPLOY side by side under it.
                val barH = 46f * d
                drawRows(c, RectF(inner.left, inner.top, inner.right, inner.bottom - barH - 10f * d))
                drawMissionBar(c, RectF(inner.left, inner.bottom - barH, inner.right, inner.bottom))
            }
            else -> drawRows(c, inner)
        }

        // A notice (like "coming soon") over the frame's bottom edge for a couple of seconds.
        if (time - noticeAt < 2.6f && notice.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11.5f * d
            text.letterSpacing = 0.06f
            val nw = min(frame.width() - 20f * d, text.measureText(notice) + 28f * d)
            val nb = RectF(frame.centerX() - nw / 2f, frame.bottom - 15f * d, frame.centerX() + nw / 2f, frame.bottom + 15f * d)
            p.color = 0xF0140C04.toInt()
            c.drawRect(nb, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            p.color = red
            c.drawRect(nb, p)
            p.style = Paint.Style.FILL
            text.color = cream
            c.drawFitted(notice, frame.centerX(), nb.centerY() + 4f * d, nw - 16f * d, text)
        }

        c.drawRect(full, vignette!!)
        c.drawRect(full, scan!!)
    }

    /** The orders, in one column or, when they don't fit, two side by side. */
    private fun drawRows(c: Canvas, box: RectF) {
        val d = density
        val rows = rows()
        val ideal = 50f * d
        val cols = if (rows.size * ideal > box.height()) 2 else 1
        val perCol = (rows.size + cols - 1) / cols
        val rowH = min(ideal * 1.3f, box.height() / perCol)
        val colW = (box.width() - (cols - 1) * 10f * d) / cols
        for ((i, r) in rows.withIndex()) {
            val col = i / perCol
            val x0 = box.left + col * (colW + 10f * d)
            val y = box.top + (i % perCol) * rowH
            val rb = RectF(x0, y, x0 + colW, y + rowH - 5f * d)
            val listed = when (page) { Page.MISSIONS -> Campaign.levels; Page.SIDE -> Campaign.sideMissions; else -> null }
            val sel = if (listed != null) i < listed.size && listed[i].number == settings.level else i == cursor
            if (r.soon) {
                // Greyed out, with a stamp.
                p.color = 0x0EFFB347
                c.drawRect(rb, p)
            } else if (sel && r.enabled) {
                p.color = amber
                c.drawRect(rb, p)
            } else if (r.enabled) {
                p.color = 0x1AFFB347
                c.drawRect(rb, p)
            }
            val lit = sel && r.enabled && !r.soon
            val fg = when { lit -> 0xFF140C04.toInt(); r.enabled && !r.soon -> cream; else -> 0x66F4E6C4 }
            val sub = when { lit -> 0xCC140C04.toInt(); r.enabled && !r.soon -> dim; else -> 0x558A6A3A }
            val hasSub = r.sub != null
            val labelY = rb.top + (if (hasSub) rb.height() * 0.46f else rb.height() * 0.5f + 6f * d)
            // Number, cursor, label, detail.
            text.textAlign = Paint.Align.LEFT
            text.letterSpacing = 0.08f
            text.textSize = 10.5f * d
            text.color = sub
            val numbered = r.label.first().isLetter()
            if (numbered) c.drawText("%02d".format(i + 1), rb.left + 7f * d, labelY - 1f * d, text)
            if (lit && sin(time * 7f) > -0.3f) {
                text.color = fg
                c.drawText("▶", rb.left + 27f * d, labelY - 1f * d, text)
            }
            text.textSize = min(16f * d, rb.height() * 0.36f)
            text.color = fg
            val lx = rb.left + (if (numbered) 44f else 12f) * d
            val stampW = if (r.soon) {
                val ts = text.textSize; text.textSize = 11f * d
                val w = text.measureText(r.stamp!!) + 34f * d
                text.textSize = ts; w
            } else 0f
            // The stamp sits low, beside the detail line: the name keeps the row's whole width.
            c.drawFitted(r.label, lx, labelY, rb.right - lx - 8f * d - (if (r.sub == null) stampW else 0f), text)
            r.sub?.let {
                text.typeface = monoPlain
                text.textSize = min(10f * d, rb.height() * 0.24f)
                text.color = sub
                c.drawFitted(it, lx, labelY + rb.height() * 0.34f, rb.right - lx - 8f * d - stampW, text)
                text.typeface = mono
            }
            if (r.soon) {
                // A red rubber stamp, slightly crooked.
                c.save()
                val scy = if (r.sub != null) rb.top + rb.height() * 0.7f else rb.centerY()
                c.rotate(-6f, rb.right - 40f * d, scy)
                text.textSize = 11f * d
                val sw = text.measureText(r.stamp!!) + 14f * d
                val st = RectF(rb.right - 10f * d - sw, scy - 10f * d, rb.right - 10f * d, scy + 10f * d)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f * d
                p.color = red
                c.drawRect(st, p)
                p.style = Paint.Style.FILL
                text.textAlign = Paint.Align.CENTER
                text.color = red
                c.drawText(r.stamp, st.centerX(), st.centerY() + 4.5f * d, text)
                text.textAlign = Paint.Align.LEFT
                c.restore()
            }
            if (r.enabled) hits.add(Hit(rb) {
                if (!r.soon) cursor = i
                onClick(when {
                    r.soon -> SoundId.UI_BACK
                    "BACK" in r.label -> SoundId.UI_BACK
                    r.label == "CONTINUE" || r.label == "NEW MISSION" || "DEPLOY" in r.label -> SoundId.UI_CONFIRM
                    else -> SoundId.UI_CLICK
                })
                r.action()
            })
        }
    }

    /** A dispatch ticker crawling across, like the news line on an old attract screen. */
    private fun drawTicker(c: Canvas, box: RectF) {
        val d = density
        p.color = 0x99000000.toInt()
        c.drawRect(box, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f * d
        p.color = dim
        c.drawRect(box, p)
        p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.LEFT
        text.letterSpacing = 0.1f
        text.textSize = 11f * d
        val tag = "◆ DISPATCH "
        val tagW = text.measureText(tag) + 10f * d
        p.color = amber
        c.drawRect(box.left, box.top, box.left + tagW, box.bottom, p)
        text.color = 0xFF140C04.toInt()
        c.drawText(tag, box.left + 6f * d, box.centerY() + 4f * d, text)
        val news = TICKER.joinToString("   ///   ")
        text.color = cream
        val tw = text.measureText(news) + 60f * d
        val span = box.width() - tagW
        val x0 = box.left + tagW + span - (time * 45f * d) % (tw + span)
        c.save()
        c.clipRect(box.left + tagW, box.top, box.right, box.bottom)
        c.drawText(news, x0, box.centerY() + 4f * d, text)
        c.restore()
    }

    private fun drawRecord(c: Canvas, box: RectF) {
        val d = density
        val lines = mutableListOf(
            "MISSIONS WON" to "${settings.missionsWon}",
            "KILLED IN ACTION" to "${settings.deaths}",
            "CONFIRMED KILLS" to "${settings.kills}",
            "SILENT TAKEDOWNS" to "${settings.takedowns}",
            "FIRE AND BLAST KILLS" to "${settings.blastKills}",
            "SQUADMATES LOST" to "${settings.fallen.size} OF ${com.breachline.game.core.Roster.ALL.size}",
        )
        // The fallen: every soldier of the roster lost, and where.
        for ((id, mission) in settings.fallen.entries.sortedBy { it.value }) {
            val r = com.breachline.game.core.Roster.byId(id) ?: continue
            lines.add("† ${r.callsign} · ${r.role.label}" to "OP ${Campaign.level(mission).operation}")
        }
        for (lv in Campaign.levels) {
            val st = settings.stars[lv.number] ?: 0
            lines.add("OP ${lv.operation}" to if (lv.number in settings.completed) "★".repeat(st) + "☆".repeat(3 - st) else "---")
            lines.add("  BEST SCORE" to (settings.bestScore[lv.number]?.let { "%,d".format(it) } ?: "---"))
            lines.add("  BEST TIME" to (settings.bestTime[lv.number]?.let { "%d:%02d".format(it / 60, it % 60) } ?: "--:--"))
        }
        // The ledger in two columns: totals first, then each operation.
        val area = RectF(box.left, box.top, box.right, box.bottom - 50f * d)
        val perCol = (lines.size + 1) / 2
        val lh = min(24f * d, area.height() / perCol)
        val colW = (area.width() - 16f * d) / 2f
        text.textSize = min(12.5f * d, lh * 0.62f)
        text.letterSpacing = 0.04f
        for ((i, kv) in lines.withIndex()) {
            val (k, v) = kv
            val x0 = area.left + (i / perCol) * (colW + 16f * d)
            val y = area.top + 12f * d + (i % perCol) * lh
            text.textAlign = Paint.Align.LEFT
            text.color = dim
            c.drawText(k, x0 + 6f * d, y, text)
            text.textAlign = Paint.Align.RIGHT
            text.color = cream
            c.drawText(v, x0 + colW - 6f * d, y, text)
            // Dotted leader, like an old ledger.
            p.color = 0x448A6A3A
            var dx = x0 + 12f * d + text.measureText(k)
            val end = x0 + colW - 12f * d - text.measureText(v)
            while (dx < end) { c.drawRect(dx, y - 2f * d, dx + 2f * d, y, p); dx += 6f * d }
        }
        drawBack(c, box)
    }

    private fun drawManual(c: Canvas, box: RectF) {
        val d = density
        val sections = listOf(
            "CONTROLS" to listOf(
                "Left thumb moves; push all the way to sprint (and kick doors).",
                "Right thumb aims; push past the ring to fire. Single and burst: pull back between shots.",
                "Tap the weapon to switch. CROUCH is quiet. Two tactical buttons throw what you packed.",
                "The minimap (top right) shows hostiles you spot or hear. Tap it for the whole map and the checklist.",
                "MARK: look towards a hostile (red bracket, within 25 m) and tap MARK; tap again to switch.",
            ),
            "YOUR SQUAD" to listOf(
                "Pick ${Roster.SQUAD_SIZE} of the ${Roster.ALL.size} on the roster (SQUAD, or from the briefing): the briefing suggests who suits the mission. Each role helps: medics revive faster, the breacher leads breaches.",
                "A squadmate who dies is gone for good, even if you retry. Only RESET CAMPAIGN (OPTIONS) brings the fallen back.",
            ),
            "OBJECTIVES" to listOf(
                "Stand at the intel to download it, at the radio to cut it, then reach the extraction zone.",
                "Checkpoints save your progress once the shooting stops. CONTINUE picks up from the last one.",
            ),
            "FIRE AND WATER" to listOf(
                "Grass, scrub, wood, carpet, crates, doors and spilled fuel burn. Sand, stone and water never do.",
                "Fuel drums leak when shot and blow up when lit. Gas bottles fly. Water puts out fire and people.",
            ),
            "NOISE" to listOf(
                "Glass shatters loudly. Splashing and crunching glass carry far. Only the nearest guards come to look.",
            ),
        )
        // Two columns: the sections flow from the left one into the right. If it doesn't all fit above BACK
        // (small phones, big fonts), the text gets a little smaller until it does.
        val colW = (box.width() - 16f * d) / 2f
        val bottom = box.bottom - 52f * d
        var k = 1f
        fun layout(draw: Boolean): Boolean {
            var col = 0
            var y = box.top + 4f * d
            for ((head, body) in sections) {
                text.typeface = monoPlain
                text.textSize = 10f * d * k
                text.letterSpacing = 0f
                val wrapped = body.flatMap { wrapText(it, text, colW - 14f * d) }
                val lh = 13.5f * d * k
                val need = 19f * d * k + wrapped.size * lh
                if (y + need > bottom) {
                    if (col == 1) return false
                    col = 1; y = box.top + 4f * d
                }
                val x0 = box.left + col * (colW + 16f * d)
                if (draw) {
                    text.typeface = mono
                    text.textAlign = Paint.Align.LEFT
                    text.textSize = 12f * d * k
                    text.letterSpacing = 0.15f
                    text.color = amber
                    c.drawText("■ $head", x0 + 4f * d, y + 12f * d * k, text)
                }
                y += 19f * d * k
                text.typeface = monoPlain
                text.textSize = 10f * d * k
                text.letterSpacing = 0f
                text.color = cream
                for (l in wrapped) {
                    if (draw) c.drawText(l, x0 + 8f * d, y + 10f * d * k, text)
                    y += lh
                }
                y += 7f * d * k
            }
            return true
        }
        while (k > 0.7f && !layout(false)) k -= 0.04f
        layout(true)
        text.typeface = mono
        drawBack(c, box)
    }

    /** BACK (left) and DEPLOY with the chosen operation (right), under the mission lists. */
    private fun drawMissionBar(c: Canvas, box: RectF) {
        val d = density
        val gap = 10f * d
        val backW = box.width() * 0.3f
        val back = RectF(box.left, box.top, box.left + backW, box.bottom)
        val deploy = RectF(back.right + gap, box.top, box.right, box.bottom)
        p.color = 0x1AFFB347
        c.drawRect(back, p)
        text.typeface = mono
        text.textAlign = Paint.Align.CENTER
        text.textSize = 15f * d
        text.letterSpacing = 0.08f
        text.color = cream
        c.drawText("◀ BACK", back.centerX(), back.centerY() + 5.5f * d, text)
        hits.add(Hit(back) { onClick(SoundId.UI_BACK); back() })
        val lv = Campaign.level(settings.level)
        // The chosen one must be on this page's list to deploy from here.
        val listed = if (page == Page.SIDE) Campaign.sideMissions else Campaign.levels
        val ok = listed.any { it.number == lv.number }
        p.color = if (ok) amber else 0x1AFFB347
        c.drawRect(deploy, p)
        text.color = if (ok) 0xFF140C04.toInt() else 0x66F4E6C4
        c.drawFitted(if (ok) "DEPLOY ▶  OP ${lv.operation}" else "PICK AN OPERATION", deploy.centerX(), deploy.centerY() + 5.5f * d,
            deploy.width() - 16f * d, text)
        text.textAlign = Paint.Align.LEFT
        if (ok) hits.add(Hit(deploy) { onClick(SoundId.UI_CONFIRM); if (open(lv)) onPlay() })
    }

    private fun drawBack(c: Canvas, box: RectF) {
        val d = density
        val rb = RectF(box.left, box.bottom - 44f * d, box.right, box.bottom)
        p.color = 0x1AFFB347
        c.drawRect(rb, p)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 17f * d
        text.letterSpacing = 0.08f
        text.color = cream
        c.drawText("◀ BACK", rb.left + 12f * d, rb.centerY() + 6f * d, text)
        hits.add(Hit(rb) { onClick(SoundId.UI_BACK); back() })
    }

    private fun prepareShaders(w: Float, h: Float) {
        if (scan != null && shaderH == h) return
        shaderH = h
        val d = max(1, (density * 1.2f).toInt())
        val bmp = Bitmap.createBitmap(1, d * 3, Bitmap.Config.ARGB_8888)
        for (i in 0 until d * 3) bmp.setPixel(0, i, if (i < d) 0x40000000 else 0)
        scan = Paint().apply { shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        vignette = Paint().apply {
            shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.7f, intArrayOf(0, 0, 0xC0000000.toInt()),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
    }

    companion object {
        /** Fine-aim speed choices for the options page. */
        private val AIM_SPEEDS = listOf("SLOW" to 0.7f, "NORMAL" to 1f, "FAST" to 1.4f)
        private val TICKER = listOf(
            "COURIER CELL SPOTTED AT DUST GATE",
            "FUEL DRUMS LEAK WHEN SHOT. MIND WHERE YOU STAND",
            "WATER PUTS OUT FIRE: ROLL IN A PUDDLE",
            "CUT THE RADIO AND NOBODY CALLS FOR HELP",
            "GLASS IS LOUD. SO IS WATER UNDERFOOT",
            "CHECKPOINTS SAVE WHEN THE SHOOTING STOPS",
        )
    }

    fun onTouch(e: MotionEvent) {
        if (e.actionMasked != MotionEvent.ACTION_UP) return
        hits.lastOrNull { it.box.contains(e.x, e.y) }?.action?.invoke()
    }
}
