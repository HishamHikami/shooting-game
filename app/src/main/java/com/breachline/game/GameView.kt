package com.breachline.game

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context), Choreographer.FrameCallback {
    enum class Screen { TITLE, LOADOUT, PLAYING, END }

    private val density = resources.displayMetrics.density
    var screen = Screen.TITLE
        private set
    var world: World? = null
        private set
    private val input = Input()
    private val controls = Controls(density)
    private val renderer = Renderer(density)
    private val audio = Audio(context)
    val settings = Settings(context)
    private val pictures = WeaponPictures { path ->
        try { context.assets.open(path).use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
    }
    private val loadoutPanel = LoadoutPanel(settings, density, pictures)

    private var running = false
    private var lastNanos = 0L
    private var frameDt = 1f / 60f
    private var screenTime = 0f

    private val viewRect = RectF()
    private val fullRect = RectF()
    private var topInset = 0f
    /** The selected mission's map, drawn behind the title. */
    private var backdrop: World? = null

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // Buttons on the title and end screens.
    private val prevBox = RectF()
    private val nextBox = RectF()
    private val loadoutBox = RectF()
    private val deployBox = RectF()
    private val retryBox = RectF()
    private val menuBox = RectF()
    private val nextOpBox = RectF()

    init {
        isFocusable = true
        keepScreenOn = true
    }

    private val level: Level get() = Campaign.level(settings.level)

    fun resume() {
        if (running) return
        running = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun pause() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        controls.reset()
    }

    fun release() = audio.release()

    /** Back button: out of a sub-screen or a mission, back to the title. Returns false if the app should close. */
    fun onBack(): Boolean {
        when (screen) {
            Screen.LOADOUT -> if (!loadoutPanel.back()) goTitle()
            Screen.PLAYING, Screen.END -> goTitle()
            Screen.TITLE -> return false
        }
        return true
    }

    private fun goTitle() {
        screen = Screen.TITLE
        screenTime = 0f
        controls.reset()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        topInset = if (Build.VERSION.SDK_INT >= 28) (insets.displayCutout?.safeInsetTop ?: 0).toFloat() else 0f
        renderer.topInset = topInset
        return super.onApplyWindowInsets(insets)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // The game view takes the top two thirds; the thumbs live in the bottom third.
        val split = h * 0.665f
        viewRect.set(0f, 0f, w.toFloat(), split)
        fullRect.set(0f, 0f, w.toFloat(), h.toFloat())
        controls.layout(w, h, split)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = if (lastNanos == 0L) 1f / 60f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = frameTimeNanos
        frameDt = dt
        step(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun step(dt: Float) {
        screenTime += dt
        if (screen != Screen.PLAYING && screen != Screen.END) return
        val w = world ?: return
        controls.fill(input)
        val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
        val sub = dt / n
        repeat(n) { w.update(sub, input) }
        var buzz = false
        for (s in w.sounds) if (s.id == SoundId.HURT || s.id == SoundId.FLASH_BANG || s.id == SoundId.EXPLOSION) buzz = true
        if (buzz) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        audio.play(w.sounds, w.player)
        audio.playVoices(w.voices, w.player, w.playerTeam)
        w.sounds.clear()
        w.voices.clear()
        if (screen == Screen.PLAYING && w.phase != Phase.PLAYING && w.phaseTime > 1.6f) {
            screen = Screen.END
            screenTime = 0f
            controls.reset()
            if (w.phase == Phase.WON) {
                settings.completed.add(w.level.number)
                settings.save()
            }
        }
    }

    fun startMission() {
        world = World(level, Loadout.decode(settings.loadout))
        controls.reset()
        screen = Screen.PLAYING
        screenTime = 0f
    }

    fun openLoadout() {
        loadoutPanel.reload()
        screen = Screen.LOADOUT
        screenTime = 0f
    }

    private fun pickLevel(delta: Int) {
        val all = Campaign.levels
        val i = (all.indexOfFirst { it.number == settings.level } + delta + all.size) % all.size
        settings.level = all[i].number
        settings.save()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val up = event.actionMasked == MotionEvent.ACTION_UP
        val x = event.x
        val y = event.y
        when (screen) {
            Screen.TITLE -> if (up && screenTime > 0.3f) when {
                prevBox.contains(x, y) -> pickLevel(-1)
                nextBox.contains(x, y) -> pickLevel(1)
                loadoutBox.contains(x, y) -> openLoadout()
                deployBox.contains(x, y) -> startMission()
            }
            Screen.LOADOUT -> if (loadoutPanel.onTouch(event)) goTitle()
            Screen.END -> if (up && screenTime > 1.2f) when {
                nextOpBox.contains(x, y) -> {
                    settings.level = (world?.level?.number ?: 0) + 1
                    settings.save()
                    startMission()
                }
                retryBox.contains(x, y) -> startMission()
                menuBox.contains(x, y) -> goTitle()
            }
            Screen.PLAYING -> controls.onTouch(event)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        when (screen) {
            Screen.TITLE -> drawTitle(canvas)
            Screen.LOADOUT -> loadoutPanel.draw(canvas, width.toFloat(), height.toFloat(), topInset)
            Screen.PLAYING, Screen.END -> {
                val w = world ?: return
                renderer.draw(canvas, w, viewRect, frameDt, controls.aim.active)
                controls.draw(canvas, w, frameDt)
                if (screen == Screen.END) drawEnd(canvas, w)
            }
        }
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        p.color = if (main) 0xFFE8C547.toInt() else 0x33FFFFFF
        c.drawRoundRect(box, 12f * d, 12f * d, p)
        text.textSize = 15f * d
        text.letterSpacing = 0.12f
        text.color = if (main) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 5.5f * d, box.width() - 16f * d, text)
    }

    private fun drawTitle(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = density
        val lv = level
        if (backdrop?.level !== lv) backdrop = World(lv, seed = 1)
        renderer.drawBackdrop(c, backdrop!!, fullRect, screenTime)
        p.color = 0xB8080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        val cx = w / 2f

        text.color = 0xFFE8D9A8.toInt()
        text.textSize = 44f * d
        text.letterSpacing = 0.18f
        c.drawFitted("BREACH LINE", cx, h * 0.13f + topInset, w - 32f * d, text)
        plain.color = 0x99FFFFFF.toInt()
        plain.textSize = 12f * d
        plain.letterSpacing = 0.12f
        c.drawText("CAMPAIGN", cx, h * 0.13f + topInset + 24f * d, plain)

        // Mission selector: ‹ OPERATION ›
        val sy = h * 0.27f
        val arrow = 44f * d
        prevBox.set(12f * d, sy - arrow / 2f, 12f * d + arrow, sy + arrow / 2f)
        nextBox.set(w - 12f * d - arrow, sy - arrow / 2f, w - 12f * d, sy + arrow / 2f)
        for (b in listOf(prevBox, nextBox)) {
            p.color = 0x26FFFFFF
            c.drawRoundRect(b, arrow / 2f, arrow / 2f, p)
            text.textSize = 26f * d
            text.letterSpacing = 0f
            text.color = Color.WHITE
            c.drawText(if (b === prevBox) "‹" else "›", b.centerX(), b.centerY() + 9f * d, text)
        }
        plain.textSize = 12f * d
        plain.color = 0xB0FFFFFF.toInt()
        val done = lv.number in settings.completed
        c.drawText("LEVEL ${lv.number} OF ${Campaign.levels.size}" + if (done) "  ·  COMPLETED ✓" else "", cx, sy - 20f * d, plain)
        text.textSize = 21f * d
        text.letterSpacing = 0.06f
        text.color = 0xFFE8C547.toInt()
        c.drawFitted("OPERATION ${lv.operation}", cx, sy + 8f * d, w - 2f * (arrow + 20f * d), text)
        plain.color = 0xCCFFFFFF.toInt()
        plain.textSize = 13f * d
        c.drawFitted(lv.location.uppercase(), cx, sy + 32f * d, w - 2f * (arrow + 24f * d), plain)

        // Briefing, wrapped to the screen, then a few tips.
        plain.textSize = 13.5f * d
        plain.letterSpacing = 0.01f
        val tw = w - 56f * d
        val brief = wrapText(lv.briefing.joinToString(" "), plain, tw)
        plain.textSize = 12.5f * d
        val tips = listOf(
            "Grass, scrub, wood and spilled fuel burn. Sand, stone and water don't.",
            "Shoot a fuel drum: it leaks, catches and blows. Water puts fire out.",
            "Blasts throw people and things around. Glass shatters loudly.",
            "Crouch to move quietly. Sprint to kick doors open.",
        ).flatMap { wrapText(it, plain, tw) }
        var y = h * 0.37f
        val boxTop = y - 22f * d
        p.color = 0x8C000000.toInt()
        c.drawRoundRect(16f * d, boxTop, w - 16f * d, y + (brief.size + tips.size) * 19f * d + 6f * d, 12f * d, 12f * d, p)
        plain.textSize = 13.5f * d
        for (l in brief) {
            plain.color = 0xE6FFFFFF.toInt()
            c.drawText(l, cx, y, plain)
            y += 19f * d
        }
        y += 12f * d
        plain.textSize = 12.5f * d
        for (t in tips) {
            plain.color = 0xFFE8C547.toInt()
            c.drawText(t, cx, y, plain)
            y += 19f * d
        }

        // Loadout and deploy.
        val lo = Loadout.decode(settings.loadout)
        val bw = w - 48f * d
        loadoutBox.set(24f * d, h * 0.75f, 24f * d + bw, h * 0.75f + 52f * d)
        p.color = 0x33FFFFFF
        c.drawRoundRect(loadoutBox, 12f * d, 12f * d, p)
        text.textSize = 15f * d
        text.letterSpacing = 0.12f
        text.color = Color.WHITE
        c.drawText("LOADOUT  ›", loadoutBox.centerX(), loadoutBox.top + 22f * d, text)
        plain.textSize = 11.5f * d
        plain.color = 0xB0FFFFFF.toInt()
        c.drawFitted("${lo.primary.weapon.name} · ${lo.secondary.weapon.name} · ${lo.tactical1.label} · ${lo.tactical2.label}",
            loadoutBox.centerX(), loadoutBox.top + 40f * d, bw - 24f * d, plain)
        deployBox.set(24f * d, loadoutBox.bottom + 14f * d, 24f * d + bw, loadoutBox.bottom + 70f * d)
        val blink = 0.8f + 0.2f * sin(screenTime * 3.5f)
        p.color = Color.argb((255 * blink).toInt(), 232, 197, 71)
        c.drawRoundRect(deployBox, 12f * d, 12f * d, p)
        text.textSize = 20f * d
        text.letterSpacing = 0.25f
        text.color = 0xFF101010.toInt()
        c.drawText("DEPLOY", deployBox.centerX(), deployBox.centerY() + 7f * d, text)
        plain.color = 0x80FFFFFF.toInt()
        plain.textSize = 11f * d
        plain.letterSpacing = 0.08f
        c.drawFitted("LEFT THUMB: MOVE  ·  RIGHT THUMB: AIM, PUSH TO FIRE", cx, deployBox.bottom + 24f * d, w - 32f * d, plain)
    }

    private fun drawEnd(c: Canvas, w: World) {
        val d = density
        val cx = width / 2f
        val a = min(1f, screenTime / 0.5f)
        p.color = Color.argb((215 * a).toInt(), 5, 7, 10)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        val won = w.phase == Phase.WON
        text.letterSpacing = 0.16f
        text.textSize = 32f * d
        text.color = if (won) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
        val top = height * 0.16f + topInset
        c.drawText(if (won) "MISSION COMPLETE" else "K.I.A.", cx, top, text)
        plain.textSize = 13f * d
        plain.color = 0xB0FFFFFF.toInt()
        plain.letterSpacing = 0.1f
        c.drawText("OPERATION ${w.level.operation}", cx, top + 26f * d, plain)

        val acc = if (w.stats.shots > 0) w.stats.hits * 100 / w.stats.shots else 0
        val mins = (w.time / 60).toInt()
        val secs = (w.time % 60).toInt()
        val squad = w.actors.count { it.role == Role.TEAMMATE && it.alive }
        val fullSquad = w.actors.count { it.role == Role.TEAMMATE }
        val rows = mutableListOf(
            "TIME" to "%d:%02d".format(mins, secs),
            "YOUR KILLS" to "${w.stats.kills}",
            "  SILENT TAKEDOWNS" to "${w.stats.takedowns}",
            "  BY FIRE AND BLASTS" to "${w.stats.environmentKills}",
            "SQUAD KILLS" to "${w.stats.squadKills}",
            "ACCURACY" to "$acc%",
            "TIMES SPOTTED" to "${w.stats.alerts}",
            "SQUAD ALIVE" to "$squad / $fullSquad",
            "INTEL" to if (w.intelTaken) "SECURED" else "LOST",
        )
        if (w.map.radioX >= 0f) rows.add("RADIO" to when {
            !w.radioUp -> "CUT"
            w.alarm -> "ALARM RAISED"
            else -> "LEFT ON"
        })
        plain.textSize = 15f * d
        plain.letterSpacing = 0.06f
        var y = top + 64f * d
        for ((k, v) in rows) {
            plain.textAlign = Paint.Align.LEFT
            plain.color = 0x99FFFFFF.toInt()
            c.drawText(k, cx - 130f * d, y, plain)
            plain.textAlign = Paint.Align.RIGHT
            plain.color = Color.WHITE
            c.drawText(v, cx + 130f * d, y, plain)
            y += 26f * d
        }
        plain.textAlign = Paint.Align.CENTER
        if (won) {
            val stars = 1 + (if (w.stats.alerts <= 4 || !w.radioUp) 1 else 0) + (if (squad == fullSquad && w.time < 420f) 1 else 0)
            text.textSize = 30f * d
            text.color = 0xFFE8C547.toInt()
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars), cx, y + 26f * d, text)
        }
        nextOpBox.setEmpty(); retryBox.setEmpty(); menuBox.setEmpty()
        if (screenTime > 1.2f) {
            val bw = width - 48f * d
            var by = height * 0.74f
            val next = Campaign.levels.firstOrNull { it.number == w.level.number + 1 }
            if (won && next != null) {
                nextOpBox.set(24f * d, by, 24f * d + bw, by + 52f * d)
                button(c, nextOpBox, "NEXT: OPERATION ${next.operation}", true)
                by += 64f * d
            }
            val half = (bw - 12f * d) / 2f
            retryBox.set(24f * d, by, 24f * d + half, by + 48f * d)
            menuBox.set(retryBox.right + 12f * d, by, retryBox.right + 12f * d + half, by + 48f * d)
            button(c, retryBox, if (won) "PLAY AGAIN" else "RETRY", !won || next == null)
            button(c, menuBox, "MENU", false)
        }
    }
}
