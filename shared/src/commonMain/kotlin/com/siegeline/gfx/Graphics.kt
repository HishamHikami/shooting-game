package com.siegeline.gfx

import kotlin.math.cos
import kotlin.math.sin

/*
 * A small 2D graphics API shared by every platform, shaped like android.graphics (the game was written
 * against that) so the drawing code reads the same everywhere. Paints, paths, rectangles, shaders and
 * filters are plain data here; only the canvas, bitmaps and text measuring belong to a platform
 * ([GfxBackend]): android.graphics on Android, Skia on iPhone and the desktop.
 */

/** What each platform supplies. */
interface GfxBackend {
    fun createBitmap(width: Int, height: Int): Bitmap
    /** A copy of part of [src]. */
    fun subset(src: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap
    /** A canvas that draws into [b]. */
    fun canvas(b: Bitmap): Canvas
    fun measureText(paint: Paint, text: String): Float
    /** Decodes an image file (PNG, WebP, JPEG). */
    fun decodeImage(bytes: ByteArray): Bitmap?
    /** Milliseconds on a clock that only goes forward (for timing touches). */
    fun uptimeMillis(): Long
}

/** This platform's backend. */
expect fun platformGfx(): GfxBackend

object Gfx {
    val backend: GfxBackend by lazy { platformGfx() }
}

object Color {
    const val BLACK = -0x1000000
    const val WHITE = -0x1
    const val TRANSPARENT = 0
    const val RED = -0x10000
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a and 255 shl 24) or (r and 255 shl 16) or (g and 255 shl 8) or (b and 255)
    fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    fun alpha(c: Int) = c ushr 24
    fun red(c: Int) = c shr 16 and 255
    fun green(c: Int) = c shr 8 and 255
    fun blue(c: Int) = c and 255
}

/** A font: a family (null for the platform's default sans) and bold or not. */
class Typeface private constructor(val family: String?, val style: Int) {
    val isBold get() = style and BOLD != 0

    companion object {
        const val NORMAL = 0
        const val BOLD = 1
        val DEFAULT = Typeface(null, NORMAL)
        val DEFAULT_BOLD = Typeface(null, BOLD)
        val MONOSPACE = Typeface("monospace", NORMAL)
        fun create(family: String?, style: Int) = Typeface(family, style)
        fun create(base: Typeface?, style: Int) = Typeface(base?.family, style)
    }
}

class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    constructor(r: RectF) : this(r.left, r.top, r.right, r.bottom)

    fun set(l: Float, t: Float, r: Float, b: Float) { left = l; top = t; right = r; bottom = b }
    fun set(r: RectF) = set(r.left, r.top, r.right, r.bottom)
    fun setEmpty() = set(0f, 0f, 0f, 0f)
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) * 0.5f
    fun centerY() = (top + bottom) * 0.5f
    fun contains(x: Float, y: Float) = left < right && top < bottom && x >= left && x < right && y >= top && y < bottom
    fun offset(dx: Float, dy: Float) { left += dx; right += dx; top += dy; bottom += dy }
    fun inset(dx: Float, dy: Float) { left += dx; right -= dx; top += dy; bottom -= dy }
    /** Grows to take in [r] too. */
    fun union(r: RectF) {
        if (r.isEmpty) return
        if (isEmpty) { set(r); return }
        left = minOf(left, r.left); top = minOf(top, r.top); right = maxOf(right, r.right); bottom = maxOf(bottom, r.bottom)
    }
    val isEmpty get() = left >= right || top >= bottom
    override fun toString() = "RectF($left, $top, $right, $bottom)"
}

class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) {
    fun set(l: Int, t: Int, r: Int, b: Int) { left = l; top = t; right = r; bottom = b }
    fun width() = right - left
    fun height() = bottom - top
}

/** Counts its changes, so a platform can tell when its own copy of it is stale. */
abstract class Versioned {
    var version = 0
        protected set
    /** The platform's own object made from this (a native paint, path or shader) and the version it was made at. */
    var native: Any? = null
    var nativeVersion = -1

    protected fun changed() { version++ }
}

