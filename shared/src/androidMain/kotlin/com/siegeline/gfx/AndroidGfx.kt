package com.siegeline.gfx

import android.os.SystemClock

/** On Android the shared graphics draw with android.graphics itself. */
actual fun platformGfx(): GfxBackend = AndroidGfx

object AndroidGfx : GfxBackend {

    override fun createBitmap(width: Int, height: Int): Bitmap =
        AndroidBitmap(android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888))

    override fun subset(src: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap =
        AndroidBitmap(android.graphics.Bitmap.createBitmap((src as AndroidBitmap).b, x, y, width, height))

    override fun canvas(b: Bitmap): Canvas = AndroidCanvas(android.graphics.Canvas((b as AndroidBitmap).b))

    override fun measureText(paint: Paint, text: String): Float = native(paint).measureText(text)

    override fun decodeImage(bytes: ByteArray): Bitmap? =
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { AndroidBitmap(it) }

    override fun uptimeMillis(): Long = SystemClock.uptimeMillis()

    // ------------------------------------------------------------------ conversions

    /** A native paint and the shared values it was last set from (only what's changed is set again). */
    private class Native {
        val n = android.graphics.Paint()
        var aa: Boolean? = null; var filter: Boolean? = null; var color = 0; var colorSet = false
        var style: Paint.Style? = null; var width = -1f; var cap: Paint.Cap? = null; var join: Paint.Join? = null
        var size = -1f; var align: Paint.Align? = null; var face: Typeface? = null; var faceSet = false
        var spacing = Float.NaN; var shader: Shader? = null; var shaderVersion = -1; var shaderSet = false
        var cf: ColorFilter? = null; var cfSet = false; var xf: Xfermode? = null; var xfSet = false
        var mf: MaskFilter? = null; var mfSet = false; var pe: PathEffect? = null; var peSet = false
    }

    /** The native paint for [p], brought up to date. */
    fun native(p: Paint): android.graphics.Paint {
        var st = p.native as? Native
        if (st == null) { st = Native(); p.native = st }
        val shaderVersion = p.shader?.version ?: 0
        if (p.nativeVersion != p.version || st.shaderVersion != shaderVersion) {
            sync(p, st)
            p.nativeVersion = p.version
        }
        return st.n
    }

    private fun sync(p: Paint, st: Native) {
        val n = st.n
        if (st.aa != p.isAntiAlias) { n.isAntiAlias = p.isAntiAlias; st.aa = p.isAntiAlias }
        if (st.filter != p.isFilterBitmap) { n.isFilterBitmap = p.isFilterBitmap; st.filter = p.isFilterBitmap }
        if (!st.colorSet || st.color != p.color) { n.color = p.color; st.color = p.color; st.colorSet = true }
        if (st.style != p.style) {
            n.style = when (p.style) {
                Paint.Style.FILL -> android.graphics.Paint.Style.FILL
                Paint.Style.STROKE -> android.graphics.Paint.Style.STROKE
                Paint.Style.FILL_AND_STROKE -> android.graphics.Paint.Style.FILL_AND_STROKE
            }
            st.style = p.style
        }
        if (st.width != p.strokeWidth) { n.strokeWidth = p.strokeWidth; st.width = p.strokeWidth }
        if (st.cap != p.strokeCap) {
            n.strokeCap = when (p.strokeCap) {
                Paint.Cap.BUTT -> android.graphics.Paint.Cap.BUTT
                Paint.Cap.ROUND -> android.graphics.Paint.Cap.ROUND
                Paint.Cap.SQUARE -> android.graphics.Paint.Cap.SQUARE
            }
            st.cap = p.strokeCap
        }
        if (st.join != p.strokeJoin) {
            n.strokeJoin = when (p.strokeJoin) {
                Paint.Join.MITER -> android.graphics.Paint.Join.MITER
                Paint.Join.ROUND -> android.graphics.Paint.Join.ROUND
                Paint.Join.BEVEL -> android.graphics.Paint.Join.BEVEL
            }
            st.join = p.strokeJoin
        }
        if (st.size != p.textSize) { n.textSize = p.textSize; st.size = p.textSize }
        if (st.align != p.textAlign) {
            n.textAlign = when (p.textAlign) {
                Paint.Align.LEFT -> android.graphics.Paint.Align.LEFT
                Paint.Align.CENTER -> android.graphics.Paint.Align.CENTER
                Paint.Align.RIGHT -> android.graphics.Paint.Align.RIGHT
            }
            st.align = p.textAlign
        }
        if (!st.faceSet || st.face !== p.typeface) { n.typeface = p.typeface?.let { typeface(it) }; st.face = p.typeface; st.faceSet = true }
        if (st.spacing != p.letterSpacing) { n.letterSpacing = p.letterSpacing; st.spacing = p.letterSpacing }
        val sv = p.shader?.version ?: 0
        if (!st.shaderSet || st.shader !== p.shader || st.shaderVersion != sv) {
            n.shader = p.shader?.let { shader(it) }
            st.shader = p.shader; st.shaderVersion = sv; st.shaderSet = true
        }
        if (!st.cfSet || st.cf !== p.colorFilter) { n.colorFilter = p.colorFilter?.let { filter(it) }; st.cf = p.colorFilter; st.cfSet = true }
        if (!st.xfSet || st.xf !== p.xfermode) {
            n.xfermode = (p.xfermode as? PorterDuffXfermode)?.let { android.graphics.PorterDuffXfermode(mode(it.mode)) }
            st.xf = p.xfermode; st.xfSet = true
        }
        if (!st.mfSet || st.mf !== p.maskFilter) {
            n.maskFilter = (p.maskFilter as? BlurMaskFilter)?.let {
                android.graphics.BlurMaskFilter(it.radius, android.graphics.BlurMaskFilter.Blur.valueOf(it.style.name))
            }
            st.mf = p.maskFilter; st.mfSet = true
        }
        if (!st.peSet || st.pe !== p.pathEffect) {
            n.pathEffect = (p.pathEffect as? DashPathEffect)?.let { android.graphics.DashPathEffect(it.intervals, it.phase) }
            st.pe = p.pathEffect; st.peSet = true
        }
    }

    private val faces = HashMap<Pair<String?, Int>, android.graphics.Typeface>()

    private fun typeface(t: Typeface): android.graphics.Typeface = faces.getOrPut(t.family to t.style) {
        val style = if (t.isBold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
        when (t.family) {
            null -> android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, style)
            "monospace" -> android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, style)
            else -> android.graphics.Typeface.create(t.family, style)
        }
    }

    private fun tile(t: Shader.TileMode) = android.graphics.Shader.TileMode.valueOf(t.name)

    fun mode(m: PorterDuff.Mode) = android.graphics.PorterDuff.Mode.valueOf(m.name)

    private fun shader(s: Shader): android.graphics.Shader {
        val cached = s.native as? android.graphics.Shader
        if (cached != null && s.nativeVersion == s.version) return cached
        val n = when (s) {
            is LinearGradient -> android.graphics.LinearGradient(s.x0, s.y0, s.x1, s.y1, s.colors, s.positions, tile(s.tile))
            is RadialGradient -> android.graphics.RadialGradient(s.cx, s.cy, s.radius, s.colors, s.positions, tile(s.tile))
            is BitmapShader -> android.graphics.BitmapShader((s.bitmap as AndroidBitmap).b, tile(s.tileX), tile(s.tileY))
            else -> error("unknown shader $s")
        }
        s.localMatrix?.let { n.setLocalMatrix(matrix(it)) }
        s.native = n
        s.nativeVersion = s.version
        return n
    }

    fun matrix(m: Matrix): android.graphics.Matrix = android.graphics.Matrix().apply {
        val v = m.values
        setValues(floatArrayOf(v[0], v[1], v[2], v[3], v[4], v[5], 0f, 0f, 1f))
    }

    private fun filter(f: ColorFilter): android.graphics.ColorFilter = when (f) {
        is PorterDuffColorFilter -> android.graphics.PorterDuffColorFilter(f.color, mode(f.mode))
        is ColorMatrixColorFilter -> android.graphics.ColorMatrixColorFilter(f.array)
        else -> error("unknown filter $f")
    }

    fun path(p: Path): android.graphics.Path {
        var n = p.native as? android.graphics.Path
        if (n != null && p.nativeVersion == p.version) return n
        if (n == null) { n = android.graphics.Path(); p.native = n }
        n.rewind()
        var k = 0
        val v = p.pts
        for (op in p.ops) when (op) {
            Path.Op.MOVE -> { n.moveTo(v[k], v[k + 1]); k += 2 }
            Path.Op.LINE -> { n.lineTo(v[k], v[k + 1]); k += 2 }
            Path.Op.QUAD -> { n.quadTo(v[k], v[k + 1], v[k + 2], v[k + 3]); k += 4 }
            Path.Op.CUBIC -> { n.cubicTo(v[k], v[k + 1], v[k + 2], v[k + 3], v[k + 4], v[k + 5]); k += 6 }
            Path.Op.CLOSE -> n.close()
        }
        p.nativeVersion = p.version
        return n
    }
}

