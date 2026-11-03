package com.breachline.game.core

import kotlin.math.floor

/**
 * A level on several floors (Deep Well's surface and the facility under it): each floor is a part of the
 * map walled off from the rest by rock, and lifts and stairwells join them. A pair of pads with the
 * same digit on the map is one [Link]. Stand still on a pad a moment and you're taken to the other end,
 * with the squadmates near you; anyone else whose way lies on another floor walks to the right pad
 * and rides it (see [Brain.navigate]).
 */
class Floors(private val w: World) {
    private val map = w.map

    /** One lift or stairwell: its two pads (tiles), and where you come out at each end. */
    class Link(val id: Char, val padsA: List<Int>, val padsB: List<Int>, val ax: Float, val ay: Float, val bx: Float, val by: Float) {
        var regionA = -1
        var regionB = -1
        /** Shut (the silo ladder until the way out's open, a lift with no power): nobody rides it. */
        var open = true
        var lockedText = ""
    }

    val links: List<Link>
    /** Which floor each tile is on (-1 for solid rock and walls). */
    val region = IntArray(map.w * map.h) { -1 }
    var regionCount = 0
        private set
    private val names = HashMap<Int, String>()
    /** Is this a level on more than one floor? */
    val multi: Boolean

    /** 0..1: how far along you are in riding the lift you're standing on. */
    var progress = 0f
        private set
    /** The link you're standing on, if any (for the HUD). */
    var onLink: Link? = null
        private set
    private var lastX = 0f
    private var lastY = 0f
    /** False from a ride until you've stepped off the pad you came out on. */
    private var armed = true
    private var arrival: Link? = null
    /** 1 just after a ride, fading to 0 (the screen goes dark and comes back). */
    var fade = 0f
        private set
    /** Goes up by one with every ride you take (so the camera can jump instead of sliding across the map). */
    var rides = 0
        private set

    init {
        // Floors: everything you could walk, or break, through, short of rock and walls.
        for (start in region.indices) {
            if (region[start] >= 0 || !passable(map.tiles[start])) continue
            val q = ArrayDeque<Int>()
            region[start] = regionCount
            q.add(start)
            while (q.isNotEmpty()) {
                val i = q.removeFirst()
                val x = i % map.w
                val y = i / map.w
                for ((dx, dy) in STEPS) {
                    val nx = x + dx
                    val ny = y + dy
                    if (!map.inBounds(nx, ny)) continue
                    val ni = ny * map.w + nx
                    if (region[ni] >= 0 || !passable(map.tiles[ni])) continue
                    region[ni] = regionCount
                    q.add(ni)
                }
            }
            regionCount++
        }
        links = map.linkPads.entries.sortedBy { it.key }.mapNotNull { (id, tiles) -> pair(id, tiles) }
        for (l in links) {
            l.regionA = regionAt(l.ax, l.ay)
            l.regionB = regionAt(l.bx, l.by)
        }
        for (l in links) w.level.lockedLinks[l.id]?.let { l.open = false; l.lockedText = it }
        for (f in w.level.floors) {
            val r = region[f.y * map.w + f.x]
            if (r >= 0) names[r] = f.name
        }
        multi = links.isNotEmpty()
    }

    private fun passable(t: Tile) = t != Tile.WALL && t != Tile.BEDROCK && t != Tile.PILLAR

    /** Splits a digit's pad tiles into its two ends (each end a cluster of touching tiles). */
    private fun pair(id: Char, tiles: List<Int>): Link? {
        val left = tiles.toHashSet()
        val clusters = ArrayList<List<Int>>()
        while (left.isNotEmpty()) {
            val c = ArrayList<Int>()
            val q = ArrayDeque<Int>()
            val s = left.first()
            left.remove(s); q.add(s)
            while (q.isNotEmpty()) {
                val i = q.removeFirst()
                c.add(i)
                for ((dx, dy) in STEPS) {
                    val n = (i / map.w + dy) * map.w + (i % map.w + dx)
                    if (n in left) { left.remove(n); q.add(n) }
                }
            }
            clusters.add(c)
        }
        if (clusters.size != 2) return null
        fun centre(c: List<Int>) = c.map { it % map.w + 0.5f }.average().toFloat() to c.map { it / map.w + 0.5f }.average().toFloat()
        val (ax, ay) = centre(clusters[0])
        val (bx, by) = centre(clusters[1])
        return Link(id, clusters[0], clusters[1], ax, ay, bx, by)
    }

    fun regionAt(x: Float, y: Float): Int {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        return if (map.inBounds(tx, ty)) region[ty * map.w + tx] else -1
    }

    /** Are these two spots on the same floor? (Always, on a level with one.) */
    fun same(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        if (!multi) return true
        val a = regionAt(x1, y1)
        val b = regionAt(x2, y2)
        return a < 0 || b < 0 || a == b
    }

    fun name(x: Float, y: Float): String? = names[regionAt(x, y)]

    /**
     * The first lift or stair on the way from floor [from] to floor [to], and which end of it to walk
     * to (true: A). Null if there's no open way.
     */
    fun firstStep(from: Int, to: Int, who: Actor? = null): Pair<Link, Boolean>? {
        if (from == to || from < 0 || to < 0) return null
        val prev = HashMap<Int, Pair<Link, Int>>()
        val q = ArrayDeque<Int>()
        q.add(from)
        prev[from] = links.first() to -1
        while (q.isNotEmpty()) {
            val r = q.removeFirst()
            if (r == to) break
            for (l in links) {
                if (!l.open) continue
                // A reader wants a card: our side only goes through with it (they carry their own).
                if ((who == null || who.team == w.playerTeam) && !w.facility.mayRide(l, null)) continue
                val next = when (r) { l.regionA -> l.regionB; l.regionB -> l.regionA; else -> continue }
                if (next in prev) continue
                prev[next] = l to r
                q.add(next)
            }
        }
        if (to !in prev) return null
        var r = to
        while (true) {
            val (l, before) = prev[r]!!
            if (before == from) return l to (l.regionA == from)
            r = before
        }
    }

