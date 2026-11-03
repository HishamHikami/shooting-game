package com.siegeline.gfx

import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.ClipMode
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.GradientStyle
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathEffect as SkPathEffect
import org.jetbrains.skia.RRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.TextBlob
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.TimeSource

/** On the iPhone and the desktop the shared graphics draw with Skia. */
actual fun platformGfx(): GfxBackend = SkiaGfx

object SkiaGfx : GfxBackend {
    private val start = TimeSource.Monotonic.markNow()

    override fun createBitmap(width: Int, height: Int): Bitmap = SkiaBitmap(width, height)

    override fun subset(src: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap {
        val out = SkiaBitmap(width, height)
        val c = org.jetbrains.skia.Canvas(out.b)
        c.drawImageRect((src as SkiaBitmap).image(), org.jetbrains.skia.Rect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat()),
            org.jetbrains.skia.Rect.makeWH(width.toFloat(), height.toFloat()))
        out.touch()
        return out
    }

    override fun canvas(b: Bitmap): Canvas {
        val sb = b as SkiaBitmap
        sb.touch()
        return SkiaCanvas(org.jetbrains.skia.Canvas(sb.b), sb.width, sb.height, sb)
    }

    override fun measureText(paint: Paint, text: String): Float {
        var w = 0f
        for ((run, f) in runs(text, paint)) w += width(run, f)
        if (paint.letterSpacing != 0f) w += paint.letterSpacing * paint.textSize * text.length
        return w
    }

    /**
     * Text is measured and drawn by glyph IDs, never by handing Skia a Kotlin string: on iOS, Skiko's
     * string calls (measureTextWidth, drawString) read past the end of the text and crash.
     */
    private val glyphCache = HashMap<org.jetbrains.skia.Typeface, ShortArray>()

    fun glyphs(s: String, f: Font): ShortArray {
        val tf = f.typeface
        val cache = if (tf == null) null else glyphCache.getOrPut(tf) { ShortArray(65536) { -1 } }
        return ShortArray(s.length) { i ->
            val code = s[i].code
            val known = cache?.get(code) ?: -1
            if (known >= 0) known else f.getUTF32Glyph(code).also { cache?.set(code, it) }
        }
    }

    fun width(s: String, f: Font): Float {
        if (s.isEmpty()) return 0f
        var w = 0f
        for (x in f.getWidths(glyphs(s, f))) w += x
        return w
    }

    private val fallback = HashMap<Pair<Int, Int>, org.jetbrains.skia.Typeface?>()

    /**
     * [text] cut into runs, each with a font that has its letters: the paint's own, or (for the odd
     * symbol it lacks, like ★ or ▶) whichever system font has it, as Android does by itself.
     */
    fun runs(text: String, paint: Paint): List<Pair<String, Font>> {
        val main = font(paint)
        // The common case: everything's in the main font.
        if (text.all { it.code < 128 || main.getUTF32Glyph(it.code) != 0.toShort() }) return listOf(text to main)
        val style = paint.typeface?.style ?: Typeface.NORMAL
        val out = ArrayList<Pair<String, Font>>()
        val sb = StringBuilder()
        var cur = main
        for (ch in text) {
            val f = if (ch.code < 128 || main.getUTF32Glyph(ch.code) != 0.toShort()) main else {
                val tf = fallback.getOrPut(ch.code to style) {
                    FontMgr.default.matchFamilyStyleCharacter(null, if (style and Typeface.BOLD != 0) FontStyle.BOLD else FontStyle.NORMAL, null, ch.code)
                }
                if (tf == null) main else fonts.getOrPut(tf to paint.textSize) { Font(tf, paint.textSize).apply { isSubpixel = true } }
            }
            if (f !== cur && sb.isNotEmpty()) { out.add(sb.toString() to cur); sb.clear() }
            cur = f
            sb.append(ch)
        }
        if (sb.isNotEmpty()) out.add(sb.toString() to cur)
        return out
    }

    override fun decodeImage(bytes: ByteArray): Bitmap? = try {
        val img = Image.makeFromEncoded(bytes)
        val out = SkiaBitmap(img.width, img.height)
        org.jetbrains.skia.Canvas(out.b).drawImage(img, 0f, 0f)
        out.touch()
        out
    } catch (_: Exception) { null }

    override fun uptimeMillis(): Long = start.elapsedNow().inWholeMilliseconds

    // ------------------------------------------------------------------ fonts

    private val faces = HashMap<Pair<String?, Int>, org.jetbrains.skia.Typeface>()
    private val fonts = HashMap<Pair<org.jetbrains.skia.Typeface, Float>, Font>()

