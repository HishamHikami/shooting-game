package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Actor
import com.breachline.game.core.Difficulty
import com.breachline.game.core.GrenadeKind
import com.breachline.game.core.HitZone
import com.breachline.game.core.Input
import com.breachline.game.core.Loadout
import com.breachline.game.core.Phase
import com.breachline.game.core.EnemyBrain
import com.breachline.game.core.Role
import com.breachline.game.core.Stealth
import com.breachline.game.core.SoundId
import com.breachline.game.core.Team
import com.breachline.game.core.World
import com.breachline.game.core.angleDiff
import com.breachline.game.core.dist
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

enum class Screen { TITLE, PLAYING, END }

/** Touch input collected on the UI thread and handed to the game thread once per frame. */
class SharedInput {
    private val pending = Input()

    @Synchronized fun edit(block: Input.() -> Unit) = pending.block()

    @Synchronized fun takeInto(dst: Input) {
        dst.copyFrom(pending)
        pending.clearEdges()
    }
}

class HudMarker(val x: Float, val y: Float, val enemy: Boolean, val label: String, val distance: Float)
class HudIndicator(val angle: Float, val kind: Int, val alpha: Float) {
    companion object {
        const val ENEMY = 0; const val SQUAD = 1; const val GRENADE = 2
        /** A hostile becoming suspicious of you ([alpha] = how close they are to spotting you). */
        const val DETECT = 3
        /** A hostile who can see you right now. */
        const val SPOTTED = 4
    }
}
class HudSquad(val name: String, val hp: Int, val alive: Boolean)
class HudDamage(val x: Float, val y: Float, val amount: Int, val zone: HitZone, val lethal: Boolean, val alpha: Float)

/** Everything the 2D overlay needs for one frame, copied so the UI thread never touches the live world. */
data class HudSnapshot(
    val screen: Screen,
    val screenTime: Float,
    val won: Boolean,
    val time: Float,
    val intelTaken: Boolean,
    val hostilesLeft: Int,
    val hp: Float,
    val timeSinceHit: Float,
    val damageAngle: Float,
    val damageTimer: Float,
    val hitMarker: Float,
    val headshotMarker: Float,
    val headshots: Int,
    val whiteout: Float,
    val alive: Boolean,
    val deathTime: Float,
    val weaponName: String,
    val mag: Int,
    val reserve: Int,
    val mode: String,
    val canSwitchMode: Boolean,
    val reloading: Boolean,
    val reloadProgress: Float,
    val frags: Int,
    val flashes: Int,
    val crouch: Boolean,
    val prone: Boolean = false,
    val ads: Boolean,
    val crosshairGap: Float,
    val objectiveAngle: Float,
    val objectiveDist: Float,
    val squad: List<HudSquad>,
    val toasts: List<Pair<String, Float>>,
    val markers: List<HudMarker>,
    val indicators: List<HudIndicator>,
    val kills: Int,
    val squadKills: Int,
    val accuracy: Int,
    val alerts: Int,
    val squadAlive: Int,
    val squadTotal: Int,
    val score: Int = 0,
    val scorePopups: List<Pair<String, Float>> = emptyList(),
    val damage: List<HudDamage> = emptyList(),
    val zoneHits: IntArray = IntArray(4),
    val damageDealt: Int = 0,
    /** Weapon on the floor under you: its name, rounds left and ammo type; null if none. */
    val pickupName: String? = null,
    val pickupAmmo: Int = 0,
    val pickupAmmoType: String = "",
    val pickupFull: Boolean = false,
    val pickupCanSwap: Boolean = false,
    /** Running counts, so the overlay can buzz on each shot and hit. */
    val shotsFired: Int = 0,
    val hitsTaken: Int = 0,
    /** HIDDEN / SUSPICIOUS / SPOTTED / ALARM. */
    val stealth: Stealth = Stealth.HIDDEN,
    /** A silent takedown is possible right now. */
    val canTakedown: Boolean = false,
    val takedowns: Int = 0,
    val unawareKills: Int = 0,
    val alarmRaised: Boolean = false,
    val solo: Boolean = false,
    /** A wall or low cover is close enough to take cover against. */
    val coverAvailable: Boolean = false,
    val inCover: Boolean = false,
    val coverLow: Boolean = false,
    /** At the end of the wall you're against: -1 = on your left, +1 = on your right, 0 = none. */
    val coverEdgeSide: Int = 0,
    val mounted: Boolean = false,
    /** What's in each tactical slot (counts are [frags] and [flashes]). */
    val tac1: String = "FRAG",
    val tac2: String = "FLASH",
    /** Looking through a high-power scope. */
    val scoped: Boolean = false,
    /** A knife in your hands: no ammo, no reload. */
    val melee: Boolean = false,
    /** The camera is over your shoulder (in cover, not peeking). */
    val thirdPerson: Boolean = false,
    /** The campaign mission: number and operation name. */
    val levelNumber: Int = 1,
    val operation: String = "",
    /** What to do now, and the optional objective line (empty if there's none). */
    val objective: String = "",
    val optional: String = "",
    /** A download or sabotage under way: its label and 0..1, or -1 when nothing is. */
    val progressLabel: String = "",
    val progress: Float = -1f,
    /** The map has a radio to cut, and whether it was cut. */
    val hasRadio: Boolean = false,
    val radioCut: Boolean = false,
    /** The mission after this one, if there is one (for the end screen). */
    val nextOperation: String? = null,
    /** On screen: your soldier, and where the crosshair goes (ahead of you); -1 = the screen centre. */
    val anchorX: Float = -1f,
    val anchorY: Float = -1f,
    val crossX: Float = -1f,
    val crossY: Float = -1f,
)

