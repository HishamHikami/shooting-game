package com.breachline.game

import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.breachline.game.core.Attachment
import com.breachline.game.core.Build
import com.breachline.game.gfx.GunModels
import kotlin.math.min

/**
 * Pictures of the weapons for the loadout screens (assets/weapons, rendered from the 3D models by
 * tools/gunshots.py), with the fitted attachments placed on them: the suppressor on the muzzle, scopes on
 * the rail, and simple shapes for the parts that have no model.
 */
class WeaponPictures(private val load: (String) -> Bitmap?) {
    private val cache = HashMap<String, Bitmap?>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun picture(model: String): Bitmap? =
        cache.getOrPut(model) { load("weapons/" + model.substringAfterLast('/').removeSuffix(".blm") + ".webp") }

    /** Something drawn on the picture, placed in the gun picture's own pixels. */
    private class Layer(val box: RectF, val bmp: Bitmap?, val color: Int = 0, val round: Float = 0f, val outline: Boolean = true)

    private class Shape(val bmp: Bitmap, val muzzle: Float, val barrel: Float) {
        fun solid(x: Int, y: Int) = x in 0 until bmp.width && y in 0 until bmp.height && (bmp.getPixel(x, y) ushr 24) > 100
        /** The top edge around column [x] (the highest solid pixel within a few columns). */
        fun top(x: Int): Float {
            var best = bmp.height
            for (cx in x - 6..x + 6) for (y in 0 until bmp.height) if (solid(cx, y)) { if (y < best) best = y; break }
            return if (best == bmp.height) bmp.height / 2f else best.toFloat()
        }
        /** Going down column [x] from [y]: where the solid part ends (the underside of the handguard). */
        fun bottomBelow(x: Int, y: Int): Float {
            var yy = y
            while (yy < bmp.height - 1 && solid(x, yy + 1)) yy++
            return yy.toFloat()
        }
    }
    private val shapes = HashMap<String, Shape>()

    /**
     * Finds the muzzle and the bore on the picture: the right-most solid column, but only around the
     * height the barrel should be at ([barrelY], 0 = bottom, 1 = top). Without that, a gun with
     * something sticking out lower down (a bipod leg, an odd tube under the receiver) would get its
     * suppressor screwed onto that instead.
     */
    private fun shape(key: String, b: Bitmap, barrelY: Float): Shape = shapes.getOrPut(key) {
        fun solid(x: Int, y: Int) = (b.getPixel(x, y) ushr 24) > 100
        val m = MARGIN.toInt()
        val inner = b.height - 2 * m
        val yc = m + ((1f - barrelY) * inner).toInt()
        val band = (inner * 0.14f).toInt().coerceAtLeast(3)
        val rows = (yc - band).coerceAtLeast(0)..(yc + band).coerceAtMost(b.height - 1)
        var mx = b.width - 1
        while (mx > 0 && rows.none { solid(mx, it) }) mx--
        // The bore: the middle of the solid run just behind the muzzle, nearest the expected height.
        val col = (mx - 2).coerceAtLeast(0)
        val ys = rows.filter { solid(col, it) }
        val bore = if (ys.isEmpty()) yc.toFloat() else {
            // The run of solid pixels containing the one closest to yc.
            val near = ys.minByOrNull { kotlin.math.abs(it - yc) }!!
            var top = near
            while (top - 1 in rows && solid(col, top - 1)) top--
            var bot = near
            while (bot + 1 in rows && solid(col, bot + 1)) bot++
            (top + bot) / 2f
        }
        Shape(b, mx + 1f, bore)
    }

