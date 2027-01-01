package com.breachline.game

import com.breachline.game.core.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import com.breachline.game.core.BaseLevel
import com.breachline.game.core.Place
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.SkiaBitmap
import com.siegeline.gfx.SkiaCanvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RangeTest {
    /** Step onto the firing line level with [t], aim at it and pull the trigger again and again for [frames] frames. */
    private fun shootAt(w: World, t: RangeLevel.Target, frames: Int) {
        val input = Input()
        w.player.x = RangeLevel.START_X; w.player.y = t.y
        repeat(frames) { f ->
            val a = atan2(t.y - w.player.y, t.x - w.player.x)
            w.player.facing = a
            input.aimX = cos(a); input.aimY = sin(a); input.aimLen = if (f % 40 < 30) 1f else 0.5f
            w.update(1f / 60f, input)
        }
        input.aimLen = 0f
        w.update(1f / 60f, input)
    }

    @Test
    fun everyGunHitsAndEveryHitIsLogged() {
        for (gun in Arsenal.all) {
            val w = World(RangeLevel.level, seed = 3)
            w.releaseToFire = false
            w.arm(Build(gun), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
            w.player.weapon.mode = gun.modes.first()
            w.update(1f / 60f, Input())
            assertEquals(RangeLevel.targets.size, w.rangeTargets.size)
            // Shotgun pellets don't carry to 10 m (the MAUL's reach is 9): they try the 5 m target.
            val ten = RangeLevel.targets.first { it.note == if (gun.cls == WeaponClass.SHOTGUN) "5 m" else "10 m" }
            shootAt(w, ten, 240)
            assertTrue(w.rangeShots > 0, "${gun.name} fired nothing")
            assertTrue(w.rangeHits.any { RangeLevel.targets[it.target] === ten }, "${gun.name} never hit the 10 m target")
            val h = w.rangeHits.first { RangeLevel.targets[it.target] === ten }
            assertTrue(h.distance in 4f..12f, "${gun.name} logged ${h.distance} m")
        }
    }

    @Test
    fun aDroppedTargetStandsUpAgainAndTheReserveNeverRunsOut() {
        val w = World(RangeLevel.level, seed = 5)
        w.releaseToFire = false
        w.arm(Build(Arsenal.LANCE_50), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
        w.update(1f / 60f, Input())
        val five = RangeLevel.targets.first { it.note == "5 m" }
        shootAt(w, five, 600)
        assertTrue(w.rangeHits.any { it.killed }, "the .50 should drop a target")
        repeat((World.TARGET_RESET * 60).toInt() + 30) { w.update(1f / 60f, Input()) }
        assertTrue(w.rangeTargets.keys.all { it.alive }, "every target should be standing again")
        assertTrue(w.player.weapon.reserve > 0)
    }

    @Test
    fun theArmouredTargetSoaksBodyHits() {
        val w = World(RangeLevel.level, seed = 7)
        w.releaseToFire = false
        w.arm(Build(Arsenal.KESTREL_AR), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
        w.update(1f / 60f, Input())
        val t = RangeLevel.targets.first { it.kind == RangeLevel.Kind.ARMOURED }
        shootAt(w, t, 180)
        assertTrue(w.rangeHits.any { RangeLevel.targets[it.target] === t && it.soaked > 0f })
    }

    private class P(override val prefs: Prefs = MemoryPrefs()) : Platform {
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

    private val sw = 2340
    private val sh = 1080
    private val dir = File(System.getenv("SCREENSHOT_DIR")?.let { "$it/skia" } ?: "build/screenshots/skia").apply { mkdirs() }

    private fun shot(g: Game, name: String) {
        val bmp = SkiaBitmap(sw, sh)
        g.draw(SkiaCanvas(org.jetbrains.skia.Canvas(bmp.b), sw, sh, bmp))
        File(dir.apply { mkdirs() }, "$name.png").writeBytes(Image.makeFromBitmap(bmp.b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    @Test
    fun fromTheBaseOntoTheRangeTryEveryPartAndBack() {
        val g = Game(P(), 2.75f, saves = false).apply { resize(sw, sh); settings.tips = false }
        g.openBase()
        g.base.jumpTo(Place.RANGE)
        val u = BaseLevel.uses.first { it.use == BaseLevel.Use.RANGE }
        assertEquals(Place.RANGE, BaseLevel.placeAt(u.x, u.y))
        g.base.use(u)
        val w = g.world!!
        assertTrue(w.practice)
        assertEquals(Game.Screen.PLAYING, g.screen)
        // Shoot the 10 m target with your own gun for a moment, then look.
        val ten = RangeLevel.targets.first { it.note == "10 m" }
        w.releaseToFire = false
        g.settings.releaseToFire = false
        w.player.y = ten.y
        // (Fired straight through the world with a held trigger; the game's own frames then draw it.)
        val input = Input()
        repeat(150) { f ->
            val ang = atan2(ten.y - w.player.y, ten.x - w.player.x)
            w.player.facing = ang
            input.aimX = cos(ang); input.aimY = sin(ang); input.aimLen = if (f % 30 < 20) 1f else 0.5f
            w.update(1f / 60f, input)
        }
        g.frame(1f / 60f)
        shot(g, "47a_range_line")
        // The rack: a rifle with every part looked at.
        val r = g.range
        r.openRack()
        r.show(Arsenal.KESTREL_AR)
        g.frame(1f / 60f)
        shot(g, "47b_rack_rifle")
        r.fit(Attachment.COMPENSATOR)
        r.fit(Attachment.SCOPE_2X)
        g.frame(1f / 60f)
        shot(g, "47c_rack_parts")
        r.show(Arsenal.BREAKER_12); g.frame(1f / 60f); shot(g, "47d_rack_shotgun")
        r.showTab(RangePanel.Tab.GRENADES); g.frame(1f / 60f); shot(g, "47e_rack_grenades")
        r.showTab(RangePanel.Tab.BASICS); g.frame(1f / 60f); shot(g, "47f_rack_basics")
        // TRY IT with the .50: in hand on the line.
        r.show(Arsenal.LANCE_50)
        r.pendingTry = r.tryIt()
        g.frame(1f / 60f)
        assertEquals("LANCE_50", w.player.weapon.spec.id)
        assertTrue(!r.rackOpen)
        g.frame(1f / 60f)
        shot(g, "47g_range_lance")
        // Nothing about the range is saved as a mission checkpoint, and back takes you home.
        assertTrue(g.onBack())
        assertEquals(Game.Screen.BASE, g.screen)
    }
}
