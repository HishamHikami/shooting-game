package com.siegeline.gfx

/**
 * A touch event, shaped like android.view.MotionEvent (the game's touch code was written against that):
 * which action, which pointer it's about, and where every finger currently is. Each platform builds
 * these from its own touches.
 */
class MotionEvent(
    val actionMasked: Int,
    /** The pointer (finger) this down or up is about. */
    val actionIndex: Int,
    private val ids: IntArray,
    private val xs: FloatArray,
    private val ys: FloatArray,
) {
    val pointerCount get() = ids.size
    fun getPointerId(i: Int) = ids[i]
    fun getX(i: Int) = xs[i]
    fun getY(i: Int) = ys[i]
    fun findPointerIndex(id: Int) = ids.indexOf(id)
    /** The first finger's position (as on Android). */
    val x get() = xs[0]
    val y get() = ys[0]

    companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
        const val ACTION_CANCEL = 3
        const val ACTION_POINTER_DOWN = 5
        const val ACTION_POINTER_UP = 6
    }
}
