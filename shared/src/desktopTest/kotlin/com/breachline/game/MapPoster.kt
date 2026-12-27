package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.GameMap
import com.breachline.game.core.Roofs
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.PorterDuff
import com.siegeline.gfx.PorterDuffColorFilter
import com.siegeline.gfx.RectF
import com.siegeline.gfx.SkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test

/**
 * A level's whole map from above, roofs on, nobody on it: for posters and posts. Writes
 * MAP_POSTER/<operation>.png at MAP_POSTER_PX pixels per metre (default 16). Skipped without MAP_POSTER.
 */
class MapPoster {
    @Test
    fun poster() {
        val dir = System.getenv("MAP_POSTER") ?: return
        val px = (System.getenv("MAP_POSTER_PX") ?: "16").toFloat()
        val lv = Campaign.DUST_GATE
        val m = GameMap(lv.rows, lv.theme)
        val ground = MapArt.overview(m, px)
        val c = Canvas(ground)
        val roofs = Roofs(m)
        val shadow = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN) }
        val plain = Paint(Paint.FILTER_BITMAP_FLAG)
        val r = RectF()
        for (b in 0 until roofs.count) {
            val bd = roofs.bounds
            val roof = MapArt.roof(m, roofs, b)
            r.set(bd[b * 4] * px, bd[b * 4 + 1] * px, (bd[b * 4 + 2] + 1) * px, (bd[b * 4 + 3] + 1) * px)
            r.offset(px * 0.4f, px * 0.5f)
            c.drawBitmap(roof, null, r, shadow)
            r.offset(-px * 0.4f, -px * 0.5f)
            c.drawBitmap(roof, null, r, plain)
            roof.recycle()
        }
        File(dir).mkdirs()
        val out = File(dir, lv.operation.lowercase().replace(' ', '-') + ".png")
        out.writeBytes(Image.makeFromBitmap((ground as SkiaBitmap).b).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("MAP ${m.w}x${m.h} px=$px -> $out")
    }
}
