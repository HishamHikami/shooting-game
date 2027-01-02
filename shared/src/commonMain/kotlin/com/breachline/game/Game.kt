package com.breachline.game

import com.breachline.game.core.AimAssist
import com.breachline.game.core.Campaign
import com.breachline.game.core.HvtState
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Merit
import com.breachline.game.core.MeritGroup
import com.breachline.game.core.Phase
import com.breachline.game.core.RangeLevel
import com.breachline.game.core.Role
import com.breachline.game.core.Save
import com.breachline.game.core.SoundId
import com.breachline.game.core.World
import com.siegeline.gfx.BitmapFactory
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.Color
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.ceil
import kotlin.math.min

/** What the game needs from the platform it runs on. */
interface Platform {
    val prefs: Prefs
    val sound: SoundOut
    /** A file packed with the app (assets/ on Android), or null. */
    fun asset(path: String): ByteArray?
    /** A short buzz (a hit, a blast). */
    fun haptic()
}

/**
 * The whole app, on any platform: the title and its menus, the briefing, the loadout, the mission and the
 * end screen. A platform host gives it a size, frames, touches and a canvas, and supplies storage, sound,
 * asset files and a buzz ([Platform]).
 */
class Game(private val platform: Platform, private val density: Float, saves: Boolean = true) {
    enum class Screen { TITLE, BRIEFING, LOADOUT, SQUAD, PLAYING, END, SAVES, BASE, INTRO }

    /**
     * The app opens on the intro every time, then the last career played picks up (see [startCareer]),
     * unless [saves] is false (tests, screenshots: straight to the menu).
     */
    var screen = if (saves) Screen.INTRO else Screen.TITLE
        private set
    var world: World? = null
        private set
    private val input = Input()
    private val controls = Controls(density)
    private val renderer = Renderer(density)
    private val miniMap = MiniMap(density)
    private val guide = Guide(density)
    /** A tutorial tip on screen (the mission waits), and how long it's been up. */
    var tip: Tip? = null
        private set
    private var tipTime = 0f
    /** The mission-start tip has had its chance in this mission. */
    private var tipsStarted = false
    private val audio = Audio(platform.sound) { platform.asset("voice/index.tsv")?.decodeToString() }
    val settings = Settings(platform.prefs)
    private val pictures = WeaponPictures { path -> platform.asset(path)?.let { BitmapFactory.decodeByteArray(it) } }
    private val loadoutPanel = LoadoutPanel(settings, density, pictures) { audio.ui(it) }
    private val squadPanel = SquadPanel(settings, density) { audio.ui(it) }
    private val menu = Menu(density, settings, renderer,
        onContinue = { continueMission() },
        onPlay = { openBriefing() },
        onLoadout = { openLoadout() },
        onSquad = { openSquad() },
        onBase = { openBase() },
        onSaves = { openSaves() },
        onCampaign = { beginCampaign() },
        onOptionsChanged = { applyOptions() },
        onClick = { audio.ui(it) },
    )
    private val briefing = Briefing(density,
        onDeploy = { audio.ui(SoundId.UI_CONFIRM); startMission() },
        onLoadout = { audio.ui(SoundId.UI_CONFIRM); openLoadout(fromBriefing = true) },
        onSquad = { audio.ui(SoundId.UI_CONFIRM); openSquad(fromBriefing = true) },
        onBack = { audio.ui(SoundId.UI_BACK); if (briefingFromBase) openBase(fresh = false) else goTitle() },
        squad = { settings.squad() },
        outcomes = { settings.outcomes },
        standing = { com.breachline.game.core.Roster.ALL.filter { it.id !in settings.fallen } },
    )
    private val savesPanel = SavesPanel(settings, density) { audio.ui(it) }
    private val intro = IntroPanel(density) { audio.ui(it) }
    private val basePanel = BasePanel(settings, density, { audio.ui(it) },
        say = { audio.sayLine(it) },
        onSquad = { openSquad(fromBase = true) },
        onDeploy = { openBriefing() },
        onMenu = { goTitle() },
        onLoadout = { openLoadout(fromBase = true) },
        onRange = { openRange() },
        renderer = renderer,
    )
    private val rangePanel = RangePanel(settings, density, pictures, { audio.ui(it) }, onLeave = { leaveRange() })
    /** Where the loadout goes back to when you're done with it. */
    private var loadoutReturn = Screen.TITLE
    /** The checkpoint already written to storage. */
    private var savedVersion = -1

    private var frameDt = 1f / 60f
    private var screenTime = 0f

