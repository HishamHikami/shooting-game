package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

enum class Tile(
    val blocksMove: Boolean,
    val blocksSight: Boolean,
    val blocksBullet: Boolean,
) {
    WALL(true, true, true),
    PILLAR(true, true, true),
    CONCRETE(false, false, false),
    WOOD(false, false, false),
    CARPET(false, false, false),
    MARBLE(false, false, false),
    GRASS(false, false, false),
    PATH(false, false, false),
    ASPHALT(false, false, false),
    /** Desert ground outside, and packed earth inside a compound. */
    SAND(false, false, false),
    DIRT(false, false, false),
    EXTRACT(false, false, false),

    /** Low cover: stops you and stops bullets, but you can see over it. */
    CRATE(true, false, true),
    HEDGE(true, false, true),
    VAN(true, false, true),

    /** Glass: you can see and shoot through it, but not walk through it. */
    WINDOW(true, false, false),

    /** Blocking depends on the door's state, see [Door]. */
    DOOR(false, false, false);

    val isFloor: Boolean
        get() = this == CONCRETE || this == WOOD || this == CARPET || this == MARBLE ||
            this == GRASS || this == PATH || this == ASPHALT || this == SAND || this == DIRT || this == EXTRACT

    /** Open ground, under the sky. */
    val isOutdoorFloor: Boolean
        get() = this == GRASS || this == PATH || this == ASPHALT || this == SAND || this == DIRT || this == EXTRACT
}

enum class Block { MOVE, SIGHT, BULLET, THROWN }

class Door(val x: Int, val y: Int, val horizontal: Boolean) {
    /** 0 = closed, 1 = fully open. */
    var open = 0f
    var opening = false
    var speed = 0f
    /** Which way the slab swings, +1 or -1. */
    var swing = 1f

    val blocksSight get() = open < 0.35f
    val blocksMove get() = open < 0.7f
}

enum class SpawnKind { RIFLEMAN, SHOTGUNNER }

class Spawn(val x: Float, val y: Float, val kind: SpawnKind)

