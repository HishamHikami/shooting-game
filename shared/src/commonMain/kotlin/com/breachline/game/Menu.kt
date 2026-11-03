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
            listOf(
                Row("CONTINUE", save?.let { "OP ${Campaign.level(it.level).operation} · ${it.name}" } ?: "NO MISSION IN PROGRESS", save != null) { onContinue() },
                Row("NEW MISSION", "OP ${lv.operation} · LEVEL ${lv.number}", true) { if (open(lv)) onPlay() },
                // Online 1 vs 1 isn't built yet: the order is on the list so players know it's coming.
                Row("PLAY ONLINE", "1 VS 1 · SQUAD AGAINST SQUAD", true, stamp = "SOON") {
                    notice = "ONLINE 1 VS 1 IS COMING SOON. STAND BY, SOLDIER."
                    noticeAt = time
                },
                Row("SELECT MISSION", "${settings.completed.count { n -> Campaign.levels.any { it.number == n } }} OF ${Campaign.levels.size} COMPLETE", true) { go(Page.MISSIONS) },
            ) + (if (Campaign.sideMissionsVisible(settings.completed)) listOf(
                Row("SIDE MISSIONS", "${Campaign.sideMissions.count { Campaign.sideOpen(it, settings.earnedSide) }} OPEN · EARNED BY HOW THINGS WENT", true) { go(Page.SIDE) },
            ) else emptyList()) + listOf(
                Row("LOADOUT", "${lo.primary.weapon.name} · ${lo.secondary.weapon.name}", true) { onLoadout() },
                Row("SERVICE RECORD", "${settings.missionsWon} WON · ${settings.kills} KILLS", true) { go(Page.RECORD) },
                Row("FIELD MANUAL", "CONTROLS · FIRE · WATER · BLASTS", true) { go(Page.MANUAL) },
                Row("OPTIONS", "SOUND · VOICES · VIBRATION", true) { go(Page.OPTIONS) },
            )
        }
        Page.MISSIONS -> Campaign.levels.map { lv ->
            val done = lv.number in settings.completed
            val st = settings.stars[lv.number] ?: 0
            val best = settings.bestScore[lv.number]?.let { " · BEST %,d".format(it) } ?: ""
            if (!Campaign.unlocked(lv, settings.career)) {
                Row("OP ${lv.operation}", "NEEDS %,d CAREER PTS · YOU HAVE %,d".format(lv.unlockScore, settings.career), true, stamp = "LOCKED") { open(lv) }
            } else Row("OP ${lv.operation}" + if (done) " ✓" else "",
                (if (done) "★".repeat(st) + "☆".repeat(3 - st) + " · " else "") + lv.location.uppercase() + best, true) {
                settings.level = lv.number
                settings.save()
            }
        } + listOf(
            Row("DEPLOY ▶", "START OP ${Campaign.level(settings.level).operation}", true) { if (open(Campaign.level(settings.level))) onPlay() },
            Row("◀ BACK", null, true) { back() },
        )
        // Side missions: only the ones earned show what they are; the rest stay classified.
        Page.SIDE -> Campaign.sideMissions.map { lv ->
            val done = lv.number in settings.completed
            val st = settings.stars[lv.number] ?: 0
            if (!Campaign.sideOpen(lv, settings.earnedSide)) {
                Row("OP ??????", "EARNED BY HOW A MISSION ENDS", true, stamp = "CLASSIFIED") {
                    notice = "THIS ONE OPENS DEPENDING ON HOW A MISSION ENDS."
                    noticeAt = time
                }
            } else Row("OP ${lv.operation}" + if (done) " ✓" else "",
                (if (done) "★".repeat(st) + "☆".repeat(3 - st) + " · " else "") + lv.location.uppercase(), true) {
                settings.level = lv.number
                settings.save()
            }
        } + listOf(
            Row("DEPLOY ▶", "START OP ${Campaign.level(settings.level).operation}", true) { if (open(Campaign.level(settings.level))) onPlay() },
            Row("◀ BACK", null, true) { back() },
        )
        Page.OPTIONS -> listOf(
            Row("SOUND EFFECTS", if (settings.sound) "[ON]  off" else " on  [OFF]", true) { settings.sound = !settings.sound; settings.save(); onOptionsChanged() },
            Row("VOICES", if (settings.voices) "[ON]  off" else " on  [OFF]", true) { settings.voices = !settings.voices; settings.save(); onOptionsChanged() },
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
            Row(if (confirmReset) "TAP AGAIN TO ERASE" else "RESET PROGRESS", "MISSIONS, RECORD AND CHECKPOINT", true) {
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

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float, dt: Float) {
        time += dt
        density = baseDensity * min(1f, min(w / (390f * baseDensity), h / (780f * baseDensity)))
        val d = density
        hits.clear()
        full.set(0f, 0f, w, h)
        val lv = Campaign.level(settings.level)
        if (backdrop?.level !== lv) backdrop = World(lv, seed = 1)
        renderer.drawBackdrop(c, backdrop!!, full, time)
        // A warm, dark CRT.
        c.drawColor(0xE60A0704.toInt())
        prepareShaders(w, h)

        // Title.
        var y = topInset + 46f * d
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0.3f
        text.textSize = 10.5f * d
        text.color = dim
        c.drawText("★ ★ ★   TACTICAL OPERATIONS   ★ ★ ★", w / 2f, y, text)
        y += 54f * d
        text.letterSpacing = 0.12f
        text.textSize = 48f * d
        for (word in listOf("SIEGE", "LINE")) {
            text.color = red
            c.drawText(word, w / 2f + 3f * d, y + 3f * d, text)
            text.color = amber
            c.drawText(word, w / 2f, y, text)
            y += 50f * d
        }
        // A thin rule with the year, like an old box.
        p.color = dim
        c.drawRect(w * 0.18f, y - 26f * d, w * 0.38f, y - 25f * d, p)
        c.drawRect(w * 0.62f, y - 26f * d, w * 0.82f, y - 25f * d, p)
        text.textSize = 10f * d
        text.letterSpacing = 0.2f
        text.color = dim
        c.drawText("MCMLXXXIX", w / 2f, y - 22f * d, text)

        // The frame: the menu pages fit their orders, with a news ticker below; the others fill the screen.
        val fitted = page == Page.MAIN || page == Page.OPTIONS
        val bottom = if (fitted) min(h - 130f * d, y + 34f * d + rows().size * 64f * d) else h - 64f * d
        val frame = RectF(16f * d, y, w - 16f * d, bottom)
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
        text.textSize = 12f * d
        text.letterSpacing = 0.2f
        val label = "[ ${page.title} ]"
        val lw = text.measureText(label) + 16f * d
        p.color = 0xFF0A0704.toInt()
        c.drawRect(w / 2f - lw / 2f, frame.top - 8f * d, w / 2f + lw / 2f, frame.top + 8f * d, p)
        text.color = amber
        c.drawText(label, w / 2f, frame.top + 4.5f * d, text)

        val inner = RectF(frame.left + 14f * d, frame.top + 20f * d, frame.right - 14f * d, frame.bottom - 12f * d)
        when (page) {
            Page.RECORD -> drawRecord(c, inner)
            Page.MANUAL -> drawManual(c, inner)
            Page.MISSIONS, Page.SIDE -> drawRows(c, inner, briefing = true)
            else -> drawRows(c, inner, briefing = false)
        }

        if (fitted) drawTicker(c, RectF(16f * d, frame.bottom + 14f * d, w - 16f * d, frame.bottom + 50f * d))
        // A notice (like "coming soon") over the frame's bottom edge for a couple of seconds.
        if (time - noticeAt < 2.6f && notice.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11.5f * d
            text.letterSpacing = 0.06f
            val nw = min(w - 40f * d, text.measureText(notice) + 28f * d)
            val nb = RectF(w / 2f - nw / 2f, frame.bottom - 15f * d, w / 2f + nw / 2f, frame.bottom + 15f * d)
            p.color = 0xF0140C04.toInt()
            c.drawRect(nb, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.5f * d
            p.color = red
            c.drawRect(nb, p)
            p.style = Paint.Style.FILL
            text.color = cream
            c.drawFitted(notice, w / 2f, nb.centerY() + 4f * d, nw - 16f * d, text)
        }

        // Footer.
        val medals = settings.stars.values.sum()
        text.textSize = 10.5f * d
        text.letterSpacing = 0.15f
        text.color = dim
        text.textAlign = Paint.Align.LEFT
        c.drawText("MEDALS ★ $medals/${Campaign.levels.size * 3}", 20f * d, h - 22f * d, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText("v0.3", w - 20f * d, h - 22f * d, text)
        text.textAlign = Paint.Align.CENTER
        if (sin(time * 4f) > -0.2f) {
            text.color = cream
            text.textSize = 12f * d
            c.drawText("TAP AN ORDER, SOLDIER", w / 2f, h - 40f * d, text)
        }

        c.drawRect(full, vignette!!)
        c.drawRect(full, scan!!)
    }

    private fun drawRows(c: Canvas, box: RectF, briefing: Boolean) {
        val d = density
        val rows = rows()
        val rowH = if (briefing) 50f * d else min(64f * d, box.height() / rows.size)
        var y = box.top
        for ((i, r) in rows.withIndex()) {
            val rb = RectF(box.left, y, box.right, y + rowH - 6f * d)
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
            // Number, cursor, label, detail.
            text.textAlign = Paint.Align.LEFT
            text.letterSpacing = 0.08f
            text.textSize = 11f * d
            text.color = sub
            val numbered = r.label.first().isLetter()
            if (numbered) c.drawText("%02d".format(i + 1), rb.left + 8f * d, rb.top + 21f * d, text)
            if (lit && sin(time * 7f) > -0.3f) {
                text.color = fg
                c.drawText("▶", rb.left + 30f * d, rb.top + 21f * d, text)
            }
            text.textSize = 17f * d
            text.color = fg
            val lx = rb.left + (if (numbered) 48f else 12f) * d
            c.drawFitted(r.label, lx, rb.top + 22f * d, rb.right - lx - 8f * d, text)
            val stampW = if (r.soon) 82f * d else 0f
            r.sub?.let {
                text.typeface = monoPlain
                text.textSize = 10.5f * d
                text.color = sub
                c.drawFitted(it, lx, rb.top + 38f * d, rb.right - lx - 8f * d - stampW, text)
                text.typeface = mono
            }
            if (r.soon) {
                // A red rubber stamp, slightly crooked.
                c.save()
                c.rotate(-8f, rb.right - 40f * d, rb.centerY())
                text.textSize = 13f * d
                val sw = text.measureText(r.stamp!!) + 16f * d
                val st = RectF(rb.right - 12f * d - sw, rb.centerY() - 12f * d, rb.right - 12f * d, rb.centerY() + 12f * d)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f * d
                p.color = red
                c.drawRect(st, p)
                p.style = Paint.Style.FILL
                text.textAlign = Paint.Align.CENTER
                text.textSize = 13f * d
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
            y += rowH
            if (briefing && i == Campaign.levels.size - 1) {
                // The chosen mission's briefing between the list and the orders.
                y += 4f * d
                text.typeface = monoPlain
                text.textSize = 11f * d
                text.letterSpacing = 0f
                text.color = cream
                val lines = wrapText(Campaign.level(settings.level).briefing.joinToString(" "), text, box.width() - 16f * d)
                for (l in lines) {
                    c.drawText(l, box.left + 8f * d, y + 12f * d, text)
                    y += 16f * d
                }
                text.typeface = mono
                y += 18f * d
            }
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
            "" to "",
        )
        for (lv in Campaign.levels) {
            val st = settings.stars[lv.number] ?: 0
            lines.add("OP ${lv.operation}" to if (lv.number in settings.completed) "★".repeat(st) + "☆".repeat(3 - st) else "---")
            lines.add("  BEST SCORE" to (settings.bestScore[lv.number]?.let { "%,d".format(it) } ?: "---"))
            lines.add("  BEST TIME" to (settings.bestTime[lv.number]?.let { "%d:%02d".format(it / 60, it % 60) } ?: "--:--"))
        }
        var y = box.top + 18f * d
        text.textSize = 13f * d
        text.letterSpacing = 0.06f
        for ((k, v) in lines) {
            text.textAlign = Paint.Align.LEFT
            text.color = dim
            c.drawText(k, box.left + 8f * d, y, text)
            // Dotted leader, like an old ledger.
            text.textAlign = Paint.Align.RIGHT
            text.color = cream
            c.drawText(v, box.right - 8f * d, y, text)
            if (k.isNotEmpty()) {
                p.color = 0x448A6A3A
                val lx = box.left + 16f * d + text.measureText(k) * 1.0f
                var dx = lx
                val end = box.right - 16f * d - text.measureText(v)
                while (dx < end) { c.drawRect(dx, y - 2f * d, dx + 2f * d, y, p); dx += 6f * d }
            }
            y += 26f * d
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
        var y = box.top + 6f * d
        for ((head, body) in sections) {
            text.typeface = mono
            text.textAlign = Paint.Align.LEFT
            text.textSize = 13f * d
            text.letterSpacing = 0.15f
            text.color = amber
            c.drawText("■ $head", box.left + 6f * d, y + 14f * d, text)
            y += 22f * d
            text.typeface = monoPlain
            text.textSize = 11f * d
            text.letterSpacing = 0f
            text.color = cream
            for (para in body) for (l in wrapText(para, text, box.width() - 16f * d)) {
                c.drawText(l, box.left + 10f * d, y + 11f * d, text)
                y += 15f * d
            }
            y += 8f * d
        }
        text.typeface = mono
        drawBack(c, box)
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
