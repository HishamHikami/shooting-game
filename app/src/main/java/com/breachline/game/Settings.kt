package com.breachline.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import kotlin.math.min
import kotlin.math.roundToInt

/** Player preferences, kept on the phone between sessions. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // Controls. Walking speed is never affected by any of these.
    var lookSensitivity = 1f
    var aimSensitivity = 0.5f
    var verticalSensitivity = 0.8f
    var invertLook = false
    var aimMode = AIM_TOGGLE
    var crouchMode = CROUCH_TAP_AND_HOLD
    var leftHanded = false
    var extraFire = false
    var moveStick = STICK_ALWAYS
    var showAimButton = true
    var buttonSize = 1f
    var buttonOpacity = 0.85f
    /** Custom button positions as fractions of the screen, by control name. */
    val layout = HashMap<String, Pair<Float, Float>>()

    // View.
    /** Metres of the map from the top of the screen to the bottom (smaller = closer in). */
    var zoom = 10f
    /** The map turns so you always face up the screen (otherwise north stays up). */
    var mapRotates = false
    /** Twin-stick aiming: a second stick on the right points you, and fires when pushed to the edge. */
    var aimStick = false
    var crosshairStyle = 0
    var crosshairColor = 0
    var damageNumbers = true
    var scorePopups = true
    var graphics = GFX_HIGH
    var frameRate = FPS_60

    // Audio.
    var effectsVolume = 1f
    var voiceVolume = 1f
    var footstepVolume = 1f
    var vibration = VIBRATE_LIGHT

    // Game.
    var difficulty = 1
    /** Play without teammates (chosen on the title screen, remembered). */
    var solo = false
    /** The loadout, encoded (see Loadout.encode). */
    var loadout = ""
    /** Each weapon's attachments, as customized, whether or not it's equipped (see Build.encode). */
    var builds = ""
    /** The campaign mission chosen on the title screen, and the ones finished. */
    var level = 1
    val completed = HashSet<Int>()

    init { load() }

    fun load() {
        lookSensitivity = prefs.getFloat("look", 1f)
        aimSensitivity = prefs.getFloat("aim", 0.5f)
        verticalSensitivity = prefs.getFloat("vertical", 0.8f)
        invertLook = prefs.getBoolean("invert", false)
        aimMode = prefs.getInt("aimMode", AIM_TOGGLE)
        crouchMode = prefs.getInt("crouchMode", CROUCH_TAP_AND_HOLD)
        leftHanded = prefs.getBoolean("leftHanded", false)
        extraFire = prefs.getBoolean("extraFire", false)
        moveStick = prefs.getInt("stick", STICK_ALWAYS)
        showAimButton = prefs.getBoolean("aimButton", true)
        buttonSize = prefs.getFloat("size", 1f)
        buttonOpacity = prefs.getFloat("opacity", 0.85f)
        layout.clear()
        prefs.getString("layout", "")!!.split(';').filter { it.contains(':') }.forEach {
            val (k, v) = it.split(':')
            val (x, y) = v.split(',')
            layout[k] = x.toFloat() to y.toFloat()
        }
        zoom = prefs.getFloat("zoom", 10f)
        mapRotates = prefs.getBoolean("mapRotates", false)
        aimStick = prefs.getBoolean("aimStick", false)
        crosshairStyle = prefs.getInt("crossStyle", 0)
        crosshairColor = prefs.getInt("crossColor", 0)
        damageNumbers = prefs.getBoolean("dmgNumbers", true)
        scorePopups = prefs.getBoolean("popups", true)
        graphics = prefs.getInt("graphics", GFX_HIGH)
        frameRate = prefs.getInt("fps", FPS_60)
        effectsVolume = prefs.getFloat("volFx", 1f)
        voiceVolume = prefs.getFloat("volVoice", 1f)
        footstepVolume = prefs.getFloat("volSteps", 1f)
        vibration = prefs.getInt("vibration", VIBRATE_LIGHT)
        difficulty = prefs.getInt("difficulty", 1)
        solo = prefs.getBoolean("solo", false)
        loadout = prefs.getString("loadout", "") ?: ""
        builds = prefs.getString("builds", "") ?: ""
        level = prefs.getInt("level", 1)
        completed.clear()
        prefs.getString("completed", "")!!.split(',').mapNotNull { it.toIntOrNull() }.forEach { completed.add(it) }
    }

    fun save() {
        prefs.edit()
            .putFloat("look", lookSensitivity).putFloat("aim", aimSensitivity).putFloat("vertical", verticalSensitivity)
            .putBoolean("invert", invertLook).putInt("aimMode", aimMode).putInt("crouchMode", crouchMode)
            .putBoolean("leftHanded", leftHanded).putBoolean("extraFire", extraFire)
            .putInt("stick", moveStick).putBoolean("aimButton", showAimButton)
            .putFloat("size", buttonSize).putFloat("opacity", buttonOpacity)
            .putString("layout", layout.entries.joinToString(";") { "${it.key}:${it.value.first},${it.value.second}" })
            .putFloat("zoom", zoom).putBoolean("mapRotates", mapRotates).putBoolean("aimStick", aimStick).putInt("crossStyle", crosshairStyle).putInt("crossColor", crosshairColor)
            .putBoolean("dmgNumbers", damageNumbers).putBoolean("popups", scorePopups)
            .putInt("graphics", graphics).putInt("fps", frameRate)
            .putFloat("volFx", effectsVolume).putFloat("volVoice", voiceVolume).putFloat("volSteps", footstepVolume)
            .putInt("vibration", vibration).putInt("difficulty", difficulty).putBoolean("solo", solo).putString("loadout", loadout).putString("builds", builds)
            .putInt("level", level).putString("completed", completed.joinToString(","))
            .apply()
    }

    fun resetControls() {
        lookSensitivity = 1f; aimSensitivity = 0.5f; verticalSensitivity = 0.8f; invertLook = false
        aimMode = AIM_TOGGLE; crouchMode = CROUCH_TAP_AND_HOLD; leftHanded = false; extraFire = false
        moveStick = STICK_ALWAYS; showAimButton = true; buttonSize = 1f; buttonOpacity = 0.85f
        layout.clear()
    }

    fun resetView() {
        zoom = 10f; mapRotates = false; aimStick = false; crosshairStyle = 0; crosshairColor = 0; damageNumbers = true; scorePopups = true
        graphics = GFX_HIGH; frameRate = FPS_60
    }

    fun resetAudio() { effectsVolume = 1f; voiceVolume = 1f; footstepVolume = 1f; vibration = VIBRATE_LIGHT }

    fun resetGame() { difficulty = 1 }

    val crosshairArgb: Int
        get() = CROSSHAIR_COLORS[crosshairColor.coerceIn(0, CROSSHAIR_COLORS.size - 1)]

    companion object {
        const val STICK_ALWAYS = 0
        const val STICK_WHILE_TOUCHING = 1
        const val STICK_HIDDEN = 2
        const val AIM_TOGGLE = 0
        const val AIM_HOLD = 1
        /** Tap toggles crouch, holding goes prone (and stays prone). */
        const val CROUCH_TAP_AND_HOLD = 0
        const val CROUCH_TAP = 1
        const val CROUCH_HOLD = 2
        const val GFX_LOW = 0
        const val GFX_MEDIUM = 1
        const val GFX_HIGH = 2
        const val FPS_30 = 0
        const val FPS_60 = 1
        const val FPS_MAX = 2
        const val VIBRATE_OFF = 0
        const val VIBRATE_LIGHT = 1
        const val VIBRATE_STRONG = 2
        val CROSSHAIR_STYLES = listOf("CROSS", "DOT", "CIRCLE", "CROSS + DOT")
        val CROSSHAIR_COLOR_NAMES = listOf("WHITE", "GREEN", "RED", "YELLOW", "CYAN")
        val CROSSHAIR_COLORS = intArrayOf(0xEEFFFFFF.toInt(), 0xEE4CFF6A.toInt(), 0xEEFF4A3A.toInt(), 0xEEFFE04A.toInt(), 0xEE4AE8FF.toInt())
        val DIFFICULTIES = listOf("EASY", "NORMAL", "HARD")
    }
}

