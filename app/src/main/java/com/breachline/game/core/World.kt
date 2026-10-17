package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Phase { PLAYING, WON, LOST }

/** What the touch controls ask for this frame. */
class Input {
    var moveX = 0f
    var moveY = 0f
    var aimX = 0f
    var aimY = 0f
    /** 0..1 how far the aim stick is pushed. */
    var aimLen = 0f
    var crouch = false
    var reload = false
    var switchWeapon = false
    var flash = false
    /** A quick tap on the aim side: fire one shot where you're facing. */
    var tapFire = false

    fun clearEdges() {
        reload = false
        switchWeapon = false
        flash = false
        tapFire = false
    }
}

class Stats {
    var shots = 0
    var hits = 0
    var kills = 0
    var squadKills = 0
    var alerts = 0
}

class World(seed: Long = System.nanoTime()) {
    val map = GameMap(GameMap.KESTREL_EMBASSY)
    val rnd = Random(seed)
    val paths = Pathfinder(map)
    val actors = ArrayList<Actor>()
    val player: Actor
    val stats = Stats()

    var time = 0f
    var phase = Phase.PLAYING
    var phaseTime = 0f
    var intelTaken = false
    var flashbangs = 2

    // Feedback for the renderer / HUD.
    var shake = 0f
    var whiteout = 0f
    var damageDir = 0f
    var damageDirTimer = 0f
    var hitMarker = 0f
    /** True while the aim line is on a visible hostile (drives auto-fire and the red laser). */
    var onTarget = false

    val sounds = ArrayList<SoundEvent>()
    val tracers = ArrayList<Tracer>()
    val particles = ArrayList<Particle>()
    val ripples = ArrayList<Ripple>()
    val decals = ArrayList<Decal>()
    val grenades = ArrayList<Flashbang>()
    val toasts = ArrayList<Toast>()

    // Player vision.
    val visPoly = FloatArray((VIS_RAYS + 1) * 2)
    val nearPoly = FloatArray(NEAR_RAYS * 2)
    val lightPoly = FloatArray(LIGHT_RAYS * 2)
    var lightActive = false

    private val lastCallout = HashMap<Int, Float>()
    private var nextId = 0

    init {
        player = Actor(nextId++, Role.PLAYER, map.playerX, map.playerY, "GHOST")
        Arsenal.playerLoadout.forEach { player.weapons.add(WeaponState(it)) }
        actors.add(player)
        val names = listOf("ROOK", "VEGA")
        map.teammateSpawns.forEachIndexed { i, (x, y) ->
            val t = Actor(nextId++, Role.TEAMMATE, x, y, names.getOrElse(i) { "SQUAD-$i" })
            t.weapons.add(WeaponState(Arsenal.KESTREL_AR))
            t.brain = TeammateBrain(i)
            actors.add(t)
        }
        map.enemySpawns.forEachIndexed { i, s ->
            val role = if (s.kind == SpawnKind.SHOTGUNNER) Role.SHOTGUNNER else Role.RIFLEMAN
            val e = Actor(nextId++, role, s.x, s.y, "HOSTILE")
            e.weapons.add(WeaponState(if (role == Role.SHOTGUNNER) Arsenal.MAUL_8 else Arsenal.KESTREL_AR))
            e.facing = rnd.nextFloat() * TAU
            e.brain = EnemyBrain(s.x, s.y, patrols = i % 2 == 0)
            actors.add(e)
        }
        toast("Secure the intel on the top floor")
        computeVisibility()
    }

    val hostilesLeft get() = actors.count { it.alive && it.team == Team.HOSTILE }

    fun toast(text: String) {
        toasts.add(Toast(text))
        if (toasts.size > 3) toasts.removeAt(0)
    }

    fun callout(a: Actor, text: String, minGap: Float = 5f) {
        val last = lastCallout[a.id] ?: -99f
        if (time - last < minGap) return
        lastCallout[a.id] = time
        toast("${a.callsign}: $text")
    }

