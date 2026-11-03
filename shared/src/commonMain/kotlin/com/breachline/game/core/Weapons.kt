package com.breachline.game.core

import kotlin.math.max
import kotlin.math.roundToInt

enum class WeaponClass(val label: String) {
    PISTOL("Pistol"), SMG("SMG"), SHOTGUN("Shotgun"), RIFLE("Assault rifle"), LMG("LMG"), SNIPER("Sniper rifle"), MELEE("Melee"),
}

/** Ammo is shared between weapons that fire the same round. */
/**
 * [penetration]: how much a round can punch through before it stops (see World.penetrationCost): a
 * pistol round stops at a door, rifle rounds go through doors, crates and car bodies, the heavy rounds
 * through thin walls, and the .50 through nearly anything short of a real wall. Pellets stop at once.
 */
enum class AmmoType(val label: String, val penetration: Float) {
    NINE_MM("9mm", 0.3f), ACP(".45", 0.32f), PDW("5.7", 0.8f), RIFLE("5.56", 0.75f), HEAVY("7.62", 1.05f),
    MAGNUM(".338", 1.6f), FIFTY(".50", 3f), SHELLS("12 gauge", 0f), NONE("", 0f),
}

enum class FireMode(val label: String) { AUTO("AUTO"), BURST("BURST"), SINGLE("SINGLE") }

/** Automatic weapons can switch between all three; the rest fire one shot per trigger pull. */
val AUTOMATIC = listOf(FireMode.AUTO, FireMode.BURST, FireMode.SINGLE)
val SEMI_ONLY = listOf(FireMode.SINGLE)

/**
 * Every weapon has its own name. New weapons are added here as new specs in an existing class.
 * A weapon with attachments is a copy of its spec with the attachments' changes applied (see [with]).
 */
data class WeaponSpec(
    /** Stable key, used to save loadouts and to tell weapons apart once attachments are on. */
    val id: String,
    val name: String,
    val cls: WeaponClass,
    /** Damage per bullet/pellet, range falloff and body-part multipliers. */
    val damage: DamageProfile,
    /** Seconds between shots. */
    val interval: Float,
    val magSize: Int,
    /** Spare rounds you start with, and the most you can carry for this weapon. */
    val reserve: Int,
    val ammo: AmmoType,
    /** Base cone half-width in radians. */
    val spread: Float,
    val pellets: Int,
    /** Reload with rounds still in the mag; for shell-by-shell weapons, the time per shell. */
    val reloadTime: Float,
    /** Reload from empty (has to chamber a round, so it's slower). For shell weapons: time to start. */
    val emptyReloadTime: Float,
    /** Loads one shell at a time and can be interrupted by firing. */
    val perShell: Boolean,
    val range: Float,
    /** How far away the shot can be heard, in metres. */
    val noise: Float,
    /** Extra spread added per shot (bloom), radians. */
    val kick: Float,
    val moveMul: Float,
    val modes: List<FireMode> = SEMI_ONLY,
    /** Fitted with a suppressor: a quiet thud that only carries a few metres. */
    val suppressed: Boolean = false,
    /** Spread multiplier when aiming down sights, and when firing from the hip. */
    val adsSpread: Float = 0.45f,
    val hipSpread: Float = 1f,
    /** Field of view when aiming down sights, as a fraction of the normal one (lower = more zoom). */
    val adsZoom: Float = 0.67f,
    /** A high-power scope: aiming shows the full-screen scope view. */
    val scope: Boolean = false,
    /** Much less recoil when mounted, crouched or prone. */
    val bipod: Boolean = false,
    val attachments: List<Attachment> = emptyList(),
) {
    val melee get() = cls == WeaponClass.MELEE

    /** Same weapon, whatever attachments either has. */
    fun same(o: WeaponSpec) = id == o.id
}

enum class AttachSlot(val label: String) { OPTIC("OPTIC"), MUZZLE("MUZZLE"), MAGAZINE("MAGAZINE"), UNDERBARREL("UNDERBARREL") }

