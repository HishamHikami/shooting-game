package com.breachline.game.core

import kotlin.math.max
import kotlin.math.roundToInt

enum class WeaponClass(val label: String) {
    PISTOL("Pistol"), SMG("SMG"), SHOTGUN("Shotgun"), RIFLE("Assault rifle"), LMG("LMG"), SNIPER("Sniper rifle"), MELEE("Melee"),
}

/** Ammo is shared between weapons that fire the same round. */
enum class AmmoType(val label: String) {
    NINE_MM("9mm"), ACP(".45"), RIFLE("5.56"), HEAVY("7.62"), MAGNUM(".338"), SHELLS("12 gauge"), NONE(""),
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

private val GUNS = setOf(WeaponClass.PISTOL, WeaponClass.SMG, WeaponClass.SHOTGUN, WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SNIPER)

/** Attachments, one per slot, each fitting only the kinds of weapon it makes sense on. */
enum class Attachment(val slot: AttachSlot, val label: String, val note: String, val fits: Set<WeaponClass>) {
    RED_DOT(AttachSlot.OPTIC, "RED DOT", "Clean sight picture: steadier aim, slight zoom", GUNS - WeaponClass.SNIPER),
    SCOPE_2X(AttachSlot.OPTIC, "2.5× SCOPE", "Zoom for medium range, steadier aim",
        setOf(WeaponClass.SMG, WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SNIPER)),
    SCOPE_8X(AttachSlot.OPTIC, "8× SCOPE", "Long-range scope", setOf(WeaponClass.SNIPER)),
    SUPPRESSOR(AttachSlot.MUZZLE, "SUPPRESSOR", "Quiet: guards only hear it close by. A little less range", GUNS),
    COMPENSATOR(AttachSlot.MUZZLE, "COMPENSATOR", "30% less recoil",
        setOf(WeaponClass.PISTOL, WeaponClass.SMG, WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SNIPER)),
    CHOKE(AttachSlot.MUZZLE, "CHOKE", "Tighter pellet spread, longer reach", setOf(WeaponClass.SHOTGUN)),
    EXTENDED_MAG(AttachSlot.MAGAZINE, "EXTENDED MAG", "50% more rounds (+2 shells), slower reload", GUNS),
    FAST_MAG(AttachSlot.MAGAZINE, "FAST MAG", "30% faster reload", GUNS - WeaponClass.SHOTGUN),
    VERTICAL_GRIP(AttachSlot.UNDERBARREL, "VERTICAL GRIP", "25% less recoil",
        setOf(WeaponClass.SMG, WeaponClass.RIFLE, WeaponClass.LMG, WeaponClass.SHOTGUN)),
    LASER(AttachSlot.UNDERBARREL, "LASER", "30% tighter hip fire", GUNS),
    BIPOD(AttachSlot.UNDERBARREL, "BIPOD", "Far less recoil when mounted, crouched or prone", setOf(WeaponClass.LMG, WeaponClass.SNIPER)),
}

/** This weapon with [atts] fitted. */
fun WeaponSpec.with(atts: List<Attachment>): WeaponSpec {
    var s = copy(attachments = atts.filter { cls in it.fits })
    for (a in s.attachments) s = when (a) {
        Attachment.RED_DOT -> s.copy(adsSpread = s.adsSpread * 0.85f, adsZoom = 0.6f)
        Attachment.SCOPE_2X -> s.copy(adsSpread = s.adsSpread * 0.7f, adsZoom = 0.42f)
        Attachment.SCOPE_8X -> s.copy(adsZoom = 0.2f, scope = true)
        Attachment.SUPPRESSOR -> s.copy(
            suppressed = true, noise = max(4f, s.noise * 0.25f),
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
        damage = DamageProfile(base = 34f, falloffStart = 12f, falloffEnd = 20f, minFactor = 0.75f, headshotKillRange = 20f), interval = 0.22f,
        magSize = 12, reserve = 72, ammo = AmmoType.NINE_MM, spread = rad(1.6f), pellets = 1, reloadTime = 1.3f, emptyReloadTime = 1.75f, perShell = false,
        range = 20f, noise = 13f, kick = rad(2.6f), moveMul = 1.05f,
    )

    // ---- Melee (secondary)
    val FANG = WeaponSpec(
        id = "FANG", name = "FANG KNIFE", cls = WeaponClass.MELEE,
        damage = DamageProfile(base = 55f, falloffStart = 2f, falloffEnd = 3f, minFactor = 1f, headshotKillRange = 2f), interval = 0.55f,
        magSize = 0, reserve = 0, ammo = AmmoType.NONE, spread = 0f, pellets = 1, reloadTime = 0f, emptyReloadTime = 0f, perShell = false,
        range = MELEE_RANGE, noise = 2f, kick = 0f, moveMul = 1.1f,
    )

    // ---- SMGs
    val HORNET_MX = WeaponSpec(
        id = "HORNET_MX", name = "HORNET MX", cls = WeaponClass.SMG,
        damage = DamageProfile(base = 21f, falloffStart = 8f, falloffEnd = 17f, minFactor = 0.6f, headshotKillRange = 17f), interval = 0.075f,
        magSize = 30, reserve = 150, ammo = AmmoType.NINE_MM, spread = rad(3.0f), pellets = 1, reloadTime = 2.0f, emptyReloadTime = 2.7f, perShell = false,
        range = 17f, noise = 16f, kick = rad(1.1f), moveMul = 0.97f, modes = AUTOMATIC,
    )
    val WASP_45 = WeaponSpec(
        id = "WASP_45", name = "WASP-45", cls = WeaponClass.SMG,
        damage = DamageProfile(base = 27f, falloffStart = 7f, falloffEnd = 15f, minFactor = 0.6f, headshotKillRange = 15f), interval = 0.11f,
        magSize = 25, reserve = 125, ammo = AmmoType.ACP, spread = rad(3.3f), pellets = 1, reloadTime = 2.1f, emptyReloadTime = 2.6f, perShell = false,
        range = 15f, noise = 15f, kick = rad(1.7f), moveMul = 1f, modes = AUTOMATIC,
    )

    // ---- Assault rifles
    val KESTREL_AR = WeaponSpec(
        id = "KESTREL_AR", name = "KESTREL AR", cls = WeaponClass.RIFLE,
        damage = DamageProfile(base = 13f, falloffStart = 10f, falloffEnd = 18f, minFactor = 0.7f, headshotKillRange = 18f), interval = 0.13f,
        magSize = 30, reserve = 150, ammo = AmmoType.RIFLE, spread = rad(3.2f), pellets = 1, reloadTime = 2.3f, emptyReloadTime = 2.9f, perShell = false,
        range = 18f, noise = 17f, kick = rad(0.9f), moveMul = 1f, modes = AUTOMATIC,
    )
    val TALON_7 = WeaponSpec(
        id = "TALON_7", name = "TALON-7", cls = WeaponClass.RIFLE,
        // A heavy battle rifle: hits hard, bursts or single shots only.
        damage = DamageProfile(base = 26f, falloffStart = 14f, falloffEnd = 24f, minFactor = 0.8f, headshotKillRange = 24f), interval = 0.15f,
        magSize = 20, reserve = 100, ammo = AmmoType.HEAVY, spread = rad(2.6f), pellets = 1, reloadTime = 2.4f, emptyReloadTime = 3.0f, perShell = false,
        range = 24f, noise = 19f, kick = rad(1.9f), moveMul = 0.95f, modes = listOf(FireMode.BURST, FireMode.SINGLE),
    )

    // ---- LMG
    val ANVIL_60 = WeaponSpec(
        id = "ANVIL_60", name = "ANVIL-60", cls = WeaponClass.LMG,
        damage = DamageProfile(base = 18f, falloffStart = 14f, falloffEnd = 24f, minFactor = 0.75f, headshotKillRange = 22f), interval = 0.1f,
        magSize = 100, reserve = 200, ammo = AmmoType.HEAVY, spread = rad(4.2f), pellets = 1, reloadTime = 5.0f, emptyReloadTime = 5.8f, perShell = false,
        range = 24f, noise = 20f, kick = rad(1.0f), moveMul = 0.82f, modes = listOf(FireMode.AUTO),
    )

    // ---- Sniper rifle
    val HALCYON_338 = WeaponSpec(
        id = "HALCYON_338", name = "HALCYON .338", cls = WeaponClass.SNIPER,
        // Bolt action: one body shot kills at close and medium range. Wild from the hip.
        damage = DamageProfile(base = 105f, falloffStart = 25f, falloffEnd = 45f, minFactor = 0.85f, headshotKillRange = 45f), interval = 1.3f,
        magSize = 5, reserve = 30, ammo = AmmoType.MAGNUM, spread = rad(7f), pellets = 1, reloadTime = 2.8f, emptyReloadTime = 3.4f, perShell = false,
        range = 45f, noise = 24f, kick = rad(6f), moveMul = 0.88f, adsSpread = 0.015f,
        // Its scope is part of the rifle: aiming always looks through it, whichever power is fitted.
        adsZoom = 0.2f, scope = true,
    )

    // ---- Shotguns
    val BREAKER_12 = WeaponSpec(
        id = "BREAKER_12", name = "BREAKER-12", cls = WeaponClass.SHOTGUN,
        // A single pellet to the head only kills up close; further out it's ordinary head damage.
        damage = DamageProfile(base = 15f, falloffStart = 3f, falloffEnd = 11f, minFactor = 0.3f, headshotKillRange = 6f), interval = 0.8f,
        magSize = 6, reserve = 30, ammo = AmmoType.SHELLS, spread = rad(10f), pellets = 8, reloadTime = 0.5f, emptyReloadTime = 0.45f, perShell = true,
        range = 11f, noise = 20f, kick = rad(5f), moveMul = 0.92f,
    )
    val MAUL_8 = WeaponSpec(
        id = "MAUL_8", name = "MAUL-8", cls = WeaponClass.SHOTGUN,
        damage = DamageProfile(base = 11f, falloffStart = 2.5f, falloffEnd = 9f, minFactor = 0.3f, headshotKillRange = 5f), interval = 0.95f,
        magSize = 5, reserve = 25, ammo = AmmoType.SHELLS, spread = rad(11f), pellets = 7, reloadTime = 0.55f, emptyReloadTime = 0.5f, perShell = true,
        range = 9f, noise = 19f, kick = rad(4f), moveMul = 1f,
    )

    /** Primary weapons by class, in the order the loadout screen shows them. */
    val primaries: List<Pair<WeaponClass, List<WeaponSpec>>> = listOf(
        WeaponClass.RIFLE to listOf(KESTREL_AR, TALON_7),
        WeaponClass.SMG to listOf(HORNET_MX, WASP_45),
        WeaponClass.LMG to listOf(ANVIL_60),
        WeaponClass.SNIPER to listOf(HALCYON_338),
        WeaponClass.SHOTGUN to listOf(BREAKER_12, MAUL_8),
    )

    /** Secondary: a pistol or a knife. */
    val secondaries = listOf(VIPER_9, FANG)

    /** Every gun in the game (for the damage table). Add new weapons here too. */
    val all get() = listOf(VIPER_9) + primaries.flatMap { it.second }

    fun byId(id: String): WeaponSpec? = (all + FANG).firstOrNull { it.id == id }
}

/** A weapon and the attachments fitted to it. */
data class Build(val weapon: WeaponSpec, val attachments: List<Attachment> = emptyList()) {
    val spec: WeaponSpec get() = weapon.with(attachments)

    fun has(a: Attachment) = a in attachments

    /** Fits [a] (replacing whatever was in its slot), or takes it off if it's already on. */
    fun toggle(a: Attachment): Build =
        if (a in attachments) copy(attachments = attachments - a)
        else if (weapon.cls !in a.fits) this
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

        /** What a weapon comes with when you first pick it: a sniper rifle gets its scope. */
        fun default(w: WeaponSpec) = Build(w, if (w.cls == WeaponClass.SNIPER) listOf(Attachment.SCOPE_8X) else emptyList())
    }
}

/** Grenades and gadgets you can carry, two of each per slot. */
enum class Tactical(val label: String, val kind: GrenadeKind, val note: String) {
    FRAG("FRAG", GrenadeKind.FRAG, "Explodes after 2 s: kills within about 2 m, hurts up to 5 m"),
    FLASH("FLASH", GrenadeKind.FLASH, "Blinds and stuns everyone who sees it go off"),
    SMOKE("SMOKE", GrenadeKind.SMOKE, "A thick cloud for 14 s that nobody can see through"),
    DECOY("DECOY", GrenadeKind.DECOY, "Makes noise for 9 s: guards come to look"),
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
