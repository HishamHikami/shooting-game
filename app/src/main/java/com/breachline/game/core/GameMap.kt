package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.floor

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
    EXTRACT(false, false, false),
    SAND(false, false, false),
    DIRT(false, false, false),
    /** Shallow water: puts out fire and anyone burning, and splashes loudly underfoot. */
    PUDDLE(false, false, false),
    /** What's left of a window once it's shot or blown out: you can climb through, glass crunches underfoot. */
    SHATTERED(false, false, false),

    /** Low cover: stops you and stops bullets, but you can see over it. */
    CRATE(true, false, true),
    HEDGE(true, false, true),
    VAN(true, false, true),

    /** Glass: you can see and shoot through it, but not walk through it. */
    WINDOW(true, false, false),

    /** Blocking depends on the door's state, see [Door]. */
    DOOR(false, false, false),

    /** A thin wall (office partition, mud brick): like a wall, but heavy rounds go through it and a charge blows a hole in it. */
    THIN_WALL(true, true, true),
    /** What's left of a thin wall once it's blown: a hole you can walk through, rubble on the floor. */
    RUBBLE(false, false, false),

    /** A boulder or rock outcrop: low enough to see over, stops people and bullets. */
    ROCK(true, false, true),
    /** A sandbag wall: low cover you can see over; it soaks up most rounds. */
    SANDBAG(true, false, true);

    val isFloor: Boolean
        get() = this == CONCRETE || this == WOOD || this == CARPET || this == MARBLE ||
            this == GRASS || this == PATH || this == ASPHALT || this == EXTRACT || this == SAND || this == DIRT || this == PUDDLE
}

enum class Block { MOVE, SIGHT, BULLET, THROWN }

class Door(val x: Int, val y: Int, val horizontal: Boolean) {
    /** 0 = closed, 1 = fully open. */
    var open = 0f
    var opening = false
    var speed = 0f
    /** Which way the slab swings, +1 or -1. */
    var swing = 1f

    /** Burnt down or blown off its hinges: an open doorway for good. */
    var destroyed = false
    /** Shot or blasted to pieces at 0 (a close shotgun blast does it in one). */
    var hp = DOOR_HP

    val blocksSight get() = !destroyed && open < 0.35f
    val blocksMove get() = !destroyed && open < 0.7f
}

enum class SpawnKind { RIFLEMAN, SHOTGUNNER, HEAVY, SNIPER, HANDLER }

class Spawn(val x: Float, val y: Float, val kind: SpawnKind)

/** Loose objects that roll, burn and blow up (see [Prop]). */
enum class PropKind { BARREL, GAS, BOX }

class PropSpawn(val x: Float, val y: Float, val kind: PropKind)

/**
 * The tile grid. Markers: P you, T teammates, E/S guards, I intel, R radio, X extraction;
 * b fuel barrel, q gas cylinder, k wooden box, f spilled fuel, ~ water; % thin wall;
 * F fuse box (on the wall beside that tile), z live cable on the floor;
 * H heavy, N sniper, K dog handler (with his dog); r rock, u sandbags.
 */
const val DOOR_HP = 100f

class GameMap(val rows: List<String>, val theme: Theme = Theme.CITY) {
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
    /** The radio set, if the level has one (radioX < 0 if not). */
    var radioX = -1f
    var radioY = -1f
    /** Middle of the extraction zone. */
    var extractX = 1.5f
    var extractY = 1.5f
    val propSpawns = ArrayList<PropSpawn>()
    /** Tiles that start with fuel spilled on them. */
    val oilSpawns = ArrayList<Int>()

    /** Fuse boxes (see Power), at the centre of the tile in front of the wall they hang on. */
    val fuseBoxes = ArrayList<Pair<Float, Float>>()
    /** Tiles with a live cable lying on the floor. */
    val wires = ArrayList<Int>()

    /** Tiles on fire (or live with current) right now: bots route around them. */
    val hazard = BooleanArray(w * h)

    /** Tiles changed during play (crates smashed, windows shattered, hedges burnt), for the renderer to repaint. */
    val changed = ArrayList<Int>()

