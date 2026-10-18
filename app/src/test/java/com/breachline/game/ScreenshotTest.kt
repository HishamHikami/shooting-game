package com.breachline.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the HUD and controls over a 3D frame rendered by Render3DTest, to check the whole screen.
 * Only runs when SCREENSHOTS=1 is set (run Render3DTest first for the background).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class ScreenshotTest {
    @Test
    fun fullScreen() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots")
        val w = 2340
        val h = 1080
        val split = h
        val snap = HudSnapshot(
            screen = Screen.PLAYING, screenTime = 10f, won = false, time = 74f, intelTaken = false, hostilesLeft = 11,
            hp = 72f, timeSinceHit = 2f, damageAngle = -1.2f, damageTimer = 0.6f, hitMarker = 0.1f, whiteout = 0f,
            alive = true, deathTime = 0f, headshotMarker = 0.9f, headshots = 1, weaponName = "HORNET MX", mag = 24, reserve = 120, mode = "BURST",
            canSwitchMode = true, reloading = false, reloadProgress = 0f, frags = 2, flashes = 1, crouch = false, ads = false,
            crosshairGap = 26f, objectiveAngle = 0.4f, objectiveDist = 31f,
            squad = listOf(HudSquad("ROOK", 100, true), HudSquad("NOVA", 64, true), HudSquad("KNOX", 0, false)),
            toasts = listOf("NOVA: Contact! Enemy spotted!" to 2f),
            markers = listOf(HudMarker(900f, 380f, true, "", 9f), HudMarker(1700f, 520f, false, "ROOK", 3f)),
            indicators = listOf(
                HudIndicator(1.9f, HudIndicator.ENEMY, 0.9f), HudIndicator(-2.4f, HudIndicator.GRENADE, 1f),
                HudIndicator(0.6f, HudIndicator.DETECT, 0.45f), HudIndicator(-0.9f, HudIndicator.DETECT, 0.85f),
                HudIndicator(2.7f, HudIndicator.SPOTTED, 1f),
            ),
            kills = 3, squadKills = 2, accuracy = 41, alerts = 2, squadAlive = 2, squadTotal = 3,
            score = 1240, scorePopups = listOf("+100 KILL" to 1.2f, "+50 HEADSHOT" to 1.4f),
            damage = listOf(
                HudDamage(1010f, 330f, 64, com.breachline.game.core.HitZone.HEAD, true, 1f),
                HudDamage(1060f, 470f, 21, com.breachline.game.core.HitZone.TORSO, false, 0.8f),
                HudDamage(980f, 600f, 15, com.breachline.game.core.HitZone.LEG, false, 0.6f),
            ),
            stealth = com.breachline.game.core.Stealth.SUSPICIOUS, canTakedown = true,
            levelNumber = 1, operation = "DUST GATE", objective = "DOWNLOAD THE LEDGER · HQ",
            optional = "OPTIONAL: CUT THE RADIO · COMMS SHED · 23m", hasRadio = true,
            progressLabel = "DOWNLOADING", progress = 0.62f, nextOperation = "LEVEL 2 · GLASS LEDGER",
        )
        val ctx = RuntimeEnvironment.getApplication()
        val overlay = Overlay(ctx, SharedInput(), { snap }, {})
        overlay.animate = false
        overlay.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        overlay.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = File(dir, "4l1_03_courtyard.png").takeIf { it.exists() } ?: File(dir, "3d_02_courtyard.png")
        if (bg.exists()) BitmapFactory.decodeFile(bg.path)?.let { c.drawBitmap(it, null, Rect(0, 0, w, split), null) }
        overlay.draw(c)
        dir.mkdirs()
        FileOutputStream(File(dir, "full_hud.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Title (squad / solo) and results screens.
        for ((name, s2) in listOf(
            "title" to snap.copy(screen = Screen.TITLE, screenTime = 2f),
            "cover_hud" to snap.copy(inCover = true, thirdPerson = true, coverEdgeSide = 1, canTakedown = false,
                stealth = com.breachline.game.core.Stealth.HIDDEN, damage = emptyList(), scorePopups = emptyList(),
                hitMarker = 0f, headshotMarker = 0f, damageTimer = 0f, toasts = emptyList()),
            "mounted_hud" to snap.copy(ads = true, mounted = true, canTakedown = false, damage = emptyList(),
                hitMarker = 0f, headshotMarker = 0f, damageTimer = 0f, toasts = emptyList()),
            "results" to snap.copy(screen = Screen.END, screenTime = 3f, won = true, alerts = 0, takedowns = 4, unawareKills = 6, solo = true, radioCut = true),
        )) {
            var cur = s2
            val o = Overlay(ctx, SharedInput(), { cur }, {})
            o.animate = false
            o.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            o.layout(0, 0, w, h)
            val bgName = when (name) {
                "cover_hud" -> "3d_09_cover_van.png"
                "mounted_hud" -> "3d_10_lean_out.png"
                "title" -> "4l1_02_main_gate.png"
                else -> bg.name
            }
            File(dir, bgName).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.let { c.drawBitmap(it, null, Rect(0, 0, w, split), null) }
            o.draw(c)
            FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // The settings screen over the paused game.
        overlay.openSettings()
        c.drawColor(android.graphics.Color.BLACK)
        overlay.draw(c)
        FileOutputStream(File(dir, "settings.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // The loadout screen: primary (sniper with attachments), then a tactical slot.
        run {
            ctx.getSharedPreferences("settings", 0).edit().clear().commit()
            val st = Settings(ctx)
            st.loadout = com.breachline.game.core.Loadout(
                com.breachline.game.core.Build(com.breachline.game.core.Arsenal.KESTREL_AR, listOf(
                    com.breachline.game.core.Attachment.SCOPE_2X, com.breachline.game.core.Attachment.SUPPRESSOR,
                    com.breachline.game.core.Attachment.EXTENDED_MAG)),
                com.breachline.game.core.Build(com.breachline.game.core.Arsenal.FANG),
                com.breachline.game.core.Tactical.SMOKE, com.breachline.game.core.Tactical.DECOY,
            ).encode()
            st.save()
            val title = snap.copy(screen = Screen.TITLE, screenTime = 2f)
            val o = Overlay(ctx, SharedInput(), { title }, {}, st)
            o.animate = false
            o.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            o.layout(0, 0, w, h)
            bg.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.let { c.drawBitmap(it, null, Rect(0, 0, w, split), null) }
            o.draw(c)
            FileOutputStream(File(dir, "title_loadout.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            o.openLoadout()
            c.drawColor(android.graphics.Color.BLACK)
            o.draw(c)
            FileOutputStream(File(dir, "loadout_primary.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // The customize page for the equipped rifle, on its muzzle slot.
            val lp = o.javaClass.getDeclaredField("loadoutPanel").apply { isAccessible = true }.get(o)
            fun set(n: String, v: Any) = lp.javaClass.getDeclaredField(n).apply { isAccessible = true }.set(lp, v)
            set("page", Class.forName("com.breachline.game.LoadoutPanel\$Page").enumConstants[1])
            set("attachSlot", com.breachline.game.core.AttachSlot.MUZZLE)
            c.drawColor(android.graphics.Color.BLACK)
            o.draw(c)
            FileOutputStream(File(dir, "customize.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        }
        // Looking through the sniper scope.
        run {
            val sc = snap.copy(scoped = true, ads = true, damage = emptyList(), scorePopups = emptyList(), headshotMarker = 0f, hitMarker = 0f, toasts = emptyList())
            val o = Overlay(ctx, SharedInput(), { sc }, {})
            o.animate = false
            o.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            o.layout(0, 0, w, h)
            File(dir, "3d_04_lobby_ads.png").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.let { c.drawBitmap(it, null, Rect(0, 0, w, split), null) }
            o.draw(c)
            FileOutputStream(File(dir, "scope.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // Left-handed, extra fire button, green circle crosshair.
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val st = Settings(ctx).apply { leftHanded = true; extraFire = true; crosshairStyle = 2; crosshairColor = 1 }
        val lefty = Overlay(ctx, SharedInput(), { snap }, {}, st)
        lefty.animate = false
        lefty.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        lefty.layout(0, 0, w, h)
        bg.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.let { c.drawBitmap(it, null, Rect(0, 0, w, split), null) }
        lefty.draw(c)
        FileOutputStream(File(dir, "left_handed.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
