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
 * The loadout screen: four slots on the left (primary, secondary, two tacticals); on the right,
 * the choices for the selected slot: weapon classes, weapons, attachments per slot, and stats.
 */
class LoadoutPanel(private val settings: Settings, private val baseDensity: Float) {
    /** dp → pixels for this screen, shrunk to fit small screens (see [menuScale]). */
    private var density = baseDensity
    var loadout: Loadout = Loadout.decode(settings.loadout)
        private set

    private enum class Slot(val label: String) { PRIMARY("PRIMARY"), SECONDARY("SECONDARY"), TACTICAL1("TACTICAL 1"), TACTICAL2("TACTICAL 2") }

    private var slot = Slot.PRIMARY
    /** The class tab shown for primaries. */
    private var viewClass = loadout.primary.weapon.cls
    /** The last attachment or tactical tapped, to show what it does. */
    private var note: String? = null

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

    fun reload() {
        loadout = Loadout.decode(settings.loadout)
        viewClass = loadout.primary.weapon.cls
    }

    private fun save() {
        settings.loadout = loadout.encode()
        settings.save()
    }

    fun draw(c: Canvas, w: Float, h: Float, topInset: Float) {
        density = menuScale(baseDensity, w, h)
        val d = density
        hits.clear()
        p.color = 0xF2080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        val left = w * 0.04f
        val top = topInset + 30f * d
        text.textAlign = Paint.Align.LEFT
        text.textSize = 20f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("LOADOUT", left, top, text)
        val sub = maxOf(110f * d, text.measureText("LOADOUT") + 18f * d)
        text.textSize = 11f * d
        text.color = 0x90FFFFFF.toInt()
        c.drawFitted("Saved for every mission. Tap a slot, then pick.", left + sub, top - 2f * d, w - 2f * left - sub, text)

        // Slot cards on the left.
        val colW = w * 0.25f
        var y = top + 16f * d
        val cardH = ((h - y - 64f * d) / 4f).coerceAtMost(70f * d)
        for (s in Slot.values()) {
            val box = RectF(left, y, left + colW, y + cardH - 8f * d)
            p.color = if (s == slot) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 10f * d, 10f * d, p)
            if (s == slot) { stroke(c, box, gold) }
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText(s.label, box.left + 10f * d, box.top + 15f * d, text)
            val (title, sub) = when (s) {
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
            c.drawText(ellipsize(sub, box.width() - 20f * d), box.left + 10f * d, box.top + 47f * d, text)
            hits.add(Hit(box) { slot = s; note = null; if (s == Slot.PRIMARY) viewClass = loadout.primary.weapon.cls })
            y += cardH
        }

        // The selected slot's options on the right.
        val rx = left + colW + w * 0.03f
        val rw = w - rx - left
        when (slot) {
            Slot.PRIMARY -> drawWeaponPicker(c, rx, top + 16f * d, rw, h, primary = true)
            Slot.SECONDARY -> drawWeaponPicker(c, rx, top + 16f * d, rw, h, primary = false)
            Slot.TACTICAL1, Slot.TACTICAL2 -> drawTacticals(c, rx, top + 16f * d, rw)
        }

        // Footer.
        val bw = 110f * d
        val footer = h - 46f * d
        done.set(w - left - bw, footer, w - left, footer + 36f * d)
        reset.set(done.left - bw - 12f * d, footer, done.left - 12f * d, footer + 36f * d)
        p.color = 0x30FFFFFF
        c.drawRoundRect(reset, 10f * d, 10f * d, p)
        p.color = gold
        c.drawRoundRect(done, 10f * d, 10f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 13f * d
        text.color = Color.WHITE
        c.drawFitted("DEFAULT", reset.centerX(), reset.centerY() + 5f * d, reset.width() - 12f * d, text)
        text.color = 0xFF101010.toInt()
        c.drawFitted("DONE", done.centerX(), done.centerY() + 5f * d, done.width() - 12f * d, text)
        note?.let {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11f * d
            text.color = 0xCCFFFFFF.toInt()
            c.drawText(ellipsize(it, reset.left - left - 16f * d), left, footer + 23f * d, text)
        }
    }

    private fun drawWeaponPicker(c: Canvas, x0: Float, y0: Float, w: Float, h: Float, primary: Boolean) {
        val d = density
        var y = y0
        val build = if (primary) loadout.primary else loadout.secondary
        // Class tabs (primary only).
        if (primary) {
            var x = x0
            text.textSize = 11.5f * d
            val tabsW = Arsenal.primaries.sumOf { (text.measureText(it.first.label.uppercase()) + 30f * d).toDouble() }.toFloat()
            if (tabsW > w) text.textSize *= (w / tabsW).coerceAtLeast(0.7f)
            for ((cls, _) in Arsenal.primaries) {
                val label = cls.label.uppercase()
                val tw = text.measureText(label) + 24f * d
                val box = RectF(x, y, x + tw, y + 26f * d)
                chip(c, box, label, cls == viewClass, cls == build.weapon.cls)
                hits.add(Hit(box) { viewClass = cls })
                x += tw + 6f * d
            }
            y += 34f * d
        }
        // Weapons.
        val weapons = if (primary) Arsenal.primaries.first { it.first == viewClass }.second else Arsenal.secondaries
        var x = x0
        val cardW = min(150f * d, (w - 8f * d * (weapons.size - 1)) / weapons.size)
        for (wpn in weapons) {
            val box = RectF(x, y, x + cardW, y + 40f * d)
            val sel = build.weapon.id == wpn.id
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(box, 8f * d, 8f * d, p)
            if (sel) stroke(c, box, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 14f * d
            text.color = Color.WHITE
            c.drawFitted(wpn.name, box.left + 10f * d, box.top + 18f * d, box.width() - 20f * d, text)
            text.textSize = 9.5f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawFitted(blurb(wpn), box.left + 10f * d, box.top + 32f * d, box.width() - 20f * d, text)
            hits.add(Hit(box) { pick(wpn, primary) })
            x += cardW + 8f * d
        }
        y += 50f * d

        // Attachments, one row per slot that fits this weapon; stats to the right.
        val attW = w * 0.62f
        val spec = build.spec
        if (build.weapon.cls == WeaponClass.MELEE) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 11.5f * d
            text.color = 0xCCFFFFFF.toInt()
            c.drawFitted("FIRE to strike. Silent kill from behind or on anyone who hasn't seen you;", x0, y + 14f * d, attW, text)
            c.drawFitted("a hard hit otherwise. Your hands are free: no reload, faster on your feet.", x0, y + 30f * d, attW, text)
        } else for (slotType in AttachSlot.values()) {
            val options = Attachment.values().filter { it.slot == slotType && build.weapon.cls in it.fits }
            if (options.isEmpty()) continue
            text.textAlign = Paint.Align.LEFT
            text.textSize = 9.5f * d
            text.color = 0x99FFFFFF.toInt()
            // The chips start after the longest slot name, so "UNDERBARREL" never runs into them.
            val labelW = AttachSlot.values().maxOf { text.measureText(it.label) } + 10f * d
            c.drawText(slotType.label, x0, y + 16f * d, text)
            var ax = x0 + labelW
            text.textSize = 10.5f * d
            // Shrink this row's chips if they wouldn't all fit.
            val rowW = text.measureText("NONE") + 26f * d + options.sumOf { (text.measureText(it.label) + 26f * d).toDouble() }.toFloat()
            if (rowW > attW - labelW) text.textSize *= ((attW - labelW) / rowW).coerceAtLeast(0.7f)
            val current = build.attachments.firstOrNull { it.slot == slotType }
            val none = RectF(ax, y, ax + text.measureText("NONE") + 20f * d, y + 24f * d)
            chip(c, none, "NONE", current == null, false)
            hits.add(Hit(none) { setBuild(primary, Build(build.weapon, build.attachments.filter { it.slot != slotType })); note = null })
            ax = none.right + 6f * d
            for (a in options) {
                val tw = text.measureText(a.label) + 20f * d
                if (ax + tw > x0 + attW) break
                val box = RectF(ax, y, ax + tw, y + 24f * d)
                chip(c, box, a.label, current == a, false)
                hits.add(Hit(box) {
                    if (current != a) setBuild(primary, build.toggle(a))
                    note = "${a.label}: ${a.note}"
                })
                ax += tw + 6f * d
            }
            y += 31f * d
        }
        drawStats(c, x0 + attW + 14f * d, y0 + (if (primary) 84f else 50f) * d, w - attW - 14f * d, spec, build.weapon)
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
        if (!spec.melee) {
            text.textSize = 10f * d
            text.color = 0xCCFFFFFF.toInt()
            val modes = spec.modes.joinToString(" / ") { it.label }
            c.drawFitted("${spec.magSize} + ${spec.reserve} × ${spec.ammo.label} · $modes", x, y + 10f * d, w, text)
            c.drawFitted("Reload %.1f s · empty %.1f s".format(spec.reloadTime, spec.emptyReloadTime) +
                if (spec.perShell) " (per shell)" else "", x, y + 24f * d, w, text)
            if (spec.suppressed) { text.color = 0xFF8FD18F.toInt(); c.drawFitted("Suppressed: heard ${spec.noise.roundToInt()} m away", x, y + 38f * d, w, text) }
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

    private fun pick(wpn: WeaponSpec, primary: Boolean) {
        val old = if (primary) loadout.primary else loadout.secondary
        if (old.weapon.id == wpn.id) return
        // Keep whatever attachments still fit; a sniper rifle always comes with its scope.
        var b = Build(wpn, old.attachments.filter { wpn.cls in it.fits })
        if (wpn.cls == WeaponClass.SNIPER && b.attachments.none { it.slot == AttachSlot.OPTIC }) b = b.toggle(Attachment.SCOPE_8X)
        setBuild(primary, b)
        note = "${wpn.name}: ${wpn.cls.label}"
    }

    private fun setBuild(primary: Boolean, b: Build) {
        loadout = if (primary) loadout.copy(primary = b) else loadout.copy(secondary = b)
        save()
    }

    private fun blurb(w: WeaponSpec) = when (w.cls) {
        WeaponClass.MELEE -> "silent, no ammo"
        else -> "${w.magSize} rds · ${w.ammo.label} · ${w.modes.joinToString("/") { it.label.lowercase() }}"
    }

    private fun attachList(b: Build) = if (b.attachments.isEmpty()) (if (b.weapon.cls == WeaponClass.MELEE) "melee" else "no attachments")
        else b.attachments.joinToString(" · ") { it.label }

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

    private fun ellipsize(s: String, max: Float): String {
        if (text.measureText(s) <= max) return s
        var t = s
        while (t.isNotEmpty() && text.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    /** Returns true when the player closes the screen. */
    fun onTouch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return false
        val x = e.x
        val y = e.y
        if (done.contains(x, y)) { save(); return true }
        if (reset.contains(x, y)) {
            loadout = Loadout.DEFAULT
            viewClass = loadout.primary.weapon.cls
            note = null
            save()
            return false
        }
        hits.lastOrNull { it.box.contains(x, y) }?.action?.invoke()
        return false
    }
}
