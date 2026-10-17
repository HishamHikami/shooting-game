package com.breachline.game

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import com.breachline.game.core.Actor
import com.breachline.game.core.Decal
import com.breachline.game.core.DecalKind
import com.breachline.game.core.Door
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.PKind
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.Team
import com.breachline.game.core.Tile
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.World
import com.breachline.game.core.Block
import com.breachline.game.core.deg
import com.breachline.game.core.dist
import com.breachline.game.core.lerp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws one frame of the game view. Nothing in line of sight is dark; instead it gets blurrier
 * towards the sides and with distance (Android 12+):
 *  1. the world, heavily blurred, as the base (far away and behind you);
 *  2. the world lightly blurred, masked to a wide cone and mid distance;
 *  3. the world sharp, masked to the centre of view (about 60 degrees each side) and near distance;
 *  4. darkness only where walls block your line of sight.
 */
class Renderer(private val density: Float) {
    private var mapBmp: Bitmap? = null
    private var fogBmp: Bitmap? = null
    private var fogPixels: IntArray? = null
    private var fogVersion = -1
    private var boundWorld: World? = null

    var camX = 0f
    var camY = 0f
    private var shakeX = 0f
    private var shakeY = 0f
    var ppm = 1f
        private set
    private val shakeRnd = Random(5)

    private var heavyNode: Any? = null
    private var lightNode: Any? = null
    private var blurW = 0
    private var blurH = 0

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val visPath = Path()
    private val lightPath = Path()
    private val m = Matrix()
    private val mapRect = RectF()
    private val tmpRect = RectF()
    private val chevron = Path().apply {
        moveTo(0.1f, 0f); lineTo(-0.06f, -0.08f); lineTo(-0.02f, 0f); lineTo(-0.06f, 0.08f); close()
    }