    fun sound(id: SoundId, x: Float, y: Float, volume: Float = 1f) {
        sounds.add(SoundEvent(id, x, y, volume))
    }

    // ------------------------------------------------------------------ update

    fun update(dt: Float, input: Input) {
        time += dt
        updateFx(dt)
        if (phase != Phase.PLAYING) {
            phaseTime += dt
            input.clearEdges()
            return
        }
        updatePlayer(dt, input)
        input.clearEdges()
        for (i in actors.indices) {
            val a = actors[i]
            if (a.alive && a !== player) a.brain?.update(this, a, dt)
        }
        for (a in actors) updateActor(a, dt)
        separate()
        for (d in map.doors) if (d.opening) {
            d.open = min(1f, d.open + d.speed * dt)
            if (d.open >= 1f) d.opening = false
        }
        updateGrenades(dt)
        computeVisibility()
        updateSeen(dt)
        checkObjectives()
    }

    private fun updatePlayer(dt: Float, input: Input) {
        val p = player
        if (!p.alive) return
        var mx = input.moveX
        var my = input.moveY
        val mlen = hypot(mx, my)
        if (mlen > 1f) { mx /= mlen; my /= mlen }
        val aiming = input.aimLen > 0.15f
        p.crouching = input.crouch
        p.sprinting = mlen > 0.9f && !aiming && !p.crouching
        var spd = 3.1f * p.weapon.spec.moveMul
        if (p.crouching) spd *= 0.5f else if (p.sprinting) spd *= 1.45f
        if (aiming && !p.crouching) spd *= 0.85f
        moveActor(p, mx * spd * dt, my * spd * dt)

        onTarget = false
        if (aiming) {
            var target = atan2(input.aimY, input.aimX)
            target += aimAssist(p, target)
            p.facing = turnTowards(p.facing, target, 18f * dt)
            onTarget = enemyOnAimLine(p)
            // Fire when the stick is pushed out, or automatically when the laser is on a hostile.
            if (onTarget || (input.aimLen >= FIRE_THRESHOLD && abs(angleDiff(p.facing, target)) < 0.6f)) tryFire(p)
        } else if (mlen > 0.2f) {
            p.facing = turnTowards(p.facing, atan2(my, mx), 9f * dt)
        }
        if (input.tapFire) {
            p.facing += aimAssist(p, p.facing) / 0.55f
            tryFire(p)
        }
        if (input.reload) startReload(p)
        if (input.switchWeapon) switchWeapon(p)
        if (input.flash) throwFlash(p)
    }