/** Attachments, one per slot. Which ones a gun takes is listed per gun in [Arsenal.kits]. */
enum class Attachment(val slot: AttachSlot, val label: String, val note: String) {
    RED_DOT(AttachSlot.OPTIC, "RED DOT", "Clean sight picture: steadier aim, slight zoom"),
    SCOPE_2X(AttachSlot.OPTIC, "2.5× SCOPE", "Zoom for medium range, steadier aim"),
    SCOPE_8X(AttachSlot.OPTIC, "8× SCOPE", "Long-range scope"),
    SUPPRESSOR(AttachSlot.MUZZLE, "SUPPRESSOR", "Quiet: guards only hear it close by. A little less range"),
    COMPENSATOR(AttachSlot.MUZZLE, "COMPENSATOR", "30% less recoil"),
    CHOKE(AttachSlot.MUZZLE, "CHOKE", "Tighter pellet spread, longer reach"),
    EXTENDED_MAG(AttachSlot.MAGAZINE, "EXTENDED MAG", "50% more rounds (+2 shells), slower reload"),
    FAST_MAG(AttachSlot.MAGAZINE, "FAST MAG", "30% faster reload"),
    VERTICAL_GRIP(AttachSlot.UNDERBARREL, "VERTICAL GRIP", "25% less recoil"),
    LASER(AttachSlot.UNDERBARREL, "LASER", "30% tighter hip fire"),
    BIPOD(AttachSlot.UNDERBARREL, "BIPOD", "Far less recoil when mounted, crouched or prone"),
}

/**
 * How many metres across the view can open out with this gun in hand (26 is the normal view): rifles a
 * little, scopes much more, the big sniper rifles most (40 at the very most). Pistols, SMGs and
 * shotguns don't open out.
 */
val WeaponSpec.maxView: Float
    get() {
        val base = when (cls) { WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SNIPER -> 29f; else -> World.VIEW_WIDTH }
        val optic = when {
            Attachment.SCOPE_8X in attachments -> 36f
            Attachment.SCOPE_2X in attachments -> 32f
            else -> 0f
        }
        val builtIn = when (id) { "LANCE_50" -> 40f; "HALCYON_338" -> 38f; else -> 0f }
        return maxOf(base, optic, builtIn)
    }

/**
 * How far a round flies before it's spent: at least as far as you can see with that kind of gun, so
 * nothing on screen is out of reach (the damage still falls off with range, see [DamageProfile]).
 * Shotgun pellets keep their short reach.
 */
val WeaponSpec.reach: Float
    get() = maxOf(range, when (cls) {
        WeaponClass.PISTOL -> 25f
        WeaponClass.SMG -> 30f
        WeaponClass.RIFLE, WeaponClass.LMG -> 40f
        else -> 0f
    })

/** Whether [a] can be fitted to this gun. */
fun WeaponSpec.accepts(a: Attachment) = a in (Arsenal.kits[id] ?: emptySet())

/** This weapon with [atts] fitted. */
fun WeaponSpec.with(atts: List<Attachment>): WeaponSpec {
    var s = copy(attachments = atts.filter { accepts(it) })
    for (a in s.attachments) s = when (a) {
        Attachment.RED_DOT -> s.copy(adsSpread = s.adsSpread * 0.85f, adsZoom = 0.6f)
        Attachment.SCOPE_2X -> s.copy(adsSpread = s.adsSpread * 0.7f, adsZoom = 0.42f)
        Attachment.SCOPE_8X -> s.copy(adsZoom = 0.2f, scope = true)
        Attachment.SUPPRESSOR -> s.copy(
            // Suppressed: only someone right next to you hears the shot.
            suppressed = true, noise = SUPPRESSED_NOISE,
            damage = s.damage.copy(falloffStart = s.damage.falloffStart * 0.85f, falloffEnd = s.damage.falloffEnd * 0.85f),
        )
        Attachment.COMPENSATOR -> s.copy(kick = s.kick * 0.7f)
        Attachment.CHOKE -> s.copy(spread = s.spread * 0.65f, damage = s.damage.copy(falloffEnd = s.damage.falloffEnd * 1.2f))
        Attachment.EXTENDED_MAG -> if (s.perShell) s.copy(magSize = s.magSize + 2)
            else s.copy(magSize = (s.magSize * 1.5f).roundToInt(), reloadTime = s.reloadTime * 1.15f, emptyReloadTime = s.emptyReloadTime * 1.15f)
        Attachment.FAST_MAG -> s.copy(reloadTime = s.reloadTime * 0.7f, emptyReloadTime = s.emptyReloadTime * 0.7f)
        Attachment.VERTICAL_GRIP -> s.copy(kick = s.kick * 0.75f)
        Attachment.LASER -> s.copy(hipSpread = s.hipSpread * 0.7f)
        Attachment.BIPOD -> s.copy(bipod = true)
    }
    return s
}