/** An affine transform (only what the game uses: translate, scale, rotate). */
class Matrix : Versioned() {
    /** a b c / d e f, as in x' = a·x + b·y + c, y' = d·x + e·y + f. */
    val values = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)

    fun reset() { values[0] = 1f; values[1] = 0f; values[2] = 0f; values[3] = 0f; values[4] = 1f; values[5] = 0f; changed() }
    fun set(m: Matrix) { m.values.copyInto(values); changed() }
    fun postTranslate(dx: Float, dy: Float) { values[2] += dx; values[5] += dy; changed() }
    fun postScale(sx: Float, sy: Float) {
        values[0] *= sx; values[1] *= sx; values[2] *= sx
        values[3] *= sy; values[4] *= sy; values[5] *= sy
        changed()
    }
    fun postRotate(degrees: Float) {
        val r = degrees * kotlin.math.PI.toFloat() / 180f
        val c = cos(r); val s = sin(r)
        val (a, b, cc, d, e) = values
        val f = values[5]
        values[0] = c * a - s * d; values[1] = c * b - s * e; values[2] = c * cc - s * f
        values[3] = s * a + c * d; values[4] = s * b + c * e; values[5] = s * cc + c * f
        changed()
    }
}

abstract class Shader : Versioned() {
    enum class TileMode { CLAMP, REPEAT, MIRROR }

    var localMatrix: Matrix? = null
        private set

    fun setLocalMatrix(m: Matrix?) {
        localMatrix = m?.let { Matrix().apply { set(it) } }
        changed()
    }
}

class LinearGradient(
    val x0: Float, val y0: Float, val x1: Float, val y1: Float,
    val colors: IntArray, val positions: FloatArray?, val tile: TileMode,
) : Shader() {
    constructor(x0: Float, y0: Float, x1: Float, y1: Float, c0: Int, c1: Int, tile: TileMode) :
        this(x0, y0, x1, y1, intArrayOf(c0, c1), null, tile)
}

class RadialGradient(
    val cx: Float, val cy: Float, val radius: Float,
    val colors: IntArray, val positions: FloatArray?, val tile: TileMode,
) : Shader() {
    constructor(cx: Float, cy: Float, radius: Float, c0: Int, c1: Int, tile: TileMode) :
        this(cx, cy, radius, intArrayOf(c0, c1), null, tile)
}

class BitmapShader(val bitmap: Bitmap, val tileX: TileMode, val tileY: TileMode) : Shader()

object PorterDuff {
    enum class Mode { CLEAR, SRC, DST, SRC_OVER, DST_OVER, SRC_IN, DST_IN, SRC_OUT, DST_OUT, SRC_ATOP, DST_ATOP, XOR, MULTIPLY, SCREEN, ADD, OVERLAY }
}

abstract class ColorFilter
class PorterDuffColorFilter(val color: Int, val mode: PorterDuff.Mode) : ColorFilter()
class ColorMatrixColorFilter(cm: ColorMatrix) : ColorFilter() {
    val array: FloatArray = cm.array.copyOf()
}

/** A 4×5 colour matrix, row by row (as android.graphics.ColorMatrix). */
class ColorMatrix(values: FloatArray? = null) {
    val array = values?.copyOf() ?: floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)

    fun setSaturation(sat: Float) {
        val invSat = 1 - sat
        val r = 0.213f * invSat
        val g = 0.715f * invSat
        val b = 0.072f * invSat
        floatArrayOf(r + sat, g, b, 0f, 0f, r, g + sat, b, 0f, 0f, r, g, b + sat, 0f, 0f, 0f, 0f, 0f, 1f, 0f).copyInto(array)
    }

    /** This = [post] × this (apply this first, then [post]). */
    fun postConcat(post: ColorMatrix) {
        val a = post.array
        val b = array.copyOf()
        for (row in 0 until 4) for (col in 0 until 5) {
            var v = if (col == 4) a[row * 5 + 4] else 0f
            for (k in 0 until 4) v += a[row * 5 + k] * b[k * 5 + col]
            array[row * 5 + col] = v
        }
    }
}

abstract class Xfermode
class PorterDuffXfermode(val mode: PorterDuff.Mode) : Xfermode()

abstract class MaskFilter
class BlurMaskFilter(val radius: Float, val style: Blur) : MaskFilter() {
    enum class Blur { NORMAL, SOLID, OUTER, INNER }
}

abstract class PathEffect
class DashPathEffect(val intervals: FloatArray, val phase: Float) : PathEffect()

class Paint(flags: Int = 0) : Versioned() {
    enum class Style { FILL, STROKE, FILL_AND_STROKE }
    enum class Cap { BUTT, ROUND, SQUARE }
    enum class Join { MITER, ROUND, BEVEL }
    enum class Align { LEFT, CENTER, RIGHT }

