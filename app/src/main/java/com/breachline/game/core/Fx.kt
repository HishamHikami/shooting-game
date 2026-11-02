package com.breachline.game.core

enum class NoiseKind { STEP, SHOT, DOOR, KICK, SHOUT, FLASH }

enum class SoundId {
    SHOT_PISTOL, SHOT_SMG, SHOT_SHOTGUN, SHOT_RIFLE,
    /** Through a suppressor: a dull cough and the action cycling, not a crack (a pistol or SMG, and anything bigger). */
    SHOT_SUPPRESSED, SHOT_SUPPRESSED_HEAVY,
    RELOAD_PISTOL, RELOAD_SMG, RELOAD_RIFLE, SHELL_IN, PUMP, EMPTY,
    DOOR_OPEN, DOOR_KICK, HIT, HITMARK, HURT, FLASH_BANG, EXPLOSION, PIN, BOUNCE, WHIZ,
    PICKUP, SWITCH, THROW, DEATH,
    GLASS, CLANG, HISS, IGNITE, WOOD_BREAK, KNIFE, RADIO_CUT, SIZZLE,
    /** Electricity: a shock, a breaker thrown, and the lights dying. */
    ZAP, BREAKER, POWER_DOWN,
    /** The dog. */
    BARK, BITE,
    /** A round smacking into body armour. */
    ARMOR_HIT,
    /** Your shot took him in the head: a heavier, double tick. */
    HITMARK_KILL,
    /** Your shot put him down: a punch, a crunch and two ticks. */
    KILL_CONFIRM,
    /** The base alarm: a slow siren wail, one rise and fall, played over and over while it's up. */
    ALARM,
    /** A guard calling you in: squelch and garbled radio talk. */
    RADIO_CALL,
    /** A lift starting off: a clunk and a rising motor hum. */
    LIFT,
    /** A facility lockdown: a harsh two-tone horn. */
    KLAXON,
    /** A countdown's last seconds: a short, sharp electronic beep. */
    BEEP,
    // Menus and the armoury.
    HELI,
    /** The exfil boat's engine. */
    BOAT,
    UI_CLICK, UI_BACK, UI_CONFIRM, GUN_HANDLE, GUN_RACK, ATTACH_RAIL, ATTACH_SCREW, ATTACH_MAG, ATTACH_CLAMP, ATTACH_REMOVE, TAC_PICK,
}

/** A footprint in the snow (where, which way, and when it was left). */
class Print(val x: Float, val y: Float, val rot: Float, val time: Float, val left: Boolean)

class SoundEvent(val id: SoundId, val x: Float, val y: Float, val volume: Float)

class Tracer(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val team: Team) {
    var life = 0.07f
    val maxLife = 0.07f
}

enum class PKind { BLOOD, SPARK, DUST, CASING, SMOKE, FLASH, FIRE, GLASS, SPLINTER, EMBER, WATER }

class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val kind: PKind, var size: Float, var rot: Float = 0f, var spin: Float = 0f,
) {
    val maxLife = life
}

/** A sound you can't see: an expanding ring drawn over the fog. */
class Ripple(val x: Float, val y: Float, val maxR: Float, val team: Team?, val strong: Boolean) {
    var life = if (strong) 0.9f else 0.6f
    val maxLife = life
}

enum class DecalKind { BLOOD, CORPSE, CASING, SCORCH, SPLINTERS, GLASS }

/** Marks on the floor. Bodies can still slide (thrown by a blast) until friction stops them. */
class Decal(var x: Float, var y: Float, var rot: Float, val kind: DecalKind, val size: Float, val actor: Actor? = null) {
    var age = 0f
    /** A body some guard has already found. */
    var found = false
    var vx = 0f
    var vy = 0f
}

enum class GrenadeKind { FRAG, FLASH, SMOKE, DECOY, FIRE, BREACH }

/** A smoke grenade's cloud: nobody sees through it. */
class Smoke(val x: Float, val y: Float) {
    var life = 14f
    val maxLife = 14f
    /** Grows to full size over the first second and a half, thins out over the last two. */
    val radius get() = 2.7f * kotlin.math.min(1f, (maxLife - life) / 1.5f)
    val density get() = kotlin.math.min(1f, life / 2f)
}

/** A decoy on the floor, making gunfire noises to pull guards away. */
class Decoy(val x: Float, val y: Float, val owner: Actor) {
    var life = 9f
    var next = 0.3f
}

class Grenade(var x: Float, var y: Float, var vx: Float, var vy: Float, val owner: Actor, val kind: GrenadeKind) {
    var fuse = when (kind) { GrenadeKind.FRAG -> 2.2f; GrenadeKind.FIRE -> 1.1f; GrenadeKind.BREACH -> BREACH_FUSE; else -> 1.4f }
    /** For a breaching charge: the door or wall tile it's stuck to. */
    var targetX = -1
    var targetY = -1
    var spin = 0f
    var bounceCooldown = 0f
}

/** Seconds from setting a breaching charge to the blast: time to step aside. */
const val BREACH_FUSE = 2.5f

class Toast(val text: String, var life: Float = 2.8f)
