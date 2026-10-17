package com.breachline.game.core

enum class NoiseKind { STEP, SHOT, DOOR, KICK, SHOUT, FLASH }

enum class SoundId {
    SHOT_PISTOL, SHOT_SMG, SHOT_SHOTGUN, SHOT_RIFLE, SHOT_SUPPRESSED, TAKEDOWN,
    RELOAD_PISTOL, RELOAD_SMG, RELOAD_RIFLE, SHELL_IN, PUMP, EMPTY,
    STEP_CONCRETE, STEP_WOOD, STEP_CARPET, STEP_MARBLE, STEP_GRASS, MODE_CLICK,
    DOOR_OPEN, DOOR_KICK, HIT, HITMARK, HURT, FLASH_BANG, EXPLOSION, PIN, BOUNCE, WHIZ,
    PICKUP, SWITCH, THROW, DEATH, HEADSHOT, AMMO, WEAPON_DROP,
}

class SoundEvent(val id: SoundId, val x: Float, val y: Float, val volume: Float)

class Tracer(
    val x1: Float, val y1: Float, val x2: Float, val y2: Float, val team: Team,
    val z1: Float = 1.3f, val z2: Float = 1.3f,
) {
    var life = 0.07f
    val maxLife = 0.07f
}

enum class PKind { BLOOD, SPARK, DUST, CASING, SMOKE, FLASH, FIRE }

class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val kind: PKind, var size: Float, var rot: Float = 0f, var spin: Float = 0f,
    /** Height above the floor, and how fast it changes. */
    var z: Float = 1.2f, var vz: Float = 0f,
) {
    val maxLife = life
}

/** A sound you can't see: an expanding ring drawn over the fog. */
class Ripple(val x: Float, val y: Float, val maxR: Float, val team: Team?, val strong: Boolean) {
    var life = if (strong) 0.9f else 0.6f
    val maxLife = life
}

enum class DecalKind { BLOOD, CORPSE, CASING, SCORCH }

class Decal(val x: Float, val y: Float, val rot: Float, val kind: DecalKind, val size: Float, val actor: Actor? = null) {
    var age = 0f
}

enum class GrenadeKind { FRAG, FLASH }

class Grenade(var x: Float, var y: Float, var vx: Float, var vy: Float, val owner: Actor, val kind: GrenadeKind) {
    var fuse = if (kind == GrenadeKind.FRAG) 2.2f else 1.4f
    var spin = 0f
    var bounceCooldown = 0f
}

class Toast(val text: String, var life: Float = 2.8f)

/** A weapon lying on the floor with the rounds left in it (magazine + spares). */
class Pickup(var x: Float, var y: Float, val rot: Float, val spec: WeaponSpec, var ammo: Int)
