package com.breachline.game.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A loose object with real weight: it slides when pushed, bounces off walls, and reacts to what
 * happens to it. A fuel barrel leaks when shot, catches fire and explodes; a gas cylinder shot through
 * the valve takes off like a rocket; a wooden box splinters and burns.
 */
class Prop(val kind: PropKind, var x: Float, var y: Float) {
    var vx = 0f
    var vy = 0f
    var rot = 0f
    var spin = 0f
    val radius = when (kind) { PropKind.BARREL -> 0.3f; PropKind.GAS -> 0.17f; PropKind.BOX -> 0.3f }
    val mass = when (kind) { PropKind.BARREL -> 45f; PropKind.GAS -> 10f; PropKind.BOX -> 12f }
    var hp = when (kind) { PropKind.BARREL -> 40f; PropKind.GAS -> 12f; PropKind.BOX -> 45f }
    var alive = true
    /** On fire: barrels and cylinders heat up and blow, boxes burn away. */
    var burning = false
    /** 0..1: at 1 a barrel or cylinder explodes. */
    var heat = 0f
    /** Seconds of fuel still running out of bullet holes. */
    var leak = 0f
    /** Seconds of thrust left once a cylinder's valve is shot off. */
    var rocket = 0f
    var rocketDir = 0f
    /** Whoever last hit it, so its explosion is credited to them. */
    var lastHitBy: Actor? = null
    var bounceCd = 0f
    var hissCd = 0f
}

/**
 * The game's chemistry and physics: what burns, what floats, what breaks and what blows up, and how
 * things push each other around. It runs on the tile grid:
 *  - fuel: what a tile itself can burn (grass, dry scrub, wood, carpet, crates, doors);
 *  - oil: fuel spilled on top (from barrels or an incendiary), which catches at once and spreads fast;
 *  - fire: how hard a tile is burning. Fire spreads to neighbours that have something to burn, never
 *    over sand, stone or water, and burns things out (crates collapse, doors fall, scrub turns to ash).
 * Water puts out fire and anyone burning. Explosions throw people, bodies and props, smash glass and
 * crates, blow doors in and set off other barrels, so one shot can start a chain.
 */
class Chem(private val w: World) {
    private val map = w.map
    private val n = map.w * map.h
    val fuel = FloatArray(n)
    val oil = FloatArray(n)
    val fire = FloatArray(n)
    /** 0..1 how charred a tile is (drawn darker). */
    val burnt = FloatArray(n)
    /** Health of each solid crate or desk (negative = can't be broken, like a marble counter). */
    val crateHp = FloatArray(n)
    val props = ArrayList<Prop>()
    val smokes = ArrayList<Smoke>()
    val decoys = ArrayList<Decoy>()
    /** How many tiles are on fire (0 skips the fire pass). */
    var burningTiles = 0
        private set
    private var tick = 0f
    private var crackleCd = 0f

    init {
        for (i in 0 until n) {
            val t = map.tiles[i]
            fuel[i] = baseFuel(t, map.underlay[i])
            crateHp[i] = if (t == Tile.CRATE) (if (map.underlay[i] == Tile.MARBLE) -1f else 140f) else 0f
        }
        for (i in map.oilSpawns) oil[i] = 1f
        for (s in map.propSpawns) props.add(Prop(s.kind, s.x, s.y).apply { rot = w.rnd.nextFloat() * TAU })
    }

    private fun baseFuel(t: Tile, under: Tile) = when (t) {
        Tile.GRASS -> 0.8f
        Tile.HEDGE -> 1.6f
        Tile.WOOD -> 0.5f
        Tile.CARPET -> 0.5f
        Tile.CRATE -> if (under == Tile.MARBLE) 0f else 1.5f
        Tile.DOOR -> 1.4f
        else -> 0f
    }

    /** After a tile is put back from a checkpoint: what it can burn, and whether it's still a crate. */
    fun resetTile(i: Int) {
        val t = map.tiles[i]
        fuel[i] = baseFuel(t, map.underlay[i])
        if (t != Tile.CRATE) crateHp[i] = 0f
        if (t != Tile.HEDGE && map.underlay[i] == Tile.HEDGE) map.underlay[i] = t
    }

