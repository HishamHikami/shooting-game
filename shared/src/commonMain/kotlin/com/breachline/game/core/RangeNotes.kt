package com.breachline.game.core

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * What the firing range's gun rack tells you: what each gun is, what each part does and how, and the
 * gun's real numbers (all worked out from [WeaponSpec], so they stay true when a gun changes).
 */
object RangeNotes {
    /** What a kind of gun is for. */
    fun what(cls: WeaponClass): String = when (cls) {
        WeaponClass.PISTOL -> "Your sidearm: quick to draw, light, accurate for a few shots. Weak past 15 m."
        WeaponClass.SMG -> "Pistol rounds on full auto: very fast, light to carry, little kick. Loses punch fast with distance."
        WeaponClass.RIFLE -> "The all-rounder: rifle rounds go through doors and crates. Good from close to medium range."
        WeaponClass.LMG -> "A big box of rounds that keeps firing. Slow to reload and to move with; steadiest crouched on its bipod."
        WeaponClass.SNIPER -> "Long-range rifles: wild from the hip. Aim, hold still, and the round goes where the crosshair is."
        WeaponClass.SHOTGUN -> "A cloud of pellets each shot: devastating close, nothing past its reach."
        WeaponClass.MELEE -> "Silent. From behind, or on someone who hasn't seen you, one strike kills. No ammo, no reload."
    }

    /** One line on each gun: what makes it itself. */
    val about: Map<String, String> = mapOf(
        "VIPER_9" to "The standard 9mm pistol: twelve rounds, mild kick, takes a suppressor.",
        "MAMBA_45" to "A heavy .45 pistol: fewer, harder-hitting rounds and more kick.",
        "RATTLER_MP" to "A machine pistol: a sidearm that sprays. No rail for a sight.",
        "FANG" to "A fighting knife: quick, silent, short reach.",
        "MACHETE" to "Slower than the knife, but longer reach and it hits harder.",
        "HORNET_MX" to "A compact 9mm SMG: very fast, very easy to handle. Too short for a scope.",
        "WASP_45" to "A .45 SMG: slower, harder-hitting rounds than the Hornet.",
        "SPECTER_V" to "The fastest SMG here, with almost no kick.",
        "WARDEN_PDW" to "A 5.7 PDW with a fifty-round top magazine: its rounds go through doors. Slow to reload.",
        "KESTREL_AR" to "The standard 5.56 rifle: steady, light rounds, full auto.",
        "TALON_7" to "A heavy 7.62 battle rifle: hits hard, bursts or single shots only. Has its own angled grip.",
        "ORCA_556" to "A bullpup 5.56: accurate and steady, slower to reload.",
        "VALKYRIE_762" to "A 7.62 rifle on full auto: hits hard, kicks hard.",
        "ANVIL_60" to "A 7.62 belt-fed LMG: a hundred rounds and a built-in bipod.",
        "BRUTE_249" to "A 5.56 LMG: lighter rounds, a 150-round box and a high rate of fire.",
        "HALCYON_338" to "A bolt-action .338 with its own scope: one body hit drops a man at close and medium range.",
        "WRAITH_DMR" to "A semi-auto marksman rifle: quick follow-up shots. No scope unless you fit one.",
        "LANCE_50" to "A .50 anti-materiel rifle: kills anyone, punches through nearly anything, everyone hears it.",
        "BREAKER_12" to "A pump shotgun: eight pellets a shell, loads shell by shell.",
        "MAUL_8" to "A wooden pump gun: seven pellets, short reach, takes only a choke.",
        "RAMPART_AUTO" to "A semi-auto shotgun from a box magazine: fast follow-ups, a whole magazine to reload.",
        "COACH_SXS" to "A side-by-side double: two fast barrels, ten pellets each, then two shells to load.",
    )

    /** How each part works, in a little more detail than its label. */
    fun how(a: Attachment): String = when (a) {
        Attachment.RED_DOT -> "A dot sight. Aiming down sights is 15% tighter and zooms in a little. Best close to medium."
        Attachment.SCOPE_2X -> "A 2.5× magnified optic. Aiming is 30% tighter and the view zooms further in."
        Attachment.SCOPE_8X -> "A high-power scope: aiming shows the full scope view and the view opens out far. For long shots."
        Attachment.SUPPRESSOR -> "Traps the muzzle blast: the shot is heard ${SUPPRESSED_NOISE.roundToInt()} m away, not across the compound. Damage starts to drop 15% sooner."
        Attachment.COMPENSATOR -> "Vents gas to fight the muzzle climb: each shot throws your aim off 30% less, so bursts stay tight."
        Attachment.CHOKE -> "Narrows a shotgun's barrel: the pellets spread 35% less and keep their damage 20% further."
        Attachment.EXTENDED_MAG -> "More rounds before you reload (half again, or two more shells), but changing it is 15% slower."
        Attachment.FAST_MAG -> "A magazine made for quick changes: reloads take 30% less time."
        Attachment.VERTICAL_GRIP -> "A front grip to hold the gun down: each shot kicks 25% less."
        Attachment.LASER -> "A beam where the barrel points: firing from the hip spreads 30% less. No help when aiming."
        Attachment.BIPOD -> "Legs under the barrel: crouched or prone, the kick drops to 40%."
    }

