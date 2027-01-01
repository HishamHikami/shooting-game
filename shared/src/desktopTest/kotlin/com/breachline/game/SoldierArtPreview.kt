package com.breachline.game

import com.breachline.game.core.Roster
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test

class SoldierArtPreview {
    private val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia")
    private fun out(name: String) = File(dir.apply { mkdirs() }, name)

    @Test
    fun drawTheRoster() {
        val w = 1760; val h = 820
        val bmp = SkiaBitmap(w, h)
        val c = SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF1A1611.toInt(); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val all = Roster.ALL
        all.forEachIndexed { i, r ->
            val col = i % 6; val row = i / 6
            val box = RectF(20f + col * 290f, 20f + row * 400f, 20f + col * 290f + 250f, 20f + row * 400f + 330f)
            p.color = 0xFF2A241C.toInt(); c.drawRoundRect(box.left, box.top, box.right, box.bottom, 16f, 16f, p)
            box.inset(20f, 20f)
            Soldiers.draw(c, r.look, r.role, box, 1f, r.id, kia = r.id == 9)
        }
        val box = RectF(20f + 4 * 290f, 420f, 20f + 4 * 290f + 250f, 750f)
        p.color = 0xFF2A241C.toInt(); c.drawRoundRect(box.left, box.top, box.right, box.bottom, 16f, 16f, p)
        box.inset(20f, 20f)
        Soldiers.draw(c, Soldiers.COMMANDER, null, box, 1f, 0, commander = true)
        val png = Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes
        out("20_roster_art.png").writeBytes(png)
    }

    @Test
    fun inAMission() {
        val w = 2340; val h = 1080
        val prefs = MemoryPrefs()
        val plat = object : Platform {
            override val prefs: Prefs = prefs
            override val sound: SoundOut = object : SoundOut {
                override fun load(name: String, pcm: () -> ShortArray) = 0
                override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
                override fun background(work: () -> Unit) {}
                override fun release() {}
            }
            override fun asset(path: String): ByteArray? = null
            override fun haptic() {}
        }
        val g = Game(plat, 2.75f, saves = false).apply { resize(w, h); settings.tips = false; settings.viewZoom = 0 }
        g.settings.squadPick.clear(); g.settings.squadPick.addAll(listOf(6, 7, 8))
        g.startMission()
        repeat(40) { g.frame(1f / 30f) }
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        val img = Image.makeFromBitmap(bmp.b)
        out("21_mission_figures.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    @Test
    fun theSquadScreensBriefingAndDebrief() {
        val w = 2340; val h = 1080
        val plat = object : Platform {
            override val prefs: Prefs = MemoryPrefs()
            override val sound: SoundOut = object : SoundOut {
                override fun load(name: String, pcm: () -> ShortArray) = 0
                override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
                override fun background(work: () -> Unit) {}
                override fun release() {}
            }
            override fun asset(path: String): ByteArray? = null
            override fun haptic() {}
        }
        fun shot(g: Game, name: String) {
            val bmp = SkiaBitmap(w, h)
            g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
            out("$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        val g = Game(plat, 2.75f, saves = false).apply { resize(w, h); settings.tips = false }
        g.settings.markFallen(9, 2)
        g.settings.squadPick.clear(); g.settings.squadPick.addAll(listOf(7, 2, 4))
        g.openSquad()
        g.frame(0.5f)
        shot(g, "22_squad")
        g.openBriefing(now = true)
        g.frame(0.5f)
        shot(g, "23_briefing_squad")
        g.startMission()
        g.frame(1f / 60f)
        val wd = g.world!!
        val vega = wd.actors.first { it.rosterId == 2 }
        vega.downed = true; vega.hp = 0f; vega.bleedOut = 0.01f
        g.frame(1f / 60f)
        wd.player.downed = true; wd.player.hp = 0f; wd.player.bleedOut = 0.01f
        wd.actors.filter { it.role == com.breachline.game.core.Role.TEAMMATE }.forEach { it.stunTimer = 99f }
        repeat(120) { g.frame(1f / 30f) }
        shot(g, "24_debrief")
    }
}