    /** The family names tried for each of the game's fonts, iPhone ones first. */
    private fun candidates(family: String?): List<String> = when (family) {
        "monospace" -> listOf("Menlo", "Courier New", "DejaVu Sans Mono", "Liberation Mono", "monospace")
        "sans-serif-condensed" -> listOf("Avenir Next Condensed", "Helvetica Neue", "Roboto Condensed", "DejaVu Sans Condensed", "Liberation Sans Narrow", "Arial Narrow", "sans-serif")
        else -> listOf("Helvetica Neue", "Roboto", "DejaVu Sans", "Liberation Sans", "Arial", "sans-serif")
    }

    fun typeface(t: Typeface?): org.jetbrains.skia.Typeface {
        val family = t?.family
        val style = t?.style ?: Typeface.NORMAL
        return faces.getOrPut(family to style) {
            val fs = if (style and Typeface.BOLD != 0) FontStyle.BOLD else FontStyle.NORMAL
            val mgr = FontMgr.default
            candidates(family).firstNotNullOfOrNull { mgr.matchFamilyStyle(it, fs) }
                ?: mgr.matchFamilyStyle(null, fs)
                ?: mgr.legacyMakeTypeface("", fs)
                ?: org.jetbrains.skia.Typeface.makeEmpty()
        }
    }

    fun font(p: Paint): Font {
        val tf = typeface(p.typeface)
        return fonts.getOrPut(tf to p.textSize) { Font(tf, p.textSize).apply { isSubpixel = true } }
    }

    // ------------------------------------------------------------------ paints, shaders, paths

    private class Native {
        val n = org.jetbrains.skia.Paint()
        var shaderVersion = -1
    }

    fun native(p: Paint): org.jetbrains.skia.Paint {
        var st = p.native as? Native
        if (st == null) { st = Native(); p.native = st; p.nativeVersion = -1 }
        val sv = p.shader?.version ?: 0
        if (p.nativeVersion != p.version || st.shaderVersion != sv) {
            sync(p, st.n)
            st.shaderVersion = sv
            p.nativeVersion = p.version
        }
        return st.n
    }

    private fun sync(p: Paint, n: org.jetbrains.skia.Paint) {
        n.isAntiAlias = p.isAntiAlias
        n.color = p.color
        n.mode = when (p.style) {
            Paint.Style.FILL -> PaintMode.FILL
            Paint.Style.STROKE -> PaintMode.STROKE
            Paint.Style.FILL_AND_STROKE -> PaintMode.STROKE_AND_FILL
        }
        n.strokeWidth = p.strokeWidth
        n.strokeCap = when (p.strokeCap) {
            Paint.Cap.BUTT -> PaintStrokeCap.BUTT
            Paint.Cap.ROUND -> PaintStrokeCap.ROUND
            Paint.Cap.SQUARE -> PaintStrokeCap.SQUARE
        }
        n.strokeJoin = when (p.strokeJoin) {
            Paint.Join.MITER -> PaintStrokeJoin.MITER
            Paint.Join.ROUND -> PaintStrokeJoin.ROUND
            Paint.Join.BEVEL -> PaintStrokeJoin.BEVEL
        }
        n.shader = p.shader?.let { shader(it) }
        n.colorFilter = when (val f = p.colorFilter) {
            null -> null
            is PorterDuffColorFilter -> org.jetbrains.skia.ColorFilter.makeBlend(f.color, blend(f.mode))
            is ColorMatrixColorFilter -> {
                // Android's colour matrix offsets are 0..255; Skia's are 0..1.
                val a = f.array.copyOf()
                for (k in intArrayOf(4, 9, 14, 19)) a[k] /= 255f
                org.jetbrains.skia.ColorFilter.makeMatrix(org.jetbrains.skia.ColorMatrix(*a))
            }
            else -> null
        }
        n.blendMode = (p.xfermode as? PorterDuffXfermode)?.let { blend(it.mode) } ?: BlendMode.SRC_OVER
        n.maskFilter = (p.maskFilter as? BlurMaskFilter)?.let {
            org.jetbrains.skia.MaskFilter.makeBlur(FilterBlurMode.NORMAL, it.radius * 0.57735f + 0.5f)
        }
        n.pathEffect = (p.pathEffect as? DashPathEffect)?.let { SkPathEffect.makeDash(it.intervals, it.phase) }
    }

