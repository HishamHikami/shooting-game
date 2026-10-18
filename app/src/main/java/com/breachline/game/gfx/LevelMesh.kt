package com.breachline.game.gfx

import com.breachline.game.core.Block
import com.breachline.game.core.GameMap
import com.breachline.game.core.Theme
import com.breachline.game.core.Tile
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns the tile map into 3D: floors, ceilings, walls, windows, furniture and the van,
 * with lighting baked into the vertices (room lamps blocked by walls, sun with shadows outside,
 * darker corners).
 */
class LevelMesh(private val map: GameMap) {
    val opaque: FloatArray
    val glass: FloatArray
    /** Light at about chest height for every tile, used to light the soldiers standing there. */
    val lightGrid: FloatArray

    private val lamps = ArrayList<FloatArray>() // x, y, z, range
    private val sunDir = norm(-0.45f, 0.78f, -0.35f) // direction *towards* the sun
    /** Outside walls: brick in the city, sand-coloured render in the desert. */
    private val exterior = if (map.theme == Theme.DESERT) Tex.STUCCO else Tex.BRICK

    init {
        placeLamps()
        val b = MeshBuilder()
        b.light = ::bake
        build(b)
        opaque = b.toArray()
        val g = MeshBuilder(4096)
        buildGlass(g)
        glass = g.toArray()
        lightGrid = FloatArray(map.w * map.h * 3)
        for (y in 0 until map.h) for (x in 0 until map.w) {
            val l = bake(x + 0.5f, 1.2f, y + 0.5f, 0f, 1f, 0f, actor = true)
            val i = (y * map.w + x) * 3
            lightGrid[i] = l.first; lightGrid[i + 1] = l.second; lightGrid[i + 2] = l.third
        }
    }

    fun lightAt(x: Float, z: Float, out: FloatArray) {
        val tx = floor(x).toInt().coerceIn(0, map.w - 1)
        val ty = floor(z).toInt().coerceIn(0, map.h - 1)
        val i = (ty * map.w + tx) * 3
        out[0] = lightGrid[i]; out[1] = lightGrid[i + 1]; out[2] = lightGrid[i + 2]
    }

    // ---------------------------------------------------------------- classification

    private fun outdoor(t: Tile) = t.isOutdoorFloor
    private fun isOutdoor(x: Int, y: Int): Boolean {
        if (!map.inBounds(x, y)) return false
        val t = map.tile(x, y)
        return outdoor(t) || ((t == Tile.CRATE || t == Tile.HEDGE || t == Tile.VAN) && outdoor(map.underlay[y * map.w + x]))
    }
    private fun solidWall(t: Tile) = t == Tile.WALL
    private fun floorTex(t: Tile) = when (t) {
        Tile.WOOD -> Tex.WOOD
        Tile.CARPET -> Tex.CARPET
        Tile.MARBLE -> Tex.MARBLE
        Tile.GRASS -> Tex.GRASS
        Tile.PATH -> Tex.PATH
        Tile.ASPHALT -> Tex.ASPHALT
        Tile.SAND -> Tex.SAND
        Tile.DIRT -> Tex.DIRT
        Tile.EXTRACT -> Tex.EXTRACT
        else -> Tex.CONCRETE
    }

    /** Height of whatever stands on a tile (for sun shadows). */
    private fun heightAt(x: Int, y: Int): Float {
        if (!map.inBounds(x, y)) return 0f
        return when (map.tile(x, y)) {
            Tile.WALL, Tile.PILLAR, Tile.WINDOW -> H
            Tile.VAN -> 2.1f
            Tile.HEDGE -> 1.15f
            Tile.CRATE -> 0.95f
            else -> if (isOutdoor(x, y)) 0f else H + 0.01f // indoors: the roof
        }
    }

    // ---------------------------------------------------------------- lighting