    /** Where someone on another floor than ([gx], [gy]) should walk to next: the pad on the way, or null if it's this floor. */
    fun waypoint(a: Actor, gx: Float, gy: Float): Pair<Float, Float>? {
        if (!multi) return null
        val from = regionAt(a.x, a.y)
        val to = regionAt(gx, gy)
        if (from < 0 || to < 0 || from == to) return null
        val (l, atA) = firstStep(from, to, a) ?: return null
        val (px, py) = if (atA) l.ax to l.ay else l.bx to l.by
        // Standing on it: ride it.
        if (dist(a.x, a.y, px, py) < 0.7f) { carry(a, l); return null }
        return px to py
    }

    /** Takes [a] (and whoever he's dragging) to the other end of [l]. */
    fun carry(a: Actor, l: Link, slot: Int = 0) {
        val fromA = regionAt(a.x, a.y) == l.regionA
        val pads = if (fromA) l.padsB else l.padsA
        val (cx, cy) = if (fromA) l.bx to l.by else l.ax to l.ay
        val (x, y) = freeSpot(pads, cx, cy, slot)
        a.x = x; a.y = y
        a.brain?.resetNav()
        a.dragging?.let { d -> d.x = x; d.y = y + 0.4f }
    }

    /** A spot to come out at: on the pad if there's room, else on the floor beside it. */
    private fun freeSpot(pads: List<Int>, cx: Float, cy: Float, slot: Int): Pair<Float, Float> {
        val spots = (pads.map { it % map.w + 0.5f to it / map.w + 0.5f }.sortedBy { dist2(it.first, it.second, cx, cy) } +
            ringAround(cx, cy))
        val taken = w.actors.filter { it.alive }.map { it.x to it.y }
        var skip = slot
        for ((x, y) in spots) {
            if (map.blocks(floor(x).toInt(), floor(y).toInt(), Block.MOVE)) continue
            if (taken.any { dist(it.first, it.second, x, y) < 0.6f }) continue
            if (skip-- > 0) continue
            return x to y
        }
        return cx to cy
    }

    private fun ringAround(cx: Float, cy: Float): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        for (r in 1..3) for (dy in -r..r) for (dx in -r..r) if (kotlin.math.abs(dx) == r || kotlin.math.abs(dy) == r)
            out.add(floor(cx) + dx + 0.5f to floor(cy) + dy + 0.5f)
        return out
    }

    /** The link whose pad you're standing on, if any. */
    fun linkUnder(x: Float, y: Float): Link? {
        val i = map.index(x, y)
        return links.firstOrNull { i in it.padsA || i in it.padsB }
    }

    fun update(dt: Float) {
        fade = kotlin.math.max(0f, fade - dt * 1.6f)
        if (!multi) return
        val p = w.player
        val l = if (p.alive && !p.downed && !p.boarded) linkUnder(p.x, p.y) else null
        if (l !== onLink) {
            progress = 0f
            if (l != null && !l.open && l.lockedText.isNotEmpty()) w.toast(l.lockedText)
            else if (l != null) w.facility.whyNot(l)?.let { w.toast(it) }
        }
        onLink = l
        // Standing still: how far you actually moved this frame (a ride or a respawn doesn't count).
        val moved = dist(p.x, p.y, lastX, lastY) / kotlin.math.max(dt, 1e-4f)
        lastX = p.x; lastY = p.y
        // Off a ride you're standing on the far pad: step off it before it'll take you again.
        if (l !== arrival) armed = true
        if (l == null || !armed || !l.open || !w.facility.mayRide(l, p) || moved > 0.6f) { progress = kotlin.math.max(0f, progress - dt * 2f); return }
        if (progress == 0f) w.sound(SoundId.LIFT, p.x, p.y, 0.7f)
        progress += dt / RIDE_TIME
        if (progress < 1f) return
        progress = 0f
        ride(l)
    }

    /** You go, and the squadmates near you (and any you're dragging) come with you. */
    private fun ride(l: Link) {
        val p = w.player
        val near = w.squadmates().filter { it !== p && it.active && !it.downed && it !== w.ops.hostageGuard &&
            same(it.x, it.y, p.x, p.y) && dist(it.x, it.y, p.x, p.y) < COME_ALONG }
        val hostage = w.ops.hostage?.takeIf { it.alive && it.brain is EscortBrain && dist(it.x, it.y, p.x, p.y) < COME_ALONG }
        carry(p, l)
        lastX = p.x; lastY = p.y
        armed = false
        arrival = l
        near.forEachIndexed { k, m -> carry(m, l, k + 1) }
        hostage?.let { carry(it, l, near.size + 1) }
        fade = 1f
        rides++
        onLink = linkUnder(p.x, p.y)
        name(p.x, p.y)?.let { w.toast(it) }
    }

    companion object {
        private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        /** Seconds standing still on a pad before it takes you. */
        const val RIDE_TIME = 1.2f
        /** Squadmates this close come along with you. */
        const val COME_ALONG = 7f
    }
}
