package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.World
import com.breachline.game.core.dist
import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test

/**
 * Real gameplay for the launch trailer (trailer/): each shot is the game itself, played by a scripted
 * thumb and drawn frame by frame at 1920x1080, 30 fps, with the HUD but without the touch controls.
 * The game's sounds in each shot are logged with their times, for the trailer's sound effects.
 *
 *   TRAILER_FOOTAGE=/abs/out/dir ./gradlew :shared:desktopTest --tests '*TrailerFootage*' --rerun
 */
class TrailerFootage {
    private val w = 1920
    private val h = 1080
    private val fps = 30
    private val density = 2.75f

    private class P : Platform {
        override val prefs: Prefs = MemoryPrefs()
        override val sound: SoundOut = object : SoundOut {
            override fun load(name: String, pcm: () -> ShortArray) = 0
            override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
            override fun background(work: () -> Unit) {}
            override fun release() {}
        }
        override fun asset(path: String): ByteArray? =
            listOf(File("../app/src/main/assets/$path"), File("app/src/main/assets/$path")).firstOrNull { it.exists() }?.readBytes()
        override fun haptic() {}
    }

    private fun field(g: Game, name: String): Any = Game::class.java.getDeclaredField(name).apply { isAccessible = true }.get(g)

    /** Plays mission [level] from [setup], one [drive] call a frame, and saves frames [skip]..[skip + seconds]. */
    private fun shot(
        out: File, name: String, level: Int, squad: List<Int>, seconds: Float, skip: Float = 0f,
        setup: (World) -> Unit = {}, drive: (World, Input, Float) -> Unit = { _, _, _ -> },
    ) {
        // TRAILER_SHOTS=a,b renders only those shots.
        System.getenv("TRAILER_SHOTS")?.split(",")?.let { if (name !in it) return }
        val g = Game(P(), density, saves = false).apply {
            resize(w, h); settings.tips = false; settings.hints = false; settings.level = level
            settings.squadPick.clear(); settings.squadPick.addAll(squad)
        }
        g.startMission()
        val world = g.world!!
        setup(world)
        val renderer = field(g, "renderer") as Renderer
        val view = field(g, "viewRect") as RectF
        val dir = File(out, name).apply { deleteRecursively(); mkdirs() }
        val sounds = StringBuilder()
        val input = Input()
        val total = ((skip + seconds) * fps).toInt()
        val first = (skip * fps).toInt()
        val dt = 1f / fps
        for (f in 0 until total) {
            val t = f * dt
            input.clearEdges()
            input.moveX = 0f; input.moveY = 0f; input.aimLen = 0f
            drive(world, input, t)
            repeat(3) { world.update(dt / 3f, input) }
            if (f >= first) {
                for (s in world.sounds) sounds.append("%.3f %s %.2f\n".format(t - skip, s.id, dist(s.x, s.y, world.player.x, world.player.y)))
            }
            world.sounds.clear(); world.voices.clear()
            if (f < first) continue
            val bmp = SkiaBitmap(w, h)
            renderer.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp), world, view, dt, false)
            File(dir, "%04d.png".format(f - first)).writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        File(out, "$name.sounds.txt").writeText(sounds.toString())
        println("$name: ${total - first} frames, phase ${world.phase}")
    }

    /** Puts you at ([x], [y]) facing [facing], your squad a step behind. */
    private fun place(world: World, x: Float, y: Float, facing: Float) {
        val p = world.player
        p.x = x; p.y = y; p.lastX = x; p.lastY = y; p.facing = facing
        world.actors.filter { it.role == Role.TEAMMATE }.forEachIndexed { i, m ->
            m.x = x - cos(facing) * (1.6f + i * 0.5f) + sin(facing) * (i - 1) * 1.1f
            m.y = y - sin(facing) * (1.6f + i * 0.5f) - cos(facing) * (i - 1) * 1.1f
            m.lastX = m.x; m.lastY = m.y; m.facing = facing
        }
    }

    /** Walks you towards ([x], [y]) (slowly, crouched or not). */
    private fun walk(world: World, input: Input, x: Float, y: Float, speed: Float = 0.7f) {
        val p = world.player
        val a = atan2(y - p.y, x - p.x)
        if (dist(p.x, p.y, x, y) > 0.4f) { input.moveX = cos(a) * speed; input.moveY = sin(a) * speed }
    }

    @Test
    fun footage() {
        val out = File(System.getenv("TRAILER_FOOTAGE") ?: return).apply { mkdirs() }

        // 1. Dust Gate: the HQ's cleared, you're at the commander's laptop; the download fills, then the alarm.
        shot(out, "dust_download", Campaign.DUST_GATE.number, listOf(1, 2, 4), seconds = 7f, skip = 1.2f,
            setup = { world ->
                val ix = world.map.intelX; val iy = world.map.intelY
                for (a in world.actors) if (a.team != world.playerTeam && dist(a.x, a.y, ix, iy) < 14f) { a.hp = 0f; a.alive = false }
                place(world, ix, iy + 1.0f, -1.5708f)
            },
            drive = { world, _, t -> if (t > 5.4f && !world.alarm) world.raiseAlarmAt(world.player.x + 6f, world.player.y + 3f) })

        // 2. Night Tide: the squad crosses the container yard in the rain under a searchlight.
        shot(out, "night_yard", Campaign.NIGHT_TIDE.number, listOf(10, 5, 8), seconds = 6f, skip = 0.5f,
            setup = { world -> place(world, 62f, 66f, -1.2f) },
            drive = { world, input, _ -> input.crouch = true; walk(world, input, 72f, 50f, 0.55f) })

        // 3. Whiteout: in the trees by the road as the convoy rolls past in the snow.
        shot(out, "whiteout_convoy", Campaign.WHITEOUT.number, listOf(3, 2, 7), seconds = 7f, skip = 7f,
            setup = { world ->
                // The convoy sets off now, not in four minutes (the field is the convoy's own clock).
                com.breachline.game.core.Convoy::class.java.getDeclaredField("startIn").apply { isAccessible = true }.setFloat(world.convoy, 0.2f)
                place(world, 30f, 95.5f, 1.5708f) },
            drive = { _, input, _ -> input.crouch = true })

        // 4. Deep Well: into the hangar; the warhead, and the director's clock starts.
        shot(out, "deepwell_hangar", Campaign.DEEP_WELL.number, listOf(1, 4, 7), seconds = 7f, skip = 0f,
            setup = { world -> for (a in world.actors) if (a.team != world.playerTeam && a.role != Role.HVT && a.y > 130f) { a.hp = 0f; a.alive = false }; place(world, 54.4f, 150.5f, 0f) },
            drive = { world, input, _ -> walk(world, input, 92f, 150f, 0.6f) })
    }

    /** The game's own sounds as WAV files, for the trailer's effects: TRAILER_SOUNDS=/abs/dir. */
    @Test
    fun sounds() {
        val out = File(System.getenv("TRAILER_SOUNDS") ?: return).apply { mkdirs() }
        for (id in com.breachline.game.core.SoundId.values()) File(out, id.name.lowercase() + ".wav").writeBytes(wavBytes(Synth.make(id)))
    }
}