    private val viewRect = RectF()
    /** Room at each edge of the screen for a notch, camera cut-out, rounded corners or home bar. */
    var topInset = 0f
        set(v) { if (field != v) { field = v; relayout() } }
    var leftInset = 0f
        set(v) { if (field != v) { field = v; relayout() } }
    var rightInset = 0f
        set(v) { if (field != v) { field = v; relayout() } }
    var bottomInset = 0f
        set(v) { if (field != v) { field = v; relayout() } }
    /**
     * The fold of a half-open foldable (iPhone Duo) in pixels, or null: the weapon card and the tip and
     * pause cards keep off it. Fully open or closed there's none.
     */
    var fold: RectF? = null
        set(v) {
            val same = v == null && field == null || v != null && field.let { it != null && it.left == v.left && it.top == v.top && it.right == v.right && it.bottom == v.bottom }
            if (!same) { field = v; relayout() }
        }
    var width = 0
        private set
    var height = 0
        private set

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // A bet you're offered on an operation: take it or leave it.
    private val betYes = RectF()
    private val betNo = RectF()

    // Buttons on the end screen.
    private val checkpointBox = RectF()
    private val retryBox = RectF()
    private val menuBox = RectF()
    private val nextOpBox = RectF()
    private val baseBox = RectF()

    init {
        applyOptions()
        if (screen == Screen.INTRO) openIntro()
    }

    private val level: Level get() = Campaign.level(settings.level)

    private fun applyOptions() {
        audio.effects = settings.sound
        audio.voices = settings.voices
        audio.realVoices = settings.realVoices
        renderer.viewScale = VIEW_SCALES[settings.viewZoom.coerceIn(0, VIEW_SCALES.size - 1)]
    }

    /** The app's gone into the background: let go of any fingers still down. */
    fun pause() {
        controls.reset()
    }

    fun release() = audio.release()

    /** Back button: out of a sub-screen or a mission, back to the title. Returns false if the app should close. */
    fun onBack(): Boolean {
        when (screen) {
            Screen.LOADOUT -> if (!loadoutPanel.back()) { if (setup) openSquad() else leaveLoadout() }
            Screen.SQUAD -> if (setup) { setup = false; goTitle() } else leaveSquad()
            Screen.INTRO -> intro.skip()
            Screen.BRIEFING -> if (briefingFromBase) openBase(fresh = false) else goTitle()
            Screen.BASE -> goTitle()
            Screen.SAVES -> return false
            Screen.PLAYING, Screen.END -> if (world?.practice == true) { if (rangePanel.rackOpen) rangePanel.closeRack() else leaveRange() } else goTitle()
            Screen.TITLE -> return menu.back().also { if (it) audio.ui(SoundId.UI_BACK) }
        }
        return true
    }

    private fun goTitle() {
        screen = Screen.TITLE
        screenTime = 0f
        controls.reset()
    }

    /**
     * The screen's size in pixels (landscape). The map fills it; the controls sit over it. A foldable
     * changes it mid-game (iPhone Duo opened or closed): a running mission then waits, with every finger
     * let go, until the player taps.
     */
    fun resize(w: Int, h: Int) {
        val changed = width > 0 && height > 0 && (w != width || h != height)
        width = w
        height = h
        relayout()
        if (changed && screen == Screen.PLAYING) {
            controls.reset()
            if (world?.phase == Phase.PLAYING && tip == null) { tip = SCREEN_CHANGED; tipTime = 0f }
        }
    }

    private fun relayout() {
        viewRect.set(0f, 0f, width.toFloat(), height.toFloat())
        renderer.insets(leftInset, topInset, rightInset)
        miniMap.layout(width.toFloat(), topInset, rightInset)
        renderer.miniMapBox = miniMap.box
        controls.miniBox = miniMap.box
        controls.fold = fold
        if (width > 0) controls.layout(width, height, leftInset, topInset, rightInset, bottomInset)
    }

    /** One frame: [dt] seconds of game, then [draw]. */
    fun frame(dt: Float) {
        frameDt = dt
        step(dt)
    }

