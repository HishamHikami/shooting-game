package com.breachline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.breachline.game.core.Input
import com.breachline.game.core.Phase
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context), Choreographer.FrameCallback {
    private enum class Screen { TITLE, PLAYING, END }

    private val density = resources.displayMetrics.density
    private var screen = Screen.TITLE
    private var world: World? = null
    private val input = Input()
    private val controls = Controls(density)
    private val renderer = Renderer(density)
    private val audio = Audio(context)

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
    private var titleBg: Paint? = null

    init {
        isFocusable = true
        keepScreenOn = true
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

    /** Back button: leave a mission to the title screen. Returns false if the app should close. */
    fun onBack(): Boolean {
        if (screen == Screen.PLAYING || screen == Screen.END) {
            screen = Screen.TITLE
            screenTime = 0f
            controls.reset()
            return true
        }
        return false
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
        titleBg = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF141A22.toInt(), 0xFF05070A.toInt(), Shader.TileMode.CLAMP)
        }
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

    private fun step(dt: Float) {
        screenTime += dt
        val w = world ?: return
        if (screen == Screen.TITLE) return
        controls.fill(input)
        val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
        val sub = dt / n
        repeat(n) { w.update(sub, input) }
        var buzz = false
        for (s in w.sounds) if (s.id == SoundId.HURT || s.id == SoundId.FLASH_BANG) buzz = true
        if (buzz) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        audio.play(w.sounds, w.player)
        audio.playVoices(w.voices, w.player, w.playerTeam)
        w.sounds.clear()
        w.voices.clear()
        if (screen == Screen.PLAYING && w.phase != Phase.PLAYING && w.phaseTime > 1.6f) {
            screen = Screen.END
            screenTime = 0f
            controls.reset()
        }
    }

    private fun startMission() {
        world = World()
        controls.reset()
        screen = Screen.PLAYING
        screenTime = 0f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (screen) {
            Screen.TITLE -> if (event.actionMasked == MotionEvent.ACTION_UP && screenTime > 0.4f) startMission()
            Screen.END -> if (event.actionMasked == MotionEvent.ACTION_UP && screenTime > 1.2f) startMission()
            Screen.PLAYING -> controls.onTouch(event)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        when (screen) {
            Screen.TITLE -> drawTitle(canvas)
            Screen.PLAYING, Screen.END -> {
                val w = world ?: return
                renderer.draw(canvas, w, viewRect, frameDt, controls.aim.active)
                controls.draw(canvas, w, frameDt)
                if (screen == Screen.END) drawEnd(canvas, w)
            }
        }
    }

    private fun drawTitle(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = density
        c.drawRect(0f, 0f, w, h, titleBg ?: p)
        // A slow sweeping vision cone as the backdrop.
        val cx = w / 2f
        val cy = h * 0.42f
        val sweep = sin(screenTime * 0.6f) * 25f - 90f
        p.color = 0x14E8D9A8
        val r = w * 0.8f
        c.drawArc(cx - r, cy - r, cx + r, cy + r, sweep - 45f, 90f, true, p)
        p.color = 0x10E8D9A8
        c.drawArc(cx - r, cy - r, cx + r, cy + r, sweep - 80f, 160f, true, p)
        p.color = 0xFFE8D9A8.toInt()
        c.drawCircle(cx, cy, 9f * d, p)

        text.color = 0xFFE8D9A8.toInt()
        text.textSize = 46f * d
        text.letterSpacing = 0.18f
        c.drawText("BREACH LINE", cx, h * 0.2f + topInset, text)
        plain.color = 0xB0FFFFFF.toInt()
        plain.textSize = 14f * d
        plain.letterSpacing = 0.12f
        c.drawText("OPERATION GLASS LEDGER", cx, h * 0.2f + topInset + 28f * d, plain)

        val lines = listOf(
            "Kestrel Embassy. Hostiles hold the building.",
            "Push up through the floors, take the intel,",
            "and get back to the van with your squad.",
            "",
            "You only see what your soldier sees.",
            "Rings show what you hear through the walls.",
            "Crouch to move quietly. Sprint to kick doors.",
            "FRAG grenades hurt everyone nearby. Even you.",
        )
        plain.textSize = 14f * d
        plain.letterSpacing = 0.02f
        var y = h * 0.56f
        for (l in lines) {
            plain.color = if (l.startsWith("You") || l.startsWith("Rings") || l.startsWith("Crouch")) 0xFFE8C547.toInt() else 0xCCFFFFFF.toInt()
            c.drawText(l, cx, y, plain)
            y += 21f * d
        }
        plain.color = 0x80FFFFFF.toInt()
        plain.textSize = 12f * d
        c.drawText("LEFT THUMB: MOVE  ·  RIGHT THUMB: AIM, PUSH TO FIRE", cx, h * 0.84f, plain)
        val blink = 0.55f + 0.45f * sin(screenTime * 3.5f)
        text.textSize = 20f * d
        text.letterSpacing = 0.25f
        text.color = Color.argb((255 * blink).toInt(), 232, 217, 168)
        c.drawText("TAP TO DEPLOY", cx, h * 0.92f, text)
    }

    private fun drawEnd(c: Canvas, w: World) {
        val d = density
        val cx = width / 2f
        val a = min(1f, screenTime / 0.5f)
        p.color = Color.argb((210 * a).toInt(), 5, 7, 10)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        val won = w.phase == Phase.WON
        text.letterSpacing = 0.16f
        text.textSize = 34f * d
        text.color = if (won) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
        val top = height * 0.24f
        c.drawText(if (won) "MISSION COMPLETE" else "K.I.A.", cx, top, text)

        val acc = if (w.stats.shots > 0) w.stats.hits * 100 / w.stats.shots else 0
        val mins = (w.time / 60).toInt()
        val secs = (w.time % 60).toInt()
        val squad = w.actors.count { it.role == com.breachline.game.core.Role.TEAMMATE && it.alive }
        val rows = listOf(
            "TIME" to "%d:%02d".format(mins, secs),
            "YOUR KILLS" to "${w.stats.kills}",
            "SQUAD KILLS" to "${w.stats.squadKills}",
            "ACCURACY" to "$acc%",
            "TIMES SPOTTED" to "${w.stats.alerts}",
            "SQUAD ALIVE" to "$squad / ${w.actors.count { it.role == com.breachline.game.core.Role.TEAMMATE }}",
            "INTEL" to if (w.intelTaken) "SECURED" else "LOST",
        )
        plain.textSize = 16f * d
        plain.letterSpacing = 0.08f
        var y = top + 60f * d
        for ((k, v) in rows) {
            plain.textAlign = Paint.Align.LEFT
            plain.color = 0x99FFFFFF.toInt()
            c.drawText(k, cx - 120f * d, y, plain)
            plain.textAlign = Paint.Align.RIGHT
            plain.color = Color.WHITE
            c.drawText(v, cx + 120f * d, y, plain)
            y += 30f * d
        }
        plain.textAlign = Paint.Align.CENTER
        if (won) {
            val fullSquad = w.actors.count { it.role == com.breachline.game.core.Role.TEAMMATE }
            val stars = 1 + (if (w.stats.alerts <= 4) 1 else 0) + (if (squad == fullSquad && w.time < 300f) 1 else 0)
            text.textSize = 30f * d
            text.color = 0xFFE8C547.toInt()
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars), cx, y + 30f * d, text)
        }
        if (screenTime > 1.2f) {
            val blink = 0.55f + 0.45f * sin(screenTime * 3.5f)
            text.textSize = 18f * d
            text.letterSpacing = 0.25f
            text.color = Color.argb((255 * blink).toInt(), 232, 217, 168)
            c.drawText("TAP TO REDEPLOY", cx, height * 0.86f, text)
        }
    }
}