/** The settings screen: tabs along the top, two columns of sliders and options. Drawn over the paused game. */
class SettingsPanel(
    private val settings: Settings,
    private val baseDensity: Float,
    private val onChanged: () -> Unit,
    private val onEditLayout: () -> Unit,
) {
    private abstract class Item(val label: String) { val box = RectF() }

    private class Slider(label: String, val min: Float, val max: Float, val get: () -> Float, val set: (Float) -> Unit, val format: (Float) -> String) : Item(label)

    private class Choice(label: String, val options: List<String>, val get: () -> Int, val set: (Int) -> Unit) : Item(label)

    private class Action(label: String, val run: () -> Unit) : Item(label)

    private fun toggle(label: String, get: () -> Boolean, set: (Boolean) -> Unit, on: String = "ON", off: String = "OFF") =
        Choice(label, listOf(off, on), { if (get()) 1 else 0 }) { set(it == 1) }

    private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

    private val tabs: List<Pair<String, List<Item>>> = listOf(
        "CONTROLS" to listOf(
            Slider("LOOK SENSITIVITY", 0.3f, 3f, { settings.lookSensitivity }, { settings.lookSensitivity = it }, { "×%.1f".format(it) }),
            Slider("AIM-DOWN-SIGHTS SENSITIVITY", 0.2f, 1.5f, { settings.aimSensitivity }, { settings.aimSensitivity = it }, { "×%.2f".format(it) }),
            Slider("UP / DOWN SENSITIVITY", 0.3f, 1.5f, { settings.verticalSensitivity }, { settings.verticalSensitivity = it }, { "×%.1f".format(it) }),
            Slider("BUTTON SIZE", 0.7f, 1.5f, { settings.buttonSize }, { settings.buttonSize = it }, ::pct),
            Slider("BUTTON OPACITY", 0.3f, 1f, { settings.buttonOpacity }, { settings.buttonOpacity = it }, ::pct),
            Action("EDIT BUTTON LAYOUT  ›") { onEditLayout() },
            toggle("INVERT UP / DOWN", { settings.invertLook }, { settings.invertLook = it }),
            Choice("AIM BUTTON", listOf("TAP TO TOGGLE", "HOLD TO AIM"), { settings.aimMode }) { settings.aimMode = it },
            Choice("CROUCH BUTTON", listOf("TAP: CROUCH · HOLD: PRONE", "TAP TO TOGGLE CROUCH", "HOLD TO CROUCH"), { settings.crouchMode }) { settings.crouchMode = it },
            toggle("LEFT-HANDED LAYOUT", { settings.leftHanded }, { settings.leftHanded = it; settings.layout.clear() }),
            toggle("EXTRA FIRE BUTTON", { settings.extraFire }, { settings.extraFire = it }),
            Choice("AIMING", listOf("DRAG TO TURN", "AIM STICK"), { if (settings.aimStick) 1 else 0 }) { settings.aimStick = it == 1 },
            Choice("MOVE STICK", listOf("SHOW", "WHEN TOUCHING", "HIDDEN"), { settings.moveStick }) { settings.moveStick = it },
            toggle("AIM BUTTON VISIBLE", { settings.showAimButton }, { settings.showAimButton = it }, on = "SHOW", off = "HIDDEN · DOUBLE-TAP"),
        ),
        "VIEW" to listOf(
            Slider("MAP ZOOM (METRES TOP TO BOTTOM)", 8f, 18f, { settings.zoom }, { settings.zoom = it }, { "${it.roundToInt()} m" }),
            Choice("MAP", listOf("NORTH UP", "TURNS WITH YOU"), { if (settings.mapRotates) 1 else 0 }) { settings.mapRotates = it == 1 },
            Choice("CROSSHAIR", Settings.CROSSHAIR_STYLES, { settings.crosshairStyle }) { settings.crosshairStyle = it },
            Choice("CROSSHAIR COLOUR", Settings.CROSSHAIR_COLOR_NAMES, { settings.crosshairColor }) { settings.crosshairColor = it },
            toggle("DAMAGE NUMBERS", { settings.damageNumbers }, { settings.damageNumbers = it }),
            toggle("SCORE POPUPS", { settings.scorePopups }, { settings.scorePopups = it }),
            Choice("GRAPHICS QUALITY", listOf("LOW", "MEDIUM", "HIGH"), { settings.graphics }) { settings.graphics = it },
            Choice("FRAME RATE", listOf("30 FPS", "60 FPS", "MAX"), { settings.frameRate }) { settings.frameRate = it },
        ),
        "AUDIO" to listOf(
            Slider("EFFECTS VOLUME", 0f, 1f, { settings.effectsVolume }, { settings.effectsVolume = it }, ::pct),
            Slider("VOICES VOLUME", 0f, 1f, { settings.voiceVolume }, { settings.voiceVolume = it }, ::pct),
            Slider("FOOTSTEPS VOLUME", 0f, 1f, { settings.footstepVolume }, { settings.footstepVolume = it }, ::pct),
            Choice("VIBRATION", listOf("OFF", "LIGHT", "STRONG"), { settings.vibration }) { settings.vibration = it },
        ),
        "GAME" to listOf(
            Choice("DIFFICULTY (NEXT MISSION)", Settings.DIFFICULTIES, { settings.difficulty }) { settings.difficulty = it },
            Choice("TEAM (NEXT MISSION)", listOf("WITH SQUAD", "SOLO"), { if (settings.solo) 1 else 0 }) { settings.solo = it == 1 },
        ),
    )

    /** dp → pixels for this screen, shrunk to fit small screens (see [menuScale]). */
    private var density = baseDensity
    private var tab = 0
    private val tabBoxes = tabs.map { RectF() }
    private val reset = RectF()
    private val done = RectF()
    private var dragging: Slider? = null

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.05f
    }
    private val fill = RectF()

    private val hint = mapOf(
        "GAME" to listOf(
            "EASY: enemies miss more, react slower, hit softer, and a headshot won't kill you.",
            "NORMAL: as designed.  HARD: sharper, faster enemies that hit harder.",
        ),
        "CONTROLS" to listOf("The move stick still works when hidden: touch the lower left (or right, left-handed)."),
    )

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float) {
        density = menuScale(baseDensity, w, h)
        val d = density
        p.color = 0xF2080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        val left = w * 0.05f
        val top = topInset + 30f * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("SETTINGS", left, top, text)

        // Tabs, after the title, shrunk together if a wide font would push them off the screen.
        var tx = left + maxOf(130f * d, text.measureText("SETTINGS") + 20f * d)
        text.textSize = 12f * d
        val tabsW = tabs.sumOf { (text.measureText(it.first) + 34f * d).toDouble() }.toFloat()
        if (tabsW > w - left - tx) text.textSize *= ((w - left - tx) / tabsW).coerceAtLeast(0.7f)
        for ((i, t) in tabs.withIndex()) {
            val tw = text.measureText(t.first) + 26f * d
            tabBoxes[i].set(tx, top - 20f * d, tx + tw, top + 6f * d)
            p.color = if (i == tab) 0xFFE8C547.toInt() else 0x30FFFFFF
            c.drawRoundRect(tabBoxes[i], 13f * d, 13f * d, p)
            text.textAlign = Paint.Align.CENTER
            text.color = if (i == tab) 0xFF101010.toInt() else 0xDDFFFFFF.toInt()
            c.drawText(t.first, tabBoxes[i].centerX(), tabBoxes[i].centerY() + 4f * d, text)
            tx += tw + 8f * d
        }

        // Items in two columns.
        val items = tabs[tab].second
        val perCol = (items.size + 1) / 2
        val colW = w * 0.42f
        val gap = w * 0.06f
        val y0 = top + 22f * d
        val footer = h - 52f * d
        val rowH = ((footer - y0 - 18f * d) / maxOf(perCol, 5)).coerceAtMost(54f * d)
        for ((i, item) in items.withIndex()) {
            val col = i / perCol
            val row = i % perCol
            val x = left + col * (colW + gap)
            val y = y0 + row * rowH
            item.box.set(x, y, x + colW, y + rowH - 6f * d)
            drawItem(c, item)
        }
        hint[tabs[tab].first]?.let { lines ->
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10f * d
            text.color = 0x90FFFFFF.toInt()
            var hy = footer - 8f * d - (lines.size - 1) * 13f * d
            for (l in lines) { c.drawFitted(l, left, hy, w - 2f * left, text); hy += 13f * d }
        }

        // Footer buttons.
        val bw = 110f * d
        done.set(w - left - bw, footer + 6f * d, w - left, footer + 42f * d)
        reset.set(done.left - bw - 12f * d, done.top, done.left - 12f * d, done.bottom)
        p.color = 0x30FFFFFF
        c.drawRoundRect(reset, 10f * d, 10f * d, p)
        p.color = 0xFFE8C547.toInt()
        c.drawRoundRect(done, 10f * d, 10f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 13f * d
        text.color = Color.WHITE
        c.drawFitted("RESET TAB", reset.centerX(), reset.centerY() + 5f * d, reset.width() - 12f * d, text)
        text.color = 0xFF101010.toInt()
        c.drawFitted("DONE", done.centerX(), done.centerY() + 5f * d, done.width() - 12f * d, text)
    }

    private fun drawItem(c: Canvas, item: Item) {
        val d = density
        val b = item.box
        when (item) {
            is Slider -> {
                text.textSize = 11.5f * d
                val value = item.format(item.get())
                val valueW = text.measureText(value)
                text.textAlign = Paint.Align.LEFT
                text.color = 0xDDFFFFFF.toInt()
                c.drawFitted(item.label, b.left, b.top + 12f * d, b.width() - valueW - 12f * d, text)
                text.textAlign = Paint.Align.RIGHT
                text.color = 0xFFE8C547.toInt()
                c.drawText(value, b.right, b.top + 12f * d, text)
                val ty = b.top + 22f * d
                fill.set(b.left, ty, b.right, ty + 5f * d)
                p.color = 0x40FFFFFF
                c.drawRoundRect(fill, 3f * d, 3f * d, p)
                val k = ((item.get() - item.min) / (item.max - item.min)).coerceIn(0f, 1f)
                fill.set(b.left, ty, b.left + b.width() * k, ty + 5f * d)
                p.color = 0xFFE8C547.toInt()
                c.drawRoundRect(fill, 3f * d, 3f * d, p)
                c.drawCircle(b.left + b.width() * k, ty + 2.5f * d, 8f * d, p)
            }
            is Choice, is Action -> {
                p.color = if (item is Action) 0x40E8C547 else 0x26FFFFFF
                c.drawRoundRect(b, 8f * d, 8f * d, p)
                text.textSize = 11.5f * d
                val inner = b.width() - 20f * d
                // The value gets up to just over half the row; the label has the rest.
                val value = if (item is Choice) item.options[item.get().coerceIn(0, item.options.size - 1)] else ""
                val valueW = min(text.measureText(value), inner * 0.55f)
                text.textAlign = Paint.Align.LEFT
                text.color = 0xDDFFFFFF.toInt()
                c.drawFitted(item.label, b.left + 10f * d, b.centerY() + 4f * d, inner - valueW - (if (value.isEmpty()) 0f else 12f * d), text)
                if (item is Choice) {
                    text.textAlign = Paint.Align.RIGHT
                    text.color = 0xFFE8C547.toInt()
                    c.drawFitted(value, b.right - 10f * d, b.centerY() + 4f * d, valueW, text)
                }
            }
        }
    }

    /** Returns true when the player closes the screen. */
    fun onTouch(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        val items = tabs[tab].second
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = items.filterIsInstance<Slider>().firstOrNull {
                    x in it.box.left - 12f * density..it.box.right + 12f * density && y in it.box.top..it.box.bottom + 8f * density
                }
                dragging?.let { slide(it, x) }
            }
            MotionEvent.ACTION_MOVE -> dragging?.let { slide(it, x) }
            MotionEvent.ACTION_UP -> {
                if (dragging != null) { dragging = null; changed(); return false }
                tabBoxes.indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { tab = it; return false }
                when (val hit = items.firstOrNull { it.box.contains(x, y) }) {
                    is Choice -> { hit.set((hit.get() + 1) % hit.options.size); changed() }
                    is Action -> hit.run()
                    else -> {}
                }
                if (reset.contains(x, y)) {
                    when (tab) {
                        0 -> settings.resetControls()
                        1 -> settings.resetView()
                        2 -> settings.resetAudio()
                        else -> settings.resetGame()
                    }
                    changed()
                }
                if (done.contains(x, y)) { settings.save(); return true }
            }
        }
        return false
    }

    private fun slide(s: Slider, x: Float) {
        val k = ((x - s.box.left) / s.box.width()).coerceIn(0f, 1f)
        s.set(s.min + (s.max - s.min) * k)
        onChanged()
    }

    private fun changed() {
        settings.save()
        onChanged()
    }
}
