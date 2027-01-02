package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Base
import com.breachline.game.core.BetLines
import com.breachline.game.core.BaseDay
import com.breachline.game.core.BaseEvent
import com.breachline.game.core.BaseEvents
import com.breachline.game.core.BaseRequest
import com.breachline.game.core.ReqState
import com.breachline.game.core.SceneKind
import com.breachline.game.core.RangeHit
import com.breachline.game.core.BaseLevel
import com.breachline.game.core.Campaign
import com.breachline.game.core.Conversation
import com.breachline.game.core.Effect
import com.breachline.game.core.Furn
import com.breachline.game.core.GameMap
import com.breachline.game.core.HomeBrain
import com.breachline.game.core.Input
import com.breachline.game.core.Loadout
import com.breachline.game.core.Place
import com.breachline.game.core.Roster
import com.breachline.game.core.SceneLine
import com.breachline.game.core.Scenes
import com.breachline.game.core.SoundId
import com.breachline.game.core.TimeOfDay
import com.breachline.game.core.World
import com.siegeline.gfx.Bitmap
import com.siegeline.gfx.Canvas
import com.siegeline.gfx.MotionEvent
import com.siegeline.gfx.Paint
import com.siegeline.gfx.RectF
import com.siegeline.gfx.Typeface
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The Base, walked round from above like an operation's map (see [BaseLevel]): you (Command) and all ten
 * soldiers, off duty, every room furnished. Move with the stick, or tap where to go (tap someone to go and
 * talk to them). The soldiers walk from place to place on their own as the day goes on; walk into a room and
 * you may catch what they're saying. The button bottom right does what's at hand: talk to whoever's beside
 * you, the map table in the ops room (operations, the squad, DEPLOY), your bed (sleep till the next part of
 * the day), the wardrobe (change), your desk (the squad's files), the armory's racks (loadout). MAP shows the
 * whole Base, who's where, and takes you to a place.
 */
class BasePanel(
    private val settings: Settings,
    private val density: Float,
    private val onClick: (SoundId) -> Unit,
    /** Says a line (Command's voice for "command"); returns how long it takes, in seconds. */
    private val say: (SceneLine) -> Float,
    private val onSquad: () -> Unit,
    private val onDeploy: () -> Unit,
    private val onMenu: () -> Unit,
    private val onLoadout: () -> Unit = {},
    /** Onto the firing range (see [RangeLevel]). */
    private val onRange: () -> Unit = {},
    /** Draws the world (the game's renderer); the Base asks it for the camera to place taps and tags. */
    private val renderer: Renderer? = null,
) {
    private var time = 0f
    private var day: BaseDay? = null
    /** The place you were last in (the yard and the street don't count). */
    var here = Place.OPS
        private set
    /** The place you're standing in right now, or null outside. */
    private var inside: Place? = Place.OPS
    private var talk: Conversation? = null
    private var lineLeft = 0f
    private var fade = 0f
    private var idlePick = 0

    var world: World? = null
        private set
    private val input = Input()
    private val residents = HashMap<String, Actor>()
    /** Where each one was sent: their place (null: away) and their spot in it. */
    private val sent = HashMap<String, Pair<Place?, Int>>()
    private val nav = HomeBrain().apply { hurry = true }
    /** Walking there by itself (a tap on the map or on the ground); who to talk to, or what to use, on arrival. */
    private var walking = false
    private var walkWho: String? = null
    private var walkUse: BaseLevel.UsePoint? = null

    private enum class Panel { NONE, OPS, MAP, POOL }
    private var panel = Panel.NONE
    private val view = RectF()
    private val stick = Controls.Stick()
    private val actionBox = RectF()
    private val mapBtn = RectF()
    private val menuBox = RectF()
    private val closeBox = RectF()
    private val squadBox = RectF()
    private val deployBox = RectF()
    private val talkBox = RectF()
    private val mapArea = RectF()
    private val choiceBoxes = ArrayList<RectF>()
    private val opRows = ArrayList<Pair<Int, RectF>>()
    private var overview: Bitmap? = null
    private var downX = 0f
    private var downY = 0f
    private var downId = -1

    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val monoPlain = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The pool table at the bar, when you're playing. */
    val pool = PoolTable(density, onClick,
        say = { who, sit -> poolLine(who, sit) },
        onResult = { who, won -> Base.poolPlayed(settings.base, who, won); act(); settings.save() },
        onLeave = { leavePool() })
    private var poolGames = 0

    /** One of the pool lines ([BetLines]) of [who] ("command" for you), in the room: how long it takes. */
    private fun poolLine(who: String, situation: String): Float {
        val takes = BetLines.of(who, situation)
        if (takes.isEmpty()) return 0f
        val n = (time * 1000f).toInt().let { (it + poolGames * 7 + situation.length) % takes.size }
        val (tag, words) = takes[n]
        return say(SceneLine(who, words, words, tag, "${situation}_${n + 1}"))
    }

    /** Who'd play you: whoever's in the bar and nearest the table (someone who owes you a game, or you them, first). */
    fun poolOpponent(): String? {
        if (world == null) return null
        val u = BaseLevel.uses.firstOrNull { it.use == BaseLevel.Use.POOL } ?: return null
        val owed = settings.base.owedGames().filter { it.first == Base.COMMAND || it.second == Base.COMMAND }.map { if (it.first == Base.COMMAND) it.second else it.first }
        return residents.entries.filter { !it.value.boarded && BaseLevel.placeAt(it.value.x, it.value.y) == Place.BAR }
            .minByOrNull { hypot(it.value.x - u.x, it.value.y - u.y) - (if (it.key in owed) 100f else 0f) }?.key
    }

    /** Picks up a cue: against whoever's there ([poolOpponent]), or alone. */
    fun playPool(who: String? = poolOpponent()) {
        panel = Panel.POOL
        onClick(SoundId.UI_CONFIRM)
        val owes = who != null && settings.base.owedGames().any { it.first == who && it.second == Base.COMMAND }
        val owed = who != null && settings.base.owedGames().any { it.first == Base.COMMAND && it.second == who }
        pool.start(who, settings.base.visits * 977L + poolGames++ * 31L + settings.slot, opening = when { owes -> "base_pool_owe"; owed -> "base_pool_collect"; else -> "base_pool_yes" })
        // They come round to the far end of the table.
        who?.let { residents[it] }?.let { (it.brain as? HomeBrain)?.goTo(113.6f, 13f, kotlin.math.PI.toFloat()) }
    }

    private fun leavePool() {
        panel = Panel.NONE
        settings.save()
        retarget(snap = false)
    }

    private fun standing() = Roster.ALL.filter { it.id !in settings.fallen }.map { it.callsign.lowercase() }

    /** Into the Base (from the menu, or back from the squad screen with [fresh] false). */
    fun open(fresh: Boolean = true) {
        time = 0f
        if (fresh || day == null || world == null) {
            val b = settings.base
            if (fresh) b.newVisit()
            val d = BaseDay(b, settings.bonds, standing(), b.visits * 7919L + settings.slot)
            day = d
            here = Place.OPS
            inside = Place.OPS
            talk = null
            panel = Panel.NONE
            walking = false
            val w = World(BaseLevel.level, Loadout.decode(settings.loadout), seed = b.visits * 31L + settings.slot)
            world = w
            w.player.offDuty = true
            dress()
            residents.clear(); sent.clear()
            for (who in d.people) {
                val r = Roster.ALL.first { it.callsign.lowercase() == who }
                val a = w.addResident(r, BaseLevel.GATE_X, BaseLevel.GATE_Y)
                residents[who] = a
            }
            gather.clear(); following = null
            if (fresh) BaseEvents.plan(b, chapter(), standing(), kotlin.random.Random(b.visits * 6151L + settings.slot))
            pinAll()
            // Everyone starts where they are, not walking there.
            retarget(snap = true)
            settings.save()
        }
        snap = true
    }

    /** Command in what he picked at the wardrobe. */
    private fun dress() {
        val w = world ?: return
        val o = Base.OUTFITS[settings.base.outfit.coerceIn(0, Base.OUTFITS.size - 1)].second
        w.player.disguise = if (settings.base.outfit == 0) null else o
    }

    /**
     * Sends everyone where the day says they are: to their spot in their place (friends side by side, see
     * [BaseDay.groups]), or out of the gate if they're away. [snap] puts them there at once.
     */
    private fun retarget(snap: Boolean = false) {
        val d = day ?: return
        val order = HashMap<String, Pair<Place?, Int>>()
        for (pl in Place.entries) {
            var who = d.groups(pl).flatMap { it.who }
            // Bishop at the stove when he's cooking for everyone.
            if (pl == Place.MESS && "bishop" in who && d.groups(pl).any { "cooking" in it.doing }) who = listOf("bishop") + (who - "bishop")
            if (pl == Place.KEEP) {
                // In the fortress each goes to their own room; a friend with them, to the host's.
                for (g in d.groups(pl)) {
                    val host = Roster.ALL.indexOfFirst { it.callsign.lowercase() == g.who.first() }
                    g.who.forEachIndexed { j, c -> order[c] = pl to (host * KEEP_STRIDE + j) }
                }
            } else who.forEachIndexed { i, c -> order[c] = pl to i }
        }
        for (who in d.people) {
            val a = residents[who] ?: continue
            val brain = a.brain as? HomeBrain ?: continue
            if (who == following) continue
            val g = gather[who]
            if (g != null) {
                if (a.boarded) { a.boarded = false; a.x = BaseLevel.GATE_X + 2f; a.y = BaseLevel.GATE_Y }
                if (snap) { a.x = g.x; a.y = g.y; a.lastX = g.x; a.lastY = g.y; a.facing = g.face }
                brain.hurry = false
                brain.goTo(g.x, g.y, g.face)
                sent[who] = null to -1
                continue
            }
            val want = order[who] ?: (null to 0)
            if (!snap && sent[who] == want) continue
            sent[who] = want
            val (pl, i) = want
            if (pl == null) {
                // Off out of the gate: calling home, asleep in town, out of reach.
                if (snap) { a.boarded = true; a.x = BaseLevel.GATE_X + 2f; a.y = BaseLevel.GATE_Y; continue }
                brain.hurry = true
                brain.goTo(BaseLevel.GATE_X + 2f, BaseLevel.GATE_Y, 0f)
            } else {
                val s = if (pl == Place.KEEP) BaseLevel.roomSpot(Roster.ALL[i / KEEP_STRIDE].callsign.lowercase(), i % KEEP_STRIDE) else BaseLevel.spot(pl, i)
                if (a.boarded) { a.boarded = false; a.x = BaseLevel.GATE_X + 2f; a.y = BaseLevel.GATE_Y }
                brain.hurry = false
                if (snap) { a.x = s.x; a.y = s.y; a.lastX = s.x; a.lastY = s.y; a.facing = s.face }
                brain.goTo(s.x, s.y, s.face)
            }
        }
    }

    /** Is anyone still walking? (For the tests and screenshots.) */
    val stillWalking get() = residents.filter { !it.value.boarded && (it.value.brain as? HomeBrain)?.arrived == false }.map { (k, v) -> val b = v.brain as HomeBrain; "$k at ${v.x},${v.y} to ${b.tx},${b.ty} ${sent[k]}" }
    val anyoneWalking get() = residents.values.any { !it.boarded && (it.brain as? HomeBrain)?.arrived == false }

    /** You've walked into [place]: the day moves on a little, people move, and anything said there plays. */
    fun goTo(place: Place) {
        val d = day ?: return
        if (place == here) return
        here = place
        if (!place.openAt(d.time)) return
        drop()
        d.seeker = Scenes.seeker(settings.base, settings.bonds, settings.outcomes, standing())
        d.move(place)
        retarget()
        if (!tryEvent()) Scenes.overheard(here, d.at(here), settings.base, settings.bonds, settings.outcomes, standing())?.let { start(Conversation(it)) }
        settings.save()
    }

    /** Puts you in [place] at once (for the tests and screenshots), as if you'd walked in. */
    fun jumpTo(place: Place) {
        val w = world ?: return
        val s = BaseLevel.uses.firstOrNull { it.place == place }?.let { it.x to it.y }
            ?: BaseLevel.area(place).let { a -> clearNear(w, a.cx, a.cy) }
        w.player.x = s.first; w.player.y = s.second
        w.player.lastX = s.first; w.player.lastY = s.second
        inside = place
        snap = true
        goTo(place)
    }

    private fun clearNear(w: World, x: Float, y: Float): Pair<Float, Float> {
        for (r in 0..6) for (dy in -r..r) for (dx in -r..r) {
            val tx = (x + dx).toInt(); val ty = (y + dy).toInt()
            if (!w.map.tile(tx, ty).blocksMove && BaseLevel.placeAt(tx + 0.5f, ty + 0.5f) == BaseLevel.placeAt(x, y)) return (tx + 0.5f) to (ty + 0.5f)
        }
        return x to y
    }

    /** Talks to [who] (for the screen and the screenshots). */
    fun talkTo(who: String) {
        if (talk != null) return
        val st = settings.base
        BaseEvents.ready(st, who)?.let { r -> start(Conversation(doneScene(r))); return }
        BaseEvents.offered(st, who)?.let { r -> start(Conversation(r.ask)); return }
        val place = sent[who]?.first ?: inside ?: here
        Scenes.talkWith(who, place, settings.base, settings.bonds, settings.outcomes, standing(), idlePick++)?.let { start(Conversation(it)) }
    }

    /** The conversation playing, if any. */
    val conversation get() = talk
    /** Where [who] is standing now (for the tests). */
    fun whereIs(who: String) = residents[who]?.let { it.x to it.y }

    /** Picks Command's reply [i] in the conversation (for the screen and the tests). */
    fun choose(i: Int) {
        val t = talk ?: return
        if (!t.choosing) return
        val c = t.scene.choices[i]
        if (c.effects.any { it.kind == Effect.Kind.FADE }) fade = 2.5f
        t.choose(i, settings.base, settings.bonds)
        settings.save()
        speak()
    }

    private fun start(c: Conversation) {
        talk = c
        walking = false
        val w = world
        // Everyone in it stops where they are and turns to whoever they're talking to: Command if he's in it,
        // otherwise each other.
        val withCommand = withCommand(c)
        val event = c.scene.kind == SceneKind.EVENT
        for (who in c.scene.who) (residents[who]?.brain as? HomeBrain)?.let { b ->
            // At an event they're still gathering: they keep walking to their places.
            b.hold = !event
            b.lookAt = if (withCommand) w?.player else c.scene.who.firstOrNull { it != who }?.let { residents[it] } ?: w?.player
        }
        talkPlace = inside
        speak()
    }

    private fun speak() {
        val t = talk ?: return
        val l = t.line
        if (l == null) { if (t.done) end(); return }
        lineLeft = say(l) + 0.35f
    }

    private fun end() {
        val t = talk ?: return
        Scenes.finish(t.scene, settings.base)
        for (who in t.scene.who) (residents[who]?.brain as? HomeBrain)?.let { it.lookAt = null; it.hold = false }
        talk = null
        // Walked off before answering: it's still waiting.
        val answered = t.scene.choices.isEmpty() || t.picked >= 0
        when (t.scene.kind) {
            SceneKind.EVENT -> if (answered) eventOver(t.scene.id)
            SceneKind.REQUEST -> if (answered) requestTalked(t.scene.id, t.picked)
            SceneKind.TALK -> if (answered) act()
            else -> {}
        }
        settings.save()
    }

    // ------------------------------------------------------------------ events, requests and the day's time

    /** The chapter (for events and requests that come up once a chapter): the main operations won. */
    private fun chapter() = settings.completed.count { it < 100 } + 1

    /** People held for an event (gathered in the yard: [gather]) or an errand; Knox walking the wall with you. */
    private val gather = HashMap<String, BaseLevel.Spot>()
    private var following: String? = null
    /** A short line at the top of the screen (an errand step, the time of day). */
    private var notice = ""
    private var noticeLeft = 0f

    private fun flash(msg: String) { notice = msg; noticeLeft = 3.5f }
    private fun flashing(msg: String) = noticeLeft > 0f && notice == msg && talk == null && panel == Panel.NONE
    /** Where the MAP button starts (the header panel stops short of it). */
    private fun mapBtnLeft(safe: RectF) = safe.right - 14f * density - 86f * density - 8f * density - 86f * density

    /** Holds [who] in [place] (null: out in the yard at [spot]). */
    private fun pin(who: String, place: Place?, spot: BaseLevel.Spot? = null) {
        val d = day ?: return
        if (who !in d.people) return
        d.pinned[who] = place
        d.where[who] = place
        if (place == null && spot != null) gather[who] = spot else gather.remove(who)
    }

    private fun unpin(who: String) { day?.pinned?.remove(who); gather.remove(who); if (following == who) following = null }

    /** Pins everyone the visit needs where it needs them: the event's people (when it's time), the errands' companions. */
    private fun pinAll() {
        val st = settings.base
        BaseEvents.pending(st)?.let { e -> if (BaseEvents.inTime(e, st.time)) pinEvent(e) }
        for (r in BaseEvents.errands(st)) pinErrand(r)
    }

    private fun pinEvent(e: BaseEvent) {
        val st = settings.base
        val pl = BaseEvents.placeOf(e)
        val (sx, sy, _) = BaseEvents.spotOf(e)
        val who = BaseEvents.speakers(e, st, standing())
        who.forEachIndexed { i, c ->
            if (pl != null) pin(c, pl)
            else {
                // A ring round the spot, facing in.
                val a = i * 2f * kotlin.math.PI.toFloat() / who.size.coerceAtLeast(1)
                val x = sx + kotlin.math.cos(a) * 1.8f; val y = sy + kotlin.math.sin(a) * 1.8f
                pin(c, null, BaseLevel.Spot(x, y, kotlin.math.atan2(sy - y, sx - x)))
            }
        }
    }

    /** Where an errand's companions wait (or Knox walks with you). */
    private fun pinErrand(r: BaseRequest) {
        when (r.id) {
            "req_knox_the_wall" -> following = "knox"
            "req_nova_the_kit" -> pin("nova", Place.MEDBAY)
            "req_hawk_the_ridge" -> pin("hawk", Place.ROOF)
            "req_sable_time_me" -> pin("sable", null, BaseLevel.Spot(BaseEvents.FLAG_X + 2.5f, BaseEvents.FLAG_Y + 1f, kotlin.math.PI.toFloat()))
            "req_drake_hold_this" -> pin("drake", Place.GARAGE)
            "req_bishop_taste_this" -> pin("bishop", Place.MESS)
            "req_echo_settle_it" -> { pin("echo", Place.MESS); pin("rook", Place.MESS) }
        }
    }

    /** The event starts if you're where it is, at the right time, and nothing else is going on. Returns true if it did. */
    private fun tryEvent(): Boolean {
        if (talk != null || panel != Panel.NONE) return false
        val st = settings.base
        val w = world ?: return false
        val e = BaseEvents.pending(st) ?: return false
        if (!BaseEvents.inTime(e, st.time)) return false
        val pl = BaseEvents.placeOf(e)
        val (sx, sy, r) = BaseEvents.spotOf(e)
        val there = if (pl != null) BaseLevel.placeAt(w.player.x, w.player.y) == pl else hypot(w.player.x - sx, w.player.y - sy) < r
        if (!there) return false
        val scene = BaseEvents.sceneOf(e, st, standing())
        if (scene.who.any { it !in (day?.people ?: emptyList()) }) return false
        start(Conversation(scene))
        return true
    }

    /** Starts the event now, wherever you are (for the tests and screenshots). */
    fun startEvent() {
        val e = BaseEvents.pending(settings.base) ?: return
        val (sx, sy, _) = BaseEvents.spotOf(e)
        val pl = BaseEvents.placeOf(e)
        if (pl != null) jumpTo(pl) else world?.let { w -> w.player.x = sx + 2.5f; w.player.y = sy; w.player.lastX = w.player.x; w.player.lastY = w.player.y; snap = true }
        if (talk == null) tryEvent()
    }

    private fun eventOver(id: String) {
        val st = settings.base
        val e = BaseEvents.event(id) ?: return
        st.eventDone = true
        st.played[id] = chapter()
        for (c in BaseEvents.speakers(e, st, standing())) unpin(c)
        retarget()
        act()
    }

    /** A request talked through: the ask (yes is the first reply), or the errand's done. */
    private fun requestTalked(sceneId: String, picked: Int) {
        val st = settings.base
        val id = sceneId.substringBefore(':')
        val r = BaseEvents.request(id) ?: return
        if (':' in sceneId) {
            st.requests[id] = ReqState.DONE
            for (c in r.who) unpin(c)
            retarget()
        } else {
            st.played[id] = chapter()
            if (picked == 0) {
                st.requests[id] = ReqState.ACCEPTED
                st.steps.remove(id)
                pinErrand(r)
                retarget()
                flash("ERRAND · " + r.errand)
            } else st.requests[id] = ReqState.DECLINED
        }
        act()
    }

    /** What plays when an errand's done: [BaseRequest.done], or Vega's "missed" if the score wasn't there. */
    private fun doneScene(r: BaseRequest) =
        if (r.missed != null && (settings.base.steps[r.id] ?: 0) <= VEGA_SCORE) r.missed else r.done

    /** An errand's done: if whoever asked is right there it plays now; otherwise a tick over their head. */
    private fun errandDone(r: BaseRequest) {
        val st = settings.base
        st.requests[r.id] = ReqState.READY
        if (r.id == "req_knox_the_wall") following = null
        settings.save()
        val w = world ?: return
        val g = residents[r.giver]
        if (talk == null && g != null && !g.boarded && hypot(g.x - w.player.x, g.y - w.player.y) < 6f) start(Conversation(doneScene(r)))
        else flash("DONE · TELL ${r.giver.uppercase()}")
    }

    /** Checks the errands on: where you are, who's with you, what time it is. */
    private fun errands(w: World) {
        val st = settings.base
        val pl = w.player
        val inPlace = BaseLevel.placeAt(pl.x, pl.y)
        fun near(x: Float, y: Float, r: Float) = hypot(pl.x - x, pl.y - y) < r
        fun with(who: String, r: Float = 6f) = residents[who]?.let { !it.boarded && hypot(it.x - pl.x, it.y - pl.y) < r } == true
        for (r in BaseEvents.errands(st)) {
            val step = st.steps[r.id] ?: 0
            when (r.id) {
                "req_knox_the_wall" -> when {
                    step == 0 && near(BaseEvents.HELIPAD_X, BaseEvents.HELIPAD_Y, 3f) -> { st.steps[r.id] = 1; flash("THE HELIPAD · NOW BACK TO THE GATE") }
                    step == 1 && near(BaseEvents.GATE_IN_X, BaseEvents.GATE_IN_Y, 3f) -> errandDone(r)
                }
                "req_nova_the_kit" -> when {
                    step == 0 && near(TRUCK_X, TRUCK_Y, 2.4f) -> { st.steps[r.id] = 1; flash("THE TRAUMA KIT · TAKE IT TO THE MED BAY") }
                    step == 1 && inPlace == Place.MEDBAY -> errandDone(r)
                }
                "req_hawk_the_ridge" -> if (inPlace == Place.ROOF && st.time == TimeOfDay.EVENING && with("hawk")) errandDone(r)
                "req_sable_time_me" -> if (near(BaseEvents.FLAG_X, BaseEvents.FLAG_Y, 3f) && with("sable")) errandDone(r)
                "req_drake_hold_this" -> if (near(BENCH_X, BENCH_Y, 2.4f) && with("drake")) errandDone(r)
                "req_wren_the_letter" -> if (near(LETTER_X, LETTER_Y, 1.6f)) { errandDone(r); flash("FOUND IT · A BLUE LETTER, UNDER ROOK'S PILLOW · TAKE IT TO WREN") }
                "req_bishop_taste_this" -> if (inPlace == Place.MESS && st.time == TimeOfDay.EVENING && with("bishop")) errandDone(r)
                "req_echo_settle_it" -> if (inPlace != null && with("echo") && with("rook")) errandDone(r)
            }
        }
        // Knox keeps beside you on the walk.
        following?.let { f ->
            val a = residents[f] ?: return@let
            val b = a.brain as? HomeBrain ?: return@let
            if (hypot(a.x - pl.x, a.y - pl.y) > 2.2f && hypot(b.tx - pl.x, b.ty - pl.y) > 1.2f) { b.hurry = true; b.goTo(pl.x - 1f, pl.y, 0f) }
        }
    }

    /** Signing Rook's form at the desk (his errand), instead of the squad files. Returns true if that's what happened. */
    private fun signForm(): Boolean {
        val r = BaseEvents.errands(settings.base).firstOrNull { it.id == "req_rook_the_form" } ?: return false
        onClick(SoundId.UI_CONFIRM)
        errandDone(r)
        flash("SIGNED · ROOK'S PAY FORM IS ON ITS WAY · TELL ROOK")
        return true
    }

    /** Back from the range: Vega's challenge (if it's on) is scored, and a go on the range takes some of the day. */
    fun afterRange(hits: List<RangeHit>, shots: Int) {
        val st = settings.base
        BaseEvents.errands(st).firstOrNull { it.id == "req_vega_beat_my_score" }?.let { r ->
            st.steps[r.id] = BaseEvents.bestOfTen(hits, shots)
            st.requests[r.id] = ReqState.READY
        }
        act()
        settings.save()
    }

    /** Something done: the day moves on after three (see [BaseEvents.act]); people move when it does. */
    private fun act() {
        val st = settings.base
        val d = day ?: return
        if (BaseEvents.act(st)) {
            d.newTime()
            pinAll()
            retarget()
            flash(when (st.time) { TimeOfDay.DAY -> "MORNING"; TimeOfDay.EVENING -> "EVENING"; TimeOfDay.NIGHT -> "NIGHT" })
        } else if (BaseEvents.dayOver(st)) flash("LIGHTS OUT · THE NEXT OPERATION IS READY AT THE MAP TABLE")
        settings.save()
    }

    /** Stops the conversation without finishing it (walked into somewhere else): it can play again. */
    private fun drop() {
        val t = talk ?: return
        for (who in t.scene.who) (residents[who]?.brain as? HomeBrain)?.let { it.lookAt = null; it.hold = false }
        talk = null
    }

    /** Command's in it: he speaks in it, or answers. */
    private fun withCommand(c: Conversation) = c.scene.choices.isNotEmpty() || (c.scene.before + c.scene.after).any { it.who == Base.COMMAND }

    /** Where the conversation is (an overheard one ends when you walk out). */
    private var talkPlace: Place? = null

    /**
     * Walked away mid-conversation: it stops. Talking with them, that's a few metres from all of them;
     * overhearing, it's leaving the room.
     */
    private fun walkedAway(w: World, t: Conversation): Boolean {
        val pl = w.player
        if (t.scene.kind == SceneKind.EVENT) {
            val e = BaseEvents.event(t.scene.id) ?: return false
            val place = BaseEvents.placeOf(e)
            val (sx, sy, r) = BaseEvents.spotOf(e)
            return if (place != null) BaseLevel.placeAt(pl.x, pl.y) != place else hypot(pl.x - sx, pl.y - sy) > r + 4f
        }
        if (!withCommand(t)) return BaseLevel.placeAt(pl.x, pl.y) != talkPlace
        val near = t.scene.who.mapNotNull { residents[it] }.minOfOrNull { hypot(it.x - pl.x, it.y - pl.y) } ?: return false
        return near > WALK_AWAY
    }

    private fun advance() {
        val t = talk ?: return
        if (t.choosing) return
        t.next()
        if (t.done) end() else speak()
    }

    /** Uses [u] (the map table, the bed, the wardrobe, the desk, the racks). */
    fun use(u: BaseLevel.UsePoint) {
        when (u.use) {
            BaseLevel.Use.OPS_TABLE -> { panel = Panel.OPS; onClick(SoundId.UI_CONFIRM) }
            BaseLevel.Use.BED -> sleep()
            BaseLevel.Use.WARDROBE -> {
                settings.base.outfit = (settings.base.outfit + 1) % Base.OUTFITS.size
                dress(); settings.save(); onClick(SoundId.UI_CLICK)
                world?.toast(Base.OUTFITS[settings.base.outfit].first)
            }
            BaseLevel.Use.DESK -> if (!signForm()) { onClick(SoundId.UI_CONFIRM); onSquad() }
            BaseLevel.Use.RACK -> { onClick(SoundId.UI_CONFIRM); onLoadout() }
            BaseLevel.Use.POOL -> playPool()
            BaseLevel.Use.RANGE -> { onClick(SoundId.UI_CONFIRM); onRange() }
        }
    }

    /** Sleep till the next part of the day (night turns to morning): everyone's somewhere else by then. */
    fun sleep() {
        val d = day ?: return
        onClick(SoundId.UI_CONFIRM)
        fade = 2.5f
        d.sleep()
        pinAll()
        retarget(snap = true)
        world?.toast(when (d.time) { TimeOfDay.DAY -> "Morning"; TimeOfDay.EVENING -> "Evening"; TimeOfDay.NIGHT -> "Night" })
        settings.save()
    }

    /** Whoever's beside you to talk to, if anyone. */
    private fun beside(): String? {
        val w = world ?: return null
        val pl = w.player
        return residents.entries.filter { !it.value.boarded && hypot(it.value.x - pl.x, it.value.y - pl.y) < TALK_REACH }
            .minByOrNull { hypot(it.value.x - pl.x, it.value.y - pl.y) }?.key
    }

    /** What you're standing at to use, if anything. */
    private fun atHand(): BaseLevel.UsePoint? {
        val w = world ?: return null
        val pl = w.player
        return BaseLevel.uses.firstOrNull { hypot(it.x - pl.x, it.y - pl.y) < USE_REACH }
    }

    fun update(dt: Float) {
        time += dt
        fade = max(0f, fade - dt)
        val w = world ?: return
        val pl = w.player
        if (panel == Panel.POOL) pool.update(dt)
        input.moveX = 0f; input.moveY = 0f
        // You can walk off in the middle of a conversation (it stops; see walkedAway).
        if (panel == Panel.NONE) {
            if (stick.active) { walking = false; input.moveX = stick.vx; input.moveY = stick.vy }
        }
        w.update(dt, input)
        talk?.let { if (walkedAway(w, it)) end() }
        if (walking && talk == null && panel == Panel.NONE) {
            // Walking there by itself: a target beside someone, or at something to use.
            val who = walkWho
            val tgt = residents[who]
            val (gx, gy) = if (tgt != null) tgt.x to tgt.y else nav.tx to nav.ty
            val near = if (tgt != null) TALK_REACH * 0.7f else 0.4f
            if (hypot(gx - pl.x, gy - pl.y) <= near || (tgt == null && nav.arrived)) {
                walking = false
                if (who != null) talkTo(who)
                walkUse?.let { use(it) }
            } else {
                if (tgt != null && hypot(nav.tx - tgt.x, nav.ty - tgt.y) > 0.8f) nav.goTo(tgt.x, tgt.y, 0f)
                nav.update(w, pl, dt)
            }
        }
        // Which place you're in.
        val now = BaseLevel.placeAt(pl.x, pl.y)
        if (now != inside) {
            inside = now
            if (now != null) goTo(now)
        }
        noticeLeft = max(0f, noticeLeft - dt)
        if (talk == null && panel == Panel.NONE) { errands(w); tryEvent() }
        val t = talk ?: return
        if (t.choosing) return
        lineLeft -= dt
        if (lineLeft <= 0f) advance()
    }

    /** Walks you by yourself to (x, y), then talks to [who] or uses [u] when you get there. */
    fun walkTo(x: Float, y: Float, who: String? = null, u: BaseLevel.UsePoint? = null) {
        if (talk != null) return
        walking = true
        walkWho = who
        walkUse = u
        nav.goTo(x, y, 0f)
    }

    /** Walks you to [place] (from the map). */
    fun walkTo(place: Place) {
        val w = world ?: return
        val u = BaseLevel.uses.firstOrNull { it.place == place }
        val (x, y) = u?.let { it.x to it.y } ?: BaseLevel.spot(place, 0).let { clearNear(w, it.x, it.y) }
        walkTo(x, y)
    }

    /** False if the touch wasn't for us. */
    fun onTouch(e: MotionEvent): Boolean {
        if (panel == Panel.POOL) { pool.onTouch(e); return true }
        val i = e.actionIndex
        val id = e.getPointerId(i)
        val x = e.getX(i); val y = e.getY(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (downId < 0) { downId = id; downX = x; downY = y }
                // The left of the screen is the move stick (but for the buttons on it).
                if (panel == Panel.NONE && !stick.active && x < view.width() * 0.42f && y > view.height() * 0.3f && !mapBtn.contains(x, y)) {
                    stick.begin(id, x, y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (k in 0 until e.pointerCount) if (e.getPointerId(k) == stick.pointer) stick.drag(e.getX(k), e.getY(k))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (id == stick.pointer) {
                    val tap = stick.strayed < 0.15f && com.siegeline.gfx.Gfx.backend.uptimeMillis() - stick.downAt < 300
                    stick.release()
                    if (tap) tapAt(x, y)
                } else if (id == downId && hypot(x - downX, y - downY) < 24f * density) tapAt(x, y)
                if (id == downId) downId = -1
            }
        }
        return true
    }

    /** A tap (not a drag): a button, a choice, someone to talk to, somewhere to go. */
    fun tapAt(x: Float, y: Float) {
        val t = talk
        if (t != null) {
            if (t.choosing) choiceBoxes.forEachIndexed { i, b -> if (b.contains(x, y)) { onClick(SoundId.UI_CONFIRM); choose(i); return } }
            else if (talkBox.contains(x, y)) advance()
            return
        }
        if (menuBox.contains(x, y)) { onClick(SoundId.UI_BACK); onMenu(); return }
        when (panel) {
            Panel.OPS -> { opsTap(x, y); return }
            Panel.MAP -> {
                if (closeBox.contains(x, y)) { panel = Panel.NONE; onClick(SoundId.UI_BACK); return }
                if (mapArea.contains(x, y)) {
                    val mx = (x - mapArea.left) / mapArea.width() * BaseLevel.W
                    val my = (y - mapArea.top) / mapArea.height() * BaseLevel.H
                    val pl = BaseLevel.placeAt(mx, my)
                    if (pl != null) { onClick(SoundId.UI_CLICK); panel = Panel.NONE; walkTo(pl) }
                }
                return
            }
            Panel.POOL, Panel.NONE -> {}
        }
        if (mapBtn.contains(x, y)) { panel = Panel.MAP; onClick(SoundId.UI_CLICK); return }
        if (actionBox.contains(x, y)) {
            beside()?.let { onClick(SoundId.UI_CLICK); talkTo(it); return }
            atHand()?.let { use(it); return }
            return
        }
        // On the ground: someone there (go and talk), or just go there.
        val r = renderer ?: return
        val w = world ?: return
        val wx = r.worldX(x, view); val wy = r.worldY(y, view)
        val who = residents.entries.filter { !it.value.boarded && hypot(it.value.x - wx, it.value.y - wy) < 0.9f }.minByOrNull { hypot(it.value.x - wx, it.value.y - wy) }?.key
        if (who != null) { onClick(SoundId.UI_CLICK); val a = residents.getValue(who); walkTo(a.x, a.y, who = who); return }
        val u = BaseLevel.uses.firstOrNull { hypot(it.x - wx, it.y - wy) < 1.4f }
        if (u != null) { walkTo(u.x, u.y, u = u); return }
        if (!w.map.tile(wx.toInt(), wy.toInt()).blocksMove) walkTo(wx, wy)
    }

    private fun opsTap(x: Float, y: Float) {
        if (closeBox.contains(x, y)) { panel = Panel.NONE; onClick(SoundId.UI_BACK); return }
        if (squadBox.contains(x, y)) { onClick(SoundId.UI_CONFIRM); onSquad(); return }
        if (deployBox.contains(x, y)) {
            val lv = Campaign.level(settings.level)
            if (Campaign.inTheWorks(lv) || (!lv.side && !Campaign.unlocked(lv, settings.career))) { onClick(SoundId.UI_BACK); return }
            onClick(SoundId.UI_CONFIRM); panel = Panel.NONE
            // Off on an operation: two who owed each other a game and found themselves at the bar have played it.
            day?.let { Base.settleAtTheBar(settings.base, it.at(Place.BAR)) }
            onDeploy(); return
        }
        opRows.firstOrNull { it.second.contains(x, y) }?.let { (n, _) -> settings.level = n; settings.save(); onClick(SoundId.UI_CLICK) }
    }

    /** The ops table's panel is open (for the tests). */
    val opsOpen get() = panel == Panel.OPS
    fun openOps() { panel = Panel.OPS }
    fun openMap() { panel = Panel.MAP }

    /** The camera goes straight to you on the next frame (into the Base, a jump, waking up). */
    private var snap = true

    fun draw(c: Canvas, w: Float, h: Float, safe: RectF, dt: Float = 1f / 60f) {
        val d = density
        val dy = day ?: return
        val wd = world ?: return
        view.set(0f, 0f, w, h)
        val r = renderer
        if (r != null) {
            r.hudHidden = true
            if (snap || hypot(r.camX - wd.player.x, r.camY - wd.player.y) > 30f) { r.settle(wd); snap = false }
            r.draw(c, wd, view, dt, false)
        } else c.drawColor(BG)
        light(c, w, h, dy.time, r)
        if (r != null) tags(c, r, dy)
        if (panel == Panel.POOL) { pool.draw(c, w, h, safe); return }

        // Where you are, and when: on a dark panel, so it reads over any floor or furniture.
        val pad = 14f * d
        var y = safe.top + 22f * d
        run {
            val stPre = settings.base
            var hgt = 24f * d + 10f * d
            if (inside != null) hgt += 16f * d
            BaseEvents.pending(stPre)?.let { e -> if (BaseEvents.inTime(e, dy.time) && talk == null) hgt += 20f * d }
            hgt += 16f * d * BaseEvents.errands(stPre).count { !flashing("ERRAND · " + it.errand) }
            // As wide as the longest line written on it.
            val ts = text.textSize; val tf = text.typeface; val ls = text.letterSpacing
            text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f
            var widest = text.measureText("THE BASE · VISIT ${stPre.visits} · ${dy.time.label} · ") + BaseEvents.ACTIONS_PER_TIME * 11f * d
            text.typeface = mono; text.textSize = 19f * d; text.letterSpacing = 0.08f
            val roomPre = if (inside == Place.KEEP) world?.let { BaseLevel.roomAt(it.player.x, it.player.y) } else null
            widest = kotlin.math.max(widest, text.measureText(roomPre?.label ?: inside?.label ?: "THE TOWN"))
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.02f
            inside?.let { pl -> widest = kotlin.math.max(widest, min(w * 0.5f, text.measureText(if (!pl.openAt(dy.time)) "Closed at this hour." else roomPre?.blurb ?: pl.blurb))) }
            text.typeface = mono; text.textSize = 10.5f * d; text.letterSpacing = 0.04f
            BaseEvents.pending(stPre)?.let { e -> if (BaseEvents.inTime(e, dy.time) && talk == null) widest = kotlin.math.max(widest, min(w * 0.5f, text.measureText("▸ " + e.notice))) }
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.02f
            for (r in BaseEvents.errands(stPre)) if (!flashing("ERRAND · " + r.errand)) widest = kotlin.math.max(widest, min(w * 0.5f, text.measureText("ERRAND · " + r.errand)))
            text.textSize = ts; text.typeface = tf; text.letterSpacing = ls
            val pw = min(widest + pad * 2f - 4f * d, mapBtnLeft(safe) - safe.left - 12f * d)
            p.color = 0xA60E0D0A.toInt()
            c.drawRoundRect(safe.left + 4f * d, safe.top + 4f * d, safe.left + 4f * d + pw, y + hgt + 6f * d, 10f * d, 10f * d, p)
        }
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 10.5f * d; text.letterSpacing = 0.2f; text.color = DIM
        val st = settings.base
        val left = (BaseEvents.ACTIONS_PER_TIME - st.beats).coerceAtLeast(0)
        val head = "THE BASE · VISIT ${st.visits} · ${dy.time.label} · "
        shadowText(c, head, safe.left + pad, y)
        // What's left of this part of the day: a pip for each thing still to do.
        val px0 = safe.left + pad + text.measureText(head) + 2f * d
        for (i in 0 until BaseEvents.ACTIONS_PER_TIME) {
            p.color = if (i < left) AMBER else 0x55FFFFFF
            c.drawCircle(px0 + i * 11f * d + 4f * d, y - 3.5f * d, 3.5f * d, p)
        }
        y += 24f * d
        val where = inside
        text.typeface = mono; text.textSize = 19f * d; text.letterSpacing = 0.08f; text.color = AMBER
        val room = if (where == Place.KEEP) BaseLevel.roomAt(wd.player.x, wd.player.y) else null
        shadowText(c, room?.label ?: where?.label ?: if (wd.player.x > BaseLevel.GATE_X - 1f) "THE TOWN" else "THE YARD", safe.left + pad, y)
        if (where != null) {
            y += 16f * d
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.02f; text.color = TEXT
            shadowText(c, if (!where.openAt(dy.time)) "Closed at this hour." else room?.blurb ?: where.blurb, safe.left + pad, y, w * 0.5f)
        }
        // What's going on: the event (where), the errands on.
        text.textAlign = Paint.Align.LEFT
        BaseEvents.pending(st)?.let { e ->
            if (BaseEvents.inTime(e, dy.time) && talk == null) {
                y += 20f * d
                text.typeface = mono; text.textSize = 10.5f * d; text.letterSpacing = 0.04f; text.color = LIVE
                val blink = if ((time * 2f).toInt() % 2 == 0) "▸ " else "  "
                shadowText(c, blink + e.notice, safe.left + pad, y, w * 0.5f)
            }
        }
        for (r in BaseEvents.errands(st)) {
            // Not while the same errand is up in the middle as news: once is enough.
            if (flashing("ERRAND · " + r.errand)) continue
            y += 16f * d
            text.typeface = monoPlain; text.textSize = 9.5f * d; text.letterSpacing = 0.02f; text.color = AMBER
            shadowText(c, "ERRAND · " + r.errand, safe.left + pad, y, w * 0.5f)
        }
        if (noticeLeft > 0f && talk == null && panel == Panel.NONE) {
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono; text.textSize = 12f * d; text.letterSpacing = 0.1f
            val nw = min(text.measureText(notice) + 36f * d, w * 0.8f)
            // Under what's written top left, in the middle.
            val ny = y + 44f * d
            p.color = (((min(1f, noticeLeft) * 0xD8).toInt()) shl 24) or 0x16140F
            c.drawRoundRect(w / 2f - nw / 2f, ny - 18f * d, w / 2f + nw / 2f, ny + 10f * d, 14f * d, 14f * d, p)
            text.color = AMBER
            c.drawFitted(notice, w / 2f - nw / 2f + 18f * d, ny + 0.5f * d, nw - 36f * d, text.also { it.textAlign = Paint.Align.LEFT })
            text.textAlign = Paint.Align.LEFT
        }
        menuBox.set(safe.right - pad - 86f * d, safe.top + 10f * d, safe.right - pad, safe.top + 42f * d)
        button(c, menuBox, "MENU", false)
        mapBtn.set(menuBox.left - 8f * d - 86f * d, menuBox.top, menuBox.left - 8f * d, menuBox.bottom)
        button(c, mapBtn, "MAP", false)

        // The move stick.
        val sr = min(h * 0.14f, 58f * d)
        stick.radius = sr
        stick.homeX = safe.left + 30f * d + sr; stick.homeY = safe.bottom - 24f * d - sr
        if (!stick.active) { stick.baseX = stick.homeX; stick.baseY = stick.homeY; stick.knobX = stick.homeX; stick.knobY = stick.homeY }
        if (talk == null && panel == Panel.NONE) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0x55FFFFFF
            c.drawCircle(stick.baseX, stick.baseY, sr, p); p.style = Paint.Style.FILL
            p.color = if (stick.active) 0x99FFFFFF.toInt() else 0x44FFFFFF
            c.drawCircle(stick.knobX, stick.knobY, sr * 0.42f, p)
        }

        // What's at hand.
        actionBox.setEmpty()
        if (talk == null && panel == Panel.NONE) {
            val who = beside()
            val u = if (who == null) atHand() else null
            val label = who?.let { "TALK · ${it.uppercase()}" } ?: u?.use?.label?.let {
                when (u.use) {
                    BaseLevel.Use.WARDROBE -> "$it · ${Base.OUTFITS[(settings.base.outfit + 1) % Base.OUTFITS.size].first}"
                    BaseLevel.Use.POOL -> poolOpponent()?.let { o -> "$it · ${o.uppercase()}" } ?: "$it · ALONE"
                    BaseLevel.Use.RANGE -> "$it · TRY ANY GUN"
                    else -> it
                }
            }
            if (label != null) {
                text.typeface = sans; text.textSize = 13f * d; text.letterSpacing = 0.08f
                val bw = (text.measureText(label) + 40f * d).coerceIn(150f * d, min(280f * d, w * 0.34f))
                actionBox.set(safe.right - pad - bw, safe.bottom - pad - 46f * d, safe.right - pad, safe.bottom - pad)
                button(c, actionBox, label, true)
            }
        }

        talk?.let { conversation(c, safe, wd, it) }
        when (panel) {
            Panel.OPS -> {
                val pw = min(safe.width() - 2 * pad, 560f * d)
                val ph = min(safe.height() - 2 * pad, 250f * d)
                val box = RectF(w / 2f - pw / 2f, h / 2f - ph / 2f, w / 2f + pw / 2f, h / 2f + ph / 2f)
                dim(c, w, h)
                p.color = PANEL; c.drawRoundRect(box, 10f * d, 10f * d, p)
                text.textAlign = Paint.Align.LEFT
                text.typeface = mono; text.textSize = 13f * d; text.letterSpacing = 0.12f; text.color = AMBER
                c.drawText("THE MAP TABLE · OPERATIONS", box.left + 12f * d, box.top + 22f * d, text)
                closeBox.set(box.right - 90f * d, box.top + 8f * d, box.right - 10f * d, box.top + 34f * d)
                button(c, closeBox, "CLOSE", false)
                ops(c, box, box.top + 34f * d)
            }
            Panel.MAP -> drawFullMap(c, w, h, safe, dy)
            Panel.POOL -> pool.draw(c, w, h, safe)
            Panel.NONE -> {}
        }

        // A fade to black, for when it goes further, or for sleep.
        if (fade > 0f) {
            val a = if (fade > 1.5f) (2.5f - fade) else min(1f, fade / 1.5f)
            p.color = 0xFF000000.toInt(); p.alpha = (255 * a.coerceIn(0f, 1f)).toInt()
            c.drawRect(0f, 0f, w, h, p); p.alpha = 255
        }
    }

    /** Evening's warmth, night's dark, and the lamps and lit rooms against it. */
    private fun light(c: Canvas, w: Float, h: Float, t: TimeOfDay, r: Renderer?) {
        if (t == TimeOfDay.DAY) return
        p.color = if (t == TimeOfDay.NIGHT) 0x9A050A18.toInt() else 0x4A3A1A06
        c.drawRect(0f, 0f, w, h, p)
        if (r == null || t == TimeOfDay.EVENING) return
        val ppm = r.ppm
        for (f in BaseLevel.furniture) {
            if (f.kind != Furn.LAMP) continue
            val sx = r.screenX(f.x + 0.5f, view); val sy = r.screenY(f.y + 0.5f, view)
            if (sx < -200 || sy < -200 || sx > w + 200 || sy > h + 200) continue
            for (k in 3 downTo 1) { p.color = 0x14FFD890; c.drawCircle(sx, sy, ppm * (1.2f + k * 1.2f), p) }
        }
        // The room you're in has its lights on.
        val here = inside ?: return
        val a = BaseLevel.area(here)
        if (here == Place.ROOF || here == Place.RANGE || here == Place.MARKET || here == Place.RIVER) return
        p.color = 0x30FFE0A0
        c.drawRect(r.screenX(a.l.toFloat(), view), r.screenY(a.t.toFloat(), view), r.screenX(a.r + 1f, view), r.screenY(a.b + 1f, view), p)
    }

    /** Names over the squad near you, and a light over whoever has something to say to you. */
    private fun tags(c: Canvas, r: Renderer, dy: BaseDay) {
        val d = density
        val w = world ?: return
        text.textAlign = Paint.Align.CENTER
        text.typeface = mono; text.textSize = 10f * d; text.letterSpacing = 0.1f
        for ((who, a) in residents) {
            if (a.boarded || hypot(a.x - w.player.x, a.y - w.player.y) > 14f) continue
            if (w.roofs.at(a.x, a.y) >= 0 && w.roofs.at(a.x, a.y) != w.roofs.at(w.player.x, w.player.y)) continue
            val sx = r.screenX(a.x, view); val sy = r.screenY(a.y, view) - r.ppm * 0.75f
            text.color = if (who == dy.seeker) LIVE else 0xEEF4ECD8.toInt()
            shadowText(c, who.uppercase(), sx, sy)
            val st = settings.base
            when {
                // Something to ask you: a "!" that bobs; an errand done for them: a tick.
                BaseEvents.offered(st, who) != null -> mark(c, sx, sy - 20f * d + kotlin.math.sin(time * 4f) * 2f * d, "!", AMBER)
                BaseEvents.ready(st, who) != null -> mark(c, sx, sy - 20f * d, "✓", LIVE)
                who == dy.seeker -> { p.color = LIVE; c.drawCircle(sx, sy - 14f * d, 4f * d, p) }
            }
        }
    }

    /** A round badge over someone's head ("!" or a tick). */
    private fun mark(c: Canvas, x: Float, y: Float, s: String, color: Int) {
        val d = density
        p.color = 0xCC000000.toInt(); c.drawCircle(x, y, 9f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = color; c.drawCircle(x, y, 9f * d, p); p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.CENTER; text.typeface = mono; text.textSize = 12f * d; text.letterSpacing = 0f; text.color = color
        c.drawText(s, x, y + 4.3f * d, text)
        text.textSize = 10f * d; text.letterSpacing = 0.1f
    }

    /** The whole Base from above: every place (shut ones dimmed), who's where, and you. Tap a place to go there. */
    private fun drawFullMap(c: Canvas, w: Float, h: Float, safe: RectF, dy: BaseDay) {
        val d = density
        dim(c, w, h)
        val pad = 16f * d
        val ow = safe.width() - 2 * pad
        val oh = safe.height() - 2 * pad - 30f * d
        val s = min(ow / BaseLevel.W, oh / BaseLevel.H)
        val mw = BaseLevel.W * s; val mh = BaseLevel.H * s
        mapArea.set(w / 2f - mw / 2f, safe.top + pad + 30f * d, w / 2f + mw / 2f, safe.top + pad + 30f * d + mh)
        val bmp = overview ?: MapArt.overview(GameMap(BaseLevel.rows, BaseLevel.level.theme, BaseLevel.furniture), 8f).also { overview = it }
        c.drawBitmap(bmp, null, mapArea, null)
        text.textAlign = Paint.Align.LEFT
        text.typeface = mono; text.textSize = 13f * d; text.letterSpacing = 0.12f; text.color = AMBER
        closeBox.set(mapArea.right - 90f * d, safe.top + pad, mapArea.right, safe.top + pad + 26f * d)
        c.drawFitted("THE BASE · TAP A PLACE TO GO THERE", mapArea.left, safe.top + pad + 18f * d, closeBox.left - mapArea.left - 12f * d, text)
        button(c, closeBox, "CLOSE", false)
        fun X(v: Float) = mapArea.left + v * s
        fun Y(v: Float) = mapArea.top + v * s
        for (a in BaseLevel.areas) {
            val open = a.place.openAt(dy.time)
            if (!open) { p.color = 0x88000000.toInt(); c.drawRect(X(a.l.toFloat()), Y(a.t.toFloat()), X(a.r + 1f), Y(a.b + 1f), p) }
            if (a.place == here) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = AMBER; c.drawRect(X(a.l.toFloat()), Y(a.t.toFloat()), X(a.r + 1f), Y(a.b + 1f), p); p.style = Paint.Style.FILL }
            text.textAlign = Paint.Align.CENTER
            text.typeface = mono; text.textSize = 9f * d; text.letterSpacing = 0.06f
            text.color = if (open) 0xFFF4ECD8.toInt() else 0xFF8A806C.toInt()
            val n = dy.at(a.place).size
            val ly = if (a.place == Place.KEEP) Y(92.8f) else Y(a.cy)
            labelFit(c, a.place.label, X(a.cx), ly, (a.r - a.l + 1) * s - 4f)
            if (n > 0 && open) {
                // How many are there, on a line of its own under the name.
                text.typeface = monoPlain; text.textSize = 7.5f * d; text.color = 0xFF9FD0FF.toInt()
                shadowText(c, if (n == 1) "1 HERE" else "$n HERE", X(a.cx), ly + 10f * d)
            }
            if (!open) { text.typeface = monoPlain; text.textSize = 7.5f * d; shadowText(c, "CLOSED", X(a.cx), Y(a.cy) + 11f * d) }
        }
        // Whose room is whose in the fortress.
        text.textAlign = Paint.Align.CENTER; text.typeface = monoPlain; text.textSize = 7f * d; text.letterSpacing = 0.04f; text.color = 0xFFE8DCC0.toInt()
        for (rm in BaseLevel.rooms) {
            val name = if (rm.owner.isEmpty()) rm.label.substringBefore(' ') else rm.owner.uppercase()
            labelFit(c, name, X((rm.l + rm.r + 1) / 2f), Y((rm.t + rm.b + 1) / 2f) + 3f * d, (rm.r - rm.l + 1) * s - 2f)
        }
        val wd = world ?: return
        for ((who, a) in residents) {
            if (a.boarded) continue
            p.color = if (who == dy.seeker) LIVE else 0xFF6AB8FF.toInt()
            c.drawCircle(X(a.x), Y(a.y), 3.2f * d, p)
        }
        p.color = AMBER; c.drawCircle(X(wd.player.x), Y(wd.player.y), 4.5f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF000000.toInt(); c.drawCircle(X(wd.player.x), Y(wd.player.y), 4.5f * d, p); p.style = Paint.Style.FILL
        val away = dy.away()
        if (away.isNotEmpty()) {
            text.textAlign = Paint.Align.LEFT; text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.04f; text.color = TEXT
            shadowText(c, "AWAY: " + away.joinToString(" · ") { it.uppercase() }, mapArea.left, mapArea.bottom + 14f * d)
        }
    }

    /** The ops table: the operations open now, the squad, DEPLOY. */
    private fun ops(c: Canvas, panel: RectF, top: Float) {
        val d = density
        var y = top + 8f * d
        opRows.clear()
        val ops = (Campaign.levels + Campaign.sideMissions.filter { Campaign.sideOpen(it, settings.earnedSide) && Campaign.sideMissionsVisible(settings.completed) })
        text.textAlign = Paint.Align.LEFT
        for (lv in ops.take(6)) {
            val row = RectF(panel.left + 10f * d, y, panel.left + panel.width() * 0.62f, y + 24f * d)
            if (row.bottom > panel.bottom - 8f * d) break
            val sel = lv.number == settings.level
            val shut = Campaign.inTheWorks(lv) || (!lv.side && !Campaign.unlocked(lv, settings.career))
            p.color = if (sel) 0xFF2B2513.toInt() else 0xFF1C1A14.toInt()
            c.drawRoundRect(row, 5f * d, 5f * d, p)
            text.typeface = mono; text.textSize = 10.5f * d; text.letterSpacing = 0.06f
            text.color = if (shut) DIM else if (sel) AMBER else TEXT
            val tag = if (Campaign.inTheWorks(lv)) " · IN THE WORKS" else if (lv.number in settings.completed) " ✓" else ""
            c.drawFitted("OP ${lv.operation}$tag", row.left + 8f * d, row.centerY() + 4f * d, row.width() - 16f * d, text)
            if (!shut) opRows += lv.number to row
            y += 28f * d
        }
        val bx = panel.left + panel.width() * 0.64f
        val squad = settings.squad()
        squadBox.set(bx, top + 8f * d, panel.right - 10f * d, top + 46f * d)
        button(c, squadBox, "SQUAD · ${squad.size}", false)
        deployBox.set(bx, top + 54f * d, panel.right - 10f * d, top + 92f * d)
        val lv = Campaign.level(settings.level)
        button(c, deployBox, if (Campaign.inTheWorks(lv)) "IN THE WORKS" else "DEPLOY", !Campaign.inTheWorks(lv))
        text.textAlign = Paint.Align.LEFT
        text.typeface = monoPlain; text.textSize = 9f * d; text.letterSpacing = 0.04f; text.color = DIM
        c.drawFitted(squad.joinToString(" · ") { it.callsign }, bx, top + 110f * d, panel.right - 10f * d - bx, text)
        // What the squad takes from the Base into the next operation.
        var cy = top + 128f * d
        val carried = BaseEvents.carried(settings.base)
        if (carried.isNotEmpty()) {
            text.typeface = mono; text.color = AMBER
            c.drawFitted("FROM THE BASE", bx, cy, panel.right - 10f * d - bx, text)
            text.typeface = monoPlain; text.color = TEXT
            for (line in carried) {
                cy += 13f * d
                if (cy > panel.bottom - 6f * d) break
                c.drawFitted(line, bx, cy, panel.right - 10f * d - bx, text)
            }
        }
    }

    private fun dim(c: Canvas, w: Float, h: Float) { p.color = 0xAA000000.toInt(); c.drawRect(0f, 0f, w, h, p) }

    /** A map label: on one line if it fits (a little smaller if need be), else on two, never cut short. */
    private fun labelFit(c: Canvas, s: String, x: Float, y: Float, maxW: Float) {
        val size = text.textSize
        if (text.measureText(s) * 0.8f <= maxW) { shadowText(c, s, x, y, maxW); return }
        if (' ' !in s.trim()) {
            // One word: smaller until it fits.
            text.textSize = kotlin.math.max(size * 0.6f, size * maxW / text.measureText(s))
            shadowText(c, s, x, y, maxW); text.textSize = size; return
        }
        text.textSize = size * 0.88f
        val lines = wrapText(s, text, maxW)
        val lh = text.textSize * 1.1f
        lines.forEachIndexed { i, l -> shadowText(c, l, x, y + (i - (lines.size - 1) / 2f) * lh, maxW) }
        text.textSize = size
    }

    private fun shadowText(c: Canvas, s: String, x: Float, y: Float, maxW: Float = 0f) {
        val col = text.color
        text.color = 0xCC000000.toInt()
        if (maxW > 0f) c.drawFitted(s, x + 1.2f * density, y + 1.2f * density, maxW, text) else c.drawText(s, x + 1.2f * density, y + 1.2f * density, text)
        text.color = col
        if (maxW > 0f) c.drawFitted(s, x, y, maxW, text) else c.drawText(s, x, y, text)
    }

    private val sans = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val sansPlain = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    private val bubble = RectF()
    private val tail = com.siegeline.gfx.Path()

    /**
     * The conversation: what's said goes in a small bubble over whoever's saying it (Command's over you),
     * sized to the words; tap anywhere to go on. Your answers are small buttons at the bottom right, by
     * your thumb.
     */
    private fun conversation(c: Canvas, safe: RectF, wd: World, t: Conversation) {
        val d = density
        talkBox.set(view)
        choiceBoxes.clear()
        val pad = 14f * d
        if (t.choosing) {
            val gap = 7f * d
            val maxW = min(420f * d, safe.width() * 0.48f)
            text.typeface = sansPlain; text.textSize = 13f * d; text.letterSpacing = 0f
            val labels = t.scene.choices.map { "\u201C${it.line.subtitle}\u201D" }
            val one = 38f * d
            val bw = min(maxW, labels.maxOf { text.measureText(it) } + one + 34f * d)
            // A long answer takes two lines (its button grows to fit).
            val wrapped = labels.map { wrapText(it, text, bw - one - 30f * d).take(2) }
            val heights = wrapped.map { if (it.size > 1) 54f * d else one }
            var y = safe.bottom - pad - heights.sum() - (labels.size - 1) * gap
            text.typeface = sans; text.textSize = 9f * d; text.letterSpacing = 0.18f; text.color = DIM
            text.textAlign = Paint.Align.RIGHT
            shadowText(c, "YOUR ANSWER", safe.right - pad - 4f * d, y - 8f * d)
            wrapped.forEachIndexed { i, ls ->
                val bh = heights[i]
                val b = RectF(safe.right - pad - bw, y, safe.right - pad, y + bh)
                choiceBoxes += b
                val rr = one / 2f
                p.color = 0xE6141619.toInt()
                c.drawRoundRect(b, rr, rr, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0x99E8C547.toInt()
                c.drawRoundRect(b, rr, rr, p); p.style = Paint.Style.FILL
                // A numbered dot on the left, a chevron on the right.
                p.color = AMBER
                c.drawCircle(b.left + one / 2f, b.centerY(), 10f * d, p)
                text.typeface = sans; text.textSize = 11f * d; text.letterSpacing = 0f; text.color = BG
                text.textAlign = Paint.Align.CENTER
                c.drawText("${i + 1}", b.left + one / 2f, b.centerY() + 4f * d, text)
                text.typeface = sansPlain; text.textSize = 13f * d; text.color = TEXT
                text.textAlign = Paint.Align.LEFT
                var ty = b.centerY() + 4.5f * d - (ls.size - 1) * 8f * d
                for (s in ls) { c.drawFitted(s, b.left + one + 2f * d, ty, b.width() - one - 26f * d, text); ty += 16f * d }
                text.typeface = sans; text.color = AMBER; text.textAlign = Paint.Align.RIGHT
                c.drawText("›", b.right - 12f * d, b.centerY() + 5f * d, text)
                y += bh + gap
            }
            return
        }
        val l = t.line ?: return
        val command = l.who == Base.COMMAND
        val name = if (command) "COMMAND" else l.who.uppercase()
        val speaker = if (command) wd.player else residents[l.who]
        // Sized to the words: up to about a third of the screen across.
        text.typeface = sansPlain; text.textSize = 13f * d; text.letterSpacing = 0f
        val maxW = min(300f * d, safe.width() * 0.36f)
        val lines = wrapText(l.subtitle, text, maxW)
        val lh = 16f * d
        val inW = max(lines.maxOf { text.measureText(it) }, run { text.typeface = sans; text.textSize = 9.5f * d; text.letterSpacing = 0.14f; text.measureText(name) })
        val bw = inW + 34f * d
        val bh = 26f * d + lines.size * lh
        val r = renderer
        val sx = if (r != null && speaker != null) r.screenX(speaker.x, view) else Float.NaN
        val sy = if (r != null && speaker != null) r.screenY(speaker.y, view) else Float.NaN
        val onScreen = !sx.isNaN() && sx > safe.left && sx < safe.right && sy > safe.top + 60f * d && sy < safe.bottom
        val left: Float
        val top: Float
        if (onScreen) {
            // Over their head (their name tag sits just above them), kept on the screen.
            left = (sx - bw / 2f).coerceIn(safe.left + pad, safe.right - pad - bw)
            top = (sy - 40f * d - bh).coerceIn(safe.top + 56f * d, safe.bottom - pad - bh)
        } else {
            left = view.centerX() - bw / 2f
            top = safe.bottom - pad - bh - 10f * d
        }
        bubble.set(left, top, left + bw, top + bh)
        p.color = 0xEB111316.toInt()
        c.drawRoundRect(bubble, 12f * d, 12f * d, p)
        if (onScreen && sy - 40f * d - bh >= top - 1f) {
            // A small tail down towards the speaker.
            val tx = sx.coerceIn(bubble.left + 14f * d, bubble.right - 14f * d)
            tail.rewind()
            tail.moveTo(tx - 7f * d, bubble.bottom - 1f)
            tail.lineTo(tx, bubble.bottom + 8f * d)
            tail.lineTo(tx + 7f * d, bubble.bottom - 1f)
            tail.close()
            c.drawPath(tail, p)
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = if (command) 0x668FD18F else 0x66E8C547
        c.drawRoundRect(bubble, 12f * d, 12f * d, p); p.style = Paint.Style.FILL
        text.textAlign = Paint.Align.LEFT
        text.typeface = sans; text.textSize = 9.5f * d; text.letterSpacing = 0.14f
        text.color = if (command) LIVE else AMBER
        c.drawText(name, bubble.left + 12f * d, bubble.top + 15f * d, text)
        text.typeface = sansPlain; text.textSize = 13f * d; text.letterSpacing = 0f; text.color = TEXT
        var y = bubble.top + 15f * d + lh
        for (s in lines) { c.drawText(s, bubble.left + 12f * d, y, text); y += lh }
        // A small blinking arrow: tap to go on.
        if ((time * 2f).toInt() % 2 == 0) {
            text.typeface = sans; text.textSize = 10f * d; text.color = DIM; text.textAlign = Paint.Align.RIGHT
            c.drawText("▸", bubble.right - 9f * d, bubble.bottom - 7f * d, text)
        }
    }

    private fun wrap(c: Canvas, s: String, x: Float, y0: Float, maxW: Float, lh: Float, bottom: Float): Float {
        var y = y0
        var line = ""
        for (word in s.split(' ')) {
            val t = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(t) > maxW && line.isNotEmpty()) {
                if (y > bottom) return y
                c.drawText(line, x, y, text); y += lh; line = word
            } else line = t
        }
        if (line.isNotEmpty() && y <= bottom) { c.drawText(line, x, y, text); y += lh }
        return y
    }

    private fun button(c: Canvas, box: RectF, label: String, main: Boolean) {
        val d = density
        val rr = min(box.height() / 2f, 14f * d)
        if (main) {
            p.color = 0xFFB8962E.toInt()
            c.drawRoundRect(RectF(box.left, box.top + 2f * d, box.right, box.bottom + 2f * d), rr, rr, p)
            p.color = AMBER
            c.drawRoundRect(box, rr, rr, p)
        } else {
            p.color = 0xD9141619.toInt()
            c.drawRoundRect(box, rr, rr, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0x77E8C547
            c.drawRoundRect(box, rr, rr, p); p.style = Paint.Style.FILL
        }
        text.typeface = sans; text.textAlign = Paint.Align.CENTER; text.textSize = 13f * d; text.letterSpacing = 0.08f
        text.color = if (main) BG else AMBER
        c.drawFitted(label, box.centerX(), box.centerY() + 4.5f * d, box.width() - 16f * d, text)
    }

    companion object {
        private const val BG = 0xFF0A0C0A.toInt()
        private const val PANEL = 0xF216140F.toInt()
        private const val AMBER = 0xFFE8C547.toInt()
        private const val DIM = 0xFF8C7A52.toInt()
        private const val TEXT = 0xFFE6DCC4.toInt()
        private const val LIVE = 0xFF8FD18F.toInt()
        /** How close you need to be to talk to someone, or use something (metres). */
        const val TALK_REACH = 1.9f
        const val USE_REACH = 1.3f
        /** Further than this from everyone you're talking to, and the conversation's over (metres). */
        const val WALK_AWAY = 4.5f
        /** Vega put eight in the head: more than this beats her. */
        const val VEGA_SCORE = 8
        /** Beside the first truck in the garage (Nova's kit), Drake's workbench, Rook's bunk in the barracks (Wren's letter). */
        const val TRUCK_X = 54.2f
        const val TRUCK_Y = 52.5f
        const val BENCH_X = 53f
        const val BENCH_Y = 67.2f
        const val LETTER_X = 4.6f
        const val LETTER_Y = 29.5f
        /** How a fortress spot is numbered: the host's place in the roster, then who's visiting. */
        private const val KEEP_STRIDE = 16
    }
}