class AndroidBitmap(val b: android.graphics.Bitmap) : Bitmap() {
    override val width get() = b.width
    override val height get() = b.height
    override fun getPixel(x: Int, y: Int) = b.getPixel(x, y)
    override fun setPixel(x: Int, y: Int, color: Int) = b.setPixel(x, y, color)
    override fun eraseColor(color: Int) = b.eraseColor(color)
    override fun recycle() = b.recycle()
}

/** A shared canvas over an Android one (the screen's, or a bitmap's). */
class AndroidCanvas(val c: android.graphics.Canvas) : Canvas() {
    private val g = AndroidGfx
    private val rect = android.graphics.RectF()
    private val irect = android.graphics.Rect()

    override val width get() = c.width
    override val height get() = c.height

    override fun save() = c.save()
    override fun restore() = c.restore()
    override fun restoreToCount(count: Int) = c.restoreToCount(count)
    override fun saveLayer(l: Float, t: Float, r: Float, b: Float, paint: Paint?) = c.saveLayer(l, t, r, b, paint?.let { g.native(it) })
    override fun translate(dx: Float, dy: Float) = c.translate(dx, dy)
    override fun scale(sx: Float, sy: Float) = c.scale(sx, sy)
    override fun rotate(degrees: Float) = c.rotate(degrees)
    override fun clipRect(l: Float, t: Float, r: Float, b: Float) { c.clipRect(l, t, r, b) }
    override fun clipPath(path: Path) { c.clipPath(g.path(path)) }
    override fun getClipBounds(out: Rect): Boolean {
        val r = c.getClipBounds(irect)
        out.set(irect.left, irect.top, irect.right, irect.bottom)
        return r
    }

