package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Role
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test

/**
 * The raw frames for the store screenshots, at the iPhone 6.9" landscape size (2868 x 1320). The captions
 * and framing are added by store-listing/make_store_shots.py. Only runs when STORE_SHOTS=1.
 */
class StoreShots {
    // STORE_SIZE=WxH and STORE_DENSITY render the same frames for another screen (the iPhone Duo's
    // outer display, 2034x1398, and inner display, 2853x2007, both at 3x), so each set shows that
    // screen's own layout.
    private val size = System.getenv("STORE_SIZE")?.split("x")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }
    private val w = size?.get(0) ?: 2868
    private val h = size?.get(1) ?: 1320
    private val density = System.getenv("STORE_DENSITY")?.toFloatOrNull() ?: (2.75f * h / 1080f)
    private val dir = File(System.getenv("STORE_RAW_DIR") ?: "build/store-raw").apply { mkdirs() }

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

    private fun game(level: Int, squad: List<Int>) = Game(P(), density, saves = false).apply {
        resize(w, h); settings.tips = false; settings.hints = false; settings.level = level
        settings.squadPick.clear(); settings.squadPick.addAll(squad)
    }

    private fun shot(g: Game, name: String) {
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        File(dir, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun squadOpen(g: Game, open: Boolean) {
        val f = Game::class.java.getDeclaredField("controls").apply { isAccessible = true }
        val c = f.get(g) as Controls
        Controls::class.java.getDeclaredField("squadOpen").apply { isAccessible = true }.setBoolean(c, open)
    }

    @Test
    fun frames() {
        if (System.getenv("STORE_SHOTS") != "1") return
        // 1. The squad screen.
        run {
            val g = game(1, listOf(7, 2, 4))
            g.settings.markFallen(9, 2)
            g.openSquad(); g.frame(0.6f)
            shot(g, "1_squad")
        }
        // 2. The briefing.
        run {
            val g = game(2, listOf(1, 5, 8))
            g.openBriefing(now = true); g.frame(0.8f)
            shot(g, "2_briefing")
        }
        // 3. Behind a guard: takedown, the squad close.
        run {
            val g = game(1, listOf(6, 2, 4))
            g.startMission(); g.frame(1f / 60f)
            val w = g.world!!
            val guard = w.actors.filter { it.alive && it.role == Role.RIFLEMAN }
                .minByOrNull { com.breachline.game.core.dist(it.x, it.y, 60f, 60f) }!!
            val p = w.player
            p.x = guard.x - cos(guard.facing) * 1.0f; p.y = guard.y - sin(guard.facing) * 1.0f
            p.facing = guard.facing; p.lastX = p.x; p.lastY = p.y
            w.actors.filter { it.role == Role.TEAMMATE }.forEachIndexed { i, m ->
                m.x = p.x - cos(p.facing) * (2.2f + i * 0.4f) + sin(p.facing) * (i - 1) * 1.3f
                m.y = p.y - sin(p.facing) * (2.2f + i * 0.4f) - cos(p.facing) * (i - 1) * 1.3f
                m.crouching = true
            }
            repeat(3) { g.frame(1f / 60f) }
            shot(g, "3_takedown")
        }
        // 4. Night Tide: rain, searchlights, the squad's lights.
        run {
            val g = game(2, listOf(10, 5, 8))
            g.startMission(); repeat(90) { g.frame(1f / 30f) }
            shot(g, "4_night")
        }
        // 5. Whiteout: snow, the squad orders open.
        run {
            val g = game(3, listOf(3, 2, 7))
            g.startMission(); repeat(260) { g.frame(1f / 30f) }
            squadOpen(g, true)
            g.frame(1f / 60f)
            shot(g, "5_orders")
        }
        // 6. Deep Well: the ridge at night.
        run {
            val g = game(4, listOf(1, 4, 7))
            g.startMission(); repeat(60) { g.frame(1f / 30f) }
            shot(g, "6_deepwell")
        }
        // 7. The full map with the checklist.
        run {
            val g = game(1, listOf(1, 2, 4))
            g.startMission(); repeat(30) { g.frame(1f / 30f) }
            g.showFullMap(true); g.frame(1f / 60f)
            shot(g, "7_map")
        }
        // 8. The loadout.
        run {
            val g = game(1, listOf(1, 2, 4))
            g.openLoadout(); g.frame(0.6f)
            shot(g, "8_loadout")
        }
    }

    /** The squad lined up on a transparent background, for the feature graphic. */
    @Test
    fun lineup() {
        if (System.getenv("STORE_SHOTS") != "1") return
        lineupAt(2400, 760, "lineup")
        lineupAt(4400, 1900, "lineup_big", wide = false)
        lineupAt(5600, 1700, "lineup_wide_big")
    }

    private fun lineupAt(lw: Int, lh: Int, name: String, wide: Boolean = true) {
        val bmp = SkiaBitmap(lw, lh)
        val c = SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), lw, lh, bmp)
        val r = com.breachline.game.core.Roster
        // Left to right: a pointman, the sniper, the commander in the middle, the breacher, the medic,
        // the gunners at the ends (the middle ones a little bigger, nearer).
        val order = if (wide) listOf(r.byId(3)!!, r.byId(1)!!, r.byId(2)!!, null, r.byId(7)!!, r.byId(4)!!, r.byId(9)!!)
            else listOf(r.byId(1)!!, r.byId(2)!!, null, r.byId(7)!!, r.byId(4)!!)
        val scale = List(order.size) { 1f }
        val slot = lw / order.size.toFloat()
        order.forEachIndexed { i, rec ->
            val bh = lh * scale[i]
            val cx = slot * (i + 0.5f)
            val box = com.siegeline.gfx.RectF(cx - slot * 0.62f, lh - bh, cx + slot * 0.62f, lh.toFloat())
            if (rec == null) Soldiers.draw(c, com.breachline.game.core.Look.COMMANDER, null, box, 0.3f, 99, commander = true)
            else Soldiers.draw(c, rec.look, rec.role, box, 0.3f, rec.id)
        }
        File(dir, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
}
