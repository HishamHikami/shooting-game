package com.breachline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.roundToInt

/** Player preferences, kept on the phone between sessions. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** How far the view turns for a drag across the screen. Walking speed is never affected. */
    var lookSensitivity = 1f
    /** Turn speed while aiming down sights, relative to the normal look speed. */
    var aimSensitivity = 0.5f
    /** Up/down turn speed relative to left/right. */
    var verticalSensitivity = 0.8f
    var invertLook = false
    var buttonSize = 1f
    var buttonOpacity = 0.85f
    var moveStick = STICK_ALWAYS
    /** When hidden, double-tap the look area to aim down sights. */
    var showAimButton = true

    init { load() }

    fun load() {
        lookSensitivity = prefs.getFloat("look", 1f)
        aimSensitivity = prefs.getFloat("aim", 0.5f)
        verticalSensitivity = prefs.getFloat("vertical", 0.8f)
        invertLook = prefs.getBoolean("invert", false)
        buttonSize = prefs.getFloat("size", 1f)
        buttonOpacity = prefs.getFloat("opacity", 0.85f)
        moveStick = prefs.getInt("stick", STICK_ALWAYS)
        showAimButton = prefs.getBoolean("aimButton", true)
    }

    fun save() {
        prefs.edit()
            .putFloat("look", lookSensitivity).putFloat("aim", aimSensitivity).putFloat("vertical", verticalSensitivity)
            .putBoolean("invert", invertLook).putFloat("size", buttonSize).putFloat("opacity", buttonOpacity)
            .putInt("stick", moveStick).putBoolean("aimButton", showAimButton)
            .apply()
    }

    fun reset() {
        lookSensitivity = 1f; aimSensitivity = 0.5f; verticalSensitivity = 0.8f; invertLook = false
        buttonSize = 1f; buttonOpacity = 0.85f; moveStick = STICK_ALWAYS; showAimButton = true
    }

    companion object {
        const val STICK_ALWAYS = 0
        const val STICK_WHILE_TOUCHING = 1
        const val STICK_HIDDEN = 2
    }
}

/** The settings screen: sliders on the left, options on the right. Drawn over the paused game. */
class SettingsPanel(private val settings: Settings, private val density: Float, private val onChanged: () -> Unit) {
    private class Slider(val label: String, val min: Float, val max: Float, val get: () -> Float, val set: (Float) -> Unit, val format: (Float) -> String) {
        val track = RectF()
    }

    private class Option(val label: String, val value: () -> String, val tap: () -> Unit) {
        val box = RectF()
    }

    private val sliders = listOf(
        Slider("LOOK SENSITIVITY", 0.3f, 3f, { settings.lookSensitivity }, { settings.lookSensitivity = it }, { "×%.1f".format(it) }),
        Slider("AIM-DOWN-SIGHTS SENSITIVITY", 0.2f, 1.5f, { settings.aimSensitivity }, { settings.aimSensitivity = it }, { "×%.2f".format(it) }),
        Slider("UP / DOWN SENSITIVITY", 0.3f, 1.5f, { settings.verticalSensitivity }, { settings.verticalSensitivity = it }, { "×%.1f".format(it) }),
        Slider("BUTTON SIZE", 0.7f, 1.5f, { settings.buttonSize }, { settings.buttonSize = it }, { "${(it * 100).roundToInt()}%" }),
        Slider("BUTTON OPACITY", 0.3f, 1f, { settings.buttonOpacity }, { settings.buttonOpacity = it }, { "${(it * 100).roundToInt()}%" }),
    )

    private val options = listOf(
        Option("INVERT UP / DOWN", { if (settings.invertLook) "ON" else "OFF" }) { settings.invertLook = !settings.invertLook },
        Option("MOVE STICK", {
            when (settings.moveStick) {
                Settings.STICK_ALWAYS -> "SHOW"
                Settings.STICK_WHILE_TOUCHING -> "WHEN TOUCHING"
                else -> "HIDDEN"
            }
        }) { settings.moveStick = (settings.moveStick + 1) % 3 },
        Option("AIM BUTTON", { if (settings.showAimButton) "SHOW" else "HIDDEN · DOUBLE-TAP" }) { settings.showAimButton = !settings.showAimButton },
    )

