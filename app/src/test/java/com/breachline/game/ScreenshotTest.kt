package com.breachline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import com.siegeline.gfx.AndroidBitmap
import com.siegeline.gfx.AndroidCanvas
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Campaign
import com.breachline.game.core.TestLevels
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.Input
import com.breachline.game.core.Loadout
import com.breachline.game.core.Tactical
import com.breachline.game.core.World
import com.breachline.game.core.dist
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
 * Renders real frames with Skia and saves them as PNGs, so the look can be checked without a phone.
 * Only runs when SCREENSHOTS=1 is set.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w851dp-h392dp-land-xxhdpi")
class ScreenshotTest {
    // A phone held sideways.
    private val w = 2340
    private val h = 1080
    private val density = 2.75f
    private val dir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }

    private fun save(bmp: Bitmap, name: String) =
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun shot(world: World, name: String, controls: Controls, aiming: Boolean) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(Canvas(bmp))
        val r = Renderer(density)
        val view = com.siegeline.gfx.RectF(0f, 0f, w.toFloat(), h.toFloat())
        // Let the camera settle.
        repeat(60) { r.draw(c, world, view, 1f / 60f, aiming) }
        controls.draw(c, world, 1f / 60f)
        save(bmp, name)
    }

    private fun run(world: World, input: Input, seconds: Float) {
        var t = 0f
        while (t < seconds) { world.update(1f / 60f, input); t += 1f / 60f }
    }

    private fun screen(view: GameView, name: String) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        save(bmp, name)
    }

    @Test
    fun menus() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val gv = GameView(ctx)
        gv.settings.tips = false
        gv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        gv.layout(0, 0, w, h)
        gv.step(0.5f)
        screen(gv, "00_title")
        gv.openBriefing(now = true)
        gv.step(0.8f)
        screen(gv, "00_briefing_dust_gate")
        gv.settings.level = 2
        gv.openBriefing(now = true)
        gv.step(0.8f)
        screen(gv, "00_briefing_night_tide")
        gv.settings.level = 4
        gv.openBriefing(now = true)
        gv.step(0.8f)
        screen(gv, "00_briefing_deep_well")
        gv.settings.level = 1
        gv.settings.level = 2
        gv.startMission() // leaves a checkpoint behind, so CONTINUE lights up
        gv.showMenu(Menu.Page.MAIN)
        screen(gv, "00_title_continue")
        for (pg in listOf(Menu.Page.MISSIONS, Menu.Page.RECORD, Menu.Page.MANUAL, Menu.Page.OPTIONS)) {
            gv.showMenu(pg)
            screen(gv, "00_menu_" + pg.name.lowercase())
        }
        // The end screen, with every stats row filled in.
        gv.startMission()
        gv.world!!.let { w -> w.stats.kills = 7; w.stats.captured = 2; w.stats.revives = 1; w.player.hp = -1f; w.applyDamage(w.player, 999f, null, 0f, 0f) }
        gv.step(3f)
        repeat(3) { gv.step(0.6f) }
        screen(gv, "00_end_screen")
        gv.startMission()
        gv.world!!.let { w ->
            listOf(com.breachline.game.core.Merit.INTEL, com.breachline.game.core.Merit.EXFIL, com.breachline.game.core.Merit.RADIO,
                com.breachline.game.core.Merit.SQUAD_HOME, com.breachline.game.core.Merit.SQUAD_HOME, com.breachline.game.core.Merit.REVIVE,
                com.breachline.game.core.Merit.CAPTURE, com.breachline.game.core.Merit.TAKEDOWN, com.breachline.game.core.Merit.TAKEDOWN,
                com.breachline.game.core.Merit.KILL, com.breachline.game.core.Merit.HEADSHOT, com.breachline.game.core.Merit.SQUAD_KIA,
                com.breachline.game.core.Merit.MARKED_KILL, com.breachline.game.core.Merit.ORDER, com.breachline.game.core.Merit.ORDER).forEach { w.award(it) }
            w.phase = com.breachline.game.core.Phase.WON
        }
        gv.step(3f)
        repeat(3) { gv.step(0.6f) }
        screen(gv, "00_end_won")
        gv.settings.level = Campaign.ASH_TRAIL.number
        gv.showMenu(Menu.Page.SIDE)
        screen(gv, "00_menu_side_missions")
        gv.openBriefing(now = true)
        gv.step(0.8f)
        screen(gv, "00_briefing_ash_trail")
        gv.settings.level = Campaign.RIPTIDE.number
        gv.openBriefing(now = true)
        gv.step(0.8f)
        screen(gv, "00_briefing_riptide")
        gv.settings.level = 1
        gv.showMenu(Menu.Page.MISSIONS)
        screen(gv, "00_menu_missions_dust_gate")
        gv.openLoadout()
        screen(gv, "01_loadout")
        gv.showWeapon(Arsenal.VALKYRIE_762, false)
        screen(gv, "01_loadout_rifles")
        gv.showWeapon(Arsenal.MAMBA_45, false)
        screen(gv, "01_loadout_secondary")
        gv.showWeapon(Arsenal.LANCE_50, false)
        screen(gv, "01_loadout_sniper")
        gv.settings.builds = Build(Arsenal.WRAITH_DMR, listOf(com.breachline.game.core.Attachment.BIPOD)).encode()
        gv.showWeapon(Arsenal.WRAITH_DMR, true)
        screen(gv, "01_customize_bipod")
        // Fit a full set of parts with pictures and look at the customize page.
        val lo = com.breachline.game.core.Loadout.decode(gv.settings.loadout)
        gv.settings.builds = Build(Arsenal.ORCA_556, listOf(com.breachline.game.core.Attachment.RED_DOT,
            com.breachline.game.core.Attachment.COMPENSATOR, com.breachline.game.core.Attachment.VERTICAL_GRIP)).encode()
        gv.settings.loadout = lo.encode()
        gv.showWeapon(Arsenal.ORCA_556, true)
        screen(gv, "01_customize_orca")
    }

    /** Every level's whole map, painted as in the game, with who and what is where marked on it. */
    @Test
    fun levelMaps() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        for (lv in Campaign.levels + Campaign.sideMissions) {
            val w = World(lv, seed = 1)
            val m = w.map
            val px = 12f
            val n = MapArt.CHUNK
            val bmp = Bitmap.createBitmap((m.w * px).toInt(), (m.h * px).toInt() + 150, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xFF15181C.toInt())
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
            for (cy in 0 until (m.h + n - 1) / n) for (cx in 0 until (m.w + n - 1) / n) {
                val chunk = MapArt.chunk(m, cx, cy, null)
                c.drawBitmap((chunk as AndroidBitmap).b, null, RectF(cx * n * px, cy * n * px, (cx + 1) * n * px, (cy + 1) * n * px), paint)
                chunk.recycle()
            }
            fun dot(x: Float, y: Float, color: Int, r: Float = 5f) {
                paint.color = 0xFF000000.toInt(); c.drawCircle(x * px, y * px, r + 1.5f, paint)
                paint.color = color; c.drawCircle(x * px, y * px, r, paint)
            }
            fun label(text: String, x: Float, y: Float, color: Int = 0xFFFFFFFF.toInt(), size: Float = 15f) {
                paint.textSize = size
                paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
                paint.textAlign = android.graphics.Paint.Align.CENTER
                paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 4f; paint.color = 0xDD000000.toInt()
                c.drawText(text, x * px, y * px, paint)
                paint.style = android.graphics.Paint.Style.FILL; paint.color = color
                c.drawText(text, x * px, y * px, paint)
            }
            for (i in m.wires) dot(i % m.w + 0.5f, i / m.w + 0.5f, 0xFFFFE34A.toInt(), 3f)
            for (b in w.power.boxes) dot(b.x, b.y, 0xFF5CFF6A.toInt(), 4f)
            for (a in w.actors) {
                val col = when (a.role) {
                    com.breachline.game.core.Role.PLAYER -> 0xFF3D8BFF.toInt()
                    com.breachline.game.core.Role.TEAMMATE -> 0xFF8CC8FF.toInt()
                    com.breachline.game.core.Role.HEAVY -> 0xFF8B0000.toInt()
                    com.breachline.game.core.Role.SNIPER -> 0xFFFF2BAA.toInt()
                    com.breachline.game.core.Role.DOG, com.breachline.game.core.Role.HANDLER -> 0xFFFF9A2A.toInt()
                    com.breachline.game.core.Role.SHOTGUNNER -> 0xFFFF6A3A.toInt()
                    else -> 0xFFE5483B.toInt()
                }
                dot(a.x, a.y, col, if (a.role == com.breachline.game.core.Role.PLAYER) 7f else 5f)
            }
            if (m.hasIntel) {
                dot(m.intelX, m.intelY, 0xFFE040FB.toInt(), 7f)
                label("INTEL", m.intelX, m.intelY - 1.2f, 0xFFE040FB.toInt())
            }
            if (m.radioX >= 0f) { dot(m.radioX, m.radioY, 0xFF40E0FF.toInt(), 6f); label("RADIO", m.radioX, m.radioY - 1.2f, 0xFF40E0FF.toInt()) }
            label("EXTRACT", m.extractX, m.extractY + 0.4f, 0xFFFFD84A.toInt(), 17f)
            label("START", m.playerX, m.playerY + 2.4f, 0xFF8CC8FF.toInt(), 17f)
            for ((x, y, name) in lv.checkpoints) label("◆ $name", x + 0.5f, y + 0.5f, 0xFFB8F0B8.toInt(), 13f)
            if (lv == Campaign.DUST_GATE) {
                label("HQ", 79f, 21f, 0xFFFFFFFF.toInt(), 18f); label("BARRACKS", 47f, 17.4f); label("COMMS", 43f, 38.4f)
                label("MESS", 47f, 49.4f); label("WAREHOUSE", 110f, 47.4f); label("MOTOR POOL", 110f, 28.5f); label("GARAGE", 114f, 14.4f)
                label("PARADE GROUND", 78f, 58f, 0xFFFFE9B0.toInt(), 17f); label("GATE TOWER", 67.5f, 91.4f); label("TOWN", 104f, 99.6f, 0xFFFFE9B0.toInt(), 18f)
                label("WADI", 15f, 50f, 0xFFFFE9B0.toInt(), 18f); label("PUMP HOUSE", 23f, 71.4f); label("STORM DRAIN", 28f, 80.6f, 0xFFFFE34A.toInt())
                label("HIDDEN GAP", 30f, 45f, 0xFFB8F0B8.toInt()); label("FUEL DEPOT", 95f, 75.4f); label("TENTS", 52f, 66.4f)
                label("BREACH", 111.5f, 13f, 0xFFFFB08A.toInt(), 13f); label("BREACH", 126.5f, 80f, 0xFFFFB08A.toInt(), 13f)
                label("BREACH", 37f, 25.5f, 0xFFFFB08A.toInt(), 13f); label("BREACH", 94.5f, 28f, 0xFFFFB08A.toInt(), 13f)
                label("MORTAR PIT", 121f, 2.6f); label("CHECKPOINT", 61.5f, 104.5f)
            }
            if (lv == Campaign.WHITEOUT) {
                label("RELAY", 22f, 16.5f); label("FROZEN LAKE", 30f, 40.5f, 0xFFFFE9B0.toInt(), 17f); label("CHECKPOINT", 53f, 90.5f)
                label("AVALANCHE SHELF", 70f, 64.5f, 0xFFFF6A5A.toInt()); label("BRIDGE", 104f, 77f, 0xFFFFE9B0.toInt(), 16f)
                label("CAMP", 77f, 90f); label("GORGE", 104f, 40f, 0xFFFFE9B0.toInt(), 17f)
                label("CONVOY IN ▶", 8f, 97.5f, 0xFFFFB08A.toInt(), 16f); label("CONVOY OUT ▶", 136f, 27.5f, 0xFFFFB08A.toInt(), 16f)
                for ((x, y) in m.mineSites) { dot(x, y, 0xFFE8C547.toInt(), 5f); label("MINE", x, y - 1f, 0xFFE8C547.toInt(), 12f) }
                for ((x, y) in Campaign.WHITEOUT.convoyPath.zipWithNext()) {
                    paint.color = 0x88FFB08A.toInt(); paint.strokeWidth = 4f
                    c.drawLine((x.first + 0.5f) * px, (x.second + 0.5f) * px, (y.first + 0.5f) * px, (y.second + 0.5f) * px, paint)
                }
            }
            if (lv == Campaign.NIGHT_TIDE) {
                label("FREIGHTER", 60f, 2.2f, 0xFFFFE9B0.toInt(), 18f); label("BRIDGE", 93.5f, 2.2f); label("THE QUAY", 20f, 18f, 0xFFFFE9B0.toInt(), 17f)
                label("CONTAINER YARD", 36f, 47f, 0xFFFFE9B0.toInt(), 18f); label("CRANE YARD", 88f, 21.5f, 0xFFFFE9B0.toInt(), 17f)
                label("WAREHOUSE", 30f, 77f, 0xFFFFFFFF.toInt(), 17f); label("OFFICE", 47f, 89.5f); label("HARBOUR OFFICE", 116f, 45f)
                label("FUEL TANKS", 116f, 76.5f); label("SUBSTATION", 59f, 95.4f); label("GATE", 72.5f, 106.5f)
                label("FENCE CUT", 11f, 103.5f, 0xFFB8F0B8.toInt()); label("JETTY", 141f, 54.5f, 0xFFFFD84A.toInt(), 17f)
                label("BREACH", 54f, 86f, 0xFFFFB08A.toInt(), 13f)
                w.ops.hostage?.let { dot(it.x, it.y, 0xFF40E0FF.toInt(), 7f); label("HOSTAGE", it.x, it.y - 1.2f, 0xFF40E0FF.toInt()) }
                w.ops.hvt?.let { dot(it.x, it.y, 0xFFFFD84A.toInt(), 7f); label("BROKER", it.x, it.y - 1.2f, 0xFFFFD84A.toInt()) }
                for (ch in w.ops.charges) { dot(ch.x, ch.y, 0xFFFF3A2A.toInt(), 6f) }
                label("CHARGES", 86f, 31f, 0xFFFF6A5A.toInt())
                for (s in w.lights.searchlights) { dot(s.x, s.y, 0xFFFFFFFF.toInt(), 6f); label("SEARCHLIGHT", s.x, s.y - 1.2f) }
                for (l in w.lights.lamps) dot(l.x, l.y, 0xFFFFE6A8.toInt(), 2.5f)
            }
            // The key.
            val ky = m.h * px + 30f
            var kx = 20f
            paint.textAlign = android.graphics.Paint.Align.LEFT
            paint.textSize = 18f
            for ((col, text) in listOf(0xFF3D8BFF.toInt() to "You", 0xFF8CC8FF.toInt() to "Squad", 0xFFE5483B.toInt() to "Rifleman",
                0xFFFF6A3A.toInt() to "Shotgunner", 0xFF8B0000.toInt() to "Heavy", 0xFFFF2BAA.toInt() to "Sniper",
                0xFFFF9A2A.toInt() to "Handler / dog", 0xFF5CFF6A.toInt() to "Fuse box", 0xFFFFE34A.toInt() to "Live cable")) {
                paint.color = col; c.drawCircle(kx + 7f, ky - 6f, 7f, paint)
                paint.color = 0xFFFFFFFF.toInt(); c.drawText(text, kx + 20f, ky, paint)
                kx += 30f + paint.measureText(text)
                if (kx > bmp.width - 180f) { kx = 20f }
            }
            paint.color = 0xFFB0B0B0.toInt(); paint.textSize = 16f
            c.drawText("OP ${lv.operation} · ${m.w} × ${m.h} m · ${w.actors.count { it.team != w.playerTeam }} hostiles · ◆ checkpoints", 20f, ky + 50f, paint)
            save(bmp, "map_" + lv.operation.lowercase().replace(' ', '_'))
        }
    }

    @Test
    fun deepWell() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val controls = Controls(density).apply { layout(w, h) }
        fun at(x: Float, y: Float, facing: Float, name: String) {
            val dw = World(Campaign.DEEP_WELL, seed = 3)
            dw.player.x = x; dw.player.y = y; dw.player.facing = facing
            dw.squadmates().forEachIndexed { i, m -> m.x = x - 1.2f + i * 1.2f; m.y = y + 1.5f; m.facing = facing }
            run(dw, Input(), 0.6f)
            shot(dw, name, controls, false)
        }
        at(9.5f, 46.5f, -0.6f, "50_deep_well_start")
        at(122.5f, 24.5f, -1.57f, "51_deep_well_checkpoint")
        at(21.5f, 90.5f, 0f, "52_deep_well_level1")
        at(150.5f, 106.5f, 0f, "53_deep_well_power_plant")
        at(100.5f, 150.5f, 0f, "54_deep_well_hangar")
        at(126.5f, 84.5f, 0f, "55_deep_well_lift")
        at(152.5f, 88.5f, -1.57f, "56_deep_well_lab")
        at(205.5f, 86.5f, -1.57f, "57_deep_well_director_office")
        // A lockdown: the blast door down across the Level 1 corridor.
        World(Campaign.DEEP_WELL, seed = 3).let { dw ->
            dw.actors.filter { it.team != dw.playerTeam }.forEach { it.brain = null }
            dw.raiseAlarm(dw.actors.first { it.team != dw.playerTeam })
            dw.player.x = 60.5f; dw.player.y = 97.5f; dw.player.facing = 3.14f
            dw.squadmates().forEachIndexed { i, m -> m.x = 62.5f + i; m.y = 98.3f }
            run(dw, Input(), 0.6f)
            shot(dw, "58_deep_well_lockdown", controls, false)
            // In the duct round it.
            dw.player.x = 40.5f; dw.player.y = 121.5f; dw.player.facing = 0f
            dw.squadmates().forEachIndexed { i, m -> m.x = 38.5f - i; m.y = 121.5f }
            run(dw, Input().apply { crouch = true }, 0.6f)
            shot(dw, "59_deep_well_duct", controls, false)
        }
        // A camera sweeping the Level 1 corridor; you in a guard's uniform, near the body you took it from.
        World(Campaign.DEEP_WELL, seed = 3).let { dw ->
            dw.actors.filter { it.team != dw.playerTeam }.forEach { it.brain = null }
            val g = dw.actors.first { it.team != dw.playerTeam && it.role == com.breachline.game.core.Role.RIFLEMAN && dw.floors.name(it.x, it.y) == "LEVEL 1 · SECURITY" }
            dw.applyDamage(g, 999f, dw.player, 1f, 0f)
            g.x = 22.5f; g.y = 98f
            dw.player.x = 21.5f; dw.player.y = 97.5f; dw.player.facing = 0f
            dw.player.disguise = g.look
            dw.squadmates().forEachIndexed { i, m -> m.x = 14.5f + i; m.y = 98f }
            run(dw, Input(), 0.6f)
            shot(dw, "60_deep_well_camera_disguise", controls, false)
        }
        // The hangar: the warhead being armed, half the code known, a panel open; then the gas after.
        World(Campaign.DEEP_WELL, seed = 3).let { dw ->
            dw.actors.filter { it.team != dw.playerTeam }.forEach { it.brain = null }
            dw.facility.cards.addAll(com.breachline.game.core.Card.values())
            dw.player.x = 78.5f; dw.player.y = 82.5f
            run(dw, Input(), 0.2f)
            dw.player.x = dw.silo.wx - 3f; dw.player.y = dw.silo.wy
            dw.squadmates().forEachIndexed { i, m -> m.x = dw.silo.wx - 4f; m.y = dw.silo.wy - 1f + i }
            run(dw, Input(), 0.3f)
            val (px, py) = dw.silo.panels[dw.silo.order[0]]
            dw.player.x = px; dw.player.y = py
            run(dw, Input(), com.breachline.game.core.Silo.PANEL_TIME + 0.2f)
            dw.player.x = dw.silo.panels[dw.silo.order[1]].first; dw.player.y = dw.silo.panels[dw.silo.order[1]].second
            run(dw, Input(), 1.5f)
            shot(dw, "61_deep_well_warhead", controls, false)
            for (i in dw.silo.order.drop(1)) {
                val (x, y) = dw.silo.panels[i]
                dw.player.x = x; dw.player.y = y
                run(dw, Input(), com.breachline.game.core.Silo.PANEL_TIME + 0.2f)
            }
            dw.player.x = dw.silo.wx + 20f; dw.player.y = dw.silo.wy + 6f; dw.player.hp = dw.player.maxHp
            run(dw, Input(), 9f)
            shot(dw, "62_deep_well_gas", controls, false)
        }
    }

    @Test
    fun aiming() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val controls = Controls(density).apply { layout(w, h) }
        val yard = listOf(
            "##############################",
            "#............................#",
            "#............................#",
            "#..............E.............#",
            "#............................#",
            "#............................#",
            "#............................#",
            "#............................#",
            "#..............P.............#",
            "#............................#",
            "##############################",
        )
        fun scene() = World(com.breachline.game.core.Level(number = 95, operation = "TEST", location = "", briefing = emptyList(),
            theme = com.breachline.game.core.Theme.DESERT, rows = yard, intelGoal = "", extractGoal = "", intro = "", intelDone = "",
            titleView = 1f to 1f), seed = 3).also { w ->
            w.squadmates().forEach { it.alive = false }
            w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null; it.facing = 0f }
        }
        val up = Input().apply { aimX = 0.08f; aimY = -0.6f; aimLen = 0.6f }
        // Just raised: the cone's wide.
        val raw = scene()
        run(raw, up, 0.05f)
        shot(raw, "40_aim_cone_loose", controls, true)
        // Held still for a moment, on him: tight, and lit up.
        val steady = scene()
        run(steady, up, 1f)
        shot(steady, "41_aim_cone_steady_on_target", controls, true)
        // Hits, a headshot and a kill, marked where they landed.
        val marks = scene()
        val g = marks.actors.first { it.team != marks.playerTeam }
        marks.hitMarks.add(World.HitMark(g.x - 1.5f, g.y + 0.5f, com.breachline.game.core.HitKind.HIT, marks.time))
        marks.hitMarks.add(World.HitMark(g.x + 1.5f, g.y + 0.5f, com.breachline.game.core.HitKind.HEAD, marks.time))
        marks.hitMarks.add(World.HitMark(g.x, g.y, com.breachline.game.core.HitKind.KILL, marks.time))
        val r = Renderer(density)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(Canvas(bmp))
        val view = com.siegeline.gfx.RectF(0f, 0f, w.toFloat(), h.toFloat())
        repeat(60) { r.draw(c, marks, view, 1f / 60f, false) }
        save(bmp, "42_hit_marks")
    }

    @Test
    fun frames() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        val controls = Controls(density).apply { layout(w, h) }

        // Level 1: the desert compound, from the road.
        val start = World(Campaign.DUST_GATE, seed = 3)
        shot(start, "02_dust_gate_start", controls, false)

        // Night Tide: the fence cut at night, in the rain.
        val nt = World(Campaign.NIGHT_TIDE, seed = 3)
        shot(nt, "28_night_tide_start", controls, false)
        nt.setLight(false, quiet = true)
        shot(nt, "28_night_tide_lights_off", controls, false)
        // The crane yard, a searchlight sweeping it, guards with their flashlights.
        val crane = World(Campaign.NIGHT_TIDE, seed = 3)
        crane.player.x = 70.5f; crane.player.y = 40.5f; crane.player.facing = 0f
        crane.squadmates().forEachIndexed { i, m -> m.x = 68.5f; m.y = 39.5f + i; m.facing = 0f }
        run(crane, Input().apply { crouch = true }, 1.5f)
        shot(crane, "29_night_crane_yard", controls, false)
        // The warehouse office: cutting the hostage loose.
        val hos = World(Campaign.NIGHT_TIDE, seed = 3)
        hos.actors.filter { it.team != hos.playerTeam }.forEach { it.alive = false }
        hos.ops.hostage!!.let { h -> hos.player.x = h.x - 0.7f; hos.player.y = h.y; hos.player.facing = 0f }
        run(hos, Input(), 1f)
        shot(hos, "30_night_hostage", controls, false)
        // Charges set, everyone clear: DETONATE.
        val det = World(Campaign.NIGHT_TIDE, seed = 3)
        det.actors.filter { it.team != det.playerTeam }.forEach { it.alive = false }
        for (ch in det.ops.charges) ch.planted = true
        det.player.x = 86.5f; det.player.y = 52.5f; det.player.facing = -1.57f
        det.squadmates().forEachIndexed { i, m -> m.x = 85.5f + i; m.y = 54.5f }
        run(det, Input(), 0.5f)
        shot(det, "31_night_detonate", controls, false)
        det.update(1f / 60f, Input().apply { detonate = true })
        run(det, Input(), 0.4f)
        shot(det, "32_night_shipment_blown", controls, false)
        // Out by boat from the jetty.
        val bt = World(Campaign.NIGHT_TIDE, seed = 3)
        bt.actors.filter { it.team != bt.playerTeam }.forEach { it.alive = false }
        bt.ops.hostage!!.let { h -> h.captive = false; h.crouching = false; h.brain = com.breachline.game.core.EscortBrain() }
        for (ch in bt.ops.charges) ch.planted = true
        bt.player.x = 67.5f; bt.player.y = 60.5f
        bt.update(1f / 60f, Input().apply { detonate = true })
        bt.player.x = bt.map.extractX - 1f; bt.player.y = bt.map.extractY; bt.player.facing = 0f
        bt.ops.hostage!!.let { it.x = bt.player.x - 1.5f; it.y = bt.player.y }
        bt.squadmates().forEachIndexed { i, m -> m.x = bt.player.x - 2.5f - i * 0.7f; m.y = bt.player.y + 1f }
        run(bt, Input(), 6f)
        shot(bt, "33_night_boat", controls, false)

        // Whiteout: the trees above the pass, the convoy coming along the road, an ambush, the whiteout.
        val wo = World(Campaign.WHITEOUT, seed = 3)
        shot(wo, "37_whiteout_start", controls, false)
        val road = World(Campaign.WHITEOUT, seed = 3)
        road.actors.filter { it.team != road.playerTeam && !it.boarded }.forEach { it.alive = false }
        road.player.x = 60.5f; road.player.y = 75.5f; road.player.facing = 1.57f
        road.squadmates().forEachIndexed { i, m -> m.x = 58.5f + i; m.y = 73.5f }
        while (!road.convoy.started) road.update(0.1f, Input())
        run(road, Input(), 9f)
        shot(road, "38_whiteout_convoy", controls, false)
        val amb = World(Campaign.WHITEOUT, seed = 3)
        amb.actors.filter { it.team != amb.playerTeam && !it.boarded }.forEach { it.alive = false }
        amb.convoy.mines[1].planted = true
        amb.player.x = 80.5f; amb.player.y = 73.5f; amb.player.facing = 1.57f
        amb.squadmates().forEachIndexed { i, m -> m.x = 78.5f + i; m.y = 72.5f }
        while (!amb.convoy.started) amb.update(0.1f, Input())
        while (!amb.convoy.dismounted && amb.time < 400f) amb.update(1f / 30f, Input())
        run(amb, Input(), 0.5f)
        shot(amb, "39_whiteout_ambush", controls, false)
        val wh = World(Campaign.WHITEOUT, seed = 3)
        wh.player.x = 30.5f; wh.player.y = 66.5f
        wh.time = World.BLIZZARD_PERIOD - World.BLIZZARD_LENGTH / 2f
        shot(wh, "40_whiteout_blizzard", controls, false)

        // Side missions.
        val ash = World(Campaign.ASH_TRAIL, seed = 3)
        ash.player.x = 49.5f; ash.player.y = 58.5f; ash.player.facing = -1.57f
        ash.squadmates().forEachIndexed { i, m -> m.x = 47.5f + i; m.y = 60.5f }
        run(ash, Input().apply { crouch = true }, 1f)
        shot(ash, "34_ash_trail_gate", controls, false)
        val rip = World(Campaign.RIPTIDE, seed = 3)
        shot(rip, "35_riptide_stern", controls, false)
        val deck = World(Campaign.RIPTIDE, seed = 3)
        deck.player.x = 60.5f; deck.player.y = 28.5f; deck.player.facing = 0f
        deck.squadmates().forEachIndexed { i, m -> m.x = 58.5f; m.y = 27.5f + i }
        run(deck, Input().apply { crouch = true }, 1f)
        shot(deck, "36_riptide_cargo_deck", controls, false)

        // Roofs: from outside the HQ you see its roof; step in and it comes off.
        val roofs = World(Campaign.DUST_GATE, seed = 3)
        roofs.actors.filter { it.team != roofs.playerTeam }.forEach { it.alive = false }
        roofs.player.x = 79.5f; roofs.player.y = 47.5f; roofs.player.facing = -1.57f
        shot(roofs, "26_roofs_outside", controls, false)
        roofs.player.x = 79.5f; roofs.player.y = 30.5f
        shot(roofs, "27_roofs_inside", controls, false)

        // The motor pool: shoot the fuel drums.
        val pool = World(Campaign.DUST_GATE, seed = 3)
        pool.actors.filter { it !== pool.player }.forEach { it.alive = false }
        pool.player.x = 113.5f; pool.player.y = 34.5f
        pool.player.facing = 0f
        shot(pool, "03_motor_pool", controls, false)
        val p = pool.player
        var t = 0f
        while (t < 3f) {
            val target = pool.chem.props.firstOrNull { it.alive && it.kind == com.breachline.game.core.PropKind.BARREL && it.x > 116f && it.y < 36f }
            if (target != null) {
                p.facing = kotlin.math.atan2(target.y - p.y, target.x - p.x)
                p.cooldown = 0f
                pool.tryFire(p)
            }
            pool.update(1f / 60f, Input())
            t += 1f / 60f
        }
        run(pool, Input(), 0.6f)
        shot(pool, "04_motor_pool_fire", controls, false)

        // An incendiary into the scrub and dry crates of the courtyard.
        val fire = World(Campaign.DUST_GATE, Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.FANG), Tactical.INCENDIARY, Tactical.SMOKE), seed = 5)
        fire.actors.filter { it !== fire.player }.forEach { it.alive = false }
        fire.player.x = 51.5f; fire.player.y = 37.5f
        fire.player.facing = -1.57f
        fire.throwGrenade(fire.player, GrenadeKind.FIRE, 4.5f, -2.3f)
        fire.throwGrenade(fire.player, GrenadeKind.SMOKE, 5f, -0.6f)
        run(fire, Input(), 5f)
        shot(fire, "05_courtyard_fire_smoke", controls, false)

        // Level 2: the embassy garden, glass and a gas bottle.
        val emb = World(TestLevels.GLASS_LEDGER, seed = 3)
        val input = Input()
        input.moveY = -0.7f
        run(emb, input, 4.2f)
        shot(emb, "06_embassy_garden", controls, false)
        input.moveY = 0f
        input.aimX = 0.6f; input.aimY = -0.8f; input.aimLen = 1f
        run(emb, input, 0.8f)
        shot(emb, "07_embassy_shooting", controls, true)

        // Bubbles: you spot someone, a guard hears something, another sees you, the squad talks.
        val bub = World(TestLevels.GLASS_LEDGER, seed = 3)
        val pl = bub.player
        pl.x = 12.5f; pl.y = 34.5f
        val guards = bub.actors.filter { it.team != bub.playerTeam }
        guards[0].x = 10.5f; guards[0].y = 30.5f
        guards[1].x = 15.5f; guards[1].y = 29.5f
        guards.forEach { it.brain = null }
        bub.time = 10f
        pl.emote(com.breachline.game.core.Emote.ALERT, 9.85f)
        guards[0].emote(com.breachline.game.core.Emote.QUESTION, 9.7f)
        guards[1].emote(com.breachline.game.core.Emote.ALERT, 9.9f)
        bub.squadmates().forEachIndexed { i, m ->
            m.x = 11f + i * 1.3f; m.y = 36.8f
            m.emote(listOf(com.breachline.game.core.Emote.TALK, com.breachline.game.core.Emote.GRENADE, com.breachline.game.core.Emote.OK)[i % 3], 9f)
        }
        shot(bub, "08_bubbles", controls, false)

        // Squad orders: the menu open, and an order just given.
        val sq = World(TestLevels.GLASS_LEDGER, seed = 3)
        sq.player.x = 12.5f; sq.player.y = 36.5f
        sq.squadmates().forEachIndexed { i, m -> m.x = 11.5f + i; m.y = 38.5f }
        sq.command(com.breachline.game.core.Order.SPREAD)
        run(sq, Input(), 1.2f)
        sq.command(com.breachline.game.core.Order.SILENT)
        run(sq, Input(), 0.2f)
        controls.squadOpen = true
        shot(sq, "09_squad_orders", controls, false)
        controls.squadOpen = false

        // Exfil at Dust Gate: the helicopter coming in, down with the door open, and leaving.
        val ex = World(Campaign.DUST_GATE, seed = 3)
        ex.actors.filter { it.team != ex.playerTeam }.forEach { it.alive = false }
        ex.intelTaken = true
        ex.player.x = ex.map.extractX; ex.player.y = ex.map.extractY + 2f
        ex.squadmates().forEachIndexed { i, m -> m.x = ex.map.extractX - 2f + i * 1.5f; m.y = ex.map.extractY + 3.5f }
        ex.player.x = ex.map.extractX; ex.player.y = ex.map.extractY
        fun until(cond: () -> Boolean) { var t = 0f; while (!cond() && t < 30f) { ex.update(1f / 60f, Input()); t += 1f / 60f } }
        until { ex.heli?.let { dist(it.x, it.y, it.lzX, it.lzY) < 9f } == true }
        shot(ex, "10_exfil_inbound", controls, false)
        until { ex.heli?.phase == com.breachline.game.core.HeliPhase.BOARDING }
        run(ex, Input(), 0.3f)
        shot(ex, "11_exfil_boarding", controls, false)
        until { ex.heli?.let { it.phase == com.breachline.game.core.HeliPhase.DEPART && it.timer > 2f } == true }
        shot(ex, "12_exfil_wheels_up", controls, false)

        // Breaching: a charge on an embassy office wall, and the room beyond just after it goes.
        val br = World(TestLevels.GLASS_LEDGER, Loadout(Build(Arsenal.VALKYRIE_762), Build(Arsenal.VIPER_9), Tactical.BREACH, Tactical.FLASH), seed = 3)
        br.actors.filter { it.team != br.playerTeam }.forEach { it.brain = null }
        br.player.x = 9.5f; br.player.y = 16.5f
        br.player.facing = 0f
        br.squadmates().forEachIndexed { i, m -> m.x = 7.3f; m.y = 13.2f + i * 1.1f }
        val bin = Input()
        bin.tac1 = true
        br.update(1f / 60f, bin)
        br.player.y = 17.6f
        run(br, Input(), 1.2f)
        shot(br, "13_breach_set", controls, false)
        run(br, Input(), 1.45f)
        shot(br, "14_breach_blown", controls, false)
        run(br, Input(), 2.5f)
        shot(br, "15_breach_through", controls, false)

        // Lights out in the Dust Gate HQ hall: dim rooms, a guard's flashlight, the box showing red.
        val dk = World(Campaign.DUST_GATE, seed = 3)
        dk.actors.filter { it.team != dk.playerTeam }.forEach { it.brain = null }
        dk.player.x = 70.5f; dk.player.y = 41.5f
        dk.player.facing = 0f
        dk.squadmates().forEachIndexed { i, m -> m.x = 69.5f; m.y = 42.5f - i * 0.9f }
        dk.power.boxes.minByOrNull { dist(it.x, it.y, 67.5f, 36.5f) }!!.let { dk.power.cut(it, dk.player, smashed = false) }
        dk.actors.filter { it.team != dk.playerTeam && dist(it.x, it.y, 79.5f, 40.5f) < 3f }.forEach { it.facing = 2.6f }
        run(dk, Input(), 0.4f)
        shot(dk, "16_lights_out", controls, false)

        // The new Dust Gate: the storm drain from the wadi, and the town against the east wall.
        val dg = World(Campaign.DUST_GATE, seed = 3)
        dg.actors.filter { it.team != dg.playerTeam }.forEach { it.brain = null }
        dg.player.x = 18.5f; dg.player.y = 78.5f
        dg.player.facing = 0f
        dg.squadmates().forEachIndexed { i, m -> m.x = 16.5f; m.y = 77f + i }
        run(dg, Input(), 0.3f)
        shot(dg, "20_storm_drain", controls, false)
        dg.player.x = 118.5f; dg.player.y = 99.5f
        dg.player.facing = -1.2f
        dg.squadmates().forEachIndexed { i, m -> m.x = 116.5f + i; m.y = 100.5f }
        run(dg, Input(), 0.3f)
        shot(dg, "21_town", controls, false)

        // Off-screen threats: one guard firing at you from the east, one getting suspicious to the
        // north-west; the camera pulls back while you're under fire.
        val th = World(Campaign.DUST_GATE, seed = 3)
        val gs2 = th.actors.filter { it.team != th.playerTeam }
        gs2.forEach { it.alive = false }
        th.player.x = 76.5f; th.player.y = 77.5f; th.player.facing = -1.57f
        th.squadmates().forEachIndexed { i, m -> m.x = 75.5f + i; m.y = 79f }
        val shooter = gs2[10]; shooter.alive = true; shooter.x = 92.5f; shooter.y = 79.5f
        shooter.brain = null; shooter.facing = kotlin.math.PI.toFloat()
        val watcher = gs2[11]; watcher.alive = true; watcher.x = 66.5f; watcher.y = 64.5f; watcher.brain = null
        repeat(40) {
            shooter.cooldown = 0f; shooter.muzzleFlash = 0.06f
            th.threats.clear()
            th.update(1f / 60f, Input())
            th.threats[shooter] = 2; th.threats[watcher] = 1
        }
        th.player.hp = 100f
        val bmpTh = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val cTh = AndroidCanvas(android.graphics.Canvas(bmpTh))
        val rTh = Renderer(density)
        val viewTh = com.siegeline.gfx.RectF(0f, 0f, w.toFloat(), h.toFloat())
        repeat(90) { shooter.muzzleFlash = 0.06f; th.threats[shooter] = 2; th.threats[watcher] = 1; rTh.draw(cTh, th, viewTh, 1f / 60f, false) }
        controls.draw(cTh, th, 1f / 60f)
        save(bmpTh, "22_threat_markers")

        // Sniping: the HALCYON opened all the way out, looking up the parade ground; the same spot at
        // the normal view for comparison.
        val sn = World(Campaign.DUST_GATE, Loadout(Build(Arsenal.HALCYON_338), Build(Arsenal.VIPER_9), Tactical.SMOKE, Tactical.FRAG), seed = 3)
        sn.actors.filter { it.team != sn.playerTeam }.forEach { it.brain = null }
        sn.player.x = 78.5f; sn.player.y = 90.5f; sn.player.facing = -1.57f
        sn.player.crouching = true
        sn.squadmates().forEachIndexed { i, m -> m.x = 77f + i; m.y = 92f }
        shot(sn, "23_view_normal", controls, false)
        repeat(2) { sn.update(1f / 60f, Input().apply { zoomStep = true; crouch = true }) }
        shot(sn, "24_view_sniper", controls, false)

        // Marking a guard for the squad, and a takedown on offer from behind another.
        val mk = World(Campaign.DUST_GATE, seed = 3)
        val hs = mk.actors.filter { it.team != mk.playerTeam }
        hs.forEach { it.brain = null }
        mk.player.x = 75.5f; mk.player.y = 72.5f
        val behind = hs[7]; behind.x = 75.5f; behind.y = 71.4f; behind.facing = -1.57f
        val far = hs[8]; far.x = 82.5f; far.y = 62.5f; far.facing = 0f
        mk.squadmates().forEachIndexed { i, m -> m.x = 73.5f + i; m.y = 75f }
        mk.player.facing = kotlin.math.atan2(far.y - mk.player.y, far.x - mk.player.x)
        mk.mark()
        mk.squadmates().forEach { it.brain = null }
        run(mk, Input(), 0.3f)
        shot(mk, "25_mark_and_takedown", controls, false)

        // A live cable in the embassy garden pond.
        val lv = World(TestLevels.GLASS_LEDGER, seed = 3)
        lv.actors.filter { it.team != lv.playerTeam }.forEach { it.brain = null }
        lv.player.x = 18.5f; lv.player.y = 34.5f
        lv.player.facing = -1.2f
        lv.squadmates().forEachIndexed { i, m -> m.x = 16.5f + i; m.y = 35.5f }
        run(lv, Input(), 0.6f)
        shot(lv, "17_live_water", controls, false)

        // A squadmate down and being dragged out, a guard with his hands up, another tied.
        val wd = World(TestLevels.GLASS_LEDGER, seed = 3)
        val gs = wd.actors.filter { it.team != wd.playerTeam }
        gs.forEach { it.brain = null }
        wd.player.x = 13.5f; wd.player.y = 29.5f
        wd.player.facing = 3.0f
        val mates = wd.squadmates()
        mates.forEachIndexed { i, m -> m.x = 11f + i * 2f; m.y = 30.2f }
        wd.applyDamage(mates[0], mates[0].hp + 10f, null, 0f, 0f)
        mates[0].x = 9.6f; mates[0].y = 28.6f
        mates[0].facing = 0.3f
        mates[0].bleedOut = 21f
        mates[1].x = 8.8f; mates[1].y = 28.4f
        mates[1].facing = 3.3f
        mates[1].dragging = mates[0]; mates[0].draggedBy = mates[1]
        mates[0].reviveProgress = 0.4f
        gs[0].x = 15.2f; gs[0].y = 28.0f
        wd.surrender(gs[0], wd.player)
        gs[1].x = 15.6f; gs[1].y = 26.4f
        wd.surrender(gs[1], wd.player)
        gs[1].restrained = true
        gs[0].legWound = true
        wd.time += 0.3f
        shot(wd, "18_down_and_surrender", controls, false)

        // The new hostiles in the embassy garden: the handler and his dog, a heavy, and the sniper's
        // laser through the lobby windows.
        val sp = World(TestLevels.GLASS_LEDGER, seed = 3)
        sp.player.x = 11.5f; sp.player.y = 37.5f
        sp.player.facing = -2.2f
        sp.squadmates().forEachIndexed { i, m -> m.x = 12.5f + i; m.y = 38.6f }
        sp.actors.filter { it.team != sp.playerTeam && it.role != com.breachline.game.core.Role.SNIPER }.forEach { it.brain = null }
        val heavy = sp.actors.first { it.role == com.breachline.game.core.Role.HEAVY }
        heavy.x = 13.6f; heavy.y = 33.5f; heavy.facing = 1.9f
        val handler = sp.actors.first { it.role == com.breachline.game.core.Role.HANDLER }
        handler.x = 7.5f; handler.y = 34.2f; handler.facing = 0.6f
        val dog = sp.actors.first { it.role == com.breachline.game.core.Role.DOG }
        dog.x = 8.4f; dog.y = 34.9f; dog.facing = 0.6f
        run(sp, Input(), 0.5f)
        shot(sp, "19_new_hostiles", controls, false)
    }
}
