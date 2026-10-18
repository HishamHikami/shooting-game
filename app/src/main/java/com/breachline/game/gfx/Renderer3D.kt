package com.breachline.game.gfx

import com.breachline.game.core.Actor
import com.breachline.game.core.AttachSlot
import com.breachline.game.core.Attachment
import com.breachline.game.core.Block
import com.breachline.game.core.DecalKind
import com.breachline.game.core.Door
import com.breachline.game.core.GameMap
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.PKind
import com.breachline.game.core.Role
import com.breachline.game.core.Team
import com.breachline.game.core.Theme
import com.breachline.game.core.Tile
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.World
import com.breachline.game.core.clamp
import com.breachline.game.core.dist
import com.breachline.game.core.lerp
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Where the eye is. x/z are map x/y in metres, y is height. Yaw follows the map's facing angle. */
class Camera {
    var x = 0f
    var y = 1.6f
    var z = 0f
    var yaw = 0f
    var pitch = 0f
    /** Head tilt when leaning, radians (positive = tilt right). */
    var roll = 0f
    var fovH = DEFAULT_FOV

    companion object {
        val DEFAULT_FOV = (82 * PI / 180).toFloat()
        val ADS_FOV = (55 * PI / 180).toFloat()
    }
}

/** A point of interest projected onto the screen, for the 2D HUD. */
class ScreenMarker(val x: Float, val y: Float, val actor: Actor, val distance: Float)

/**
 * First-person renderer: the level with baked light, low-poly soldiers, doors, effects, and the
 * weapon in your hands. Draws through [Gl], so it runs on Android and in desktop tests alike.
 */
