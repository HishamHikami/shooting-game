package com.breachline.game.core

/**
 * The buildings of a map, for their roofs: each is a run of indoor floor (with its doors, inner walls,
 * furniture) and the walls round it. From outside you see the roof, not what's in there; step inside
 * and that building's roof comes off.
 */
class Roofs(private val map: GameMap) {
    /** Which building each tile is part of (-1 for none: outdoors). */
    val building = IntArray(map.w * map.h) { -1 }
    var count = 0
        private set
    /** Each building's bounds, in tiles: left, top, right, bottom (inclusive), four to a building. */
    var bounds = IntArray(0)
        private set

    /**
     * The ways in and out you can make out from above: doors, windows and weak walls in a building's
     * outside wall, each with the way it faces (out). Doors, blown holes and broken windows are cut out
     * of the roof so you see them; windows and thin walls are marked on the roof's edge.
     */
    class Opening(val x: Int, val y: Int, val dx: Int, val dy: Int, val building: Int)
    val openings = ArrayList<Opening>()
    /** Tiles that are a building's opening onto the outside. */
    val opening = BooleanArray(map.w * map.h)

    init {
        val n = map.w * map.h
        for (start in 0 until n) {
            if (building[start] >= 0 || map.tiles[start] !in FLOORS) continue
            // One building: everything indoors reachable from here.
            val members = ArrayList<Int>()
            val queue = ArrayDeque<Int>()
            building[start] = count
            queue.add(start)
            while (queue.isNotEmpty()) {
                val i = queue.removeFirst()
                members.add(i)
                val x = i % map.w
                val y = i / map.w
                for ((dx, dy) in STEPS) {
                    val nx = x + dx
                    val ny = y + dy
                    if (!map.inBounds(nx, ny)) continue
                    val ni = ny * map.w + nx
                    if (building[ni] >= 0 || !indoor(ni)) continue
                    building[ni] = count
                    queue.add(ni)
                }
            }
            // Walled in? A strip of concrete along a quay isn't a building: count the edges that open
            // straight onto the outside (doors count, but only a few).
            var edges = 0
            var open = 0
            for (i in members) {
                val x = i % map.w
                val y = i / map.w
                for ((dx, dy) in STEPS) {
                    val nx = x + dx
                    val ny = y + dy
                    val ni = ny * map.w + nx
                    if (map.inBounds(nx, ny) && building[ni] == count) continue
                    edges++
                    if (map.inBounds(nx, ny) && !map.tiles[ni].blocksMove) open++
                }
            }
            if (members.size < MIN_SIZE || open > maxOf(4, edges / 6)) {
                for (i in members) building[i] = -1
                continue
            }
            // The roof reaches over the walls round it.
            for (i in members) {
                val x = i % map.w
                val y = i / map.w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (!map.inBounds(nx, ny)) continue
                    val ni = ny * map.w + nx
                    if (building[ni] < 0 && map.tiles[ni] in WALLS) building[ni] = count
                }
            }
            count++
        }
        for (i in 0 until n) {
            val b = building[i]
            if (b < 0 || map.tiles[i] !in OPENINGS) continue
            val x = i % map.w
            val y = i / map.w
            for ((dx, dy) in STEPS) {
                val nx = x + dx
                val ny = y + dy
                if (!map.inBounds(nx, ny)) continue
                val ni = ny * map.w + nx
                if (building[ni] == b || map.tiles[ni].blocksMove) continue
                openings.add(Opening(x, y, dx, dy, b))
                opening[i] = true
                break
            }
        }
        // A building with no way in from outside (a floor deep under a mountain) is never seen from
        // outside: no roof on it.
        val reachable = BooleanArray(count)
        for (o in openings) reachable[o.building] = true
        for (i in 0 until n) if (building[i] >= 0 && !reachable[building[i]]) building[i] = -2
        // Renumber what's left.
        val remap = IntArray(count) { -1 }
        var next = 0
        for (b in 0 until count) if (reachable[b]) remap[b] = next++
        for (i in 0 until n) building[i] = if (building[i] >= 0) remap[building[i]] else -1
        for (o in openings.indices) openings[o] = Opening(openings[o].x, openings[o].y, openings[o].dx, openings[o].dy, remap[openings[o].building])
        count = next
        bounds = IntArray(count * 4)
        for (b in 0 until count) { bounds[b * 4] = map.w; bounds[b * 4 + 1] = map.h; bounds[b * 4 + 2] = -1; bounds[b * 4 + 3] = -1 }
        for (i in 0 until n) {
            val b = building[i]
            if (b < 0) continue
            val x = i % map.w
            val y = i / map.w
            bounds[b * 4] = minOf(bounds[b * 4], x)
            bounds[b * 4 + 1] = minOf(bounds[b * 4 + 1], y)
            bounds[b * 4 + 2] = maxOf(bounds[b * 4 + 2], x)
            bounds[b * 4 + 3] = maxOf(bounds[b * 4 + 3], y)
        }
    }

    /** Can a building run on through tile [i]? Indoor floors, and what stands on them. */
    private fun indoor(i: Int): Boolean {
        val t = map.tiles[i]
        if (t in FLOORS || t == Tile.DOOR || t == Tile.THIN_WALL || t == Tile.RUBBLE || t == Tile.SHATTERED) return true
        // Furniture, pillars and puddles count only when they stand on an indoor floor.
        return (t == Tile.CRATE || t == Tile.PILLAR || t == Tile.PUDDLE || t == Tile.FIXTURE) && map.underlay[i] in FLOORS
    }

    /** The building at (x, y), or -1 outdoors. */
    fun at(x: Float, y: Float): Int {
        val tx = kotlin.math.floor(x).toInt()
        val ty = kotlin.math.floor(y).toInt()
        return if (map.inBounds(tx, ty)) building[ty * map.w + tx] else -1
    }

    companion object {
        private val FLOORS = setOf(Tile.WOOD, Tile.CARPET, Tile.MARBLE, Tile.CONCRETE, Tile.GRATING, Tile.LIFT)
        private val WALLS = setOf(Tile.WALL, Tile.WINDOW, Tile.THIN_WALL, Tile.PILLAR, Tile.SHATTERED, Tile.DOOR)
        private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        private val OPENINGS = setOf(Tile.DOOR, Tile.WINDOW, Tile.THIN_WALL, Tile.SHATTERED, Tile.RUBBLE)

        /** An opening of this kind shows through the roof (rather than being marked on top of it). */
        fun see(t: Tile) = t == Tile.DOOR || t == Tile.SHATTERED || t == Tile.RUBBLE
        /** Anything smaller than this isn't worth a roof. */
        const val MIN_SIZE = 4
    }
}