object Arsenal {
    // ---- Pistols (secondary)
    val VIPER_9 = WeaponSpec(
        id = "VIPER_9", name = "VIPER-9", cls = WeaponClass.PISTOL,
        damage = DamageProfile(base = 34f, falloffStart = 12f, falloffEnd = 20f, minFactor = 0.75f), interval = 0.22f,
        magSize = 12, reserve = 72, ammo = AmmoType.NINE_MM, spread = rad(1.6f), pellets = 1, reloadTime = 1.3f, emptyReloadTime = 1.75f, perShell = false,
        range = 20f, noise = 13f, kick = rad(2.6f), moveMul = 1.05f,
    )

    // ---- Melee (secondary)
    val FANG = WeaponSpec(
        id = "FANG", name = "FANG KNIFE", cls = WeaponClass.MELEE,
        damage = DamageProfile(base = 55f, falloffStart = 2f, falloffEnd = 3f, minFactor = 1f), interval = 0.55f,
        magSize = 0, reserve = 0, ammo = AmmoType.NONE, spread = 0f, pellets = 1, reloadTime = 0f, emptyReloadTime = 0f, perShell = false,
        range = MELEE_RANGE, noise = 2f, kick = 0f, moveMul = 1.1f,
    )

    // ---- SMGs
    val HORNET_MX = WeaponSpec(
        id = "HORNET_MX", name = "HORNET MX", cls = WeaponClass.SMG,
        damage = DamageProfile(base = 21f, falloffStart = 8f, falloffEnd = 17f, minFactor = 0.6f), interval = 0.075f,
        magSize = 30, reserve = 150, ammo = AmmoType.NINE_MM, spread = rad(3.0f), pellets = 1, reloadTime = 2.0f, emptyReloadTime = 2.7f, perShell = false,
        range = 17f, noise = 16f, kick = rad(1.1f), moveMul = 0.97f, modes = AUTOMATIC,
    )
    val WASP_45 = WeaponSpec(
        id = "WASP_45", name = "WASP-45", cls = WeaponClass.SMG,
        damage = DamageProfile(base = 27f, falloffStart = 7f, falloffEnd = 15f, minFactor = 0.6f), interval = 0.11f,
        magSize = 25, reserve = 125, ammo = AmmoType.ACP, spread = rad(3.3f), pellets = 1, reloadTime = 2.1f, emptyReloadTime = 2.6f, perShell = false,
        range = 15f, noise = 15f, kick = rad(1.7f), moveMul = 1f, modes = AUTOMATIC,
    )

    // ---- Assault rifles
    val KESTREL_AR = WeaponSpec(
        id = "KESTREL_AR", name = "KESTREL AR", cls = WeaponClass.RIFLE,
        damage = DamageProfile(base = 13f, falloffStart = 10f, falloffEnd = 18f, minFactor = 0.7f), interval = 0.13f,
        magSize = 30, reserve = 150, ammo = AmmoType.RIFLE, spread = rad(3.2f), pellets = 1, reloadTime = 2.3f, emptyReloadTime = 2.9f, perShell = false,
        range = 18f, noise = 17f, kick = rad(0.9f), moveMul = 1f, modes = AUTOMATIC,
    )
    val TALON_7 = WeaponSpec(
        id = "TALON_7", name = "TALON-7", cls = WeaponClass.RIFLE,
        // A heavy battle rifle: hits hard, bursts or single shots only.
        damage = DamageProfile(base = 26f, falloffStart = 14f, falloffEnd = 24f, minFactor = 0.8f), interval = 0.15f,
        magSize = 20, reserve = 100, ammo = AmmoType.HEAVY, spread = rad(2.6f), pellets = 1, reloadTime = 2.4f, emptyReloadTime = 3.0f, perShell = false,
        range = 24f, noise = 19f, kick = rad(1.9f), moveMul = 0.95f, modes = listOf(FireMode.BURST, FireMode.SINGLE),
    )

