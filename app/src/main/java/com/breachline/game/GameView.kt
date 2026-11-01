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
import com.breachline.game.core.AimAssist
import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Merit
import com.breachline.game.core.MeritGroup
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.Save
import com.breachline.game.core.Score
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context), Choreographer.FrameCallback {
    enum class Screen { TITLE, BRIEFING, LOADOUT, PLAYING, END }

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
    private val loadoutPanel = LoadoutPanel(settings, density, pictures) { audio.ui(it) }
    private val menu = Menu(density, settings, renderer,
        onContinue = { continueMission() },
        onPlay = { openBriefing() },
        onLoadout = { openLoadout() },
        onOptionsChanged = { applyOptions() },
        onClick = { audio.ui(it) },
    )
    private val briefing = Briefing(density,
        onDeploy = { audio.ui(SoundId.UI_CONFIRM); startMission() },
        onLoadout = { audio.ui(SoundId.UI_CONFIRM); openLoadout(fromBriefing = true) },
        onBack = { audio.ui(SoundId.UI_BACK); goTitle() },
    )
    /** Where the loadout goes back to when you're done with it. */
    private var loadoutReturn = Screen.TITLE
    /** The checkpoint already written to storage. */
    private var savedVersion = -1

    private var running = false
    private var lastNanos = 0L
    private var frameDt = 1f / 60f
    private var screenTime = 0f

    private val viewRect = RectF()
    private var topInset = 0f

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // Buttons on the end screen.
    private val checkpointBox = RectF()
    private val retryBox = RectF()
    private val menuBox = RectF()
    private val nextOpBox = RectF()

    init {
        isFocusable = true
        keepScreenOn = true
        applyOptions()
    }

    private val level: Level get() = Campaign.level(settings.level)

    private fun applyOptions() {
        audio.effects = settings.sound
        audio.voices = settings.voices
    }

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
            Screen.LOADOUT -> if (!loadoutPanel.back()) leaveLoadout()
            Screen.BRIEFING -> goTitle()
            Screen.PLAYING, Screen.END -> goTitle()
            Screen.TITLE -> return menu.back().also { if (it) audio.ui(SoundId.UI_BACK) }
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
        if (screen == Screen.BRIEFING) briefing.update(dt)
        if (screen != Screen.PLAYING && screen != Screen.END) return
        val w = world ?: return
        controls.fill(input)
        controls.releaseToFire = settings.releaseToFire
        w.releaseToFire = settings.releaseToFire
        w.aimSensitivity = settings.aimSensitivity
        w.aimAssistLevel = AimAssist.entries[settings.aimAssist.coerceIn(0, 2)]
        val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
        val sub = dt / n
        repeat(n) { w.update(sub, input) }
        var buzz = false
        for (s in w.sounds) if (s.id == SoundId.HURT || s.id == SoundId.FLASH_BANG || s.id == SoundId.EXPLOSION) buzz = true
        if (buzz && settings.vibration) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        audio.play(w.sounds, w.player)
        audio.playVoices(w.voices, w.player, w.playerTeam)
        w.sounds.clear()
        w.voices.clear()
        // A new checkpoint is kept on the phone, so CONTINUE works even after closing the app.
        if (w.saveVersion != savedVersion && w.phase == Phase.PLAYING) {
            savedVersion = w.saveVersion
            w.lastSave?.let { settings.checkpoint = it.encode(); settings.save() }
        }
        if (screen == Screen.PLAYING && w.phase != Phase.PLAYING && w.phaseTime > 1.6f) {
            screen = Screen.END
            screenTime = 0f
            controls.reset()
            settings.record(w, stars(w))
        }
    }

    /** Medals for a finished mission, by score: one for getting it done, more for how. */
    private fun stars(w: World): Int {
        if (w.phase != Phase.WON) return 0
        val s = w.score.total
        return 1 + (if (s >= w.level.silver) 1 else 0) + (if (s >= w.level.gold) 1 else 0)
    }

    private fun begin(w: World) {
        world = w
        savedVersion = w.saveVersion
        w.lastSave?.let { settings.checkpoint = it.encode(); settings.save() }
        controls.reset()
        screen = Screen.PLAYING
        screenTime = 0f
    }

    /** Opens the loadout on [w] (for screenshots). */
    fun showWeapon(w: com.breachline.game.core.WeaponSpec, customizing: Boolean) {
        openLoadout()
        loadoutPanel.show(w, customizing)
    }

    /** Opens a page of the home screen. */
    fun showMenu(page: Menu.Page) {
        screen = Screen.TITLE
        menu.go(page)
    }

    /** The selected mission, from the start. */
    fun startMission() = begin(World(level, Loadout.decode(settings.loadout)))

    /** Back to the last checkpoint (from the menu, or after dying). */
    fun continueMission() {
        val s = Save.decode(settings.checkpoint) ?: return startMission()
        settings.level = s.level
        begin(World.fromSave(s))
    }

    /** The briefing for the selected mission: orders, intel and the satellite map, then DEPLOY. */
    fun openBriefing(now: Boolean = false) {
        briefing.open(level, now)
        screen = Screen.BRIEFING
        screenTime = 0f
        controls.reset()
    }

    fun openLoadout(fromBriefing: Boolean = false) {
        loadoutPanel.reload()
        loadoutReturn = if (fromBriefing) Screen.BRIEFING else Screen.TITLE
        screen = Screen.LOADOUT
        screenTime = 0f
    }

    private fun leaveLoadout() {
        if (loadoutReturn == Screen.BRIEFING) openBriefing() else goTitle()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val up = event.actionMasked == MotionEvent.ACTION_UP
        val x = event.x
        val y = event.y
        when (screen) {
            Screen.TITLE -> if (screenTime > 0.3f) menu.onTouch(event)
            Screen.BRIEFING -> briefing.onTouch(event)
            Screen.LOADOUT -> if (loadoutPanel.onTouch(event)) leaveLoadout()
            Screen.END -> if (up && screenTime > 1.2f) when {
                nextOpBox.contains(x, y) -> {
                    audio.ui(SoundId.UI_CONFIRM)
                    settings.level = (world?.level?.number ?: 0) + 1
                    settings.save()
                    openBriefing()
                }
                checkpointBox.contains(x, y) -> { audio.ui(SoundId.UI_CONFIRM); continueMission() }
                retryBox.contains(x, y) -> { audio.ui(SoundId.UI_CONFIRM); startMission() }
                menuBox.contains(x, y) -> { audio.ui(SoundId.UI_BACK); goTitle() }
            }
            Screen.PLAYING -> controls.onTouch(event)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        when (screen) {
            Screen.TITLE -> menu.draw(canvas, width.toFloat(), height.toFloat(), topInset, frameDt)
            Screen.BRIEFING -> briefing.draw(canvas, width.toFloat(), height.toFloat(), topInset)
            Screen.LOADOUT -> loadoutPanel.draw(canvas, width.toFloat(), height.toFloat(), topInset)
            Screen.PLAYING, Screen.END -> {
                val w = world ?: return
                renderer.draw(canvas, w, viewRect, frameDt, controls.aim.active)
                // The end screen has its own buttons: no sticks under the results.
                if (screen == Screen.PLAYING) controls.draw(canvas, w, frameDt) else drawEnd(canvas, w)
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
        // The score, big, then how it was made: what you did, grouped, with what each was worth.
        text.textSize = 40f * d
        text.color = Color.WHITE
        c.drawText("%,d".format(w.score.total), cx, top + 78f * d, text)
        plain.textSize = 11f * d
        plain.color = 0x99FFFFFF.toInt()
        c.drawText("TIME %d:%02d · ACCURACY $acc%% · SQUAD $squad / $fullSquad".format(mins, secs), cx, top + 98f * d, plain)
        val lines = ArrayList<Triple<String, String, Int>>()
        for (grp in MeritGroup.values()) {
            val ms = Merit.values().filter { it.group == grp && w.score.count(it) > 0 }
            if (ms.isEmpty()) continue
            lines.add(Triple(grp.label, "", 0))
            for (m in ms) {
                val n = w.score.count(m)
                val pts = n * m.points
                lines.add(Triple(if (n > 1) "${m.label} ×$n" else m.label, if (pts >= 0) "+%,d".format(pts) else "%,d".format(pts), if (pts >= 0) 1 else -1))
            }
        }
        var y = top + 124f * d
        val bottom = height * 0.72f - 50f * d
        val lh = min(19f * d, (bottom - y) / lines.size.coerceAtLeast(1))
        plain.letterSpacing = 0.04f
        for ((k, v, sign) in lines) {
            plain.textSize = min(13.5f * d, lh * 0.75f)
            plain.textAlign = Paint.Align.LEFT
            if (sign == 0) {
                plain.color = 0xFFE8C547.toInt()
                c.drawText(k, cx - 140f * d, y, plain)
            } else {
                plain.color = 0xCCFFFFFF.toInt()
                c.drawText(k, cx - 130f * d, y, plain)
                plain.textAlign = Paint.Align.RIGHT
                plain.color = if (sign > 0) Color.WHITE else 0xFFFF6A5A.toInt()
                c.drawText(v, cx + 140f * d, y, plain)
            }
            y += lh
        }
        plain.textAlign = Paint.Align.CENTER
        if (won) {
            val stars = stars(w)
            text.textSize = 30f * d
            text.color = 0xFFE8C547.toInt()
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars), cx, y + 26f * d, text)
        }
        // A side mission earned by how this one went (seen once side missions are open to you).
        val earned = Campaign.sideEarnedBy(w)
        if (earned.isNotEmpty() && Campaign.sideMissionsVisible(settings.completed)) {
            plain.textSize = 12.5f * d
            plain.color = 0xFF8FD18F.toInt()
            c.drawText("SIDE MISSION EARNED: OP ${earned.joinToString(", ") { it.operation }}", cx, height * 0.72f - 16f * d, plain)
        }
        nextOpBox.setEmpty(); retryBox.setEmpty(); menuBox.setEmpty(); checkpointBox.setEmpty()
        if (screenTime > 1.2f) {
            val bw = width - 48f * d
            var by = height * 0.72f
            val next = if (w.level.side) null else Campaign.levels.firstOrNull { it.number == w.level.number + 1 }
            if (won && next != null && Campaign.unlocked(next, settings.career)) {
                nextOpBox.set(24f * d, by, 24f * d + bw, by + 52f * d)
                button(c, nextOpBox, "NEXT: OPERATION ${next.operation}", true)
                by += 64f * d
            } else if (won && next != null) {
                // Not enough career points yet: say how far off it is.
                plain.textSize = 12f * d
                plain.color = 0xCCE8C547.toInt()
                c.drawText("OP ${next.operation} OPENS AT %,d CAREER PTS · YOU HAVE %,d".format(next.unlockScore, settings.career),
                    width / 2f, by + 20f * d, plain)
                by += 40f * d
            }
            val save = w.lastSave
            if (!won && save != null) {
                checkpointBox.set(24f * d, by, 24f * d + bw, by + 52f * d)
                button(c, checkpointBox, "RETRY FROM CHECKPOINT: ${save.name}", true)
                by += 64f * d
            }
            val half = (bw - 12f * d) / 2f
            retryBox.set(24f * d, by, 24f * d + half, by + 48f * d)
            menuBox.set(retryBox.right + 12f * d, by, retryBox.right + 12f * d + half, by + 48f * d)
            button(c, retryBox, if (won) "PLAY AGAIN" else "RESTART", won && next == null)
            button(c, menuBox, "MENU", false)
        }
    }
}
