package com.breachline.game

import com.breachline.game.core.HeliPhase
import com.breachline.game.core.Role
import com.breachline.game.core.SiloState
import com.breachline.game.core.Task
import com.breachline.game.core.World
import com.breachline.game.core.dist
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/** What to do right now, in a few words (the top line of the HUD). */
fun currentGoal(w: World): String {
    val hh = w.heli
    val craft = if (w.level.boatExfil) "BOAT" else "HELICOPTER"
    val opsGoal = w.ops.goal()
    val siloGoal = w.silo.goal()
    return when {
        hh == null && siloGoal != null -> siloGoal
        hh == null && w.silo.active && w.silo.state == SiloState.IDLE -> "DISARM THE WARHEAD · THE HANGAR, LEVEL 3"
        hh == null && opsGoal != null -> opsGoal
        w.level.intelRequired && !w.intelTaken -> w.level.intelGoal
        hh == null -> w.level.extractGoal
        hh.phase == HeliPhase.INBOUND || hh.phase == HeliPhase.LANDING ->
            "HOLD THE ${if (w.level.boatExfil) "JETTY" else "LZ"} · $craft IN %d s".format(ceil(hh.eta).toInt())
        hh.phase == HeliPhase.BOARDING -> "BOARD THE $craft"
        else -> if (w.level.boatExfil) "EXFIL · GO, GO" else "EXFIL · WHEELS UP"
    }
}

/** Where the current step is, if it's one place (the gold waypoint, the diamond on the map). */
fun goalPoint(w: World): Pair<Float, Float>? {
    val m = w.map
    if (m.hasIntel && w.level.intelRequired && !w.intelTaken) return m.intelX to m.intelY
    if (w.heli != null) return m.extractX to m.extractY
    w.ops.goalPoint()?.let { return it }
    // Missions with their own goals (the broker, the warhead) say where in words.
    if (w.ops.goal() != null || w.silo.goal() != null || w.silo.active) return null
    return m.extractX to m.extractY
}

/** A step of the mission as the checklist shows it. */
class Step(val task: Task, val done: Boolean, val current: Boolean)

/** The mission's orders, each ticked off or not; the first required one not done is the current one. */
fun checklist(w: World): List<Step> {
    val tasks = w.level.tasks
    val ownDone = tasks.map { it.done?.invoke(w) ?: false }
    // A required step with no check of its own counts as done once a later required step is.
    val done = tasks.indices.map { i ->
        ownDone[i] || (!tasks[i].optional && (i + 1 until tasks.size).any { j -> !tasks[j].optional && ownDone[j] })
    }
    // The current one is the first required step not done that the game can tell is done (a step like
    // "get inside the walls" is shown, and ticked once you're past it, but the HUD already points beyond it).
    val current = tasks.indices.firstOrNull { !tasks[it].optional && !done[it] && tasks[it].done != null } ?: -1
    return tasks.indices.map { Step(tasks[it], done[it], it == current) }
}

/**
 * Keeps the player on track: a banner in the middle when a step is done (and what's next), and, if
 * they get nowhere for a while, a squadmate on the radio pointing the way.
 */