    // ---- LMG
    val ANVIL_60 = WeaponSpec(
        id = "ANVIL_60", name = "ANVIL-60", cls = WeaponClass.LMG,
        damage = DamageProfile(base = 18f, falloffStart = 14f, falloffEnd = 24f, minFactor = 0.75f), interval = 0.1f,
        magSize = 100, reserve = 200, ammo = AmmoType.HEAVY, spread = rad(4.2f), pellets = 1, reloadTime = 5.0f, emptyReloadTime = 5.8f, perShell = false,
        range = 24f, noise = 20f, kick = rad(1.0f), moveMul = 0.82f, modes = listOf(FireMode.AUTO), bipod = true,
    )

    // ---- Sniper rifle
    val HALCYON_338 = WeaponSpec(
        id = "HALCYON_338", name = "HALCYON .338", cls = WeaponClass.SNIPER,
        // Bolt action: one body shot kills at close and medium range. Wild from the hip.
        damage = DamageProfile(base = 105f, falloffStart = 25f, falloffEnd = 45f, minFactor = 0.85f), interval = 1.3f,
        magSize = 5, reserve = 30, ammo = AmmoType.MAGNUM, spread = rad(7f), pellets = 1, reloadTime = 2.8f, emptyReloadTime = 3.4f, perShell = false,
        range = 45f, noise = 24f, kick = rad(6f), moveMul = 0.88f, adsSpread = 0.015f,
        // Its scope is part of the rifle: aiming always looks through it.
        adsZoom = 0.2f, scope = true,
    )

    // ---- Shotguns
    val BREAKER_12 = WeaponSpec(
        id = "BREAKER_12", name = "BREAKER-12", cls = WeaponClass.SHOTGUN,
        // A single pellet to the head only kills up close; further out it's ordinary head damage.
        damage = DamageProfile(base = 15f, falloffStart = 3f, falloffEnd = 11f, minFactor = 0.3f), interval = 0.8f,
        magSize = 6, reserve = 30, ammo = AmmoType.SHELLS, spread = rad(10f), pellets = 8, reloadTime = 0.5f, emptyReloadTime = 0.45f, perShell = true,
        range = 11f, noise = 20f, kick = rad(5f), moveMul = 0.92f,
    )
    val MAUL_8 = WeaponSpec(
        id = "MAUL_8", name = "MAUL-8", cls = WeaponClass.SHOTGUN,
        damage = DamageProfile(base = 11f, falloffStart = 2.5f, falloffEnd = 9f, minFactor = 0.3f), interval = 0.95f,
        magSize = 5, reserve = 25, ammo = AmmoType.SHELLS, spread = rad(11f), pellets = 7, reloadTime = 0.55f, emptyReloadTime = 0.5f, perShell = true,
        range = 9f, noise = 19f, kick = rad(4f), moveMul = 1f,
    )