    fun blend(m: PorterDuff.Mode): BlendMode = when (m) {
        PorterDuff.Mode.CLEAR -> BlendMode.CLEAR
        PorterDuff.Mode.SRC -> BlendMode.SRC
        PorterDuff.Mode.DST -> BlendMode.DST
        PorterDuff.Mode.SRC_OVER -> BlendMode.SRC_OVER
        PorterDuff.Mode.DST_OVER -> BlendMode.DST_OVER
        PorterDuff.Mode.SRC_IN -> BlendMode.SRC_IN
        PorterDuff.Mode.DST_IN -> BlendMode.DST_IN
        PorterDuff.Mode.SRC_OUT -> BlendMode.SRC_OUT
        PorterDuff.Mode.DST_OUT -> BlendMode.DST_OUT
        PorterDuff.Mode.SRC_ATOP -> BlendMode.SRC_ATOP
        PorterDuff.Mode.DST_ATOP -> BlendMode.DST_ATOP
        PorterDuff.Mode.XOR -> BlendMode.XOR
        PorterDuff.Mode.MULTIPLY -> BlendMode.MODULATE
        PorterDuff.Mode.SCREEN -> BlendMode.SCREEN
        PorterDuff.Mode.ADD -> BlendMode.PLUS
        PorterDuff.Mode.OVERLAY -> BlendMode.OVERLAY
    }

    private fun tile(t: Shader.TileMode) = when (t) {
        Shader.TileMode.CLAMP -> FilterTileMode.CLAMP
        Shader.TileMode.REPEAT -> FilterTileMode.REPEAT
        Shader.TileMode.MIRROR -> FilterTileMode.MIRROR
    }

    fun matrix(m: Matrix): Matrix33 {
        val v = m.values
        return Matrix33(v[0], v[1], v[2], v[3], v[4], v[5], 0f, 0f, 1f)
    }

    private fun shader(s: Shader): org.jetbrains.skia.Shader {
        val cached = s.native as? org.jetbrains.skia.Shader
        if (cached != null && s.nativeVersion == s.version) return cached
        val lm = s.localMatrix?.let { matrix(it) }
        val n = when (s) {
            is LinearGradient -> org.jetbrains.skia.Shader.makeLinearGradient(s.x0, s.y0, s.x1, s.y1, s.colors, s.positions,
                GradientStyle(tile(s.tile), true, lm))
            is RadialGradient -> org.jetbrains.skia.Shader.makeRadialGradient(s.cx, s.cy, s.radius, s.colors, s.positions,
                GradientStyle(tile(s.tile), true, lm))
            is BitmapShader -> (s.bitmap as SkiaBitmap).image().makeShader(tile(s.tileX), tile(s.tileY), SamplingMode.DEFAULT, lm)
            else -> error("unknown shader $s")
        }
        s.native = n
        s.nativeVersion = s.version
        return n
    }

    fun path(p: Path): org.jetbrains.skia.Path {
        var n = p.native as? org.jetbrains.skia.Path
        if (n != null && p.nativeVersion == p.version) return n
        if (n == null) { n = org.jetbrains.skia.Path(); p.native = n }
        n.reset()
        var k = 0
        val v = p.pts
        for (op in p.ops) when (op) {
            Path.Op.MOVE -> { n.moveTo(v[k], v[k + 1]); k += 2 }
            Path.Op.LINE -> { n.lineTo(v[k], v[k + 1]); k += 2 }
            Path.Op.QUAD -> { n.quadTo(v[k], v[k + 1], v[k + 2], v[k + 3]); k += 4 }
            Path.Op.CUBIC -> { n.cubicTo(v[k], v[k + 1], v[k + 2], v[k + 3], v[k + 4], v[k + 5]); k += 6 }
            Path.Op.CLOSE -> n.closePath()
        }
        p.nativeVersion = p.version
        return n
    }

    val LINEAR = SamplingMode.LINEAR
    val NEAREST = SamplingMode.DEFAULT
}

/** A bitmap in memory, and an image of it for drawing (remade only after it's been drawn on). */
class SkiaBitmap(override val width: Int, override val height: Int) : Bitmap() {
    // (Not inside apply: there, width and height would be the empty Skia bitmap's own, 0 by 0.)
    val b = org.jetbrains.skia.Bitmap()

    init {
        b.allocPixels(ImageInfo.makeN32Premul(max(1, this.width), max(1, this.height)))
        b.erase(0)
    }
    private var generation = 0
    private var cached: Image? = null
    private var cachedGen = -1

    /** Marks it changed (a canvas on it has drawn). */
    fun touch() { generation++ }

