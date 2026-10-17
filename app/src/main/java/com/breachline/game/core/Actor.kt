package com.breachline.game.core

enum class Team { SQUAD, HOSTILE }

enum class Role { PLAYER, TEAMMATE, RIFLEMAN, SHOTGUNNER }

class Actor(val id: Int, val role: Role, var x: Float, var y: Float, val callsign: String) {
    val team = if (role == Role.PLAYER || role == Role.TEAMMATE) Team.SQUAD else Team.HOSTILE
    val radius = 0.3f
    val maxHp = 100f
    var hp = maxHp
    var alive = true
    var facing = -PI_F / 2f

    val weapons = ArrayList<WeaponState>()
    var weaponIndex = 0
    val weapon: WeaponState get() = weapons[weaponIndex]

    var cooldown = 0f
    var reloadTimer = 0f
    val reloading get() = reloadTimer > 0f
    var bloom = 0f
    var timeSinceHit = 99f
    var hitFlash = 0f
    var muzzleFlash = 0f

    var crouching = false
    var sprinting = false
    var stunTimer = 0f
    /** Revealed to the player by a flashbang even when out of sight. */
    var revealTimer = 0f

    // Movement bookkeeping (animation and footsteps).
    var speed = 0f
    var walkPhase = 0f
    var stepDist = 0f
    var lastX = x
    var lastY = y

    /** 0..1, how visible this actor is to the player right now (used for drawing). */
    var seen = 0f

    var brain: Brain? = null
    var deathTime = 0f
}
