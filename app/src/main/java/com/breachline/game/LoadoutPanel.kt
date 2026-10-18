package com.breachline.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import com.breachline.game.core.AttachSlot
import com.breachline.game.core.Attachment
import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Loadout
import com.breachline.game.core.Tactical
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.WeaponSpec
import com.breachline.game.core.rad
import com.breachline.game.core.with
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The loadout screen. The loadout page has four slots on the left (primary, secondary, two tacticals);
 * for a weapon slot the right side shows the weapons as pictures, and the one tapped large with its
 * stats and two buttons: EQUIP, and CUSTOMIZE, which opens the weapon's own page where its attachments
 * are fitted, one slot at a time, on a picture of the gun. Every weapon keeps its own attachments.
 */
class LoadoutPanel(private val settings: Settings, private val baseDensity: Float, private val pictures: WeaponPictures) {
    /** dp → pixels for this screen, shrunk to fit small screens (see [menuScale]). */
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

    private fun slotsFor(w: WeaponSpec) = AttachSlot.values().filter { s -> Attachment.values().any { it.slot == s && w.cls in it.fits } }

    private fun customize(w: WeaponSpec) {
        viewed = w
        page = Page.CUSTOMIZE
        attachSlot = slotsFor(w).firstOrNull() ?: AttachSlot.OPTIC
        note = null
    }