    fun image(): Image {
        val c = cached
        if (c != null && cachedGen == generation) return c
        c?.close()
        val img = Image.makeFromBitmap(b)
        cached = img
        cachedGen = generation
        return img
    }

    override fun getPixel(x: Int, y: Int): Int = b.getColor(x, y)
    override fun setPixel(x: Int, y: Int, color: Int) { b.erase(color, IRect.makeXYWH(x, y, 1, 1)); touch() }
    override fun eraseColor(color: Int) { b.erase(color); touch() }
    override fun recycle() { cached?.close(); cached = null; b.close() }
}

/**
 * A shared canvas over a Skia one. Skia can't report the clip back in local coordinates, so the transform
 * and the clip's device-space bounds are tracked here too (for [getClipBounds]).
 */
class SkiaCanvas(
    val c: org.jetbrains.skia.Canvas,
    override val width: Int,
    override val height: Int,
    /** The bitmap it draws into, if any (marked changed on every draw). */
    private val target: SkiaBitmap? = null,
) : Canvas() {
    private val g = SkiaGfx

    /** The current transform (a b c d e f) and the device clip box, saved and restored with the canvas. */
    private class State(val m: FloatArray, var cl: Float, var ct: Float, var cr: Float, var cb: Float)
    private val stack = ArrayList<State>()
    private var st = State(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f), 0f, 0f, width.toFloat(), height.toFloat())

    private fun drew() { target?.touch() }

    override fun save(): Int {
        stack.add(State(st.m.copyOf(), st.cl, st.ct, st.cr, st.cb))
        return c.save()
    }

    override fun restore() {
        c.restore()
        if (stack.isNotEmpty()) st = stack.removeAt(stack.size - 1)
    }

    override fun restoreToCount(count: Int) {
        c.restoreToCount(count)
        // Skia's counts start at 1 (the base state), as ours: keep our stack the same depth.
        while (stack.size >= count) st = stack.removeAt(stack.size - 1)
    }

    override fun saveLayer(l: Float, t: Float, r: Float, b: Float, paint: Paint?): Int {
        stack.add(State(st.m.copyOf(), st.cl, st.ct, st.cr, st.cb))
        return c.saveLayer(l, t, r, b, paint?.let { g.native(it) })
    }

    override fun translate(dx: Float, dy: Float) {
        c.translate(dx, dy)
        val m = st.m
        m[2] += m[0] * dx + m[1] * dy
        m[5] += m[3] * dx + m[4] * dy
    }

    override fun scale(sx: Float, sy: Float) {
        c.scale(sx, sy)
        val m = st.m
        m[0] *= sx; m[3] *= sx
        m[1] *= sy; m[4] *= sy
    }

    override fun rotate(degrees: Float) {
        c.rotate(degrees)
        val r = degrees * kotlin.math.PI.toFloat() / 180f
        val cs = cos(r); val sn = sin(r)
        val m = st.m
        val a = m[0]; val b = m[1]; val d = m[3]; val e = m[4]
        m[0] = a * cs + b * sn; m[1] = -a * sn + b * cs
        m[3] = d * cs + e * sn; m[4] = -d * sn + e * cs
    }

    /** The device-space bounding box of local rect (l, t, r, b). */
    private fun toDevice(l: Float, t: Float, r: Float, b: Float): FloatArray {
        val m = st.m
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for ((x, y) in arrayOf(l to t, r to t, l to b, r to b)) {
            val dx = m[0] * x + m[1] * y + m[2]
            val dy = m[3] * x + m[4] * y + m[5]
            minX = min(minX, dx); maxX = max(maxX, dx); minY = min(minY, dy); maxY = max(maxY, dy)
        }
        return floatArrayOf(minX, minY, maxX, maxY)
    }

    override fun clipRect(l: Float, t: Float, r: Float, b: Float) {
        c.clipRect(org.jetbrains.skia.Rect.makeLTRB(l, t, r, b), ClipMode.INTERSECT, true)
        val d = toDevice(l, t, r, b)
        st.cl = max(st.cl, d[0]); st.ct = max(st.ct, d[1]); st.cr = min(st.cr, d[2]); st.cb = min(st.cb, d[3])
    }

    override fun clipPath(path: Path) {
        val sp = g.path(path)
        c.clipPath(sp, ClipMode.INTERSECT, true)
        val bd = sp.bounds
        val d = toDevice(bd.left, bd.top, bd.right, bd.bottom)
        st.cl = max(st.cl, d[0]); st.ct = max(st.ct, d[1]); st.cr = min(st.cr, d[2]); st.cb = min(st.cb, d[3])
    }

    override fun getClipBounds(out: Rect): Boolean {
        // The device clip mapped back through the inverse transform.
        val m = st.m
        val det = m[0] * m[4] - m[1] * m[3]
        if (det == 0f || st.cr <= st.cl || st.cb <= st.ct) { out.set(0, 0, 0, 0); return false }
        val ia = m[4] / det; val ib = -m[1] / det; val id = -m[3] / det; val ie = m[0] / det
        val ic = -(ia * m[2] + ib * m[5]); val iff = -(id * m[2] + ie * m[5])
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for ((x, y) in arrayOf(st.cl to st.ct, st.cr to st.ct, st.cl to st.cb, st.cr to st.cb)) {
            val lx = ia * x + ib * y + ic
            val ly = id * x + ie * y + iff
            minX = min(minX, lx); maxX = max(maxX, lx); minY = min(minY, ly); maxY = max(maxY, ly)
        }
        out.set(floor(minX).toInt(), floor(minY).toInt(), ceil(maxX).toInt(), ceil(maxY).toInt())
        return true
    }

    override fun drawColor(color: Int) { c.drawPaint(org.jetbrains.skia.Paint().apply { this.color = color }); drew() }
    override fun drawPaint(paint: Paint) { c.drawPaint(g.native(paint)); drew() }
    override fun drawRect(l: Float, t: Float, r: Float, b: Float, paint: Paint) { c.drawRect(org.jetbrains.skia.Rect.makeLTRB(l, t, r, b), g.native(paint)); drew() }
    override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
        c.drawRRect(RRect.makeLTRB(l, t, r, b, rx, ry), g.native(paint)); drew()
    }
    override fun drawOval(l: Float, t: Float, r: Float, b: Float, paint: Paint) { c.drawOval(org.jetbrains.skia.Rect.makeLTRB(l, t, r, b), g.native(paint)); drew() }
    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) { c.drawCircle(cx, cy, radius, g.native(paint)); drew() }
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint) {
        // A line is always a stroke (as on Android, whatever the paint's style).
        val n = g.native(paint)
        val was = n.mode
        n.mode = PaintMode.STROKE
        c.drawLine(x0, y0, x1, y1, n)
        n.mode = was
        drew()
    }
    override fun drawArc(l: Float, t: Float, r: Float, b: Float, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) {
        c.drawArc(l, t, r, b, startAngle, sweepAngle, useCenter, g.native(paint)); drew()
    }
    override fun drawPath(path: Path, paint: Paint) { c.drawPath(g.path(path), g.native(paint)); drew() }

    override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
        val n = g.native(paint)
        val was = n.mode
        n.mode = PaintMode.FILL
        val total = g.measureText(paint, text)
        var px = when (paint.textAlign) {
            Paint.Align.LEFT -> x
            Paint.Align.CENTER -> x - total / 2f
            Paint.Align.RIGHT -> x - total
        }
        val extra = paint.letterSpacing * paint.textSize
        for ((run, f) in g.runs(text, paint)) {
            // Each glyph placed along the line (letter spacing, in ems after each letter as on Android).
            val ids = g.glyphs(run, f)
            if (ids.isEmpty()) continue
            val widths = f.getWidths(ids)
            val xs = FloatArray(ids.size)
            var at = 0f
            for (i in ids.indices) { xs[i] = at; at += widths[i] + extra }
            TextBlob.makeFromPosH(ids, xs, 0f, f)?.let { c.drawTextBlob(it, px, y, n) }
            px += at
        }
        n.mode = was
        drew()
    }

    override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
        val img = (bitmap as SkiaBitmap).image()
        val s = src?.let { org.jetbrains.skia.Rect.makeLTRB(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
            ?: org.jetbrains.skia.Rect.makeWH(img.width.toFloat(), img.height.toFloat())
        val sampling = if (paint?.isFilterBitmap == true) g.LINEAR else g.NEAREST
        c.drawImageRect(img, s, org.jetbrains.skia.Rect.makeLTRB(dst.left, dst.top, dst.right, dst.bottom), sampling, paint?.let { g.native(it) }, true)
        drew()
    }

    override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) {
        val img = (bitmap as SkiaBitmap).image()
        c.drawImageRect(img, org.jetbrains.skia.Rect.makeWH(img.width.toFloat(), img.height.toFloat()),
            org.jetbrains.skia.Rect.makeXYWH(left, top, img.width.toFloat(), img.height.toFloat()),
            if (paint?.isFilterBitmap == true) g.LINEAR else g.NEAREST, paint?.let { g.native(it) }, true)
        drew()
    }
}
