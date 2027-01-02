package com.breachline.game.core

import kotlin.random.Random

/** Blue and red. The player's side is blue for now; later a player could pick either. */
enum class Team { BLUE, RED }

/**
 * HEAVY: armoured, slow, a machine gun. SNIPER: holds an overwatch spot, a laser on his rifle.
 * HANDLER: a rifleman with a DOG. HVT: the man you're sent to bring back alive (a hostile, unarmed,
 * with BODYGUARD riflemen). HOSTAGE: on your side, held captive until you free him.
 */
enum class Role { PLAYER, TEAMMATE, RIFLEMAN, SHOTGUNNER, HEAVY, SNIPER, HANDLER, DOG, HVT, HOSTAGE, SCIENTIST }

/** How a soldier looks: a random mix of gear. The team shows as an armband and a ring, not the uniform. */
class Look(
    val uniform: Int,
    val vest: Int,
    val helmet: Int,
    val skin: Int,
    /** 0 helmet, 1 cap, 2 beanie, 3 bare head. */
    val headgear: Int,
    val backpack: Boolean,
    /** Hair colour, and its style: 0 short, 1 buzz, 2 ponytail, 3 bun, 4 curly. */
    val hair: Int = 0xFF2A211B.toInt(),
    val hairStyle: Int = 0,
    /** 0 clean-shaven, 1 stubble, 2 beard, 3 moustache. */
    val beard: Int = 0,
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

        /** You, the commander: the same every mission (a balaclava on the squad screens). */
        val COMMANDER = Look(0xFF4F5B47.toInt(), 0xFF3F4A35.toInt(), 0xFF3C4429.toInt(), 0xFFC99A76.toInt(), 0, true,
            0xFF2A211B.toInt(), 1, 0)
        /** An officer on the run in the snow (the Kerem Pass commander): a dark winter coat and a fur hat. */
        val OFFICER = Look(0xFF3B4148.toInt(), 0xFF2A2E33.toInt(), 0xFF5A4A3A.toInt(), 0xFFC99A76.toInt(), 2, true,
            0xFF2A211B.toInt(), 0, 3)
        /** The broker: a dark suit, no gear. */
        val SUIT = Look(0xFF2A2D35.toInt(), 0xFF2A2D35.toInt(), 0xFF1E2026.toInt(), 0xFFC99A76.toInt(), 3, false)
        /** The hostage: a pale shirt, no gear. */
        /** A scientist: a white lab coat over a pale shirt, no gear. */
        val LAB_COAT = Look(0xFFE8ECEF.toInt(), 0xFFD5DADF.toInt(), 0xFF3A3530.toInt(), 0xFFE0B18E.toInt(), 3, false)
        val CIVILIAN = Look(0xFF9AA3AE.toInt(), 0xFF8B939C.toInt(), 0xFF3A3530.toInt(), 0xFFE0B18E.toInt(), 3, false)

        /** A townsperson: winter coats in plain colours, no gear, a hat or bare-headed. */
        fun townsperson(rnd: Random): Look {
            val coats = intArrayOf(0xFF7A4A3A.toInt(), 0xFF4A5A7A.toInt(), 0xFF8A7A5A.toInt(), 0xFF5A6A5A.toInt(), 0xFF6A4A6A.toInt(), 0xFF9A9A94.toInt())
            val hair = intArrayOf(0xFF2A211B.toInt(), 0xFF4A3424.toInt(), 0xFF8A8A88.toInt(), 0xFFB08A5A.toInt())
            val coat = coats[rnd.nextInt(coats.size)]
            return Look(coat, coat, hair[rnd.nextInt(hair.size)], SKINS[rnd.nextInt(SKINS.size)], if (rnd.nextBoolean()) 2 else 3, false,
                hair[rnd.nextInt(hair.size)], rnd.nextInt(0, 5), if (rnd.nextFloat() < 0.3f) 2 else 0)
        }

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
    /** On your side: which soldier of the roster this is (see [Roster]), or -1. */
    var rosterId = -1
    val radius = if (role == Role.DOG) 0.22f else 0.3f
    /** Full health: 100, a dog 45; a hostile's own toughness moves it (see [Traits]). */
    var maxHp = if (role == Role.DOG) 45f else 100f
    var hp = maxHp
    /** What kind of fighter this is (a hostile's are rolled; everyone else is [Traits.AVERAGE]). */
    var traits = Traits.AVERAGE
    /** On your side: what this squadmate is for. */
    var squadRole: SquadRole? = null
    /** Where the last round that hit them landed (for headshots). */
    var lastZone: HitZone? = null
    /** Body armour (the heavy): soaks most of a hit to the body until it's shot away. */
    var armor = 0f
    var maxArmor = 0f

    /** Shot in the leg: limps. Shot in the arm: shakier aim. For the rest of the mission. */
    var legWound = false
    var armWound = false
    /**
     * Knocked down instead of killed. Lying there bleeding out until someone patches them up, or until
     * they're hit again. Your side always (short of overkill); a hostile now and then, when it wasn't clean.
     */
    var downed = false
    /** A hostile who's down: who put him there (theirs, the kill, if he bleeds out). */
    var downedBy: Actor? = null
    /** Seconds left before a downed soldier bleeds out. */
    var bleedOut = 0f
    /** 0..1 of being patched up. */
    var reviveProgress = 0f
    /** Who's pulling this downed soldier along, and who this soldier is pulling. */
    var draggedBy: Actor? = null
    var dragging: Actor? = null
    /** A hostile who's given up: hands up, out of the fight. */
    var surrendered = false
    /** Off duty at the Base: no gun in the hands. */
    var offDuty = false
    /** Tied up after surrendering: out for good. */
    var restrained = false
    var restrainProgress = 0f
    /** When a squadmate last worked on tying him (the progress holds while one is at it). */
    var restrainAt = -99f

    /**
     * Your side: weapon light switched on. You see in the dark, and so does anyone looking your way:
     * in the dark a guard makes you out at full range instead of a few metres.
     */
    var lightOn = false

    /** Held prisoner (the hostage, until you cut him loose): nobody's target. */
    var captive = false

    /** Up and fighting: alive, not down, not given up, not held, not on the helicopter. */
    val active get() = alive && !downed && !surrendered && !boarded && !captive
    var alive = true
    var facing = -PI_F / 2f

    val weapons = ArrayList<WeaponState>()
    var weaponIndex = 0
    val weapon: WeaponState get() = weapons[weaponIndex]
    /** A body: its spare rounds already taken (or its gun's the one you left on it). */
    var scavenged = false

    var cooldown = 0f
    var reloadTimer = 0f
    /** Length of the current reload step, for the progress ring. */
    var reloadTotal = 1f
    val reloading get() = reloadTimer > 0f
    var bloom = 0f
    /** A uniform taken off a guard: what you look like to them (see [Facility]). */
    var disguise: Look? = null
    /** 0..1: how long you've held still on the aim (tightens the spread). */
    var steady = 0f
    var timeSinceHit = 99f
    var hitFlash = 0f
    var muzzleFlash = 0f
    var frags = 0

    var crouching = false
    var sprinting = false
    var stunTimer = 0f
    /** Revealed to the player by a flashbang even when out of sight. */
    var revealTimer = 0f
    /** From the Base (see [World.fromBase]): +1 steady (tighter aim, quicker to react), -1 shaken, 0 as usual. */
    var nerve = 0
    /** From the Base: the first shot of each fight is steadier ([edgeShot] is that shot, still to come). */
    var edge = false
    var edgeShot = false
    /** A hostile marked on the map from the start (intel from the Base). */
    var intelMark = false
    /** Whose recorded voice he speaks with (a guard: from the mission's [Tongues.Mix]); null: the default. */
    var voice: String? = null
    /** When you last had a good look at him (a hostile): you know where he went for a while after. */
    var lastSeenAt = -99f
    /** Which fire team a squadmate's in (see [FireTeam]). */
    var fireTeam = FireTeam.ALPHA
    /** Under suppressing fire until then: head down, shooting badly. */
    var pinnedUntil = -99f

    // Movement bookkeeping (animation and footsteps).
    var speed = 0f
    var walkPhase = 0f
    var stepDist = 0f
    var lastX = x
    var lastY = y

    /** 0..1, how clearly the player can see this actor right now (aim assist, callouts). */
    var seen = 0f

    /** Seconds left on fire (0 = not burning). Water puts it out. */
    var burning = 0f
    /** Who set them alight, for the kill credit. */
    var burnedBy: Actor? = null
    /** Thrown by a blast: a push that slides off with friction. */
    var kvx = 0f
    var kvy = 0f

    /** The bubble over their head (null = none) and when it appeared (world time). */
    /** Climbed into the extraction helicopter: out of the fight. */
    var boarded = false

    var emote: Emote? = null
    var emoteAt = -99f
    /** Words in the bubble, for an [Emote.ORDER] (kept short). */
    var emoteText = ""
    /** For hostiles: the player has spotted them at least once (for the player's own "!" bubble). */
    var spotted = false

    fun emote(e: Emote, time: Float) {
        // A fresh alert or question pops again; the same chatter doesn't keep re-popping.
        if (emote == e && time - emoteAt < 1.2f) return
        emote = e
        emoteAt = time
    }

    var brain: Brain? = null
    var deathTime = 0f
    var lastSpoke = -99f
}
