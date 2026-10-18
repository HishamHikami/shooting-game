package com.breachline.game.gfx

import com.breachline.game.core.Attachment

/**
 * A generated weapon model (assets/models, made with Higgsfield and converted by tools/glb2blm.py) and
 * where things sit on it. Every model points its muzzle along -Z with +Y up. Positions are fractions of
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
        "HORNET_MX" to GunModel("models/hornet_mx.blm", 0.33f, 0.3f, 0.8f, 0.33f, 0.97f, 0.12f, 0.66f),
        "KESTREL_AR" to GunModel("models/kestrel_ar.blm", 0.62f, 0.35f, 0.88f, 0.48f, 0.97f, 0.25f, 0.75f),
        "TALON_7" to GunModel("models/talon_7.blm", 0.66f, 0.38f, 0.8f, 0.55f, 0.93f, 0.25f, 0.7f),
        "WASP_45" to GunModel("models/wasp_45.blm", 0.73f, 0.35f, 0.78f, 0.5f, 0.93f, 0.3f, 0.7f),
        "ANVIL_60" to GunModel("models/anvil_60.blm", 0.7f, 0.3f, 0.72f, 0.65f, 0.82f, 0.35f, 0.65f, opticY = 0.9f, bipod = true),
        "HALCYON_338" to GunModel("models/halcyon_338.blm", 0.62f, 0.3f, 0.6f, 0.6f, 0.75f, 0.35f, 0.58f, opticY = 0.88f),
        "BREAKER_12" to GunModel("models/breaker_12.blm", 0.68f, 0.55f, 0.88f, 0.4f, 0.98f, 0.25f, 0.75f),
        "MAUL_8" to GunModel("models/maul_8.blm", 0.68f, 0.55f, 0.9f, 0.4f, 0.98f, 0.25f, 0.72f),
        "VIPER_9" to GunModel("models/viper_9.blm", 0.78f, 0.35f, 0.85f, 0.5f, 1f, 0.3f, 0.6f),
        "FANG" to GunModel("models/fang.blm", 0.8f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f, 0.5f),
    )

    /** Attachments that have their own model (the rest use built-in shapes). */
    val attachments: Map<Attachment, String> = mapOf(
        Attachment.SUPPRESSOR to "models/suppressor.blm",
        Attachment.SCOPE_2X to "models/scope_2x.blm",
        Attachment.SCOPE_8X to "models/scope_8x.blm",
    )

    /** Height of each optic's line of sight, as a fraction of the model's height (the mount is underneath). */
    val opticAxis: Map<Attachment, Float> = mapOf(Attachment.SCOPE_2X to 0.45f, Attachment.SCOPE_8X to 0.55f)

    const val FRAG = "models/frag.blm"
    const val CANISTER = "models/canister.blm"
}
