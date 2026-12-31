package com.breachline.game.core

import kotlin.math.atan2
import kotlin.random.Random

/**
 * A spot a guard can be posted to, in map tiles, and the place he keeps an eye on from there (a door, the
 * gate, the road in); no look spot means he just looks about.
 */
class Post(val x: Int, val y: Int, val lookX: Int = -1, val lookY: Int = -1)

/**
 * One job the guards of a mission do every time: what they guard ([name]), who does it, how many, and
 * the spots they can be posted to. Each run takes [min] to [max] of the [posts], so the ledger is always
 * guarded, but not always by the same number of men or from the same corner of the room.
 *  - [alt]: now and then one of them carries this instead (a shotgun in place of a rifle).
 *  - [pairs]: two of them stand together, chatting (and one notices when the other goes missing).
 *  - [barracks]: off-duty men. At a change of shift one of them goes out to take over a post, and the
 *    man he relieves comes back here.
 */
class Duty(
    val name: String,
    val kind: SpawnKind,
    val min: Int,
    val max: Int,
    val posts: List<Post>,
    val alt: SpawnKind? = null,
    val pairs: Boolean = false,
    val barracks: Boolean = false,
)

/** A round a guard walks, over and over (in tiles). A [SpawnKind.HANDLER] walks it with his dog. */
class Patrol(val name: String, val points: List<Pair<Int, Int>>, val kind: SpawnKind = SpawnKind.RIFLEMAN)

/** One guard as placed for this run: where, what he is, and how he spends the time until something happens. */
class PlannedGuard(
    val spawn: Spawn,
    /** The round he walks, in world units, or null to keep to his post. */
    val route: List<Pair<Float, Float>>? = null,
    /** The way he faces on watch (radians), or null to look about. */
    val watch: Float? = null,
    /** The other half of a pair (an index into the plan), or -1. */
    val partner: Int = -1,
    val duty: String = "",
    val barracks: Boolean = false,
    /** Wanders a little round his post (the old maps' guards). */
    val wanders: Boolean = false,
)

/**
 * Where the guards are this time. On a mission with [Level.duties], each duty takes some of its posts,
 * chosen by the mission's seed, and a few of the [Level.patrols] are walked (each starting somewhere along
 * it, either way round): every run is different, but every guard is guarding something. Other missions
 * keep the guards marked on their map.
 */
object Guards {
    fun plan(level: Level, map: GameMap, rnd: Random): List<PlannedGuard> =
        if (level.duties.isEmpty()) fromMap(level, map) else fromDuties(level, map, rnd)

    /** The old way: the guards marked on the map; each route goes to the guard nearest its start. */
    private fun fromMap(level: Level, map: GameMap): List<PlannedGuard> {
        val routes = HashMap<Int, List<Pair<Float, Float>>>()
        for (r in level.routes) {
            val (sx, sy) = r.first()
            val best = map.enemySpawns.indices.filter { it !in routes && map.enemySpawns[it].kind != SpawnKind.SNIPER }
                .minByOrNull { dist2(map.enemySpawns[it].x, map.enemySpawns[it].y, sx + 0.5f, sy + 0.5f) } ?: continue
            routes[best] = r.map { (x, y) -> x + 0.5f to y + 0.5f }
        }
        return map.enemySpawns.mapIndexed { i, s ->
            val route = if (s.kind == SpawnKind.BODYGUARD) null else routes[i]
            PlannedGuard(s, route, wanders = s.kind != SpawnKind.HEAVY && route == null && i % 2 == 0 && s.kind != SpawnKind.BODYGUARD)
        }
    }

    private fun fromDuties(level: Level, map: GameMap, rnd: Random): List<PlannedGuard> {
        val out = ArrayList<PlannedGuard>()
        for (d in level.duties) {
            val n = if (d.max > d.min) d.min + rnd.nextInt(d.max - d.min + 1) else d.min
            val posts = d.posts.shuffled(rnd)
            var k = 0
            var placed = 0
            while (placed < n && k < posts.size) {
                val p = posts[k++]
                val kind = if (d.alt != null && rnd.nextFloat() < 0.3f) d.alt else d.kind
                val x = p.x + 0.5f
                val y = p.y + 0.5f
                val watch = if (p.lookX >= 0) atan2(p.lookY + 0.5f - y, p.lookX + 0.5f - x) else null
                // A pair: the second man stands beside the first, the two of them facing each other.
                val buddy = if (d.pairs && n - placed >= 2) besideOf(map, p.x, p.y, rnd) else null
                if (buddy != null) {
                    val (bx, by) = buddy
                    val i = out.size
                    out += PlannedGuard(Spawn(x, y, kind), watch = atan2(by - y, bx - x), partner = i + 1, duty = d.name, barracks = d.barracks)
                    out += PlannedGuard(Spawn(bx, by, d.kind), watch = atan2(y - by, x - bx), partner = i, duty = d.name, barracks = d.barracks)
                    placed += 2
                } else {
                    out += PlannedGuard(Spawn(x, y, kind), watch = watch, duty = d.name, barracks = d.barracks)
                    placed++
                }
            }
        }
        // The rounds: the dog handlers take two of the dog rounds; riflemen walk a few of the others.
        val dogs = level.patrols.filter { it.kind == SpawnKind.HANDLER }.shuffled(rnd).take(level.dogPatrols)
        val walkers = level.patrols.filter { it.kind != SpawnKind.HANDLER }.shuffled(rnd)
            .take(level.footPatrols.first + rnd.nextInt(level.footPatrols.last - level.footPatrols.first + 1))
        for (p in dogs + walkers) {
            val pts = p.points.map { (x, y) -> x + 0.5f to y + 0.5f }.let { if (rnd.nextBoolean()) it.reversed() else it }
            val start = rnd.nextInt(pts.size)
            val route = pts.drop(start) + pts.take(start)
            val (sx, sy) = route.first()
            out += PlannedGuard(Spawn(sx, sy, p.kind), route = route, duty = p.name)
        }
        return out
    }

    /** A free floor tile next to (x, y) for the second man of a pair, or null. */
    private fun besideOf(map: GameMap, x: Int, y: Int, rnd: Random): Pair<Float, Float>? {
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled(rnd)
        for ((dx, dy) in dirs) {
            val tx = x + dx
            val ty = y + dy
            if (map.inBounds(tx, ty) && map.walkable(tx, ty)) return tx + 0.5f to ty + 0.5f
        }
        return null
    }
}