    // ---- More pistols, and a machete
    val MAMBA_45 = WeaponSpec(
        id = "MAMBA_45", name = "MAMBA .45", cls = WeaponClass.PISTOL,
        // A heavy pistol: fewer, harder-hitting rounds.
        damage = DamageProfile(base = 46f, falloffStart = 10f, falloffEnd = 18f, minFactor = 0.7f), interval = 0.3f,
        magSize = 8, reserve = 48, ammo = AmmoType.ACP, spread = rad(1.8f), pellets = 1, reloadTime = 1.5f, emptyReloadTime = 2.0f, perShell = false,
        range = 18f, noise = 15f, kick = rad(3.6f), moveMul = 1.04f,
    )
    val RATTLER_MP = WeaponSpec(
        id = "RATTLER_MP", name = "RATTLER MP", cls = WeaponClass.PISTOL,
        // A machine pistol: a secondary that sprays.
        damage = DamageProfile(base = 16f, falloffStart = 6f, falloffEnd = 14f, minFactor = 0.55f), interval = 0.06f,
        magSize = 20, reserve = 120, ammo = AmmoType.NINE_MM, spread = rad(3.8f), pellets = 1, reloadTime = 1.6f, emptyReloadTime = 2.1f, perShell = false,
        range = 14f, noise = 13f, kick = rad(1.6f), moveMul = 1.06f, modes = AUTOMATIC,
    )
    val MACHETE = WeaponSpec(
        id = "MACHETE", name = "MACHETE", cls = WeaponClass.MELEE,
        // Slower than the knife, but longer reach and it hits harder.
        damage = DamageProfile(base = 75f, falloffStart = 2.2f, falloffEnd = 3f, minFactor = 1f), interval = 0.8f,
        magSize = 0, reserve = 0, ammo = AmmoType.NONE, spread = 0f, pellets = 1, reloadTime = 0f, emptyReloadTime = 0f, perShell = false,
        range = 2.2f, noise = 2.5f, kick = 0f, moveMul = 1.05f,
    )

    // ---- More SMGs
    val SPECTER_V = WeaponSpec(
        id = "SPECTER_V", name = "SPECTER V", cls = WeaponClass.SMG,
        // Very fast, very little kick.
        damage = DamageProfile(base = 19f, falloffStart = 7f, falloffEnd = 15f, minFactor = 0.6f), interval = 0.055f,
        magSize = 25, reserve = 125, ammo = AmmoType.ACP, spread = rad(2.6f), pellets = 1, reloadTime = 1.9f, emptyReloadTime = 2.4f, perShell = false,
        range = 15f, noise = 15f, kick = rad(0.7f), moveMul = 1f, modes = AUTOMATIC,
    )
    val WARDEN_PDW = WeaponSpec(
        id = "WARDEN_PDW", name = "WARDEN PDW", cls = WeaponClass.SMG,
        // A fifty-round top magazine; slow to reload.
        damage = DamageProfile(base = 18f, falloffStart = 9f, falloffEnd = 18f, minFactor = 0.65f), interval = 0.07f,
        magSize = 50, reserve = 150, ammo = AmmoType.PDW, spread = rad(2.8f), pellets = 1, reloadTime = 2.6f, emptyReloadTime = 3.1f, perShell = false,
        range = 18f, noise = 15f, kick = rad(0.8f), moveMul = 0.99f, modes = AUTOMATIC,
    )

    // ---- More assault rifles
    val ORCA_556 = WeaponSpec(
        id = "ORCA_556", name = "ORCA 556", cls = WeaponClass.RIFLE,
        // A bullpup: accurate and steady, slower to reload.
        damage = DamageProfile(base = 15f, falloffStart = 12f, falloffEnd = 20f, minFactor = 0.7f), interval = 0.11f,
        magSize = 30, reserve = 150, ammo = AmmoType.RIFLE, spread = rad(2.8f), pellets = 1, reloadTime = 2.6f, emptyReloadTime = 3.2f, perShell = false,
        range = 20f, noise = 17f, kick = rad(0.85f), moveMul = 1f, modes = AUTOMATIC,
    )
    val VALKYRIE_762 = WeaponSpec(
        id = "VALKYRIE_762", name = "VALKYRIE 762", cls = WeaponClass.RIFLE,
        // Hits hard, kicks hard.
        damage = DamageProfile(base = 22f, falloffStart = 11f, falloffEnd = 20f, minFactor = 0.75f), interval = 0.1f,
        magSize = 30, reserve = 120, ammo = AmmoType.HEAVY, spread = rad(3.6f), pellets = 1, reloadTime = 2.5f, emptyReloadTime = 3.1f, perShell = false,
        range = 20f, noise = 19f, kick = rad(1.6f), moveMul = 0.96f, modes = AUTOMATIC,
    )

