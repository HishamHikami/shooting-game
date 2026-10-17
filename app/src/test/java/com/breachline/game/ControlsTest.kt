package com.breachline.game

import android.os.Looper
import android.os.SystemClock
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import android.view.MotionEvent
import android.view.View
import com.breachline.game.core.Input
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Presses the real on-screen buttons with simulated touches. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class ControlsTest {
    private val w = 2340
    private val h = 1080
    private lateinit var settings: Settings
    private lateinit var shared: SharedInput
    private lateinit var overlay: Overlay

    private val snap = HudSnapshot(
        screen = Screen.PLAYING, screenTime = 5f, won = false, time = 5f, intelTaken = false, hostilesLeft = 5,
        hp = 100f, timeSinceHit = 9f, damageAngle = 0f, damageTimer = 0f, hitMarker = 0f, headshotMarker = 0f, headshots = 0,
        whiteout = 0f, alive = true, deathTime = 0f, weaponName = "HORNET MX", mag = 30, reserve = 150, mode = "AUTO",
        canSwitchMode = true, reloading = false, reloadProgress = 0f, frags = 2, flashes = 2, crouch = false, ads = false,
        crosshairGap = 10f, objectiveAngle = 0f, objectiveDist = 10f, squad = emptyList(), toasts = emptyList(),
        markers = emptyList(), indicators = emptyList(), kills = 0, squadKills = 0, accuracy = 0, alerts = 0,
        squadAlive = 3, squadTotal = 3,
    )

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        settings = Settings(ctx)
        shared = SharedInput()
        build()
    }

    private fun build() {
        overlay = Overlay(RuntimeEnvironment.getApplication(), shared, { snap }, {}, settings)
        overlay.animate = false
        overlay.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        overlay.layout(0, 0, w, h)
    }

    private fun state(): Input = Input().also { shared.takeInto(it) }

    private fun touch(action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, x, y, 0)
        overlay.onTouchEvent(e)
        e.recycle()
    }

    private fun tap(x: Float, y: Float) { touch(MotionEvent.ACTION_DOWN, x, y); touch(MotionEvent.ACTION_UP, x, y) }

    // Default (right-handed) button centres, as fractions of the screen.
    private val crouchAt = 0.955f * w to 0.87f * h
    private val aimAt = 0.955f * w to 0.42f * h
    private val fire2At = 0.1f * w to 0.38f * h

    private fun hold(x: Float, y: Float) {
        touch(MotionEvent.ACTION_DOWN, x, y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Overlay.HOLD_MS + 50))
        touch(MotionEvent.ACTION_UP, x, y)
    }

    @Test
    fun crouchTapCrouchesAndHoldGoesProne() {
        tap(crouchAt.first, crouchAt.second)
        state().let { assertTrue("tap crouches", it.crouch && !it.prone) }
        tap(crouchAt.first, crouchAt.second)
        state().let { assertTrue("tap again stands", !it.crouch && !it.prone) }
        hold(crouchAt.first, crouchAt.second)
        state().let { assertTrue("hold goes prone and stays prone", it.prone && !it.crouch) }
        tap(crouchAt.first, crouchAt.second)
        state().let { assertTrue("tap from prone comes up to a crouch", it.crouch && !it.prone) }
        hold(crouchAt.first, crouchAt.second)
        hold(crouchAt.first, crouchAt.second)
        state().let { assertTrue("hold again while prone gets up", !it.prone && !it.crouch) }
    }

    @Test
    fun holdToAimOnlyAimsWhileHeld() {
        settings.aimMode = Settings.AIM_HOLD
        touch(MotionEvent.ACTION_DOWN, aimAt.first, aimAt.second)
        assertTrue(state().ads)
        touch(MotionEvent.ACTION_UP, aimAt.first, aimAt.second)
        assertTrue(!state().ads)
        settings.aimMode = Settings.AIM_TOGGLE
        tap(aimAt.first, aimAt.second)
        assertTrue(state().ads)
    }

    @Test
    fun extraFireButtonFiresOnlyWhenEnabled() {
        touch(MotionEvent.ACTION_DOWN, fire2At.first, fire2At.second)
        assertTrue("disabled: no shot", !state().firePressed)
        touch(MotionEvent.ACTION_UP, fire2At.first, fire2At.second)
        settings.extraFire = true
        touch(MotionEvent.ACTION_DOWN, fire2At.first, fire2At.second)
        val s = state()
        assertTrue(s.firePressed && s.fireHeld)
    }

    @Test
    fun leftHandedMirrorsTheControls() {
        settings.leftHanded = true
        build()
        // AIM is now on the far left.
        tap((1f - 0.955f) * w, aimAt.second)
        assertTrue(state().ads)
    }

    @Test
    fun settingsAreSavedAndCustomLayoutIsUsed() {
        settings.lookSensitivity = 2.2f
        settings.crouchMode = Settings.CROUCH_HOLD
        settings.layout["CROUCH"] = 0.5f to 0.5f
        settings.save()
        val again = Settings(RuntimeEnvironment.getApplication())
        assertEquals(2.2f, again.lookSensitivity, 1e-4f)
        assertEquals(Settings.CROUCH_HOLD, again.crouchMode)
        settings = again
        build()
        touch(MotionEvent.ACTION_DOWN, 0.5f * w, 0.5f * h)
        assertTrue("crouch button moved to the centre", state().crouch)
    }
}
