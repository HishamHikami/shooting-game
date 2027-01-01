package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Pathfinder
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.breachline.game.core.dist
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test

/**
 * A played mission for the gameplay video: Dust Gate, the silent way in. The game is driven only
 * through touches, as a thumb would: the move stick, and taps on CROUCH, MARK and TAKEDOWN, so the
 * controls on screen are the ones being used. The route is planned with the game's own pathfinder.
 *
 *   GAMEPLAY_VIDEO=/abs/dir ./gradlew :shared:desktopTest --tests '*GameplayVideo*' --rerun
 *   (GAMEPLAY_RENDER=1 also saves the frames; GAMEPLAY_FROM / GAMEPLAY_TO limit them, in seconds.)
 */
/** For running outside Gradle, several at once (each renders its own GAMEPLAY_RANGES): working directory shared/. */
fun main() = GameplayVideo().dustGateSilent()

class GameplayVideo {
    private val w = 1920
    private val h = 1080
    private val fps = 30
    private val density = 2.75f

    /**
     * The game's sound output, recorded: every clip it plays, at the volume per ear and the speed it
     * asks for, mixed into a stereo track (the soundtrack the phone would play).
     */
    private class Recorder : SoundOut {
        val clips = ArrayList<ShortArray>()
        val played = ArrayList<FloatArray>()  // time, clip, left, right, rate
        var now = 0f
        override fun load(name: String, pcm: () -> ShortArray): Int { clips += pcm(); return clips.size - 1 }
        override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {
            played += floatArrayOf(now, handle.toFloat(), left, right, rate)
        }
        override fun background(work: () -> Unit) = work()
        override fun release() {}

        /** The mix as a 16-bit stereo WAV at the game's own sample rate. */
        fun wav(seconds: Float): ByteArray {
            val rate = Synth.RATE
            val n = (seconds * rate).toInt()
            val l = FloatArray(n); val r = FloatArray(n)
            for (e in played) {
                val pcm = clips[e[1].toInt()]
                val start = (e[0] * rate).toInt()
                var k = 0
                var pos = 0f
                while (pos < pcm.size && start + k < n) {
                    val v = pcm[pos.toInt()] / 32768f
                    l[start + k] += v * e[2]; r[start + k] += v * e[3]
                    k++; pos += e[4]
                }
            }
            val b = java.io.ByteArrayOutputStream()
            fun i32(v: Int) { b.write(v and 255); b.write((v shr 8) and 255); b.write((v shr 16) and 255); b.write((v shr 24) and 255) }
            fun i16(v: Int) { b.write(v and 255); b.write((v shr 8) and 255) }
            b.write("RIFF".toByteArray()); i32(36 + n * 4); b.write("WAVE".toByteArray())
            b.write("fmt ".toByteArray()); i32(16); i16(1); i16(2); i32(rate); i32(rate * 4); i16(4); i16(16)
            b.write("data".toByteArray()); i32(n * 4)
            // A soft limit, so loud moments bend instead of clipping.
            fun s(v: Float) = (kotlin.math.tanh(v.toDouble()) * 32000).toInt()
            for (i in 0 until n) { i16(s(l[i])); i16(s(r[i])) }
            return b.toByteArray()
        }
    }

    private class P(override val sound: SoundOut) : Platform {
        override val prefs: Prefs = MemoryPrefs()
        override fun asset(path: String): ByteArray? =
            listOf(File("../app/src/main/assets/$path"), File("app/src/main/assets/$path")).firstOrNull { it.exists() }?.readBytes()
        override fun haptic() {}
    }

    /** One leg of the plan: walk to ([x], [y]), then wait there until [done]. */
    private class Step(val name: String, val x: Int, val y: Int, val done: (World) -> Boolean = { true })

    @Test
    fun dustGateSilent() {
        val out = File(System.getenv("GAMEPLAY_VIDEO") ?: return).apply { mkdirs() }
        // GAMEPLAY_SEEDS=1,2,3 tries each (no frames) and reports how each went; GAMEPLAY_SEED renders one.
        val seeds = System.getenv("GAMEPLAY_SEEDS")?.split(",")?.mapNotNull { it.trim().toLongOrNull() }
        if (seeds != null) {
            val sum = StringBuilder()
            for (sd in seeds) sum.append("seed $sd: ").append(run(out, sd, false)).append("\n")
            File(out, "seeds.txt").writeText(sum.toString()); println(sum); return
        }
        println(run(out, System.getenv("GAMEPLAY_SEED")?.toLongOrNull() ?: 1L, System.getenv("GAMEPLAY_RENDER") == "1"))
    }