    /** How readily a tile catches from a burning neighbour, per second. */
    private fun flammability(i: Int): Float {
        if (oil[i] > 0.05f) return 9f
        if (fuel[i] <= 0f) return 0f
        return when (map.tiles[i]) {
            Tile.GRASS -> 0.45f
            Tile.HEDGE -> 0.7f
            Tile.CRATE -> 0.3f
            Tile.DOOR -> 0.25f
            Tile.CARPET -> 0.14f
            Tile.WOOD -> 0.09f
            else -> 0.1f
        }
    }

    fun wet(i: Int) = map.tiles[i] == Tile.PUDDLE

    fun fireAtIndex(i: Int) = fire[i]

    /** Fire at a world position (0..1). */
    fun fireAt(x: Float, y: Float): Float {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        return if (map.inBounds(tx, ty)) fire[ty * map.w + tx] else 0f
    }

    /** Lights a tile if there's anything there to burn. */
    fun ignite(i: Int, strength: Float = 0.35f): Boolean {
        if (i !in 0 until n || wet(i) || (fuel[i] <= 0f && oil[i] <= 0.02f)) return false
        if (fire[i] <= 0f) {
            burningTiles++
            if (crackleCd <= 0f) {
                w.sound(SoundId.IGNITE, i % map.w + 0.5f, i / map.w + 0.5f, 0.6f)
                crackleCd = 0.4f
            }
        }
        fire[i] = max(fire[i], strength)
        return true
    }

    fun igniteAt(x: Float, y: Float, strength: Float = 0.35f) {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        if (map.inBounds(tx, ty)) ignite(ty * map.w + tx, strength)
    }

    /** Spills fuel around a point (not through walls). */
    fun spill(x: Float, y: Float, radius: Float, amount: Float) {
        val r = radius.toInt() + 1
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        for (ty in cy - r..cy + r) for (tx in cx - r..cx + r) {
            if (!map.inBounds(tx, ty) || map.tile(tx, ty).blocksMove && map.tile(tx, ty) != Tile.DOOR) continue
            val d = dist(x, y, tx + 0.5f, ty + 0.5f)
            if (d > radius + 0.3f || !map.lineClear(x, y, tx + 0.5f, ty + 0.5f, Block.MOVE) && d > 0.8f) continue
            val i = ty * map.w + tx
            if (!wet(i)) oil[i] = min(1f, oil[i] + amount * (1f - d / (radius + 0.6f)))
        }
    }

    // ------------------------------------------------------------------ update

