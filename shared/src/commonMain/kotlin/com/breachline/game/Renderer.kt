package com.breachline.game

import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Color
import com.siegeline.gfx.Matrix
import com.siegeline.gfx.Paint
import com.siegeline.gfx.Path
import com.siegeline.gfx.RadialGradient
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Shader
import com.siegeline.gfx.Typeface
import com.breachline.game.core.Actor
import com.breachline.game.core.Decal
import com.breachline.game.core.DecalKind
import com.breachline.game.core.Door
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.HitKind
import com.breachline.game.core.PKind
import com.breachline.game.core.Phase
import com.breachline.game.core.Role
import com.breachline.game.core.Team
import com.breachline.game.core.Tile
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.World
import com.breachline.game.core.Block
import com.breachline.game.core.deg
import com.breachline.game.core.angleDiff
import com.breachline.game.core.dist
import com.breachline.game.core.lerp
import com.breachline.game.core.rad
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws one frame of the game view: the whole map, clear everywhere (no blur, no darkness), with
 * everyone on it where they really are, plus fire, spilled fuel, smoke and loose objects.
 */
class Renderer(private val density: Float) {
    /** Painted chunks of the map, most recently used last; a few dozen at most are kept. */
    private val chunks = LinkedHashMap<Int, Bitmap>()
    private var boundWorld: World? = null

