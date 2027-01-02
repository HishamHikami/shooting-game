package com.breachline.game

import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Color
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import com.breachline.game.core.Arsenal
import com.breachline.game.core.AttachSlot
import com.breachline.game.core.Attachment
import com.breachline.game.core.Build
import com.breachline.game.core.Loadout
import com.breachline.game.core.RangeLevel
import com.breachline.game.core.RangeNotes
import com.breachline.game.core.SoundId
import com.breachline.game.core.Tactical
import com.breachline.game.core.WeaponClass
import com.breachline.game.core.WeaponSpec
import com.breachline.game.core.World
import com.breachline.game.core.accepts
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The firing range's screens. While you shoot: a strip along the top (the gun in hand, GUN RACK and
 * LEAVE), what each hit did, and how far each target is. The GUN RACK (the range waits while it's
 * open): every gun in the game by kind, what it is and its real numbers, every part it takes with what
 * the part does and exactly what it changes, the grenades, and the basics of shooting. TRY IT puts the
 * gun in your hands on the line; USE ON OPERATIONS makes it your loadout.
 */
class RangePanel(
    private val settings: Settings,
    private val baseDensity: Float,
    private val pictures: WeaponPictures,
    private val sound: (SoundId) -> Unit,
    /** Back to the Base. */
    private val onLeave: () -> Unit,
) {
    private var density = baseDensity

    enum class Tab(val label: String) {
        PISTOL("PISTOLS"), SMG("SMGS"), RIFLE("RIFLES"), LMG("LMGS"), SNIPER("SNIPERS"), SHOTGUN("SHOTGUNS"), MELEE("BLADES"),
        GRENADES("GRENADES"), BASICS("BASICS"),
    }

    /** The rack is open (the range waits). */
    var rackOpen = false
        private set
    var tab = Tab.RIFLE
        private set
    /** The gun shown in the rack, and each gun's parts as tried here. */
    var viewed: WeaponSpec = Arsenal.KESTREL_AR
        private set
    private val builds = HashMap<String, Build>()
    /** The part tapped last (its card says how it works and what it changes). */
    private var looking: Attachment? = null
    private var lookingSlot: AttachSlot? = null
    /** What's on the line: in hand, and the tactical slots. */
    var primary: Build = Loadout.DEFAULT.primary
        private set
    var secondary: Build = Loadout.DEFAULT.secondary
        private set
    var tactical1 = Tactical.FRAG
        private set
    var tactical2 = Tactical.FLASH
        private set
    private var tacSlot = 1
    private var note: String? = null

    private class Hit(val box: RectF, val action: () -> Unit)
    private val hits = ArrayList<Hit>()
    private val hudHits = ArrayList<Hit>()

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL) }
    private val gold = 0xFFE8C547.toInt()
    private val green = 0xFF8FD18F.toInt()
    private val red = 0xFFFF8A6A.toInt()

    /** In through the range door: your own loadout in hand, the rack shut. */
    fun open() {
        val l = Loadout.decode(settings.loadout)
        builds.clear()
        settings.builds.split(';').mapNotNull { Build.decode(it) }.forEach { builds[it.weapon.id] = it }
        primary = l.primary; secondary = l.secondary
        tactical1 = l.tactical1; tactical2 = l.tactical2
        builds[primary.weapon.id] = primary
        builds[secondary.weapon.id] = secondary
        show(primary.weapon)
        rackOpen = false
        note = null
    }

    fun openRack() { rackOpen = true; note = null }

    fun closeRack() { rackOpen = false }

    private fun buildOf(w: WeaponSpec) = builds[w.id] ?: Build.default(w)

    /** Shows [w] in the rack, on its kind's tab. */
    fun show(w: WeaponSpec) {
        viewed = w
        tab = Tab.values().first { it.name == w.cls.name }
        looking = null
        lookingSlot = null
    }

    fun showTab(t: Tab) {
        tab = t
        Arsenal.all.plus(Arsenal.secondaries).firstOrNull { it.cls.name == t.name }?.let { if (viewed.cls.name != t.name) show(it) }
        tab = t
    }

    /** Fits [a] to the gun on show (or takes it off), and shows what it does. */
    fun fit(a: Attachment) {
        val b = buildOf(viewed)
        looking = a
        lookingSlot = a.slot
        if (!viewed.accepts(a)) return
        sound(if (b.has(a)) SoundId.ATTACH_REMOVE else when (a.slot) {
            AttachSlot.OPTIC -> SoundId.ATTACH_RAIL
            AttachSlot.MUZZLE -> SoundId.ATTACH_SCREW
            AttachSlot.MAGAZINE -> SoundId.ATTACH_MAG
            AttachSlot.UNDERBARREL -> SoundId.ATTACH_CLAMP
        })
        builds[viewed.id] = b.toggle(a)
    }

    private val isSecondary get() = viewed in Arsenal.secondaries

    /** TRY IT: the gun on show goes in your hands; returns which hand (0 primary, 1 secondary). */
    fun tryIt(): Int {
        val b = buildOf(viewed)
        sound(if (viewed.melee) SoundId.GUN_HANDLE else SoundId.GUN_RACK)
        if (isSecondary) secondary = b else primary = b
        rackOpen = false
        return if (isSecondary) 1 else 0
    }

    /** USE ON OPERATIONS: the gun on show (with its parts) and the grenades become your loadout. */
    fun useOnOps() {
        val b = buildOf(viewed)
        val l = Loadout.decode(settings.loadout)
        val n = if (isSecondary) l.copy(secondary = b) else l.copy(primary = b)
        settings.loadout = n.copy(tactical1 = tactical1, tactical2 = tactical2).encode()
        val all = HashMap<String, Build>()
        settings.builds.split(';').mapNotNull { Build.decode(it) }.forEach { all[it.weapon.id] = it }
        all[b.weapon.id] = b
        settings.builds = all.values.joinToString(";") { it.encode() }
        settings.save()
        sound(SoundId.UI_CONFIRM)
        note = "${viewed.name} is your ${if (isSecondary) "sidearm" else "main gun"} on operations now"
    }

    // ------------------------------------------------------------------ while you shoot

    private val rackBtn = RectF()
    private val leaveBtn = RectF()

    /** The range's own buttons, the hit feed and the distance marks, over the game. */
    fun drawHud(c: Canvas, w: World, r: Renderer, view: RectF, safe: RectF) {
        val d = baseDensity
        hudHits.clear()
        // Distance (or what it is) under every target.
        text.textAlign = Paint.Align.CENTER
        text.textSize = 10f * d
        for ((a, i) in w.rangeTargets) {
            val t = RangeLevel.targets[i]
            val sx = r.screenX(a.x, view)
            val sy = r.screenY(a.y, view) + 22f * d
            if (sx < -50f || sx > view.right + 50f || sy < -50f || sy > view.bottom + 50f) continue
            text.color = 0xDDFFFFFF.toInt()
            c.drawFitted(t.note, sx, sy, 110f * d, text, outline = 2.5f * d)
        }
        // What each hit did, rising off the target for a moment.
        for (h in w.rangeHits) {
            val age = w.time - h.at
            if (age > 1.3f) continue
            val a = w.rangeTargets.entries.firstOrNull { it.value == h.target }?.key ?: continue
            val sx = r.screenX(a.x, view) + ((h.at * 37f) % 1f - 0.5f) * 30f * d
            val sy = r.screenY(a.y, view) - 26f * d - age * 30f * d
            val label = (if (h.zone?.name == "HEAD") "HEAD " else "") + h.damage.roundToInt() + (if (h.killed) " ✕" else "")
            text.textSize = (if (h.killed) 15f else 12.5f) * d
            text.color = when { h.killed -> red; h.zone?.name == "HEAD" -> gold; h.soaked > 0f -> 0xFF9FC8FF.toInt(); else -> Color.WHITE }
            text.alpha = (255 * min(1f, (1.3f - age) * 3f)).toInt()
            c.drawText(label, sx, sy, text)
            text.alpha = 255
        }

        // Along the top: GUN RACK, what's in hand, LEAVE.
        val top = safe.top + 8f * d
        val bh = 34f * d
        val mid = safe.centerX()
        val stripW = min(safe.width() * 0.42f, 320f * d)
        val strip = RectF(mid - stripW / 2f, top, mid + stripW / 2f, top + bh)
        p.color = 0xCC0B0E12.toInt()
        c.drawRoundRect(strip, 10f * d, 10f * d, p)
        val hand = w.player.weapon.spec
        val inHand = if (w.player.weaponIndex == 0) primary else secondary
        text.textAlign = Paint.Align.CENTER
        text.textSize = 9f * d
        text.color = 0xAAE8C547.toInt()
        c.drawFitted("FIRING RANGE · ${hand.cls.label.uppercase()}", mid, top + 12f * d, stripW - 16f * d, text)
        text.textSize = 12f * d
        text.color = Color.WHITE
        val parts = inHand.attachments.joinToString(" · ") { it.label }
        c.drawFitted(hand.name + if (parts.isNotEmpty()) "  ·  $parts" else "", mid, top + 27f * d, stripW - 16f * d, text)
        rackBtn.set(strip.left - 8f * d - 110f * d, top, strip.left - 8f * d, top + bh)
        leaveBtn.set(strip.right + 8f * d, top, strip.right + 8f * d + 84f * d, top + bh)
        button(c, rackBtn, "GUN RACK", true, d)
        button(c, leaveBtn, "LEAVE", false, d)

        // Shots, hits, and the last few hits, down the left.
        val shots = w.rangeShots
        val landed = w.rangeHits.size
        // A word on where to look, under the strip.
        plain.textAlign = Paint.Align.CENTER
        plain.textSize = 9.5f * d
        plain.color = 0xDDFFFFFF.toInt()
        c.drawFitted("Walk the line: armour, cover and a walker further down · VIEW for the far targets · hold still to steady",
            mid, top + bh + 15f * d, safe.width() * 0.62f, plain, outline = 2.5f * d)
        val x0 = safe.left + 12f * d
        var y = safe.top + 150f * d
        // A dark card behind the tally, so it reads over the ground.
        // As many recent hits as fit above the move stick (the same size as Controls makes it).
        val stickR = min(view.height() * 0.18f, 74f * d)
        val stickTop = safe.bottom - 20f * d - stickR * 2f
        val room = ((stickTop - 10f * d - (y + 15f * d)) / (13f * d)).toInt().coerceIn(0, 6)
        val feedN = min(room, w.rangeHits.size)
        p.color = 0x99000000.toInt()
        c.drawRoundRect(RectF(x0 - 8f * d, y - 14f * d, x0 + 236f * d, y + 6f * d + feedN * 13f * d), 8f * d, 8f * d, p)
        text.textAlign = Paint.Align.LEFT
        text.textSize = 10f * d
        text.color = 0xCCFFFFFF.toInt()
        val pct = if (shots > 0) " · ${(100f * min(landed, shots * hand.pellets) / (shots * hand.pellets).coerceAtLeast(1)).roundToInt()}% ON TARGET" else ""
        c.drawFitted("SHOTS $shots · HITS $landed$pct", x0, y, 220f * d, text, outline = 2.5f * d)
        y += 15f * d
        plain.textAlign = Paint.Align.LEFT
        plain.textSize = 10f * d
        for (h in w.rangeHits.takeLast(feedN).asReversed()) {
            val zone = h.zone?.name?.lowercase() ?: "body"
            val s = "${h.distance.roundToInt()} m · $zone · ${h.damage.roundToInt()}" +
                (if (h.soaked > 0.5f) " (armour took ${h.soaked.roundToInt()})" else "") + (if (h.killed) " · DROPPED" else "")
            plain.color = if (h.killed) red else 0xDDFFFFFF.toInt()
            c.drawFitted(s, x0, y, 230f * d, plain, outline = 2.5f * d)
            y += 13f * d
        }
    }

    /** A touch on the range's own buttons (true: it was theirs). */
    fun onHudTouch(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN && e.actionMasked != MotionEvent.ACTION_POINTER_DOWN) return false
        val i = e.actionIndex
        val x = e.getX(i)
        val y = e.getY(i)
        if (rackBtn.contains(x, y)) { sound(SoundId.UI_CONFIRM); show(if (rackHand == 1) secondary.weapon else primary.weapon); openRack(); return true }
        if (leaveBtn.contains(x, y)) { sound(SoundId.UI_BACK); onLeave(); return true }
        return false
    }

    /** Which hand the range has you holding (set by the game each frame). */
    var rackHand = 0

    // ------------------------------------------------------------------ the rack

    /** The rack: tabs along the top; the guns, the gun on show and its parts below. */
    fun drawRack(c: Canvas, w: Float, h: Float, safe: RectF) {
        density = baseDensity * min(1f, min(safe.width() / (720f * baseDensity), safe.height() / (350f * baseDensity)))
        val d = density
        hits.clear()
        p.color = 0xFF080A0E.toInt()
        c.drawRect(0f, 0f, w, h, p)
        val pad = 12f * d
        val left = safe.left + pad
        val right = safe.right - pad
        var y = safe.top + pad
        text.textAlign = Paint.Align.LEFT
        text.textSize = 17f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText("GUN RACK", left, y + 15f * d, text)
        // Tabs.
        var x = left + 96f * d
        text.textSize = 9.5f * d
        val tabsRight = right - 76f * d
        val tabW = (tabsRight - x - 4f * d * (Tab.values().size - 1)) / Tab.values().size
        for (t in Tab.values()) {
            val box = RectF(x, y, x + tabW, y + 22f * d)
            chip(c, box, t.label, t == tab)
            hits.add(Hit(box) { sound(SoundId.UI_CLICK); showTab(t) })
            x += tabW + 4f * d
        }
        val back = RectF(right - 70f * d, y, right, y + 22f * d)
        chip(c, back, "‹ RANGE", false)
        hits.add(Hit(back) { sound(SoundId.UI_BACK); closeRack() })
        y += 30f * d
        val body = RectF(left, y, right, safe.bottom - pad)
        when (tab) {
            Tab.GRENADES -> drawGrenades(c, body)
            Tab.BASICS -> drawBasics(c, body)
            else -> drawGuns(c, body)
        }
    }

    private fun drawGuns(c: Canvas, box: RectF) {
        val d = density
        val guns = (Arsenal.all + Arsenal.secondaries.filter { it.melee }).filter { it.cls.name == tab.name }
        if (viewed !in guns) viewed = guns.first()
        // The guns of this kind, one under the other.
        val listW = box.width() * 0.2f
        val gap = 6f * d
        val ch = min(56f * d, (box.height() - gap * (guns.size - 1)) / guns.size)
        for ((k, g) in guns.withIndex()) {
            val cb = RectF(box.left, box.top + k * (ch + gap), box.left + listW, box.top + k * (ch + gap) + ch)
            val sel = g.id == viewed.id
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(cb, 8f * d, 8f * d, p)
            if (sel) stroke(c, cb, gold)
            pictures.draw(c, buildOf(g), RectF(cb.left + 6f * d, cb.top + 4f * d, cb.right - 6f * d, cb.bottom - 15f * d))
            text.textAlign = Paint.Align.LEFT
            text.textSize = 9.5f * d
            text.color = Color.WHITE
            val held = primary.weapon.id == g.id || secondary.weapon.id == g.id
            c.drawFitted(g.name + if (held) "  ✓" else "", cb.left + 7f * d, cb.bottom - 5f * d, cb.width() - 12f * d, text)
            hits.add(Hit(cb) { if (g.id != viewed.id) sound(SoundId.GUN_HANDLE); show(g) })
        }

        // The gun on show: name, what it is, picture, numbers, shots to drop.
        val midL = box.left + listW + 10f * d
        val midR = box.left + box.width() * 0.6f
        val mw = midR - midL
        val b = buildOf(viewed)
        val s = b.spec
        text.textAlign = Paint.Align.LEFT
        text.textSize = 15f * d
        text.color = Color.WHITE
        c.drawFitted(viewed.name, midL, box.top + 13f * d, mw, text)
        plain.textAlign = Paint.Align.LEFT
        plain.textSize = 9f * d
        plain.color = 0xCCFFFFFF.toInt()
        var y = box.top + 26f * d
        for (l in wrapText((RangeNotes.about[viewed.id] ?: "") + " " + RangeNotes.what(viewed.cls), plain, mw).take(3)) {
            c.drawText(l, midL, y, plain); y += 11f * d
        }
        val pic = RectF(midL + 10f * d, y, midR - 10f * d, y + min(62f * d, box.height() * 0.22f))
        pictures.draw(c, b, pic)
        y = pic.bottom + 6f * d
        // Numbers in two columns.
        val figs = RangeNotes.figures(s)
        val colW = (mw - 10f * d) / 2f
        val rowH = 11.5f * d
        for ((i, f) in figs.withIndex()) {
            val fx = midL + (i % 2) * (colW + 10f * d)
            val fy = y + (i / 2) * rowH
            plain.color = 0x99FFFFFF.toInt()
            plain.textSize = 8.5f * d
            plain.textAlign = Paint.Align.LEFT
            c.drawFitted(f.label, fx, fy + 8f * d, colW * 0.58f, plain)
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 9f * d
            val base = RangeNotes.figures(viewed).getOrNull(i)?.value ?: f.value
            text.color = when { kotlin.math.abs(base - f.value) < 0.01f -> Color.WHITE; (f.value > base) == f.higherIsBetter -> green; else -> red }
            c.drawFitted(f.show(), fx + colW, fy + 8f * d, colW * 0.42f, text)
        }
        y += ((figs.size + 1) / 2) * rowH + 6f * d
        if (!viewed.melee) {
            // Shots to drop a target, by distance: body / head.
            val dists = listOf(5, 10, 20, 30, 40, 55)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 8.5f * d
            text.color = 0xAAE8C547.toInt()
            c.drawFitted("SHOTS TO DROP A MAN  ·  BODY / HEAD", midL, y + 8f * d, mw, text)
            y += 12f * d
            val cw = mw / dists.size
            for ((k, m) in dists.withIndex()) {
                val cx = midL + cw * k + cw / 2f
                text.textAlign = Paint.Align.CENTER
                text.textSize = 8f * d
                text.color = 0x99FFFFFF.toInt()
                c.drawText("$m m", cx, y + 8f * d, text)
                val bodyN = RangeNotes.shotsToDrop(s, m.toFloat(), false)
                val headN = RangeNotes.shotsToDrop(s, m.toFloat(), true)
                text.textSize = 10f * d
                text.color = if (bodyN == null) 0x55FFFFFF else if (bodyN == 1) gold else Color.WHITE
                c.drawText(if (bodyN == null) "—" else "$bodyN / $headN", cx, y + 20f * d, text)
            }
            y += 24f * d
            if (s.pellets > 1) {
                plain.textAlign = Paint.Align.LEFT
                plain.textSize = 8f * d
                plain.color = 0x88FFFFFF.toInt()
                c.drawFitted("Shotguns: if every pellet lands. Further out, fewer do.", midL, y + 6f * d, mw, plain)
            }
        }

        // The parts: a row per slot, then how the one tapped works and what it changes, then the buttons.
        val rx = midR + 12f * d
        val rw = box.right - rx
        val foot = RectF(rx, box.bottom - 34f * d, box.right, box.bottom)
        val slots = AttachSlot.values().filter { sl -> Attachment.values().any { it.slot == sl && viewed.accepts(it) } }
        var ry = box.top
        text.textAlign = Paint.Align.LEFT
        text.textSize = 10f * d
        text.color = 0xFFE8D9A8.toInt()
        c.drawText(if (viewed.melee) "NO PARTS FOR A BLADE" else if (slots.isEmpty()) "NOTHING FITS THIS ONE" else "PARTS · TAP TO FIT OR TAKE OFF", rx, ry + 9f * d, text)
        ry += 14f * d
        val chipH = 21f * d
        for (sl in slots) {
            text.textAlign = Paint.Align.LEFT
            text.textSize = 8f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText(sl.label, rx, ry + 8f * d, text)
            ry += 10f * d
            val opts = Attachment.values().filter { it.slot == sl && viewed.accepts(it) }
            val ow = (rw - 4f * d * (opts.size - 1)) / opts.size
            for ((k, a) in opts.withIndex()) {
                val ob = RectF(rx + k * (ow + 4f * d), ry, rx + k * (ow + 4f * d) + ow, ry + chipH)
                val on = b.has(a)
                p.color = if (on) gold else 0x26FFFFFF
                c.drawRoundRect(ob, 6f * d, 6f * d, p)
                if (a == looking) stroke(c, ob, Color.WHITE)
                text.textAlign = Paint.Align.CENTER
                text.textSize = 9f * d
                text.color = if (on) 0xFF101010.toInt() else Color.WHITE
                c.drawFitted(a.label, ob.centerX(), ob.centerY() + 3.5f * d, ob.width() - 6f * d, text)
                hits.add(Hit(ob) { fit(a) })
            }
            ry += chipH + 5f * d
        }
        // How the part tapped works and what it changes (or, before one's tapped, how to read the numbers).
        val infoBox = RectF(rx, ry + 2f * d, box.right, foot.top - 16f * d)
        p.color = 0x16FFFFFF
        c.drawRoundRect(infoBox, 8f * d, 8f * d, p)
        var iy = infoBox.top + 13f * d
        val iw = infoBox.width() - 16f * d
        val ix = infoBox.left + 8f * d
        val look = looking?.takeIf { viewed.accepts(it) }
        if (look != null) {
            val fitted = b.has(look)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10.5f * d
            text.color = gold
            c.drawFitted(look.label + if (fitted) "  ·  FITTED" else "  ·  OFF", ix, iy, iw, text)
            iy += 12f * d
            plain.textAlign = Paint.Align.LEFT
            plain.textSize = 8.5f * d
            plain.color = 0xDDFFFFFF.toInt()
            for (l in wrapText(RangeNotes.how(look), plain, iw).take(3)) { c.drawText(l, ix, iy, plain); iy += 10.5f * d }
            iy += 3f * d
            // What it does to this gun: without it → with it.
            val without = if (fitted) b.toggle(look) else b
            for ((x0, y0, better) in RangeNotes.changes(without, look).take(((infoBox.bottom - iy) / (10.5f * d)).toInt().coerceAtLeast(0))) {
                plain.color = 0xAAFFFFFF.toInt()
                c.drawFitted(x0.label, ix, iy, iw * 0.45f, plain)
                text.textAlign = Paint.Align.RIGHT
                text.textSize = 9f * d
                text.color = if (better) green else red
                val v = if (x0.label == "BIPOD") (if (y0.value > 0f) "none → on" else "on → none") else "${x0.show()}  →  ${y0.show()}"
                c.drawFitted(v, ix + iw, iy, iw * 0.55f, text)
                iy += 10.5f * d
            }
        } else {
            plain.textAlign = Paint.Align.LEFT
            plain.textSize = 8.5f * d
            plain.color = 0xBBFFFFFF.toInt()
            val intro = if (viewed.melee) "Blades take no parts. Walk up behind a target, or catch one that hasn't seen you, and one strike drops it."
                else "Tap a part to fit it and read how it works. Numbers in green got better, in red worse, against the bare gun. Then TRY IT on the line and feel the difference."
            for (l in wrapText(intro, plain, iw)) { if (iy > infoBox.bottom - 4f * d) break; c.drawText(l, ix, iy, plain); iy += 10.5f * d }
        }
        note?.let {
            text.textAlign = Paint.Align.CENTER
            text.textSize = 9f * d
            text.color = green
            c.drawFitted(it, foot.centerX(), foot.top - 5f * d, foot.width(), text)
        }
        val bw = (foot.width() - 8f * d) / 2f
        val tryBox = RectF(foot.left, foot.top, foot.left + bw, foot.bottom)
        val opsBox = RectF(tryBox.right + 8f * d, foot.top, foot.right, foot.bottom)
        button(c, tryBox, "TRY IT  ›", true, d)
        button(c, opsBox, "USE ON OPERATIONS", false, d)
        hits.add(Hit(tryBox) { pendingTry = tryIt() })
        hits.add(Hit(opsBox) { useOnOps() })
    }

    /** Set by TRY IT: the hand to hold (the game arms the range with it, then clears it). */
    var pendingTry: Int? = null

    private fun drawGrenades(c: Canvas, box: RectF) {
        val d = density
        // Which slot you're choosing for, then the six.
        val sw = 120f * d
        for (k in 1..2) {
            val sb = RectF(box.left + (k - 1) * (sw + 8f * d), box.top, box.left + (k - 1) * (sw + 8f * d) + sw, box.top + 30f * d)
            val t = if (k == 1) tactical1 else tactical2
            p.color = if (tacSlot == k) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(sb, 8f * d, 8f * d, p)
            if (tacSlot == k) stroke(c, sb, gold)
            text.textAlign = Paint.Align.CENTER
            text.textSize = 8f * d
            text.color = 0x99FFFFFF.toInt()
            c.drawText("TACTICAL $k", sb.centerX(), sb.top + 11f * d, text)
            text.textSize = 11f * d
            text.color = Color.WHITE
            c.drawFitted(t.label, sb.centerX(), sb.top + 25f * d, sw - 10f * d, text)
            hits.add(Hit(sb) { sound(SoundId.UI_CLICK); tacSlot = k })
        }
        plain.textAlign = Paint.Align.LEFT
        plain.textSize = 9f * d
        plain.color = 0xAAFFFFFF.toInt()
        c.drawFitted("Pick a slot, then a grenade. On the range you never run out: throw at the targets and watch what each does.",
            box.left + 2 * (sw + 8f * d), box.top + 19f * d, box.width() - 2 * (sw + 8f * d), plain)
        val all = Tactical.values()
        val top = box.top + 40f * d
        val colW = (box.width() - 10f * d) / 2f
        val rh = min(52f * d, (box.bottom - 40f * d - top) / 3f)
        for ((i, t) in all.withIndex()) {
            val tb = RectF(box.left + (i % 2) * (colW + 10f * d), top + (i / 2) * rh, box.left + (i % 2) * (colW + 10f * d) + colW, top + (i / 2) * rh + rh - 6f * d)
            val sel = t == (if (tacSlot == 1) tactical1 else tactical2)
            p.color = if (sel) 0x40E8C547 else 0x22FFFFFF
            c.drawRoundRect(tb, 8f * d, 8f * d, p)
            if (sel) stroke(c, tb, gold)
            text.textAlign = Paint.Align.LEFT
            text.textSize = 12.5f * d
            text.color = Color.WHITE
            c.drawFitted(t.label, tb.left + 10f * d, tb.top + tb.height() * 0.42f, tb.width() - 20f * d, text)
            plain.textSize = 9f * d
            plain.color = 0xBBFFFFFF.toInt()
            c.drawFitted(t.note, tb.left + 10f * d, tb.top + tb.height() * 0.78f, tb.width() - 20f * d, plain)
            hits.add(Hit(tb) { sound(SoundId.TAC_PICK); if (tacSlot == 1) tactical1 = t else tactical2 = t })
        }
        val foot = RectF(box.right - 260f * d, box.bottom - 34f * d, box.right, box.bottom)
        val bw = (foot.width() - 8f * d) / 2f
        val tryBox = RectF(foot.left, foot.top, foot.left + bw, foot.bottom)
        val opsBox = RectF(tryBox.right + 8f * d, foot.top, foot.right, foot.bottom)
        button(c, tryBox, "TO THE LINE  ›", true, d)
        button(c, opsBox, "USE ON OPERATIONS", false, d)
        hits.add(Hit(tryBox) { sound(SoundId.UI_CONFIRM); rackOpen = false; pendingTry = rackHand })
        hits.add(Hit(opsBox) {
            val l = Loadout.decode(settings.loadout)
            settings.loadout = l.copy(tactical1 = tactical1, tactical2 = tactical2).encode()
            settings.save()
            sound(SoundId.UI_CONFIRM)
            note = "${tactical1.label} and ${tactical2.label} go with you on operations now"
        })
        note?.let {
            text.textAlign = Paint.Align.RIGHT
            text.textSize = 9f * d
            text.color = green
            c.drawFitted(it, box.right, foot.top - 6f * d, box.width(), text)
        }
    }

    private fun drawBasics(c: Canvas, box: RectF) {
        val d = density
        val colW = (box.width() - 14f * d) / 2f
        val perCol = (RangeNotes.basics.size + 1) / 2
        val rh = box.height() / perCol
        for ((i, pair) in RangeNotes.basics.withIndex()) {
            val (title, body) = pair
            val x = box.left + (i / perCol) * (colW + 14f * d)
            var y = box.top + (i % perCol) * rh + 10f * d
            text.textAlign = Paint.Align.LEFT
            text.textSize = 10.5f * d
            text.color = gold
            c.drawText(title, x, y, text)
            y += 12f * d
            plain.textAlign = Paint.Align.LEFT
            plain.textSize = 9f * d
            plain.color = 0xDDFFFFFF.toInt()
            for (l in wrapText(body, plain, colW).take(((rh - 16f * d) / (10.5f * d)).toInt().coerceAtLeast(1))) { c.drawText(l, x, y, plain); y += 10.5f * d }
        }
    }

    /** A touch on the rack. */
    fun onRackTouch(e: MotionEvent) {
        if (e.actionMasked != MotionEvent.ACTION_UP) return
        hits.lastOrNull { it.box.contains(e.x, e.y) }?.action?.invoke()
    }

    // ------------------------------------------------------------------ drawing bits

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean, d: Float) {
        p.color = if (main) gold else 0xCC2A2F36.toInt()
        c.drawRoundRect(box, 9f * d, 9f * d, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 11.5f * d
        text.color = if (main) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 4f * d, box.width() - 10f * d, text)
    }

    private fun chip(c: Canvas, box: RectF, label: String, selected: Boolean) {
        val d = density
        p.color = if (selected) gold else 0x26FFFFFF
        c.drawRoundRect(box, box.height() / 2f, box.height() / 2f, p)
        text.textAlign = Paint.Align.CENTER
        text.textSize = 9f * d
        text.color = if (selected) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 3.2f * d, box.width() - 8f * d, text)
    }

    private fun stroke(c: Canvas, box: RectF, color: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * density
        p.color = color
        c.drawRoundRect(box, min(8f * density, box.height() / 2f), min(8f * density, box.height() / 2f), p)
        p.style = Paint.Style.FILL
    }
}