    constructor(other: Paint) : this(0) { set(other) }

    var isAntiAlias = flags and ANTI_ALIAS_FLAG != 0
        set(v) { field = v; changed() }
    var isFilterBitmap = flags and FILTER_BITMAP_FLAG != 0
        set(v) { field = v; changed() }
    var color = Color.BLACK
        set(v) { field = v; changed() }
    /** The colour's alpha (setting it keeps the rest of the colour, as on Android). */
    var alpha: Int
        get() = color ushr 24
        set(v) { color = (color and 0xFFFFFF) or (v.coerceIn(0, 255) shl 24) }
    var style = Style.FILL
        set(v) { field = v; changed() }
    var strokeWidth = 0f
        set(v) { field = v; changed() }
    var strokeCap = Cap.BUTT
        set(v) { field = v; changed() }
    var strokeJoin = Join.MITER
        set(v) { field = v; changed() }
    var textSize = 12f
        set(v) { field = v; changed() }
    var textAlign = Align.LEFT
        set(v) { field = v; changed() }
    var typeface: Typeface? = null
        set(v) { field = v; changed() }
    var letterSpacing = 0f
        set(v) { field = v; changed() }
    var shader: Shader? = null
        set(v) { field = v; changed() }
    var colorFilter: ColorFilter? = null
        set(v) { field = v; changed() }
    var xfermode: Xfermode? = null
        set(v) { field = v; changed() }
    var maskFilter: MaskFilter? = null
        set(v) { field = v; changed() }
    var pathEffect: PathEffect? = null
        set(v) { field = v; changed() }

    fun set(o: Paint) {
        isAntiAlias = o.isAntiAlias; isFilterBitmap = o.isFilterBitmap; color = o.color; style = o.style
        strokeWidth = o.strokeWidth; strokeCap = o.strokeCap; strokeJoin = o.strokeJoin; textSize = o.textSize
        textAlign = o.textAlign; typeface = o.typeface; letterSpacing = o.letterSpacing; shader = o.shader
        colorFilter = o.colorFilter; xfermode = o.xfermode; maskFilter = o.maskFilter; pathEffect = o.pathEffect
    }

    fun measureText(text: String): Float = Gfx.backend.measureText(this, text)

    companion object {
        const val ANTI_ALIAS_FLAG = 1
        const val FILTER_BITMAP_FLAG = 2
        const val LINEAR_TEXT_FLAG = 64
        const val SUBPIXEL_TEXT_FLAG = 128
    }
}

/** A shape, kept as the list of steps that draw it. */
class Path : Versioned() {
    enum class Op { MOVE, LINE, QUAD, CUBIC, CLOSE }
    enum class Direction { CW, CCW }

    val ops = ArrayList<Op>()
    /** The points the ops take, two floats each (one for MOVE and LINE, two for QUAD, three for CUBIC). */
    var pts = FloatArray(64)
        private set
    var size = 0
        private set

    private fun add(vararg v: Float) {
        if (size + v.size > pts.size) pts = pts.copyOf(maxOf(pts.size * 2, size + v.size))
        v.copyInto(pts, size)
        size += v.size
    }

    fun moveTo(x: Float, y: Float) { ops.add(Op.MOVE); add(x, y); changed() }
    fun lineTo(x: Float, y: Float) { ops.add(Op.LINE); add(x, y); changed() }
    fun quadTo(x1: Float, y1: Float, x2: Float, y2: Float) { ops.add(Op.QUAD); add(x1, y1, x2, y2); changed() }
    fun cubicTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { ops.add(Op.CUBIC); add(x1, y1, x2, y2, x3, y3); changed() }
    fun close() { ops.add(Op.CLOSE); changed() }
    fun reset() { ops.clear(); size = 0; changed() }
    fun rewind() = reset()

