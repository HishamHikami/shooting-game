package com.breachline.game

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.view.Choreographer
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

class MainActivity : Activity() {
    private lateinit var gameView: GameView
    private lateinit var overlay: Overlay
    private lateinit var audio: Audio
    private lateinit var settings: Settings
    @Volatile private var session: Session? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        settings = Settings(this)
        audio = Audio(this, settings)
        val shared = SharedInput()
        val sess = Session(audio, shared, settings)
        session = sess
        gameView = GameView(this, sess, settings)
        overlay = Overlay(this, shared, { session?.snapshot }, { session?.requestStart() }, settings) { session?.paused = it }
        overlay.onSettingsChanged = { applyDisplaySettings() }
        setContentView(Root(this, gameView, overlay))
        hideSystemBars()
        gameView.post { applyDisplaySettings() }
    }

    /** Frame rate picks the screen refresh rate (graphics quality is read by the renderer each frame). */
    private fun applyDisplaySettings() {
        val attrs = window.attributes
        attrs.preferredRefreshRate = when (settings.frameRate) {
            Settings.FPS_MAX -> (if (Build.VERSION.SDK_INT >= 30) display?.supportedModes?.maxOfOrNull { it.refreshRate } else null)
                ?: @Suppress("DEPRECATION") windowManager.defaultDisplay.refreshRate
            else -> 60f
        }
        window.attributes = attrs
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        gameView.resume()
    }

    override fun onPause() {
        // Leaving the app mid-mission opens the pause/settings screen so you come back paused.
        if (session?.snapshot?.screen == Screen.PLAYING && !overlay.settingsOpen) overlay.openSettings()
        gameView.pause()
        overlay.resetControls()
        super.onPause()
    }

    override fun onDestroy() {
        audio.release()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val s = session
        if (overlay.settingsOpen) {
            overlay.closeSettings()
        } else if (overlay.loadoutOpen) {
            overlay.closeLoadout()
        } else if (s != null && s.snapshot?.screen != Screen.TITLE) {
            overlay.resetControls()
            s.requestTitle()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    /** The game view, full screen, with the HUD and controls drawn on top. */
    private class Root(context: Context, private val gl: View, private val overlay: Overlay) : ViewGroup(context) {
        init {
            addView(gl)
            addView(overlay)
        }

        override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
            if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.let {
                overlay.topInset = it.safeInsetTop.toFloat()
                overlay.sideInset = maxOf(it.safeInsetLeft, it.safeInsetRight).toFloat()
            }
            return super.onApplyWindowInsets(insets)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)
            gl.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            overlay.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val h = b - t
            gl.layout(0, 0, r - l, h)
            overlay.layout(0, 0, r - l, h)
        }
    }

    /** Runs the game once per screen refresh and draws it from above. */
    private class GameView(context: Context, private val session: Session, private val settings: Settings) :
        View(context), Choreographer.FrameCallback {
        private var running = false
        private var last = 0L
        private var skip = false

        fun resume() {
            if (running) return
            running = true
            last = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun pause() {
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            Choreographer.getInstance().postFrameCallback(this)
            // 30 fps: every other refresh (saves battery).
            if (settings.frameRate == Settings.FPS_30) { skip = !skip; if (skip) return }
            val dt = if (last == 0L) 1f / 60f else ((frameTimeNanos - last) / 1e9f).coerceIn(0f, 0.05f)
            last = frameTimeNanos
            session.frame(dt)
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = session.onSizeChanged(w, h)

        override fun onDraw(c: Canvas) = session.draw(c)
    }
}
