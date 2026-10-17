package com.breachline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import com.breachline.game.core.Input
import com.breachline.game.core.World
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders real frames with Skia and saves them as PNGs, so the look can be checked without a phone.
 * Only runs when SCREENSHOTS=1 is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotTest {
    private val w = 1080
    private val h = 2340
    private val density = 2.75f

    private fun shot(world: World, name: String, controls: Controls, aiming: Boolean) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = Renderer(density)
        val view = RectF(0f, 0f, w.toFloat(), h * 0.665f)
        // Let the camera settle.
        repeat(60) { r.draw(c, world, view, 1f / 60f, aiming) }
        controls.draw(c, world, 1f / 60f)
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun run(world: World, input: Input, seconds: Float) {
        var t = 0f
        while (t < seconds) { world.update(1f / 60f, input); t += 1f / 60f }
    }

    @Test
    fun frames() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val controls = Controls(density).apply { layout(w, h, h * 0.665f) }

        val start = World(seed = 3)
        shot(start, "01_start", controls, false)

        // Walk up the garden path to the front doors and into the lobby.
        val world = World(seed = 3)
        val input = Input()
        input.moveY = -0.7f
        run(world, input, 4.2f)
        shot(world, "02_courtyard", controls, false)
        input.moveY = -0.6f
        run(world, input, 2.5f)
        input.aimX = 0.2f; input.aimY = -0.6f; input.aimLen = 0.6f
        run(world, input, 0.3f)
        shot(world, "03_lobby_aiming", controls, true)
    }
}