    var camX = 0f
    var camY = 0f
    private var shakeX = 0f
    private var shakeY = 0f
    var ppm = 1f
        private set
    private val shakeRnd = Random(5)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    /** Small labels drawn in the world (the warhead's panel numbers). */
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = com.siegeline.gfx.Typeface.DEFAULT_BOLD
    }
    private val lightPath = Path()
    private val m = Matrix()
    private val mapRect = RectF()
    private val clipBounds = com.siegeline.gfx.Rect()
    private val tmpRect = RectF()
    private val chevron = Path().apply {
        moveTo(0.1f, 0f); lineTo(-0.06f, -0.08f); lineTo(-0.02f, 0f); lineTo(-0.06f, 0.08f); close()
    }

    private val glowShader = RadialGradient(0f, 0f, World.LIGHT_R, intArrayOf(0x40FFD27A, 0x14FFB040, 0),
        floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = glowShader }

    private val hud = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private var vignette: Paint? = null
    private var vignetteH = 0f
    private var redVignette: Paint? = null

    private var zoom = 1f
    private var combatZoom = 0f
    private var viewSmooth = World.VIEW_WIDTH
    /** Speech bubbles are this much bigger than at the old, closer view. */
    private val bubbleScale get() = (viewSmooth / 13f * 0.8f).coerceIn(1f, 2.4f)
    private var ahead = 2.6f

    /** Each building's painted roof (painted as it first comes into view) and how solid it is now. */
    private var roofBmps = arrayOfNulls<Bitmap>(0)
    private var roofAlpha = FloatArray(0)
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = com.siegeline.gfx.PorterDuffColorFilter(Color.BLACK, com.siegeline.gfx.PorterDuff.Mode.SRC_IN)
    }

    /** Straight to where the player is, with the roof off the building they're in (no easing in). */
    fun settle(w: World) {
        bind(w)
        camX = w.player.x; camY = w.player.y
        val inside = w.roofs.at(w.player.x, w.player.y)
        for (b in roofAlpha.indices) roofAlpha[b] = if (b == inside) 0f else 1f
    }

    private fun bind(w: World) {
        if (boundWorld !== w) {
            boundWorld = w
            for (b in chunks.values) b.recycle()
            chunks.clear()
            for (b in roofBmps) b?.recycle()
            roofBmps = arrayOfNulls(w.roofs.count)
            roofAlpha = FloatArray(w.roofs.count) { 1f }
            w.map.changed.clear()
            camX = w.player.x
            camY = w.player.y - 2f
            mapRect.set(0f, 0f, w.map.w.toFloat(), w.map.h.toFloat())
        }
        // Repaint what's been smashed or burnt since the last frame.
        if (w.map.changed.isNotEmpty()) {
            val cw = chunksAcross(w)
            for (i in w.map.changed) {
                // A wall of a building changed (a window shot out, a wall blown): repaint its roof.
                w.roofs.building[i].takeIf { it in roofBmps.indices }?.let { b -> roofBmps[b]?.recycle(); roofBmps[b] = null }
                val x = i % w.map.w
                val y = i / w.map.w
                // The tile and its neighbours (for their shadows), on whichever chunks they fall.
                for (cy in (y - 1) / MapArt.CHUNK..(y + 1) / MapArt.CHUNK) for (cx in (x - 1) / MapArt.CHUNK..(x + 1) / MapArt.CHUNK) {
                    chunks[cy * cw + cx]?.let { MapArt.repaint(it, w.map, cx, cy, x, y) }
                }
            }
            w.map.changed.clear()
        }
    }

    private fun chunksAcross(w: World) = (w.map.w + MapArt.CHUNK - 1) / MapArt.CHUNK

    /** Draws the painted map wherever the canvas shows it, painting chunks as they come into view. */
    private fun drawMap(c: Canvas, w: World) {
        c.getClipBounds(clipBounds)
        val n = MapArt.CHUNK
        val cw = chunksAcross(w)
        val ch = (w.map.h + n - 1) / n
        val cx0 = (clipBounds.left / n).coerceAtLeast(0)
        val cx1 = (clipBounds.right / n).coerceAtMost(cw - 1)
        val cy0 = (clipBounds.top / n).coerceAtLeast(0)
        val cy1 = (clipBounds.bottom / n).coerceAtMost(ch - 1)
        for (cy in cy0..cy1) for (cx in cx0..cx1) {
            val key = cy * cw + cx
            // Seen again: moved to the end, so the first is always the one seen longest ago.
            val bmp = chunks.remove(key)?.also { chunks[key] = it } ?: run {
                // Out of room: reuse the bitmap of the chunk seen longest ago.
                val spare = if (chunks.size >= MAX_CHUNKS) chunks.keys.first().let { chunks.remove(it) } else null
                MapArt.chunk(w.map, cx, cy, spare).also { chunks[key] = it }
            }
            tmpRect.set(cx * n.toFloat(), cy * n.toFloat(), (cx + 1) * n.toFloat(), (cy + 1) * n.toFloat())
            c.drawBitmap(bmp, null, tmpRect, bmpPaint)
        }
    }

    /** The map of a level, drifting slowly, behind the title screen. */
    fun drawBackdrop(c: Canvas, w: World, view: RectF, t: Float) {
        bind(w)
        ppm = min(view.width(), view.height()) / 13f
        val (vx, vy) = w.level.titleView
        camX = vx + sin(t * 0.08f) * 4f
        camY = vy + cos(t * 0.06f) * 3f
        shakeX = 0f; shakeY = 0f
        c.save()
        c.clipRect(view)
        c.drawColor(0xFF07090C.toInt())
        applyCam(c, view)
        drawWorld(c, w, wide = true)
        c.restore()
    }

    fun draw(c: Canvas, w: World, view: RectF, dt: Float, aiming: Boolean) {
        bind(w)
        val pl = w.player
        // Aiming looks further ahead; through a scope the view also pulls back to show more.
        // The opened-out view (VIEW button or pinch) reaches ahead, the way you're facing, not all round.
        viewSmooth = lerp(viewSmooth, w.viewWidth, min(1f, dt * 5f))
        val extraView = viewSmooth - World.VIEW_WIDTH
        zoom = lerp(zoom, if (aiming) 0.92f else 1f, min(1f, dt * 4f))
        ahead = lerp(ahead, (if (aiming) 3.6f else 2.6f) + extraView * 0.45f, min(1f, dt * 4f))
        // How much of the map fits across: more than the guards' own sight would leave you blind to,
        // and a bit more again while someone's onto you.
        combatZoom = lerp(combatZoom, if (w.underFire) 1f else 0f, min(1f, dt * 1.5f))
        // The VIEW option's closeness, eased off as a scope or the VIEW button opens the view out, so they
        // still reach their full range.
        ppm = across(view.width(), view.height()) / (viewSmooth + COMBAT_EXTRA * combatZoom * (1f - min(1f, extraView / COMBAT_EXTRA))) * zoom * (viewScale - (viewScale - 1f) * min(1f, extraView / 6f))
        // Camera looks ahead in the direction you face, so there's more room in front of you.
        // Once you're aboard the helicopter, it follows the helicopter out.
        val h = w.heli
        val tx = if (pl.boarded && h != null) h.x else pl.x + cos(pl.facing) * ahead
        val ty = if (pl.boarded && h != null) h.y else pl.y + sin(pl.facing) * ahead
        // Off a lift onto another floor: cut straight there rather than sliding across the map.
        val k = if (w.floors.rides != seenRides) 1f else min(1f, dt * 4.5f)
        seenRides = w.floors.rides
        camX = lerp(camX, tx, k)
        camY = lerp(camY, ty, k)
        // Keep the view on the map, except during the exfil, when it follows the helicopter off the edge.
        val hw = view.width() / ppm / 2f
        val hh = view.height() / ppm / 2f
        if (w.heli == null) {
            // It stops at the map's edge, but not before you're clear of the HUD and the minimap at the top,
            // the controls along the bottom and the buttons at the sides: at the edge of the map you're
            // never under them.
            val overTop = (topInset + 130f * density) / ppm
            val overBottom = 110f * density / ppm
            val overSide = (max(leftInset, rightInset) + 70f * density) / ppm
            camX = if (w.map.w > hw * 2f) camX.coerceIn(hw - overSide, w.map.w - hw + overSide) else w.map.w / 2f
            camY = if (w.map.h > hh * 2f) camY.coerceIn(hh - 1.2f - overTop, w.map.h - hh + overBottom) else w.map.h / 2f
        }
        val s = w.shake * 0.22f
        shakeX = (shakeRnd.nextFloat() - 0.5f) * s
        shakeY = (shakeRnd.nextFloat() - 0.5f) * s

        buildPolys(w)
        // The roof comes off the building you're in, and goes back on once you've left it.
        val inside = if (pl.boarded) -1 else w.roofs.at(pl.x, pl.y)
        for (b in roofAlpha.indices) {
            val want = if (b == inside) 0f else 1f
            roofAlpha[b] = if (want < roofAlpha[b]) max(want, roofAlpha[b] - dt * 5f) else min(want, roofAlpha[b] + dt * 3f)
        }

        c.save()
        c.clipRect(view)
        // Beyond the map, plain ground of the same kind (only seen when the camera follows the helicopter out).
        c.drawColor(when (w.map.theme) {
            com.breachline.game.core.Theme.DESERT -> 0xFF9E8458.toInt()
            com.breachline.game.core.Theme.SNOW -> 0xFFDCE3EA.toInt()
            else -> 0xFF2C2E32.toInt()
        })

        // The whole map, clear everywhere.
        c.save()
        applyCam(c, view)
        drawWorld(c, w)
        if (w.lightActive) {
            at(glowShader, pl.x + cos(pl.facing) * 0.6f, pl.y + sin(pl.facing) * 0.6f)
            c.save(); c.clipPath(lightPath); c.drawPaint(glowPaint); c.restore()
        }
        drawOverlay(c, w, aiming)
        c.restore()

        drawVignette(c, view)
        if (!hudHidden) drawHud(c, w, view)
        // Riding a lift: the screen goes dark and comes back on the new floor.
        if (w.floors.fade > 0f) {
            p.color = Color.BLACK
            p.alpha = (255 * min(1f, w.floors.fade * 1.4f)).toInt()
            c.drawRect(view, p)
            p.alpha = 255
        }
        c.restore()
    }

    private var seenRides = 0

    private fun applyCam(c: Canvas, view: RectF) {
        c.translate(view.centerX(), view.top + view.height() * 0.5f)
        c.scale(ppm, ppm)
        c.translate(-camX - shakeX, -camY - shakeY)
    }

    private fun at(s: Shader, x: Float, y: Float) {
        m.reset()
        m.postTranslate(x, y)
        s.setLocalMatrix(m)
    }

    private fun buildPolys(w: World) {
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

    private fun drawWorld(c: Canvas, w: World, wide: Boolean = false) {
        drawMap(c, w)
        // Whatever the canvas shows (with a margin), however far out the view is.
        c.getClipBounds(clipBounds)
        val l = clipBounds.left - 1f
        val r = clipBounds.right + 1f
        val t = clipBounds.top - 1f
        val b = clipBounds.bottom + 1f
        drawGround(c, w, l, r, t, b)
        for (d in w.decals) if (d.x in l..r && d.y in t..b) drawDecal(c, d)
        drawPrints(c, w, l, r, t, b)
        for (d in w.map.doors) if (d.x + 1 > l && d.x < r && d.y + 1 > t && d.y < b) drawDoor(c, d)
        if (!w.intelTaken) drawIntel(c, w)
        else drawExtractGlow(c, w)
        if (w.map.radioX >= 0f) drawRadio(c, w)
        drawPower(c, w, l, r, t, b)
        drawFacility(c, w, l, r, t, b)
        drawSilo(c, w, l, r, t, b)
        drawCharges(c, w)
        drawConvoy(c, w)
        for (pr in w.chem.props) if (pr.alive && pr.x in l..r && pr.y in t..b) drawProp(c, pr, w.time)
        for (dc in w.chem.decoys) {
            p.color = 0xFF3A3F45.toInt()
            c.drawRoundRect(dc.x - 0.1f, dc.y - 0.06f, dc.x + 0.1f, dc.y + 0.06f, 0.03f, 0.03f, p)
            p.color = if ((w.time * 4f).toInt() % 2 == 0) 0xFFFF4A3A.toInt() else 0xFF5A2020.toInt()
            c.drawCircle(dc.x, dc.y, 0.03f, p)
        }
        for (g in w.grenades) {
            when (g.kind) {
                GrenadeKind.FRAG -> {
                    p.color = 0xFF3B4A2C.toInt()
                    c.drawCircle(g.x, g.y, 0.1f, p)
                    p.color = 0xFF222820.toInt()
                    c.drawCircle(g.x + cos(g.spin) * 0.05f, g.y + sin(g.spin) * 0.05f, 0.035f, p)
                }
                GrenadeKind.FIRE -> {
                    // A bottle with a burning rag.
                    c.save(); c.translate(g.x, g.y); c.rotate(deg(g.spin))
                    p.color = 0xCC5E7A3A.toInt()
                    c.drawRoundRect(-0.12f, -0.05f, 0.08f, 0.05f, 0.04f, 0.04f, p)
                    p.color = 0xFFFF9A3C.toInt()
                    c.drawCircle(0.12f, 0f, 0.05f + 0.02f * sin(w.time * 30f), p)
                    c.restore()
                }
                GrenadeKind.BREACH -> {
                    // A charge stuck to the door, its light blinking faster as it runs down.
                    p.color = 0xFF5B5A3E.toInt()
                    c.drawRect(g.x - 0.13f, g.y - 0.09f, g.x + 0.13f, g.y + 0.09f, p)
                    p.color = 0xFF2B2B22.toInt()
                    c.drawRect(g.x - 0.13f, g.y - 0.02f, g.x + 0.13f, g.y + 0.02f, p)
                    val rate = if (g.fuse < 0.8f) 12f else 4f
                    p.color = if ((w.time * rate).toInt() % 2 == 0) 0xFFFF3A2A.toInt() else 0xFF5A1A14.toInt()
                    c.drawCircle(g.x + 0.07f, g.y - 0.05f, 0.03f, p)
                }
                else -> {
                    p.color = if (g.kind == GrenadeKind.SMOKE) 0xFF9AA39A.toInt() else 0xFF8E948A.toInt()
                    c.save(); c.translate(g.x, g.y); c.rotate(deg(g.spin))
                    c.drawRoundRect(-0.12f, -0.06f, 0.12f, 0.06f, 0.04f, 0.04f, p)
                    c.restore()
                }
            }
        }
        w.heli?.takeIf { !it.boat }?.let { drawHeliShadow(c, it) }
        // Everyone is drawn where they really are: nobody pops out of thin air when you turn the corner.
        for (a in w.actors) {
            if (!a.alive || a.boarded || a.x !in l..r || a.y !in t..b) continue
            if (a.downed) { drawDowned(c, w, a); continue }
            if (a.role == Role.DOG) { drawDog(c, a, w.time); continue }
            drawActor(c, a, 1f)
            if (a.surrendered && !a.restrained && a.restrainProgress > 0f) progressRing(c, a.x, a.y, a.restrainProgress, 0xFFE8C547.toInt())
            if (a === w.player && w.floors.progress > 0f) progressRing(c, a.x, a.y, w.floors.progress, 0xFFFFD24A.toInt())
            if (a.captive) drawBonds(c, a, w)
        }
        drawLampPosts(c, w, l, r, t, b)
        drawFire(c, w, l, r, t, b)
        drawParticles(c, w, l, r, t, b)
        drawSmoke(c, w)
        drawDarkness(c, w, l, r, t, b)
        drawRoofs(c, w, l, r, t, b)
        if (w.level.night) drawNight(c, w, l, r, t, b)
        if (w.level.rain) drawRain(c, w, l, r, t, b)
        if (w.level.blizzard) drawSnow(c, w, l, r, t, b)
        drawLasers(c, w)
        drawMark(c, w)
        drawMarkPreview(c, w)
        w.heli?.let { if (it.boat) drawBoat(c, it, w.time) else drawHeli(c, it) }
        p.strokeCap = Paint.Cap.ROUND
        for (tr in w.tracers) {
            if (covered(w, tr.x1, tr.y1) && covered(w, tr.x2, tr.y2)) continue
            val k = tr.life / tr.maxLife
            p.color = if (tr.team == Team.RED) 0xFFFFC27A.toInt() else 0xFFFFF0C0.toInt()
            p.alpha = (230 * k).toInt()
            p.strokeWidth = 0.035f
            c.drawLine(lerp(tr.x2, tr.x1, k * 0.9f + 0.1f), lerp(tr.y2, tr.y1, k * 0.9f + 0.1f), tr.x2, tr.y2, p)
        }
        p.alpha = 255
    }

    /** Is (x, y) under a roof you can't see through just now? */
    private fun covered(w: World, x: Float, y: Float): Boolean {
        val b = w.roofs.at(x, y)
        return b >= 0 && b < roofAlpha.size && roofAlpha[b] > 0.5f
    }

    /**
     * The roofs over every building but the one you're in, with their shadows on the ground. Your
     * squad inside one still shows as a blue dot on top, so you know where they are.
     */
    private fun drawRoofs(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val bd = w.roofs.bounds
        for (i in roofAlpha.indices) {
            val a = roofAlpha[i]
            if (a <= 0.01f) continue
            val x0 = bd[i * 4].toFloat()
            val y0 = bd[i * 4 + 1].toFloat()
            val x1 = bd[i * 4 + 2] + 1f
            val y1 = bd[i * 4 + 3] + 1f
            if (x1 + 1f < l || x0 > r || y1 + 1f < t || y0 > b) continue
            val bmp = roofBmps[i] ?: MapArt.roof(w.map, w.roofs, i).also { roofBmps[i] = it }
            shadowPaint.alpha = (90 * a).toInt()
            tmpRect.set(x0 + ROOF_SHADOW, y0 + ROOF_SHADOW * 1.3f, x1 + ROOF_SHADOW, y1 + ROOF_SHADOW * 1.3f)
            c.drawBitmap(bmp, null, tmpRect, shadowPaint)
            bmpPaint.alpha = (255 * a).toInt()
            tmpRect.set(x0, y0, x1, y1)
            c.drawBitmap(bmp, null, tmpRect, bmpPaint)
            bmpPaint.alpha = 255
        }
        drawOpenings(c, w, l, r, t, b)
        for (a in w.actors) {
            if (!a.alive || a.boarded || a.team != w.playerTeam || a === w.player || !covered(w, a.x, a.y)) continue
            p.color = 0xCC0E1A26.toInt()
            c.drawCircle(a.x, a.y, 0.24f, p)
            p.color = 0xFF6AB8FF.toInt()
            c.drawCircle(a.x, a.y, 0.16f, p)
        }
    }

    // ------------------------------------------------------------------ night

    /** A soft disc of light, radius 1, scaled and placed by [lightAt]: punched out of the night layer. */
    private val unitLight = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFFFFF.toInt(), 0xCCFFFFFF.toInt(), 0x00FFFFFF),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = unitLight
        xfermode = com.siegeline.gfx.PorterDuffXfermode(com.siegeline.gfx.PorterDuff.Mode.DST_OUT)
    }
    private val eraseFlat = Paint().apply { xfermode = com.siegeline.gfx.PorterDuffXfermode(com.siegeline.gfx.PorterDuff.Mode.DST_OUT) }
    private val warm = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = unitLight }
    private val cone = Path()
    private val conePath = Path()
    private val camPath = Path()

    private fun placeLight(x: Float, y: Float, r: Float) {
        m.reset()
        m.postScale(r, r)
        m.postTranslate(x, y)
        unitLight.setLocalMatrix(m)
    }

    private fun lightAt(c: Canvas, x: Float, y: Float, r: Float, strength: Float = 1f) {
        placeLight(x, y, r)
        erase.alpha = (255 * strength.coerceIn(0f, 1f)).toInt()
        c.drawCircle(x, y, r, erase)
    }

    /** A cone of light from (x, y) along [ang], stopped by walls. */
    private fun coneAt(c: Canvas, w: World, x: Float, y: Float, ang: Float, half: Float, len: Float, strength: Float, paint: Paint) {
        cone.rewind()
        cone.moveTo(x, y)
        for (k in 0..10) {
            val a = ang - half + 2f * half * k / 10f
            val dx = cos(a)
            val dy = sin(a)
            val d = w.map.castRay(x, y, dx, dy, len, Block.SIGHT)
            cone.lineTo(x + dx * d, y + dy * d)
        }
        cone.close()
        placeLight(x, y, len)
        paint.alpha = (255 * strength.coerceIn(0f, 1f)).toInt()
        c.drawPath(cone, paint)
    }

    /**
     * Night: everything dark, but for what's lit. Lamps, searchlight beams, fires and muzzle flashes,
     * lit rooms you can see into, guards' flashlights, and your own weapon light and your squad's.
     */
    private fun drawNight(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val lg = w.lights
        val layer = c.saveLayer(l, t, r, b, null)
        c.drawColor(NIGHT)
        for (lp in lg.lamps) {
            if (!lg.lampOn(lp) || lp.x < l - 6f || lp.x > r + 6f || lp.y < t - 6f || lp.y > b + 6f) continue
            lightAt(c, lp.x, lp.y, com.breachline.game.core.Lights.LAMP_R)
        }
        for (s in lg.searchlights) if (lg.beamOn(s)) {
            coneAt(c, w, s.x, s.y, s.angle, com.breachline.game.core.Lights.BEAM_HALF, com.breachline.game.core.Lights.RANGE, 1f, erase)
        }
        // Rooms with the lights on, where you can see in (no roof over them).
        val pw = w.power
        val mp = w.map
        for (ty in t.toInt().coerceAtLeast(0)..b.toInt().coerceAtMost(mp.h - 1)) {
            var tx = l.toInt().coerceAtLeast(0)
            val end = r.toInt().coerceAtMost(mp.w - 1)
            while (tx <= end) {
                val i = ty * mp.w + tx
                val cc = pw.circuit[i]
                if (cc < 0 || !pw.boxes[cc].live || covered(w, tx + 0.5f, ty + 0.5f)) { tx++; continue }
                val start = tx
                while (tx <= end) {
                    val j = ty * mp.w + tx
                    val c2 = pw.circuit[j]
                    if (c2 < 0 || !pw.boxes[c2].live || covered(w, tx + 0.5f, ty + 0.5f)) break
                    tx++
                }
                eraseFlat.alpha = 215
                c.drawRect(start.toFloat(), ty.toFloat(), tx.toFloat(), ty + 1f, eraseFlat)
            }
        }
        // Fire.
        for (ty in t.toInt().coerceAtLeast(0)..b.toInt().coerceAtMost(mp.h - 1)) for (tx in l.toInt().coerceAtLeast(0)..r.toInt().coerceAtMost(mp.w - 1)) {
            val f = w.chem.fireAtIndex(ty * mp.w + tx)
            if (f > 0.1f) lightAt(c, tx + 0.5f, ty + 0.5f, 2.6f, f)
        }
        for (pt in w.particles) if ((pt.kind == PKind.FLASH || pt.kind == PKind.FIRE) && pt.x in l..r && pt.y in t..b) {
            lightAt(c, pt.x, pt.y, 3f + pt.size * 2f, pt.life / pt.maxLife)
        }
        for (a in w.actors) {
            if (!a.alive || a.boarded || a.x < l - 10f || a.x > r + 10f || a.y < t - 10f || a.y > b + 10f) continue
            if (a.muzzleFlash > 0f) lightAt(c, a.x, a.y, 4.5f, a.muzzleFlash / 0.05f)
            when {
                a === w.player -> {
                    // Light on: a beam ahead and a pool round you. Off: just what you can make out up close.
                    if (a.lightOn) {
                        lightAt(c, a.x, a.y, 3.4f, 0.85f)
                        if (a.active) coneAt(c, w, a.x, a.y, a.facing, rad(24f), 12f, 0.9f, erase)
                    } else lightAt(c, a.x, a.y, 2.8f, 0.55f)
                }
                a.team == w.playerTeam -> {
                    if (a.lightOn && a.active) coneAt(c, w, a.x, a.y, a.facing, rad(18f), 7f, 0.6f, erase)
                    lightAt(c, a.x, a.y, if (a.lightOn) 1.8f else 1.2f, if (a.captive) 0.35f else if (a.lightOn) 0.7f else 0.4f)
                }
                a.active && a.role != Role.DOG && a.role != Role.SNIPER && a.stunTimer <= 0f && !covered(w, a.x, a.y) -> {
                    // Guards carry flashlights: you see where they're looking, and them.
                    lightAt(c, a.x, a.y, 1.2f, 0.7f)
                    coneAt(c, w, a.x, a.y, a.facing, rad(20f), com.breachline.game.core.Lights.NIGHT_SIGHT, 0.75f, erase)
                }
            }
        }
        w.heli?.let { lightAt(c, it.x, it.y, 5f, 0.8f) }
        // Light from lit rooms out through their doors and windows.
        for (o in w.roofs.openings) {
            if (o.x + 3 < l || o.x - 3 > r || o.y + 3 < t || o.y - 3 > b) continue
            val tile = w.map.tile(o.x, o.y)
            if (tile == Tile.THIN_WALL || !roomLit(w, o)) continue
            lightAt(c, o.x + 0.5f + o.dx * 0.7f, o.y + 0.5f + o.dy * 0.7f, if (tile == Tile.WINDOW) 1.8f else 2.6f, 0.75f)
        }
        c.restoreToCount(layer)
        // A warm glow under each lamp, and the searchlights' hard white.
        for (lp in lg.lamps) {
            if (!lg.lampOn(lp) || lp.x < l - 6f || lp.x > r + 6f || lp.y < t - 6f || lp.y > b + 6f) continue
            placeLight(lp.x, lp.y, com.breachline.game.core.Lights.LAMP_R)
            warm.colorFilter = LAMP_TINT
            warm.alpha = 70
            c.drawCircle(lp.x, lp.y, com.breachline.game.core.Lights.LAMP_R, warm)
        }
        for (s in lg.searchlights) if (lg.beamOn(s)) {
            warm.colorFilter = BEAM_TINT
            coneAt(c, w, s.x, s.y, s.angle, com.breachline.game.core.Lights.BEAM_HALF, com.breachline.game.core.Lights.RANGE, 0.35f, warm)
        }
        warm.colorFilter = null
    }

    /** Rain: streaks falling past the camera, and rings where drops hit the puddles. */
    private fun drawRain(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val n = ((r - l) * (b - t) / 5f).toInt().coerceIn(40, 320)
        p.strokeWidth = 0.025f
        p.color = 0x55B8CCE0
        val tm = w.time
        for (k in 0 until n) {
            val h1 = ((k * 0.6180339f) % 1f)
            val h2 = ((k * 0.7548776f + 0.31f) % 1f)
            val x = l + ((h1 + tm * 0.03f) % 1f) * (r - l)
            val y = t + ((h2 + tm * (0.9f + h1 * 0.4f)) % 1f) * (b - t)
            c.drawLine(x, y, x - 0.08f, y - 0.5f, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.02f
        for (k in 0 until n / 6) {
            val ph = (tm * 1.3f + k * 0.37f) % 1f
            val x = l + ((k * 0.4142f) % 1f) * (r - l)
            val y = t + ((k * 0.2718f + (tm * 1.3f + k * 0.37f).toInt() * 0.137f) % 1f) * (b - t)
            if (w.map.tile(x.toInt(), y.toInt()) != Tile.PUDDLE) continue
            p.color = 0x66C8DCE6
            p.alpha = (100 * (1f - ph)).toInt()
            c.drawCircle(x, y, 0.05f + ph * 0.25f, p)
        }
        p.style = Paint.Style.FILL
        p.alpha = 255
    }

    /** Lamp posts, and the searchlight heads on their towers (dark once shot out or without power). */
    private fun drawLampPosts(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val lg = w.lights
        for (lp in lg.lamps) {
            if (lp.x !in l..r || lp.y !in t..b) continue
            p.color = 0x66000000
            c.drawCircle(lp.x + 0.08f, lp.y + 0.1f, 0.16f, p)
            p.color = 0xFF3C4148.toInt()
            c.drawCircle(lp.x, lp.y, 0.13f, p)
            p.color = if (lg.lampOn(lp)) 0xFFFFE6A8.toInt() else 0xFF4A4E55.toInt()
            c.drawCircle(lp.x, lp.y, 0.08f, p)
        }
        for (s in lg.searchlights) {
            if (s.x !in l - 1f..r + 1f || s.y !in t - 1f..b + 1f) continue
            c.save()
            c.translate(s.x, s.y)
            c.rotate(deg(s.angle))
            p.color = 0xFF2B2F35.toInt()
            c.drawRoundRect(-0.3f, -0.26f, 0.3f, 0.26f, 0.08f, 0.08f, p)
            p.color = when {
                s.broken -> 0xFF1A1C1F.toInt()
                lg.beamOn(s) -> 0xFFFFFBEA.toInt()
                else -> 0xFF50555C.toInt()
            }
            c.drawRect(0.18f, -0.22f, 0.32f, 0.22f, p)
            if (s.broken) {
                p.color = 0xFF8A9096.toInt(); p.strokeWidth = 0.02f
                c.drawLine(0.2f, -0.18f, 0.3f, 0.12f, p)
            }
            c.restore()
        }
    }

    /** Where the demolition charges go: a stencilled mark until one's set, then the charge and its light. */
    private fun drawCharges(c: Canvas, w: World) {
        for (ch in w.ops.charges) {
            if (ch.blown) continue
            if (ch.planted) {
                p.color = 0xFF5B5A3E.toInt()
                c.drawRect(ch.x - 0.16f, ch.y - 0.11f, ch.x + 0.16f, ch.y + 0.11f, p)
                p.color = 0xFF2B2B22.toInt()
                c.drawRect(ch.x - 0.16f, ch.y - 0.03f, ch.x + 0.16f, ch.y + 0.03f, p)
                p.color = if ((w.time * 2.5f).toInt() % 2 == 0) 0xFFFF3A2A.toInt() else 0xFF5A1A14.toInt()
                c.drawCircle(ch.x + 0.09f, ch.y - 0.06f, 0.035f, p)
            } else {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.05f
                p.color = 0xCCE8C547.toInt()
                c.drawRect(ch.x - 0.25f, ch.y - 0.25f, ch.x + 0.25f, ch.y + 0.25f, p)
                c.drawLine(ch.x - 0.25f, ch.y - 0.25f, ch.x + 0.25f, ch.y + 0.25f, p)
                c.drawLine(ch.x + 0.25f, ch.y - 0.25f, ch.x - 0.25f, ch.y + 0.25f, p)
                p.style = Paint.Style.FILL
                if (ch.progress > 0f) progressRing(c, ch.x, ch.y, ch.progress, 0xFFFF6A3A.toInt())
            }
        }
        val h = w.ops.hostage
        if (h != null && h.captive && w.ops.freeProgress > 0f) progressRing(c, h.x, h.y, w.ops.freeProgress, 0xFF6AB8FF.toInt())
    }

    /** The hostage, kneeling, wrists tied behind her. */
    private fun drawBonds(c: Canvas, a: Actor, w: World) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.035f
        p.color = 0xFFB89A68.toInt()
        c.drawCircle(a.x - cos(a.facing) * 0.18f, a.y - sin(a.facing) * 0.18f, 0.08f, p)
        p.style = Paint.Style.FILL
    }

    /** The exfil boat from above: a grey RIB with a console, an outboard and, once it's in, a crewman at the side. */
    private fun drawBoat(c: Canvas, h: com.breachline.game.core.Helicopter, time: Float) {
        c.save()
        c.translate(h.x, h.y)
        c.rotate(deg(h.heading))
        p.color = 0x55000000
        c.drawRoundRect(-2.1f, -1.0f, 2.5f, 1.1f, 0.9f, 0.9f, p)
        p.color = 0xFF3E4348.toInt()
        boatHull.rewind()
        boatHull.moveTo(2.4f, 0f)
        boatHull.cubicTo(1.6f, -0.95f, -1.6f, -0.95f, -2.0f, -0.85f)
        boatHull.lineTo(-2.0f, 0.85f)
        boatHull.cubicTo(-1.6f, 0.95f, 1.6f, 0.95f, 2.4f, 0f)
        boatHull.close()
        c.drawPath(boatHull, p)
        p.color = 0xFF23272B.toInt()
        c.drawRoundRect(-1.7f, -0.6f, 1.6f, 0.6f, 0.4f, 0.4f, p)
        p.color = 0xFF555B61.toInt()
        c.drawRoundRect(0.1f, -0.35f, 0.8f, 0.35f, 0.1f, 0.1f, p)
        p.color = 0xFF1B3A4A.toInt()
        c.drawRect(0.7f, -0.3f, 0.82f, 0.3f, p)
        p.color = 0xFF1A1C1F.toInt()
        c.drawRoundRect(-2.35f, -0.22f, -1.95f, 0.22f, 0.08f, 0.08f, p)
        // Running lights.
        p.color = 0xFFFF4A3A.toInt(); c.drawCircle(1.2f, -0.7f, 0.06f, p)
        p.color = 0xFF5AE07A.toInt(); c.drawCircle(1.2f, 0.7f, 0.06f, p)
        if ((time * 2f).toInt() % 2 == 0) { p.color = Color.WHITE; c.drawCircle(-1.9f, 0f, 0.05f, p) }
        c.restore()
    }

    private val boatHull = Path()

    /** Footprints in the snow: little dark ovals, left-right, fading as the snow fills them in. */
    private fun drawPrints(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        // The HVT's trail: bigger, darker boot prints, lasting longer.
        if (w.trail.isNotEmpty()) {
            p.color = 0xFF3E4C5C.toInt()
            for (pr in w.trail) {
                if (pr.x !in l..r || pr.y !in t..b) continue
                val k = 1f - ((w.time - pr.time) / World.TRAIL_LIFE).coerceIn(0f, 1f)
                if (k <= 0f) continue
                p.alpha = (170 * k).toInt()
                c.save()
                c.translate(pr.x, pr.y)
                c.rotate(deg(pr.rot))
                val side = if (pr.left) -0.12f else 0.12f
                c.drawOval(-0.13f, side - 0.065f, 0.13f, side + 0.065f, p)
                c.restore()
            }
            p.alpha = 255
        }
        if (w.prints.isEmpty()) return
        p.color = 0xFF6F8296.toInt()
        for (pr in w.prints) {
            if (pr.x !in l..r || pr.y !in t..b) continue
            val k = 1f - ((w.time - pr.time) / World.PRINT_LIFE).coerceIn(0f, 1f)
            if (k <= 0f) continue
            p.alpha = (110 * k).toInt()
            c.save()
            c.translate(pr.x, pr.y)
            c.rotate(deg(pr.rot))
            val side = if (pr.left) -0.09f else 0.09f
            c.drawOval(-0.08f, side - 0.04f, 0.08f, side + 0.04f, p)
            c.restore()
        }
        p.alpha = 255
    }

    /** The convoy's trucks, the mine spots on the road, and the cut into the armoured truck's doors. */
    private fun drawConvoy(c: Canvas, w: World) {
        val cv = w.convoy
        if (!cv.active) return
        for (m in cv.mines) {
            if (m.blown) continue
            if (m.planted) {
                p.color = 0xFF3A3F35.toInt()
                c.drawCircle(m.x, m.y, 0.22f, p)
                p.color = if ((w.time * 2f).toInt() % 2 == 0) 0xFFFF3A2A.toInt() else 0xFF5A1A14.toInt()
                c.drawCircle(m.x, m.y, 0.06f, p)
            } else {
                p.style = Paint.Style.STROKE; p.strokeWidth = 0.05f; p.color = 0xCCE8C547.toInt()
                c.drawCircle(m.x, m.y, 0.3f, p)
                c.drawLine(m.x - 0.2f, m.y, m.x + 0.2f, m.y, p)
                p.style = Paint.Style.FILL
                if (m.progress > 0f) progressRing(c, m.x, m.y, m.progress, 0xFFFF6A3A.toInt())
            }
        }
        for (tr in cv.trucks) {
            if (!cv.onMap(tr)) continue
            c.save()
            c.translate(tr.x, tr.y)
            c.rotate(deg(tr.heading))
            p.color = 0x55000000
            c.drawRoundRect(-2.1f, -0.85f, 2.5f, 1.15f, 0.3f, 0.3f, p)
            val wreck = tr.destroyed
            when (tr.kind) {
                com.breachline.game.core.TruckKind.ARMOURED -> {
                    p.color = if (wreck) 0xFF26262A.toInt() else 0xFF4A4F4A.toInt()
                    c.drawRoundRect(-2.2f, -1.0f, 2.2f, 1.0f, 0.25f, 0.25f, p)
                    p.color = if (wreck) 0xFF1A1A1C.toInt() else 0xFF5B615A.toInt()
                    c.drawRect(-2.0f, -0.8f, 0.9f, 0.8f, p)
                    // Armour plates and the back doors.
                    p.color = 0x33000000
                    for (k in 0 until 4) c.drawRect(-1.9f + k * 0.7f, -0.8f, -1.86f + k * 0.7f, 0.8f, p)
                    p.color = 0xFF2E3230.toInt()
                    c.drawRect(-2.2f, -0.6f, -2.05f, 0.6f, p)
                }
                else -> {
                    p.color = if (wreck) 0xFF2A2622.toInt() else 0xFF4E5A3A.toInt()
                    c.drawRoundRect(-2.2f, -0.9f, 0.8f, 0.9f, 0.2f, 0.2f, p)
                    // Canvas over the back, ribbed.
                    p.color = if (wreck) 0xFF1F1C19.toInt() else 0xFF6B7350.toInt()
                    c.drawRect(-2.1f, -0.8f, 0.7f, 0.8f, p)
                    p.color = 0x22000000
                    for (k in 0 until 5) c.drawRect(-1.9f + k * 0.55f, -0.8f, -1.85f + k * 0.55f, 0.8f, p)
                }
            }
            // The cab, its windscreen, the headlights.
            p.color = if (wreck) 0xFF1E1E20.toInt() else 0xFF3F4A35.toInt()
            c.drawRoundRect(0.9f, -0.85f, 2.2f, 0.85f, 0.25f, 0.25f, p)
            p.color = if (wreck) 0xFF101012.toInt() else 0xFF20323E.toInt()
            c.drawRect(1.7f, -0.7f, 1.95f, 0.7f, p)
            if (!wreck) {
                p.color = 0xFFFFF2C0.toInt()
                c.drawCircle(2.2f, -0.6f, 0.08f, p); c.drawCircle(2.2f, 0.6f, 0.08f, p)
            }
            c.restore()
        }
        if (cv.cargoProgress > 0f && !cv.cargoSecured) progressRing(c, cv.doorX, cv.doorY, cv.cargoProgress, 0xFFE8C547.toInt())
    }

    /**
     * The snowstorm: snow drifting down all the time, and in a whiteout a wall of white everywhere but
     * a few metres round you.
     */
    private fun drawSnow(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val tm = w.time
        val n = ((r - l) * (b - t) / 6f).toInt().coerceIn(40, 260)
        p.color = 0xCCFFFFFF.toInt()
        val bz = w.blizzard
        for (k in 0 until n) {
            val h1 = (k * 0.6180339f) % 1f
            val h2 = (k * 0.7548776f + 0.31f) % 1f
            val x = l + ((h1 + tm * (0.02f + bz * 0.12f)) % 1f) * (r - l)
            val y = t + ((h2 + tm * (0.05f + h1 * 0.04f)) % 1f) * (b - t)
            c.drawCircle(x, y, 0.035f + h1 * 0.03f, p)
        }
        if (bz <= 0.01f) return
        val pl = w.player
        val layer = c.saveLayer(l, t, r, b, null)
        c.drawColor(((0xE0 * bz).toInt() shl 24) or 0xE8EEF3)
        lightAt(c, pl.x, pl.y, World.BLIZZARD_SIGHT + 2f, 0.95f)
        c.restoreToCount(layer)
    }

    /** Is the room behind opening [o] lit (its fuse box live)? */
    private fun roomLit(w: World, o: com.breachline.game.core.Roofs.Opening): Boolean {
        val ix = o.x - o.dx
        val iy = o.y - o.dy
        if (!w.map.inBounds(ix, iy)) return false
        val c = w.power.circuit[iy * w.map.w + ix]
        return c >= 0 && w.power.boxes[c].live
    }

    /**
     * The way in to a roofed building, seen from above: a step outside each door, and light from a lit
     * room spilling out of its doors and windows onto the ground.
     */
    private fun drawOpenings(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        for (o in w.roofs.openings) {
            if (o.x + 2 < l || o.x - 2 > r || o.y + 2 < t || o.y - 2 > b) continue
            val a = roofAlpha.getOrElse(o.building) { 0f }
            if (a <= 0.01f) continue
            val tile = w.map.tile(o.x, o.y)
            // The middle of the opening's outside edge.
            val ex = o.x + 0.5f + o.dx * 0.5f
            val ey = o.y + 0.5f + o.dy * 0.5f
            if (tile == Tile.DOOR) {
                // A worn step in front of the door.
                p.color = 0xFF8E8778.toInt(); p.alpha = (200 * a).toInt()
                val sx = ex + o.dx * 0.18f
                val sy = ey + o.dy * 0.18f
                if (o.dx == 0) c.drawRect(sx - 0.45f, sy - 0.16f, sx + 0.45f, sy + 0.16f, p)
                else c.drawRect(sx - 0.16f, sy - 0.45f, sx + 0.16f, sy + 0.45f, p)
                p.alpha = 255
            }
            if (tile == Tile.THIN_WALL || !roomLit(w, o)) continue
            // Warm light falling out onto the ground.
            val rad = if (tile == Tile.WINDOW) 1.4f else 2.2f
            val gx = ex + o.dx * 0.1f
            val gy = ey + o.dy * 0.1f
            placeLight(gx, gy, rad)
            warm.colorFilter = LAMP_TINT
            warm.alpha = ((if (w.level.night) 110 else 55) * a).toInt()
            c.save()
            // Only on the outside.
            when {
                o.dy < 0 -> c.clipRect(gx - rad, gy - rad, gx + rad, gy)
                o.dy > 0 -> c.clipRect(gx - rad, gy, gx + rad, gy + rad)
                o.dx < 0 -> c.clipRect(gx - rad, gy - rad, gx, gy + rad)
                else -> c.clipRect(gx, gy - rad, gx + rad, gy + rad)
            }
            c.drawCircle(gx, gy, rad, warm)
            c.restore()
            warm.colorFilter = null
        }
    }

    private fun drawDoor(c: Canvas, d: Door) {
        if (d.destroyed) {
            // Burnt or blown off: a few charred bits left in the frame.
            p.color = 0xFF2A2420.toInt()
            if (d.horizontal) {
                c.drawRect(d.x.toFloat(), d.y + 0.43f, d.x + 0.18f, d.y + 0.57f, p)
                c.drawRect(d.x + 0.86f, d.y + 0.43f, d.x + 1f, d.y + 0.57f, p)
            } else {
                c.drawRect(d.x + 0.43f, d.y.toFloat(), d.x + 0.57f, d.y + 0.18f, p)
                c.drawRect(d.x + 0.43f, d.y + 0.86f, d.x + 0.57f, d.y + 1f, p)
            }
            return
        }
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
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.06f
            tmpRect.set(x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f)
            c.drawArc(tmpRect, -90f, 360f * w.intelProgress, false, p)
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
            DecalKind.SPLINTERS -> {
                c.save(); c.translate(d.x, d.y); c.rotate(deg(d.rot))
                p.color = 0xFF6A5132.toInt()
                for (k in 0 until 6) {
                    val a = k * 1.1f
                    c.save(); c.rotate(deg(a) * 1.7f)
                    c.drawRect(-d.size * 0.4f, -0.025f, -d.size * 0.4f + 0.18f + (k % 3) * 0.06f, 0.025f, p)
                    c.restore()
                }
                c.restore()
            }
            DecalKind.GLASS -> {
                p.color = 0x99CFE6F0.toInt()
                val h = d.x * 9.1f + d.y * 4.3f
                for (k in 0 until 7) {
                    val gx = d.x + sin(h + k * 2.1f) * d.size * 0.5f
                    val gy = d.y + cos(h * 1.3f + k * 1.7f) * d.size * 0.5f
                    c.drawRect(gx, gy, gx + 0.04f, gy + 0.025f, p)
                }
            }
        }
    }

    /** What's on the ground: charred floor, spilled fuel. */
    private fun drawGround(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val mp = w.map
        val ch = w.chem
        val x0 = max(0, l.toInt()); val x1 = min(mp.w - 1, r.toInt() + 1)
        val y0 = max(0, t.toInt()); val y1 = min(mp.h - 1, b.toInt() + 1)
        for (y in y0..y1) for (x in x0..x1) {
            val i = y * mp.w + x
            if (ch.burnt[i] > 0f) {
                p.color = Color.argb((170 * ch.burnt[i]).toInt(), 18, 14, 12)
                c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, p)
            }
            if (ch.oil[i] > 0.02f) {
                // A dark, glossy slick with a rainbow sheen.
                val a = min(1f, ch.oil[i] * 1.5f)
                p.color = Color.argb((150 * a).toInt(), 24, 20, 26)
                val h = x * 3.7f + y * 1.9f
                c.drawCircle(x + 0.5f + sin(h) * 0.12f, y + 0.5f + cos(h) * 0.12f, 0.42f + 0.12f * a, p)
                p.color = Color.argb((50 * a).toInt(), 120, 90, 200)
                c.drawCircle(x + 0.38f, y + 0.4f, 0.16f, p)
            }
        }
    }

    /** Flames on burning tiles, flickering, with a warm glow around them. */
    private fun drawFire(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val mp = w.map
        val ch = w.chem
        if (ch.burningTiles == 0) return
        val x0 = max(0, l.toInt()); val x1 = min(mp.w - 1, r.toInt() + 1)
        val y0 = max(0, t.toInt()); val y1 = min(mp.h - 1, b.toInt() + 1)
        for (y in y0..y1) for (x in x0..x1) {
            val f = ch.fire[y * mp.w + x]
            if (f <= 0f) continue
            p.color = 0xFFFF8A2A.toInt(); p.alpha = (50 * f).toInt()
            c.drawCircle(x + 0.5f, y + 0.5f, 1.1f, p)
            for (k in 0 until 3) {
                val ph = w.time * (7f + k * 3f) + x * 1.3f + y * 2.1f + k * 2f
                val fx = x + 0.25f + k * 0.25f + sin(ph) * 0.07f
                val fy = y + 0.3f + ((k * 0.37f + w.time * 0.9f + x * 0.13f) % 1f) * 0.45f
                val size = (0.2f + 0.08f * sin(ph * 1.7f)) * (0.5f + f * 0.6f)
                p.color = 0xFFFF6A1A.toInt(); p.alpha = (210 * f).toInt()
                c.drawCircle(fx, fy, size, p)
                p.color = 0xFFFFD27A.toInt(); p.alpha = (230 * f).toInt()
                c.drawCircle(fx, fy + size * 0.2f, size * 0.5f, p)
            }
        }
        p.alpha = 255
    }

    private fun drawSmoke(c: Canvas, w: World) {
        for (s in w.chem.smokes) {
            val r = s.radius
            if (r <= 0.05f) continue
            for (k in 0 until 7) {
                val a = k * 0.9f + w.time * 0.15f
                val off = if (k == 0) 0f else r * 0.45f
                p.color = 0xFFC9CCC9.toInt(); p.alpha = (150 * s.density).toInt()
                c.drawCircle(s.x + cos(a) * off, s.y + sin(a) * off, r * (if (k == 0) 0.75f else 0.55f), p)
            }
        }
        p.alpha = 255
    }

    private fun drawProp(c: Canvas, pr: com.breachline.game.core.Prop, time: Float) {
        c.save()
        c.translate(pr.x, pr.y)
        p.color = 0x50000000
        c.drawCircle(0.06f, 0.08f, pr.radius * 1.05f, p)
        when (pr.kind) {
            com.breachline.game.core.PropKind.BARREL -> {
                // A red fuel drum seen from above: rim, lid and bung.
                val hot = pr.heat
                p.color = if (hot > 0f) Color.rgb(170 + (85 * hot).toInt(), 40 + (60 * hot).toInt(), 30) else 0xFFA8261E.toInt()
                c.drawCircle(0f, 0f, pr.radius, p)
                p.color = 0xFF7A1A14.toInt()
                c.drawCircle(0f, 0f, pr.radius * 0.8f, p)
                p.color = 0xFFC23A2E.toInt()
                c.drawCircle(-0.03f, -0.03f, pr.radius * 0.66f, p)
                c.rotate(deg(pr.rot))
                p.color = 0xFF2A2A2A.toInt()
                c.drawCircle(pr.radius * 0.4f, 0f, 0.045f, p)
                p.color = 0xFFF0D040.toInt()
                c.drawRect(-0.1f, -0.025f, 0.06f, 0.025f, p)
            }
            com.breachline.game.core.PropKind.GAS -> {
                // A gas bottle lying on its side, pointing the way it's rotated (and flying when the valve's gone).
                c.rotate(deg(if (pr.rocket > 0f) pr.rocketDir else pr.rot))
                p.color = 0xFF2F6DB3.toInt()
                c.drawRoundRect(-0.32f, -pr.radius, 0.22f, pr.radius, pr.radius, pr.radius, p)
                p.color = 0xFF4A8AD0.toInt()
                c.drawRoundRect(-0.28f, -pr.radius * 0.6f, 0.16f, -pr.radius * 0.1f, 0.05f, 0.05f, p)
                p.color = 0xFF9A9A9A.toInt()
                c.drawRect(0.2f, -0.05f, 0.3f, 0.05f, p)
                if (pr.rocket > 0f) {
                    p.color = 0xFFFFFFFF.toInt(); p.alpha = 200
                    c.drawCircle(0.34f, 0f, 0.06f + 0.03f * sin(time * 50f), p)
                    p.alpha = 255
                }
            }
            com.breachline.game.core.PropKind.BOX -> {
                c.rotate(deg(pr.rot))
                val r0 = pr.radius * 0.9f
                p.color = 0xFF8A6A42.toInt()
                c.drawRect(-r0, -r0, r0, r0, p)
                p.color = 0xFF6A5132.toInt()
                p.strokeWidth = 0.04f
                c.drawLine(-r0, -r0, r0, r0, p)
                c.drawLine(r0, -r0, -r0, r0, p)
                p.style = Paint.Style.STROKE
                c.drawRect(-r0 + 0.02f, -r0 + 0.02f, r0 - 0.02f, r0 - 0.02f, p)
                p.style = Paint.Style.FILL
                if (pr.hp < 30f) {
                    p.color = 0xFF2A2018.toInt()
                    c.drawRect(-0.05f, -0.12f, 0.02f, 0.1f, p)
                }
            }
        }
        c.restore()
    }

    /** The radio set (the optional target): a green box with an antenna, dead and smoking once cut. */
    /** Fuse boxes on the walls, cables on the floor, and the water they've made live. */
    private fun drawPower(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val pw = w.power
        val m = w.map
        for (i in m.wires) {
            val x = i % m.w
            val y = i / m.w
            if (x + 1 < l || x > r || y + 1 < t || y > b) continue
            // The cable runs on to the next bit of cable, or into the water.
            p.strokeCap = Paint.Cap.ROUND
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val ni = (y + dy) * m.w + (x + dx)
                // ...or back into the wall it comes out of.
                if (!m.inBounds(x + dx, y + dy) || (ni !in m.wires && m.tiles[ni] != Tile.PUDDLE && !m.tiles[ni].blocksMove)) continue
                val ex = x + 0.5f + dx * 0.55f
                val ey = y + 0.5f + dy * 0.55f
                p.color = 0xFF111111.toInt(); p.strokeWidth = 0.07f
                c.drawLine(x + 0.5f, y + 0.5f, ex, ey, p)
                p.color = 0xFF3A3A3A.toInt(); p.strokeWidth = 0.025f
                c.drawLine(x + 0.5f, y + 0.48f, ex, ey - 0.02f, p)
            }
            p.color = 0xFF111111.toInt()
            c.drawCircle(x + 0.5f, y + 0.5f, 0.06f, p)
            // Bare copper at the end, crackling while it's live.
            p.color = 0xFFC87A3A.toInt()
            c.drawCircle(x + 0.5f, y + 0.5f, 0.03f, p)
            if (pw.shocking[i] && sin(w.time * 37f + i) > 0.6f) {
                p.color = 0xCC9FD8FF.toInt()
                c.drawCircle(x + 0.5f, y + 0.5f, 0.12f, p)
            }
        }
        if (pw.anyShocking) {
            // Live water: a cold blue shimmer that flickers.
            for (ty in t.toInt().coerceAtLeast(0)..b.toInt().coerceAtMost(m.h - 1)) for (tx in l.toInt().coerceAtLeast(0)..r.toInt().coerceAtMost(m.w - 1)) {
                val i = ty * m.w + tx
                if (!pw.shocking[i] || m.tiles[i] != Tile.PUDDLE) continue
                val f = 0.5f + 0.5f * sin(w.time * 23f + tx * 1.7f + ty * 2.3f)
                p.color = 0x5FB8E4FF
                p.alpha = (80 + 90 * f).toInt()
                c.drawRect(tx + 0.1f, ty + 0.1f, tx + 0.9f, ty + 0.9f, p)
                p.alpha = 255
                if (f > 0.7f) {
                    p.color = 0xFFE8F6FF.toInt(); p.strokeWidth = 0.02f
                    c.drawLine(tx + 0.25f, ty + 0.4f, tx + 0.5f, ty + 0.55f, p)
                    c.drawLine(tx + 0.5f, ty + 0.55f, tx + 0.7f, ty + 0.45f, p)
                }
            }
        }
        for (box in pw.boxes) {
            if (box.x + 1 < l || box.x - 1 > r || box.y + 1 < t || box.y - 1 > b) continue
            // On the wall beside its tile.
            val bx = floor(box.x).toInt()
            val by = floor(box.y).toInt()
            var ox = 0f
            var oy = 0f
            for ((dx, dy) in listOf(0 to -1, -1 to 0, 1 to 0, 0 to 1)) if (m.blocks(bx + dx, by + dy, Block.MOVE)) { ox = dx * 0.36f; oy = dy * 0.36f; break }
            val x = box.x + ox
            val y = box.y + oy
            p.color = 0x55000000
            c.drawRect(x - 0.17f + 0.04f, y - 0.13f + 0.05f, x + 0.17f + 0.04f, y + 0.13f + 0.05f, p)
            p.color = if (box.broken) 0xFF3A3632.toInt() else 0xFF7D838A.toInt()
            c.drawRect(x - 0.17f, y - 0.13f, x + 0.17f, y + 0.13f, p)
            p.color = if (box.broken) 0xFF24211E.toInt() else 0xFF5E646B.toInt()
            c.drawRect(x - 0.13f, y - 0.09f, x + 0.13f, y + 0.09f, p)
            // A yellow warning flash on the door.
            p.color = 0xFFE8C547.toInt()
            c.drawRect(x - 0.04f, y - 0.06f, x + 0.04f, y + 0.0f, p)
            p.color = when {
                box.broken -> if (sin(w.time * 19f) > 0.7f) 0xFFFFE6A0.toInt() else 0xFF2A2A2A.toInt()
                box.on -> 0xFF5CFF6A.toInt()
                else -> 0xFFFF4030.toInt()
            }
            c.drawCircle(x + 0.1f, y + 0.07f, 0.025f, p)
            if (box.progress > 0f && box.live) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 0.06f
                p.color = 0xFFE8C547.toInt()
                tmpRect.set(box.x - 0.45f, box.y - 0.45f, box.x + 0.45f, box.y + 0.45f)
                c.drawArc(tmpRect, -90f, 360f * box.progress, false, p)
                p.style = Paint.Style.FILL
            }
        }
    }

    /** Alarm panels on the walls, and keycards lying about (see [com.breachline.game.core.Facility]). */
    private fun drawFacility(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val fc = w.facility
        if (!fc.active) return
        val m = w.map
        for (pn in fc.panels) {
            if (pn.x + 1 < l || pn.x - 1 > r || pn.y + 1 < t || pn.y - 1 > b) continue
            val bx = floor(pn.x).toInt()
            val by = floor(pn.y).toInt()
            var ox = 0f
            var oy = 0f
            for ((dx, dy) in listOf(0 to -1, -1 to 0, 1 to 0, 0 to 1)) if (m.blocks(bx + dx, by + dy, Block.MOVE)) { ox = dx * 0.36f; oy = dy * 0.36f; break }
            val x = pn.x + ox
            val y = pn.y + oy
            p.color = 0x55000000
            c.drawRect(x - 0.15f + 0.04f, y - 0.15f + 0.05f, x + 0.15f + 0.04f, y + 0.15f + 0.05f, p)
            p.color = if (pn.broken) 0xFF3A3632.toInt() else 0xFFB8231A.toInt()
            c.drawRect(x - 0.15f, y - 0.15f, x + 0.15f, y + 0.15f, p)
            // The big button, lit and blinking while someone holds it.
            val pressing = pn.press > 0.01f
            p.color = when {
                pn.broken -> if (sin(w.time * 17f) > 0.75f) 0xFFFFE6A0.toInt() else 0xFF241E1C.toInt()
                pressing && sin(w.time * 20f) > 0f -> 0xFFFFF0C0.toInt()
                else -> 0xFFFF5A48.toInt()
            }
            c.drawCircle(x, y, 0.08f, p)
            if (pressing && !pn.broken) progressRing(c, pn.x, pn.y, pn.press, 0xFFFF4A3A.toInt())
        }
        // Cameras: a box on the wall and the faint cone it's watching (redder as it picks someone up).
        for (cam in fc.cameras) {
            if (cam.x + 12 < l || cam.x - 12 > r || cam.y + 12 < t || cam.y - 12 > b) continue
            val live = !cam.broken && !fc.cctv && !fc.blackout
            if (live) {
                val reach = com.breachline.game.core.Facility.CAMERA_RANGE
                val half = com.breachline.game.core.Facility.CAMERA_HALF
                camPath.reset()
                camPath.moveTo(cam.x, cam.y)
                val n = 10
                for (k in 0..n) {
                    val ang = cam.angle - half + 2f * half * k / n
                    val d = m.castRay(cam.x, cam.y, cos(ang), sin(ang), reach, Block.SIGHT)
                    camPath.lineTo(cam.x + cos(ang) * d, cam.y + sin(ang) * d)
                }
                camPath.close()
                p.color = if (cam.seeing > 0f) 0xFFFF4A3A.toInt() else 0xFFFFE6C0.toInt()
                p.alpha = (26 + 60 * cam.seeing).toInt()
                c.drawPath(camPath, p)
                p.alpha = 255
            }
            c.save()
            c.rotate(deg(cam.angle), cam.x, cam.y)
            p.color = 0x55000000
            c.drawRect(cam.x - 0.12f + 0.03f, cam.y - 0.08f + 0.04f, cam.x + 0.2f + 0.03f, cam.y + 0.08f + 0.04f, p)
            p.color = if (cam.broken) 0xFF2E2B28.toInt() else 0xFFCED3D8.toInt()
            c.drawRect(cam.x - 0.12f, cam.y - 0.08f, cam.x + 0.2f, cam.y + 0.08f, p)
            p.color = 0xFF1A1C1F.toInt()
            c.drawRect(cam.x + 0.16f, cam.y - 0.06f, cam.x + 0.24f, cam.y + 0.06f, p)
            p.color = if (live) (if (sin(w.time * 6f) > 0f) 0xFFFF3A2A.toInt() else 0xFF5A1A14.toInt()) else 0xFF333333.toInt()
            c.drawCircle(cam.x - 0.05f, cam.y, 0.03f, p)
            c.restore()
        }
        if (fc.changing > 0f) progressRing(c, w.player.x, w.player.y, fc.changing, 0xFF8CC8FF.toInt())
        for (d in fc.drops) {
            if (d.taken || d.x !in l..r || d.y !in t..b) continue
            drawCard(c, d.x, d.y, d.card, 0.3f + 0.05f * sin(w.time * 3f))
        }
    }

    /**
     * The silo: the missile down the well, the warhead on its gantry with its four panels (numbered
     * once you know the order), the code's pages, the trucks you're disabling, and the gas.
     */
    private fun drawSilo(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val s = w.silo
        if (!s.active) return
        // The missile, seen from above down the well: a pale nose, fins, the shadow of the shaft.
        val mx = s.wx + 11f
        val my = s.wy
        if (mx + 6 > l && mx - 6 < r && my + 6 > t && my - 6 < b) {
            p.color = 0x66000000
            c.drawCircle(mx + 0.3f, my + 0.4f, 2.4f, p)
            p.color = 0xFF8C949B.toInt()
            for (k in 0 until 4) {
                c.save(); c.rotate(45f + k * 90f, mx, my)
                c.drawRect(mx - 0.25f, my - 3.2f, mx + 0.25f, my - 1.8f, p)
                c.restore()
            }
            p.color = 0xFFDCE1E5.toInt()
            c.drawCircle(mx, my, 2.0f, p)
            p.color = 0xFFC2C9CE.toInt()
            c.drawCircle(mx, my, 1.4f, p)
            p.color = if (s.state == com.breachline.game.core.SiloState.SAFE) 0xFF5A6066.toInt() else 0xFFE34A3A.toInt()
            c.drawCircle(mx, my, 0.6f, p)
        }
        if (s.wx + 4 > l && s.wx - 4 < r && s.wy + 4 > t && s.wy - 4 < b) {
            // The gantry and the warhead on it.
            p.color = 0xFF3C4248.toInt()
            c.drawRect(s.wx - 0.9f, s.wy - 0.9f, s.wx + 0.9f, s.wy + 0.9f, p)
            p.color = 0xFFE3B32A.toInt()
            c.drawRect(s.wx - 0.9f, s.wy - 0.9f, s.wx + 0.9f, s.wy - 0.78f, p)
            c.drawRect(s.wx - 0.9f, s.wy + 0.78f, s.wx + 0.9f, s.wy + 0.9f, p)
            p.color = 0xFF9AA2A9.toInt()
            c.drawCircle(s.wx, s.wy, 0.62f, p)
            p.color = if (s.state == com.breachline.game.core.SiloState.SAFE) 0xFF4A5056.toInt() else 0xFFB8C0C6.toInt()
            c.drawCircle(s.wx, s.wy, 0.42f, p)
            // The arming light.
            if (s.state == com.breachline.game.core.SiloState.ARMING) {
                p.color = if (sin(w.time * 9f) > 0f) 0xFFFF3A2A.toInt() else 0xFF601810.toInt()
                c.drawCircle(s.wx, s.wy, 0.14f, p)
            }
            for (i in 0..3) {
                val (px, py) = s.panels[i]
                p.color = if (s.opened[i]) 0xFF5CD66A.toInt() else 0xFF2A2E33.toInt()
                c.drawRect(px - 0.22f, py - 0.22f, px + 0.22f, py + 0.22f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 0.04f; p.color = 0xFFE3B32A.toInt()
                c.drawRect(px - 0.22f, py - 0.22f, px + 0.22f, py + 0.22f, p)
                p.style = Paint.Style.FILL
                if (s.state != com.breachline.game.core.SiloState.SAFE) {
                    val place = s.knownPlace(i)
                    labelPaint.textSize = 0.32f
                    labelPaint.color = if (place != null) 0xFFFFFFFF.toInt() else 0x99FFFFFF.toInt()
                    c.drawText(place?.toString() ?: "?", px, py + 0.11f, labelPaint)
                }
                if (s.progress[i] > 0f) progressRing(c, px, py, s.progress[i], 0xFFE3B32A.toInt())
            }
        }
        for (d in s.docs) {
            if (d.taken || d.x !in l..r || d.y !in t..b) continue
            p.color = 0x55000000
            c.drawRect(d.x - 0.18f + 0.03f, d.y - 0.24f + 0.04f, d.x + 0.18f + 0.03f, d.y + 0.24f + 0.04f, p)
            p.color = 0xFFF2EEE2.toInt()
            c.drawRect(d.x - 0.18f, d.y - 0.24f, d.x + 0.18f, d.y + 0.24f, p)
            p.color = 0xFF6A6A70.toInt()
            for (k in 0 until 4) c.drawRect(d.x - 0.12f, d.y - 0.15f + k * 0.08f, d.x + 0.12f, d.y - 0.13f + k * 0.08f, p)
            p.color = 0xFFE34A3A.toInt()
            c.drawRect(d.x + 0.06f, d.y + 0.12f, d.x + 0.14f, d.y + 0.2f, p)
        }
        for (tr in s.trucks) if (tr.progress > 0f && !tr.disabled) progressRing(c, w.player.x, w.player.y, tr.progress, 0xFFE3B32A.toInt())
        // The gas: a yellow-green haze, shifting, over every tile it's reached.
        if (s.state == com.breachline.game.core.SiloState.SAFE) {
            val m = w.map
            val x0 = max(0, floor(l).toInt()); val x1 = min(m.w - 1, floor(r).toInt())
            val y0 = max(0, floor(t).toInt()); val y1 = min(m.h - 1, floor(b).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                if (!s.gas[y * m.w + x]) continue
                val f = 0.5f + 0.5f * sin(w.time * 1.3f + x * 0.7f + y * 0.9f)
                p.color = 0xFFC6E04A.toInt()
                p.alpha = (125 + 55 * f).toInt()
                c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, p)
            }
            p.alpha = 255
        }
    }

    /** A keycard: a small coloured card with a stripe and a chip. */
    private fun drawCard(c: Canvas, x: Float, y: Float, card: com.breachline.game.core.Card, s: Float) {
        p.color = 0x66000000
        c.drawRoundRect(x - s * 0.5f + 0.03f, y - s * 0.32f + 0.04f, x + s * 0.5f + 0.03f, y + s * 0.32f + 0.04f, s * 0.08f, s * 0.08f, p)
        p.color = card.color
        c.drawRoundRect(x - s * 0.5f, y - s * 0.32f, x + s * 0.5f, y + s * 0.32f, s * 0.08f, s * 0.08f, p)
        p.color = 0xCCFFFFFF.toInt()
        c.drawRect(x - s * 0.5f, y - s * 0.12f, x + s * 0.5f, y - s * 0.02f, p)
        p.color = 0xFFE8D27A.toInt()
        c.drawRect(x - s * 0.36f, y + s * 0.05f, x - s * 0.16f, y + s * 0.22f, p)
    }

    /**
     * Rooms with the power cut are dim (not black: you can still see what's there), and guards in them
     * sweep flashlight beams that show where they're looking.
     */
    private fun drawDarkness(c: Canvas, w: World, l: Float, r: Float, t: Float, b: Float) {
        val pw = w.power
        val m = w.map
        if (pw.boxes.none { !it.live }) return
        p.color = DARK
        for (ty in t.toInt().coerceAtLeast(0)..b.toInt().coerceAtMost(m.h - 1)) {
            var tx = l.toInt().coerceAtLeast(0)
            val end = r.toInt().coerceAtMost(m.w - 1)
            while (tx <= end) {
                if (!pw.darkAt(ty * m.w + tx)) { tx++; continue }
                // Runs of dark tiles in one rectangle.
                val start = tx
                while (tx <= end && pw.darkAt(ty * m.w + tx)) tx++
                c.drawRect(start.toFloat(), ty.toFloat(), tx.toFloat(), ty + 1f, p)
            }
        }
        // Your own light in a dark room.
        val pl = w.player
        if (pl.lightOn && pl.active && pw.dark(pl.x, pl.y)) {
            beam.rewind()
            beam.moveTo(pl.x, pl.y)
            val half = rad(24f)
            for (k in 0..10) {
                val ang = pl.facing - half + 2f * half * k / 10f
                val d = m.castRay(pl.x, pl.y, cos(ang), sin(ang), com.breachline.game.core.Power.DARK_SIGHT, Block.SIGHT)
                beam.lineTo(pl.x + cos(ang) * d, pl.y + sin(ang) * d)
            }
            beam.close()
            at(beamShader, pl.x, pl.y)
            c.drawPath(beam, beamPaint)
        }
        for (a in w.actors) {
            if (!a.alive || a.team == w.playerTeam || a.stunTimer > 0f || !pw.dark(a.x, a.y)) continue
            if (a.x !in l..r || a.y !in t..b) continue
            beam.rewind()
            beam.moveTo(a.x, a.y)
            val half = rad(24f)
            for (k in 0..10) {
                val ang = a.facing - half + 2f * half * k / 10f
                val dx = cos(ang)
                val dy = sin(ang)
                val d = m.castRay(a.x, a.y, dx, dy, com.breachline.game.core.Power.DARK_SIGHT, Block.SIGHT)
                beam.lineTo(a.x + dx * d, a.y + dy * d)
            }
            beam.close()
            at(beamShader, a.x, a.y)
            c.drawPath(beam, beamPaint)
        }
    }

    private val beam = Path()
    private val beamShader = RadialGradient(0f, 0f, com.breachline.game.core.Power.DARK_SIGHT,
        intArrayOf(0x88FFF1C8.toInt(), 0x44FFF1C8, 0x00FFF1C8), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = beamShader }

    private fun drawRadio(c: Canvas, w: World) {
        val x = w.map.radioX
        val y = w.map.radioY
        val up = w.radioUp
        if (up) {
            val pulse = 0.5f + 0.5f * sin(w.time * 4f)
            p.color = 0xFF8FD18F.toInt(); p.alpha = (30 + 40 * pulse).toInt()
            c.drawCircle(x, y, 0.5f, p)
            p.alpha = 255
        }
        p.color = 0xFF3E4A34.toInt()
        c.drawRect(x - 0.24f, y - 0.16f, x + 0.24f, y + 0.16f, p)
        p.color = 0xFF27301F.toInt()
        c.drawRect(x - 0.2f, y - 0.12f, x + 0.05f, y + 0.12f, p)
        p.color = if (up && (w.time * 2f).toInt() % 2 == 0) 0xFF7CFF6A.toInt() else 0xFF303030.toInt()
        c.drawCircle(x + 0.13f, y - 0.06f, 0.04f, p)
        p.color = 0xFF1A1A1A.toInt()
        p.strokeWidth = 0.025f
        c.drawLine(x + 0.18f, y - 0.1f, x + 0.36f, y - 0.42f, p)
        if (w.radioProgress > 0f && up) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 0.06f
            p.color = 0xFFE8C547.toInt()
            tmpRect.set(x - 0.45f, y - 0.45f, x + 0.45f, y + 0.45f)
            c.drawArc(tmpRect, -90f, 360f * w.radioProgress, false, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun teamColor(t: Team) = if (t == Team.BLUE) 0xFF3D8BFF.toInt() else 0xFFE5483B.toInt()

    private fun drawCorpse(c: Canvas, d: Decal) {
        val a = d.actor ?: return
        if (a.role == Role.DOG) {
            c.save(); c.translate(d.x, d.y); c.rotate(deg(d.rot) + 90f)
            drawDogBody(c, a, 0f, false, 0f)
            c.restore()
            return
        }
        val lk0 = a.disguise ?: a.look
        val col = intArrayOf(lk0.uniform, lk0.vest, if (lk0.headgear == 3) lk0.skin else lk0.helmet)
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

    /**
     * Someone who's down: lying there. On your side, a red ring running down as they bleed out, and a
     * green one filling as they're patched up.
     */
    private fun drawDowned(c: Canvas, w: World, a: Actor) {
        drawCorpse(c, Decal(a.x, a.y, a.facing, DecalKind.CORPSE, 1f, a))
        // A hostile down: just a man on the ground (no rings, nothing to tell you he's still breathing).
        if (a.team != w.playerTeam) return
        val pulse = 0.5f + 0.5f * sin(w.time * 6f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.05f
        p.color = 0xFFE5483B.toInt(); p.alpha = (120 + 100 * pulse).toInt()
        tmpRect.set(a.x - 0.55f, a.y - 0.55f, a.x + 0.55f, a.y + 0.55f)
        c.drawArc(tmpRect, -90f, 360f * (a.bleedOut / com.breachline.game.core.World.BLEED_OUT), false, p)
        p.style = Paint.Style.FILL
        p.alpha = 255
        if (a.reviveProgress > 0f) progressRing(c, a.x, a.y, a.reviveProgress, 0xFF5CD66A.toInt(), 0.68f)
    }

    private fun progressRing(c: Canvas, x: Float, y: Float, k: Float, color: Int, r: Float = 0.6f) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.07f
        p.color = color
        tmpRect.set(x - r, y - r, x + r, y + r)
        c.drawArc(tmpRect, -90f, 360f * k, false, p)
        p.style = Paint.Style.FILL
    }

    private fun shade(color: Int, amt: Int): Int {
        val r = (Color.red(color) + amt).coerceIn(0, 255)
        val g = (Color.green(color) + amt).coerceIn(0, 255)
        val b = (Color.blue(color) + amt).coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun drawActor(c: Canvas, a: Actor, alpha: Float) {
        val lk = a.disguise ?: a.look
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
        // The heavy is a size bigger than everyone else.
        if (a.role == Role.HEAVY) c.scale(1.15f, 1.15f)
        c.rotate(deg(a.facing))
        val sway = sin(a.walkPhase) * min(1f, a.speed / 3f) * 7f
        val crouch = if (a.crouching) 0.85f else 1f
        val hit = a.hitFlash > 0f

        // Weapon.
        val spec = a.weapon.spec
        val len = when (spec.cls) {
            WeaponClass.PISTOL -> 0.42f
            WeaponClass.SMG -> 0.55f
            WeaponClass.SHOTGUN -> 0.66f
            WeaponClass.RIFLE -> 0.68f
            WeaponClass.LMG -> 0.74f
            WeaponClass.SNIPER -> 0.82f
            WeaponClass.MELEE -> if (spec.range > 2f) 0.55f else 0.36f
        }
        val thick = when (spec.cls) { WeaponClass.SHOTGUN -> 0.055f; WeaponClass.LMG -> 0.06f; WeaponClass.MELEE -> 0.018f; else -> 0.04f }
        val reloadDip = if (a.reloading) -0.12f else 0f
        c.save()
        c.rotate(reloadDip * 57f)
        if (a.offDuty) {
            // Off duty: empty hands at the sides.
            p.color = lk.skin; p.alpha = al
            c.drawCircle(0.06f + sway * 0.004f, -0.25f, 0.055f, p)
            c.drawCircle(0.06f - sway * 0.004f, 0.25f, 0.055f, p)
        } else if (a.surrendered) {
            // Hands up and empty (or, tied, behind the back).
            p.color = lk.skin; p.alpha = al
            if (a.restrained) {
                c.drawCircle(-0.24f, -0.06f, 0.05f, p)
                c.drawCircle(-0.24f, 0.06f, 0.05f, p)
                p.color = 0xFFE8E2D0.toInt(); p.alpha = al
                c.drawRect(-0.27f, -0.02f, -0.21f, 0.02f, p)
            } else {
                c.drawCircle(0.04f, -0.27f, 0.055f, p)
                c.drawCircle(0.04f, 0.27f, 0.055f, p)
            }
        } else if (spec.melee) {
            // A knife blade.
            p.color = 0xFFC9CED4.toInt(); p.alpha = al
            c.drawRect(0.2f, 0.06f - thick, len, 0.06f + thick, p)
            p.color = 0xFF2A2A2A.toInt(); p.alpha = al
            c.drawRect(0.12f, 0.035f, 0.2f, 0.085f, p)
        } else {
            p.color = 0xFF1C1E21.toInt(); p.alpha = al
            c.drawRect(0.12f, 0.02f - thick, len, 0.02f + thick, p)
            if (spec.suppressed) c.drawRect(len - 0.02f, 0.02f - thick * 1.25f, len + 0.17f, 0.02f + thick * 1.25f, p)
            if (spec.scope) {
                p.color = 0xFF2C3036.toInt(); p.alpha = al
                c.drawRect(len * 0.35f, 0.02f - 0.035f, len * 0.62f, 0.02f + 0.035f, p)
            }
            if (spec.cls == WeaponClass.LMG) {
                p.color = 0xFF3A3F2E.toInt(); p.alpha = al
                c.drawRect(0.22f, 0.07f, 0.34f, 0.17f, p)
            }
        }
        if (!a.surrendered) {
            p.color = lk.skin; p.alpha = al
            c.drawCircle(0.2f, 0.08f, 0.055f, p)
            c.drawCircle(len * 0.7f, 0.03f, 0.05f, p)
        }
        if (a.muzzleFlash > 0f && !spec.melee && !a.surrendered) {
            val tip = len + if (spec.suppressed) 0.17f else 0f
            p.color = 0xFFFFE6A0.toInt(); p.alpha = al
            c.drawCircle(tip + 0.1f, 0.02f, if (spec.suppressed) 0.05f else 0.12f, p)
            p.color = 0xFFFFFFFF.toInt(); p.alpha = al
            c.drawCircle(tip + 0.07f, 0.02f, if (spec.suppressed) 0.03f else 0.06f, p)
        }
        c.restore()

        // Shoulders, swaying as they walk.
        c.save()
        c.rotate(sway)
        val heavy = a.role == Role.HEAVY
        val sw = when { heavy -> 0.37f; a.role == Role.SHOTGUNNER -> 0.34f; else -> 0.3f }
        if (lk.backpack) {
            p.color = if (hit) Color.WHITE else shade(lk.vest, -12); p.alpha = al
            c.drawRoundRect(-0.3f, -0.17f, -0.1f, 0.17f, 0.06f, 0.06f, p)
        }
        // Chunky and a little blocky: square-ish shoulders, a big square-ish head.
        p.color = if (hit) Color.WHITE else lk.uniform; p.alpha = al
        c.drawRoundRect(-0.16f * crouch, -sw * crouch, 0.12f * crouch, sw * crouch, 0.06f, 0.06f, p)
        p.color = if (hit) Color.WHITE else shade(lk.uniform, -14); p.alpha = al
        c.drawRect(-0.16f * crouch, -sw * crouch, -0.1f * crouch, sw * crouch, p)
        p.color = if (hit) Color.WHITE else lk.vest; p.alpha = al
        c.drawRoundRect(-0.12f, -0.17f, 0.1f, 0.17f, 0.035f, 0.035f, p)
        if (heavy) {
            // Armour plates over the chest and shoulders (gone once they're shot off).
            if (a.armor > 0f) {
                p.color = if (hit) Color.WHITE else 0xFF3A4048.toInt(); p.alpha = al
                c.drawRoundRect(-0.16f, -0.24f, 0.15f, 0.24f, 0.07f, 0.07f, p)
                p.color = 0xFF545C66.toInt(); p.alpha = al
                c.drawRoundRect(-0.1f, -0.31f, 0.06f, -0.2f, 0.04f, 0.04f, p)
                c.drawRoundRect(-0.1f, 0.2f, 0.06f, 0.31f, 0.04f, 0.04f, p)
                p.color = 0xFF23272D.toInt(); p.alpha = al
                c.drawRect(-0.02f, -0.2f, 0.01f, 0.2f, p)
            } else {
                p.color = 0xFF2A2D31.toInt(); p.alpha = al
                c.drawRect(-0.12f, -0.12f, 0.08f, -0.08f, p)
            }
        }
        // Team armbands on both shoulders.
        p.color = team; p.alpha = al
        c.drawRect(-0.07f, -sw * crouch, 0.05f, -sw * crouch + 0.08f, p)
        c.drawRect(-0.07f, sw * crouch - 0.08f, 0.05f, sw * crouch, p)
        // Wounds: a bloodied dressing on the shoulder, or on the hip for a leg.
        p.color = 0xFFB0302A.toInt(); p.alpha = al
        if (a.armWound) c.drawCircle(0.02f, sw * crouch - 0.04f, 0.045f, p)
        if (a.legWound) c.drawCircle(-0.15f, -0.12f, 0.045f, p)
        c.restore()

        // Head and headgear: rounded squares, a touch bigger than life, bobbing as they walk.
        val bob = 1f + 0.035f * kotlin.math.abs(sin(a.walkPhase)) * min(1f, a.speed / 3f)
        c.save()
        c.scale(bob, bob)
        val hs = 0.175f
        // Hair that shows from above: a ponytail or a bun behind, curls round the edge.
        p.color = if (hit) Color.WHITE else lk.hair; p.alpha = al
        when (lk.hairStyle) {
            2 -> c.drawRoundRect(-hs - 0.12f, -0.045f, -hs + 0.02f, 0.045f, 0.03f, 0.03f, p)
            3 -> c.drawRoundRect(-hs - 0.06f, -0.06f, -hs + 0.05f, 0.06f, 0.05f, 0.05f, p)
        }
        when (lk.headgear) {
            0 -> { // helmet
                p.color = if (hit) Color.WHITE else lk.helmet; p.alpha = al
                c.drawRoundRect(-hs, -hs, hs, hs, 0.07f, 0.07f, p)
                p.color = shade(lk.helmet, -18); p.alpha = al
                c.drawRect(-0.02f, -hs + 0.01f, 0.02f, hs - 0.01f, p)
                p.color = shade(lk.helmet, 14); p.alpha = al
                c.drawRect(hs - 0.05f, -hs + 0.03f, hs - 0.02f, hs - 0.03f, p)
            }
            1 -> { // cap with a brim facing forward
                p.color = lk.hair; p.alpha = al
                c.drawRoundRect(-hs + 0.01f, -hs + 0.01f, hs - 0.01f, hs - 0.01f, 0.06f, 0.06f, p)
                p.color = if (hit) Color.WHITE else lk.helmet; p.alpha = al
                c.drawRoundRect(-hs + 0.02f, -hs + 0.02f, hs - 0.03f, hs - 0.02f, 0.06f, 0.06f, p)
                c.drawRoundRect(0.07f, -0.1f, 0.24f, 0.1f, 0.03f, 0.03f, p)
            }
            2 -> { // beanie
                p.color = if (hit) Color.WHITE else shade(lk.uniform, -25); p.alpha = al
                c.drawRoundRect(-hs + 0.01f, -hs + 0.01f, hs - 0.01f, hs - 0.01f, 0.07f, 0.07f, p)
                p.color = shade(lk.uniform, -10); p.alpha = al
                c.drawRect(-0.06f, -0.04f, 0.0f, 0.04f, p)
            }
            else -> { // bare head: hair on top, a strip of face at the front
                p.color = lk.skin; p.alpha = al
                c.drawRoundRect(-hs + 0.01f, -hs + 0.01f, hs - 0.01f, hs - 0.01f, 0.06f, 0.06f, p)
                p.color = if (hit) Color.WHITE else lk.hair; p.alpha = al
                if (lk.hairStyle == 4) {
                    c.drawRoundRect(-hs, -hs, hs - 0.06f, hs, 0.06f, 0.06f, p)
                    for (i in -1..1) c.drawCircle(-0.04f + i * 0.0f, i * 0.12f, 0.06f, p)
                } else c.drawRoundRect(-hs + 0.01f, -hs + 0.02f, hs - 0.07f, hs - 0.02f, 0.05f, 0.05f, p)
            }
        }
        c.restore()
        if (heavy) {
            // A full helmet with a dark visor.
            p.color = if (hit) Color.WHITE else 0xFF2E3339.toInt(); p.alpha = al
            c.drawCircle(0f, 0f, 0.175f, p)
            p.color = 0xFF101317.toInt(); p.alpha = al
            c.drawRoundRect(0.05f, -0.12f, 0.17f, 0.12f, 0.05f, 0.05f, p)
            p.color = 0x55A8D8FF; p.alpha = (85 * alpha).toInt()
            c.drawRect(0.1f, -0.08f, 0.14f, -0.02f, p)
        }
        p.color = 0x30FFFFFF; p.alpha = (48 * alpha).toInt()
        c.drawCircle(-0.04f, -0.04f, 0.07f, p)
        c.restore()
        p.alpha = 255
    }

    /**
     * Hostiles off the screen that you need to know about: a marker on the edge pointing at each, red
     * for one who's onto you (flashing as he fires), yellow for one getting suspicious or spotted by
     * your squad, with how far away he is.
     */
    private fun drawThreatMarkers(c: Canvas, w: World, view: RectF) {
        if (w.threats.isEmpty()) return
        val d = density
        val cx = view.centerX()
        val cy = view.top + view.height() * 0.5f
        val inset = 26f * d
        val left = view.left + inset
        val right = view.right - inset
        val top = view.top + 70f * d
        val bottom = view.bottom - inset
        hud.textAlign = Paint.Align.CENTER
        hud.textSize = 10f * d
        for ((a, level) in w.threats) {
            val sx = cx + (a.x - camX - shakeX) * ppm
            val sy = cy + (a.y - camY - shakeY) * ppm
            if (sx in view.left..view.right && sy in view.top..view.bottom) {
                // On screen but inside a building: a pip on the roof where he is.
                if (level == 2 && covered(w, a.x, a.y)) {
                    val blink = a.muzzleFlash > 0f
                    p.color = 0xAA000000.toInt()
                    c.drawCircle(sx, sy, 9f * d, p)
                    p.color = 0xFFFF4A3A.toInt()
                    c.drawCircle(sx, sy, (if (blink) 7f else 5.5f) * d, p)
                }
                continue
            }
            // Along the line from the middle of the screen towards him, stopped at the edge.
            val dx = sx - cx
            val dy = sy - cy
            var k = 1f
            if (dx > 0f) k = min(k, (right - cx) / dx) else if (dx < 0f) k = min(k, (left - cx) / dx)
            if (dy > 0f) k = min(k, (bottom - cy) / dy) else if (dy < 0f) k = min(k, (top - cy) / dy)
            val mx = cx + dx * k
            val my = cy + dy * k
            val ang = atan2(dy, dx)
            val firing = a.muzzleFlash > 0f || (a.brain as? com.breachline.game.core.SniperBrain)?.let { it.lock > 0.6f } == true
            val col = if (level == 2) 0xFFFF4A3A.toInt() else 0xFFE8C547.toInt()
            val r = (if (firing) 15f else 12f) * d
            c.save()
            c.translate(mx, my)
            c.rotate(deg(ang))
            p.color = 0xAA000000.toInt()
            c.drawCircle(-r * 0.2f, 0f, r * 1.05f, p)
            p.color = col
            p.alpha = if (firing) 255 else 220
            threatArrow.rewind()
            threatArrow.moveTo(r, 0f); threatArrow.lineTo(-r * 0.6f, -r * 0.75f); threatArrow.lineTo(-r * 0.25f, 0f); threatArrow.lineTo(-r * 0.6f, r * 0.75f)
            threatArrow.close()
            c.drawPath(threatArrow, p)
            p.alpha = 255
            c.restore()
            hud.color = col
            val dist = dist(a.x, a.y, w.player.x, w.player.y).toInt()
            val tx = mx - kotlin.math.cos(ang) * 26f * d
            val ty = my - kotlin.math.sin(ang) * 26f * d + 4f * d
            c.drawText("${dist}m", tx, ty, hud)
        }
    }

    private val threatArrow = Path()

    /**
     * The way to the current step, in gold: over the spot when it's on screen, at the screen's edge
     * pointing to it when it isn't, with how far it is.
     */
    private fun drawWaypoint(c: Canvas, w: World, view: RectF) {
        if (w.practice) return
        val (gx, gy) = goalPoint(w) ?: return
        if (!w.player.alive || w.phase != Phase.PLAYING) return
        val d = density
        val cx = view.centerX()
        val cy = view.top + view.height() * 0.5f
        val sx = cx + (gx - camX - shakeX) * ppm
        val sy = cy + (gy - camY - shakeY) * ppm
        val metres = dist(gx, gy, w.player.x, w.player.y).toInt()
        val gold = 0xFFE8C547.toInt()
        val pulse = 1f + 0.12f * sin(w.time * 4f)
        hud.textAlign = Paint.Align.CENTER
        hud.textSize = 10.5f * d
        val inset = 46f * d
        val onScreen = sx in view.left + inset..view.right - inset && sy in view.top + inset..view.bottom - inset
        if (onScreen) {
            if (metres < 3) return
            // A diamond hanging over the spot, and the distance under it.
            val r = 9f * d * pulse
            val y = sy - 26f * d
            threatArrow.rewind()
            threatArrow.moveTo(sx, y - r); threatArrow.lineTo(sx + r * 0.75f, y); threatArrow.lineTo(sx, y + r); threatArrow.lineTo(sx - r * 0.75f, y); threatArrow.close()
            p.color = 0xAA000000.toInt()
            c.drawCircle(sx, y, r * 1.25f, p)
            p.color = gold
            c.drawPath(threatArrow, p)
            hud.color = gold
            c.drawText("${metres}m", sx, y + r + 13f * d, hud)
            return
        }
        // Off screen: along the line from the middle towards it, stopped short of the edge (and of the
        // corners where the buttons are).
        val left = view.left + leftInset + inset
        val right = view.right - rightInset - inset
        // Below the minimap and the messages under it.
        val top = view.top + topInset + 178f * d
        val bottom = view.bottom - 120f * d
        val dx = sx - cx
        val dy = sy - cy
        var k = 1f
        if (dx > 0f) k = min(k, (right - cx) / dx) else if (dx < 0f) k = min(k, (left - cx) / dx)
        if (dy > 0f) k = min(k, (bottom - cy) / dy) else if (dy < 0f) k = min(k, (top - cy) / dy)
        val mx = cx + dx * k
        val my = cy + dy * k
        val ang = atan2(dy, dx)
        val r = 15f * d * pulse
        c.save()
        c.translate(mx, my)
        c.rotate(deg(ang))
        p.color = 0xAA000000.toInt()
        c.drawCircle(-r * 0.2f, 0f, r * 1.1f, p)
        p.color = gold
        threatArrow.rewind()
        threatArrow.moveTo(r, 0f); threatArrow.lineTo(-r * 0.6f, -r * 0.8f); threatArrow.lineTo(-r * 0.25f, 0f); threatArrow.lineTo(-r * 0.6f, r * 0.8f)
        threatArrow.close()
        c.drawPath(threatArrow, p)
        c.restore()
        hud.color = gold
        c.drawText("${metres}m", mx - kotlin.math.cos(ang) * 30f * d, my - kotlin.math.sin(ang) * 30f * d + 4f * d, hud)
    }

    /** The hostile you've marked for the squad: a pulsing red reticle round him and TARGET over his head. */
    private fun drawMark(c: Canvas, w: World) {
        // Lined up for GO: an amber reticle each, with the one taking him.
        for (s in w.syncMarks) reticle(c, w, s.target, 0xFFFFB04A.toInt(), if (w.waiting) "ON GO · ${s.by.callsign}" else "GO")
        drawTeams(c, w)
        val t = w.marked ?: return
        if (!t.alive) return
        reticle(c, w, t, 0xFFFF3A2A.toInt(), "TARGET")
    }

    /** Split into teams: a ring in its team's colour under each one sent off, and its letter. */
    private fun drawTeams(c: Canvas, w: World) {
        if (!w.teamsSplit) return
        val bs = bubbleScale.coerceAtMost(1.6f)
        // OTHER WAY: the point a team's going round by, until its leader's past it.
        for (t in w.teamsInUse) {
            val o = w.ordersOf(t)
            if (!o.via || o.move != com.breachline.game.core.Order.GO_THERE || o.inPosition) continue
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.05f * bs
            p.color = t.color.toInt()
            c.drawCircle(o.viaX, o.viaY, 0.45f, p)
            c.drawLine(o.viaX, o.viaY, o.goX, o.goY, p)
            p.style = Paint.Style.FILL
            glyph.textSize = 0.28f * bs
            glyph.color = t.color.toInt()
            c.drawText("${t.label} · THIS WAY", o.viaX, o.viaY - 0.7f * bs, glyph)
        }
        for (m in w.squadmates()) {
            if (m.fireTeam == com.breachline.game.core.FireTeam.ALPHA) continue
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.06f * bs
            p.color = m.fireTeam.color.toInt()
            c.drawCircle(m.x, m.y, 0.62f, p)
            p.style = Paint.Style.FILL
            glyph.textSize = 0.3f * bs
            glyph.color = m.fireTeam.color.toInt()
            c.drawText(if (w.teamLeader(m.fireTeam) === m) "${m.fireTeam.label} LEAD" else m.fireTeam.letter.toString(), m.x, m.y + 0.95f * bs, glyph)
        }
    }

    private fun reticle(c: Canvas, w: World, t: com.breachline.game.core.Actor, col: Int, label: String) {
        if (!t.alive) return
        val bs = bubbleScale
        val pulse = 0.85f + 0.15f * sin(w.time * 7f)
        val r = 0.55f * pulse * bs.coerceAtMost(1.6f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.05f * bs.coerceAtMost(1.6f)
        p.color = col
        c.drawCircle(t.x, t.y, r, p)
        for (k in 0 until 4) {
            val a = k * PI_HALF
            c.drawLine(t.x + kotlin.math.cos(a) * r * 0.7f, t.y + kotlin.math.sin(a) * r * 0.7f,
                t.x + kotlin.math.cos(a) * r * 1.35f, t.y + kotlin.math.sin(a) * r * 1.35f, p)
        }
        p.style = Paint.Style.FILL
        glyph.textSize = 0.36f * bs
        glyph.color = col
        c.drawText(label, t.x, t.y - r * 1.5f, glyph)
    }

    /**
     * Who MARK would mark now: thin red corner brackets round him (looking his way is enough), so you
     * know before you tap. Not on the one already marked: he has his reticle.
     */
    private fun drawMarkPreview(c: Canvas, w: World) {
        if (w.squadmates().isEmpty()) return
        val t = w.markPreview() ?: return
        if (t === w.marked) return
        val bs = bubbleScale.coerceAtMost(1.6f)
        val r = 0.6f * bs
        val l = r * 0.45f
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.045f * bs
        p.color = 0xCCFF5A4A.toInt()
        for ((sx, sy) in DIAGONALS) {
            val cx = t.x + sx * r
            val cy = t.y + sy * r
            c.drawLine(cx, cy, cx - sx * l, cy, p)
            c.drawLine(cx, cy, cx, cy - sy * l, p)
        }
        p.style = Paint.Style.FILL
    }

    /** The handler's dog, from above: a long body, head and ears, a wagging tail, a red collar. */
    private fun drawDog(c: Canvas, a: Actor, time: Float) {
        c.save()
        c.translate(a.x, a.y)
        p.color = 0x45000000
        c.drawOval(-0.36f, -0.2f, 0.4f, 0.24f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.03f
        p.color = teamColor(a.team); p.alpha = 130
        c.drawCircle(0f, 0f, 0.36f, p)
        p.style = Paint.Style.FILL
        p.alpha = 255
        c.rotate(deg(a.facing))
        drawDogBody(c, a, time, a.hitFlash > 0f, if (a.sprinting) 1f else min(1f, a.speed / 2f))
        c.restore()
    }

    private fun drawDogBody(c: Canvas, a: Actor, time: Float, hit: Boolean, run: Float) {
        val coat = if (hit) Color.WHITE else 0xFF8A5E34.toInt()
        val saddle = 0xFF2B2119.toInt()
        // Tail.
        val wag = sin(time * (8f + run * 6f)) * (0.5f - run * 0.3f)
        p.color = coat; p.strokeWidth = 0.06f; p.strokeCap = Paint.Cap.ROUND
        c.drawLine(-0.3f, 0f, -0.48f, wag * 0.25f, p)
        // Legs, moving when it runs.
        val stride = sin(time * 14f) * 0.06f * run
        p.color = shade(coat, -25)
        for ((lx, ly) in listOf(0.18f to 0.11f, 0.18f to -0.11f, -0.2f to 0.1f, -0.2f to -0.1f)) {
            c.drawCircle(lx + (if (ly > 0) stride else -stride), ly, 0.045f, p)
        }
        // Body and the dark saddle on its back.
        p.color = coat
        c.drawOval(-0.32f, -0.12f, 0.24f, 0.12f, p)
        p.color = saddle
        c.drawOval(-0.24f, -0.08f, 0.1f, 0.08f, p)
        // Collar, head, muzzle and ears.
        p.color = 0xFFC8302A.toInt()
        c.drawRect(0.2f, -0.07f, 0.24f, 0.07f, p)
        p.color = coat
        c.drawCircle(0.3f, 0f, 0.1f, p)
        p.color = shade(coat, -30)
        c.drawOval(0.34f, -0.05f, 0.47f, 0.05f, p)
        p.color = 0xFF111111.toInt()
        c.drawCircle(0.46f, 0f, 0.022f, p)
        p.color = saddle
        c.drawOval(0.22f, -0.13f, 0.3f, -0.05f, p)
        c.drawOval(0.22f, 0.05f, 0.3f, 0.13f, p)
    }

    /**
     * Every sniper's laser, wherever he is: a red line from his rifle to whatever it lands on, faint
     * while he's sweeping, bright and steady once he's settling his aim on someone.
     */
    private fun drawLasers(c: Canvas, w: World) {
        for (a in w.actors) {
            val sb = a.brain as? com.breachline.game.core.SniperBrain ?: continue
            if (!a.alive || a.surrendered) continue
            val dx = cos(a.facing)
            val dy = sin(a.facing)
            val sx = a.x + dx * 0.8f
            val sy = a.y + dy * 0.8f
            var end = w.map.castRay(sx, sy, dx, dy, com.breachline.game.core.SniperBrain.LASER, Block.SIGHT)
            // It stops on the first person in the way (a red dot on them).
            for (t in w.actors) {
                if (t === a || !t.alive || t.boarded) continue
                val fx = t.x - sx
                val fy = t.y - sy
                val along = fx * dx + fy * dy
                if (along < 0f || along > end) continue
                if (fx * fx + fy * fy - along * along < t.radius * t.radius) end = along
            }
            val wobble = if (a.stunTimer > 0f) sin(w.time * 20f) * 0.2f else 0f
            val ex = sx + (dx - dy * wobble) * end
            val ey = sy + (dy + dx * wobble) * end
            val k = sb.lock
            p.strokeCap = Paint.Cap.ROUND
            p.color = 0xFFFF2A1E.toInt()
            p.alpha = (115 + 125 * k).toInt()
            p.strokeWidth = 0.028f + 0.02f * k
            c.drawLine(sx, sy, ex, ey, p)
            p.alpha = (150 + 100 * k).toInt()
            c.drawCircle(ex, ey, 0.05f + 0.04f * k, p)
            p.alpha = 255
        }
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
                PKind.SMOKE -> { p.color = 0xFFB4B4B0.toInt(); p.alpha = (60 * k).toInt(); c.drawCircle(pt.x, pt.y, pt.size, p) }
                PKind.FLASH -> { p.color = Color.WHITE; p.alpha = (230 * k).toInt(); c.drawCircle(pt.x, pt.y, pt.size * (1.2f - k * 0.6f), p) }
                PKind.GLASS -> {
                    p.color = 0xFFDCEFF6.toInt(); p.alpha = (230 * min(1f, k * 2f)).toInt()
                    c.save(); c.translate(pt.x, pt.y); c.rotate(deg(pt.rot))
                    c.drawRect(-0.035f, -0.02f, 0.035f, 0.02f, p)
                    c.restore()
                }
                PKind.SPLINTER -> {
                    p.color = 0xFF7A5C38.toInt(); p.alpha = (255 * min(1f, k * 2f)).toInt()
                    c.save(); c.translate(pt.x, pt.y); c.rotate(deg(pt.rot))
                    c.drawRect(-0.07f, -0.015f, 0.07f, 0.015f, p)
                    c.restore()
                }
                PKind.EMBER -> {
                    p.color = 0xFFFFB04A.toInt(); p.alpha = (255 * k).toInt()
                    c.drawCircle(pt.x, pt.y, pt.size, p)
                }
                PKind.WATER -> {
                    p.color = 0xFF9EC4D8.toInt(); p.alpha = (200 * k).toInt()
                    c.drawCircle(pt.x, pt.y, pt.size, p)
                }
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

        // While aiming: the cone your shots can land in (narrowing as you steady), the laser down its
        // middle, and both lighting up when a hostile you can see is inside it.
        if (aiming && pl.alive) {
            val spec = pl.weapon.spec
            val dx = cos(pl.facing)
            val dy = sin(pl.facing)
            val d = w.map.castRay(pl.x, pl.y, dx, dy, spec.range, Block.BULLET)
            val spread = if (spec.melee) 0f else w.spreadOf(pl)
            val onTarget = !spec.melee && w.actors.any { e ->
                if (!e.alive || e.team == pl.team || e.surrendered || e.seen < 0.5f) return@any false
                val ed = dist(pl.x, pl.y, e.x, e.y)
                ed < d + e.radius && abs(angleDiff(pl.facing, atan2(e.y - pl.y, e.x - pl.x))) < spread + atan2(e.radius, max(0.5f, ed))
            }
            if (spread > 0.001f) {
                val l = w.map.castRay(pl.x, pl.y, cos(pl.facing - spread), sin(pl.facing - spread), spec.range, Block.BULLET)
                val r = w.map.castRay(pl.x, pl.y, cos(pl.facing + spread), sin(pl.facing + spread), spec.range, Block.BULLET)
                conePath.reset()
                conePath.moveTo(pl.x + dx * 0.45f, pl.y + dy * 0.45f)
                conePath.lineTo(pl.x + cos(pl.facing - spread) * l, pl.y + sin(pl.facing - spread) * l)
                conePath.lineTo(pl.x + cos(pl.facing + spread) * r, pl.y + sin(pl.facing + spread) * r)
                conePath.close()
                p.color = if (onTarget) 0xFFFF6A4A.toInt() else 0xFFFFD0C0.toInt()
                p.alpha = if (onTarget) 50 else 32
                c.drawPath(conePath, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.015f
                p.alpha = if (onTarget) 120 else 70
                c.drawPath(conePath, p)
                p.style = Paint.Style.FILL
            }
            p.color = if (onTarget) 0xFFFF2A1A.toInt() else 0xFFFF4A3A.toInt()
            p.strokeWidth = if (onTarget) 0.03f else 0.022f
            p.alpha = if (onTarget) 170 else 90
            c.drawLine(pl.x + dx * 0.6f, pl.y + dy * 0.6f, pl.x + dx * d, pl.y + dy * d, p)
            p.alpha = 220
            c.drawCircle(pl.x + dx * d, pl.y + dy * d, if (onTarget) 0.08f else 0.05f, p)
            p.alpha = 255
        }

        // Where your shots landed: a white tick for a hit, gold for the head, a red cross for a kill.
        for (m in w.hitMarks) {
            val age = (w.time - m.at) / World.HIT_MARK_LIFE
            if (age !in 0f..1f) continue
            val kill = m.kind == HitKind.KILL
            val s0 = (if (kill) 0.56f else 0.4f) * (1f + 0.25f * age)
            val gap = s0 * 0.4f
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = if (kill) 0.09f else 0.065f
            p.color = when (m.kind) { HitKind.KILL -> 0xFFFF3A2A.toInt(); HitKind.HEAD -> 0xFFFFC94A.toInt(); HitKind.HIT -> Color.WHITE }
            p.alpha = (255 * (1f - age * age)).toInt()
            for ((sx, sy) in DIAGONALS) c.drawLine(m.x + sx * gap, m.y + sy * gap, m.x + sx * s0, m.y + sy * s0, p)
            p.style = Paint.Style.FILL
            p.alpha = 255
        }

        // Who carries a keycard (once you've had a look at him): the card on his belt.
        for ((h, card) in w.facility.holders) {
            if (!h.alive || h.seen < 0.5f) continue
            drawCard(c, h.x + 0.32f, h.y + 0.28f, card, 0.22f)
        }

        // Bubbles over heads: what someone just noticed or said, popping in with a ring around them.
        // Once the bubble's gone, a guard on edge keeps a small marker.
        for (a in w.actors) {
            if (!a.alive || a.boarded || covered(w, a.x, a.y)) continue
            val e = a.emote
            val age = w.time - a.emoteAt
            if (e != null && age in 0f..BUBBLE_LIFE) {
                drawBubble(c, a, e, age)
                continue
            }
            val br = a.brain as? EnemyBrain ?: continue
            if (br.alerted) {
                p.color = 0xFFFF4A3A.toInt(); p.alpha = 230
                c.drawRect(a.x - 0.03f, a.y - 0.72f, a.x + 0.03f, a.y - 0.56f, p)
                c.drawCircle(a.x, a.y - 0.5f, 0.032f, p)
            } else if (br.awareness > 0.05f) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.05f
                p.color = 0xFFE8C547.toInt(); p.alpha = 200
                tmpRect.set(a.x - 0.16f, a.y - 0.78f, a.x + 0.16f, a.y - 0.46f)
                c.drawArc(tmpRect, -90f, 360f * br.awareness, false, p)
                p.style = Paint.Style.FILL
            }
            p.alpha = 255
        }
        // The HVT, once you know him: a tag over his head.
        w.ops.hvt?.takeIf { it.alive && !it.boarded && w.ops.hvtIdentified && !covered(w, it.x, it.y) }?.let { v ->
            val bs = bubbleScale.coerceAtMost(1.6f)
            p.color = 0xCC000000.toInt()
            tmpRect.set(v.x - 0.32f * bs, v.y - 0.95f * bs, v.x + 0.32f * bs, v.y - 0.62f * bs)
            c.drawRoundRect(tmpRect, 0.06f, 0.06f, p)
            hud.textAlign = Paint.Align.CENTER
            hud.textSize = 0.24f * bs
            hud.color = if (v.restrained) 0xFF8FD18F.toInt() else 0xFFE8C547.toInt()
            c.drawText("HVT", v.x, v.y - 0.7f * bs, hud)
        }
        // Objective pointer around the player.
        if (pl.alive && !pl.boarded) {
            val gx: Float
            val gy: Float
            val door = w.heli?.takeIf { it.phase == com.breachline.game.core.HeliPhase.BOARDING }
            val opsPoint = if (w.heli == null) w.ops.goalPoint() else null
            if (opsPoint != null) { gx = opsPoint.first; gy = opsPoint.second }
            else if (w.level.intelRequired && !w.intelTaken) { gx = w.map.intelX; gy = w.map.intelY }
            else if (door != null) { gx = door.doorX; gy = door.doorY }
            else { gx = w.map.extractX; gy = w.map.extractY }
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

    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val bubblePath = Path()

    /**
     * A speech bubble over someone's head with a little picture (alert, question, chatter, grenade, man
     * down, all good), outlined in their team colour. It pops in, and an alert or a question also sends a
     * ring out around them; then it fades.
     */
    private fun drawBubble(c: Canvas, a: Actor, e: com.breachline.game.core.Emote, age: Float) {
        val friendly = a.team == Team.BLUE
        val team = if (friendly) 0xFF3D8BFF.toInt() else 0xFFE5483B.toInt()
        val fade = if (age > BUBBLE_LIFE - 0.4f) (BUBBLE_LIFE - age) / 0.4f else 1f
        // Pop: overshoot a little, then settle.
        val k = min(1f, age / 0.18f)
        val scale = if (k < 1f) 0.3f + 0.7f * k + 0.25f * sin(k * 3.1416f) else 1f

        if ((e == com.breachline.game.core.Emote.ALERT || e == com.breachline.game.core.Emote.QUESTION) && age < 0.6f) {
            val t = age / 0.6f
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.045f * (1f - t) + 0.01f
            p.color = if (e == com.breachline.game.core.Emote.ALERT) team else 0xFFE8C547.toInt()
            p.alpha = (190 * (1f - t)).toInt()
            c.drawCircle(a.x, a.y, 0.38f + t * 0.9f, p)
            p.style = Paint.Style.FILL
        }

        // Bubbles grow with the view so they stay readable when everything else is small.
        val bs = bubbleScale
        val cx = a.x + 0.2f * bs
        val cy = a.y - 0.5f - 0.32f * bs
        c.save()
        c.translate(cx, cy)
        c.scale(scale * bs, scale * bs)
        val alpha = (255 * fade).toInt()
        // The bubble, with a tail down towards the head. An order is a word, so its bubble is wider.
        glyph.textSize = 0.2f
        val hw = if (e == com.breachline.game.core.Emote.ORDER) max(0.26f, glyph.measureText(a.emoteText) / 2f + 0.1f) else 0.26f
        bubblePath.rewind()
        bubblePath.addRoundRect(-hw, -0.21f, hw, 0.21f, 0.14f, 0.14f, Path.Direction.CW)
        bubblePath.moveTo(-0.12f, 0.15f)
        bubblePath.lineTo(-0.2f, 0.36f)
        bubblePath.lineTo(-0.01f, 0.18f)
        bubblePath.close()
        p.color = 0x55000000; p.alpha = (85 * fade).toInt()
        c.save(); c.translate(0.03f, 0.04f); c.drawPath(bubblePath, p); c.restore()
        p.color = 0xFFF4EEDC.toInt(); p.alpha = alpha
        c.drawPath(bubblePath, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 0.03f
        p.color = team; p.alpha = alpha
        c.drawPath(bubblePath, p)
        p.style = Paint.Style.FILL
        when (e) {
            com.breachline.game.core.Emote.ALERT -> {
                p.color = 0xFFD8352A.toInt(); p.alpha = alpha
                c.drawRoundRect(-0.035f, -0.15f, 0.035f, 0.05f, 0.03f, 0.03f, p)
                c.drawCircle(0f, 0.11f, 0.038f, p)
            }
            com.breachline.game.core.Emote.QUESTION -> {
                glyph.textSize = 0.34f
                glyph.color = 0xFFC98A00.toInt(); glyph.alpha = alpha
                c.drawText("?", 0f, 0.12f, glyph)
            }
            com.breachline.game.core.Emote.TALK -> {
                p.color = 0xFF4A4A4A.toInt(); p.alpha = alpha
                for (i in -1..1) c.drawCircle(i * 0.1f, 0f, 0.035f, p)
            }
            com.breachline.game.core.Emote.GRENADE -> {
                p.color = 0xFF3B4A2C.toInt(); p.alpha = alpha
                c.drawCircle(-0.02f, 0.03f, 0.1f, p)
                p.color = 0xFF2A2A2A.toInt(); p.alpha = alpha
                c.drawRect(-0.04f, -0.12f, 0.03f, -0.06f, p)
                p.color = 0xFFFF7A2A.toInt(); p.alpha = alpha
                c.drawCircle(0.08f, -0.13f, 0.035f, p)
            }
            com.breachline.game.core.Emote.DOWN -> {
                p.color = 0xFFD8352A.toInt(); p.alpha = alpha
                c.drawRect(-0.035f, -0.13f, 0.035f, 0.13f, p)
                c.drawRect(-0.13f, -0.035f, 0.13f, 0.035f, p)
            }
            com.breachline.game.core.Emote.ORDER -> {
                glyph.textSize = 0.2f
                glyph.color = 0xFF1E2A3A.toInt(); glyph.alpha = alpha
                c.drawText(a.emoteText, 0f, 0.07f, glyph)
            }
            com.breachline.game.core.Emote.SURRENDER -> {
                // A white flag on a stick.
                p.color = 0xFF6A5A44.toInt(); p.alpha = alpha
                c.drawRect(-0.1f, -0.15f, -0.07f, 0.15f, p)
                p.color = Color.WHITE; p.alpha = alpha
                c.drawRect(-0.07f, -0.15f, 0.13f, 0.0f, p)
                p.color = 0xFFCCCCCC.toInt(); p.alpha = alpha
                c.drawRect(-0.07f, -0.02f, 0.13f, 0.0f, p)
            }
            com.breachline.game.core.Emote.OK -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 0.05f
                p.strokeCap = Paint.Cap.ROUND
                p.color = 0xFF3E9E4A.toInt(); p.alpha = alpha
                c.drawLine(-0.1f, 0f, -0.03f, 0.08f, p)
                c.drawLine(-0.03f, 0.08f, 0.12f, -0.09f, p)
                p.style = Paint.Style.FILL
            }
        }
        c.restore()
        p.alpha = 255
    }

    /** The helicopter's shadow on the ground: further off and fainter the higher it flies. */
    private fun drawHeliShadow(c: Canvas, h: com.breachline.game.core.Helicopter) {
        c.save()
        c.translate(h.x + 0.8f + h.alt * 3.2f, h.y + 1.1f + h.alt * 3.8f)
        c.rotate(deg(h.heading))
        val a = (110 * (1f - 0.45f * h.alt)).toInt()
        p.color = 0xFF000000.toInt(); p.alpha = a
        c.drawRoundRect(-1.7f, -0.9f, 2.1f, 0.9f, 0.8f, 0.8f, p)
        c.drawRect(-4.3f, -0.18f, -1.5f, 0.18f, p)
        p.alpha = a / 3
        c.drawCircle(0.2f, 0f, 3.3f, p)
        c.restore()
        p.alpha = 255
    }

    /**
     * The extraction helicopter from above: fuselage, cockpit glass, skids, tail boom and rotors. It's
     * drawn bigger the higher it is (closer to the camera); the side door shows open once it's down.
     */
    private fun drawHeli(c: Canvas, h: com.breachline.game.core.Helicopter) {
        val s = 1f + 0.35f * h.alt
        c.save()
        c.translate(h.x, h.y)
        c.scale(s, s)
        c.rotate(deg(h.heading))
        // Skids.
        p.color = 0xFF2A2C2A.toInt()
        c.drawRect(-1.3f, -1.02f, 1.7f, -0.9f, p)
        c.drawRect(-1.3f, 0.9f, 1.7f, 1.02f, p)
        // Tail boom, fin and tail rotor.
        p.color = 0xFF3F4A2E.toInt()
        c.drawRoundRect(-4.3f, -0.2f, -1.3f, 0.2f, 0.15f, 0.15f, p)
        p.color = 0xFF353F27.toInt()
        c.drawRoundRect(-4.5f, -0.5f, -4.0f, 0.5f, 0.12f, 0.12f, p)
        c.save()
        c.translate(-4.25f, 0.55f)
        c.rotate(deg(h.rotor * 1.7f))
        p.color = 0xFF1A1A1A.toInt(); p.alpha = 170
        c.drawRect(-0.45f, -0.04f, 0.45f, 0.04f, p)
        c.restore()
        p.alpha = 255
        // Fuselage.
        p.color = 0xFF4B5536.toInt()
        c.drawRoundRect(-1.7f, -0.88f, 2.1f, 0.88f, 0.85f, 0.85f, p)
        p.color = 0xFF5A6640.toInt()
        c.drawRoundRect(-1.4f, -0.7f, 1.6f, -0.2f, 0.4f, 0.4f, p)
        // Cockpit glass at the nose.
        p.color = 0xFF22303C.toInt()
        c.drawRoundRect(1.0f, -0.62f, 2.0f, 0.62f, 0.55f, 0.55f, p)
        p.color = 0x5599C2DD
        c.drawRoundRect(1.3f, -0.45f, 1.8f, -0.1f, 0.15f, 0.15f, p)
        // The side door (on the right), open when it's down.
        p.color = if (h.phase == com.breachline.game.core.HeliPhase.BOARDING) 0xFF141414.toInt() else 0xFF404A30.toInt()
        c.drawRect(-0.6f, 0.62f, 0.7f, 0.88f, p)
        // Main rotor: a faint disc and four blades.
        p.color = 0xFF000000.toInt(); p.alpha = 40
        c.drawCircle(0.2f, 0f, 3.3f, p)
        c.save()
        c.translate(0.2f, 0f)
        c.rotate(deg(h.rotor))
        p.color = 0xFF1E1E1E.toInt(); p.alpha = 190
        for (k in 0 until 4) {
            c.drawRect(0f, -0.09f, 3.3f, 0.09f, p)
            c.rotate(90f)
        }
        p.alpha = 255
        p.color = 0xFF2E2E2E.toInt()
        c.drawCircle(0f, 0f, 0.28f, p)
        c.restore()
        c.restore()
        p.alpha = 255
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

    /** Where the world point (x, y) is on the screen, and the other way (for the Base's taps). */
    fun screenX(x: Float, view: RectF) = worldToScreenX(x, view)
    fun screenY(y: Float, view: RectF) = worldToScreenY(y, view)
    fun worldX(sx: Float, view: RectF) = camX + shakeX + (sx - view.centerX()) / ppm
    fun worldY(sy: Float, view: RectF) = camY + shakeY + (sy - view.top - view.height() * 0.5f) / ppm

    private fun worldToScreenX(x: Float, view: RectF) = view.centerX() + (x - camX - shakeX) * ppm
    private fun worldToScreenY(y: Float, view: RectF) = view.top + view.height() * 0.5f + (y - camY - shakeY) * ppm

    var topInset = 0f
    /** How close the camera sits, from the options: 1.3 (CLOSE, the default), 1.15 (NORMAL), 1 (WIDE). */
    var viewScale = 1.3f
    private var leftInset = 0f
    /** The minimap at the top middle: the HUD text keeps clear of it. */
    var miniMapBox: RectF? = null
    /** The whole map is open over the game: no HUD under it, just the world showing through. */
    var hudHidden = false
    /** Extra room above the messages while the step banner is up. */
    var toastOffset = 0f
    /** The squad's last radio line as a subtitle ("VEGA: Contact, front."), or "" for none. */
    var caption = ""
    private var rightInset = 0f
    fun insets(left: Float, top: Float, right: Float) { leftInset = left; topInset = top; rightInset = right }

    companion object {
        /**
         * The stretch of screen the view range is fitted to: the short side, as on a phone held sideways,
         * but never more than half the long side. On a squarer screen (an unfolded iPhone Duo, a tablet)
         * fitting the short side would show less to the sides than an ordinary phone does.
         */
        fun across(w: Float, h: Float): Float = min(min(w, h), max(w, h) / WIDE_ASPECT)
        /** About the shape of a phone held sideways (20:9 is 2.2). */
        const val WIDE_ASPECT = 2f

        /** The four arms of a hit mark. */
        private val DIAGONALS = listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)
        /** How far a roof's shadow falls, down and to the right. */
        const val ROOF_SHADOW = 0.35f
        /** The night over everything, and the tints of lamplight and searchlight. */
        const val NIGHT = 0xCC060A12.toInt()
        val LAMP_TINT = com.siegeline.gfx.PorterDuffColorFilter(0xFFFFC870.toInt(), com.siegeline.gfx.PorterDuff.Mode.MULTIPLY)
        val BEAM_TINT = com.siegeline.gfx.PorterDuffColorFilter(0xFFF4F8FF.toInt(), com.siegeline.gfx.PorterDuff.Mode.MULTIPLY)
        /** Seconds a bubble stays over someone's head. */
        const val BUBBLE_LIFE = 2.2f
        private const val PI_HALF = 1.5707964f
        /** How many more metres across the view shows while someone's onto you. */
        const val COMBAT_EXTRA = 4f
        /** Seconds a score popup stays up. */
        const val SCORE_POPUP = 2.8f
        /** Map chunks kept painted (each about 1 MB): enough for the widest view. */
        const val MAX_CHUNKS = 48
        /** The backing of messages and panels over the game: dark, and about 70% see-through. */
        const val PANEL = 0xFF06080B.toInt()
        const val PANEL_ALPHA = 77
        /** The dimming over a room with its power cut: dark blue, see-through. */
        const val DARK = 0xB8040812.toInt()
    }

    private fun drawHud(c: Canvas, w: World, view: RectF) {
        val pl = w.player
        val d = density
        val top = view.top + topInset + 10f * d
        // Text stays clear of a notch or rounded corner at either side.
        val hl = view.left + leftInset
        // The text on the left keeps to the left part of the screen, clear of the view ahead.
        val leftW = view.centerX() - 70f * d - (hl + 14f * d)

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

        // Top left, small and with no band behind it (the text has a dark edge to read over anything):
        // what to do now, the operation line, the alarm or side job, your squad, and in a facility the cards.
        val side = w.ops.sideLine()
        val optional = w.map.radioX >= 0f && side == null
        val tx = hl + 12f * d
        hud.textAlign = Paint.Align.LEFT
        hud.textSize = 10.5f * d
        hud.color = 0xFFE8C547.toInt()
        val obj = "◆ " + currentGoal(w)
        // The firing range has its own strip along the top (RangePanel): no goal, no clock, no score.
        if (!w.practice) c.drawFitted(obj, tx, top + 4f * d, leftW, hud, 1.1f * d)
        hud.textSize = 9f * d
        hud.color = 0xB0FFFFFF.toInt()
        val mins = (w.time / 60).toInt()
        val secs = (w.time % 60).toInt()
        // On a level with floors, which one you're on.
        val floorName = w.floors.name(pl.x, pl.y)?.let { "$it · " } ?: ""
        if (!w.practice) c.drawFitted("OP ${w.level.operation} · $floorName%d:%02d · SCORE %,d".format(mins, secs, w.score.total), tx, top + 16f * d, leftW, hud, 1.1f * d)
        var ly = top + 28f * d
        val extra: Pair<String, Int>? = when {
            side != null -> side
            // Bonus jobs are on the checklist (the full map); here, only the alarm, while it matters.
            optional && w.radioUp && w.alarm -> "ALARM UP · CUT THE RADIO · ${w.level.radioWhere}" to 0xFFFF6A5A.toInt()
            else -> null
        }
        extra?.let { (text, col) ->
            hud.color = col
            c.drawFitted(text, tx, ly, leftW, hud, 1.1f * d)
            ly += 12f * d
        }
        // Your squad on one line (no hostile count: you find out what's there by looking).
        var sx = tx
        for (a in w.actors) {
            if (a.role != Role.TEAMMATE) continue
            hud.color = when { !a.alive -> 0x60FFFFFF; a.downed -> 0xFFFF6A5A.toInt(); w.teamsSplit -> a.fireTeam.color.toInt(); else -> 0xFF8CC8FF.toInt() }
            val guard = if (a === w.ops.hostageGuard) " GUARDING" else ""
            val label = when {
                !a.alive -> "${a.callsign} KIA"
                a.downed -> "${a.callsign} DOWN ${a.bleedOut.toInt()}s"
                else -> "${a.callsign} ${(a.hp).toInt()}$guard"
            }
            if (sx + hud.measureText(label) > tx + leftW) break
            c.drawOutlined(label, sx, ly, hud, 1.1f * d)
            sx += hud.measureText(label) + 10f * d
        }
        ly += 12f * d
        // A facility: the keycards you hold, and the lockdown and the power.
        val fc = w.facility
        if (fc.active) {
            var x = tx
            val y = ly
            hud.textSize = 9f * d
            hud.color = 0x99FFFFFF.toInt()
            c.drawOutlined("CARDS", x, y, hud, 1.1f * d)
            x += hud.measureText("CARDS ") + 4f * d
            for (card in com.breachline.game.core.Card.values()) {
                val have = fc.has(card)
                p.color = if (have) card.color else 0x33FFFFFF
                c.drawRoundRect(x, y - 7f * d, x + 14f * d, y + 1f * d, 2f * d, 2f * d, p)
                x += 18f * d
            }
            val status = when {
                fc.disguised -> "IN UNIFORM · WALK, GUN DOWN, KEEP AWAY" to 0xFF8CC8FF.toInt()
                fc.blackout && fc.backupIn > 0f -> "POWER OUT · BACKUP IN ${kotlin.math.ceil(fc.backupIn).toInt()} s" to 0xFFFFD24A.toInt()
                fc.blackout -> "POWER OUT · DOORS OPEN" to 0xFF8FD18F.toInt()
                fc.sealed -> "LOCKDOWN · USE THE DUCTS" to 0xFFFF6A5A.toInt()
                fc.cctv -> "SECURITY ROOM HELD · CAMERAS OFF" to 0xFF8FD18F.toInt()
                else -> null
            }
            status?.let { (text, col) ->
                hud.color = col
                c.drawFitted(text, x + 6f * d, y, tx + leftW - x - 6f * d, hud, 1.1f * d)
            }
        }

        // Points as they come, small, at the top middle: gold for what you earn, red for what it cost.
        hud.textAlign = Paint.Align.CENTER
        hud.textSize = 10f * d
        var py = top + 4f * d
        for ((m, at) in w.score.recent) {
            if (w.practice) break
            val age = w.time - at
            if (age > SCORE_POPUP) continue
            val k = 1f - age / SCORE_POPUP
            hud.color = if (m.points >= 0) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
            hud.alpha = (255 * min(1f, k * 2f)).toInt()
            val pts = if (m.points >= 0) "+${m.points}" else "${m.points}"
            c.drawOutlined("$pts ${m.label.uppercase()}", view.centerX(), py, hud, 1.1f * d)
            py += 13f * d
        }
        hud.alpha = 255

        drawThreatMarkers(c, w, view)
        // Not while a download runs: you stand where you must, and the bar needs the space.
        val downloading = !w.intelTaken && w.intelProgress > 0f && w.map.hasIntel &&
            kotlin.math.hypot(w.player.x - w.map.intelX, w.player.y - w.map.intelY) < 1.3f
        if (!downloading) drawWaypoint(c, w, view)

        // You're down: how long you've got, and whether help is on the way.
        if (pl.downed) {
            hud.textAlign = Paint.Align.CENTER
            hud.textSize = 18f * d
            hud.color = 0xFFFF5A4A.toInt()
            c.drawText("YOU'RE DOWN · ${pl.bleedOut.toInt()}s", view.centerX(), view.top + view.height() * 0.62f, hud)
            hud.textSize = 12f * d
            hud.color = 0xDDFFFFFF.toInt()
            val who = pl.draggedBy?.callsign
            c.drawText(if (who != null) "$who is getting you out" else "Hold on, the squad's coming", view.centerX(), view.top + view.height() * 0.62f + 20f * d, hud)
        }

        // Callouts and messages: small, with no panel behind them (the dark edge keeps them readable).
        hud.textAlign = Paint.Align.CENTER
        hud.textSize = 11.5f * d
        var ty = top + 80f * d + toastOffset
        for (t in w.toasts) {
            val a = min(1f, t.life / 0.4f)
            hud.color = Color.WHITE; hud.alpha = (255 * a).toInt()
            c.drawFitted(t.text, view.centerX(), ty, view.width() * 0.6f, hud, 1.2f * d)
            ty += 18f * d
        }
        hud.alpha = 255

        // Subtitles: the squad's radio, low in the middle (the callsign in yellow).
        if (caption.isNotEmpty()) {
            hud.textAlign = Paint.Align.CENTER
            hud.textSize = 11f * d
            hud.color = 0xFFE8E2C8.toInt()
            c.drawFitted(caption, view.centerX(), view.bottom - 132f * d, view.width() * 0.62f, hud, 1.3f * d)
        }

        // Download progress under the objective.
        if (!w.intelTaken && w.intelProgress > 0f) {
            val bw = view.width() * 0.5f
            val bx = view.centerX() - bw / 2f
            val by = view.bottom - 160f * d
            p.color = PANEL; p.alpha = PANEL_ALPHA
            c.drawRoundRect(bx - 6f * d, by - 4f * d, bx + bw + 6f * d, by + 22f * d, 6f * d, 6f * d, p)
            p.alpha = 255
            p.color = 0x40FFFFFF
            c.drawRect(bx, by + 12f * d, bx + bw, by + 17f * d, p)
            p.color = 0xFFE8C547.toInt()
            c.drawRect(bx, by + 12f * d, bx + bw * w.intelProgress, by + 17f * d, p)
            hud.textAlign = Paint.Align.CENTER
            hud.textSize = 10f * d
            hud.color = 0xFFE8C547.toInt()
            c.drawOutlined("DOWNLOADING ${(w.intelProgress * 100).toInt()}%", view.centerX(), by + 8f * d, hud, 1.2f * d)
        }
        if (pl.burning > 0f && pl.alive) {
            hud.textAlign = Paint.Align.CENTER
            hud.textSize = 13f * d
            hud.color = 0xFFFF8A3C.toInt()
            c.drawText("ON FIRE: GET TO WATER OR KEEP MOVING", worldToScreenX(pl.x, view), worldToScreenY(pl.y, view) - 40f * d, hud)
        }
        hud.textAlign = Paint.Align.CENTER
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
