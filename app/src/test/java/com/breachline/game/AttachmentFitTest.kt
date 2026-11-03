package com.breachline.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.breachline.game.core.Arsenal
import com.breachline.game.core.AttachSlot
import com.breachline.game.core.Attachment
import com.breachline.game.core.Build
import com.breachline.game.core.accepts
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Every weapon with a muzzle part, an optic and an underbarrel part fitted, on one sheet (SCREENSHOTS=1). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AttachmentFitTest {
    @Test
    fun sheet() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val pics = WeaponPictures { path -> File("src/main/assets/$path").takeIf { it.exists() }?.let { com.siegeline.gfx.BitmapFactory.decodeByteArray(it.readBytes()) } }
        val guns = (Arsenal.primaries.flatMap { it.second } + Arsenal.secondaries).filter { !it.melee }
        val cw = 700; val ch = 260
        val bmp = Bitmap.createBitmap(cw * 3, ch * ((guns.size + 2) / 3), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF24262B.toInt())
        val t = Paint().apply { color = Color.YELLOW; textSize = 22f }
        for ((i, g) in guns.withIndex()) {
            fun pick(s: AttachSlot, vararg pref: Attachment) = pref.firstOrNull { g.accepts(it) } ?: Attachment.values().firstOrNull { it.slot == s && g.accepts(it) }
            val atts = listOfNotNull(pick(AttachSlot.MUZZLE, Attachment.SUPPRESSOR), pick(AttachSlot.OPTIC, Attachment.RED_DOT),
                pick(AttachSlot.UNDERBARREL, Attachment.VERTICAL_GRIP, Attachment.LASER))
            val x = (i % 3) * cw.toFloat(); val y = (i / 3) * ch.toFloat()
            pics.draw(com.siegeline.gfx.AndroidCanvas(c), Build(g, atts), com.siegeline.gfx.RectF(x + 20, y + 10, x + cw - 20, y + ch - 40))
            c.drawText(g.name + "  " + atts.joinToString(", ") { it.label }, x + 10, y + ch - 12f, t)
        }
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "fit_sheet.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
