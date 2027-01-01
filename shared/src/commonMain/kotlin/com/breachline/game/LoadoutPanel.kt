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
    /** Where the finishing button is (for the tests). */
    internal val doneButton get() = done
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
    /** What the finishing button says: DONE, or DEPLOY when starting a new career. */
    var doneLabel = "DONE"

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

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF) {
        // Laid out for a phone held sideways, about 720 x 350 dp; smaller screens shrink it to fit.
        density = baseDensity * min(1f, min(safe.width() / (720f * baseDensity), safe.height() / (350f * baseDensity)))
        hits.clear()
        p.color = 0xF2080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        if (page == Page.CUSTOMIZE) drawCustomize(c, safe) else drawLoadout(c, safe)
    }

    /** The two buttons side by side in [box], with any note just above them. */
    private fun footer(c: Canvas, box: RectF, left: String, leftMain: Boolean, leftDim: Boolean, right: String, rightMain: Boolean) {
        val d = density
        val gap = 10f * d
        val bw = (box.width() - gap) / 2f
        reset.set(box.left, box.bottom - 40f * d, box.left + bw, box.bottom)
        done.set(reset.right + gap, reset.top, box.right, box.bottom)
        button(c, reset, left, leftMain, dim = leftDim)
        button(c, done, right, rightMain)
    }

    /** A note about the last thing tapped, along the bottom of [box]. */
    private fun drawNote(c: Canvas, box: RectF) {
        val n = note ?: return
        text.textAlign = Paint.Align.CENTER
        text.textSize = 10.5f * density
        text.color = 0xCCFFFFFF.toInt()
        c.drawFitted(n, box.centerX(), box.bottom, box.width(), text)
    }

    private fun drawLoadout(c: Canvas, safe: RectF) {
        val d = density
        val pad = 14f * d
        val left = safe.left + pad
        val top = safe.top + 30f * d
        val colA = safe.width() * 0.25f
        val aRight = left + colA - pad
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("LOADOUT", left, top, text)
        text.textSize = 9.5f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("Saved for every mission. Tap a slot, then a weapon.", left, top + 15f * d, aRight - left, text)

        // The four slots, one above the other, then DEFAULT and DONE.
        val footBox = RectF(left, safe.bottom - pad - 40f * d, aRight, safe.bottom - pad)
        var y = top + 26f * d
        val cardH = min(50f * d, (footBox.top - 10f * d - y - 3 * 6f * d) / 4f)
        for (s in Slot.values()) {
            val box = RectF(left, y, aRight, y + cardH)
            p.color = if (s == slot) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 10f * d, 10f * d, p)
            if (s == slot) stroke(c, box, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 9f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText(s.label, box.left + 10f * d, box.top + cardH * 0.3f, text)
            val (title, sub2) = when (s) {
                Slot.PRIMARY -> loadout.primary.weapon.name to attachList(loadout.primary)
                Slot.SECONDARY -> loadout.secondary.weapon.name to attachList(loadout.secondary)
                Slot.TACTICAL1 -> loadout.tactical1.label to "×2"
                Slot.TACTICAL2 -> loadout.tactical2.label to "×2"
            }
            text.textSize = 13.5f * d
            text.color = Color.WHITE
            c.drawFitted(title, box.left + 10f * d, box.top + cardH * 0.62f, box.width() - 20f * d, text)
            text.textSize = 8.5f * d
            text.color = gold
            c.drawFitted(sub2, box.left + 10f * d, box.top + cardH * 0.88f, box.width() - 20f * d, text)
            hits.add(Hit(box) {
                sound(SoundId.UI_CLICK)
                slot = s; note = null
                if (s == Slot.PRIMARY || s == Slot.SECONDARY) {
                    viewed = equipped(s == Slot.SECONDARY).weapon
                    if (s == Slot.PRIMARY) viewClass = viewed.cls
                }
            })
            y += cardH + 6f * d
        }
        footer(c, footBox, "DEFAULT", false, false, doneLabel, true)

        // The rest of the screen: the armoury (or the tacticals), and the weapon tapped.
        val rest = RectF(aRight + pad, safe.top + pad, safe.right - pad, safe.bottom - pad)
        when (slot) {
            Slot.PRIMARY -> drawArmory(c, rest, primary = true)
            Slot.SECONDARY -> drawArmory(c, rest, primary = false)
            Slot.TACTICAL1, Slot.TACTICAL2 -> drawTacticals(c, rest)
        }
        drawNote(c, RectF(rest.left, rest.top, rest.right, rest.bottom))
    }

    /** Weapon pictures to choose from on the left of [box]; the one tapped, large, with EQUIP and CUSTOMIZE and its stats on the right. */
    private fun drawArmory(c: Canvas, box: RectF, primary: Boolean) {
        val d = density
        val gridW = box.width() * 0.5f - 6f * d
        val x0 = box.left
        var y = box.top
        if (primary) {
            // Class tabs, wrapping onto a second row if they don't fit.
            var x = x0
            text.textSize = 10.5f * d
            for ((cls, list) in Arsenal.primaries) {
                val label = cls.label.uppercase()
                val tw = text.measureText(label) + 20f * d
                if (x + tw > x0 + gridW) { x = x0; y += 30f * d }
                val tb = RectF(x, y, x + tw, y + 24f * d)
                chip(c, tb, label, cls == viewClass, cls == loadout.primary.weapon.cls)
                hits.add(Hit(tb) { sound(SoundId.UI_CLICK); viewClass = cls; viewed = list.firstOrNull { isEquipped(it) } ?: list.first(); note = null })
                x += tw + 6f * d
            }
            y += 32f * d
        }

        // The weapons, as pictures, two to a row.
        val weapons = if (primary) Arsenal.primaries.first { it.first == viewClass }.second else Arsenal.secondaries
        if (viewed !in weapons) viewed = weapons.firstOrNull { isEquipped(it) } ?: weapons.first()
        val cardW = (gridW - 8f * d) / 2f
        val rowsN = (weapons.size + 1) / 2
        val cardH = min(60f * d, (box.bottom - 18f * d - y - (rowsN - 1) * 8f * d) / rowsN)
        for ((k, wpn) in weapons.withIndex()) {
            val bx = x0 + (k % 2) * (cardW + 8f * d)
            val by = y + (k / 2) * (cardH + 8f * d)
            val cb = RectF(bx, by, bx + cardW, by + cardH)
            val sel = viewed.id == wpn.id
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(cb, 8f * d, 8f * d, p)
            if (sel) stroke(c, cb, gold)
            pictures.draw(c, buildOf(wpn), RectF(cb.left + 8f * d, cb.top + 5f * d, cb.right - 8f * d, cb.bottom - 18f * d))
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10.5f * d
            text.color = Color.WHITE
            val equippedHere = equipped(!primary).weapon.id == wpn.id
            c.drawFitted(wpn.name, cb.left + 8f * d, cb.bottom - 6f * d, cb.width() - (if (equippedHere) 28f else 16f) * d, text)
            if (equippedHere) {
                text.textAlign = Paint.Align.RIGHT
                text.color = gold
                c.drawText("✓", cb.right - 8f * d, cb.bottom - 6f * d, text)
            }
            hits.add(Hit(cb) { if (viewed.id != wpn.id) sound(SoundId.GUN_HANDLE); viewed = wpn; note = null })
        }

        // The weapon tapped, large: name, picture, EQUIP and CUSTOMIZE, then its stats.
        val panel = RectF(box.left + gridW + 12f * d, box.top, box.right, box.bottom - 18f * d)
        p.color = 0x16FFFFFF
        c.drawRoundRect(panel, 10f * d, 10f * d, p)
        val build = buildOf(viewed)
        val pw = panel.width() - 24f * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 14f * d
        text.color = Color.WHITE
        c.drawFitted(viewed.name, panel.left + 12f * d, panel.top + 20f * d, pw, text)
        text.textSize = 9f * d
        text.color = 0x99FFFFFF.toInt()
        c.drawFitted("${viewed.cls.label} · ${blurb(viewed)}", panel.left + 12f * d, panel.top + 33f * d, pw, text)
        val statsH = 7 * 14f * d + 30f * d
        val btnH = 30f * d
        val picBottom = max(panel.top + 70f * d, panel.bottom - statsH - btnH - 16f * d)
        val pic = RectF(panel.left + 16f * d, panel.top + 40f * d, panel.right - 16f * d, picBottom)
        if (!pictures.draw(c, build, pic)) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11f * d
            text.color = 0x66FFFFFF
            c.drawText(viewed.name, pic.centerX(), pic.centerY(), text)
        }
        val by = pic.bottom + 6f * d
        val bw = (pw - 10f * d) / 2f
        val equipBox = RectF(panel.left + 12f * d, by, panel.left + 12f * d + bw, by + btnH)
        val on = equipped(!primary).weapon.id == viewed.id
        button(c, equipBox, if (on) "EQUIPPED ✓" else "EQUIP", !on, dim = on)
        if (!on) hits.add(Hit(equipBox) { equip(viewed) })
        if (!viewed.melee) {
            val custBox = RectF(equipBox.right + 10f * d, by, equipBox.right + 10f * d + bw, by + btnH)
            button(c, custBox, "CUSTOMIZE  ›", false)
            hits.add(Hit(custBox) { sound(SoundId.GUN_HANDLE); customize(viewed) })
        }
        drawStats(c, panel.left + 12f * d, by + btnH + 8f * d, pw, build.spec, viewed, 14f * d)
    }

    /** One weapon's own page: its picture with the attachments on, then the slots, the choices and stats beside it. */
    private fun drawCustomize(c: Canvas, safe: RectF) {
        val d = density
        val pad = 14f * d
        val left = safe.left + pad
        val top = safe.top + 30f * d
        val half = safe.left + safe.width() * 0.46f
        val wpn = viewed
        val build = buildOf(wpn)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 18f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawFitted("CUSTOMIZE · ${wpn.name}", left, top, half - left - pad, text)
        text.textSize = 10f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("${wpn.cls.label} · ${blurb(wpn)}", left, top + 16f * d, half - left - pad, text)

        // The gun, with what's fitted, and EQUIP and BACK under it.
        val on = isEquipped(wpn)
        val footBox = RectF(left, safe.bottom - pad - 40f * d, half - pad, safe.bottom - pad)
        footer(c, footBox, if (on) "EQUIPPED ✓" else "EQUIP", !on, on, "‹  BACK", false)
        val picBox = RectF(left, top + 28f * d, half - pad, footBox.top - 26f * d)
        p.color = 0x12FFFFFF
        c.drawRoundRect(picBox, 10f * d, 10f * d, p)
        pictures.draw(c, build, RectF(picBox.left + 14f * d, picBox.top + 10f * d, picBox.right - 14f * d, picBox.bottom - 10f * d))
        drawNote(c, RectF(left, picBox.bottom, half - pad, footBox.top - 9f * d))

        // Attachment slots as tabs, the choices for the one selected, and the stats.
        val rx = half + 4f * d
        val rw = safe.right - pad - rx
        val slots = slotsFor(wpn)
        var y = safe.top + pad
        val tabW = (rw - 6f * d * (slots.size - 1)) / slots.size.coerceAtLeast(1)
        for ((k, s) in slots.withIndex()) {
            val box = RectF(rx + k * (tabW + 6f * d), y, rx + k * (tabW + 6f * d) + tabW, y + 40f * d)
            val sel = s == attachSlot
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 9f * d, 9f * d, p)
            if (sel) stroke(c, box, gold)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 8.5f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawFitted(s.label, box.centerX(), box.top + 14f * d, box.width() - 8f * d, text)
            val fitted = build.attachments.firstOrNull { it.slot == s }
            text.textSize = 10.5f * d
            text.color = if (fitted != null) Color.WHITE else 0x66FFFFFF
            c.drawFitted(fitted?.label ?: "NONE", box.centerX(), box.top + 30f * d, box.width() - 8f * d, text)
            hits.add(Hit(box) { sound(SoundId.UI_CLICK); attachSlot = s; note = null })
        }
        y += 48f * d

        val options = listOf<Attachment?>(null) + Attachment.values().filter { it.slot == attachSlot && wpn.accepts(it) }
        val current = build.attachments.firstOrNull { it.slot == attachSlot }
        val gap = 8f * d
        val ow = (rw - gap) / 2f
        val statsH = 7 * 13f * d + 30f * d
        val rowsN = (options.size + 1) / 2
        val oh = min(46f * d, (safe.bottom - pad - statsH - y - rowsN * gap * 0.75f) / rowsN).coerceAtLeast(34f * d)
        for ((i, a) in options.withIndex()) {
            val bx = rx + (i % 2) * (ow + gap)
            val by = y + (i / 2) * (oh + gap * 0.75f)
            val box = RectF(bx, by, bx + ow, by + oh)
            val sel = a == current
            p.color = if (sel) gold else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            // A picture of the part on the left of its card.
            val thumb = RectF(box.left + 6f * d, box.top + 4f * d, box.left + 42f * d, box.bottom - 4f * d)
            val tx = if (a != null && pictures.drawAttachment(c, a, thumb)) thumb.right + 6f * d else box.left + 10f * d
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11.5f * d
            text.color = if (sel) 0xFF101010.toInt() else Color.WHITE
            c.drawFitted(a?.label ?: "NONE", tx, box.top + oh * 0.44f, box.right - tx - 8f * d, text)
            text.textSize = 8.5f * d
            text.color = if (sel) 0xCC101010.toInt() else 0x99FFFFFF.toInt()
            c.drawFitted(a?.note ?: "Nothing fitted", tx, box.top + oh * 0.76f, box.right - tx - 8f * d, text)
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
        y += rowsN * (oh + gap * 0.75f) + 6f * d

        // Stats, if there's room.
        if (safe.bottom - pad - y >= 7 * 13f * d) drawStats(c, rx, y, rw, build.spec, wpn, 13f * d)
    }

    private fun drawStats(c: Canvas, x: Float, y0: Float, w: Float, spec: WeaponSpec, base: WeaponSpec, rowH: Float = 17f * density) {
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
            y += rowH
        }
        text.textSize = 9.5f * d
        text.color = 0xCCFFFFFF.toInt()
        if (!spec.melee) {
            val modes = spec.modes.joinToString(" / ") { it.label }
            c.drawFitted("${spec.magSize} + ${spec.reserve} × ${spec.ammo.label} · $modes", x, y + 9f * d, w, text)
            c.drawFitted("Reload %.1f s · empty %.1f s".format(spec.reloadTime, spec.emptyReloadTime) +
                if (spec.perShell) " (per shell)" else "", x, y + 21f * d, w, text)
            if (spec.suppressed) { text.color = 0xFF8FD18F.toInt(); c.drawFitted("Suppressed: heard ${spec.noise.roundToInt()} m away", x, y + 33f * d, w, text) }
        } else {
            c.drawFitted("Silent kill from behind, or on anyone", x, y + 10f * d, w, text)
            c.drawFitted("who hasn't seen you. No reload.", x, y + 24f * d, w, text)
        }
    }

    private fun drawTacticals(c: Canvas, box: RectF) {
        val d = density
        val current = if (slot == Slot.TACTICAL1) loadout.tactical1 else loadout.tactical2
        // Two columns of choices.
        val all = Tactical.values()
        val perCol = (all.size + 1) / 2
        val colW = (box.width() - 10f * d) / 2f
        val rh = min(54f * d, (box.height() - 20f * d) / perCol)
        for ((i, t) in all.withIndex()) {
            val x0 = box.left + (i / perCol) * (colW + 10f * d)
            val y = box.top + (i % perCol) * rh
            val tb = RectF(x0, y, x0 + colW, y + rh - 8f * d)
            val sel = t == current
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(tb, 8f * d, 8f * d, p)
            if (sel) stroke(c, tb, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 14f * d
            text.color = Color.WHITE
            c.drawFitted(t.label, tb.left + 12f * d, tb.top + tb.height() * 0.45f, tb.width() - 24f * d, text)
            text.textSize = 9.5f * d
            text.color = 0xAAFFFFFF.toInt()
            c.drawFitted(t.note, tb.left + 12f * d, tb.top + tb.height() * 0.8f, tb.width() - 24f * d, text)
            hits.add(Hit(tb) {
                sound(SoundId.TAC_PICK)
                loadout = if (slot == Slot.TACTICAL1) loadout.copy(tactical1 = t) else loadout.copy(tactical2 = t)
                note = "${t.label}: ${t.note}"
                save()
            })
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