    private fun aimAssist(p: Actor, aim: Float): Float {
        var best = 0f
        var bestAbs = rad(9f)
        for (e in actors) {
            if (!e.alive || e.team == p.team || e.seen < 0.5f) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > p.weapon.spec.range) continue
            val diff = angleDiff(aim, atan2(e.y - p.y, e.x - p.x))
            if (abs(diff) < bestAbs) {
                bestAbs = abs(diff)
                best = diff
            }
        }
        return best * 0.55f
    }

    private fun enemyOnAimLine(p: Actor): Boolean {
        val range = p.weapon.spec.range
        for (e in actors) {
            if (!e.alive || e.team == p.team || e.seen < 0.5f) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > range) continue
            val off = abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x)))
            val allowed = atan2(e.radius + 0.2f, d) + rad(2f)
            if (off <= allowed && map.lineClear(p.x, p.y, e.x, e.y, Block.BULLET)) return true
        }
        return false
    }

    private fun updateActor(a: Actor, dt: Float) {
        a.cooldown -= dt
        a.bloom = max(0f, a.bloom - rad(14f) * dt)
        a.hitFlash = max(0f, a.hitFlash - dt)
        a.muzzleFlash = max(0f, a.muzzleFlash - dt)
        a.revealTimer = max(0f, a.revealTimer - dt)
        if (!a.alive) return
        a.stunTimer = max(0f, a.stunTimer - dt)
        a.timeSinceHit += dt
        if (a.team == Team.SQUAD && a.timeSinceHit > 4f) a.hp = min(a.maxHp, a.hp + 18f * dt)
        if (a.reloadTimer > 0f) {
            a.reloadTimer -= dt
            if (a.reloadTimer <= 0f) {
                val ws = a.weapon
                val take = min(ws.spec.magSize - ws.mag, ws.reserve)
                ws.mag += take
                ws.reserve -= take
            }
        }
        val moved = dist(a.lastX, a.lastY, a.x, a.y)
        a.lastX = a.x
        a.lastY = a.y
        val inst = if (dt > 0f) moved / dt else 0f
        a.speed = lerp(a.speed, inst, min(1f, dt * 12f))
        a.walkPhase += moved * 6.5f
        a.stepDist += moved
        val stride = if (a.sprinting) 1.3f else 0.95f
        if (a.stepDist > stride) {
            a.stepDist = 0f
            val radius = when {
                a.crouching -> 1.2f
                a.sprinting -> 9f
                a.speed < 1.8f -> 2.5f
                else -> 4.5f
            }
            emitNoise(a.x, a.y, radius, NoiseKind.STEP, a)
            if (a === player && !a.crouching) sound(SoundId.STEP, a.x, a.y, if (a.sprinting) 0.5f else 0.3f)
        }
    }

    private fun separate() {
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive) continue
            for (j in i + 1 until actors.size) {
                val b = actors[j]
                if (!b.alive) continue
                val dx = b.x - a.x
                val dy = b.y - a.y
                val min = a.radius + b.radius
                val d2 = dx * dx + dy * dy
                if (d2 < min * min && d2 > 1e-6f) {
                    val d = sqrt(d2)
                    val push = (min - d) * 0.5f
                    val nx = dx / d
                    val ny = dy / d
                    // The player is pushed less so the squad never shoves them around.
                    val wa = if (a === player) 0.2f else 1f
                    val wb = if (b === player) 0.2f else 1f
                    a.x -= nx * push * wa; a.y -= ny * push * wa
                    b.x += nx * push * wb; b.y += ny * push * wb
                    pushOut(a)
                    pushOut(b)
                }
            }
        }
    }

    // ------------------------------------------------------------------ movement

    fun moveActor(a: Actor, dx: Float, dy: Float) {
        val len = hypot(dx, dy)
        if (len < 1e-6f) return
        val probe = a.radius + 0.3f
        val tx = floor(a.x + dx / len * probe).toInt()
        val ty = floor(a.y + dy / len * probe).toInt()
        val door = map.door(tx, ty)
        if (door != null && door.blocksMove && !door.opening) openDoor(door, a)
        a.x += dx
        pushOut(a)
        a.y += dy
        pushOut(a)
    }

    fun openDoor(d: Door, a: Actor) {
        val kick = a.sprinting
        d.opening = true
        d.speed = if (kick) 7f else 1.6f
        d.swing = if (d.horizontal) (if (a.y < d.y + 0.5f) 1f else -1f) else (if (a.x < d.x + 0.5f) -1f else 1f)
        val cx = d.x + 0.5f
        val cy = d.y + 0.5f
        if (kick) {
            sound(SoundId.DOOR_KICK, cx, cy)
            emitNoise(cx, cy, 14f, NoiseKind.KICK, a)
            shakeIfNear(cx, cy, 0.12f)
        } else {
            sound(SoundId.DOOR_OPEN, cx, cy, 0.6f)
            emitNoise(cx, cy, 4f, NoiseKind.DOOR, a)
        }
    }

    fun pushOut(a: Actor) {
        val r = a.radius
        val minX = floor(a.x - r).toInt()
        val maxX = floor(a.x + r).toInt()
        val minY = floor(a.y - r).toInt()
        val maxY = floor(a.y + r).toInt()
        for (ty in minY..maxY) for (tx in minX..maxX) {
            if (!map.blocks(tx, ty, Block.MOVE)) continue
            val cx = clamp(a.x, tx.toFloat(), tx + 1f)
            val cy = clamp(a.y, ty.toFloat(), ty + 1f)
            val dx = a.x - cx
            val dy = a.y - cy
            val d2 = dx * dx + dy * dy
            if (d2 >= r * r) continue
            if (d2 > 1e-8f) {
                val d = sqrt(d2)
                a.x += dx / d * (r - d)
                a.y += dy / d * (r - d)
            } else {
                // Centre is inside the tile: leave along the shallowest side.
                val left = a.x - tx
                val right = tx + 1 - a.x
                val up = a.y - ty
                val down = ty + 1 - a.y
                val m = min(min(left, right), min(up, down))
                when (m) {
                    left -> a.x = tx - r
                    right -> a.x = tx + 1 + r
                    up -> a.y = ty - r
                    else -> a.y = ty + 1 + r
                }
            }
        }
    }

    /** True if a circle of radius [r] could slide straight from a to b. */
    fun clearPath(ax: Float, ay: Float, bx: Float, by: Float, r: Float): Boolean {
        val d = dist(ax, ay, bx, by)
        if (d < 1e-3f) return true
        val nx = -(by - ay) / d * r
        val ny = (bx - ax) / d * r
        return map.lineClear(ax, ay, bx, by, Block.MOVE) &&
            map.lineClear(ax + nx, ay + ny, bx + nx, by + ny, Block.MOVE) &&
            map.lineClear(ax - nx, ay - ny, bx - nx, by - ny, Block.MOVE)
    }

    // ------------------------------------------------------------------ combat

    fun canSee(a: Actor, t: Actor, halfFov: Float, range: Float): Boolean {
        val d = dist(a.x, a.y, t.x, t.y)
        if (d > range) return false
        if (d > 1.6f && abs(angleDiff(a.facing, atan2(t.y - a.y, t.x - a.x))) > halfFov) return false
        return map.lineClear(a.x, a.y, t.x, t.y, Block.SIGHT)
    }

    fun tryFire(a: Actor, extraSpread: Float = 0f): Boolean {
        if (!a.alive || a.cooldown > 0f || a.reloading || a.stunTimer > 0f) return false
        val ws = a.weapon
        val spec = ws.spec
        if (ws.mag <= 0) {
            if (ws.reserve > 0) startReload(a)
            else if (a === player) { sound(SoundId.EMPTY, a.x, a.y, 0.6f); a.cooldown = 0.3f }
            return false
        }
        ws.mag--
        a.cooldown = spec.interval
        var spread = spec.spread + a.bloom + extraSpread + rad(2.5f) * min(1f, a.speed / 4f)
        if (a.crouching) spread *= 0.7f
        var anyHit = false
        repeat(spec.pellets) {
            val off = if (spec.pellets > 1) (rnd.nextFloat() * 2f - 1f) * spread
            else (rnd.nextFloat() - rnd.nextFloat()) * spread
            if (fireRay(a, a.facing + off, spec)) anyHit = true
        }
        a.bloom = min(a.bloom + spec.kick, rad(9f))
        a.muzzleFlash = 0.06f
        // Brass ejects to the right of the weapon.
        val ex = cos(a.facing + PI_F / 2f)
        val ey = sin(a.facing + PI_F / 2f)
        particles.add(Particle(a.x + cos(a.facing) * 0.25f, a.y + sin(a.facing) * 0.25f,
            ex * (2f + rnd.nextFloat()), ey * (2f + rnd.nextFloat()), 0.45f, PKind.CASING, 0.06f,
            rnd.nextFloat() * TAU, 20f))
        val sid = when (spec.cls) {
            WeaponClass.PISTOL -> SoundId.SHOT_PISTOL
            WeaponClass.SMG -> SoundId.SHOT_SMG
            WeaponClass.SHOTGUN -> SoundId.SHOT_SHOTGUN
            WeaponClass.RIFLE -> SoundId.SHOT_RIFLE
        }
        sound(sid, a.x, a.y)
        emitNoise(a.x, a.y, spec.noise, NoiseKind.SHOT, a)
        if (a === player) {
            stats.shots++
            if (anyHit) stats.hits++
            shake = min(0.5f, shake + spec.kick * 4f)
        }
        return true
    }

    private fun fireRay(a: Actor, ang: Float, spec: WeaponSpec): Boolean {
        val dx = cos(ang)
        val dy = sin(ang)
        val wallD = map.castRay(a.x, a.y, dx, dy, spec.range, Block.BULLET)
        val nx = map.hitNx
        val ny = map.hitNy
        var victim: Actor? = null
        var bestT = wallD
        for (t in actors) {
            if (!t.alive || t.team == a.team) continue
            val fx = t.x - a.x
            val fy = t.y - a.y
            val along = fx * dx + fy * dy
            if (along < 0f || along > bestT) continue
            val perp2 = fx * fx + fy * fy - along * along
            val rr = t.radius + 0.04f
            if (perp2 > rr * rr) continue
            val hitT = along - sqrt(rr * rr - perp2)
            if (hitT < bestT) {
                bestT = max(0f, hitT)
                victim = t
            }
        }
        val mx = a.x + dx * 0.55f
        val my = a.y + dy * 0.55f
        val hx = a.x + dx * bestT
        val hy = a.y + dy * bestT
        tracers.add(Tracer(mx, my, hx, hy, a.team))
        if (victim != null) {
            var dmg = spec.damage
            if (spec.cls == WeaponClass.SHOTGUN) dmg *= clamp(1f - (bestT - 3f) / (spec.range - 3f) * 0.7f, 0.3f, 1f)
            else if (bestT > spec.range * 0.7f) dmg *= 0.8f
            repeat(4) {
                particles.add(Particle(hx, hy, dx * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    dy * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    0.35f + rnd.nextFloat() * 0.2f, PKind.BLOOD, 0.05f + rnd.nextFloat() * 0.05f))
            }
            applyDamage(victim, dmg, a, dx, dy)
            return true
        }
        if (wallD < spec.range) {
            repeat(3) {
                particles.add(Particle(hx, hy, (nx + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f,
                    (ny + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, 0.18f, PKind.SPARK, 0.12f))
            }
            particles.add(Particle(hx, hy, nx * 0.4f, ny * 0.4f, 0.6f, PKind.DUST, 0.15f))
        }
        return false
    }

    fun applyDamage(v: Actor, dmg: Float, src: Actor?, dx: Float, dy: Float) {
        if (!v.alive) return
        v.hp -= dmg
        v.timeSinceHit = 0f
        v.hitFlash = 0.12f
        v.x += dx * 0.03f
        v.y += dy * 0.03f
        pushOut(v)
        if (v === player) {
            shake = min(0.6f, shake + 0.25f)
            if (src != null) {
                damageDir = atan2(src.y - v.y, src.x - v.x)
                damageDirTimer = 1f
            }
            sound(SoundId.HURT, v.x, v.y)
        } else {
            sound(SoundId.HIT, v.x, v.y, 0.7f)
        }
        if (src === player) {
            hitMarker = 0.15f
            sound(SoundId.HITMARK, v.x, v.y, 0.5f)
        }
        if (src != null) v.brain?.onDamaged(this, v, src)
        if (v.hp <= 0f) kill(v, src, dx, dy)
    }

    private fun kill(v: Actor, src: Actor?, dx: Float, dy: Float) {
        v.alive = false
        v.hp = 0f
        v.deathTime = time
        val rot = atan2(dy, dx)
        decals.add(Decal(v.x + dx * 0.2f, v.y + dy * 0.2f, rnd.nextFloat() * TAU, DecalKind.BLOOD, 0.45f + rnd.nextFloat() * 0.2f))
        decals.add(Decal(v.x + dx * 0.25f, v.y + dy * 0.25f, rot, DecalKind.CORPSE, 1f, v.role))
        sound(SoundId.DEATH, v.x, v.y, 0.8f)
        if (v.team == Team.HOSTILE && src != null) {
            if (src === player) stats.kills++ else stats.squadKills++
            if (src.role == Role.TEAMMATE) callout(src, "Tango down.", 3f)
            else nearestTeammate()?.let { if (rnd.nextFloat() < 0.4f) callout(it, "Good kill.", 6f) }
            if (hostilesLeft == 0) toast("Building clear")
        }
        if (v.role == Role.TEAMMATE) toast("${v.callsign} is down!")
        if (v === player) {
            phase = Phase.LOST
            phaseTime = 0f
        }
        if (decals.size > 400) decals.removeAt(0)
    }

    private fun nearestTeammate(): Actor? =
        actors.filter { it.alive && it.role == Role.TEAMMATE }.minByOrNull { dist2(it.x, it.y, player.x, player.y) }

    fun startReload(a: Actor) {
        val ws = a.weapon
        if (a.reloading || ws.mag >= ws.spec.magSize || ws.reserve <= 0) return
        a.reloadTimer = ws.spec.reloadTime
        sound(SoundId.RELOAD, a.x, a.y, if (a === player) 0.8f else 0.4f)
    }

    fun switchWeapon(a: Actor) {
        if (a.weapons.size < 2) return
        a.weaponIndex = (a.weaponIndex + 1) % a.weapons.size
        a.reloadTimer = 0f
        a.cooldown = 0.35f
        a.bloom = 0f
        sound(SoundId.SWITCH, a.x, a.y, 0.6f)
    }

    private fun throwFlash(a: Actor) {
        if (flashbangs <= 0 || a.cooldown > 0f) return
        flashbangs--
        val dx = cos(a.facing)
        val dy = sin(a.facing)
        grenades.add(Flashbang(a.x + dx * 0.4f, a.y + dy * 0.4f, dx * 10f, dy * 10f, a))
        a.cooldown = 0.4f
        sound(SoundId.THROW, a.x, a.y, 0.6f)
        nearestTeammate()?.let { callout(it, "Flash out!", 2f) }
    }

    private fun updateGrenades(dt: Float) {
        val it = grenades.iterator()
        while (it.hasNext()) {
            val g = it.next()
            g.fuse -= dt
            g.spin += hypot(g.vx, g.vy) * dt * 3f
            val nx = g.x + g.vx * dt
            if (map.blocks(floor(nx).toInt(), floor(g.y).toInt(), Block.THROWN)) g.vx = -g.vx * 0.45f else g.x = nx
            val ny = g.y + g.vy * dt
            if (map.blocks(floor(g.x).toInt(), floor(ny).toInt(), Block.THROWN)) g.vy = -g.vy * 0.45f else g.y = ny
            val f = 1f - min(1f, 2.4f * dt)
            g.vx *= f
            g.vy *= f
            if (g.fuse <= 0f) {
                explode(g)
                it.remove()
            }
        }
    }

    private fun explode(g: Flashbang) {
        sound(SoundId.FLASH_BANG, g.x, g.y)
        emitNoise(g.x, g.y, 30f, NoiseKind.FLASH, g.owner)
        particles.add(Particle(g.x, g.y, 0f, 0f, 0.5f, PKind.FLASH, 5f))
        repeat(6) {
            particles.add(Particle(g.x, g.y, (rnd.nextFloat() - 0.5f) * 1.2f, (rnd.nextFloat() - 0.5f) * 1.2f,
                1.6f + rnd.nextFloat(), PKind.SMOKE, 0.5f + rnd.nextFloat() * 0.4f))
        }
        decals.add(Decal(g.x, g.y, rnd.nextFloat() * TAU, DecalKind.SCORCH, 0.6f))
        shakeIfNear(g.x, g.y, 0.3f)
        for (a in actors) {
            if (!a.alive) continue
            val d = dist(a.x, a.y, g.x, g.y)
            if (d > 11f || !map.lineClear(g.x, g.y, a.x, a.y, Block.SIGHT)) continue
            val k = 1f - d / 11f
            when {
                a.team == Team.HOSTILE -> {
                    a.stunTimer = max(a.stunTimer, 1f + 3.2f * k)
                    a.revealTimer = 3f
                    a.brain?.onDamaged(this, a, g.owner)
                }
                a === player -> {
                    val facingIt = abs(angleDiff(a.facing, atan2(g.y - a.y, g.x - a.x))) < rad(75f)
                    whiteout = max(whiteout, k * 2.4f * (if (facingIt) 1f else 0.35f))
                }
                else -> a.stunTimer = max(a.stunTimer, 0.6f * k)
            }
        }
    }

    private fun shakeIfNear(x: Float, y: Float, amount: Float) {
        val d = dist(x, y, player.x, player.y)
        if (d < 12f) shake = min(0.6f, shake + amount * (1f - d / 12f))
    }

    // ------------------------------------------------------------------ noise

    fun emitNoise(x: Float, y: Float, radius: Float, kind: NoiseKind, source: Actor?) {
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || a === source || a.brain == null) continue
            val d = dist(a.x, a.y, x, y)
            if (d > radius) continue
            val eff = if (map.lineClear(x, y, a.x, a.y, Block.SIGHT)) radius else radius * 0.6f
            if (d <= eff) a.brain?.onNoise(this, a, x, y, kind, source)
        }
        // Sounds the player can hear but not see become ripples.
        if (source === player || !player.alive) return
        val team = source?.team
        if (kind == NoiseKind.STEP && team == Team.SQUAD) return
        if (source != null && source.seen > 0.5f && kind != NoiseKind.FLASH) return
        val dp = dist(player.x, player.y, x, y)
        // You know where your own squad is when they're right behind you.
        if (team == Team.SQUAD && dp < 5f) return
        val eff = if (map.lineClear(x, y, player.x, player.y, Block.SIGHT)) radius else radius * 0.6f
        if (dp > eff * 1.2f) return
        val strong = kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.FLASH
        ripples.add(Ripple(x, y, if (strong) 1.6f else 0.8f, team, strong))
    }

    // ------------------------------------------------------------------ vision

    fun computeVisibility() {
        val p = player
        val ex = p.x
        val ey = p.y
        visPoly[0] = ex
        visPoly[1] = ey
        val start = p.facing - FADE_HALF
        val step = (FADE_HALF * 2f) / (VIS_RAYS - 1)
        for (i in 0 until VIS_RAYS) {
            val a = start + i * step
            val c = cos(a)
            val s = sin(a)
            var d = map.castRay(ex, ey, c, s, VIEW_RANGE, Block.SIGHT, mark = true)
            if (d < VIEW_RANGE) d = min(d + 0.45f, VIEW_RANGE)
            visPoly[2 + i * 2] = ex + c * d
            visPoly[3 + i * 2] = ey + s * d
        }
        for (i in 0 until NEAR_RAYS) {
            val a = i * TAU / NEAR_RAYS
            val c = cos(a)
            val s = sin(a)
            var d = map.castRay(ex, ey, c, s, NEAR_R, Block.SIGHT, mark = true)
            if (d < NEAR_R) d = min(d + 0.3f, NEAR_R)
            nearPoly[i * 2] = ex + c * d
            nearPoly[i * 2 + 1] = ey + s * d
        }
        lightActive = p.muzzleFlash > 0f
        if (lightActive) {
            for (i in 0 until LIGHT_RAYS) {
                val a = i * TAU / LIGHT_RAYS
                val c = cos(a)
                val s = sin(a)
                var d = map.castRay(ex, ey, c, s, LIGHT_R, Block.SIGHT)
                if (d < LIGHT_R) d = min(d + 0.35f, LIGHT_R)
                lightPoly[i * 2] = ex + c * d
                lightPoly[i * 2 + 1] = ey + s * d
            }
        }
    }

    /** How visible a point is in the player's vision cone, ignoring walls. */
    fun coneFactor(x: Float, y: Float): Float {
        val p = player
        val d = dist(p.x, p.y, x, y)
        if (d > VIEW_RANGE) return 0f
        val diff = abs(angleDiff(p.facing, atan2(y - p.y, x - p.x)))
        var v = when {
            diff <= SHARP_HALF -> 1f
            diff >= FADE_HALF -> 0f
            else -> (FADE_HALF - diff) / (FADE_HALF - SHARP_HALF)
        }
        if (d > VIEW_RANGE * 0.75f) v *= (VIEW_RANGE - d) / (VIEW_RANGE * 0.25f)
        return v
    }

    private fun updateSeen(dt: Float) {
        val p = player
        for (a in actors) {
            if (a === p) { a.seen = 1f; continue }
            if (!a.alive) { a.seen = 0f; continue }
            var target = 0f
            val d = dist(p.x, p.y, a.x, a.y)
            if (d < VIEW_RANGE && map.lineClear(p.x, p.y, a.x, a.y, Block.SIGHT)) {
                target = coneFactor(a.x, a.y)
                if (d < NEAR_R + 0.3f) target = max(target, 0.7f)
                if (lightActive && d < LIGHT_R) target = max(target, 0.8f)
            }
            if (a.revealTimer > 0f) target = max(target, 0.9f)
            a.seen = if (target > a.seen) min(target, a.seen + dt * 10f) else max(target, a.seen - dt * 3f)
        }
    }

    private fun checkObjectives() {
        val p = player
        if (!intelTaken && dist(p.x, p.y, map.intelX, map.intelY) < 0.9f) {
            intelTaken = true
            toast("Intel secured. Extract at the van")
            sound(SoundId.PICKUP, p.x, p.y)
            nearestTeammate()?.let { callout(it, "Got it. Let's move!", 0f) }
        }
        if (intelTaken && map.tile(floor(p.x).toInt(), floor(p.y).toInt()) == Tile.EXTRACT) {
            phase = Phase.WON
            phaseTime = 0f
            toast("Mission complete")
        }
    }

    // ------------------------------------------------------------------ fx

    private fun updateFx(dt: Float) {
        shake = max(0f, shake - dt * 1.8f)
        whiteout = max(0f, whiteout - dt * 0.9f)
        damageDirTimer = max(0f, damageDirTimer - dt)
        hitMarker = max(0f, hitMarker - dt)
        tracers.removeAll { it.life -= dt; it.life <= 0f }
        ripples.removeAll { it.life -= dt; it.life <= 0f }
        toasts.removeAll { it.life -= dt; it.life <= 0f }
        for (d in decals) d.age += dt
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0f) {
                if (p.kind == PKind.CASING) decals.add(Decal(p.x, p.y, p.rot, DecalKind.CASING, p.size))
                if (p.kind == PKind.BLOOD && rnd.nextFloat() < 0.4f) decals.add(Decal(p.x, p.y, 0f, DecalKind.BLOOD, p.size * 1.4f))
                it.remove()
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.rot += p.spin * dt
            val drag = when (p.kind) {
                PKind.CASING, PKind.BLOOD -> 6f
                PKind.SMOKE -> 0.8f
                else -> 3f
            }
            val f = 1f - min(1f, drag * dt)
            p.vx *= f
            p.vy *= f
            p.spin *= f
            if (p.kind == PKind.SMOKE) p.size += dt * 0.4f
        }
        if (particles.size > 500) particles.subList(0, particles.size - 500).clear()
    }

    companion object {
        const val VIEW_RANGE = 17f
        val SHARP_HALF = rad(45f)
        val FADE_HALF = rad(80f)
        const val VIS_RAYS = 320
        const val NEAR_R = 1.7f
        const val NEAR_RAYS = 48
        const val LIGHT_R = 6f
        const val LIGHT_RAYS = 96
        const val FIRE_THRESHOLD = 0.5f
    }
}