    private val reset = RectF()
    private val done = RectF()
    private var dragging: Slider? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.06f
    }

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float) {
        val d = density
        p.color = 0xE0080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 22f * d
        text.color = 0xFFE8D9A8.toInt()
        val left = w * 0.06f
        val top = topInset + 34f * d
        c.drawText("SETTINGS", left, top, text)
        text.textSize = 11f * d
        text.color = 0x99FFFFFF.toInt()
        c.drawText("Walking speed never changes; these only affect looking, aiming and the controls.", left, top + 18f * d, text)

        // Sliders.
        val colW = w * 0.46f
        var y = top + 50f * d
        val rowH = (h - y - 70f * d) / sliders.size
        for (s in sliders) {
            text.textSize = 12f * d
            text.color = 0xDDFFFFFF.toInt()
            text.textAlign = Paint.Align.LEFT
            c.drawText(s.label, left, y, text)
            text.textAlign = Paint.Align.RIGHT
            text.color = 0xFFE8C547.toInt()
            c.drawText(s.format(s.get()), left + colW, y, text)
            s.track.set(left, y + 10f * d, left + colW, y + 16f * d)
            p.color = 0x40FFFFFF
            c.drawRoundRect(s.track, 3f * d, 3f * d, p)
            val k = (s.get() - s.min) / (s.max - s.min)
            p.color = 0xFFE8C547.toInt()
            c.drawRoundRect(RectF(s.track.left, s.track.top, s.track.left + s.track.width() * k, s.track.bottom), 3f * d, 3f * d, p)
            c.drawCircle(s.track.left + s.track.width() * k, s.track.centerY(), 9f * d, p)
            y += rowH
        }

        // Options.
        val ox = w * 0.58f
        val ow = w * 0.36f
        var oy = top + 40f * d
        for (o in options) {
            o.box.set(ox, oy, ox + ow, oy + 40f * d)
            p.color = 0x30FFFFFF
            c.drawRoundRect(o.box, 8f * d, 8f * d, p)
            text.textSize = 12f * d
            text.textAlign = Paint.Align.LEFT
            text.color = 0xDDFFFFFF.toInt()
            c.drawText(o.label, ox + 12f * d, o.box.centerY() + 4f * d, text)
            text.textAlign = Paint.Align.RIGHT
            text.color = 0xFFE8C547.toInt()
            c.drawText(o.value(), ox + ow - 12f * d, o.box.centerY() + 4f * d, text)
            oy += 50f * d
        }
        text.textSize = 10f * d
        text.textAlign = Paint.Align.LEFT
        text.color = 0x80FFFFFF.toInt()
        c.drawText("Tap an option to change it. The move stick still works when hidden:", ox, oy + 6f * d, text)
        c.drawText("touch anywhere on the lower left to move.", ox, oy + 20f * d, text)

        // Buttons.
        val by = h - 50f * d
        reset.set(ox, by, ox + ow * 0.45f, by + 38f * d)
        done.set(ox + ow * 0.55f, by, ox + ow, by + 38f * d)
        p.color = 0x30FFFFFF
        c.drawRoundRect(reset, 10f * d, 10f * d, p)
        p.color = 0xFFE8C547.toInt()
        c.drawRoundRect(done, 10f * d, 10f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 14f * d
        text.color = Color.WHITE
        c.drawText("RESET", reset.centerX(), reset.centerY() + 5f * d, text)
        text.color = 0xFF101010.toInt()
        c.drawText("DONE", done.centerX(), done.centerY() + 5f * d, text)
    }

    /** Returns true when the player closes the screen. */
    fun onTouch(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = sliders.firstOrNull { x in it.track.left - 12f * density..it.track.right + 12f * density && abs(y - it.track.centerY()) < 22f * density }
                dragging?.let { slide(it, x) }
            }
            MotionEvent.ACTION_MOVE -> dragging?.let { slide(it, x) }
            MotionEvent.ACTION_UP -> {
                if (dragging != null) { dragging = null; settings.save(); return false }
                options.firstOrNull { it.box.contains(x, y) }?.let { it.tap(); changed() }
                if (reset.contains(x, y)) { settings.reset(); changed() }
                if (done.contains(x, y)) { settings.save(); return true }
            }
        }
        return false
    }

    private fun slide(s: Slider, x: Float) {
        val k = ((x - s.track.left) / s.track.width()).coerceIn(0f, 1f)
        s.set(s.min + (s.max - s.min) * k)
        onChanged()
    }

    private fun changed() {
        settings.save()
        onChanged()
    }
}
