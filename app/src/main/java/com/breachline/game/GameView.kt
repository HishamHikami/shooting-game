package com.breachline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.siegeline.gfx.AndroidCanvas
import java.io.File

/**
 * The Android host for the shared [Game]: an Android view that hands it frames (from the Choreographer),
 * touches, its size and a canvas, with SharedPreferences, SoundPool, the APK's assets and the vibrator
 * behind [Platform].
 */
class GameView(context: Context) : View(context), Choreographer.FrameCallback {
    private val platform = AndroidPlatform(context, this)
    val game = Game(platform, resources.displayMetrics.density)

    val screen get() = game.screen
    val world get() = game.world
    val settings get() = game.settings

    private var running = false
    private var lastNanos = 0L

    init {
        isFocusable = true
        keepScreenOn = true
    }

    fun resume() {
        if (running) return
        running = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun pause() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        game.pause()
    }

    fun release() = game.release()

    /** Back button: out of a sub-screen or a mission, back to the title. Returns false if the app should close. */
    fun onBack() = game.onBack()

    fun step(dt: Float) = game.frame(dt)
    fun showWeapon(w: com.breachline.game.core.WeaponSpec, customizing: Boolean) = game.showWeapon(w, customizing)
    fun showMenu(page: Menu.Page) = game.showMenu(page)
    fun startMission() = game.startMission()
    fun continueMission() = game.continueMission()
    fun openBriefing(now: Boolean = false) = game.openBriefing(now)
    fun openLoadout(fromBriefing: Boolean = false) = game.openLoadout(fromBriefing)

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        // Held sideways, the camera cut-out is at the left or right edge: keep the controls and text clear of it.
        if (Build.VERSION.SDK_INT >= 28) insets.displayCutout?.let { cut ->
            game.topInset = cut.safeInsetTop.toFloat()
            game.leftInset = cut.safeInsetLeft.toFloat()
            game.rightInset = cut.safeInsetRight.toFloat()
            game.bottomInset = cut.safeInsetBottom.toFloat()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = game.resize(w, h)

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = if (lastNanos == 0L) 1f / 60f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = frameTimeNanos
        game.frame(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val n = event.pointerCount
        val e = com.siegeline.gfx.MotionEvent(event.actionMasked, event.actionIndex,
            IntArray(n) { event.getPointerId(it) }, FloatArray(n) { event.getX(it) }, FloatArray(n) { event.getY(it) })
        return game.onTouchEvent(e)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        if (game.width != width || game.height != height) game.resize(width, height)
        game.draw(AndroidCanvas(canvas))
    }
}

/** Android's storage, sound, assets and vibration for the shared game. */
class AndroidPlatform(private val context: Context, private val view: View) : Platform {
    override val prefs: Prefs = SharedPrefs(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
    override val sound: SoundOut = PoolSound(context)
    override fun asset(path: String): ByteArray? = try { context.assets.open(path).use { it.readBytes() } } catch (_: Exception) { null }
    override fun haptic() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
}

class SharedPrefs(private val p: android.content.SharedPreferences) : Prefs {
    override fun getString(key: String, def: String?) = p.getString(key, def)
    override fun getInt(key: String, def: Int) = p.getInt(key, def)
    override fun getFloat(key: String, def: Float) = p.getFloat(key, def)
    override fun getBoolean(key: String, def: Boolean) = p.getBoolean(key, def)
    override fun edit(): Prefs.Editor {
        val e = p.edit()
        return object : Prefs.Editor {
            override fun putString(key: String, v: String) = apply { e.putString(key, v) }
            override fun putInt(key: String, v: Int) = apply { e.putInt(key, v) }
            override fun putFloat(key: String, v: Float) = apply { e.putFloat(key, v) }
            override fun putBoolean(key: String, v: Boolean) = apply { e.putBoolean(key, v) }
            override fun apply() = e.apply()
        }
    }
}

/** Each clip written once as a small WAV in the cache, and played through SoundPool. */
class PoolSound(context: Context) : SoundOut {
    private val dir = context.cacheDir
    private val assets = context.assets
    /** The voice channels (0 the squad radio, then voices in the world): a MediaPlayer each, made as needed. */
    private val voices = HashMap<Int, MediaPlayer>()
    private val pool = SoundPool.Builder()
        .setMaxStreams(16)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    override fun load(name: String, pcm: () -> ShortArray): Int {
        val f = File(dir, "$name.wav")
        if (!f.exists()) f.writeBytes(wavBytes(pcm()))
        return pool.load(f.path, 1)
    }

    override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {
        pool.play(handle, left, right, priority, 0, rate)
    }

    // (A finished clip is let go of on the main thread, so the channels are only touched while holding them.)
    override fun playClip(path: String, left: Float, right: Float, channel: Int): Boolean = synchronized(voices) { try {
        voices.remove(channel)?.release()
        val mp = MediaPlayer()
        mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        // Clips in assets aren't compressed in the app (m4a is stored as is), so they open as a file.
        assets.openFd(path).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        mp.setVolume(left, right)
        mp.setOnCompletionListener { done -> synchronized(voices) { if (voices[channel] === done) voices.remove(channel); done.release() } }
        mp.prepare()
        mp.start()
        voices[channel] = mp
        true
    } catch (_: Exception) { false } }

    override fun background(work: () -> Unit) { Thread(work).start() }

    override fun release() {
        synchronized(voices) { for (mp in voices.values) mp.release(); voices.clear() }
        pool.release()
    }
}
