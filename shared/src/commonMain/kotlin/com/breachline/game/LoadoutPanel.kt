package com.breachline.game

import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Color
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.siegeline.gfx.MotionEvent
import com.breachline.game.core.AttachSlot
import com.breachline.game.core.Attachment
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Loadout
import com.breachline.game.core.SoundId
import com.breachline.game.core.Tactical
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.WeaponSpec
import com.breachline.game.core.accepts
import com.breachline.game.core.rad
import com.breachline.game.core.with
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The loadout screen, laid out for a portrait phone. Four slots at the top (primary, secondary, two
 * tacticals); for a weapon slot, the weapons below as pictures, and the one tapped large with two
 * buttons, EQUIP and CUSTOMIZE, and its stats. CUSTOMIZE opens the weapon's own page where attachments
 * are fitted, one slot at a time, on a picture of the gun. Every weapon keeps its own attachments.
 */
class LoadoutPanel(
    private val settings: Settings,
    private val baseDensity: Float,
    private val pictures: WeaponPictures,
    /** Plays a menu or armoury sound. */
    private val sound: (SoundId) -> Unit = {},
) {
    /** dp → pixels for this screen, shrunk to fit small screens. */
    private var density = baseDensity
    var loadout: Loadout = Loadout.decode(settings.loadout)
        private set

    private enum class Slot(val label: String) { PRIMARY("PRIMARY"), SECONDARY("SECONDARY"), TACTICAL1("TACTICAL 1"), TACTICAL2("TACTICAL 2") }
    private enum class Page { LOADOUT, CUSTOMIZE }

    private var page = Page.LOADOUT
    private var slot = Slot.PRIMARY
    /** The class tab shown for primaries. */
    private var viewClass = loadout.primary.weapon.cls
    /** The weapon shown large on the loadout page, and the one being customized. */
    private var viewed: WeaponSpec = loadout.primary.weapon
    /** On the customize page: the attachment slot being changed. */
    private var attachSlot = AttachSlot.OPTIC
    /** The last thing tapped, to say what it does. */
    private var note: String? = null
    /** Every weapon's attachments, equipped or not. */
    private val builds = HashMap<String, Build>()

    /** Something tappable drawn this frame. */
    private class Hit(val box: RectF, val action: () -> Unit)
    private val hits = ArrayList<Hit>()
    private val done = RectF()
    private val reset = RectF()

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.05f
    }
    private val gold = 0xFFE8C547.toInt()

    init { reload() }

    fun reload() {
        loadout = Loadout.decode(settings.loadout)
        builds.clear()
        settings.builds.split(';').mapNotNull { Build.decode(it) }.forEach { builds[it.weapon.id] = it }
        builds[loadout.primary.weapon.id] = loadout.primary
        builds[loadout.secondary.weapon.id] = loadout.secondary
        viewClass = loadout.primary.weapon.cls
        viewed = equipped(slot == Slot.SECONDARY).weapon
        page = Page.LOADOUT
    }

    /** Back from customizing to the loadout page; false when already there. */
    fun back(): Boolean {
        if (page != Page.CUSTOMIZE) return false
        page = Page.LOADOUT
        note = null
        return true
    }

    private fun save() {
        settings.loadout = loadout.encode()
        settings.builds = builds.values.joinToString(";") { it.encode() }
        settings.save()
    }

    private fun equipped(secondary: Boolean) = if (secondary) loadout.secondary else loadout.primary
    private fun isEquipped(w: WeaponSpec) = loadout.primary.weapon.id == w.id || loadout.secondary.weapon.id == w.id
    private fun buildOf(w: WeaponSpec) = builds[w.id] ?: Build.default(w)

    private fun equip(w: WeaponSpec) {
        // Equipping racks the gun (a blade just gets handled).
        sound(if (w.melee) SoundId.GUN_HANDLE else SoundId.GUN_RACK)
        val b = buildOf(w)
        loadout = if (w in Arsenal.secondaries) loadout.copy(secondary = b) else loadout.copy(primary = b)
        note = "${w.name} equipped"
        save()
    }

    /** Changes a weapon's attachments (and the loadout too, if it's the one equipped). */
    private fun setBuild(b: Build) {
        builds[b.weapon.id] = b
        if (loadout.primary.weapon.id == b.weapon.id) loadout = loadout.copy(primary = b)
        if (loadout.secondary.weapon.id == b.weapon.id) loadout = loadout.copy(secondary = b)
        save()
    }

    private fun slotsFor(w: WeaponSpec) = AttachSlot.values().filter { s -> Attachment.values().any { it.slot == s && w.accepts(it) } }

    /** Shows [w] large on the loadout page (and its class or slot), or opens its customize page. */
    fun show(w: WeaponSpec, customizing: Boolean = false) {
        slot = if (w in Arsenal.secondaries) Slot.SECONDARY else Slot.PRIMARY
        if (slot == Slot.PRIMARY) viewClass = w.cls
        viewed = w
        if (customizing) customize(w) else page = Page.LOADOUT
    }

    private fun customize(w: WeaponSpec) {
        viewed = w
        page = Page.CUSTOMIZE
        attachSlot = slotsFor(w).firstOrNull() ?: AttachSlot.OPTIC
        note = null
    }

    // ---------------------------------------------------------------- drawing

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float) {
        // Laid out for a portrait phone about 390 dp wide; smaller screens shrink it to fit.
        density = baseDensity * min(1f, min(w / (390f * baseDensity), h / (760f * baseDensity)))
        hits.clear()
        p.color = 0xF2080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        if (page == Page.CUSTOMIZE) drawCustomize(c, w, h, topInset) else drawLoadout(c, w, h, topInset)
    }

    private fun footer(c: Canvas, w: Float, h: Float, left: String, leftMain: Boolean, leftDim: Boolean, right: String, rightMain: Boolean): Float {
        val d = density
        val y = h - 58f * d
        val bw = (w - 3f * 16f * d) / 2f
        reset.set(16f * d, y, 16f * d + bw, y + 40f * d)
        done.set(reset.right + 16f * d, y, reset.right + 16f * d + bw, y + 40f * d)
        button(c, reset, left, leftMain, dim = leftDim)
        button(c, done, right, rightMain)
        note?.let {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11f * d
            text.color = 0xCCFFFFFF.toInt()
            c.drawFitted(it, w / 2f, y - 10f * d, w - 32f * d, text)
        }
        return y - 26f * d
    }

    private fun drawLoadout(c: Canvas, w: Float, h: Float, topInset: Float) {
        val d = density
        val left = 16f * d
        val top = topInset + 36f * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 22f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("LOADOUT", left, top, text)
        text.textSize = 11f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("Saved for every mission. Tap a slot, then a weapon.", left, top + 18f * d, w - 2f * left, text)

        // The four slots, two by two.
        var y = top + 30f * d
        val cardW = (w - 2f * left - 8f * d) / 2f
        val cardH = 56f * d
        for ((k, s) in Slot.values().withIndex()) {
            val bx = left + (k % 2) * (cardW + 8f * d)
            val by = y + (k / 2) * (cardH + 8f * d)
            val box = RectF(bx, by, bx + cardW, by + cardH)
            p.color = if (s == slot) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 10f * d, 10f * d, p)
            if (s == slot) stroke(c, box, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText(s.label, box.left + 10f * d, box.top + 15f * d, text)
            val (title, sub2) = when (s) {
                Slot.PRIMARY -> loadout.primary.weapon.name to attachList(loadout.primary)
                Slot.SECONDARY -> loadout.secondary.weapon.name to attachList(loadout.secondary)
                Slot.TACTICAL1 -> loadout.tactical1.label to "×2"
                Slot.TACTICAL2 -> loadout.tactical2.label to "×2"
            }
            text.textSize = 15f * d
            text.color = Color.WHITE
            c.drawFitted(title, box.left + 10f * d, box.top + 33f * d, box.width() - 20f * d, text)
            text.textSize = 9.5f * d
            text.color = gold
            c.drawFitted(sub2, box.left + 10f * d, box.top + 47f * d, box.width() - 20f * d, text)
            hits.add(Hit(box) {
                sound(SoundId.UI_CLICK)
                slot = s; note = null
                if (s == Slot.PRIMARY || s == Slot.SECONDARY) {
                    viewed = equipped(s == Slot.SECONDARY).weapon
                    if (s == Slot.PRIMARY) viewClass = viewed.cls
                }
            })
        }
        y += 2f * (cardH + 8f * d) + 6f * d

        val bottom = footer(c, w, h, "DEFAULT", false, false, "DONE", true)
        when (slot) {
            Slot.PRIMARY -> drawArmory(c, left, y, w - 2f * left, bottom, primary = true)
            Slot.SECONDARY -> drawArmory(c, left, y, w - 2f * left, bottom, primary = false)
            Slot.TACTICAL1, Slot.TACTICAL2 -> drawTacticals(c, left, y, w - 2f * left)
        }
    }

    /** Weapon pictures to choose from, and the one tapped large with EQUIP and CUSTOMIZE, then its stats. */
    private fun drawArmory(c: Canvas, x0: Float, y0: Float, w: Float, bottom: Float, primary: Boolean) {
        val d = density
        var y = y0
        if (primary) {
            // Class tabs, wrapping onto a second row if they don't fit.
            var x = x0
            text.textSize = 11.5f * d
            for ((cls, list) in Arsenal.primaries) {
                val label = cls.label.uppercase()
                val tw = text.measureText(label) + 24f * d
                if (x + tw > x0 + w) { x = x0; y += 32f * d }
                val box = RectF(x, y, x + tw, y + 26f * d)
                chip(c, box, label, cls == viewClass, cls == loadout.primary.weapon.cls)
                hits.add(Hit(box) { sound(SoundId.UI_CLICK); viewClass = cls; viewed = list.firstOrNull { isEquipped(it) } ?: list.first(); note = null })
                x += tw + 6f * d
            }
            y += 34f * d
        }

        // The weapons, as pictures, two to a row.
        val weapons = if (primary) Arsenal.primaries.first { it.first == viewClass }.second else Arsenal.secondaries
        if (viewed !in weapons) viewed = weapons.firstOrNull { isEquipped(it) } ?: weapons.first()
        val cardW = (w - 8f * d) / 2f
        val cardH = 62f * d
        for ((k, wpn) in weapons.withIndex()) {
            val bx = x0 + (k % 2) * (cardW + 8f * d)
            val by = y + (k / 2) * (cardH + 8f * d)
            val box = RectF(bx, by, bx + cardW, by + cardH)
            val sel = viewed.id == wpn.id
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            if (sel) stroke(c, box, gold)
            pictures.draw(c, buildOf(wpn), RectF(box.left + 8f * d, box.top + 6f * d, box.right - 8f * d, box.bottom - 20f * d))
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11f * d
            text.color = Color.WHITE
            val equippedHere = equipped(!primary).weapon.id == wpn.id
            c.drawFitted(wpn.name, box.left + 8f * d, box.bottom - 7f * d, box.width() - (if (equippedHere) 28f else 16f) * d, text)
            if (equippedHere) {
                text.textAlign = Paint.Align.RIGHT
                text.color = gold
                c.drawText("✓", box.right - 8f * d, box.bottom - 7f * d, text)
            }
            hits.add(Hit(box) { if (viewed.id != wpn.id) sound(SoundId.GUN_HANDLE); viewed = wpn; note = null })
        }
        y += ((weapons.size + 1) / 2) * (cardH + 8f * d) + 4f * d

        // The weapon tapped, large: name, picture, EQUIP and CUSTOMIZE, then its stats.
        val panel = RectF(x0, y, x0 + w, bottom)
        p.color = 0x16FFFFFF
        c.drawRoundRect(panel, 10f * d, 10f * d, p)
        val build = buildOf(viewed)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 15f * d
        text.color = Color.WHITE
        c.drawFitted(viewed.name, panel.left + 12f * d, panel.top + 22f * d, w - 24f * d, text)
        text.textSize = 9.5f * d
        text.color = 0x99FFFFFF.toInt()
        c.drawFitted("${viewed.cls.label} · ${blurb(viewed)}", panel.left + 12f * d, panel.top + 36f * d, w - 24f * d, text)
        val statsH = 7 * 17f * d + 40f * d
        val btnH = 34f * d
        val picBottom = max(panel.top + 80f * d, panel.bottom - statsH - btnH - 20f * d)
        val pic = RectF(panel.left + 20f * d, panel.top + 44f * d, panel.right - 20f * d, picBottom)
        if (!pictures.draw(c, build, pic)) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11f * d
            text.color = 0x66FFFFFF
            c.drawText(viewed.name, pic.centerX(), pic.centerY(), text)
        }
        val by = pic.bottom + 8f * d
        val bw = (w - 34f * d) / 2f
        val equipBox = RectF(panel.left + 12f * d, by, panel.left + 12f * d + bw, by + btnH)
        val on = equipped(!primary).weapon.id == viewed.id
        button(c, equipBox, if (on) "EQUIPPED ✓" else "EQUIP", !on, dim = on)
        if (!on) hits.add(Hit(equipBox) { equip(viewed) })
        if (!viewed.melee) {
            val custBox = RectF(equipBox.right + 10f * d, by, equipBox.right + 10f * d + bw, by + btnH)
            button(c, custBox, "CUSTOMIZE  ›", false)
            hits.add(Hit(custBox) { sound(SoundId.GUN_HANDLE); customize(viewed) })
        }
        drawStats(c, panel.left + 12f * d, by + btnH + 12f * d, w - 24f * d, build.spec, viewed)
    }

    /** One weapon's own page: its picture with the attachments on, the slots, the choices, and stats. */
    private fun drawCustomize(c: Canvas, w: Float, h: Float, topInset: Float) {
        val d = density
        val left = 16f * d
        val top = topInset + 36f * d
        val wpn = viewed
        val build = buildOf(wpn)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawFitted("CUSTOMIZE · ${wpn.name}", left, top, w - 2f * left, text)
        text.textSize = 11f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("${wpn.cls.label} · ${blurb(wpn)}", left, top + 18f * d, w - 2f * left, text)

        val on = isEquipped(wpn)
        val bottom = footer(c, w, h, if (on) "EQUIPPED ✓" else "EQUIP", !on, on, "‹  BACK", false)

        // The gun, with what's fitted.
        val picBox = RectF(left, top + 30f * d, w - left, top + 30f * d + 140f * d)
        p.color = 0x12FFFFFF
        c.drawRoundRect(picBox, 10f * d, 10f * d, p)
        pictures.draw(c, build, RectF(picBox.left + 18f * d, picBox.top + 12f * d, picBox.right - 18f * d, picBox.bottom - 12f * d))

        // Attachment slots as tabs.
        val slots = slotsFor(wpn)
        var y = picBox.bottom + 10f * d
        val tabW = (w - 2f * left - 6f * d * (slots.size - 1)) / slots.size.coerceAtLeast(1)
        for ((k, s) in slots.withIndex()) {
            val box = RectF(left + k * (tabW + 6f * d), y, left + k * (tabW + 6f * d) + tabW, y + 46f * d)
            val sel = s == attachSlot
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 9f * d, 9f * d, p)
            if (sel) stroke(c, box, gold)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 9f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawFitted(s.label, box.centerX(), box.top + 16f * d, box.width() - 8f * d, text)
            val fitted = build.attachments.firstOrNull { it.slot == s }
            text.textSize = 11f * d
            text.color = if (fitted != null) Color.WHITE else 0x66FFFFFF
            c.drawFitted(fitted?.label ?: "NONE", box.centerX(), box.top + 34f * d, box.width() - 8f * d, text)
            hits.add(Hit(box) { sound(SoundId.UI_CLICK); attachSlot = s; note = null })
        }
        y += 56f * d

        // The choices for the selected slot.
        val options = listOf<Attachment?>(null) + Attachment.values().filter { it.slot == attachSlot && wpn.accepts(it) }
        val current = build.attachments.firstOrNull { it.slot == attachSlot }
        val gap = 8f * d
        val ow = (w - 2f * left - gap) / 2f
        val oh = 52f * d
        for ((i, a) in options.withIndex()) {
            val bx = left + (i % 2) * (ow + gap)
            val by = y + (i / 2) * (oh + gap * 0.75f)
            val box = RectF(bx, by, bx + ow, by + oh)
            val sel = a == current
            p.color = if (sel) gold else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            // A picture of the part on the left of its card.
            val thumb = RectF(box.left + 6f * d, box.top + 5f * d, box.left + 44f * d, box.bottom - 5f * d)
            val tx = if (a != null && pictures.drawAttachment(c, a, thumb)) thumb.right + 6f * d else box.left + 10f * d
            text.textAlign = Paint.Align.LEFT
            text.textSize = 12.5f * d
            text.color = if (sel) 0xFF101010.toInt() else Color.WHITE
            c.drawFitted(a?.label ?: "NONE", tx, box.top + oh * 0.42f, box.right - tx - 8f * d, text)
            text.textSize = 9f * d
            text.color = if (sel) 0xCC101010.toInt() else 0x99FFFFFF.toInt()
            c.drawFitted(a?.note ?: "Nothing fitted", tx, box.top + oh * 0.75f, box.right - tx - 8f * d, text)
            hits.add(Hit(box) {
                // Each kind of part makes its own noise going on: optics slide onto the rail and clamp,
                // muzzle parts screw on, magazines seat, underbarrel parts clamp; taking one off unclips.
                if (a == null) {
                    if (current != null) sound(SoundId.ATTACH_REMOVE)
                    setBuild(Build(wpn, build.attachments.filter { it.slot != attachSlot }))
                } else if (current != a) {
                    sound(when (a.slot) {
                        AttachSlot.OPTIC -> SoundId.ATTACH_RAIL
                        AttachSlot.MUZZLE -> SoundId.ATTACH_SCREW
                        AttachSlot.MAGAZINE -> SoundId.ATTACH_MAG
                        AttachSlot.UNDERBARREL -> SoundId.ATTACH_CLAMP
                    })
                    setBuild(build.toggle(a))
                }
                note = if (a == null) "${attachSlot.label}: nothing fitted" else "${a.label}: ${a.note}"
            })
        }
        y += ((options.size + 1) / 2) * (oh + gap * 0.75f) + 8f * d

        // Stats, if there's room.
        if (bottom - y > 7 * 17f * d) drawStats(c, left, y, w - 2f * left, build.spec, wpn)
    }

    private fun drawStats(c: Canvas, x: Float, y0: Float, w: Float, spec: WeaponSpec, base: WeaponSpec) {
        val d = density
        val rows = listOf(
            "DAMAGE" to { s: WeaponSpec -> min(1f, s.damage.base * (if (s.pellets > 1) s.pellets * 0.6f else 1f) / 105f) },
            "FIRE RATE" to { s: WeaponSpec -> if (s.melee) 0.4f else min(1f, 60f / s.interval / 800f) },
            "RANGE" to { s: WeaponSpec -> min(1f, s.damage.falloffEnd / 45f) },
            "ACCURACY" to { s: WeaponSpec -> if (s.melee) 1f else (1f - (s.spread * s.adsSpread) / rad(5f)).coerceIn(0.05f, 1f) },
            "CONTROL" to { s: WeaponSpec -> (1f - s.kick / rad(6.5f)).coerceIn(0.05f, 1f) },
            "MOBILITY" to { s: WeaponSpec -> ((s.moveMul - 0.75f) / 0.37f).coerceIn(0.05f, 1f) },
            "STEALTH" to { s: WeaponSpec -> (1f - s.noise / 24f).coerceIn(0.05f, 1f) },
        )
        var y = y0
        val baseSpec = base.with(emptyList())
        for ((label, f) in rows) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 9.5f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawFitted(label, x, y + 9f * d, 60f * d, text)
            val bx = x + 66f * d
            val bw = w - 66f * d
            val v = f(spec)
            val b = f(baseSpec)
            p.color = 0x30FFFFFF
            c.drawRect(bx, y + 3f * d, bx + bw, y + 9f * d, p)
            p.color = if (v > b + 0.01f) 0xFF8FD18F.toInt() else if (v < b - 0.01f) 0xFFFF8A6A.toInt() else gold
            c.drawRect(bx, y + 3f * d, bx + bw * v, y + 9f * d, p)
            p.color = Color.WHITE
            c.drawRect(bx + bw * b - 1f * d, y + 1f * d, bx + bw * b + 1f * d, y + 11f * d, p)
            y += 17f * d
        }
        text.textSize = 10f * d
        text.color = 0xCCFFFFFF.toInt()
        if (!spec.melee) {
            val modes = spec.modes.joinToString(" / ") { it.label }
            c.drawFitted("${spec.magSize} + ${spec.reserve} × ${spec.ammo.label} · $modes", x, y + 10f * d, w, text)
            c.drawFitted("Reload %.1f s · empty %.1f s".format(spec.reloadTime, spec.emptyReloadTime) +
                if (spec.perShell) " (per shell)" else "", x, y + 24f * d, w, text)
            if (spec.suppressed) { text.color = 0xFF8FD18F.toInt(); c.drawFitted("Suppressed: heard ${spec.noise.roundToInt()} m away", x, y + 38f * d, w, text) }
        } else {
            c.drawFitted("Silent kill from behind, or on anyone", x, y + 10f * d, w, text)
            c.drawFitted("who hasn't seen you. No reload.", x, y + 24f * d, w, text)
        }
    }

    private fun drawTacticals(c: Canvas, x0: Float, y0: Float, w: Float) {
        val d = density
        val current = if (slot == Slot.TACTICAL1) loadout.tactical1 else loadout.tactical2
        var y = y0
        for (t in Tactical.values()) {
            val box = RectF(x0, y, x0 + w, y + 46f * d)
            val sel = t == current
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            if (sel) stroke(c, box, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 15f * d
            text.color = Color.WHITE
            c.drawFitted(t.label, box.left + 12f * d, box.top + 20f * d, box.width() - 24f * d, text)
            text.textSize = 10.5f * d
            text.color = 0xAAFFFFFF.toInt()
            c.drawFitted(t.note, box.left + 12f * d, box.top + 36f * d, box.width() - 24f * d, text)
            hits.add(Hit(box) {
                sound(SoundId.TAC_PICK)
                loadout = if (slot == Slot.TACTICAL1) loadout.copy(tactical1 = t) else loadout.copy(tactical2 = t)
                note = "${t.label}: ${t.note}"
                save()
            })
            y += 54f * d
        }
    }

    private fun blurb(w: WeaponSpec) = when (w.cls) {
        WeaponClass.MELEE -> "silent, no ammo"
        else -> "${w.magSize} rds · ${w.ammo.label} · ${w.modes.joinToString("/") { it.label.lowercase() }}"
    }

    private fun attachList(b: Build) = if (b.attachments.isEmpty()) (if (b.weapon.cls == WeaponClass.MELEE) "melee" else "no attachments")
        else b.attachments.joinToString(" · ") { it.label }

    /** A button: gold for the main action, grey otherwise, faded when it does nothing. */
    private fun button(c: Canvas, box: RectF, label: String, main: Boolean, dim: Boolean = false) {
        val d = density
        p.color = if (main) gold else if (dim) 0x18FFFFFF else 0x30FFFFFF
        c.drawRoundRect(box, 10f * d, 10f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 13f * d
        text.color = if (main) 0xFF101010.toInt() else if (dim) 0x99FFFFFF.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 5f * d, box.width() - 12f * d, text)
    }

    private fun chip(c: Canvas, box: RectF, label: String, selected: Boolean, marked: Boolean) {
        val d = density
        p.color = if (selected) gold else 0x26FFFFFF
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, p)
        if (marked && !selected) stroke(c, box, gold)
        text.textAlign = Paint.Align.CENTER
        text.color = if (selected) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + text.textSize * 0.35f, box.width() - 10f * d, text)
        p.style = Paint.Style.FILL
    }

    private fun stroke(c: Canvas, box: RectF, color: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * density
        p.color = color
        c.drawRoundRect(box, min(10f * density, box.height() / 2f), min(10f * density, box.height() / 2f), p)
        p.style = Paint.Style.FILL
    }

    /** Returns true when the player closes the screen. */
    fun onTouch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return false
        val x = e.x
        val y = e.y
        if (page == Page.LOADOUT) {
            if (done.contains(x, y)) { sound(SoundId.UI_CONFIRM); save(); return true }
            if (reset.contains(x, y)) {
                sound(SoundId.UI_BACK)
                loadout = Loadout.DEFAULT
                builds[loadout.primary.weapon.id] = loadout.primary
                builds[loadout.secondary.weapon.id] = loadout.secondary
                viewClass = loadout.primary.weapon.cls
                viewed = equipped(slot == Slot.SECONDARY).weapon
                note = null
                save()
                return false
            }
        } else {
            if (done.contains(x, y)) { sound(SoundId.UI_BACK); back(); return false }
            if (reset.contains(x, y)) { if (!isEquipped(viewed)) equip(viewed); return false }
        }
        hits.lastOrNull { it.box.contains(x, y) }?.action?.invoke()
        return false
    }
}