    fun update(dt: Float) {
        crackleCd -= dt
        updateProps(dt)
        updateActorsOnFire(dt)
        tick += dt
        if (tick >= 0.1f) {
            updateFire(tick)
            tick = 0f
        }
        smokes.removeAll { it.life -= dt; it.life <= 0f }
        val it = decoys.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.life -= dt
            d.next -= dt
            if (d.next <= 0f) {
                d.next = 0.25f + w.rnd.nextFloat() * 0.9f
                w.sound(SoundId.SHOT_RIFLE, d.x, d.y, 0.45f)
                w.emitNoise(d.x, d.y, 16f, NoiseKind.SHOT, d.owner)
            }
            if (d.life <= 0f) it.remove()
        }
    }

    private fun updateFire(step: Float) {
        if (burningTiles == 0) return
        var count = 0
        val mw = map.w
        for (i in 0 until n) {
            val f = fire[i]
            map.hazard[i] = f > 0.1f || w.power.shocking[i]
            if (f <= 0f) continue
            if (wet(i)) { fire[i] = 0f; continue }
            // Spilled fuel burns off first and hot; the tile's own fuel slower.
            if (oil[i] > 0f) oil[i] = max(0f, oil[i] - 0.16f * step)
            else fuel[i] = max(0f, fuel[i] - 0.11f * step)
            burnt[i] = min(1f, burnt[i] + 0.25f * step)
            val target = min(1f, oil[i] * 3f + fuel[i] * 1.2f + 0.15f)
            fire[i] = lerp(f, target, min(1f, step * 2f))
            if (oil[i] <= 0f && fuel[i] <= 0f) {
                fire[i] = 0f
                burntOut(i)
                continue
            }
            count++
            val x = i % mw
            val y = i / mw
            for (k in 0 until 8) {
                val nx = x + NX[k]
                val ny = y + NY[k]
                if (!map.inBounds(nx, ny)) continue
                val j = ny * mw + nx
                if (fire[j] > 0f || wet(j)) continue
                val fl = flammability(j)
                if (fl <= 0f) continue
                val diag = if (k >= 4) 0.5f else 1f
                if (w.rnd.nextFloat() < step * fire[i] * fl * diag) ignite(j, 0.25f)
            }
            // Smoke and embers.
            if (w.rnd.nextFloat() < step * fire[i] * 0.6f && w.particles.size < 300) {
                w.particles.add(Particle(x + w.rnd.nextFloat(), y + w.rnd.nextFloat(), (w.rnd.nextFloat() - 0.5f) * 0.4f,
                    -0.3f - w.rnd.nextFloat() * 0.4f, 2.4f + w.rnd.nextFloat() * 1.5f, PKind.SMOKE, 0.35f + w.rnd.nextFloat() * 0.3f))
            }
            if (w.rnd.nextFloat() < step * fire[i] * 3f && w.particles.size < 450) {
                w.particles.add(Particle(x + w.rnd.nextFloat(), y + w.rnd.nextFloat(), (w.rnd.nextFloat() - 0.5f) * 1.2f,
                    -0.6f - w.rnd.nextFloat(), 0.7f + w.rnd.nextFloat() * 0.5f, PKind.EMBER, 0.04f))
            }
        }
        burningTiles = count
        if (count > 0 && crackleCd <= 0f) {
            // The roar of the nearest fire.
            var best = -1
            var bd = 1e9f
            for (i in 0 until n) if (fire[i] > 0.2f) {
                val d = dist2(i % mw + 0.5f, i / mw + 0.5f, w.player.x, w.player.y)
                if (d < bd) { bd = d; best = i }
            }
            if (best >= 0) w.sound(SoundId.IGNITE, best % mw + 0.5f, best / mw + 0.5f, 0.25f)
            crackleCd = 0.9f
        }
    }

    /** What's left once a tile has burned out. */
    private fun burntOut(i: Int) {
        val x = i % map.w
        val y = i / map.w
        when (map.tiles[i]) {
            Tile.CRATE -> {
                crateHp[i] = 0f
                map.setTile(x, y, map.underlay[i])
                w.decals.add(Decal(x + 0.5f, y + 0.5f, w.rnd.nextFloat() * TAU, DecalKind.SCORCH, 0.9f))
                w.pathsChanged()
            }
            Tile.HEDGE -> {
                map.underlay[i] = when (map.theme) { Theme.DESERT -> Tile.SAND; Theme.SNOW -> Tile.SNOW; else -> Tile.GRASS }
                map.setTile(x, y, map.underlay[i])
                w.pathsChanged()
            }
            Tile.DOOR -> map.door(x, y)?.let { if (!it.destroyed) { it.destroyed = true; w.pathsChanged() } }
            else -> {}
        }
    }

    private fun updateActorsOnFire(dt: Float) {
        for (a in w.actors) {
            if (!a.alive) { a.burning = 0f; continue }
            val i = map.index(a.x, a.y)
            if (i !in 0 until n) continue
            if (wet(i)) {
                if (a.burning > 0f) {
                    a.burning = 0f
                    w.sound(SoundId.SIZZLE, a.x, a.y, 0.6f)
                    repeat(6) { w.particles.add(Particle(a.x, a.y, (w.rnd.nextFloat() - 0.5f) * 1.5f, (w.rnd.nextFloat() - 0.5f) * 1.5f, 1.2f, PKind.SMOKE, 0.3f)) }
                }
                continue
            }
            if (fire[i] > 0.2f && a.burning < 2.5f) {
                if (a.burning <= 0f) a.burnedBy = null
                a.burning = 3.5f
            }
            if (a.burning > 0f) {
                a.burning -= dt
                w.applyDamage(a, (if (fire[i] > 0.2f) 22f else 11f) * dt, a.burnedBy, 0f, 0f, quiet = true)
                // A burning man sets dry things alight as he runs.
                if (w.rnd.nextFloat() < dt * 1.5f) ignite(i, 0.2f)
                if (w.rnd.nextFloat() < dt * 14f) w.particles.add(Particle(a.x + (w.rnd.nextFloat() - 0.5f) * 0.4f,
                    a.y + (w.rnd.nextFloat() - 0.5f) * 0.4f, 0f, -0.8f, 0.4f, PKind.FIRE, 0.18f))
            }
        }
    }

    // ------------------------------------------------------------------ props

    private fun updateProps(dt: Float) {
        val dead = ArrayList<Prop>()
        for (p in props) {
            if (!p.alive) continue
            p.bounceCd -= dt
            p.hissCd -= dt
            if (p.rocket > 0f) {
                p.rocket -= dt
                p.rocketDir += (w.rnd.nextFloat() - 0.5f) * 5f * dt
                p.vx += cos(p.rocketDir) * 26f * dt
                p.vy += sin(p.rocketDir) * 26f * dt
                p.spin = 14f
                if (p.hissCd <= 0f) { w.sound(SoundId.HISS, p.x, p.y, 0.8f); p.hissCd = 0.35f }
                if (w.particles.size < 450) w.particles.add(Particle(p.x - cos(p.rocketDir) * 0.2f, p.y - sin(p.rocketDir) * 0.2f,
                    -cos(p.rocketDir) * 2f, -sin(p.rocketDir) * 2f, 0.9f, PKind.SMOKE, 0.15f))
                if (p.rocket <= 0f) { dead.add(p); continue }
            }
            moveProp(p, dt)
            val i = map.index(p.x, p.y)
            val onFire = i in 0 until n && fire[i] > 0.2f
            if (onFire && p.kind != PropKind.GAS || onFire && p.rocket <= 0f) p.burning = true
            if (i in 0 until n && wet(i) && p.burning && p.kind == PropKind.BOX) p.burning = false
            if (p.leak > 0f) {
                p.leak -= dt
                if (i in 0 until n && !wet(i)) oil[i] = min(1f, oil[i] + dt * 0.7f)
                if (onFire) ignite(i, 0.5f)
            }
            if (p.burning) {
                when (p.kind) {
                    PropKind.BARREL -> p.heat += dt / 2.6f
                    PropKind.GAS -> p.heat += dt / 1.8f
                    PropKind.BOX -> {
                        p.hp -= 7f * dt
                        if (i in 0 until n) { fuel[i] = max(fuel[i], 0.4f); ignite(i, 0.4f) }
                    }
                }
                if (w.rnd.nextFloat() < dt * 10f) w.particles.add(Particle(p.x + (w.rnd.nextFloat() - 0.5f) * 0.3f,
                    p.y + (w.rnd.nextFloat() - 0.5f) * 0.3f, 0f, -0.6f, 0.45f, PKind.FIRE, 0.2f))
            }
            if (p.heat >= 1f || (p.kind != PropKind.BOX && p.hp <= 0f)) dead.add(p)
            else if (p.kind == PropKind.BOX && p.hp <= 0f) dead.add(p)
        }
        collideProps()
        for (p in dead) destroy(p)
        props.removeAll { !it.alive }
    }

    private fun moveProp(p: Prop, dt: Float) {
        val sp = hypot(p.vx, p.vy)
        if (sp < 0.01f && p.rocket <= 0f) { p.vx = 0f; p.vy = 0f; return }
        // Several small steps so a fast cylinder can't pass through a wall.
        val steps = max(1, (sp * dt / 0.12f).toInt() + 1)
        val h = dt / steps
        repeat(steps) {
            p.x += p.vx * h
            p.y += p.vy * h
            val ox = p.x
            val oy = p.y
            pushOutCircle(p)
            val nx = p.x - ox
            val ny = p.y - oy
            val nl = hypot(nx, ny)
            if (nl > 1e-5f) {
                // Bounce off the wall it hit.
                val ux = nx / nl
                val uy = ny / nl
                val vn = p.vx * ux + p.vy * uy
                if (vn < 0f) {
                    val e = if (p.kind == PropKind.GAS) 0.55f else 0.3f
                    p.vx -= (1f + e) * vn * ux
                    p.vy -= (1f + e) * vn * uy
                    if (-vn > 2f && p.bounceCd <= 0f) {
                        w.sound(if (p.kind == PropKind.BOX) SoundId.DOOR_KICK else SoundId.CLANG, p.x, p.y, min(1f, -vn / 8f))
                        p.bounceCd = 0.15f
                    }
                    if (p.rocket > 0f) p.rocketDir = atan2(p.vy, p.vx)
                }
            }
        }
        p.rot += p.spin * dt
        val friction = if (p.rocket > 0f) 0.6f else when (p.kind) { PropKind.BARREL -> 2.2f; PropKind.GAS -> 1.4f; PropKind.BOX -> 4f }
        val f = 1f - min(1f, friction * dt)
        p.vx *= f; p.vy *= f; p.spin *= f
    }

    private fun pushOutCircle(p: Prop) {
        val r = p.radius
        for (ty in floor(p.y - r).toInt()..floor(p.y + r).toInt()) for (tx in floor(p.x - r).toInt()..floor(p.x + r).toInt()) {
            if (!map.blocks(tx, ty, Block.MOVE)) continue
            val cx = clamp(p.x, tx.toFloat(), tx + 1f)
            val cy = clamp(p.y, ty.toFloat(), ty + 1f)
            val dx = p.x - cx
            val dy = p.y - cy
            val d2 = dx * dx + dy * dy
            if (d2 >= r * r) continue
            if (d2 > 1e-8f) {
                val d = sqrt(d2)
                p.x += dx / d * (r - d); p.y += dy / d * (r - d)
            } else {
                val l = p.x - tx; val rr = tx + 1 - p.x; val u = p.y - ty; val dn = ty + 1 - p.y
                val m = min(min(l, rr), min(u, dn))
                when (m) { l -> p.x = tx - r; rr -> p.x = tx + 1 + r; u -> p.y = ty - r; else -> p.y = ty + 1 + r }
            }
        }
    }

    /** Props bump into each other and into people (people are heavier and push them along). */
    private fun collideProps() {
        for (i in props.indices) {
            val a = props[i]
            if (!a.alive) continue
            for (j in i + 1 until props.size) {
                val b = props[j]
                if (!b.alive) continue
                resolve(a.x, a.y, a.radius, a.mass, b.x, b.y, b.radius, b.mass) { ax, ay, bx, by, nx, ny ->
                    a.x += ax; a.y += ay; b.x += bx; b.y += by
                    val rel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
                    if (rel < 0f) {
                        val imp = -1.3f * rel / (1f / a.mass + 1f / b.mass)
                        a.vx -= imp / a.mass * nx; a.vy -= imp / a.mass * ny
                        b.vx += imp / b.mass * nx; b.vy += imp / b.mass * ny
                        if (-rel > 3f) w.sound(SoundId.CLANG, b.x, b.y, min(1f, -rel / 10f))
                    }
                }
            }
            for (t in w.actors) {
                if (!t.alive || t.boarded) continue
                resolve(a.x, a.y, a.radius, a.mass, t.x, t.y, t.radius, ACTOR_MASS) { ax, ay, bx, by, nx, ny ->
                    // Hit by something flying: it hurts and knocks you back.
                    val rel = (a.vx - t.kvx) * nx + (a.vy - t.kvy) * ny
                    if (rel > 5f) {
                        w.applyDamage(t, (rel - 4f) * 5f, a.lastHitBy, nx, ny)
                        t.kvx += nx * rel * 0.4f; t.kvy += ny * rel * 0.4f
                        a.vx *= 0.3f; a.vy *= 0.3f
                    } else {
                        // Walking into it shoves it along.
                        a.vx += ax * 30f
                        a.vy += ay * 30f
                    }
                    a.x += ax; a.y += ay
                    t.x += bx; t.y += by
                    w.pushOut(t)
                }
            }
        }
    }

    private inline fun resolve(ax: Float, ay: Float, ar: Float, am: Float, bx: Float, by: Float, br: Float, bm: Float,
                               f: (Float, Float, Float, Float, Float, Float) -> Unit) {
        val dx = bx - ax
        val dy = by - ay
        val min = ar + br
        val d2 = dx * dx + dy * dy
        if (d2 >= min * min || d2 < 1e-8f) return
        val d = sqrt(d2)
        val nx = dx / d
        val ny = dy / d
        val pen = min - d
        val ka = bm / (am + bm)
        val kb = am / (am + bm)
        f(-nx * pen * ka, -ny * pen * ka, nx * pen * kb, ny * pen * kb, nx, ny)
    }

    /** A bullet (or blast) hits a prop. */
    fun hitProp(p: Prop, dmg: Float, dx: Float, dy: Float, src: Actor?, bullet: Boolean) {
        if (!p.alive) return
        p.lastHitBy = src ?: p.lastHitBy
        val impulse = if (bullet) 9f else dmg * 0.6f
        p.vx += dx * impulse / p.mass * 6f
        p.vy += dy * impulse / p.mass * 6f
        p.spin += (w.rnd.nextFloat() - 0.5f) * impulse / p.mass * 20f
        when (p.kind) {
            PropKind.BARREL -> {
                p.hp -= dmg * (if (bullet) 0.35f else 1f)
                w.sound(SoundId.CLANG, p.x, p.y, 0.8f)
                if (bullet) {
                    p.leak = min(8f, p.leak + 3f)
                    if (w.rnd.nextFloat() < 0.14f) p.burning = true
                } else if (dmg > 20f) p.burning = true
            }
            PropKind.GAS -> {
                if (bullet && p.rocket <= 0f) {
                    // The valve snaps off and it takes off, roughly the way it was hit.
                    p.rocket = 1.4f + w.rnd.nextFloat() * 0.6f
                    p.rocketDir = atan2(dy, dx) + (w.rnd.nextFloat() - 0.5f) * 1.4f
                    w.sound(SoundId.HISS, p.x, p.y)
                } else if (!bullet) p.hp -= dmg
            }
            PropKind.BOX -> {
                p.hp -= dmg
                repeat(3) { splinter(p.x, p.y) }
                w.sound(SoundId.HIT, p.x, p.y, 0.4f)
            }
        }
    }

    private fun destroy(p: Prop) {
        if (!p.alive) return
        p.alive = false
        when (p.kind) {
            PropKind.BARREL -> {
                spill(p.x, p.y, 1.8f, 0.9f)
                explode(p.x, p.y, 4.5f, 150f, p.lastHitBy, fireRadius = 2f)
            }
            PropKind.GAS -> explode(p.x, p.y, 3.4f, 120f, p.lastHitBy, fireRadius = 0.8f)
            PropKind.BOX -> {
                w.sound(SoundId.WOOD_BREAK, p.x, p.y, 0.8f)
                repeat(10) { splinter(p.x, p.y) }
                w.decals.add(Decal(p.x, p.y, w.rnd.nextFloat() * TAU, DecalKind.SPLINTERS, 0.7f))
                w.emitNoise(p.x, p.y, 7f, NoiseKind.KICK, p.lastHitBy)
            }
        }
    }

    fun splinter(x: Float, y: Float) {
        val a = w.rnd.nextFloat() * TAU
        val s = 1.5f + w.rnd.nextFloat() * 3f
        w.particles.add(Particle(x, y, cos(a) * s, sin(a) * s, 0.5f + w.rnd.nextFloat() * 0.3f, PKind.SPLINTER, 0.07f,
            w.rnd.nextFloat() * TAU, (w.rnd.nextFloat() - 0.5f) * 30f))
    }

    // ------------------------------------------------------------------ breaking things

    /** Breaks a window: glass everywhere, a noise guards will come to check, and a way through. */
    fun shatter(x: Int, y: Int) {
        if (map.tile(x, y) != Tile.WINDOW) return
        map.setTile(x, y, Tile.SHATTERED)
        val cx = x + 0.5f
        val cy = y + 0.5f
        w.sound(SoundId.GLASS, cx, cy)
        w.emitNoise(cx, cy, 12f, NoiseKind.KICK, null)
        repeat(12) {
            val a = w.rnd.nextFloat() * TAU
            val s = 1f + w.rnd.nextFloat() * 3f
            w.particles.add(Particle(cx, cy, cos(a) * s, sin(a) * s, 0.5f, PKind.GLASS, 0.05f, w.rnd.nextFloat() * TAU, 20f))
        }
        for ((dx, dy) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) {
            if (map.tile(x + dx, y + dy).isFloor) w.decals.add(Decal(cx + dx * 0.6f, cy + dy * 0.6f, w.rnd.nextFloat() * TAU, DecalKind.GLASS, 0.6f))
        }
        w.pathsChanged()
    }

    /** Damages a solid crate or desk; enough and it falls apart. */
    fun damageCrate(x: Int, y: Int, dmg: Float, hx: Float, hy: Float) {
        if (map.tile(x, y) != Tile.CRATE) return
        val i = y * map.w + x
        if (crateHp[i] < 0f) return
        crateHp[i] -= dmg
        if (w.rnd.nextFloat() < 0.6f) splinter(hx, hy)
        if (crateHp[i] <= 0f) {
            crateHp[i] = 0f
            fuel[i] = baseFuel(map.underlay[i], map.underlay[i])
            map.setTile(x, y, map.underlay[i])
            w.sound(SoundId.WOOD_BREAK, x + 0.5f, y + 0.5f)
            w.emitNoise(x + 0.5f, y + 0.5f, 9f, NoiseKind.KICK, null)
            repeat(12) { splinter(x + 0.5f, y + 0.5f) }
            w.decals.add(Decal(x + 0.5f, y + 0.5f, w.rnd.nextFloat() * TAU, DecalKind.SPLINTERS, 1f))
            w.pathsChanged()
        }
    }

    /**
     * A blast at (x, y): hurts and throws everyone in sight of it, shoves props and bodies, sets off
     * other barrels, smashes glass and crates, blows doors in, and lights fuel within [fireRadius].
     */
    fun explode(x: Float, y: Float, radius: Float, damage: Float, owner: Actor?, fireRadius: Float = 0f) {
        w.sound(SoundId.EXPLOSION, x, y)
        w.emitNoise(x, y, 35f, NoiseKind.FLASH, owner)
        w.particles.add(Particle(x, y, 0f, 0f, 0.35f, PKind.FIRE, radius * 0.55f))
        repeat(18) {
            val a = w.rnd.nextFloat() * TAU
            val s = 4f + w.rnd.nextFloat() * 7f
            w.particles.add(Particle(x, y, cos(a) * s, sin(a) * s, 0.25f + w.rnd.nextFloat() * 0.25f, PKind.SPARK, 0.12f))
        }
        repeat(10) {
            w.particles.add(Particle(x + (w.rnd.nextFloat() - 0.5f), y + (w.rnd.nextFloat() - 0.5f),
                (w.rnd.nextFloat() - 0.5f) * 1.5f, (w.rnd.nextFloat() - 0.5f) * 1.5f, 2.5f + w.rnd.nextFloat() * 1.5f, PKind.SMOKE, 0.6f + w.rnd.nextFloat() * 0.5f))
        }
        w.decals.add(Decal(x, y, w.rnd.nextFloat() * TAU, DecalKind.SCORCH, radius * 0.25f))
        w.shakeIfNear(x, y, 0.7f)

        w.blastActive = true
        for (a in w.actors.toList()) {
            if (a.boarded) continue
            val d = dist(a.x, a.y, x, y)
            if (d > radius || !map.lineClear(x, y, a.x, a.y, Block.BULLET)) continue
            val k = 1f - d / radius
            val len = max(d, 0.05f)
            val nx = (a.x - x) / len
            val ny = (a.y - y) / len
            // Thrown off their feet: a hard shove that slides off.
            val shove = if (a.role == Role.HEAVY) 4f else 11f
            a.kvx += nx * shove * k
            a.kvy += ny * shove * k
            if (a.alive) {
                if (k > 0.5f) a.stunTimer = max(a.stunTimer, 0.6f * k)
                w.applyDamage(a, damage * k.pow(1.2f), owner, nx, ny)
            }
        }
        w.blastActive = false
        // Bodies on the floor get thrown too.
        for (dcl in w.decals) {
            if (dcl.kind != DecalKind.CORPSE) continue
            val d = dist(dcl.x, dcl.y, x, y)
            if (d > radius || d < 0.01f) continue
            val k = 1f - d / radius
            dcl.vx += (dcl.x - x) / d * 8f * k
            dcl.vy += (dcl.y - y) / d * 8f * k
        }
        for (p in props.toList()) {
            if (!p.alive) continue
            val d = dist(p.x, p.y, x, y)
            if (d > radius * 1.3f || d < 0.01f || !map.lineClear(x, y, p.x, p.y, Block.BULLET)) continue
            val k = 1f - d / (radius * 1.3f)
            val nx = (p.x - x) / d
            val ny = (p.y - y) / d
            p.vx += nx * 260f * k / p.mass
            p.vy += ny * 260f * k / p.mass
            p.spin += (w.rnd.nextFloat() - 0.5f) * 20f * k
            hitProp(p, damage * k, nx, ny, owner ?: p.lastHitBy, bullet = false)
            if (p.kind != PropKind.BOX && k > 0.45f) { p.heat = max(p.heat, 0.75f); p.burning = true }
        }
        val r = radius.toInt() + 1
        val cx = floor(x).toInt()
        val cy = floor(y).toInt()
        for (ty in cy - r..cy + r) for (tx in cx - r..cx + r) {
            if (!map.inBounds(tx, ty)) continue
            val d = dist(x, y, tx + 0.5f, ty + 0.5f)
            if (d > radius) continue
            val k = 1f - d / radius
            val t = map.tile(tx, ty)
            // The tile itself must be within reach of the blast, not behind a wall.
            val reach = map.castRay(x, y, (tx + 0.5f - x) / max(d, 0.01f), (ty + 0.5f - y) / max(d, 0.01f), d, Block.SIGHT)
            val exposed = reach >= d - 0.75f
            if (!exposed) continue
            when (t) {
                Tile.WINDOW -> if (k > 0.15f) shatter(tx, ty)
                Tile.CRATE -> damageCrate(tx, ty, 260f * k, tx + 0.5f, ty + 0.5f)
                // A blast right up against a thin wall knocks a hole in it.
                Tile.THIN_WALL -> if (k > 0.6f) w.breakWall(tx, ty)
                Tile.DOOR -> map.door(tx, ty)?.let { door ->
                    if (k > 0.55f) { door.destroyed = true; w.pathsChanged() }
                    else if (door.open < 1f) { door.opening = true; door.speed = 9f; door.swing = if (door.horizontal) (if (y < ty + 0.5f) 1f else -1f) else (if (x < tx + 0.5f) -1f else 1f) }
                }
                else -> {}
            }
            val i = ty * map.w + tx
            if (oil[i] > 0.05f) ignite(i, 0.8f)
            else if (d < fireRadius) ignite(i, 0.6f)
            else if (d < radius * 0.35f && fuel[i] > 0f && w.rnd.nextFloat() < 0.5f) ignite(i, 0.3f)
        }
        if (w.radioUp && w.map.radioX >= 0f && dist(x, y, w.map.radioX, w.map.radioY) < radius * 0.7f) w.cutRadio(owner)
        for (b in w.power.boxes) if (!b.broken && dist(x, y, b.x, b.y) < radius * 0.7f) w.power.cut(b, owner, smashed = true)
        w.convoy.blast(x, y, radius, damage)
        if (fireRadius > 0f) for (k in 0 until 14) {
            val a = w.rnd.nextFloat() * TAU
            val s = 2f + w.rnd.nextFloat() * 4f
            w.particles.add(Particle(x, y, cos(a) * s, sin(a) * s, 0.6f + w.rnd.nextFloat() * 0.5f, PKind.EMBER, 0.06f))
        }
    }

    /** Is the straight line from a to b hidden by smoke? */
    fun smokeBlocks(ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        if (smokes.isEmpty()) return false
        val dx = bx - ax
        val dy = by - ay
        val l2 = dx * dx + dy * dy
        for (s in smokes) {
            val r = s.radius * 0.85f
            if (r < 0.4f || s.density < 0.4f) continue
            val t = if (l2 < 1e-6f) 0f else clamp(((s.x - ax) * dx + (s.y - ay) * dy) / l2, 0f, 1f)
            if (dist2(ax + dx * t, ay + dy * t, s.x, s.y) < r * r) return true
        }
        return false
    }

    /** The nearest thing about to blow up within [range] of (x, y): a hot barrel or cylinder, or a runaway one. */
    fun danger(x: Float, y: Float, range: Float): Prop? =
        props.firstOrNull { it.alive && it.kind != PropKind.BOX && (it.heat > 0.25f || it.rocket > 0f) && dist(it.x, it.y, x, y) < range }

    companion object {
        const val ACTOR_MASS = 80f
        private val NX = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
        private val NY = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
    }
}