    private val dstIn = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    private val dstOut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)

    private val sharpShader: Shader = cone(World.SHARP_HALF * 0.9f, World.SHARP_HALF * 1.3f, World.VIEW_RANGE * 0.4f, World.VIEW_RANGE * 0.72f)
    private val midShader: Shader = cone(World.FADE_HALF, World.FADE_HALF * 1.45f, World.VIEW_RANGE * 0.62f, World.VIEW_RANGE * 0.95f)
    private val rangeShader = RadialGradient(0f, 0f, World.VIEW_RANGE, intArrayOf(Color.BLACK, Color.BLACK, 0),
        floatArrayOf(0f, 0.85f, 1f), Shader.TileMode.CLAMP)
    /** A light dimming behind you: you're not looking there, but it isn't black either. */
    private val behindShader = SweepGradient(0f, 0f,
        intArrayOf(0, 0, 0x48000000, 0, 0), floatArrayOf(0f, 0.27f, 0.5f, 0.73f, 1f))
    private val lightShader = RadialGradient(0f, 0f, World.LIGHT_R, intArrayOf(0xE0000000.toInt(), 0x50000000, 0),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    private val glowShader = RadialGradient(0f, 0f, World.LIGHT_R, intArrayOf(0x40FFD27A, 0x14FFB040, 0),
        floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
    private val sharpPaint = Paint().apply { shader = sharpShader; xfermode = dstIn }
    private val midPaint = Paint().apply { shader = midShader; xfermode = dstIn }
    private val fogCut = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = rangeShader; xfermode = dstOut }
    private val behindPaint = Paint().apply { shader = behindShader }
    private val lightCut = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = lightShader; xfermode = dstOut }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = glowShader }

    private val hud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private var vignette: Paint? = null
    private var vignetteH = 0f
    private var redVignette: Paint? = null

    /** A sweep (angle) fade multiplied by a radial (distance) fade, both opaque at the centre. */
    private fun cone(full: Float, zero: Float, rFull: Float, rZero: Float): Shader {
        val a = full / (2f * Math.PI.toFloat())
        val b = zero / (2f * Math.PI.toFloat())
        val o = Color.BLACK
        val t = Color.TRANSPARENT
        val mid = 0x80000000.toInt()
        val sweep = SweepGradient(0f, 0f,
            intArrayOf(o, o, mid, t, t, mid, o, o),
            floatArrayOf(0f, a, (a + b) / 2f, b, 1f - b, 1f - (a + b) / 2f, 1f - a, 1f))
        if (Build.VERSION.SDK_INT < 28) return sweep
        val radial = RadialGradient(0f, 0f, rZero, intArrayOf(o, o, t), floatArrayOf(0f, rFull / rZero, 1f), Shader.TileMode.CLAMP)
        return ComposeShader(sweep, radial, PorterDuff.Mode.DST_IN)
    }

    private fun bind(w: World) {
        if (boundWorld === w) return
        boundWorld = w
        if (mapBmp == null) mapBmp = MapArt.build(w.map)
        fogBmp = Bitmap.createBitmap(w.map.w, w.map.h, Bitmap.Config.ARGB_8888)
        fogPixels = IntArray(w.map.w * w.map.h)
        fogVersion = -1
        camX = w.player.x
        camY = w.player.y - 2f
        mapRect.set(0f, 0f, w.map.w.toFloat(), w.map.h.toFloat())
    }

    private fun updateFog(w: World) {
        val mp = w.map
        if (fogVersion == mp.exploredVersion) return
        fogVersion = mp.exploredVersion
        val px = fogPixels!!
        for (i in px.indices) px[i] = if (mp.explored[i]) 0 else 0xFF000000.toInt()
        fogBmp!!.setPixels(px, 0, mp.w, 0, 0, mp.w, mp.h)
    }

    fun draw(c: Canvas, w: World, view: RectF, dt: Float, aiming: Boolean) {
        bind(w)
        updateFog(w)
        val pl = w.player
        ppm = view.width() / 10.5f
        // Camera looks ahead in the direction you face, so there's more room in front of you.
        val tx = pl.x + cos(pl.facing) * 2.6f
        val ty = pl.y + sin(pl.facing) * 2.6f
        val k = min(1f, dt * 4.5f)
        camX = lerp(camX, tx, k)
        camY = lerp(camY, ty, k)
        val s = w.shake * 0.22f
        shakeX = (shakeRnd.nextFloat() - 0.5f) * s
        shakeY = (shakeRnd.nextFloat() - 0.5f) * s

        buildPolys(w)

        c.save()
        c.clipRect(view)
        c.drawColor(0xFF07090C.toInt())

        // 1 + 2. Heavy blur everywhere, light blur in a wide cone at mid distance.
        val blurred = Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated
        if (blurred && Build.VERSION.SDK_INT >= 31) {
            val iw = view.width().toInt()
            val ih = view.bottom.toInt()
            var heavy = heavyNode as RenderNode?
            var light = lightNode as RenderNode?
            if (heavy == null || light == null || blurW != iw || blurH != ih) {
                heavy = RenderNode("far")
                heavy.setPosition(0, 0, iw, ih)
                heavy.setRenderEffect(RenderEffect.createBlurEffect(ppm * 0.16f, ppm * 0.16f, Shader.TileMode.CLAMP))
                light = RenderNode("mid")
                light.setPosition(0, 0, iw, ih)
                light.setRenderEffect(RenderEffect.createBlurEffect(ppm * 0.055f, ppm * 0.055f, Shader.TileMode.CLAMP))
                heavyNode = heavy
                lightNode = light
                blurW = iw; blurH = ih
            }
            for (node in arrayOf(heavy, light)) {
                val rc = node.beginRecording(iw, ih)
                applyCam(rc, view)
                drawWorld(rc, w, false)
                node.endRecording()
            }
            c.drawRenderNode(heavy)
            c.saveLayer(view, null)
            c.drawRenderNode(light)
            c.save()
            applyCam(c, view)
            coneMatrix(midShader, pl.x, pl.y, pl.facing)
            c.drawPaint(midPaint)
            c.restore()
            c.restore()
        } else {
            c.save()
            applyCam(c, view)
            drawWorld(c, w, false)
            c.restore()
        }

        // 3. Sharp centre of vision.
        c.saveLayer(view, null)
        applyCam(c, view)
        c.save()
        c.clipPath(visPath)
        drawWorld(c, w, true)
        coneMatrix(sharpShader, pl.x, pl.y, pl.facing)
        c.drawPaint(sharpPaint)
        c.restore()
        c.restore()

        // 4. Darkness only behind walls. Explored rooms stay faintly visible; unexplored ones are black.
        c.saveLayer(view, null)
        applyCam(c, view)
        c.drawColor(0xC8050709.toInt())
        c.drawBitmap(fogBmp!!, null, mapRect, bmpPaint)
        at(rangeShader, pl.x, pl.y)
        c.drawPath(visPath, fogCut)
        if (w.lightActive) {
            at(lightShader, pl.x, pl.y)
            lightCut.alpha = (255 * min(1f, pl.muzzleFlash / 0.06f)).toInt()
            c.drawPath(lightPath, lightCut)
        }
        c.restore()

        c.save()
        applyCam(c, view)
        c.save()
        c.clipPath(visPath)
        coneMatrix(behindShader, pl.x, pl.y, pl.facing)
        c.drawPaint(behindPaint)
        c.restore()
        if (w.lightActive) {
            at(glowShader, pl.x + cos(pl.facing) * 0.6f, pl.y + sin(pl.facing) * 0.6f)
            c.save(); c.clipPath(lightPath); c.drawPaint(glowPaint); c.restore()
        }
        drawOverlay(c, w, aiming)
        c.restore()

        drawVignette(c, view)
        drawHud(c, w, view)
        c.restore()
    }

    private fun applyCam(c: Canvas, view: RectF) {
        c.translate(view.centerX(), view.top + view.height() * 0.5f)
        c.scale(ppm, ppm)
        c.translate(-camX - shakeX, -camY - shakeY)
    }

    private fun coneMatrix(s: Shader, x: Float, y: Float, facing: Float) {
        m.reset()
        m.postRotate(deg(facing))
        m.postTranslate(x, y)
        s.setLocalMatrix(m)
    }

    private fun at(s: Shader, x: Float, y: Float) {
        m.reset()
        m.postTranslate(x, y)
        s.setLocalMatrix(m)
    }

    private fun buildPolys(w: World) {
        visPath.rewind()
        val v = w.visPoly
        visPath.moveTo(v[2], v[3])
        var i = 4
        while (i < v.size) { visPath.lineTo(v[i], v[i + 1]); i += 2 }
        visPath.close()
        lightPath.rewind()
        if (w.lightActive) {
            val l = w.lightPoly
            lightPath.moveTo(l[0], l[1])
            var i = 2
            while (i < l.size) { lightPath.lineTo(l[i], l[i + 1]); i += 2 }
            lightPath.close()
        }
    }

    // ------------------------------------------------------------------ world

    private fun drawWorld(c: Canvas, w: World, sharp: Boolean) {
        c.drawBitmap(mapBmp!!, null, mapRect, bmpPaint)
        val l = camX - 8f
        val r = camX + 8f
        val t = camY - 14f
        val b = camY + 14f
        for (d in w.decals) if (d.x in l..r && d.y in t..b) drawDecal(c, d)
        for (d in w.map.doors) if (d.x + 1 > l && d.x < r && d.y + 1 > t && d.y < b) drawDoor(c, d)
        if (!w.intelTaken) drawIntel(c, w)
        else drawExtractGlow(c, w)
        for (g in w.grenades) {
            if (g.kind == GrenadeKind.FRAG) {
                p.color = 0xFF3B4A2C.toInt()
                c.drawCircle(g.x, g.y, 0.1f, p)
                p.color = 0xFF222820.toInt()
                c.drawCircle(g.x + cos(g.spin) * 0.05f, g.y + sin(g.spin) * 0.05f, 0.035f, p)
            } else {
                p.color = 0xFF8E948A.toInt()
                c.save(); c.translate(g.x, g.y); c.rotate(deg(g.spin))
                c.drawRoundRect(-0.12f, -0.06f, 0.12f, 0.06f, 0.04f, 0.04f, p)
                c.restore()
            }
        }
        for (a in w.actors) {
            if (!a.alive || a.x !in l..r || a.y !in t..b) continue
            val alpha = if (a.team == Team.RED) a.seen else 1f
            if (alpha < 0.02f) continue
            drawActor(c, a, alpha)
        }
        drawParticles(c, w, l, r, t, b)
        p.strokeCap = Paint.Cap.ROUND
        for (tr in w.tracers) {
            val k = tr.life / tr.maxLife
            p.color = if (tr.team == Team.RED) 0xFFFFC27A.toInt() else 0xFFFFF0C0.toInt()
            p.alpha = (230 * k).toInt()
            p.strokeWidth = 0.035f
            c.drawLine(lerp(tr.x2, tr.x1, k * 0.9f + 0.1f), lerp(tr.y2, tr.y1, k * 0.9f + 0.1f), tr.x2, tr.y2, p)
        }
        p.alpha = 255
    }

    private fun drawDoor(c: Canvas, d: Door) {
        c.save()
        val ang = d.swing * d.open * 90f
        if (d.horizontal) {
            c.translate(d.x.toFloat(), d.y + 0.5f)
            c.rotate(ang)
            p.color = 0x50000000
            c.drawRect(0.05f, -0.02f, 1.02f, 0.12f, p)
            p.color = 0xFF6E4F33.toInt()
            c.drawRect(0f, -0.07f, 0.98f, 0.07f, p)
            p.color = 0xFF8A6844.toInt()
            c.drawRect(0.02f, -0.05f, 0.96f, -0.01f, p)
            p.color = 0xFFC9B38A.toInt()
            c.drawCircle(0.85f, 0f, 0.03f, p)
        } else {
            c.translate(d.x + 0.5f, d.y.toFloat())
            c.rotate(ang)
            p.color = 0x50000000
            c.drawRect(-0.02f, 0.05f, 0.12f, 1.02f, p)
            p.color = 0xFF6E4F33.toInt()
            c.drawRect(-0.07f, 0f, 0.07f, 0.98f, p)
            p.color = 0xFF8A6844.toInt()
            c.drawRect(-0.05f, 0.02f, -0.01f, 0.96f, p)
            p.color = 0xFFC9B38A.toInt()
            c.drawCircle(0f, 0.85f, 0.03f, p)
        }
        c.restore()
    }

    private fun drawIntel(c: Canvas, w: World) {
        val x = w.map.intelX
        val y = w.map.intelY
        val pulse = 0.5f + 0.5f * sin(w.time * 4f)
        p.color = 0xFFE8C547.toInt()
        p.alpha = (40 + 60 * pulse).toInt()
        c.drawCircle(x, y, 0.45f + pulse * 0.1f, p)
        p.alpha = 255
        p.color = 0xFF1E1E22.toInt()
        c.drawRect(x - 0.22f, y - 0.15f, x + 0.22f, y + 0.15f, p)
        p.color = 0xFF3B4B66.toInt()
        c.drawRect(x - 0.18f, y - 0.11f, x + 0.18f, y + 0.07f, p)
        p.color = 0xFFE8C547.toInt()
        c.drawRect(x - 0.05f, y + 0.09f, x + 0.05f, y + 0.13f, p)
    }

    private fun drawExtractGlow(c: Canvas, w: World) {
        val mp = w.map
        val pulse = 0.5f + 0.5f * sin(w.time * 3f)
        p.color = 0xFFE8C547.toInt()
        p.alpha = (30 + 50 * pulse).toInt()
        for (y in mp.h - 6 until mp.h) for (x in 0 until mp.w) {
            if (mp.tile(x, y) == Tile.EXTRACT) c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, p)
        }
        p.alpha = 255
    }

    private fun drawDecal(c: Canvas, d: Decal) {
        when (d.kind) {
            DecalKind.BLOOD -> {
                val grow = min(1f, 0.3f + d.age * 1.5f)
                p.color = 0xB0611414.toInt()
                val h = (d.x * 13.7f + d.y * 7.3f)
                c.drawCircle(d.x, d.y, d.size * 0.5f * grow, p)
                c.drawCircle(d.x + sin(h) * d.size * 0.3f, d.y + cos(h) * d.size * 0.3f, d.size * 0.3f * grow, p)
                c.drawCircle(d.x - cos(h * 1.3f) * d.size * 0.25f, d.y + sin(h * 0.7f) * d.size * 0.3f, d.size * 0.22f * grow, p)
            }
            DecalKind.CASING -> {
                p.color = 0xFFB08A3E.toInt()
                c.save(); c.translate(d.x, d.y); c.rotate(deg(d.rot))
                c.drawRect(-0.04f, -0.015f, 0.04f, 0.015f, p)
                c.restore()
            }
            DecalKind.SCORCH -> {
                p.color = 0x50000000
                c.drawCircle(d.x, d.y, d.size, p)
                p.color = 0x40000000
                c.drawCircle(d.x, d.y, d.size * 0.5f, p)
            }
            DecalKind.CORPSE -> drawCorpse(c, d)
        }
    }

    private fun teamColor(t: Team) = if (t == Team.BLUE) 0xFF3D8BFF.toInt() else 0xFFE5483B.toInt()

    private fun drawCorpse(c: Canvas, d: Decal) {
        val a = d.actor ?: return
        val col = intArrayOf(a.look.uniform, a.look.vest, if (a.look.headgear == 3) a.look.skin else a.look.helmet)
        c.save()
        c.translate(d.x, d.y)
        c.rotate(deg(d.rot))
        p.color = 0x40000000
        c.drawOval(-0.42f, -0.3f, 0.5f, 0.3f, p)
        p.color = shade(col[1], -18)
        c.drawRoundRect(-0.3f, -0.24f, 0.18f, 0.24f, 0.1f, 0.1f, p)
        p.color = shade(col[0], -20)
        c.drawRoundRect(-0.15f, -0.38f, 0.05f, -0.2f, 0.06f, 0.06f, p)
        c.drawRoundRect(-0.1f, 0.18f, 0.12f, 0.36f, 0.06f, 0.06f, p)
        p.color = shade(col[2], -10)
        c.drawCircle(0.3f, 0.02f, 0.14f, p)
        p.color = shade(teamColor(a.team), -40)
        c.drawRect(-0.12f, -0.27f, -0.02f, -0.2f, p)
        c.restore()
    }

    private fun shade(color: Int, amt: Int): Int {
        val r = (Color.red(color) + amt).coerceIn(0, 255)
        val g = (Color.green(color) + amt).coerceIn(0, 255)
        val b = (Color.blue(color) + amt).coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun drawActor(c: Canvas, a: Actor, alpha: Float) {
        val lk = a.look
        val team = teamColor(a.team)
        val al = (255 * alpha).toInt()
        c.save()
        c.translate(a.x, a.y)
        p.color = 0x55000000
        p.alpha = (85 * alpha).toInt()
        c.drawOval(-0.3f, -0.26f, 0.38f, 0.38f, p)
        // Team ring under the feet; the player's is brighter.
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (a.role == Role.PLAYER) 0.045f else 0.032f
        p.color = team
        p.alpha = ((if (a.role == Role.PLAYER) 220 else 140) * alpha).toInt()
        c.drawCircle(0f, 0f, 0.42f, p)
        p.style = Paint.Style.FILL
        c.rotate(deg(a.facing))
        val sway = sin(a.walkPhase) * min(1f, a.speed / 3f) * 7f
        val crouch = if (a.crouching) 0.85f else 1f
        val hit = a.hitFlash > 0f

        // Weapon.
        val len = when (a.weapon.spec.cls) {
            WeaponClass.PISTOL -> 0.42f
            WeaponClass.SMG -> 0.55f
            WeaponClass.SHOTGUN -> 0.66f
            WeaponClass.RIFLE -> 0.68f
        }
        val thick = if (a.weapon.spec.cls == WeaponClass.SHOTGUN) 0.055f else 0.04f
        val reloadDip = if (a.reloading) -0.12f else 0f
        c.save()
        c.rotate(reloadDip * 57f)
        p.color = 0xFF1C1E21.toInt(); p.alpha = al
        c.drawRect(0.12f, 0.02f - thick, len, 0.02f + thick, p)
        p.color = lk.skin; p.alpha = al
        c.drawCircle(0.2f, 0.08f, 0.055f, p)
        c.drawCircle(len * 0.7f, 0.03f, 0.05f, p)
        if (a.muzzleFlash > 0f) {
            p.color = 0xFFFFE6A0.toInt(); p.alpha = al
            c.drawCircle(len + 0.1f, 0.02f, 0.12f, p)
            p.color = 0xFFFFFFFF.toInt(); p.alpha = al
            c.drawCircle(len + 0.07f, 0.02f, 0.06f, p)
        }
        c.restore()

        // Shoulders, swaying as they walk.
        c.save()
        c.rotate(sway)
        val sw = if (a.role == Role.SHOTGUNNER) 0.34f else 0.3f
        if (lk.backpack) {
            p.color = if (hit) Color.WHITE else shade(lk.vest, -12); p.alpha = al
            c.drawRoundRect(-0.3f, -0.17f, -0.1f, 0.17f, 0.06f, 0.06f, p)
        }
        p.color = if (hit) Color.WHITE else lk.uniform; p.alpha = al
        c.drawRoundRect(-0.17f * crouch, -sw * crouch, 0.13f * crouch, sw * crouch, 0.12f, 0.12f, p)
        p.color = if (hit) Color.WHITE else lk.vest; p.alpha = al
        c.drawRoundRect(-0.12f, -0.17f, 0.1f, 0.17f, 0.06f, 0.06f, p)
        // Team armbands on both shoulders.
        p.color = team; p.alpha = al
        c.drawRect(-0.07f, -sw * crouch, 0.05f, -sw * crouch + 0.08f, p)
        c.drawRect(-0.07f, sw * crouch - 0.08f, 0.05f, sw * crouch, p)
        c.restore()

        // Head and headgear.
        when (lk.headgear) {
            0 -> { // helmet
                p.color = if (hit) Color.WHITE else lk.helmet; p.alpha = al
                c.drawCircle(0f, 0f, 0.16f, p)
                p.color = shade(lk.helmet, -18); p.alpha = al
                c.drawRect(-0.02f, -0.15f, 0.02f, 0.15f, p)
            }
            1 -> { // cap with a brim facing forward
                p.color = lk.skin; p.alpha = al
                c.drawCircle(0f, 0f, 0.14f, p)
                p.color = if (hit) Color.WHITE else lk.helmet; p.alpha = al
                c.drawCircle(-0.01f, 0f, 0.13f, p)
                c.drawRoundRect(0.06f, -0.09f, 0.21f, 0.09f, 0.05f, 0.05f, p)
            }
            2 -> { // beanie
                p.color = if (hit) Color.WHITE else shade(lk.uniform, -25); p.alpha = al
                c.drawCircle(0f, 0f, 0.145f, p)
                p.color = shade(lk.uniform, -10); p.alpha = al
                c.drawCircle(-0.02f, 0f, 0.05f, p)
            }
            else -> { // bare head, short dark hair
                p.color = lk.skin; p.alpha = al
                c.drawCircle(0f, 0f, 0.14f, p)
                p.color = 0xFF2A211B.toInt(); p.alpha = al
                c.drawCircle(-0.03f, 0f, 0.115f, p)
            }
        }
        p.color = 0x30FFFFFF; p.alpha = (48 * alpha).toInt()
        c.drawCircle(-0.04f, -0.04f, 0.07f, p)
        c.restore()
        p.alpha = 255
    }

    private fun drawParticles(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        for (pt in w.particles) {
            if (pt.x !in l..r || pt.y !in t..b) continue
            val k = pt.life / pt.maxLife
            when (pt.kind) {
                PKind.BLOOD -> { p.color = 0xFF8A1A1A.toInt(); p.alpha = (255 * min(1f, k * 2f)).toInt(); c.drawCircle(pt.x, pt.y, pt.size, p) }
                PKind.SPARK -> {
                    p.color = 0xFFFFD27A.toInt(); p.alpha = (255 * k).toInt(); p.strokeWidth = 0.025f
                    c.drawLine(pt.x, pt.y, pt.x - pt.vx * 0.03f, pt.y - pt.vy * 0.03f, p)
                }
                PKind.DUST -> { p.color = 0xFFB8B2A6.toInt(); p.alpha = (110 * k).toInt(); c.drawCircle(pt.x, pt.y, pt.size * (1.6f - k), p) }
                PKind.CASING -> {
                    p.color = 0xFFD8AE52.toInt(); p.alpha = 255
                    c.save(); c.translate(pt.x, pt.y); c.rotate(deg(pt.rot))
                    c.drawRect(-0.04f, -0.015f, 0.04f, 0.015f, p)
                    c.restore()
                }
                PKind.SMOKE -> { p.color = 0xFFD8D8D8.toInt(); p.alpha = (90 * k).toInt(); c.drawCircle(pt.x, pt.y, pt.size, p) }
                PKind.FLASH -> { p.color = Color.WHITE; p.alpha = (230 * k).toInt(); c.drawCircle(pt.x, pt.y, pt.size * (1.2f - k * 0.6f), p) }
                PKind.FIRE -> {
                    p.color = 0xFFFF9A3C.toInt(); p.alpha = (220 * k).toInt()
                    c.drawCircle(pt.x, pt.y, pt.size * (1.1f - k * 0.6f), p)
                    p.color = 0xFFFFE6A0.toInt(); p.alpha = (255 * k).toInt()
                    c.drawCircle(pt.x, pt.y, pt.size * 0.5f * (1.1f - k * 0.6f), p)
                }
            }
        }
        p.alpha = 255
    }

    // ------------------------------------------------------------------ over the fog

    private fun drawOverlay(c: Canvas, w: World, aiming: Boolean) {
        val pl = w.player
        p.style = Paint.Style.STROKE
        // Ripples: things you hear but can't see.
        for (rp in w.ripples) {
            val k = 1f - rp.life / rp.maxLife
            p.color = when (rp.team) {
                Team.RED -> 0xFFFF6A5A.toInt()
                Team.BLUE -> 0xFF6AB8FF.toInt()
                null -> Color.WHITE
            }
            val a = (1f - k)
            p.strokeWidth = if (rp.strong) 0.07f else 0.04f
            p.alpha = (220 * a).toInt()
            c.drawCircle(rp.x, rp.y, 0.15f + rp.maxR * k, p)
            if (rp.strong && k > 0.25f) {
                p.alpha = (140 * a).toInt()
                c.drawCircle(rp.x, rp.y, 0.15f + rp.maxR * (k - 0.25f), p)
            }
        }
        p.style = Paint.Style.FILL

        // Grenade warning: you'd hear it land, so show it even through the fog.
        for (g in w.grenades) {
            if (g.kind != GrenadeKind.FRAG || dist(g.x, g.y, pl.x, pl.y) > 9f) continue
            val blink = 0.5f + 0.5f * sin(w.time * 18f)
            p.color = 0xFFFF3A2A.toInt(); p.alpha = (40 + 40 * blink).toInt()
            c.drawCircle(g.x, g.y, World.FRAG_RADIUS, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.05f; p.alpha = 200
            c.drawCircle(g.x, g.y, 0.3f, p)
            p.style = Paint.Style.FILL; p.alpha = 255
            c.drawCircle(g.x, g.y, 0.1f, p)
        }

        // Aim laser while aiming.
        if (aiming && pl.alive) {
            val dx = cos(pl.facing)
            val dy = sin(pl.facing)
            val d = w.map.castRay(pl.x, pl.y, dx, dy, pl.weapon.spec.range, Block.BULLET)
            p.color = 0xFFFF4A3A.toInt()
            p.strokeWidth = 0.022f
            p.alpha = 90
            c.drawLine(pl.x + dx * 0.6f, pl.y + dy * 0.6f, pl.x + dx * d, pl.y + dy * d, p)
            p.alpha = 200
            c.drawCircle(pl.x + dx * d, pl.y + dy * d, 0.05f, p)
            p.alpha = 255
        }

        // Hostile alertness markers.
        hud.textAlign = Paint.Align.CENTER
        for (a in w.actors) {
            if (!a.alive || a.team != Team.RED || a.seen < 0.3f) continue
            val br = a.brain as? EnemyBrain ?: continue
            if (br.alerted) {
                p.color = 0xFFFF4A3A.toInt(); p.alpha = (230 * a.seen).toInt()
                c.drawRect(a.x - 0.03f, a.y - 0.72f, a.x + 0.03f, a.y - 0.56f, p)
                c.drawCircle(a.x, a.y - 0.5f, 0.032f, p)
            } else if (br.awareness > 0.05f) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.05f
                p.color = 0xFFE8C547.toInt(); p.alpha = (200 * a.seen).toInt()
                tmpRect.set(a.x - 0.16f, a.y - 0.78f, a.x + 0.16f, a.y - 0.46f)
                c.drawArc(tmpRect, -90f, 360f * br.awareness, false, p)
                p.style = Paint.Style.FILL
            }
        }
        // Squad markers when they're out of sight.
        for (a in w.actors) {
            if (!a.alive || a.role != Role.TEAMMATE || a.seen > 0.5f) continue
            p.color = 0xFF6AB8FF.toInt(); p.alpha = 200
            c.drawCircle(a.x, a.y, 0.12f, p)
        }
        // Objective pointer around the player.
        if (pl.alive) {
            val gx: Float
            val gy: Float
            if (!w.intelTaken) { gx = w.map.intelX; gy = w.map.intelY } else { gx = 12.5f; gy = w.map.h - 2.5f }
            val ang = atan2(gy - pl.y, gx - pl.x)
            val rr = 0.85f
            c.save()
            c.translate(pl.x + cos(ang) * rr, pl.y + sin(ang) * rr)
            c.rotate(deg(ang))
            p.color = 0xFFE8C547.toInt(); p.alpha = 150
            c.drawPath(chevron, p)
            c.restore()
            p.alpha = 255
        }
    }

    private fun drawVignette(c: Canvas, view: RectF) {
        if (vignette == null || vignetteH != view.height()) {
            vignetteH = view.height()
            val r = max(view.width(), view.height()) * 0.75f
            vignette = Paint().apply {
                shader = RadialGradient(view.centerX(), view.centerY(), r, intArrayOf(0, 0, 0xB0000000.toInt()),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            }
            redVignette = Paint().apply {
                shader = RadialGradient(view.centerX(), view.centerY(), r, intArrayOf(0, 0, 0xFFB0100A.toInt()),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            }
        }
        c.drawRect(view, vignette!!)
    }

    // ------------------------------------------------------------------ HUD

    private fun worldToScreenX(x: Float, view: RectF) = view.centerX() + (x - camX - shakeX) * ppm
    private fun worldToScreenY(y: Float, view: RectF) = view.top + view.height() * 0.5f + (y - camY - shakeY) * ppm

    var topInset = 0f

    private fun drawHud(c: Canvas, w: World, view: RectF) {
        val pl = w.player
        val d = density
        val top = view.top + topInset + 10f * d

        // Health as red at the screen edges, not a big bar.
        val hurt = 1f - pl.hp / pl.maxHp
        val pulse = if (pl.timeSinceHit < 0.3f) (0.3f - pl.timeSinceHit) * 2f else 0f
        val red = min(1f, hurt * 0.85f + pulse)
        if (red > 0.01f) {
            redVignette!!.alpha = (255 * red).toInt()
            c.drawRect(view, redVignette!!)
        }
        // Where the hit came from.
        if (w.damageDirTimer > 0f && pl.alive) {
            val sx = worldToScreenX(pl.x, view)
            val sy = worldToScreenY(pl.y, view)
            val rr = 70f * d
            p.style = Paint.Style.STROKE
            p.strokeWidth = 6f * d
            p.strokeCap = Paint.Cap.ROUND
            p.color = 0xFFFF3A2A.toInt(); p.alpha = (220 * w.damageDirTimer).toInt()
            tmpRect.set(sx - rr, sy - rr, sx + rr, sy + rr)
            c.drawArc(tmpRect, deg(w.damageDir) - 22f, 44f, false, p)
            p.style = Paint.Style.FILL
            p.alpha = 255
        }
        if (w.hitMarker > 0f) {
            val sx = worldToScreenX(pl.x + cos(pl.facing) * 1.6f, view)
            val sy = worldToScreenY(pl.y + sin(pl.facing) * 1.6f, view)
            val s = 9f * d
            p.color = Color.WHITE; p.alpha = (255 * w.hitMarker / 0.15f).toInt(); p.strokeWidth = 2.2f * d
            c.drawLine(sx - s, sy - s, sx - s * 0.4f, sy - s * 0.4f, p)
            c.drawLine(sx + s, sy - s, sx + s * 0.4f, sy - s * 0.4f, p)
            c.drawLine(sx - s, sy + s, sx - s * 0.4f, sy + s * 0.4f, p)
            c.drawLine(sx + s, sy + s, sx + s * 0.4f, sy + s * 0.4f, p)
            p.alpha = 255
        }

        // Top strip.
        p.color = 0x8C000000.toInt()
        c.drawRect(view.left, view.top, view.right, top + 44f * d, p)
        hud.textAlign = Paint.Align.LEFT
        hud.textSize = 13f * d
        hud.color = 0xFFE8C547.toInt()
        val obj = if (!w.intelTaken) "◆ SECURE THE INTEL · TOP FLOOR" else "◆ EXTRACT · RETURN TO THE VAN"
        c.drawText(obj, view.left + 14f * d, top + 14f * d, hud)
        hud.textSize = 11f * d
        hud.color = 0xB0FFFFFF.toInt()
        val mins = (w.time / 60).toInt()
        val secs = (w.time % 60).toInt()
        c.drawText("KESTREL EMBASSY · %d:%02d".format(mins, secs), view.left + 14f * d, top + 30f * d, hud)
        hud.textAlign = Paint.Align.RIGHT
        hud.textSize = 13f * d
        hud.color = 0xFFFF8A7A.toInt()
        c.drawText("HOSTILES ${w.hostilesLeft}", view.right - 14f * d, top + 14f * d, hud)
        hud.textSize = 11f * d
        var x = view.right - 14f * d
        for (a in w.actors.asReversed()) {
            if (a.role != Role.TEAMMATE) continue
            hud.color = if (a.alive) 0xFF8CC8FF.toInt() else 0x60FFFFFF
            val label = if (a.alive) "${a.callsign} ${(a.hp).toInt()}" else "${a.callsign} KIA"
            c.drawText(label, x, top + 30f * d, hud)
            x -= hud.measureText(label) + 12f * d
        }

        // Callouts and messages.
        hud.textAlign = Paint.Align.CENTER
        hud.textSize = 14f * d
        var ty = top + 72f * d
        for (t in w.toasts) {
            val a = min(1f, t.life / 0.4f)
            p.color = 0x99000000.toInt(); p.alpha = (153 * a).toInt()
            val tw = hud.measureText(t.text)
            tmpRect.set(view.centerX() - tw / 2 - 10f * d, ty - 16f * d, view.centerX() + tw / 2 + 10f * d, ty + 7f * d)
            c.drawRoundRect(tmpRect, 6f * d, 6f * d, p)
            hud.color = Color.WHITE; hud.alpha = (255 * a).toInt()
            c.drawText(t.text, view.centerX(), ty, hud)
            ty += 28f * d
        }
        hud.alpha = 255
        p.alpha = 255

        if (pl.reloading && pl.alive) {
            hud.textSize = 11f * d
            hud.color = 0xCCE8D9A8.toInt()
            c.drawText("RELOADING", worldToScreenX(pl.x, view), worldToScreenY(pl.y, view) + 34f * d, hud)
        } else if (pl.weapon.mag == 0 && pl.weapon.reserve > 0 && pl.alive) {
            hud.textSize = 11f * d
            hud.color = 0xFFFF6A5A.toInt()
            c.drawText("TAP RELOAD", worldToScreenX(pl.x, view), worldToScreenY(pl.y, view) + 34f * d, hud)
        }

        if (w.whiteout > 0f) {
            p.color = Color.WHITE
            p.alpha = (255 * min(1f, w.whiteout)).toInt()
            c.drawRect(view, p)
            p.alpha = 255
        }
        if (w.phase == Phase.LOST) {
            p.color = Color.BLACK
            p.alpha = (200 * min(1f, w.phaseTime / 1.5f)).toInt()
            c.drawRect(view, p)
            p.alpha = 255
        }
    }
}
