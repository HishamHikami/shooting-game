package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Campaign
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.Input
import com.breachline.game.core.Loadout
import com.breachline.game.core.Order
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import com.breachline.game.core.dist
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Pictures for the squad reels (squad-reels/), made by the game itself:
 *   gradle film --args="sprites <dir>"             the ten soldiers, mouth closed to wide open, eyes open and shut
 *   gradle film --args="studio <dir>"              the same, twice the size, no weapons and no legs: for behind the podcast desk
 *   gradle film --args="scenes <dir> [names...]"   gameplay staged for the reel's lines: 1080x1920, 30 fps, no HUD
 */
fun main(args: Array<String>) {
    val out = File(args[1]).apply { mkdirs() }
    when (args[0]) {
        "sprites" -> sprites(out)
        "studio" -> sprites(out, 16f, armed = false)
        "scenes" -> Scenes(out, args.drop(2).toSet()).all()
        else -> error("sprites, studio or scenes")
    }
}

private fun png(b: SkiaBitmap) = Image.makeFromBitmap(b.b).encodeToData(EncodedImageFormat.PNG)!!.bytes

// ---------------------------------------------------------------- the soldiers

/** [K]: pixels per design unit. A soldier is 120 units tall and up to 100 wide, feet at the bottom. */
private fun sprites(out: File, K: Float = 8f, armed: Boolean = true) {
    val w = (120 * K).toInt(); val h = (124 * K).toInt()
    for (r in Roster.ALL) for (blink in listOf(false, true)) for (mouth in 0..3) {
        val bmp = SkiaBitmap(w, h)
        val c = SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp)
        // Seed 0: at time 0 eyes shut (the blink), at 1.4960 eyes open; both are at the still point of the breathing.
        Soldiers.draw(c, r.look, r.role, RectF(0f, 0f, w.toFloat(), h.toFloat()), if (blink) 0f else 1.4960f, 0)
        if (!armed) disarm(c, w, h, K, r)
        if (mouth > 0) {
            // Opens over the closed mouth the game draws at (-5..5, -67..-64), up a little and mostly down.
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val open = floatArrayOf(0f, 2.2f, 4.2f, 6.2f)[mouth]
            val half = floatArrayOf(5f, 5f, 5.4f, 5.8f)[mouth]
            c.save(); c.translate(w / 2f, h - 2f * K); c.scale(K, K)
            val top = -67.2f; val bottom = -65.4f + open * 0.95f
            p.color = 0xFF2A1210.toInt()
            c.drawRoundRect(-half, top, half, bottom, 2.2f, 2.2f, p)
            if (mouth > 1) {
                p.color = 0xFFF4EEE4.toInt(); c.drawRoundRect(-half + 1.3f, top + 0.4f, half - 1.3f, top + 1.7f, 0.5f, 0.5f, p)
                p.color = 0xFFB5524A.toInt(); c.drawRoundRect(-half + 1.8f, bottom - 1.7f, half - 1.8f, bottom - 0.3f, 0.7f, 0.7f, p)
            }
            c.restore()
        }
        File(out, "${r.callsign.lowercase()}-m$mouth${if (blink) "-blink" else ""}.png").writeBytes(png(bmp))
    }
}

