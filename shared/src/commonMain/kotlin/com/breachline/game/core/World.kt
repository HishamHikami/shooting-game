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

/** How hard your aim is pulled onto a hostile in sight. */
enum class AimAssist { OFF, LOW, HIGH }

/** What one of your shots did: hit him, hit him in the head, or put him down. */
enum class HitKind { HIT, HEAD, KILL }

/** What the touch controls ask for this frame. */
class Input {
    var moveX = 0f
    var moveY = 0f
    var aimX = 0f
    var aimY = 0f
    /** 0..1 how far the aim stick is pushed. */
    var aimLen = 0f
    /** The thumb just came off the aim stick, last pushed this way (for release-to-fire). */
    var aimRelease = false
    var releaseX = 0f
    var releaseY = 0f
    /** A quick tap on the aim stick: snap onto the nearest hostile in sight and fire. */
    var aimTap = false
    var crouch = false
    var reload = false
    var switchWeapon = false
    var cycleMode = false
    /** Throw what's in tactical slot 1 / slot 2. */
    var tac1 = false
    var tac2 = false
    /** An order for the squad, given this frame. */
    var order: Order? = null
    /** Step the view out a level (the VIEW button), and the pinch this frame (<1 opens the view out... >1 in). */
    var zoomStep = false
    var zoomScale = 1f
    /** Mark the hostile you're aiming at for the squad; take down the one you're behind. */
    var mark = false
    var takedown = false
    /** Set off the demolition charges. */
    var detonate = false
    /** Hand the hostage to a squadmate to keep safe, or have them bring her back. */
    var hostageOrder = false
    /** Switch your weapon light (and your squad's) on or off. */
    var light = false
    /** Take the uniform off the guard lying here. */
    var uniform = false
    /** Take the gun off the body lying here, in place of the one in your hands. */
    var takeGun = false
    /** Something asked of one squadmate (by actor id): see [Ask]. */
    var ask: Pair<Int, Ask>? = null
    /** Which team your orders go to from now: -1 everyone, else a [FireTeam] ordinal. */
    var team: Int? = null
    /** A squadmate (by id) moved into a team, in the field. */
    var assign: Pair<Int, FireTeam>? = null
    /** HUSH: tell the squad to stop chatting for now (see [SquadTalk.hush]). */
    var hush: Boolean? = null

    fun clearEdges() {
        aimRelease = false
        aimTap = false
        mark = false
        takedown = false
        detonate = false
        hostageOrder = false
        light = false
        uniform = false
        takeGun = false
        ask = null
        hush = null
        order = null
        team = null
        assign = null
        zoomStep = false
        zoomScale = 1f
        reload = false
        switchWeapon = false
        cycleMode = false
        tac1 = false
        tac2 = false
    }
}

class Stats {
    var shots = 0
    var hits = 0
    var kills = 0
    var squadKills = 0
    var alerts = 0
    var takedowns = 0
    /** Hostiles killed by fire, blasts or flying objects you set off. */
    var environmentKills = 0
    /** Hostiles who surrendered and were tied up. */
    var captured = 0
    /** Prisoners who told you where their mates were. */
    var questioned = 0
    var revives = 0
}