    override fun drawColor(color: Int) = c.drawColor(color)
    override fun drawPaint(paint: Paint) = c.drawPaint(g.native(paint))
    override fun drawRect(l: Float, t: Float, r: Float, b: Float, paint: Paint) = c.drawRect(l, t, r, b, g.native(paint))
    override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) = c.drawRoundRect(l, t, r, b, rx, ry, g.native(paint))
    override fun drawOval(l: Float, t: Float, r: Float, b: Float, paint: Paint) = c.drawOval(l, t, r, b, g.native(paint))
    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) = c.drawCircle(cx, cy, radius, g.native(paint))
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint) = c.drawLine(x0, y0, x1, y1, g.native(paint))
    override fun drawArc(l: Float, t: Float, r: Float, b: Float, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) =
        c.drawArc(l, t, r, b, startAngle, sweepAngle, useCenter, g.native(paint))
    override fun drawPath(path: Path, paint: Paint) = c.drawPath(g.path(path), g.native(paint))
    override fun drawText(text: String, x: Float, y: Float, paint: Paint) = c.drawText(text, x, y, g.native(paint))
    override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
        rect.set(dst.left, dst.top, dst.right, dst.bottom)
        val s = src?.let { android.graphics.Rect(it.left, it.top, it.right, it.bottom) }
        c.drawBitmap((bitmap as AndroidBitmap).b, s, rect, paint?.let { g.native(it) })
    }
    override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) =
        c.drawBitmap((bitmap as AndroidBitmap).b, left, top, paint?.let { g.native(it) })
}
