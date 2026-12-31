package com.breachline.game

import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * iPhone Duo: the game on a short outer screen, a squarer inner one, the phone held upright, half open
 * with a fold down the middle, and opened or closed mid-mission. Sizes are in points (density 1); the
 * outer screen is 2034 x 1398 pixels and the inner one 2670 x 1878, both at 3x.
 */
class IphoneDuoTest {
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

    private fun btn(c: Controls, id: Controls.Btn) = c.buttons.first { it.id == id }

    /** A wide button's box (VIEW, the weapon card, MODE), as its touch area reaches. */
    private fun box(b: Controls.Button) = RectF(b.cx - b.w / 2 - b.r * 0.3f, b.cy - b.r * 0.85f, b.cx + b.w / 2 + b.r * 0.3f, b.cy + b.r * 0.85f)

    private fun overlapsStick(r: RectF, s: Controls.Stick): Boolean {
        val nx = s.homeX.coerceIn(r.left, r.right)
        val ny = s.homeY.coerceIn(r.top, r.bottom)
        return hypot(nx - s.homeX, ny - s.homeY) < s.radius
    }

    private fun overlapsRound(r: RectF, b: Controls.Button): Boolean {
        val nx = b.cx.coerceIn(r.left, r.right)
        val ny = b.cy.coerceIn(r.top, r.bottom)
        return hypot(nx - b.cx, ny - b.cy) < b.r
    }

    private fun assertRowClear(c: Controls, what: String) {
        val row = listOf(Controls.Btn.VIEW, Controls.Btn.SWITCH, Controls.Btn.MODE).map { box(btn(c, it)) }
        for (r in row) {
            assertFalse(overlapsStick(r, c.move), "$what: $r is over the move stick")
            assertFalse(overlapsStick(r, c.aim), "$what: $r is over the aim stick")
            for (id in listOf(Controls.Btn.CROUCH, Controls.Btn.RELOAD, Controls.Btn.TAC1, Controls.Btn.TAC2)) {
                assertFalse(overlapsRound(r, btn(c, id)), "$what: $r is over $id")
            }
        }
        val xs = row.map { it.centerX() }
        assertTrue(xs[0] < xs[1] && xs[1] < xs[2], "$what: VIEW, the weapon card and MODE stay in order")
    }

    @Test
    fun anOrdinaryPhoneKeepsItsBottomRowWhereItWas() {
        val c = Controls(1f)
        c.layout(874, 402)
        val r = c.move.radius
        val br = btn(c, Controls.Btn.CROUCH).r
        val mid = (c.move.homeX + r + c.aim.homeX - r - br * 3.2f) / 2f
        assertEquals(mid, btn(c, Controls.Btn.SWITCH).cx, 0.01f)
        assertEquals(68f, btn(c, Controls.Btn.VIEW).w, 0.01f)
        assertRowClear(c, "iPhone held sideways")
    }

    @Test
    fun theBottomRowStaysOffTheSticksOnEveryDuoScreen() {
        for ((name, size) in listOf(
            "outer screen, sideways" to (678 to 466),
            "outer screen, upright" to (466 to 678),
            "inner screen, sideways" to (890 to 626),
            "inner screen, upright" to (626 to 890),
        )) {
            val c = Controls(1f)
            c.layout(size.first, size.second)
            assertRowClear(c, name)
            val card = btn(c, Controls.Btn.SWITCH)
            assertTrue(card.w >= 80f, "$name: the weapon card is still readable (${card.w})")
        }
    }

    @Test
    fun withThePhoneHalfOpenTheRowKeepsOffTheFold() {
        val c = Controls(1f)
        val fold = RectF(430f, 0f, 460f, 626f)
        c.fold = fold
        c.layout(890, 626)
        assertRowClear(c, "inner screen, half open")
        for (id in listOf(Controls.Btn.VIEW, Controls.Btn.SWITCH, Controls.Btn.MODE, Controls.Btn.LIGHT)) {
            val b = box(btn(c, id))
            assertTrue(b.right <= fold.left || b.left >= fold.right, "$id is on the fold: $b")
        }
    }

    @Test
    fun aSquarerScreenShowsAsMuchToTheSidesAsAPhone() {
        // Held sideways, an ordinary phone fits the view to its height, as before.
        assertEquals(402f, Renderer.across(874f, 402f), 0.01f)
        // The unfolded Duo is fitted to half its width instead, so it shows as far to each side as the phone.
        val phoneSideways = 874f / Renderer.across(874f, 402f)
        val duoSideways = 890f / Renderer.across(890f, 626f)
        assertTrue(duoSideways >= 2f - 0.01f && phoneSideways >= 2f, "both show at least twice the fitted distance across")
        assertEquals(445f, Renderer.across(890f, 626f), 0.01f)
    }

    @Test
    fun openingOrClosingMidMissionPausesUntilATap() {
        val g = Game(P(), 1f, saves = false).apply { resize(890, 626); settings.tips = false }
        g.startMission()
        g.frame(0.5f)
        assertEquals(Game.Screen.PLAYING, g.screen)
        assertNull(g.tip)
        val t0 = g.world!!.time
        g.resize(678, 466)
        assertSame(SCREEN_CHANGED, g.tip, "the mission waits after the screen changed size")
        g.frame(0.5f)
        g.frame(0.5f)
        assertEquals(t0, g.world!!.time, 0.0001f, "nothing moves while it waits")
        g.onTouchEvent(com.siegeline.gfx.MotionEvent(com.siegeline.gfx.MotionEvent.ACTION_DOWN, 0, intArrayOf(0), floatArrayOf(300f), floatArrayOf(200f)))
        g.onTouchEvent(com.siegeline.gfx.MotionEvent(com.siegeline.gfx.MotionEvent.ACTION_UP, 0, intArrayOf(0), floatArrayOf(300f), floatArrayOf(200f)))
        assertNull(g.tip)
        assertFalse("screen-changed" in g.settings.seenTips, "the pause isn't saved as a tip seen")
        g.frame(0.1f)
        assertTrue(g.world!!.time > t0, "the mission goes on after the tap")
    }

    @Test
    fun theFirstSizeAndAResizeOnTheMenusDontPause() {
        val g = Game(P(), 1f, saves = false)
        g.resize(890, 626)
        g.resize(678, 466)
        assertNull(g.tip)
        assertEquals(Game.Screen.TITLE, g.screen)
    }

    /** Pictures of the mission on each Duo screen, for a look (build/screenshots/skia/duo_*.png). */
    @Test
    fun picturesOnEachScreen() {
        val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia").apply { mkdirs() }
        for ((name, size) in listOf("duo_outer" to (2034 to 1398), "duo_inner" to (2670 to 1878), "duo_inner_upright" to (1878 to 2670))) {
            val g = Game(P(), 3f, saves = false).apply { resize(size.first, size.second); settings.tips = false }
            if (name == "duo_inner") g.fold = RectF(1290f, 0f, 1380f, 1878f)
            g.startMission()
            g.frame(0.5f)
            val bmp = SkiaBitmap(size.first, size.second)
            g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), size.first, size.second, bmp))
            File(dir, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            assertNotNull(g.world)
        }
    }
}