    fun step(dt: Float) {
        screenTime += dt
        if (screen == Screen.BRIEFING) briefing.update(dt)
        if (screen == Screen.SQUAD) squadPanel.update(dt)
        if (screen == Screen.SAVES) savesPanel.update(dt)
        if (screen == Screen.INTRO) { intro.update(dt); if (intro.done) startCareer() }
        if (screen == Screen.BASE) basePanel.update(dt)
        if (screen != Screen.PLAYING && screen != Screen.END) return
        val w = world ?: return
        if (w.practice) { stepRange(w, dt); return }
        // A tutorial tip is up: the mission waits until it's read.
        if (screen == Screen.PLAYING && tip != null) { tipTime += dt; return }
        controls.fill(input)
        controls.releaseToFire = settings.releaseToFire
        w.releaseToFire = settings.releaseToFire
        w.aimSensitivity = settings.aimSensitivity
        w.aimAssistLevel = AimAssist.entries[settings.aimAssist.coerceIn(0, 2)]
        val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
        val sub = dt / n
        repeat(n) { w.update(sub, input) }
        // A squadmate killed is gone for good, saved this moment: quitting or a checkpoint won't undo it.
        for (id in w.fallen) settings.markFallen(id, w.level.number)
        miniMap.update(w)
        guide.update(w, settings.hints)
        if (guide.stepDone) audio.ui(SoundId.UI_CONFIRM)
        renderer.toastOffset = if (guide.bannerUp(w)) 36f * density else 0f
        if (screen == Screen.PLAYING && settings.tips && w.phase == Phase.PLAYING) {
            Tips.check(w, settings.seenTips, tipsStarted)?.let { t ->
                tip = t; tipTime = 0f
                controls.reset()
                audio.ui(SoundId.UI_CLICK)
            }
            tipsStarted = true
        }
        var buzz = false
        for (s in w.sounds) if (s.id == SoundId.HURT || s.id == SoundId.FLASH_BANG || s.id == SoundId.EXPLOSION) buzz = true
        if (buzz && settings.vibration) platform.haptic()
        audio.play(w.sounds, w.player)
        audio.playVoices(w.voices, w.player, w.playerTeam, w.time)
        renderer.caption = if (w.time < audio.captionUntil) audio.caption else ""
        w.sounds.clear()
        w.voices.clear()
        // A new checkpoint is kept on the phone, so CONTINUE works even after closing the app.
        if (w.saveVersion != savedVersion && w.phase == Phase.PLAYING) {
            savedVersion = w.saveVersion
            w.lastSave?.let { settings.checkpoint = it.encode(); settings.save() }
        }
        if (screen == Screen.PLAYING && w.phase != Phase.PLAYING && w.phaseTime > 1.6f) {
            screen = Screen.END
            screenTime = 0f
            controls.reset()
            settings.record(w, stars(w))
        }
    }

    /** A frame on the firing range: like an operation, but nothing's saved, and it waits while the rack is open. */
    private fun stepRange(w: World, dt: Float) {
        rangePanel.pendingTry?.let { hand ->
            rangePanel.pendingTry = null
            w.arm(rangePanel.primary, rangePanel.secondary, rangePanel.tactical1, rangePanel.tactical2, hand)
            controls.reset()
        }
        rangePanel.rackHand = w.player.weaponIndex
        if (rangePanel.rackOpen) return
        controls.fill(input)
        controls.releaseToFire = settings.releaseToFire
        w.releaseToFire = settings.releaseToFire
        w.aimSensitivity = settings.aimSensitivity
        w.aimAssistLevel = AimAssist.entries[settings.aimAssist.coerceIn(0, 2)]
        val n = ceil(dt / (1f / 90f)).toInt().coerceAtLeast(1)
        val sub = dt / n
        repeat(n) { w.update(sub, input) }
        miniMap.update(w)
        audio.play(w.sounds, w.player)
        w.sounds.clear()
        w.voices.clear()
    }

    /** The Base's firing range: your loadout in hand, the targets out, the rack by the line. */
    fun openRange() {
        val w = World(RangeLevel.level, Loadout.decode(settings.loadout))
        rangePanel.open()
        w.arm(rangePanel.primary, rangePanel.secondary, rangePanel.tactical1, rangePanel.tactical2)
        world = w
        audio.resetVoices()
        tip = null
        tipsStarted = true
        savedVersion = w.saveVersion
        renderer.caption = ""
        renderer.toastOffset = 0f
        controls.reset()
        screen = Screen.PLAYING
        screenTime = 0f
    }

    /** The range's screens (for tests and screenshots). */
    val range get() = rangePanel

    private fun leaveRange() {
        world?.let { basePanel.afterRange(it.rangeHits.toList(), it.stats.shots) }
        world = null
        openBase(fresh = false)
    }

    /** Medals for a finished mission, by score: one for getting it done, more for how. */
    private fun stars(w: World): Int {
        if (w.phase != Phase.WON) return 0
        val s = w.score.total
        return 1 + (if (s >= w.level.silver) 1 else 0) + (if (s >= w.level.gold) 1 else 0)
    }

    private fun begin(w: World) {
        world = w
        w.bonds = settings.bonds
        w.sparks = settings.base.sparks
        w.couples = settings.base.couples
        w.commandPartner = settings.base.partner()
        w.bets.trust = settings.base.trust
        w.fromBase(settings.base)
        w.planTeams(settings.teamPlan)
        audio.resetVoices()
        tip = null
        tipsStarted = false
        savedVersion = w.saveVersion
        w.lastSave?.let { settings.checkpoint = it.encode(); settings.save() }
        controls.reset()
        screen = Screen.PLAYING
        screenTime = 0f
    }

    /** Opens the loadout on [w] (for screenshots). */
    fun showWeapon(w: com.breachline.game.core.WeaponSpec, customizing: Boolean) {
        openLoadout()
        loadoutPanel.show(w, customizing)
    }

    /** Opens or closes the whole map over a mission (for screenshots). */
    fun showFullMap(open: Boolean) { controls.mapOpen = open }

