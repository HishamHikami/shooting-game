package com.breachline.game.core

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A* over the tile grid with 8-way moves and no corner cutting. */
class Pathfinder(private val map: GameMap) {
    private val n = map.w * map.h
    private val g = FloatArray(n)
    private val came = IntArray(n)
    private val stamp = IntArray(n)
    private val closed = IntArray(n)
    private var run = 0

    private class Node(val i: Int, val f: Float) : Comparable<Node> {
        override fun compareTo(other: Node) = f.compareTo(other.f)
    }

    /** Returns tile indices from the start (exclusive) to the goal (inclusive), or null. */
    /** [ducts]: may the route go along air ducts? (Only for our side: see [Facility].) */
    fun find(sx: Int, sy: Int, gx: Int, gy: Int, maxNodes: Int = 6000, ducts: Boolean = false): IntArray? {
        fun walkable(x: Int, y: Int) = map.walkable(x, y) && (ducts || map.tile(x, y) != Tile.VENT)
        if (!walkable(gx, gy)) return null
        val start = sy * map.w + sx
        val goal = gy * map.w + gx
        if (start == goal) return IntArray(0)
        run++
        val open = PriorityQueue<Node>()
        stamp[start] = run
        g[start] = 0f
        came[start] = -1
        open.add(Node(start, h(sx, sy, gx, gy)))
        var expanded = 0
        while (open.isNotEmpty()) {
            val cur = open.poll()!!.i
            if (closed[cur] == run) continue
            closed[cur] = run
            if (cur == goal) return build(goal, start)
            if (++expanded > maxNodes) return null
            val cx = cur % map.w
            val cy = cur / map.w
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = cx + dx
                val ny = cy + dy
                if (!walkable(nx, ny)) continue
                if (dx != 0 && dy != 0 && (!walkable(cx + dx, cy) || !walkable(cx, cy + dy))) continue
                val ni = ny * map.w + nx
                if (closed[ni] == run) continue
                // Burning tiles are a last resort, not a wall: you can still run out through them.
                val cost = g[cur] + (if (dx != 0 && dy != 0) 1.4142f else 1f) + (if (map.hazard[ni]) HAZARD_COST else 0f)
                if (stamp[ni] != run || cost < g[ni]) {
                    stamp[ni] = run
                    g[ni] = cost
                    came[ni] = cur
                    open.add(Node(ni, cost + h(nx, ny, gx, gy)))
                }
            }
        }
        return null
    }

    private fun h(x: Int, y: Int, gx: Int, gy: Int): Float {
        val dx = abs(x - gx)
        val dy = abs(y - gy)
        return (max(dx, dy) - min(dx, dy)) + 1.4142f * min(dx, dy)
    }

    private fun build(goal: Int, start: Int): IntArray {
        val out = ArrayList<Int>()
        var c = goal
        while (c != start && c >= 0) {
            out.add(c)
            c = came[c]
        }
        out.reverse()
        return out.toIntArray()
    }

    companion object {
        /** Extra steps a burning or live tile counts as: worth a long way round to stay out of it. */
        const val HAZARD_COST = 40f
    }
}
