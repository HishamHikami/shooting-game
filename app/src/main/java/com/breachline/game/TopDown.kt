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
import android.os.Build
import com.breachline.game.core.Actor
import com.breachline.game.core.Block
import com.breachline.game.core.Decal
import com.breachline.game.core.DecalKind
import com.breachline.game.core.Door
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.GameMap
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.PI_F
import com.breachline.game.core.PKind
import com.breachline.game.core.Role
import com.breachline.game.core.TAU
import com.breachline.game.core.Team
import com.breachline.game.core.Tile
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.WeaponSpec
import com.breachline.game.core.World
import com.breachline.game.core.deg
import com.breachline.game.core.dist
import com.breachline.game.core.lerp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The game seen from above, as it was before the first-person view: the painted map, soldiers drawn
 * from the top, and your vision. Nothing in your line of sight is dark; it gets blurrier towards the
 * sides and with distance (Android 12+), and only what walls hide from you is dark:
 *  1. the world, heavily blurred, as the base (far away and behind you);
 *  2. the world lightly blurred, in a wide cone at mid distance;
 *  3. the world sharp, in the centre of your view and close by;
 *  4. darkness where walls block your line of sight (rooms you've seen stay faintly visible).
 *
 * The map stays north-up, or turns with you so you always face up the screen ([mapRotates]).
 */
class TopDown {
    /** The map turns so you always face up the screen. */
    var mapRotates = false
    /** How many metres of the map fit the height of the screen. */
    var viewHeight = 10f
    /** Blur layers for the edges of your vision (off on low graphics). */
    var blur = true

    private var mapBmp: Bitmap? = null
    private var mapOf: List<String>? = null
    private var fogBmp: Bitmap? = null
    private var fogPixels: IntArray? = null
    private var fogVersion = -1
    private var boundWorld: World? = null

    var camX = 0f
        private set
    var camY = 0f
        private set
    /** Turn of the map on screen, radians (0 = north up). */
    private var rot = 0f
    private var shakeX = 0f
    private var shakeY = 0f
    var ppm = 1f
        private set
    private var adsT = 0f
    private val shakeRnd = Random(5)
    private var viewW = 1f
    private var viewH = 1f

    private var softBmp: Bitmap? = null
    private var softCanvas: Canvas? = null
    private var softPx: IntArray? = null
    private var softTmp: IntArray? = null

    private var heavyNode: Any? = null
    private var lightNode: Any? = null
    private var blurW = 0
    private var blurH = 0

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val visPath = Path()
    private val vis = FloatArray((RAYS + 1) * 2)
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
    private val sharpPaint = Paint().apply { shader = sharpShader; xfermode = dstIn }
    private val midPaint = Paint().apply { shader = midShader; xfermode = dstIn }
    private val fogCut = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = rangeShader; xfermode = dstOut }
    private val behindPaint = Paint().apply { shader = behindShader }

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
        val radial = RadialGradient(0f, 0f, rZero, intArrayOf(o, o, t), floatArrayOf(0f, rFull / rZero, 1f), Shader.TileMode.CLAMP)
        return ComposeShader(sweep, radial, PorterDuff.Mode.DST_IN)
    }

    private fun bind(w: World) {
        if (boundWorld === w) return
        boundWorld = w
        if (mapOf !== w.map.rows || mapBmp == null) {
            mapBmp?.recycle()
            mapBmp = MapArt.build(w.map)
            mapOf = w.map.rows
        }
        fogBmp = Bitmap.createBitmap(w.map.w, w.map.h, Bitmap.Config.ARGB_8888)
        fogPixels = IntArray(w.map.w * w.map.h)
        fogVersion = -1
        camX = w.player.x
        camY = w.player.y
        rot = if (mapRotates) -PI_F / 2f - w.player.facing else 0f
        mapRect.set(0f, 0f, w.map.w.toFloat(), w.map.h.toFloat())
    }

    private fun updateFog(map: GameMap) {
        if (fogVersion == map.exploredVersion) return
        fogVersion = map.exploredVersion
        val px = fogPixels!!
        for (i in px.indices) px[i] = if (map.explored[i]) 0 else 0x30000000
        fogBmp!!.setPixels(px, 0, map.w, 0, 0, map.w, map.h)
    }

    /** The world angle that points up the screen (for the HUD's direction markers). */
    val screenUp get() = -PI_F / 2f - rot

    /**
     * Moves the camera for this frame: ahead of you, further when aiming down sights (a scope sees
     * further still), and turning with you if the map rotates.
     */
    fun update(w: World, width: Int, height: Int, dt: Float) {
        bind(w)
        viewW = width.toFloat()
        viewH = height.toFloat()
        val pl = w.player
        adsT = lerp(adsT, if (pl.ads && pl.alive) 1f else 0f, min(1f, dt * 8f))
        val zoomOut = lerp(1f, 0.55f + 0.45f * pl.weapon.spec.adsZoom.coerceIn(0.2f, 1f), adsT)
        ppm = viewH / viewHeight * zoomOut
        val ahead = (if (mapRotates) 2.2f else 1.7f) + adsT * (if (pl.weapon.spec.scope) 6f else 2.5f)
        val tx = pl.x + cos(pl.facing) * ahead
        val ty = pl.y + sin(pl.facing) * ahead
        val k = min(1f, dt * 4.5f)
        camX = lerp(camX, tx, k)
        camY = lerp(camY, ty, k)
        val want = if (mapRotates) -PI_F / 2f - pl.facing else 0f
        var dr = want - rot
        while (dr > PI_F) dr -= TAU
        while (dr < -PI_F) dr += TAU
        rot += dr * min(1f, dt * 10f)
        val s = w.shake * 0.22f
        shakeX = (shakeRnd.nextFloat() - 0.5f) * s
        shakeY = (shakeRnd.nextFloat() - 0.5f) * s
    }

    /** World position to screen pixels. */
    fun project(x: Float, y: Float, out: FloatArray) {
        val dx = x - camX - shakeX
        val dy = y - camY - shakeY
        val c = cos(rot)
        val s = sin(rot)
        out[0] = viewW / 2f + (dx * c - dy * s) * ppm
        out[1] = viewH / 2f + (dx * s + dy * c) * ppm
    }

    /** One frame of the mission. */
    fun draw(c: Canvas, w: World, view: RectF) {
        bind(w)
        val map = w.map
        val pl = w.player
        buildVision(w)
        updateFog(map)

        c.save()
        c.clipRect(view)
        c.drawColor(0xFF07090C.toInt())

        // 1 + 2. Heavy blur everywhere, light blur in a wide cone at mid distance.
        val blurred = blur && Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated
        if (blurred && Build.VERSION.SDK_INT >= 31) {
            val iw = view.width().toInt()
            val ih = view.bottom.toInt()
            var heavy = heavyNode as RenderNode?
            var light = lightNode as RenderNode?
            if (heavy == null || light == null || blurW != iw || blurH != ih) {
                heavy = RenderNode("far")
                heavy.setPosition(0, 0, iw, ih)
                light = RenderNode("mid")
                light.setPosition(0, 0, iw, ih)
                heavyNode = heavy
                lightNode = light
                blurW = iw; blurH = ih
            }
            heavy.setRenderEffect(RenderEffect.createBlurEffect(ppm * 0.16f, ppm * 0.16f, Shader.TileMode.CLAMP))
            light.setRenderEffect(RenderEffect.createBlurEffect(ppm * 0.055f, ppm * 0.055f, Shader.TileMode.CLAMP))
            for (node in arrayOf(heavy, light)) {
                val rc = node.beginRecording(iw, ih)
                applyCam(rc, view)
                drawWorld(rc, w)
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
            softWorld(c, w, view)
        }

        // 3. Sharp centre of vision.
        c.saveLayer(view, null)
        applyCam(c, view)
        c.save()
        c.clipPath(visPath)
        drawWorld(c, w)
        coneMatrix(sharpShader, pl.x, pl.y, pl.facing)
        c.drawPaint(sharpPaint)
        c.restore()
        c.restore()

        // 4. No black: what you can't see stays blurred, only a little dimmer (a touch more where you haven't been).
        c.saveLayer(view, null)
        applyCam(c, view)
        c.drawColor(0x40050709)
        c.drawBitmap(fogBmp!!, null, mapRect, bmpPaint)
        at(rangeShader, pl.x, pl.y)
        c.drawPath(visPath, fogCut)
        c.restore()

        c.save()
        applyCam(c, view)
        c.save()
        c.clipPath(visPath)
        coneMatrix(behindShader, pl.x, pl.y, pl.facing)
        c.drawPaint(behindPaint)
        c.restore()
        drawOverlay(c, w)
        c.restore()
        c.restore()
    }

    /**
     * The blurred world without RenderEffect (older Android, low graphics, software canvas): drawn small,
     * box-blurred and stretched back up.
     */
    private fun softWorld(c: Canvas, w: World, view: RectF) {
        val sw = max(1, (view.width() / SOFT).toInt())
        val sh = max(1, (view.height() / SOFT).toInt())
        var b = softBmp
        if (b == null || b.width != sw || b.height != sh) {
            b?.recycle()
            b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            softBmp = b
            softCanvas = Canvas(b)
            softPx = IntArray(sw * sh)
            softTmp = IntArray(sw * sh)
        }
        val sc = softCanvas!!
        sc.drawColor(0xFF07090C.toInt())
        sc.save()
        sc.scale(1f / SOFT, 1f / SOFT)
        sc.translate(-view.left, -view.top)
        applyCam(sc, view)
        drawWorld(sc, w)
        sc.restore()
        val px = softPx!!
        b!!.getPixels(px, 0, sw, 0, 0, sw, sh)
        boxBlur(px, softTmp!!, sw, sh, 2)
        b.setPixels(px, 0, sw, 0, 0, sw, sh)
        tmpRect.set(view.left, view.top, view.left + sw * SOFT, view.top + sh * SOFT)
        c.drawBitmap(b, null, tmpRect, bmpPaint)
    }

    /** Behind the title: the mission's map, slowly drifting, all of it visible. */
    fun drawTitle(c: Canvas, w: World, view: RectF, t: Float) {
        bind(w)
        viewW = view.width(); viewH = view.height()
        ppm = viewH / 16f
        rot = 0f
        val (vx, vz, _) = w.level.titleView
        camX = vx + sin(t * 0.08f) * 6f
        camY = vz - 10f + cos(t * 0.06f) * 3f
        shakeX = 0f; shakeY = 0f
        c.save()
        c.clipRect(view)
        c.drawColor(0xFF07090C.toInt())
        applyCam(c, view)
        drawWorld(c, w, everyone = true)
        c.restore()
    }

    private fun applyCam(c: Canvas, view: RectF) {
        c.translate(view.centerX(), view.top + view.height() * 0.5f)
        c.scale(ppm, ppm)
        c.rotate(deg(rot))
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

    /** What you can see from where your eyes are (round a corner when leaning), out to your view range. */
    private fun buildVision(w: World) {
        val map = w.map
        val ex = w.headX(w.player)
        val ey = w.headY(w.player)
        vis[0] = ex; vis[1] = ey
        for (i in 0 until RAYS) {
            val a = i * TAU / RAYS
            val dx = cos(a)
            val dy = sin(a)
            var d = map.castRay(ex, ey, dx, dy, World.VIEW_RANGE, Block.SIGHT, mark = true)
            if (d < World.VIEW_RANGE) d = min(d + 0.45f, World.VIEW_RANGE)
            vis[2 + i * 2] = ex + dx * d
            vis[3 + i * 2] = ey + dy * d
        }
        visPath.rewind()
        visPath.moveTo(vis[2], vis[3])
        var i = 4
        while (i < vis.size) { visPath.lineTo(vis[i], vis[i + 1]); i += 2 }
        visPath.close()
    }

    // ------------------------------------------------------------------ world

    private fun drawWorld(c: Canvas, w: World, everyone: Boolean = false) {
        c.drawBitmap(mapBmp!!, null, mapRect, bmpPaint)
        val reach = viewW / ppm * 0.75f + 4f
        val l = camX - reach
        val r = camX + reach
        val t = camY - reach
        val b = camY + reach
        for (d in w.decals) if (d.x in l..r && d.y in t..b) drawDecal(c, d)
        for (d in w.map.doors) if (d.x + 1 > l && d.x < r && d.y + 1 > t && d.y < b) drawDoor(c, d)
        if (!w.intelTaken) drawIntel(c, w) else drawExtractGlow(c, w)
        if (w.map.hasRadio) drawRadio(c, w)
        for (pk in w.pickups) if (pk.x in l..r && pk.y in t..b) {
            c.save(); c.translate(pk.x, pk.y); c.rotate(deg(pk.rot))
            drawGun(c, pk.spec, 255, 0f)
            c.restore()
        }
        for (g in w.grenades) {
            when (g.kind) {
                GrenadeKind.FRAG -> {
                    p.color = 0xFF3B4A2C.toInt()
                    c.drawCircle(g.x, g.y, 0.1f, p)
                    p.color = 0xFF222820.toInt()
                    c.drawCircle(g.x + cos(g.spin) * 0.05f, g.y + sin(g.spin) * 0.05f, 0.035f, p)
                }
                else -> {
                    p.color = if (g.kind == GrenadeKind.SMOKE) 0xFF5C6A58.toInt() else 0xFF8E948A.toInt()
                    c.save(); c.translate(g.x, g.y); c.rotate(deg(g.spin))
                    c.drawRoundRect(-0.12f, -0.06f, 0.12f, 0.06f, 0.04f, 0.04f, p)
                    c.restore()
                }
            }
        }
        for (dc in w.decoys) {
            p.color = 0xFF2A2E33.toInt()
            c.drawRoundRect(dc.x - 0.1f, dc.y - 0.07f, dc.x + 0.1f, dc.y + 0.07f, 0.03f, 0.03f, p)
            p.color = if (sin(w.time * 9f) > 0f) 0xFFFF3A2A.toInt() else 0xFF5A1A14.toInt()
            c.drawCircle(dc.x, dc.y, 0.03f, p)
        }
        val pl = w.player
        for (a in w.actors) {
            if (!a.alive || a.x !in l..r || a.y !in t..b) continue
            var alpha = 1f
            if (!everyone && a.team != pl.team) {
                // Hostiles: clear in your view, faint if only just in your line of sight.
                alpha = a.seen
                if (alpha < 0.35f && dist(pl.x, pl.y, a.x, a.y) < World.VIEW_RANGE &&
                    w.map.lineClear(w.headX(pl), w.headY(pl), a.x, a.y, Block.SIGHT) &&
                    !w.smokeBetween(w.headX(pl), w.headY(pl), a.x, a.y)) alpha = 0.35f
            }
            if (alpha < 0.02f) continue
            drawActor(c, a, alpha)
        }
        drawParticles(c, w, l, r, t, b)
        for (sm in w.smokes) {
            val rr = sm.radius
            if (rr <= 0.05f) continue
            val k = min(1f, sm.life / 2f)
            for (j in 0 until 7) {
                val a = j * 0.9f + sm.life * 0.05f
                p.color = 0xFFC8C8C4.toInt(); p.alpha = (150 * k).toInt()
                c.drawCircle(sm.x + cos(a) * rr * 0.4f, sm.y + sin(a) * rr * 0.4f, rr * 0.7f, p)
            }
            p.alpha = (200 * k).toInt()
            c.drawCircle(sm.x, sm.y, rr * 0.75f, p)
        }
        p.alpha = 255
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
        if (w.intelProgress > 0f) {
            // How far the download has got, round the laptop.
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.06f
            tmpRect.set(x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f)
            c.drawArc(tmpRect, -90f, 360f * w.intelProgress, false, p)
            p.style = Paint.Style.FILL
        }
    }

    /** The radio set on its table, a green light while it works. */
    private fun drawRadio(c: Canvas, w: World) {
        val x = w.map.radioX
        val y = w.map.radioY
        p.color = 0xFF3A3632.toInt()
        c.drawRect(x - 0.3f, y - 0.22f, x + 0.3f, y + 0.22f, p)
        p.color = 0xFF3E4A3A.toInt()
        c.drawRect(x - 0.22f, y - 0.14f, x + 0.18f, y + 0.12f, p)
        p.color = 0xFF202020.toInt()
        c.drawCircle(x + 0.2f, y - 0.16f, 0.04f, p)
        val on = !w.radioCut
        p.color = if (on && sin(w.time * 5f) > -0.3f) 0xFF40FF60.toInt() else 0xFF402020.toInt()
        c.drawCircle(x + 0.1f, y + 0.06f, 0.035f, p)
        if (!w.radioCut && w.radioProgress > 0f) {
            p.color = 0xFFE8C547.toInt()
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.06f
            tmpRect.set(x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f)
            c.drawArc(tmpRect, -90f, 360f * w.radioProgress, false, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun drawExtractGlow(c: Canvas, w: World) {
        val mp = w.map
        val pulse = 0.5f + 0.5f * sin(w.time * 3f)
        p.color = 0xFFE8C547.toInt()
        p.alpha = (30 + 50 * pulse).toInt()
        for (y in 0 until mp.h) for (x in 0 until mp.w) {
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

    /** A weapon seen from above, pointing along +x from the grip: dark body, with suppressor or scope if fitted. */
    private fun drawGun(c: Canvas, spec: WeaponSpec, al: Int, start: Float) {
        val len = when (spec.cls) {
            WeaponClass.PISTOL -> 0.42f
            WeaponClass.SMG -> 0.55f
            WeaponClass.SHOTGUN -> 0.66f
            WeaponClass.RIFLE -> 0.68f
            WeaponClass.LMG -> 0.76f
            WeaponClass.SNIPER -> 0.84f
            WeaponClass.MELEE -> 0.36f
        }
        if (spec.melee) {
            p.color = 0xFF2A2A2A.toInt(); p.alpha = al
            c.drawRect(start, -0.015f, start + 0.12f, 0.035f, p)
            p.color = 0xFFB8BCC0.toInt(); p.alpha = al
            c.drawRect(start + 0.12f, -0.005f, len, 0.025f, p)
            return
        }
        val thick = when (spec.cls) {
            WeaponClass.SHOTGUN -> 0.055f
            WeaponClass.LMG -> 0.06f
            else -> 0.04f
        }
        p.color = 0xFF1C1E21.toInt(); p.alpha = al
        c.drawRect(start, 0.02f - thick, len, 0.02f + thick, p)
        if (spec.suppressed) {
            p.color = 0xFF2E3136.toInt(); p.alpha = al
            c.drawRect(len, 0.02f - thick * 0.8f, len + 0.16f, 0.02f + thick * 0.8f, p)
        }
        if (spec.scope || spec.attachments.any { it.name.startsWith("SCOPE") }) {
            p.color = 0xFF3A3E44.toInt(); p.alpha = al
            c.drawRect(start + len * 0.35f, 0.02f - thick * 0.6f, start + len * 0.65f, 0.02f + thick * 0.6f, p)
        }
    }

    private fun drawActor(c: Canvas, a: Actor, alpha: Float) {
        val lk = a.look
        val team = teamColor(a.team)
        val al = (255 * alpha).toInt()
        c.save()
        c.translate(a.x + a.leanX, a.y + a.leanY)
        p.color = 0x55000000
        p.alpha = (85 * alpha).toInt()
        c.drawOval(-0.3f, -0.26f, 0.38f, 0.38f, p)
        // Team ring under the feet; yours is brighter.
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (a.role == Role.PLAYER) 0.045f else 0.032f
        p.color = team
        p.alpha = ((if (a.role == Role.PLAYER) 220 else 140) * alpha).toInt()
        c.drawCircle(0f, 0f, 0.42f, p)
        p.style = Paint.Style.FILL
        c.rotate(deg(a.facing))
        val sway = sin(a.walkPhase) * min(1f, a.speed / 3f) * 7f
        val low = a.crouching || (a.inCover && a.coverLow && !a.peeking)
        val crouch = if (a.prone) 0.75f else if (low) 0.85f else 1f
        val hit = a.hitFlash > 0f

        if (a.prone) {
            // Lying flat: legs out behind.
            p.color = if (hit) Color.WHITE else lk.uniform; p.alpha = al
            c.drawRoundRect(-0.75f, -0.1f, -0.15f, 0.1f, 0.08f, 0.08f, p)
        }

        // Weapon.
        val reloadDip = if (a.reloading) -0.12f else 0f
        c.save()
        c.rotate(reloadDip * 57f)
        drawGun(c, a.weapon.spec, al, 0.12f)
        val len = when (a.weapon.spec.cls) {
            WeaponClass.PISTOL -> 0.42f; WeaponClass.SMG -> 0.55f; WeaponClass.SHOTGUN -> 0.66f
            WeaponClass.RIFLE -> 0.68f; WeaponClass.LMG -> 0.76f; WeaponClass.SNIPER -> 0.84f; WeaponClass.MELEE -> 0.36f
        }
        p.color = lk.skin; p.alpha = al
        c.drawCircle(0.2f, 0.08f, 0.055f, p)
        if (!a.weapon.spec.melee) c.drawCircle(len * 0.7f, 0.03f, 0.05f, p)
        if (a.muzzleFlash > 0f && !a.weapon.spec.suppressed) {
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

    private fun drawOverlay(c: Canvas, w: World) {
        val pl = w.player
        // "Above" a soldier is up the screen, whichever way the map is turned.
        val upX = cos(screenUp)
        val upY = sin(screenUp)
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

        // Aim laser while aiming down sights.
        if (pl.ads && pl.alive && !pl.weapon.spec.melee) {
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

        // How aware each hostile in view is of you.
        for (a in w.actors) {
            if (!a.alive || a.team == pl.team || a.seen < 0.3f) continue
            val br = a.brain as? EnemyBrain ?: continue
            val mx = a.x + upX * 0.62f
            val my = a.y + upY * 0.62f
            if (br.alerted) {
                p.color = 0xFFFF4A3A.toInt(); p.alpha = (230 * a.seen).toInt()
                c.save(); c.translate(mx, my); c.rotate(-deg(rot))
                c.drawRect(-0.03f, -0.12f, 0.03f, 0.04f, p)
                c.drawCircle(0f, 0.1f, 0.032f, p)
                c.restore()
            } else if (br.awareness > 0.05f) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.05f
                p.color = 0xFFE8C547.toInt(); p.alpha = (200 * a.seen).toInt()
                tmpRect.set(mx - 0.16f, my - 0.16f, mx + 0.16f, my + 0.16f)
                c.drawArc(tmpRect, deg(screenUp), 360f * br.awareness, false, p)
                p.style = Paint.Style.FILL
            }
        }
        // Squad markers when they're out of sight.
        for (a in w.actors) {
            if (!a.alive || a.role != Role.TEAMMATE || a.seen > 0.5f) continue
            p.color = 0xFF6AB8FF.toInt(); p.alpha = 200
            c.drawCircle(a.x, a.y, 0.12f, p)
        }
        // Objective pointer round you.
        if (pl.alive) {
            val gx = if (!w.intelTaken) w.map.intelX else w.map.extractX
            val gy = if (!w.intelTaken) w.map.intelY else w.map.extractY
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

    companion object {
        /** Rays for your field of view. */
        const val RAYS = 240
        /** The blur fallback draws the world at 1/SOFT size. */
        const val SOFT = 6f

        /** Two-pass (horizontal then vertical) box blur of ARGB pixels in place, radius [r]. */
        fun boxBlur(px: IntArray, tmp: IntArray, w: Int, h: Int, r: Int) {
            pass(px, tmp, w, h, r, 1, w)
            pass(tmp, px, h, w, r, w, 1)
        }

        /** Blurs [n] lines of [len] pixels; [step] walks along a line, [next] to the next line. */
        private fun pass(src: IntArray, dst: IntArray, len: Int, n: Int, r: Int, step: Int, next: Int) {
            val div = 2 * r + 1
            for (line in 0 until n) {
                val o = line * next
                var a = 0; var rr = 0; var g = 0; var b = 0
                for (i in -r..r) {
                    val v = src[o + i.coerceIn(0, len - 1) * step]
                    a += v ushr 24; rr += (v shr 16) and 255; g += (v shr 8) and 255; b += v and 255
                }
                for (i in 0 until len) {
                    dst[o + i * step] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                    val out = src[o + (i - r).coerceIn(0, len - 1) * step]
                    val inn = src[o + (i + r + 1).coerceIn(0, len - 1) * step]
                    a += (inn ushr 24) - (out ushr 24)
                    rr += ((inn shr 16) and 255) - ((out shr 16) and 255)
                    g += ((inn shr 8) and 255) - ((out shr 8) and 255)
                    b += (inn and 255) - (out and 255)
                }
            }
        }
    }
}