    // ---- Another LMG
    val BRUTE_249 = WeaponSpec(
        id = "BRUTE_249", name = "BRUTE 249", cls = WeaponClass.LMG,
        // Lighter rounds, a 150-round box and a high rate of fire.
        damage = DamageProfile(base = 14f, falloffStart = 12f, falloffEnd = 22f, minFactor = 0.7f), interval = 0.075f,
        magSize = 150, reserve = 300, ammo = AmmoType.RIFLE, spread = rad(4.8f), pellets = 1, reloadTime = 5.5f, emptyReloadTime = 6.3f, perShell = false,
        range = 22f, noise = 19f, kick = rad(0.8f), moveMul = 0.85f, modes = listOf(FireMode.AUTO), bipod = true,
    )

    // ---- More long guns
    val WRAITH_DMR = WeaponSpec(
        id = "WRAITH_DMR", name = "WRAITH DMR", cls = WeaponClass.SNIPER,
        // Semi-automatic marksman rifle: quick follow-up shots, no scope unless you fit one.
        damage = DamageProfile(base = 55f, falloffStart = 20f, falloffEnd = 35f, minFactor = 0.8f), interval = 0.3f,
        magSize = 20, reserve = 100, ammo = AmmoType.HEAVY, spread = rad(4f), pellets = 1, reloadTime = 2.5f, emptyReloadTime = 3.0f, perShell = false,
        range = 35f, noise = 21f, kick = rad(2.4f), moveMul = 0.93f, adsSpread = 0.1f,
    )
    val LANCE_50 = WeaponSpec(
        id = "LANCE_50", name = "LANCE .50", cls = WeaponClass.SNIPER,
        // Anti-materiel: kills anyone, smashes crates and drums, and everyone hears it.
        damage = DamageProfile(base = 160f, falloffStart = 35f, falloffEnd = 55f, minFactor = 0.9f), interval = 1.6f,
        magSize = 5, reserve = 25, ammo = AmmoType.FIFTY, spread = rad(8f), pellets = 1, reloadTime = 3.4f, emptyReloadTime = 4.2f, perShell = false,
        range = 55f, noise = 30f, kick = rad(8f), moveMul = 0.8f, adsSpread = 0.01f, adsZoom = 0.18f, scope = true, bipod = true,
    )

    // ---- More shotguns
    val RAMPART_AUTO = WeaponSpec(
        id = "RAMPART_AUTO", name = "RAMPART AUTO", cls = WeaponClass.SHOTGUN,
        // Semi-automatic from a box magazine: fast follow-ups, a whole magazine to reload.
        damage = DamageProfile(base = 12f, falloffStart = 3f, falloffEnd = 11f, minFactor = 0.3f), interval = 0.3f,
        magSize = 8, reserve = 40, ammo = AmmoType.SHELLS, spread = rad(9f), pellets = 8, reloadTime = 2.4f, emptyReloadTime = 2.9f, perShell = false,
        range = 11f, noise = 20f, kick = rad(3.5f), moveMul = 0.93f,
    )
    val COACH_SXS = WeaponSpec(
        id = "COACH_SXS", name = "COACH SxS", cls = WeaponClass.SHOTGUN,
        // Two barrels, both fast; devastating up close, then two shells to load.
        damage = DamageProfile(base = 14f, falloffStart = 2.5f, falloffEnd = 9f, minFactor = 0.25f), interval = 0.25f,
        magSize = 2, reserve = 30, ammo = AmmoType.SHELLS, spread = rad(13f), pellets = 10, reloadTime = 0.6f, emptyReloadTime = 0.3f, perShell = true,
        range = 9f, noise = 22f, kick = rad(6f), moveMul = 1f,
    )

