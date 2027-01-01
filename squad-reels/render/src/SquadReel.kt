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
import kotlin.math.max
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
     * [cam] places the camera itself (x, y, closeness at a time) instead of following the player.
     * [deck]: people drawn on top of everything, for those aboard a boat.
     * [speed] is how fast the game runs at a time in the clip (slow motion); [drive] and [cam] get the game's own time.
     */
    private fun scene(
        name: String, squad: List<Int>, seconds: Float, closeness: Float, skip: Float = 0f, seed: Long = 5L, lift: Float = 440f,
        cam: ((Float) -> FloatArray)? = null, speed: (Float) -> Float = { 1f },
        level: com.breachline.game.core.Level = Campaign.DUST_GATE, deck: (World) -> List<Actor> = { emptyList() },
        setup: (World) -> Unit, drive: (World, Input, Float) -> Unit,
    ) {
        if (only.isNotEmpty() && name !in only) return
        val g = Game(P(), 2.75f).apply { resize(w, h); settings.tips = false; settings.hints = false }
        val world = World(level, Loadout.decode(g.settings.loadout), seed = seed, squad = squad.map { Roster.byId(it)!! })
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
        var clock = -skip
        val track = StringBuilder()
        val ppmOf = Renderer::class.java.getDeclaredField("ppm").apply { isAccessible = true }
        for (f in 0 until total) {
            val real = f * dt - skip
            val t = clock
            val step = dt * (if (real < 0f) 1f else speed(real))
            clock += step
            input.clearEdges(); input.moveX = 0f; input.moveY = 0f; input.aimLen = 0f
            drive(world, input, t)
            repeat(3) { world.update(step / 3f, input) }
            for (s in world.sounds) if (real >= 0f) {
                val c = cam?.invoke(t)
                val vol = s.volume / (1f + dist(s.x, s.y, c?.get(0) ?: world.player.x, c?.get(1) ?: world.player.y) / 8f)
                val pcm = clips.getOrPut(s.id) { Synth.make(s.id) }
                val at = (real * Synth.RATE).toInt()
                for (i in pcm.indices) { if (at + i >= mix.size) break; mix[at + i] += pcm[i] / 32768f * vol }
            }
            world.sounds.clear(); world.voices.clear()
            // Before the picture starts the renderer still runs, so the camera and the roofs have settled.
            if (f < first && f % 3 != 0 && f < first - 20) continue
            if (cam != null && f > 0) cam(t).let { renderer.camX = it[0]; renderer.camY = it[1]; renderer.viewScale = it[2] }
            renderer.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp), world, view, if (f == 0) 1f else if (cam != null) 0f else dt, false)
            deck(world).takeIf { it.isNotEmpty() }?.let { on ->
                val ppm = ppmOf.getFloat(renderer); val c = SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp)
                c.save(); c.translate(w / 2f, h / 2f); c.scale(ppm, ppm); c.translate(-renderer.camX, -renderer.camY)
                for (a in on) if (a.downed) Renderer::class.java.declaredMethods.first { it.name == "drawDowned" }.apply { isAccessible = true }.invoke(renderer, c, world, a)
                else Renderer::class.java.declaredMethods.first { it.name == "drawActor" }.apply { isAccessible = true }.invoke(renderer, c, a, 1f)
                c.restore()
            }
            if (f >= first) ff.outputStream.write(bmp.b.readPixels()!!)
            if (f >= first && cam != null) { // Where everyone is on the picture, for name tags: frame, name, x, y.
                val ppm = ppmOf.getFloat(renderer)
                for (a in world.actors) if ((a.role != Role.PLAYER || a.rosterId > 0) && a.x > 6f && (!a.boarded || a in deck(world))) track.append("${f - first},${if (a.alive || a.downed) a.callsignOrRole() else "BODY"},${((a.x - renderer.camX) * ppm + w / 2f).toInt()},${((a.y - renderer.camY) * ppm + h / 2f).toInt()}\n")
            }
        }
        ff.outputStream.close()
        check(ff.waitFor() == 0) { "ffmpeg failed on $name" }
        val pcm = java.nio.ByteBuffer.allocate(mix.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (v in mix) pcm.putShort((kotlin.math.tanh(v) * 32000).toInt().toShort())
        val fmt = javax.sound.sampled.AudioFormat(Synth.RATE.toFloat(), 16, 1, true, false)
        javax.sound.sampled.AudioSystem.write(
            javax.sound.sampled.AudioInputStream(pcm.array().inputStream(), fmt, mix.size.toLong()),
            javax.sound.sampled.AudioFileFormat.Type.WAVE, File(out, "$name.wav"))
        if (track.isNotEmpty()) File(out, "$name.csv").writeText(track.toString())
        println("$name: $seconds s")
    }

    private fun Actor.callsignOrRole() = Roster.byId(rosterId)?.callsign ?: role.name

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
        episode1()
        episode2()
        episode3()
        episode4()
        episode5()
        episode6()
        episode7()
        episode8()
        episode9()
        episode10()
        episode11()
        episode12()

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

    /** Everyone not in [keep] is gone, bodies and all. The player waits out of the picture. */
    private fun stage(w: World, keep: Set<Actor>) {
        clear(w, keep)
        for (a in w.actors) if (a.team != w.playerTeam && a !in keep) put(a, 4f, 4f, 0f)
        put(w.player, w.player.x, w.player.y + 14f, UP)
        squadOf(w).forEach { it.brain = null }
        keep.forEach { it.brain = null }
    }
    private fun walk(w: World, a: Actor, x: Float, y: Float, perSecond: Float, dt: Float): Boolean {
        val d = dist(a.x, a.y, x, y); if (d < 0.08f) return true
        val v = min(d, perSecond * dt); val ang = atan2(y - a.y, x - a.x)
        w.moveActor(a, cos(ang) * v, sin(ang) * v); return false
    }
    private fun face(a: Actor, b: Actor, off: Float = 0f) { a.facing = atan2(b.y - a.y, b.x - a.x) + off }
    private fun ease(a: Float, b: Float, t: Float): Float { val q = ((t - a) / (b - a)).coerceIn(0f, 1f); return q * q * (3 - 2 * q) }

    /** Episode 1, "Very quiet": the same moment twice (what they all heard, and what Vega saw), the dog, and the patching up. */
    private fun episode1() {
        // Everything's placed from where the mission starts: sand, trees and the road.
        var ox = 0f; var oy = 0f
        fun home(w: World) { ox = w.player.x; oy = w.player.y; println("start $ox,$oy") }
        // Rook's shot: he sees the guard coming up behind Nova, stands up, and takes the rest on himself.
        fun moment(name: String, seconds: Float, cam: (Float) -> FloatArray, speed: (Float) -> Float = { 1f }) {
            var last = 0f; var hits = 0
            lateinit var sneak: Actor; lateinit var late: List<Actor>
            scene(name, listOf(3, 4, 1), seconds, 3f, skip = 0.4f, lift = 0f, cam = cam, speed = speed,
                setup = { w ->
                    home(w)
                    val g = guards(w, CX, 80f).filter { it.role == Role.RIFLEMAN }.take(4)
                    stage(w, g.toSet()); sneak = g[0]; late = g.drop(1); last = -0.4f; hits = 0
                    put(mate(w, 3), ox + 4.2f, oy - 1.9f, UP); put(mate(w, 4), ox + 1.4f, oy - 4.8f, 2.6f); put(mate(w, 1), ox + 2.1f, oy - 0.9f, UP)
                    squadOf(w).forEach { it.crouching = true }
                    put(sneak, ox + 1.7f, oy - 11.1f, -UP)
                    late.forEachIndexed { i, a -> put(a, ox + 9.5f + i * 1.1f, oy - 8.2f + i * 0.6f, 3.14f) }
                },
                drive = { w, _, t ->
                    val dt = t - last; last = t
                    val rook = mate(w, 3); val nova = mate(w, 4); val knox = mate(w, 1)
                    if (!rook.downed) healthy(w)
                    if (t < 1.5f) {
                        w.moveActor(rook, 0f, -0.35f * dt); w.moveActor(knox, 0f, -0.35f * dt)
                        if (sneak.alive) { walk(w, sneak, ox + 1.6f, oy - 8.5f, 1.5f, dt); face(sneak, nova) }
                    } else if (!rook.downed) {
                        rook.crouching = false
                        val foe = if (sneak.alive) sneak else late.filter { it.alive }.minByOrNull { dist(it.x, it.y, rook.x, rook.y) }
                        if (foe != null) face(rook, foe, if (sneak.alive) 0f else sin(t * 9f) * 0.2f)
                        if (sneak.alive && t > 1.75f) sneak.hp = 1f
                        rook.weapon.mag = 50; rook.bloom = 0f
                        w.tryFire(rook)
                        if (t > 2f) { if (!w.alarm) w.raiseAlarmAt(ox, oy - 8f); walk(w, rook, ox + 2.7f, oy - 4.6f, 2.2f, dt) }
                        if (t > 1.9f) { nova.crouching = false; face(nova, if (t < 2.3f) sneak else late[0]); if (t > 2.4f) walk(w, nova, ox + 1.3f, oy - 3.4f, 1.8f, dt) }
                        if (t > 2.2f) face(knox, late[0])
                    }
                    if (t > 1.9f) late.forEachIndexed { i, a ->
                        if (!a.alive) return@forEachIndexed
                        a.hp = if (rook.downed) min(a.hp, 1f) else a.maxHp
                        walk(w, a, ox + 4.6f + i * 1.0f, oy - 9.3f + i * 0.9f, 4.2f, dt); face(a, rook, floatArrayOf(-0.34f, -0.45f, -0.85f)[i])
                        if (t > 3.1f && !rook.downed) w.tryFire(a)
                    }
                    // The four bullets.
                    if (hits < 4 && t >= floatArrayOf(3.2f, 3.5f, 3.8f, 4.15f)[hits]) {
                        val a = late[hits % 3]; val ang = atan2(rook.y - a.y, rook.x - a.x); hits++
                        w.applyDamage(rook, if (hits == 4) rook.hp + 5f else 15f, a, cos(ang), sin(ang))
                    }
                    if (rook.downed) { // Knox ends it, and Nova runs in.
                        knox.crouching = false
                        late.firstOrNull { it.alive }?.let { face(knox, it); knox.weapon.mag = 30; knox.bloom = 0f; w.tryFire(knox) }
                        if (walk(w, nova, rook.x - 0.8f, rook.y + 0.3f, 3f, dt)) nova.crouching = true
                        face(nova, rook)
                    }
                    w.actors.forEach { it.emote = null }
                })
        }
        // What everybody heard: only Rook, close, firing at who knows what.
        moment("ep1-loud", 4.2f, { t -> floatArrayOf(ox + 3.3f, oy - 2.5f, 5.4f + 0.3f * ease(1.3f, 3f, t)) })
        // What Vega saw: slowly outwards to the guard at the top, then full speed.
        moment("ep1-truth", 10f, { t -> val q = ease(-0.15f, 0.6f, t); floatArrayOf(ox + 3.3f + 0.3f * q, oy - 2.5f - 3.6f * q, 5.4f - 2.1f * q) }, { r -> if (r < 3.7f) 0.4f else 1f })

        // "You said sorry to the guard dog."
        var last = 0f; var bark = 0f; var ang = 0f
        lateinit var dog: Actor
        scene("ep1-dog", listOf(3, 4, 1), 6f, 3f, skip = 0.4f, lift = 0f, cam = { floatArrayOf(ox + 3.6f, oy - 3.7f, 5.2f) },
            setup = { w ->
                home(w)
                dog = w.actors.first { it.role == Role.DOG }
                stage(w, setOf(dog)); last = -0.4f; ang = 0f
                put(mate(w, 4), ox + 2.8f, oy - 1.0f, UP); put(mate(w, 1), ox + 4.3f, oy - 0.8f, UP)
                put(mate(w, 3), ox + 5.3f, oy - 5f, UP); put(dog, ox + 5f, oy - 3.7f, UP)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; healthy(w); dog.hp = dog.maxHp
                val rook = mate(w, 3); ang -= 2.0f * dt
                fun at(a: Float, m: Actor) { val x = ox + 3.6f + cos(a) * 1.7f; val y = oy - 4.9f + sin(a) * 2f; m.facing = atan2(y - m.y, x - m.x); w.moveActor(m, x - m.x, y - m.y) }
                at(ang, rook); at(ang + 0.72f + 0.08f * sin(t * 6f), dog)
                face(mate(w, 4), rook); face(mate(w, 1), rook)
                w.actors.forEach { it.emote = null }
                if (t >= bark && t >= 0f) { bark = t + 0.62f + 0.2f * sin(t * 7f); w.sound(SoundId.BARK, dog.x, dog.y) }
            })

        // "I took four bullets out of you."
        scene("ep1-patch", listOf(3, 4, 1), 5f, 3f, skip = 0.5f, lift = 0f, cam = { t -> floatArrayOf(ox + 2.5f, oy - 4.3f, 7.4f + 0.2f * t) },
            setup = { w ->
                home(w); stage(w, emptySet())
                put(mate(w, 3), ox + 2.7f, oy - 4.6f, UP); put(mate(w, 4), ox + 1.75f, oy - 4.3f, 0f); put(mate(w, 1), ox + 3.9f, oy - 2.6f, UP)
                w.applyDamage(mate(w, 3), 101f, null, 0f, 1f)
            },
            drive = { w, _, _ ->
                val rook = mate(w, 3); val nova = mate(w, 4); nova.crouching = true; face(nova, rook); mate(w, 1).emote = null
                if (rook.downed && rook.reviveProgress < 0.8f) w.reviveStep(nova, rook, 0.35f / fps)
            })
    }

    /** Episode 2, "Good view": Hawk's cover, Rook being hard to see, and what Hawk says when he thinks his microphone is off. */
    private fun episode2() {
        // Echo runs up the road; whoever comes at her drops, shot from somewhere out of the picture.
        fun run(name: String, seconds: Float, at: List<FloatArray>, speed: Float, stop: Float, cam: (Float, Actor) -> FloatArray, own: Set<Int> = emptySet()) {
            var last = 0f; lateinit var foes: List<Actor>; var echo: Actor? = null; val shot = HashSet<Int>()
            scene(name, listOf(10, 5, 3), seconds, 3f, skip = 0.4f, lift = 0f, cam = { t -> echo?.let { cam(t, it) } ?: floatArrayOf(RX, 80f, 4f) },
                setup = { w ->
                    val g = guards(w, RX, 70f).filter { it.role == Role.RIFLEMAN }.take(at.size)
                    stage(w, g.toSet()); foes = g; last = -0.4f; shot.clear()
                    echo = mate(w, 10); put(mate(w, 10), RX, 80f, UP); put(mate(w, 5), RX + 5f, 96f, UP); put(mate(w, 3), 4f, 6f, UP)
                    g.forEachIndexed { i, a -> put(a, RX + at[i][0], at[i][1], 0f) }
                },
                drive = { w, _, t ->
                    val dt = t - last; last = t; healthy(w); val e = mate(w, 10); val hawk = mate(w, 5)
                    if (t < stop) { e.facing = UP + 0.2f * sin(t * 2.2f); w.moveActor(e, sin(t * 2.2f) * 1.1f * dt, -speed * dt) } else e.facing = -UP + 0.28f
                    foes.forEachIndexed { i, a ->
                        if (!a.alive) return@forEachIndexed
                        val due = at[i][2]; face(a, e)
                        if (t > due - 1.1f) walk(w, a, e.x, e.y, 2.6f, dt)
                        if (t >= due) {
                            val by = if (i in own) e else hawk
                            if (i !in own) put(hawk, a.x + 1.5f, a.y + 13f, UP)
                            face(by, a); by.weapon.mag = 5; by.bloom = 0f; by.cooldown = 0f; a.hp = 1f
                            if (shot.add(i)) w.tryFire(by)
                            else if (t > due + 0.12f) w.applyDamage(a, 50f, by, cos(by.facing), sin(by.facing))
                        }
                    }
                    if (t > 0.1f && !w.alarm) w.raiseAlarmAt(RX, 70f)
                    w.actors.forEach { it.emote = null }
                })
        }
        run("ep2-cover", 6f, listOf(floatArrayOf(2.6f, 74.5f, 0.75f), floatArrayOf(-2.8f, 72.5f, 1.35f), floatArrayOf(2.7f, 69.5f, 2.0f), floatArrayOf(-2.4f, 67.5f, 2.6f), floatArrayOf(2.6f, 65f, 3.2f), floatArrayOf(-1.8f, 63f, 3.8f), floatArrayOf(2.2f, 60.5f, 4.4f)),
            3.3f, 99f, { _, e -> floatArrayOf(RX, e.y - 1.6f, 4.6f) })
        // Down Hawk's scope. She does these herself, stops, and turns to look straight at him.
        run("ep2-scope", 8f, listOf(floatArrayOf(2.4f, 73.6f, 1.3f), floatArrayOf(-2.4f, 71.6f, 2.0f), floatArrayOf(1.9f, 69.4f, 2.7f), floatArrayOf(-1.5f, 67.2f, 3.4f)),
            2.6f, 4.1f, { t, e -> floatArrayOf(e.x + 0.25f * sin(t * 1.3f), e.y + 0.2f * cos(t * 1.7f), 4.6f) }, setOf(0, 1, 2, 3))

        // "Rook is hard to see."
        var last = 0f; var hits = 0; lateinit var ring: List<Actor>
        scene("ep2-rook", listOf(3, 5, 10), 5f, 3f, skip = 0.4f, lift = 0f, cam = { t -> floatArrayOf(RX, 66.2f, 4.2f + 0.12f * t) },
            setup = { w ->
                ring = guards(w, RX, 70f).filter { it.role == Role.RIFLEMAN }.take(8); stage(w, ring.toSet()); last = -0.4f; hits = 0
                put(mate(w, 3), RX, 67f, UP); put(mate(w, 5), 4f, 6f, UP); put(mate(w, 10), 4f, 8f, UP)
                ring.forEachIndexed { i, a -> val g = i * 0.785f + 0.4f; put(a, RX + cos(g) * 2.9f, 67f + sin(g) * 4.4f, 0f) }
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; val rook = mate(w, 3); healthy(w)
                rook.facing = UP + t * 4.4f; rook.weapon.mag = 50; rook.bloom = 0f; w.tryFire(rook)
                w.moveActor(rook, 0.5f * cos(t * 2f) * dt, 0.4f * sin(t * 2f) * dt)
                if (!w.alarm) w.raiseAlarmAt(RX, 67f)
                ring.forEachIndexed { i, a -> a.hp = a.maxHp; face(a, rook, if (i % 2 == 0) 0.5f else -0.5f); if (t > 0f && ((t * fps).toInt() + i * 5) % 14 == 0) w.tryFire(a) }
                if (hits < 9 && t >= 0.35f + hits * 0.23f) { // Nine.
                    val a = ring[hits * 3 % 8]; val g = atan2(rook.y - a.y, rook.x - a.x); hits++; w.applyDamage(rook, 5f, a, cos(g), sin(g))
                }
                w.actors.forEach { it.emote = null }
            })
    }

    /** Episode 3, "The door": Drake blows a hole in a wall, and the camera finds the door that was there all along. */
    private fun episode3() {
        val door = 117; val row = 25; val hole = 120 // the storeroom's south wall
        var last = 0f; var boom = -1f; var set = false
        scene("ep3-door", listOf(7, 1), 9f, 3f, skip = 0.6f, lift = 0f,
            cam = { t -> val q = ease(5.2f, 6.6f, t); floatArrayOf(hole + 1.6f - 2.1f * q, row + 1.2f, 6.0f - 0.7f * q) },
            setup = { w ->
                stage(w, emptySet()); last = -0.6f; boom = -1f; set = false
                for (x in hole..hole + 1) w.map.setTile(x, row, com.breachline.game.core.Tile.THIN_WALL)
                w.map.door(door, row)!!.let { it.open = 1f; it.swing = -1f }
                put(w.player, 107.5f, 22.5f, UP) // indoors, out of the picture: takes the roof off
                put(mate(w, 7), hole + 0.9f, row + 2f, UP); put(mate(w, 1), door + 0.5f, row + 5.5f, UP)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; healthy(w)
                val drake = mate(w, 7); val knox = mate(w, 1)
                if (!set && t > -0.3f) { set = w.plantCharge(drake); if (System.getenv("REEL_LOG") != null) println("  charge $set") }
                if (set && boom < 0f && w.map.tile(hole, row) != com.breachline.game.core.Tile.THIN_WALL || boom < 0f && w.map.tile(hole + 1, row) != com.breachline.game.core.Tile.THIN_WALL) {
                    boom = t; w.breakWall(hole, row); w.breakWall(hole + 1, row); println("  boom at %.2f".format(t))
                }
                if (boom < 0f) { if (t > 0.1f) { walk(w, drake, hole + 2.6f, row + 3.6f, 2.4f, dt); drake.facing = atan2(row + 0.5f - drake.y, hole + 1f - drake.x); drake.crouching = t > 1f } }
                else {
                    drake.crouching = false
                    if (t < boom + 1.8f) drake.facing += 9f * dt // very pleased with himself
                    else { walk(w, drake, hole + 1f, row + 2.2f, 1.5f, dt); drake.facing = if (t > 6.8f) 3.1416f else UP }
                }
                if (t > 6.3f) { walk(w, knox, door + 0.5f, row - 1.6f, 1.7f, dt); knox.facing = UP }
                w.actors.forEach { it.emote = null }
            })
    }

    /** Episode 4, "The date": Hawk's impossible shot, Hawk and the crate, and the corner Echo went round. */
    private fun episode4() {
        var last = 0f; var shot = -1f; lateinit var foe: Actor
        // Along the road, from his rifle to the other end of it.
        scene("ep4-shot", listOf(5, 10), 4.5f, 3f, skip = 0.4f, lift = 0f,
            cam = { t -> val q = ease(1.0f, 1.6f, t); floatArrayOf(RX, 92f - 27f * q, 5f - 0.4f * sin(q * 3.14f)) },
            setup = { w ->
                foe = guards(w, RX, 70f).first { it.role == Role.RIFLEMAN }; stage(w, setOf(foe)); last = -0.4f; shot = -1f
                put(mate(w, 5), RX, 93f, UP); mate(w, 5).crouching = true; put(mate(w, 10), RX - 0.4f, 67.6f, UP); put(foe, RX + 1.2f, 62.4f, -UP)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; val hawk = mate(w, 5); val echo = mate(w, 10); healthy(w)
                face(hawk, foe); hawk.bloom = 0f
                if (t < 2f) w.moveActor(echo, 0f, -0.5f * dt)
                if (foe.alive && t > 0.4f) { walk(w, foe, echo.x + 0.6f, echo.y - 1.4f, 1.7f, dt); face(foe, echo) }
                if (shot < 0f && t >= 1f) { shot = t; hawk.weapon.mag = 5; hawk.cooldown = 0f; w.tryFire(hawk) }
                if (foe.alive && t >= 2.15f) { foe.hp = 1f; w.applyDamage(foe, 50f, hawk, 0f, -1f) }
                if (t > 2.7f) face(echo, hawk)
                w.actors.forEach { it.emote = null }
            })
        // And up close.
        var bumps = 0; var back = 0f
        scene("ep4-crate", listOf(5, 10), 5f, 3f, skip = 0.4f, lift = 0f, cam = { t -> floatArrayOf(RX - 0.5f, 76.3f, 6f + 0.12f * t) },
            setup = { w ->
                stage(w, emptySet()); last = -0.4f; bumps = 0; back = 0f
                w.map.setTile(63, 77, com.breachline.game.core.Tile.CRATE)
                put(mate(w, 5), RX, 81.3f, UP); put(mate(w, 10), RX, 74.9f, UP)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; val hawk = mate(w, 5); val echo = mate(w, 10)
                face(hawk, echo, 0.12f * sin(t * 3f))
                if (t < back) w.moveActor(hawk, 0f, 1.5f * dt)
                else if (bumps < 3 && t > 0f) {
                    w.moveActor(hawk, 0f, -2.6f * dt)
                    if (hawk.y < 78.42f) { bumps++; back = t + 0.32f; w.sound(SoundId.DOOR_KICK, hawk.x, hawk.y, 0.8f) }
                }
                if (bumps > 0) face(echo, hawk) else echo.facing = UP
                w.actors.forEach { it.emote = null }
            })
        // Mission three: she goes round the corner of a house, and he can't see her.
        scene("ep4-corner", listOf(10, 5), 10f, 3f, skip = 0.4f, lift = 0f,
            cam = { t -> val look = ease(4.2f, 4.9f, t) - ease(7.2f, 7.8f, t); floatArrayOf(98.6f + 0.9f * look * sin(t * 2.9f), 108f + 0.35f * look * cos(t * 2.2f), 5f) },
            setup = { w -> stage(w, emptySet()); last = -0.4f; put(mate(w, 10), 96.2f, 109f, 0f); put(mate(w, 5), 4f, 6f, UP) },
            drive = { w, _, t ->
                val dt = t - last; last = t; val e = mate(w, 10)
                if (t < 7.6f) { if (e.x < 99.45f) { walk(w, e, 99.6f, 108.7f, 1.6f, dt); e.facing = 0f } else { walk(w, e, 99.6f, 101.5f, 2.1f, dt); e.facing = UP } }
                else { walk(w, e, 99.4f, 107.6f, 3.4f, dt); e.facing = -UP }
                w.actors.forEach { it.emote = null }
            })
    }

    /** Episode 5, "Is that Command?": Rook and the wall, Drake holding his breath, ten of them climbing in, and who's singing. */
    private fun episode5() {
        var last = 0f; var bumps = 0; var back = 0f
        // "Rook. Wrong way. Rook. That is a wall. Rook!" The voice starts 0.4 s in.
        val wall = 26f
        scene("ep5-wall", listOf(3, 7), 8f, 3f, skip = 0.4f, lift = 0f, cam = { t -> floatArrayOf(122.6f, wall + 2.2f, 5f + 0.08f * t) },
            setup = { w -> stage(w, emptySet()); last = -0.4f; bumps = 0; back = 0f; put(mate(w, 3), 120.4f, wall + 3.4f, 0f); put(mate(w, 7), 4f, 6f, UP) },
            drive = { w, _, t ->
                val dt = t - last; last = t; val rook = mate(w, 3); healthy(w)
                if (t < 1.75f) { walk(w, rook, 125.3f, wall + 3.4f, 2.6f, dt); rook.facing = 0f }          // off he goes
                else if (t < 2.2f) rook.facing = 0f + (t - 1.75f) / 0.45f * -3.14f                          // oh
                else if (t < 3.1f) { walk(w, rook, 122.6f, wall + 3.2f, 3f, dt); rook.facing = 3.14f }       // the other way
                else {                                                                                   // and up, into a wall
                    rook.facing = UP + 0.1f * sin(t * 5f)
                    if (t < back) w.moveActor(rook, 0f, 1.7f * dt)
                    else { val y = rook.y; w.moveActor(rook, 0f, -2.8f * dt); if (bumps < 5 && y - rook.y < 0.4f * 2.8f * dt) { bumps++; back = t + 0.38f; w.sound(SoundId.DOOR_KICK, rook.x, rook.y, 0.7f) } }
                }
                w.actors.forEach { it.emote = null }
            })
        // Drake behind two crates, a guard on the other side of them.
        lateinit var guard: Actor
        scene("ep5-breath", listOf(7, 3), 6f, 3f, skip = 0.4f, lift = 0f, cam = { t -> floatArrayOf(RX - 0.2f, 76.9f, 6.2f + 0.35f * t) },
            setup = { w ->
                guard = guards(w, RX, 70f).first { it.role == Role.RIFLEMAN }; stage(w, setOf(guard)); last = -0.4f
                for (x in 62..63) w.map.setTile(x, 77, com.breachline.game.core.Tile.CRATE)
                put(mate(w, 7), 63f, 78.5f, UP); mate(w, 7).crouching = true; put(mate(w, 3), 4f, 6f, UP); put(guard, 61.6f, 76.2f, 0f)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t
                if (t < 2.2f) { walk(w, guard, 63.2f, 76.2f, 0.75f, dt); guard.facing = 0f } else guard.facing = -0.9f + 0.7f * sin(t * 1.6f)
                w.actors.forEach { it.emote = null }
            })
        // Night, the helicopter, and ten of them, one by one.
        val order = listOf(4, 8, 2, 10, 5, 6, 7, 3, 9, 1); var gone = -1f
        scene("ep5-ten", order, 10f, 3f, skip = 0.4f, lift = 0f, cam = { t -> floatArrayOf(RX - 0.6f, 82.9f, 3.35f + 0.05f * t) },
            setup = { w ->
                bring(w, order)
                stage(w, emptySet()); last = -0.4f; gone = -1f
                val h = com.breachline.game.core.Helicopter(RX, 80f, RX + 1f, 80f).also { it.alt = 0f; it.phase = com.breachline.game.core.HeliPhase.BOARDING }
                World::class.java.getDeclaredField("heli").apply { isAccessible = true }.set(w, h)
                order.forEachIndexed { i, id -> put(mate(w, id), RX + 0.35f * (if (i % 2 == 0) 1 else -1), 82.9f + i * 1.12f, UP) }
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; val h = w.heli!!
                for (id in order) mate(w, id).let { if (!it.boarded) { val near = it.y < h.doorY + 1.6f; walk(w, it, if (near) h.doorX else it.x, if (near) h.doorY else h.doorY, 1.85f, dt); it.facing = UP } }
                if (gone < 0f && order.all { mate(w, it).boarded }) { gone = t; println("  ten at %.2f".format(t)) }
                if (gone > 0f && t > gone + 0.9f && h.phase == com.breachline.game.core.HeliPhase.BOARDING) { h.phase = com.breachline.game.core.HeliPhase.DEPART; h.timer = 0f }
                w.toasts.clear(); w.actors.forEach { it.emote = null }
            })
        // The next mission. Somebody's humming.
        val stop = 3.75f
        scene("ep5-hum", listOf(3, 9, 1), 7f, 3f, skip = 0.4f, lift = 0f, cam = { t -> val q = min(t, stop); floatArrayOf(RX - 0.1f, 85.7f - 1.5f * q, 5.4f + 0.5f * ease(stop, 6f, t)) },
            setup = { w -> stage(w, emptySet()); last = -0.4f; listOf(3 to 85.0f, 9 to 86.8f, 1 to 88.4f).forEachIndexed { i, (id, y) -> put(mate(w, id), RX + floatArrayOf(0.3f, -0.6f, -1.3f)[i], y, UP) } },
            drive = { w, _, t ->
                val dt = t - last; last = t; val rook = mate(w, 3); val rest = listOf(9, 1).map { mate(w, it) }
                if (t < stop) { w.moveActor(rook, 0.55f * cos(t * 4.4f) * dt, -1.5f * dt); rook.facing = UP + 0.4f * sin(t * 4.4f); rest.forEach { w.moveActor(it, 0f, -1.5f * dt); it.facing = UP } }
                else { if (t > stop + 1.6f) rook.facing = UP + 2.6f * ease(stop + 1.6f, stop + 2.3f, t); rest.forEachIndexed { i, a -> if (t > stop + 0.9f + i * 0.15f) face(a, rook) } }
                w.actors.forEach { it.emote = null }
            })
    }

    /** A mission takes three: anybody else in [ids] comes along for the picture. */
    private fun bring(w: World, ids: List<Int>) = ids.filter { id -> w.actors.none { it.rosterId == id } }.forEachIndexed { i, id ->
        val r = Roster.byId(id)!!
        w.actors.add(Actor(9000 + i, Role.TEAMMATE, w.playerTeam, 4f, 4f, r.callsign, r.female, r.look).also { it.rosterId = r.id; it.squadRole = r.role; it.weapons.add(com.breachline.game.core.WeaponState(r.role.gun)) })
    }

    /** Episode 6, "Calling home": what they really did today, and who sits up at night. */
    private fun episode6() {
        val door = 117.5f; val row = 25; var last = 0f; var n = 0
        val rubble = com.breachline.game.core.Tile.RUBBLE; val thin = com.breachline.game.core.Tile.THIN_WALL
        // "Very boring."
        scene("ep6-boring", listOf(3, 7), 5f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(door + 0.6f + (if (t > 1.05f && t < 1.9f) 0.12f * sin(t * 70f) else 0f), 27.6f, 4.7f) },
            setup = { w ->
                stage(w, emptySet()); last = -0.6f; n = 0
                for (x in 119..121) w.map.setTile(x, row, thin)
                w.map.door(117, row)!!.let { it.open = 1f; it.swing = -1f }
                put(w.player, 107.5f, 22.5f, UP); put(mate(w, 3), door, 21.2f, -UP); put(mate(w, 7), 4f, 6f, UP)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; healthy(w); val rook = mate(w, 3)
                if (t > 0f) walk(w, rook, door + (if (rook.y > 26.6f) 0.5f else 0f), 30.6f, if (t < 1.1f) 4.6f else 5.2f, dt); rook.facing = if (t > 3f) UP else -UP
                if (n < 3 && t >= floatArrayOf(1.05f, 1.3f, 1.6f)[n]) {
                    w.chem.explode(floatArrayOf(118.4f, 120.6f, 116f)[n], 23.4f, 2.2f, 0f, null)
                    if (n == 1) for (x in 119..121) w.breakWall(x, row); n++
                }
                healthy(w); w.actors.forEach { it.emote = null }
            })
        // "Today I fixed a door."
        scene("ep6-door", listOf(7, 3), 4.5f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(door + 0.4f + (if (t > 1.3f && t < 1.7f) 0.1f * sin(t * 70f) else 0f), 26.6f, 6f) },
            setup = { w -> stage(w, emptySet()); last = -0.6f; n = 0; put(w.player, 107.5f, 22.5f, UP); put(mate(w, 7), door, 26.9f, UP); put(mate(w, 3), 4f, 6f, UP) },
            drive = { w, _, t ->
                val dt = t - last; last = t; healthy(w); val drake = mate(w, 7)
                if (t > 0.25f && t < 1.3f) walk(w, drake, door + 1.5f, 29f, 3f, dt)
                drake.facing = if (t < 2f) atan2(row + 0.5f - drake.y, door - drake.x) else drake.facing + 9f * dt * (if (t < 3.4f) 1f else 0f)
                if (n == 0 && t >= 1.3f) { n = 1; w.chem.explode(door, row + 0.5f, 1.6f, 0f, null); w.map.setTile(117, row, rubble) }
                healthy(w); w.actors.forEach { it.emote = null }
            })
        // "A colleague fell over."
        lateinit var foes: List<Actor>
        scene("ep6-colleague", listOf(8, 3), 6f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(RX - 0.2f, 77.6f + 0.75f * t, 4.5f) },
            setup = { w ->
                foes = guards(w, RX, 70f).filter { it.role == Role.RIFLEMAN }.take(4); stage(w, foes.toSet()); last = -0.6f
                put(mate(w, 3), RX, 76.6f, UP); put(mate(w, 8), RX + 0.1f, 77.5f, UP)
                foes.forEachIndexed { i, a -> put(a, RX - 2.4f + i * 1.5f, 72.6f - (i % 2) * 0.8f, -UP) }
                w.applyDamage(mate(w, 3), 101f, null, 0f, 1f)
                mate(w, 8).dragging = mate(w, 3); mate(w, 3).draggedBy = mate(w, 8)
            },
            drive = { w, _, t ->
                val dt = t - last; last = t; val wren = mate(w, 8); val rook = mate(w, 3); healthy(w)
                rook.bleedOut = 30f; rook.hp = max(rook.hp, 20f)
                if (wren.dragging == null) { wren.dragging = rook; rook.draggedBy = wren }
                w.moveActor(wren, 0.25f * sin(t * 1.3f) * dt, 0.95f * dt); wren.facing = UP
                if (!w.alarm) w.raiseAlarmAt(RX, 76f)
                foes.forEachIndexed { i, a ->
                    walk(w, a, a.x, a.y + 1f, 0.7f, dt); a.hp = a.maxHp
                    face(a, rook, floatArrayOf(-0.4f, 0.32f, -0.3f, 0.42f)[i] + 0.05f * sin(t * 6f + i))
                    if (((t * fps).toInt() + i * 5) % 11 == 0) { a.weapon.mag = 30; w.tryFire(a) }
                }
                w.actors.forEach { it.emote = null }
            })
        // "They look after me." Everybody asleep, and Bishop outside the door.
        val sleepers = listOf(3 to (118.9f to 21.6f), 4 to (120.2f to 22.3f), 7 to (118.7f to 23.2f), 8 to (120.3f to 23.7f), 1 to (119.5f to 20.6f))
        scene("ep6-guard", listOf(9, 3, 4), 8f, 3f, skip = 0.6f, lift = 0f, cam = { t -> val q = ease(1.2f, 4f, t); floatArrayOf(119.4f - 1.5f * q, 22.9f + 3.1f * q, 5.4f - 0.2f * q) },
            setup = { w ->
                bring(w, listOf(9) + sleepers.map { it.first }); stage(w, emptySet()); last = -0.6f
                w.map.door(117, row)!!.let { it.open = 1f; it.swing = -1f }
                put(w.player, 107.5f, 22.5f, UP); put(mate(w, 9), door + 0.2f, 27f, -UP)
                sleepers.forEachIndexed { i, (id, p) -> put(mate(w, id), p.first, p.second, i * 1.26f + 0.5f); mate(w, id).crouching = true }
            },
            drive = { w, _, t ->
                healthy(w); mate(w, 9).facing = -UP + 0.75f * sin(t * 0.8f); w.actors.forEach { it.emote = null }
            })
    }

    /** Episode 7, "Any questions?": the harbour at night, in the rain, from the fence to the boat. You are Knox. */
    private fun episode7() {
        val squad = listOf(3, 6, 4); val port = Campaign.NIGHT_TIDE; var last = 0f; var n = 0
        lateinit var foes: List<Actor>
        fun her(w: World) = w.ops.hostage!!
        /** Everybody there and dark; [g] guards stay, wherever they're put. */
        fun begin(w: World, g: Int, free: Boolean = true) {
            foes = guards(w, 60f, 60f).filter { it.role == Role.RIFLEMAN }.take(g); stage(w, foes.toSet()); last = -0.6f; n = 0
            w.player.rosterId = 1; w.player.disguise = Roster.byId(1)!!.look
            w.setLight(false, quiet = true); w.lights.searchlights.forEach { it.broken = true }
            if (free) { her(w).captive = false; her(w).brain = null; her(w).crouching = false }
        }
        fun tick(w: World, t: Float): Float {
            val dt = t - last; last = t; healthy(w); her(w).hp = her(w).maxHp; w.actors.forEach { it.emote = null }; return dt
        }
        fun shoot(w: World, a: Actor, t: Float, i: Int, every: Int) { if (((t * fps).toInt() + i * 4) % every == 0) { a.weapon.mag = 30; a.cooldown = 0f; w.tryFire(a) } }

        // "Lights off." Up a lane between the containers; a guard crosses ahead with his flashlight.
        val lane = 20f
        scene("ep7-dark", squad, 11f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { t -> floatArrayOf(lane, 61.6f - 0.5f * ease(0f, 6f, t), 3.7f) },
            setup = { w ->
                begin(w, 1); put(w.player, lane - 0.35f, 66f, UP); put(mate(w, 3), lane + 0.45f, 67.2f, UP); put(mate(w, 4), lane - 0.4f, 68.5f, UP); put(mate(w, 6), lane, 53.2f, -UP)
                put(her(w), 40f, 66f, 0f); put(foes[0], 15.6f, 60.4f, 0f)
            },
            drive = { w, input, t ->
                val dt = tick(w, t); val rook = mate(w, 3); val g = foes[0]; val sable = mate(w, 6); input.crouch = true
                for (a in listOf(rook, mate(w, 4), sable)) a.crouching = true
                if (t < 3.2f) { walk(w, w.player, lane - 0.35f, 62.9f, 1f, dt); walk(w, rook, lane + 0.45f, 63.9f, 1f, dt); walk(w, mate(w, 4), lane - 0.4f, 65.2f, 1f, dt) }
                for (a in listOf(w.player, rook, mate(w, 4))) a.facing = UP
                if (t in 3.3f..3.6f && !rook.lightOn) { rook.lightOn = true; w.sound(SoundId.SWITCH, rook.x, rook.y, 1f) }
                if (t > 6.9f && rook.lightOn) { rook.lightOn = false; w.sound(SoundId.SWITCH, rook.x, rook.y, 1f) }
                if (t > 3.9f) w.player.facing = -UP + 0.15f                         // Knox looks round at him
                if (g.alive) {
                    if (t < 4.1f) { walk(w, g, 20.1f, 60.4f, 1.15f, dt); g.facing = 0f }
                    else { val q = ease(4.1f, 4.9f, t); g.facing = 1.45f * q; if (t > 5.1f) walk(w, g, 20f, 61.2f, 0.5f, dt) }
                    if (t > 4.4f) { walk(w, sable, 20f, g.y - 0.75f, 3.4f, dt); sable.facing = -UP }
                    if (t > 6.7f) w.takedown(sable, g)
                } else { sable.crouching = false; sable.facing = -UP }
            })
        fun rain(on: Boolean) = com.breachline.game.core.Level::class.java.getDeclaredField("rain").apply { isAccessible = true }.setBoolean(port, on)
        // "You're safe now." The warehouse office: under a roof, so no rain.
        rain(false)
        scene("ep7-free", squad, 12f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { t -> floatArrayOf(48.3f, 94.6f, 4.6f) },
            setup = { w ->
                begin(w, 0, free = false); w.map.door(47, 90)!!.open = 1f
                put(w.player, 47.6f, 91.6f, -UP); put(mate(w, 6), 46.2f, 92.2f, UP); put(mate(w, 4), 47.4f, 91.9f, UP); put(mate(w, 3), 47.5f, 89f, UP)
                put(her(w), 49.6f, 95.7f, UP - 0.7f); w.setLight(true, quiet = true)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val h = her(w); val k = w.player
                if (t < 7.9f) { walk(w, k, 48.7f, 94.8f, 2.6f, dt); face(k, h) }
                walk(w, mate(w, 4), 46.3f, 94.6f, 1.6f, dt); walk(w, mate(w, 3), 47.4f, 92.6f, 1.6f, dt); mate(w, 6).facing = UP
                face(mate(w, 4), h); face(mate(w, 3), h)
                if (!h.captive) { h.brain = null; h.crouching = false; if (t < 8.3f) face(h, k) }
                if (t > 7.9f) { walk(w, k, 47.6f, 90.9f, 2.6f, dt); k.facing = atan2(90f - k.y, 47.5f - k.x) }
                if (t > 8.5f) { walk(w, h, 47.8f, 92.6f, 2.4f, dt); face(h, k) }
            })
        rain(true)
        // "How long have you worked together?" Running, with company.
        scene("ep7-run", squad, 10f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { t -> floatArrayOf(lane + 0.1f, 72.4f - 2.7f * t, 3.7f) },
            setup = { w ->
                begin(w, 4); put(w.player, lane, 70.4f, UP); put(her(w), lane + 0.3f, 72f, UP); put(mate(w, 4), lane - 0.4f, 73.5f, UP); put(mate(w, 3), lane + 0.45f, 74.5f, UP); put(mate(w, 6), lane - 0.3f, 69f, UP)
                foes.forEachIndexed { i, a -> put(a, lane - 0.7f + (i % 2) * 1.4f, 77.2f + (i / 2) * 1.2f, UP) }; w.raiseAlarmAt(lane, 74f)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val nova = mate(w, 4); val rook = mate(w, 3); val back = t in 2.6f..5.0f
                for ((i, a) in listOf(w.player, her(w), rook, mate(w, 6)).withIndex()) { w.moveActor(a, 0.12f * sin(t * 2f + i) * dt, -2.7f * dt); a.facing = UP }
                w.moveActor(nova, 0f, -2.7f * dt); nova.facing = if (back) -UP + 0.12f * sin(t * 9f) else UP
                if (t > 5.4f) rook.facing = -UP
                foes.forEachIndexed { i, a ->
                    a.hp = a.maxHp; w.moveActor(a, 0f, -2.65f * dt); a.facing = UP + floatArrayOf(-0.13f, 0.12f, 0.15f, -0.12f)[i]
                    if (t > 0.2f) shoot(w, a, t, i, 13)
                }
                if (back) shoot(w, nova, t, 0, 5); if (t > 5.4f) shoot(w, rook, t, 1, 6)
            })
        // "Is there a plan?" The decoy, and how long it works.
        scene("ep7-plan", squad, 9f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { floatArrayOf(66f, 56.2f, 3.3f) },
            setup = { w ->
                begin(w, 5); w.lights.searchlights.forEach { it.broken = false }
                for (x in 62..69) if (x != 65) w.map.setTile(x, 60, com.breachline.game.core.Tile.SANDBAG)
                put(w.player, 63.2f, 61.6f, UP); put(her(w), 65.4f, 63f, UP); put(mate(w, 6), 66.8f, 61.6f, UP); put(mate(w, 4), 68.4f, 61.7f, UP); put(mate(w, 3), 64.6f, 61.8f, UP)
                foes.forEachIndexed { i, a -> put(a, 62.6f + i * 1.5f, 51.6f + (i % 2) * 0.9f, -UP) }; w.raiseAlarmAt(66f, 58f)
            },
            drive = { w, input, t ->
                val dt = tick(w, t); val sable = mate(w, 6); input.crouch = true; for (a in squadOf(w)) a.crouching = true; her(w).crouching = true
                w.player.facing = atan2(her(w).y - w.player.y, her(w).x - w.player.x); her(w).facing = UP
                if (n == 0 && t >= 0.7f) { n = 1; w.grenades.add(com.breachline.game.core.Grenade(sable.x, sable.y - 0.4f, 2.9f, -9.2f, sable, GrenadeKind.DECOY)); w.sound(SoundId.PIN, sable.x, sable.y, 1f) }
                foes.forEachIndexed { i, a ->
                    a.hp = a.maxHp
                    val ang = i * 1.26f; val dx = w.chem.decoys.firstOrNull()?.x ?: 69.5f; val dy = w.chem.decoys.firstOrNull()?.y ?: 54f
                    when {
                        t < 2.3f + i * 0.08f -> { face(a, mate(w, 3), 0.25f * sin(t * 3f + i)); shoot(w, a, t, i, 12) }
                        t < 5f + i * 0.05f -> { walk(w, a, dx + 1.1f * cos(ang), dy + 1.1f * sin(ang), 5f, dt); a.facing = atan2(dy - a.y, dx - a.x) }
                        else -> { a.facing = atan2(61.5f - a.y, 66f - a.x) + 0.2f * sin(i * 2f); walk(w, a, 62.8f + i * 1.5f, 57f - (i % 2) * 0.8f, 5f, dt); shoot(w, a, t, i, 9) }
                    }
                }
                squadOf(w).forEachIndexed { i, a -> a.facing = UP + 0.1f * sin(t * 2f + i) }
            })
        // "Are you ever afraid?" The smoke, and one shot. Slow from the moment he sees the guard.
        val hit = 5.2f
        scene("ep7-afraid", squad, 12f, 3f, skip = 0.6f, lift = 0f, level = port, speed = { t -> if (t > 4.7f && t < 7.1f) 0.4f else 1f },
            cam = { t -> floatArrayOf(66.3f, 50.2f, 3.9f + 0.7f * ease(3.4f, 5.2f, t)) },
            setup = { w ->
                begin(w, 1); put(w.player, 65.6f, 53.6f, UP); put(her(w), 66.6f, 54.8f, UP); put(mate(w, 3), 66.9f, 56.2f, UP); put(mate(w, 4), 65.7f, 57.2f, UP); put(mate(w, 6), 65f, 52.2f, UP); put(foes[0], 60.4f, 48.6f, 0f)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val h = her(w); val rook = mate(w, 3); val g = foes[0]; g.hp = g.maxHp
                if (n == 0 && t >= 0.05f) { n = 1; w.sound(SoundId.HISS, 66f, 52f, 1f); for ((x, y) in listOf(64.2f to 51.4f, 67.6f to 49.6f, 65.4f to 47.4f, 68.8f to 53.4f, 62.6f to 48.8f)) w.chem.smokes.add(com.breachline.game.core.Smoke(x, y)) }
                if (t > 3.6f) w.chem.smokes.forEach { it.life = min(it.life, 1.9f - 0.55f * (t - 3.6f)).coerceAtLeast(0.55f) }
                val go = if (t < 3.7f) 1.05f else 0f
                w.moveActor(w.player, 0f, -go * dt); w.moveActor(h, 0f, -go * dt); w.moveActor(mate(w, 6), 0f, -go * dt); w.moveActor(mate(w, 4), 0f, -go * dt)
                h.facing = if (t < 3.8f) UP else if (t < hit) turn(h.facing, 3.1f, dt * 3f) else atan2(rook.y - h.y, rook.x - h.x)
                w.player.facing = if (t > hit) atan2(g.y - w.player.y, g.x - w.player.x) else UP; mate(w, 6).facing = UP
                g.facing = atan2(h.y - g.y, h.x - g.x); if (t > 3.6f) walk(w, g, 63.1f, h.y - 0.3f, 1.6f, dt)
                if (!rook.downed) {
                    if (t < 4.5f) { w.moveActor(rook, 0f, -go * dt); rook.facing = if (t > 4f) g.facing + 3.14f else UP }
                    else { walk(w, rook, h.x - 0.85f, h.y - 0.1f, 5.2f, dt); rook.facing = g.facing + 3.14f }
                }
                if (n == 1 && t >= hit) { n = 2; g.cooldown = 0f; g.weapon.mag = 5; w.tryFire(g); w.applyDamage(rook, 101f, null, 1f, 0f) }
                if (n == 2 && t >= hit + 0.55f) { n = 3; w.player.cooldown = 0f; w.tryFire(w.player); w.applyDamage(g, 999f, w.player, -1f, 0f) }
                if (rook.downed) { rook.bleedOut = 28f; rook.hp = 20f; if (t > hit + 0.5f) { walk(w, mate(w, 4), rook.x - 0.1f, rook.y + 0.8f, 4.5f, dt); face(mate(w, 4), rook); mate(w, 4).crouching = t > hit + 1.2f } }
            })
        // "Every time." Along the jetty to the boat.
        scene("ep7-jetty", squad, 9f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { t -> floatArrayOf(134.6f + 0.85f * t, 58.2f, 3.9f) },
            setup = { w ->
                begin(w, 0); put(mate(w, 4), 135f, 58.6f, 0f); put(mate(w, 3), 134f, 58.6f, 0f); put(w.player, 131.6f, 58.2f, 3.14f); put(her(w), 136.6f, 57.8f, 0f); put(mate(w, 6), 138.4f, 59f, 0f)
                w.applyDamage(mate(w, 3), 101f, null, 0f, 1f); boat(w, 146.4f, 58.6f, 3.14f)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val rook = mate(w, 3); val nova = mate(w, 4); boat(w, 146.4f, 58.6f + 0.05f * sin(t * 2f), 3.14f)
                rook.bleedOut = 24f; rook.hp = 20f; nova.dragging = rook; rook.draggedBy = nova
                w.moveActor(nova, 0.85f * dt, 0f); nova.facing = 3.14f
                w.moveActor(w.player, 0.85f * dt, 0f); w.player.facing = 3.14f + 0.35f * sin(t * 1.4f)
                walk(w, her(w), 142.6f, 57.9f, 0.95f, dt); her(w).facing = if (t > 2.4f) atan2(w.player.y - her(w).y, w.player.x - her(w).x) else 0f
                walk(w, mate(w, 6), 143.6f, 59.2f, 1.6f, dt); mate(w, 6).facing = 3.14f
            })
        // "What should I write about you?" Away by water, and the shipment goes up behind them.
        val crew = { w: World -> listOf(mate(w, 3), mate(w, 4), her(w), w.player, mate(w, 6)) }
        scene("ep7-boat", squad, 18f, 3f, skip = 0.6f, lift = 0f, level = port, deck = crew,
            cam = { t -> floatArrayOf(137.6f + 2.9f * ease(3.6f, 7f, t) + (if (t > 1.7f && t < 3.2f) 0.08f * sin(t * 70f) else 0f), 50.6f - 2f * t + 1.6f * ease(3.6f, 7f, t), 2.6f + 1.5f * ease(3.6f, 8f, t)) },
            setup = { w ->
                begin(w, 0); w.applyDamage(mate(w, 3), 101f, null, 0f, 1f)
                for ((x, y) in listOf(133 to 43, 133 to 49, 132 to 46)) for (i in 0..2) for (j in 0..1) w.map.setTile(x + i, y + j, com.breachline.game.core.Tile.CONTAINER)
            },
            drive = { w, _, t ->
                tick(w, t); mate(w, 3).bleedOut = 24f; mate(w, 3).hp = 20f
                w.decals.clear(); val x = 140.5f + 0.12f * sin(t * 1.3f); val y = 52.8f - 2f * t; boat(w, x, y, UP + 0.05f * sin(t * 1.1f))
                val at = listOf(0.05f to 0.35f, -0.3f to -0.35f, 0.38f to -0.3f, -0.2f to 1.35f, 0.12f to -1.15f)
                crew(w).forEachIndexed { i, a -> a.boarded = true; put(a, x + at[i].first, y + at[i].second, UP); a.brain = null }
                mate(w, 3).facing = UP; face(mate(w, 4), mate(w, 3)); face(her(w), mate(w, 3)); w.player.facing = -UP; mate(w, 6).facing = if (t < 3.4f) 3.0f else UP
                if (n < 3 && t >= floatArrayOf(1.7f, 2.05f, 2.4f)[n]) { val (bx, by) = listOf(134.6f to 50f, 133.6f to 47f, 134.8f to 44f)[n]; n++; w.chem.explode(bx, by, 4f, 0f, null, fireRadius = 2.2f); w.sound(SoundId.EXPLOSION, bx, by, 1f) }
            })
    }

    /** "Say please": the villa of Ash Trail, by day. Knox and Sable are stuck in a room of the east wing; Drake's outside. */
    private fun episode8() {
        val port = Campaign.ASH_TRAIL; val squad = listOf(6, 7); var last = 0f; var n = 0
        lateinit var foes: List<Actor>
        fun charge(w: World) = w.grenades.firstOrNull { it.kind == GrenadeKind.BREACH }
        fun begin(w: World, planted: Boolean = true) {
            last = -0.6f; n = 0; foes = guards(w, 65f, 27f).filter { it.role == Role.RIFLEMAN }.take(4); stage(w, foes.toSet())
            w.player.rosterId = 1; w.player.disguise = Roster.byId(1)!!.look
            for (y in 31..37) for (x in 63..67) if (w.map.tile(x, y) !in setOf(w.map.tile(64, 32))) w.map.setTile(x, y, w.map.tile(64, 32))
            for ((x, y) in listOf(62 to 33, 68 to 33, 68 to 34, 63 to 30, 64 to 30, 66 to 30, 67 to 30, 63 to 38, 67 to 38)) w.map.setTile(x, y, com.breachline.game.core.Tile.WALL)
            for (x in 64..66) w.map.setTile(x, 38, com.breachline.game.core.Tile.THIN_WALL)                     // where a door could be
            w.map.doors.removeAll { it.y in 33..34 && it.x in 60..69 }
            for ((x, y) in listOf(63 to 35, 63 to 36, 67 to 36)) w.map.setTile(x, y, w.map.tile(64, 24))
            val grass = w.map.tile(64, 39)
            for (y in 40..46) for (x in 57..70) w.map.setTile(x, y, grass)
            for (x in 60..64) w.map.setTile(x, 45, com.breachline.game.core.Tile.HEDGE)
            put(w.player, 63.7f, 31.7f, 0.5f); put(mate(w, 6), 67.3f, 31.7f, 2.6f); put(mate(w, 7), 62.7f, 39.55f, -UP)
            foes.forEachIndexed { i, a -> put(a, 64.2f + i * 0.9f, 28.6f - (i % 2) * 0.9f, -UP) }
            if (planted) w.grenades.add(com.breachline.game.core.Grenade(65.5f, 39.05f, 0f, 0f, mate(w, 7), GrenadeKind.BREACH).apply { targetX = 65; targetY = 38 })
            w.raiseAlarmAt(65f, 31f)
        }
        fun tick(w: World, t: Float): Float {
            val dt = t - last; last = t; healthy(w); w.actors.forEach { it.emote = null; if (it.team == w.playerTeam) it.stunTimer = 0f }; charge(w)?.fuse = 9f; foes.forEach { it.hp = it.maxHp }; return dt
        }
        /** Everything they have, at the doorway. */
        fun storm(w: World, t: Float, every: Int = 8, x: Float = 65.5f) = foes.forEachIndexed { i, a ->
            a.facing = atan2(34.5f - a.y, x + 0.35f * sin(t * 3f + i) - a.x)
            if (((t * fps).toInt() + i * 5) % (every * 2) < every && ((t * fps).toInt() + i * 3) % 3 == 0) { a.weapon.mag = 30; a.cooldown = 0f; w.tryFire(a) }
        }
        fun wait(w: World, t: Float) {
            w.player.facing = 0.35f + 0.08f * sin(t * 1.7f); mate(w, 6).facing = 2.7f + 0.1f * sin(t * 2.1f); mate(w, 7).facing = -UP + 0.15f * sin(t * 0.9f)
        }
        val room = { _: Float -> floatArrayOf(65.5f, 31.3f, 3.9f) }
        scene("ep8-shut", squad, 13f, 3f, skip = 0.6f, lift = 0f, level = port, cam = room, setup = { begin(it) },
            drive = { w, input, t -> tick(w, t); input.crouch = true; mate(w, 6).crouching = true; wait(w, t); w.map.door(65, 30)?.hp = 100f; storm(w, t) })
        scene("ep8-lean", squad, 14f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { floatArrayOf(64f, 38.2f, 4.6f) }, setup = { begin(it) },
            drive = { w, input, t -> tick(w, t); input.crouch = true; mate(w, 6).crouching = true; wait(w, t); w.map.door(65, 30)?.hp = 100f; storm(w, t, 12) })
        scene("ep8-busy", squad, 16f, 3f, skip = 0.6f, lift = 0f, level = port, cam = room, setup = { begin(it) },
            drive = { w, input, t ->
                tick(w, t); input.crouch = true; mate(w, 6).crouching = true; wait(w, t); val d = w.map.door(65, 30)!!
                if (t < 0.7f) d.hp = 100f else if (!d.destroyed) w.damageDoor(d, 500f, foes[0])
                storm(w, t)
            })
        scene("ep8-boom", squad, 17f, 3f, skip = 0.6f, lift = 0f, level = port,
            cam = { t -> floatArrayOf(64.9f + (if (t > 1f && t < 1.7f) 0.09f * sin(t * 80f) else 0f), 36.4f + 9.2f * ease(1.7f, 4.8f, t), 4.1f + 0.5f * ease(3.4f, 5.4f, t)) },
            setup = { w -> begin(w); w.map.door(65, 30)!!.destroyed = true },
            drive = { w, input, t ->
                val dt = tick(w, t); val knox = w.player; val sable = mate(w, 6); val drake = mate(w, 7); if (t < 1.4f) { wait(w, t); input.crouch = true; sable.crouching = true } else sable.crouching = false
                if (n == 0 && t >= 1f) { n = 1; charge(w)?.fuse = 0f; w.breakWall(64, 38); w.breakWall(66, 38) }
                if (n == 1 && t >= 1.5f) { n = 2; w.sound(SoundId.HISS, 65f, 35f, 0.8f); w.chem.smokes.add(com.breachline.game.core.Smoke(65.5f, 34.6f)) }
                fun run(a: Actor, from: Float, x: Float, vararg path: Pair<Float, Float>) {
                    if (t < from) return
                    val to = path.firstOrNull { it.second > a.y + 0.15f } ?: (x to 46.5f)
                    if (dist(a.x, a.y, to.first, to.second) > 0.1f) { a.facing = turn(a.facing, atan2(to.second - a.y, to.first - a.x), dt * 14f); walk(w, a, to.first, to.second, 4.6f, dt) }
                    else a.facing = turn(a.facing, when (a) { knox -> 0f; drake -> 3.14f; else -> -0.6f }, dt * 6f)
                }
                run(sable, 1.35f, 63.1f, 66.2f to 36.6f, 65.9f to 39.6f, 65.9f to 45.9f)
                run(knox, 1.75f, 64.7f, 65f to 36.6f, 65.3f to 39.6f, 65.7f to 45.9f)
                run(drake, 3.1f, 66.5f, 64f to 41f, 65.6f to 45.9f)
                if (t < 4f) storm(w, t, x = if (t < 1.3f) 65.5f else 61.5f)
            })
        // Before any of it: the first shots, and what Drake did about them.
        scene("ep8-before", squad, 9f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { floatArrayOf(64.6f, 40.4f, 4.3f) }, setup = { w -> begin(w, planted = false); put(mate(w, 7), 62.6f, 43.6f, -UP) },
            drive = { w, input, t ->
                val dt = tick(w, t); val drake = mate(w, 7); input.crouch = true; mate(w, 6).crouching = true; w.player.facing = 0.35f; mate(w, 6).facing = 2.7f; w.map.door(65, 30)?.hp = 100f
                if (t > 0.9f) storm(w, t)
                when {
                    t < 1.2f -> drake.facing = -UP
                    t < 1.5f -> drake.facing = turn(drake.facing, UP + 0.6f, dt * 14f)
                    n == 0 -> { if (walk(w, drake, 65.5f, 39.75f, 5.2f, dt) || drake.y < 39.85f) { drake.facing = UP; if (t > 2.6f) { n = 1; w.plantCharge(drake) } } else drake.facing = atan2(39.7f - drake.y, 65.5f - drake.x) }
                    t < 3.2f -> drake.facing = UP
                    else -> { if (dist(drake.x, drake.y, 62.7f, 39.55f) > 0.1f) { drake.facing = 3.14f; walk(w, drake, 62.7f, 39.55f, 2.6f, dt) } else drake.facing = turn(drake.facing, -UP, dt * 6f) }
                }
            })
    }

    /** Episode 9, "Day off": what Nova's other days are like. */
    private fun episode9() {
        val villa = Campaign.ASH_TRAIL; var last = 0f; var n = 0; lateinit var foes: List<Actor>
        fun down(w: World) { w.applyDamage(mate(w, 3), 101f, null, 0f, 1f); mate(w, 4).dragging = mate(w, 3); mate(w, 3).draggedBy = mate(w, 4) }
        fun tick(w: World, t: Float): Float {
            val dt = t - last; last = t; healthy(w); mate(w, 3).let { if (it.downed) { it.bleedOut = 28f; it.hp = 20f } }; w.actors.forEach { it.emote = null }; w.toasts.clear(); return dt
        }
        fun drag(w: World, dx: Float, dy: Float, dt: Float) {
            val nova = mate(w, 4); val rook = mate(w, 3); if (nova.dragging == null) { nova.dragging = rook; rook.draggedBy = nova }
            w.moveActor(nova, dx * dt, dy * dt); nova.facing = atan2(-dy, -dx)
        }
        fun burn(w: World, x: Float, y: Float) { if (w.chem.fireAt(x, y) < 0.3f) w.chem.igniteAt(x, y, 0.9f) }
        // "It's fine."
        scene("ep9-fine", listOf(3, 4), 6f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(RX - 0.1f, 76.4f, 4.6f + 0.12f * t) },
            setup = { w ->
                foes = guards(w, RX, 70f).filter { it.role == Role.RIFLEMAN }.take(5); stage(w, foes.toSet()); last = -0.6f
                put(mate(w, 3), RX, 76.4f, UP); put(mate(w, 4), RX + 0.4f, 82.6f, UP); w.applyDamage(mate(w, 3), 101f, null, 0f, 1f); w.raiseAlarmAt(RX, 76f)
                foes.forEachIndexed { i, a -> put(a, RX - 2.6f + i * 1.3f, 72.2f - (i % 2) * 0.8f, -UP) }
            },
            drive = { w, _, t ->
                val dt = tick(w, t)
                foes.forEachIndexed { i, a -> a.hp = a.maxHp; face(a, mate(w, 3), floatArrayOf(-0.42f, 0.36f, -0.34f, 0.4f, 0.46f)[i] + 0.06f * sin(t * 6f + i)); if (((t * fps).toInt() + i * 5) % 9 == 0) { a.weapon.mag = 30; a.cooldown = 0f; w.tryFire(a) } }
                if (t > 2.6f) walk(w, mate(w, 4), RX + 0.3f, 77.7f, 3.6f, dt); face(mate(w, 4), mate(w, 3))
            })
        // "A river. A fire. A kitchen."
        scene("ep9-river", listOf(3, 4), 4f, 3f, skip = 0.6f, lift = 0f, level = Campaign.NIGHT_TIDE, cam = { floatArrayOf(138.6f, 48f, 4.9f) },
            setup = { w -> stage(w, emptySet()); last = -0.6f; w.setLight(true, quiet = true); put(mate(w, 4), 140.4f, 48f, 0f); put(mate(w, 3), 141.3f, 48f, 0f); down(w) },
            drive = { w, _, t ->
                tick(w, t); val x = 140.6f - 1.5f * (t + 0.6f); put(mate(w, 4), x, 48f + 0.05f * sin(t * 3f), 0f); put(mate(w, 3), x + 0.95f, 48f, 0f); w.decals.clear()
                if (((t + 1f) * fps).toInt() % 3 == 0 && x > 137.6f) w.particles.add(com.breachline.game.core.Particle(x + 0.9f, 48f + 0.4f * sin(t * 40f), 0.5f, 0.8f * sin(t * 31f), 0.7f, com.breachline.game.core.PKind.SMOKE, 0.16f))
            })
        scene("ep9-fire", listOf(3, 4), 4f, 3f, skip = 0.9f, lift = 0f, level = villa, cam = { floatArrayOf(60f, 16.6f, 4.9f) },
            setup = { w -> stage(w, emptySet()); last = -0.9f; put(mate(w, 4), 59.6f, 17f, 3.14f); put(mate(w, 3), 58.7f, 17f, 3.14f); down(w) },
            drive = { w, _, t ->
                for (x in 53..56) for (y in 11..23) if ((x * 7 + y * 5) % 3 != 0) burn(w, x + 0.5f, y + 0.5f); burn(w, 59.5f, 13.5f); burn(w, 60.5f, 21.5f)
                drag(w, 1.15f, 0.1f * sin(t * 3f), tick(w, t)); w.actors.forEach { it.burning = 0f }
            })
        scene("ep9-kitchen", listOf(3, 4), 4f, 3f, skip = 0.6f, lift = 0f, level = villa, cam = { floatArrayOf(62.9f, 26.8f, 4.9f) },
            setup = { w ->
                stage(w, emptySet()); last = -0.6f; n = 0; put(w.player, 33f, 36f, UP); w.map.door(62, 26)!!.destroyed = true; for (x in 63..67) for (y in 25..29) { w.map.setTile(x, y, com.breachline.game.core.Tile.WOOD); w.chem.resetTile(y * w.map.w + x) }
                put(mate(w, 4), 63.6f, 26.5f, 0f); put(mate(w, 3), 64.5f, 26.5f, 0f); down(w)
            },
            drive = { w, _, t ->
                burn(w, 65.5f, 25.5f); burn(w, 64.5f, 25.5f); burn(w, 65.5f, 28.5f); w.actors.forEach { it.burning = 0f }; if (n == 0 && t > 0.55f) { n = 1; w.chem.explode(65.4f, 24.9f, 3f, 0f, null, fireRadius = 1.6f); w.sound(SoundId.EXPLOSION, 66.5f, 24.8f, 0.9f) }
                drag(w, -0.9f, 0f, tick(w, t))
            })
        // "Nobody asks you." Everybody goes home, and she sits down for a moment.
        val going = listOf(1, 8, 2, 3)
        scene("ep9-alone", listOf(3, 4, 8), 9f, 3f, skip = 0.6f, lift = 0f, cam = { t -> val q = ease(2.4f, 7.5f, t); floatArrayOf(RX - 0.2f + 0.4f * q, 84.4f + 0.9f * q, 3.7f + 0.8f * q) },
            setup = { w ->
                bring(w, listOf(1, 2, 3, 4, 8)); stage(w, emptySet()); last = -0.6f
                World::class.java.getDeclaredField("heli").apply { isAccessible = true }.set(w, com.breachline.game.core.Helicopter(RX, 80f, RX + 1f, 80f).also { it.alt = 0f; it.phase = com.breachline.game.core.HeliPhase.BOARDING })
                going.forEachIndexed { i, id -> put(mate(w, id), RX + 0.4f * (if (i % 2 == 0) 1 else -1), 83.6f + i * 1.25f, UP) }; put(mate(w, 4), RX + 0.9f, 88.6f, UP)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val h = w.heli!!; val nova = mate(w, 4)
                for (id in going) mate(w, id).let { a ->
                    if (a.boarded) return@let
                    if (id == 3 && t > 2.1f) { a.facing = turn(a.facing, atan2(nova.y - a.y, nova.x - a.x), dt * 4f); return@let }   // Rook looks back
                    val near = a.y < h.doorY + 1.6f; walk(w, a, if (near) h.doorX else a.x, h.doorY, 1.5f, dt); a.facing = UP
                }
                if (t < 1.1f) { w.moveActor(nova, 0f, -1.1f * dt); nova.facing = UP } else { nova.crouching = true; nova.facing = turn(nova.facing, -UP - 0.5f, dt * 2f) }
            })
    }

    /** Episode 11, "Not the same": one shot, three guards, three answers. All on a yard of our own, south is where the squad is. */
    private fun episode11() {
        val sand = com.breachline.game.core.Tile.SAND; val bag = com.breachline.game.core.Tile.SANDBAG; val wall = com.breachline.game.core.Tile.WALL
        var last = 0f; var n = 0; var leg = 0; lateinit var foes: List<Actor>; lateinit var world: World
        fun yard(w: World, count: Int) {
            world = w; last = -9f; n = 0; leg = 0; bring(w, listOf(1, 2, 3, 4)); w.chem.oil.fill(0f)
            foes = guards(w, 97f, 78f).filter { it.role == Role.RIFLEMAN }.take(count).sortedBy { w.actors.indexOf(it) }; stage(w, foes.toSet())
            for (x in 84..111) for (y in 62..98) w.map.setTile(x, y, sand)
            w.chem.props.removeAll { it.x in 84f..112f && it.y in 62f..99f }
            for (id in 1..4) put(mate(w, id), 94f + id, 96f, UP)
        }
        fun tick(w: World, t: Float): Float {
            val dt = if (last < -8f) 1f / fps else t - last; last = t; healthy(w); foes.forEach { it.hp = it.maxHp; it.emote = null }; w.actors.forEach { it.emote = null }; w.toasts.clear(); put(w.player, 97f, 98f, -UP); return dt
        }
        fun shoot(w: World, a: Actor, x: Float, y: Float) { a.facing = atan2(y - a.y, x - a.x); a.weapon.mag = 30; a.cooldown = 0f; w.tryFire(a) }
        fun go(w: World, a: Actor, x: Float, y: Float, v: Float, dt: Float): Boolean { if (walk(w, a, x, y, v, dt)) return true; a.facing = turn(a.facing, atan2(y - a.y, x - a.x), dt * 14f); return false }
        // "I have a family!"
        scene("ep11-quit", listOf(1, 2, 3, 4), 4f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(97f + (if (t < 0.5f) 0.08f * (0.5f - t) * sin(t * 90f) else 0f), 78.5f, 6.4f - 0.5f * ease(0f, 0.3f, t)) },
            setup = { w -> yard(w, 1); w.map.setTile(95, 79, bag); w.map.setTile(98, 79, bag); w.map.setTile(99, 79, bag); put(foes[0], 97f, 77.4f, -UP); put(mate(w, 1), 96.1f, 84.4f, UP); put(mate(w, 3), 98f, 84.8f, UP) },
            drive = { w, input, t ->
                val dt = tick(w, t); val g = foes[0]
                if (n == 0 && t >= 0f) { n = 1; shoot(w, mate(w, 1), 95.5f, 79.5f); shoot(w, mate(w, 3), 98.7f, 79.4f); w.sound(SoundId.EXPLOSION, 97f, 79f, 0.5f) }
                if (t > 0.3f) { g.surrendered = true; g.facing = -UP + 0.07f * sin(t * 31f) }
                if (t > 0.9f) { walk(w, mate(w, 1), 96.2f, 81.3f, 1.6f, dt); walk(w, mate(w, 3), 97.9f, 81.6f, 1.6f, dt) }; mate(w, 1).facing = UP + 0.12f; mate(w, 3).facing = UP - 0.12f
            })
        // The three of them, and one shot.
        scene("ep11-three", listOf(1, 2, 3, 4), 6f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(97f + (if (t > 1.3f && t < 1.7f) 0.15f * (1.7f - t) * sin(t * 90f) else 0f), 78.6f, 3.9f) },
            setup = { w ->
                yard(w, 3); for (x in 96..97) w.map.setTile(x, 75, wall); for (x in 93..94) w.map.setTile(x, 80, bag); w.map.setTile(99, 79, bag)
                foes.forEachIndexed { i, a -> put(a, 94.3f + i * 2.7f, 77.6f, -UP) }; put(mate(w, 3), 98.2f, 88.5f, UP)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val (a, b, c) = foes
                if (t < 1.3f) foes.forEachIndexed { i, g -> g.facing = -UP + 0.06f * sin(t * 2f) }                      // all exactly the same
                if (n == 0 && t >= 1.3f) { n = 1; shoot(w, mate(w, 3), 99.5f, 79.4f); w.sound(SoundId.EXPLOSION, 97f, 80f, 0.35f) }
                if (t > 1.5f) {
                    if (t < 2.5f) go(w, a, 94f, 79.3f, 3.4f, dt) else { a.facing = -UP - 0.25f; if (((t * fps).toInt()) % 7 == 0) shoot(w, a, 95.6f, 90f) }
                    val legs = listOf(95.3f to 76.5f, 95.3f to 74.4f, 97f to 74.4f); if (leg < 3) { if (go(w, b, legs[leg].first, legs[leg].second, 4.6f, dt)) leg++ } else { b.crouching = true; b.facing = -UP }
                    c.surrendered = true; c.facing = -UP + 0.08f * sin(t * 31f)
                }
            })
        // "I'm going in!"
        scene("ep11-one", listOf(1, 2, 3, 4), 5f, 3f, skip = 0.6f, lift = 0f, cam = { t -> floatArrayOf(97f + (foes[0].x - 97f) * 0.25f, foes[0].y + 3f, 3.8f) },
            setup = { w ->
                yard(w, 1); for (x in 94..95) w.map.setTile(x, 72, bag); for (x in 98..99) w.map.setTile(x, 76, bag); for (x in 94..95) w.map.setTile(x, 80, bag); for (x in 96..98) w.map.setTile(x, 84, bag)
                put(foes[0], 95f, 71.2f, -UP); put(mate(w, 1), 95.2f, 88.2f, UP); listOf(97f, 98.8f, 93.6f).forEachIndexed { i, x -> put(mate(w, i + 2), x, 88.4f + i % 2 * 0.5f, UP) }
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val g = foes[0]; val f = (t * fps).toInt()
                val stops = listOf(floatArrayOf(0.15f, 96.6f, 72.6f), floatArrayOf(0.55f, 99f, 75.3f), floatArrayOf(1.55f, 97f, 76.8f), floatArrayOf(1.95f, 95f, 79.3f), floatArrayOf(2.95f, 96.4f, 81.2f), floatArrayOf(3.3f, 97.5f, 83.3f))
                val to = stops.lastOrNull { t >= it[0] }; val there = to == null || walk(w, g, to[1], to[2], 6.2f, dt); g.sprinting = !there; g.crouching = there
                g.facing = turn(g.facing, if (there || to == null) atan2(88f - g.y, 96.5f - g.x) else atan2(to[2] - g.y, to[1] - g.x), dt * 16f)
                if (t > 0.1f && f % 5 == 0) { g.weapon.mag = 30; g.cooldown = 0f; val k = g.facing; g.facing = atan2(88f - g.y, 92.4f + (f / 5 % 2) * 7.8f - g.x); w.tryFire(g); if (!there) g.facing = k }
                for ((i, m) in (listOf(1, 2, 3, 4).map { mate(w, it) }).withIndex()) { face(m, g, if (i % 2 == 0) 0.2f else -0.2f); if (t > 0.3f && t < 3.9f && (f + i * 4) % 13 == 0) { m.weapon.mag = 30; m.cooldown = 0f; w.tryFire(m) }; if (t > 3.9f) { face(m, g); walk(w, m, m.x, 88.9f, 1f, dt) } }
            })
        // "I'm staying here."
        scene("ep11-two", listOf(1, 2, 3, 4), 9f, 3f, skip = 0.6f, lift = 0f, cam = { floatArrayOf(97f, 81f, 3.7f) },
            setup = { w ->
                yard(w, 1); for (x in 93..100) { w.map.setTile(x, 75, wall); if (x !in 97..98) w.map.setTile(x, 81, wall) }; for (y in 75..81) { w.map.setTile(93, y, wall); w.map.setTile(100, y, wall) }
                for (x in 94..99) for (y in 76..80) w.map.setTile(x, y, com.breachline.game.core.Tile.CONCRETE); w.map.setTile(95, 78, com.breachline.game.core.Tile.CRATE)
                put(foes[0], 98f, 80f, UP)
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val g = foes[0]
                if (t < 0.1f || !go(w, g, 94.7f, 76.9f, 4.6f, dt)) Unit; if (dist(g.x, g.y, 94.7f, 76.9f) < 0.3f) { g.crouching = true; g.facing = turn(g.facing, atan2(81.5f - g.y, 97.9f - g.x), dt * 9f) + 0.0f }
                val all = listOf(1, 2, 3, 4).map { mate(w, it) }
                all.forEachIndexed { i, m -> val x = 91f - i * 1.5f + 2.9f * (t - 1.1f); if (t > 0f) { if (n < 4) { n++; put(m, x, 83.1f + i % 2 * 0.5f, 0f) }; if (x < 105f) { w.moveActor(m, x - m.x, 0f); m.facing = 0.15f * sin(t * 2f + i) } else put(m, 90f, 96f, UP) } }
            })
    }

    /** Episode 12, "Nine minutes": how Maya was taken, and the eleven days. The night itself is episode 7's. */
    private fun episode12() {
        val port = Campaign.NIGHT_TIDE; val road = com.breachline.game.core.Tile.ASPHALT; val dirt = com.breachline.game.core.Tile.DIRT; var last = 0f; lateinit var foes: List<Actor>
        fun her(w: World) = w.ops.hostage!!
        fun begin(w: World, g: Int) {
            foes = guards(w, 60f, 60f).filter { it.role == Role.RIFLEMAN }.take(g); stage(w, foes.toSet()); last = -0.6f; w.setLight(true, quiet = true)
            w.lights.searchlights.forEach { it.broken = true }; her(w).captive = false; her(w).brain = null; her(w).crouching = false; for (i in 0..2) put(squadOf(w)[i], 20f + i, 66f, UP)
        }
        fun tick(w: World, t: Float): Float { val dt = t - last; last = t; healthy(w); her(w).hp = her(w).maxHp; w.actors.forEach { it.emote = null }; w.toasts.clear(); return dt }
        val rain = com.breachline.game.core.Level::class.java.getDeclaredField("rain").apply { isAccessible = true }; rain.setBoolean(port, false)
        // A road at night. The van itself is drawn by episode12.py: it stands at (66, 51) from 1.1 until 4.6.
        scene("ep12-van", listOf(3, 6, 4), 7f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { floatArrayOf(66f, 54f, 4.2f) },
            setup = { w ->
                begin(w, 3); for (x in 54..78) for (y in 38..70) w.map.setTile(x, y, if (x in 63..68) road else dirt); w.chem.props.removeAll { it.x in 54f..79f && it.y in 38f..71f }; w.chem.oil.fill(0f)
                put(w.player, 69.8f, 57.5f, UP); w.player.alive = true; put(her(w), 65.6f, 60.5f, UP); foes.forEachIndexed { i, a -> put(a, 4f, 4f + i, 0f) }
            },
            drive = { w, _, t ->
                val dt = tick(w, t); val h = her(w); put(w.player, 66f, 72f, -UP)
                if (t < 1.1f) { walk(w, h, 65.6f, 57f, 2f, dt); h.facing = UP }
                if (t > 1.5f && foes[0].y < 10f) foes.forEachIndexed { i, a -> put(a, 64.5f + i * 1.5f, 53f, -UP) }
                if (t in 1.5f..2.7f) { val at = listOf(64.6f to 56.6f, 65.7f to 55.9f, 66.7f to 56.9f); foes.forEachIndexed { i, a -> walk(w, a, at[i].first, at[i].second, 4.6f, dt); face(a, h) } }
                if (t > 1.3f && t < 2.5f) { h.facing = UP; w.moveActor(h, 0f, 0.5f * dt) }
                if (t in 2.7f..4f) { for (a in foes + h) { walk(w, a, a.x + (66f - a.x) * 0.02f, 53f, 3.1f, dt); a.facing = UP } }
                if (t > 2.7f) for ((i, a) in (foes + h).withIndex()) if ((a.y < 53.7f || t > 3.6f) && a.y > 20f) put(a, 4f, 4f + i, 0f)
            })
        // Round and round. The same room they found her in.
        scene("ep12-room", listOf(3, 6, 4), 8f, 3f, skip = 0.6f, lift = 0f, level = port, cam = { floatArrayOf(48.6f, 94.4f, 5f) },
            setup = { w -> begin(w, 1); w.player.disguise = her(w).look; w.player.offDuty = true; put(her(w), 20f, 70f, 0f); put(w.player, 50f, 95.7f, 0f); put(foes[0], 47.5f, 89.2f, UP) },
            drive = { w, _, t -> tick(w, t); val a = t * 1.25f; val x = 48.7f + 1.5f * cos(a); val y = 94.3f + 1.2f * sin(a); put(w.player, x, y, a + 1.57f); put(foes[0], 47.5f, 89.2f, UP + 0.3f * sin(t)) })
        rain.setBoolean(port, true)
    }

    /** Episode 10, "Three": the pass, the storm, and who's missing. */
    private fun episode10() {
        val pass = Campaign.WHITEOUT; val snow = com.breachline.game.core.Tile.SNOW; var last = 0f; var n = 0; lateinit var world: World; var gone = 0f
        fun begin(w: World, me: Int, time: Float) {
            world = w; last = -9f; n = 0; w.player.rosterId = me; w.player.disguise = Roster.byId(me)!!.look; stage(w, emptySet()); w.time = time
            for (x in 5..40) for (y in 64..108) w.map.setTile(x, y, snow)
        }
        fun tick(w: World, t: Float): Float {
            val dt = if (last < -8f) 1f / fps else t - last; last = t; healthy(w); w.actors.forEach { it.emote = null }; w.toasts.clear(); w.decals.clear(); return dt
        }
        /** Keeps the storm at its worst. */
        fun blow(w: World) { if (w.time > 70f) w.time -= 14f }
        fun print(x: Float, y: Float, rot: Float, left: Boolean, k: Float) = com.breachline.game.core.Print(x, y, rot, world.time - (1f - k) * World.TRAIL_LIFE, left)
        val shake = { t: Float, a: Float, z: Float -> if (t > a && t < z) 0.14f * (1f - (t - a) / (z - a)) * sin(t * 80f) else 0f }
        val hit = 4.75f
        // "Can I shoot the red barrels?"
        scene("ep10-pass", listOf(7, 9, 8), 13.5f, 3f, skip = 0.6f, lift = 0f, level = pass, cam = { t -> floatArrayOf(70.5f + shake(t, hit, 6.6f), 77.6f + shake(t + 0.02f, hit, 6.6f), 2f) },
            setup = { w ->
                begin(w, 2, 50f - 8.8f); for (x in 63..76) for (y in 73..74) w.map.setTile(x, y, snow); for (x in 63..76) for (y in 85..90) w.map.setTile(x, y, snow)
                w.chem.props.forEach { if (it.x in 63f..77f && it.y in 69f..73f) it.y += 2f }; put(w.player, 66.3f, 86.6f, UP); put(mate(w, 7), 68.1f, 86.3f, UP); put(mate(w, 9), 64.7f, 87.2f, UP); put(mate(w, 8), 70f, 86.8f, UP)
                com.breachline.game.core.Convoy::class.java.getDeclaredField("startIn").apply { isAccessible = true }.set(w.convoy, -1f)
                w.convoy.trucks.forEachIndexed { i, k -> k.crew.clear(); k.s = 64f + 63.5f - 45.5f - i * com.breachline.game.core.Convoy.GAP }
            },
            drive = { w, input, t ->
                val dt = tick(w, t); input.crouch = true; for (id in listOf(7, 8, 9)) { mate(w, id).crouching = true; mate(w, id).facing = UP + 0.12f * sin(t * 1.3f + id) }
                if (n == 0) w.convoy.trucks.forEach { it.s -= 2.6f * dt }
                val drake = mate(w, 7); if (t > 3.6f) drake.facing = atan2(72.9f - drake.y, 70.4f - drake.x)
                if (n == 0 && t >= hit - 0.12f) { n = 1; drake.weapon.mag = 30; drake.cooldown = 0f; w.tryFire(drake) }
                if (n == 1 && t >= hit) { n = 2; w.chem.explode(70.5f, 72.7f, 3.4f, 140f, null, fireRadius = 1.8f) }
                if (n == 2 && t > hit + 0.35f) { n = 3; w.sound(SoundId.EXPLOSION, 70f, 78f, 0.8f) }
                // The mountain, on its way down.
                if (t > hit + 0.1f && t < hit + 1.5f) repeat(5) { i -> w.particles.add(com.breachline.game.core.Particle(63f + (i * 3.1f + t * 37f) % 15f, 71f + 9f * (t - hit) + i % 3, 0.4f * sin(i + t * 9f), 5f, 1.1f, com.breachline.game.core.PKind.SMOKE, 1f)) }
                if (t > 7.2f) for (id in listOf(8, 9)) { mate(w, id).crouching = false; face(mate(w, id), drake) }
            })
        // "Four went out. Count."
        scene("ep10-count", listOf(7, 9), 15f, 3f, skip = 0.6f, lift = 0f, level = pass, cam = { t -> floatArrayOf(21.8f, 83.9f, 5f + 0.03f * t) },
            setup = { w -> begin(w, 2, 54.5f); put(w.player, 20.5f, 82.6f, 0.6f); put(mate(w, 7), 23.2f, 82.4f, 2.5f); put(mate(w, 9), 21.9f, 84.1f, -1.6f) },
            drive = { w, _, t ->
                tick(w, t); blow(w); val look = if (t > 6.2f) 1f else 0.25f                    // they start looking round
                w.player.facing = 0.6f + look * 1.2f * sin(t * 0.8f); mate(w, 7).facing = 2.5f + look * 1.3f * sin(t * 0.9f + 1f); mate(w, 9).facing = -1.6f + look * 1.2f * sin(t * 0.7f + 2f)
            })
        // "Everything is white. It's quite pretty."
        scene("ep10-lost", listOf(2), 13.5f, 3f, skip = 6f, lift = 0f, level = pass,
            cam = { t -> world.trail.clear(); world.prints.forEach { p -> val k = 1f - (world.time - p.time) / 16f; if (k > 0f) world.trail.add(print(p.x, p.y, p.rot, p.left, k)) }; floatArrayOf(world.player.x, world.player.y + 1.6f, 6f - 2.2f * ease(0f, 12.5f, t)) },
            setup = { w -> begin(w, 8, 54.2f); put(mate(w, 2), 6f, 6f, 0f); put(w.player, 24f, 94f, UP) },
            drive = { w, input, t ->
                val dt = tick(w, t); blow(w); val p = w.player; val v = 1.5f - 1.1f * ease(2f, 10f, t)
                if (t < 10.4f) { val a = UP + 0.55f * sin(t * 0.8f) + 0.2f * sin(t * 2.3f); p.facing = a; w.moveActor(p, cos(a) * v * dt, sin(a) * v * dt) } else input.crouch = true
            })
        // Her footprints, and where they stop.
        val path = { y: Float -> 21f + 1.3f * sin(y * 0.3f) }; val end = 71f
        scene("ep10-tracks", listOf(7, 9, 8), 22.5f, 3f, skip = 0.6f, lift = 0f, level = pass, deck = { w -> mate(w, 8).let { if (it.downed) listOf(it) else emptyList() } },
            cam = { t ->
                world.trail.clear(); var y = 97f; var left = false
                while (y > end) { val k = ((y - end + 1f) / 21f).coerceIn(0f, 1f); left = !left; world.trail.add(print(path(y), y, UP - 0.39f * cos(y * 0.3f), left, k)); y -= 0.42f }
                mate(world, 8).let { if (it.downed) it.bleedOut = 0f }
                val q = ease(13.6f, 15f, t); val cy = max(world.player.y + 1.4f, end + 2.4f); floatArrayOf(21.4f + 4.8f * q, cy + (end + 1.2f - cy) * q, 4.3f + 0.9f * ease(13.6f, 17f, t))
            },
            setup = { w -> begin(w, 2, 54.5f); put(w.player, 18.9f, 95.6f, 0f); put(mate(w, 7), 18.2f, 97.2f, 0f); put(mate(w, 9), 19.9f, 97.6f, UP); put(mate(w, 8), 28f, end - 0.6f, 2.8f) },
            drive = { w, _, t ->
                val dt = tick(w, t); blow(w); val vega = w.player; val drake = mate(w, 7); val bishop = mate(w, 9); val wren = mate(w, 8)
                if (!wren.downed) { wren.crouching = true; wren.facing = 2.8f }
                fun go(a: Actor, x: Float, y: Float, v: Float) { if (!walk(w, a, x, y, v, dt) && dist(a.x, a.y, x, y) > 0.15f) a.facing = turn(a.facing, atan2(y - a.y, x - a.x), dt * 9f) }
                when {
                    t < 1.3f -> { go(vega, 20.6f, 94.6f, 1.5f); face(drake, vega); face(bishop, vega) }
                    t < 13.4f -> {
                        val y = max(end + 0.6f, 94.6f - 3.3f * (t - 1.9f).coerceAtLeast(0f))
                        if (y > end + 0.7f) { go(vega, path(y) - 0.5f, y, 4f); go(drake, path(y + 1.6f) + 1.6f, y + 1.7f, 4f); go(bishop, path(y + 2f) - 1.1f, y + 2.1f, 4f) }
                        else for ((i, a) in listOf(vega, drake, bishop).withIndex()) a.facing = turn(a.facing, listOf(-2.6f, -0.9f, 2.4f)[i] + 0.8f * sin(t * 1.1f + i), dt * 4f)   // nothing
                    }
                    t < 13.9f -> { vega.facing = turn(vega.facing, atan2(wren.y - vega.y, wren.x - vega.x), dt * 12f) }
                    else -> {
                        go(vega, wren.x - 1.15f, wren.y - 0.5f, 4.4f); go(bishop, wren.x - 0.5f, wren.y + 1.05f, 4f); go(drake, wren.x - 2.2f, wren.y + 1.4f, 3.6f)
                        for (a in listOf(vega, drake, bishop)) if (dist(a.x, a.y, wren.x, wren.y) < 2.8f && t > 16f) a.facing = turn(a.facing, atan2(wren.y - a.y, wren.x - a.x), dt * 9f)
                    }
                }
            })
        // All four, out of the white.
        scene("ep10-home", listOf(7, 9, 8), 12.5f, 3f, skip = 0.6f, lift = 0f, level = pass, deck = { w -> listOf(mate(w, 8)) },
            cam = { t -> mate(world, 8).bleedOut = 0f; floatArrayOf(21f, world.player.y + 1.9f, 4.7f - 0.5f * ease(0f, 9f, t)) },
            setup = { w -> gone = 0f; begin(w, 2, 69.6f); put(w.player, 19.5f, 95.8f, UP); put(mate(w, 7), 22.9f, 96.2f, UP); put(mate(w, 9), 21.2f, 96.4f, UP); put(mate(w, 8), 21.2f, 96f, 0f); w.applyDamage(mate(w, 8), 101f, null, 0f, 1f) },
            drive = { w, _, t ->
                val dt = tick(w, t); val bishop = mate(w, 9); val drake = mate(w, 7); val wren = mate(w, 8); val v = 1.35f * (1f - ease(9.2f, 9.9f, t))
                gone += v * dt; for (a in listOf(w.player, drake, bishop)) { a.x = if (a === bishop) 21.2f else if (a === drake) 22.9f else 19.5f; a.y = (if (a === bishop) 96.4f else if (a === drake) 96.2f else 95.8f) - gone; a.facing = if (t > 9.4f && a !== drake) turn(a.facing, atan2(drake.y - a.y, drake.x - a.x), dt * 5f) else UP }
                wren.bleedOut = 30f; wren.hp = 20f; put(wren, bishop.x + 0.42f * cos(bishop.facing), bishop.y + 0.42f * sin(bishop.facing), bishop.facing + 1.57f)
            })
    }

    private fun turn(a: Float, b: Float, k: Float): Float { val d = atan2(sin(b - a), cos(b - a)); return a + d.coerceIn(-k, k) }
    /** The boat, at ([x], [y]) whatever it wants itself. */
    private fun boat(w: World, x: Float, y: Float, heading: Float) {
        val b = w.heli ?: com.breachline.game.core.Helicopter(x, y, x + cos(heading) * 400f, y + sin(heading) * 400f, true).also { World::class.java.getDeclaredField("heli").apply { isAccessible = true }.set(w, it) }
        b.x = x; b.y = y; b.heading = heading
    }

    private companion object {
        /** The open ground in the south-east of the compound, and the main road. */
        const val CX = 106f
        const val RX = 63.5f
        /** When Rook's shot again, in "4-patched" (seconds). */
        const val RESHOT = 5.6f
    }
}
