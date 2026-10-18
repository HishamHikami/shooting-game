package com.breachline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import com.breachline.game.core.PI_F
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The game from above, through the real Session and HUD, saved as pictures (no blur here: that needs
 * a phone's GPU). Only runs when SCREENSHOTS=1 is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class TopDownTest {
    private val w = 2340
    private val h = 1080

    @Test
    fun frames() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val settings = Settings(ctx)
        val shared = SharedInput()
        val session = Session(null, shared, settings)
        session.onSizeChanged(w, h)
        val overlay = Overlay(ctx, shared, { session.snapshot }, { session.requestStart() }, settings)
        overlay.animate = false
        overlay.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        overlay.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        fun run(seconds: Float) = repeat((seconds * 60).toInt()) {
            session.frame(1f / 60f)
            session.currentWorld.player.hp = 100f
        }
        fun shot(name: String) {
            session.draw(c)
            overlay.draw(c)
            FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        fun place(x: Float, y: Float, facing: Float) {
            val p = session.currentWorld.player
            p.x = x; p.y = y; p.facing = facing; p.lastX = x; p.lastY = y
        }

        // The title over Level 1's map.
        run(0.5f)
        shot("td_00_title")
        // Level 1: the insertion point, then the courtyard, the HQ, and a fight by the crates.
        session.requestStart()
        run(1.5f)
        shot("td_01_start")
        place(30.5f, 37.5f, -PI_F / 2f)
        run(1.2f)
        shot("td_02_courtyard")
        place(30.5f, 17.5f, -0.6f)
        run(1.2f)
        shot("td_03_hq")
        val world = session.currentWorld
        place(24.5f, 33.5f, -PI_F / 2f)
        val g = world.actors.first { it.team != world.playerTeam && it.alive }
        g.x = 25.5f; g.y = 27.5f
        world.applyDamage(g, 10f, world.player, 0f, -1f, com.breachline.game.core.HitZone.TORSO)
        run(2.5f)
        shot("td_04_fight")
        // The same with the map turning with you.
        settings.mapRotates = true
        place(30.5f, 37.5f, -PI_F / 2f - 0.5f)
        run(1.2f)
        shot("td_05_map_turns")
        settings.mapRotates = false
        // Level 2, the embassy.
        settings.level = 2
        session.requestStart()
        run(1.5f)
        shot("td_06_embassy")
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
    }
}