    // ---------------------------------------------------------------- drawing

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float) {
        density = menuScale(baseDensity, w, h)
        hits.clear()
        p.color = 0xF2080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        if (page == Page.CUSTOMIZE) drawCustomize(c, w, h, topInset) else drawLoadout(c, w, h, topInset)
    }

    private fun drawLoadout(c: Canvas, w: Float, h: Float, topInset: Float) {
        val d = density
        val left = w * 0.04f
        val top = topInset + 30f * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("LOADOUT", left, top, text)
        val sub = maxOf(110f * d, text.measureText("LOADOUT") + 18f * d)
        text.textSize = 11f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("Saved for every mission. Tap a slot, then a weapon.", left + sub, top - 2f * d, w - 2f * left - sub, text)

        // Slot cards on the left.
        val colW = w * 0.25f
        var y = top + 16f * d
        val cardH = ((h - y - 64f * d) / 4f).coerceAtMost(70f * d)
        for (s in Slot.values()) {
            val box = RectF(left, y, left + colW, y + cardH - 8f * d)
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
                slot = s; note = null
                if (s == Slot.PRIMARY || s == Slot.SECONDARY) {
                    viewed = equipped(s == Slot.SECONDARY).weapon
                    if (s == Slot.PRIMARY) viewClass = viewed.cls
                }
            })
            y += cardH
        }

        // Footer.
        val bw = 110f * d
        val footer = h - 46f * d
        done.set(w - left - bw, footer, w - left, footer + 36f * d)
        reset.set(done.left - bw - 12f * d, footer, done.left - 12f * d, footer + 36f * d)
        button(c, reset, "DEFAULT", false)
        button(c, done, "DONE", true)
        note?.let {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11f * d
            text.color = 0xCCFFFFFF.toInt()
            c.drawFitted(it, left, footer + 23f * d, reset.left - left - 16f * d, text)
        }

        // The selected slot's choices on the right.
        val rx = left + colW + w * 0.03f
        val rw = w - rx - left
        when (slot) {
            Slot.PRIMARY -> drawArmory(c, rx, top + 16f * d, rw, footer - 10f * d, primary = true)
            Slot.SECONDARY -> drawArmory(c, rx, top + 16f * d, rw, footer - 10f * d, primary = false)
            Slot.TACTICAL1, Slot.TACTICAL2 -> drawTacticals(c, rx, top + 16f * d, rw)
        }
    }

    /** Weapon pictures to choose from, and the one tapped large with EQUIP and CUSTOMIZE. */
    private fun drawArmory(c: Canvas, x0: Float, y0: Float, w: Float, bottom: Float, primary: Boolean) {
        val d = density
        var y = y0
        if (primary) {
            var x = x0
            text.textSize = 11.5f * d
            val tabsW = Arsenal.primaries.sumOf { (text.measureText(it.first.label.uppercase()) + 30f * d).toDouble() }.toFloat()
            if (tabsW > w) text.textSize *= (w / tabsW).coerceAtLeast(0.7f)
            for ((cls, list) in Arsenal.primaries) {
                val label = cls.label.uppercase()
                val tw = text.measureText(label) + 24f * d
                val box = RectF(x, y, x + tw, y + 26f * d)
                chip(c, box, label, cls == viewClass, cls == loadout.primary.weapon.cls)
                hits.add(Hit(box) { viewClass = cls; viewed = list.firstOrNull { isEquipped(it) } ?: list.first(); note = null })
                x += tw + 6f * d
            }
            y += 34f * d
        }

        // The weapons, as pictures.
        val weapons = if (primary) Arsenal.primaries.first { it.first == viewClass }.second else Arsenal.secondaries
        if (viewed !in weapons) viewed = weapons.firstOrNull { isEquipped(it) } ?: weapons.first()
        val cardW = min(140f * d, (w - 8f * d * (weapons.size - 1)) / weapons.size)
        var x = x0
        for (wpn in weapons) {
            val box = RectF(x, y, x + cardW, y + 60f * d)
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
            hits.add(Hit(box) { viewed = wpn; note = null })
            x += cardW + 8f * d
        }
        y += 68f * d

        // The weapon tapped, large: picture and name on the left, stats on the right.
        val panel = RectF(x0, y, x0 + w, bottom)
        p.color = 0x16FFFFFF
        c.drawRoundRect(panel, 10f * d, 10f * d, p)
        val pw = w * 0.58f
        val build = buildOf(viewed)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 15f * d
        text.color = Color.WHITE
        c.drawFitted(viewed.name, panel.left + 12f * d, panel.top + 20f * d, pw - 24f * d, text)
        text.textSize = 9.5f * d
        text.color = 0x99FFFFFF.toInt()
        c.drawFitted("${viewed.cls.label} · ${blurb(viewed)}", panel.left + 12f * d, panel.top + 33f * d, pw - 24f * d, text)
        val btnH = 30f * d
        val pic = RectF(panel.left + 14f * d, panel.top + 40f * d, panel.left + pw - 8f * d, panel.bottom - btnH - 16f * d)
        if (!pictures.draw(c, build, pic)) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 11f * d
            text.color = 0x66FFFFFF
            c.drawText(viewed.name, pic.centerX(), pic.centerY(), text)
        }
        // EQUIP and CUSTOMIZE under the picture.
        val by = panel.bottom - btnH - 10f * d
        val bw = (pw - 34f * d) / 2f
        val equipBox = RectF(panel.left + 12f * d, by, panel.left + 12f * d + bw, by + btnH)
        val on = equipped(!primary).weapon.id == viewed.id
        button(c, equipBox, if (on) "EQUIPPED ✓" else "EQUIP", !on, dim = on)
        if (!on) hits.add(Hit(equipBox) { equip(viewed) })
        if (!viewed.melee) {
            val custBox = RectF(equipBox.right + 10f * d, by, equipBox.right + 10f * d + bw, by + btnH)
            button(c, custBox, "CUSTOMIZE  ›", false)
            hits.add(Hit(custBox) { customize(viewed) })
        }
        drawStats(c, panel.left + pw + 6f * d, panel.top + 12f * d, w - pw - 18f * d, build.spec, viewed)
    }

    /** One weapon's own page: its picture with the attachments on, the slots, the choices, and stats. */
    private fun drawCustomize(c: Canvas, w: Float, h: Float, topInset: Float) {
        val d = density
        val left = w * 0.04f
        val top = topInset + 30f * d
        val wpn = viewed
        val build = buildOf(wpn)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        val title = "CUSTOMIZE · ${wpn.name}"
        c.drawFitted(title, left, top, w * 0.55f, text)
        val titleW = min(text.measureText(title), w * 0.55f)
        text.textSize = 11f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("${wpn.cls.label} · ${blurb(wpn)}", left + titleW + 14f * d, top - 2f * d, w - 2f * left - titleW - 14f * d, text)

        // Footer: BACK, and EQUIP if it isn't already.
        val bw = 110f * d
        val footer = h - 46f * d
        done.set(w - left - bw, footer, w - left, footer + 36f * d)
        reset.set(done.left - bw - 12f * d, footer, done.left - 12f * d, footer + 36f * d)
        button(c, done, "‹  BACK", false)
        val on = isEquipped(wpn)
        button(c, reset, if (on) "EQUIPPED ✓" else "EQUIP", !on, dim = on)
        note?.let {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11f * d
            text.color = 0xCCFFFFFF.toInt()
            c.drawFitted(it, left, footer + 23f * d, reset.left - left - 16f * d, text)
        }

        // Attachment slots down the left.
        val colW = w * 0.21f
        var y = top + 16f * d
        val slots = slotsFor(wpn)
        val cardH = min(52f * d, (footer - 10f * d - y) / slots.size.coerceAtLeast(1))
        for (s in slots) {
            val box = RectF(left, y, left + colW, y + cardH - 7f * d)
            val sel = s == attachSlot
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 9f * d, 9f * d, p)
            if (sel) stroke(c, box, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 9.5f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText(s.label, box.left + 10f * d, box.top + 14f * d, text)
            val fitted = build.attachments.firstOrNull { it.slot == s }
            text.textSize = 12.5f * d
            text.color = if (fitted != null) Color.WHITE else 0x66FFFFFF
            c.drawFitted(fitted?.label ?: "NONE", box.left + 10f * d, box.top + 31f * d, box.width() - 20f * d, text)
            hits.add(Hit(box) { attachSlot = s; note = null })
            y += cardH
        }

        // The gun, with what's fitted, then the choices for the selected slot.
        val cx = left + colW + w * 0.025f
        val cw = w * 0.47f
        val picBox = RectF(cx, top + 16f * d, cx + cw, top + 16f * d + (footer - top) * 0.42f)
        p.color = 0x12FFFFFF
        c.drawRoundRect(picBox, 10f * d, 10f * d, p)
        pictures.draw(c, build, RectF(picBox.left + 14f * d, picBox.top + 10f * d, picBox.right - 14f * d, picBox.bottom - 10f * d))
        val options = listOf<Attachment?>(null) + Attachment.values().filter { it.slot == attachSlot && wpn.cls in it.fits }
        val current = build.attachments.firstOrNull { it.slot == attachSlot }
        val cols = 2
        val gap = 8f * d
        val ow = (cw - gap) / cols
        val oy = picBox.bottom + 10f * d
        val rows = (options.size + cols - 1) / cols
        val oh = min(46f * d, (footer - 10f * d - oy) / rows - gap * 0.6f)
        for ((i, a) in options.withIndex()) {
            val bx = cx + (i % cols) * (ow + gap)
            val by = oy + (i / cols) * (oh + gap * 0.6f)
            val box = RectF(bx, by, bx + ow, by + oh)
            val sel = a == current
            p.color = if (sel) gold else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 12.5f * d
            text.color = if (sel) 0xFF101010.toInt() else Color.WHITE
            c.drawFitted(a?.label ?: "NONE", box.left + 10f * d, box.top + oh * 0.42f, box.width() - 20f * d, text)
            text.textSize = 9f * d
            text.color = if (sel) 0xCC101010.toInt() else 0x99FFFFFF.toInt()
            c.drawFitted(a?.note ?: "Nothing fitted", box.left + 10f * d, box.top + oh * 0.75f, box.width() - 20f * d, text)
            hits.add(Hit(box) {
                if (a == null) setBuild(Build(wpn, build.attachments.filter { it.slot != attachSlot }))
                else if (current != a) setBuild(build.toggle(a))
                note = if (a == null) "${attachSlot.label}: nothing fitted" else "${a.label}: ${a.note}"
            })
        }

        // Stats on the right.
        val sx = cx + cw + w * 0.025f
        drawStats(c, sx, top + 20f * d, w - left - sx, build.spec, wpn)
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
            val box = RectF(x0, y, x0 + min(w, 420f * d), y + 46f * d)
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
            if (done.contains(x, y)) { save(); return true }
            if (reset.contains(x, y)) {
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
            if (done.contains(x, y)) { back(); return false }
            if (reset.contains(x, y)) { if (!isEquipped(viewed)) equip(viewed); return false }
        }
        hits.lastOrNull { it.box.contains(x, y) }?.action?.invoke()
        return false
    }
}