    /**
     * What each gun can take, gun by gun. Leaves out what's built in (the ANVIL's sight and both
     * LMGs' bipods, the HALCYON's and LANCE's scopes, the TALON's angled grip, the WARDEN's sight and
     * fifty-round top magazine) and what doesn't exist for it (no rail, no box magazine, an old
     * double-barrel or a wooden pump gun). Melee weapons take nothing.
     */
    val kits: Map<String, Set<Attachment>> = run {
        val pistol = setOf(Attachment.RED_DOT, Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.EXTENDED_MAG, Attachment.FAST_MAG, Attachment.LASER)
        val smg = setOf(Attachment.RED_DOT, Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.EXTENDED_MAG, Attachment.FAST_MAG,
            Attachment.VERTICAL_GRIP, Attachment.LASER)
        val rifle = smg + Attachment.SCOPE_2X
        mapOf(
            VIPER_9.id to pistol,
            MAMBA_45.id to pistol,
            // No rail to mount a sight or a laser on.
            RATTLER_MP.id to setOf(Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.EXTENDED_MAG, Attachment.FAST_MAG),
            // Too short for a scope.
            HORNET_MX.id to smg,
            WASP_45.id to smg + Attachment.SCOPE_2X,
            SPECTER_V.id to smg + Attachment.SCOPE_2X,
            WARDEN_PDW.id to setOf(Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.FAST_MAG, Attachment.LASER),
            KESTREL_AR.id to rifle,
            TALON_7.id to rifle - Attachment.VERTICAL_GRIP,
            ORCA_556.id to rifle,
            VALKYRIE_762.id to rifle,
            // Belt-fed boxes: no bigger magazine, just a quicker change.
            ANVIL_60.id to setOf(Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.FAST_MAG, Attachment.LASER),
            BRUTE_249.id to setOf(Attachment.RED_DOT, Attachment.SCOPE_2X, Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.FAST_MAG, Attachment.LASER),
            HALCYON_338.id to setOf(Attachment.SUPPRESSOR, Attachment.COMPENSATOR, Attachment.EXTENDED_MAG, Attachment.FAST_MAG, Attachment.BIPOD),
            WRAITH_DMR.id to setOf(Attachment.SCOPE_2X, Attachment.SCOPE_8X, Attachment.SUPPRESSOR, Attachment.COMPENSATOR,
                Attachment.EXTENDED_MAG, Attachment.FAST_MAG, Attachment.BIPOD),
            // It already has a big muzzle brake.
            LANCE_50.id to setOf(Attachment.SUPPRESSOR, Attachment.EXTENDED_MAG, Attachment.FAST_MAG),
            // A tube magazine: a longer tube, but no quick change.
            BREAKER_12.id to setOf(Attachment.RED_DOT, Attachment.SUPPRESSOR, Attachment.CHOKE, Attachment.EXTENDED_MAG, Attachment.LASER),
            MAUL_8.id to setOf(Attachment.CHOKE),
            RAMPART_AUTO.id to setOf(Attachment.RED_DOT, Attachment.SUPPRESSOR, Attachment.CHOKE, Attachment.EXTENDED_MAG, Attachment.FAST_MAG,
                Attachment.VERTICAL_GRIP, Attachment.LASER),
            COACH_SXS.id to setOf(Attachment.CHOKE),
        )
    }

    /** Primary weapons by class, in the order the loadout screen shows them. */
    val primaries: List<Pair<WeaponClass, List<WeaponSpec>>> = listOf(
        WeaponClass.RIFLE to listOf(KESTREL_AR, TALON_7, ORCA_556, VALKYRIE_762),
        WeaponClass.SMG to listOf(HORNET_MX, WASP_45, SPECTER_V, WARDEN_PDW),
        WeaponClass.LMG to listOf(ANVIL_60, BRUTE_249),
        WeaponClass.SNIPER to listOf(HALCYON_338, WRAITH_DMR, LANCE_50),
        WeaponClass.SHOTGUN to listOf(BREAKER_12, MAUL_8, RAMPART_AUTO, COACH_SXS),
    )

    /** Secondary: a pistol, a machine pistol, or a blade. */
    val secondaries = listOf(VIPER_9, MAMBA_45, RATTLER_MP, FANG, MACHETE)

    /** Every gun in the game. Add new weapons here too. */
    val all get() = secondaries.filter { !it.melee } + primaries.flatMap { it.second }

    fun byId(id: String): WeaponSpec? = (all + secondaries).firstOrNull { it.id == id }
}

/** A weapon and the attachments fitted to it. */
data class Build(val weapon: WeaponSpec, val attachments: List<Attachment> = emptyList()) {
    val spec: WeaponSpec get() = weapon.with(attachments)

    fun has(a: Attachment) = a in attachments

