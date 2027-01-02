package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The whole game drawn through Skia (what the iPhone uses) on the desktop: the title, the briefing, the
 * loadout and missions, saved as PNGs to compare with the Android screenshots.
 */
class SkiaFramesTest {
    // A phone held sideways (landscape).
    private val w = 2340
    private val h = 1080
    private val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia").apply { mkdirs() }

    private class TestPlatform : Platform {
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

    private fun game() = Game(TestPlatform(), 2.75f, saves = false).apply { resize(w, h); settings.tips = false }

    /** Draws [g] and saves it; true if anything but the background was drawn. */
    private fun shot(g: Game, name: String): Boolean {
        val bmp = SkiaBitmap(w, h)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), w, h, bmp))
        val png = Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(dir, "$name.png").writeBytes(png)
        // Something on it: more than a couple of colours.
        val seen = HashSet<Int>()
        for (y in 0 until h step 37) for (x in 0 until w step 29) seen.add(bmp.getPixel(x, y))
        return seen.size > 20
    }

    @Test
    fun theMenusAndBriefings() {
        val g = game()
        g.frame(0.5f)
        assertTrue(shot(g, "00_title"))
        for (pg in listOf(Menu.Page.MISSIONS, Menu.Page.OPTIONS, Menu.Page.RECORD, Menu.Page.MANUAL)) {
            g.showMenu(pg)
            g.frame(0.3f)
            assertTrue(shot(g, "00_menu_${pg.name.lowercase()}"))
        }
        for (lv in listOf(1, 4)) {
            g.settings.level = lv
            g.openBriefing(now = true)
            g.frame(0.8f)
            assertTrue(shot(g, "01_briefing_$lv"))
        }
        // The squad pick for Dust Gate: who's suggested, and why.
        g.settings.level = 1
        g.openSquad(fromBriefing = true)
        g.frame(0.3f)
        assertTrue(shot(g, "01_squad_1"))
        g.openLoadout()
        g.frame(0.3f)
        assertTrue(shot(g, "02_loadout"))
        g.showWeapon(com.breachline.game.core.Arsenal.primaries.first().second.first(), customizing = true)
        g.frame(0.3f)
        assertTrue(shot(g, "03_customize"))
    }

    @Test
    fun missionsInPlay() {
        for ((lv, name) in listOf(Campaign.DUST_GATE to "10_dust_gate", Campaign.NIGHT_TIDE to "11_night_tide", Campaign.WHITEOUT to "12_whiteout", Campaign.DEEP_WELL to "13_deep_well")) {
            val g = game()
            g.settings.level = lv.number
            g.startMission()
            repeat(40) { g.frame(1f / 60f) }
            assertTrue(shot(g, name))
        }
        // A squadmate bets you: ACCEPT or PASS.
        run {
            val g = game()
            g.settings.level = Campaign.DUST_GATE.number
            g.startMission()
            repeat(20) { g.frame(1f / 60f) }
            val w = g.world!!
            val who = w.squadmates().first().callsign.lowercase()
            w.bets.propose(com.breachline.game.core.Bet.Kind.UNSEEN, who)
            repeat(10) { g.frame(1f / 60f) }
            assertTrue(shot(g, "17_bet_offer"))
        }
        // The minimap and, tapped, the whole map (with a contact you heard).
        run {
            val g = game()
            g.settings.level = Campaign.NIGHT_TIDE.number
            g.startMission()
            Thread.sleep(1500)  // the map picture paints in the background
            repeat(30) { g.frame(1f / 60f) }
            assertTrue(shot(g, "15_minimap"))
            g.showFullMap(true)
            g.frame(1f / 60f)
            assertTrue(shot(g, "16_full_map"))
        }
        // The first tip of a first mission: the game waits under it.
        run {
            val g = Game(TestPlatform(), 2.75f, saves = false).apply { resize(w, h) }
            g.settings.level = Campaign.DUST_GATE.number
            g.startMission()
            g.frame(1f / 60f)
            g.frame(1f)
            assertTrue(g.tip != null)
            assertTrue(shot(g, "17_tip_mission"))
        }
        // At the map's top edge (the manifest on the ship's bridge), downloading: you stay clear of the HUD.
        run {
            val g = game()
            g.settings.level = Campaign.NIGHT_TIDE.number
            g.startMission()
            val w = g.world!!
            w.player.x = w.map.intelX; w.player.y = w.map.intelY
            Thread.sleep(1500)
            repeat(90) { g.frame(1f / 60f) }
            w.toast("Downloading… stay close")
            g.frame(1f / 60f)
            assertTrue(shot(g, "18_top_edge_download"))
            g.showFullMap(true)
            g.frame(1f / 60f)
            assertTrue(shot(g, "19_full_map_see_through"))
        }
        // Deep in Site 9: the hangar and the warhead.
        val g = game()
        g.settings.level = Campaign.DEEP_WELL.number
        g.startMission()
        val w = g.world!!
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
        w.player.x = w.silo.wx - 3f; w.player.y = w.silo.wy
        w.squadmates().forEachIndexed { i, m -> m.x = w.silo.wx - 4f; m.y = w.silo.wy - 1f + i }
        repeat(40) { g.frame(1f / 60f) }
        assertTrue(shot(g, "14_deep_well_hangar"))
        w.update(1f / 60f, Input())
    }
}