    /** The basics of shooting in this game, for the rack's BASICS page. */
    val basics: List<Pair<String, String>> = listOf(
        "HIP AND AIM" to "Push the aim stick a little to aim; push it to the edge to fire. Aiming tightens the spread a lot; firing without aiming (from the hip) is wild with long guns.",
        "HOLD STILL" to "Standing still while you aim steadies the gun over a second. Walking, running or turning hard throws it off.",
        "RECOIL" to "Every shot kicks the aim open a little more. Short bursts or single shots stay tight; let go for a moment and it settles.",
        "RANGE" to "Each round does full damage out to a distance, then less and less. Shotgun pellets stop dead at their reach.",
        "WHERE IT HITS" to "A head hit does double; arms and legs three quarters, and they wound. Body armour soaks hits anywhere but the head.",
        "THROUGH COVER" to "Pistol rounds stop at a door. Rifle rounds go through doors and crates; heavy rounds through thin walls; the .50 through nearly anything.",
        "NOISE" to "Every shot is heard so far: guards in earshot come to look. A suppressor keeps it to a few metres.",
        "FIRE MODES" to "Automatic guns switch between auto, burst and single with the mode button. Single and burst fire when you lift your thumb.",
    )

    /** Damage of one shot (all pellets landing) at [m] metres; 0 past the round's reach. */
    fun shotDamage(s: WeaponSpec, m: Float): Float =
        if (m > s.reach) 0f else Damage.at(s.damage, m) * s.pellets

    /** Shots to drop a 100-health target at [m] metres, to the body or the head; null if it can't reach. */
    fun shotsToDrop(s: WeaponSpec, m: Float, head: Boolean): Int? {
        val d = shotDamage(s, m) * (if (head) HitZone.HEAD.mul else 1f)
        return if (d <= 0f) null else ceil(100f / d - 1e-4f).toInt().coerceAtLeast(1)
    }

    /** Rounds a minute. */
    fun rpm(s: WeaponSpec) = (60f / s.interval).roundToInt()

    /** A number the rack compares before and after a part goes on. */
    class Figure(val label: String, val value: Float, val unit: String, val higherIsBetter: Boolean, val decimals: Int = 0) {
        fun show(v: Float = value) = (if (decimals == 0) v.roundToInt().toString() else ((v * 10f).roundToInt() / 10f).toString()) + unit
    }

    /** The gun's numbers, in the order the rack lists them. */
    fun figures(s: WeaponSpec): List<Figure> = if (s.melee) listOf(
        Figure("DAMAGE", s.damage.base, "", true),
        Figure("REACH", s.range, " m", true, 1),
        Figure("STRIKES / MIN", 60f / s.interval, "", true),
        Figure("HEARD AT", s.noise, " m", false, 1),
    ) else listOf(
        Figure("DAMAGE / HIT", s.damage.base * s.pellets, if (s.pellets > 1) " (${s.pellets} pellets)" else "", true),
        Figure("ROUNDS / MIN", 60f / s.interval, "", true),
        Figure("FULL DAMAGE TO", s.damage.falloffStart, " m", true),
        Figure("LOWEST BY", s.damage.falloffEnd, " m", true),
        Figure("HIP SPREAD", deg(s.spread * s.hipSpread), "°", false, 1),
        Figure("AIMED SPREAD", deg(s.spread * s.adsSpread), "°", false, 1),
        Figure("KICK / SHOT", deg(s.kick), "°", false, 1),
        Figure("MAGAZINE", s.magSize.toFloat(), "", true),
        Figure("RELOAD", s.reloadTime, if (s.perShell) " s/shell" else " s", false, 1),
        Figure("FROM EMPTY", s.emptyReloadTime, " s", false, 1),
        Figure("HEARD AT", s.noise, " m", false, 1),
        Figure("MOVE SPEED", s.moveMul * 100f, "%", true),
    )

    /** What fitting (or taking off) [a] would change on [b]: label, before, after, better or not. */
    fun changes(b: Build, a: Attachment): List<Triple<Figure, Figure, Boolean>> {
        val before = figures(b.spec)
        val after = figures(b.toggle(a).spec)
        return before.zip(after).filter { (x, y) -> kotlin.math.abs(x.value - y.value) > 0.01f }
            .map { (x, y) -> Triple(x, y, (y.value > x.value) == x.higherIsBetter) } +
            extras(b.spec, b.toggle(a).spec)
    }

    /** Changes that aren't a number: the scope view, the bipod, the zoom. */
    private fun extras(x: WeaponSpec, y: WeaponSpec): List<Triple<Figure, Figure, Boolean>> {
        val out = ArrayList<Triple<Figure, Figure, Boolean>>()
        if (x.adsZoom != y.adsZoom) out += Triple(Figure("AIM ZOOM", 1f / x.adsZoom, "×", true, 1), Figure("AIM ZOOM", 1f / y.adsZoom, "×", true, 1), y.adsZoom < x.adsZoom)
        if (x.bipod != y.bipod) out += Triple(Figure("BIPOD", if (x.bipod) 1f else 0f, "", true), Figure("BIPOD", if (y.bipod) 1f else 0f, "", true), y.bipod)
        return out
    }

    private fun deg(r: Float) = r * 180f / kotlin.math.PI.toFloat()
}