    /** Fits [a] (replacing whatever was in its slot), or takes it off if it's already on. */
    fun toggle(a: Attachment): Build =
        if (a in attachments) copy(attachments = attachments - a)
        else if (!weapon.accepts(a)) this
        else copy(attachments = attachments.filter { it.slot != a.slot } + a)

    fun encode() = weapon.id + ":" + attachments.joinToString(",") { it.name }

    companion object {
        fun decode(s: String): Build? {
            val parts = s.split(':')
            val w = Arsenal.byId(parts[0]) ?: return null
            var b = Build(w)
            parts.getOrNull(1)?.split(',')?.filter { it.isNotEmpty() }?.forEach { n ->
                Attachment.values().firstOrNull { it.name == n }?.let { a -> if (!b.has(a)) b = b.toggle(a) }
            }
            return b
        }

        /** What a weapon comes with when you first pick it: a sniper rifle without its own scope gets one. */
        fun default(w: WeaponSpec) = Build(w, if (w.cls == WeaponClass.SNIPER && w.accepts(Attachment.SCOPE_8X)) listOf(Attachment.SCOPE_8X) else emptyList())
    }
}

/** Grenades and gadgets you can carry, two of each per slot. */
enum class Tactical(val label: String, val kind: GrenadeKind, val note: String) {
    FRAG("FRAG", GrenadeKind.FRAG, "Explodes after 2 s: kills close by, throws people and things around"),
    FLASH("FLASH", GrenadeKind.FLASH, "Blinds and stuns everyone who sees it go off"),
    SMOKE("SMOKE", GrenadeKind.SMOKE, "A thick cloud for 14 s that nobody can see through"),
    DECOY("DECOY", GrenadeKind.DECOY, "Makes noise for 9 s: guards come to look"),
    INCENDIARY("INCENDIARY", GrenadeKind.FIRE, "Splashes burning fuel: sets grass, wood and fuel alight"),
    BREACH("BREACH CHARGE", GrenadeKind.BREACH, "Set on a door or thin wall: blows it in and stuns whoever's behind"),
}

/** What you take into a mission: primary, secondary (pistol or knife) and two tactical slots. */
data class Loadout(val primary: Build, val secondary: Build, val tactical1: Tactical, val tactical2: Tactical) {
    fun encode() = listOf(primary.encode(), secondary.encode(), tactical1.name, tactical2.name).joinToString(";")

    companion object {
        /** Quiet by default: suppressed SMG with a red dot, suppressed pistol, frag and flash. */
        val DEFAULT = Loadout(
            Build(Arsenal.HORNET_MX, listOf(Attachment.RED_DOT, Attachment.SUPPRESSOR)),
            Build(Arsenal.VIPER_9, listOf(Attachment.SUPPRESSOR)),
            Tactical.FRAG, Tactical.FLASH,
        )

        fun decode(s: String?): Loadout {
            if (s.isNullOrEmpty()) return DEFAULT
            val p = s.split(';')
            if (p.size != 4) return DEFAULT
            val primary = Build.decode(p[0])?.takeIf { it.weapon.cls != WeaponClass.PISTOL && !it.weapon.melee } ?: DEFAULT.primary
            val secondary = Build.decode(p[1])?.takeIf { it.weapon in Arsenal.secondaries } ?: DEFAULT.secondary
            val t1 = Tactical.values().firstOrNull { it.name == p[2] } ?: DEFAULT.tactical1
            val t2 = Tactical.values().firstOrNull { it.name == p[3] } ?: DEFAULT.tactical2
            return Loadout(primary, secondary, t1, t2)
        }
    }
}

/** How far a suppressed shot carries, metres: a guard standing next to you, nobody further. */
const val SUPPRESSED_NOISE = 2.5f

/** How close you must be to hit with the knife, metres. */
const val MELEE_RANGE = 1.8f

class WeaponState(val spec: WeaponSpec) {
    var mag = spec.magSize
    var reserve = spec.reserve
    /** Each weapon remembers its own fire mode. */
    var mode = spec.modes.first()
    var burstLeft = 0

    fun cycleMode(): Boolean {
        if (spec.modes.size < 2) return false
        mode = spec.modes[(spec.modes.indexOf(mode) + 1) % spec.modes.size]
        burstLeft = 0
        return true
    }
}
