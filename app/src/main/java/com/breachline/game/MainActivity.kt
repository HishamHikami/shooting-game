package com.breachline.game

import android.app.Activity
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10

class MainActivity : Activity() {
    private lateinit var glView: GLSurfaceView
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
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(MultisampleChooser())
            preserveEGLContextOnPause = true
            setRenderer(object : GLSurfaceView.Renderer {
                private var last = 0L
                override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                    val s = session ?: Session(AndroidGl(), audio, shared, settings) { name -> try { assets.open(name).use { it.readBytes() } } catch (e: java.io.IOException) { null } }.also { session = it }
                    s.onSurfaceCreated()
                    last = 0L
                }
                override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                    session?.onSurfaceChanged(width, height)
                }
                override fun onDrawFrame(gl: GL10?) {
                    // 30 fps cap: wait out the rest of the frame (saves battery).
                    if (settings.frameRate == Settings.FPS_30 && last != 0L) {
                        val wait = 33_000_000L - (System.nanoTime() - last)
                        if (wait > 1_000_000L) Thread.sleep(wait / 1_000_000L)
                    }
                    val now = System.nanoTime()
                    val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                    last = now
                    session?.frame(dt)
                }
            })
        }
        overlay = Overlay(this, shared, { session?.snapshot }, { session?.requestStart() }, settings) { session?.paused = it }
        overlay.onSettingsChanged = { applyDisplaySettings() }
        setContentView(Root(this, glView, overlay))
        hideSystemBars()
        glView.post { applyDisplaySettings() }
    }

    /** Graphics quality renders the 3D view at a lower resolution; frame rate picks the screen refresh rate. */
    private fun applyDisplaySettings() {
        val scale = when (settings.graphics) {
            Settings.GFX_LOW -> 0.6f
            Settings.GFX_MEDIUM -> 0.8f
            else -> 1f
        }
        if (glView.width > 0 && glView.height > 0) {
            if (scale >= 1f) glView.holder.setSizeFromLayout()
            else glView.holder.setFixedSize((glView.width * scale).toInt(), (glView.height * scale).toInt())
        }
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
        glView.onResume()
    }

    override fun onPause() {
        // Leaving the app mid-mission opens the pause/settings screen so you come back paused.
        if (session?.snapshot?.screen == Screen.PLAYING && !overlay.settingsOpen) overlay.openSettings()
        glView.onPause()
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

    /** Full-screen 3D view with the HUD and controls drawn on top. */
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

    /** Asks for 4x anti-aliasing, falling back to a plain config on phones that don't offer it. */
    private class MultisampleChooser : GLSurfaceView.EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val esBit = 0x40 // EGL_OPENGL_ES3_BIT_KHR
            fun pick(samples: Int): EGLConfig? {
                val attrs = intArrayOf(
                    EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 16, EGL10.EGL_RENDERABLE_TYPE, esBit,
                    EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL10.EGL_SAMPLES, samples,
                    EGL10.EGL_NONE,
                )
                val count = IntArray(1)
                val configs = arrayOfNulls<EGLConfig>(1)
                return if (egl.eglChooseConfig(display, attrs, configs, 1, count) && count[0] > 0) configs[0] else null
            }
            return pick(4) ?: pick(0) ?: error("No OpenGL ES 3 config available")
        }
    }
}