    /** Draws [build] fitted and centred in [dst]. Returns false if there's no picture for it. */
    fun draw(c: Canvas, build: Build, dst: RectF): Boolean {
        val gd = GunModels.weapons[build.weapon.id] ?: return false
        val gun = picture(gd.file) ?: return false
        val m = MARGIN
        val len = (gun.width - 2 * m) / PPM
        fun gx(fz: Float) = m + (1f - fz) * len * PPM
        fun px(metres: Float) = metres * PPM
        // Where things go, found on the picture itself (the model's anchor numbers are only approximate):
        // the muzzle is the right-most solid column at barrel height, the bore the middle of it, the rail the top edge.
        val sh = shape(gd.file, gun, gd.barrelY)
        val muzzle = sh.muzzle
        val barrel = sh.barrel
        val railX = gx(gd.railZ)
        val rail = sh.top(railX.toInt())
        // The fore-end: back from the anchor until there's gun at barrel height (so a part never ends up
        // hanging off something lower down), then down to the underside of the handguard there.
        var fx = gx(gd.foreZ).toInt().coerceAtMost(muzzle.toInt() - 4)
        val near = (gun.height * 0.06f).toInt().coerceAtLeast(2)
        fun gunAt(x: Int) = (barrel.toInt() - near..barrel.toInt() + near).firstOrNull { sh.solid(x, it) }
        while (fx > muzzle * 0.35f && gunAt(fx) == null) fx -= 2
        val foreX = fx.toFloat()
        val under = min(sh.bottomBelow(fx, gunAt(fx) ?: barrel.toInt()), barrel + px(0.07f))

        val layers = ArrayList<Layer>()
        layers.add(Layer(RectF(0f, 0f, gun.width.toFloat(), gun.height.toFloat()), gun))
        val dark = 0xFF2B2E33.toInt()
        val mid = 0xFF44484F.toInt()
        val red = 0xFFFF3020.toInt()
        for (a in build.spec.attachments) {
            if (gd.opticY >= 0f && a.slot == com.breachline.game.core.AttachSlot.OPTIC) continue
            if (gd.bipod && a == Attachment.BIPOD) continue
            val pic = GunModels.attachments[a]?.let { picture(it) }
            when {
                // Magazines are shown on their own (the customize page), not stuck on the gun.
                a.slot == com.breachline.game.core.AttachSlot.MAGAZINE -> {}
                pic != null && a.slot == com.breachline.game.core.AttachSlot.MUZZLE -> {
                    // Its back end screws onto the muzzle.
                    val left = muzzle - m - px(0.005f)
                    layers.add(Layer(RectF(left, barrel - pic.height / 2f, left + pic.width, barrel + pic.height / 2f), pic))
                }
                pic != null && a.slot == com.breachline.game.core.AttachSlot.UNDERBARREL -> {
                    // Clamped under the handguard, around the fore-end.
                    val top = under - px(0.01f) + m
                    // The bipod is seen side-on: its rail clamp (a third of the way in) goes under the
                    // fore-end and the legs angle forward, towards the muzzle.
                    val left = if (a == Attachment.BIPOD) foreX - pic.width * 0.33f else foreX - pic.width / 2f
                    layers.add(Layer(RectF(left, top - m, left + pic.width, top - m + pic.height), pic))
                }
                pic != null -> {
                    // Optics sit on the rail, centred over its middle.
                    val bottom = rail + px(0.004f) + m
                    layers.add(Layer(RectF(railX - pic.width / 2f, bottom - pic.height, railX + pic.width / 2f, bottom), pic))
                }
                a == Attachment.SUPPRESSOR -> layers.add(Layer(RectF(muzzle, barrel - px(0.02f), muzzle + px(0.16f), barrel + px(0.02f)), null, dark, px(0.006f)))
                a == Attachment.COMPENSATOR -> {
                    layers.add(Layer(RectF(muzzle - px(0.005f), barrel - px(0.018f), muzzle + px(0.07f), barrel + px(0.018f)), null, mid, px(0.004f)))
                    // Its ports.
                    for (k in 0 until 3) layers.add(Layer(RectF(muzzle + px(0.02f + k * 0.017f), barrel - px(0.012f), muzzle + px(0.028f + k * 0.017f), barrel - px(0.002f)), null, 0xFF101114.toInt(), px(0.002f), false))
                }
                a == Attachment.CHOKE -> layers.add(Layer(RectF(muzzle, barrel - px(0.03f), muzzle + px(0.04f), barrel + px(0.03f)), null, mid, px(0.006f)))
                a == Attachment.RED_DOT -> {
                    // An open reflex sight: base, hood and the dot.
                    layers.add(Layer(RectF(railX - px(0.028f), rail - px(0.012f), railX + px(0.028f), rail + px(0.002f)), null, dark, px(0.003f)))
                    layers.add(Layer(RectF(railX - px(0.012f), rail - px(0.05f), railX + px(0.014f), rail - px(0.01f)), null, dark, px(0.006f)))
                    layers.add(Layer(RectF(railX - px(0.006f), rail - px(0.042f), railX + px(0.008f), rail - px(0.018f)), null, 0xFF5A7088.toInt(), px(0.004f), false))
                    layers.add(Layer(RectF(railX - px(0.003f), rail - px(0.032f), railX + px(0.003f), rail - px(0.026f)), null, red, px(0.003f), false))
                }
                a == Attachment.VERTICAL_GRIP -> layers.add(Layer(RectF(foreX - px(0.017f), under, foreX + px(0.017f), under + px(0.085f)), null, mid, px(0.008f)))
                a == Attachment.LASER -> {
                    layers.add(Layer(RectF(foreX - px(0.045f), barrel + px(0.01f), foreX + px(0.02f), barrel + px(0.034f)), null, dark, px(0.004f)))
                    layers.add(Layer(RectF(foreX + px(0.016f), barrel + px(0.017f), foreX + px(0.024f), barrel + px(0.027f)), null, red, px(0.003f), false))
                }
                a == Attachment.BIPOD -> layers.add(Layer(RectF(foreX - px(0.02f), under, foreX + px(0.17f), under + px(0.012f)), null, mid, px(0.005f)))
                else -> {}
            }
        }

        // Fit everything (attachments can stick out past the gun) into the box.
        val bounds = RectF(layers[0].box)
        for (l in layers) bounds.union(l.box)
        val s = minOf(dst.width() / bounds.width(), dst.height() / bounds.height())
        val ox = dst.centerX() - bounds.centerX() * s
        val oy = dst.centerY() - bounds.centerY() * s
        val r = RectF()
        for (l in layers) {
            r.set(ox + l.box.left * s, oy + l.box.top * s, ox + l.box.right * s, oy + l.box.bottom * s)
            if (l.bmp != null) c.drawBitmap(l.bmp, null, r, paint)
            else {
                paint.color = l.color
                c.drawRoundRect(r, l.round * s, l.round * s, paint)
                if (l.outline) {
                    // A light edge so dark parts show against a dark background.
                    edge.strokeWidth = maxOf(1f, px(0.0025f) * s)
                    edge.color = 0xFF7A8088.toInt()
                    c.drawRoundRect(r, l.round * s, l.round * s, edge)
                }
            }
        }
        return true
    }

    /** Just the attachment's own picture, fitted into [dst]; false if it has none. */
    fun drawAttachment(c: Canvas, a: Attachment, dst: RectF): Boolean {
        val pic = GunModels.attachments[a]?.let { picture(it) } ?: return false
        val s = minOf(dst.width() / pic.width, dst.height() / pic.height)
        val w = pic.width * s
        val h = pic.height * s
        c.drawBitmap(pic, null, RectF(dst.centerX() - w / 2f, dst.centerY() - h / 2f, dst.centerX() + w / 2f, dst.centerY() + h / 2f), paint)
        return true
    }

    companion object {
        /** In step with tools/gunshots.py. */
        const val PPM = 1400f
        const val MARGIN = 10f
    }
}