    private fun placeLamps() {
        // One lamp per room-ish area: flood fill indoor tiles split by walls and doors, then a lamp every ~4 m.
        val room = IntArray(map.w * map.h) { -1 }
        var id = 0
        for (y in 0 until map.h) for (x in 0 until map.w) {
            if (room[y * map.w + x] >= 0 || !indoorFloor(x, y)) continue
            val cells = ArrayList<Int>()
            val stack = ArrayDeque<Int>()
            stack.add(y * map.w + x)
            room[y * map.w + x] = id
            while (stack.isNotEmpty()) {
                val c = stack.removeLast()
                cells.add(c)
                val cx = c % map.w
                val cy = c / map.w
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx
                    val ny = cy + dy
                    if (!indoorFloor(nx, ny) || room[ny * map.w + nx] >= 0) continue
                    room[ny * map.w + nx] = id
                    stack.add(ny * map.w + nx)
                }
            }
            val minX = cells.minOf { it % map.w }; val maxX = cells.maxOf { it % map.w }
            val minY = cells.minOf { it / map.w }; val maxY = cells.maxOf { it / map.w }
            val nx = max(1, ((maxX - minX + 1) / 4.5f).toInt() + 1)
            val ny = max(1, ((maxY - minY + 1) / 4.5f).toInt() + 1)
            for (j in 0 until ny) for (i in 0 until nx) {
                val lx = minX + (maxX - minX + 1) * (i + 0.5f) / nx
                val ly = minY + (maxY - minY + 1) * (j + 0.5f) / ny
                val c = (floor(ly).toInt() * map.w + floor(lx).toInt())
                if (c in cells) lamps.add(floatArrayOf(lx, H - 0.15f, ly, 7.5f))
            }
            id++
        }
    }

    private fun indoorFloor(x: Int, y: Int): Boolean {
        if (!map.inBounds(x, y)) return false
        val t = map.tile(x, y)
        if (t == Tile.WALL || t == Tile.PILLAR || t == Tile.WINDOW || t == Tile.DOOR) return false
        return !isOutdoor(x, y)
    }

    private fun bake(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Triple<Float, Float, Float> =
        bake(x, y, z, nx, ny, nz, actor = false)

    private fun bake(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, actor: Boolean): Triple<Float, Float, Float> {
        // Nudge off the surface so the point isn't inside its own wall.
        val px = x + nx * 0.05f
        val py = y + ny * 0.05f
        val pz = z + nz * 0.05f
        val tx = floor(px).toInt()
        val tz = floor(pz).toInt()
        val outside = isOutdoor(tx, tz) || (!map.inBounds(tx, tz))
        var r: Float
        var g: Float
        var b: Float
        if (outside) {
            r = 0.46f; g = 0.5f; b = 0.58f // sky light
            val lam = if (actor) 0.7f else max(0f, nx * sunDir[0] + ny * sunDir[1] + nz * sunDir[2])
            if (lam > 0f && !sunBlocked(px, py, pz)) {
                r += 0.95f * lam; g += 0.88f * lam; b += 0.74f * lam
            }
        } else {
            r = 0.16f; g = 0.16f; b = 0.18f
            for (l in lamps) {
                val dx = l[0] - px
                val dy = l[1] - py
                val dz = l[2] - pz
                val d = sqrt(dx * dx + dy * dy + dz * dz)
                if (d > l[3]) continue
                if (!map.lineClear(px, pz, l[0], l[2], Block.SIGHT) && !nearlySame(px, pz, l[0], l[2])) continue
                val att = (1f - d / l[3]).let { it * it }
                val lam = if (actor) 0.8f else max(0f, (nx * dx + ny * dy + nz * dz) / d) * 0.85f + 0.15f
                r += 1.05f * att * lam; g += 0.95f * att * lam; b += 0.8f * att * lam
            }
            // A little daylight spills in near windows and open doors.
            r += windowSpill(px, pz) * 0.25f; g += windowSpill(px, pz) * 0.27f; b += windowSpill(px, pz) * 0.3f
        }
        val ao = if (actor) 1f else occlusion(x, y, z, nx, ny, nz)
        return Triple(min(1.6f, r * ao), min(1.6f, g * ao), min(1.6f, b * ao))
    }

    private fun nearlySame(ax: Float, az: Float, bx: Float, bz: Float) = abs(ax - bx) < 0.05f && abs(az - bz) < 0.05f

    private fun windowSpill(x: Float, z: Float): Float {
        var s = 0f
        val tx = floor(x).toInt()
        val tz = floor(z).toInt()
        for (dy in -3..3) for (dx in -3..3) {
            val t = map.tile(tx + dx, tz + dy)
            if (t == Tile.WINDOW) {
                val d = sqrt(((tx + dx + 0.5f) - x).let { it * it } + ((tz + dy + 0.5f) - z).let { it * it })
                s += max(0f, 1f - d / 3.5f)
            }
        }
        return min(1f, s)
    }

    private fun sunBlocked(x: Float, y: Float, z: Float): Boolean {
        var t = 0.15f
        while (t < 9f) {
            val qx = x + sunDir[0] * t
            val qy = y + sunDir[1] * t
            val qz = z + sunDir[2] * t
            if (qy > H + 0.1f) return false
            if (heightAt(floor(qx).toInt(), floor(qz).toInt()) > qy) return true
            t += 0.2f
        }
        return false
    }

    /** Darkens corners and the bottoms of walls a little. */
    private fun occlusion(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Float {
        var blocked = 0
        var total = 0
        for ((ox, oz) in listOf(0.35f to 0f, -0.35f to 0f, 0f to 0.35f, 0f to -0.35f)) {
            val sx = x + nx * 0.2f + ox
            val sz = z + nz * 0.2f + oz
            total++
            if (heightAt(floor(sx).toInt(), floor(sz).toInt()) > y + 0.05f && map.tile(floor(sx).toInt(), floor(sz).toInt()).let {
                    it == Tile.WALL || it == Tile.PILLAR || it == Tile.WINDOW || it == Tile.CRATE || it == Tile.HEDGE || it == Tile.VAN
                }) blocked++
        }
        var ao = 1f - 0.16f * blocked
        if (ny == 0f) ao *= 0.78f + 0.22f * min(1f, y / 1.2f) // walls darker near the floor
        if (ny < 0f) ao *= 0.92f
        return ao.coerceIn(0.35f, 1f)
    }

    // ---------------------------------------------------------------- geometry

    private fun build(b: MeshBuilder) {
        for (y in 0 until map.h) for (x in 0 until map.w) {
            val t = map.tile(x, y)
            val fx = x.toFloat()
            val fz = y.toFloat()
            val under = if (t.isFloor) t else map.underlay[y * map.w + x]
            if (t != Tile.WALL) {
                b.face(fx, 0f, fz, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, tint(x, y, 0.06f), floorTex(under), su = 2, sv = 2)
                if (!isOutdoor(x, y) || t == Tile.WINDOW) {
                    b.face(fx, H, fz, 1f, 0f, 0f, 0f, 0f, 1f, 0f, -1f, 0f, -1, Tex.CEILING, su = 2, sv = 2)
                }
            }
            when (t) {
                Tile.WALL -> wallFaces(b, x, y)
                Tile.PILLAR -> pillar(b, fx + 0.5f, fz + 0.5f)
                Tile.WINDOW -> window(b, x, y)
                Tile.DOOR -> b.box(fx, DOOR_H, fz, fx + 1f, H, fz + 1f, -1, wallTex(x, y), bottom = true)
                Tile.CRATE -> cover(b, x, y, under)
                Tile.HEDGE -> b.box(fx + 0.03f, 0f, fz + 0.03f, fx + 0.97f, 1.15f, fz + 0.97f, tint(x, y, 0.15f), Tex.HEDGE)
                else -> {}
            }
        }
        van(b)
    }

    private fun tint(x: Int, y: Int, amount: Float): Int {
        val h = ((x * 73856093) xor (y * 19349663)) and 1023
        val k = 1f - amount / 2f + amount * (h / 1023f)
        val c = (255 * k).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }

    private fun wallTex(x: Int, y: Int): Tex {
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) if (isOutdoor(x + dx, y + dy)) return exterior
        return Tex.PLASTER
    }

    private fun wallFaces(b: MeshBuilder, x: Int, y: Int) {
        val fx = x.toFloat()
        val fz = y.toFloat()
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = x + dx
            val ny = y + dy
            if (!map.inBounds(nx, ny)) continue
            val n = map.tile(nx, ny)
            if (solidWall(n) || n == Tile.WINDOW) continue
            val tex = if (isOutdoor(nx, ny)) exterior else Tex.PLASTER
            val col = tint(x, y, 0.05f)
            when {
                dx == 1 -> b.face(fx + 1f, 0f, fz, 0f, 0f, 1f, 0f, H, 0f, 1f, 0f, 0f, col, tex, sv = 3)
                dx == -1 -> b.face(fx, 0f, fz, 0f, 0f, 1f, 0f, H, 0f, -1f, 0f, 0f, col, tex, sv = 3)
                dy == 1 -> b.face(fx, 0f, fz + 1f, 1f, 0f, 0f, 0f, H, 0f, 0f, 0f, 1f, col, tex, sv = 3)
                else -> b.face(fx, 0f, fz, 1f, 0f, 0f, 0f, H, 0f, 0f, 0f, -1f, col, tex, sv = 3)
            }
            // A dark skirting board along interior walls.
            if (tex == Tex.PLASTER) {
                val k = 0.03f
                when {
                    dx == 1 -> b.box(fx + 1f, 0f, fz, fx + 1f + k, 0.1f, fz + 1f, 0xFF4A4038.toInt(), Tex.WHITE)
                    dx == -1 -> b.box(fx - k, 0f, fz, fx, 0.1f, fz + 1f, 0xFF4A4038.toInt(), Tex.WHITE)
                    dy == 1 -> b.box(fx, 0f, fz + 1f, fx + 1f, 0.1f, fz + 1f + k, 0xFF4A4038.toInt(), Tex.WHITE)
                    else -> b.box(fx, 0f, fz - k, fx + 1f, 0.1f, fz, 0xFF4A4038.toInt(), Tex.WHITE)
                }
            }
        }
    }

    private fun pillar(b: MeshBuilder, cx: Float, cz: Float) {
        val r = 0.36f
        val sides = 8
        for (i in 0 until sides) {
            val a0 = i * 2f * Math.PI.toFloat() / sides
            val a1 = (i + 1) * 2f * Math.PI.toFloat() / sides
            val x0 = cx + cos(a0) * r; val z0 = cz + sin(a0) * r
            val x1 = cx + cos(a1) * r; val z1 = cz + sin(a1) * r
            val am = (a0 + a1) / 2f
            b.face(x0, 0f, z0, x1 - x0, 0f, z1 - z0, 0f, H, 0f, cos(am), 0f, sin(am), 0xFFE2DCCE.toInt(), Tex.MARBLE, sv = 3)
        }
    }

    private fun windowHorizontal(x: Int, y: Int): Boolean {
        val l = map.tile(x - 1, y)
        val r = map.tile(x + 1, y)
        return l == Tile.WALL || l == Tile.WINDOW || r == Tile.WALL || r == Tile.WINDOW
    }

    private fun window(b: MeshBuilder, x: Int, y: Int) {
        val fx = x.toFloat()
        val fz = y.toFloat()
        val tex = wallTex(x, y)
        val frame = 0xFFD8D4CC.toInt()
        if (windowHorizontal(x, y)) {
            b.box(fx, 0f, fz, fx + 1f, SILL, fz + 1f, -1, tex)
            b.box(fx, DOOR_H, fz, fx + 1f, H, fz + 1f, -1, tex, bottom = true)
            b.box(fx, SILL, fz + 0.42f, fx + 1f, SILL + 0.05f, fz + 0.58f, frame, Tex.WHITE)
            b.box(fx + 0.47f, SILL, fz + 0.46f, fx + 0.53f, DOOR_H, fz + 0.54f, frame, Tex.WHITE)
        } else {
            b.box(fx, 0f, fz, fx + 1f, SILL, fz + 1f, -1, tex)
            b.box(fx, DOOR_H, fz, fx + 1f, H, fz + 1f, -1, tex, bottom = true)
            b.box(fx + 0.42f, SILL, fz, fx + 0.58f, SILL + 0.05f, fz + 1f, frame, Tex.WHITE)
            b.box(fx + 0.46f, SILL, fz + 0.47f, fx + 0.54f, DOOR_H, fz + 0.53f, frame, Tex.WHITE)
        }
    }

    private fun buildGlass(g: MeshBuilder) {
        g.light = { _, _, _, _, _, _ -> Triple(1f, 1f, 1f) }
        for (y in 0 until map.h) for (x in 0 until map.w) {
            if (map.tile(x, y) != Tile.WINDOW) continue
            val fx = x.toFloat()
            val fz = y.toFloat()
            val h = DOOR_H - SILL
            if (windowHorizontal(x, y)) {
                g.face(fx, SILL, fz + 0.5f, 1f, 0f, 0f, 0f, h, 0f, 0f, 0f, 1f, -1, Tex.GLASS, unitUv = true)
                g.face(fx, SILL, fz + 0.5f, 1f, 0f, 0f, 0f, h, 0f, 0f, 0f, -1f, -1, Tex.GLASS, unitUv = true)
            } else {
                g.face(fx + 0.5f, SILL, fz, 0f, 0f, 1f, 0f, h, 0f, 1f, 0f, 0f, -1, Tex.GLASS, unitUv = true)
                g.face(fx + 0.5f, SILL, fz, 0f, 0f, 1f, 0f, h, 0f, -1f, 0f, 0f, -1, Tex.GLASS, unitUv = true)
            }
        }
    }

    private fun cover(b: MeshBuilder, x: Int, y: Int, under: Tile) {
        val fx = x.toFloat()
        val fz = y.toFloat()
        val same = { dx: Int, dy: Int -> map.tile(x + dx, y + dy) == Tile.CRATE }
        val i = 0.06f
        val x0 = fx + if (same(-1, 0)) 0f else i
        val x1 = fx + 1f - if (same(1, 0)) 0f else i
        val z0 = fz + if (same(0, -1)) 0f else i
        val z1 = fz + 1f - if (same(0, 1)) 0f else i
        when (under) {
            Tile.WOOD, Tile.CARPET -> { // office desk with a monitor
                b.box(x0, 0.72f, z0, x1, 0.78f, z1, -1, Tex.DESK, bottom = true)
                b.box(x0 + 0.04f, 0f, z0 + 0.04f, x1 - 0.04f, 0.72f, z1 - 0.04f, 0xFF8A7A6A.toInt(), Tex.DESK)
                val h = (x * 7 + y * 13) % 3
                if (h != 0) {
                    b.box(fx + 0.35f, 0.78f, fz + 0.45f, fx + 0.65f, 0.8f, fz + 0.55f, 0xFF2A2C30.toInt(), Tex.WHITE)
                    b.box(fx + 0.48f, 0.8f, fz + 0.48f, fx + 0.52f, 0.95f, fz + 0.52f, 0xFF2A2C30.toInt(), Tex.WHITE)
                    b.box(fx + 0.25f, 0.95f, fz + 0.47f, fx + 0.75f, 1.25f, fz + 0.53f, 0xFF1A1C20.toInt(), Tex.WHITE)
                }
                if (h == 2) b.box(fx + 0.15f, 0.78f, fz + 0.15f, fx + 0.4f, 0.8f, fz + 0.35f, 0xFFE8E4DA.toInt(), Tex.WHITE)
            }
            Tile.MARBLE -> { // reception counter
                b.box(x0, 0f, z0, x1, 1.0f, z1, 0xFF6A5E52.toInt(), Tex.DESK)
                b.box(x0 - 0.04f, 1.0f, z0 - 0.04f, x1 + 0.04f, 1.08f, z1 + 0.04f, 0xFFE0DAD0.toInt(), Tex.MARBLE)
            }
            else -> { // wooden crates, sometimes stacked
                b.box(x0, 0f, z0, x1, 0.95f, z1, tint(x, y, 0.2f), Tex.CRATE, unitUv = true)
                if ((x + y) % 3 == 0) b.box(fx + 0.2f, 0.95f, fz + 0.2f, fx + 0.8f, 1.55f, fz + 0.8f, tint(y, x, 0.2f), Tex.CRATE, unitUv = true)
            }
        }
    }

    /** Every separate block of van tiles is one vehicle, facing along its long side. */
    private fun van(b: MeshBuilder) {
        val seen = BooleanArray(map.w * map.h)
        for (y in 0 until map.h) for (x in 0 until map.w) {
            if (map.tile(x, y) != Tile.VAN || seen[y * map.w + x]) continue
            var minX = x; var minY = y; var maxX = x; var maxY = y
            val stack = ArrayList<Int>()
            stack.add(y * map.w + x); seen[y * map.w + x] = true
            while (stack.isNotEmpty()) {
                val c = stack.removeAt(stack.size - 1)
                val cx = c % map.w; val cy = c / map.w
                minX = min(minX, cx); minY = min(minY, cy); maxX = max(maxX, cx); maxY = max(maxY, cy)
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = cx + dx; val ny = cy + dy
                    if (map.inBounds(nx, ny) && map.tile(nx, ny) == Tile.VAN && !seen[ny * map.w + nx]) {
                        seen[ny * map.w + nx] = true; stack.add(ny * map.w + nx)
                    }
                }
            }
            if (maxX - minX >= maxY - minY) vehicleAlongX(b, minX + 0.05f, maxX + 0.95f, minY + 0.15f, maxY + 0.85f)
            else vehicleAlongZ(b, minX + 0.15f, maxX + 0.85f, minY + 0.05f, maxY + 0.95f)
        }
    }

    /** A van with its cab at the +x end. */
    private fun vehicleAlongX(b: MeshBuilder, x0: Float, x1: Float, z0: Float, z1: Float) {
        val body = 0xFF3E4A3A.toInt()
        b.box(x0, 0.35f, z0, x1, 2.0f, z1, body, Tex.METAL, bottom = true)
        b.box(x1 - 0.9f, 1.2f, z0 - 0.01f, x1 - 0.15f, 1.75f, z1 + 0.01f, 0xFF1A2430.toInt(), Tex.WHITE) // cab windows
        b.box(x1 - 0.01f, 1.15f, z0 + 0.1f, x1 + 0.01f, 1.8f, z1 - 0.1f, 0xFF1A2430.toInt(), Tex.WHITE)   // windscreen
        b.box(x0 + 0.3f, 1.3f, z0 - 0.01f, x1 - 1.1f, 1.6f, z1 + 0.01f, 0xFF26302A.toInt(), Tex.WHITE)   // side stripe
        for (wx in floatArrayOf(x0 + 0.5f, x1 - 0.9f)) for (wz in floatArrayOf(z0 - 0.02f, z1 - 0.2f)) {
            b.box(wx, 0f, wz, wx + 0.6f, 0.6f, wz + 0.22f, 0xFF161616.toInt(), Tex.WHITE)
        }
    }

    /** The same van turned to face north (cab at the -z end); sand-coloured in the desert. */
    private fun vehicleAlongZ(b: MeshBuilder, x0: Float, x1: Float, z0: Float, z1: Float) {
        val body = if (map.theme == Theme.DESERT) 0xFF8A7A5A.toInt() else 0xFF3E4A3A.toInt()
        b.box(x0, 0.35f, z0, x1, 2.0f, z1, body, Tex.METAL, bottom = true)
        b.box(x0 - 0.01f, 1.2f, z0 + 0.15f, x1 + 0.01f, 1.75f, z0 + 0.9f, 0xFF1A2430.toInt(), Tex.WHITE) // cab windows
        b.box(x0 + 0.1f, 1.15f, z0 - 0.01f, x1 - 0.1f, 1.8f, z0 + 0.01f, 0xFF1A2430.toInt(), Tex.WHITE)   // windscreen
        b.box(x0 - 0.01f, 1.3f, z0 + 1.1f, x1 + 0.01f, 1.6f, z1 - 0.3f, 0xFF5A4E3A.toInt(), Tex.WHITE)   // side stripe
        for (wz in floatArrayOf(z0 + 0.3f, z1 - 0.9f)) for (wx in floatArrayOf(x0 - 0.02f, x1 - 0.2f)) {
            b.box(wx, 0f, wz, wx + 0.22f, 0.6f, wz + 0.6f, 0xFF161616.toInt(), Tex.WHITE)
        }
    }

    private fun norm(x: Float, y: Float, z: Float): FloatArray {
        val l = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / l, y / l, z / l)
    }

    companion object {
        const val H = 2.8f
        const val DOOR_H = 2.1f
        const val SILL = 0.9f
    }
}