class Renderer3D(
    private val gl: Gl,
    /** Only the static layout is used from this map; anything that changes is read from the World each frame. */
    private var map: GameMap,
    /** Reads a file from the app's assets (generated weapon models); null if it isn't there. */
    private val assets: (String) -> ByteArray? = { null },
) {
    lateinit var level: LevelMesh
        private set

    private var lit = 0
    private var fx = 0
    private val u = HashMap<String, Int>()
    private val uf = HashMap<String, Int>()

    private var levelVao = 0
    private var levelCount = 0
    private var glassVao = 0
    private var glassCount = 0
    private var cubeVao = 0
    private var cubeCount = 0
    private var fxVao = 0
    private var fxVbo = 0
    private var texture = 0

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    val viewProj = FloatArray(16)
    private val identity = Mat4.identity()
    private val x = Xform()
    private val lightPos = FloatArray(32)
    private val lightCol = FloatArray(32)
    private var lightCount = 0
    private val amb = FloatArray(3)

    private var fxData = FloatArray(9 * 6 * 2048)
    private var fxFloats = 0
    private var fxBuffer: FloatBuffer = floatBuffer(fxData.size)

    private var width = 1
    private var height = 1
    private var adsT = 0f
    private var eyeY = 1.62f
    /** Horizontal field of view in degrees (a setting); aiming down sights zooms to two thirds of it. */
    var fovDegrees = 82f
    private var lastTime = 0f
    private var camRightX = 1f
    private var camRightZ = 0f
    val markers = ArrayList<ScreenMarker>()

    // ---------------------------------------------------------------- setup

    fun init() {
        level = LevelMesh(map)
        lit = program(Shaders.LIT_VS, Shaders.LIT_FS)
        fx = program(Shaders.FX_VS, Shaders.FX_FS)
        for (n in listOf("uViewProj", "uModel", "uLayer", "uTex", "uTint", "uAmbient", "uShade", "uEmissive", "uEye",
            "uFogColor", "uFogDensity", "uLightCount", "uLightPos", "uLightColor")) u[n] = gl.uniformLocation(lit, n)
        uf["uViewProj"] = gl.uniformLocation(fx, "uViewProj")

        buildLevel()
        val cube = MeshBuilder.unitCube()
        cubeVao = litVao(cube).also { cubeCount = cube.size / MeshBuilder.STRIDE }
        initShapes()
        preloadModels()
        initCharacter()

        fxVao = gl.genVertexArray()
        gl.bindVertexArray(fxVao)
        fxVbo = gl.genBuffer()
        gl.bindBuffer(GL.ARRAY_BUFFER, fxVbo)
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, GL.FLOAT, false, 36, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 4, GL.FLOAT, false, 36, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, GL.FLOAT, false, 36, 28)
        gl.bindVertexArray(0)

        val layers = Textures.build()
        val n = Textures.SIZE
        val bytes = ByteBuffer.allocateDirect(n * n * 4 * layers.size).order(ByteOrder.nativeOrder())
        for (layer in layers) for (c in layer) {
            bytes.put(((c shr 16) and 255).toByte()); bytes.put(((c shr 8) and 255).toByte())
            bytes.put((c and 255).toByte()); bytes.put(((c ushr 24) and 255).toByte())
        }
        bytes.position(0)
        texture = gl.genTexture()
        gl.activeTexture(GL.TEXTURE0)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
        gl.texImage3D(GL.TEXTURE_2D_ARRAY, GL.RGBA8, n, n, layers.size, GL.RGBA, GL.UNSIGNED_BYTE, bytes)
        gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MIN_FILTER, GL.LINEAR_MIPMAP_LINEAR)
        gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MAG_FILTER, GL.LINEAR)
        gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_WRAP_S, GL.REPEAT)
        gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_WRAP_T, GL.REPEAT)
        gl.generateMipmap(GL.TEXTURE_2D_ARRAY)
    }

    private var levelVbo = 0
    private var glassVbo = 0
    /** Where the extraction zone is, for its markings. */
    private val extractTiles = ArrayList<Int>()

    private fun buildLevel() {
        level = LevelMesh(map)
        levelVao = litVao(level.opaque).also { levelCount = level.opaque.size / MeshBuilder.STRIDE; levelVbo = lastVbo }
        glassVao = litVao(level.glass).also { glassCount = level.glass.size / MeshBuilder.STRIDE; glassVbo = lastVbo }
        extractTiles.clear()
        for (y in 0 until map.h) for (x in 0 until map.w) if (map.tile(x, y) == Tile.EXTRACT) extractTiles.add(y * map.w + x)
    }

    /** A mission on a different map: rebuild the 3D level (only the layout counts, not the World). */
    private fun useMap(m: GameMap) {
        gl.deleteVertexArray(levelVao); gl.deleteBuffer(levelVbo)
        gl.deleteVertexArray(glassVao); gl.deleteBuffer(glassVbo)
        map = m
        buildLevel()
        boundVao = -1
    }

    private fun program(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = gl.createShader(type)
            gl.shaderSource(s, src)
            gl.compileShader(s)
            check(gl.shaderCompiled(s)) { "Shader compile failed: " + gl.shaderLog(s) }
            return s
        }
        val p = gl.createProgram()
        gl.attachShader(p, compile(GL.VERTEX_SHADER, vs))
        gl.attachShader(p, compile(GL.FRAGMENT_SHADER, fs))
        gl.linkProgram(p)
        check(gl.programLinked(p)) { "Program link failed: " + gl.programLog(p) }
        return p
    }

    private fun floatBuffer(n: Int): FloatBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private var lastVbo = 0

    /** Sky, and the haze far things fade into outdoors: blue in the city, warm and dusty in the desert. */
    private val sky get() = if (map.theme == Theme.DESERT) DESERT_SKY else CITY_SKY
    private val haze get() = if (map.theme == Theme.DESERT) DESERT_HAZE else CITY_SKY

    private fun litVao(data: FloatArray): Int {
        val vao = gl.genVertexArray()
        gl.bindVertexArray(vao)
        val vbo = gl.genBuffer()
        lastVbo = vbo
        gl.bindBuffer(GL.ARRAY_BUFFER, vbo)
        val fb = floatBuffer(data.size)
        fb.put(data).position(0)
        gl.bufferData(GL.ARRAY_BUFFER, fb, GL.STATIC_DRAW)
        val stride = MeshBuilder.STRIDE * 4
        gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, GL.FLOAT, false, stride, 0)
        gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, GL.FLOAT, false, stride, 12)
        gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, GL.FLOAT, false, stride, 24)
        gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, GL.FLOAT, false, stride, 36)
        gl.enableVertexAttribArray(4); gl.vertexAttribPointer(4, 3, GL.FLOAT, false, stride, 48)
        gl.bindVertexArray(0)
        return vao
    }

    fun resize(w: Int, h: Int) {
        width = max(1, w)
        height = max(1, h)
    }

    // ---------------------------------------------------------------- camera

    /** How far into aim-down-sights the view is, 0..1. */
    val adsAmount get() = adsT

    /** 0 = first person, 1 = over the shoulder (in cover, not peeking). */
    var thirdT = 0f
        private set

    /**
     * Puts the camera in the player's eyes, with head bob, aim-down-sights zoom and recoil. In cover
     * it eases out to an over-the-shoulder view so you can see yourself against the wall.
     */
    fun playerCamera(w: World, cam: Camera, dt: Float) {
        val p = w.player
        adsT = lerp(adsT, if (p.ads) 1f else 0f, min(1f, dt * 12f))
        val move = min(1f, p.speed / 3.5f)
        cam.x = p.x + p.leanX
        cam.z = p.y + p.leanY
        // Ease the eye height between standing, crouched and prone.
        val wantY = if (p.prone) 0.42f else if (p.inCover && p.coverLow && !p.peeking) World.HUNKER_EYE else if (p.crouching) 1.12f else 1.62f
        eyeY = lerp(eyeY, wantY, min(1f, dt * 7f))
        cam.y = eyeY + sin(p.walkPhase * 1f) * (if (p.prone) 0.012f else 0.035f) * move * (1f - adsT * 0.7f)
        if (!p.alive) cam.y = lerp(1.62f, 0.35f, min(1f, (w.time - p.deathTime) / 0.8f))
        cam.yaw = p.facing
        cam.pitch = p.pitch
        // Leaning tilts your head the way you lean.
        val lean = (p.leanX * -sin(p.facing) + p.leanY * cos(p.facing)) / World.LEAN
        cam.roll = lean * 0.2f
        val fov = (fovDegrees * PI / 180).toFloat()
        cam.fovH = lerp(fov, fov * p.weapon.spec.adsZoom, adsT)

        thirdT = lerp(thirdT, if (p.alive && p.inCover && !p.peeking) 1f else 0f, min(1f, dt * 8f))
        if (thirdT > 0.001f) {
            val dx = cos(p.facing)
            val dz = sin(p.facing)
            // Behind and to the right of your shoulder, stood off the wall a little.
            val ox = p.x + p.coverNx * 0.35f
            val oz = p.y + p.coverNy * 0.35f
            // Behind your right shoulder if there's room; otherwise off to the side, along the cover.
            val tX = -p.coverNy
            val tZ = p.coverNx
            val side = if (-dz * tX + dx * tZ >= 0f) 1f else -1f
            var tx = 0f
            var tz = 0f
            var room = -1f
            for ((cx, cz) in listOf(
                (-dx * 2.3f - dz * 0.45f + p.coverNx * 0.6f) to (-dz * 2.3f + dx * 0.45f + p.coverNy * 0.6f),
                (tX * side * 2f - dx * 0.25f + p.coverNx * 0.25f) to (tZ * side * 2f - dz * 0.25f + p.coverNy * 0.25f),
                (-tX * side * 2f - dx * 0.25f + p.coverNx * 0.25f) to (-tZ * side * 2f - dz * 0.25f + p.coverNy * 0.25f),
            )) {
                val lx = p.x + cx - ox
                val lz = p.y + cz - oz
                val len = hypot(lx, lz)
                if (len < 0.01f) continue
                // Never through a wall: stop short of anything in the way.
                val l = max(0f, min(len, w.map.castRay(ox, oz, lx / len, lz / len, len, Block.SIGHT) - 0.3f))
                if (l / len > room + 0.25f) {
                    room = l / len
                    tx = ox + lx / len * l
                    tz = oz + lz / len * l
                }
                if (room > 0.75f) break
            }
            // In a tight spot the camera rises and looks down over your head instead.
            val tight = 1f - room
            // Behind low cover the camera looks down on you over it.
            val base = if (p.coverLow) 1.55f else if (p.crouching) 1.0f else 1.5f
            val ty = (base + 0.45f + tight * 0.7f - sin(p.pitch) * 1.2f).coerceIn(0.5f, 2.55f)
            cam.x = lerp(cam.x, tx, thirdT)
            cam.z = lerp(cam.z, tz, thirdT)
            cam.y = lerp(cam.y, ty, thirdT)
            cam.pitch -= (0.12f + tight * 0.35f + (if (p.coverLow) 0.3f else 0f)) * thirdT
            // Look past yourself, at where you're facing, so you're always in the shot.
            val yawTo = atan2(p.y + dz * 1.2f - tz, p.x + dx * 1.2f - tx)
            cam.yaw += com.breachline.game.core.angleDiff(cam.yaw, yawTo) * thirdT
            cam.roll = lerp(cam.roll, 0f, thirdT)
        }
    }

    private fun setupCamera(cam: Camera, near: Float = 0.05f) {
        val aspect = width / height.toFloat()
        val fovY = 2f * atan(tan(cam.fovH / 2f) / aspect)
        Mat4.perspective(proj, fovY, aspect, near, 80f)
        val cp = cos(cam.pitch)
        camRightX = -sin(cam.yaw)
        camRightZ = cos(cam.yaw)
        val sr = sin(cam.roll)
        Mat4.lookAt(view, cam.x, cam.y, cam.z,
            cam.x + cos(cam.yaw) * cp, cam.y + sin(cam.pitch), cam.z + sin(cam.yaw) * cp,
            camRightX * sr, cos(cam.roll), camRightZ * sr)
        Mat4.mul(viewProj, proj, view)
    }

    /** Projects a world point to screen pixels; returns false if it's behind the camera. */
    fun project(px: Float, py: Float, pz: Float, out: FloatArray): Boolean {
        val m = viewProj
        val cx = m[0] * px + m[4] * py + m[8] * pz + m[12]
        val cy = m[1] * px + m[5] * py + m[9] * pz + m[13]
        val cw = m[3] * px + m[7] * py + m[11] * pz + m[15]
        if (cw <= 0.05f) return false
        out[0] = (cx / cw * 0.5f + 0.5f) * width
        out[1] = (1f - (cy / cw * 0.5f + 0.5f)) * height
        return true
    }

    // ---------------------------------------------------------------- frame

    fun render(w: World, cam: Camera, showViewmodel: Boolean) {
        if (w.map.rows !== map.rows) useMap(w.map)
        val dt = (w.time - lastTime).coerceIn(0f, 0.1f)
        frameDt = dt
        lastTime = w.time
        gl.viewport(0, 0, width, height)
        val outdoor = level.lightGrid.let { lg ->
            val tx = cam.x.toInt().coerceIn(0, map.w - 1); val tz = cam.z.toInt().coerceIn(0, map.h - 1)
            lg[(tz * map.w + tx) * 3 + 2] > 0.7f
        }
        gl.clearColor(sky[0], sky[1], sky[2], 1f)
        gl.clear(GL.COLOR_BUFFER_BIT or GL.DEPTH_BUFFER_BIT)
        gl.enable(GL.DEPTH_TEST)
        gl.enable(GL.CULL_FACE)
        gl.cullFace(GL.BACK)
        gl.disable(GL.BLEND)
        gl.depthMask(true)
        setupCamera(cam)
        gatherLights(w, cam)

        gl.useProgram(lit)
        gl.uniformMatrix4fv(u["uViewProj"]!!, viewProj)
        gl.uniform1i(u["uTex"]!!, 0)
        gl.uniform3f(u["uEye"]!!, cam.x, cam.y, cam.z)
        if (outdoor) gl.uniform3f(u["uFogColor"]!!, haze[0], haze[1], haze[2]) else gl.uniform3f(u["uFogColor"]!!, 0.1f, 0.1f, 0.12f)
        gl.uniform1f(u["uFogDensity"]!!, if (outdoor) 0.012f else 0.03f)
        gl.uniform1i(u["uLightCount"]!!, lightCount)
        gl.uniform4fv(u["uLightPos"]!!, 8, lightPos)
        gl.uniform4fv(u["uLightColor"]!!, 8, lightCol)
        gl.activeTexture(GL.TEXTURE0)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
        if (characters.isNotEmpty()) {
            // The animated-character shader shares the frame's camera, fog and lights.
            gl.useProgram(skinProg)
            gl.uniformMatrix4fv(us["uViewProj"]!!, viewProj)
            gl.uniform1i(us["uTex"]!!, 0)
            gl.uniform3f(us["uEye"]!!, cam.x, cam.y, cam.z)
            if (outdoor) gl.uniform3f(us["uFogColor"]!!, haze[0], haze[1], haze[2]) else gl.uniform3f(us["uFogColor"]!!, 0.1f, 0.1f, 0.12f)
            gl.uniform1f(us["uFogDensity"]!!, if (outdoor) 0.012f else 0.03f)
            gl.uniform1i(us["uLightCount"]!!, lightCount)
            gl.uniform4fv(us["uLightPos"]!!, 8, lightPos)
            gl.uniform4fv(us["uLightColor"]!!, 8, lightCol)
            gl.uniform1f(us["uShade"]!!, 1f)
            gl.uniform1f(us["uEmissive"]!!, 0f)
            gl.useProgram(lit)
        }

        // Static level.
        gl.uniformMatrix4fv(u["uModel"]!!, identity)
        gl.uniform1f(u["uLayer"]!!, -1f)
        gl.uniform4f(u["uTint"]!!, 1f, 1f, 1f, 1f)
        gl.uniform3f(u["uAmbient"]!!, 0f, 0f, 0f)
        gl.uniform1f(u["uShade"]!!, 0f)
        gl.uniform1f(u["uEmissive"]!!, 0f)
        bindVao(levelVao)
        gl.drawArrays(GL.TRIANGLES, 0, levelCount)

        // Moving things, all made of boxes.
        bindVao(cubeVao)
        gl.uniform1f(u["uShade"]!!, 1f)
        // Doors move, so they come from the world being played, not the layout the level was built from.
        for (d in w.map.doors) drawDoor(d)
        drawIntel(w)
        drawRadio(w)
        for (g in w.grenades) {
            level.lightAt(g.x, g.y, amb); setAmbient()
            val speed = hypot(g.vx, g.vy)
            val h = 0.08f + min(1.2f, speed * 0.09f)
            x.reset().translate(g.x, h, g.y).rotY(g.spin).rotX(g.spin * 0.7f)
            val gm = model(if (g.kind == GrenadeKind.FRAG) GunModels.FRAG else GunModels.CANISTER)
            if (gm != null) {
                // Flash, smoke and decoy share the canister, tinted so you can tell them apart.
                drawModel(gm, when (g.kind) { GrenadeKind.SMOKE -> 0xFFB8C8B8.toInt(); GrenadeKind.DECOY -> 0xFFD8C890.toInt(); else -> -1 })
            } else if (g.kind == GrenadeKind.FRAG) {
                x.scale(0.12f, 0.12f, 0.12f); cube(0xFF3B4A2C.toInt())
            } else {
                x.scale(0.16f, 0.09f, 0.09f); cube(0xFF8E948A.toInt())
            }
        }
        for (pk in w.pickups) if (near(cam, pk.x, pk.y, 25f)) drawPickup(pk, w.time)
        for (d in w.decals) if (d.kind == DecalKind.CASING && near(cam, d.x, d.y, 14f)) {
            level.lightAt(d.x, d.y, amb); setAmbient()
            x.reset().translate(d.x, 0.015f, d.y).rotY(d.rot).scale(0.06f, 0.025f, 0.025f)
            cube(0xFFB08A3E.toInt())
        }
        val p = w.player
        // Yourself, back to the wall, when the camera is over your shoulder.
        if (thirdT > 0.35f && p.alive) drawSoldier(p, w.time, atan2(p.coverNy, p.coverNx))
        for (a in w.actors) {
            if (a === w.player || !near(cam, a.x, a.y, 40f)) continue
            if (a.alive && dist(a.x, a.y, cam.x, cam.z) < 0.55f) continue // standing in your face
            drawSoldier(a, w.time)
        }

        // Glass.
        gl.enable(GL.BLEND)
        gl.blendFunc(GL.SRC_ALPHA, GL.ONE_MINUS_SRC_ALPHA)
        gl.depthMask(false)
        gl.uniformMatrix4fv(u["uModel"]!!, identity)
        gl.uniform1f(u["uLayer"]!!, -1f)
        gl.uniform4f(u["uTint"]!!, 1f, 1f, 1f, 1f)
        gl.uniform3f(u["uAmbient"]!!, 0f, 0f, 0f)
        gl.uniform1f(u["uShade"]!!, 0f)
        gl.disable(GL.CULL_FACE)
        bindVao(glassVao)
        gl.drawArrays(GL.TRIANGLES, 0, glassCount)
        gl.enable(GL.CULL_FACE)

        drawEffects(w, cam)
        gl.depthMask(true)
        gl.disable(GL.BLEND)

        collectMarkers(w)

        // Through a high-power scope the HUD draws the scope view instead of the weapon.
        val scoped = w.player.weapon.spec.scope && adsT > 0.85f
        if (showViewmodel && w.player.alive && thirdT < 0.5f && !scoped) {
            gl.clear(GL.DEPTH_BUFFER_BIT)
            drawViewmodel(w, cam, dt)
        }
        bindVao(0)
    }

    private fun near(cam: Camera, px: Float, pz: Float, r: Float) = abs(px - cam.x) < r && abs(pz - cam.z) < r

    private fun setAmbient() = gl.uniform3f(u["uAmbient"]!!, amb[0], amb[1], amb[2])

    private fun cube(color: Int, layer: Tex = Tex.WHITE, emissive: Float = 0f, alpha: Float = 1f) {
        bindVao(cubeVao)
        gl.uniformMatrix4fv(u["uModel"]!!, x.m)
        gl.uniform4f(u["uTint"]!!, ((color shr 16) and 255) / 255f, ((color shr 8) and 255) / 255f, (color and 255) / 255f, alpha)
        gl.uniform1f(u["uLayer"]!!, layer.ordinal.toFloat())
        gl.uniform1f(u["uEmissive"]!!, emissive)
        gl.drawArrays(GL.TRIANGLES, 0, cubeCount)
    }

    private fun gatherLights(w: World, cam: Camera) {
        lightCount = 0
        fun add(px: Float, py: Float, pz: Float, r: Float, cr: Float, cg: Float, cb: Float) {
            if (lightCount >= 8) return
            val i = lightCount * 4
            lightPos[i] = px; lightPos[i + 1] = py; lightPos[i + 2] = pz; lightPos[i + 3] = r
            lightCol[i] = cr; lightCol[i + 1] = cg; lightCol[i + 2] = cb; lightCol[i + 3] = 1f
            lightCount++
        }
        val p = w.player
        if (p.muzzleFlash > 0f) add(p.x + cos(p.facing) * 0.8f, 1.4f, p.y + sin(p.facing) * 0.8f, 7f, 1.6f, 1.2f, 0.7f)
        for (pt in w.particles) {
            when (pt.kind) {
                PKind.FIRE -> add(pt.x, 1f, pt.y, 10f, 3f * pt.life / pt.maxLife, 1.8f * pt.life / pt.maxLife, 0.6f * pt.life / pt.maxLife)
                PKind.FLASH -> add(pt.x, 1f, pt.y, 12f, 4f * pt.life / pt.maxLife, 4f * pt.life / pt.maxLife, 4f * pt.life / pt.maxLife)
                else -> {}
            }
        }
        val others = w.actors.filter { it !== p && it.muzzleFlash > 0f && near(cam, it.x, it.y, 20f) }
            .sortedBy { dist(it.x, it.y, cam.x, cam.z) }
        for (a in others) add(a.x + cos(a.facing) * 0.8f, 1.3f, a.y + sin(a.facing) * 0.8f, 6f, 1.4f, 1.05f, 0.6f)
        if (!w.intelTaken) add(map.intelX, 1.1f, map.intelY, 2.5f, 0.3f, 0.5f, 0.9f)
    }

    // ---------------------------------------------------------------- props

    private fun drawDoor(d: Door) {
        val ang = (d.swing * d.open * PI / 2).toFloat()
        level.lightAt(d.x + 0.5f, d.y + 0.5f, amb); setAmbient()
        if (d.horizontal) {
            x.reset().translate(d.x.toFloat(), 0f, d.y + 0.5f).rotY(-ang).translate(0.49f, LevelMesh.DOOR_H / 2f, 0f)
                .scale(0.97f, LevelMesh.DOOR_H - 0.02f, 0.07f)
        } else {
            x.reset().translate(d.x + 0.5f, 0f, d.y.toFloat()).rotY(-ang).translate(0f, LevelMesh.DOOR_H / 2f, 0.49f)
                .scale(0.07f, LevelMesh.DOOR_H - 0.02f, 0.97f)
        }
        cube(-1, Tex.DOOR)
        // Handle.
        if (d.horizontal) x.reset().translate(d.x.toFloat(), 0f, d.y + 0.5f).rotY(-ang).translate(0.85f, 1.0f, 0f).scale(0.1f, 0.03f, 0.12f)
        else x.reset().translate(d.x + 0.5f, 0f, d.y.toFloat()).rotY(-ang).translate(0f, 1.0f, 0.85f).scale(0.12f, 0.03f, 0.1f)
        cube(0xFFC9B38A.toInt())
    }

    private fun drawIntel(w: World) {
        if (w.intelTaken) return
        val ix = map.intelX
        val iz = map.intelY
        level.lightAt(ix, iz, amb); setAmbient()
        x.reset().translate(ix, 0.37f, iz).scale(0.6f, 0.74f, 0.5f); cube(0xFF3A3632.toInt(), Tex.DESK)
        x.reset().translate(ix, 0.76f, iz).scale(0.36f, 0.025f, 0.26f); cube(0xFF1E1E22.toInt())
        x.reset().translate(ix - 0.12f, 0.88f, iz).rotZ(-0.25f).scale(0.02f, 0.24f, 0.34f); cube(0xFF1E1E22.toInt())
        val pulse = 0.6f + 0.4f * sin(w.time * 4f)
        x.reset().translate(ix - 0.11f, 0.88f, iz).rotZ(-0.25f).scale(0.022f, 0.2f, 0.3f)
        cube(0xFF5AA0FF.toInt(), emissive = pulse)
    }

    /** The radio set on its table: a green light while it works, dark once it's cut. */
    private fun drawRadio(w: World) {
        if (!map.hasRadio) return
        val rx = map.radioX
        val rz = map.radioY
        level.lightAt(rx, rz, amb); setAmbient()
        x.reset().translate(rx, 0.37f, rz).scale(0.7f, 0.74f, 0.5f); cube(0xFF3A3632.toInt(), Tex.DESK)
        x.reset().translate(rx, 0.9f, rz).scale(0.46f, 0.28f, 0.3f); cube(0xFF3E4A3A.toInt(), Tex.METAL)
        x.reset().translate(rx - 0.05f, 0.9f, rz + 0.155f).scale(0.3f, 0.16f, 0.01f); cube(0xFF202420.toInt())
        x.reset().translate(rx + 0.16f, 1.3f, rz - 0.08f).scale(0.015f, 0.55f, 0.015f); cube(0xFF202020.toInt())
        val on = !w.radioCut
        x.reset().translate(rx + 0.17f, 0.97f, rz + 0.16f).scale(0.03f, 0.03f, 0.01f)
        cube(if (on) 0xFF40FF60.toInt() else 0xFF302020.toInt(), emissive = if (on) 0.6f + 0.4f * sin(w.time * 5f) else 0f)
        // A handset on its cable.
        x.reset().translate(rx - 0.24f, 0.8f, rz + 0.1f).scale(0.06f, 0.05f, 0.18f); cube(0xFF1A1A1A.toInt())
    }

    private fun gunLength(c: WeaponClass) = when (c) {
        WeaponClass.PISTOL -> 0.25f
        WeaponClass.SMG -> 0.5f
        WeaponClass.SHOTGUN -> 0.75f
        WeaponClass.RIFLE -> 0.8f
        WeaponClass.LMG -> 0.95f
        WeaponClass.SNIPER -> 1.05f
        WeaponClass.MELEE -> 0.22f
    }

    /** A dropped weapon lying on the floor, with a faint glint so you can spot it. */
    private fun drawPickup(pk: com.breachline.game.core.Pickup, time: Float) {
        level.lightAt(pk.x, pk.y, amb); setAmbient()
        val len = gunLength(pk.spec.cls)
        val gm = GunModels.weapons[pk.spec.id]?.let { model(it.file) }
        if (gm != null) {
            // Lying on its side on the floor.
            x.reset().translate(pk.x, (gm.max[0] - gm.min[0]) / 2f + 0.005f, pk.y).rotY(pk.rot).rotZ(PI.toFloat() / 2f)
            drawModel(gm)
            if (pk.ammo > 0) {
                val glint = 0.4f + 0.6f * ((sin(time * 3f + pk.rot * 5f) + 1f) / 2f)
                x.reset().translate(pk.x, (gm.max[0] - gm.min[0]) + 0.012f, pk.y).rotY(pk.rot)
                    .scale(0.02f, 0.01f, (gm.max[2] - gm.min[2]) * 0.5f); cube(0xFFFFD27A.toInt(), emissive = glint)
            }
            return
        }
        x.reset().translate(pk.x, 0.045f, pk.y).rotY(pk.rot)
        x.push().scale(len, 0.07f, 0.06f); cube(0xFF1C1E21.toInt()); x.pop()
        x.push().translate(len * 0.1f, -0.005f, 0.07f).scale(0.06f, 0.05f, 0.14f); cube(0xFF26282B.toInt()); x.pop()
        if (pk.spec.cls != WeaponClass.PISTOL && pk.spec.cls != WeaponClass.SMG && pk.spec.cls != WeaponClass.MELEE) {
            x.push().translate(-len * 0.55f, 0f, 0f).scale(len * 0.3f, 0.08f, 0.05f)
            cube(if (pk.spec.cls == WeaponClass.SHOTGUN) 0xFF5A3E26.toInt() else 0xFF2E3034.toInt()); x.pop()
        }
        if (pk.ammo > 0) {
            val glint = 0.4f + 0.6f * ((sin(time * 3f + pk.rot * 5f) + 1f) / 2f)
            x.push().translate(0f, 0.04f, 0f).scale(len * 0.6f, 0.01f, 0.02f); cube(0xFFFFD27A.toInt(), emissive = glint); x.pop()
        }
    }

    // ---------------------------------------------------------------- soldiers

    private fun drawSoldier(a: Actor, time: Float, facing: Float = a.facing) {
        val lk = a.look
        level.lightAt(a.x, a.y, amb)
        if (a.muzzleFlash > 0f) { amb[0] += 0.5f; amb[1] += 0.4f; amb[2] += 0.2f }
        setAmbient()
        characterFor(a)?.let { drawCharacter(it, a, time, facing); return }
        val hit = a.hitFlash > 0f
        fun c(col: Int) = if (hit) -1 else col
        val team = if (a.team == Team.BLUE) 0xFF3D8BFF.toInt() else 0xFFE5483B.toInt()
        val dying = clamp((time - a.deathTime) / 0.65f, 0f, 1f)
        // "Crumple" first drops to the knees, then falls forward.
        val kneeling = !a.alive && a.deathAnim == 2 && dying < 0.5f
        val crouch = (a.crouching && a.alive) || kneeling
        val move = if (a.alive) min(1f, a.speed / 3.5f) else 0f
        val hip = if (crouch) 0.6f else 0.93f
        val bulk = if (a.role == Role.SHOTGUNNER) 1.1f else 1f
        val half = (PI / 2).toFloat()
        val skin = c(lk.skin)
        val hair = c(hairColor(a))
        val pants = c(lk.uniform)
        val shirt = c(shade(lk.uniform, 1.04f))
        val vest = c(lk.vest)
        val boots = c(0xFF2A2622.toInt())
        val gloves = c(0xFF2E2A26.toInt())

        x.reset().translate(a.x, 0f, a.y)
        if (a.alive) {
            x.rotY(-facing)
            // Lean into a run; a slight bob with each step.
            x.translate(0f, abs(sin(a.walkPhase)) * 0.025f * move, 0f)
        } else {
            // Fall about the feet in a direction that depends on the death animation.
            val fall = when (a.deathAnim) { 2 -> clamp((dying - 0.4f) / 0.6f, 0f, 1f); else -> dying }
            val eased = fall * fall * (3f - 2f * fall)
            val dir = when (a.deathAnim) {
                1 -> a.deathDir + if (a.id % 2 == 0) half else -half
                2 -> a.facing
                else -> a.deathDir
            }
            val twist = if (a.deathAnim == 3) (if (a.id % 2 == 0) 1.6f else -1.6f) * eased else 0f
            x.rotY(-dir).translate(0f, 0.14f * eased, 0f).rotZ(-eased * half).rotY(dir - a.facing + twist)
        }

        // Legs: thigh, knee, shin and boot, swinging as they walk; folded when crouching.
        for (side in intArrayOf(-1, 1)) {
            val phase = a.walkPhase + if (side < 0) 0f else PI.toFloat()
            val thigh = if (crouch) 1.2f else sin(phase) * 0.55f * move
            val knee = if (crouch) 1.85f else max(0f, -cos(phase)) * 0.95f * move
            x.push().translate(0f, hip, side * 0.1f).rotZ(thigh)
            seg(0f, 0.02f, 0f, 0f, -0.44f, 0f, 0.085f, 0.064f, pants)
            ball(0f, -0.44f, 0f, 0.064f, pants)
            x.translate(0f, -0.44f, 0f).rotZ(-knee)
            seg(0f, 0f, 0f, 0f, -0.4f, 0f, 0.062f, 0.046f, pants)
            // Boot: ankle, a rounded shoe and the toe cap.
            seg(0f, -0.36f, 0f, 0f, -0.44f, 0f, 0.055f, 0.055f, boots)
            x.push().translate(0.05f, -0.445f, 0f).scale(0.24f, 0.08f, 0.11f); cube(boots); x.pop()
            ball(0.16f, -0.445f, 0f, 0.058f, boots, sy = 0.075f / 0.116f)
            x.pop()
        }

        // Hips and belt, a tapered torso, shoulders, and the vest over it.
        ball(0f, hip + 0.03f, 0f, 0.17f, pants, sx = 0.75f, sz = 1.05f * bulk, sy = 0.62f)
        seg(0f, hip + 0.1f, 0f, 0f, hip + 0.5f, 0f, 0.15f, 0.19f, shirt, depth = 0.72f, width = bulk)
        ball(0f, hip + 0.49f, 0f, 0.2f, shirt, sx = 0.66f, sy = 0.45f, sz = 1.02f * bulk)
        seg(0f, hip + 0.1f, 0f, 0f, hip + 0.13f, 0f, 0.16f, 0.16f, c(0xFF2A2622.toInt()), depth = 0.75f, width = bulk * 1.02f) // belt
        seg(0f, hip + 0.15f, 0f, 0f, hip + 0.49f, 0f, 0.175f, 0.192f, vest, depth = 0.86f, width = bulk * 1.02f)
        for (k in -1..1) {
            x.push().translate(0.15f, hip + 0.24f, k * 0.085f).scale(0.06f, 0.09f, 0.075f); cube(c(shade(lk.vest, 0.82f))); x.pop()
        }
        if (lk.backpack) {
            x.push().translate(-0.2f, hip + 0.33f, 0f).scale(0.16f, 0.4f, 0.3f); cube(c(shade(lk.vest, 0.85f))); x.pop()
            seg(-0.2f, hip + 0.58f, -0.16f, -0.2f, hip + 0.58f, 0.16f, 0.06f, 0.06f, c(shade(lk.uniform, 0.8f))) // rolled mat
        }

        // Neck and head: jaw, nose, eyes, brows, ears.
        val headY = hip + 0.76f
        seg(0f, hip + 0.53f, 0f, 0f, hip + 0.68f, 0f, 0.055f, 0.05f, skin)
        ball(0.01f, headY, 0f, 0.12f, skin, sx = 0.88f, sy = 1.06f, sz = 0.8f)
        ball(0.03f, headY - 0.065f, 0f, 0.064f, skin, sx = 1f, sy = 0.7f, sz = 1.1f)
        ball(0.103f, headY - 0.015f, 0f, 0.019f, skin, sy = 1.5f)
        ball(0.094f, headY - 0.065f, 0f, 0.011f, c(shade(lk.skin, 0.7f)), sx = 0.6f, sz = 3f)
        for (side in intArrayOf(-1, 1)) {
            ball(0.092f, headY + 0.01f, side * 0.04f, 0.015f, c(0xFF1C1612.toInt()), sx = 0.7f, sy = 0.75f)
            x.push().translate(0.098f, headY + 0.033f, side * 0.042f).scale(0.018f, 0.01f, 0.045f); cube(hair); x.pop()
            ball(-0.005f, headY + 0.005f, side * 0.097f, 0.03f, c(shade(lk.skin, 0.92f)), sx = 0.8f, sy = 1.4f, sz = 0.6f)
        }
        // Hair shows under every headgear; a ponytail or bun on some.
        dome(-0.012f, headY + 0.005f, 0f, 0.122f, hair, sx = 0.95f, sy = 1.15f, sz = 0.84f)
        if (a.female && lk.headgear != 0) ball(-0.115f, headY - 0.03f, 0f, 0.05f, hair, sy = 1.4f)
        when (lk.headgear) {
            0 -> { // Helmet: a shell with a rim.
                dome(-0.005f, headY + 0.04f, 0f, 0.142f, c(lk.helmet), sx = 0.98f, sy = 0.95f, sz = 0.92f)
                seg(-0.14f, headY + 0.045f, 0f, 0.13f, headY + 0.045f, 0f, 0.128f, 0.128f, c(shade(lk.helmet, 0.85f)), depth = 0.12f, width = 0.92f)
            }
            1 -> { // Cap with a peak.
                dome(0f, headY + 0.03f, 0f, 0.128f, c(lk.helmet), sx = 0.96f, sy = 0.8f, sz = 0.88f)
                x.push().translate(0.13f, headY + 0.035f, 0f).scale(0.12f, 0.014f, 0.16f); cube(c(lk.helmet)); x.pop()
            }
            2 -> { // Beanie with a folded band.
                dome(-0.005f, headY + 0.02f, 0f, 0.13f, c(shade(lk.uniform, 0.7f)), sx = 0.95f, sy = 1.15f, sz = 0.88f)
                seg(-0.12f, headY + 0.035f, 0f, 0.12f, headY + 0.035f, 0f, 0.115f, 0.115f, c(shade(lk.uniform, 0.62f)), depth = 0.28f, width = 0.92f)
            }
            else -> {}
        }

        // Arms: shoulder, upper arm with the team armband, elbow, forearm, gloved hand.
        val gunY = hip + 0.36f
        val len = gunLength(a.weapon.spec.cls)
        val rightHand: FloatArray
        val leftHand: FloatArray
        if (!a.alive) {
            // The weapon has been dropped; arms go limp.
            rightHand = floatArrayOf(0.05f, hip + 0.1f, 0.42f)
            leftHand = floatArrayOf(0.2f, hip + 0.12f, -0.4f)
        } else {
            // Weapon held at the chest; dips while reloading.
            x.push().translate(0.16f, gunY, 0.07f)
            if (!a.reloading) x.rotZ(a.pitch.coerceIn(-0.6f, 0.6f)) else x.rotZ(-0.6f)
            val gd = GunModels.weapons[a.weapon.spec.id]
            val gm = gd?.let { model(it.file) }
            if (gd != null && gm != null) {
                // The real weapon, muzzle forward, grip in the right hand.
                x.push().rotY(-PI.toFloat() / 2f).translate(-gm.cx, -gm.y(gd.gripY), -gm.z(gd.gripZ))
                drawModel(gm)
                x.pop()
            } else {
            x.push().translate(len / 2f, 0f, 0f).scale(len, 0.075f, 0.055f); cube(0xFF1C1E21.toInt()); x.pop()
            x.push().translate(len * 0.3f, -0.08f, 0f).scale(0.055f, 0.13f, 0.04f); cube(0xFF26282B.toInt()); x.pop()
            if (a.weapon.spec.cls != WeaponClass.PISTOL && a.weapon.spec.cls != WeaponClass.MELEE) {
                x.push().translate(-0.1f, -0.02f, 0f).scale(0.2f, 0.09f, 0.05f); cube(0xFF26282B.toInt()); x.pop()
            }
            }
            x.pop()
            val pitch = if (a.reloading) -0.6f else a.pitch.coerceIn(-0.6f, 0.6f)
            val reach = if (a.weapon.spec.cls == WeaponClass.PISTOL) 0.12f else len * 0.55f
            rightHand = floatArrayOf(0.16f + 0.06f * cos(pitch), gunY - 0.03f + 0.06f * sin(pitch), 0.08f)
            leftHand = floatArrayOf(0.16f + reach * cos(pitch), gunY - 0.01f + reach * sin(pitch), 0.03f)
        }
        arm(1, hip, bulk, rightHand, shirt, team, gloves)
        arm(-1, hip, bulk, leftHand, shirt, team, gloves)
    }

    private val elbow = FloatArray(3)

    /** One arm from the shoulder to [hand], bending the elbow down and out like a real arm. */
    private fun arm(side: Int, hip: Float, bulk: Float, hand: FloatArray, sleeve: Int, band: Int, glove: Int) {
        val sx = 0f; val sy = hip + 0.5f; val sz = side * 0.185f * bulk
        val l1 = 0.29f; val l2 = 0.27f
        var dx = hand[0] - sx; var dy = hand[1] - sy; var dz = hand[2] - sz
        var d = sqrt(dx * dx + dy * dy + dz * dz)
        d = clamp(d, 0.08f, (l1 + l2) * 0.999f)
        val dl = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
        dx /= dl; dy /= dl; dz /= dl
        val hx = sx + dx * d; val hy = sy + dy * d; val hz = sz + dz * d
        // Two-bone IK: the elbow sits on a circle around the shoulder-hand line, towards the pole.
        val along = (l1 * l1 - l2 * l2 + d * d) / (2f * d)
        val h = sqrt(max(0f, l1 * l1 - along * along))
        var px = -0.35f; var py = -1f; var pz = side * 0.7f
        val dot = px * dx + py * dy + pz * dz
        px -= dot * dx; py -= dot * dy; pz -= dot * dz
        val pl = sqrt(px * px + py * py + pz * pz).coerceAtLeast(1e-4f)
        elbow[0] = sx + dx * along + px / pl * h
        elbow[1] = sy + dy * along + py / pl * h
        elbow[2] = sz + dz * along + pz / pl * h
        ball(sx, sy, sz, 0.068f, sleeve)
        seg(sx, sy, sz, elbow[0], elbow[1], elbow[2], 0.06f, 0.048f, sleeve)
        // Team armband a third of the way down the upper arm.
        val bx = sx + (elbow[0] - sx) * 0.3f; val by = sy + (elbow[1] - sy) * 0.3f; val bz = sz + (elbow[2] - sz) * 0.3f
        val ex = sx + (elbow[0] - sx) * 0.48f; val ey = sy + (elbow[1] - sy) * 0.48f; val ez = sz + (elbow[2] - sz) * 0.48f
        seg(bx, by, bz, ex, ey, ez, 0.06f, 0.056f, band)
        ball(elbow[0], elbow[1], elbow[2], 0.05f, sleeve)
        seg(elbow[0], elbow[1], elbow[2], hx, hy, hz, 0.047f, 0.037f, sleeve)
        ball(hx, hy, hz, 0.045f, glove, sx = 1.2f, sz = 0.8f)
    }

    private fun hairColor(a: Actor): Int {
        val dark = (a.look.skin and 255) < 0x80
        return when ((a.id * 7 + 3) % 5) {
            0 -> 0xFF14100C.toInt()
            1 -> 0xFF2A1C12.toInt()
            2 -> if (dark) 0xFF120E0A.toInt() else 0xFF5A3C22.toInt()
            3 -> if (dark) 0xFF1E1610.toInt() else 0xFF8A6A3E.toInt()
            else -> 0xFF3A2A1C.toInt()
        }
    }

    // ---------------------------------------------------------------- animated characters

    /** The generated, rigged soldier (assets/models/soldier.bls), if it loaded. */
    private class Character(val vao: Int, val count: Int, val tex: Int, val bls: Bls, val team: Team) {
        val sk get() = bls.skeleton
        val chest = sk.find("Spine")
        val rArm = sk.find("RightArm"); val rFore = sk.find("RightForeArm"); val rHand = sk.find("RightHand")
        val lArm = sk.find("LeftArm"); val lFore = sk.find("LeftForeArm"); val lHand = sk.find("LeftHand")
        val hips = sk.find("Hips")
        val legs = intArrayOf(sk.find("LeftUpLeg"), sk.find("LeftLeg"), sk.find("LeftFoot"), sk.find("RightUpLeg"), sk.find("RightLeg"), sk.find("RightFoot"))
        /** Where each palm is, in its hand bone's space (the rig's hand joint sits partway down the forearm). */
        val rPalm = palm(rHand)
        val lPalm = palm(lHand)

        private fun palm(hand: Int): FloatArray {
            if (hand < 0) return floatArrayOf(0f, 0f, 0f)
            val rest = Pose(sk.n)
            sk.restT.copyInto(rest.t); sk.restR.copyInto(rest.r)
            Anim.globals(sk, rest)
            // The vertices that move with the hand bone; the palm is a little short of the farthest ones (fingertips).
            val v = bls.vertices
            val hx = rest.gp[hand * 3]; val hy = rest.gp[hand * 3 + 1]; val hz = rest.gp[hand * 3 + 2]
            val pts = ArrayList<FloatArray>()
            var i = 0
            while (i < v.size) {
                if (v[i + 8].toInt() == hand && v[i + 12] > 0.6f) pts.add(floatArrayOf(v[i] - hx, v[i + 1] - hy, v[i + 2] - hz))
                i += Bls.STRIDE
            }
            if (pts.isEmpty()) return floatArrayOf(0f, 0f, 0f)
            pts.sortByDescending { it[0] * it[0] + it[1] * it[1] + it[2] * it[2] }
            val tips = pts.take(30)
            val tip = FloatArray(3) { c -> tips.map { it[c] }.average().toFloat() * 0.72f }
            // Into the bone's own space.
            val q = floatArrayOf(-rest.gq[hand * 4], -rest.gq[hand * 4 + 1], -rest.gq[hand * 4 + 2], rest.gq[hand * 4 + 3])
            val out = FloatArray(3)
            Anim.rotate(q, 0, tip[0], tip[1], tip[2], out)
            return out
        }
    }

    /** Each soldier's animation: the clip playing, how far in, and the one it's fading from. */
    private class AnimState(n: Int) {
        var clip = "idle"
        var time = 0f
        var prev: String? = null
        var prevTime = 0f
        /** World time when the current clip started. */
        var since = -99f
        /** How far into a crouch they are (0 standing, 1 crouched), eased. */
        var crouchT = 0f
        val pose = Pose(n)
        val from = Pose(n)
    }

    private val characters = ArrayList<Character>()
    private val teamCharacters = HashMap<Team, List<Character>>()
    /** Crouched: the height the hips go down to, and how far the body leans forward (radians). */
    private val CROUCH_HIP_Y = 0.66f
    private val CROUCH_LEAN = 0.15f
    private var skinProg = 0
    private val us = HashMap<String, Int>()
    private val animStates = HashMap<Int, AnimState>()
    private var frameDt = 0f

    /** Loads every character model; with none (missing or broken files) soldiers use the built-in shapes. */
    private fun initCharacter() {
        val loaded = ArrayList<Pair<Bls, Team>>()
        for ((team, files) in CHARACTERS) for (f in files) {
            try { loaded.add(Bls.parse(assets(f) ?: continue) to team) } catch (e: Exception) { }
        }
        if (loaded.isEmpty()) return
        try {
            val bones = loaded.maxOf { it.first.skeleton.n }
            skinProg = program(Shaders.SKIN_VS.replace("MAX_BONES", "$bones"), Shaders.LIT_FS)
            for (n in listOf("uViewProj", "uModel", "uBones", "uTex", "uTint", "uAmbient", "uShade", "uEmissive", "uEye",
                "uFogColor", "uFogDensity", "uLightCount", "uLightPos", "uLightColor")) us[n] = gl.uniformLocation(skinProg, n)
        } catch (e: Exception) {
            return
        }
        for ((b, team) in loaded) {
            val tex = gl.genTexture()
            gl.bindTexture(GL.TEXTURE_2D_ARRAY, tex)
            gl.texImage3D(GL.TEXTURE_2D_ARRAY, GL.RGBA8, b.texSize, b.texSize, 1, GL.RGBA, GL.UNSIGNED_BYTE, b.texture)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MIN_FILTER, GL.LINEAR_MIPMAP_LINEAR)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MAG_FILTER, GL.LINEAR)
            gl.generateMipmap(GL.TEXTURE_2D_ARRAY)
            gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
            val vao = gl.genVertexArray()
            gl.bindVertexArray(vao)
            val vbo = gl.genBuffer()
            gl.bindBuffer(GL.ARRAY_BUFFER, vbo)
            val fb = floatBuffer(b.vertices.size)
            fb.put(b.vertices).position(0)
            gl.bufferData(GL.ARRAY_BUFFER, fb, GL.STATIC_DRAW)
            val stride = Bls.STRIDE * 4
            gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, GL.FLOAT, false, stride, 0)
            gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, GL.FLOAT, false, stride, 12)
            gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, GL.FLOAT, false, stride, 24)
            gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 4, GL.FLOAT, false, stride, 32)
            gl.enableVertexAttribArray(4); gl.vertexAttribPointer(4, 4, GL.FLOAT, false, stride, 48)
            gl.bindVertexArray(0)
            boundVao = -1
            characters.add(Character(vao, b.vertexCount, tex, b, team))
        }
    }

    /** Which body a soldier has: one of their side's, the same one every time. */
    private fun characterFor(a: Actor): Character? {
        if (characters.isEmpty()) return null
        val own = teamCharacters.getOrPut(a.team) { characters.filter { it.team == a.team }.ifEmpty { characters } }
        return own[a.id.mod(own.size)]
    }

    /**
     * A soldier as the generated, animated character: the clip follows what they're doing (idle, walk,
     * run, one of two deaths), cross-fading between clips. Crouching bends the idle or walk pose down at the
     * knees with the back kept fairly straight. Then both arms are bent onto the weapon.
     * Character space: +Z forward, +Y up, -X to their right.
     */
    private fun drawCharacter(ch: Character, a: Actor, time: Float, facing: Float) {
        val sk = ch.sk
        val st = animStates.getOrPut(a.id) { AnimState(sk.n) }
        val want: String
        val rate: Float
        when {
            !a.alive -> { want = if (a.deathAnim == 0 || a.deathAnim == 3) "death_back" else "death_fwd"; rate = 1f }
            a.crouching && a.speed > 0.15f -> { want = "walk"; rate = a.speed / 0.9f }
            a.crouching -> { want = "idle"; rate = 1f }
            a.speed > 3.3f -> { want = "run"; rate = a.speed / 4.6f }
            a.speed > 0.25f -> { want = "walk"; rate = a.speed / 1.15f }
            else -> { want = "idle"; rate = 1f }
        }
        if (want != st.clip) {
            st.prev = st.clip; st.prevTime = st.time; st.clip = want; st.time = 0f
            // A death starts when they died, even if they weren't on screen at that moment.
            st.since = if (a.alive) time else a.deathTime
        }
        // Deaths are played faster and from just after the hit, so bodies drop quickly.
        if (a.alive) st.time += frameDt * rate
        else st.time = 0.3f + max(0f, time - a.deathTime) * (if (st.clip == "death_back") 1.9f else 1.4f)
        // Cross-fade over 0.2 s of game time (not frames).
        val fade = clamp((time - st.since) / 0.2f, 0f, 1f)
        val clip = ch.bls.clips[st.clip] ?: return
        Anim.sample(sk, clip, st.time, a.alive, st.pose)
        val prev = st.prev?.let { ch.bls.clips[it] }
        if (fade < 1f && prev != null) {
            Anim.sample(sk, prev, st.prevTime + (time - st.since), true, st.from)
            Anim.blend(st.from, st.pose, fade, sk.n)
            st.from.t.copyInto(st.pose.t); st.from.r.copyInto(st.pose.r)
        }
        Anim.globals(sk, st.pose)
        st.crouchT = if (!a.alive) 0f else st.crouchT + ((if (a.crouching) 1f else 0f) - st.crouchT) * min(1f, frameDt * 8f)
        Anim.crouch(sk, st.pose, ch.hips, ch.legs, CROUCH_HIP_Y, CROUCH_LEAN, st.crouchT)

        // Where the body faces: a backward fall faces the shooter, a forward fall faces away.
        val bodyFacing = if (a.alive) facing else if (st.clip == "death_back") a.deathDir + PI.toFloat() else a.deathDir
        x.reset().translate(a.x, 0f, a.y).rotY(-bodyFacing).rotY(PI.toFloat() / 2f)

        // Weapon at the chest, both hands on it.
        val gd = GunModels.weapons[a.weapon.spec.id]
        val gm = gd?.let { model(it.file) }
        var gx = 0f; var gy = 0f; var gz = 0f
        val pitch = if (a.reloading) -0.6f else a.pitch.coerceIn(-0.6f, 0.6f)
        if (a.alive && ch.chest >= 0) {
            gx = st.pose.gp[ch.chest * 3] - 0.1f
            gy = st.pose.gp[ch.chest * 3 + 1] - 0.2f
            gz = st.pose.gp[ch.chest * 3 + 2] + 0.26f
            Anim.reach(sk, st.pose, ch.rArm, ch.rFore, ch.rHand, ch.rPalm, gx, gy - 0.01f, gz, -0.7f, -1f, -0.3f)
            val cls = a.weapon.spec.cls
            if (cls == WeaponClass.PISTOL) {
                Anim.reach(sk, st.pose, ch.lArm, ch.lFore, ch.lHand, ch.lPalm, gx + 0.04f, gy - 0.03f, gz - 0.01f, 0.7f, -1f, -0.3f)
            } else if (cls != WeaponClass.MELEE) {
                // The fore-end, turned with the aim.
                var fy = 0f; var fz = 0.3f
                if (gd != null && gm != null) { fy = gm.y(gd.foreY) - gm.y(gd.gripY); fz = gm.z(gd.gripZ) - gm.z(gd.foreZ) }
                val cp = cos(pitch); val sp = sin(pitch)
                Anim.reach(sk, st.pose, ch.lArm, ch.lFore, ch.lHand, ch.lPalm, gx, gy + cp * fy + sp * fz - 0.03f, gz - sp * fy + cp * fz, 0.7f, -1f, -0.3f)
            }
        }
        Anim.skin(sk, st.pose)

        // The body.
        gl.useProgram(skinProg)
        bindVao(ch.vao)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, ch.tex)
        gl.uniformMatrix4fv(us["uModel"]!!, x.m)
        gl.uniformMatrix4fvArray(us["uBones"]!!, sk.n, st.pose.skin)
        gl.uniform3f(us["uAmbient"]!!, amb[0], amb[1], amb[2])
        // A little colour variation per soldier, and a white flash when hit.
        val k = if (a.hitFlash > 0f) 2.2f else 1f
        val u = a.look.uniform
        gl.uniform4f(us["uTint"]!!, k * (0.88f + 0.24f * ((u shr 16) and 255) / 255f), k * (0.88f + 0.24f * ((u shr 8) and 255) / 255f),
            k * (0.88f + 0.24f * (u and 255) / 255f), 1f)
        gl.drawArrays(GL.TRIANGLES, 0, ch.count)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
        gl.useProgram(lit)

        // Team armbands on both upper arms.
        val team = if (a.team == Team.BLUE) 0xFF3D8BFF.toInt() else 0xFFE5483B.toInt()
        for ((up, lo) in listOf(ch.rArm to ch.rFore, ch.lArm to ch.lFore)) {
            if (up < 0 || lo < 0) continue
            val p = st.pose.gp
            fun at(f: Float, c: Int) = p[up * 3 + c] + (p[lo * 3 + c] - p[up * 3 + c]) * f
            seg(at(0.3f, 0), at(0.3f, 1), at(0.3f, 2), at(0.55f, 0), at(0.55f, 1), at(0.55f, 2), 0.052f, 0.049f, team)
        }

        if (!a.alive) return
        if (gd != null && gm != null) {
            x.push().translate(gx, gy, gz).rotX(-pitch).rotY(PI.toFloat()).translate(-gm.cx, -gm.y(gd.gripY), -gm.z(gd.gripZ))
            drawModel(gm)
            x.pop()
        } else {
            val len = gunLength(a.weapon.spec.cls)
            x.push().translate(gx, gy, gz).rotX(-pitch).translate(0f, 0f, len / 2f).scale(0.055f, 0.075f, len)
            cube(0xFF1C1E21.toInt())
            x.pop()
        }
    }

    // ---------------------------------------------------------------- generated models

    /** A generated model uploaded to the GPU, with its bounding box (see [GunModel] for the layout). */
    class Model(val vao: Int, val count: Int, val tex: Int, val min: FloatArray, val max: FloatArray) {
        val cx get() = (min[0] + max[0]) / 2f
        fun y(f: Float) = min[1] + (max[1] - min[1]) * f
        fun z(f: Float) = min[2] + (max[2] - min[2]) * f
    }

    private val models = HashMap<String, Model?>()

    /** Loads a generated model the first time it's needed (null if the file is missing or broken). */
    private fun model(file: String): Model? = models.getOrPut(file) {
        try {
            val bytes = assets(file) ?: return@getOrPut null
            val b = Blm.parse(bytes)
            val tex = gl.genTexture()
            gl.bindTexture(GL.TEXTURE_2D_ARRAY, tex)
            gl.texImage3D(GL.TEXTURE_2D_ARRAY, GL.RGBA8, b.texSize, b.texSize, 1, GL.RGBA, GL.UNSIGNED_BYTE, b.texture)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MIN_FILTER, GL.LINEAR_MIPMAP_LINEAR)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_MAG_FILTER, GL.LINEAR)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_WRAP_S, GL.REPEAT)
            gl.texParameteri(GL.TEXTURE_2D_ARRAY, GL.TEXTURE_WRAP_T, GL.REPEAT)
            gl.generateMipmap(GL.TEXTURE_2D_ARRAY)
            gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
            val vao = litVao(b.vertices)
            boundVao = -1
            Model(vao, b.vertexCount, tex, b.min, b.max)
        } catch (e: Exception) {
            null
        }
    }

    /** Loads every weapon model up front so nothing stalls mid-mission. */
    private fun preloadModels() {
        GunModels.weapons.values.forEach { model(it.file) }
        GunModels.attachments.values.forEach { model(it) }
        model(GunModels.FRAG)
        model(GunModels.CANISTER)
    }

    private fun drawModel(m: Model, tint: Int = -1) {
        bindVao(m.vao)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, m.tex)
        gl.uniformMatrix4fv(u["uModel"]!!, x.m)
        gl.uniform4f(u["uTint"]!!, ((tint shr 16) and 255) / 255f, ((tint shr 8) and 255) / 255f, (tint and 255) / 255f, 1f)
        gl.uniform1f(u["uLayer"]!!, 0f)
        gl.uniform1f(u["uEmissive"]!!, 0f)
        gl.drawArrays(GL.TRIANGLES, 0, m.count)
        gl.bindTexture(GL.TEXTURE_2D_ARRAY, texture)
    }

    // ---------------------------------------------------------------- rounded body parts

    private var sphereVao = 0
    private var sphereCount = 0
    private var domeVao = 0
    private var domeCount = 0
    private val frustumTapers = floatArrayOf(0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.12f, 1.25f, 1.4f)
    private val frustumVaos = IntArray(frustumTapers.size)
    private var frustumCount = 0
    private var boundVao = -1

    private fun initShapes() {
        val sp = MeshBuilder.sphere()
        sphereVao = litVao(sp); sphereCount = sp.size / MeshBuilder.STRIDE
        val dm = MeshBuilder.sphere(dome = true)
        domeVao = litVao(dm); domeCount = dm.size / MeshBuilder.STRIDE
        for ((i, k) in frustumTapers.withIndex()) {
            val f = MeshBuilder.frustum(k)
            frustumVaos[i] = litVao(f); frustumCount = f.size / MeshBuilder.STRIDE
        }
    }

    private fun bindVao(vao: Int) {
        if (boundVao != vao) { gl.bindVertexArray(vao); boundVao = vao }
    }

    private fun drawMesh(vao: Int, count: Int, color: Int) {
        bindVao(vao)
        gl.uniformMatrix4fv(u["uModel"]!!, x.m)
        gl.uniform4f(u["uTint"]!!, ((color shr 16) and 255) / 255f, ((color shr 8) and 255) / 255f, (color and 255) / 255f, 1f)
        gl.uniform1f(u["uLayer"]!!, Tex.WHITE.ordinal.toFloat())
        gl.uniform1f(u["uEmissive"]!!, 0f)
        gl.drawArrays(GL.TRIANGLES, 0, count)
    }

    /** A rounded blob of radius [r] at (px, py, pz), stretched by sx/sy/sz. */
    private fun ball(px: Float, py: Float, pz: Float, r: Float, color: Int, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f) {
        x.push().translate(px, py, pz).scale(2f * r * sx, 2f * r * sy, 2f * r * sz)
        drawMesh(sphereVao, sphereCount, color)
        x.pop()
    }

    /** The top half of a ball: helmets, caps and hair. */
    private fun dome(px: Float, py: Float, pz: Float, r: Float, color: Int, sx: Float = 1f, sy: Float = 1f, sz: Float = 1f) {
        x.push().translate(px, py, pz).scale(2f * r * sx, 2f * r * sy, 2f * r * sz)
        drawMesh(domeVao, domeCount, color)
        x.pop()
    }

    /**
     * A smooth tapered limb from a (radius [r1]) to b (radius [r2]). [depth] and [width] squash the
     * cross-section (a torso is wider than it is deep).
     */
    private fun seg(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r1: Float, r2: Float, color: Int,
                    depth: Float = 1f, width: Float = 1f) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val hlen = hypot(dx, dz)
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        val k = r2 / r1
        var best = 0
        for (i in frustumTapers.indices) if (abs(frustumTapers[i] - k) < abs(frustumTapers[best] - k)) best = i
        x.push().translate(ax, ay, az).rotY(-atan2(dz, dx)).rotZ(atan2(dy, hlen))
        x.translate(len / 2f, 0f, 0f).scale(len, 2f * r1 * depth, 2f * r1 * width)
        drawMesh(frustumVaos[best], frustumCount, color)
        x.pop()
    }

    private fun shade(c: Int, k: Float): Int {
        val r = (((c shr 16) and 255) * k).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 255) * k).toInt().coerceIn(0, 255)
        val b = ((c and 255) * k).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ---------------------------------------------------------------- first-person weapon

    private fun drawViewmodel(w: World, cam: Camera, dt: Float) {
        val p = w.player
        val ws = p.weapon
        val spec = ws.spec
        // The weapon uses its own fixed vertical field of view so it looks the same on any screen shape.
        val aspect = width / height.toFloat()
        Mat4.perspective(proj, (50 * PI / 180).toFloat(), aspect, 0.01f, 5f)
        bindVao(cubeVao)
        gl.uniformMatrix4fv(u["uViewProj"]!!, proj)
        gl.uniform3f(u["uEye"]!!, 0f, 0f, 0f)
        gl.uniform1f(u["uFogDensity"]!!, 0f)
        gl.uniform1i(u["uLightCount"]!!, 0)
        level.lightAt(p.x, p.y, amb)
        val flash = if (p.muzzleFlash > 0f) 0.8f else 0f
        gl.uniform3f(u["uAmbient"]!!, amb[0] * 0.9f + 0.15f + flash, amb[1] * 0.9f + 0.15f + flash * 0.75f, amb[2] * 0.9f + 0.15f + flash * 0.4f)

        val move = min(1f, p.speed / 3.5f) * (1f - adsT * 0.85f)
        val bob = p.walkPhase
        val kick = (p.bloom / (spec.kick * 2f + 0.001f)).coerceIn(0f, 1f) * (if (p.muzzleFlash > 0f) 1f else 0.6f)
        val reload = if (p.reloading) sin(PI.toFloat() * (1f - p.reloadTimer / p.reloadTotal)) else 0f
        val switching = 1f - clamp((w.time - p.switchTime) / 0.35f, 0f, 1f)
        val sprint = if (p.sprinting) 1f else 0f
        // Takedown: a quick strike forward and down with the weapon.
        val st = (w.time - w.takedownTime) / 0.45f
        val strike = if (st in 0f..1f) sin(PI.toFloat() * st) else 0f

        // A generated weapon model sits with its pistol grip in the right hand.
        val gd = GunModels.weapons[spec.id]
        val gm = gd?.let { model(it.file) }
        val handX = 0f; val handY = -0.075f; val handZ = 0.04f
        var offX = 0f; var offY = 0f; var offZ = 0f
        var adsY = -0.068f
        if (gd != null && gm != null) {
            offX = handX - gm.cx; offY = handY - gm.y(gd.gripY); offZ = handZ - gm.z(gd.gripZ)
            // Aim down the real sights: the line of sight runs along the top rail (or the optic on it).
            val optic = spec.attachments.firstOrNull { it.slot == AttachSlot.OPTIC }
            val sightAbove = if (gd.opticY >= 0f) gm.y(gd.opticY) - gm.y(gd.railY) else when (optic) {
                Attachment.RED_DOT -> RED_DOT_AXIS
                Attachment.SCOPE_2X -> opticHeight(Attachment.SCOPE_2X, 0.05f)
                Attachment.SCOPE_8X -> opticHeight(Attachment.SCOPE_8X, 0.055f)
                else -> 0.012f
            }
            adsY = -(offY + gm.y(gd.railY) + sightAbove) * MODEL_VM_SCALE
        }
        // Real-sized generated weapons sit a little smaller and further forward than the built-in shapes.
        val vmScale = if (gm != null) MODEL_VM_SCALE else 0.75f
        val hipX = if (gm != null) 0.16f else 0.2f
        val hipY = if (gm != null && spec.melee) -0.105f else if (gm != null) -0.14f else -0.16f
        val hipZ = if (gm != null) -0.36f else -0.42f
        val adsX = 0f; val adsZ = -0.32f
        x.reset().translate(
            lerp(hipX, adsX, adsT) + sin(bob * 0.5f) * 0.012f * move,
            lerp(hipY, adsY, adsT) - abs(cos(bob * 0.5f)) * 0.012f * move - reload * 0.12f - switching * 0.25f - sprint * 0.04f,
            lerp(hipZ, adsZ, adsT) + kick * 0.05f - strike * 0.2f,
        )
        x.rotX(kick * 0.12f + sprint * -0.25f - strike * 0.6f).rotZ(-reload * 0.8f + sprint * 0.35f).scale(vmScale, vmScale, vmScale)
        // Model space for the gun: barrel points along -z.
        val dark = 0xFF1E2023.toInt()
        val mid = 0xFF34373C.toInt()
        val sleeve = p.look.uniform
        val skin = p.look.skin
        // Where attachments go on each kind of weapon: muzzle tip, barrel height, top rail, underside, magazine.
        var tip = -0.37f; var barrelY = 0.015f; var railY = 0.04f; var railZ = -0.06f
        var underY = -0.04f; var underZ = -0.24f
        var magY = -0.075f; var magZ = -0.12f; var magH = 0.12f
        val extMag = spec.attachments.contains(Attachment.EXTENDED_MAG)
        val olive = 0xFF4A5233.toInt()
        val wood = 0xFF5A3E26.toInt()
        if (gd != null && gm != null) {
            // A knife is held with the blade tipped up a little so you can see it.
            if (spec.melee) x.push().translate(handX, handY, handZ).rotX(0.35f).translate(-handX, -handY, -handZ)
            x.push().translate(offX, offY, offZ); drawModel(gm); x.pop()
            if (spec.melee) x.pop()
            tip = offZ + gm.min[2]; barrelY = offY + gm.y(gd.barrelY)
            railY = offY + gm.y(gd.railY); railZ = offZ + gm.z(gd.railZ)
            underY = offY + gm.y(gd.foreY) - 0.015f; underZ = offZ + gm.z(gd.foreZ)
            magH = 0f
            // Right hand round the grip; the left on the fore-end, or cupping the right on a pistol.
            part(0.005f, handY + 0.005f, handZ + 0.005f, 0.075f, 0.085f, 0.09f, skin)
            part(0.045f, handY - 0.07f, handZ + 0.12f, 0.06f, 0.065f, 0.2f, sleeve, rx = 0.6f)
            if (spec.cls == WeaponClass.PISTOL) {
                part(-0.04f, handY - 0.005f, handZ - 0.015f, 0.06f, 0.07f, 0.08f, skin)
                part(-0.07f, handY - 0.075f, handZ + 0.075f, 0.055f, 0.06f, 0.2f, sleeve, rx = 0.6f, ry = -0.4f)
            } else if (spec.cls != WeaponClass.MELEE) {
                part(-0.01f, underY - 0.02f, underZ, 0.07f, 0.06f, 0.08f, skin)
                part(-0.065f, underY - 0.075f, underZ + 0.14f, 0.055f, 0.06f, 0.26f, sleeve, rx = 0.45f, ry = -0.55f)
            }
        } else when (spec.cls) {
            WeaponClass.PISTOL -> {
                tip = -0.145f; barrelY = 0.022f; railY = 0.045f; railZ = -0.06f; underY = -0.0f; underZ = -0.1f
                part(0f, 0.02f, -0.05f, 0.04f, 0.045f, 0.19f, dark)
                part(0f, -0.04f, 0.01f, 0.035f, 0.1f, 0.05f, mid, rx = 0.25f)
                if (extMag) part(0f, -0.1f, 0.025f, 0.033f, 0.05f, 0.045f, mid, rx = 0.25f)
                if (spec.attachments.none { it.slot == AttachSlot.OPTIC }) part(0f, 0.05f, -0.13f, 0.008f, 0.012f, 0.01f, 0xFFE8E0C0.toInt())
                part(0.01f, -0.08f, 0.04f, 0.075f, 0.08f, 0.09f, skin)
                part(-0.04f, -0.08f, 0.02f, 0.06f, 0.07f, 0.08f, skin)
                part(0.045f, -0.15f, 0.15f, 0.06f, 0.065f, 0.2f, sleeve, rx = 0.6f)
                part(-0.07f, -0.15f, 0.13f, 0.055f, 0.06f, 0.2f, sleeve, rx = 0.6f, ry = -0.4f)
            }
            WeaponClass.SHOTGUN -> {
                tip = -0.43f; barrelY = 0.01f; railY = 0.04f; railZ = -0.02f; underY = -0.05f; underZ = -0.36f
                val pump = clamp((p.cooldown / spec.interval), 0f, 1f).let { if (it > 0.4f) (1f - it) / 0.6f else it / 0.4f }
                part(0f, 0.01f, -0.18f, 0.05f, 0.055f, 0.5f, dark)
                part(0f, -0.025f, -0.2f, 0.035f, 0.03f, if (extMag) 0.5f else 0.42f, mid)
                part(0f, -0.03f, -0.28f + pump * 0.06f, 0.06f, 0.05f, 0.14f, wood)
                part(0f, -0.02f, 0.12f, 0.045f, 0.08f, 0.2f, wood, rx = -0.15f)
                part(0.02f, -0.05f, 0.04f, 0.07f, 0.08f, 0.09f, skin)
                part(-0.02f, -0.06f, -0.28f + pump * 0.06f, 0.07f, 0.06f, 0.08f, skin)
                part(0.05f, -0.12f, 0.16f, 0.06f, 0.065f, 0.22f, sleeve, rx = 0.6f)
                part(-0.075f, -0.11f, -0.14f, 0.055f, 0.06f, 0.26f, sleeve, rx = 0.45f, ry = -0.55f)
            }
            WeaponClass.LMG -> {
                tip = -0.47f; railY = 0.055f; railZ = -0.05f; underY = -0.06f; underZ = -0.3f
                part(0f, 0f, -0.1f, 0.07f, 0.09f, 0.38f, dark)
                part(0f, 0.015f, -0.38f, 0.03f, 0.03f, 0.18f, mid)
                part(0f, 0.065f, 0.0f, 0.02f, 0.03f, 0.12f, mid) // carry handle
                // Ammo box on the left, belt into the gun.
                val box = if (extMag) 0.13f else 0.1f
                part(-0.075f, -0.07f, -0.06f, 0.07f, box, 0.12f, olive)
                part(-0.04f, -0.01f, -0.06f, 0.03f, 0.02f, 0.06f, 0xFFB08A3E.toInt())
                part(0f, -0.01f, 0.16f, 0.045f, 0.075f, 0.18f, mid)
                part(0.015f, -0.07f, 0.03f, 0.07f, 0.08f, 0.09f, skin)
                part(-0.02f, -0.055f, -0.22f, 0.07f, 0.06f, 0.08f, skin)
                part(0.05f, -0.13f, 0.16f, 0.06f, 0.065f, 0.22f, sleeve, rx = 0.6f)
                part(-0.075f, -0.11f, -0.08f, 0.055f, 0.06f, 0.26f, sleeve, rx = 0.45f, ry = -0.55f)
                magH = 0f
            }
            WeaponClass.SNIPER -> {
                tip = -0.62f; barrelY = 0.012f; railY = 0.045f; railZ = -0.04f; underY = -0.045f; underZ = -0.3f
                magZ = -0.06f; magH = if (extMag) 0.09f else 0.06f
                part(0f, 0f, -0.06f, 0.05f, 0.07f, 0.36f, 0xFF2F3A2A.toInt())
                part(0f, 0.012f, -0.44f, 0.022f, 0.022f, 0.36f, dark)
                part(0f, -0.01f, 0.17f, 0.045f, 0.09f, 0.22f, 0xFF2F3A2A.toInt())
                // The bolt handle, pulled back after each shot.
                val bolt = clamp(p.cooldown / spec.interval, 0f, 1f).let { if (it > 0.3f) (1f - it) / 0.7f else it / 0.3f }
                part(0.045f, 0.015f, 0.02f + bolt * 0.05f, 0.04f, 0.015f, 0.015f, mid)
                part(0.015f, -0.06f, 0.05f, 0.07f, 0.08f, 0.09f, skin)
                part(-0.02f, -0.045f, -0.2f, 0.07f, 0.06f, 0.08f, skin)
                part(0.05f, -0.12f, 0.18f, 0.06f, 0.065f, 0.22f, sleeve, rx = 0.6f)
                part(-0.075f, -0.1f, -0.06f, 0.055f, 0.06f, 0.26f, sleeve, rx = 0.45f, ry = -0.55f)
            }
            WeaponClass.MELEE -> {
                // A combat knife held blade forward.
                part(0f, -0.02f, 0.0f, 0.028f, 0.035f, 0.1f, 0xFF1C1E21.toInt())
                part(0f, -0.02f, -0.055f, 0.06f, 0.012f, 0.015f, mid)
                part(0f, -0.01f, -0.15f, 0.007f, 0.035f, 0.18f, 0xFFB8BDC2.toInt())
                part(0f, 0.003f, -0.24f, 0.007f, 0.012f, 0.02f, 0xFFB8BDC2.toInt(), rx = 0.6f)
                part(0.005f, -0.04f, 0.01f, 0.07f, 0.075f, 0.09f, skin)
                part(0.04f, -0.11f, 0.13f, 0.06f, 0.065f, 0.2f, sleeve, rx = 0.6f)
            }
            else -> {
                if (spec.cls == WeaponClass.SMG) { tip = -0.33f }
                part(0f, 0f, -0.08f, 0.055f, 0.075f, 0.3f, dark)
                part(0f, 0.015f, tip + 0.07f, 0.025f, 0.025f, 0.14f, mid)
                if (spec.attachments.none { it.slot == AttachSlot.OPTIC }) {
                    part(0f, 0.05f, -0.06f, 0.02f, 0.03f, 0.08f, mid)
                    part(0f, 0.071f, -0.02f, 0.006f, 0.01f, 0.006f, 0xFFFF5A3A.toInt(), emissive = 1f)
                }
                part(0f, -0.01f, 0.13f, 0.035f, 0.06f, 0.16f, mid)
                part(0.015f, -0.06f, 0.03f, 0.07f, 0.08f, 0.09f, skin)
                part(-0.02f, -0.045f, -0.2f, 0.07f, 0.06f, 0.08f, skin)
                part(0.05f, -0.12f, 0.16f, 0.06f, 0.065f, 0.22f, sleeve, rx = 0.6f)
                part(-0.075f, -0.1f, -0.06f, 0.055f, 0.06f, 0.26f, sleeve, rx = 0.45f, ry = -0.55f)
            }
        }
        if (spec.cls != WeaponClass.PISTOL && spec.cls != WeaponClass.SHOTGUN && spec.cls != WeaponClass.MELEE && magH > 0f) {
            val h = if (extMag) magH * 1.5f else magH
            part(0f, magY - (h - magH) / 2f, magZ, 0.04f, h, 0.05f, mid, rx = -0.2f)
            if (spec.attachments.contains(Attachment.FAST_MAG)) part(0.045f, magY, magZ, 0.04f, magH, 0.05f, mid, rx = -0.2f)
        }
        drawAttachments(spec, tip, barrelY, railY, railZ, underY, underZ)
        // Muzzle flash.
        if (p.muzzleFlash > 0f && !spec.suppressed && !spec.melee) {
            gl.enable(GL.BLEND)
            gl.blendFunc(GL.SRC_ALPHA, GL.ONE)
            part(0f, 0.015f, tip - 0.07f, 0.09f, 0.09f, 0.1f, 0xFFFFE0A0.toInt(), emissive = 1f, alpha = 0.9f, rz = w.time * 50f)
            part(0f, 0.015f, tip - 0.08f, 0.04f, 0.04f, 0.16f, 0xFFFFFFFF.toInt(), emissive = 1f, alpha = 0.9f)
            gl.disable(GL.BLEND)
        }
    }

    /** The attachments on the weapon in your hands, placed for that kind of weapon. */
    private fun drawAttachments(spec: com.breachline.game.core.WeaponSpec, tip: Float, barrelY: Float, railY: Float, railZ: Float, underY: Float, underZ: Float) {
        val dark = 0xFF15171A.toInt()
        val mid = 0xFF34373C.toInt()
        // Parts the generated model already has aren't added again.
        val gd = GunModels.weapons[spec.id]?.takeIf { model(it.file) != null }
        for (a in spec.attachments) {
            if (gd != null && gd.opticY >= 0f && a.slot == AttachSlot.OPTIC) continue
            if (gd != null && gd.bipod && a == Attachment.BIPOD) continue
            val am = GunModels.attachments[a]?.let { model(it) }
            if (am != null) {
                // Generated model: the suppressor screws onto the muzzle, optics sit on the rail.
                if (a == Attachment.SUPPRESSOR) x.push().translate(-am.cx, barrelY - (am.min[1] + am.max[1]) / 2f, tip - am.max[2] + 0.005f)
                else x.push().translate(-am.cx, railY - am.min[1] - 0.004f, railZ - (am.min[2] + am.max[2]) / 2f)
                drawModel(am)
                x.pop()
                continue
            }
            drawAttachment(a, tip, barrelY, railY, railZ, underY, underZ, dark, mid)
        }
    }

    companion object {
        /** How much the gun in your hands is scaled when it's a generated (real-size) model. */
        const val MODEL_VM_SCALE = 0.62f
        /** The animated soldiers each side is drawn with (made with Higgsfield, see tools/MODELS.md). */
        val CHARACTERS = mapOf(
            Team.BLUE to listOf("models/soldier.bls", "models/operator.bls"),
            Team.RED to listOf("models/mercenary.bls", "models/guard.bls"),
        )
        val CITY_SKY = floatArrayOf(0.66f, 0.74f, 0.82f)
        val DESERT_SKY = floatArrayOf(0.70f, 0.76f, 0.84f)
        val DESERT_HAZE = floatArrayOf(0.80f, 0.75f, 0.66f)
        /** Height of a red dot's sight line above the rail. */
        const val RED_DOT_AXIS = 0.03f
    }

    private fun opticHeight(a: Attachment, fallback: Float): Float {
        val m = GunModels.attachments[a]?.let { model(it) } ?: return fallback
        return (m.max[1] - m.min[1]) * (GunModels.opticAxis[a] ?: 0.5f)
    }

    private fun drawAttachment(a: Attachment, tip: Float, barrelY: Float, railY: Float, railZ: Float, underY: Float, underZ: Float, dark: Int, mid: Int) {
        when (a) {
            Attachment.SUPPRESSOR -> part(0f, barrelY, tip - 0.08f, 0.04f, 0.04f, 0.16f, dark)
            Attachment.COMPENSATOR -> part(0f, barrelY, tip - 0.035f, 0.036f, 0.036f, 0.07f, mid)
            Attachment.CHOKE -> part(0f, barrelY, tip - 0.02f, 0.06f, 0.06f, 0.04f, mid)
            Attachment.RED_DOT -> {
                // An open reflex sight: a base, a hood round the window, and the glowing dot.
                val h = RED_DOT_AXIS
                part(0f, railY + 0.005f, railZ, 0.032f, 0.01f, 0.055f, dark)
                part(0.016f, railY + h / 2f + 0.005f, railZ - 0.012f, 0.004f, h + 0.012f, 0.02f, dark)
                part(-0.016f, railY + h / 2f + 0.005f, railZ - 0.012f, 0.004f, h + 0.012f, 0.02f, dark)
                part(0f, railY + h + 0.012f, railZ - 0.012f, 0.036f, 0.004f, 0.02f, dark)
                part(0f, railY + h, railZ - 0.03f, 0.0025f, 0.0025f, 0.002f, 0xFFFF2A1A.toInt(), emissive = 1f)
            }
            Attachment.SCOPE_2X -> {
                part(0f, railY + 0.03f, railZ, 0.038f, 0.038f, 0.16f, dark)
                part(0f, railY + 0.03f, railZ - 0.081f, 0.03f, 0.03f, 0.004f, 0xFF4A6A8A.toInt(), emissive = 0.4f)
            }
            Attachment.SCOPE_8X -> {
                part(0f, railY + 0.04f, railZ, 0.042f, 0.042f, 0.26f, dark)
                part(0f, railY + 0.04f, railZ - 0.14f, 0.055f, 0.055f, 0.05f, dark)
                part(0f, railY + 0.008f, railZ + 0.06f, 0.02f, 0.03f, 0.02f, mid)
                part(0f, railY + 0.008f, railZ - 0.06f, 0.02f, 0.03f, 0.02f, mid)
            }
            Attachment.VERTICAL_GRIP -> part(0f, underY - 0.05f, underZ, 0.03f, 0.08f, 0.035f, mid)
            Attachment.LASER -> {
                part(0.03f, underY, underZ, 0.025f, 0.025f, 0.06f, dark)
                part(0.03f, underY, underZ - 0.031f, 0.006f, 0.006f, 0.004f, 0xFFFF2A1A.toInt(), emissive = 1f)
            }
            Attachment.BIPOD -> {
                part(0.015f, underY - 0.005f, underZ - 0.05f, 0.008f, 0.008f, 0.16f, mid)
                part(-0.015f, underY - 0.005f, underZ - 0.05f, 0.008f, 0.008f, 0.16f, mid)
            }
            else -> {}
        }
    }

    /** One box of the first-person weapon, relative to the current hand transform. */
    private fun part(
        px: Float, py: Float, pz: Float, sx: Float, sy: Float, sz: Float, color: Int,
        rx: Float = 0f, ry: Float = 0f, rz: Float = 0f, emissive: Float = 0f, alpha: Float = 1f,
    ) {
        x.push().translate(px, py, pz)
        if (ry != 0f) x.rotY(ry)
        if (rx != 0f) x.rotX(rx)
        if (rz != 0f) x.rotZ(rz)
        x.scale(sx, sy, sz)
        cube(color, emissive = emissive, alpha = alpha)
        x.pop()
    }

    // ---------------------------------------------------------------- effects

    private fun fxVertex(px: Float, py: Float, pz: Float, r: Float, g: Float, b: Float, a: Float, uu: Float, vv: Float) {
        if (fxFloats + 9 > fxData.size) return
        val d = fxData
        var i = fxFloats
        d[i++] = px; d[i++] = py; d[i++] = pz; d[i++] = r; d[i++] = g; d[i++] = b; d[i++] = a; d[i++] = uu; d[i++] = vv
        fxFloats = i
    }

    private fun quad(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float,
        color: Int, alpha: Float, round: Boolean,
    ) {
        val r = ((color shr 16) and 255) / 255f
        val g = ((color shr 8) and 255) / 255f
        val b = (color and 255) / 255f
        val k = if (round) 1f else 0f
        fxVertex(ax, ay, az, r, g, b, alpha, -k, -k); fxVertex(bx, by, bz, r, g, b, alpha, k, -k); fxVertex(cx, cy, cz, r, g, b, alpha, k, k)
        fxVertex(ax, ay, az, r, g, b, alpha, -k, -k); fxVertex(cx, cy, cz, r, g, b, alpha, k, k); fxVertex(dx, dy, dz, r, g, b, alpha, -k, k)
    }

    /** A camera-facing sprite. */
    private fun sprite(px: Float, py: Float, pz: Float, size: Float, color: Int, alpha: Float) {
        val rx = camRightX * size
        val rz = camRightZ * size
        quad(px - rx, py - size, pz - rz, px + rx, py - size, pz + rz, px + rx, py + size, pz + rz, px - rx, py + size, pz - rz, color, alpha, true)
    }

    /** A flat round mark on the floor. */
    private fun floorMark(px: Float, pz: Float, size: Float, y: Float, color: Int, alpha: Float, round: Boolean = true) {
        quad(px - size, y, pz - size, px - size, y, pz + size, px + size, y, pz + size, px + size, y, pz - size, color, alpha, round)
    }

    /** A thin glowing streak from a to b, turned to face the camera. */
    private fun streak(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, width: Float, color: Int, alpha: Float, cam: Camera) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val tx = (ax + bx) / 2f - cam.x; val ty = (ay + by) / 2f - cam.y; val tz = (az + bz) / 2f - cam.z
        var sx = dy * tz - dz * ty; var sy = dz * tx - dx * tz; var sz = dx * ty - dy * tx
        val l = sqrt(sx * sx + sy * sy + sz * sz)
        if (l < 1e-5f) return
        sx = sx / l * width; sy = sy / l * width; sz = sz / l * width
        val r = ((color shr 16) and 255) / 255f
        val g = ((color shr 8) and 255) / 255f
        val b = (color and 255) / 255f
        fxVertex(ax - sx, ay - sy, az - sz, r, g, b, alpha, 0f, -1f); fxVertex(bx - sx, by - sy, bz - sz, r, g, b, alpha, 0f, -1f)
        fxVertex(bx + sx, by + sy, bz + sz, r, g, b, alpha, 0f, 1f)
        fxVertex(ax - sx, ay - sy, az - sz, r, g, b, alpha, 0f, -1f); fxVertex(bx + sx, by + sy, bz + sz, r, g, b, alpha, 0f, 1f)
        fxVertex(ax + sx, ay + sy, az + sz, r, g, b, alpha, 0f, 1f)
    }

    private fun flushFx() {
        if (fxFloats == 0) return
        if (fxBuffer.capacity() < fxFloats) fxBuffer = floatBuffer(fxData.size)
        fxBuffer.clear()
        fxBuffer.put(fxData, 0, fxFloats).position(0)
        fxBuffer.limit(fxFloats)
        bindVao(fxVao)
        gl.bindBuffer(GL.ARRAY_BUFFER, fxVbo)
        gl.bufferData(GL.ARRAY_BUFFER, fxBuffer, GL.DYNAMIC_DRAW)
        gl.drawArrays(GL.TRIANGLES, 0, fxFloats / 9)
        fxFloats = 0
    }

    private fun drawEffects(w: World, cam: Camera) {
        gl.useProgram(fx)
        gl.uniformMatrix4fv(uf["uViewProj"]!!, viewProj)
        gl.disable(GL.CULL_FACE)
        gl.blendFunc(GL.SRC_ALPHA, GL.ONE_MINUS_SRC_ALPHA)

        // Normal blending: floor marks, blood, smoke, dust.
        for (d in w.decals) {
            if (!near(cam, d.x, d.y, 20f)) continue
            when (d.kind) {
                DecalKind.BLOOD -> {
                    val grow = min(1f, 0.3f + d.age * 1.5f)
                    floorMark(d.x, d.y, d.size * 0.55f * grow, 0.012f, 0xFF5A0F0F.toInt(), 0.85f)
                }
                DecalKind.SCORCH -> floorMark(d.x, d.y, d.size, 0.011f, 0xFF0A0A0A.toInt(), 0.7f)
                else -> {}
            }
        }
        if (w.intelTaken) {
            val pulse = 0.25f + 0.2f * sin(w.time * 3f)
            for (i in extractTiles) floorMark(i % map.w + 0.5f, i / map.w + 0.5f, 0.5f, 0.015f, 0xFFFFD050.toInt(), pulse, round = false)
        }
        for (pt in w.particles) {
            if (!near(cam, pt.x, pt.y, 25f)) continue
            val k = pt.life / pt.maxLife
            when (pt.kind) {
                PKind.BLOOD -> sprite(pt.x, pt.z, pt.y, pt.size * 0.9f, 0xFF7A1010.toInt(), min(1f, k * 2f))
                PKind.DUST -> sprite(pt.x, pt.z + (1f - k) * 0.2f, pt.y, pt.size * (1.6f - k), 0xFFB8B2A6.toInt(), 0.45f * k)
                PKind.SMOKE -> sprite(pt.x, 0.7f + (1f - k) * 1.3f, pt.y, pt.size * 1.2f, 0xFFC8C8C8.toInt(), 0.4f * k)
                PKind.CASING -> sprite(pt.x, pt.z, pt.y, 0.025f, 0xFFD8AE52.toInt(), 1f)
                else -> {}
            }
        }
        flushFx()

        // Additive: tracers, sparks, fire, flashes.
        gl.blendFunc(GL.SRC_ALPHA, GL.ONE)
        val p = w.player
        for (t in w.tracers) {
            val k = t.life / t.maxLife
            val fromPlayer = abs(t.x1 - (p.x + cos(p.facing) * 0.55f)) < 0.01f && abs(t.y1 - (p.y + sin(p.facing) * 0.55f)) < 0.01f
            // Your own tracers start low and to the right, from the gun, not from your eyes.
            val sy = if (fromPlayer) t.z1 - 0.1f else t.z1
            val sx = if (fromPlayer) t.x1 + camRightX * 0.12f else t.x1
            val sz = if (fromPlayer) t.y1 + camRightZ * 0.12f else t.y1
            var hx = lerp(t.x2, sx, k * 0.85f)
            var hz = lerp(t.y2, sz, k * 0.85f)
            // Don't draw the part of a tracer that passes right by your face.
            val len = dist(hx, hz, t.x2, t.y2)
            val dc = dist(hx, hz, cam.x, cam.z)
            if (dc < 1.2f && len > 0.01f) {
                val push = min(len, 1.2f - dc)
                hx += (t.x2 - hx) / len * push
                hz += (t.y2 - hz) / len * push
            }
            val total = dist(sx, sz, t.x2, t.y2).coerceAtLeast(0.01f)
            val hy = lerp(sy, t.z2, (dist(sx, sz, hx, hz) / total).coerceIn(0f, 1f))
            streak(hx, hy, hz, t.x2, t.z2, t.y2, 0.012f, 0xFFFFE6A0.toInt(), 0.9f * k, cam)
            streak(sx, sy, sz, hx, hy, hz, 0.006f, 0xFFFFE6A0.toInt(), 0.25f * k, cam)
        }
        for (pt in w.particles) {
            if (!near(cam, pt.x, pt.y, 25f)) continue
            val k = pt.life / pt.maxLife
            when (pt.kind) {
                PKind.SPARK -> streak(pt.x, pt.z, pt.y, pt.x - pt.vx * 0.03f, pt.z - pt.vz * 0.03f, pt.y - pt.vy * 0.03f, 0.012f, 0xFFFFD27A.toInt(), k, cam)
                PKind.FIRE -> {
                    sprite(pt.x, 0.9f, pt.y, pt.size * (1.1f - k * 0.5f), 0xFFFF8A2C.toInt(), k)
                    sprite(pt.x, 0.9f, pt.y, pt.size * 0.55f * (1.1f - k * 0.5f), 0xFFFFE6A0.toInt(), k)
                }
                PKind.FLASH -> sprite(pt.x, 1f, pt.y, pt.size * (1.2f - k * 0.6f), -1, k)
                else -> {}
            }
        }
        for (a in w.actors) {
            if (a === p || a.muzzleFlash <= 0f || !a.alive) continue
            val hip = if (a.crouching) 0.58f else 0.9f
            val len = if (a.weapon.spec.cls == WeaponClass.SHOTGUN) 0.75f else 0.8f
            val fx0 = cos(a.facing)
            val fz0 = sin(a.facing)
            val mx = a.x + fx0 * (0.25f + len) - fz0 * 0.07f
            val mz = a.y + fz0 * (0.25f + len) + fx0 * 0.07f
            sprite(mx, hip + 0.38f, mz, 0.16f, 0xFFFFD890.toInt(), 1f)
        }
        flushFx()
        gl.blendFunc(GL.SRC_ALPHA, GL.ONE_MINUS_SRC_ALPHA)
        gl.enable(GL.CULL_FACE)
        gl.useProgram(lit)
    }

    // ---------------------------------------------------------------- HUD markers

    private val proj2 = FloatArray(2)

    private fun collectMarkers(w: World) {
        markers.clear()
        val p = w.player
        for (a in w.actors) {
            if (a === p || !a.alive) continue
            val friendly = a.team == p.team
            if (!friendly && a.seen < 0.5f) continue
            if (project(a.x, if (a.crouching) 1.55f else 2.05f, a.y, proj2)) {
                markers.add(ScreenMarker(proj2[0], proj2[1], a, dist(p.x, p.y, a.x, a.y)))
            }
        }
    }
}