    /** Opens a page of the home screen. */
    fun showMenu(page: Menu.Page) {
        screen = Screen.TITLE
        menu.go(page)
    }

    /** The selected mission, from the start. */
    fun startMission() = begin(World(level, Loadout.decode(settings.loadout), squad = settings.squad()))

    /** Back to the last checkpoint (from the menu, or after dying). */
    fun continueMission() {
        val s = Save.decode(settings.checkpoint) ?: return startMission()
        settings.level = s.level
        begin(World.fromSave(s, settings.fallen.keys))
    }

    /** The master save: pick a career (or start one). */
    fun openSaves() {
        savesPanel.open()
        screen = Screen.SAVES
        screenTime = 0f
    }

    /** Plays career [n] (from the master save): it picks up where it was (see [startCareer]). */
    fun useSlot(n: Int) {
        settings.useSlot(n)
        startCareer()
    }

    /** The intro: every time the game opens. */
    fun openIntro() {
        intro.open()
        intro.heading = "CAREER ${settings.slot} · " + when {
            Campaign.baseOpen(settings.completed) -> "THE BASE"
            else -> "OP ${Campaign.level(Campaign.BASE_AFTER).operation}"
        }
        screen = Screen.INTRO
        screenTime = 0f
    }

    /**
     * Where a career picks up: at the Base once its first operation's won; before that, back into a
     * mission in progress if there is one, otherwise a new start (squad, loadout, deploy).
     */
    fun startCareer() {
        setup = false
        when {
            Campaign.baseOpen(settings.completed) -> openBase()
            Save.decode(settings.checkpoint) != null -> continueMission()
            else -> beginCampaign()
        }
    }

    /** Starting out: picking the squad, then the loadout, then DEPLOY into the first operation. */
    private var setup = false

    /** A new career's start: choose the squad, then the loadout, then straight into the first operation. */
    fun beginCampaign() {
        settings.level = Campaign.levels.first { it.number !in settings.completed }.number
        settings.save()
        setup = true
        openSquad()
    }

    internal val squadScreen get() = squadPanel
    internal val loadoutScreen get() = loadoutPanel

    /** Starting out (squad, loadout, deploy) rather than visiting those screens from the menu or the Base. */
    val settingUp get() = setup

    /** The Base: where the squad lives between operations. [fresh] is a new visit (not back from the squad screen). */
    fun openBase(fresh: Boolean = true) {
        basePanel.open(fresh)
        screen = Screen.BASE
        screenTime = 0f
        controls.reset()
    }

    /** The Base's screen (for tests and screenshots). */
    val base get() = basePanel

    /** The briefing was opened from the Base's ops room: back goes back there. */
    private var briefingFromBase = false

    /** The briefing for the selected mission: orders, intel and the satellite map, then DEPLOY. */
    fun openBriefing(now: Boolean = false) {
        briefingFromBase = screen == Screen.BASE || (briefingFromBase && screen != Screen.TITLE && screen != Screen.END)
        briefing.open(level, now)
        screen = Screen.BRIEFING
        screenTime = 0f
        controls.reset()
    }

    fun openLoadout(fromBriefing: Boolean = false, fromBase: Boolean = false) {
        loadoutPanel.reload()
        loadoutPanel.doneLabel = if (setup) "DEPLOY  ›" else "DONE"
        loadoutReturn = if (fromBriefing) Screen.BRIEFING else if (fromBase) Screen.BASE else Screen.TITLE
        screen = Screen.LOADOUT
        screenTime = 0f
    }

    /** The squad screen: pick who comes on the next operation. */
    fun openSquad(fromBriefing: Boolean = false, fromBase: Boolean = false) {
        squadPanel.open(level)
        squadPanel.doneLabel = if (setup) "NEXT: LOADOUT  ›" else "DONE"
        squadReturn = if (fromBriefing) Screen.BRIEFING else if (fromBase) Screen.BASE else Screen.TITLE
        screen = Screen.SQUAD
        screenTime = 0f
    }

    private var squadReturn = Screen.TITLE

    private fun leaveSquad() {
        if (setup) { openLoadout(); return }
        if (squadReturn == Screen.BRIEFING) openBriefing() else if (squadReturn == Screen.BASE) openBase(fresh = false) else goTitle()
    }

    private fun leaveLoadout() {
        if (setup) { setup = false; startMission(); return }
        if (loadoutReturn == Screen.BRIEFING) openBriefing() else if (loadoutReturn == Screen.BASE) openBase(fresh = false) else goTitle()
    }