/** Wipes everything below the chin and draws the body again as [Soldiers] does, without the weapon and the legs. */
private fun disarm(c: SkiaCanvas, w: Int, h: Int, k: Float, r: com.breachline.game.core.Recruit) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val look = r.look
    c.save(); c.translate(w / 2f, h - 2f * k); c.scale(k, k)
    fun wipe(l: Float, t: Float, rr: Float, b: Float) {
        c.c.save(); c.c.clipRect(org.jetbrains.skia.Rect.makeLTRB(l, t, rr, b)); c.c.clear(0); c.c.restore()
    }
    wipe(-60f, -57.9f, 60f, 4f); wipe(26.5f, -66f, 60f, -57f)
    c.save(); c.clipRect(-60f, -58f, 60f, -20f)
    if (look.backpack) { p.color = Soldiers.shade(look.vest, -18); c.drawRoundRect(-25f, -58f, 25f, -30f, 5f, 5f, p) }
    p.color = look.uniform; c.drawRoundRect(-20f, -60f, 20f, -22f, 6f, 6f, p)
    p.color = look.vest; c.drawRoundRect(-16f, -58f, 16f, -27f, 4f, 4f, p)
    p.color = Soldiers.shade(look.vest, -16); c.drawRect(-14f, -50f, -4f, -42f, p); c.drawRect(4f, -50f, 14f, -42f, p)
    p.color = look.uniform
    c.drawRoundRect(-28f, -58f, -19f, -32f, 4f, 4f, p); c.drawRoundRect(19f, -58f, 28f, -32f, 4f, 4f, p)
    p.color = 0xFF4A90E2.toInt(); c.drawRect(-28f, -52f, -19f, -48f, p)
    if (r.role == com.breachline.game.core.SquadRole.MEDIC) {
        p.color = 0xFFF2F2F2.toInt(); c.drawRect(19f, -55f, 28f, -45f, p)
        p.color = 0xFFD03A30.toInt(); c.drawRect(22.5f, -54f, 24.5f, -46f, p); c.drawRect(20f, -51f, 27f, -49f, p)
    }
    if (r.role == com.breachline.game.core.SquadRole.GUNNER) {
        p.color = 0xFFB8963A.toInt()
        for (i in 0..5) c.drawRect(-16f + i * 6f, -58f + i * 4f, -12f + i * 6f, -54f + i * 4f, p)
    }
    c.restore(); c.restore()
}

// ---------------------------------------------------------------- the gameplay

private const val UP = -1.5708f

private class Scenes(private val out: File, private val only: Set<String>) {
    private val w = 1080
    private val h = 1920
    private val fps = 30

    private class P : Platform {
        override val prefs: Prefs = MemoryPrefs()
        override val sound: SoundOut = object : SoundOut {
            override fun load(name: String, pcm: () -> ShortArray) = 0
            override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
            override fun background(work: () -> Unit) {}
            override fun release() {}
        }
        override fun asset(path: String): ByteArray? = File("../app/src/main/assets/$path").takeIf { it.exists() }?.readBytes()
        override fun haptic() {}
    }

    private val clips = HashMap<SoundId, ShortArray>()

