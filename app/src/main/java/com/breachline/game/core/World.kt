package com.breachline.game.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Phase { PLAYING, WON, LOST }

/** How tough the hostiles are. */
enum class Difficulty(
    /** Multiplies hostile spread (higher = they miss more). */
    val enemySpread: Float,
    /** Multiplies how long hostiles take to react. */
    val reaction: Float,
    /** Multiplies damage you take. */
    val damageToYou: Float,
    /** Whether a hostile headshot kills you outright. */
    val headshotsKillYou: Boolean,
) {
    EASY(1.6f, 1.45f, 0.6f, false),
    NORMAL(1f, 1f, 1f, true),
    HARD(0.75f, 0.75f, 1.25f, true),
}

/** What the touch controls ask for this frame. */
class Input {
    /** Move stick: x = strafe right, y = back (screen down). Both -1..1. */
    var moveX = 0f
    var moveY = 0f
    /** Turn since last frame, radians (positive = turn right). */
    var lookDelta = 0f
    /** Tilt since last frame, radians (positive = look up). */
    var pitchDelta = 0f
    var fireHeld = false
    /** The FIRE button went down this frame. */
    var firePressed = false
    var ads = false
    var crouch = false
    var prone = false
    var reload = false
    var switchWeapon = false
    var cycleMode = false
    /** Throw what's in tactical slot 1 / slot 2. */
    var tactical1 = false
    var tactical2 = false
    /** Swap your weapon for the one on the floor. */
    var pickUp = false
    /** Silent takedown on the hostile in front of you. */
    var takedown = false
    /** Take cover against the wall next to you, or leave it. */
    var cover = false
    /** Aim stick, if that control scheme is on: where to point on screen (x right, y down), 0,0 = untouched. */
    var aimX = 0f
    var aimY = 0f

    fun clearEdges() {
        lookDelta = 0f
        pitchDelta = 0f
        firePressed = false
        reload = false
        switchWeapon = false
        cycleMode = false
        tactical1 = false
        tactical2 = false
        pickUp = false
        takedown = false
        cover = false
    }

    fun copyFrom(o: Input) {
        moveX = o.moveX; moveY = o.moveY; lookDelta = o.lookDelta; pitchDelta = o.pitchDelta
        fireHeld = o.fireHeld; firePressed = o.firePressed; ads = o.ads; crouch = o.crouch; prone = o.prone
        reload = o.reload; switchWeapon = o.switchWeapon; cycleMode = o.cycleMode
        tactical1 = o.tactical1; tactical2 = o.tactical2; pickUp = o.pickUp; takedown = o.takedown; cover = o.cover
        aimX = o.aimX; aimY = o.aimY
    }
}

class Stats {
    var shots = 0
    var hits = 0
    var kills = 0
    var squadKills = 0
    var alerts = 0
    var headshots = 0
    var damageDealt = 0
    var hitsTaken = 0
    /** Your hits on hostiles per body part (HitZone order). */
    val zoneHits = IntArray(HitZone.values().size)
    var score = 0
    var takedowns = 0
    /** Kills on hostiles who didn't know you were there. */
    var unawareKills = 0
    var alarmRaised = false
}

/** Points, so the end screen and HUD can show what you earned and why. */
object Points {
    const val PER_DAMAGE = 1
    const val KILL = 100
    const val HEADSHOT_KILL = 50
    const val GRENADE_KILL = 25
    const val ASSIST = 40
    const val TAKEDOWN = 100
    /** Killing a hostile who never knew you were there. */
    const val UNAWARE = 50
    /** Extracting without the alarm ever being raised. */
    const val GHOST = 400
    const val INTEL = 250
    const val EXTRACT = 500
    /** Cutting the radio before anyone used it. */
    const val SABOTAGE = 200
    /** Extraction time bonus: this many points per second under 10 minutes. */
    const val TIME_BONUS_PER_SECOND = 1
}

/** A floating number where one of your bullets hit. */
class DamageNumber(val x: Float, val y: Float, val z: Float, val amount: Int, val zone: HitZone, val lethal: Boolean) {
    var life = 0.9f
    val maxLife = 0.9f
}

/** "+100 KILL" style score messages. */
class ScorePopup(val text: String) { var life = 1.6f }

/** How much the hostiles know about you, for the HUD. */
enum class Stealth(val label: String) { HIDDEN("HIDDEN"), SUSPICIOUS("SUSPICIOUS"), SPOTTED("SPOTTED"), ALARM("ALARM") }

/**
 * One mission. [squad] = false plays it solo, with no teammates.
 */