class World(
    val level: Level = Campaign.DUST_GATE,
    val loadout: Loadout = Loadout.DEFAULT,
    val seed: Long = Random.nextLong(),
    /** The soldiers you picked from the [Roster] (the campaign), or null for a squad made up on the spot. */
    val squad: List<Recruit>? = null,
) {
    val map = GameMap(level.rows, level.theme, level.furniture)
    val rnd = Random(seed)
    val paths = Pathfinder(map)
    val chem = Chem(this)
    val power = Power(this)
    /** The buildings, for their roofs (see [Roofs]). */
    val roofs = Roofs(map)
    /** The mission score: leadership and the job done, more than kills (see [Merit]). */
    val score = Score()
    private var lastFriendlyFire = -99f

    fun award(m: Merit) = score.add(m, time)

    // ------------------------------------------------------------------ takedowns and marked targets

    /**
     * A guard you can take down quietly right now: close, unaware of you (or stunned), and you're
     * behind him. Any weapon in your hands will do.
     */
    fun takedownTarget(): Actor? {
        val p = player
        if (!p.active) return null
        return actors.filter { t ->
            t.alive && !t.surrendered && t.team != playerTeam && dist(t.x, t.y, p.x, p.y) < TAKEDOWN_REACH &&
                (t.stunTimer > 0f || (t.brain?.alerted != true && abs(angleDiff(t.facing, atan2(p.y - t.y, p.x - t.x))) > TAKEDOWN_BEHIND))
        }.minByOrNull { dist2(it.x, it.y, p.x, p.y) }
    }

    // ------------------------------------------------------------------ guns and rounds off the dead

    /** A gun worth having: it fires rounds (not a dog's teeth or a blade). */
    private fun usable(ws: WeaponState?) = ws != null && ws.spec.ammo != AmmoType.NONE && ws.spec.magSize > 0

    /** The body lying here whose gun you could take: dead, on their side, not a gun you already carry. */
    fun gunCandidate(): Actor? {
        val p = player
        if (!p.active || silo.carrying) return null
        return actors.filter { b ->
            !b.alive && b.team != playerTeam && b !== p && dist(b.x, b.y, p.x, p.y) < LOOT_REACH &&
                usable(b.weapons.firstOrNull()) && p.weapons.none { it.spec.id == b.weapons[0].spec.id }
        }.minByOrNull { dist2(it.x, it.y, p.x, p.y) }
    }

    /** Swap the gun in your hands for the one on the body here; yours stays on the body (you can swap back). */
    fun takeGun() {
        val b = gunCandidate() ?: return
        val p = player
        val his = b.weapons[0]
        val spec = his.spec
        val got = if (b.scavenged) his else WeaponState(spec).apply {
            // What was left in his magazine, and his spare rounds.
            mag = his.mag.coerceIn(0, spec.magSize)
            reserve = spec.magSize * LOOT_MAGS
        }
        b.weapons[0] = p.weapon
        b.scavenged = true
        p.weapons[p.weaponIndex] = got
        p.reloadTimer = 0f
        p.cooldown = 0.4f
        p.bloom = 0f
        viewWidth = VIEW_WIDTH
        sound(SoundId.PICKUP, p.x, p.y, 0.8f)
        toast("Took his ${spec.name} · ${got.mag + got.reserve} rounds")
    }

    /**
     * Walking over a body, you take its spare rounds, if they fit a gun you carry (a shotgunner's shells
     * only if you've a shotgun). Taken once per body.
     */
    private fun scavengeAmmo() {
        val p = player
        if (!p.active) return
        for (b in actors) {
            if (b.alive || b.scavenged || b.team == playerTeam || dist(b.x, b.y, p.x, p.y) > SCAVENGE_REACH) continue
            val his = b.weapons.firstOrNull()
            if (!usable(his)) continue
            val type = his!!.spec.ammo
            var took = 0
            for (ws in p.weapons) {
                if (ws.spec.ammo != type) continue
                val room = ws.spec.reserve - ws.reserve
                if (room <= 0) continue
                val n = min(room, his.spec.magSize * SCAVENGE_MAGS)
                ws.reserve += n
                took += n
            }
            if (took > 0) {
                b.scavenged = true
                sound(SoundId.PICKUP, p.x, p.y, 0.6f)
                toast("+$took ${type.label} rounds")
            }
        }
    }

    /** [a] takes [t] down at close quarters: quick, quiet (only someone right there hears it). */
    fun takedown(a: Actor, t: Actor) {
        val dx = t.x - a.x
        val dy = t.y - a.y
        val len = max(hypot(dx, dy), 0.05f)
        a.facing = atan2(dy, dx)
        sound(SoundId.KNIFE, t.x, t.y, 0.6f)
        if (a === player) { stats.takedowns++; award(Merit.TAKEDOWN) }
        if (a.team == playerTeam) bets.onTakedown(a)
        t.lastZone = null
        applyDamage(t, 999f, a, dx / len, dy / len, quiet = true)
        emitNoise(t.x, t.y, 2f, NoiseKind.STEP, a)
    }

    /** The hostile you've marked for the squad to take down, and who's doing it. */
    var marked: Actor? = null
        private set
    var markedBy: Actor? = null
        private set

    /**
     * The hostile you'd mark: anyone you know about within [MARK_RANGE] and [MARK_CONE] either side of the way
     * you face (looking his way is enough; no need to aim at him), behind cover or a wall or not: on screen
     * now, seen in the last [MARK_MEMORY] seconds (you know where he went), shown to you by a scout, or in
     * sight of one of the squad. Of several, the one nearest your facing line, then the nearest, and a
     * guard who hasn't noticed you before one who has. [skip] (the one already marked) is passed over if
     * there's anyone else, so a second tap switches the mark.
     */
    fun markCandidate(skip: Actor? = null, skipAll: Set<Actor> = emptySet()): Actor? {
        val p = player
        if (!p.active) return null
        var best: Actor? = null
        var bestScore = Float.MAX_VALUE
        var fallback: Actor? = null
        for (t in actors) {
            if (!t.alive || t.surrendered || t.team == playerTeam || t.boarded || t in skipAll) continue
            val d = dist(p.x, p.y, t.x, t.y)
            // Close enough to take down yourself: not one for the squad.
            if (d > MARK_RANGE || d < MARK_MIN) continue
            val off = abs(angleDiff(p.facing, atan2(t.y - p.y, t.x - p.x)))
            if (off > MARK_CONE) continue
            if (!known(t)) continue
            if (t === skip) { fallback = t; continue }
            val unaware = t.brain?.alerted != true
            val score = off / MARK_CONE + d / MARK_RANGE * 0.6f - (if (unaware) 0.25f else 0f)
            if (score < bestScore) { bestScore = score; best = t }
        }
        return best ?: fallback
    }

    /** Whether you know where [t] is: on screen, seen a moment ago, shown by a scout, or one of the squad can see him. */
    fun known(t: Actor): Boolean =
        t.seen >= 0.5f || t.revealTimer > 0f || time - t.lastSeenAt < MARK_MEMORY ||
            squadmates().any { it.active && dist(it.x, it.y, t.x, t.y) < MARK_SQUAD_SIGHT && floors.same(it.x, it.y, t.x, t.y) && sightClear(it.x, it.y, t.x, t.y) }

    /**
     * GO AHEAD: where [m] goes to have a look, the way you're facing. Not just the spot you're looking at
     * (that's often the nearest wall): out that way, round whatever's in between, as far as [SCOUT_RANGE];
     * the furthest place that way they can get to without a long way round.
     */
    fun scoutSpot(m: Actor, bearing: Float): Pair<Float, Float> {
        val cx = cos(bearing); val cy = sin(bearing)
        var d = SCOUT_RANGE
        while (d >= 6f) {
            for (side in floatArrayOf(0f, 2f, -2f, 4f, -4f)) {
                val x = player.x + cx * d - cy * side
                val y = player.y + cy * d + cx * side
                if (!map.inBounds(floor(x).toInt(), floor(y).toInt()) || !walkable(x, y) || !floors.same(x, y, player.x, player.y)) continue
                val path = paths.find(floor(m.x).toInt(), floor(m.y).toInt(), floor(x).toInt(), floor(y).toInt(), maxNodes = 3000) ?: continue
                if (path.size < d * 2.2f + 8f) return x to y
            }
            d -= 3f
        }
        // Nowhere out that way: as far as you're looking, short of the first wall.
        val near = max(2f, map.castRay(player.x, player.y, cx, cy, SCOUT_RANGE, Block.MOVE) - 1f)
        return player.x + cx * near to player.y + cy * near
    }

    /** HOLD DOOR: the door nearest you, within reach. */
    fun doorToHold(): Door? = map.doors.filter { !it.destroyed && dist(it.x + 0.5f, it.y + 0.5f, player.x, player.y) < DOOR_NEAR }
        .minByOrNull { dist2(it.x + 0.5f, it.y + 0.5f, player.x, player.y) }

    /** HIDE BODY: the nearest enemy body nobody's found yet, close by. */
    fun bodyToHide(): Decal? = decals.filter { it.kind == DecalKind.CORPSE && !it.found && it.actor?.team != playerTeam && dist(it.x, it.y, player.x, player.y) < BODY_NEAR }
        .minByOrNull { dist2(it.x, it.y, player.x, player.y) }

    /**
     * Where to drag a body found at (x, y): a tucked-away spot (a corner, the end of a passage) 3 to 12 m off
     * that you can get to, out of sight of every hostile still about. The nearer and the more shut in, the better.
     */
    fun hideSpot(x: Float, y: Float): Pair<Float, Float> {
        val foes = actors.filter { it.alive && !it.downed && it.team != playerTeam && !it.surrendered && it.role != Role.DOG }
        var best: Pair<Float, Float>? = null
        var bestScore = Float.MAX_VALUE
        val cx = floor(x).toInt(); val cy = floor(y).toInt()
        for (ty in cy - 12..cy + 12) for (tx in cx - 12..cx + 12) {
            if (!map.inBounds(tx, ty) || !map.tile(tx, ty).isFloor) continue
            val px = tx + 0.5f; val py = ty + 0.5f
            val d = dist(px, py, x, y)
            if (d < 3f || d > 12f || roofs.at(px, py) != roofs.at(x, y) && roofs.at(x, y) >= 0) continue
            // How open it is: of eight ways out, how far you can see down each.
            var open = 0f
            for (k in 0 until 8) { val r = k * PI_F / 4f; open += map.castRay(px, py, cos(r), sin(r), 8f, Block.SIGHT) }
            var score = open + d * 0.6f
            for (g in foes) if (dist(g.x, g.y, px, py) < 30f && sightClear(g.x, g.y, px, py)) score += 100f
            if (score >= bestScore) continue
            if (!floors.same(x, y, px, py)) continue
            val path = paths.find(floor(x).toInt(), floor(y).toInt(), tx, ty, maxNodes = 1500) ?: continue
            if (path.size > d * 2.2f + 8f) continue
            best = px to py; bestScore = score
        }
        return best ?: (x to y)
    }

    /** Who a tap on MARK would mark now: someone else if a mark's already on, else whoever's in front of you. */
    fun markPreview(): Actor? =
        if (waiting) markCandidate(skipAll = syncMarks.map { it.target }.toSet())
        else markCandidate(skip = marked?.takeIf { it.alive && !it.surrendered })

    /**
     * Marks the hostile in front of you ([markPreview]), and hands him to the squadmate best placed to sneak up behind
     * him and take him down by hand (the pointman first, then whoever has the shortest way round to
     * him). Nobody just shoots him from where they stand: they move up on him first. Only a guard who's
     * already fighting is fair game for a shot from wherever there's a clean one.
     */
    fun mark(): Boolean {
        if (waiting) return markSync()
        val t = markPreview() ?: run { toast("Look towards a hostile (within ${MARK_RANGE.toInt()} m) to mark him"); return false }
        markedBy?.let { (it.brain as? TeammateBrain)?.dropTask() }
        marked = t
        markedBy = null
        val fighting = t.brain?.alerted == true
        player.emote(Emote.ORDER, time)
        player.emoteText = "TAKE HIM"
        // A team picked: one of that team takes him.
        val who = taker(t, members(orderTeam).filter { m -> syncMarks.none { it.by === m } }, fighting) ?: run {
            toast("Nobody can get to him")
            marked = null
            return false
        }
        markedBy = who
        (who.brain as TeammateBrain).takeDown(this, who, t, fighting)
        say(who, VoiceLine.ON_IT, 1f, 0f)
        commandSays("mark", whisper = false)
        return true
    }

    /**
     * Who of [pool] takes [t]. [gun]: he's fighting (or it's a lined-up shot): the best clean shot, the sniper
     * first; nobody with one, whoever gets to one quickest. Otherwise round to his back, the pointman first.
     */
    private fun taker(t: Actor, pool: List<Actor>, gun: Boolean): Actor? {
        var best: Actor? = null
        var bestCost = Float.MAX_VALUE
        if (gun) for (m in pool) {
            if (!m.active || m.dragging != null || m === ops.hostageGuard) continue
            val d = dist(m.x, m.y, t.x, t.y)
            val clean = sightClear(m.x, m.y, t.x, t.y) && map.lineClear(m.x, m.y, t.x, t.y, Block.BULLET)
            val shotRange = if (m.squadRole == SquadRole.SNIPER) 40f else 22f
            if (!clean || d > min(shotRange, m.weapon.spec.reach)) continue
            val cost = d * 0.2f - (if (m.squadRole == SquadRole.SNIPER) 10f else 0f)
            if (cost < bestCost) { bestCost = cost; best = m }
        }
        if (best == null || !gun) for (m in pool) {
            if (!m.active || m.dragging != null || m === ops.hostageGuard) continue
            val path = paths.find(floor(m.x).toInt(), floor(m.y).toInt(), floor(t.x).toInt(), floor(t.y).toInt()) ?: continue
            val cost = path.size - (if (m.squadRole == SquadRole.POINTMAN && !gun) 8f else 0f) + (if (m.squadRole == SquadRole.GUNNER) 6f else 0f)
            if (cost < bestCost) { bestCost = cost; best = m }
        }
        return best
    }

    /**
     * ON MY MARK is on: MARK lines a man up instead (up to [SYNC_MAX]), each for a different one of the squad
     * (of the team picked), who gets a clean shot on him and holds it. On GO they all fire at once.
     */
    private fun markSync(): Boolean {
        if (syncMarks.size >= SYNC_MAX) { toast("$SYNC_MAX lined up: give the GO"); return false }
        val t = markPreview() ?: run { toast("Look towards a hostile (within ${MARK_RANGE.toInt()} m) to line him up"); return false }
        val pool = members(orderTeam).filter { m -> m !== markedBy && syncMarks.none { it.by === m } && !awayOnOwn(m) }
        val who = taker(t, pool, gun = true) ?: run { toast("Nobody free to take him"); return false }
        syncMarks += SyncMark(t, who)
        (who.brain as TeammateBrain).takeDown(this, who, t, shoot = true, sync = true)
        say(who, VoiceLine.ON_IT, 1f, 0f)
        player.emote(Emote.ORDER, time)
        player.emoteText = "ON MY GO"
        commandSays("mark_sync")
        return true
    }

    /** The lined-up marks: dropped once their man's down, or a while after GO. */
    private fun updateSync() {
        syncMarks.removeAll { s -> !s.target.alive || s.target.surrendered || !s.by.active || (s.by.brain as? TeammateBrain)?.let { !it.busyWith(s.target) } == true }
        for (s in syncMarks) {
            val ready = (s.by.brain as? TeammateBrain)?.syncReady == true
            if (ready && !s.saidReady && waiting) { s.saidReady = true; talk.sayOwn(s.by, "rep_ready", gap = 1f) }
        }
        if (!waiting && time - goAt > 15f && syncMarks.isNotEmpty()) clearSync()
    }


    /** The marked target's done with (dead, gave up, or the job was dropped). */
    fun clearMark() {
        marked = null
        markedBy = null
    }

    /**
     * How many metres across the view shows: [VIEW_WIDTH] normally, further out with a gun that allows
     * it (see [maxView]). Opened out, you look further ahead and move slowly.
     */
    var viewWidth = VIEW_WIDTH
        private set
    val zoomedOut get() = viewWidth > VIEW_WIDTH + 0.5f
    /** 0..1: how far out the view is, of what this gun allows. */
    val zoomK get() = player.weapon.spec.maxView.let { if (it <= VIEW_WIDTH) 0f else ((viewWidth - VIEW_WIDTH) / (it - VIEW_WIDTH)).coerceIn(0f, 1f) }
    private var runHeld = 0f

    /** The VIEW button: normal, half way out, all the way out, and back. */
    private fun nextViewStep(cur: Float, max: Float): Float {
        if (max <= VIEW_WIDTH + 0.5f) return VIEW_WIDTH
        return listOf(VIEW_WIDTH + (max - VIEW_WIDTH) / 2f, max).firstOrNull { it > cur + 0.5f } ?: VIEW_WIDTH
    }

    /**
     * Hostiles you should know about, even off screen: 2 = onto you (he can see you and is fighting,
     * the dog's after you, the sniper's on you), 1 = getting suspicious, or seen by your squad.
     */
    val threats = HashMap<Actor, Int>()
    private var threatTimer = 0f
    /** Someone's onto you right now (the camera pulls back to show more). */
    val underFire get() = threats.containsValue(2)

    private fun updateThreats(dt: Float) {
        threatTimer -= dt
        if (threatTimer > 0f) return
        threatTimer = 0.1f
        threats.clear()
        val p = player
        if (!p.alive) return
        val squad = squadmates().filter { it.active }
        for (a in actors) {
            if (!a.alive || a.surrendered || a.team == playerTeam) continue
            val d = dist(a.x, a.y, p.x, p.y)
            val sees = d < THREAT_RANGE && sightClear(a.x, a.y, p.x, p.y)
            val b = a.brain
            val level = when {
                b is SniperBrain && b.target != null -> 2
                b is DogBrain && b.target != null -> 2
                sees && (b?.alerted == true || a.muzzleFlash > 0f) -> 2
                sees && (b?.awareness ?: 0f) > 0.15f -> 1
                squad.any { m -> canSee(m, a, PI_F, 14f) } -> 1
                // The security room's feeds: every hostile on your floor.
                facility.cctv && floors.same(a.x, a.y, p.x, p.y) && a.role != Role.SCIENTIST -> 1
                else -> 0
            }
            if (level > 0) threats[a] = level
        }
    }

    /** A guard has seen one of yours: it costs you, and it's counted. */
    fun spotted() {
        stats.alerts++
    }
    val actors = ArrayList<Actor>()
    private var convoyCrews: List<List<Actor>> = emptyList()
    private var convoyQrf: List<Actor> = emptyList()
    val player: Actor
    val playerTeam = Team.BLUE
    val stats = Stats()

    var time = 0f
    var phase = Phase.PLAYING
    var phaseTime = 0f
    var intelTaken = false
    /** The extraction helicopter, once called. */
    var heli: Helicopter? = null
        private set
    /** 0..1 of the intel download (levels with a download time). */
    var intelProgress = 0f
    /** The radio is still working: a guard who spots you can call the alarm in. */
    var radioUp = map.radioX >= 0f
        private set
    var radioProgress = 0f
    var alarm = false
        private set
    private var callTimer = -1f
    private var caller: Actor? = null
    /** Counts down to the next ring of the alarm siren, and the next burst of a guard calling it in. */
    private var alarmRing = 0f
    private var callChatter = 0f
    /** Changes whenever the map changes shape (crates smashed, doors burnt, glass broken). */
    var mapVersion = 0
        internal set

    // Feedback for the renderer / HUD.
    var shake = 0f
    var whiteout = 0f
    var damageDir = 0f
    var damageDirTimer = 0f
    var hitMarker = 0f
    /** Where your shots landed lately: a mark on the target, a different one for a headshot or a kill. */
    class HitMark(val x: Float, val y: Float, val kind: HitKind, val at: Float)
    val hitMarks = ArrayList<HitMark>()

    val sounds = ArrayList<SoundEvent>()
    val voices = ArrayList<VoiceEvent>()
    /** The squad's own talk: answers, chit-chat, reactions, grief (see [SquadTalk]). */
    val talk by lazy { SquadTalk(this) }
    /**
     * How far each pair of the squad has come together (by [SquadTalk.pairKey]: bond points, see
     * [SquadTalk.stepFor]), as saved, and what this mission adds ([bondGains]: kept when it's over).
     */
    var bonds: Map<String, Int> = emptyMap()
    /** This career's chemistry (see [BaseState.sparks]): the talk between a pair who could fall for each other. */
    var sparks: Set<String> = emptySet()
    /** This career's couples (see [BaseState.couples]). */
    var couples: Set<String> = emptySet()
    /** Who Command is with (callsign), if anyone (see [BaseState.partner]). */
    var commandPartner: String? = null
    val bondGains = HashMap<String, Int>()

    fun bondUp(a: String, b: String, n: Int) {
        val k = SquadTalk.pairKey(a, b)
        bondGains[k] = (bondGains[k] ?: 0) + n
    }

    /** [a] says [l], one of the squad's own lines (see [SquadTalk]). */
    fun speak(a: Actor, l: TalkLine) {
        a.lastSpoke = time
        lastVoiceTime = time
        voices.add(VoiceEvent(a, VoiceLine.TALK, l.clip.substringBeforeLast('_'), l))
        a.emote(Emote.TALK, time)
        lastTalk = l
        lastTalkBy = a
        lastTalkAt = time
    }

    /** The last thing said in the squad's own talk, by whom and when (a subtitle when there's no sound). */
    var lastTalk: TalkLine? = null
        private set
    var lastTalkBy: Actor? = null
        private set
    var lastTalkAt = -99f
        private set

    /** HUSH: no words back, just a nod from each of them. It lifts by itself (see [SquadTalk.hush]). */
    fun hushSquad() {
        talk.hush()
        commandSays("hush", whisper = false)
        player.emote(Emote.ORDER, time)
        player.emoteText = "HUSH"
        for (m in squadmates()) if (!m.downed) m.emote(Emote.OK, time)
    }

    /** You ask [m] something: they answer, and go and do it. */
    fun ask(m: Actor, what: Ask) {
        if (!m.alive || m.downed || m.role != Role.TEAMMATE) return
        val b = m.brain as? TeammateBrain ?: return
        player.emote(Emote.ORDER, time)
        player.emoteText = what.label
        when (what) {
            Ask.SCOUT -> {
                val (x, y) = scoutSpot(m, player.facing)
                b.scout(this, m, x, y, player.facing)
            }
            Ask.WATCH -> b.watchThere(this, m, player.facing)
            Ask.OKAY -> {}
            Ask.DOOR -> {
                val d = doorToHold() ?: run { toast("No door close by to hold"); return }
                val cx = d.x + 0.5f; val cy = d.y + 0.5f
                // On our side of it, a step back, facing it.
                val (ix, iy) = if (d.horizontal) 0f to (if (player.y > cy) 1f else -1f) else (if (player.x > cx) 1f else -1f) to 0f
                val spot = listOf(1.6f, 1.1f, 2.2f).map { k -> cx + ix * k to cy + iy * k }.firstOrNull { (x, y) -> walkable(x, y) } ?: (player.x to player.y)
                b.watchAt(this, m, spot.first, spot.second, atan2(cy - spot.second, cx - spot.first), door = true)
            }
            Ask.BODY -> {
                val body = bodyToHide() ?: run { toast("No body close by to hide"); return }
                b.hideBody(this, m, body, hideSpot(body.x, body.y))
            }
        }
        commandSays("ask_" + when (what) { Ask.SCOUT -> "scout"; Ask.WATCH -> "watch"; Ask.OKAY -> "okay"; Ask.DOOR -> "door"; Ask.BODY -> "body" })
        talk.answer(m, what)
        // When they've told you how they are, you say something back.
        if (what == Ask.OKAY) commandSays("okay_" + talk.mood(m), delay = 3.4f) { m.alive && !m.downed }
    }

    val tracers = ArrayList<Tracer>()
    val particles = ArrayList<Particle>()
    val ripples = ArrayList<Ripple>()
    val decals = ArrayList<Decal>()
    val grenades = ArrayList<Grenade>()
    val toasts = ArrayList<Toast>()
    /** Footprints left in the snow by your side (oldest first). */
    val prints = ArrayList<Print>()
    /** The trail of the HVT on the run (Cold Trail), for you to follow (oldest first). */
    val trail = ArrayList<Print>()
    private var trailLeft = false
    private var printLeft = false
    private var trackTimer = 0f

    /**
     * The snowstorm (levels with [Level.blizzard]): 0 clear, 1 a whiteout. Every [BLIZZARD_PERIOD]
     * seconds one rolls through and lasts [BLIZZARD_LENGTH]: nobody sees more than a few metres in it.
     */
    val blizzard: Float
        get() {
            if (!level.blizzard) return 0f
            val t = time % BLIZZARD_PERIOD - (BLIZZARD_PERIOD - BLIZZARD_LENGTH)
            if (t < 0f) return 0f
            return min(1f, min(t, BLIZZARD_LENGTH - t) / BLIZZARD_RAMP)
        }

    /** How far anyone sees right now, at most, given the weather. */
    fun weatherRange(range: Float): Float = if (blizzard <= 0f) range else lerp(range, min(range, BLIZZARD_SIGHT), blizzard)

    /** Muzzle flash lighting up the room around you. */
    val lightPoly = FloatArray(LIGHT_RAYS * 2)
    var lightActive = false

    // ------------------------------------------------------------------ the squad

    /** A fire team's standing orders: how it moves, whether it holds its fire, where it was sent. */
    class TeamOrders {
        var move = Order.ON_ME
        var silent = false
        var goX = 0f
        var goY = 0f
        var goFace = 0f
        /** The team's leader's own calls (see [teamLeaders]): when he last gave one, and the fight he called. */
        var calledAt = -99f
        var downCalled = false
        var inPosition = false
        /** Stopped on the way to its spot by a fight ("Get down!"): goes on once it's over. */
        var resumeGo = false
        var quietSince = -99f
        /** OTHER WAY: through (viaX, viaY) first, then on to the spot. */
        var via = false
        var viaX = 0f
        var viaY = 0f
    }
    val teamOrders = FireTeam.values().associateWith { TeamOrders() }
    fun ordersOf(a: Actor): TeamOrders = teamOrders.getValue(a.fireTeam)
    fun ordersOf(t: FireTeam): TeamOrders = teamOrders.getValue(t)

    /** Which team your orders go to (null: everyone). */
    var orderTeam: FireTeam? = null

    /** How the squad with you moves (ON ME, SPREAD, HOLD or PUSH) and whether it holds its fire. */
    val squadMove get() = ordersOf(FireTeam.ALPHA).move
    val squadSilent get() = ordersOf(FireTeam.ALPHA).silent

    /** The squadmates in [t] (everyone if null). */
    fun members(t: FireTeam?): List<Actor> = squadmates().filter { t == null || it.fireTeam == t }
    /** The teams with someone in them. */
    val teamsInUse: List<FireTeam> get() = FireTeam.values().filter { t -> squadmates().any { it.fireTeam == t } }
    /** Whether the squad's in more than one team. */
    val teamsSplit get() = teamsInUse.size > 1 || teamsInUse.any { it != FireTeam.ALPHA }

    /** Who leads [t]: you, for ALPHA; otherwise the pointman first, then the breacher, the gunner, the medic, the sniper. */
    fun teamLeader(t: FireTeam): Actor? = if (t == FireTeam.ALPHA) player else members(t).filter { it.active }
        .minByOrNull { leadRank(it) }

    private fun leadRank(a: Actor): Int = when (a.squadRole) {
        SquadRole.POINTMAN -> 0; SquadRole.BREACHER -> 1; SquadRole.GUNNER -> 2; SquadRole.MEDIC -> 3; else -> 4
    } * 100 + Roster.ALL.indexOfFirst { it.callsign == a.callsign }

    /** A team off where you sent it (not following you). */
    fun teamAway(t: FireTeam) = t != FireTeam.ALPHA && ordersOf(t).move != Order.ON_ME

    /**
     * Moves [m] into team [t]: they take up the team's standing orders. Said out loud in the field ([speak]):
     * you tell them, they answer.
     */
    fun assignTeam(m: Actor, t: FireTeam, speak: Boolean = true) {
        if (m.fireTeam == t || m.role != Role.TEAMMATE) return
        m.fireTeam = t
        (m.brain as? TeammateBrain)?.takePost(this, m)
        if (speak) {
            commandSays("team_" + t.key, whisper = true)
            talk.sayOwn(m, "team_join", gap = 1.5f)
            m.emote(Emote.OK, time)
        }
    }

    /**
     * The leaders of the teams you sent off run them: report in when they're there ("In position"), and give
     * their own orders. Caught in the open on the way, "Get down!": the team stops where it is and fights from
     * cover; once it's been quiet a while, "On me, move" and on to the spot (or "Hold here" if it was there).
     */
    private fun teamLeaders() {
        for (t in FireTeam.values()) {
            if (t == FireTeam.ALPHA) continue
            val team = members(t).filter { it.active }
            val l = teamLeader(t) ?: continue
            val o = ordersOf(t)
            if (!teamAway(t)) { o.downCalled = false; o.resumeGo = false; continue }
            if (o.move == Order.GO_THERE && !o.inPosition && dist(l.x, l.y, o.goX, o.goY) < 2.5f) {
                o.inPosition = true
                talk.sayOwn(l, "rep_position", gap = 2f)
            }
            val fighting = team.any { (it.brain as? TeammateBrain)?.engaged == true }
            if (fighting) o.quietSince = time
            if (fighting && !o.downCalled) {
                o.downCalled = true
                o.calledAt = time
                talk.sayOwn(l, "lead_down", gap = 2f)
                // On the move: stop and fight from where they are.
                if ((o.move == Order.GO_THERE && !o.inPosition) || o.move == Order.PUSH) {
                    o.resumeGo = o.move == Order.GO_THERE
                    o.move = Order.HOLD
                    for (m in team) (m.brain as? TeammateBrain)?.takePost(this, m)
                }
            } else if (!fighting && o.downCalled && time - o.quietSince > TEAM_QUIET) {
                o.downCalled = false
                o.calledAt = time
                if (o.resumeGo) {
                    o.resumeGo = false
                    o.move = Order.GO_THERE
                    for (m in team) (m.brain as? TeammateBrain)?.takePost(this, m)
                    talk.sayOwn(l, "lead_follow", gap = 2f)
                } else talk.sayOwn(l, "lead_hold", gap = 2f)
            }
        }
    }

    private var warnedAt = HashMap<FireTeam, Float>()

    /**
     * One team sees a hostile heading for another that can't see him yet: they call it ("Heads up, one coming
     * your way"), and that team turns to face him.
     */
    private fun warnOtherTeams() {
        if (!teamsSplit || (time * 2f).toInt() == ((time - 1f / 60f) * 2f).toInt()) return
        for (e in actors) {
            if (!e.alive || e.surrendered || e.team == playerTeam || e.brain?.alerted != true) continue
            for (t in teamsInUse) {
                val team = if (t == FireTeam.ALPHA) members(t) + player else members(t)
                if (team.none { dist(it.x, it.y, e.x, e.y) < WARN_RANGE }) continue
                if (team.any { canSee(it, e, PI_F, 20f) }) continue
                if (time - (warnedAt[t] ?: -99f) < 20f) continue
                val spotter = squadmates().firstOrNull { it.active && it.fireTeam != t && canSee(it, e, PI_F, 25f) } ?: continue
                warnedAt[t] = time
                talk.sayOwn(spotter, "warn_other", gap = 2f)
                for (m in members(t)) (m.brain as? TeammateBrain)?.lookTowards(e.x, e.y)
            }
        }
    }

    /**
     * [a] is going for a downed mate with the enemy about: "Cover me!" The nearest of the others up and about
     * takes on whoever's nearest to them till they're done.
     */
    fun callCover(a: Actor) {
        val c = squadmates().filter { it !== a && it.active && it.dragging == null && dist(it.x, it.y, a.x, a.y) < 15f &&
            SquadTalk.pairKey(it.callsign.lowercase(), a.callsign.lowercase()) !in grudges }
            .minByOrNull { dist(it.x, it.y, a.x, a.y) } ?: return
        talk.sayOwn(a, "lead_cover", gap = 2f)
        (c.brain as? TeammateBrain)?.coverFor(this, a)
    }

    /**
     * [a] reloading, or pulling back hurt: the nearest of his own side fighting from cover close by leans
     * out and keeps watch for [seconds], so he isn't caught with an empty gun or his back turned.
     */
    fun coverMate(a: Actor, seconds: Float) {
        val c = actors.filter { it !== a && it !== player && it.active && it.team == a.team && it.brain?.inCover == true && dist(it.x, it.y, a.x, a.y) < 12f }
            .minByOrNull { dist2(it.x, it.y, a.x, a.y) } ?: return
        c.brain?.holdPeek(seconds, c)
    }

    /** The spot you're looking at, for GO THERE: up to [GO_RANGE] ahead, short of the first wall. */
    fun lookSpot(): Pair<Float, Float> {
        val d = max(1.5f, map.castRay(player.x, player.y, cos(player.facing), sin(player.facing), GO_RANGE, Block.MOVE) - 1f)
        return player.x + cos(player.facing) * d to player.y + sin(player.facing) * d
    }

    /**
     * OTHER WAY: a point for [from] to go through on the way to (x, y) so the route isn't the direct one: just
     * outside another way into the building there, or out round the side. The one whose route shares least with
     * the direct one (and isn't too long) wins; null if every way there is the same way.
     */
    fun otherWay(from: Actor, x: Float, y: Float): Pair<Float, Float>? {
        val sx = floor(from.x).toInt(); val sy = floor(from.y).toInt()
        val gx = floor(x).toInt(); val gy = floor(y).toInt()
        val direct = paths.find(sx, sy, gx, gy, maxNodes = 8000) ?: return null
        // The direct route and the tiles beside it, except near either end (every way shares those).
        val near = HashSet<Int>()
        val end = min(OTHER_END, dist(from.x, from.y, x, y) * 0.3f)
        for (i in direct) {
            val tx = i % map.w; val ty = i / map.w
            if (dist(tx + 0.5f, ty + 0.5f, from.x, from.y) < end || dist(tx + 0.5f, ty + 0.5f, x, y) < end) continue
            for (oy in -1..1) for (ox in -1..1) near += (ty + oy) * map.w + tx + ox
        }
        if (near.isEmpty()) return null
        val cands = ArrayList<Pair<Float, Float>>()
        val b = roofs.at(x, y)
        if (b >= 0) for (o in roofs.openings) if (o.building == b && approachSafe(o)) cands += o.x + 0.5f + o.dx * 1.6f to o.y + 0.5f + o.dy * 1.6f
        val mx = (from.x + x) / 2f; val my = (from.y + y) / 2f
        val span = dist(from.x, from.y, x, y)
        for (k in 0 until 16) for (f in floatArrayOf(0.45f, 0.7f)) {
            val r = k * PI_F / 8f
            cands += mx + cos(r) * span * f to my + sin(r) * span * f
        }
        var best: Pair<Float, Float>? = null
        var bestScore = Float.MAX_VALUE
        for ((cx, cy) in cands) {
            if (!map.inBounds(floor(cx).toInt(), floor(cy).toInt()) || !safeSpot(cx, cy) || !floors.same(cx, cy, from.x, from.y)) continue
            val a = paths.find(sx, sy, floor(cx).toInt(), floor(cy).toInt(), maxNodes = 8000) ?: continue
            val c = paths.find(floor(cx).toInt(), floor(cy).toInt(), gx, gy, maxNodes = 8000) ?: continue
            val len = a.size + c.size
            if (len > direct.size * 2.5f + 30f) continue
            val shared = (a.count { it in near } + c.count { it in near }).toFloat() / max(1, len)
            if (shared > OTHER_SHARED) continue
            val score = shared * 100f + len * 0.3f
            if (score < bestScore) { bestScore = score; best = cx to cy }
        }
        return best
    }

    /** Puts the squad in the teams planned in the ops room (by roster id); anyone not in the plan is ALPHA. */
    fun planTeams(plan: Map<Int, FireTeam>) {
        for (m in squadmates()) {
            val id = Roster.ALL.firstOrNull { it.callsign == m.callsign }?.id ?: continue
            m.fireTeam = plan[id] ?: FireTeam.ALPHA
        }
    }
    /** When you last fired (a silent squad opens up once you do). */
    var lastPlayerShot = -99f
        private set

    /**
     * You give an order, to [team] (the one picked; null: everyone): it shows over your head, you say it (the
     * team's name first, when the squad's split), and each one it's for answers and does it. A team that's
     * away hears it from its leader too.
     */
    fun command(o: Order, team: FireTeam? = orderTeam) {
        val ts = if (team == null) FireTeam.values().toList() else listOf(team)
        val who = members(team)
        when (o) {
            Order.FLANK -> if (!startFlank(who)) return
            Order.BREACH -> if (!startBreach(who, team)) return
            Order.REGROUP -> {
                // Everyone: the ones with you (a team you sent off stays off). A team: that team comes back.
                if (team == null) ordersOf(FireTeam.ALPHA).move = Order.ON_ME else ts.forEach { ordersOf(it).move = Order.ON_ME }
                breaches.removeAll { b -> b.mates.any { it in who && !awayOnOwn(it) && (team != null || !teamAway(it.fireTeam)) } }
                if (bound?.involves(who) == true) bound = null
                suppressing.removeAll { it.who in who }
            }
            Order.REGROUP_ALL -> {
                if (!split) { toast("Everyone's already with you"); return }
                FireTeam.values().forEach { ordersOf(it).move = Order.ON_ME }
                flank = null; breaches.clear(); bound = null; suppressing.clear(); waiting = false
                markedBy?.let { (it.brain as? TeammateBrain)?.dropTask() }
                clearMark()
                clearSync()
                if (ops.hostageGuard != null) ops.recallHostage()
            }
            Order.OTHER_WAY -> {
                val t = team?.takeIf { it != FireTeam.ALPHA } ?: run { toast("Pick BRAVO or CHARLIE first: ALPHA's with you"); return }
                val l = teamLeader(t) ?: run { toast("Nobody in ${t.label}"); return }
                val o = ordersOf(t)
                // On its way somewhere: the same spot, another way. Otherwise the spot you're looking at.
                val (tx, ty) = if (o.move == Order.GO_THERE && !o.inPosition) o.goX to o.goY else lookSpot()
                val (vx, vy) = otherWay(l, tx, ty) ?: run { toast("No other way there from ${t.label}"); return }
                if (!(o.move == Order.GO_THERE && !o.inPosition)) o.goFace = player.facing
                o.move = Order.GO_THERE; o.goX = tx; o.goY = ty; o.inPosition = false
                o.via = true; o.viaX = vx; o.viaY = vy
                goX = tx; goY = ty
            }
            Order.GO_THERE -> {
                // The spot you're looking at: up to 25 m ahead, short of the first wall.
                val d = max(1.5f, map.castRay(player.x, player.y, cos(player.facing), sin(player.facing), GO_RANGE, Block.MOVE) - 1f)
                goX = player.x + cos(player.facing) * d
                goY = player.y + sin(player.facing) * d
                for (t in ts) ordersOf(t).let { it.move = o; it.goX = goX; it.goY = goY; it.goFace = player.facing; it.inPosition = false; it.via = false }
            }
            Order.COVER -> ts.forEach { ordersOf(it).move = o; ordersOf(it).silent = false }
            Order.ON_MY_MARK -> waiting = true
            Order.EXECUTE -> if (!waiting) { toast("Nothing's waiting for your go"); return } else execute()
            Order.BOUND -> if (!startBound(who)) return
            Order.SUPPRESS -> if (!startSuppress(who)) return
            else -> if (o.movement) ts.forEach { ordersOf(it).move = o; ordersOf(it).via = false } else ts.forEach { ordersOf(it).silent = o == Order.SILENT }
        }
        if (o == Order.PUSH) ts.forEach { ordersOf(it).silent = false }
        award(Merit.ORDER)
        // The team's name first ("Bravo,"), then the order. GO needs no name: it's for everyone waiting.
        if (team != null && teamsSplit && o != Order.EXECUTE && o != Order.REGROUP_ALL) commandSays("call_" + team.key)
        commandSays(o.voiceKey)
        player.emote(Emote.ORDER, time)
        player.emoteText = if (team != null && teamsSplit && o != Order.REGROUP_ALL) "${team.label}: ${o.label}" else o.label
        voices.add(VoiceEvent(player, VoiceLine.ORDER))
        for (m in squadmates()) {
            val b = m.brain as? TeammateBrain ?: continue
            when (o) {
                // Those off on their own job carry on (and, to everyone, a team you sent off); REGROUP ALL fetches them too.
                Order.REGROUP -> if (m in who && !awayOnOwn(m) && (team != null || !teamAway(m.fireTeam))) b.onOrder(this, m, o)
                Order.REGROUP_ALL -> b.onOrder(this, m, Order.REGROUP)
                Order.EXECUTE -> Unit
                else -> if (m in who) b.onOrder(this, m, o)
            }
        }
        // A team that's away hears it from its leader as well ("You heard him. Move.").
        if (team != null && team != FireTeam.ALPHA && o != Order.EXECUTE) teamLeader(team)?.let { l ->
            // Sent somewhere: "On me, move." Told to hold: "Holding." Anything else, far off: "You heard him."
            val key = when (o) { Order.GO_THERE, Order.OTHER_WAY -> "lead_follow"; Order.HOLD -> "rep_holding"; else -> "lead_relay" }
            if (o == Order.GO_THERE || o == Order.OTHER_WAY || dist(l.x, l.y, player.x, player.y) > LEADER_RELAY) {
                talk.sayOwn(l, key, gap = 2.5f)
                ordersOf(team).calledAt = time
            }
        }
    }

    /** Off on a job of their own: round the other door, out ahead or watching a way, after a marked man, guarding the hostage. */
    fun awayOnOwn(m: Actor): Boolean =
        m === flank?.mate || m === markedBy || m === ops.hostageGuard || (m.brain as? TeammateBrain)?.errand != null ||
            syncMarks.any { it.by === m }

    /**
     * Whether [m] is away: on a job of their own ([awayOnOwn]), or in a team you sent off. REGROUP leaves them to it;
     * REGROUP ALL brings them back.
     */
    fun away(m: Actor): Boolean = awayOnOwn(m) || teamAway(m.fireTeam)

    /** The squad's split: someone's away (see [away]), so REGROUP ALL means something. */
    val split get() = squadmates().any { it.active && away(it) }

    // ------------------------------------------------------------------ squad jobs

    /** GO THERE: the spot the squad's sent to. */
    var goX = 0f
        private set
    var goY = 0f
        private set

    /**
     * FLANK DOOR: [mate] goes round to another way into [building] and waits outside it at (waitX, waitY);
     * once you go in, open fire, or they're onto you in there, he goes in to (inX, inY).
     */
    class Flank(val mate: Actor, val building: Int, val waitX: Float, val waitY: Float, val inX: Float, val inY: Float) {
        var going = false
        var since = 0f
    }
    var flank: Flank? = null
        private set

    /**
     * BREACH: the squad ([mates]) stacks up either side of [door] on your side ([stack]), the first opens it
     * and throws a flashbang in, then they go in to [inside]. Stage 0 stacking, 1 opened, 2 flash out, 3 in.
     */
    class Breach(val door: Door, val mates: List<Actor>, val stack: List<Pair<Float, Float>>, val inside: List<Pair<Float, Float>>, val into: Float) {
        var stage = 0
        var at = 0f
        /** Stacked up and holding for your GO (ON MY MARK was on when it was set up). */
        var waitGo = false
        var saidReady = false
        /** The room's been called clear. */
        var clearCalled = false
    }
    /** The breaches under way: one per team (two doors at once, on GO). */
    val breaches = ArrayList<Breach>()
    /** The first breach (most of the time, the only one). */
    val breach: Breach? get() = breaches.firstOrNull()

    // ------------------------------------------------------------------ moving together

    /** ON MY MARK: what's set up from now waits for GO. */
    var waiting = false
        private set

    /** A marked man lined up for GO (ON MY MARK): [by] gets in place and waits; on GO, everyone takes theirs. */
    class SyncMark(val target: Actor, val by: Actor) { var ready = false; var saidReady = false }
    val syncMarks = ArrayList<SyncMark>()
    /** When GO was given (the lined-up marks fire from then). */
    var goAt = -99f
        private set

    /** Whether [t] is someone's to take: the marked man, or a lined-up one. */
    fun isMarked(t: Actor) = t === marked || syncMarks.any { it.target === t }
    /** Whether [t]'s been given to someone other than [a] (the rest leave him to them). */
    fun markedForOther(t: Actor, a: Actor) = (t === marked && markedBy !== a) || syncMarks.any { it.target === t && it.by !== a }

    fun clearSync() {
        for (s in syncMarks) (s.by.brain as? TeammateBrain)?.dropTask()
        syncMarks.clear()
    }

    /** GO: everything that was waiting, at once. */
    private fun execute() {
        waiting = false
        goAt = time
        for (b in breaches) b.waitGo = false
        flank?.let { if (!it.going) { it.going = true; it.since = 0f } }
    }

    /**
     * BOUND: two groups leapfrog towards (x, y). [moving] goes up to its next spot while the other covers
     * from where it is; once it's there (or after a while), they swap. Over once a group's at the end.
     */
    class Bound(val groups: List<List<Actor>>, val toX: Float, val toY: Float) {
        var moving = 0
        var legAt = 0f
        /** Each one's spot for this leg. */
        val spot = HashMap<Actor, Pair<Float, Float>>()
        fun involves(who: List<Actor>) = groups.any { g -> g.any { it in who } }
    }
    var bound: Bound? = null
        private set

    /** Where [a] goes (and whether it's on the move) while bounding, or null. */
    fun boundSpot(a: Actor): Pair<Pair<Float, Float>, Boolean>? {
        val b = bound ?: return null
        val gi = b.groups.indexOfFirst { a in it }
        if (gi < 0) return null
        return (b.spot[a] ?: (a.x to a.y)) to (gi == b.moving)
    }

    private fun startBound(who: List<Actor>): Boolean {
        val free = who.filter { it.active && !awayOnOwn(it) }
        // Two fire teams among them: team against team. Otherwise the squad in halves.
        val byTeam = free.groupBy { it.fireTeam }.values.filter { it.isNotEmpty() }
        val groups = if (byTeam.size >= 2) byTeam.take(2) else free.withIndex().partition { it.index % 2 == 0 }.let { (a, b) -> listOf(a.map { it.value }, b.map { it.value }) }
        if (groups.any { it.isEmpty() }) { toast("Bounding takes two groups: you need at least two with you"); return false }
        val (tx, ty) = boundEnd()
        bound = Bound(groups, tx, ty).also { b -> b.legAt = time; nextLeg(b) }
        for (g in groups) for (m in g) ordersOf(m).silent = false
        return true
    }

    /** The far end of a bound: the way you're looking, as far as you can go that way. */
    private fun boundEnd(): Pair<Float, Float> {
        val d = max(4f, map.castRay(player.x, player.y, cos(player.facing), sin(player.facing), BOUND_RANGE, Block.MOVE) - 1f)
        return player.x + cos(player.facing) * d to player.y + sin(player.facing) * d
    }

    /** Sets up the moving group's spots for the next leg: [BOUND_LEG] m on from the front, side by side. */
    private fun nextLeg(b: Bound) {
        val g = b.groups[b.moving]
        val front = b.groups.flatten().filter { it.active }.minByOrNull { dist(it.x, it.y, b.toX, b.toY) } ?: return
        val left = dist(front.x, front.y, b.toX, b.toY)
        val k = min(1f, BOUND_LEG / max(0.1f, left))
        val cx = front.x + (b.toX - front.x) * k
        val cy = front.y + (b.toY - front.y) * k
        val ang = atan2(b.toY - front.y, b.toX - front.x)
        for ((i, m) in g.withIndex()) {
            val side = (i - (g.size - 1) / 2f) * 1.4f
            val x = cx - sin(ang) * side
            val y = cy + cos(ang) * side
            b.spot[m] = if (walkable(x, y)) x to y else cx to cy
        }
        // Those covering stay where they are.
        for ((gi, other) in b.groups.withIndex()) if (gi != b.moving) for (m in other) b.spot[m] = m.x to m.y
        b.legAt = time
        g.firstOrNull { it.active }?.let { talk.sayOwn(it, "bound_move", gap = 1f) }
        b.groups[1 - b.moving].firstOrNull { it.active }?.let { talk.sayOwn(it, "bound_cover", gap = 1f) }
    }

    private fun updateBound() {
        val b = bound ?: return
        if (b.groups.all { g -> g.none { it.active } }) { bound = null; return }
        val g = b.groups[b.moving].filter { it.active }
        val there = g.all { m -> b.spot[m]?.let { dist(m.x, m.y, it.first, it.second) < 1f } ?: true }
        if (!there && time - b.legAt < BOUND_LEG_TIME) return
        // At the end: everyone holds there.
        if (g.any { dist(it.x, it.y, b.toX, b.toY) < 2.5f }) {
            for (m in b.groups.flatten()) ordersOf(m).let { it.move = Order.HOLD }
            for (m in b.groups.flatten()) (m.brain as? TeammateBrain)?.takePost(this, m)
            g.firstOrNull()?.let { talk.sayOwn(it, "rep_position", gap = 1f) }
            bound = null
            return
        }
        b.moving = 1 - b.moving
        nextLeg(b)
    }

    /** SUPPRESS: [who] keeps firing at (x, y) until [until]. */
    class Suppress(val who: Actor, val x: Float, val y: Float, val until: Float)
    val suppressing = ArrayList<Suppress>()

    /** Where [a] is putting down suppressing fire, if anywhere. */
    fun suppressFor(a: Actor): Suppress? = suppressing.firstOrNull { it.who === a && time < it.until }

    private fun startSuppress(who: List<Actor>): Boolean {
        val free = who.filter { it.active && !awayOnOwn(it) }
        if (free.isEmpty()) { toast("Nobody free to suppress"); return false }
        val d = max(3f, map.castRay(player.x, player.y, cos(player.facing), sin(player.facing), SUPPRESS_RANGE, Block.BULLET) - 0.5f)
        val x = player.x + cos(player.facing) * d
        val y = player.y + sin(player.facing) * d
        suppressing.removeAll { it.who in free }
        for (m in free) { suppressing += Suppress(m, x, y, time + SUPPRESS_TIME); ordersOf(m).silent = false }
        return true
    }

    private fun updateSuppress() {
        suppressing.removeAll { time >= it.until || !it.who.active }
        // Anyone near where the rounds are landing keeps their head down.
        for (s in suppressing) for (e in actors) if (e.alive && e.team != playerTeam && dist(e.x, e.y, s.x, s.y) < SUPPRESS_RADIUS)
            e.pinnedUntil = max(e.pinnedUntil, time + 1.2f)
    }
    /** The squad's own flashbangs, for breaching. */
    var squadFlashes = SQUAD_FLASHES
        private set
    /** Soldiers of the roster killed in this mission, in order (the campaign marks them as fallen). */
    val fallen = ArrayList<Int>()

    fun walkable(x: Float, y: Float): Boolean {
        val tx = floor(x).toInt()
        val ty = floor(y).toInt()
        return map.inBounds(tx, ty) && !map.tile(tx, ty).blocksMove
    }

    /**
     * Somewhere a squadmate can be sent to stand: walkable, and not burning, not a live cable or the
     * electrified water round one (a cable counts even with its power off: the guards can put it back on).
     */
    fun safeSpot(x: Float, y: Float): Boolean {
        if (!walkable(x, y)) return false
        val i = floor(y).toInt() * map.w + floor(x).toInt()
        return !map.hazard[i] && !power.shocking[i] && i !in map.wires
    }

    /** Whether the way in [o] can be reached from outside without stepping into a fire or a live cable. */
    private fun approachSafe(o: Roofs.Opening): Boolean {
        val ox = o.x + 0.5f; val oy = o.y + 0.5f
        return safeSpot(ox + o.dx, oy + o.dy) && !map.hazard[o.y * map.w + o.x] && !power.shocking[o.y * map.w + o.x]
    }

    /**
     * The building you're at (in, or near one of its ways in) and, on its far side, another way in for a
     * flank: (building, the way in by you, the other one). Null if there's no such second way in.
     */
    fun flankPlan(): Triple<Int, Roofs.Opening, Roofs.Opening>? {
        val p = player
        val inside = roofs.at(p.x, p.y)
        val ways = roofs.openings.filter { o -> val t = map.tile(o.x, o.y); t == Tile.DOOR || !t.blocksMove }
        val near = ways.filter { inside < 0 || it.building == inside }
            .minByOrNull { dist2(it.x + 0.5f, it.y + 0.5f, p.x, p.y) } ?: return null
        if (inside < 0 && dist(near.x + 0.5f, near.y + 0.5f, p.x, p.y) > FLANK_NEAR) return null
        // A door with a live cable across it (or fire in it) is no way in for a flank.
        val other = ways.filter { it.building == near.building && dist(it.x.toFloat(), it.y.toFloat(), near.x.toFloat(), near.y.toFloat()) > 4f && approachSafe(it) }
            .maxByOrNull { dist2(it.x.toFloat(), it.y.toFloat(), near.x.toFloat(), near.y.toFloat()) } ?: return null
        return Triple(near.building, near, other)
    }

    private fun startFlank(who: List<Actor> = squadmates()): Boolean {
        val (b, _, other) = flankPlan() ?: run { toast("No other way in here: get near a building with two doors"); return false }
        val ox = other.x + 0.5f
        val oy = other.y + 0.5f
        // Outside the door, beside it, never on a live cable or in its water.
        val wait = listOf(1.6f, 1.1f, 2.2f).map { k -> ox + other.dx * k to oy + other.dy * k }.firstOrNull { (x, y) -> safeSpot(x, y) }
            ?: flankWaitNear(ox + other.dx * 1.6f, oy + other.dy * 1.6f, b)
            ?: run { toast("Nobody can get round to the other door"); return false }
        val inn = listOf(2.5f, 1.6f, 1f).map { k -> ox - other.dx * k to oy - other.dy * k }.firstOrNull { (x, y) -> walkable(x, y) } ?: (ox to oy)
        val free = who.filter { it.active && it !== ops.hostageGuard && it.dragging == null && breaches.none { b -> b.mates.firstOrNull() === it } }
        val mate = free.firstOrNull { it.squadRole == SquadRole.POINTMAN }
            ?: free.minByOrNull { dist2(it.x, it.y, wait.first, wait.second) }
            ?: run { toast("Nobody free to flank"); return false }
        (mate.brain as? TeammateBrain)?.dropTask()
        flank = Flank(mate, b, wait.first, wait.second, inn.first, inn.second)
        return true
    }

    /** The nearest safe spot outside building [b] within a few steps of (x, y), for a flank to wait at. */
    private fun flankWaitNear(x: Float, y: Float, b: Int): Pair<Float, Float>? {
        var best: Pair<Float, Float>? = null
        for (r in 1..3) {
            for (dy in -r..r) for (dx in -r..r) {
                if (max(abs(dx), abs(dy)) != r) continue
                val cx = floor(x) + dx + 0.5f; val cy = floor(y) + dy + 0.5f
                if (!safeSpot(cx, cy) || roofs.at(cx, cy) == b || !map.lineClear(x, y, cx, cy, Block.MOVE)) continue
                if (best == null || dist2(cx, cy, x, y) < dist2(best.first, best.second, x, y)) best = cx to cy
            }
            if (best != null) return best
        }
        return null
    }

    /** The closed door near (x, y) (within reach, nobody breaching it already), for a breach. */
    fun breachDoor(x: Float = player.x, y: Float = player.y): Door? = map.doors.filter { d ->
        !d.destroyed && d.open < 0.35f && dist(d.x + 0.5f, d.y + 0.5f, x, y) < BREACH_NEAR && breaches.none { it.door === d }
    }.minByOrNull { dist2(it.x + 0.5f, it.y + 0.5f, x, y) }

    /**
     * Where [team] breaches from: a team you sent off, from its leader (the door by them); otherwise from you.
     */
    private fun breachFrom(team: FireTeam?): Pair<Float, Float> {
        val l = team?.takeIf { it != FireTeam.ALPHA }?.let { teamLeader(it) }
        return if (l != null && dist(l.x, l.y, player.x, player.y) > BREACH_NEAR) l.x to l.y else player.x to player.y
    }

    private fun startBreach(who: List<Actor> = squadmates(), team: FireTeam? = null): Boolean {
        val (fx, fy) = breachFrom(team)
        val d = breachDoor(fx, fy) ?: run { toast(if (fx == player.x && fy == player.y) "Get close to a closed door to breach it" else "${team?.label} isn't at a closed door"); return false }
        val cx = d.x + 0.5f
        val cy = d.y + 0.5f
        // Into the room: away from the breaching side of the door. Along the wall: sideways.
        val (ix, iy) = if (d.horizontal) 0f to (if (cy > fy) 1f else -1f) else (if (cx > fx) 1f else -1f) to 0f
        val sx = iy
        val sy = ix
        fun spot(k: Float, side: Float, fallback: Pair<Float, Float>) = (cx + ix * k + sx * side to cy + iy * k + sy * side).takeIf { walkable(it.first, it.second) } ?: fallback
        val behind = cx - ix * 1.6f to cy - iy * 1.6f
        val stack = listOf(spot(-1f, 1.1f, behind), spot(-1f, -1.1f, behind), spot(-2.1f, 1.1f, behind))
        val room = cx + ix * 1.5f to cy + iy * 1.5f
        val inside = listOf(spot(2f, 1.2f, room), spot(2.6f, -1.2f, room), spot(3.2f, 0f, room))
        // The breacher, if you brought one, leads (kicks the door, throws the flash).
        val mates = who.filter { m -> m.active && m !== ops.hostageGuard && m.dragging == null && m !== flank?.mate && breaches.none { m in it.mates } }
            .sortedBy { if (it.squadRole == SquadRole.BREACHER) 0 else 1 }.take(3)
        if (mates.isEmpty()) { toast("Nobody free to breach"); return false }
        for (m in mates) (m.brain as? TeammateBrain)?.dropTask()
        breaches += Breach(d, mates, stack, inside, atan2(iy, ix)).also { it.at = time; it.waitGo = waiting }
        return true
    }

    /** Moves the flank and the breach along. */
    private fun updateSquadJobs(dt: Float) {
        flank?.let { f ->
            if (!f.mate.active) { flank = null; return@let }
            f.since += dt
            if (!f.going) {
                val insideNow = roofs.at(player.x, player.y) == f.building
                val shooting = time - lastPlayerShot < 0.6f
                val onto = actors.any { it.alive && !it.downed && it.team != playerTeam && roofs.at(it.x, it.y) == f.building && it.brain?.alerted == true }
                if (insideNow || shooting || onto) { f.going = true; f.since = 0f; say(f.mate, VoiceLine.ROGER, 1f, 0f) }
            } else if (f.since > 10f) flank = null
        }
        updateBound()
        updateSuppress()
        updateSync()
        for (b in breaches.toList()) updateBreach(b)
    }

    private fun updateBreach(b: Breach) {
        val mates = b.mates.filter { it.active }
        if (mates.isEmpty()) { breaches.remove(b); return }
        val t = time - b.at
        val stacked = b.mates.withIndex().all { (i, m) -> !m.active || dist(m.x, m.y, b.stack[i].first, b.stack[i].second) < 0.8f }
        // Waiting for your GO: stacked up, they say so once, and hold.
        if (b.stage == 0 && b.waitGo) {
            if ((stacked || t > 7f) && !b.saidReady) { b.saidReady = true; talk.sayOwn(mates.first(), "rep_ready", gap = 1f) }
            b.at = time
            return
        }
        when (b.stage) {
            0 -> if (t > 7f || stacked) {
                val first = mates.first()
                if (!b.door.destroyed && b.door.open < 0.7f) { first.sprinting = true; openDoor(b.door, first) }
                b.stage = 1; b.at = time
            }
            1 -> if (t > 0.45f) {
                if (squadFlashes > 0) {
                    squadFlashes--
                    throwGrenade(mates.first(), GrenadeKind.FLASH, 3f, b.into)
                }
                b.stage = 2; b.at = time
            }
            2 -> if (t > 1.7f) { b.stage = 3; b.at = time; say(mates.first(), VoiceLine.ROGER, 1f, 0f) }
            else -> {
                // In: once nobody's left standing in there, the room's called clear.
                val room = roofs.at(b.inside[0].first, b.inside[0].second)
                val hostile = actors.any { it.active && it.team != playerTeam && (if (room >= 0) roofs.at(it.x, it.y) == room else dist(it.x, it.y, b.inside[0].first, b.inside[0].second) < 5f) }
                if (!b.clearCalled && t > 2.5f && !hostile) { b.clearCalled = true; talk.sayOwn(mates.first(), "rep_clear", gap = 1f) }
                if (t > 8f) breaches.remove(b)
            }
        }
    }

    var tactical1 = loadout.tactical1
        private set
    var tactical2 = loadout.tactical2
        private set

    /**
     * On the range: put [primary] and [secondary] in your hands (full magazines, [hand] of them held) and
     * [t1]/[t2] in the tactical slots.
     */
    fun arm(primary: Build, secondary: Build, t1: Tactical, t2: Tactical, hand: Int = 0) {
        val p = player
        p.weapons.clear()
        p.weapons.add(WeaponState(primary.spec))
        p.weapons.add(WeaponState(secondary.spec))
        p.weaponIndex = hand.coerceIn(0, 1)
        p.reloadTimer = 0f
        p.cooldown = 0.2f
        p.bloom = 0f
        tactical1 = t1; tactical2 = t2
        tactical1Left = 2; tactical2Left = 2
        viewWidth = VIEW_WIDTH
        pendingShot = false
        // A new gun, a new tally.
        rangeHits.clear()
        rangeShots = 0
    }
    var tactical1Left = 2
    var tactical2Left = 2

    /** When each kind of line was last said (by anyone): the line and its situation. */
    private val lastLine = HashMap<String, Float>()
    /** When the squad last said anything. */
    var lastVoiceTime = -99f
        private set
    private var anyAlerted = false
    private var lastSquadContact = -99f
    private var clearPending = false
    private var saidMoving = false
    private var saidStart = false
    private var commandStarted = false

    /** Command's lines still to come: when, the moment, and (if any) what must still be true by then. */
    private class CommandLine(val at: Float, val moment: String, val still: (() -> Boolean)?)
    private val commandSoon = ArrayList<CommandLine>()

    /**
     * You, Command, say something: a line from [moment] in voice/lines/command.txt, in a whisper ([moment]_whisper,
     * when there's one) while the squad's SILENT and no alarm is up. [delay] seconds from now, if [still] holds then.
     * The squad's answer waits until you've finished (see Audio).
     */
    fun commandSays(moment: String, whisper: Boolean = true, delay: Float = 0f, still: (() -> Boolean)? = null) {
        if (delay > 0f) { commandSoon += CommandLine(time + delay, moment, still); return }
        val sit = if (whisper && squadSilent && !alarm) moment + "_whisper" else moment
        voices.add(VoiceEvent(player, VoiceLine.COMMAND, sit))
    }

    /** Dust Gate's own lines (the ledger, the helicopter pad) are for Dust Gate only. */
    private val dustGate get() = level === Campaign.DUST_GATE

    private fun commandLines() {
        if (!commandStarted && time > 0.8f) { commandStarted = true; if (dustGate) commandSays("mission_start", whisper = false) }
        if (commandSoon.isEmpty()) return
        val due = commandSoon.filter { it.at <= time }
        commandSoon.removeAll(due)
        for (c in due) if (c.still?.invoke() != false && player.alive && !player.downed) commandSays(c.moment, whisper = false)
    }
    /** When the squad or a guard last talked in a quiet moment. */
    private var lastIdleTalk = 0f
    private var lastGuardTalk = 0f
    private var nextId = 0
    private var triggerWas = false
    /** Where the aim stick was pointing before it was pushed out to fire. */
    private var aimHold = 0f
    /** The stick's direction last frame, for fine aim (small thumb moves turn you less). */
    private var lastStick = 0f
    private var wasAiming = false
    /** You've a gun up this frame (a disguise doesn't survive that for long). */
    var playerAiming = false
        private set
    /** The last moment the stick was inside the fire ring (so we know when it was pushed out). */
    private var pushedAt = 0f
    /** Fired while the stick was held this time (auto past the ring), so letting go doesn't fire again. */
    private var firedThisAim = false

    // Aiming options (from Settings).
    /** Fire single and burst shots when the thumb comes off the aim stick, not by pushing it out. */
    var releaseToFire = true
    /** How fast small thumb moves turn you: 1 is normal. */
    var aimSensitivity = 1f
    var aimAssistLevel = AimAssist.HIGH
    private var pendingShot = false
    private var downloadToast = false

    init {
        val femaleNames = mutableListOf("VEGA", "NOVA", "SABLE", "WREN", "ECHO", "JUNO").apply { shuffle(rnd) }
        val maleNames = mutableListOf("ROOK", "BISHOP", "KNOX", "DRAKE", "HAWK").apply { shuffle(rnd) }
        player = Actor(nextId++, Role.PLAYER, playerTeam, map.playerX, map.playerY, "GHOST", rnd.nextBoolean(),
            if (squad != null) Look.COMMANDER else Look.random(rnd))
        player.weapons.add(WeaponState(loadout.primary.spec))
        player.weapons.add(WeaponState(loadout.secondary.spec))
        actors.add(player)
        val roles = SquadRole.squadFor(loadout.primary.weapon)
        map.teammateSpawns.forEachIndexed { i, (x, y) ->
            // Your picks from the roster, as many as you have left; otherwise a squad made up for this mission.
            val r = squad?.let { it.getOrNull(i) ?: return@forEachIndexed }
            val female = r?.female ?: rnd.nextBoolean()
            val name = r?.callsign ?: if (female) femaleNames.removeAt(0) else maleNames.removeAt(0)
            val t = Actor(nextId++, Role.TEAMMATE, playerTeam, x, y, name, female, r?.look ?: Look.random(rnd))
            t.squadRole = r?.role ?: roles[i % roles.size]
            if (r != null) t.rosterId = r.id
            if (t.squadRole == SquadRole.BREACHER) squadFlashes += BREACHER_FLASHES
            // Each carries the gun for the job, suppressed so they don't give you away.
            t.weapons.add(WeaponState(t.squadRole!!.gun).apply { reserve = 9999 })
            t.brain = TeammateBrain(actors.size - 1)
            actors.add(t)
        }
        // Where the guards are this time (see Guards): from the mission's duties, or as marked on the map.
        val plan = Guards.plan(level, map, rnd)
        val planned = ArrayList<Actor>()
        val enemyTeam = if (playerTeam == Team.BLUE) Team.RED else Team.BLUE
        plan.forEachIndexed { i, g ->
            val s = g.spawn
            val role = when (s.kind) {
                SpawnKind.SHOTGUNNER -> Role.SHOTGUNNER
                SpawnKind.HEAVY -> Role.HEAVY
                SpawnKind.SNIPER -> Role.SNIPER
                SpawnKind.HANDLER -> Role.HANDLER
                SpawnKind.RIFLEMAN, SpawnKind.BODYGUARD -> Role.RIFLEMAN
                SpawnKind.HVT -> Role.HVT
                SpawnKind.SCIENTIST -> Role.SCIENTIST
            }
            val lead = role == Role.SCIENTIST && level.leadScientist?.let { (lx, ly) -> dist(s.x, s.y, lx + 0.5f, ly + 0.5f) < 1f } == true
            val e = if (role == Role.HVT) Actor(nextId++, role, enemyTeam, s.x, s.y, level.hvtName.removePrefix("the ").uppercase(), false,
                    if (level.trekRoute.isNotEmpty()) Look.OFFICER else Look.SUIT)
                else if (role == Role.SCIENTIST && level.civilians) Actor(nextId++, role, enemyTeam, s.x, s.y, "CIVILIAN", rnd.nextFloat() < 0.5f, Look.townsperson(rnd))
                else if (role == Role.SCIENTIST) Actor(nextId++, role, enemyTeam, s.x, s.y, if (lead) "DR. VOSS" else "SCIENTIST", !lead && rnd.nextFloat() < 0.5f, Look.LAB_COAT)
                else Actor(nextId++, role, enemyTeam, s.x, s.y, "HOSTILE", role != Role.HEAVY && rnd.nextFloat() < 0.35f, Look.random(rnd))
            val gun = when (role) {
                Role.SHOTGUNNER -> Arsenal.MAUL_8
                Role.HEAVY -> Arsenal.ANVIL_60
                // A scoped rifle, steady from his hide; a little lighter than yours so one hit doesn't always drop you.
                Role.SNIPER -> Arsenal.HALCYON_338.copy(spread = rad(0.5f), damage = Arsenal.HALCYON_338.damage.copy(base = SNIPER_DAMAGE))
                // Unarmed: he has people for that.
                Role.HVT, Role.SCIENTIST -> Arsenal.FANG
                else -> Arsenal.KESTREL_AR
            }
            e.weapons.add(WeaponState(gun).apply { reserve = 9999 })
            e.facing = rnd.nextFloat() * TAU
            if (role == Role.RIFLEMAN || role == Role.HANDLER) e.frags = 1
            if (role == Role.HEAVY) { e.armor = HEAVY_ARMOR; e.maxArmor = HEAVY_ARMOR }
            e.brain = if (role == Role.SNIPER) {
                // Watching the longest open view from his post: down a hall, across a yard. (With duties,
                // one of the three longest, so he isn't always looking the same way.)
                val views = (0 until 48).map { k -> val ang = k * TAU / 48; ang to map.castRay(s.x, s.y, cos(ang), sin(ang), SniperBrain.SIGHT, Block.SIGHT) }
                var toward = 0f
                var best = -1f
                for ((ang, d) in views) if (d > best + 0.5f) { best = d; toward = ang }
                if (level.duties.isNotEmpty()) {
                    val picks = ArrayList<Float>()
                    for ((ang, _) in views.sortedByDescending { it.second }) {
                        if (picks.none { abs(angleDiff(it, ang)) < rad(35f) }) picks += ang
                        if (picks.size == 3) break
                    }
                    toward = picks[rnd.nextInt(picks.size)]
                }
                e.facing = toward
                SniperBrain(toward)
            } else if (role == Role.SCIENTIST) {
                if (level.civilians) CivilianBrain(s.x, s.y) else ScientistBrain(s.x, s.y)
            } else if (role == Role.HVT) {
                HvtBrain(s.x, s.y, if (map.escapeX >= 0f) map.escapeX else s.x, if (map.escapeX >= 0f) map.escapeY else s.y, level.hvtRoams,
                    level.trekRoute.map { (x, y) -> x + 0.5f to y + 0.5f }, level.trekSpeed, level.trekRest, level.trekEngine)
            } else EnemyBrain(s.x, s.y, patrols = g.wanders, route = g.route, watch = g.watch, barracks = g.barracks).also { b ->
                g.watch?.let { e.facing = it }
            }
            actors.add(e)
            planned.add(e)
            if (role == Role.HANDLER) {
                val dog = Actor(nextId++, Role.DOG, enemyTeam, s.x + 0.7f, s.y, "DOG", false, Look.random(rnd))
                dog.weapons.add(WeaponState(Arsenal.FANG))
                dog.facing = e.facing
                dog.brain = DogBrain(e)
                actors.add(dog)
            }
        }
        // Pairs keep an eye on each other.
        plan.forEachIndexed { i, g -> if (g.partner >= 0) (planned[i].brain as? EnemyBrain)?.partner = planned[g.partner] }
        // The bodyguards stick to the HVT.
        actors.firstOrNull { it.role == Role.HVT }?.let { hvt ->
            map.enemySpawns.forEachIndexed { i, s ->
                if (s.kind != SpawnKind.BODYGUARD) return@forEachIndexed
                actors.firstOrNull { it.team != playerTeam && it.x == s.x && it.y == s.y }?.let { (it.brain as? EnemyBrain)?.escort = hvt }
            }
        }
        // The convoy's crews ride in their trucks, and the reinforcements wait off the map: all out of
        // sight (boarded) until they arrive.
        if (level.convoyPath.size >= 2) {
            val (sx, sy) = level.convoyPath.first().let { (x, y) -> x + 0.5f to y + 0.5f }
            fun rider(role: Role, gun: WeaponSpec, x: Float = sx, y: Float = sy): Actor {
                val a = Actor(nextId++, role, enemyTeam, x, y, "HOSTILE", rnd.nextFloat() < 0.3f, Look.random(rnd))
                a.weapons.add(WeaponState(gun).apply { reserve = 9999 })
                if (role == Role.RIFLEMAN) a.frags = 1
                a.brain = EnemyBrain(x, y, patrols = false)
                a.boarded = true
                actors.add(a)
                return a
            }
            val commander = Actor(nextId++, Role.HVT, enemyTeam, sx, sy, level.hvtName.removePrefix("the ").uppercase(), false, Look.SUIT)
            commander.weapons.add(WeaponState(Arsenal.VIPER_9).apply { reserve = 9999 })
            commander.brain = HvtBrain(sx, sy, if (map.escapeX >= 0f) map.escapeX else sx, if (map.escapeX >= 0f) map.escapeY else sy, roams = false)
            commander.boarded = true
            actors.add(commander)
            val lead = List(3) { rider(if (it == 2) Role.SHOTGUNNER else Role.RIFLEMAN, if (it == 2) Arsenal.MAUL_8 else Arsenal.KESTREL_AR) }
            val armd = List(2) { rider(Role.RIFLEMAN, Arsenal.KESTREL_AR).also { (it.brain as EnemyBrain).escort = commander } } + commander
            val rear = List(3) { rider(Role.RIFLEMAN, Arsenal.KESTREL_AR) }
            convoyCrews = listOf(lead, armd, rear)
            val (qx, qy) = map.qrfSpawns.firstOrNull() ?: (sx to sy)
            convoyQrf = List(12) { rider(if (it % 4 == 3) Role.HEAVY else Role.RIFLEMAN, if (it % 4 == 3) Arsenal.ANVIL_60 else Arsenal.KESTREL_AR, qx, qy)
                .also { a -> if (a.role == Role.HEAVY) { a.armor = HEAVY_ARMOR; a.maxArmor = HEAVY_ARMOR } } }
        }
        // At a silo: reinforcements wait down the road, off the map, until you're up with the core.
        if (level.warhead != null) map.qrfSpawns.firstOrNull()?.let { (qx, qy) ->
            repeat(Silo.QRF) {
                val heavy = it == Silo.QRF - 1
                val a = Actor(nextId++, if (heavy) Role.HEAVY else Role.RIFLEMAN, enemyTeam, qx, qy, "HOSTILE", rnd.nextFloat() < 0.3f, Look.random(rnd))
                a.weapons.add(WeaponState(if (heavy) Arsenal.ANVIL_60 else Arsenal.KESTREL_AR).apply { reserve = 9999 })
                if (heavy) { a.armor = HEAVY_ARMOR; a.maxArmor = HEAVY_ARMOR } else a.frags = 1
                a.brain = EnemyBrain(qx, qy, patrols = false)
                a.boarded = true
                actors.add(a)
            }
        }
        // The hostage, tied up where they're holding her.
        if (map.hostageX >= 0f) {
            val h = Actor(nextId++, Role.HOSTAGE, playerTeam, map.hostageX, map.hostageY, "HOSTAGE", true, Look.CIVILIAN)
            h.weapons.add(WeaponState(Arsenal.FANG))
            h.captive = true
            h.crouching = true
            h.facing = rnd.nextFloat() * TAU
            actors.add(h)
        }
        // At night you start with your lights on.
        for (a in actors) if (a.team == playerTeam && (a === player || a.role == Role.TEAMMATE)) a.lightOn = level.night
        // Every hostile his own man (see [Traits]): rolled from the mission's seed and his own number, so a
        // checkpoint loads the same men.
        for (a in actors) if (a.team != playerTeam && a.role in FIGHTERS) {
            val tr = Traits.roll(Random(seed * 31 + a.id), level, a.role, escort = (a.brain as? EnemyBrain)?.escort != null)
            a.traits = tr
            a.maxHp = tr.hp
            a.hp = a.maxHp
        }
        toast(level.intro)
        computeVisibility()
    }

    /** The mission's other jobs (hostage, HVT, charges) and the lights at night. */
    val ops = Ops(this)
    /** This operation's bet, if one of them makes one (see [Bets]). */
    val bets = Bets(this)
    private class BetSoon(val at: Float, val who: Actor, val situation: String)
    private val betSoon = ArrayList<BetSoon>()

    /**
     * [a] says one of their pool or bet lines ([BetLines], [situation]), now or after [delay] seconds: their
     * recorded take if it's in the app, else babble with the words on screen.
     */
    fun betLine(a: Actor, situation: String, delay: Float = 0f) {
        if (delay > 0f) { betSoon += BetSoon(time + delay, a, situation); return }
        if (!a.alive || a.downed) return
        val takes = BetLines.of(a.callsign.lowercase(), situation)
        if (takes.isEmpty()) return
        val n = rnd.nextInt(takes.size)
        val (tag, words) = takes[n]
        a.lastSpoke = time
        lastVoiceTime = time
        voices.add(VoiceEvent(a, VoiceLine.TALK, situation, TalkLine("${situation}_${n + 1}", words, words, tag, a.callsign.lowercase())))
        a.emote(Emote.TALK, time)
    }

    private fun updateBets() {
        if (betSoon.isNotEmpty()) {
            val due = betSoon.filter { it.at <= time }
            betSoon.removeAll(due)
            for (b in due) betLine(b.who, b.situation)
        }
        bets.update()
    }
    val lights = Lights(this)
    val floors = Floors(this)
    val facility = Facility(this)
    val silo = Silo(this)
    /** The convoy (Whiteout); a level without one has an idle one. */
    val convoy = Convoy(this, convoyCrews, convoyQrf)

    /**
     * Weapon lights on or off, yours and your squad's together. On, you see in the dark but you're seen
     * from far off; off, a guard has to be within a few metres to make you out.
     */
    fun setLight(on: Boolean, quiet: Boolean = false) {
        for (a in actors) if (a.team == playerTeam && (a === player || a.role == Role.TEAMMATE)) a.lightOn = on
        if (quiet) return
        sound(SoundId.SWITCH, player.x, player.y, 0.5f)
        toast(if (on) "Lights on: you can see, and be seen" else "Lights off: harder to spot in the dark")
    }

    /**
     * Guards on patrol notice fresh footprints in front of them and follow where they lead. (A blizzard
     * soon covers them over.)
     */
    private fun followTracks(dt: Float) {
        // His trail fills in too, but slower: you've a few minutes to follow it.
        if (trail.isNotEmpty()) trail.removeAll { time - it.time > (if (blizzard > 0.5f) TRAIL_LIFE * 0.5f else TRAIL_LIFE) }
        if (prints.isEmpty()) return
        trackTimer -= dt
        if (trackTimer > 0f) return
        trackTimer = 0.5f
        // Snow fills them in: faster in a whiteout.
        val life = if (blizzard > 0.5f) PRINT_LIFE * 0.3f else PRINT_LIFE
        prints.removeAll { time - it.time > life }
        for (g in actors) {
            if (!g.alive || g.boarded || g.surrendered) continue
            val eb = g.brain as? EnemyBrain ?: continue
            if (eb.alerted || eb.state == EnemyBrain.State.INVESTIGATE || eb.state == EnemyBrain.State.HOLD) continue
            var best: Print? = null
            for (pr in prints) {
                if (pr.time <= eb.trackTime) continue
                val d = dist(g.x, g.y, pr.x, pr.y)
                if (d > weatherRange(TRACK_SIGHT) || abs(angleDiff(g.facing, atan2(pr.y - g.y, pr.x - g.x))) > rad(70f)) continue
                if (!sightClear(g.x, g.y, pr.x, pr.y)) continue
                if (best == null || pr.time > best.time) best = pr
            }
            // Follow the trail on: the freshest print near the one he saw.
            val seen = best ?: continue
            val ahead = prints.filter { it.time >= seen.time && dist(it.x, it.y, seen.x, seen.y) < TRACK_STEP }.maxByOrNull { it.time } ?: seen
            eb.followTrack(this, g, ahead.x, ahead.y, ahead.time)
        }
    }

    /** Saves at the next quiet moment, under [name] (an objective done). */
    fun markCheckpoint(name: String) { pendingCheckpoint = name }

    /** The mission's lost (the hostage died). */
    fun fail() {
        if (phase != Phase.PLAYING) return
        phase = Phase.LOST
        phaseTime = 0f
        commandSays("mission_failed", whisper = false)
    }

    // ------------------------------------------------------------------ checkpoints

    /** The latest checkpoint; changes (with [saveVersion]) whenever a new one is reached. */
    var lastSave: Save? = null
        private set
    var saveVersion = 0
        private set
    /** Checkpoints of this level already passed (by index). */
    private val reached = HashSet<Int>()
    /** A checkpoint reached, waiting for things to calm down before it saves. */
    private var pendingCheckpoint: String? = null

    init {
        lastSave = snapshot("MISSION START")
    }

    /** Quiet enough to save: you're not hurt, burning or being hunted, and nothing's about to go off. */
    private fun calm(): Boolean {
        val p = player
        if (!p.alive || p.burning > 0f || p.timeSinceHit < 3f || grenades.isNotEmpty()) return false
        if (chem.props.any { it.burning || it.rocket > 0f }) return false
        if (actors.any { it.alive && (it.downed || (it.surrendered && !it.restrained)) }) return false
        return actors.none { it.alive && !it.downed && it.team != playerTeam && it.brain?.alerted == true && dist(it.x, it.y, p.x, p.y) < 30f }
    }

    private fun updateCheckpoints() {
        val p = player
        level.checkpoints.forEachIndexed { i, (x, y, name) ->
            if (i !in reached && dist(p.x, p.y, x + 0.5f, y + 0.5f) < 3f) {
                reached.add(i)
                pendingCheckpoint = name
            }
        }
        val name = pendingCheckpoint ?: return
        if (!calm()) return
        pendingCheckpoint = null
        lastSave = snapshot(name)
        saveVersion++
        toast("CHECKPOINT · $name")
    }

    /** Everything needed to come back to this moment (see [Save]). */
    fun snapshot(name: String): Save {
        val fresh = GameMap(level.rows, level.theme)
        fun st(a: Actor) = Save.ActorState(a.id, a.alive, a.x, a.y, a.facing, a.hp,
            (if (a.legWound) 1 else 0) or (if (a.armWound) 2 else 0) or (if (a.surrendered) 4 else 0) or (if (a.restrained) 8 else 0) or
                (if (a.captive) 16 else 0) or (if (a.lightOn) 32 else 0) or (if (a.boarded) 64 else 0))
        return Save(
            level = level.number,
            name = name,
            seed = seed,
            loadout = loadout.encode(),
            time = time,
            player = st(player),
            weaponIndex = player.weaponIndex,
            weapons = player.weapons.map { Triple(it.mag, it.reserve, it.mode.ordinal) },
            tactical1Left = tactical1Left,
            tactical2Left = tactical2Left,
            intelTaken = intelTaken,
            intelProgress = intelProgress,
            radioUp = radioUp,
            alarm = alarm,
            reached = reached.toSet(),
            actors = actors.filter { it !== player }.map { st(it) },
            props = chem.props.filter { it.alive }.map { Save.PropState(it.kind, it.x, it.y, it.rot, it.hp) },
            tiles = map.tiles.indices.filter { map.tiles[it] != fresh.tiles[it] }.map { it to map.tiles[it] },
            doors = map.doors.mapIndexedNotNull { i, d -> if (d.open > 0f || d.destroyed) Triple(i, d.open, d.destroyed) else null },
            burnt = chem.burnt.indices.filter { chem.burnt[it] > 0.3f },
            stats = intArrayOf(stats.shots, stats.hits, stats.kills, stats.squadKills, stats.alerts, stats.takedowns, stats.environmentKills,
                stats.captured, stats.revives),
            power = power.state,
            score = score.counts.toList(),
            ops = ops.state,
            searchlights = lights.state,
            convoy = convoy.state,
            facility = facility.encode(),
            silo = silo.encode(),
            guns = player.weapons.map { it.spec.id },
            squad = squad?.map { it.id } ?: emptyList(),
        )
    }

    private fun restore(s: Save) {
        time = s.time
        val p = player
        p.x = s.player.x; p.y = s.player.y; p.lastX = p.x; p.lastY = p.y
        p.facing = s.player.facing
        p.hp = s.player.hp
        p.legWound = s.player.flags and 1 != 0
        setLight(s.player.flags and 32 != 0, quiet = true)
        p.armWound = s.player.flags and 2 != 0
        // A gun picked up off a body in place of one of yours.
        s.guns.forEachIndexed { i, id ->
            if (i < p.weapons.size && p.weapons[i].spec.id != id) Arsenal.byId(id)?.let { p.weapons[i] = WeaponState(it) }
        }
        s.weapons.forEachIndexed { i, (mag, reserve, mode) ->
            p.weapons.getOrNull(i)?.let { ws ->
                ws.mag = mag; ws.reserve = reserve
                FireMode.values().getOrNull(mode)?.let { if (it in ws.spec.modes) ws.mode = it }
            }
        }
        p.weaponIndex = s.weaponIndex.coerceIn(0, p.weapons.size - 1)
        tactical1Left = s.tactical1Left
        tactical2Left = s.tactical2Left
        intelTaken = s.intelTaken
        intelProgress = s.intelProgress
        if (!s.radioUp) radioUp = false
        alarm = s.alarm
        reached.addAll(s.reached)
        for (st in s.actors) {
            val a = actors.firstOrNull { it.id == st.id } ?: continue
            a.x = st.x; a.y = st.y; a.lastX = a.x; a.lastY = a.y
            a.facing = st.facing
            a.legWound = st.flags and 1 != 0
            a.armWound = st.flags and 2 != 0
            a.boarded = st.flags and 64 != 0
            if (st.alive && st.flags and 4 != 0) {
                a.surrendered = true
                a.restrained = st.flags and 8 != 0
                a.brain = SurrenderBrain(a.brain)
            }
            if (st.alive) a.hp = st.hp
            else {
                a.alive = false
                a.hp = 0f
                decals.add(Decal(a.x, a.y, rnd.nextFloat() * TAU, DecalKind.BLOOD, 0.55f))
                decals.add(Decal(a.x, a.y, st.facing, DecalKind.CORPSE, 1f, a))
            }
        }
        chem.props.clear()
        for (ps in s.props) chem.props.add(Prop(ps.kind, ps.x, ps.y).apply { rot = ps.rot; hp = ps.hp })
        for ((i, t) in s.tiles) {
            map.setTile(i % map.w, i / map.w, t)
            chem.resetTile(i)
        }
        for ((i, open, destroyed) in s.doors) map.doors.getOrNull(i)?.let { it.open = open; it.destroyed = destroyed }
        for (i in s.burnt) if (i in chem.burnt.indices) chem.burnt[i] = 1f
        power.load(s.power)
        score.load(s.score)
        ops.load(s.ops)
        lights.load(s.searchlights)
        convoy.load(s.convoy)
        facility.decode(s.facility)
        silo.decode(s.silo)
        val st = s.stats
        if (st.size >= 7) {
            stats.shots = st[0]; stats.hits = st[1]; stats.kills = st[2]; stats.squadKills = st[3]
            stats.alerts = st[4]; stats.takedowns = st[5]; stats.environmentKills = st[6]
        }
        if (st.size >= 9) { stats.captured = st[7]; stats.revives = st[8] }
        toasts.clear()
        toast("Back at checkpoint: ${s.name}")
        computeVisibility()
        lastSave = s
    }

    val hostilesLeft get() = actors.count { it.alive && !it.downed && it.team != playerTeam && !it.surrendered }

    fun toast(text: String) {
        // The same words twice on screen at once only crowd it: the one already showing is enough.
        if (toasts.any { it.text == text }) return
        toasts.add(Toast(text))
        if (toasts.size > 3) toasts.removeAt(0)
    }

    /**
     * Speaks a voice line. Squad lines are radio calls (heard anywhere, shown as text);
     * hostile lines are heard from where they're standing.
     */
    fun say(a: Actor, line: VoiceLine, chance: Float = 1f, minGap: Float = 3f, situation: String = line.key): Boolean {
        val okWhileDead = line == VoiceLine.HIT || line == VoiceLine.H_HIT
        if (!a.alive && !okWhileDead) return false
        if (time - a.lastSpoke < minGap) return false
        val kind = line.name + "/" + situation
        if (time - (lastLine[kind] ?: -99f) < 3f) return false
        if (time - lastVoiceTime < 0.7f && !line.hostile) return false
        if (chance < 1f && rnd.nextFloat() > chance) return false
        a.lastSpoke = time
        lastLine[kind] = time
        voiceOf(a)
        if (!line.hostile) lastVoiceTime = time
        voices.add(VoiceEvent(a, line, situation))
        if (line.hostile) overheard(a, situation)
        // No words on screen either: a bubble over the speaker says what kind of thing it was.
        a.emote(line.emote, time)
        return true
    }

    /** A squadmate's line still to come: [what] (a situation of theirs) at [at]. */
    private class Later(val mate: Actor, val what: String, val line: VoiceLine, val at: Float, val until: Float = at + 3f)
    private val later = ArrayList<Later>()
    /** When each thing a guard says was last put into English for you (situation to time). */
    private val relayedAt = HashMap<String, Float>()

    /** [mate] says [what] (one of their own situations) in [delay] seconds, if still up to it. */
    fun squadSaysLater(mate: Actor, what: String, delay: Float, line: VoiceLine = VoiceLine.COVERING) {
        later += Later(mate, what, line, time + delay)
    }

    /** A squadmate near enough to [g] to hear him who speaks his language, nearest first; null if none. */
    fun translatorFor(g: Actor, range: Float = HEAR_RANGE): Actor? {
        val lang = langOf(g)
        if (lang == Tongues.Lang.EN) return null
        return squadmates().filter { !it.downed && Tongues.speaks(it.callsign, lang) && dist(it.x, it.y, g.x, g.y) <= range }
            .minByOrNull { dist(it.x, it.y, g.x, g.y) }
    }

    /** A guard said [situation] in his own language: a squadmate who understood tells you what it was. */
    private fun overheard(g: Actor, situation: String) {
        if (situation !in TRANSLATED) return
        if (time - (relayedAt[situation] ?: -99f) < RELAY_GAP) return
        val mate = translatorFor(g) ?: return
        relayedAt[situation] = time
        val urgent = situation == "surrender_rearm" || situation == "flanking"
        squadSaysLater(mate, "translate_$situation", if (urgent) 0.9f else RELAY_DELAY, if (urgent) VoiceLine.CONTACT else VoiceLine.COVERING)
    }

    private fun updateLater() {
        if (later.isEmpty()) return
        val due = later.filter { time >= it.at }
        later.removeAll(due)
        // Someone else on the radio: they wait a moment and try again (for a few seconds).
        for (l in due) if (l.mate.alive && !l.mate.downed && !say(l.mate, l.line, 1f, 0f, l.what) && time < l.until)
            later += Later(l.mate, l.what, l.line, time + 0.4f, l.until)
    }

    /** Whose voice [a] speaks with: a guard's comes from this mission's mix, the same all mission. */
    fun voiceOf(a: Actor): String? {
        a.voice?.let { return it }
        if (a.team == playerTeam || a.role == Role.DOG) return null
        val mix = level.enemyVoices
        val women = a.female && mix.women.isNotEmpty()
        // Dealt from a shuffled bag of the mix, so the mission has the mix's proportions exactly.
        val bag = voiceBags.getOrPut(women) { ArrayDeque() }
        if (bag.isEmpty()) bag.addAll((if (women) mix.women else mix.men).shuffled(voiceRnd))
        return bag.removeFirstOrNull()?.also { a.voice = it }
    }
    private val voiceBags = HashMap<Boolean, ArrayDeque<String>>()
    /** Its own dice, so who speaks first doesn't change anything else in the mission. */
    private val voiceRnd = kotlin.random.Random(seed xor 0x5EEDL)

    /** What [a] speaks (English for the squad and anyone without a voice of his own). */
    fun langOf(a: Actor): Tongues.Lang = voiceOf(a)?.let { Tongues.ENEMY[it] } ?: Tongues.Lang.EN

    fun sound(id: SoundId, x: Float, y: Float, volume: Float = 1f) {
        // Rock between the floors: you don't hear what happens on another one.
        if (!floors.same(x, y, player.x, player.y)) return
        sounds.add(SoundEvent(id, x, y, volume))
    }

    fun squadmates(): List<Actor> = actors.filter { it.alive && it.role == Role.TEAMMATE }

    /** Pairs of squadmates who won't cover each other (a grudge from the Base): pair keys. */
    var grudges: Set<String> = emptySet()

    /**
     * What the squad carries from the Base into this operation ([BaseState.next], [BaseState.edge],
     * [BaseState.grudges], [BaseState.intel]): steady or shaken soldiers, an edge on the first shot, pairs
     * who won't cover each other, and one guard marked on the map.
     */
    fun fromBase(st: BaseState) {
        val squad = (st.next["squad"] ?: 0)
        for (a in actors) {
            if (a.role != Role.TEAMMATE && a !== player) continue
            val c = a.callsign.lowercase()
            a.nerve = (if (a === player) squad else st.next[c] ?: squad).coerceIn(-1, 1)
            a.edge = c in st.edge
        }
        grudges = HashSet(st.grudges)
        if (st.intel) actors.filter { it.alive && !it.downed && it.team != playerTeam && it.role != Role.TEAMMATE && it.role != Role.HVT && it.brain is EnemyBrain }
            .minByOrNull { dist(it.x, it.y, player.x, player.y) }?.intelMark = true
    }

    private fun randomTeammate(): Actor? = squadmates().let { if (it.isEmpty()) null else it[rnd.nextInt(it.size)] }

    private fun nearestTeammate(x: Float, y: Float): Actor? =
        squadmates().minByOrNull { dist2(it.x, it.y, x, y) }

    fun pathsChanged() { mapVersion++ }

    /**
     * How far [t] can be made out: in a dark room only as far as a flashlight reaches (unless they've
     * just fired a gun with no suppressor and lit themselves up).
     */
    fun spotRange(t: Actor, range: Float): Float = when {
        t.muzzleFlash > 0.03f || t.lightOn -> range
        power.dark(t.x, t.y) -> min(range, Power.DARK_SIGHT)
        level.night && !lights.lit(t.x, t.y) -> min(range, Lights.NIGHT_SIGHT)
        else -> range
    }

    /**
     * A circuit went dead. The guards in those rooms wonder what happened; the nearest guard who isn't
     * fighting goes to put the breaker back on (or finds it smashed).
     */
    fun onPowerCut(box: Int, by: Actor?, smashed: Boolean) {
        val b = power.boxes[box]
        if (by === player) toast(if (smashed) "Fuse box smashed: the lights are out for good" else "Lights out")
        if (by?.team == playerTeam && squadSilent) randomTeammate()?.let { say(it, VoiceLine.LIGHTS_OUT, 0.8f, 0f) }
        var fixer: Actor? = null
        var best = Float.MAX_VALUE
        for (a in actors) {
            val eb = a.brain as? EnemyBrain ?: continue
            if (!a.alive || eb.alerted) continue
            val idx = map.index(a.x, a.y)
            if (idx in power.circuit.indices && power.circuit[idx] == box) {
                a.emote(Emote.QUESTION, time)
                eb.awareness = max(eb.awareness, 0.2f)
            }
            val d = dist(a.x, a.y, b.x, b.y)
            if (d < FIXER_RANGE && d < best) { best = d; fixer = a }
        }
        fixer?.let { f ->
            say(f, VoiceLine.LIGHTS, 1f, 0f)
            (f.brain as EnemyBrain).checkFuseBox(this, f, b)
        }
    }

    // ------------------------------------------------------------------ guard tactics

    private var tacticsTimer = 0f
    /** When each target last had a guard sent round its side. */
    private val lastFlank = HashMap<Actor, Float>()

    /** Another guard is working round the side right now (so [a] keeps them pinned). */
    fun squadFlanking(a: Actor) =
        actors.any { it !== a && it.alive && it.team == a.team && (it.brain as? EnemyBrain)?.tactic == EnemyBrain.Tactic.FLANK }

    /**
     * Guards fighting the same target work together. While the rest keep it pinned from cover, one goes
     * round the side: when the target is dug in (none of them has a clean shot) or the fight drags on.
     */
    private fun coordinateGuards(dt: Float) {
        tacticsTimer -= dt
        if (tacticsTimer > 0f) return
        tacticsTimer = 0.5f
        checkSurrenders()
        val groups = HashMap<Actor, MutableList<Actor>>()
        for (a in actors) {
            if (!a.alive) continue
            val t = (a.brain as? EnemyBrain)?.fighting ?: continue
            groups.getOrPut(t) { ArrayList() }.add(a)
        }
        for ((t, group) in groups) {
            if (group.size < 2) continue
            if (group.any { (it.brain as EnemyBrain).tactic == EnemyBrain.Tactic.FLANK }) continue
            if (time - (lastFlank[t] ?: -99f) < FLANK_GAP) continue
            val dugIn = group.none { map.lineClear(it.x, it.y, t.x, t.y, Block.BULLET) && sightClear(it.x, it.y, t.x, t.y) }
            val dragging = group.any { (it.brain as EnemyBrain).combatTime > 9f }
            if (!dugIn && !dragging) continue
            val cx = group.sumOf { it.x.toDouble() }.toFloat() / group.size
            val cy = group.sumOf { it.y.toDouble() }.toFloat() / group.size
            var who: Actor? = null
            var spot: Triple<Float, Float, Int>? = null
            // The two riflemen nearest the target are the ones who might go.
            val able = group.filter { g ->
                (g.role == Role.RIFLEMAN || g.role == Role.HANDLER) && (g.brain as EnemyBrain).combatTime >= 2.5f && g.stunTimer <= 0f && g.burning <= 0f &&
                    // Not one busy saving himself or a mate, or running.
                    (g.brain as EnemyBrain).tactic == EnemyBrain.Tactic.ENGAGE
            }.sortedBy { dist2(it.x, it.y, t.x, t.y) }.take(2)
            for (g in able) {
                val s = flankSpot(t, cx, cy, g) ?: continue
                if (spot == null || s.third < spot.third) { who = g; spot = s }
            }
            if (who == null || spot == null) {
                // Nowhere to go round: look again in a couple of seconds.
                lastFlank[t] = time - FLANK_GAP + 2f
                continue
            }
            lastFlank[t] = time
            (who.brain as EnemyBrain).flank(this, who, spot.first, spot.second)
        }
    }

    /**
     * A spot round the side of [t], away from where the guards are (gx, gy), with a clear shot at it,
     * and how many steps [g] has to walk to get there. Null if there's nowhere within reach.
     */
    fun flankSpot(t: Actor, gx: Float, gy: Float, g: Actor): Triple<Float, Float, Int>? {
        val base = atan2(gy - t.y, gx - t.x)
        val spots = ArrayList<Pair<Int, Int>>()
        for (side in intArrayOf(-1, 1)) for (off in floatArrayOf(80f, 105f, 130f)) for (r in floatArrayOf(4.5f, 6.5f, 8.5f)) {
            val ang = base + side * rad(off)
            val tx = floor(t.x + cos(ang) * r).toInt()
            val ty = floor(t.y + sin(ang) * r).toInt()
            if (!map.inBounds(tx, ty) || !map.tile(tx, ty).isFloor || map.blocks(tx, ty, Block.MOVE) || map.hazard[ty * map.w + tx]) continue
            if (!map.lineClear(tx + 0.5f, ty + 0.5f, t.x, t.y, Block.BULLET)) continue
            spots.add(tx to ty)
        }
        // Routes are dear: try the nearest few spots and take the first that can be reached.
        spots.sortBy { (tx, ty) -> dist2(g.x, g.y, tx + 0.5f, ty + 0.5f) }
        for ((tx, ty) in spots.take(4)) {
            val path = paths.find(floor(g.x).toInt(), floor(g.y).toInt(), tx, ty) ?: continue
            if (path.size <= FLANK_MAX_STEPS) return Triple(tx + 0.5f, ty + 0.5f, path.size)
        }
        return null
    }

    // ------------------------------------------------------------------ update

    /** The Base: nobody to fight, the squad off duty (see [BaseLevel]). */
    val home get() = level.home

    /** The firing range (see [RangeLevel]): targets, your hits on them, a target dropped and when. */
    val practice get() = level.practice
    val rangeHits = ArrayList<RangeHit>()
    /** Which range target (index in [RangeLevel.targets]) each target actor is. */
    val rangeTargets = HashMap<Actor, Int>()
    private val rangeDown = HashMap<Int, Float>()
    var rangeShots = 0
        private set

    private fun addRangeTarget(i: Int) {
        val t = RangeLevel.targets[i]
        val enemyTeam = if (playerTeam == Team.BLUE) Team.RED else Team.BLUE
        val armoured = t.kind == RangeLevel.Kind.ARMOURED
        val a = Actor(nextId++, if (armoured) Role.HEAVY else Role.RIFLEMAN, enemyTeam, t.x, t.y, "TARGET", false, Look.random(rnd))
        a.weapons.add(WeaponState(Arsenal.FANG))
        a.facing = kotlin.math.PI.toFloat()
        if (armoured) { a.armor = HEAVY_ARMOR; a.maxArmor = HEAVY_ARMOR }
        a.seen = 1f
        actors.add(a)
        rangeTargets[a] = i
    }

    /** A frame on the range: you shoot, the targets stand (one walks), a dropped one stands up again. */
    private fun updatePractice(dt: Float, input: Input) {
        if (rangeTargets.isEmpty()) for (i in RangeLevel.targets.indices) addRangeTarget(i)
        val before = player.weapon.mag
        val wasCool = player.cooldown <= 0f
        updatePlayer(dt, input)
        input.clearEdges()
        if (wasCool && player.weapon.mag < before) rangeShots++
        // Plenty to shoot: the reserve never runs out here.
        for (ws in player.weapons) if (!ws.spec.melee) ws.reserve = max(ws.reserve, ws.spec.magSize * 3)
        // Grenades too: two of each again as soon as one's out.
        tactical1Left = 2; tactical2Left = 2
        for ((a, i) in rangeTargets) {
            val t = RangeLevel.targets[i]
            if (t.kind == RangeLevel.Kind.MOVING && a.alive) {
                a.y = t.y + sin(time * 0.9f) * 2.6f
                a.facing = if (cos(time * 0.9f) > 0f) kotlin.math.PI.toFloat() / 2f else -kotlin.math.PI.toFloat() / 2f
            }
            if (!a.alive && i !in rangeDown) rangeDown[i] = time
        }
        // Down for a moment, then up again (fresh, armour and all).
        for ((i, at) in rangeDown.entries.toList()) if (time - at > TARGET_RESET) {
            rangeDown.remove(i)
            val old = rangeTargets.entries.firstOrNull { it.value == i }?.key
            if (old != null) { rangeTargets.remove(old); actors.remove(old); decals.removeAll { it.actor === old } }
            addRangeTarget(i)
        }
        for (a in actors) updateActor(a, dt)
        for (d in map.doors) if (d.opening) {
            d.open = min(1f, d.open + d.speed * dt)
            if (d.open >= 1f) d.opening = false
        }
        updateGrenades(dt)
        chem.update(dt)
        computeVisibility()
        for (a in rangeTargets.keys) a.seen = 1f
        while (rangeHits.size > 200) rangeHits.removeAt(0)
    }

    /** A soldier living at the Base, walked round by a [HomeBrain]. */
    fun addResident(r: Recruit, x: Float, y: Float): Actor {
        val t = Actor(nextId++, Role.TEAMMATE, playerTeam, x, y, r.callsign, r.female, r.look)
        t.squadRole = r.role
        t.rosterId = r.id
        t.weapons.add(WeaponState(r.role.gun))
        t.offDuty = true
        t.brain = HomeBrain()
        actors.add(t)
        return t
    }

    /** A frame at the Base: you and the squad walk about; doors, roofs and the light, nothing else. */
    private fun updateHome(dt: Float, input: Input) {
        updatePlayer(dt, input)
        input.clearEdges()
        for (i in actors.indices) {
            val a = actors[i]
            if (a.alive && !a.boarded && a !== player) a.brain?.update(this, a, dt)
        }
        for (a in actors) updateActor(a, dt)
        separate()
        for (d in map.doors) if (d.opening) {
            d.open = min(1f, d.open + d.speed * dt)
            if (d.open >= 1f) d.opening = false
        }
        computeVisibility()
    }

    fun update(dt: Float, input: Input) {
        time += dt
        updateFx(dt)
        if (home) { updateHome(dt, input); return }
        if (practice) { updatePractice(dt, input); return }
        if (phase != Phase.PLAYING) {
            phaseTime += dt
            input.clearEdges()
            chem.update(dt)
            return
        }
        updatePlayer(dt, input)
        input.clearEdges()
        floors.update(dt)
        facility.update(dt)
        silo.update(dt)
        for (i in actors.indices) {
            val a = actors[i]
            if (a.alive && !a.boarded && !a.downed && a !== player) a.brain?.update(this, a, dt)
        }
        coordinateGuards(dt)
        for (a in actors) updateActor(a, dt)
        updateDowned(dt)
        updateLater()
        updateThreats(dt)
        updateSquadJobs(dt)
        updateBets()
        teamLeaders()
        warnOtherTeams()
        separate()
        for (d in map.doors) if (d.opening) {
            d.open = min(1f, d.open + d.speed * dt)
            if (d.open >= 1f) d.opening = false
        }
        updateGrenades(dt)
        chem.update(dt)
        power.update(dt)
        computeVisibility()
        updateSeen(dt)
        squadChatter()
        talk.update(dt)
        shiftChange(dt)
        updateAlarm(dt)
        lights.update(dt)
        ops.update(dt)
        convoy.update(dt)
        followTracks(dt)
        checkObjectives(dt)
        heli?.let { h ->
            h.update(this, dt)
            if (h.phase == HeliPhase.DEPART && h.timer > 4.5f) {
                phase = Phase.WON
                award(Merit.EXFIL)
                for (m in actors) if (m.role == Role.TEAMMATE && m.alive && m.boarded) award(Merit.SQUAD_HOME)
                val team = actors.filter { it.role == Role.TEAMMATE }
                if (team.isNotEmpty() && team.all { it.alive }) award(Merit.NO_ONE_LEFT)
                if (ops.hostage?.let { it.alive && it.boarded } == true) award(Merit.HOSTAGE)
                if (ops.hvt?.let { it.alive && it.boarded && ops.hvtState == HvtState.CAPTURED } == true) award(Merit.HVT_CAPTURED)
                if (stats.alerts == 0) award(Merit.GHOST)
                phaseTime = 0f
                toast("Mission complete")
                commandSays("mission_done", whisper = false)
                actors.firstOrNull { it.role == Role.TEAMMATE && it.alive && it.boarded }?.let { say(it, VoiceLine.MISSION_DONE, 1f, 0f) }
            }
        }
        updateCheckpoints()
    }

    private fun squadChatter() {
        commandLines()
        // "Let's go", once things are under way, unless the squad's already talking (answering an order).
        if (!saidStart && time > 2.5f) { saidStart = true; if (lastVoiceTime < 0f) randomTeammate()?.let { say(it, VoiceLine.MISSION_START, 1f, 0f) } }
        quietTalk()
        if (!saidMoving && dist(player.x, player.y, map.playerX, map.playerY) > 3f) {
            randomTeammate()?.let { if (say(it, VoiceLine.MOVING)) saidMoving = true }
        }
        if (squadmates().any { (it.brain as? TeammateBrain)?.engaged == true }) lastSquadContact = time
        if (clearPending && time - lastSquadContact > 4f) {
            val nobodyHunting = actors.none { it.alive && !it.downed && it.team != playerTeam && it.brain?.alerted == true && it.seen > 0.3f }
            if (nobodyHunting) randomTeammate()?.let { if (say(it, VoiceLine.CLEAR)) clearPending = false }
        }
    }

    /**
     * Talk in quiet moments: nobody hunting us and nothing said for a while, a squadmate says something
     * (a joke, a worry, something about the others). Guards on patrol near you mutter to themselves.
     */
    /** Seconds to the next change of shift (missions with duties). */
    private var shiftIn = -1f

    /**
     * A change of shift, on missions with duties, while nobody knows we're here: now and then one of the
     * off-duty men walks out to take over a post, and the man he relieves walks back to the barracks. So
     * the post you watched a minute ago may not have the same man, or anyone, on it right now.
     */
    private fun shiftChange(dt: Float) {
        if (level.duties.isEmpty() || anyAlerted) return
        if (shiftIn < 0f) shiftIn = SHIFT_FIRST + rnd.nextFloat() * 30f
        shiftIn -= dt
        if (shiftIn > 0f) return
        shiftIn = SHIFT_EVERY + rnd.nextFloat() * 40f
        val calm = actors.filter {
            it.alive && !it.downed && it.team != playerTeam && (it.role == Role.RIFLEMAN || it.role == Role.SHOTGUNNER) &&
                (it.brain as? EnemyBrain)?.idleAtPost == true
        }
        val fresh = calm.filter { (it.brain as EnemyBrain).barracks }.randomOrNull(rnd) ?: return
        val tired = calm.filter { !(it.brain as EnemyBrain).barracks && (it.brain as EnemyBrain).partner == null }.randomOrNull(rnd) ?: return
        val fb = fresh.brain as EnemyBrain
        val tb = tired.brain as EnemyBrain
        val fx = fb.homeX
        val fy = fb.homeY
        val fw = fb.watch
        fb.reassign(tb.homeX, tb.homeY, tb.watch)
        tb.reassign(fx, fy, fw)
        fb.barracks = false
        tb.barracks = true
        shiftChanges++
    }

    /** Changes of shift so far (for tests). */
    var shiftChanges = 0
        private set

    private val TALKERS = setOf(Role.RIFLEMAN, Role.SHOTGUNNER, Role.HEAVY, Role.SNIPER, Role.HANDLER)

    private fun quietTalk() {
        val calm = actors.none { it.alive && !it.downed && it.team != playerTeam && it.brain?.alerted == true }
        if (calm && !talk.busy && !talk.hushed && time - lastVoiceTime > 22f && time - lastIdleTalk > 40f && time - lastSquadContact > 20f) {
            lastIdleTalk = time
            randomTeammate()?.let { say(it, VoiceLine.IDLE, 0.6f, 0f) }
        }
        if (time - lastGuardTalk > 14f) {
            lastGuardTalk = time
            actors.filter { it.alive && !it.downed && it.team != playerTeam && it.role in TALKERS && it.brain?.alerted == false && !it.surrendered &&
                floors.same(it.x, it.y, player.x, player.y) && dist(it.x, it.y, player.x, player.y) < 16f }
                .randomOrNull(rnd)?.let { say(it, VoiceLine.H_IDLE, 0.5f, 20f) }
        }
    }

    private fun updatePlayer(dt: Float, input: Input) {
        val p = player
        if (!p.alive || p.boarded || p.downed) return
        var mx = input.moveX
        var my = input.moveY
        // Once the helicopter's down, you run for the door (if there's a straight way there; otherwise walk it yourself).
        heli?.takeIf { it.phase == HeliPhase.BOARDING && clearPath(p.x, p.y, it.doorX, it.doorY, p.radius) }?.let { h ->
            val d = dist(p.x, p.y, h.doorX, h.doorY)
            if (d > 0.05f) { mx = (h.doorX - p.x) / d; my = (h.doorY - p.y) / d }
            input.aimLen = 0f
        }
        val mlen = hypot(mx, my)
        if (mlen > 1f) { mx /= mlen; my /= mlen }
        val aiming = input.aimLen > 0.15f
        // In an air duct there's no standing up.
        p.crouching = input.crouch || facility.inDuct(p)
        playerAiming = input.aimLen > 0.15f
        if (input.uniform) facility.startUniform()
        if (input.takeGun) takeGun()
        scavengeAmmo()
        // Opening the view out (or back in), as far as this gun allows.
        val maxView = p.weapon.spec.maxView
        if (input.zoomStep) viewWidth = nextViewStep(viewWidth, maxView)
        if (input.zoomScale != 1f) viewWidth = (viewWidth * input.zoomScale).coerceIn(VIEW_WIDTH, max(VIEW_WIDTH, maxView))
        viewWidth = min(viewWidth, max(VIEW_WIDTH, maxView))
        // Breaking into a run drops the long view.
        if (zoomedOut && mlen > 0.9f && !aiming && !p.crouching) {
            runHeld += dt
            if (runHeld > 0.4f) viewWidth = VIEW_WIDTH
        } else runHeld = 0f
        // With the warhead's core in your arms there's no running.
        p.sprinting = mlen > 0.9f && !aiming && !p.crouching && !zoomedOut && !silo.carrying
        // A downed mate: stop beside them to patch them up; keep moving and you drag them along
        // (into cover first, if they're out in the open). Sprint to let go.
        p.dragging?.let { d -> if (!d.downed || !d.alive || p.sprinting) { if (d.draggedBy === p) d.draggedBy = null; p.dragging = null } }
        if (p.dragging == null && !p.sprinting) {
            actors.firstOrNull { it !== p && it.alive && it.downed && it.team == playerTeam && it.draggedBy == null && dist(it.x, it.y, p.x, p.y) < GRAB_RANGE }
                ?.let { d -> p.dragging = d; d.draggedBy = p }
        }
        var spd = 3.1f * p.weapon.spec.moveMul
        if (p.crouching) spd *= 0.5f else if (p.sprinting) spd *= 1.45f
        if (aiming && !p.crouching) spd *= 0.85f
        if (silo.carrying) spd *= 0.85f
        if (p.stunTimer > 0f) spd *= 0.4f
        if (p.dragging != null) spd = min(spd, DRAG_SPEED)
        // Watching far down a scope, you move slowly.
        if (zoomedOut) spd = min(spd, 3.1f * ZOOMED_SPEED)
        moveActor(p, mx * spd * dt, my * spd * dt)
        p.dragging?.let { d -> if (mlen < 0.15f) reviveStep(p, d, dt) }
        // Walk up to a guard with his hands up to tie him.
        for (g in actors) {
            if (!g.alive || !g.surrendered || g.restrained) continue
            if (dist(g.x, g.y, p.x, p.y) < GRAB_RANGE) {
                g.restrainProgress = min(1f, g.restrainProgress + dt / RESTRAIN_TIME)
                if (g.restrainProgress >= 1f) restrain(g)
            } else if (time - g.restrainAt > 0.25f) g.restrainProgress = max(0f, g.restrainProgress - dt)
        }

        // Holding still on the aim steadies it; moving, sprinting or turning hard throws it off.
        val still = aiming && mlen < 0.15f && p.stunTimer <= 0f
        p.steady = if (still) min(1f, p.steady + dt / STEADY_TIME) else max(0f, p.steady - dt * 4f)

        val ws = p.weapon
        var trigger = false
        val stick = atan2(input.aimY, input.aimX)
        // Does pushing past the ring fire? Always without release-to-fire; with it, only an automatic gun.
        val pushesToFire = !releaseToFire || (ws.mode == FireMode.AUTO && !ws.spec.melee)
        if (input.aimLen < FIRE_THRESHOLD) pushedAt = time
        if (aiming) {
            if (!wasAiming) {
                aimHold = stick
                lastStick = stick
                firedThisAim = false
            } else if (pushesToFire && input.aimLen >= FIRE_THRESHOLD && time - pushedAt < PUSH_LOCK_TIME &&
                abs(angleDiff(stick, aimHold)) < AIM_LOCK) {
                // Pushing the stick out to fire drags the thumb sideways a little: just after crossing
                // the fire line, small drift is ignored and the shot goes where you were aiming.
                lastStick = stick
            } else if (input.aimLen > 0.3f) {
                // Fine aim: a small, slow thumb move turns you only part of the way, so you can make tiny
                // corrections; a quick, deliberate swing turns you at full speed. Slower still while the
                // aim's on a hostile you can see (sticky aim).
                val delta = angleDiff(lastStick, stick)
                val swing = abs(delta) / max(dt, 1e-4f) > SWING_RATE
                var gain = if (swing) 1f else (FINE_GAIN * aimSensitivity).coerceIn(0.15f, 1f)
                if (!swing && aimOnHostile(p, aimHold)) gain *= STICKY_GAIN
                // A big, deliberate swing points you right where the thumb is; small moves are relative.
                if (swing && abs(angleDiff(stick, aimHold)) > AIM_LOCK) aimHold = stick else aimHold += delta * gain
                // Never let the aim wander far from where the thumb points.
                if (abs(angleDiff(stick, aimHold)) > FINE_SPAN) aimHold = stick - FINE_SPAN * kotlin.math.sign(angleDiff(aimHold, stick))
                lastStick = stick
            }
            val target = aimHold + aimAssist(p, aimHold)
            p.facing = turnTowards(p.facing, target, 16f * dt)
            // Careful shots (single fire, or watching far down a scope) wait until you're right on.
            val careful = ws.mode == FireMode.SINGLE || zoomedOut
            val onAim = abs(angleDiff(p.facing, target)) < (if (careful) AIM_PRECISE else 0.3f)
            val pushed = input.aimLen >= FIRE_THRESHOLD
            // With release-to-fire, only automatic weapons fire past the ring; single and burst wait for the thumb to lift.
            trigger = pushed && onAim && pushesToFire
        } else if (mlen > 0.2f) {
            p.facing = turnTowards(p.facing, atan2(my, mx), 9f * dt)
        }
        wasAiming = aiming

        // Letting go fires where you were aiming (single and burst, and a stab), unless the gun already fired on this hold.
        if (releaseToFire && input.aimRelease && !firedThisAim && hypot(input.releaseX, input.releaseY) > 0.15f) {
            val target = aimHold + aimAssist(p, aimHold)
            p.facing = target
            fireOnce(p)
        }
        // A quick tap: snap onto the nearest hostile in sight and fire.
        if (input.aimTap) {
            snapTarget(p)?.let { t ->
                p.facing = atan2(t.y - p.y, t.x - p.x)
                aimHold = p.facing
                fireOnce(p)
            }
        }
        // Fire modes: automatic keeps firing while the stick is pushed out; burst fires three;
        // single fires once per push (pull the stick back in for the next shot).
        val pulled = trigger && !triggerWas
        when (ws.mode) {
            FireMode.AUTO -> if (trigger) { tryFire(p); firedThisAim = true }
            FireMode.SINGLE -> if (pulled) { pendingShot = true; firedThisAim = true }
            FireMode.BURST -> if (pulled && ws.burstLeft == 0) { ws.burstLeft = 3; firedThisAim = true }
        }
        if (pendingShot && (tryFire(p) || ws.mag == 0 && !ws.spec.melee)) pendingShot = false
        if (ws.burstLeft > 0 && p.cooldown <= 0f) {
            if (tryFire(p)) ws.burstLeft-- else if (ws.mag == 0) ws.burstLeft = 0
        }
        triggerWas = trigger

        input.team?.let { orderTeam = if (it < 0) null else FireTeam.values()[it] }
        input.assign?.let { (id, t) -> actors.firstOrNull { it.id == id }?.let { assignTeam(it, t) } }
        // Nobody left in the team picked: orders go to everyone again.
        orderTeam?.let { t -> if (members(t).isEmpty() || !teamsSplit) orderTeam = null }
        input.order?.let { command(it) }
        input.ask?.let { (id, what) -> actors.firstOrNull { it.id == id }?.let { ask(it, what) } }
        if (input.hush == true) hushSquad()
        if (input.mark) mark()
        if (input.takedown) takedownTarget()?.let { takedown(p, it) }
        if (input.detonate) ops.detonate()
        if (input.light) setLight(!p.lightOn)
        if (input.hostageOrder) { if (ops.hostageGuard == null) ops.guardHostage() else ops.recallHostage() }
        if (input.reload) startReload(p)
        if (input.switchWeapon && !silo.carrying) { switchWeapon(p); pendingShot = false; viewWidth = VIEW_WIDTH }
        if (input.cycleMode && p.weapon.cycleMode()) sound(SoundId.SWITCH, p.x, p.y, 0.4f)
        if (input.tac1 && tactical1Left > 0 && p.cooldown <= 0f && useTactical(p, tactical1)) tactical1Left--
        if (input.tac2 && tactical2Left > 0 && p.cooldown <= 0f && useTactical(p, tactical2)) tactical2Left--
    }

    /** One shot (or one burst, or a stab) now, whatever the fire mode: a release or a tap. */
    private fun fireOnce(p: Actor) {
        val ws = p.weapon
        when {
            ws.mode == FireMode.BURST && !ws.spec.melee -> if (ws.burstLeft == 0) ws.burstLeft = 3
            else -> pendingShot = true
        }
        firedThisAim = true
    }

    /** Hostiles the aim can help onto: alive, seen well, in reach and with a clear line. */
    private fun assistable(p: Actor, e: Actor): Boolean {
        if (!e.alive || e.team == p.team || e.surrendered || e.seen < 0.5f) return false
        if (dist(p.x, p.y, e.x, e.y) > p.weapon.spec.reach) return false
        return map.lineClear(p.x, p.y, e.x, e.y, Block.BULLET)
    }

    /** Is the aim [aim] on the body of a hostile in sight? (For sticky aim.) */
    private fun aimOnHostile(p: Actor, aim: Float): Boolean = actors.any { e ->
        if (!assistable(p, e)) return@any false
        val d = max(0.5f, dist(p.x, p.y, e.x, e.y))
        abs(angleDiff(aim, atan2(e.y - p.y, e.x - p.x))) < atan2(e.radius * 1.3f, d)
    }

    /** The hostile in sight a tap on the aim stick snaps to: the nearest, preferring the one you face. */
    fun snapTarget(p: Actor): Actor? = actors.filter { assistable(p, it) }.minByOrNull { e ->
        dist(p.x, p.y, e.x, e.y) + 4f * abs(angleDiff(p.facing, atan2(e.y - p.y, e.x - p.x)))
    }

    /**
     * How much to turn the aim [aim] towards the hostile nearest it. Low pulls part of the way within
     * a few degrees; high settles right onto him inside about 6 degrees, fading out to 9.
     */
    private fun aimAssist(p: Actor, aim: Float): Float {
        if (aimAssistLevel == AimAssist.OFF) return 0f
        val full = if (aimAssistLevel == AimAssist.HIGH) rad(6f) else rad(4f)
        val edge = if (aimAssistLevel == AimAssist.HIGH) rad(9f) else rad(7f)
        val pull = if (aimAssistLevel == AimAssist.HIGH) 1f else 0.6f
        var best = 0f
        var bestAbs = edge
        for (e in actors) {
            if (!assistable(p, e)) continue
            val diff = angleDiff(aim, atan2(e.y - p.y, e.x - p.x))
            if (abs(diff) < bestAbs) {
                bestAbs = abs(diff)
                best = diff
            }
        }
        if (bestAbs >= edge) return 0f
        val k = if (bestAbs <= full) 1f else 1f - (bestAbs - full) / (edge - full)
        // Tiny targets far down a scope get the full pull.
        return best * min(1f, pull * k * (1f + 0.6f * zoomK))
    }

    private fun updateActor(a: Actor, dt: Float) {
        if (a.boarded) return
        a.cooldown -= dt
        a.bloom = max(0f, a.bloom - rad(14f) * dt)
        a.hitFlash = max(0f, a.hitFlash - dt)
        a.muzzleFlash = max(0f, a.muzzleFlash - dt)
        a.revealTimer = max(0f, a.revealTimer - dt)
        // Thrown by a blast: slide, scraping to a stop.
        if (a.kvx != 0f || a.kvy != 0f) {
            if (a.alive) {
                a.x += a.kvx * dt
                pushOut(a)
                a.y += a.kvy * dt
                pushOut(a)
            }
            val f = 1f - min(1f, 6f * dt)
            a.kvx *= f; a.kvy *= f
            if (abs(a.kvx) + abs(a.kvy) < 0.05f) { a.kvx = 0f; a.kvy = 0f }
        }
        if (!a.alive) return
        a.stunTimer = max(0f, a.stunTimer - dt)
        a.timeSinceHit += dt
        if (a.team == playerTeam && a.timeSinceHit > 4f && a.burning <= 0f) a.hp = min(a.maxHp, a.hp + 18f * dt)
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
            var radius = when {
                a.crouching -> 1.2f
                a.sprinting -> 9f
                a.speed < 1.8f -> 2.5f
                else -> 4.5f
            }
            // Footsteps make no sound you hear, but guards hear them, and water and broken glass carry further.
            when (map.tile(floor(a.x).toInt(), floor(a.y).toInt())) {
                Tile.PUDDLE -> radius = max(radius * 1.8f, 5f)
                Tile.SHATTERED -> radius = max(radius * 2f, 6f)
                else -> {}
            }
            // Footprints in the snow: yours and your squad's (theirs don't matter to anyone).
            if (a.team == playerTeam && !a.captive && map.tile(floor(a.x).toInt(), floor(a.y).toInt()) == Tile.SNOW) {
                printLeft = !printLeft
                prints.add(Print(a.x, a.y, atan2(a.y - a.lastY + 1e-4f, a.x - a.lastX), time, printLeft))
                if (prints.size > MAX_PRINTS) prints.removeAt(0)
            }
            // The HVT on the run leaves a trail to follow.
            if (a.role == Role.HVT && level.trekRoute.isNotEmpty() && map.tile(floor(a.x).toInt(), floor(a.y).toInt()) == Tile.SNOW) {
                trailLeft = !trailLeft
                trail.add(Print(a.x, a.y, atan2(a.y - a.lastY + 1e-4f, a.x - a.lastX), time, trailLeft))
                if (trail.size > MAX_PRINTS) trail.removeAt(0)
            }
            // Rain drowns them out (indoors you're dry, and heard as ever).
            if (level.rain && power.circuit[map.index(a.x, a.y).coerceIn(0, map.w * map.h - 1)] < 0) radius *= RAIN_MUFFLE
            emitNoise(a.x, a.y, radius, NoiseKind.STEP, a)
        }
    }

    private fun separate() {
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || a.boarded) continue
            for (j in i + 1 until actors.size) {
                val b = actors[j]
                if (!b.alive || b.boarded) continue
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

    fun moveActor(a: Actor, dx0: Float, dy0: Float) {
        // A leg wound: a limp.
        val k = (if (a.legWound) LIMP else 1f) * (if (a.role == Role.HEAVY) HEAVY_SPEED else 1f)
        val dx = dx0 * k
        val dy = dy0 * k
        val len = hypot(dx, dy)
        if (len < 1e-6f) return
        val probe = a.radius + 0.3f
        val tx = floor(a.x + dx / len * probe).toInt()
        val ty = floor(a.y + dy / len * probe).toInt()
        val door = map.door(tx, ty)
        if (door != null && door.blocksMove && !door.opening && facility.opens(door, a)) openDoor(door, a)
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
            // Whoever's right behind it takes the door in the face.
            for (v in actors) {
                if (v === a || !v.alive || v.boarded || v.team == a.team) continue
                val ox = v.x - cx
                val oy = v.y - cy
                val d = hypot(ox, oy)
                if (d > KICK_REACH || ox * (cx - a.x) + oy * (cy - a.y) <= 0f) continue
                val len = max(d, 0.05f)
                v.kvx += ox / len * 6f
                v.kvy += oy / len * 6f
                v.stunTimer = max(v.stunTimer, 1.5f)
                v.emote(Emote.DOWN, time)
                applyDamage(v, 10f, a, ox / len, oy / len)
            }
        } else {
            sound(SoundId.DOOR_OPEN, cx, cy, 0.6f)
            emitNoise(cx, cy, 4f, NoiseKind.DOOR, a)
        }
    }

    fun pushOut(a: Actor) {
        convoy.pushOut(a)
        val r = a.radius
        val minX = floor(a.x - r).toInt()
        val maxX = floor(a.x + r).toInt()
        val minY = floor(a.y - r).toInt()
        val maxY = floor(a.y + r).toInt()
        val crawl = facility.mayCrawl(a)
        for (ty in minY..maxY) for (tx in minX..maxX) {
            // An air duct: only our side, and you only crouched, fit in it.
            if (!map.blocks(tx, ty, Block.MOVE) && (crawl || map.tile(tx, ty) != Tile.VENT)) continue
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

    /** Line of sight: walls and closed doors block it, and so does smoke. */
    fun sightClear(ax: Float, ay: Float, bx: Float, by: Float): Boolean =
        map.lineClear(ax, ay, bx, by, Block.SIGHT) && !chem.smokeBlocks(ax, ay, bx, by)

    fun canSee(a: Actor, t: Actor, halfFov: Float, range: Float): Boolean {
        if (t.boarded || t.downed || t.captive) return false
        // Nobody sees into the air ducts.
        if (a.team != t.team && facility.inDuct(t)) return false
        val d = dist(a.x, a.y, t.x, t.y)
        if (d > weatherRange(range)) return false
        if (d > 1.6f && abs(angleDiff(a.facing, atan2(t.y - a.y, t.x - a.x))) > halfFov) return false
        return sightClear(a.x, a.y, t.x, t.y)
    }

    /**
     * How far either side of where [a] is pointing a shot can go right now (radians): the gun's own
     * spread, opened up by recoil, moving, a wounded arm or a long shaky view, and closed down by
     * crouching and by holding still on the aim for a moment ([Actor.steady]). What the aim cone shows.
     */
    fun spreadOf(a: Actor): Float {
        val spec = a.weapon.spec
        var spread = spec.spread * spec.hipSpread + a.bloom + rad(2.5f) * min(1f, a.speed / 4f)
        if (a.armWound) spread += rad(3f)
        // Holding a long view is shaky unless you're down and steady.
        if (a === player && zoomedOut && !a.crouching) spread += rad(1.5f) * zoomK
        if (a.crouching) spread *= 0.7f
        if (a.crouching && spec.bipod) spread *= 0.6f
        spread *= 1f - STEADY_TIGHTEN * a.steady
        // What the Base sent them out with: steady or shaken, and the edge on the first shot of a fight.
        if (a.nerve > 0) spread *= 0.8f else if (a.nerve < 0) spread *= 1.3f
        if (a.edgeShot) spread *= 0.4f
        // A hostile's own hand: a crack shot or a poor one.
        spread *= a.traits.spreadK
        return spread
    }

    fun tryFire(a: Actor, extraSpread: Float = 0f): Boolean {
        if (!a.alive || a.cooldown > 0f || a.stunTimer > 0f) return false
        val ws = a.weapon
        val spec = ws.spec
        if (spec.melee) return stab(a, spec)
        if (a.reloading) {
            // A shotgun can stop loading shells and fire what it has.
            if (spec.perShell && ws.mag > 0) a.reloadTimer = 0f else return false
        }
        if (ws.mag <= 0) {
            if (ws.reserve > 0) startReload(a)
            else if (a === player) { sound(SoundId.EMPTY, a.x, a.y, 0.6f); a.cooldown = 0.3f }
            return false
        }
        ws.mag--
        a.cooldown = spec.interval
        val spread = spreadOf(a) + extraSpread * (if (a.edgeShot) 0.4f else 1f)
        a.edgeShot = false
        var anyHit = false
        repeat(spec.pellets) {
            val off = if (spec.pellets > 1) (rnd.nextFloat() * 2f - 1f) * spread
            else (rnd.nextFloat() - rnd.nextFloat()) * spread
            if (fireRay(a, a.facing + off, spec)) anyHit = true
        }
        a.bloom = min(a.bloom + spec.kick * (if (a.crouching && spec.bipod) 0.4f else 1f), rad(9f))
        // Each shot shakes you off a steady aim a little.
        a.steady *= 0.65f
        a.muzzleFlash = if (spec.suppressed) 0.02f else 0.06f
        // Brass ejects to the right of the weapon.
        val ex = cos(a.facing + PI_F / 2f)
        val ey = sin(a.facing + PI_F / 2f)
        particles.add(Particle(a.x + cos(a.facing) * 0.25f, a.y + sin(a.facing) * 0.25f,
            ex * (2f + rnd.nextFloat()), ey * (2f + rnd.nextFloat()), 0.45f, PKind.CASING, 0.06f,
            rnd.nextFloat() * TAU, 20f))
        val sid = when {
            spec.suppressed -> if (spec.cls == WeaponClass.PISTOL || spec.cls == WeaponClass.SMG) SoundId.SHOT_SUPPRESSED else SoundId.SHOT_SUPPRESSED_HEAVY
            spec.cls == WeaponClass.PISTOL -> SoundId.SHOT_PISTOL
            spec.cls == WeaponClass.SMG -> SoundId.SHOT_SMG
            spec.cls == WeaponClass.SHOTGUN -> SoundId.SHOT_SHOTGUN
            else -> SoundId.SHOT_RIFLE
        }
        sound(sid, a.x, a.y, if (spec.suppressed) 0.75f else 1f)
        if (spec.cls == WeaponClass.SHOTGUN) sound(SoundId.PUMP, a.x, a.y, 0.5f)
        emitNoise(a.x, a.y, spec.noise, NoiseKind.SHOT, a)
        if (a === player) {
            lastPlayerShot = time
            stats.shots++
            if (anyHit) stats.hits++
            shake = min(0.5f, shake + spec.kick * 4f)
        }
        return true
    }

    /** The knife: silent, and an instant kill on anyone who hasn't seen you coming. */
    private fun stab(a: Actor, spec: WeaponSpec): Boolean {
        a.cooldown = spec.interval
        sound(SoundId.KNIFE, a.x, a.y, 0.6f)
        emitNoise(a.x, a.y, spec.noise, NoiseKind.STEP, a)
        val t = actors.filter {
            it.alive && it.team != a.team && dist(a.x, a.y, it.x, it.y) < spec.range &&
                abs(angleDiff(a.facing, atan2(it.y - a.y, it.x - a.x))) < 0.9f && map.lineClear(a.x, a.y, it.x, it.y, Block.MOVE)
        }.minByOrNull { dist2(a.x, a.y, it.x, it.y) } ?: return true
        val unaware = t.brain?.alerted != true || abs(angleDiff(t.facing, atan2(t.y - a.y, t.x - a.x))) < 1.2f
        val dx = cos(a.facing)
        val dy = sin(a.facing)
        if (unaware) {
            if (a === player && !t.surrendered) { stats.takedowns++; award(Merit.TAKEDOWN) }
            if (a.team == playerTeam && !t.surrendered) bets.onTakedown(a)
            applyDamage(t, 999f, a, dx, dy)
        } else applyDamage(t, spec.damage.base, a, dx, dy)
        repeat(5) {
            particles.add(Particle(t.x, t.y, dx * 2f + (rnd.nextFloat() - 0.5f) * 2f, dy * 2f + (rnd.nextFloat() - 0.5f) * 2f,
                0.4f, PKind.BLOOD, 0.06f))
        }
        return true
    }

    private fun fireRay(a: Actor, ang: Float, spec: WeaponSpec): Boolean {
        val dx = cos(ang)
        val dy = sin(ang)
        // Through whatever the round can punch through (doors, crates, thin walls...), losing a share of
        // its damage each time, until something stops it.
        var power = spec.ammo.penetration
        var mul = 1f
        var passes: ArrayList<Pair<Float, Float>>? = null
        var from = 0f
        var wallD: Float
        while (true) {
            wallD = from + map.castRay(a.x + dx * from, a.y + dy * from, dx, dy, spec.reach - from, Block.BULLET)
            if (wallD >= spec.reach) break
            val cost = penetrationCost(map.hitTileX, map.hitTileY)
            if (power <= cost || (passes?.size ?: 0) >= 4) break
            bulletThrough(map.hitTileX, map.hitTileY, Damage.at(spec.damage, wallD) * mul, a.x + dx * wallD, a.y + dy * wallD, dx, dy, a)
            mul *= (power - cost) / power
            power -= cost
            (passes ?: ArrayList<Pair<Float, Float>>().also { passes = it }).add(wallD to mul)
            from = wallD + 0.02f
        }
        val nx = map.hitNx
        val ny = map.hitNy
        val wallX = map.hitTileX
        val wallY = map.hitTileY
        /** What's left of the damage at distance [t], after whatever it went through on the way. */
        fun mulAt(t: Float): Float = passes?.lastOrNull { it.first < t }?.second ?: 1f
        var victim: Actor? = null
        var prop: Prop? = null
        var bestT = wallD
        fun ray(cx: Float, cy: Float, r: Float): Float {
            val fx = cx - a.x
            val fy = cy - a.y
            val along = fx * dx + fy * dy
            if (along < 0f) return Float.MAX_VALUE
            val perp2 = fx * fx + fy * fy - along * along
            if (perp2 > r * r) return Float.MAX_VALUE
            return max(0f, along - sqrt(r * r - perp2))
        }
        for (p in chem.props) {
            if (!p.alive) continue
            val t = ray(p.x, p.y, p.radius)
            if (t < bestT) { bestT = t; prop = p }
        }
        for (t in actors) {
            if (!t.alive || t.boarded || t.captive || t.team == a.team) continue
            // Lying on the ground: rounds go over, unless it's a hostile right in front of you (finishing him).
            if (t.downed && (t.team == playerTeam || dist(a.x, a.y, t.x, t.y) > FINISH_RANGE)) continue
            val hit = ray(t.x, t.y, t.radius + 0.04f)
            if (hit < bestT) { bestT = hit; victim = t; prop = null }
        }
        // The convoy's trucks: rounds smack into them.
        convoy.rayHit(a.x, a.y, dx, dy, bestT)?.let { (truck, t) ->
            val hx = a.x + dx * t
            val hy = a.y + dy * t
            tracers.add(Tracer(a.x + dx * 0.55f, a.y + dy * 0.55f, hx, hy, a.team))
            repeat(3) { particles.add(Particle(hx, hy, (-dx + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, (-dy + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, 0.18f, PKind.SPARK, 0.12f)) }
            sound(SoundId.ARMOR_HIT, hx, hy, 0.4f)
            convoy.shot(truck, Damage.at(spec.damage, t) * mulAt(t))
            return false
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
        // Rounds cracking past anyone else (or hitting the cover they're behind): heads down (behind cover, if they have some); shaky nerves more so.
        for (e in actors) {
            if (e === victim || e === player || !e.alive || e.team == a.team || e.brain == null || e.boarded) continue
            val fx = e.x - a.x
            val fy = e.y - a.y
            val along = fx * dx + fy * dy
            val past = along >= 0f && along <= bestT + 0.5f && fx * fx + fy * fy - along * along <= NEAR_MISS * NEAR_MISS
            // Or smacking into the cover right by him.
            val intoCover = dist(a.x + dx * bestT, a.y + dy * bestT, e.x, e.y) < NEAR_MISS + 0.4f
            if (!past && !intoCover) continue
            val n = e.traits.nerve
            e.pinnedUntil = max(e.pinnedUntil, time + 0.5f * (1f - 0.5f * n))
            if (rnd.nextFloat() < 0.5f - 0.35f * n) e.brain?.duck(0.5f + 0.4f * rnd.nextFloat())
        }
        // Glass on the way breaks (the bullet carries on through it).
        map.forEachOnRay(a.x, a.y, dx, dy, bestT) { tx, ty -> if (map.tile(tx, ty) == Tile.WINDOW) chem.shatter(tx, ty) }
        val mx = a.x + dx * 0.55f
        val my = a.y + dy * 0.55f
        val hx = a.x + dx * bestT
        val hy = a.y + dy * bestT
        tracers.add(Tracer(mx, my, hx, hy, a.team))
        val dmg = Damage.at(spec.damage, bestT) * mulAt(bestT)
        if (victim != null) {
            repeat(4) {
                particles.add(Particle(hx, hy, dx * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    dy * (1.5f + rnd.nextFloat() * 2f) + (rnd.nextFloat() - 0.5f) * 1.5f,
                    0.35f + rnd.nextFloat() * 0.2f, PKind.BLOOD, 0.05f + rnd.nextFloat() * 0.05f))
            }
            // Where on them: how far off their middle the round passes.
            val fx = victim.x - a.x
            val fy = victim.y - a.y
            val off = abs(fx * dy - fy * dx) / (victim.radius + 0.04f)
            val zone = Damage.zone(off, rnd.nextFloat())
            applyDamage(victim, dmg * zone.mul, a, dx, dy, zone = zone, pen = spec.ammo.penetration)
            return true
        }
        if (prop != null) {
            repeat(3) {
                particles.add(Particle(hx, hy, (-dx + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f,
                    (-dy + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, 0.18f, PKind.SPARK, 0.12f))
            }
            chem.hitProp(prop, dmg, dx, dy, a, bullet = true)
            return false
        }
        // The radio set: shoot it and it's dead.
        if (radioUp && a.team == playerTeam && ray(map.radioX, map.radioY, 0.3f) < bestT) {
            cutRadio(a)
            return false
        }
        // A security camera: shot out.
        for (cam in facility.cameras) if (!cam.broken && a.team == playerTeam && ray(cam.x, cam.y, 0.22f) < bestT) {
            facility.shootCamera(cam, a)
            return false
        }
        // An alarm panel: shot dead, nobody can raise the alarm from it.
        for (pn in facility.panels) if (!pn.broken && a.team == playerTeam && ray(pn.x, pn.y, 0.25f) < bestT) {
            facility.shootPanel(pn, a)
            return false
        }
        // A fuse box: shot to pieces, the lights go for good.
        for (b in this.power.boxes) if (!b.broken && a.team == playerTeam && ray(b.x, b.y, 0.25f) < bestT) {
            this.power.cut(b, a, smashed = true)
            return false
        }
        if (wallD < spec.reach && lights.shoot(wallX, wallY, a)) return false
        if (wallD < spec.reach) {
            if (map.tile(wallX, wallY) == Tile.CRATE) chem.damageCrate(wallX, wallY, dmg, hx, hy)
            map.door(wallX, wallY)?.let { damageDoor(it, dmg, a) }
            repeat(3) {
                particles.add(Particle(hx, hy, (nx + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f,
                    (ny + (rnd.nextFloat() - 0.5f) * 1.6f) * 2.5f, 0.18f, PKind.SPARK, 0.12f))
            }
            particles.add(Particle(hx, hy, nx * 0.4f, ny * 0.4f, 0.6f, PKind.DUST, 0.15f))
        }
        return false
    }

    fun applyDamage(v: Actor, dmg0: Float, src: Actor?, dx: Float, dy: Float, quiet: Boolean = false, zone: HitZone? = null, pen: Float = -1f) {
        if (!v.alive) return
        var dmg = dmg0
        if (zone != null) v.lastZone = zone
        // Your own rounds or blasts hitting your squad.
        if (src === player && v !== player && v.team == playerTeam && time - lastFriendlyFire > 2f) {
            lastFriendlyFire = time
            award(Merit.FRIENDLY_FIRE)
        }
        // Body armour soaks most of a hit anywhere but the head; heavier rounds get more of it through.
        if (v.armor > 0f && zone != HitZone.HEAD) {
            val through = if (pen < 0f) 0.5f else min(1f, 0.2f + 0.35f * pen)
            val soak = dmg * (1f - through)
            v.armor -= soak
            dmg -= soak
            sound(SoundId.ARMOR_HIT, v.x, v.y, 0.5f)
            particles.add(Particle(v.x - dx * 0.2f, v.y - dy * 0.2f, -dx * 2f, -dy * 2f, 0.2f, PKind.SPARK, 0.08f))
            if (v.armor <= 0f) {
                dmg -= v.armor
                v.armor = 0f
                repeat(8) { chem.splinter(v.x, v.y) }
                if (src === player) toast("His armour's gone")
            }
        }
        // A soft vest under his shirt: a little off a hit to the chest.
        if (v.traits.vest && zone == HitZone.TORSO) dmg *= 1f - Traits.VEST_SOAK
        v.hp -= dmg
        v.timeSinceHit = 0f
        if (practice && src === player) rangeTargets[v]?.let { i ->
            rangeHits += RangeHit(time, i, hypot(v.x - player.x, v.y - player.y), zone, dmg, dmg0 - dmg, v.hp <= 0f, player.weapon.spec.name, stats.shots + 1)
        }
        if (v.hp > 0f) when (zone) {
            HitZone.LEG -> if (!v.legWound) { v.legWound = true; if (v === player) toast("Hit in the leg: you're limping") }
            HitZone.ARM -> if (!v.armWound) { v.armWound = true; if (v === player) toast("Hit in the arm: your aim's shaky") }
            else -> {}
        }
        if (!quiet) {
            v.hitFlash = 0.12f
            v.x += dx * 0.03f
            v.y += dy * 0.03f
            pushOut(v)
            if (v === player) {
                shake = min(0.6f, shake + 0.25f)
                if (src != null && src !== v) {
                    damageDir = atan2(src.y - v.y, src.x - v.x)
                    damageDirTimer = 1f
                }
                sound(SoundId.HURT, v.x, v.y)
            } else {
                sound(SoundId.HIT, v.x, v.y, 0.7f)
                if (v.hp > 0f && v.role != Role.DOG) {
                    if (v.team == playerTeam) { say(v, VoiceLine.HIT, 0.35f, 5f); talk.onHit(v) } else if (!practice) say(v, VoiceLine.H_HIT, 0.3f, 4f)
                }
            }
            if (src === player && v.team != playerTeam) {
                hitMarker = 0.15f
                val kind = when { v.hp <= 0f -> HitKind.KILL; zone == HitZone.HEAD -> HitKind.HEAD; else -> HitKind.HIT }
                hitMarks.add(HitMark(v.x, v.y, kind, time))
                // Played where you are, so it's always clear (not panned off with the target).
                when (kind) {
                    HitKind.HIT -> sound(SoundId.HITMARK, player.x, player.y, 0.55f)
                    HitKind.HEAD -> sound(SoundId.HITMARK_KILL, player.x, player.y, 0.7f)
                    HitKind.KILL -> {
                        sound(SoundId.KILL_CONFIRM, player.x, player.y, 0.9f)
                        if (zone == HitZone.HEAD) sound(SoundId.HITMARK_KILL, player.x, player.y, 0.6f)
                        // A small kick to the camera, so it lands.
                        shake = min(0.6f, shake + 0.12f)
                    }
                }
            }
            if (src != null && src !== v) v.brain?.onDamaged(this, v, src)
        } else if (v === player && rnd.nextFloat() < 0.05f) sound(SoundId.HURT, v.x, v.y, 0.5f)
        if (v.hp <= 0f && (v.downed || !(knockDown(v) || pen >= 0f && woundDown(v, src)))) kill(v, src, dx, dy)
    }

    /**
     * A hostile shot down, but not cleanly (not the head, not torn apart, not burning) can go down
     * wounded instead: out of the fight, bleeding out, unless one of his own gets to him, drags him into
     * cover and patches him up (see EnemyBrain), and then he's back in it. Tougher men more often.
     */
    private fun woundDown(v: Actor, src: Actor?): Boolean {
        if (v.team == playerTeam || v.boarded || v.role !in FIGHTERS || practice || home) return false
        if (v.lastZone == HitZone.HEAD || v.hp < -OVERKILL * 0.5f || v.burning > 0f || v.surrendered) return false
        if (rnd.nextFloat() > (WOUNDED_CHANCE + 0.15f * v.traits.tough).coerceIn(0.1f, 0.45f)) return false
        v.downed = true
        v.downedBy = src
        v.hp = 0f
        v.bleedOut = ENEMY_BLEED_OUT
        v.reviveProgress = 0f
        v.crouching = false
        v.sprinting = false
        v.dragging?.let { it.draggedBy = null }
        v.dragging = null
        v.emote(Emote.DOWN, time)
        sound(SoundId.DEATH, v.x, v.y, 0.5f)
        if (caller === v) callTimer = -1f
        witnesses(v, src)
        onLoss(v)
        if (hostilesLeft == 0) toast("Area clear")
        return true
    }

    /** Guards who've started being tied (the lines at the start of it are said once). */
    private val tieSpoken = HashSet<Int>()

    /**
     * A prisoner Command talked round tells what he knows: the nearest of his own (up to two he knows of,
     * within [TALK_RANGE]) go on your map for good.
     */
    fun questioned(g: Actor) {
        if (!g.alive || !g.surrendered) return
        val told = actors.filter { it !== g && it.alive && !it.downed && !it.surrendered && !it.boarded && it.team == g.team &&
            it.role != Role.DOG && !it.intelMark && dist(it.x, it.y, g.x, g.y) < TALK_RANGE }
            .sortedBy { dist2(it.x, it.y, g.x, g.y) }.take(2)
        for (t in told) t.intelMark = true
        stats.questioned++
        toast(when (told.size) {
            0 -> "He talked: nobody else close, he says"
            1 -> "He talked: one more, marked on your map"
            else -> "He talked: ${told.size} more, marked on your map"
        })
    }

    /** Only a mate who actually sees him drop knows: a quiet kill stays quiet for everyone else. */
    private fun witnesses(v: Actor, src: Actor?) {
        for (m in actors) {
            if (!m.active || m.team != v.team || m === v) continue
            val d = dist(m.x, m.y, v.x, v.y)
            if (d > WITNESS_RANGE || !sightClear(m.x, m.y, v.x, v.y)) continue
            if (d > 2.5f && abs(angleDiff(m.facing, atan2(v.y - m.y, v.x - m.x))) > rad(80f)) continue
            (m.brain as? EnemyBrain)?.onWitness(this, m, v, src)
        }
    }

    /**
     * Morale: one of theirs down or dead. Where half a group is down (and at least two), each of the rest
     * takes it his own way, once: the green and the shaky break (give up if one of you is right there,
     * otherwise run for it); the old hands and steady ones dig in and get careful; the rest a bit warier.
     */
    private fun onLoss(v: Actor) {
        if (v.team == playerTeam || practice || home) return
        val near = actors.filter { it !== v && it.team == v.team && it.role in FIGHTERS && dist(it.x, it.y, v.x, v.y) < MORALE_RANGE }
        val lost = 1 + near.count { !it.alive || it.downed || it.surrendered }
        val standing = near.filter { it.active }
        if (lost < 2 || lost < standing.size) return
        for (g in standing) {
            val eb = g.brain as? EnemyBrain ?: continue
            if (eb.shaken) continue
            eb.shaken = true
            val tr = g.traits
            val breaks = tr.grade == Traits.Grade.GREEN || tr.nerve < -0.3f
            val digs = tr.grade == Traits.Grade.VETERAN || tr.nerve > 0.4f
            when {
                breaks && rnd.nextFloat() < 0.7f - 0.3f * tr.nerve -> {
                    val by = actors.filter { it.active && it.team == playerTeam && dist(it.x, it.y, g.x, g.y) < 9f && sightClear(it.x, it.y, g.x, g.y) }
                        .minByOrNull { dist(it.x, it.y, g.x, g.y) }
                    if (by != null && g.role != Role.HEAVY) surrender(g, by) else eb.breakAndRun(this, g)
                }
                digs -> g.traits = tr.with(caution = min(1f, tr.caution + 0.4f), nerve = min(1f, tr.nerve + 0.1f))
                else -> g.traits = tr.with(caution = min(1f, tr.caution + 0.2f))
            }
        }
    }

    /** A hostile down on the ground: [r] (one of his own) patching him up. */
    fun patchStep(r: Actor, d: Actor, dt: Float) {
        if (!d.downed || d.team == playerTeam) return
        d.reviveProgress += dt / ENEMY_PATCH_TIME
        r.crouching = true
        if (d.reviveProgress >= 1f) {
            d.downed = false
            d.downedBy = null
            d.hp = d.maxHp * 0.35f
            d.reviveProgress = 0f
            d.draggedBy?.let { it.dragging = null }
            d.draggedBy = null
            d.emote(Emote.OK, time)
            d.timeSinceHit = 0f
        }
    }

    /**
     * Your side doesn't die outright: knocked down, bleeding out, until someone patches them up. Not
     * when it's overkill (a blast right on top of them), and not you once there's nobody left to come.
     */
    private fun knockDown(v: Actor): Boolean {
        if (v.team != playerTeam || v.boarded || v.hp < -OVERKILL) return false
        if (v === player && squadmates().none { it.active }) return false
        v.downed = true
        v.hp = 0f
        v.bleedOut = BLEED_OUT
        bets.onDowned(v)
        v.reviveProgress = 0f
        v.crouching = false
        v.sprinting = false
        v.dragging?.let { it.draggedBy = null }
        v.dragging = null
        v.emote(Emote.DOWN, time)
        award(if (v === player) Merit.YOU_DOWN else Merit.SQUAD_DOWN)
        sound(SoundId.DEATH, v.x, v.y, 0.6f)
        nearestTeammate(v.x, v.y)?.takeIf { it !== v }?.let { say(it, VoiceLine.MAN_DOWN, 1f, 0f) }
        if (v.role == Role.TEAMMATE && player.alive && !player.downed) commandSays("man_down", whisper = false)
        if (v === player) toast("You're down! Hold on, the squad's coming")
        else toast("${v.callsign} is down! Get to them")
        return true
    }

    /** [r] patching up [d]: a few seconds while they're both still. */
    fun reviveStep(r: Actor, d: Actor, dt: Float) {
        if (!d.downed) return
        if (d.reviveProgress == 0f && r.team == playerTeam && r !== player) say(r, VoiceLine.PATCHING, 1f, 0f)
        // The medic is quicker at it.
        d.reviveProgress += dt / REVIVE_TIME * (if (r.squadRole == SquadRole.MEDIC) MEDIC_SPEED else 1f)
        r.crouching = true
        if (d.reviveProgress >= 1f) revive(d, r)
    }

    private fun revive(d: Actor, by: Actor) {
        d.downed = false
        d.hp = REVIVE_HP
        d.reviveProgress = 0f
        talk.onRevive(d, by)
        d.draggedBy?.let { it.dragging = null }
        d.draggedBy = null
        stats.revives++
        bets.onRevive(by)
        award(if (by === player) Merit.REVIVE else Merit.SQUAD_REVIVE)
        d.emote(Emote.OK, time)
        if (d !== player) say(d, VoiceLine.BACK_UP, 1f, 0f)
        toast(if (d === player) "${by.callsign} got you back up" else "${d.callsign} is back up")
    }

    /**
     * The downed: bleeding out, and pulled along on a short rope behind whoever's dragging them (they
     * stay where they are otherwise).
     */
    private fun updateDowned(dt: Float) {
        for (d in actors) {
            if (!d.alive || !d.downed) continue
            d.bleedOut -= dt
            if (d.bleedOut <= 0f || (d === player && squadmates().none { it.active })) {
                kill(d, if (d.team != playerTeam) d.downedBy else null, 0f, 0f)
                continue
            }
            if (rnd.nextFloat() < dt * 1.5f) decals.add(Decal(d.x, d.y, rnd.nextFloat() * TAU, DecalKind.BLOOD, 0.15f + rnd.nextFloat() * 0.1f))
            // A hostile on the ground calls for his mates now and then (fainter as he goes).
            if (d.team != playerTeam && d.draggedBy == null && rnd.nextFloat() < dt * DOWN_CALL_RATE) say(d, VoiceLine.H_HIT, 1f, 5f, "down_help")
            val g = d.draggedBy ?: continue
            if (!g.active || g.dragging !== d) { d.draggedBy = null; continue }
            val dx = d.x - g.x
            val dy = d.y - g.y
            val len = hypot(dx, dy)
            if (len > DRAG_ROPE) {
                d.x = g.x + dx / len * DRAG_ROPE
                d.y = g.y + dy / len * DRAG_ROPE
                pushOut(d)
                // Feet first, head towards whoever's pulling.
                d.facing = atan2(-dy, -dx)
            }
        }
    }

    /**
     * Guards who've lost their nerve put their hands up when someone on your side has them at
     * gunpoint, close: one on his own who's hurt, or caught off guard at a few metres. Checked twice a
     * second.
     */
    private fun checkSurrenders() {
        for (g in actors) {
            if (!g.alive || g.downed || g.boarded || g.surrendered || g.team == playerTeam || g.burning > 0f || g.role == Role.HEAVY) continue
            val eb = g.brain as? EnemyBrain ?: continue
            var threat: Actor? = null
            var td = SURRENDER_RANGE
            for (t in actors) {
                if (!t.active || t.team != playerTeam) continue
                val d = dist(t.x, t.y, g.x, g.y)
                if (d > td || abs(angleDiff(t.facing, atan2(g.y - t.y, g.x - t.x))) > rad(15f) || !sightClear(t.x, t.y, g.x, g.y)) continue
                threat = t; td = d
            }
            val t = threat ?: continue
            val alone = actors.none { it !== g && it.active && it.team == g.team && dist(it.x, it.y, g.x, g.y) < 10f }
            val shaken = g.hp < g.maxHp * 0.6f || g.legWound || g.armWound || g.stunTimer > 0f
            val offGuard = !eb.alerted && td < 3.5f
            val chance = when {
                alone && offGuard -> 0.6f
                alone && shaken -> 0.45f
                alone && td < 4f -> 0.12f
                shaken && g.hp < g.maxHp * 0.3f -> 0.1f
                else -> 0f
            }
            // Some would sooner die; some give up at the first chance.
            val k = (1f - 0.6f * g.traits.nerve).coerceAtLeast(0.2f)
            if (chance > 0f && rnd.nextFloat() < chance * k) surrender(g, t)
        }
    }

    fun surrender(g: Actor, by: Actor) {
        g.surrendered = true
        // Now and then an old hand only pretends (see SurrenderBrain.feint); never a heavy, never a man who broke.
        val tr = g.traits
        val feint = g.role != Role.HEAVY && (g.brain as? EnemyBrain)?.shaken != true &&
            (tr.grade == Traits.Grade.VETERAN || tr.nerve > 0.4f) && rnd.nextFloat() < FEINT_CHANCE
        g.brain = SurrenderBrain(g.brain, feint)
        g.sprinting = false
        g.crouching = false
        g.facing = atan2(by.y - g.y, by.x - g.x)
        if (caller === g) callTimer = -1f
        say(g, VoiceLine.H_SURRENDER, 1f, 0f)
        if (by === player) {
            player.emote(Emote.ORDER, time)
            player.emoteText = "HANDS UP!"
            commandSays("order_hands_up")
        } else if (by.role == Role.TEAMMATE) {
            say(by, VoiceLine.SURRENDER, 1f, 0f)
            toast("He's given up: walk up to him to tie him, or leave him to the squad")
        }
    }

    /**
     * [by], a squadmate, at a guard with his hands up: a step of tying him ([RESTRAIN_TIME] in all, the
     * same as yours). True once he's tied.
     */
    fun restrainStep(by: Actor, g: Actor, dt: Float): Boolean {
        if (!g.alive || !g.surrendered || g.restrained) return g.restrained
        // Starting to tie him: you tell him to keep still; he complains (or threatens).
        if (g.id !in tieSpoken) {
            tieSpoken += g.id
            if (by === player) commandSays("tie_up", whisper = false)
            say(g, VoiceLine.H_SURRENDER, 1f, 0f, "surrender_tied")
        }
        g.restrainAt = time
        by.facing = turnTowards(by.facing, atan2(g.y - by.y, g.x - by.x), 6f * dt)
        g.restrainProgress = min(1f, g.restrainProgress + dt / RESTRAIN_TIME)
        if (g.restrainProgress >= 1f) restrain(g, by)
        return g.restrained
    }

    /** Ties up a guard who surrendered: out of the mission for good. */
    private fun restrain(g: Actor, by: Actor = player) {
        g.restrained = true
        stats.captured++
        award(Merit.CAPTURE)
        sound(SoundId.SWITCH, g.x, g.y, 0.8f)
        toast(if (by === player) "Hostile restrained" else "${by.callsign} tied him up")
        if (by !== player && by.role == Role.TEAMMATE) say(by, VoiceLine.CLEAR, 1f, 0f, "tied_done")
        if (hostilesLeft == 0) toast("Area clear")
    }


    private fun kill(v: Actor, src: Actor?, dx: Float, dy: Float) {
        // A hostile who was already down: his mates saw him go then.
        val wasDown = v.downed && v.team != playerTeam
        v.alive = false
        v.hp = 0f
        v.downed = false
        v.downedBy = null
        v.draggedBy?.let { it.dragging = null }
        v.draggedBy = null
        v.dragging?.let { it.draggedBy = null }
        v.dragging = null
        v.deathTime = time
        val rot = if (dx != 0f || dy != 0f) atan2(dy, dx) else rnd.nextFloat() * TAU
        decals.add(Decal(v.x + dx * 0.2f, v.y + dy * 0.2f, rnd.nextFloat() * TAU, DecalKind.BLOOD, 0.45f + rnd.nextFloat() * 0.2f))
        // The body keeps whatever push killed it: a blast throws it across the floor.
        decals.add(Decal(v.x + dx * 0.25f, v.y + dy * 0.25f, rot, DecalKind.CORPSE, 1f, v).apply {
            vx = v.kvx + dx * 1.2f
            vy = v.kvy + dy * 1.2f
        })
        v.kvx = 0f; v.kvy = 0f
        sound(SoundId.DEATH, v.x, v.y, 0.8f)
        if (v.role == Role.HVT) ops.onHvtKilled(src)
        if (v.role == Role.HOSTAGE) ops.onHostageKilled()
        if (v.team != playerTeam) {
            if (v === marked) {
                // The squad got him, whoever of them it was.
                if (src != null && src !== player && src.team == playerTeam) award(Merit.MARKED_KILL)
                markedBy?.let { (it.brain as? TeammateBrain)?.dropTask() }
                clearMark()
            }
            if (v.surrendered && src?.team == playerTeam) {
                // He'd given up.
                award(Merit.PRISONER_KILLED)
                toast("He'd surrendered")
            } else if (v.role == Role.SCIENTIST && src?.team == playerTeam && level.civilians) {
                award(Merit.CIVILIAN_KILLED)
                toast("A civilian. Unarmed")
            } else if (v.role == Role.SCIENTIST && src?.team == playerTeam) {
                // He was unarmed.
                award(Merit.SCIENTIST_KILLED)
                toast("He was a scientist, unarmed")
            } else if (src === player) {
                stats.kills++
                award(Merit.KILL)
                if (v.lastZone == HitZone.HEAD) award(Merit.HEADSHOT)
            } else if (src?.team == playerTeam) {
                stats.squadKills++
                award(Merit.SQUAD_KILL)
            }
            if (src != null && src.team == playerTeam && !v.surrendered && v.role != Role.SCIENTIST && v.role != Role.HOSTAGE)
                bets.onKill(v, src, hypot(v.x - src.x, v.y - src.y))
            if (src === player && !v.surrendered && (v.burning > 0f || blastActive)) {
                stats.environmentKills++
                award(Merit.ENVIRONMENT)
            }
            clearPending = true
            when {
                src?.role == Role.TEAMMATE && squadSilent && v.brain?.alerted != true -> say(src, VoiceLine.QUIET_KILL, 0.8f)
                src?.role == Role.TEAMMATE -> say(src, VoiceLine.TANGO_DOWN, 0.8f)
                src === player -> randomTeammate()?.let { say(it, VoiceLine.NICE_SHOT, 0.35f, 6f) }
            }
            talk.onKill(v, src)
            if (!wasDown) {
                witnesses(v, src)
                onLoss(v)
                if (hostilesLeft == 0) toast("Area clear")
            }
        } else {
            // A squadmate gone for good gets the serious line; anyone else, "man down".
            nearestTeammate(v.x, v.y)?.takeIf { it !== v }?.let { say(it, if (v.role == Role.TEAMMATE) VoiceLine.KIA else VoiceLine.MAN_DOWN, 1f, 0f) }
            talk.onKia(v)
            if (v.role == Role.TEAMMATE) commandSays("kia_" + v.callsign.lowercase(), delay = 1.8f)
            if (v.role == Role.TEAMMATE) {
                toast("${v.callsign} is KIA")
                award(Merit.SQUAD_KIA)
                // Gone for good: the game keeps this the moment it happens.
                if (v.rosterId >= 0) fallen.add(v.rosterId)
            }
        }
        if (v === player) {
            phase = Phase.LOST
            phaseTime = 0f
        }
        if (decals.size > 400) decals.removeAt(0)
    }

    /** Set while an explosion is dealing its damage (for the kill stats). */
    var blastActive = false

    fun startReload(a: Actor) {
        val ws = a.weapon
        val spec = ws.spec
        if (spec.melee || a.reloading || ws.mag >= spec.magSize || ws.reserve <= 0) return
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
            WeaponClass.SHOTGUN, WeaponClass.MELEE -> null
            else -> SoundId.RELOAD_RIFLE
        }
        if (sid != null) sound(sid, a.x, a.y, if (a === player) 0.8f else 0.4f)
        // In a fight, a mate covers him while he reloads.
        if (a !== player && a.brain?.let { it.alerted || it.inCover } == true) coverMate(a, t + 0.5f)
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
            if (ws.reserve > 0 && ws.mag < spec.magSize) {
                ws.mag++
                ws.reserve--
                sound(SoundId.SHELL_IN, a.x, a.y, if (a === player) 0.7f else 0.35f)
            }
            if (ws.mag < spec.magSize && ws.reserve > 0) {
                a.reloadTimer = spec.reloadTime
                a.reloadTotal = spec.reloadTime
            } else {
                sound(SoundId.PUMP, a.x, a.y, if (a === player) 0.7f else 0.35f)
            }
        } else {
            val take = min(spec.magSize - ws.mag, ws.reserve)
            ws.mag += take
            ws.reserve -= take
        }
    }

    fun switchWeapon(a: Actor) {
        if (a.weapons.size < 2) return
        a.weapon.burstLeft = 0
        a.weaponIndex = (a.weaponIndex + 1) % a.weapons.size
        a.reloadTimer = 0f
        a.cooldown = 0.35f
        a.bloom = 0f
        sound(SoundId.SWITCH, a.x, a.y, 0.6f)
    }

    // ------------------------------------------------------------------ grenades

    /** Throws so the grenade comes to rest roughly [distance] metres away (unless it hits a wall). */
    /** Throws a grenade, or sets a breaching charge. False if nothing happened (no door or wall to set a charge on). */
    private fun useTactical(a: Actor, t: Tactical): Boolean {
        if (t.kind == GrenadeKind.BREACH) return plantCharge(a)
        throwGrenade(a, t.kind, 7.5f)
        return true
    }

    /** A door that's still up, or a thin wall: what a breaching charge can open. */
    fun breachable(tx: Int, ty: Int): Boolean = when (map.tile(tx, ty)) {
        Tile.THIN_WALL -> true
        Tile.DOOR -> map.door(tx, ty)?.destroyed == false
        else -> false
    }

    /**
     * Sticks a breaching charge on the door or thin wall [a] is standing at and facing. It goes off after
     * [BREACH_FUSE] seconds: time to step to the side. False if there's nothing to set it on.
     */
    fun plantCharge(a: Actor): Boolean {
        val cx = floor(a.x).toInt()
        val cy = floor(a.y).toInt()
        var bx = -1
        var by = -1
        var best = Float.MAX_VALUE
        for (ty in cy - 2..cy + 2) for (tx in cx - 2..cx + 2) {
            if (!breachable(tx, ty)) continue
            val d = dist(a.x, a.y, tx + 0.5f, ty + 0.5f)
            val off = abs(angleDiff(a.facing, atan2(ty + 0.5f - a.y, tx + 0.5f - a.x)))
            if (d > 1.7f || off > rad(100f)) continue
            if (d + off < best) { best = d + off; bx = tx; by = ty }
        }
        if (bx < 0) {
            if (a === player) toast("Stand at a door or thin wall to set the charge")
            return false
        }
        // On the face towards us.
        val px = bx + 0.5f
        val py = by + 0.5f
        val (gx, gy) = if (abs(a.x - px) > abs(a.y - py)) (px + 0.55f * kotlin.math.sign(a.x - px)) to py
            else px to (py + 0.55f * kotlin.math.sign(a.y - py))
        grenades.add(Grenade(gx, gy, 0f, 0f, a, GrenadeKind.BREACH).apply { targetX = bx; targetY = by })
        a.cooldown = 0.6f
        sound(SoundId.PIN, gx, gy, 0.8f)
        if (a.team == playerTeam) { say(a, VoiceLine.BREACHING, 1f, 1f); talk.onBreach() }
        return true
    }

    /**
     * The charge goes off: the door or wall is gone, and the blast goes into the room beyond. Everyone
     * there is thrown, stunned and hurt (badly if right behind it); on your side it's just a jolt.
     */
    private fun breach(g: Grenade) {
        if (g.owner.team == playerTeam) award(Merit.BREACH)
        val tx = g.targetX
        val ty = g.targetY
        val cx = tx + 0.5f
        val cy = ty + 0.5f
        var fx = cx - g.x
        var fy = cy - g.y
        val fl = max(hypot(fx, fy), 0.01f)
        fx /= fl; fy /= fl
        when (map.tile(tx, ty)) {
            Tile.THIN_WALL -> breakWall(tx, ty)
            Tile.DOOR -> map.door(tx, ty)?.let { if (!it.destroyed) { it.destroyed = true; it.hp = 0f; pathsChanged() } }
            else -> {}
        }
        sound(SoundId.EXPLOSION, cx, cy)
        emitNoise(cx, cy, 30f, NoiseKind.FLASH, g.owner)
        shakeIfNear(cx, cy, 0.6f)
        decals.add(Decal(g.x, g.y, rnd.nextFloat() * TAU, DecalKind.SCORCH, 0.35f))
        particles.add(Particle(cx, cy, 0f, 0f, 0.3f, PKind.FIRE, 0.6f))
        repeat(16) {
            // Debris blown into the room.
            val ang = atan2(fy, fx) + (rnd.nextFloat() - 0.5f) * 1.6f
            val s = 3f + rnd.nextFloat() * 6f
            particles.add(Particle(cx, cy, cos(ang) * s, sin(ang) * s, 0.4f + rnd.nextFloat() * 0.3f,
                if (it % 2 == 0) PKind.SPLINTER else PKind.DUST, 0.08f, rnd.nextFloat() * TAU, (rnd.nextFloat() - 0.5f) * 30f))
        }
        repeat(8) {
            particles.add(Particle(cx + fx * rnd.nextFloat(), cy + fy * rnd.nextFloat(), fx * rnd.nextFloat(), fy * rnd.nextFloat(),
                2f + rnd.nextFloat(), PKind.SMOKE, 0.5f + rnd.nextFloat() * 0.4f))
        }
        blastActive = true
        for (v in actors.toList()) {
            if (!v.alive || v.boarded) continue
            val ox = v.x - cx
            val oy = v.y - cy
            val d = max(hypot(ox, oy), 0.05f)
            if (ox * fx + oy * fy > 0f && d < BREACH_REACH && sightClear(cx, cy, v.x, v.y)) {
                val k = 1f - d / BREACH_REACH
                v.stunTimer = max(v.stunTimer, 1.2f + 2.3f * k)
                if (v.team != g.owner.team) v.revealTimer = 3f
                v.kvx += ox / d * 8f * k
                v.kvy += oy / d * 8f * k
                applyDamage(v, 75f * k * k, g.owner, ox / d, oy / d)
            } else if (d < 1.6f) {
                v.stunTimer = max(v.stunTimer, 0.5f)
                applyDamage(v, 8f * (1f - d / 1.6f), g.owner, ox / d, oy / d)
            }
        }
        blastActive = false
        for (p in chem.props) {
            if (!p.alive) continue
            val ox = p.x - cx
            val oy = p.y - cy
            val d = max(hypot(ox, oy), 0.05f)
            if (ox * fx + oy * fy <= 0f || d > BREACH_REACH) continue
            val k = 1f - d / BREACH_REACH
            p.vx += ox / d * 120f * k / p.mass
            p.vy += oy / d * 120f * k / p.mass
        }
    }

    /** Knocks a hole in a thin wall: rubble on the floor and a new way through. */
    fun breakWall(tx: Int, ty: Int) {
        if (map.tile(tx, ty) != Tile.THIN_WALL) return
        map.setTile(tx, ty, Tile.RUBBLE)
        chem.resetTile(ty * map.w + tx)
        pathsChanged()
        val cx = tx + 0.5f
        val cy = ty + 0.5f
        sound(SoundId.DOOR_KICK, cx, cy)
        repeat(10) {
            val ang = rnd.nextFloat() * TAU
            val s = 1f + rnd.nextFloat() * 3f
            particles.add(Particle(cx, cy, cos(ang) * s, sin(ang) * s, 0.8f + rnd.nextFloat() * 0.6f, PKind.DUST, 0.12f + rnd.nextFloat() * 0.1f))
        }
    }

    /**
     * How much punch a round needs to go through tile (tx, ty) (see [AmmoType.penetration]); real walls,
     * pillars and marble counters stop everything.
     */
    fun penetrationCost(tx: Int, ty: Int): Float = when (map.tile(tx, ty)) {
        Tile.DOOR -> 0.35f
        Tile.HEDGE -> 0.15f
        Tile.CRATE -> if (chem.crateHp[ty * map.w + tx] < 0f) Float.MAX_VALUE else 0.5f
        Tile.VAN -> 0.9f
        Tile.THIN_WALL -> 0.8f
        Tile.SANDBAG -> 1.5f
        else -> Float.MAX_VALUE
    }

    /** A round going through a door, crate or wall: splinters and dust on both sides, and it takes a share of the damage. */
    private fun bulletThrough(tx: Int, ty: Int, dmg: Float, hx: Float, hy: Float, dx: Float, dy: Float, src: Actor) {
        when (map.tile(tx, ty)) {
            Tile.CRATE -> chem.damageCrate(tx, ty, dmg * 0.5f, hx, hy)
            Tile.DOOR -> map.door(tx, ty)?.let { damageDoor(it, dmg * 0.5f, src) }
            else -> {}
        }
        particles.add(Particle(hx, hy, -dx * 0.6f, -dy * 0.6f, 0.5f, PKind.DUST, 0.12f))
        particles.add(Particle(hx + dx, hy + dy, dx * 1.5f, dy * 1.5f, 0.5f, PKind.DUST, 0.1f))
    }

    /** Shooting a door up: splinters, and with enough it comes apart (a close shotgun blast does it in one). */
    fun damageDoor(d: Door, dmg: Float, src: Actor?) {
        if (d.destroyed) return
        d.hp -= dmg
        val cx = d.x + 0.5f
        val cy = d.y + 0.5f
        chem.splinter(cx, cy)
        if (d.hp > 0f) return
        d.destroyed = true
        pathsChanged()
        repeat(8) { chem.splinter(cx, cy) }
        sound(SoundId.DOOR_KICK, cx, cy)
        emitNoise(cx, cy, 10f, NoiseKind.KICK, src)
    }

    fun throwGrenade(a: Actor, kind: GrenadeKind, distance: Float, angle: Float = a.facing) {
        val dx = cos(angle)
        val dy = sin(angle)
        val v = distance * GRENADE_DRAG
        grenades.add(Grenade(a.x + dx * 0.4f, a.y + dy * 0.4f, dx * v, dy * v, a, kind))
        a.cooldown = 0.5f
        sound(SoundId.PIN, a.x, a.y, if (a === player) 0.7f else 0.4f)
        sound(SoundId.THROW, a.x, a.y, 0.6f)
        if (a.team == playerTeam) when (kind) {
            GrenadeKind.FRAG, GrenadeKind.FIRE -> say(a, VoiceLine.FRAG_OUT, 1f, 1f)
            GrenadeKind.FLASH -> say(a, VoiceLine.FLASH_OUT, 1f, 1f)
            else -> {}
        }
    }

    private fun updateGrenades(dt: Float) {
        val it = grenades.iterator()
        val done = ArrayList<Grenade>()
        while (it.hasNext()) {
            val g = it.next()
            g.fuse -= dt
            g.bounceCooldown -= dt
            val sp = hypot(g.vx, g.vy)
            g.spin += sp * dt * 3f
            var bounced = false
            val nx = g.x + g.vx * dt
            if (blocksGrenade(floor(nx).toInt(), floor(g.y).toInt(), sp)) { g.vx = -g.vx * 0.45f; bounced = true } else g.x = nx
            val ny = g.y + g.vy * dt
            if (blocksGrenade(floor(g.x).toInt(), floor(ny).toInt(), sp)) { g.vy = -g.vy * 0.45f; bounced = true } else g.y = ny
            // Grenades knock loose things about too.
            for (p in chem.props) if (p.alive && dist(p.x, p.y, g.x, g.y) < p.radius + 0.1f && sp > 1.5f) {
                p.vx += g.vx * 0.4f / p.mass * 10f; p.vy += g.vy * 0.4f / p.mass * 10f
                g.vx *= -0.3f; g.vy *= -0.3f
                bounced = true
            }
            if (bounced && g.bounceCooldown <= 0f && hypot(g.vx, g.vy) > 1f) {
                sound(SoundId.BOUNCE, g.x, g.y, 0.5f)
                g.bounceCooldown = 0.15f
            }
            val f = 1f - min(1f, GRENADE_DRAG * dt)
            g.vx *= f
            g.vy *= f
            if (g.fuse <= 0f) {
                done.add(g)
                it.remove()
            }
        }
        for (g in done) detonate(g)
    }

    /** Walls stop a grenade; a window stops a slow one, but a hard throw goes through the glass. */
    private fun blocksGrenade(x: Int, y: Int, speed: Float): Boolean {
        if (map.tile(x, y) == Tile.WINDOW) {
            if (speed > 4f) { chem.shatter(x, y); return false }
            return true
        }
        return map.blocks(x, y, Block.THROWN)
    }

    private fun detonate(g: Grenade) {
        when (g.kind) {
            GrenadeKind.FRAG -> {
                chem.explode(g.x, g.y, FRAG_RADIUS, 170f, g.owner)
                if (g.owner.team != playerTeam) talk.onGrenade(g.x, g.y, FRAG_RADIUS)
            }
            GrenadeKind.FLASH -> explodeFlash(g)
            GrenadeKind.BREACH -> breach(g)
            GrenadeKind.SMOKE -> {
                chem.smokes.add(Smoke(g.x, g.y))
                sound(SoundId.HISS, g.x, g.y, 0.8f)
            }
            GrenadeKind.DECOY -> chem.decoys.add(Decoy(g.x, g.y, g.owner))
            GrenadeKind.FIRE -> {
                // The bottle breaks and the fuel lights.
                sound(SoundId.GLASS, g.x, g.y, 0.7f)
                chem.spill(g.x, g.y, 1.7f, 0.8f)
                val r = 2
                val cx = floor(g.x).toInt()
                val cy = floor(g.y).toInt()
                for (ty in cy - r..cy + r) for (tx in cx - r..cx + r) if (map.inBounds(tx, ty)) {
                    val i = ty * map.w + tx
                    if (chem.oil[i] > 0.05f) chem.ignite(i, 0.9f)
                }
                particles.add(Particle(g.x, g.y, 0f, 0f, 0.5f, PKind.FIRE, 1.6f))
                emitNoise(g.x, g.y, 10f, NoiseKind.KICK, g.owner)
                for (a in actors) if (a.alive && dist(a.x, a.y, g.x, g.y) < 1.2f) { a.burning = 3.5f; a.burnedBy = g.owner }
            }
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
            if (d > 11f || !sightClear(g.x, g.y, a.x, a.y)) continue
            val k = 1f - d / 11f
            when {
                a.team != g.owner.team -> {
                    a.stunTimer = max(a.stunTimer, (1f + 3.2f * k) * (if (a.role == Role.HEAVY) 0.4f else 1f))
                    a.revealTimer = 3f
                    a.brain?.onDamaged(this, a, g.owner)
                }
                a === player -> {
                    val facingIt = abs(angleDiff(a.facing, atan2(g.y - a.y, g.x - a.x))) < rad(75f)
                    whiteout = max(whiteout, k * 2.4f * (if (facingIt) 1f else 0.35f))
                }
                // The breach team knows it's coming and looks away.
                breaches.any { a in it.mates } -> Unit
                else -> a.stunTimer = max(a.stunTimer, 0.6f * k)
            }
        }
    }

    /**
     * Something about to go off near (x, y) that a soldier should run from: a live frag, or a barrel
     * or gas cylinder that's burning or flying. Returns its position, or null.
     */
    fun danger(x: Float, y: Float): Pair<Float, Float>? {
        grenades.firstOrNull { it.kind == GrenadeKind.FRAG && dist(it.x, it.y, x, y) < FRAG_RADIUS + 0.5f &&
            map.lineClear(it.x, it.y, x, y, Block.BULLET) }?.let { return it.x to it.y }
        chem.danger(x, y, 5f)?.let { return it.x to it.y }
        return null
    }

    fun shakeIfNear(x: Float, y: Float, amount: Float) {
        val d = dist(x, y, player.x, player.y)
        if (d < 14f) shake = min(0.7f, shake + amount * (1f - d / 14f))
    }

    // ------------------------------------------------------------------ noise

    /**
     * A noise at (x, y). Everyone in earshot reacts, but for a loud noise only the few guards closest
     * to it go to look: the rest stay at their posts, alert and watching. No more whole compounds
     * converging on one gunshot.
     */
    fun emitNoise(x: Float, y: Float, radius: Float, kind: NoiseKind, source: Actor?) {
        val loud = kind == NoiseKind.SHOT || kind == NoiseKind.KICK || kind == NoiseKind.FLASH || kind == NoiseKind.SHOUT
        val responders = ArrayList<Pair<Actor, Float>>()
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || a === source || a.brain == null) continue
            val d = dist(a.x, a.y, x, y)
            if (d > radius * 1.15f) continue
            if (!floors.same(a.x, a.y, x, y)) continue
            // Sharp ears hear a little further, dull ones a little less.
            val ears = 1f + a.traits.awareness * 0.15f
            val eff = (if (map.lineClear(x, y, a.x, a.y, Block.SIGHT)) radius else radius * 0.6f) * ears
            if (d > eff) continue
            val eb = a.brain as? EnemyBrain
            if (loud && eb != null && !eb.alerted && source?.team != a.team) responders.add(a to d)
            else a.brain?.onNoise(this, a, x, y, kind, source)
        }
        if (responders.isNotEmpty()) {
            responders.sortBy { it.second }
            responders.forEachIndexed { k, (a, _) ->
                if (k < MAX_RESPONDERS) a.brain?.onNoise(this, a, x, y, kind, source)
                else (a.brain as EnemyBrain).hearDistant(this, a, x, y)
            }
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

    fun computeVisibility() {
        val p = player
        lightActive = p.muzzleFlash > 0.03f
        if (lightActive) {
            for (i in 0 until LIGHT_RAYS) {
                val a = i * TAU / LIGHT_RAYS
                val c = cos(a)
                val s = sin(a)
                var d = map.castRay(p.x, p.y, c, s, LIGHT_R, Block.SIGHT)
                if (d < LIGHT_R) d = min(d + 0.35f, LIGHT_R)
                lightPoly[i * 2] = p.x + c * d
                lightPoly[i * 2 + 1] = p.y + s * d
            }
        }
    }

    /** How directly a point is in front of you: 1 in the centre of view, fading to the sides (ignores walls). */
    /** How far you make things out towards (x, y): further, straight ahead, with the view opened out. */
    fun seeRange(x: Float, y: Float): Float {
        val p = player
        val r = if (zoomedOut && abs(angleDiff(p.facing, atan2(y - p.y, x - p.x))) < SCOPE_HALF) max(VIEW_RANGE, viewWidth + 2f) else VIEW_RANGE
        return weatherRange(r)
    }

    fun coneFactor(x: Float, y: Float): Float {
        val p = player
        val d = dist(p.x, p.y, x, y)
        if (d > seeRange(x, y)) return 0f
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
            val range = seeRange(a.x, a.y)
            if (d < range && sightClear(p.x, p.y, a.x, a.y)) {
                val far = clamp((range - d) / (range * 0.3f), 0f, 1f)
                target = max(coneFactor(a.x, a.y), PERIPHERAL_SEEN * far)
                if (lightActive && d < LIGHT_R) target = max(target, 0.8f)
            }
            if (a.revealTimer > 0f) target = max(target, 0.9f)
            a.seen = if (target > a.seen) min(target, a.seen + dt * 10f) else max(target, a.seen - dt * 3f)
            if (a.seen > 0.6f) a.lastSeenAt = time
            // The first time you get a good look at a hostile, you react too.
            if (a.team != playerTeam && !a.spotted && a.seen > 0.6f) {
                a.spotted = true
                p.emote(Emote.ALERT, time)
            }
        }
    }

    // ------------------------------------------------------------------ objectives

    /** A guard has spotted one of you: with the radio up, they'll call it in unless stopped. */
    fun onGuardAlert(guard: Actor) {
        if (alarm || !radioUp || callTimer >= 0f) return
        callTimer = RADIO_CALL
        caller = guard
        callChatter = 0f
    }

    fun cutRadio(by: Actor?) {
        if (!radioUp) return
        radioUp = false
        if (by?.team == playerTeam) award(Merit.RADIO)
        callTimer = -1f
        sound(SoundId.RADIO_CUT, map.radioX, map.radioY)
        emitNoise(map.radioX, map.radioY, 5f, NoiseKind.DOOR, by)
        repeat(10) {
            val a = rnd.nextFloat() * TAU
            particles.add(Particle(map.radioX, map.radioY, cos(a) * 3f, sin(a) * 3f, 0.3f, PKind.SPARK, 0.1f))
        }
        toast(if (alarm) "Radio destroyed: the alarm's silenced" else "Radio cut: nobody can call the alarm in")
        commandSays("radio_cut", whisper = false, delay = 1f)
    }

    private fun updateAlarm(dt: Float) {
        // Once raised, the alarm keeps wailing (softly, heard all over) until the radio's destroyed.
        if (alarm && radioUp) {
            alarmRing -= dt
            if (alarmRing <= 0f) {
                alarmRing += ALARM_PERIOD
                sound(SoundId.ALARM, player.x, player.y, ALARM_VOLUME)
            }
        }
        if (callTimer < 0f) return
        // A guard calling you in: you hear him on the radio, so you know to stop him.
        caller?.let { c ->
            callChatter -= dt
            if (callChatter <= 0f && c.alive) { callChatter = 1.4f; sound(SoundId.RADIO_CALL, c.x, c.y, 0.8f) }
        }
        val c = caller
        if (c == null || !c.alive || c.surrendered || c.stunTimer > 0f) { callTimer = -1f; return }
        callTimer -= dt
        if (callTimer > 0f) return
        callTimer = -1f
        raiseAlarm(c)
    }

    /** The alarm goes up ([c] called it in, or hit a panel): the guards are told where you were seen. */
    fun raiseAlarm(c: Actor) {
        val (tx, ty) = (c.brain as? EnemyBrain)?.lastKnown ?: (player.x to player.y)
        raiseAlarmAt(tx, ty, c)
    }

    /** The alarm goes up with you seen at ([tx], [ty]) (a camera, say). */
    fun raiseAlarmAt(tx: Float, ty: Float, c: Actor? = null) {
        if (alarm) return
        alarm = true
        alarmRing = 0f
        commandSays("alarm", whisper = false)
        toast("Alarm raised: the guards are searching for you")
        // A few more guards go to where you were seen; the rest tighten up at their posts.
        actors.filter { it.alive && !it.downed && it.team != playerTeam && it !== c && it.brain?.alerted != true && it.brain is EnemyBrain }
            .sortedBy { dist2(it.x, it.y, tx, ty) }
            .forEachIndexed { k, a -> (a.brain as? EnemyBrain)?.onAlarm(this, a, tx, ty, respond = k < MAX_RESPONDERS && floors.same(a.x, a.y, tx, ty)) }
        facility.onAlarm()
    }

    private fun checkObjectives(dt: Float) {
        val p = player
        if (!p.alive) return
        if (map.hasIntel && !intelTaken) {
            val d = dist(p.x, p.y, map.intelX, map.intelY)
            if (level.intelTime <= 0f) {
                if (d < 0.9f) takeIntel()
            } else if (d < 1.3f) {
                if (!downloadToast) { toast("Downloading… stay close"); downloadToast = true }
                intelProgress = min(1f, intelProgress + dt / level.intelTime)
                if (intelProgress >= 1f) takeIntel()
            }
        }
        if (radioUp && map.radioX >= 0f && dist(p.x, p.y, map.radioX, map.radioY) < 1.1f) {
            radioProgress = min(1f, radioProgress + dt / RADIO_CUT_TIME)
            if (radioProgress >= 1f) cutRadio(p)
        }
        // Standing at a fuse box pulls the breaker, quietly.
        for (b in power.boxes) {
            if (!b.live) continue
            if (dist(p.x, p.y, b.x, b.y) < 1.1f) {
                b.progress = min(1f, b.progress + dt / Power.CUT_TIME)
                if (b.progress >= 1f) power.cut(b, p, smashed = false)
            } else b.progress = max(0f, b.progress - dt)
        }
        val atHatch = silo.hatchLz(p.x, p.y)
        if (heli == null && ops.readyToExfil() && (map.tile(floor(p.x).toInt(), floor(p.y).toInt()) == Tile.EXTRACT || atHatch)) {
            // Call in the helicopter (or the boat); hold the landing zone until it's in. (With the radar down, it'll come to the silo hatch.)
            val (lx, ly) = if (atHatch) level.hatchLz!!.let { (x, y) -> x + 0.5f to y + 0.5f } else map.extractX to map.extractY
            heli = Helicopter.inbound(map, lx, ly, boat = level.boatExfil)
            toast(if (level.boatExfil) "Boat inbound: hold the jetty" else "Helicopter inbound: hold the landing zone")
            randomTeammate()?.let { say(it, VoiceLine.EXTRACT, 1f, 0f) }
        }
    }

    private fun takeIntel() {
        pendingCheckpoint = "INTEL SECURED"
        if (!intelTaken) award(if (level.intelRequired) Merit.INTEL else Merit.MANIFEST)
        intelTaken = true
        intelProgress = 1f
        toast(level.intelDone)
        sound(SoundId.PICKUP, player.x, player.y)
        randomTeammate()?.let { say(it, VoiceLine.INTEL, 1f, 0f) }
        if (dustGate) {
            commandSays("intel", whisper = false, delay = 2.2f)
            // And if you're not on your way out a while later, the way out.
            commandSays("extract", delay = 14f) { heli == null && phase == Phase.PLAYING }
        }
    }

    /** A body of [a]'s side that [a] can see and nobody has found yet (and marks it found). */
    fun findBody(a: Actor): Decal? {
        for (d in decals) {
            if (d.kind != DecalKind.CORPSE || d.found || d.actor?.team != a.team) continue
            val dd = dist(a.x, a.y, d.x, d.y)
            if (dd > BODY_RANGE || abs(angleDiff(a.facing, atan2(d.y - a.y, d.x - a.x))) > rad(65f)) continue
            if (!sightClear(a.x, a.y, d.x, d.y)) continue
            d.found = true
            return d
        }
        return null
    }

    fun noteFirstAlert(): Boolean {
        val first = !anyAlerted
        anyAlerted = true
        if (first) randomTeammate()?.let { say(it, VoiceLine.ALARM, 1f, 0f) }
        return first
    }

    // ------------------------------------------------------------------ fx

    private fun updateFx(dt: Float) {
        shake = max(0f, shake - dt * 1.8f)
        whiteout = max(0f, whiteout - dt * 0.9f)
        damageDirTimer = max(0f, damageDirTimer - dt)
        hitMarker = max(0f, hitMarker - dt)
        hitMarks.removeAll { time - it.at > HIT_MARK_LIFE }
        tracers.removeAll { it.life -= dt; it.life <= 0f }
        ripples.removeAll { it.life -= dt; it.life <= 0f }
        toasts.removeAll { it.life -= dt; it.life <= 0f }
        for (d in decals) {
            d.age += dt
            if (d.vx == 0f && d.vy == 0f) continue
            // A thrown body slides until friction (or a wall) stops it.
            val nx = d.x + d.vx * dt
            val ny = d.y + d.vy * dt
            if (map.blocks(floor(nx).toInt(), floor(d.y).toInt(), Block.MOVE)) d.vx = -d.vx * 0.2f else d.x = nx
            if (map.blocks(floor(d.x).toInt(), floor(ny).toInt(), Block.MOVE)) d.vy = -d.vy * 0.2f else d.y = ny
            d.rot += (d.vx + d.vy) * dt * 0.3f
            val f = 1f - min(1f, 4f * dt)
            d.vx *= f; d.vy *= f
            if (abs(d.vx) + abs(d.vy) < 0.05f) { d.vx = 0f; d.vy = 0f }
        }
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
                PKind.CASING, PKind.BLOOD, PKind.GLASS, PKind.SPLINTER -> 6f
                PKind.SMOKE, PKind.EMBER -> 0.8f
                else -> 3f
            }
            val f = 1f - min(1f, drag * dt)
            p.vx *= f
            p.vy *= f
            p.spin *= f
            if (p.kind == PKind.SMOKE) p.size += dt * 0.4f
        }
        if (particles.size > 500) particles.subList(0, particles.size - 500).clear()
        if (decals.size > 450) decals.subList(0, decals.size - 450).clear()
    }

    companion object {
        /** A mission put back at a saved checkpoint. */
        /**
         * The mission back at checkpoint [s]. Soldiers in [fallen] (killed since, in this mission or
         * another) don't come back with it.
         */
        fun fromSave(s: Save, fallen: Set<Int> = emptySet()): World {
            val squad = if (s.squad.isEmpty()) null else s.squad.mapNotNull { Roster.byId(it) }
            val w = World(Campaign.level(s.level), Loadout.decode(s.loadout), s.seed, squad)
            w.restore(s)
            w.actors.removeAll { it.rosterId >= 0 && it.rosterId in fallen }
            return w
        }

        const val VIEW_RANGE = 24f
        /** Each side of straight ahead that the opened-out view reaches further. */
        val SCOPE_HALF = rad(35f)
        /** Straight ahead, each side. */
        val SHARP_HALF = rad(60f)
        val FADE_HALF = rad(100f)
        /** How well something in line of sight is seen when it's off to the side. */
        const val PERIPHERAL_SEEN = 0.38f
        const val LIGHT_R = 6f
        const val LIGHT_RAYS = 96
        const val FIRE_THRESHOLD = 0.72f
        /** Holding still on the aim closes the spread by up to this much. */
        const val STEADY_TIGHTEN = 0.6f
        /** Seconds of holding still to be fully steady. */
        const val STEADY_TIME = 0.5f
        /** Small, slow thumb moves turn you this much of what they would (fine aim). */
        const val FINE_GAIN = 0.45f
        /** Fine aim can lag behind the thumb by at most this. */
        val FINE_SPAN = rad(20f)
        /** Turning slows this much more while the aim is on a hostile (sticky aim). */
        const val STICKY_GAIN = 0.45f
        /** A stick move faster than this per second is a deliberate swing: full speed. */
        val SWING_RATE = rad(240f)
        const val HIT_MARK_LIFE = 0.35f
        /** A touch on the aim stick shorter than this, barely moved, is a tap (snap-fire). */
        const val TAP_TIME = 0.2f
        /** For this long after pushing out past the fire ring, small thumb drift doesn't move the aim. */
        const val PUSH_LOCK_TIME = 0.3f
        /** Thumb drift past the fire line smaller than this is ignored. */
        val AIM_LOCK = rad(10f)
        /** How close to the aim a careful shot waits to be. */
        val AIM_PRECISE = rad(1.5f)
        const val GRENADE_DRAG = 2.4f
        const val FRAG_RADIUS = 5f
        /** How far away a guard can see a mate killed. */
        const val WITNESS_RANGE = 14f
        /** Seconds to the first change of shift (and roughly between them after that). */
        const val SHIFT_FIRST = 50f
        /** How far ahead a squadmate goes when you ask them to have a look. */
        const val SCOUT_RANGE = 30f
        const val SHIFT_EVERY = 70f
        /** How far a guard notices a body lying on the floor. */
        const val BODY_RANGE = 9f
        /** At most this many guards go to check one loud noise. */
        const val MAX_RESPONDERS = 3
        /** How close behind a guard you need to be to take him down, and what counts as behind. */
        const val TAKEDOWN_REACH = 1.4f
        val TAKEDOWN_BEHIND = rad(100f)
        /** How close to your aim a hostile must be to mark him. */
        /** Marking: anyone within this much either side of where you face, and this close. */
        val MARK_CONE = rad(40f)
        const val MARK_RANGE = 40f
        /** How long after you last saw him you still know where he is (to mark him behind cover). */
        const val MARK_MEMORY = 20f
        /** How far one of the squad can see a hostile for you to mark him. */
        const val MARK_SQUAD_SIGHT = 30f
        const val MARK_MIN = 3f
        /** How much quicker the medic patches someone up. */
        const val MEDIC_SPEED = 1.7f
        /** Metres across the normal view. */
        const val VIEW_WIDTH = 26f
        /** Walking speed (of normal) with the view opened out. */
        const val ZOOMED_SPEED = 0.5f
        /** How far off a hostile still gets a marker at the edge of the screen. */
        const val THREAT_RANGE = 40f
        /** The heavy's armour, and how much slower he moves. */
        const val HEAVY_ARMOR = 150f
        /** Seconds a range target stays down before it stands up again. */
        const val TARGET_RESET = 2.5f
        const val HEAVY_SPEED = 0.8f
        /** Damage of the enemy sniper's rifle, per hit (head hits double). */
        const val SNIPER_DAMAGE = 70f
        /** Damage past zero that kills outright instead of knocking down. */
        const val OVERKILL = 60f
        /** Seconds a downed soldier lasts. */
        const val BLEED_OUT = 30f
        /** A hostile going down wounded instead of dying (plus a bit for tougher men), how long he lasts, how long to patch him. */
        const val WOUNDED_CHANCE = 0.25f
        const val ENEMY_BLEED_OUT = 35f
        const val ENEMY_PATCH_TIME = 5f
        /** How close you finish off a hostile lying on the ground; how far a group's losses tell on the rest. */
        const val FINISH_RANGE = 6f
        /** How often a hostile who's down calls out (per second); how often a surrender's a fake (of those who might); how far a prisoner's knowledge goes. */
        const val DOWN_CALL_RATE = 0.15f
        const val FEINT_CHANCE = 0.25f
        /** What a guard says that a squadmate who speaks his language puts into English for you. */
        val TRANSLATED = setOf("noise", "intruders", "flanking", "surrender", "surrender_plea", "surrender_talk", "surrender_rearm", "down_help")
        /** How far a squadmate hears a guard well enough to tell what he said (m). */
        const val HEAR_RANGE = 20f
        /** Seconds after a guard's line before it's put into English; and before the same thing is again. */
        const val RELAY_DELAY = 2f
        const val RELAY_GAP = 10f
        /** How near a prisoner a squadmate must be to question him for you (m). */
        const val ASK_RANGE = 15f
        const val TALK_RANGE = 40f
        const val MORALE_RANGE = 16f
        /** Squad jobs: how far GO THERE sends them, how near a building's way in for a flank, how near a door to breach, flashbangs. */
        const val GO_RANGE = 25f
        /** Further from you than this, a team's leader passes your order on to them out loud. */
        const val LEADER_RELAY = 15f
        /** BOUND: how far it goes at most, each leg, and how long a leg may take. */
        const val BOUND_RANGE = 30f
        const val BOUND_LEG = 8f
        const val BOUND_LEG_TIME = 10f
        /** SUPPRESS: how far, how long, and how close to where the rounds land a hostile keeps his head down. */
        const val SUPPRESS_RANGE = 40f
        /** OTHER WAY: how near either end the routes may share (less on a short trip), and how much of the rest at most. */
        const val OTHER_END = 5f
        const val OTHER_SHARED = 0.35f
        const val SUPPRESS_TIME = 8f
        const val SUPPRESS_RADIUS = 4f
        /** ON MY MARK: how many marked men can be lined up for one GO. */
        const val SYNC_MAX = 3
        /** HOLD DOOR / HIDE BODY: how close to you the door or the body has to be. */
        const val DOOR_NEAR = 8f
        const val BODY_NEAR = 15f
        /** How long it must be quiet before a team's leader moves them on again. */
        const val TEAM_QUIET = 8f
        /** How close to a team a hostile has to be for another team to warn them. */
        const val WARN_RANGE = 14f
        /** Reach to take a body's gun, to pick up its rounds by walking over it; magazines in a body's spares. */
        const val LOOT_REACH = 1.6f
        const val SCAVENGE_REACH = 1.1f
        const val LOOT_MAGS = 2
        const val SCAVENGE_MAGS = 1
        const val FLANK_NEAR = 12f
        const val BREACH_NEAR = 3.5f
        const val SQUAD_FLASHES = 2
        const val BREACHER_FLASHES = 2
        /** Seconds to patch someone up, and the health they get back. */
        const val REVIVE_TIME = 2.5f
        const val REVIVE_HP = 35f
        /** How close to grab a downed mate (or tie up a guard), and how fast you can drag one. */
        const val GRAB_RANGE = 1f
        const val DRAG_SPEED = 1.7f
        const val DRAG_ROPE = 0.75f
        /** How close a round has to pass to make someone keep their head down. */
        const val NEAR_MISS = 1.1f
        /** The hostiles who fight, and so get their own abilities (see [Traits]). */
        val FIGHTERS = setOf(Role.RIFLEMAN, Role.SHOTGUNNER, Role.HEAVY, Role.SNIPER, Role.HANDLER)
        /** Speed with a leg wound. */
        const val LIMP = 0.65f
        /** How close someone must have a guard at gunpoint to make him give up. */
        const val SURRENDER_RANGE = 6f
        const val RESTRAIN_TIME = 1.5f
        /** How far away a guard will come from to put the lights back on. */
        const val FIXER_RANGE = 30f
        /** How far behind a door a kick knocks someone over. */
        const val KICK_REACH = 1.3f
        /** How far into the room a breaching charge's blast reaches. */
        const val BREACH_REACH = 4.5f
        /** Seconds between sending guards round the side of the same target. */
        const val FLANK_GAP = 8f
        /** How far (in tiles walked) a guard will go to get round the side. */
        const val FLANK_MAX_STEPS = 40
        /** Seconds a guard needs on the radio to call the alarm in. */
        const val RADIO_CALL = 5f
        /** The alarm siren rings again this often (the length of one ring), this loud wherever you are. */
        const val ALARM_PERIOD = 1.6f
        const val ALARM_VOLUME = 0.22f
        const val RADIO_CUT_TIME = 2f
        /** How far footsteps carry in the rain, of normal. */
        const val RAIN_MUFFLE = 0.55f
        /** Footprints: how long they last, how many are kept, how far a guard spots them, and the step along a trail. */
        const val PRINT_LIFE = 60f
        /** How long the HVT's trail lasts (in a whiteout, half that). */
        const val TRAIL_LIFE = 150f
        const val MAX_PRINTS = 400
        const val TRACK_SIGHT = 9f
        const val TRACK_STEP = 6f
        /** The blizzard: one every this many seconds, lasting this long, ramping in and out over this. */
        const val BLIZZARD_PERIOD = 75f
        const val BLIZZARD_LENGTH = 25f
        const val BLIZZARD_RAMP = 4f
        /** How far anyone sees in a whiteout. */
        const val BLIZZARD_SIGHT = 8f
    }
}