    /** Result of the last [castRay]: the tile that stopped the ray and the face normal. */
    var hitTileX = 0
    var hitTileY = 0
    var hitNx = 0f
    var hitNy = 0f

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
                'X' -> Tile.EXTRACT
                'c' -> Tile.CRATE
                'h' -> Tile.HEDGE
                'r' -> Tile.ROCK
                'u' -> Tile.SANDBAG
                'v' -> Tile.VAN
                'w' -> Tile.WINDOW
                'D' -> Tile.DOOR
                's' -> Tile.SAND
                'd' -> Tile.DIRT
                '~' -> Tile.PUDDLE
                '%' -> Tile.THIN_WALL
                else -> Tile.CONCRETE // markers are resolved below
            }
            underlay[i] = tiles[i]
        }
        for (y in 0 until h) for (x in 0 until w) {
            val c = rows[y][x]
            val i = y * w + x
            val needsFloor = c !in "#o.,:=g_aXwsd~" // markers, doors and cover sit on a floor
            if (needsFloor) underlay[i] = guessFloor(rows, x, y)
            if (c in "PTESIRbqkfFzHNK") tiles[i] = underlay[i]
            val cx = x + 0.5f
            val cy = y + 0.5f
            when (c) {
                'P' -> { playerX = cx; playerY = cy }
                'T' -> teammateSpawns.add(cx to cy)
                'E' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.RIFLEMAN))
                'S' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.SHOTGUNNER))
                'H' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.HEAVY))
                'N' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.SNIPER))
                'K' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.HANDLER))
                'I' -> { intelX = cx; intelY = cy }
                'R' -> { radioX = cx; radioY = cy }
                'b' -> propSpawns.add(PropSpawn(cx, cy, PropKind.BARREL))
                'q' -> propSpawns.add(PropSpawn(cx, cy, PropKind.GAS))
                'k' -> propSpawns.add(PropSpawn(cx, cy, PropKind.BOX))
                'f' -> oilSpawns.add(i)
                'F' -> fuseBoxes.add(cx to cy)
                'z' -> wires.add(i)
                'D' -> {
                    val horizontal = isWallish(rows, x - 1, y) || isWallish(rows, x + 1, y)
                    val d = Door(x, y, horizontal)
                    doors.add(d)
                    doorAt[i] = d
                }
            }
        }
        var ex = 0f; var ey = 0f; var en = 0
        for (i in tiles.indices) if (tiles[i] == Tile.EXTRACT) { ex += i % w + 0.5f; ey += i / w + 0.5f; en++ }
        if (en > 0) { extractX = ex / en; extractY = ey / en }
    }

    /** Changes a tile during play (and remembers it so the picture of the map can be redrawn there). */
    fun setTile(x: Int, y: Int, t: Tile) {
        if (!inBounds(x, y)) return
        val i = y * w + x
        if (tiles[i] == t) return
        tiles[i] = t
        changed.add(i)
    }

    /** Calls [f] for every tile a ray crosses up to [maxDist], whatever it is. */
    fun forEachOnRay(ox: Float, oy: Float, dx: Float, dy: Float, maxDist: Float, f: (Int, Int) -> Unit) {
        var mx = floor(ox).toInt()
        var my = floor(oy).toInt()
        val deltaX = if (dx == 0f) 1e30f else abs(1f / dx)
        val deltaY = if (dy == 0f) 1e30f else abs(1f / dy)
        val stepX = if (dx < 0) -1 else 1
        val stepY = if (dy < 0) -1 else 1
        var sideX = if (dx < 0) (ox - mx) * deltaX else (mx + 1 - ox) * deltaX
        var sideY = if (dy < 0) (oy - my) * deltaY else (my + 1 - oy) * deltaY
        while (true) {
            val d: Float
            if (sideX < sideY) { d = sideX; sideX += deltaX; mx += stepX } else { d = sideY; sideY += deltaY; my += stepY }
            if (d >= maxDist || !inBounds(mx, my)) return
            f(mx, my)
        }
    }

    private fun isWallish(rows: List<String>, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= w || y >= h) return true
        return rows[y][x] in "#owD%"
    }

    fun index(x: Float, y: Float) = floor(y).toInt() * w + floor(x).toInt()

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

    fun lineClear(ax: Float, ay: Float, bx: Float, by: Float, mode: Block): Boolean {
        val d = dist(ax, ay, bx, by)
        if (d < 1e-4f) return true
        return castRay(ax, ay, (bx - ax) / d, (by - ay) / d, d, mode) >= d - 1e-3f
    }

    companion object {
        /** The one location: the Kestrel Embassy, seen from above. North (row 0) is the top floor. */
        val KESTREL_EMBASSY = listOf(
            "##########################",
            "#:::::::%,,,S,,,,%:::::::#",
            "#:cc::::%,,,,,,,,%:c:c:c:#",
            "#:::I:::%,,cccc,,%:::::::#",
            "#:cc::E:%,,,,,,E,%:c:c:c:#",
            "#:::::::%,,,,,,,,%:::S:::#",
            "#:::::::%,,,,,,,,%:::::::#",
            "####D#######D#########D###",
            "#.q...........F........b.#",
            "#..H.....................#",
            "#........................#",
            "######D####.....####D#####",
            "#,,,,,,,kk%.....%:::::E::#",
            "#,cc,,cc,,%.....%::::c:::#",
            "#,cc,,cc,,D..E..D::::c:::#",
            "#,,,,,,,,,%.....%:E::::::#",
            "#,cc,,cc,,%.....%::::::::#",
            "#,cc,E,cc,%.....%::cc::::#",
            "#,,,,,,,,q%.....%::::::::#",
            "######D####.....####D#####",
            "#F......................N#",
            "#..............S.......b.#",
            "#........................#",
            "###D########..########D###",
            "#.....%============%.....#",
            "#.c.c.%Fo========o=%..c..#",
            "#.....D============D.....#",
            "#..E..%====cccc====%..E..#",
            "#.....%============%.....#",
            "#.c.c.%=o========o=%..c..#",
            "#.....%=====E======%.....#",
            "##www###ww##DD##ww###www##",
            "#ggggggggggg__ggggggz~~gg#",
            "#ghhgggggggg__gggggggKhhg#",
            "#ghhgggggggg__ggkggggghhg#",
            "#gg~gggggggg__gggkggggggg#",
            "#gggcchggggg__gggggghccgg#",
            "#g~~~ggggggg__ggggggggggg#",
            "###########g__g###########",
            "#aaaaaaaaaaa__aaaaaaaaaaa#",
            "#aaaaaaaaaaaaaaaaaaabbaaa#",
            "#aaavvvvaaTaPaTaaaafbaaaa#",
            "#aaavvvvaaaXXXXaaTfffaaaa#",
            "#aaaaaaaaaaaaaaaaaaaaaaqa#",
            "##########################",
        )
    }
}