    fun onTouchEvent(event: MotionEvent): Boolean {
        val up = event.actionMasked == MotionEvent.ACTION_UP
        val x = event.x
        val y = event.y
        when (screen) {
            Screen.TITLE -> if (screenTime > 0.3f) menu.onTouch(event)
            Screen.BRIEFING -> briefing.onTouch(event)
            Screen.LOADOUT -> if (loadoutPanel.onTouch(event)) leaveLoadout()
            Screen.SQUAD -> if (screenTime > 0.2f && squadPanel.onTouch(event)) leaveSquad()
            Screen.SAVES -> if (screenTime > 0.3f) savesPanel.onTouch(event).let { if (it > 0) useSlot(it) }
            Screen.INTRO -> if (up) intro.skip()
            Screen.BASE -> if (screenTime > 0.2f) basePanel.onTouch(event)
            Screen.END -> if (up && screenTime > 1.2f) when {
                nextOpBox.contains(x, y) -> {
                    audio.ui(SoundId.UI_CONFIRM)
                    settings.level = (world?.level?.number ?: 0) + 1
                    settings.save()
                    openBriefing()
                }
                checkpointBox.contains(x, y) -> { audio.ui(SoundId.UI_CONFIRM); continueMission() }
                retryBox.contains(x, y) -> { audio.ui(SoundId.UI_CONFIRM); startMission() }
                // After an operation, home to the Base, where they'll talk about it (once it's open).
                menuBox.contains(x, y) -> { audio.ui(SoundId.UI_BACK); if (Campaign.baseOpen(settings.completed)) openBase() else goTitle() }
                baseBox.contains(x, y) -> { audio.ui(SoundId.UI_CONFIRM); openBase() }
            }
            Screen.PLAYING -> if (world?.practice == true) {
                if (rangePanel.rackOpen) rangePanel.onRackTouch(event) else if (!rangePanel.onHudTouch(event)) controls.onTouch(event)
            } else {
                val t = tip
                val bw = world
                if (t == null && bw?.bets?.offer != null && event.actionMasked == MotionEvent.ACTION_DOWN && (betYes.contains(x, y) || betNo.contains(x, y))) {
                    audio.ui(if (betYes.contains(x, y)) SoundId.UI_CONFIRM else SoundId.UI_BACK)
                    bw.bets.answer(betYes.contains(x, y))
                } else if (t == null) controls.onTouch(event)
                else if (up && tipTime > 0.7f) {
                    // Read: it won't show again (until tips are turned back on). The pause isn't a tip.
                    if (t !== SCREEN_CHANGED) {
                        settings.seenTips.add(t.id)
                        settings.save()
                    }
                    tip = null
                    controls.reset()
                }
            }
        }
        return true
    }

    fun draw(canvas: Canvas) {
        when (screen) {
            Screen.TITLE -> menu.draw(canvas, width.toFloat(), height.toFloat(), safe(), frameDt)
            Screen.BRIEFING -> briefing.draw(canvas, width.toFloat(), height.toFloat(), safe())
            Screen.LOADOUT -> loadoutPanel.draw(canvas, width.toFloat(), height.toFloat(), safe())
            Screen.SQUAD -> squadPanel.draw(canvas, width.toFloat(), height.toFloat(), safe())
            Screen.SAVES -> savesPanel.draw(canvas, width.toFloat(), height.toFloat(), safe())
            Screen.INTRO -> intro.draw(canvas, width.toFloat(), height.toFloat(), safe())
            Screen.BASE -> basePanel.draw(canvas, width.toFloat(), height.toFloat(), safe(), frameDt)
            Screen.PLAYING, Screen.END -> {
                val w = world ?: return
                renderer.hudHidden = screen == Screen.PLAYING && controls.mapOpen
                renderer.draw(canvas, w, viewRect, frameDt, controls.aim.active)
                // The end screen has its own buttons: no sticks under the results.
                if (screen == Screen.PLAYING && controls.mapOpen) {
                    // The whole map: only the world shows through it, not the HUD and the buttons.
                    miniMap.drawFull(canvas, w, width.toFloat(), height.toFloat(), safe())
                    tip?.let { drawTip(canvas, it) }
                } else if (screen == Screen.PLAYING) {
                    miniMap.draw(canvas, w)
                    controls.draw(canvas, w, frameDt)
                    if (w.practice) {
                        rangePanel.drawHud(canvas, w, renderer, viewRect, safe())
                        if (rangePanel.rackOpen) rangePanel.drawRack(canvas, width.toFloat(), height.toFloat(), safe())
                    } else guide.draw(canvas, w, width.toFloat(), topInset + 62f * density)
                    drawBetOffer(canvas, w)
                    tip?.let { drawTip(canvas, it) }
                } else drawEnd(canvas, w)
            }
        }
    }

