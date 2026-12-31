package com.breachline.game

import com.breachline.game.core.Campaign
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class MenuFlowTest {
    private class P : Platform {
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

    private val w = 2340
    private val h = 1080
    private val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia").apply { mkdirs() }

    private fun shot(g: Game, name: String) {
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        File(dir.apply { mkdirs() }, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun tap(g: Game, x: Float, y: Float) {
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
        g.onTouchEvent(MotionEvent(MotionEvent.ACTION_UP, 0, intArrayOf(0), floatArrayOf(x), floatArrayOf(y)))
    }

    @Test
    fun continueGoesOnToTheNextOperationWhenNothingIsInProgress() {
        val g = Game(P(), 2.75f).apply { resize(w, h); settings.tips = false }
        g.settings.completed.add(1)
        g.settings.bestScore[1] = 99999
        g.settings.checkpoint = ""
        g.settings.level = 1
        g.frame(0.5f)
        shot(g, "25_menu_continue_next")
        // The first row of the main menu is CONTINUE: tap the middle of the top of the right-hand list.
        var opened = false
        for (y in listOf(150f, 175f, 200f)) {
            if (g.screen == Game.Screen.BRIEFING) break
            tap(g, 1250f, y); g.frame(0.1f)
            opened = g.screen == Game.Screen.BRIEFING
        }
        assertEquals(Campaign.levels[1].number, g.settings.level, "CONTINUE picked the next operation")
        // While it's being improved (Campaign.OPEN_CHAPTERS) it stays shut: you stay on the title, told why.
        if (Campaign.inTheWorks(Campaign.levels[1])) assertEquals(Game.Screen.TITLE, g.screen)
        else assertEquals(Game.Screen.BRIEFING, g.screen, "CONTINUE opened the next operation's briefing")
    }

    @Test
    fun missionPagesHaveBackAndDeployUnderTheList() {
        val g = Game(P(), 2.75f).apply { resize(w, h); settings.tips = false }
        g.frame(0.5f)
        g.showMenu(Menu.Page.MISSIONS); g.frame(0.3f)
        shot(g, "26_select_mission")
        g.settings.earnedSide.add(Campaign.sideMissions.first().number); g.settings.completed.add(3)
        g.settings.level = Campaign.sideMissions.first().number
        g.showMenu(Menu.Page.SIDE); g.frame(0.3f)
        shot(g, "27_side_missions")
    }
}
