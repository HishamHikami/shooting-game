package com.breachline.game.core

enum class WeaponClass { PISTOL, SMG, SHOTGUN, RIFLE }

/** Ammo is shared between weapons that fire the same round. */
enum class AmmoType(val label: String) { NINE_MM("9mm"), RIFLE("5.56"), SHELLS("12 gauge") }

enum class FireMode(val label: String) { AUTO("AUTO"), BURST("BURST"), SINGLE("SINGLE") }

/** Automatic weapons can switch between all three; the rest fire one shot per trigger pull. */
val AUTOMATIC = listOf(FireMode.AUTO, FireMode.BURST, FireMode.SINGLE)
val SEMI_ONLY = listOf(FireMode.SINGLE)

/**
 * Every weapon has its own name. New weapons are added here as new specs in an existing class.
 */
class WeaponSpec(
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
)

object Arsenal {
    val VIPER_9 = WeaponSpec(
        name = "VIPER-9", cls = WeaponClass.PISTOL,
        damage = DamageProfile(base = 34f, falloffStart = 12f, falloffEnd = 20f, minFactor = 0.75f, headshotKillRange = 20f), interval = 0.22f,
        magSize = 12, reserve = 72, ammo = AmmoType.NINE_MM, spread = rad(1.6f), pellets = 1, reloadTime = 1.3f, emptyReloadTime = 1.75f, perShell = false,
        // Suppressed: guards only hear it close by, so it's the stealth weapon.
        range = 20f, noise = 4f, kick = rad(2.6f), moveMul = 1.05f, suppressed = true,
    )
    val HORNET_MX = WeaponSpec(
        name = "HORNET MX", cls = WeaponClass.SMG,
        damage = DamageProfile(base = 21f, falloffStart = 8f, falloffEnd = 17f, minFactor = 0.6f, headshotKillRange = 17f), interval = 0.075f,
        magSize = 30, reserve = 150, ammo = AmmoType.NINE_MM, spread = rad(3.0f), pellets = 1, reloadTime = 2.0f, emptyReloadTime = 2.7f, perShell = false,
        range = 17f, noise = 16f, kick = rad(1.1f), moveMul = 0.97f, modes = AUTOMATIC,
    )
    val BREAKER_12 = WeaponSpec(
        name = "BREAKER-12", cls = WeaponClass.SHOTGUN,
        // A single pellet to the head only kills up close; further out it's ordinary head damage.
        damage = DamageProfile(base = 15f, falloffStart = 3f, falloffEnd = 11f, minFactor = 0.3f, headshotKillRange = 6f), interval = 0.8f,
        magSize = 6, reserve = 30, ammo = AmmoType.SHELLS, spread = rad(10f), pellets = 8, reloadTime = 0.5f, emptyReloadTime = 0.45f, perShell = true,
        range = 11f, noise = 20f, kick = rad(5f), moveMul = 0.92f,
    )

    /** Hostile and squad bot weapons. You can take one from a fallen soldier. */
    val KESTREL_AR = WeaponSpec(
        name = "KESTREL AR", cls = WeaponClass.RIFLE,
        damage = DamageProfile(base = 13f, falloffStart = 10f, falloffEnd = 18f, minFactor = 0.7f, headshotKillRange = 18f), interval = 0.13f,
        magSize = 30, reserve = 150, ammo = AmmoType.RIFLE, spread = rad(3.2f), pellets = 1, reloadTime = 2.3f, emptyReloadTime = 2.9f, perShell = false,
        range = 18f, noise = 17f, kick = rad(0.9f), moveMul = 1f, modes = AUTOMATIC,
    )
    val MAUL_8 = WeaponSpec(
        name = "MAUL-8", cls = WeaponClass.SHOTGUN,
        damage = DamageProfile(base = 11f, falloffStart = 2.5f, falloffEnd = 9f, minFactor = 0.3f, headshotKillRange = 5f), interval = 0.95f,
        magSize = 5, reserve = 25, ammo = AmmoType.SHELLS, spread = rad(11f), pellets = 7, reloadTime = 0.55f, emptyReloadTime = 0.5f, perShell = true,
        range = 9f, noise = 19f, kick = rad(4f), moveMul = 1f,
    )

    /** You start with the suppressed pistol in your hands. */
    val playerLoadout get() = listOf(VIPER_9, HORNET_MX, BREAKER_12)

    /** Every weapon in the game (for the damage table). Add new weapons here too. */
    val all get() = listOf(VIPER_9, HORNET_MX, BREAKER_12, KESTREL_AR, MAUL_8)
}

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