    /**
     * A tutorial tip (or the pause after the screen changed size) over the paused mission: a card in the
     * middle, then TAP TO CONTINUE. With the phone half open it sits on one side of the fold.
     */
    private fun drawTip(c: Canvas, t: Tip) {
        val d = density
        val sf = clearOfFold(safe())
        val pause = t === SCREEN_CHANGED
        p.color = 0xB3000000.toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        val cw = min(sf.width() - 40f * d, 470f * d)
        plain.textSize = 13f * d
        plain.letterSpacing = 0f
        val lines = wrapText(t.body, plain, cw - 40f * d)
        val ch = 74f * d + lines.size * 18f * d + 34f * d
        val box = RectF(sf.centerX() - cw / 2f, sf.centerY() - ch / 2f, sf.centerX() + cw / 2f, sf.centerY() + ch / 2f)
        p.color = 0xF2101418.toInt()
        c.drawRoundRect(box, 14f * d, 14f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xFFE8C547.toInt()
        c.drawRoundRect(box, 14f * d, 14f * d, p)
        p.style = Paint.Style.FILL
        text.textSize = 10f * d
        text.letterSpacing = 0.25f
        text.color = 0xAAE8C547.toInt()
        c.drawText(if (pause) "GAME PAUSED" else "FIELD TIP · GAME PAUSED", box.centerX(), box.top + 24f * d, text)
        text.textSize = 21f * d
        text.letterSpacing = 0.1f
        text.color = 0xFFE8C547.toInt()
        c.drawFitted(t.title, box.centerX(), box.top + 52f * d, cw - 30f * d, text)
        plain.textAlign = Paint.Align.LEFT
        plain.color = 0xEEFFFFFF.toInt()
        var y = box.top + 80f * d
        for (l in lines) { c.drawText(l, box.left + 20f * d, y, plain); y += 18f * d }
        plain.textAlign = Paint.Align.CENTER
        if (tipTime > 0.7f) {
            plain.textSize = 11f * d
            plain.letterSpacing = 0.12f
            plain.color = 0xCCFFFFFF.toInt()
            c.drawFitted(if (pause) "TAP TO CONTINUE" else "TAP TO CONTINUE · TIPS CAN BE TURNED OFF IN OPTIONS",
                box.centerX(), box.bottom - 14f * d, cw - 20f * d, plain)
        }
    }

    private val safeRect = RectF()
    /** The part of the screen clear of notches and the home bar. */
    private fun safe(): RectF = safeRect.apply { set(leftInset, topInset, width - rightInset, height - bottomInset) }

    private val foldSide = RectF()
    /** [area], or its roomier side of the fold while the phone is half open. */
    private fun clearOfFold(area: RectF): RectF {
        val f = fold ?: return area
        foldSide.set(area)
        if (f.height() > f.width()) {
            if (f.right <= area.left || f.left >= area.right) return area
            if (f.left - area.left >= area.right - f.right) foldSide.right = f.left else foldSide.left = f.right
        } else {
            if (f.bottom <= area.top || f.top >= area.bottom) return area
            if (f.top - area.top >= area.bottom - f.bottom) foldSide.bottom = f.top else foldSide.top = f.bottom
        }
        return foldSide
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        p.color = if (main) 0xFFE8C547.toInt() else 0x33FFFFFF
        c.drawRoundRect(box, 12f * d, 12f * d, p)
        text.textSize = 15f * d
        text.letterSpacing = 0.12f
        text.color = if (main) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 5.5f * d, box.width() - 16f * d, text)
    }

