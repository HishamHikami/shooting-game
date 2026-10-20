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
            if (members.size < MIN_SIZE) {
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
        return (t == Tile.CRATE || t == Tile.PILLAR || t == Tile.PUDDLE) && map.underlay[i] in FLOORS
    }

    /** The building at (x, y), or -1 outdoors. */
    fun at(x: Float, y: Float): Int {
        val tx = kotlin.math.floor(x).toInt()
        val ty = kotlin.math.floor(y).toInt()
        return if (map.inBounds(tx, ty)) building[ty * map.w + tx] else -1
    }

    companion object {
        private val FLOORS = setOf(Tile.WOOD, Tile.CARPET, Tile.MARBLE, Tile.CONCRETE)
        private val WALLS = setOf(Tile.WALL, Tile.WINDOW, Tile.THIN_WALL, Tile.PILLAR, Tile.SHATTERED, Tile.DOOR)
        private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        /** Anything smaller than this isn't worth a roof. */
        const val MIN_SIZE = 4
    }
}