    private fun run(out: File, seed: Long, render: Boolean): String {
        // GAMEPLAY_RANGES=0-25,70-85 renders only those stretches (seconds of play); frames keep their play-time number.
        val ranges = (System.getenv("GAMEPLAY_RANGES") ?: "0-999").split(",").map { r -> r.split("-").let { it[0].toFloat() to it[1].toFloat() } }
        val frames = File(out, "frames").apply { mkdirs() }

        val rec = Recorder()
        val g = Game(P(rec), density, saves = false).apply {
            resize(w, h); settings.tips = false; settings.hints = false; settings.level = Campaign.DUST_GATE.number
            settings.squadPick.clear(); settings.squadPick.addAll(listOf(1, 2, 4))
        }
        // The mission with a fixed seed, so a run can be played again exactly.
        Game::class.java.getDeclaredMethod("begin", World::class.java).apply { isAccessible = true }
            .invoke(g, World(Campaign.DUST_GATE, com.breachline.game.core.Loadout.decode(g.settings.loadout), seed = seed, squad = g.settings.squad()))
        val world = g.world!!
        val controls = Game::class.java.getDeclaredField("controls").apply { isAccessible = true }.get(g) as Controls
        fun rect(name: String) = Controls::class.java.getDeclaredField(name).apply { isAccessible = true }.get(controls) as RectF
        val markBtn = rect("markBtn")
        val takedownBtn = rect("takedownBtn")
        val crouchBtn = controls.buttons.first { it.id == Controls.Btn.CROUCH }
        val squadBtn = rect("squadBtn")
        @Suppress("UNCHECKED_CAST")
        val chips = Controls::class.java.getDeclaredField("chips").apply { isAccessible = true }.get(controls) as List<Pair<com.breachline.game.core.Order, RectF>>
        val silentChip = chips.first { it.first == com.breachline.game.core.Order.SILENT }.second
        val pf = Pathfinder(world.map)
        val fuse = world.power.boxes.minByOrNull { dist(it.x, it.y, 20.5f, 73.5f) }!!

        val pumpGuard = world.actors.filter { it.team != world.playerTeam }.minByOrNull { dist(it.x, it.y, 24.5f, 75.5f) }!!
        val plan = listOf(
            Step("to the pump house", 17, 74),
            Step("the pump-house guard", 20, 74) { !pumpGuard.active },
            Step("pull the breaker", 20, 73) { !fuse.live },
            Step("into the storm drain", 21, 78),
            Step("through the drain", 36, 78),
            Step("up the west lane", 36, 52),
            Step("past the comms shed", 36, 37),
            Step("behind the barracks", 36, 15),
            Step("along the north yard", 62, 15),
            Step("to the HQ's north door", 79, 21),
            Step("download the ledger", 79, 27) { it.intelTaken },
            Step("back out the north door", 79, 20),
            Step("to the north gate", 101, 16),
            Step("out to the helicopter", 101, 6) { it.phase != Phase.PLAYING },
        )
        var stepIx = 0
        val log = StringBuilder()

        // Touches: finger 0 on the move stick, finger 1 for taps.
        var moveDown = false
        var tapAt: Pair<Float, Float>? = null
        var tapUpNext = false
        fun send(action: Int, index: Int, ids: IntArray, xs: FloatArray, ys: FloatArray) = g.onTouchEvent(MotionEvent(action, index, ids, xs, ys))
        var fx = 0f; var fy = 0f
        fun touches(): Triple<IntArray, FloatArray, FloatArray> {
            val ids = ArrayList<Int>(); val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
            if (moveDown) { ids += 0; xs += fx; ys += fy }
            tapAt?.let { ids += 1; xs += it.first; ys += it.second }
            return Triple(ids.toIntArray(), xs.toFloatArray(), ys.toFloatArray())
        }
        var tNow = 0f
        val taps = StringBuilder()
        fun tap(x: Float, y: Float, what: String = "") {
            if (tapAt != null) return
            if (what.isNotEmpty()) log.append("%6.2f TAP %s\n".format(tNow, what))
            taps.append("%.3f %.0f %.0f %s\n".format(tNow, x, y, what.substringBefore(' ')))
            tapAt = x to y
            val (ids, xs, ys) = touches()
            send(if (ids.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, ids.indexOf(1), ids, xs, ys)
            tapUpNext = true
        }
        fun stick(dx: Float, dy: Float) {
            val r = controls.move.radius
            val m = hypot(dx, dy)
            if (m < 1e-3f) {
                if (moveDown) {
                    val (ids, xs, ys) = touches()
                    send(if (ids.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, ids.indexOf(0), ids, xs, ys)
                    moveDown = false
                }
                return
            }
            if (!moveDown) {
                fx = controls.move.homeX; fy = controls.move.homeY; moveDown = true
                val (ids, xs, ys) = touches()
                send(if (ids.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, ids.indexOf(0), ids, xs, ys)
            }
            fx = controls.move.baseX + dx / m * r * minOf(1f, m)
            fy = controls.move.baseY + dy / m * r * minOf(1f, m)
            val (ids, xs, ys) = touches()
            send(MotionEvent.ACTION_MOVE, 0, ids, xs, ys)
        }

        var tapCooldown = 0f
        val alerted = HashSet<Int>()
        val dead = HashSet<Int>()
        var alarmLogged = false
        val dt = 1f / fps
        val maxT = 300f
        var f = 0
        var lastLog = -1
        while (f * dt < maxT && (world.phase == Phase.PLAYING || world.phaseTime < 6f)) {
            val t = f * dt
            tNow = t
            rec.now = t
            if (tapUpNext && tapAt != null && tapCooldown < 0.9f) {
                val (ids, xs, ys) = touches()
                send(if (ids.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, ids.indexOf(1), ids, xs, ys)
                tapAt = null; tapUpNext = false
            }
            tapCooldown -= dt
            val p = world.player
            // At the start: SQUAD, then SILENT (they hold fire unless they're seen).
            if (f == 20) tap(squadBtn.centerX(), squadBtn.centerY(), "SQUAD")
            if (f == 32) tap(silentChip.centerX(), silentChip.centerY(), "SILENT")
            val near = world.actors.any { it.team != world.playerTeam && it.active && dist(it.x, it.y, p.x, p.y) < 18f }
            if (t > 1.5f && near != controls.crouch && tapCooldown <= 0f) { tap(crouchBtn.cx, crouchBtn.cy, if (near) "crouch" else "stand"); tapCooldown = 0.6f }
            // The takedown button's "on offer" flag, set here as drawing the controls would (frames that aren't drawn need it too).
            Controls::class.java.getDeclaredField("takedownShown").apply { isAccessible = true }.setBoolean(controls, world.takedownTarget() != null)
            val busy = world.markedBy != null && world.marked?.let { it.alive && it.role != Role.HEAVY } == true
            var hold = false
            if (tapCooldown <= 0f && world.takedownTarget() != null) {
                tap(takedownBtn.centerX(), takedownBtn.centerY(), "TAKEDOWN " + world.takedownTarget()?.callsign); tapCooldown = 1f; hold = true
            } else if (tapCooldown <= 0f && !busy && world.markPreview()?.let { it.role != Role.HEAVY && dist(it.x, it.y, p.x, p.y) < 20f } == true) {
                tap(markBtn.centerX(), markBtn.centerY(), "MARK " + world.markPreview()?.let { "${it.role} at (%.0f,%.0f)".format(it.x, it.y) }); tapCooldown = 1f; hold = true
            }
            if (busy) hold = true
            val step = plan.getOrNull(stepIx)
            if (step == null || hold) stick(0f, 0f) else {
                val gx = step.x + 0.5f; val gy = step.y + 0.5f
                if (dist(p.x, p.y, gx, gy) < 0.7f) {
                    stick(0f, 0f)
                    if (step.done(world)) { log.append("%6.2f reached: %s\n".format(t, step.name)); stepIx++ }
                } else {
                    val path = pf.find(p.x.toInt(), p.y.toInt(), step.x, step.y, 40000)
                    val next = path?.let { pp -> pp.getOrNull(minOf(1, pp.size - 1)) }
                    val tx = next?.let { it % world.map.w + 0.5f } ?: gx
                    val ty = next?.let { it / world.map.w + 0.5f } ?: gy
                    val a = atan2(ty - p.y, tx - p.x)
                    stick(cos(a), sin(a))
                }
            }
            g.frame(dt)
            if (render && ranges.any { t >= it.first && t <= it.second } && !File(frames, "%05d.png".format(f)).exists()) {
                val bmp = SkiaBitmap(w, h)
                g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
                File(frames, "%05d.png".format(f)).writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
            for (e in world.actors) if (e.team != world.playerTeam && e.alive && e.brain?.alerted == true && e.id !in alerted) {
                alerted += e.id
                log.append("%6.2f ALERTED %s at (%.0f,%.0f), %.0f m from you at (%.0f,%.0f)\n".format(t, e.role, e.x, e.y, dist(e.x, e.y, p.x, p.y), p.x, p.y))
            }
            for (e in world.actors) if (e.team != world.playerTeam && !e.alive && e.id !in dead) { dead += e.id; log.append("%6.2f DOWN %s at (%.0f,%.0f)\n".format(t, e.role, e.x, e.y)) }
            if (world.alarm && !alarmLogged) { alarmLogged = true; log.append("%6.2f ALARM\n".format(t)) }
            if (t.toInt() != lastLog) {
                lastLog = t.toInt()
                if (lastLog % 5 == 0) log.append("%6.2f   step=%d at (%.1f,%.1f) hp=%.0f\n".format(t, stepIx, p.x, p.y, p.hp))
            }
            f++
        }
        log.append("END t=%.2f phase=%s alarm=%b squad alive=%d\n".format(f * dt, world.phase, world.alarm,
            world.actors.count { it.role == Role.TEAMMATE && it.alive }))
        val tag = if (render) "-" + (System.getenv("GAMEPLAY_RANGES") ?: "all") else ""
        File(out, "log-$seed$tag.txt").writeText(log.toString())
        File(out, "sound-$seed.wav").writeBytes(rec.wav(f * dt))
        File(out, "taps-$seed.txt").writeText(taps.toString())
        return "t=%.1f phase=%s alarm=%b alerted=%d squad=%d step=%d/%d".format(f * dt, world.phase, world.alarm, alerted.size,
            world.actors.count { it.role == Role.TEAMMATE && it.alive }, stepIx, plan.size)
    }
}