    /**
     * One scene of Dust Gate. [closeness] is the camera's (the game's own VIEW option goes 1 to 1.6);
     * [skip] seconds play before the picture starts. [drive] runs before every frame.
     */
    private fun scene(
        name: String, squad: List<Int>, seconds: Float, closeness: Float, skip: Float = 0f, seed: Long = 5L, lift: Float = 440f,
        setup: (World) -> Unit, drive: (World, Input, Float) -> Unit,
    ) {
        if (only.isNotEmpty() && name !in only) return
        val g = Game(P(), 2.75f).apply { resize(w, h); settings.tips = false; settings.hints = false }
        val world = World(Campaign.DUST_GATE, Loadout.decode(g.settings.loadout), seed = seed, squad = squad.map { Roster.byId(it)!! })
        setup(world)
        val renderer = Game::class.java.getDeclaredField("renderer").apply { isAccessible = true }.get(g) as Renderer
        renderer.hudHidden = true
        renderer.viewScale = closeness
        // [lift] centres the action above the middle of the screen, for something standing along the bottom.
        val view = RectF(0f, -lift, w.toFloat(), h.toFloat())
        val input = Input()
        val dt = 1f / fps
        val total = ((skip + seconds) * fps).toInt()
        val first = (skip * fps).toInt()
        val mix = FloatArray(((seconds + 0.1f) * Synth.RATE).toInt())
        val bmp = SkiaBitmap(w, h)
        val ff = ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${w}x$h", "-r", "$fps", "-i", "-",
            "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p", File(out, "$name.mp4").path)
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start()
        for (f in 0 until total) {
            val t = f * dt - skip
            input.clearEdges(); input.moveX = 0f; input.moveY = 0f; input.aimLen = 0f
            drive(world, input, t)
            repeat(3) { world.update(dt / 3f, input) }
            for (s in world.sounds) if (t >= 0f) {
                val vol = s.volume / (1f + dist(s.x, s.y, world.player.x, world.player.y) / 8f)
                val pcm = clips.getOrPut(s.id) { Synth.make(s.id) }
                val at = (t * Synth.RATE).toInt()
                for (i in pcm.indices) { if (at + i >= mix.size) break; mix[at + i] += pcm[i] / 32768f * vol }
            }
            world.sounds.clear(); world.voices.clear()
            // Before the picture starts the renderer still runs, so the camera and the roofs have settled.
            if (f < first && f % 3 != 0 && f < first - 20) continue
            renderer.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp), world, view, if (f == 0) 1f else dt, false)
            if (f >= first) ff.outputStream.write(bmp.b.readPixels()!!)
        }
        ff.outputStream.close()
        check(ff.waitFor() == 0) { "ffmpeg failed on $name" }
        val pcm = java.nio.ByteBuffer.allocate(mix.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (v in mix) pcm.putShort((kotlin.math.tanh(v) * 32000).toInt().toShort())
        val fmt = javax.sound.sampled.AudioFormat(Synth.RATE.toFloat(), 16, 1, true, false)
        javax.sound.sampled.AudioSystem.write(
            javax.sound.sampled.AudioInputStream(pcm.array().inputStream(), fmt, mix.size.toLong()),
            javax.sound.sampled.AudioFileFormat.Type.WAVE, File(out, "$name.wav"))
        println("$name: $seconds s")
    }

    private fun put(a: Actor, x: Float, y: Float, facing: Float) {
        a.x = x; a.y = y; a.lastX = x; a.lastY = y; a.facing = facing
    }

    private fun squadOf(w: World) = w.actors.filter { it.role == Role.TEAMMATE }
    private fun mate(w: World, id: Int) = w.actors.first { it.rosterId == id }
    /** The mission's own guards on their feet (not the dogs), nearest to ([x], [y]) first. No more are ever added. */
    private fun guards(w: World, x: Float, y: Float) = w.actors
        .filter { it.alive && it.team != w.playerTeam && it.role in setOf(Role.RIFLEMAN, Role.SHOTGUNNER, Role.HEAVY, Role.HANDLER) }
        .sortedBy { dist(it.x, it.y, x, y) }
    private fun clear(w: World, keep: Set<Actor>) {
        for (a in w.actors) if (a.team != w.playerTeam && a !in keep) { a.hp = 0f; a.alive = false }
    }
    /** You in front, the three behind in a loose line. */
    private fun line(w: World, x: Float, y: Float) {
        put(w.player, x, y, UP)
        squadOf(w).forEachIndexed { i, m -> put(m, x + (i - 1) * 2.1f, y + 1.7f + (i % 2) * 0.5f, UP) }
    }
    private fun healthy(w: World) { for (a in w.actors) if (a.team == w.playerTeam && !a.downed) a.hp = a.maxHp }
    private fun fire(w: World, input: Input) {
        val p = w.player
        val e = guards(w, p.x, p.y).firstOrNull { w.sightClear(p.x, p.y, it.x, it.y) } ?: return
        val a = atan2(e.y - p.y, e.x - p.x)
        input.aimX = cos(a); input.aimY = sin(a); input.aimLen = 1f
        if (p.weapon.mag == 0) input.reload = true
    }

    fun all() {
        // Podcast episode "Very quiet": the squad creeps up on a post, and Rook opens up with the machine gun.
        scene("quiet", listOf(3, 2, 4), 6f, 3.4f, skip = 0.4f, lift = 0f,
            setup = { w ->
                put(w.player, CX - 1.6f, 90.2f, UP); put(mate(w, 3), CX, 88.6f, UP)
                put(mate(w, 2), CX + 1.7f, 90.4f, UP); put(mate(w, 4), CX + 0.2f, 91.3f, UP)
                squadOf(w).forEach { it.brain = null; it.crouching = true }
                val g = guards(w, CX, 80f).take(9)
                clear(w, g.toSet())
                g.forEachIndexed { i, a -> a.brain = null; put(a, CX + (i % 5 - 2) * 1.5f + (i / 5) * 0.7f, 83.2f - (i / 5) * 1.6f, UP) }
            },
            drive = { w, input, t ->
                healthy(w); input.crouch = t < 1.6f
                val rook = mate(w, 3)
                if (t < 1.6f) for (m in squadOf(w)) w.moveActor(m, 0f, -0.35f / fps)
                else {
                    if (!w.alarm) w.raiseAlarmAt(CX, 84f)
                    val g = guards(w, rook.x, rook.y)
                    val a = UP + sin(t * 5f) * 0.55f
                    rook.crouching = false; rook.facing = a; rook.cooldown = 0f; rook.weapon.mag = 50
                    if ((t * fps).toInt() % 2 == 0) w.tryFire(rook)
                    if (t > 2.1f) g.forEach { it.facing = atan2(rook.y - it.y, rook.x - it.x); if (it.cooldown <= 0f && (it.x * 7 + t * 9).toInt() % 5 == 0) w.tryFire(it) }
                }
            })

        // 1. "Job security": straight into a firefight in the yard, a barrel going up.
        scene("1-firefight", listOf(3, 2, 4), 6f, 2.2f, skip = 1.7f,
            setup = { w ->
                line(w, 104f, 88.5f)
                val g = guards(w, 104f, 80f).take(12)
                clear(w, g.toSet())
                g.forEachIndexed { i, a -> put(a, 99f + i * 0.95f, 78.5f + (i % 3) * 1.2f, -UP); a.brain?.onDamaged(w, a, w.player) }
                w.command(Order.LOUD); w.command(Order.SPREAD)
            },
            drive = { w, input, t ->
                healthy(w); fire(w, input)
                for (at in listOf(-1.6f, 1.2f)) if (t >= at && t < at + 1f / fps) w.throwGrenade(w.player, GrenadeKind.FRAG, 8.5f, UP + (if (at < 0f) -0.2f else 0.3f))
            })

        // 2. "Four hundred of them": every guard in the mission, walking this way.
        scene("2-crowd", listOf(3, 2, 4), 6f, 2.0f, skip = 0.5f,
            setup = { w ->
                line(w, CX, 90f)
                squadOf(w).forEach { it.brain = null }
                val g = guards(w, CX, 84f)
                clear(w, g.toSet())
                                g.forEachIndexed { i, a -> a.brain = null; put(a, CX + (i % 7 - 3) * 1.8f + (i / 7 % 2) * 0.8f - 0.4f, 84f - (i / 7) * 1.5f, -UP) }
            },
            drive = { w, _, t ->
                guards(w, CX, 90f).forEach { a -> w.moveActor(a, 0f, (if (t < 0f) 0.4f else 0.75f) / fps); a.facing = -UP }
            })

        // 3. "Never run out of work": the same crowd, and the squad gets on with it.
        scene("3-work", listOf(3, 2, 4), 6f, 2.0f, skip = 0.6f,
            setup = { w ->
                line(w, CX, 90f)
                val g = guards(w, CX, 84f)
                clear(w, g.toSet())
                g.forEachIndexed { i, a -> put(a, CX + (i % 7 - 3) * 1.8f, 83f - (i / 7) * 1.5f, -UP); a.brain?.onDamaged(w, a, w.player) }
                w.command(Order.LOUD); w.command(Order.SPREAD)
            },
            drive = { w, input, _ -> healthy(w); fire(w, input) })

        // 4 and 5. Nova patches Rook up; "Is that a lot?"; and he's shot again.
        scene("4-patched", listOf(3, 4, 2), 8f, 2.9f, skip = 0.4f,
            setup = { w ->
                val far = guards(w, RX, 60f).first { it.role == Role.RIFLEMAN }
                clear(w, setOf(far))
                put(w.player, RX, 77f, UP)
                put(mate(w, 3), RX, 74.5f, UP); put(mate(w, 4), RX + 1f, 74.9f, UP); put(mate(w, 2), RX - 2.4f, 76f, UP)
                put(far, RX + 0.2f, 65.5f, -UP); far.brain = null
                squadOf(w).forEach { it.brain = null }
                w.applyDamage(mate(w, 3), 101f, null, 0f, 1f)
            },
            drive = { w, input, t ->
                val rook = mate(w, 3); val nova = mate(w, 4)
                input.crouch = true
                if (rook.downed && t < 4f) {
                    nova.facing = atan2(rook.y - nova.y, rook.x - nova.x)
                    // At half the medic's own speed, so it lasts the line.
                    w.reviveStep(nova, rook, 0.55f / fps)
                } else if (!rook.downed) { nova.crouching = false; if (t < 5.2f) rook.facing = UP + 1.2f }
                if (!rook.downed && t >= RESHOT && t < 7f) {
                    rook.hp = 1f
                    val s = w.actors.first { it.alive && it.team != w.playerTeam }
                    s.facing = atan2(rook.y - s.y, rook.x - s.x); s.bloom = 0f; s.cooldown = 0f
                    w.tryFire(s)
                }
            })

        // 6. "Door's open. Move.": the BREACH order: stack up, flashbang, in.
        scene("6-breach", listOf(1, 3, 4), 6f, 2.6f, skip = 0.3f,
            setup = { w ->
                val d = w.map.doors.minByOrNull { dist(it.x + 0.5f, it.y + 0.5f, 79f, 31.5f) }!!
                println("door ${d.x},${d.y} horizontal ${d.horizontal}")
                val x = d.x + 0.5f; val y = d.y + 0.5f
                put(w.player, x + 0.1f, y + 1.3f, UP) // nearer this door than the one behind
                // Already where the order stacks them: either side of the door.
                squadOf(w).forEachIndexed { i, m -> put(m, x + (if (i == 1) 1.1f else -1.1f), y + (if (i == 2) 2.1f else 1f), UP) }
                val g = guards(w, x, y).take(2)
                clear(w, g.toSet())
                g.forEachIndexed { i, a -> put(a, x - 1.5f + i * 3f, y - 3.6f, UP); a.brain = null; a.hp = 1f }
                w.command(Order.LOUD); w.command(Order.BREACH)
            },
            drive = { w, input, t ->
                healthy(w)
                // Once the flash is out, everyone goes in, you too.
                if (w.breach?.stage == 3 && w.player.y > 28.5f) { input.moveX = (79.5f - w.player.x).coerceIn(-1f, 1f); input.moveY = -0.8f }
                val b = w.breach
                if (b != null && (t * fps).toInt() % 10 == 0) if (System.getenv("REEL_LOG") != null) println("  breach t=%.2f stage %d".format(t, b.stage))
            })

        // 7. "Do we get overtime?": alarm, and the next shift arrives from every side.
        scene("7-overtime", listOf(3, 2, 4), 7f, 1.9f, skip = 0.4f,
            setup = { w ->
                put(w.player, RX, 66f, UP)
                put(mate(w, 3), RX + 1.6f, 64.7f, 0f); put(mate(w, 2), RX - 1.6f, 64.7f, 3.1416f); put(mate(w, 4), RX, 63.4f, UP)
                squadOf(w).forEach { it.brain = null }
                val g = guards(w, RX, 64.5f)
                clear(w, g.toSet())
                g.forEachIndexed { i, a ->
                    a.brain = null
                    val ang = i * 2.39996f; val r = 6.5f + (i % 4) * 1.3f
                    put(a, RX + cos(ang) * r * 0.85f, 64.5f + sin(ang) * r, ang + 3.1416f)
                }
            },
            drive = { w, _, t ->
                if (t >= 0f && !w.alarm) w.raiseAlarmAt(RX, 64.5f)
                guards(w, RX, 64.5f).forEach { a ->
                    val ang = atan2(64.5f - a.y, RX - a.x)
                    a.facing = ang
                    val d = dist(a.x, a.y, RX, 64.5f)
                    if (d > 3.9f) { val v = min(0.8f, d - 3.9f) / fps; w.moveActor(a, cos(ang) * v, sin(ang) * v) }
                }
            })
    }

    private companion object {
        /** The open ground in the south-east of the compound, and the main road. */
        const val CX = 106f
        const val RX = 63.5f
        /** When Rook's shot again, in "4-patched" (seconds). */
        const val RESHOT = 5.6f
    }
}