    /** A squadmate's bet with you, waiting for your answer: who, what on, ACCEPT or PASS (it lapses into a pass). */
    private fun drawBetOffer(c: Canvas, w: World) {
        val o = w.bets.offer
        betYes.setEmpty(); betNo.setEmpty()
        if (o == null) return
        val d = density
        val sf = safe()
        val bw = min(300f * d, sf.width() * 0.42f)
        val box = RectF(sf.centerX() - bw / 2f, sf.top + 97f * d, sf.centerX() + bw / 2f, sf.top + 165f * d)
        p.color = 0xE0101410.toInt(); c.drawRoundRect(box, 10f * d, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0x88E8C547.toInt(); c.drawRoundRect(box, 10f * d, 10f * d, p); p.style = Paint.Style.FILL
        plain.textSize = 10f * d; plain.letterSpacing = 0.14f; plain.color = 0xFFE8C547.toInt()
        val left = (w.bets.offerUntil - w.time).coerceAtLeast(0f).toInt()
        c.drawFitted("${o.by.uppercase()} BETS YOU A GAME OF POOL · ${left}s", box.centerX(), box.top + 14f * d, box.width() - 14f * d, plain)
        text.textSize = 12.5f * d; text.letterSpacing = 0.06f; text.color = Color.WHITE
        c.drawFitted(o.kind.label.uppercase(), box.centerX(), box.top + 30f * d, box.width() - 14f * d, text)
        val gap = 8f * d
        betYes.set(box.left + 8f * d, box.top + 37f * d, box.centerX() - gap / 2f, box.bottom - 7f * d)
        betNo.set(box.centerX() + gap / 2f, box.top + 37f * d, box.right - 8f * d, box.bottom - 7f * d)
        smallButton(c, betYes, "ACCEPT", true)
        smallButton(c, betNo, "PASS", false)
    }

    private fun smallButton(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        p.color = if (main) 0xFFE8C547.toInt() else 0x33FFFFFF
        c.drawRoundRect(box, 7f * d, 7f * d, p)
        text.textSize = 11.5f * d; text.letterSpacing = 0.12f
        text.color = if (main) 0xFF101010.toInt() else Color.WHITE
        c.drawFitted(label, box.centerX(), box.centerY() + 4f * d, box.width() - 8f * d, text)
    }

    private fun drawEnd(c: Canvas, w: World) {
        val d = density
        val sf = safe()
        val a = min(1f, screenTime / 0.5f)
        p.color = Color.argb((215 * a).toInt(), 5, 7, 10)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        val won = w.phase == Phase.WON
        // Landscape: the verdict and the score on the left, how it was made and what's next on the right.
        val split = sf.left + sf.width() * 0.42f
        val cx = (sf.left + split) / 2f
        text.letterSpacing = 0.16f
        text.textSize = 28f * d
        text.color = if (won) 0xFFE8C547.toInt() else 0xFFFF6A5A.toInt()
        val top = sf.top + sf.height() * 0.2f
        c.drawFitted(if (won) "MISSION COMPLETE" else "K.I.A.", cx, top, split - sf.left - 24f * d, text)
        plain.textSize = 12f * d
        plain.color = 0xB0FFFFFF.toInt()
        plain.letterSpacing = 0.1f
        c.drawText("OPERATION ${w.level.operation}", cx, top + 24f * d, plain)

        val acc = if (w.stats.shots > 0) w.stats.hits * 100 / w.stats.shots else 0
        val mins = (w.time / 60).toInt()
        val secs = (w.time % 60).toInt()
        val squad = w.actors.count { it.role == Role.TEAMMATE && it.alive }
        val fullSquad = w.actors.count { it.role == Role.TEAMMATE }
        text.textSize = 40f * d
        text.color = Color.WHITE
        c.drawText("%,d".format(w.score.total), cx, top + 76f * d, text)
        plain.textSize = 10.5f * d
        plain.color = 0x99FFFFFF.toInt()
        c.drawFitted("TIME %d:%02d · ACCURACY $acc%% · SQUAD $squad / $fullSquad".format(mins, secs), cx, top + 96f * d, split - sf.left - 20f * d, plain)
        var ly = top + 96f * d
        if (won) {
            val stars = stars(w)
            text.textSize = 28f * d
            text.color = 0xFFE8C547.toInt()
            c.drawText("★".repeat(stars) + "☆".repeat(3 - stars), cx, ly + 36f * d, text)
            ly += 36f * d
        }
        // A side mission earned by how this one went (seen once side missions are open to you).
        val earned = Campaign.sideEarnedBy(w)
        if (earned.isNotEmpty() && Campaign.sideMissionsVisible(settings.completed)) {
            plain.textSize = 11.5f * d
            plain.color = 0xFF8FD18F.toInt()
            c.drawFitted("SIDE MISSION EARNED: OP ${earned.joinToString(", ") { it.operation }}", cx, ly + 26f * d, split - sf.left - 20f * d, plain)
        } else if (won && earned.isEmpty() && w.ops.hvtState != HvtState.AT_LARGE && Campaign.hook(w.level.number, w.ops.hvtState) != null) {
            // How the target ended is a lead with no mission yet: it's kept, and opens one in an update.
            plain.textSize = 11f * d
            plain.color = 0xAAE8D9A8.toInt()
            c.drawFitted("LEAD FILED: ${w.level.hvtName.uppercase()} ${w.ops.hvtState.name.lowercase().replace('_', ' ').uppercase()} · FOLLOWED UP IN A LATER UPDATE",
                cx, ly + 26f * d, split - sf.left - 20f * d, plain)
        }

        // The operation's bet, if anyone made one.
        w.bets.summary()?.let {
            plain.textSize = 10.5f * d
            plain.color = 0xFFE8C547.toInt()
            c.drawFitted(it, cx, ly + 44f * d, split - sf.left - 20f * d, plain)
        }

        // The squad: who came home, who didn't.
        val team = w.actors.filter { it.role == Role.TEAMMATE }
        if (team.isNotEmpty()) {
            val slot = min(92f * d, (split - sf.left - 40f * d) / team.size)
            val sh = 84f * d
            val sy = sf.bottom - 18f * d - sh
            val sx = cx - slot * team.size / 2f
            team.forEachIndexed { i, m ->
                val box = RectF(sx + i * slot + slot * 0.18f, sy, sx + (i + 1) * slot - slot * 0.18f, sy + sh - 24f * d)
                Soldiers.draw(c, m.look, m.squadRole, box, screenTime, m.id, kia = !m.alive)
                plain.textSize = 10.5f * d
                plain.letterSpacing = 0.08f
                plain.color = if (m.alive) Color.WHITE else 0xFF8C7A52.toInt()
                c.drawFitted(m.callsign, sx + i * slot + slot / 2f, sy + sh - 11f * d, slot - 6f * d, plain)
                plain.textSize = 9f * d
                plain.color = if (m.alive) 0xFF8FD18F.toInt() else 0xFFFF6A5A.toInt()
                c.drawFitted(if (m.alive) "CAME HOME" else "KIA", sx + i * slot + slot / 2f, sy + sh + 1f * d, slot - 6f * d, plain)
            }
            if (team.any { !it.alive && it.rosterId >= 0 }) {
                plain.textSize = 9.5f * d
                plain.color = 0xAAFF6A5A.toInt()
                c.drawFitted("THE FALLEN ARE GONE FOR GOOD · RESET CAMPAIGN BRINGS THEM BACK", cx, sy - 8f * d, split - sf.left - 20f * d, plain)
            }
        }

        // How the score was made: what you did, grouped, with what each was worth.
        val lines = ArrayList<Triple<String, String, Int>>()
        for (grp in MeritGroup.values()) {
            val ms = Merit.values().filter { it.group == grp && w.score.count(it) > 0 }
            if (ms.isEmpty()) continue
            lines.add(Triple(grp.label, "", 0))
            for (m in ms) {
                val n = w.score.count(m)
                val pts = n * m.points
                lines.add(Triple(if (n > 1) "${m.label} ×$n" else m.label, if (pts >= 0) "+%,d".format(pts) else "%,d".format(pts), if (pts >= 0) 1 else -1))
            }
        }
        val rx = split + 12f * d
        val rr = sf.right - 24f * d
        var y = sf.top + 34f * d
        val buttonsTop = sf.bottom - 16f * d - 44f * d - 54f * d
        val lh = min(18f * d, (buttonsTop - 14f * d - y) / lines.size.coerceAtLeast(1))
        plain.letterSpacing = 0.04f
        for ((k, v, sign) in lines) {
            plain.textSize = min(12.5f * d, lh * 0.75f)
            plain.textAlign = Paint.Align.LEFT
            if (sign == 0) {
                plain.color = 0xFFE8C547.toInt()
                c.drawText(k, rx, y, plain)
            } else {
                plain.color = 0xCCFFFFFF.toInt()
                c.drawText(k, rx + 10f * d, y, plain)
                plain.textAlign = Paint.Align.RIGHT
                plain.color = if (sign > 0) Color.WHITE else 0xFFFF6A5A.toInt()
                c.drawText(v, rr, y, plain)
            }
            y += lh
        }
        plain.textAlign = Paint.Align.CENTER

        nextOpBox.setEmpty(); retryBox.setEmpty(); menuBox.setEmpty(); checkpointBox.setEmpty(); baseBox.setEmpty()
        if (screenTime > 1.2f) {
            val bw = rr - rx
            var by = buttonsTop
            val next = if (w.level.side) null else Campaign.levels.firstOrNull { it.number == w.level.number + 1 }
            val save = w.lastSave
            if (won && Campaign.baseOpen(settings.completed) && w.level.number == Campaign.BASE_AFTER && !w.level.side) {
                // The first operation won: the Base opens, and home is where they go.
                baseBox.set(rx, by, rx + bw, by + 46f * d)
                button(c, baseBox, "THE BASE IS OPEN · GO HOME  ›", true)
            } else if (won && next != null && !Campaign.inTheWorks(next) && Campaign.unlocked(next, settings.career)) {
                nextOpBox.set(rx, by, rx + bw, by + 46f * d)
                button(c, nextOpBox, "NEXT: OPERATION ${next.operation}", true)
            } else if (won && next != null) {
                // Not enough career points yet: say how far off it is.
                plain.textSize = 11f * d
                plain.color = 0xCCE8C547.toInt()
                c.drawFitted("OP ${next.operation} OPENS AT %,d CAREER PTS · YOU HAVE %,d".format(next.unlockScore, settings.career),
                    rx + bw / 2f, by + 26f * d, bw, plain)
            } else if (!won && save != null) {
                checkpointBox.set(rx, by, rx + bw, by + 46f * d)
                button(c, checkpointBox, "RETRY FROM CHECKPOINT: ${save.name}", true)
            }
            by += 54f * d
            val half = (bw - 12f * d) / 2f
            retryBox.set(rx, by, rx + half, by + 44f * d)
            menuBox.set(retryBox.right + 12f * d, by, retryBox.right + 12f * d + half, by + 44f * d)
            button(c, retryBox, if (won) "PLAY AGAIN" else "RESTART", won && next == null)
            button(c, menuBox, if (Campaign.baseOpen(settings.completed)) "BASE" else "MENU", false)
        }
    }
}

/** The pause after the screen changes size mid-mission (a foldable opened or closed). Not a tip: never saved as seen. */
internal val SCREEN_CHANGED = Tip("screen-changed", "SCREEN CHANGED",
    "You opened or closed the phone, so the mission is on hold. Tap when your thumbs are back on the controls.")
