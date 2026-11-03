package com.siegeline.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.ComposeUIViewController
import com.breachline.game.Game
import com.breachline.game.Platform
import com.breachline.game.Prefs
import com.breachline.game.SoundOut
import com.breachline.game.wavBytes
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.SkiaCanvas
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.AVFAudio.setActive
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSUserDefaults
import platform.Foundation.dataWithBytes
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIViewController
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.posix.memcpy

/** The app's one screen (called from Swift as MainKt.MainViewController()). */
fun MainViewController(): UIViewController = ComposeUIViewController { GameScreen() }

/** The whole game in one Compose canvas: a frame every display refresh, every touch passed on. */
@Composable
fun GameScreen() {
    val density = LocalDensity.current
    val game = remember { Game(IosPlatform(), density.density) }
    val touches = remember { Touches() }
    var tick by remember { mutableLongStateOf(0L) }
    val top = WindowInsets.safeDrawing.getTop(density)
    LaunchedEffect(Unit) {
        var last = 0L
        // CI's simulator check (SIEGELINE_DEMO set): the briefing, then the first mission, untouched.
        val demo = NSProcessInfo.processInfo.environment["SIEGELINE_DEMO"] != null
        var clock = 0f
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                if (demo) {
                    val was = clock
                    clock += dt
                    if (was < 6f && clock >= 6f) game.openBriefing()
                    if (was < 14f && clock >= 14f) game.startMission()
                }
                game.frame(dt)
                tick = now
            }
        }
    }
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val ev = awaitPointerEvent()
                for (e in touches.translate(ev)) game.onTouchEvent(e)
                ev.changes.forEach { it.consume() }
            }
        }
    }) {
        // Read every frame, so it's redrawn every frame.
        if (tick < 0) return@Canvas
        val w = size.width.toInt()
        val h = size.height.toInt()
        if (game.width != w || game.height != h) game.resize(w, h)
        if (game.topInset != top.toFloat()) game.topInset = top.toFloat()
        drawIntoCanvas { c -> game.draw(SkiaCanvas(c.nativeCanvas, w, h)) }
    }
}

/**
 * Compose's pointer events as the Android-style touch events the game's controls read: a down or up per
 * finger (the first down is ACTION_DOWN, later ones POINTER_DOWN), and a MOVE with every finger's place.
 */
class Touches {
    private val ids = HashMap<Long, Int>()
    /** The fingers down, in the order they came down: id → position. */
    private val down = LinkedHashMap<Int, Pair<Float, Float>>()
    private var next = 0

    private fun event(action: Int, index: Int): MotionEvent {
        val keys = down.keys.toIntArray()
        return MotionEvent(action, index, keys, FloatArray(keys.size) { down[keys[it]]!!.first }, FloatArray(keys.size) { down[keys[it]]!!.second })
    }

    fun translate(ev: PointerEvent): List<MotionEvent> {
        val out = ArrayList<MotionEvent>()
        var moved = false
        for (c in ev.changes) {
            val key = c.id.value
            val x = c.position.x
            val y = c.position.y
            when {
                c.pressed && !c.previousPressed -> {
                    val id = next++
                    ids[key] = id
                    down[id] = x to y
                    val index = down.keys.indexOf(id)
                    out.add(event(if (down.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, index))
                }
                !c.pressed && c.previousPressed -> {
                    val id = ids.remove(key) ?: continue
                    down[id] = x to y
                    val index = down.keys.indexOf(id)
                    out.add(event(if (down.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, index))
                    down.remove(id)
                }
                c.pressed -> {
                    val id = ids[key] ?: continue
                    if (down[id] != (x to y)) { down[id] = x to y; moved = true }
                }
            }
        }
        if (moved && down.isNotEmpty()) out.add(event(MotionEvent.ACTION_MOVE, 0))
        if (down.isEmpty()) next = 0
        return out
    }
}

/** The iPhone's storage, sound, bundled files and haptics. */
class IosPlatform : Platform {
    override val prefs: Prefs = DefaultsPrefs()
    override val sound: SoundOut = AvSound()
    private val haptics = UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)

    override fun asset(path: String): ByteArray? {
        val root = NSBundle.mainBundle.resourcePath ?: return null
        return NSFileManager.defaultManager.contentsAtPath("$root/assets/$path")?.toByteArray()
    }

    override fun haptic() = haptics.impactOccurred()
}

class DefaultsPrefs : Prefs {
    private val d = NSUserDefaults.standardUserDefaults
    private fun has(key: String) = d.objectForKey(key) != null
    override fun getString(key: String, def: String?) = d.stringForKey(key) ?: def
    override fun getInt(key: String, def: Int) = if (has(key)) d.integerForKey(key).toInt() else def
    override fun getFloat(key: String, def: Float) = if (has(key)) d.floatForKey(key) else def
    override fun getBoolean(key: String, def: Boolean) = if (has(key)) d.boolForKey(key) else def
    override fun edit(): Prefs.Editor = object : Prefs.Editor {
        override fun putString(key: String, v: String) = apply { d.setObject(v, key) }
        override fun putInt(key: String, v: Int) = apply { d.setInteger(v.toLong(), key) }
        override fun putFloat(key: String, v: Float) = apply { d.setFloat(v, key) }
        override fun putBoolean(key: String, v: Boolean) = apply { d.setBool(v, key) }
        override fun apply() {}
    }
}

/**
 * Each clip kept as WAV data, played through a few AVAudioPlayers apiece (so a clip can overlap
 * itself), with the volume, pan and speed the game asks for.
 */
class AvSound : SoundOut {
    private val clips = ArrayList<NSData>()
    private val players = HashMap<Int, ArrayList<AVAudioPlayer>>()

    init {
        val s = AVAudioSession.sharedInstance()
        s.setCategory(AVAudioSessionCategoryAmbient, null)
        s.setActive(true, null)
    }

    override fun load(name: String, pcm: () -> ShortArray): Int {
        val data = wavBytes(pcm()).toNSData()
        clips.add(data)
        return clips.size - 1
    }

    override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {
        val data = clips.getOrNull(handle) ?: return
        val pool = players.getOrPut(handle) { ArrayList() }
        val p = pool.firstOrNull { !it.playing } ?: if (pool.size < 4) {
            (AVAudioPlayer(data, null).apply { enableRate = true; prepareToPlay() }).also { pool.add(it) }
        } else pool.first().also { it.stop() }
        val vol = maxOf(left, right)
        p.volume = vol
        p.pan = if (left + right > 0f) (right - left) / (left + right) else 0f
        p.rate = rate
        p.currentTime = 0.0
        p.play()
    }

    override fun background(work: () -> Unit) {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { work() }
    }

    override fun release() {
        for (pool in players.values) for (p in pool) p.stop()
        players.clear()
    }
}

@OptIn(ExperimentalForeignApi::class)
fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val b = ByteArray(n)
    if (n > 0) b.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return b
}

@OptIn(ExperimentalForeignApi::class)
fun ByteArray.toNSData(): NSData = usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }
