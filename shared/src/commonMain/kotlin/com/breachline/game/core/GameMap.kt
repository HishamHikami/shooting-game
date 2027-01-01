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
    SANDBAG(true, false, true),

    /** The sea, or a harbour basin: nobody swims it; you see and shoot across it. */
    WATER(true, false, false),
    /** A shipping container: a steel box, a wall to everyone; heavy rounds punch through it. */
    CONTAINER(true, true, true),
    /** Steel deck plating: a ship's deck, a jetty. */
    DECK(false, false, false),
    /** A chain-link fence: stops you, not your eyes or your bullets. */
    FENCE(true, false, false),

    /** Deep snow: you leave footprints in it that a guard can follow. */
    SNOW(false, false, false),
    /** A frozen lake. */
    ICE(false, false, false),
    /** A sheer drop (a gorge): nobody crosses it but by the bridge. */
    CHASM(true, false, false),
    /** A bank of snow (an avalanche's run-out, a drift): low, stops you and bullets, you see over it. */
    DRIFT(true, false, true),

    /** Steel floor grating (a facility's walkways and machine halls). */
    GRATING(false, false, false),
    /** The mountain itself around the underground floors: solid rock, nothing passes. */
    BEDROCK(true, true, true),
    /** A lift platform or the foot of a stairwell: stand on it to go to the floor it leads to (see [Floors]). */
    LIFT(false, false, false),
    /** An air duct: only someone crouched can crawl along it, and nobody outside sees who's in it (see [World.pushOut]). */
    VENT(false, false, true),
    /** A blast door slammed shut across a corridor in a lockdown: steel, nothing passes. */
    BLAST(true, true, true),
    /** Furniture at the Base (a bed, a table, a truck in the garage): stops you, not your eyes; see [Furnishing]. */
    FIXTURE(true, false, false);

    val isFloor: Boolean
        get() = this == CONCRETE || this == WOOD || this == CARPET || this == MARBLE ||
            this == GRASS || this == PATH || this == ASPHALT || this == EXTRACT || this == SAND || this == DIRT || this == PUDDLE || this == DECK || this == SNOW || this == ICE ||
            this == GRATING || this == LIFT || this == VENT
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

/** What a piece of furniture is (the Base's rooms; drawn from above, see MapArt). */
enum class Furn {
    BED, BUNK, LOCKER, TABLE, CHAIR, DESK, MAP_TABLE, RADIO, SCREENS, WARDROBE, RUG, FOOTLOCKER, NIGHTSTAND,
    SHOWER, TOILET, SINK, SOFA, ARMCHAIR, TV, PLANT, SHELF, FILES,
    LONG_TABLE, BENCH, COUNTER, STOVE, FRIDGE, COFFEE,
    BAR_COUNTER, BOTTLES, STOOL, POOL_TABLE, BOOTH, JUKEBOX, DARTBOARD, ROUND_TABLE,
    RING, POST, WEIGHTS, BENCH_PRESS, PUNCH_BAG, TREADMILL, MAT, DUMBBELLS,
    MED_BED, CURTAIN, CABINET, IV_STAND, OP_LIGHT,
    TRUCK, JEEP, WORKBENCH, TOOL_WALL, DRUMS, TYRES, HOIST, PROJECT,
    TARGET, SHOOTING_BENCH, AMMO, RACK,
    WATER_TANK, PLASTIC_CHAIR, ANTENNA, COOLER, STAIRS,
    FLAGPOLE, GUARD_BOOTH, BARRIER, PALM, GENERATOR, LAMP,
    STALL, CAFE_TABLE, PHONE, FOUNTAIN, PARK_BENCH, TREE, BOAT, CRATES, HOUSE_ROOF,
    // The fortress: the squad's own rooms and the keep itself.
    FLAG, GUITAR, TROPHIES, TELESCOPE, HAMMOCK, CHESS, PHOTOS, LAUNDRY, BOOKCASE, CANDLES, BOOTS, HOTPLATE, TOWER,
}

/**
 * A piece of furniture: [kind] in the rectangle [x], [y] (top-left, tiles) to [x]+[w], [y]+[h], facing [rot]
 * (0 up, 1 right, 2 down, 3 left: where a bed's foot or a chair's front points). [solid] ones stand on
 * [Tile.FIXTURE] tiles; the rest (a rug, a bench, the ring) you walk over. [tint] picks a colour where it has one.
 */
class Furnishing(val kind: Furn, val x: Float, val y: Float, val w: Float, val h: Float, val rot: Int = 0, val solid: Boolean = true, val tint: Int = 0)

enum class SpawnKind { RIFLEMAN, SHOTGUNNER, HEAVY, SNIPER, HANDLER, HVT, BODYGUARD, SCIENTIST }

class Spawn(val x: Float, val y: Float, val kind: SpawnKind)

/** Loose objects that roll, burn and blow up (see [Prop]). */
enum class PropKind { BARREL, GAS, BOX }

class PropSpawn(val x: Float, val y: Float, val kind: PropKind)

/**
 * The tile grid. Markers: P you, T teammates, E/S guards, I intel, R radio, X extraction;
 * b fuel barrel, q gas cylinder, k wooden box, f spilled fuel, ~ water; % thin wall;
 * F fuse box (on the wall beside that tile), z live cable on the floor;
 * H heavy, N sniper, K dog handler (with his dog); r rock, u sandbags.
 * Night Tide: W water, n shipping container, m steel deck, l chain-link fence, L lamp post,
 * Q searchlight tower, C where a demolition charge goes, J the hostage, V the HVT, G his bodyguards,
 * Y where the HVT runs to if it all goes loud.
 * Whiteout: * snow, i ice, x a gorge, j a snowdrift, M a spot for a mine on the road, A the avalanche's
 * trigger (where a blast brings it down), Z the ground it buries, U where reinforcements come in.
 */
const val DOOR_HP = 100f

class GameMap(val rows: List<String>, val theme: Theme = Theme.CITY, furniture: List<Furnishing> = emptyList()) {
    val w = rows[0].length
    val h = rows.size
    val tiles = Array(w * h) { Tile.WALL }
    /** Floor drawn under doors and markers. */
    val underlay = Array(w * h) { Tile.CONCRETE }
    val doors = ArrayList<Door>()
    /** The furniture (the Base), drawn into the map's picture; the solid pieces stand on [Tile.FIXTURE] over the floor. */
    val furniture: List<Furnishing> = furniture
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
    /** Where blast doors come down in a lockdown (& on the map: open floor until then). */
    val blastTiles = ArrayList<Int>()
    /** Alarm panels on the walls (! beside the wall): anyone who reaches one can raise the alarm. */
    val alarmPanels = ArrayList<Pair<Float, Float>>()
    /** Lift and stair pads by their digit: each digit marks two pads (one per floor) that lead to each other. */
    val linkPads = HashMap<Char, ArrayList<Int>>()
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
    /** Lamp posts and searchlight towers (tile centres). */
    val lamps = ArrayList<Pair<Float, Float>>()
    val searchlights = ArrayList<Pair<Float, Float>>()
    /** Where the demolition charges go: each against the container beside it. */
    val chargeSites = ArrayList<Pair<Float, Float>>()
    /** The hostage, and where the HVT bolts to (hostageX < 0 if the level has none). */
    var hostageX = -1f
    var hostageY = -1f
    var escapeX = -1f
    var escapeY = -1f
    /** Is there intel (marker I) on this map? */
    var hasIntel = false
    /** Whiteout: mine spots on the road, the avalanche trigger and what it buries, reinforcement entries. */
    val mineSites = ArrayList<Pair<Float, Float>>()
    var avalancheX = -1f
    var avalancheY = -1f
    val avalancheTiles = ArrayList<Int>()
    val qrfSpawns = ArrayList<Pair<Float, Float>>()

    /** Tiles blocked by something that isn't a tile (a stopped truck): nobody walks through them. */
    val solid = BooleanArray(w * h)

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
                'W' -> Tile.WATER
                'n' -> Tile.CONTAINER
                'm' -> Tile.DECK
                'l' -> Tile.FENCE
                'Q' -> Tile.PILLAR
                '*' -> Tile.SNOW
                'i' -> Tile.ICE
                'x' -> Tile.CHASM
                'j' -> Tile.DRIFT
                'e' -> Tile.GRATING
                'B' -> Tile.BEDROCK
                in '1'..'9' -> Tile.LIFT
                't' -> Tile.VENT
                '+' -> Tile.FIXTURE
                else -> Tile.CONCRETE // markers are resolved below
            }
            underlay[i] = tiles[i]
        }
        for (y in 0 until h) for (x in 0 until w) {
            val c = rows[y][x]
            val i = y * w + x
            val needsFloor = c !in "#o.,:=g_aXwsd~Wm*ixeBt123456789" // markers, doors and cover sit on a floor
            if (needsFloor) underlay[i] = guessFloor(rows, x, y)
            if (c in "PTESIRbqkfFzHNKLCJVGYMAZU&!p") tiles[i] = underlay[i]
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
                'I' -> { intelX = cx; intelY = cy; hasIntel = true }
                'M' -> mineSites.add(cx to cy)
                'A' -> { avalancheX = cx; avalancheY = cy }
                'Z' -> avalancheTiles.add(i)
                'U' -> qrfSpawns.add(cx to cy)
                'R' -> { radioX = cx; radioY = cy }
                'b' -> propSpawns.add(PropSpawn(cx, cy, PropKind.BARREL))
                'q' -> propSpawns.add(PropSpawn(cx, cy, PropKind.GAS))
                'k' -> propSpawns.add(PropSpawn(cx, cy, PropKind.BOX))
                'f' -> oilSpawns.add(i)
                'F' -> fuseBoxes.add(cx to cy)
                'z' -> wires.add(i)
                'L' -> lamps.add(cx to cy)
                'Q' -> searchlights.add(cx to cy)
                'C' -> chargeSites.add(cx to cy)
                'J' -> { hostageX = cx; hostageY = cy }
                'V' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.HVT))
                'G' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.BODYGUARD))
                'Y' -> { escapeX = cx; escapeY = cy }
                in '1'..'9' -> linkPads.getOrPut(c) { ArrayList() }.add(i)
                '&' -> blastTiles.add(i)
                '!' -> alarmPanels.add(cx to cy)
                'p' -> enemySpawns.add(Spawn(cx, cy, SpawnKind.SCIENTIST))
                'D' -> {
                    val horizontal = isWallish(rows, x - 1, y) || isWallish(rows, x + 1, y)
                    val d = Door(x, y, horizontal)
                    doors.add(d)
                    doorAt[i] = d
                }
            }
        }
        for (f in furniture) if (f.solid) {
            for (ty in kotlin.math.floor(f.y + 0.25f).toInt()..kotlin.math.floor(f.y + f.h - 0.25f).toInt())
                for (tx in kotlin.math.floor(f.x + 0.25f).toInt()..kotlin.math.floor(f.x + f.w - 0.25f).toInt())
                    if (inBounds(tx, ty) && tiles[ty * w + tx].isFloor) tiles[ty * w + tx] = Tile.FIXTURE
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
        if (mode == Block.MOVE && solid[y * w + x]) return true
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
        if (solid[y * w + x]) return false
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
}
