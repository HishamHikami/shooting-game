package com.breachline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.breachline.game.core.Campaign
import com.breachline.game.core.HitZone
import com.breachline.game.core.Stealth
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Everything 2D, drawn over the 3D view: the HUD in the top part and the thumb controls in the
 * bottom panel. Also owns all touch handling.
 */
class Overlay(
    context: Context,
    private val shared: SharedInput,
    private val snapshot: () -> HudSnapshot?,
    private val onStart: () -> Unit,
    private val settings: Settings = Settings(context),
    private val onPause: (Boolean) -> Unit = {},
) : View(context) {
    private val d = resources.displayMetrics.density
    var split = 0f
        private set
    var topInset = 0f
    var sideInset = 0f

    // ---------------------------------------------------------------- controls

    private class Stick {
        var homeX = 0f; var homeY = 0f; var baseX = 0f; var baseY = 0f; var knobX = 0f; var knobY = 0f
        var radius = 1f
        var pointer = -1
        val active get() = pointer >= 0
        var vx = 0f; var vy = 0f
        fun begin(id: Int, x: Float, y: Float) { pointer = id; baseX = x; baseY = y; knobX = x; knobY = y; vx = 0f; vy = 0f }
        fun drag(x: Float, y: Float) {
            var dx = x - baseX; var dy = y - baseY
            val len = hypot(dx, dy)
            if (len > radius * 1.3f) { val k = (len - radius * 1.3f) / len; baseX += dx * k; baseY += dy * k; dx = x - baseX; dy = y - baseY }
            val l2 = hypot(dx, dy)
            val c = if (l2 > radius) radius / l2 else 1f
            knobX = baseX + dx * c; knobY = baseY + dy * c
            vx = (knobX - baseX) / radius; vy = (knobY - baseY) / radius
        }
        fun release() { pointer = -1; baseX = homeX; baseY = homeY; knobX = homeX; knobY = homeY; vx = 0f; vy = 0f }
    }

    private enum class Btn { FIRE, FIRE2, ADS, RELOAD, CROUCH, COVER, SWITCH, MODE, FRAG, FLASH, TAKE, TAKEDOWN }

    private class Button(val id: Btn) {
        var cx = 0f; var cy = 0f; var r = 1f; var w = 0f
        var pressed = 0f
        fun hit(x: Float, y: Float) =
            if (w > 0f) x in cx - w / 2 - r * 0.2f..cx + w / 2 + r * 0.2f && y in cy - r * 1.1f..cy + r * 1.1f
            else hypot(x - cx, y - cy) < r * 1.2f
    }

    private val move = Stick()
    /** Twin-stick aiming: floats wherever you touch on the look side; past [AIM_FIRE] it fires. */
    private val aim = Stick()
    private var aimFiring = false
    private val buttons = Btn.values().map { Button(it) }
    private fun btn(id: Btn) = buttons.first { it.id == id }
    private var lookPointer = -1
    private var firePointer = -1
    private var firePointer2 = -1
    private var adsPointer = -1
    private var crouchPointer = -1
    private var prone = false
    /** Set when a hold on CROUCH already changed the stance, so letting go doesn't also count as a tap. */
    private var crouchHoldFired = false
    private val proneOnHold = Runnable {
        if (crouchPointer >= 0) {
            crouchHoldFired = true
            // Hold: go prone, or get up again if already prone.
            prone = !prone
            crouch = false
            pushStance()
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun pushStance() = shared.edit { this.crouch = this@Overlay.crouch; this.prone = this@Overlay.prone }
    private var lastX = HashMap<Int, Float>()
    private var lastY = HashMap<Int, Float>()
    private var crouch = false
    private var ads = false

    // Settings screen and pause.
    var settingsOpen = false
        private set
    /** Called when any setting changes (graphics, audio, frame rate and so on are applied outside the overlay). */
    var onSettingsChanged: () -> Unit = {}
    private val panel = SettingsPanel(settings, resources.displayMetrics.density,
        onChanged = { layoutControls(); onSettingsChanged() },
        onEditLayout = { editingLayout = true; settingsOpen = false })
    /** Dragging buttons around to make a custom layout. */
    var editingLayout = false
        private set
    private var editTarget: Any? = null
    private val editDone = RectF()
    private val editReset = RectF()
    private var lastShots = -1
    private var lastHitsTaken = -1
    private val vibrator = context.getSystemService(android.os.Vibrator::class.java)
    private val pauseButton = RectF()
    private val titleSettings = RectF()
    private val titleSquad = RectF()
    private val titleLoadout = RectF()
    /** The loadout screen, opened from the title screen. */
    var loadoutOpen = false
        private set
    private val loadoutPanel = LoadoutPanel(settings, resources.displayMetrics.density, WeaponPictures { name ->
        try { context.assets.open(name).use { android.graphics.BitmapFactory.decodeStream(it) } } catch (e: java.io.IOException) { null }
    })
    private val titleSolo = RectF()
    private val titlePrev = RectF()
    private val titleNext = RectF()
    private var lastLookTap = 0L
    private var lastLookX = 0f
    private var lastLookY = 0f

    // ---------------------------------------------------------------- paints

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL) }
    private val panelPaint = Paint()
    private var redVignette: Paint? = null
    private var vignette: Paint? = null
    private val rect = RectF()
    private val path = Path()

    /** Redraw every frame (off in screenshot tests). */
    var animate = true

    init {
        isFocusable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = layoutControls()

    /** Places the controls: default layout (mirrored when left-handed), then any custom positions. */
    private fun layoutControls() {
        // Landscape: the 3D view fills the screen and the controls sit on top of it.
        val w = width
        val h = height
        if (w == 0 || h == 0) return
        split = h.toFloat()
        val wf = w.toFloat()
        val hf = h.toFloat()
        val scale = settings.buttonSize
        val mirror = settings.leftHanded
        fun sx(nx: Float) = (if (mirror) 1f - nx else nx) * wf
        fun custom(name: String, defX: Float, defY: Float): Pair<Float, Float> =
            settings.layout[name]?.let { it.first * wf to it.second * hf } ?: (defX to defY)
        move.radius = min(wf * 0.085f, hf * 0.19f) * scale
        custom("MOVE", sx(0.14f), hf * 0.7f).let { move.homeX = it.first; move.homeY = it.second }
        move.release()
        aim.radius = move.radius
        aim.release()
        fun place(id: Btn, nx: Float, ny: Float, r: Float, wide: Float = 0f) = btn(id).apply {
            val (x, y) = custom(id.name, sx(nx), ny * hf)
            cx = x; cy = y; this.r = r; this.w = wide
        }
        val small = min(wf * 0.034f, hf * 0.075f) * scale
        place(Btn.FIRE, 0.855f, 0.64f, min(wf * 0.062f, hf * 0.135f) * scale)
        place(Btn.FIRE2, 0.1f, 0.38f, small * 1.35f)
        place(Btn.ADS, 0.955f, 0.42f, small * 1.15f)
        place(Btn.RELOAD, 0.735f, 0.86f, small)
        place(Btn.CROUCH, 0.955f, 0.87f, small)
        place(Btn.COVER, 0.955f, 0.645f, small)
        place(Btn.FRAG, 0.79f, 0.3f, small)
        place(Btn.FLASH, 0.875f, 0.22f, small)
        place(Btn.SWITCH, 0.44f, 0.915f, small, wf * 0.18f)
        place(Btn.MODE, 0.585f, 0.915f, small * 0.85f, wf * 0.075f)
        place(Btn.TAKE, 0.5f, 0.7f, small * 0.9f, wf * 0.2f)
        place(Btn.TAKEDOWN, 0.69f, 0.58f, small * 1.25f)
        val r = max(wf, hf) * 0.62f
        redVignette = Paint().apply {
            shader = RadialGradient(wf / 2, hf / 2, r, intArrayOf(0, 0, 0xFFB0100A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        vignette = Paint().apply {
            shader = RadialGradient(wf / 2, hf / 2, r, intArrayOf(0, 0, 0x80000000.toInt()), floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
        }
    }

    fun openSettings() {
        resetControls()
        settingsOpen = true
        if (snapshot()?.screen == Screen.PLAYING) onPause(true)
    }

    fun openLoadout() {
        loadoutPanel.reload()
        loadoutOpen = true
    }

    /** Back: from customizing a weapon to the loadout, or out of the loadout screen. */
    fun closeLoadout() { if (!loadoutPanel.back()) loadoutOpen = false }

    fun closeSettings() {
        settingsOpen = false
        onPause(false)
    }

    fun resetControls() {
        move.release()
        aim.release()
        aimFiring = false
        lookPointer = -1
        firePointer = -1
        firePointer2 = -1
        adsPointer = -1
        crouchPointer = -1
        handler.removeCallbacks(proneOnHold)
        crouch = false
        prone = false
        ads = false
        shared.edit { moveX = 0f; moveY = 0f; aimX = 0f; aimY = 0f; fireHeld = false; this.crouch = false; this.prone = false; this.ads = false }
    }

    // ---------------------------------------------------------------- touch

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val snap = snapshot() ?: return true
        if (editingLayout) {
            editTouch(e)
            return true
        }
        if (settingsOpen) {
            if (panel.onTouch(e)) closeSettings()
            return true
        }
        if (loadoutOpen) {
            if (loadoutPanel.onTouch(e)) loadoutOpen = false
            return true
        }
        when (snap.screen) {
            Screen.TITLE -> if (e.actionMasked == MotionEvent.ACTION_UP && snap.screenTime > 0.4f) {
                when {
                    titleSettings.contains(e.x, e.y) -> openSettings()
                    titlePrev.contains(e.x, e.y) || titleNext.contains(e.x, e.y) -> {
                        // Choose another mission (the title view changes to it).
                        val list = Campaign.levels
                        val i = list.indexOfFirst { it.number == settings.level }.coerceAtLeast(0)
                        val step = if (titleNext.contains(e.x, e.y)) 1 else list.size - 1
                        settings.level = list[(i + step) % list.size].number
                        settings.save()
                    }
                    titleLoadout.contains(e.x, e.y) -> openLoadout()
                    titleSquad.contains(e.x, e.y) -> { settings.solo = false; settings.save(); start() }
                    titleSolo.contains(e.x, e.y) -> { settings.solo = true; settings.save(); start() }
                    else -> start() // anywhere else: deploy the way you did last time
                }
            }
            Screen.END -> if (e.actionMasked == MotionEvent.ACTION_UP && snap.screenTime > 1.2f) {
                // After a win, on to the next mission; otherwise try this one again.
                if (snap.won) Campaign.levels.firstOrNull { it.number == snap.levelNumber + 1 }?.let { settings.level = it.number; settings.save() }
                start()
            }
            Screen.PLAYING -> playTouch(e)
        }
        return true
    }

    private fun start() {
        resetControls()
        onStart()
    }

    private fun playTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                var look = 0f
                var tilt = 0f
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    val y = e.getY(i)
                    if (id == move.pointer) move.drag(x, y)
                    if (id == aim.pointer) { aim.drag(x, y); lastX[id] = x; lastY[id] = y; continue }
                    if (id == lookPointer || id == firePointer || id == firePointer2) {
                        look += x - (lastX[id] ?: x)
                        tilt += y - (lastY[id] ?: y)
                    }
                    lastX[id] = x; lastY[id] = y
                }
                val sens = 0.0058f / d * settings.lookSensitivity * (if (ads) settings.aimSensitivity else 1f)
                val vertical = settings.verticalSensitivity * (if (settings.invertLook) -1f else 1f)
                // Drag right to turn right, drag up to look up.
                // Aim stick: pushed to the edge it pulls the trigger.
                val fireNow = aim.active && hypot(aim.vx, aim.vy) > AIM_FIRE
                val startFire = fireNow && !aimFiring
                if (fireNow != aimFiring) aimFiring = fireNow
                val held = aimFiring || firePointer >= 0 || firePointer2 >= 0
                shared.edit {
                    moveX = move.vx; moveY = move.vy; lookDelta += look * sens; pitchDelta -= tilt * sens * vertical
                    aimX = aim.vx; aimY = aim.vy
                    if (aim.active) { fireHeld = held; if (startFire) firePressed = true }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> resetControls()
        }
    }

    private fun down(id: Int, x: Float, y: Float) {
        lastX[id] = x; lastY[id] = y
        if (pauseButton.contains(x, y)) { openSettings(); return }
        val snap = snapshot()
        val canTake = snap?.pickupCanSwap == true
        val canTakedown = snap?.canTakedown == true
        val canCover = snap?.let { it.coverAvailable || it.inCover } == true
        for (b in buttons) if (b.hit(x, y) && visible(b, canTake, canTakedown, canCover)) {
            b.pressed = 1f
            when (b.id) {
                Btn.FIRE -> { firePointer = id; shared.edit { fireHeld = true; firePressed = true } }
                Btn.FIRE2 -> { firePointer2 = id; shared.edit { fireHeld = true; firePressed = true } }
                Btn.ADS -> {
                    adsPointer = id
                    ads = if (settings.aimMode == Settings.AIM_HOLD) true else !ads
                    shared.edit { this.ads = this@Overlay.ads }
                }
                Btn.CROUCH -> {
                    crouchPointer = id
                    crouchHoldFired = false
                    when (settings.crouchMode) {
                        // Tap = crouch, hold = prone: wait to see which it is.
                        Settings.CROUCH_TAP_AND_HOLD -> handler.postDelayed(proneOnHold, HOLD_MS)
                        Settings.CROUCH_TAP -> { crouch = !crouch; prone = false; pushStance() }
                        else -> { crouch = true; prone = false; pushStance() }
                    }
                }
                Btn.RELOAD -> shared.edit { reload = true }
                Btn.SWITCH -> { ads = false; shared.edit { switchWeapon = true; this.ads = false } }
                Btn.MODE -> shared.edit { cycleMode = true }
                Btn.FRAG -> shared.edit { tactical1 = true }
                Btn.FLASH -> shared.edit { tactical2 = true }
                Btn.TAKE -> shared.edit { pickUp = true }
                Btn.TAKEDOWN -> shared.edit { takedown = true }
                Btn.COVER -> shared.edit { cover = true }
            }
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }
        val moveSide = if (settings.leftHanded) x > width * 0.6f else x < width * 0.4f
        if (moveSide && y > height * 0.3f && !move.active) {
            move.begin(id, x, y)
        } else if (settings.aimStick && !aim.active) {
            aim.homeX = x; aim.homeY = y
            aim.begin(id, x, y)
        } else if (!settings.aimStick && lookPointer < 0) {
            lookPointer = id
            // With the AIM button hidden, a quick double-tap on the look side aims down sights.
            val now = System.currentTimeMillis()
            if (!settings.showAimButton && now - lastLookTap < 300 && hypot(x - lastLookX, y - lastLookY) < 60f * d) {
                ads = !ads
                shared.edit { this.ads = this@Overlay.ads }
                lastLookTap = 0L
            } else {
                lastLookTap = now; lastLookX = x; lastLookY = y
            }
        }
    }

    private fun up(id: Int) {
        if (id == move.pointer) { move.release(); shared.edit { moveX = 0f; moveY = 0f } }
        if (id == lookPointer) lookPointer = -1
        if (id == aim.pointer) { aim.release(); aimFiring = false; shared.edit { aimX = 0f; aimY = 0f } }
        if (id == firePointer) firePointer = -1
        if (id == firePointer2) firePointer2 = -1
        if (firePointer < 0 && firePointer2 < 0 && !aimFiring) shared.edit { fireHeld = false }
        if (id == adsPointer) {
            adsPointer = -1
            if (settings.aimMode == Settings.AIM_HOLD) { ads = false; shared.edit { this.ads = false } }
        }
        if (id == crouchPointer) {
            crouchPointer = -1
            handler.removeCallbacks(proneOnHold)
            when (settings.crouchMode) {
                Settings.CROUCH_TAP_AND_HOLD -> if (!crouchHoldFired) {
                    // Tap: crouch / stand; from prone, come up to a crouch.
                    if (prone) { prone = false; crouch = true } else crouch = !crouch
                    pushStance()
                }
                Settings.CROUCH_HOLD -> { crouch = false; pushStance() }
                else -> {}
            }
        }
        lastX.remove(id); lastY.remove(id)
    }

    companion object {
        /** How long CROUCH must be held to go prone. */
        const val HOLD_MS = 350L
        /** How far the aim stick goes (0..1) before it fires. */
        const val AIM_FIRE = 0.82f
    }

    /** Contextual buttons (TAKE, TAKEDOWN) only show when they'd do something. */
    private fun visible(b: Button, canTake: Boolean, canTakedown: Boolean = canTake, canCover: Boolean = canTake) = when (b.id) {
        Btn.TAKE -> canTake
        Btn.TAKEDOWN -> canTakedown
        Btn.COVER -> canCover
        Btn.ADS -> settings.showAimButton
        Btn.FIRE2 -> settings.extraFire
        else -> true
    }

    // ---------------------------------------------------------------- layout editor

    private fun editTouch(e: MotionEvent) {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                editTarget = null
                if (editDone.contains(x, y) || editReset.contains(x, y)) return
                if (hypot(x - move.homeX, y - move.homeY) < move.radius) editTarget = move
                for (b in buttons) if (b.id != Btn.TAKE && visible(b, true) && b.hit(x, y)) editTarget = b
            }
            MotionEvent.ACTION_MOVE -> when (val t = editTarget) {
                is Stick -> { t.homeX = x; t.homeY = y; t.release() }
                is Button -> { t.cx = x; t.cy = y }
            }
            MotionEvent.ACTION_UP -> {
                when (val t = editTarget) {
                    is Stick -> settings.layout["MOVE"] = x / width to y / height
                    is Button -> settings.layout[t.id.name] = x / width to y / height
                    else -> {
                        if (editReset.contains(x, y)) { settings.layout.clear(); layoutControls() }
                        if (editDone.contains(x, y)) { editingLayout = false; settingsOpen = true }
                    }
                }
                editTarget = null
                settings.save()
            }
        }
    }

    private fun drawLayoutEditor(c: Canvas, s: HudSnapshot?) {
        p.color = 0xC0101418.toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 15f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("DRAG THE CONTROLS WHERE YOU WANT THEM", cx(), topInset + 30f * d, text)
        val bw = 100f * d
        editDone.set(cx() + 8f * d, topInset + 44f * d, cx() + 8f * d + bw, topInset + 78f * d)
        editReset.set(cx() - 8f * d - bw, editDone.top, cx() - 8f * d, editDone.bottom)
        p.color = 0x40FFFFFF
        c.drawRoundRect(editReset, 10f * d, 10f * d, p)
        p.color = 0xFFE8C547.toInt()
        c.drawRoundRect(editDone, 10f * d, 10f * d, p)
        text.textSize = 13f * d
        text.color = Color.WHITE
        c.drawText("RESET", editReset.centerX(), editReset.centerY() + 5f * d, text)
        text.color = 0xFF101010.toInt()
        c.drawText("DONE", editDone.centerX(), editDone.centerY() + 5f * d, text)
        // Every control, with a dashed outline so you can see what's draggable.
        stroke.strokeWidth = 2f * d
        stroke.color = 0xFFE8C547.toInt()
        c.drawCircle(move.homeX, move.homeY, move.radius, stroke)
        text.color = 0xFFE8C547.toInt()
        c.drawText("MOVE", move.homeX, move.homeY + 5f * d, text)
        for (b in buttons) {
            if (b.id == Btn.TAKE || !visible(b, true)) continue
            if (b.w > 0f) {
                rect.set(b.cx - b.w / 2, b.cy - b.r * 0.85f, b.cx + b.w / 2, b.cy + b.r * 0.85f)
                c.drawRoundRect(rect, b.r, b.r, stroke)
            } else c.drawCircle(b.cx, b.cy, b.r, stroke)
            text.textSize = 11f * d
            c.drawText(if (b.id == Btn.FIRE2) "FIRE" else b.id.name.replace("SWITCH", "WEAPON").replace("ADS", "AIM"), b.cx, b.cy + 4f * d, text)
        }
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(c: Canvas) {
        val s = snapshot()
        // An open menu covers the screen: nothing of the HUD or title shows through it.
        val menu = settingsOpen || loadoutOpen
        if (s != null && !menu) when (s.screen) {
            Screen.TITLE -> drawTitle(c, s)
            Screen.PLAYING -> { drawHud(c, s); drawControls(c, s) }
            Screen.END -> { drawHud(c, s); drawControls(c, s); drawEnd(c, s) }
        } else if (s == null) {
            c.drawColor(Color.BLACK)
        }
        if (settingsOpen) panel.draw(c, width.toFloat(), height.toFloat(), topInset)
        if (loadoutOpen) loadoutPanel.draw(c, width.toFloat(), height.toFloat(), topInset)
        if (editingLayout) drawLayoutEditor(c, s)
        if (s != null) vibrateFor(s)
        if (animate) postInvalidateOnAnimation()
    }

    /** Short buzz when you fire or get hit, per the vibration setting. */
    private fun vibrateFor(s: HudSnapshot) {
        val shots = s.shotsFired
        val hits = s.hitsTaken
        if (lastShots >= 0 && settings.vibration != Settings.VIBRATE_OFF && vibrator?.hasVibrator() == true) {
            val strong = settings.vibration == Settings.VIBRATE_STRONG
            if (hits > lastHitsTaken) vibrator.vibrate(android.os.VibrationEffect.createOneShot(if (strong) 90L else 45L, if (strong) 255 else 140))
            else if (shots > lastShots) vibrator.vibrate(android.os.VibrationEffect.createOneShot(if (strong) 18L else 9L, if (strong) 180 else 70))
        }
        lastShots = shots
        lastHitsTaken = hits
    }

    private fun cx() = width / 2f
    private fun cy() = split / 2f
    /** Where your soldier and the crosshair are on screen (set each frame from the snapshot). */
    private var hx = 0f
    private var hy = 0f
    private var crossX = 0f
    private var crossY = 0f
    private var ringScale = 0.3f

    /** A download or sabotage under way: a bar below the crosshair. */
    private fun drawProgress(c: Canvas, s: HudSnapshot) {
        val bw = 180f * d
        val x0 = cx() - bw / 2f
        val y0 = split * 0.62f
        p.color = 0x99000000.toInt()
        c.drawRoundRect(x0 - 8f * d, y0 - 22f * d, x0 + bw + 8f * d, y0 + 14f * d, 8f * d, 8f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 11f * d
        text.color = 0xFFE8C547.toInt()
        c.drawText("${s.progressLabel}  ${(s.progress * 100).toInt()}%", cx(), y0 - 7f * d, text)
        p.color = 0x40FFFFFF
        c.drawRect(x0, y0, x0 + bw, y0 + 6f * d, p)
        p.color = 0xFFE8C547.toInt()
        c.drawRect(x0, y0, x0 + bw * s.progress, y0 + 6f * d, p)
    }

    private fun drawHud(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        // Seen from above: the warning ring goes round your soldier and the crosshair sits ahead of you.
        hx = if (s.anchorX >= 0f) s.anchorX else cx()
        hy = if (s.anchorX >= 0f) s.anchorY else cy()
        crossX = if (s.crossX >= 0f) s.crossX else cx()
        crossY = if (s.crossX >= 0f) s.crossY else cy()
        ringScale = if (s.anchorX >= 0f) 0.2f else 0.3f
        if (s.scoped) drawScope(c)
        c.drawRect(0f, 0f, w, split, vignette!!)
        if (s.progress >= 0f) drawProgress(c, s)

        // Markers above heads: squad callsigns in blue, spotted enemies in red.
        for (m in s.markers) {
            if (m.y < 0 || m.y > split) continue
            if (m.enemy) {
                p.color = 0xFFFF4A3A.toInt()
                path.reset()
                val sz = 7f * d
                path.moveTo(m.x, m.y + sz); path.lineTo(m.x - sz, m.y - sz * 0.4f); path.lineTo(m.x + sz, m.y - sz * 0.4f); path.close()
                c.drawPath(path, p)
            } else {
                p.color = 0xFF6AB8FF.toInt()
                c.drawCircle(m.x, m.y, 4f * d, p)
                text.textAlign = Paint.Align.CENTER
                text.textSize = 10f * d
                text.color = 0xD06AB8FF.toInt()
                c.drawText(m.label, m.x, m.y - 8f * d, text)
            }
        }

        // Damage numbers float up from where your bullets landed.
        text.textAlign = Paint.Align.CENTER
        if (settings.damageNumbers) for (n in s.damage) {
            text.textSize = (if (n.zone == HitZone.HEAD) 17f else 13f) * d
            val col = when (n.zone) {
                HitZone.HEAD -> 0xFF4A3A
                HitZone.TORSO -> 0xFFFFFF
                else -> 0xC8C8B4
            }
            text.color = (((255 * n.alpha).toInt().coerceIn(0, 255)) shl 24) or col
            c.drawText(if (n.lethal && n.zone == HitZone.HEAD) "${n.amount} ✖" else "${n.amount}", n.x, n.y, text)
        }

        // Score popups to the right of the crosshair.
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * d
        var py = crossY - 10f * d
        if (settings.scorePopups) for ((msg, life) in s.scorePopups.asReversed()) {
            text.color = Color.argb((255 * min(1f, life / 0.4f)).toInt(), 255, 214, 90)
            c.drawText(msg, crossX + 40f * d, py, text)
            py += 18f * d
        }

        // Crosshair: four ticks that open up with spread; a dot when aiming down sights.
        if (s.alive && !s.ads && !s.thirdPerson) drawCrosshair(c, s)
        if (s.mounted && s.alive) {
            text.textAlign = Paint.Align.CENTER; text.textSize = 11f * d; text.color = 0xDDE8D9A8.toInt()
            c.drawText("▬ MOUNTED ▬", hx, hy + 44f * d, text)
        }
        if (s.thirdPerson && s.alive) {
            // In cover: how to peek, and which way the corner is.
            text.textAlign = Paint.Align.CENTER; text.textSize = 12f * d; text.color = 0xCCFFFFFF.toInt()
            val hint = when {
                s.coverLow -> "AIM OR FIRE TO RISE AND SHOOT"
                s.coverEdgeSide != 0 -> "AIM OR FIRE TO LEAN OUT"
                else -> "MOVE ALONG THE WALL · PULL AWAY TO LEAVE"
            }
            c.drawText(hint, cx(), split * 0.78f, text)
            if (s.coverEdgeSide != 0 && !s.coverLow) {
                text.textSize = 26f * d; text.color = 0xDDE8C547.toInt()
                c.drawText(if (s.coverEdgeSide < 0) "◀" else "▶", hx + s.coverEdgeSide * 50f * d, hy + 9f * d, text)
            }
        }
        if (s.headshotMarker > 0f) {
            val a = min(1f, s.headshotMarker / 0.4f)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 15f * d
            text.color = Color.argb((255 * a).toInt(), 255, 70, 50)
            c.drawText("HEADSHOT", crossX, crossY - 30f * d, text)
        }
        if (s.hitMarker > 0f) {
            val k = 10f * d
            stroke.strokeWidth = 2.5f * d
            val alpha = (255 * s.hitMarker / 0.15f).toInt().coerceIn(0, 255)
            stroke.color = if (s.headshotMarker > 1f) Color.argb(alpha, 255, 60, 40) else Color.argb(alpha, 255, 255, 255)
            c.drawLine(crossX - k, crossY - k, crossX - k * 0.4f, crossY - k * 0.4f, stroke)
            c.drawLine(crossX + k, crossY - k, crossX + k * 0.4f, crossY - k * 0.4f, stroke)
            c.drawLine(crossX - k, crossY + k, crossX - k * 0.4f, crossY + k * 0.4f, stroke)
            c.drawLine(crossX + k, crossY + k, crossX + k * 0.4f, crossY + k * 0.4f, stroke)
        }

        // Direction ring: unseen gunfire (red), squad fire (blue), live grenades (flashing).
        val ringR = min(w, split) * ringScale
        rect.set(hx - ringR, hy - ringR, hx + ringR, hy + ringR)
        stroke.strokeCap = Paint.Cap.ROUND
        for (ind in s.indicators) {
            val deg = Math.toDegrees(ind.angle.toDouble()).toFloat() - 90f
            when (ind.kind) {
                HudIndicator.DETECT, HudIndicator.SPOTTED -> {
                    // A chevron pointing at the hostile: grows and turns from white to orange as they
                    // notice you, red and pulsing once they can see you.
                    val a = ind.alpha
                    val spotted = ind.kind == HudIndicator.SPOTTED
                    val rad = Math.toRadians(deg.toDouble())
                    val rr = ringR * 0.8f
                    val ix = hx + cos(rad).toFloat() * rr
                    val iy = hy + sin(rad).toFloat() * rr
                    val col = when {
                        spotted -> Color.argb((180 + 75 * sin(s.time * 12f)).toInt(), 255, 50, 40)
                        a > 0.6f -> Color.argb(230, 255, 140, 40)
                        a > 0.3f -> Color.argb(210, 255, 210, 70)
                        else -> Color.argb((90 + 300 * a).toInt().coerceAtMost(200), 255, 255, 255)
                    }
                    val sz = (7f + 6f * (if (spotted) 1f else a)) * d
                    c.save()
                    c.translate(ix, iy)
                    c.rotate(deg + 90f)
                    path.reset()
                    path.moveTo(0f, -sz); path.lineTo(sz * 0.9f, sz * 0.5f); path.lineTo(0f, 0f); path.lineTo(-sz * 0.9f, sz * 0.5f); path.close()
                    p.color = col
                    c.drawPath(path, p)
                    c.restore()
                }
                HudIndicator.GRENADE -> {
                    val blink = 0.5f + 0.5f * sin(s.time * 16f)
                    val ix = hx + cos(Math.toRadians(deg.toDouble())).toFloat() * ringR
                    val iy = hy + sin(Math.toRadians(deg.toDouble())).toFloat() * ringR
                    p.color = Color.argb((140 + 115 * blink).toInt(), 255, 60, 40)
                    c.drawCircle(ix, iy, 13f * d, p)
                    text.textAlign = Paint.Align.CENTER; text.textSize = 13f * d; text.color = Color.WHITE
                    c.drawText("!", ix, iy + 5f * d, text)
                }
                else -> {
                    stroke.strokeWidth = 5f * d
                    stroke.color = if (ind.kind == HudIndicator.ENEMY) 0xFFFF5A4A.toInt() else 0xFF6AB8FF.toInt()
                    stroke.alpha = (230 * ind.alpha).toInt()
                    c.drawArc(rect, deg - 9f, 18f, false, stroke)
                }
            }
        }
        if (s.damageTimer > 0f && s.alive) {
            val deg = Math.toDegrees(s.damageAngle.toDouble()).toFloat() - 90f
            stroke.strokeWidth = 9f * d
            stroke.color = 0xFFFF2A1A.toInt()
            stroke.alpha = (230 * s.damageTimer).toInt()
            val rr = ringR * 1.15f
            rect.set(hx - rr, hy - rr, hx + rr, hy + rr)
            c.drawArc(rect, deg - 20f, 40f, false, stroke)
        }
        stroke.alpha = 255

        // Health shows as red at the edges.
        val hurt = 1f - s.hp / 100f
        val pulse = if (s.timeSinceHit < 0.3f) (0.3f - s.timeSinceHit) * 2f else 0f
        val red = min(1f, hurt * 0.85f + pulse)
        if (red > 0.01f) { redVignette!!.alpha = (255 * red).toInt(); c.drawRect(0f, 0f, w, split, redVignette!!) }

        // Top strip: objective with a direction arrow, hostiles, squad.
        val top = topInset + 8f * d
        p.color = 0x8C000000.toInt()
        c.drawRect(0f, 0f, w, top + 44f * d, p)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 13f * d
        text.color = 0xFFE8C547.toInt()
        val obj = s.objective.ifEmpty { if (!s.intelTaken) "SECURE THE INTEL" else "EXTRACT" }
        c.save()
        c.translate(22f * d + sideInset, top + 10f * d)
        c.rotate(Math.toDegrees(s.objectiveAngle.toDouble()).toFloat())
        path.reset(); path.moveTo(0f, -8f * d); path.lineTo(6f * d, 6f * d); path.lineTo(0f, 3f * d); path.lineTo(-6f * d, 6f * d); path.close()
        p.color = 0xFFE8C547.toInt()
        c.drawPath(path, p)
        c.restore()
        val leftW = cx() - 36f * d - sideInset - 90f * d
        c.drawFitted(obj, 36f * d + sideInset, top + 14f * d, leftW, text)
        plain.textAlign = Paint.Align.LEFT
        plain.textSize = 11f * d
        plain.color = 0xB0FFFFFF.toInt()
        val sub = "%dm · %d:%02d".format(s.objectiveDist.toInt(), (s.time / 60).toInt(), (s.time % 60).toInt())
        c.drawText(sub, 36f * d + sideInset, top + 30f * d, plain)
        if (s.optional.isNotEmpty()) {
            // The optional objective after the distance and clock, smaller.
            val ox = 36f * d + sideInset + plain.measureText(sub) + 12f * d
            plain.color = if (s.radioCut) 0xFF8FD18F.toInt() else 0x99FFFFFF.toInt()
            plain.textSize = 10f * d
            c.drawFitted(s.optional, ox, top + 30f * d, cx() - 90f * d - ox, plain)
            plain.textSize = 11f * d
        }
        text.textAlign = Paint.Align.CENTER
        text.textSize = 15f * d
        text.color = 0xFFFFD65A.toInt()
        c.drawText("SCORE ${s.score}", cx(), top + 16f * d, text)
        text.textSize = 11f * d
        text.color = when (s.stealth) {
            Stealth.HIDDEN -> 0xFF8FD18F.toInt()
            Stealth.SUSPICIOUS -> 0xFFFFD65A.toInt()
            Stealth.SPOTTED -> 0xFFFF9A40.toInt()
            Stealth.ALARM -> if (sin(s.time * 6f) > 0f) 0xFFFF4A3A.toInt() else 0xFFB02A20.toInt()
        }
        c.drawText(s.stealth.label, cx(), top + 32f * d, text)
        text.textSize = 13f * d
        text.textAlign = Paint.Align.RIGHT
        text.color = 0xFFFF8A7A.toInt()
        c.drawText("HOSTILES ${s.hostilesLeft}", w - 12f * d - sideInset, top + 14f * d, text)
        text.textSize = 11f * d
        var x = w - 12f * d - sideInset
        for (m in s.squad.asReversed()) {
            text.color = if (m.alive) 0xFF8CC8FF.toInt() else 0x60FFFFFF
            val label = if (m.alive) "${m.name} ${m.hp}" else "${m.name} KIA"
            c.drawText(label, x, top + 30f * d, text)
            x -= text.measureText(label) + 10f * d
        }

        // Callouts.
        text.textAlign = Paint.Align.CENTER
        text.textSize = 14f * d
        var ty = top + 74f * d
        for ((msg, life) in s.toasts) {
            val a = min(1f, life / 0.4f)
            p.color = Color.argb((150 * a).toInt(), 0, 0, 0)
            val tw = text.measureText(msg)
            rect.set(cx() - tw / 2 - 10f * d, ty - 16f * d, cx() + tw / 2 + 10f * d, ty + 7f * d)
            c.drawRoundRect(rect, 6f * d, 6f * d, p)
            text.color = Color.argb((255 * a).toInt(), 255, 255, 255)
            c.drawText(msg, cx(), ty, text)
            ty += 28f * d
        }
        if (s.pickupName != null && s.alive) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 12f * d
            text.color = 0xDDFFFFFF.toInt()
            val info = "${s.pickupName} · ${s.pickupAmmo} × ${s.pickupAmmoType}"
            c.drawText(info, hx, hy + 62f * d, text)
            if (s.pickupFull) {
                text.color = 0xFFFF8A7A.toInt()
                c.drawText("AMMO FULL", hx, hy + 78f * d, text)
            }
        }
        if (s.reloading && s.alive) {
            text.textSize = 12f * d; text.color = 0xDDE8D9A8.toInt()
            c.drawText("RELOADING", hx, hy + 44f * d, text)
        } else if (s.mag == 0 && s.reserve > 0 && s.alive) {
            text.textSize = 12f * d; text.color = 0xFFFF6A5A.toInt()
            c.drawText("RELOAD", hx, hy + 44f * d, text)
        }
        if (s.whiteout > 0f) { p.color = Color.argb((255 * min(1f, s.whiteout)).toInt(), 255, 255, 255); c.drawRect(0f, 0f, w, split, p) }
        if (!s.alive) { p.color = Color.argb((200 * min(1f, s.deathTime / 1.5f)).toInt(), 20, 0, 0); c.drawRect(0f, 0f, w, split, p) }
    }

    /** Looking through a sniper scope: black all round a circle, with fine crosshairs and range ticks. */
    private fun drawScope(c: Canvas) {
        val w = width.toFloat()
        val r = split * 0.46f
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, w, split, Path.Direction.CW)
        path.addCircle(cx(), cy(), r, Path.Direction.CW)
        p.color = 0xFF050505.toInt()
        c.drawPath(path, p)
        path.fillType = Path.FillType.WINDING
        stroke.strokeWidth = 3f * d
        stroke.color = 0xFF050505.toInt()
        c.drawCircle(cx(), cy(), r, stroke)
        // Thick posts from the edge, fine lines in the middle.
        stroke.strokeWidth = 5f * d
        c.drawLine(cx() - r, cy(), cx() - r * 0.25f, cy(), stroke)
        c.drawLine(cx() + r * 0.25f, cy(), cx() + r, cy(), stroke)
        c.drawLine(cx(), cy() + r * 0.25f, cx(), cy() + r, stroke)
        stroke.strokeWidth = 1.2f * d
        c.drawLine(cx() - r * 0.25f, cy(), cx() + r * 0.25f, cy(), stroke)
        c.drawLine(cx(), cy() - r, cx(), cy() + r * 0.25f, stroke)
        for (i in 1..3) c.drawLine(cx() - 5f * d, cy() + i * r * 0.07f, cx() + 5f * d, cy() + i * r * 0.07f, stroke)
        p.color = 0xFFFF3A2A.toInt()
        c.drawCircle(cx(), cy(), 1.6f * d, p)
    }

    /** Cross, dot, circle or cross + dot, in the chosen colour; the cross and circle open up with spread. */
    private fun drawCrosshair(c: Canvas, s: HudSnapshot) {
        val col = settings.crosshairArgb
        val g = max(6f * d, s.crosshairGap)
        val l = 9f * d
        stroke.strokeWidth = 2f * d
        stroke.color = col
        p.color = col
        val style = settings.crosshairStyle
        if (style == 0 || style == 3) {
            c.drawLine(crossX - g - l, crossY, crossX - g, crossY, stroke)
            c.drawLine(crossX + g, crossY, crossX + g + l, crossY, stroke)
            c.drawLine(crossX, crossY - g - l, crossX, crossY - g, stroke)
            c.drawLine(crossX, crossY + g, crossX, crossY + g + l, stroke)
        }
        if (style == 2) c.drawCircle(crossX, crossY, g + 4f * d, stroke)
        val dot = when (style) { 1 -> 3f; 3 -> 2f; 2 -> 1.5f; else -> 1.5f }
        c.drawCircle(crossX, crossY, dot * d, p)
    }

    private fun drawControls(c: Canvas, s: HudSnapshot) {
        // Pause / settings button, top left under the objective.
        val top = topInset + 8f * d
        pauseButton.set(sideInset + 10f * d, top + 52f * d, sideInset + 46f * d, top + 88f * d)
        p.color = 0x70000000
        c.drawRoundRect(pauseButton, 8f * d, 8f * d, p)
        p.color = 0xDDFFFFFF.toInt()
        val bx = pauseButton.centerX()
        val by = pauseButton.centerY()
        c.drawRect(bx - 7f * d, by - 8f * d, bx - 3f * d, by + 8f * d, p)
        c.drawRect(bx + 3f * d, by - 8f * d, bx + 7f * d, by + 8f * d, p)
        // Everything else fades with the button opacity setting.
        val layer = c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * settings.buttonOpacity).toInt())
        drawPanel(c, s)
        c.restoreToCount(layer)
    }

    private fun drawPanel(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()

        // Move stick (it works anywhere on the lower left even when hidden).
        val showStick = when (settings.moveStick) {
            Settings.STICK_ALWAYS -> true
            Settings.STICK_WHILE_TOUCHING -> move.active
            else -> false
        }
        if (showStick) {
            p.color = if (move.active) 0x50000000 else 0x38000000
            c.drawCircle(move.baseX, move.baseY, move.radius, p)
            stroke.strokeWidth = 1.5f * d
            stroke.color = if (move.active) 0x70FFFFFF else 0x40FFFFFF
            c.drawCircle(move.baseX, move.baseY, move.radius, stroke)
            p.color = if (move.active) 0x80FFFFFF.toInt() else 0x30FFFFFF
            c.drawCircle(move.knobX, move.knobY, move.radius * 0.38f, p)
        }
        if (aim.active) {
            p.color = 0x40000000
            c.drawCircle(aim.baseX, aim.baseY, aim.radius, p)
            stroke.strokeWidth = 1.5f * d
            stroke.color = if (aimFiring) 0xC0FF6A50.toInt() else 0x70FFFFFF
            c.drawCircle(aim.baseX, aim.baseY, aim.radius, stroke)
            // Where the trigger starts.
            stroke.strokeWidth = 1f * d
            stroke.color = 0x38FFFFFF
            c.drawCircle(aim.baseX, aim.baseY, aim.radius * AIM_FIRE, stroke)
            p.color = if (aimFiring) 0xB0FF6A50.toInt() else 0x80FFFFFF.toInt()
            c.drawCircle(aim.knobX, aim.knobY, aim.radius * 0.38f, p)
        }
        if (!move.active && settings.moveStick == Settings.STICK_ALWAYS) {
            text.textAlign = Paint.Align.CENTER; text.textSize = move.radius * 0.16f; text.color = 0x50FFFFFF
            c.drawText("MOVE", move.homeX, move.homeY + move.radius + text.textSize * 1.3f, text)
            if (lookPointer < 0 && firePointer < 0 && !aim.active) c.drawText(if (settings.aimStick) "DRAG TO AIM · EDGE FIRES" else "DRAG TO LOOK", if (settings.leftHanded) w * 0.34f else w * 0.66f, height * 0.6f, text)
        }

        for (b in buttons) {
            b.pressed = max(0f, b.pressed - 0.08f)
            if (!visible(b, s.pickupCanSwap, s.canTakedown && s.alive, s.coverAvailable || s.inCover)) continue
            when (b.id) {
                Btn.TAKE -> {
                    rect.set(b.cx - b.w / 2, b.cy - b.r * 0.8f, b.cx + b.w / 2, b.cy + b.r * 0.8f)
                    p.color = if (b.pressed > 0f) 0xB0E8C547.toInt() else 0x80000000.toInt()
                    c.drawRoundRect(rect, b.r, b.r, p)
                    stroke.strokeWidth = 1.5f * d; stroke.color = 0xDDE8C547.toInt()
                    c.drawRoundRect(rect, b.r, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER; text.textSize = b.r * 0.42f; text.color = 0xFFE8C547.toInt()
                    c.drawText("TAKE ${s.pickupName}", b.cx, b.cy + text.textSize * 0.35f, text)
                }
                Btn.TAKEDOWN -> {
                    val pulse = 0.75f + 0.25f * sin(s.time * 7f)
                    p.color = if (b.pressed > 0f) 0xC0E8C547.toInt() else Color.argb((150 * pulse).toInt(), 20, 20, 20)
                    c.drawCircle(b.cx, b.cy, b.r, p)
                    stroke.strokeWidth = 2.5f * d; stroke.color = 0xFFE8C547.toInt()
                    c.drawCircle(b.cx, b.cy, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER; text.textSize = b.r * 0.27f; text.color = 0xFFE8C547.toInt()
                    c.drawText("TAKEDOWN", b.cx, b.cy + text.textSize * 0.35f, text)
                }
                Btn.SWITCH -> {
                    rect.set(b.cx - b.w / 2, b.cy - b.r * 0.85f, b.cx + b.w / 2, b.cy + b.r * 0.85f)
                    p.color = if (b.pressed > 0f) 0x70FFFFFF else 0x70000000
                    c.drawRoundRect(rect, b.r, b.r, p)
                    stroke.strokeWidth = 1.2f * d; stroke.color = 0x30FFFFFF
                    c.drawRoundRect(rect, b.r, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER
                    text.textSize = b.r * 0.5f; text.color = 0xFFE8D9A8.toInt()
                    c.drawText(s.weaponName, b.cx, b.cy - b.r * 0.08f, text)
                    text.textSize = b.r * 0.44f
                    text.color = if (s.mag == 0) 0xFFFF6A5A.toInt() else 0xCCFFFFFF.toInt()
                    c.drawText(if (s.melee) "—" else if (s.reloading) "RELOADING" else "${s.mag} / ${s.reserve}", b.cx, b.cy + b.r * 0.48f, text)
                }
                Btn.MODE -> {
                    rect.set(b.cx - b.w / 2, b.cy - b.r * 0.8f, b.cx + b.w / 2, b.cy + b.r * 0.8f)
                    p.color = when {
                        !s.canSwitchMode -> 0x30000000
                        b.pressed > 0f -> 0x70FFFFFF
                        else -> 0x70000000
                    }
                    c.drawRoundRect(rect, b.r, b.r, p)
                    stroke.color = if (s.canSwitchMode) 0x40FFFFFF else 0x14FFFFFF
                    c.drawRoundRect(rect, b.r, b.r, stroke)
                    text.textAlign = Paint.Align.CENTER; text.textSize = b.r * 0.42f
                    text.color = if (s.canSwitchMode) 0xFFE8D9A8.toInt() else 0x60FFFFFF
                    c.drawText(s.mode, b.cx, b.cy + text.textSize * 0.35f, text)
                }
                else -> {
                    val isFire = b.id == Btn.FIRE || b.id == Btn.FIRE2
                    val on = (b.id == Btn.CROUCH && (s.crouch || s.prone)) || (b.id == Btn.ADS && s.ads) || (b.id == Btn.COVER && s.inCover) ||
                        (b.id == Btn.FIRE && firePointer >= 0) || (b.id == Btn.FIRE2 && firePointer2 >= 0)
                    val empty = (b.id == Btn.FRAG && s.frags == 0) || (b.id == Btn.FLASH && s.flashes == 0)
                    p.color = when {
                        isFire -> if (on) 0xA0FF4A3A.toInt() else 0x60801A14
                        on -> 0x80A08A50.toInt()
                        b.pressed > 0f -> 0x70FFFFFF
                        else -> 0x70000000
                    }
                    c.drawCircle(b.cx, b.cy, b.r, p)
                    stroke.strokeWidth = 1.5f * d
                    stroke.color = when {
                        isFire -> 0xA0FF6A5A.toInt()
                        on -> 0xDDE8D9A8.toInt()
                        else -> 0x60FFFFFF
                    }
                    c.drawCircle(b.cx, b.cy, b.r, stroke)
                    if (b.id == Btn.RELOAD && s.reloading) {
                        stroke.color = 0xFFE8D9A8.toInt(); stroke.strokeWidth = 3f * d
                        rect.set(b.cx - b.r, b.cy - b.r, b.cx + b.r, b.cy + b.r)
                        c.drawArc(rect, -90f, 360f * s.reloadProgress, false, stroke)
                    }
                    text.textAlign = Paint.Align.CENTER
                    text.textSize = if (isFire) b.r * 0.3f else b.r * 0.36f
                    text.color = if (empty) 0x50FFFFFF else 0xDDFFFFFF.toInt()
                    val label = when (b.id) {
                        Btn.FIRE, Btn.FIRE2 -> "FIRE"
                        Btn.ADS -> "AIM"
                        Btn.RELOAD -> "RELOAD"
                        Btn.COVER -> if (s.inCover) "IN COVER" else "COVER"
                        Btn.CROUCH -> when {
                            s.prone -> "PRONE"
                            s.crouch -> "CROUCHED"
                            else -> "CROUCH"
                        }
                        Btn.FRAG -> "${s.tac1} ${s.frags}"
                        Btn.FLASH -> "${s.tac2} ${s.flashes}"
                        else -> ""
                    }
                    c.drawText(label, b.cx, b.cy + text.textSize * 0.35f, text)
                }
            }
        }
    }

    private fun drawTitle(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.color = 0x99000000.toInt()
        c.drawRect(0f, 0f, w, h, p)
        text.textAlign = Paint.Align.CENTER
        text.color = 0xFFE8D9A8.toInt()
        text.textSize = 46f * d
        text.letterSpacing = 0.18f
        c.drawText("BREACH LINE", w / 2, h * 0.17f + topInset, text)
        text.letterSpacing = 0.06f

        // The campaign mission, with arrows to choose another.
        val lv = Campaign.level(settings.level)
        val ly = h * 0.17f + topInset + 40f * d
        val arrow = 40f * d
        val half = min(230f * d, w / 2 - arrow - 24f * d)
        titlePrev.set(w / 2 - half - arrow, ly - 8f * d, w / 2 - half, ly + 32f * d)
        titleNext.set(w / 2 + half, ly - 8f * d, w / 2 + half + arrow, ly + 32f * d)
        val many = Campaign.levels.size > 1
        if (many) for ((r, label) in listOf(titlePrev to "‹", titleNext to "›")) {
            p.color = 0x40FFFFFF
            c.drawRoundRect(r, 10f * d, 10f * d, p)
            text.textSize = 22f * d
            text.color = Color.WHITE
            c.drawText(label, r.centerX(), r.centerY() + 8f * d, text)
        }
        text.textSize = 16f * d
        text.letterSpacing = 0.12f
        text.color = 0xFFE8C547.toInt()
        c.drawFitted("LEVEL ${lv.number} · OPERATION ${lv.operation}", w / 2, ly + 10f * d, half * 2f - 16f * d, text)
        plain.textAlign = Paint.Align.CENTER
        plain.letterSpacing = 0.04f
        plain.textSize = 11.5f * d
        plain.color = 0xB0FFFFFF.toInt()
        val done = if (lv.number in settings.completed) "  ·  COMPLETED ✓" else ""
        c.drawFitted(lv.location.uppercase() + done, w / 2, ly + 27f * d, half * 2f - 16f * d, plain)
        plain.letterSpacing = 0.02f
        plain.textSize = 13.5f * d
        var y = ly + 56f * d
        for (l in lv.briefing) {
            plain.color = 0xDDFFFFFF.toInt()
            c.drawFitted(l, w / 2, y, w - 2f * sideInset - 40f * d, plain)
            y += 19f * d
        }
        plain.color = 0xFFE8C547.toInt()
        c.drawFitted("Slip through unseen, or go in loud: your call. Wear headphones.", w / 2, y + 8f * d, w - 2f * sideInset - 40f * d, plain)
        val controlsY = maxOf(h * 0.75f, y + 30f * d)
        plain.color = 0x90FFFFFF.toInt()
        plain.textSize = 12f * d
        if (controlsY < h * 0.8f - 6f * d) c.drawFitted("LEFT THUMB: MOVE  ·  RIGHT THUMB: LOOK (ALL DIRECTIONS) + FIRE", w / 2, controlsY, w - 2f * sideInset - 40f * d, plain)
        // Deploy with the squad, or alone.
        val bw = 170f * d
        val bh = 46f * d
        val by = h * 0.8f
        titleSquad.set(w / 2 - bw - 8f * d, by, w / 2 - 8f * d, by + bh)
        titleSolo.set(w / 2 + 8f * d, by, w / 2 + bw + 8f * d, by + bh)
        val blink = 0.55f + 0.45f * sin(s.screenTime * 3.5f)
        for ((r, label, sel) in listOf(Triple(titleSquad, "DEPLOY WITH SQUAD", !settings.solo), Triple(titleSolo, "GO SOLO", settings.solo))) {
            p.color = if (sel) Color.argb((70 + 60 * blink).toInt(), 232, 217, 168) else 0x50000000
            c.drawRoundRect(r, 10f * d, 10f * d, p)
            stroke.strokeWidth = 1.5f * d
            stroke.color = if (sel) 0xFFE8D9A8.toInt() else 0x80FFFFFF.toInt()
            c.drawRoundRect(r, 10f * d, 10f * d, stroke)
            text.textSize = 14f * d
            text.letterSpacing = 0.14f
            text.color = Color.WHITE
            c.drawText(label, r.centerX(), r.centerY() + 5f * d, text)
        }
        titleSettings.set(sideInset + 14f * d, h - 54f * d, sideInset + 140f * d, h - 14f * d)
        p.color = 0x50FFFFFF
        c.drawRoundRect(titleSettings, 10f * d, 10f * d, p)
        text.textSize = 14f * d
        text.letterSpacing = 0.12f
        text.color = Color.WHITE
        c.drawText("SETTINGS", titleSettings.centerX(), titleSettings.centerY() + 5f * d, text)
        // Loadout, with what you're carrying.
        val lo = loadoutPanel.loadout
        titleLoadout.set(w - sideInset - 230f * d, h - 62f * d, w - sideInset - 14f * d, h - 14f * d)
        p.color = 0x50FFFFFF
        c.drawRoundRect(titleLoadout, 10f * d, 10f * d, p)
        text.textSize = 14f * d
        text.color = Color.WHITE
        c.drawText("LOADOUT", titleLoadout.centerX(), titleLoadout.top + 20f * d, text)
        plain.textAlign = Paint.Align.CENTER
        plain.textSize = 10f * d
        plain.letterSpacing = 0.02f
        plain.color = 0xFFE8C547.toInt()
        c.drawText("${lo.primary.weapon.name} · ${lo.secondary.weapon.name} · ${lo.tactical1.label} / ${lo.tactical2.label}",
            titleLoadout.centerX(), titleLoadout.top + 37f * d, plain)
        text.letterSpacing = 0.06f
    }

    private fun drawEnd(c: Canvas, s: HudSnapshot) {
        val w = width.toFloat()
        val a = min(1f, s.screenTime / 0.5f)
        p.color = Color.argb((215 * a).toInt(), 5, 7, 10)
        c.drawRect(0f, 0f, w, height.toFloat(), p)
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0.16f
        text.textSize = 34f * d
        text.color = if (s.won) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
        val top = height * 0.13f + topInset
        c.drawText(if (s.won) "MISSION COMPLETE" else "K.I.A.", w / 2, top, text)
        if (s.operation.isNotEmpty()) {
            plain.textAlign = Paint.Align.CENTER
            plain.textSize = 12f * d
            plain.letterSpacing = 0.14f
            plain.color = 0x99FFFFFF.toInt()
            c.drawText("LEVEL ${s.levelNumber} · OPERATION ${s.operation}", w / 2, top + 18f * d, plain)
        }
        val z = s.zoneHits
        val rows = listOf(
            "SCORE" to "${s.score}",
            "TIME" to "%d:%02d".format((s.time / 60).toInt(), (s.time % 60).toInt()),
            "KILLS (SQUAD)" to "${s.kills}  (${s.squadKills})",
            "DAMAGE DEALT" to "${s.damageDealt}",
            "HITS: HEAD · BODY · ARMS · LEGS" to "${z[0]} · ${z[1]} · ${z[2]} · ${z[3]}",
            "ACCURACY" to "${s.accuracy}%",
            "SPOTTED · ALARM" to "${s.alerts} · ${if (s.alarmRaised) "RAISED" else "NEVER RAISED"}",
            "TAKEDOWNS · UNAWARE" to "${s.takedowns} · ${s.unawareKills}",
            (if (s.solo) "SOLO · INTEL" else "SQUAD ALIVE · INTEL") to
                "${if (s.solo) "" else "${s.squadAlive}/${s.squadTotal} · "}${if (s.intelTaken) "SECURED" else "LOST"}",
        ) + (if (s.hasRadio) listOf("OPTIONAL: RADIO" to if (s.radioCut) "CUT" else "LEFT WORKING") else emptyList())
        plain.textSize = 16f * d
        plain.letterSpacing = 0.08f
        var y = top + 44f * d
        for ((k, v) in rows) {
            plain.textAlign = Paint.Align.LEFT; plain.color = 0x99FFFFFF.toInt()
            c.drawText(k, w / 2 - 210f * d, y, plain)
            plain.textAlign = Paint.Align.RIGHT; plain.color = Color.WHITE
            c.drawText(v, w / 2 + 210f * d, y, plain)
            y += 19.5f * d
        }
        if (s.won) {
            // One star for finishing, one for never letting the alarm go off, one for never being seen.
            val stars = 1 + (if (!s.alarmRaised) 1 else 0) + (if (s.alerts == 0) 1 else 0)
            text.textSize = 30f * d; text.color = 0xFFE8C547.toInt()
            val style = when {
                s.alerts == 0 -> "GHOST"
                !s.alarmRaised -> "SHADOW"
                else -> "ASSAULT"
            }
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars) + "  $style", w / 2, y + 22f * d, text)
        }
        if (s.screenTime > 1.2f) {
            val blink = 0.55f + 0.45f * sin(s.screenTime * 3.5f)
            text.textSize = 15f * d; text.letterSpacing = 0.18f
            text.color = Color.argb((255 * blink).toInt(), 232, 217, 168)
            val next = s.nextOperation
            c.drawFitted(if (s.won && next != null) "TAP: NEXT · $next" else "TAP TO REDEPLOY", w / 2, height * 0.95f, w - 40f * d, text)
        }
        text.letterSpacing = 0.06f
        plain.letterSpacing = 0f
        stroke.strokeCap = Paint.Cap.BUTT
    }
}