    /** A rounded rectangle, clockwise from the top edge (corners as quarter-circle curves). */
    fun addRoundRect(l: Float, t: Float, r: Float, b: Float, rx0: Float, ry0: Float, dir: Direction = Direction.CW) {
        val rx = minOf(rx0, (r - l) / 2f)
        val ry = minOf(ry0, (b - t) / 2f)
        val k = 0.5523f
        moveTo(l + rx, t)
        lineTo(r - rx, t); cubicTo(r - rx + rx * k, t, r, t + ry - ry * k, r, t + ry)
        lineTo(r, b - ry); cubicTo(r, b - ry + ry * k, r - rx + rx * k, b, r - rx, b)
        lineTo(l + rx, b); cubicTo(l + rx - rx * k, b, l, b - ry + ry * k, l, b - ry)
        lineTo(l, t + ry); cubicTo(l, t + ry - ry * k, l + rx - rx * k, t, l + rx, t)
        close()
    }
    val isEmpty get() = ops.isEmpty()
    fun offset(dx: Float, dy: Float) {
        var i = 0
        while (i < size) { pts[i] += dx; pts[i + 1] += dy; i += 2 }
        changed()
    }
}

abstract class Bitmap {
    enum class Config { ARGB_8888 }

    abstract val width: Int
    abstract val height: Int
    abstract fun getPixel(x: Int, y: Int): Int
    abstract fun setPixel(x: Int, y: Int, color: Int)
    abstract fun eraseColor(color: Int)
    abstract fun recycle()

    companion object {
        fun createBitmap(width: Int, height: Int, config: Config = Config.ARGB_8888): Bitmap = Gfx.backend.createBitmap(width, height)
        fun createBitmap(src: Bitmap, x: Int, y: Int, width: Int, height: Int): Bitmap = Gfx.backend.subset(src, x, y, width, height)
    }
}

object BitmapFactory {
    fun decodeByteArray(bytes: ByteArray): Bitmap? = Gfx.backend.decodeImage(bytes)
}

/** Where drawing goes: the screen, or a bitmap ([Canvas] (bitmap) makes one for that). */
abstract class Canvas {
    abstract val width: Int
    abstract val height: Int

    abstract fun save(): Int
    abstract fun restore()
    /** Restores until the save count is back to [count] (what [save] or [saveLayer] returned). */
    abstract fun restoreToCount(count: Int)
    /** Draws what follows into a layer over (l, t, r, b), composited back with [paint] on [restore]. */
    abstract fun saveLayer(l: Float, t: Float, r: Float, b: Float, paint: Paint?): Int
    abstract fun translate(dx: Float, dy: Float)
    abstract fun scale(sx: Float, sy: Float)
    abstract fun rotate(degrees: Float)
    abstract fun clipRect(l: Float, t: Float, r: Float, b: Float)
    abstract fun clipPath(path: Path)
    /** The clip, in the current transform's coordinates (rounded out). */
    abstract fun getClipBounds(out: Rect): Boolean

    abstract fun drawColor(color: Int)
    abstract fun drawPaint(paint: Paint)
    abstract fun drawRect(l: Float, t: Float, r: Float, b: Float, paint: Paint)
    abstract fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint)
    abstract fun drawOval(l: Float, t: Float, r: Float, b: Float, paint: Paint)
    abstract fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint)
    abstract fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, paint: Paint)
    abstract fun drawArc(l: Float, t: Float, r: Float, b: Float, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint)
    abstract fun drawPath(path: Path, paint: Paint)
    abstract fun drawText(text: String, x: Float, y: Float, paint: Paint)
    /** [src] of [bitmap] (all of it if null) into [dst]. */
    abstract fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?)
    abstract fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?)

    fun scale(sx: Float, sy: Float, px: Float, py: Float) { translate(px, py); scale(sx, sy); translate(-px, -py) }
    fun rotate(degrees: Float, px: Float, py: Float) { translate(px, py); rotate(degrees); translate(-px, -py) }
    fun clipRect(r: RectF) = clipRect(r.left, r.top, r.right, r.bottom)
    fun drawRect(r: RectF, paint: Paint) = drawRect(r.left, r.top, r.right, r.bottom, paint)
    fun drawRoundRect(r: RectF, rx: Float, ry: Float, paint: Paint) = drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, paint)
    fun drawOval(r: RectF, paint: Paint) = drawOval(r.left, r.top, r.right, r.bottom, paint)
    fun drawArc(r: RectF, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) =
        drawArc(r.left, r.top, r.right, r.bottom, startAngle, sweepAngle, useCenter, paint)
    fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) =
        drawBitmap(bitmap, src, RectF(dst.left.toFloat(), dst.top.toFloat(), dst.right.toFloat(), dst.bottom.toFloat()), paint)

    companion object {
        /** A canvas drawing into [bitmap]. */
        operator fun invoke(bitmap: Bitmap): Canvas = Gfx.backend.canvas(bitmap)
    }
}
