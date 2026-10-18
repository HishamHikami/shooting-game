package com.breachline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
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
 * The settings and loadout screens on small phones: every settings tab and every loadout slot, saved as
 * pictures to check that nothing overlaps. Only runs when SCREENSHOTS=1 is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuFitTest {
    @Test @Config(sdk = [34], qualifiers = "w740dp-h340dp-land-xxhdpi")
    fun smallPhone() = render("small")

    @Test @Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
    fun mediumPhone() = render("medium")

    private fun render(name: String) {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
        val ctx = RuntimeEnvironment.getApplication()
        val dm = ctx.resources.displayMetrics
        val w = (dm.widthPixels.coerceAtLeast(dm.heightPixels))
        val h = (dm.widthPixels.coerceAtMost(dm.heightPixels))
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val st = Settings(ctx)
        st.loadout = com.breachline.game.core.Loadout(
            com.breachline.game.core.Build(com.breachline.game.core.Arsenal.KESTREL_AR, listOf(
                com.breachline.game.core.Attachment.RED_DOT, com.breachline.game.core.Attachment.COMPENSATOR,
                com.breachline.game.core.Attachment.LASER)),
            com.breachline.game.core.Build(com.breachline.game.core.Arsenal.VIPER_9),
            com.breachline.game.core.Tactical.FRAG, com.breachline.game.core.Tactical.FLASH,
        ).encode()
        st.builds = "TALON_7:SCOPE_2X,VERTICAL_GRIP,SUPPRESSOR"
        st.save()
        val o = Overlay(ctx, SharedInput(), { null }, {}, st)
        o.animate = false
        o.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        o.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        fun save(file: String) = FileOutputStream(File(dir, "menu_${name}_$file.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        fun field(obj: Any, n: String) = obj.javaClass.getDeclaredField(n).apply { isAccessible = true }

        o.openSettings()
        val panel = field(o, "panel").get(o)
        for (tab in 0 until 4) {
            field(panel, "tab").setInt(panel, tab)
            c.drawColor(0xFF000000.toInt())
            o.draw(c); save("settings_$tab")
        }
        field(o, "settingsOpen").setBoolean(o, false)
        o.openLoadout()
        val lp = field(o, "loadoutPanel").get(o)
        val slots = Class.forName("com.breachline.game.LoadoutPanel\$Slot").enumConstants
        for ((i, s) in slots.withIndex()) {
            field(lp, "slot").set(lp, s)
            c.drawColor(0xFF000000.toInt())
            o.draw(c); save("loadout_$i")
        }
        // The busiest primary: an LMG has every attachment slot.
        field(lp, "slot").set(lp, slots[0])
        field(lp, "viewClass").set(lp, com.breachline.game.core.WeaponClass.LMG)
        field(lp, "viewed").set(lp, com.breachline.game.core.Arsenal.ANVIL_60)
        c.drawColor(0xFF000000.toInt())
        o.draw(c); save("loadout_lmg")
        // Customizing it: every attachment slot.
        val page = Class.forName("com.breachline.game.LoadoutPanel\$Page").enumConstants
        field(lp, "page").set(lp, page[1])
        for (a in com.breachline.game.core.AttachSlot.values()) {
            field(lp, "attachSlot").set(lp, a)
            c.drawColor(0xFF000000.toInt())
            o.draw(c); save("customize_${a.name.lowercase()}")
        }
        // Parts drawn without a model: red dot, compensator, laser; and a grip on another rifle.
        field(lp, "viewed").set(lp, com.breachline.game.core.Arsenal.KESTREL_AR)
        c.drawColor(0xFF000000.toInt())
        o.draw(c); save("customize_kestrel")
        field(lp, "viewed").set(lp, com.breachline.game.core.Arsenal.TALON_7)
        c.drawColor(0xFF000000.toInt())
        o.draw(c); save("customize_talon")
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
    }
}