/** Owns the world and renderer on the GL thread. */
class Session(
    /** Null in tests. */
    private val audio: Audio?,
    private val shared: SharedInput,
    private val settings: Settings,
) {
    @Volatile var snapshot: HudSnapshot? = null
        private set

    private var world = World(level = Campaign.level(settings.level))
    /** The mission being played (for tests). */
    val currentWorld get() = world
    private var screen = Screen.TITLE
    private var screenTime = 0f
    private val input = Input()
    private val view = TopDown()
    private var width = 1
    private var height = 1
    private var titleTime = 0f

    /** Frozen while the settings screen is open mid-mission. */
    @Volatile var paused = false
    @Volatile private var pendingStart = false
    @Volatile private var pendingTitle = false

    fun requestStart() { pendingStart = true }
    fun requestTitle() { pendingTitle = true }

    fun onSizeChanged(w: Int, h: Int) {
        width = maxOf(1, w)
        height = maxOf(1, h)
    }

    /** Draws the frame: the title's map, or the mission from above. */
    fun draw(c: android.graphics.Canvas) {
        val r = android.graphics.RectF(0f, 0f, width.toFloat(), height.toFloat())
        if (screen == Screen.TITLE) view.drawTitle(c, world, r, titleTime) else view.draw(c, world, r)
    }

    fun frame(dt: Float) {
        // The aim stick points across the screen, so the map stays north up while it's on.
        val rotates = settings.mapRotates && !settings.aimStick
        view.mapRotates = rotates
        view.viewHeight = settings.zoom
        view.blur = settings.graphics != Settings.GFX_LOW
        if (pendingStart) {
            pendingStart = false
            world = World(difficulty = Difficulty.values()[settings.difficulty.coerceIn(0, 2)], squad = !settings.solo,
                loadout = Loadout.decode(settings.loadout), level = Campaign.level(settings.level))
            world.topDown = true
            screen = Screen.PLAYING
            screenTime = 0f
            paused = false
            shared.takeInto(input) // drop anything pressed on the title screen
        }
        if (pendingTitle) {
            pendingTitle = false
            screen = Screen.TITLE
            screenTime = 0f
            paused = false
        }
        screenTime += dt
        when (screen) {
            Screen.TITLE -> {
                titleTime += dt
                // The chosen mission's map behind the title.
                if (world.level.number != settings.level) world = World(level = Campaign.level(settings.level))
            }
            Screen.PLAYING, Screen.END -> {
                shared.takeInto(input)
                if (screen == Screen.END) input.clearEdges()
                if (paused) {
                    snapshot = buildSnapshot()
                    return
                }
                if (!rotates) screenRelativeMove(input)
                if (settings.aimStick) stickAim(input, dt)
                val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
                val sub = dt / n
                for (i in 0 until n) {
                    world.update(sub, input)
                    if (i == 0) input.clearEdges()
                }
                audio?.play(world.sounds, world.player, world.map)
                audio?.playVoices(world.voices, world.player, world.playerTeam, world.map)
                world.sounds.clear()
                world.voices.clear()
                if (screen == Screen.PLAYING && world.phase != Phase.PLAYING && world.phaseTime > 1.6f) {
                    screen = Screen.END
                    screenTime = 0f
                    if (world.phase == Phase.WON) { settings.completed.add(world.level.number); settings.save() }
                }
                view.update(world, width, height, dt)
            }
        }
        snapshot = buildSnapshot()
    }

    /**
     * With the map north-up, the stick moves you across the screen (up = north), whichever way you
     * face; the world wants it relative to your facing, so turn it round.
     */
    private fun screenRelativeMove(input: Input) {
        val f = world.player.facing
        val wx = input.moveX
        val wy = input.moveY
        val fwd = cos(f) * wx + sin(f) * wy
        val side = -sin(f) * wx + cos(f) * wy
        input.moveY = -fwd
        input.moveX = side
    }

    /** Twin-stick aiming: turn to face where the aim stick points on screen. */
    private fun stickAim(input: Input, dt: Float) {
        if (hypot(input.aimX, input.aimY) < 0.2f) return
        val target = atan2(input.aimY, input.aimX) + view.screenUp + PI.toFloat() / 2f
        input.lookDelta = angleDiff(world.player.facing, target) * min(1f, dt * 20f)
    }

    private fun buildSnapshot(): HudSnapshot {
        val w = world
        val p = w.player
        val ws = p.weapon
        val markers = emptyList<HudMarker>()
        // Directions on the HUD are relative to up the screen (your facing when the map turns with you).
        val up = if (screen == Screen.TITLE) p.facing else view.screenUp
        val ind = ArrayList<HudIndicator>()
        for (r in w.ripples) {
            if (!r.strong) continue
            ind.add(HudIndicator(angleDiff(up, atan2(r.y - p.y, r.x - p.x)),
                if (r.team == w.playerTeam) HudIndicator.SQUAD else HudIndicator.ENEMY, r.life / r.maxLife))
        }
        // Hostiles noticing you: a marker that fills as they get closer to spotting you.
        for (a in w.actors) {
            if (!a.alive || a.team == w.playerTeam) continue
            val b = a.brain as? EnemyBrain ?: continue
            if (dist(a.x, a.y, p.x, p.y) > 25f) continue
            val ang = angleDiff(up, atan2(a.y - p.y, a.x - p.x))
            when {
                b.seesTarget && b.hunting === p -> ind.add(HudIndicator(ang, HudIndicator.SPOTTED, 1f))
                b.hunting == null && b.awareness > 0.05f -> ind.add(HudIndicator(ang, HudIndicator.DETECT, b.awareness))
            }
        }
        for (g in w.grenades) {
            if (g.kind != GrenadeKind.FRAG || dist(g.x, g.y, p.x, p.y) > 9f) continue
            ind.add(HudIndicator(angleDiff(up, atan2(g.y - p.y, g.x - p.x)), HudIndicator.GRENADE, 1f))
        }
        val gx: Float
        val gy: Float
        if (!w.intelTaken) { gx = w.map.intelX; gy = w.map.intelY } else { gx = w.map.extractX; gy = w.map.extractY }
        val lv = w.level
        val optional = when {
            !w.map.hasRadio -> ""
            w.radioCut -> "RADIO CUT ✓"
            else -> "OPTIONAL: CUT THE RADIO · COMMS SHED · ${dist(p.x, p.y, w.map.radioX, w.map.radioY).toInt()}m"
        }
        val (progressLabel, progress) = when {
            !w.intelTaken && w.intelProgress > 0f && lv.intelTime > 0f && dist(p.x, p.y, w.map.intelX, w.map.intelY) < 1.4f ->
                "DOWNLOADING" to w.intelProgress
            w.map.hasRadio && !w.radioCut && w.radioProgress > 0f && dist(p.x, p.y, w.map.radioX, w.map.radioY) < 1.4f ->
                "CUTTING THE RADIO" to w.radioProgress
            else -> "" to -1f
        }
        val next = Campaign.levels.firstOrNull { it.number == lv.number + 1 }
        // Crosshair gap in pixels from the current spread.
        val spread = ws.spec.spread + p.bloom + 0.044f * min(1f, p.speed / 4f)
        val k = (if (p.crouching) 0.7f else if (p.prone) 0.5f else 1f) * (if (p.ads) 0.45f else 1f)
        // The crosshair sits a few metres ahead of you; its gap shows the spread there.
        val aimDist = 3.2f
        val gap = tan(spread * k) * aimDist * view.ppm
        val squad = w.actors.filter { it.role == Role.TEAMMATE }
        val pt = FloatArray(2)
        val dmg = w.damageNumbers.map { n ->
            val k = 1f - n.life / n.maxLife
            view.project(n.x, n.y, pt)
            HudDamage(pt[0], pt[1] - (0.3f + k * 0.6f) * view.ppm, n.amount, n.zone, n.lethal, min(1f, n.life / 0.3f))
        }
        view.project(p.x, p.y, pt)
        val ax = pt[0]
        val ay = pt[1]
        view.project(p.x + cos(p.facing) * aimDist, p.y + sin(p.facing) * aimDist, pt)
        return HudSnapshot(
            screen = screen, screenTime = screenTime, won = w.phase == Phase.WON, time = w.time,
            intelTaken = w.intelTaken, hostilesLeft = w.hostilesLeft,
            hp = p.hp, timeSinceHit = p.timeSinceHit,
            damageAngle = angleDiff(up, w.damageDir), damageTimer = w.damageDirTimer,
            hitMarker = w.hitMarker, headshotMarker = w.headshotMarker, headshots = w.stats.headshots, whiteout = w.whiteout, alive = p.alive, deathTime = w.time - p.deathTime,
            weaponName = ws.spec.name, mag = ws.mag, reserve = ws.reserve, mode = ws.mode.label,
            canSwitchMode = ws.spec.modes.size > 1, reloading = p.reloading,
            reloadProgress = if (p.reloading) 1f - p.reloadTimer / p.reloadTotal else 0f,
            frags = w.tacticalLeft[0], flashes = w.tacticalLeft[1], crouch = p.crouching, prone = p.prone, ads = p.ads,
            crosshairGap = gap,
            objectiveAngle = angleDiff(up, atan2(gy - p.y, gx - p.x)), objectiveDist = dist(p.x, p.y, gx, gy),
            squad = squad.map { HudSquad(it.callsign, it.hp.toInt(), it.alive) },
            toasts = w.toasts.map { it.text to it.life },
            markers = markers, indicators = ind,
            kills = w.stats.kills, squadKills = w.stats.squadKills,
            accuracy = if (w.stats.shots > 0) w.stats.hits * 100 / w.stats.shots else 0,
            alerts = w.stats.alerts, squadAlive = squad.count { it.alive }, squadTotal = squad.size,
            score = w.stats.score, scorePopups = w.scorePopups.map { it.text to it.life }, damage = dmg,
            zoneHits = w.stats.zoneHits.copyOf(), damageDealt = w.stats.damageDealt,
            pickupName = w.nearPickup?.spec?.name, pickupAmmo = w.nearPickup?.ammo ?: 0,
            pickupAmmoType = w.nearPickup?.spec?.ammo?.label ?: "", pickupFull = w.nearPickupFull,
            pickupCanSwap = w.nearPickup?.let { pk -> p.weapons.none { it.spec.same(pk.spec) } } ?: false,
            shotsFired = w.stats.shots, hitsTaken = w.stats.hitsTaken,
            stealth = w.stealth(), canTakedown = w.takedownTarget != null && p.alive,
            takedowns = w.stats.takedowns, unawareKills = w.stats.unawareKills,
            alarmRaised = w.stats.alarmRaised, solo = !w.squad,
            coverAvailable = w.coverAvailable && p.alive, inCover = p.inCover && p.alive, coverLow = p.coverLow,
            coverEdgeSide = if (p.coverEdge == 0) 0 else {
                // Which side of the screen the corner is on.
                val ex = -p.coverNy * p.coverEdge
                val ey = p.coverNx * p.coverEdge
                if (ex * -sin(up) + ey * cos(up) >= 0f) 1 else -1
            },
            mounted = p.mounted && p.alive, thirdPerson = p.inCover && !p.peeking && p.alive,
            tac1 = w.tacticals[0].label, tac2 = w.tacticals[1].label,
            scoped = false, melee = ws.spec.melee,
            levelNumber = lv.number, operation = lv.operation,
            objective = if (!w.intelTaken) lv.intelGoal else lv.extractGoal, optional = optional,
            progressLabel = progressLabel, progress = progress, hasRadio = w.map.hasRadio, radioCut = w.radioCut,
            nextOperation = next?.let { "LEVEL ${it.number} · ${it.operation}" },
            anchorX = ax, anchorY = ay, crossX = pt[0], crossY = pt[1],
        )
    }
}