class World(
    seed: Long = System.nanoTime(),
    val difficulty: Difficulty = Difficulty.NORMAL,
    val squad: Boolean = true,
    /** What you carry: primary, secondary and two tactical slots. */
    val loadout: Loadout = Loadout.DEFAULT,
    /** Which campaign mission this is. */
    val level: Level = Campaign.GLASS_LEDGER,
) {
    /** Played from above: aiming height is automatic (see [autoPitch]). */
    var topDown = false
    val map = GameMap(level.rows, level.theme)
    val rnd = Random(seed)
    val paths = Pathfinder(map)
    val actors = ArrayList<Actor>()
    val player: Actor
    val playerTeam = Team.BLUE
    val stats = Stats()

    var time = 0f
    var phase = Phase.PLAYING
    var phaseTime = 0f
    var intelTaken = false
    /** How far the intel download has got (0..1); it keeps its progress if you step away. */
    var intelProgress = 0f
        private set
    /** The optional sabotage: with the radio cut, nobody can call the alarm in. */
    var radioCut = false
        private set
    var radioProgress = 0f
        private set

    // Feedback for the renderer / HUD.
    var shake = 0f
    var whiteout = 0f
    var damageDir = 0f
    var damageDirTimer = 0f
    var hitMarker = 0f
    var headshotMarker = 0f

    val sounds = ArrayList<SoundEvent>()
    val voices = ArrayList<VoiceEvent>()
    val tracers = ArrayList<Tracer>()
    val particles = ArrayList<Particle>()
    val ripples = ArrayList<Ripple>()
    val decals = ArrayList<Decal>()
    val grenades = ArrayList<Grenade>()
    val toasts = ArrayList<Toast>()
    val damageNumbers = ArrayList<DamageNumber>()
    val pickups = ArrayList<Pickup>()
    /** The weapon on the floor you're standing over, for the HUD prompt. */
    var nearPickup: Pickup? = null
        private set
    var nearPickupFull = false
        private set
    val scorePopups = ArrayList<ScorePopup>()

    /** The alarm has been radioed in: every hostile is hunting for you. */
    var alarm = false
        private set
    /** Bodies hostiles have already found (actor ids), so each one is reported once. */
    val foundBodies = HashSet<Int>()
    /** Your squad holds fire until the shooting starts. */
    var weaponsFree = false
        private set
    /** Until when your last loud action (unsuppressed shot, grenade) keeps the squad weapons free. */
    private var loudUntil = -99f
    /** The hostile a silent takedown would hit right now, for the HUD prompt. */
    var takedownTarget: Actor? = null
        private set
    /** There's a wall or low cover within reach to put your back to (for the COVER button). */
    var coverAvailable = false
        private set
    /** While firing from cover you stay out for a moment after letting go. */
    private var peekUntil = -9f
    /** How long the stick has been pulling you away from the wall. */
    private var coverPull = 0f

    /** When you last did a takedown (drives the weapon strike animation). */
    var takedownTime = -9f
        private set

    /** A tap of FIRE that arrived while the weapon was still cycling; fired as soon as it can. */
    private var queuedShot = 0f

    private val lastLine = HashMap<VoiceLine, Float>()
    private var lastVoiceTime = -99f
    private var lastSquadContact = -99f
    private var clearPending = false
    private var saidMoving = false
    private var nextId = 0

    init {
        val femaleNames = mutableListOf("VEGA", "NOVA", "SABLE", "WREN", "ECHO").apply { shuffle(rnd) }
        val maleNames = mutableListOf("ROOK", "BISHOP", "KNOX", "DRAKE", "HAWK").apply { shuffle(rnd) }
        player = Actor(nextId++, Role.PLAYER, playerTeam, map.playerX, map.playerY, "GHOST", rnd.nextBoolean(), Look.random(rnd))
        player.weapons.add(WeaponState(loadout.primary.spec))
        player.weapons.add(WeaponState(loadout.secondary.spec))
        actors.add(player)
        if (squad) map.teammateSpawns.forEach { (x, y) ->
            val female = rnd.nextBoolean()
            val name = if (female) femaleNames.removeAt(0) else maleNames.removeAt(0)
            val t = Actor(nextId++, Role.TEAMMATE, playerTeam, x, y, name, female, Look.random(rnd))
            t.weapons.add(WeaponState(Arsenal.KESTREL_AR))
            t.infiniteAmmo = true
            t.brain = TeammateBrain(actors.size - 1)
            actors.add(t)
        }
        val enemyTeam = if (playerTeam == Team.BLUE) Team.RED else Team.BLUE
        map.enemySpawns.forEachIndexed { i, s ->
            val role = if (s.kind == SpawnKind.SHOTGUNNER) Role.SHOTGUNNER else Role.RIFLEMAN
            val e = Actor(nextId++, role, enemyTeam, s.x, s.y, "HOSTILE", rnd.nextFloat() < 0.35f, Look.random(rnd))
            val gun = when {
                role == Role.SHOTGUNNER -> Arsenal.MAUL_8
                rnd.nextFloat() < 0.4f -> Arsenal.HORNET_MX
                else -> Arsenal.KESTREL_AR
            }
            e.weapons.add(WeaponState(gun))
            e.infiniteAmmo = true
            e.facing = rnd.nextFloat() * TAU
            if (role == Role.RIFLEMAN) e.frags = 1
            e.flashes = if (role == Role.SHOTGUNNER || rnd.nextFloat() < 0.5f) 1 else 0
            e.brain = EnemyBrain(s.x, s.y, patrols = i % 2 == 0)
            actors.add(e)
        }
        // Guards who walk a route round the compound.
        for (r in level.routes) {
            val pts = r.map { (x, y) -> x + 0.5f to y + 0.5f }
            val e = Actor(nextId++, Role.RIFLEMAN, enemyTeam, pts[0].first, pts[0].second, "HOSTILE", rnd.nextFloat() < 0.35f, Look.random(rnd))
            e.weapons.add(WeaponState(if (rnd.nextFloat() < 0.4f) Arsenal.HORNET_MX else Arsenal.KESTREL_AR))
            e.infiniteAmmo = true
            e.frags = 1
            e.flashes = if (rnd.nextFloat() < 0.5f) 1 else 0
            e.facing = atan2(pts[1].second - pts[0].second, pts[1].first - pts[0].first)
            e.brain = EnemyBrain(pts[0].first, pts[0].second, patrols = true, route = pts)
            actors.add(e)
        }
        toast(if (squad) level.intro else "Solo: " + level.intro.replaceFirstChar { it.lowercase() })
    }

    val hostilesLeft get() = actors.count { it.alive && it.team != playerTeam }
    /** Tactical items left in each slot. */
    val tacticalLeft = intArrayOf(TACTICALS_PER_SLOT, TACTICALS_PER_SLOT)
    val tacticals get() = arrayOf(loadout.tactical1, loadout.tactical2)
    val smokes = ArrayList<Smoke>()
    val decoys = ArrayList<Decoy>()

    fun toast(text: String) {
        toasts.add(Toast(text))
        if (toasts.size > 3) toasts.removeAt(0)
    }

    /**
     * Speaks a voice line. Squad lines are radio calls (heard anywhere, shown as text);
     * hostile lines are heard from where they're standing.
     */
    fun say(a: Actor, line: VoiceLine, chance: Float = 1f, minGap: Float = 3f): Boolean {
        val okWhileDead = line == VoiceLine.HIT || line == VoiceLine.H_HIT
        if (!a.alive && !okWhileDead) return false
        if (time - a.lastSpoke < minGap) return false
        if (time - (lastLine[line] ?: -99f) < 3f) return false
        if (time - lastVoiceTime < 0.7f && !line.hostile) return false
        if (chance < 1f && rnd.nextFloat() > chance) return false
        a.lastSpoke = time
        lastLine[line] = time
        if (!line.hostile) lastVoiceTime = time
        voices.add(VoiceEvent(a, line))
        if (!line.hostile && a !== player) toast("${a.callsign}: ${line.text}")
        return true
    }

    fun sound(id: SoundId, x: Float, y: Float, volume: Float = 1f) {
        sounds.add(SoundEvent(id, x, y, volume))
    }

    fun squadmates(): List<Actor> = actors.filter { it.alive && it.role == Role.TEAMMATE }

    private fun randomTeammate(): Actor? = squadmates().let { if (it.isEmpty()) null else it[rnd.nextInt(it.size)] }

    private fun nearestTeammate(x: Float, y: Float): Actor? =
        squadmates().minByOrNull { dist2(it.x, it.y, x, y) }

    // ------------------------------------------------------------------ update

    fun update(dt: Float, input: Input) {
        time += dt
        updateFx(dt)
        if (phase != Phase.PLAYING) {
            phaseTime += dt
            input.clearEdges()
            return
        }
        weaponsFree = alarm || time < loudUntil || actors.any {
            it.alive && it.team != playerTeam && (it.brain as? EnemyBrain)?.hunting?.team == playerTeam
        }
        updatePlayer(dt, input)
        val wantPickUp = input.pickUp
        input.clearEdges()
        input.pickUp = wantPickUp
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
        updateSmokeAndDecoys(dt)
        updatePickups(input)
        updateSeen(dt)
        squadChatter()
        checkObjectives(dt)
    }

    private fun squadChatter() {
        if (!saidMoving && dist(player.x, player.y, map.playerX, map.playerY) > 3f) {
            randomTeammate()?.let { if (say(it, VoiceLine.MOVING)) saidMoving = true }
        }
        if (squadmates().any { (it.brain as? TeammateBrain)?.engaged == true }) lastSquadContact = time
        if (clearPending && time - lastSquadContact > 4f) {
            val nobodyHunting = actors.none { it.alive && it.team != playerTeam && it.brain?.alerted == true && it.seen > 0.3f }
            if (nobodyHunting) randomTeammate()?.let { if (say(it, VoiceLine.CLEAR)) clearPending = false }
        }
    }

    private fun updatePlayer(dt: Float, input: Input) {
        val p = player
        if (!p.alive) return
        p.facing += input.lookDelta
        p.pitch = clamp(p.pitch + input.pitchDelta, -MAX_PITCH, MAX_PITCH)
        p.ads = input.ads && !p.reloading
        // Stick up = forward, sideways = strafe, all relative to where you look.
        var fwd = -input.moveY
        var side = input.moveX
        val mlen = hypot(fwd, side)
        if (mlen > 1f) { fwd /= mlen; side /= mlen }
        if (input.prone != p.prone) {
            p.prone = input.prone
            p.proneChangeTime = time
            sound(SoundId.STEP_CARPET, p.x, p.y, 0.4f) // gear rustling as you drop or get up
        }
        p.crouching = input.crouch && !p.prone
        if (input.cover) { if (p.inCover) leaveCover(p) else enterCover(p) }
        if (p.inCover && p.prone) leaveCover(p)
        if (p.inCover) {
            moveInCover(p, dt, input, fwd, side)
        } else {
            p.sprinting = fwd > 0.85f && !p.ads && !p.crouching && !p.prone && !input.fireHeld
            var spd = 3.1f * p.weapon.spec.moveMul
            when {
                p.prone -> spd *= 0.28f
                p.crouching -> spd *= 0.5f
                p.sprinting -> spd *= 1.45f
            }
            // Can't move while getting down or back up.
            if (time - p.proneChangeTime < PRONE_TIME) spd = 0f
            if (p.ads) spd *= 0.6f
            val fx = cos(p.facing)
            val fy = sin(p.facing)
            moveActor(p, (fx * fwd - fy * side) * spd * dt, (fy * fwd + fx * side) * spd * dt)
            mountOutOfCover(p, dt)
        }
        coverAvailable = !p.inCover && findCover(p) != null

        p.facing += aimAssist(p, dt, input.lookDelta != 0f)
        if (topDown) p.pitch = autoPitch(p) else p.pitch += pitchAssist(p, dt)

        if (input.cycleMode && p.weapon.cycleMode()) sound(SoundId.MODE_CLICK, p.x, p.y, 0.6f)
        takedownTarget = findTakedown()
        if (input.takedown) takedownTarget?.let { takedown(it) }
        firePlayerWeapon(input, dt)
        if (input.reload) startReload(p)
        if (input.switchWeapon) switchWeapon(p)
        for (slot in 0..1) {
            val want = if (slot == 0) input.tactical1 else input.tactical2
            if (!want || tacticalLeft[slot] <= 0 || p.cooldown > 0f) continue
            tacticalLeft[slot]--
            val t = tacticals[slot]
            // Frags and flashbangs are loud; smoke and decoys don't give the squad the go-ahead.
            if (t == Tactical.FRAG || t == Tactical.FLASH) loudUntil = time + LOUD_TIME
            throwGrenade(p, t.kind, throwDistance(p, if (t == Tactical.FRAG) 7.5f else 7f))
        }
    }

    /**
     * A hostile you can take down silently: within arm's reach in front of you, and either
     * unaware of you, stunned, or facing away.
     */
    private fun findTakedown(): Actor? {
        val p = player
        if (p.prone || p.stunTimer > 0f) return null
        var best: Actor? = null
        var bestD = TAKEDOWN_RANGE
        for (e in actors) {
            if (!e.alive || e.team == p.team) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > bestD) continue
            if (abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x))) > rad(50f)) continue
            if (!map.lineClear(p.x, p.y, e.x, e.y, Block.SIGHT)) continue
            val brain = e.brain as? EnemyBrain
            val behind = abs(angleDiff(e.facing, atan2(p.y - e.y, p.x - e.x))) > rad(105f)
            val unaware = brain == null || brain.hunting == null
            if (!(unaware || behind || e.stunTimer > 0f)) continue
            best = e
            bestD = d
        }
        return best
    }

    private fun takedown(v: Actor) {
        val p = player
        if (p.cooldown > 0f || time - p.proneChangeTime < PRONE_TIME) return
        p.cooldown = 0.7f
        p.reloadTimer = 0f
        takedownTime = time
        stats.takedowns++
        val ang = atan2(v.y - p.y, v.x - p.x)
        sound(SoundId.TAKEDOWN, v.x, v.y, 0.8f)
        // Barely a sound: only someone right next to it would notice.
        emitNoise(v.x, v.y, 1.8f, NoiseKind.STEP, p)
        v.lastHitZone = HitZone.TORSO
        v.lastHitExplosive = false
        v.lastPlayerDamage = time
        v.deathAnim = 2
        kill(v, p, cos(ang), sin(ang), unaware = true, silent = true)
    }

    /** A knife strike: a silent kill on someone unaware, facing away or stunned; a hard hit otherwise. */
    private fun knife(p: Actor) {
        val spec = p.weapon.spec
        var target: Actor? = null
        var bestD = MELEE_RANGE
        for (e in actors) {
            if (!e.alive || e.team == p.team) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > bestD || abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x))) > rad(45f)) continue
            if (!map.lineClear(p.x, p.y, e.x, e.y, Block.SIGHT)) continue
            target = e
            bestD = d
        }
        sound(SoundId.KNIFE, p.x, p.y, 0.7f)
        takedownTime = time
        val t = target
        if (t == null) { p.cooldown = spec.interval; return }
        if (t === findTakedown()) { takedown(t); return }
        p.cooldown = spec.interval
        val ang = atan2(t.y - p.y, t.x - p.x)
        val zone = if (p.pitch > rad(12f)) HitZone.HEAD else HitZone.TORSO
        emitNoise(t.x, t.y, spec.noise + 1.5f, NoiseKind.STEP, p)
        applyDamage(t, spec.damage.base * (if (zone == HitZone.HEAD) 1.6f else 1f), p, cos(ang), sin(ang), zone, hitZ = if (zone == HitZone.HEAD) 1.6f else 1.2f)
    }

    /** A hostile has spotted a body: they report it, and come to look. */
    fun bodyFound(finder: Actor, body: Actor) {
        if (!foundBodies.add(body.id)) return
        say(finder, VoiceLine.H_MAN_DOWN, 1f, 0f)
        (finder.brain as? EnemyBrain)?.onBodyFound(this, finder, body)
    }

    /** A guard got the call out: every hostile now knows you're here. */
    fun raiseAlarm(caller: Actor, x: Float, y: Float) {
        if (alarm || !caller.alive) return
        if (radioCut) {
            // No radio: they can only shout for whoever is near (see EnemyBrain), not alert the compound.
            if (time - noRadioToast > 8f) { noRadioToast = time; toast("THEIR RADIO IS DEAD") }
            return
        }
        alarm = true
        stats.alarmRaised = true
        weaponsFree = true
        say(caller, VoiceLine.INTRUDERS, 1f, 0f)
        toast("ALARM RAISED")
        for (a in actors) if (a.alive && a !== caller) (a.brain as? EnemyBrain)?.onAlarm(this, a, x, y)
    }

    /** How many guards (other than [except]) are already going to look at, or chasing someone near, (x, y). */
    fun respondersNear(x: Float, y: Float, r: Float, except: Actor): Int =
        actors.count { it !== except && it.alive && (it.brain as? EnemyBrain)?.headingFor(x, y, r) == true }

    /** Whether [a] is among the few guards nearest to (x, y) who should go when the alarm sends someone. */
    fun isNearestResponder(a: Actor, x: Float, y: Float): Boolean {
        val d = dist(a.x, a.y, x, y)
        val closer = actors.count {
            it !== a && it.alive && it.team == a.team && (it.brain as? EnemyBrain)?.let { b -> b.state != EnemyBrain.State.COMBAT } == true &&
                dist(it.x, it.y, x, y) < d
        }
        return closer < EnemyBrain.MAX_RESPONDERS
    }

    /** Whether another guard is already using (or heading for) cover within a metre of (x, y). */
    fun coverTaken(me: Actor, x: Float, y: Float): Boolean = actors.any {
        if (it === me || !it.alive || it.team != me.team) return@any false
        val b = it.brain as? EnemyBrain ?: return@any false
        val cx = b.coverSpotX
        (!cx.isNaN() && dist(cx, b.coverSpotY, x, y) < 1.2f) || dist(it.x, it.y, x, y) < 0.8f
    }

    /** What the hostiles know about you, worst first. */
    fun stealth(): Stealth {
        if (alarm) return Stealth.ALARM
        var suspicious = false
        for (a in actors) {
            if (!a.alive || a.team == playerTeam) continue
            val b = a.brain as? EnemyBrain ?: continue
            if (b.hunting?.team == playerTeam) return Stealth.SPOTTED
            if (b.awareness > 0.25f || b.radioTimer > 0f) suspicious = true
        }
        return if (suspicious) Stealth.SUSPICIOUS else Stealth.HIDDEN
    }

    // ------------------------------------------------------------------ cover and mounting

    /** A wall or low cover next to [a]: its outward normal, whether it's low, and the gap to it. */
    class CoverSpot(val nx: Float, val ny: Float, val low: Boolean, val gap: Float)

    /** Whether tile (x, y) is cover: true = low (desk, crate, hedge, window sill), false = high, null = not cover. */
    fun coverKind(x: Int, y: Int): Boolean? {
        if (!map.inBounds(x, y)) return null
        return when (map.tile(x, y)) {
            Tile.WALL, Tile.PILLAR, Tile.VAN -> false
            Tile.CRATE, Tile.HEDGE, Tile.WINDOW -> true
            else -> null
        }
    }

    fun findCover(a: Actor): CoverSpot? {
        if (a.prone || !a.alive) return null
        var best: CoverSpot? = null
        var bestScore = Float.MAX_VALUE
        val tx0 = floor(a.x).toInt()
        val ty0 = floor(a.y).toInt()
        for (k in 0 until 4) {
            val dx = intArrayOf(1, -1, 0, 0)[k]
            val dy = intArrayOf(0, 0, 1, -1)[k]
            // Distance from your centre to the face of the next tile that way.
            val gap = when {
                dx > 0 -> tx0 + 1 - a.x
                dx < 0 -> a.x - tx0
                dy > 0 -> ty0 + 1 - a.y
                else -> a.y - ty0
            }
            if (gap > COVER_REACH) continue
            val low = coverKind(tx0 + dx, ty0 + dy) ?: continue
            // Prefer the one you're facing.
            val score = gap - (cos(a.facing) * dx + sin(a.facing) * dy) * 0.3f
            if (score < bestScore) {
                bestScore = score
                best = CoverSpot(-dx.toFloat(), -dy.toFloat(), low, gap)
            }
        }
        return best
    }

    private fun enterCover(p: Actor) {
        val c = findCover(p) ?: return
        p.inCover = true
        p.coverNx = c.nx
        p.coverNy = c.ny
        p.coverLow = c.low
        p.peeking = false
        coverPull = 0f
        // Step back against it.
        val back = c.gap - p.radius - 0.03f
        if (back > 0f) moveActor(p, -c.nx * back, -c.ny * back)
        // Facing a wall: turn to look along it instead (over low cover you keep looking ahead).
        val fx = cos(p.facing)
        val fy = sin(p.facing)
        if (!c.low && -(fx * c.nx + fy * c.ny) > 0.6f) {
            val tx = -c.ny
            val ty = c.nx
            val s = if (fx * tx + fy * ty >= 0f) 1f else -1f
            p.facing = atan2(ty * s, tx * s)
        }
        sound(SoundId.STEP_CARPET, p.x, p.y, 0.35f)
    }

    private fun leaveCover(p: Actor) {
        p.inCover = false
        p.peeking = false
        p.mounted = false
        p.coverEdge = 0
    }

    /** Whether there's still cover behind a point on your line along the wall. */
    private fun backed(p: Actor, px: Float, py: Float): Boolean {
        val d = p.radius + 0.3f
        return coverKind(floor(px - p.coverNx * d).toInt(), floor(py - p.coverNy * d).toInt()) != null
    }

    /**
     * In cover: the stick slides you along the wall (quietly, stopping at its ends), pulling away
     * leaves cover, and aiming or firing peeks out: over low cover, or round the corner at an end.
     */
    private fun moveInCover(p: Actor, dt: Float, input: Input, fwd: Float, side: Float) {
        p.sprinting = false
        val tX = -p.coverNy
        val tY = p.coverNx
        val fx = cos(p.facing)
        val fy = sin(p.facing)
        val mx = fx * fwd - fy * side
        val my = fy * fwd + fx * side
        val along = mx * tX + my * tY
        val away = mx * p.coverNx + my * p.coverNy
        if (away > 0.7f) {
            coverPull += dt
            if (coverPull > 0.25f) { leaveCover(p); return }
        } else coverPull = 0f
        if (input.fireHeld) peekUntil = time + 0.6f
        p.peeking = input.ads || input.fireHeld || time < peekUntil
        val tile = coverKind(floor(p.x - p.coverNx * (p.radius + 0.3f)).toInt(), floor(p.y - p.coverNy * (p.radius + 0.3f)).toInt())
        if (tile == null) { leaveCover(p); return }
        p.coverLow = tile
        // Duck right down behind low cover; stand up to shoot over it.
        p.crouching = if (p.coverLow) !p.peeking else input.crouch
        if (!p.peeking && abs(along) > 0.2f && time - p.proneChangeTime >= PRONE_TIME) {
            val s = if (along > 0f) 1f else -1f
            val step = COVER_SPEED * abs(along) * dt
            if (backed(p, p.x + tX * s * (step + 0.05f), p.y + tY * s * (step + 0.05f))) moveActor(p, tX * s * step, tY * s * step)
        }
        // Stay pressed against it.
        val gap = when {
            p.coverNx < 0f -> floor(p.x) + 1 - p.x
            p.coverNx > 0f -> p.x - floor(p.x)
            p.coverNy < 0f -> floor(p.y) + 1 - p.y
            else -> p.y - floor(p.y)
        }
        val drift = gap - p.radius - 0.03f
        if (drift > 0.01f) moveActor(p, -p.coverNx * min(drift, dt * 2f), -p.coverNy * min(drift, dt * 2f))
        // Ends of the wall: that's where you can lean out.
        val right = !backed(p, p.x + tX * 0.25f, p.y + tY * 0.25f)
        val left = !backed(p, p.x - tX * 0.25f, p.y - tY * 0.25f)
        p.coverEdge = when {
            right && left -> if (fx * tX + fy * tY >= 0f) 1 else -1
            right -> 1
            left -> -1
            else -> 0
        }
        var lx = 0f
        var ly = 0f
        if (p.peeking && !p.coverLow && p.coverEdge != 0) {
            val e = p.coverEdge.toFloat()
            for (d in floatArrayOf(LEAN, LEAN * 0.6f)) {
                if (!map.blocks(floor(p.x + tX * e * d).toInt(), floor(p.y + tY * e * d).toInt(), Block.MOVE)) {
                    lx = tX * e * d; ly = tY * e * d
                    break
                }
            }
        }
        easeLean(p, lx, ly, dt)
        p.mounted = p.peeking && (p.coverLow || p.coverEdge != 0)
    }

    /**
     * Out of cover, aiming down sights with a surface or a wall corner right in front of you rests
     * the weapon on it, and at a corner you lean out past it.
     */
    private fun mountOutOfCover(p: Actor, dt: Float) {
        var mounted = false
        var lx = 0f
        var ly = 0f
        if (p.ads && !p.prone && p.speed < 1.2f) {
            val fx = cos(p.facing)
            val fy = sin(p.facing)
            val rx = -fy
            val ry = fx
            if (coverKind(floor(p.x + fx * 0.65f).toInt(), floor(p.y + fy * 0.65f).toInt()) == true) {
                mounted = true // resting on a desk, crate, hedge or sill
            } else {
                for (s in intArrayOf(1, -1)) {
                    val wall = coverKind(floor(p.x + fx * 0.55f + rx * s * 0.3f).toInt(), floor(p.y + fy * 0.55f + ry * s * 0.3f).toInt()) == false
                    val open = !map.blocks(floor(p.x + fx * 0.55f - rx * s * 0.3f).toInt(), floor(p.y + fy * 0.55f - ry * s * 0.3f).toInt(), Block.MOVE)
                    if (wall && open) {
                        // A corner on that side: rest on its edge and lean out the other way.
                        mounted = true
                        val d = LEAN * 0.6f
                        if (!map.blocks(floor(p.x - rx * s * d).toInt(), floor(p.y - ry * s * d).toInt(), Block.MOVE)) {
                            lx = -rx * s * d; ly = -ry * s * d
                        }
                        break
                    }
                }
            }
        }
        p.mounted = mounted
        easeLean(p, lx, ly, dt)
    }

    private fun easeLean(p: Actor, lx: Float, ly: Float, dt: Float) {
        val k = min(1f, dt * 9f)
        p.leanX += (lx - p.leanX) * k
        p.leanY += (ly - p.leanY) * k
    }

    /** Where someone's head and shoulders are (moved over when leaning round a corner). */
    fun headX(a: Actor) = a.x + a.leanX
    fun headY(a: Actor) = a.y + a.leanY

    /** Look up to throw further, down to drop it close. */
    private fun throwDistance(p: Actor, base: Float) = base * clamp(1f + p.pitch * 1.4f, 0.25f, 1.8f)

    /** Single: one shot per tap. Burst: three rounds per tap. Auto: fires while held. */
    private fun firePlayerWeapon(input: Input, dt: Float) {
        val p = player
        val ws = p.weapon
        queuedShot = max(0f, queuedShot - dt)
        if (input.firePressed) queuedShot = 0.2f
        if (ws.spec.melee) {
            if (queuedShot > 0f && p.cooldown <= 0f && time - p.proneChangeTime >= PRONE_TIME) { queuedShot = 0f; knife(p) }
            return
        }
        when (ws.mode) {
            FireMode.AUTO -> if (input.fireHeld) tryFire(p)
            FireMode.SINGLE -> if (queuedShot > 0f && tryFire(p)) queuedShot = 0f
            FireMode.BURST -> {
                if (ws.burstLeft == 0 && queuedShot > 0f && p.cooldown <= 0f) {
                    ws.burstLeft = 3
                    queuedShot = 0f
                }
                if (ws.burstLeft > 0) {
                    if (ws.mag == 0 || p.reloading) ws.burstLeft = 0
                    else if (tryFire(p)) {
                        ws.burstLeft--
                        if (ws.burstLeft == 0) p.cooldown = max(p.cooldown, 0.22f)
                    }
                }
            }
        }
    }

    /** Gentle pull towards an enemy close to the crosshair, stronger when aiming down sights. */
    private fun aimAssist(p: Actor, dt: Float, looking: Boolean): Float {
        var best = 0f
        var bestAbs = rad(if (p.ads) 6f else 4f)
        for (e in actors) {
            if (!e.alive || e.team == p.team || e.seen < 0.5f) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > p.weapon.spec.range) continue
            val diff = angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x))
            if (abs(diff) < bestAbs) {
                bestAbs = abs(diff)
                best = diff
            }
        }
        val strength = (if (p.ads) 5f else 2.5f) * (if (looking) 1f else 0.5f)
        return best * min(1f, strength * dt)
    }

    /**
     * Seen from above you can't aim up or down: aim at the chest of whoever you're pointing at
     * (the head while aiming down sights), or level when there's nobody there.
     */
    private fun autoPitch(p: Actor): Float {
        var best: Actor? = null
        var bestAbs = rad(if (p.ads) 7f else 10f)
        for (e in actors) {
            if (!e.alive || e.team == p.team) continue
            val d = dist(p.x, p.y, e.x, e.y)
            if (d > p.weapon.spec.range + 2f) continue
            val off = abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x)))
            if (off < bestAbs && map.lineClear(p.x, p.y, e.x, e.y, Block.SIGHT)) { bestAbs = off; best = e }
        }
        val e = best ?: return 0f
        return aimPitch(p, e, if (p.ads) eyeHeight(e) else chestHeight(e))
    }

    /** Eases the aim up or down onto the chest of an enemy that's already near the crosshair. */
    private fun pitchAssist(p: Actor, dt: Float): Float {
        var best: Actor? = null
        var bestAbs = rad(if (p.ads) 6f else 4f)
        for (e in actors) {
            if (!e.alive || e.team == p.team || e.seen < 0.5f) continue
            val off = abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x)))
            if (off < bestAbs) { bestAbs = off; best = e }
        }
        val e = best ?: return 0f
        val want = aimPitch(p, e, chestHeight(e))
        val diff = want - p.pitch
        if (abs(diff) > rad(8f)) return 0f
        return diff * min(1f, (if (p.ads) 3f else 1.5f) * dt)
    }

    /** Height of the eyes / weapon a soldier shoots from. */
    fun eyeHeight(a: Actor) = when {
        a.prone -> 0.42f
        a.inCover && a.coverLow && !a.peeking -> HUNKER_EYE
        a === player -> if (a.crouching) 1.12f else 1.62f
        else -> if (a.crouching) 1.0f else 1.45f
    }

    fun chestHeight(a: Actor) = if (a.prone) 0.25f else if (a.crouching) 0.8f else 1.25f

    /** The pitch needed for [a] to aim at height [h] on [t]. */
    fun aimPitch(a: Actor, t: Actor, h: Float): Float = atan2(h - eyeHeight(a), max(0.3f, dist(a.x, a.y, t.x, t.y)))

    private fun updateActor(a: Actor, dt: Float) {
        a.cooldown -= dt
        a.bloom = max(0f, a.bloom - rad(14f) * dt)
        a.hitFlash = max(0f, a.hitFlash - dt)
        a.muzzleFlash = max(0f, a.muzzleFlash - dt)
        a.revealTimer = max(0f, a.revealTimer - dt)
        if (!a.alive) return
        a.stunTimer = max(0f, a.stunTimer - dt)
        a.timeSinceHit += dt
        if (a.team == playerTeam && a.timeSinceHit > 4f) a.hp = min(a.maxHp, a.hp + 18f * dt)
        if (a.reloadTimer > 0f) {
            a.reloadTimer -= dt
            if (a.reloadTimer <= 0f) finishReloadStep(a)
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
                a.prone -> 0.6f
                a.crouching -> 1.2f
                a.sprinting -> 9f
                a.speed < 1.8f -> 2.5f
                else -> 4.5f
            }
            emitNoise(a.x, a.y, radius, NoiseKind.STEP, a)
            // Your own and your squad's steps are barely there; enemies' are what you listen for.
            val loud = when {
                a.prone -> 0.06f
                a.crouching -> 0.15f
                a.sprinting -> 1f
                a.speed < 1.8f -> 0.45f
                else -> 0.65f
            } * (if (a === player) 0.18f else if (a.team == playerTeam) 0.3f else 1f)
            sound(stepSound(a), a.x, a.y, loud)
        }
    }

    private fun stepSound(a: Actor): SoundId {
        val tx = floor(a.x).toInt()
        val ty = floor(a.y).toInt()
        return when (if (map.inBounds(tx, ty)) map.underlay[ty * map.w + tx] else Tile.CONCRETE) {
            Tile.WOOD -> SoundId.STEP_WOOD
            Tile.CARPET -> SoundId.STEP_CARPET
            Tile.MARBLE -> SoundId.STEP_MARBLE
            Tile.GRASS, Tile.SAND, Tile.DIRT -> SoundId.STEP_GRASS
            else -> SoundId.STEP_CONCRETE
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
        val ax = headX(a)
        val ay = headY(a)
        val tx = headX(t)
        val ty = headY(t)
        val d = dist(ax, ay, tx, ty)
        if (d > range) return false
        if (d > 1.6f && abs(angleDiff(a.facing, atan2(ty - ay, tx - ax))) > halfFov) return false
        if (!map.lineClear(ax, ay, tx, ty, Block.SIGHT)) return false
        if (d > 1.6f && smokeBetween(ax, ay, tx, ty)) return false
        // Low cover hides whoever is ducked down behind it.
        if (!t.alive || d < 0.5f) return true
        val oz = eyeHeight(a)
        val slope = (eyeHeight(t) + 0.05f - oz) / d
        return map.castBullet(ax, ay, oz, (tx - ax) / d, (ty - ay) / d, slope, d) >= d - 0.45f
    }

    fun tryFire(a: Actor, extraSpread: Float = 0f): Boolean {
        if (!a.alive || a.cooldown > 0f || a.stunTimer > 0f || a.weapon.spec.melee) return false
        if (time - a.proneChangeTime < PRONE_TIME) return false
        val ws = a.weapon
        val spec = ws.spec
        if (a.reloading) {
            // A shotgun can stop loading shells and fire what it has.
            if (spec.perShell && ws.mag > 0) a.reloadTimer = 0f else return false
        }
        if (ws.mag <= 0) {
            if (ws.reserve > 0 || a.infiniteAmmo) startReload(a)
            else if (a === player) { sound(SoundId.EMPTY, a.x, a.y, 0.6f); a.cooldown = 0.3f }
            return false
        }
        ws.mag--
        a.cooldown = spec.interval
        var spread = spec.spread + a.bloom + extraSpread + rad(2.5f) * min(1f, a.speed / 4f)
        if (a.crouching) spread *= 0.7f
        if (a.prone) spread *= 0.5f
        spread *= if (a.ads) spec.adsSpread else spec.hipSpread
        if (a.mounted) spread *= 0.55f
        if (a.team != playerTeam) spread *= difficulty.enemySpread
        var anyHit = false
        // Bots keep their vertical spread tight around the chest, so headshots on you stay rare.
        val vertical = if (a === player) 0.7f else 0.25f
        repeat(spec.pellets) {
            val off: Float
            val offV: Float
            if (spec.pellets > 1) {
                off = (rnd.nextFloat() * 2f - 1f) * spread
                offV = (rnd.nextFloat() * 2f - 1f) * spread * vertical
            } else {
                off = (rnd.nextFloat() - rnd.nextFloat()) * spread
                offV = (rnd.nextFloat() - rnd.nextFloat()) * spread * vertical
            }
            if (fireRay(a, a.facing + off, a.pitch + offV, spec)) anyHit = true
        }
        // Mounted, or braced on a bipod, the weapon barely moves.
        val steady = min(if (a.mounted) 0.35f else 1f, if (spec.bipod && (a.mounted || a.prone || a.crouching)) 0.4f else 1f)
        a.bloom = min(a.bloom + spec.kick * (if (ws.mode == FireMode.BURST) 0.6f else 1f) * steady, rad(9f))
        a.muzzleFlash = 0.06f
        // Brass ejects to the right of the weapon.
        val ex = cos(a.facing + PI_F / 2f)
        val ey = sin(a.facing + PI_F / 2f)
        particles.add(Particle(a.x + cos(a.facing) * 0.25f, a.y + sin(a.facing) * 0.25f,
            ex * (2f + rnd.nextFloat()), ey * (2f + rnd.nextFloat()), 0.45f, PKind.CASING, 0.06f,
            rnd.nextFloat() * TAU, 20f, z = eyeHeight(a) - 0.2f, vz = 1.5f))
        val sid = if (spec.suppressed) SoundId.SHOT_SUPPRESSED else when (spec.cls) {
            WeaponClass.PISTOL -> SoundId.SHOT_PISTOL
            WeaponClass.SMG -> SoundId.SHOT_SMG
            WeaponClass.SHOTGUN -> SoundId.SHOT_SHOTGUN
            WeaponClass.RIFLE, WeaponClass.LMG -> SoundId.SHOT_RIFLE
            WeaponClass.SNIPER -> SoundId.SHOT_SNIPER
            WeaponClass.MELEE -> SoundId.KNIFE
        }
        sound(sid, a.x, a.y)
        if (spec.cls == WeaponClass.SHOTGUN) sound(SoundId.PUMP, a.x, a.y, 0.5f)
        emitNoise(a.x, a.y, spec.noise, NoiseKind.SHOT, a)
        if (a === player) {
            if (!spec.suppressed) loudUntil = time + LOUD_TIME
            stats.shots++
            if (anyHit) stats.hits++
            shake = min(0.5f, shake + spec.kick * 4f)
            // Recoil climbs the aim a little; you pull it back down.
            a.pitch = min(MAX_PITCH, a.pitch + spec.kick * (if (a.ads) 0.18f else 0.3f) * steady)
        }
        return true
    }

    /** Which part of [t] is at height [z], or null if the bullet passes over or under them. */
    fun zoneAt(t: Actor, z: Float, sideOffset: Float): HitZone? {
        val k = when {
            t.prone -> 0.26f
            t.inCover && t.coverLow && !t.peeking -> 0.4f // ducked right down behind it
            t.crouching -> 0.62f
            else -> 1f
        }
        val headTop = 1.84f * k
        return when {
            z < 0f || z > headTop -> null
            z > 1.55f * k -> HitZone.HEAD
            z < 0.9f * k -> HitZone.LEG
            sideOffset > t.radius * 0.6f -> HitZone.ARM
            else -> HitZone.TORSO
        }
    }

    private fun fireRay(a: Actor, ang: Float, pitch: Float, spec: WeaponSpec): Boolean {
        val dx = cos(ang)
        val dy = sin(ang)
        val slope = kotlin.math.tan(pitch)
        val oz = eyeHeight(a)
        val ox = headX(a)
        val oy = headY(a)
        val wallD = map.castBullet(ox, oy, oz, dx, dy, slope, spec.range)
        val surface = map.hitSurface
        val nx = map.hitNx
        val ny = map.hitNy
        var victim: Actor? = null
        var zone = HitZone.TORSO
        var bestT = wallD
        for (t in actors) {
            if (!t.alive || t.team == a.team) continue
            val fx = headX(t) - ox
            val fy = headY(t) - oy
            val along = fx * dx + fy * dy
            if (along < 0f || along > bestT) continue
            val perp2 = fx * fx + fy * fy - along * along
            val rr = t.radius + 0.04f
            if (perp2 > rr * rr) continue
            val hitT = max(0f, along - sqrt(rr * rr - perp2))
            if (hitT >= bestT) continue
            // Check the height where the bullet reaches them, and a bit further in.
            val z = zoneAt(t, oz + slope * hitT, sqrt(perp2)) ?: zoneAt(t, oz + slope * along, sqrt(perp2)) ?: continue
            bestT = hitT
            victim = t
            zone = z
        }
        // A near miss cracks past your head.
        if (a.team != player.team && victim !== player && player.alive) {
            val fx = player.x - a.x
            val fy = player.y - a.y
            val along = fx * dx + fy * dy
            if (along in 0f..bestT && fx * fx + fy * fy - along * along < 1.1f * 1.1f) {
                sound(SoundId.WHIZ, player.x, player.y, 0.55f)
            }
        }
        val mx = ox + dx * 0.55f
        val my = oy + dy * 0.55f
        val hx = ox + dx * bestT
        val hy = oy + dy * bestT
        val hz = oz + slope * bestT
        tracers.add(Tracer(mx, my, hx, hy, a.team, oz - 0.15f + slope * 0.55f, hz))
        if (victim != null) {
            val hit = Damage.compute(spec.damage, zone, bestT)
            repeat(if (zone == HitZone.HEAD) 8 else 4) {
                particles.add(Particle(hx, hy, dx * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    dy * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    0.35f + rnd.nextFloat() * 0.2f, PKind.BLOOD, 0.05f + rnd.nextFloat() * 0.05f, z = hz))
            }
            applyDamage(victim, hit.amount, a, dx, dy, zone, hit.lethal, hz)
            return true
        }
        if (surface >= 0) {
            val sz = map.hitZ
            // Floor and ceiling hits kick dust straight up or down.
            val vz = when (surface) { 1 -> 1f; 2 -> -1f; else -> 0f }
            repeat(3) {
                particles.add(Particle(hx, hy, (nx + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f,
                    (ny + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, 0.18f, PKind.SPARK, 0.12f, z = sz, vz = vz * 2f))
            }
            particles.add(Particle(hx, hy, nx * 0.4f, ny * 0.4f, 0.6f, PKind.DUST, 0.15f, z = sz, vz = vz * 0.4f))
        }
        return false
    }

    fun applyDamage(
        v: Actor, dmg: Float, src: Actor?, dx: Float, dy: Float,
        zone: HitZone = HitZone.TORSO, lethal: Boolean = false, hitZ: Float = 1.3f, explosive: Boolean = false,
    ) {
        if (!v.alive) return
        var dmg = dmg
        var lethal = lethal
        if (v === player && src != null && src.team != playerTeam) {
            dmg *= difficulty.damageToYou
            if (lethal && !difficulty.headshotsKillYou) { lethal = false; dmg *= ZoneTable.STANDARD.head }
        }
        val headshot = zone == HitZone.HEAD
        val dealt = if (lethal) v.hp else min(v.hp, dmg)
        v.hp -= if (lethal) v.hp + 1f else dmg
        v.lastHitZone = zone
        if (src === player && v.team != playerTeam) {
            v.lastPlayerDamage = time
            stats.damageDealt += dealt.toInt()
            stats.zoneHits[zone.ordinal]++
            addScore(dealt.toInt() * Points.PER_DAMAGE)
            damageNumbers.add(DamageNumber(v.x, v.y, hitZ, dealt.toInt().coerceAtLeast(1), zone, v.hp <= 0f))
            if (damageNumbers.size > 30) damageNumbers.removeAt(0)
        }
        v.lastHitExplosive = explosive
        v.timeSinceHit = 0f
        v.hitFlash = 0.12f
        v.x += dx * 0.03f
        v.y += dy * 0.03f
        pushOut(v)
        if (v === player) {
            stats.hitsTaken++
            shake = min(0.6f, shake + 0.25f)
            if (src != null && src !== v) {
                damageDir = atan2(src.y - v.y, src.x - v.x)
                damageDirTimer = 1f
            }
            sound(SoundId.HURT, v.x, v.y)
        } else {
            sound(SoundId.HIT, v.x, v.y, 0.7f)
            if (v.hp > 0f) {
                if (v.team == playerTeam) say(v, VoiceLine.HIT, 0.35f, 5f) else say(v, VoiceLine.H_HIT, 0.3f, 4f)
            }
        }
        if (src === player && v.team != playerTeam) {
            hitMarker = 0.15f
            if (headshot) {
                headshotMarker = 1.2f
                stats.headshots++
                sound(SoundId.HEADSHOT, player.x, player.y, 0.8f)
            } else sound(SoundId.HITMARK, v.x, v.y, 0.5f)
        }
        val unaware = (v.brain as? EnemyBrain)?.let { it.hunting == null } ?: false
        // A killing shot drops them before they can shout or turn.
        if (v.hp <= 0f) kill(v, src, dx, dy, unaware && v.team != playerTeam)
        else if (src != null && src !== v) v.brain?.onDamaged(this, v, src)
    }

    private fun kill(v: Actor, src: Actor?, dx: Float, dy: Float, unaware: Boolean = false, silent: Boolean = false) {
        v.alive = false
        v.hp = 0f
        v.deathTime = time
        v.deathDir = atan2(dy, dx)
        // Four ways to go down, so bodies don't all look the same; explosions throw them.
        if (!silent) v.deathAnim = when {
            v.lastHitExplosive -> 0
            v.lastHitZone == HitZone.HEAD -> if (rnd.nextBoolean()) 0 else 2
            v.lastHitZone == HitZone.LEG -> 2
            else -> rnd.nextInt(4)
        }
        val slide = if (silent) 0.05f else if (v.lastHitExplosive) 1.1f else if (v.deathAnim == 0) 0.35f else 0.15f
        for (k in 0 until 6) { v.x += dx * slide / 6f; v.y += dy * slide / 6f; pushOut(v) }
        if (v !== player) dropWeapon(v)
        val rot = atan2(dy, dx)
        decals.add(Decal(v.x + dx * 0.2f, v.y + dy * 0.2f, rnd.nextFloat() * TAU, DecalKind.BLOOD, 0.45f + rnd.nextFloat() * 0.2f))
        decals.add(Decal(v.x + dx * 0.25f, v.y + dy * 0.25f, rot, DecalKind.CORPSE, 1f, v))
        sound(SoundId.DEATH, v.x, v.y, if (silent) 0.3f else 0.8f)
        if (v.team != playerTeam) {
            if (src === player) {
                stats.kills++
                addScore(Points.KILL, "+${Points.KILL} KILL")
                if (v.lastHitZone == HitZone.HEAD && !v.lastHitExplosive) addScore(Points.HEADSHOT_KILL, "+${Points.HEADSHOT_KILL} HEADSHOT")
                if (v.lastHitExplosive) addScore(Points.GRENADE_KILL, "+${Points.GRENADE_KILL} GRENADE")
                if (silent) addScore(Points.TAKEDOWN, "+${Points.TAKEDOWN} SILENT TAKEDOWN")
                else if (unaware) addScore(Points.UNAWARE, "+${Points.UNAWARE} UNAWARE")
                if (unaware) stats.unawareKills++
            } else if (src?.team == playerTeam) {
                stats.squadKills++
                if (time - v.lastPlayerDamage < 5f) addScore(Points.ASSIST, "+${Points.ASSIST} ASSIST")
            }
            clearPending = true
            when {
                src?.role == Role.TEAMMATE -> say(src, VoiceLine.TANGO_DOWN, 0.8f)
                src === player -> randomTeammate()?.let { say(it, VoiceLine.NICE_SHOT, 0.35f, 6f) }
            }
            // A hostile who saw it happen has found the body.
            actors.filter { it.alive && it.team == v.team && canSee(it, v, rad(65f), 12f) }
                .minByOrNull { dist2(it.x, it.y, v.x, v.y) }
                ?.let { bodyFound(it, v) }
            if (hostilesLeft == 0) toast("Building clear")
        } else {
            nearestTeammate(v.x, v.y)?.let { say(it, VoiceLine.MAN_DOWN, 1f, 0f) }
            if (v.role == Role.TEAMMATE) toast("${v.callsign} is down!")
        }
        if (v === player) {
            phase = Phase.LOST
            phaseTime = 0f
        }
        if (decals.size > 400) decals.removeAt(0)
    }

    /** The weapon falls to the floor with what's in the magazine plus some spare rounds. */
    private fun dropWeapon(v: Actor) {
        val ws = v.weapons.getOrNull(v.weaponIndex) ?: return
        val spec = ws.spec
        val spare = if (v.infiniteAmmo) {
            if (spec.perShell) 3 + rnd.nextInt(6) else spec.magSize * (1 + rnd.nextInt(2)) / (if (rnd.nextBoolean()) 2 else 1)
        } else ws.reserve
        val a = rnd.nextFloat() * TAU
        val p = Pickup(v.x + cos(a) * 0.45f, v.y + sin(a) * 0.45f, rnd.nextFloat() * TAU, spec, ws.mag + spare)
        val x0 = p.x
        val y0 = p.y
        if (map.blocks(floor(x0).toInt(), floor(y0).toInt(), Block.MOVE)) { p.x = v.x; p.y = v.y }
        pickups.add(p)
        sound(SoundId.WEAPON_DROP, p.x, p.y, 0.6f)
        if (pickups.size > 40) pickups.removeAt(0)
    }

    /**
     * Walking over a dropped weapon takes its ammo for any of your guns that use the same round,
     * up to the most you can carry. Standing on one you don't have lets you swap for it.
     */
    private fun updatePickups(input: Input) {
        val p = player
        nearPickup = null
        nearPickupFull = false
        val swap = input.pickUp
        input.pickUp = false
        if (!p.alive) return
        var best: Pickup? = null
        var bestD = 1.3f
        for (pk in pickups) {
            val d = dist(p.x, p.y, pk.x, pk.y)
            if (d < bestD) { bestD = d; best = pk }
        }
        val pk = best ?: return
        nearPickup = pk
        if (pk.ammo > 0) {
            var taken = 0
            // The weapon in your hands first, then the others.
            val order = listOf(p.weapon) + p.weapons.filter { it !== p.weapon }
            for (ws in order) {
                if (ws.spec.ammo != pk.spec.ammo) continue
                val space = ws.spec.reserve - ws.reserve
                if (space <= 0) continue
                val take = min(space, pk.ammo)
                ws.reserve += take
                pk.ammo -= take
                taken += take
                if (pk.ammo == 0) break
            }
            if (taken > 0) {
                sound(SoundId.AMMO, p.x, p.y, 0.8f)
                addScore(0, "+$taken ${pk.spec.ammo.label}")
            } else if (p.weapons.any { it.spec.ammo == pk.spec.ammo }) {
                nearPickupFull = true
            }
        }
        val owned = p.weapons.any { it.spec.same(pk.spec) }
        if (swap && !owned) {
            val old = p.weapon
            pickups.add(Pickup(p.x, p.y, rnd.nextFloat() * TAU, old.spec, old.mag + old.reserve))
            val ws = WeaponState(pk.spec)
            ws.mag = min(pk.spec.magSize, pk.ammo)
            ws.reserve = min(pk.spec.reserve, pk.ammo - ws.mag)
            p.weapons[p.weaponIndex] = ws
            pickups.remove(pk)
            p.reloadTimer = 0f
            p.cooldown = 0.4f
            p.switchTime = time
            sound(SoundId.SWITCH, p.x, p.y, 0.8f)
            toast("Picked up ${pk.spec.name}")
            nearPickup = null
        } else if (owned && pk.ammo == 0) {
            pickups.remove(pk) // nothing left worth having
            nearPickup = null
        }
    }

    fun addScore(points: Int, popup: String? = null) {
        stats.score += points
        if (popup != null) {
            scorePopups.add(ScorePopup(popup))
            if (scorePopups.size > 4) scorePopups.removeAt(0)
        }
    }

    fun startReload(a: Actor) {
        val ws = a.weapon
        val spec = ws.spec
        if (a.reloading || ws.mag >= spec.magSize || (ws.reserve <= 0 && !a.infiniteAmmo)) return
        val t = when {
            spec.perShell -> spec.emptyReloadTime + spec.reloadTime
            ws.mag == 0 -> spec.emptyReloadTime
            else -> spec.reloadTime
        }
        a.reloadTimer = t
        a.reloadTotal = t
        val sid = when (spec.cls) {
            WeaponClass.PISTOL -> SoundId.RELOAD_PISTOL
            WeaponClass.SMG -> SoundId.RELOAD_SMG
            WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SNIPER -> SoundId.RELOAD_RIFLE
            WeaponClass.SHOTGUN, WeaponClass.MELEE -> null
        }
        if (sid != null) sound(sid, a.x, a.y, if (a === player) 0.8f else 0.4f)
        when {
            a === player -> if (say(a, VoiceLine.RELOADING, 0.5f, 6f)) randomTeammate()?.let { say(it, VoiceLine.COVERING, 0.6f) }
            a.team == playerTeam -> say(a, VoiceLine.RELOADING, 0.6f, 6f)
            else -> if (!say(a, VoiceLine.H_RELOADING, 0.5f, 6f)) say(a, VoiceLine.COVER_ME, 0.3f, 6f)
        }
    }

    private fun finishReloadStep(a: Actor) {
        val ws = a.weapon
        val spec = ws.spec
        if (spec.perShell) {
            if ((ws.reserve > 0 || a.infiniteAmmo) && ws.mag < spec.magSize) {
                ws.mag++
                if (!a.infiniteAmmo) ws.reserve--
                sound(SoundId.SHELL_IN, a.x, a.y, if (a === player) 0.7f else 0.35f)
            }
            if (ws.mag < spec.magSize && (ws.reserve > 0 || a.infiniteAmmo)) {
                a.reloadTimer = spec.reloadTime
                a.reloadTotal = spec.reloadTime
            } else {
                sound(SoundId.PUMP, a.x, a.y, if (a === player) 0.7f else 0.35f)
            }
        } else {
            val take = if (a.infiniteAmmo) spec.magSize - ws.mag else min(spec.magSize - ws.mag, ws.reserve)
            ws.mag += take
            if (!a.infiniteAmmo) ws.reserve -= take
        }
    }

    fun switchWeapon(a: Actor) {
        if (a.weapons.size < 2) return
        a.weaponIndex = (a.weaponIndex + 1) % a.weapons.size
        a.reloadTimer = 0f
        a.cooldown = 0.35f
        a.bloom = 0f
        a.weapon.burstLeft = 0
        a.switchTime = time
        sound(SoundId.SWITCH, a.x, a.y, 0.6f)
    }

    // ------------------------------------------------------------------ grenades

    /** Throws so the grenade comes to rest roughly [distance] metres away (unless it hits a wall). */
    fun throwGrenade(a: Actor, kind: GrenadeKind, distance: Float, angle: Float = a.facing) {
        val dx = cos(angle)
        val dy = sin(angle)
        val v = distance * GRENADE_DRAG
        grenades.add(Grenade(a.x + dx * 0.4f, a.y + dy * 0.4f, dx * v, dy * v, a, kind))
        a.cooldown = 0.5f
        sound(SoundId.PIN, a.x, a.y, if (a === player) 0.7f else 0.4f)
        sound(SoundId.THROW, a.x, a.y, 0.6f)
        // Smoke and decoys go out quietly.
        if (a.team == playerTeam && kind == GrenadeKind.FRAG) say(a, VoiceLine.FRAG_OUT, 1f, 1f)
        if (a.team == playerTeam && kind == GrenadeKind.FLASH) say(a, VoiceLine.FLASH_OUT, 1f, 1f)
    }

    private fun updateGrenades(dt: Float) {
        val it = grenades.iterator()
        while (it.hasNext()) {
            val g = it.next()
            g.fuse -= dt
            g.bounceCooldown -= dt
            g.spin += hypot(g.vx, g.vy) * dt * 3f
            var bounced = false
            val nx = g.x + g.vx * dt
            if (map.blocks(floor(nx).toInt(), floor(g.y).toInt(), Block.THROWN)) { g.vx = -g.vx * 0.45f; bounced = true } else g.x = nx
            val ny = g.y + g.vy * dt
            if (map.blocks(floor(g.x).toInt(), floor(ny).toInt(), Block.THROWN)) { g.vy = -g.vy * 0.45f; bounced = true } else g.y = ny
            if (bounced && g.bounceCooldown <= 0f && hypot(g.vx, g.vy) > 1f) {
                sound(SoundId.BOUNCE, g.x, g.y, 0.5f)
                g.bounceCooldown = 0.15f
            }
            val f = 1f - min(1f, GRENADE_DRAG * dt)
            g.vx *= f
            g.vy *= f
            if (g.fuse <= 0f) {
                when (g.kind) {
                    GrenadeKind.FRAG -> explodeFrag(g)
                    GrenadeKind.FLASH -> explodeFlash(g)
                    GrenadeKind.SMOKE -> {
                        smokes.add(Smoke(g.x, g.y))
                        sound(SoundId.SMOKE_HISS, g.x, g.y, 0.8f)
                        // A hiss, not a bang: only someone close notices.
                        emitNoise(g.x, g.y, 4f, NoiseKind.DOOR, g.owner)
                    }
                    GrenadeKind.DECOY -> decoys.add(Decoy(g.x, g.y, g.owner))
                }
                it.remove()
            }
        }
    }

    /** Smoke clouds billow; decoys make noise that brings guards over to look. */
    private fun updateSmokeAndDecoys(dt: Float) {
        smokes.removeAll { it.life -= dt; it.life <= 0f }
        for (c in smokes) {
            val r = c.radius
            if (r < 0.3f || rnd.nextFloat() > dt * 14f) continue
            val a = rnd.nextFloat() * TAU
            val k = sqrt(rnd.nextFloat()) * r * 0.8f
            particles.add(Particle(c.x + cos(a) * k, c.y + sin(a) * k, (rnd.nextFloat() - 0.5f) * 0.3f, (rnd.nextFloat() - 0.5f) * 0.3f,
                2.5f + rnd.nextFloat() * 1.5f, PKind.SMOKE, 1.1f + rnd.nextFloat() * 0.6f, z = 0.3f + rnd.nextFloat() * 1.6f, vz = 0.05f))
        }
        val it = decoys.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.life -= dt
            d.nextPing -= dt
            if (d.life <= 0f) { it.remove(); continue }
            if (d.nextPing <= 0f) {
                d.nextPing = 1.5f
                sound(SoundId.DECOY, d.x, d.y, 0.8f)
                emitNoise(d.x, d.y, DECOY_RADIUS, NoiseKind.DOOR, d.owner)
            }
        }
    }

    /** True if a smoke cloud is in the way between two points. */
    fun smokeBetween(ax: Float, ay: Float, bx: Float, by: Float): Boolean {
        for (c in smokes) {
            val r = c.radius * 0.85f
            if (r < 0.3f) continue
            val dx = bx - ax
            val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 < 1e-6f) 0f else clamp(((c.x - ax) * dx + (c.y - ay) * dy) / l2, 0f, 1f)
            if (dist2(ax + dx * t, ay + dy * t, c.x, c.y) < r * r) return true
        }
        return false
    }

    private fun explodeFrag(g: Grenade) {
        sound(SoundId.EXPLOSION, g.x, g.y)
        emitNoise(g.x, g.y, 35f, NoiseKind.FLASH, g.owner)
        particles.add(Particle(g.x, g.y, 0f, 0f, 0.35f, PKind.FIRE, 2.6f))
        repeat(16) {
            val a = rnd.nextFloat() * TAU
            val s = 4f + rnd.nextFloat() * 6f
            particles.add(Particle(g.x, g.y, cos(a) * s, sin(a) * s, 0.25f + rnd.nextFloat() * 0.2f, PKind.SPARK, 0.12f))
        }
        repeat(9) {
            particles.add(Particle(g.x + (rnd.nextFloat() - 0.5f), g.y + (rnd.nextFloat() - 0.5f),
                (rnd.nextFloat() - 0.5f) * 1.5f, (rnd.nextFloat() - 0.5f) * 1.5f,
                2f + rnd.nextFloat() * 1.5f, PKind.SMOKE, 0.6f + rnd.nextFloat() * 0.5f))
        }
        repeat(8) {
            val a = rnd.nextFloat() * TAU
            particles.add(Particle(g.x, g.y, cos(a) * 3f, sin(a) * 3f, 0.8f, PKind.DUST, 0.2f))
        }
        decals.add(Decal(g.x, g.y, rnd.nextFloat() * TAU, DecalKind.SCORCH, 1.1f))
        shakeIfNear(g.x, g.y, 0.6f)
        for (a in actors.toList()) {
            if (!a.alive) continue
            val d = dist(a.x, a.y, g.x, g.y)
            if (d > FRAG_RADIUS || !map.lineClear(g.x, g.y, a.x, a.y, Block.BULLET)) continue
            val dmg = 170f * (1f - d / FRAG_RADIUS).pow(1.2f)
            val len = max(d, 0.01f)
            applyDamage(a, dmg, g.owner, (a.x - g.x) / len, (a.y - g.y) / len, explosive = true)
        }
    }

    private fun explodeFlash(g: Grenade) {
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
                a.team != g.owner.team -> {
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

    /** A live frag close enough to be scary, if there is one. */
    fun dangerousGrenade(x: Float, y: Float, radius: Float = FRAG_RADIUS + 0.5f): Grenade? =
        grenades.firstOrNull { it.kind == GrenadeKind.FRAG && dist(it.x, it.y, x, y) < radius &&
            map.lineClear(it.x, it.y, x, y, Block.BULLET) }

    private fun shakeIfNear(x: Float, y: Float, amount: Float) {
        val d = dist(x, y, player.x, player.y)
        if (d < 14f) shake = min(0.7f, shake + amount * (1f - d / 14f))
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
        if (kind == NoiseKind.STEP && team == playerTeam) return
        if (source != null && source.seen > 0.5f && kind != NoiseKind.FLASH) return
        val dp = dist(player.x, player.y, x, y)
        // You know where your own squad is when they're right behind you.
        if (team == playerTeam && dp < 5f) return
        val eff = if (map.lineClear(x, y, player.x, player.y, Block.SIGHT)) radius else radius * 0.6f
        if (dp > eff * 1.2f) return
        val strong = kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.FLASH
        ripples.add(Ripple(x, y, if (strong) 1.6f else 0.8f, team, strong))
    }

    // ------------------------------------------------------------------ vision

    /** How directly a point is in front of the player: 1 on screen, fading just past the edges. */
    fun coneFactor(x: Float, y: Float): Float {
        val p = player
        val d = dist(p.x, p.y, x, y)
        if (d > VIEW_RANGE) return 0f
        val diff = abs(angleDiff(p.facing, atan2(y - p.y, x - p.x)))
        return when {
            diff <= SHARP_HALF -> 1f
            diff >= FADE_HALF -> 0f
            else -> (FADE_HALF - diff) / (FADE_HALF - SHARP_HALF)
        }
    }

    /** "Seen" = on the player's screen with a clear line of sight (drives markers and aim assist). */
    private fun updateSeen(dt: Float) {
        val p = player
        for (a in actors) {
            if (a === p) { a.seen = 1f; continue }
            if (!a.alive) { a.seen = 0f; continue }
            var target = 0f
            val d = dist(p.x, p.y, a.x, a.y)
            if (d < VIEW_RANGE && map.lineClear(headX(p), headY(p), a.x, a.y, Block.SIGHT) &&
                (d < 1.6f || !smokeBetween(headX(p), headY(p), a.x, a.y))) target = coneFactor(a.x, a.y)
            if (a.revealTimer > 0f) target = max(target, 0.9f)
            a.seen = if (target > a.seen) min(target, a.seen + dt * 10f) else max(target, a.seen - dt * 3f)
        }
    }

    private var noRadioToast = -99f

    /** Standing at the intel (or the radio) works on it; it's done when the bar fills. */
    private fun checkObjectives(dt: Float) {
        val p = player
        if (map.hasRadio && !radioCut && dist(p.x, p.y, map.radioX, map.radioY) < 1.1f) {
            if (radioProgress == 0f) toast("Cutting the radio…")
            radioProgress = min(1f, radioProgress + dt / RADIO_CUT_TIME)
            if (radioProgress >= 1f) {
                radioCut = true
                if (!alarm) addScore(Points.SABOTAGE, "+${Points.SABOTAGE} RADIO CUT")
                toast(if (alarm) "Radio cut" else "Radio cut: nobody can call the alarm in")
                sound(SoundId.PICKUP, p.x, p.y)
            }
        }
        val reach = if (level.intelTime > 0f) 1.1f else 0.9f
        if (!intelTaken && dist(p.x, p.y, map.intelX, map.intelY) < reach) {
            if (level.intelTime > 0f && intelProgress == 0f) toast("Downloading… stay with it")
            intelProgress = if (level.intelTime > 0f) min(1f, intelProgress + dt / level.intelTime) else 1f
        }
        if (!intelTaken && intelProgress >= 1f) {
            intelTaken = true
            addScore(Points.INTEL, "+${Points.INTEL} INTEL")
            toast(level.intelDone)
            sound(SoundId.PICKUP, p.x, p.y)
            randomTeammate()?.let { say(it, VoiceLine.INTEL, 1f, 0f) }
        }
        if (intelTaken && map.tile(floor(p.x).toInt(), floor(p.y).toInt()) == Tile.EXTRACT) {
            phase = Phase.WON
            phaseTime = 0f
            addScore(Points.EXTRACT, "+${Points.EXTRACT} EXTRACTED")
            if (!alarm) addScore(Points.GHOST, "+${Points.GHOST} GHOST: NO ALARM")
            val bonus = max(0, (600f - time).toInt()) * Points.TIME_BONUS_PER_SECOND
            if (bonus > 0) addScore(bonus, "+$bonus TIME BONUS")
            toast("Mission complete")
        }
    }

    // ------------------------------------------------------------------ fx

    private fun updateFx(dt: Float) {
        shake = max(0f, shake - dt * 1.8f)
        whiteout = max(0f, whiteout - dt * 0.9f)
        damageDirTimer = max(0f, damageDirTimer - dt)
        hitMarker = max(0f, hitMarker - dt)
        headshotMarker = max(0f, headshotMarker - dt)
        damageNumbers.removeAll { it.life -= dt; it.life <= 0f }
        scorePopups.removeAll { it.life -= dt; it.life <= 0f }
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
            p.z = max(0.01f, p.z + p.vz * dt)
            if (p.kind == PKind.BLOOD || p.kind == PKind.CASING || p.kind == PKind.SPARK) p.vz -= 9f * dt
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
        /** Half the horizontal field of view in first person. */
        val SHARP_HALF = rad(36f)
        val FADE_HALF = rad(44f)
        const val GRENADE_DRAG = 2.4f
        val MAX_PITCH = rad(70f)
        /** Seconds to drop prone or get back up. */
        const val PRONE_TIME = 0.45f
        const val FRAG_RADIUS = 5f
        const val TACTICALS_PER_SLOT = 2
        /** How far a decoy's noise carries. */
        const val DECOY_RADIUS = 10f
        const val TAKEDOWN_RANGE = 1.5f
        /** How close a wall or low cover must be to take cover against it. */
        const val COVER_REACH = 0.85f
        /** Sliding along a wall in cover, metres per second. */
        const val COVER_SPEED = 1.4f
        /** How far you lean out round a corner. */
        const val LEAN = 0.5f
        /** Eye height ducked right down behind low cover. */
        const val HUNKER_EYE = 0.62f
        /** Seconds your squad stays weapons free after you fire an unsuppressed shot or throw a grenade. */
        const val LOUD_TIME = 12f
        /** Seconds at the radio set to cut it. */
        const val RADIO_CUT_TIME = 2.5f
    }
}
