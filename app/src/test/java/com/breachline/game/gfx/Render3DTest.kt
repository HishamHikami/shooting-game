package com.breachline.game.gfx

import com.breachline.game.core.Input
import com.breachline.game.core.PI_F
import com.breachline.game.core.World
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengles.GLES
import org.lwjgl.opengles.GLES20
import org.lwjgl.opengles.GLES30
import org.lwjgl.system.MemoryUtil
import java.io.File

/**
 * Renders real first-person frames with OpenGL ES (Mesa) and saves PNGs, so the 3D look can be
 * checked without a phone. Run under a display, e.g.:  SCREENSHOTS=1 xvfb-run ./gradlew ... --tests '*Render3DTest*'
 */
class Render3DTest {
    private val w = 1300
    private val h = 600

    @Test
    fun frames() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1" && !System.getenv("DISPLAY").isNullOrEmpty())
        check(GLFW.glfwInit()) { "GLFW init failed" }
        GLFW.glfwDefaultWindowHints()
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_ES_API)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3)
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 0)
        val win = GLFW.glfwCreateWindow(w, h, "render", 0, 0)
        check(win != 0L) { "No GL ES context" }
        GLFW.glfwMakeContextCurrent(win)
        GLES.createCapabilities()

        val fbo = GLES20.glGenFramebuffers()
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo)
        val color = GLES20.glGenRenderbuffers()
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, color)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_RENDERBUFFER, color)
        val depth = GLES20.glGenRenderbuffers()
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth)
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)
        GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, depth)

        val world = World(seed = 3)
        // Like the app: the renderer is built from a different World (the title screen's) than the one played.
        val r = Renderer3D(LwjglGl(), World(seed = 99).map) { File("src/main/assets/$it").takeIf { f -> f.exists() }?.readBytes() }
        r.init()
        r.resize(w, h)
        val cam = Camera()
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }

        fun shot(name: String) {
            r.playerCamera(world, cam, 1f / 60f)
            repeat(20) { r.playerCamera(world, cam, 1f / 60f) }
            r.render(world, cam, true)
            save(File(dir, "$name.png"))
        }

        val input = Input()
        // The test player walks in without shooting back, so keep them alive.
        fun run(frames: Int) = repeat(frames) {
            world.player.hp = 100f
            world.player.alive = true
            world.phase = com.breachline.game.core.Phase.PLAYING
            world.update(1f / 60f, input)
        }
        shot("3d_01_street")
        // Walk up the garden path towards the embassy.
        input.moveY = -0.7f
        run((3.6f * 60).toInt())
        shot("3d_02_courtyard")
        input.moveY = 0f
        input.lookDelta = -0.6f
        run(1)
        input.lookDelta = 0f
        shot("3d_03_look_left")
        input.lookDelta = 0.6f
        run(1)
        input.lookDelta = 0f
        input.moveY = -0.6f
        run((2.2f * 60).toInt())
        input.moveY = 0f
        input.ads = true
        run(20)
        shot("3d_04_lobby_ads")
        // An office from the inside.
        val p = world.player
        p.x = 4.5f; p.y = 18.3f; p.facing = -PI_F * 0.35f
        input.ads = false
        run(1)
        shot("3d_05_office")
        // Look down at the floor, then up at the ceiling.
        input.pitchDelta = -0.5f
        run(1)
        input.pitchDelta = 0f
        shot("3d_06_look_down")
        input.pitchDelta = 0.9f
        run(1)
        input.pitchDelta = 0f
        shot("3d_07_look_up")
        // Four soldiers killed in front of you, one of each death, with their weapons dropped.
        val p2 = world.player
        p2.x = 12.5f; p2.y = 37.5f; p2.facing = -PI_F / 2f; p2.pitch = -0.25f
        val victims = world.actors.filter { it.team != world.playerTeam && it.alive }.take(4)
        victims.forEachIndexed { i, e ->
            e.brain = null
            e.x = 10.8f + i * 1.15f; e.y = 34.6f + (i % 2) * 0.6f
            e.lastHitZone = com.breachline.game.core.HitZone.TORSO
            world.applyDamage(e, 500f, p2, if (i % 2 == 0) 0.3f else -0.4f, -1f)
            e.deathAnim = i
        }
        input.moveY = 0f
        run(150)
        // Move the squad out of the shot so the bodies show.
        world.squadmates().forEachIndexed { i, t -> t.x = 3.5f + i; t.y = 42.5f; t.lastX = t.x; t.lastY = t.y }
        run(2)
        shot("3d_08_bodies")
        // Cover: back against the van, camera over the shoulder.
        p2.x = 8.5f; p2.y = 41.5f; p2.facing = PI_F; p2.pitch = 0f
        p2.lastX = p2.x; p2.lastY = p2.y
        input.cover = true
        run(1)
        input.cover = false
        p2.facing = -PI_F / 2f
        run(30)
        shot("3d_09_cover_van")
        // Slide to the end of the van and lean out round it, weapon mounted.
        input.moveY = -1f
        run(150)
        input.moveY = 0f
        // At the north end of the van: look past its corner, up the street to the west.
        p2.facing = -PI_F * 0.97f
        input.ads = true
        run(30)
        shot("3d_10_lean_out")
        input.ads = false
        run(30)
        // Ducked behind a garden crate, then risen up over it.
        input.cover = true
        run(1)
        input.cover = false
        p2.x = 5.5f; p2.y = 37.5f; p2.facing = -PI_F / 2f + 0.5f
        p2.lastX = p2.x; p2.lastY = p2.y
        input.cover = true
        run(1)
        input.cover = false
        run(30)
        shot("3d_11_cover_low")
        input.ads = true
        run(30)
        shot("3d_12_rise_over_cover")
        // New weapons with attachments, in the lobby.
        input.ads = false
        input.cover = true
        run(1)
        input.cover = false
        p2.x = 12.5f; p2.y = 30.5f; p2.facing = -PI_F / 2f; p2.pitch = 0f
        p2.lastX = p2.x; p2.lastY = p2.y
        val builds = listOf(
            "3d_13_ar_attachments" to com.breachline.game.core.Build(com.breachline.game.core.Arsenal.KESTREL_AR, listOf(
                com.breachline.game.core.Attachment.SCOPE_2X, com.breachline.game.core.Attachment.SUPPRESSOR,
                com.breachline.game.core.Attachment.EXTENDED_MAG, com.breachline.game.core.Attachment.VERTICAL_GRIP)),
            "3d_14_lmg" to com.breachline.game.core.Build(com.breachline.game.core.Arsenal.ANVIL_60, listOf(
                com.breachline.game.core.Attachment.RED_DOT, com.breachline.game.core.Attachment.BIPOD)),
            "3d_15_sniper" to com.breachline.game.core.Build(com.breachline.game.core.Arsenal.HALCYON_338, listOf(
                com.breachline.game.core.Attachment.SCOPE_8X, com.breachline.game.core.Attachment.SUPPRESSOR)),
            "3d_16_knife" to com.breachline.game.core.Build(com.breachline.game.core.Arsenal.FANG),
            "3d_17_smg_laser" to com.breachline.game.core.Build(com.breachline.game.core.Arsenal.WASP_45, listOf(
                com.breachline.game.core.Attachment.RED_DOT, com.breachline.game.core.Attachment.COMPENSATOR,
                com.breachline.game.core.Attachment.LASER, com.breachline.game.core.Attachment.FAST_MAG)),
        )
        for ((name, b) in builds) {
            p2.weapons[p2.weaponIndex] = com.breachline.game.core.WeaponState(b.spec)
            run(5)
            shot(name)
        }
        // A smoke cloud in the garden.
        p2.x = 12.5f; p2.y = 39.5f; p2.facing = -PI_F / 2f
        p2.lastX = p2.x; p2.lastY = p2.y
        world.smokes.add(com.breachline.game.core.Smoke(12.5f, 35f).apply { life = 10f })
        run(120)
        shot("3d_18_smoke")
        // Soldiers up close: different looks, one walking, one crouched, one aiming up.
        world.smokes.clear()
        world.particles.clear()
        p2.x = 12.5f; p2.y = 36.5f; p2.facing = -PI_F / 2f; p2.pitch = 0f
        p2.lastX = p2.x; p2.lastY = p2.y
        val posed = world.actors.filter { it.alive && it !== p2 }.take(4)
        posed.forEachIndexed { i, e ->
            e.brain = null
            e.x = 11.0f + i * 1.0f; e.y = 33.6f + (i % 2) * 0.3f
            e.lastX = e.x; e.lastY = e.y
            e.facing = PI_F / 2f + (i - 1.5f) * 0.35f
            e.crouching = i == 2
            e.pitch = if (i == 3) 0.3f else 0f
            e.speed = if (i == 1) 3f else 0f
            e.walkPhase = 0.9f
        }
        run(1)
        posed[1].speed = 3f
        world.actors.forEach { it.hitFlash = 0f }
        shot("3d_19_soldiers_close")
        // Side on: standing, crouched still, crouched walking.
        posed.forEachIndexed { i, e ->
            e.x = 11.6f + i * 0.9f; e.y = 33.8f
            e.lastX = e.x; e.lastY = e.y
            e.facing = 0f
            e.crouching = i >= 1
            e.pitch = 0f
            e.speed = if (i >= 2) 1.2f else 0f
        }
        p2.y = 39.2f; p2.lastY = p2.y; p2.pitch = -0.12f
        world.actors.filter { it !in posed && it !== p2 && it.alive }.forEach { it.x = 30f; it.y = 5f; it.lastX = it.x; it.lastY = it.y }
        run(30)
        posed.forEach { it.speed = if (posed.indexOf(it) >= 2) 1.2f else 0f; it.lastX = it.x; it.lastY = it.y }
        world.actors.forEach { it.hitFlash = 0f }
        shot("3d_20_crouch")
        // Every body side by side: two of the squad's, two of the hostiles'.
        val alive = world.actors.filter { it.alive && it !== p2 }
        fun pick(t: com.breachline.game.core.Team) = alive.filter { it.team == t }.groupBy { it.id % 2 }.values.map { it.first() }
        val lineup = pick(com.breachline.game.core.Team.BLUE) + pick(com.breachline.game.core.Team.RED)
        world.actors.filter { it.alive && it !== p2 }.forEach { it.x = 30f; it.y = 5f; it.lastX = it.x; it.lastY = it.y }
        lineup.forEachIndexed { i, e ->
            e.brain = null
            e.x = 11.3f + i * 1.1f; e.y = 35.6f
            e.lastX = e.x; e.lastY = e.y
            e.facing = PI_F / 2f + (i - 1.5f) * 0.25f
            e.crouching = false; e.pitch = 0f; e.speed = 0f
        }
        p2.x = 12.95f; p2.y = 39.2f; p2.lastX = p2.x; p2.lastY = p2.y; p2.facing = -PI_F / 2f; p2.pitch = -0.05f
        run(30)
        world.actors.forEach { it.hitFlash = 0f }
        shot("3d_21_lineup")
        // Level 1: the desert compound, on the same renderer (it rebuilds the 3D level for the new map).
        val dust = World(seed = 5, level = com.breachline.game.core.Campaign.DUST_GATE)
        val t0 = System.nanoTime()
        r.render(dust, cam, false)
        println("compound level built and drawn in ${(System.nanoTime() - t0) / 1_000_000} ms")
        repeat(30) { dust.update(1f / 60f, Input()) }
        fun view(name: String, x: Float, z: Float, yaw: Float, pitch: Float = 0f, y: Float = 1.65f) {
            cam.x = x; cam.z = z; cam.y = y; cam.yaw = yaw; cam.pitch = pitch; cam.fovH = Camera.DEFAULT_FOV
            r.render(dust, cam, false)
            save(File(dir, "$name.png"))
        }
        val north = -PI_F / 2f
        view("4l1_01_insertion", 11.5f, 53f, north + 0.5f)
        view("4l1_02_main_gate", 30.9f, 50f, north)
        view("4l1_03_courtyard", 30.5f, 38f, north)
        view("4l1_04_hq_lobby", 28.5f, 20f, north + 0.3f)
        view("4l1_05_commander_office", 33f, 13.5f, north + 0.6f, pitch = -0.15f)
        view("4l1_06_comms_shed", 11.5f, 12.5f, PI_F - 0.3f, pitch = -0.1f)
        view("4l1_07_warehouse", 43.5f, 16.5f, 0.2f)
        view("4l1_08_motor_pool", 44.5f, 44f, -0.6f)
        view("4l1_09_west_breach", 2f, 32f, -1.2f)
        view("4l1_10_overview", 31f, 60f, north, pitch = -0.62f, y = 26f)
        GLFW.glfwDestroyWindow(win)
        GLFW.glfwTerminate()
    }

    private fun save(f: File) {
        val buf = MemoryUtil.memAlloc(w * h * 4)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        val rgb = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val i = ((h - 1 - y) * w + x) * 4
            val o = (y * w + x) * 3
            rgb[o] = buf.get(i); rgb[o + 1] = buf.get(i + 1); rgb[o + 2] = buf.get(i + 2)
        }
        MemoryUtil.memFree(buf)
        f.writeBytes(Png.encode(w, h, rgb))
    }
}

/** Minimal PNG writer (RGB, 8-bit), since java.awt isn't on the Android test classpath. */
object Png {
    fun encode(w: Int, h: Int, rgb: ByteArray): ByteArray {
        val raw = java.io.ByteArrayOutputStream()
        for (y in 0 until h) { raw.write(0); raw.write(rgb, y * w * 3, w * 3) }
        val z = java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(z).use { it.write(raw.toByteArray()) }
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        fun chunk(type: String, data: ByteArray) {
            val d = java.io.DataOutputStream(out)
            d.writeInt(data.size)
            val td = type.toByteArray() + data
            d.write(td)
            val crc = java.util.zip.CRC32(); crc.update(td)
            d.writeInt(crc.value.toInt())
        }
        val ihdr = java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put(8).put(2).put(0).put(0).put(0).array()
        chunk("IHDR", ihdr)
        chunk("IDAT", z.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}
