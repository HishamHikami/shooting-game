package com.breachline.game.gfx

import com.breachline.game.core.Attachment

/**
 * A weapon's picture (assets/weapons; rendered from a generated 3D model, or generated directly as an
 * image with Higgsfield) and where things sit on it. Every model points its muzzle along -Z with +Y up. Positions are fractions of
 * its bounding box: along Z, 0 = muzzle end and 1 = back end; along Y, 0 = bottom and 1 = top.
 */
class GunModel(
    val file: String,
    /** The pistol grip, where the right hand holds it. */
    val gripZ: Float, val gripY: Float,
    /** Height of the bore at the muzzle. */
    val barrelY: Float,
    /** The top rail, where optics sit, and its height. */
    val railZ: Float, val railY: Float,
    /** The fore-end, where the left hand (and grips, lasers, bipods) go. */
    val foreZ: Float, val foreY: Float,
    /** A scope built into the model (the sniper rifle): the height of its axis; optics aren't added on top. */
    val opticY: Float = -1f,
    /** The model has its own bipod, so the bipod attachment isn't drawn again. */
    val bipod: Boolean = false,
)

object GunModels {
    /** Weapon id → model. Weapons not listed here use the built-in shapes. */
    val weapons: Map<String, GunModel> = mapOf(
        "HORNET_MX" to GunModel("models/hornet_mx.blm", 0.33f, 0.3f, 0.8f, 0.33f, 0.97f, 0.02f, 0.66f),
        "KESTREL_AR" to GunModel("models/kestrel_ar.blm", 0.62f, 0.35f, 0.88f, 0.48f, 0.97f, 0.25f, 0.75f),
        "TALON_7" to GunModel("models/talon_7.blm", 0.66f, 0.38f, 0.8f, 0.55f, 0.93f, 0.25f, 0.7f),
        "WASP_45" to GunModel("models/wasp_45.blm", 0.73f, 0.35f, 0.78f, 0.5f, 0.93f, 0.3f, 0.7f),
        "ANVIL_60" to GunModel("models/anvil_60.blm", 0.7f, 0.3f, 0.72f, 0.65f, 0.82f, 0.35f, 0.65f, opticY = 0.9f, bipod = true),
        "HALCYON_338" to GunModel("models/halcyon_338.blm", 0.62f, 0.3f, 0.6f, 0.6f, 0.75f, 0.35f, 0.58f, opticY = 0.88f),
        "BREAKER_12" to GunModel("models/breaker_12.blm", 0.68f, 0.55f, 0.88f, 0.4f, 0.98f, 0.25f, 0.75f),
        "MAUL_8" to GunModel("models/maul_8.blm", 0.68f, 0.55f, 0.9f, 0.4f, 0.98f, 0.25f, 0.72f),
        "VIPER_9" to GunModel("models/viper_9.blm", 0.78f, 0.35f, 0.85f, 0.5f, 1f, 0.3f, 0.6f),
        "FANG" to GunModel("models/fang.blm", 0.8f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f, 0.5f),
        // Generated as pictures (Higgsfield), not models: only the picture and where things sit on it.
        "MAMBA_45" to GunModel("mamba_45", 0.75f, 0.35f, 0.82f, 0.62f, 0.95f, 0.22f, 0.65f),
        "RATTLER_MP" to GunModel("rattler_mp", 0.6f, 0.4f, 0.8f, 0.5f, 0.95f, 0.25f, 0.7f),
        "MACHETE" to GunModel("machete", 0.85f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f, 0.5f),
        "SPECTER_V" to GunModel("specter_v", 0.55f, 0.4f, 0.8f, 0.45f, 0.95f, 0.15f, 0.7f),
        "WARDEN_PDW" to GunModel("warden_pdw", 0.55f, 0.35f, 0.75f, 0.6f, 0.95f, 0.22f, 0.65f, opticY = 0.9f),
        "ORCA_556" to GunModel("orca_556", 0.55f, 0.4f, 0.8f, 0.4f, 0.95f, 0.18f, 0.7f),
        "VALKYRIE_762" to GunModel("valkyrie_762", 0.6f, 0.4f, 0.85f, 0.5f, 0.92f, 0.3f, 0.75f),
        "BRUTE_249" to GunModel("brute_249", 0.7f, 0.35f, 0.8f, 0.55f, 0.92f, 0.3f, 0.7f, bipod = true),
        "WRAITH_DMR" to GunModel("wraith_dmr", 0.68f, 0.35f, 0.85f, 0.6f, 0.95f, 0.3f, 0.75f),
        "LANCE_50" to GunModel("lance_50", 0.7f, 0.35f, 0.75f, 0.6f, 0.9f, 0.3f, 0.65f, opticY = 0.9f, bipod = true),
        "RAMPART_AUTO" to GunModel("rampart_auto", 0.7f, 0.4f, 0.85f, 0.6f, 0.95f, 0.3f, 0.75f),
        "COACH_SXS" to GunModel("coach_sxs", 0.65f, 0.45f, 0.85f, 0.6f, 0.95f, 0.3f, 0.75f),
    )

    /** Attachments that have their own model (the rest use built-in shapes). */
    val attachments: Map<Attachment, String> = mapOf(
        Attachment.SUPPRESSOR to "models/suppressor.blm",
        Attachment.SCOPE_2X to "models/scope_2x.blm",
        Attachment.SCOPE_8X to "models/scope_8x.blm",
        Attachment.RED_DOT to "red_dot",
        Attachment.COMPENSATOR to "compensator",
        Attachment.CHOKE to "choke",
        Attachment.EXTENDED_MAG to "extended_mag",
        Attachment.FAST_MAG to "fast_mag",
        Attachment.VERTICAL_GRIP to "vertical_grip",
        Attachment.LASER to "laser",
        Attachment.BIPOD to "bipod",
    )

    /** Height of each optic's line of sight, as a fraction of the model's height (the mount is underneath). */
    val opticAxis: Map<Attachment, Float> = mapOf(Attachment.SCOPE_2X to 0.45f, Attachment.SCOPE_8X to 0.55f)

    const val FRAG = "models/frag.blm"
    const val CANISTER = "models/canister.blm"
}