class GameMap(
    /** The layout it was built from (the renderer rebuilds its 3D level only when this changes). */
    val rows: List<String>,
    val theme: Theme = Theme.CITY,
) {
    val w = rows[0].length
    val h = rows.size
    val tiles = Array(w * h) { Tile.WALL }
    /** Floor drawn under doors and markers. */
    val underlay = Array(w * h) { Tile.CONCRETE }
    val doors = ArrayList<Door>()
    private val doorAt = HashMap<Int, Door>()
    val explored = BooleanArray(w * h)
    var exploredVersion = 0
        private set

    var playerX = 1.5f
    var playerY = 1.5f
    val teammateSpawns = ArrayList<Pair<Float, Float>>()
    val enemySpawns = ArrayList<Spawn>()
    var intelX = 1.5f
    var intelY = 1.5f
    /** The radio set a guard would call the alarm in on, if the map has one (marker R). */
    var radioX = -1f
    var radioY = -1f
    val hasRadio get() = radioX >= 0f
    /** The middle of the extraction zone. */
    var extractX = 1.5f
    var extractY = 1.5f

    /** Result of the last [castRay]: the tile that stopped the ray and the face normal. */
    var hitTileX = 0
    var hitTileY = 0
    var hitNx = 0f
    var hitNy = 0f

    private val extractSum = FloatArray(3)

    init {
        require(rows.all { it.length == w }) { "All map rows must have the same width" }
        for (y in 0 until h) for (x in 0 until w) {
            val c = rows[y][x]
            val i = y * w + x
            tiles[i] = when (c) {
                '#' -> Tile.WALL
                'o' -> Tile.PILLAR
                '.' -> Tile.CONCRETE
                ',' -> Tile.WOOD
                ':' -> Tile.CARPET
                '=' -> Tile.MARBLE
                'g' -> Tile.GRASS
                '_' -> Tile.PATH
                'a' -> Tile.ASPHALT
                's' -> Tile.SAND
                'd' -> Tile.DIRT
                'X' -> Tile.EXTRACT
                'c' -> Tile.CRATE
                'h' -> Tile.HEDGE
                'v' -> Tile.VAN
                'w' -> Tile.WINDOW
                'D' -> Tile.DOOR
                else -> Tile.CONCRETE // markers are resolved below
            }
            underlay[i] = tiles[i]
        }
        for (y in 0 until h) for (x in 0 until w) {
            val c = rows[y][x]
            val i = y * w + x
            val needsFloor = c !in "#o.,:=g_asdXw" // markers, doors and cover sit on a floor
            if (needsFloor) underlay[i] = guessFloor(rows, x, y)
            if (c in "PTESIR") tiles[i] = underlay[i]
            val cx = x + 0.5f
            val cy = y + 0.5f
            when (c) {
                'P' -> { playerX = cx; playerY = cy }
                'T' -> teammateSpawns.add(cx to cy)
                'E' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.RIFLEMAN))
                'S' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.SHOTGUNNER))
                'I' -> { intelX = cx; intelY = cy }
                'R' -> { radioX = cx; radioY = cy }
                'X' -> { extractSum[0] += cx; extractSum[1] += cy; extractSum[2] += 1f }
                'D' -> {
                    val horizontal = isWallish(rows, x - 1, y) || isWallish(rows, x + 1, y)
                    val d = Door(x, y, horizontal)
                    doors.add(d)
                    doorAt[i] = d
                }
            }
        }
    }

    init {
        if (extractSum[2] > 0f) { extractX = extractSum[0] / extractSum[2]; extractY = extractSum[1] / extractSum[2] }
    }

    private fun isWallish(rows: List<String>, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= w || y >= h) return true
        return rows[y][x] in "#owD"
    }

    private fun guessFloor(rows: List<String>, x: Int, y: Int): Tile {
        val order = arrayOf(intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, -1), intArrayOf(0, 1),
            intArrayOf(-1, -1), intArrayOf(1, 1), intArrayOf(1, -1), intArrayOf(-1, 1))
        for (o in order) {
            val nx = x + o[0]
            val ny = y + o[1]
            if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
            val t = tiles[ny * w + nx]
            if (t.isFloor) return t
        }
        return Tile.CONCRETE
    }

    fun inBounds(x: Int, y: Int) = x in 0 until w && y in 0 until h

    fun tile(x: Int, y: Int): Tile = if (inBounds(x, y)) tiles[y * w + x] else Tile.WALL

    fun door(x: Int, y: Int): Door? = if (inBounds(x, y)) doorAt[y * w + x] else null

    fun blocks(x: Int, y: Int, mode: Block): Boolean {
        if (!inBounds(x, y)) return true
        val t = tiles[y * w + x]
        if (t == Tile.DOOR) {
            val d = doorAt[y * w + x] ?: return false
            return if (mode == Block.MOVE) d.blocksMove else d.blocksSight
        }
        return when (mode) {
            Block.MOVE -> t.blocksMove
            Block.SIGHT -> t.blocksSight
            Block.BULLET -> t.blocksBullet
            Block.THROWN -> t.blocksSight || t == Tile.WINDOW
        }
    }

    /** True if a bot can plan a route through this tile (closed doors count as passable). */
    fun walkable(x: Int, y: Int): Boolean {
        if (!inBounds(x, y)) return false
        val t = tiles[y * w + x]
        return t == Tile.DOOR || !t.blocksMove
    }

    fun markExplored(x: Int, y: Int) {
        if (!inBounds(x, y)) return
        val i = y * w + x
        if (!explored[i]) {
            explored[i] = true
            exploredVersion++
        }
    }

    /**
     * Grid ray march (DDA). [dx],[dy] must be normalised. Returns the distance to the first tile
     * that blocks for [mode], or [maxDist] if nothing is hit.
     */
    fun castRay(ox: Float, oy: Float, dx: Float, dy: Float, maxDist: Float, mode: Block, mark: Boolean = false): Float {
        var mx = floor(ox).toInt()
        var my = floor(oy).toInt()
        val deltaX = if (dx == 0f) 1e30f else abs(1f / dx)
        val deltaY = if (dy == 0f) 1e30f else abs(1f / dy)
        val stepX: Int
        val stepY: Int
        var sideX: Float
        var sideY: Float
        if (dx < 0) { stepX = -1; sideX = (ox - mx) * deltaX } else { stepX = 1; sideX = (mx + 1 - ox) * deltaX }
        if (dy < 0) { stepY = -1; sideY = (oy - my) * deltaY } else { stepY = 1; sideY = (my + 1 - oy) * deltaY }
        if (mark) markExplored(mx, my)
        while (true) {
            val d: Float
            if (sideX < sideY) {
                d = sideX
                sideX += deltaX
                mx += stepX
                hitNx = -stepX.toFloat(); hitNy = 0f
            } else {
                d = sideY
                sideY += deltaY
                my += stepY
                hitNx = 0f; hitNy = -stepY.toFloat()
            }
            if (d >= maxDist) return maxDist
            if (mark) markExplored(mx, my)
            if (blocks(mx, my, mode)) {
                hitTileX = mx
                hitTileY = my
                return d
            }
        }
    }

    /** Where a 3D bullet stopped: 0 wall/cover, 1 floor, 2 ceiling, -1 nothing. Height of the hit point. */
    var hitSurface = -1
    var hitZ = 0f

    fun outdoor(x: Int, y: Int): Boolean {
        if (!inBounds(x, y)) return false
        val t = tiles[y * w + x]
        val u = underlay[y * w + x]
        return t.isOutdoorFloor || ((t == Tile.CRATE || t == Tile.HEDGE || t == Tile.VAN) && u.isOutdoorFloor)
    }

    /** How tall the low cover on a tile is (bullets fly over it), or 0. */
    fun coverHeight(x: Int, y: Int): Float {
        if (!inBounds(x, y)) return 0f
        return when (tiles[y * w + x]) {
            Tile.CRATE -> when (underlay[y * w + x]) {
                Tile.WOOD, Tile.CARPET -> 0.78f
                Tile.MARBLE -> 1.08f
                else -> 0.95f
            }
            Tile.HEDGE -> 1.15f
            Tile.VAN -> 2.0f
            else -> 0f
        }
    }

    /** True if a bullet at height [z] is stopped by this tile. */
    private fun blocksAt(x: Int, y: Int, z: Float): Boolean {
        if (!inBounds(x, y)) return true
        return when (tiles[y * w + x]) {
            Tile.WALL, Tile.PILLAR -> true
            Tile.DOOR -> doorAt[y * w + x]?.blocksSight == true || z > DOOR_TOP
            Tile.WINDOW -> z < SILL || z > DOOR_TOP // glass doesn't stop bullets
            Tile.CRATE, Tile.HEDGE, Tile.VAN -> z < coverHeight(x, y)
            else -> false
        }
    }

    /**
     * Traces a bullet in 3D: horizontal direction (dx, dy), starting height [oz], rising [slope] metres
     * per metre. Stops at walls, closed doors, cover it's low enough to hit, the floor and ceilings.
     */
    fun castBullet(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, slope: Float, maxDist: Float): Float {
        var limit = maxDist
        hitSurface = -1
        if (slope < 0f) {
            val tf = oz / -slope
            if (tf < limit) { limit = tf; hitSurface = 1 }
        }
        var mx = floor(ox).toInt()
        var my = floor(oy).toInt()
        val deltaX = if (dx == 0f) 1e30f else abs(1f / dx)
        val deltaY = if (dy == 0f) 1e30f else abs(1f / dy)
        val stepX: Int
        val stepY: Int
        var sideX: Float
        var sideY: Float
        if (dx < 0) { stepX = -1; sideX = (ox - mx) * deltaX } else { stepX = 1; sideX = (mx + 1 - ox) * deltaX }
        if (dy < 0) { stepY = -1; sideY = (oy - my) * deltaY } else { stepY = 1; sideY = (my + 1 - oy) * deltaY }
        var tEnter = 0f
        while (tEnter < limit) {
            val tExit = min(sideX, sideY)
            // Ceiling over indoor tiles.
            if (slope > 0f && !outdoor(mx, my)) {
                val tc = (CEILING - oz) / slope
                if (tc in tEnter..tExit && tc < limit) {
                    hitSurface = 2; hitZ = CEILING; hitNx = 0f; hitNy = 0f
                    return tc
                }
            }
            if (tEnter > 0f) {
                val zIn = oz + slope * tEnter
                if (blocksAt(mx, my, zIn)) {
                    hitSurface = 0; hitZ = zIn; hitTileX = mx; hitTileY = my
                    return tEnter
                }
                // Cover we enter above but dip into before leaving the tile.
                val h = coverHeight(mx, my)
                if (h > 0f && slope < 0f) {
                    val tc = (h - oz) / slope
                    if (tc in tEnter..tExit && tc < limit) {
                        hitSurface = 0; hitZ = h; hitNx = 0f; hitNy = 0f; hitTileX = mx; hitTileY = my
                        return tc
                    }
                }
            }
            if (sideX < sideY) {
                tEnter = sideX; sideX += deltaX; mx += stepX
                hitNx = -stepX.toFloat(); hitNy = 0f
            } else {
                tEnter = sideY; sideY += deltaY; my += stepY
                hitNx = 0f; hitNy = -stepY.toFloat()
            }
        }
        if (hitSurface == 1) { hitZ = 0f; hitNx = 0f; hitNy = 0f }
        return limit
    }

    fun lineClear(ax: Float, ay: Float, bx: Float, by: Float, mode: Block): Boolean {
        val d = dist(ax, ay, bx, by)
        if (d < 1e-4f) return true
        return castRay(ax, ay, (bx - ax) / d, (by - ay) / d, d, mode) >= d - 1e-3f
    }

    companion object {
        const val CEILING = 2.8f
        const val DOOR_TOP = 2.1f
        const val SILL = 0.9f

        /** The one location: the Kestrel Embassy, seen from above. North (row 0) is the top floor. */
        val KESTREL_EMBASSY = listOf(
            "##########################",
            "#:::::::#,,,S,,,,#:::::::#",
            "#:cc::::#,,,,,,,,#:c:c:c:#",
            "#:::I:::#,,cccc,,#:::::::#",
            "#:cc::E:#,,,,,,E,#:c:c:c:#",
            "#:::::::#,,,,,,,,#:::S:::#",
            "#:::::::#,,,,,,,,#:::::::#",
            "####D#######D#########D###",
            "#........................#",
            "#..E.....................#",
            "#........................#",
            "######D####.....####D#####",
            "#,,,,,,,,,#.....#:::::E::#",
            "#,cc,,cc,,#.....#::::c:::#",
            "#,cc,,cc,,D..E..D::::c:::#",
            "#,,,,,,,,,#.....#::::::::#",
            "#,cc,,cc,,#.....#::::::::#",
            "#,cc,E,cc,#.....#::cc::::#",
            "#,,,,,,,,,#.....#::::::::#",
            "######D####.....####D#####",
            "#........................#",
            "#..............S.........#",
            "#........................#",
            "###D########..########D###",
            "#.....#============#.....#",
            "#.c.c.#=o========o=#..c..#",
            "#.....D============D.....#",
            "#..E..#====cccc====#.....#",
            "#.....#============#.....#",
            "#.c.c.#=o========o=#..c..#",
            "#.....#=====E======#.....#",
            "##www###ww##DD##ww###www##",
            "#ggggggggggg__ggggggggggg#",
            "#ghhgggggggg__gggggggghhg#",
            "#ghhggggEggg__gggggggghhg#",
            "#ggggggggggg__ggggggggggg#",
            "#gggcchggggg__gggggghccgg#",
            "#ggggggggggg__ggggggggggg#",
            "###########g__g###########",
            "#aaaaaaaaaaa__aaaaaaaaaaa#",
            "#aaaaaaaaaaaaaaaaaaaaaaaa#",
            "#aaavvvvaaTaPaTaaaaaaaaaa#",
            "#aaavvvvaaaXXXXaaTaaaaaaa#",
            "#aaaaaaaaaaaaaaaaaaaaaaaa#",
            "##########################",
        )
    }
}
