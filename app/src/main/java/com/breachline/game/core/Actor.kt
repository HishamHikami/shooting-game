package com.breachline.game.core

import kotlin.random.Random

/** Blue and red. The player's side is blue for now; later a player could pick either. */
enum class Team { BLUE, RED }

enum class Role { PLAYER, TEAMMATE, RIFLEMAN, SHOTGUNNER }

/** How a soldier looks: a random mix of gear. The team shows as an armband and a ring, not the uniform. */
class Look(
    val uniform: Int,
    val vest: Int,
    val helmet: Int,
    val skin: Int,
    /** 0 helmet, 1 cap, 2 beanie, 3 bare head. */
    val headgear: Int,
    val backpack: Boolean,
) {
    companion object {
        private val UNIFORMS = intArrayOf(
            0xFF6B7A4A.toInt(), 0xFF8C7B5A.toInt(), 0xFF5A5F66.toInt(), 0xFF3A3D42.toInt(),
            0xFF7D6E52.toInt(), 0xFF4F5B47.toInt(), 0xFF6E6A5E.toInt(), 0xFF52606E.toInt(),
        )
        private val VESTS = intArrayOf(
            0xFF4D5835.toInt(), 0xFF5E5240.toInt(), 0xFF2E3136.toInt(), 0xFF3F4A35.toInt(),
            0xFF6A5A3E.toInt(), 0xFF3C4148.toInt(),
        )
        private val HELMETS = intArrayOf(
            0xFF3C4429.toInt(), 0xFF4A4036.toInt(), 0xFF2A2C30.toInt(), 0xFF5B5446.toInt(),
            0xFF3D4650.toInt(), 0xFF6B5D45.toInt(),
        )
        private val SKINS = intArrayOf(
            0xFFE0B18E.toInt(), 0xFFC99A76.toInt(), 0xFFA87856.toInt(), 0xFF7A5238.toInt(), 0xFF5C3B27.toInt(),
        )

        fun random(rnd: Random) = Look(
            UNIFORMS[rnd.nextInt(UNIFORMS.size)],
            VESTS[rnd.nextInt(VESTS.size)],
            HELMETS[rnd.nextInt(HELMETS.size)],
            SKINS[rnd.nextInt(SKINS.size)],
            if (rnd.nextFloat() < 0.6f) 0 else rnd.nextInt(1, 4),
            rnd.nextFloat() < 0.45f,
        )
    }
}

class Actor(
    val id: Int,
    val role: Role,
    val team: Team,
    var x: Float,
    var y: Float,
    val callsign: String,
    val female: Boolean,
    val look: Look,
) {
    val radius = 0.3f
    val maxHp = 100f
    var hp = maxHp
    var alive = true
    var facing = -PI_F / 2f
    /** Looking up (+) or down (-), radians. */
    var pitch = 0f
    var lastHitZone = HitZone.TORSO
    var lastHitExplosive = false
    /** When the player last hurt this soldier (for assists). */
    var lastPlayerDamage = -99f

    val weapons = ArrayList<WeaponState>()
    var weaponIndex = 0
    val weapon: WeaponState get() = weapons[weaponIndex]

    var cooldown = 0f
    var reloadTimer = 0f
    /** Length of the current reload step, for the progress ring. */
    var reloadTotal = 1f
    val reloading get() = reloadTimer > 0f
    var bloom = 0f
    var timeSinceHit = 99f
    var hitFlash = 0f
    var muzzleFlash = 0f
    var frags = 0
    /** Flashbangs (hostiles carry one or two). */
    var flashes = 0

    var crouching = false
    /** Lying flat: lowest, slowest, quietest, steadiest. */
    var prone = false
    /** When the stance last changed to or from prone (you can't fire while getting down or up). */
    var proneChangeTime = -9f
    /** Aiming down sights (player only). */
    var ads = false

    // Cover (player only).
    /** Back against a wall, or ducked behind low cover. */
    var inCover = false
    /** Outward normal of the cover you're against (one of the four axis directions). */
    var coverNx = 0f
    var coverNy = 0f
    /** The cover is waist-high (desk, crate, hedge, window sill): duck behind it, rise to shoot over it. */
    var coverLow = false
    /** You're at the end of the wall: -1 / +1 along the wall (tangent = (-coverNy, coverNx)); 0 if not. */
    var coverEdge = 0
    /** Out of cover to shoot: aiming or firing from cover. */
    var peeking = false
    /** Weapon rested on a surface or a corner: much less recoil and sway. */
    var mounted = false
    /** Sideways offset of your head and shoulders while leaning round a corner. */
    var leanX = 0f
    var leanY = 0f
    var switchTime = -9f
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
    /** Which way they fell (0..3) and the direction of the shot that killed them. */
    var deathAnim = 0
    var deathDir = 0f
    /** Bots never run dry; the player counts every round. */
    var infiniteAmmo = false
    var lastSpoke = -99f
}