class Guide(private val density: Float) {
    private var world: World? = null
    private var lastKey = ""
    private var lastText = ""
    /** The banner: what was done, what's next, and when it went up. */
    private var doneText = ""
    private var nextText = ""
    private var bannerAt = -99f
    /** Progress on the current step: since when, and the nearest you've got to it. */
    private var stepSince = 0f
    private var closest = Float.MAX_VALUE
    private var hintsGiven = 0
    /** Set when a step's done (the game plays a sound). */
    var stepDone = false

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Once a frame while a mission runs; [hints] is the option for the squad's hints. */
    fun update(w: World, hints: Boolean) {
        stepDone = false
        val goal = currentGoal(w)
        // The step without its running numbers (a countdown, panels done): a new key is a new step.
        val key = goal.filter { !it.isDigit() }
        if (world !== w) {
            world = w
            lastKey = key; lastText = goal
            bannerAt = -99f
            resetProgress(w)
            return
        }
        if (key != lastKey) {
            if (w.phase == com.breachline.game.core.Phase.PLAYING) {
                doneText = lastText
                nextText = goal
                bannerAt = w.time
                stepDone = true
            }
            lastKey = key
            resetProgress(w)
        }
        lastText = goal
        // Getting closer to it counts as progress.
        goalPoint(w)?.let { (gx, gy) ->
            val d = dist(w.player.x, w.player.y, gx, gy)
            if (d < closest - 8f) { closest = d; stepSince = w.time }
        }
        if (hints && w.phase == com.breachline.game.core.Phase.PLAYING && hintsGiven < 3 && w.time - stepSince > HINT_AFTER) {
            hint(w, goal)
            hintsGiven++
            stepSince = w.time
        }
    }

    private fun resetProgress(w: World) {
        stepSince = w.time
        // Progress is measured from where you are when the step begins.
        closest = goalPoint(w)?.let { (gx, gy) -> dist(w.player.x, w.player.y, gx, gy) } ?: Float.MAX_VALUE
        hintsGiven = 0
    }

    /** A squadmate on the radio: what to do, and which way and how far it is. */
    private fun hint(w: World, goal: String) {
        val who = w.actors.firstOrNull { it.role == Role.TEAMMATE && it.alive && !it.downed }?.callsign ?: "HQ"
        val step = goal.substringBefore(" · ").lowercase().replaceFirstChar { it.uppercase() }
        val pt = goalPoint(w)
        val line = if (pt != null) {
            val d = dist(w.player.x, w.player.y, pt.first, pt.second).roundToInt()
            "$who: $step. It's $d m ${compass(pt.first - w.player.x, pt.second - w.player.y)}, follow the gold arrow."
        } else "$who: $step. Tap the minimap for the map and the checklist."
        w.toast(line)
    }

    fun bannerUp(w: World) = w.time - bannerAt in 0f..BANNER

    /** The banner: a step done and the next one, for a few seconds. */
    fun draw(c: Canvas, w: World, width: Float, top: Float) {
        val age = w.time - bannerAt
        if (age < 0f || age > BANNER) return
        val d = density
        val a = when {
            age < 0.3f -> age / 0.3f
            age > BANNER - 0.6f -> (BANNER - age) / 0.6f
            else -> 1f
        }
        val bw = min(width - 40f * d, 460f * d)
        val box = RectF(width / 2f - bw / 2f, top, width / 2f + bw / 2f, top + 52f * d)
        p.color = Renderer.PANEL; p.alpha = (Renderer.PANEL_ALPHA * a).toInt()
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
        p.color = 0xFFE8C547.toInt(); p.alpha = (255 * a).toInt()
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL; p.alpha = 255
        text.textSize = 13f * d
        text.color = 0xFF8FD18F.toInt(); text.alpha = (255 * a).toInt()
        c.drawFitted("✓ DONE: $doneText", box.centerX(), box.top + 21f * d, bw - 24f * d, text, 1.3f * d)
        text.color = 0xFFE8C547.toInt(); text.alpha = (255 * a).toInt()
        c.drawFitted("NEXT: $nextText", box.centerX(), box.top + 41f * d, bw - 24f * d, text, 1.3f * d)
        text.alpha = 255
    }

    companion object {
        /** Seconds without getting anywhere before a squadmate helps out. */
        const val HINT_AFTER = 75f
        /** Seconds the step banner stays up. */
        const val BANNER = 4.5f

        /** "north-east" and so on for a direction on the map (north is up, y grows down). */
        fun compass(dx: Float, dy: Float): String {
            val names = listOf("east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east")
            val a = atan2(dy, dx) * 57.29578f
            val i = (((a + 360f + 22.5f) % 360f) / 45f).toInt() % 8
            return names[i]
        }
    }
}
