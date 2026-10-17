package com.breachline.game.core

enum class NoiseKind { STEP, SHOT, DOOR, KICK, SHOUT, FLASH }

enum class SoundId {
    SHOT_PISTOL, SHOT_SMG, SHOT_SHOTGUN, SHOT_RIFLE, RELOAD, EMPTY, STEP,
    DOOR_OPEN, DOOR_KICK, HIT, HITMARK, HURT, FLASH_BANG, PICKUP, SWITCH, THROW, DEATH,
}

class SoundEvent(val id: SoundId, val x: Float, val y: Float, val volume: Float)

class Tracer(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val team: Team) {
    var life = 0.07f
    val maxLife = 0.07f
}

enum class PKind { BLOOD, SPARK, DUST, CASING, SMOKE, FLASH }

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

enum class DecalKind { BLOOD, CORPSE, CASING, SCORCH }

class Decal(val x: Float, val y: Float, val rot: Float, val kind: DecalKind, val size: Float, val role: Role? = null) {
    var age = 0f
}

class Flashbang(var x: Float, var y: Float, var vx: Float, var vy: Float, val owner: Actor) {
    var fuse = 1.3f
    var spin = 0f
}

class Toast(val text: String, var life: Float = 2.8f)
