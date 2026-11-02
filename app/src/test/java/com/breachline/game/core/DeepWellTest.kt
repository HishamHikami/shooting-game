package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deep Well: a surface and three floors under the mountain, joined by lifts and stairs. */
class DeepWellTest {
    private fun world() = World(Campaign.DEEP_WELL, seed = 1)
    /** With every card in your pocket (for tests about the floors, not the security). */
    private fun allCards(w: World) = w.facility.cards.addAll(Card.values())

    private fun run(w: World, seconds: Float, input: Input = Input(), each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds && w.phase == Phase.PLAYING) { w.update(1f / 60f, input); each(); t += 1f / 60f }
    }

    /** Hostiles out of it, so a test isn't a firefight. */
    private fun quiet(w: World) = w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }

    private fun link(w: World, id: Char) = w.floors.links.first { it.id == id }

    /** Puts the player on the end of link [id] on floor named [floor]. */
    private fun standOn(w: World, id: Char, floor: String) {
        val l = link(w, id)
        val p = w.player
        if (w.floors.name(l.ax, l.ay) == floor) { p.x = l.ax; p.y = l.ay } else { p.x = l.bx; p.y = l.by }
        assertEquals(floor, w.floors.name(p.x, p.y))
    }

    @Test
    fun aBigMapOnFourFloorsJoinedBySevenLinks() {
        val w = world()
        assertTrue(w.map.w * w.map.h >= 2 * 150 * 120)
        assertTrue(w.floors.multi)
        assertEquals(setOf("SURFACE", "LEVEL 1 · SECURITY", "LEVEL 2 · LABS", "LEVEL 3 · HANGAR"),
            w.floors.links.flatMap { listOf(w.floors.name(it.ax, it.ay), w.floors.name(it.bx, it.by)) }.toSet())
        assertEquals("1234567".toList(), w.floors.links.map { it.id })
        for (l in w.floors.links) assertNotEquals("link ${l.id} joins two floors", l.regionA, l.regionB)
        // Three ways in from the surface.
        assertEquals(setOf('1', '2', '3'), w.floors.links.filter { l ->
            listOf(w.floors.name(l.ax, l.ay), w.floors.name(l.bx, l.by)) == listOf("SURFACE", "LEVEL 1 · SECURITY") ||
                listOf(w.floors.name(l.bx, l.by), w.floors.name(l.ax, l.ay)) == listOf("SURFACE", "LEVEL 1 · SECURITY")
        }.map { it.id }.toSet())
        assertTrue(w.actors.count { it.team != w.playerTeam } >= 40)
        assertEquals("SURFACE", w.floors.name(w.player.x, w.player.y))
    }

    @Test
    fun standingStillOnTheLiftTakesYouAndTheSquadDown() {
        val w = world()
        quiet(w)
        allCards(w)
        standOn(w, '1', "SURFACE")
        val p = w.player
        w.squadmates().forEachIndexed { i, m -> m.x = p.x + 1f + i * 0.6f; m.y = p.y + 2f }
        // Walking across it does nothing.
        run(w, 0.5f, Input().apply { moveX = 1f })
        assertEquals("SURFACE", w.floors.name(p.x, p.y))
        standOn(w, '1', "SURFACE")
        run(w, Floors.RIDE_TIME + 0.2f)
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(p.x, p.y))
        assertTrue(w.floors.fade > 0f)
        for (m in w.squadmates()) assertEquals("LEVEL 1 · SECURITY", w.floors.name(m.x, m.y))
        // Nobody comes out on top of anyone else.
        val all = w.squadmates() + p
        for (a in all) for (b in all) if (a !== b) assertTrue(dist(a.x, a.y, b.x, b.y) > 0.5f)
    }

    @Test
    fun standingOnAfterARideDoesntTakeYouStraightBack() {
        val w = world()
        quiet(w)
        allCards(w)
        standOn(w, '4', "LEVEL 1 · SECURITY")
        run(w, Floors.RIDE_TIME + 0.2f)
        assertEquals("LEVEL 2 · LABS", w.floors.name(w.player.x, w.player.y))
        run(w, Floors.RIDE_TIME * 3f)
        assertEquals("LEVEL 2 · LABS", w.floors.name(w.player.x, w.player.y))
        // Step off and back on: down it goes again.
        val (x, y) = w.player.x to w.player.y
        w.player.x += 4f
        run(w, 0.2f)
        w.player.x = x; w.player.y = y
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(w.player.x, w.player.y))
    }

    @Test
    fun aMateLeftBehindFindsHisWayDownByTheLifts() {
        val w = world()
        quiet(w)
        allCards(w)
        val mate = w.squadmates().first()
        w.squadmates().drop(1).forEach { it.alive = false }
        // You're down in the hangar; he's up in the trees.
        standOn(w, '6', "LEVEL 3 · HANGAR")
        w.player.x += 2f
        run(w, 150f) { }
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(mate.x, mate.y))
        assertTrue(dist(mate.x, mate.y, w.player.x, w.player.y) < 6f)
    }

    @Test
    fun aShotOnTheSurfaceIsntHeardUnderTheMountain() {
        val w = world()
        val below = w.actors.filter { it.team != w.playerTeam && w.floors.name(it.x, it.y) == "LEVEL 1 · SECURITY" }
        assertTrue(below.isNotEmpty())
        // Right over their heads.
        w.player.x = 60.5f; w.player.y = 55.5f
        w.sounds.clear()
        w.emitNoise(w.player.x, w.player.y, 200f, NoiseKind.SHOT, w.player)
        w.sound(SoundId.SHOT_RIFLE, 60.5f, 90.5f)
        assertTrue(w.sounds.isEmpty())
        run(w, 0.5f)
        assertTrue(below.none { it.brain?.alerted == true })
    }

    @Test
    fun theSiloLadderStaysShutUntilTheWayOutsOpen() {
        val w = world()
        quiet(w)
        assertFalse(link(w, '7').open)
        standOn(w, '7', "LEVEL 3 · HANGAR")
        run(w, Floors.RIDE_TIME * 2f)
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(w.player.x, w.player.y))
        assertTrue(w.toasts.any { it.text.contains("sealed") })
    }

    @Test
    fun fromTheTreesToTheHangarAndBackOutByTheLifts() {
        val w = world()
        quiet(w)
        allCards(w)
        val p = w.player
        // Down: the portal, the freight lift, the hangar lift.
        for ((id, floor) in listOf('1' to "SURFACE", '4' to "LEVEL 1 · SECURITY", '6' to "LEVEL 2 · LABS")) {
            standOn(w, id, floor)
            run(w, Floors.RIDE_TIME + 0.2f)
        }
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(p.x, p.y))
        assertNotNull(w.floors.firstStep(w.floors.regionAt(p.x, p.y), w.floors.regionAt(9f, 46f)))
    }

    // ------------------------------------------------------------------ stage 2: security

    private fun guardAt(w: World, x: Int, y: Int) = w.actors.filter { it.team != w.playerTeam }.minByOrNull { dist2(it.x, it.y, x + 0.5f, y + 0.5f) }!!

    @Test
    fun theTunnelLiftWantsTheGreenCardAndTheCheckpointGuardHasIt() {
        val w = world()
        quiet(w)
        standOn(w, '1', "SURFACE")
        run(w, Floors.RIDE_TIME * 2f)
        assertEquals("SURFACE", w.floors.name(w.player.x, w.player.y))
        assertTrue(w.toasts.any { it.text.contains("GREEN") })
        // Take it off him once he's down.
        val g = guardAt(w, 115, 19)
        run(w, 0.1f)
        assertEquals(Card.GREEN, w.facility.holders[g])
        w.applyDamage(g, 999f, w.player, 1f, 0f)
        w.player.x = g.x + 0.5f; w.player.y = g.y
        run(w, 0.2f)
        assertTrue(w.facility.has(Card.GREEN))
        standOn(w, '1', "SURFACE")
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(w.player.x, w.player.y))
    }

    @Test
    fun theAmberCardIsTheChiefsAndTheRedIsOnTheDirectorsDesk() {
        val w = world()
        quiet(w)
        run(w, 0.1f)
        val chief = guardAt(w, 80, 88)
        assertEquals(Card.AMBER, w.facility.holders[chief])
        // Tied up counts too.
        w.surrender(chief, w.player)
        chief.restrained = true
        w.player.x = chief.x + 0.6f; w.player.y = chief.y
        run(w, 0.2f)
        assertTrue(w.facility.has(Card.AMBER))
        w.player.x = 205.5f; w.player.y = 83f
        run(w, 0.2f)
        assertTrue(w.facility.has(Card.RED))
        assertEquals(2, w.score.count(Merit.KEYCARD))
    }

    @Test
    fun theSecurityRoomDoorWantsTheGreenCard() {
        val w = world()
        quiet(w)
        val p = w.player
        val door = w.map.door(64, 96)!!
        p.x = 64.5f; p.y = 97.8f
        run(w, 1.5f, Input().apply { moveY = -1f })
        assertTrue(door.blocksMove)
        assertTrue(p.y > 96.9f)
        allCards(w)
        run(w, 1.5f, Input().apply { moveY = -1f })
        assertTrue(p.y < 96f)
    }

    @Test
    fun theAlarmBringsTheBlastDoorsDownAndTheDuctsGetRoundThem() {
        val w = world()
        quiet(w)
        val blast = w.map.blastTiles
        assertTrue(blast.all { w.map.tiles[it] != Tile.BLAST })
        w.raiseAlarm(w.actors.first { it.team != w.playerTeam })
        assertTrue(w.facility.lockdown)
        assertTrue(blast.all { w.map.tiles[it] == Tile.BLAST })
        // Level 1 corridor: west of the blast door to the lift lobby east of it, only by the duct.
        val p = w.player
        p.x = 20.5f; p.y = 118.5f
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(p.x, p.y))
        assertEquals(null, w.paths.find(20, 118, 92, 115, 40000, ducts = false))
        assertNotNull(w.paths.find(20, 118, 92, 115, 40000, ducts = true))
        // Standing up, the duct won't have you; crouched, in you go, and nobody sees you there.
        p.x = 20.5f; p.y = 119.2f
        run(w, 1f, Input().apply { moveY = 1f })
        assertTrue(p.y < 120f)
        run(w, 1.5f, Input().apply { moveY = 1f; crouch = true })
        assertTrue("in the duct: ${p.y}", p.y > 120.3f)
        assertTrue(w.facility.inDuct(p))
        val g = w.actors.first { it.team != w.playerTeam }
        g.x = p.x; g.y = p.y - 2f; g.facing = PI_F / 2f
        assertFalse(w.canSee(g, p, PI_F, 20f))
    }

    @Test
    fun cuttingTheMainBreakerOpensTheBlastDoorsUntilTheBackupKicksIn() {
        val w = world()
        quiet(w)
        w.raiseAlarm(w.actors.first { it.team != w.playerTeam })
        val blast = w.map.blastTiles
        val main = w.power.boxes.minByOrNull { dist2(it.x, it.y, 140.5f, 116.5f) }!!
        val backup = w.power.boxes.minByOrNull { dist2(it.x, it.y, 121.5f, 117.5f) }!!
        val lab = w.power.boxes.minByOrNull { dist2(it.x, it.y, 195.5f, 93.5f) }!!
        val upstairs = w.power.boxes.minByOrNull { dist2(it.x, it.y, 70.5f, 94.5f) }!!
        w.power.cut(main, w.player, smashed = true)
        run(w, 0.1f)
        assertTrue(w.facility.blackout)
        assertTrue(blast.none { w.map.tiles[it] == Tile.BLAST })
        assertFalse(lab.live)
        assertTrue(upstairs.live)
        run(w, Facility.BACKUP_TIME + 1f)
        assertFalse(w.facility.blackout)
        assertTrue(lab.live)
        assertTrue(blast.all { w.map.tiles[it] == Tile.BLAST })
        // Wreck both and it stays dark.
        val w2 = world()
        quiet(w2)
        val m2 = w2.power.boxes.minByOrNull { dist2(it.x, it.y, 140.5f, 116.5f) }!!
        val b2 = w2.power.boxes.minByOrNull { dist2(it.x, it.y, 121.5f, 117.5f) }!!
        w2.power.cut(m2, w2.player, smashed = true)
        w2.power.cut(b2, w2.player, smashed = true)
        run(w2, Facility.BACKUP_TIME + 2f)
        assertTrue(w2.facility.blackout)
        assertNotNull(backup)
    }

    private fun scientist(w: World) = w.actors.filter { it.role == Role.SCIENTIST }.minByOrNull { dist2(it.x, it.y, 152.5f, 82.5f) }!!

    @Test
    fun aScientistWhoSeesYouRunsForAnAlarmPanel() {
        val w = world()
        quiet(w)
        val s = scientist(w)
        s.brain = ScientistBrain(s.x, s.y)
        w.actors.filter { it.role == Role.SCIENTIST && it !== s }.forEach { it.alive = false }
        assertEquals(5, w.actors.count { it.role == Role.SCIENTIST })
        assertEquals("DR. VOSS", w.actors.first { it.role == Role.SCIENTIST && dist(it.x, it.y, 190.5f, 86.5f) < 1f }.callsign)
        // You, across the lab (away from the panel he'll run for), gun down.
        val p = w.player
        p.x = s.x - 7f; p.y = s.y; p.facing = PI_F / 2f
        s.facing = PI_F
        w.squadmates().forEach { it.alive = false }
        run(w, 20f) { p.facing = PI_F / 2f }
        assertTrue("alarm raised", w.alarm)
        assertTrue(w.facility.lockdown)
    }

    @Test
    fun withThePanelsShotOutHeCantRaiseItAndAGunUpCloseMakesHimGiveUp() {
        val w = world()
        quiet(w)
        val s = scientist(w)
        s.brain = ScientistBrain(s.x, s.y)
        w.squadmates().forEach { it.alive = false }
        for (pn in w.facility.panels) w.facility.shootPanel(pn, w.player)
        val p = w.player
        p.x = s.x + 8f; p.y = s.y; p.facing = PI_F / 2f
        s.facing = 0f
        run(w, 10f) { p.facing = PI_F / 2f }
        assertFalse(w.alarm)
        // Walk up with the gun on him.
        p.x = s.x + 4f; p.y = s.y
        run(w, 0.5f) { p.facing = kotlin.math.atan2(s.y - p.y, s.x - p.x) }
        assertTrue(s.surrendered)
    }

    @Test
    fun killingAScientistCostsYou() {
        val w = world()
        quiet(w)
        val s = scientist(w)
        w.applyDamage(s, 999f, w.player, 1f, 0f)
        assertEquals(1, w.score.count(Merit.SCIENTIST_KILLED))
        assertEquals(0, w.score.count(Merit.KILL))
    }

    @Test
    fun aCheckpointKeepsTheCardsTheLockdownAndTheBlackout() {
        val w = world()
        quiet(w)
        w.facility.cards.add(Card.AMBER)
        w.raiseAlarm(w.actors.first { it.team != w.playerTeam })
        w.facility.panels.first().let { w.facility.shootPanel(it, w.player) }
        val save = Save.decode(w.snapshot("TEST").encode())!!
        val w2 = World.fromSave(save)
        assertTrue(w2.facility.has(Card.AMBER))
        assertFalse(w2.facility.has(Card.GREEN))
        assertTrue(w2.facility.lockdown)
        assertTrue(w2.map.blastTiles.all { w2.map.tiles[it] == Tile.BLAST })
        assertTrue(w2.facility.panels.first().broken)
    }

    // ------------------------------------------------------------------ stage 3: disguise, cameras, the security room

    /** A clean Level 1 corridor: you, one guard, the rest out of it. */
    private fun corridor(): Pair<World, Actor> {
        val w = world()
        quiet(w)
        w.facility.cameras.forEach { it.broken = true }
        val g = w.actors.first { it.team != w.playerTeam && it.role == Role.RIFLEMAN && w.floors.name(it.x, it.y) == "LEVEL 1 · SECURITY" }
        w.actors.filter { it.team != w.playerTeam && it !== g }.forEach { it.alive = false }
        w.squadmates().forEach { it.alive = false }
        g.x = 40.5f; g.y = 97.5f; g.facing = 0f
        g.brain = EnemyBrain(g.x, g.y, patrols = false)
        w.player.x = 50.5f; w.player.y = 97.5f; w.player.facing = PI_F
        return w to g
    }

    private fun dress(w: World) {
        // Changing out of his sight (the guard's switched off while you do).
        val watchers = w.actors.filter { it.alive && it.team != w.playerTeam && it.brain != null }.associateWith { it.brain }
        watchers.keys.forEach { it.brain = null }
        val body = w.actors.first { it.team != w.playerTeam && !it.alive && it.role == Role.RIFLEMAN }
        val p = w.player
        val (px, py) = p.x to p.y
        p.x = body.x + 0.6f; p.y = body.y
        assertNotNull(w.facility.uniformCandidate())
        run(w, 0.1f, Input().apply { uniform = true })
        run(w, Facility.CHANGE_TIME + 0.3f)
        assertTrue(w.facility.disguised)
        p.x = px; p.y = py
        watchers.forEach { (a, b) -> a.brain = b }
    }

    @Test
    fun aFallenGuardsUniformAndTheSquadHoldsBack() {
        val w = world()
        quiet(w)
        val g = guardAt(w, 24, 88)
        w.applyDamage(g, 999f, w.player, 1f, 0f)
        w.player.x = g.x + 0.6f; w.player.y = g.y
        run(w, 0.1f, Input().apply { uniform = true })
        // Moving off stops it.
        run(w, 0.5f, Input().apply { moveX = 1f })
        assertFalse(w.facility.disguised)
        w.player.x = g.x + 0.6f; w.player.y = g.y
        run(w, 0.1f, Input().apply { uniform = true })
        run(w, Facility.CHANGE_TIME + 0.3f)
        assertTrue(w.facility.disguised)
        assertEquals(g.look, w.player.disguise)
        assertEquals(Order.HOLD, w.squadMove)
        // One uniform per body.
        assertEquals(null, w.facility.uniformCandidate())
    }

    @Test
    fun inUniformAGuardDownTheCorridorLetsYouByButNotUpClose() {
        // Not disguised: he makes you at ten metres.
        val (w0, g0) = corridor()
        run(w0, 4f)
        assertTrue(g0.brain!!.alerted)
        // In his mate's uniform, standing easy: nothing.
        val (w, g) = corridor()
        val mate = w.actors.first { it.team != w.playerTeam && !it.alive && it.role == Role.RIFLEMAN }
        mate.x = w.player.x + 1f; mate.y = w.player.y + 1.5f
        dress(w)
        val p = w.player
        // He's looking right at you the whole time.
        val watch = { g.facing = kotlin.math.atan2(p.y - g.y, p.x - g.x) }
        run(w, 6f, Input(), watch)
        assertFalse(g.brain!!.alerted)
        assertTrue(w.facility.disguised)
        // Gun up and he's onto you, and it's blown.
        run(w, 4f, Input().apply { aimX = -1f; aimLen = 0.5f }, watch)
        assertTrue(g.brain!!.alerted)
        assertFalse(w.facility.disguised)
    }

    @Test
    fun tooCloseForTooLongAndHeSeesThroughIt() {
        val (w, g) = corridor()
        val mate = w.actors.first { it.team != w.playerTeam && !it.alive && it.role == Role.RIFLEMAN }
        mate.x = w.player.x + 1f; mate.y = w.player.y + 1.5f
        dress(w)
        val p = w.player
        // Standing near him with your back to him (face a lone guard that close and he gives up).
        p.x = g.x + 2.5f
        p.facing = 0f
        run(w, 8f) { g.facing = kotlin.math.atan2(p.y - g.y, p.x - g.x) }
        assertTrue(g.brain!!.alerted)
        assertFalse(w.facility.disguised)
    }

    @Test
    fun aCameraThatSeesYouRaisesTheAlarm() {
        val w = world()
        quiet(w)
        w.squadmates().forEach { it.alive = false }
        val cam = w.facility.cameras.first { dist(it.x, it.y, 10.5f, 97.5f) < 0.1f }
        w.player.x = 17.5f; w.player.y = 97.5f
        run(w, 12f) { cam.angle = 0f }
        assertTrue(w.alarm)
        // Shot out first: nothing.
        val w2 = world()
        quiet(w2)
        w2.squadmates().forEach { it.alive = false }
        w2.facility.cameras.forEach { w2.facility.shootCamera(it, w2.player) }
        w2.player.x = 17.5f; w2.player.y = 97.5f
        run(w2, 12f)
        assertFalse(w2.alarm)
    }

    @Test
    fun aCameraSeesABodyButNotYouInADuct() {
        val w = world()
        quiet(w)
        w.squadmates().forEach { it.alive = false }
        val cam = w.facility.cameras.first { dist(it.x, it.y, 10.5f, 97.5f) < 0.1f }
        val p = w.player
        p.x = 40.5f; p.y = 121.5f
        p.crouching = true
        assertFalse(w.facility.cameraSees(cam, p))
        val g = w.actors.first { it.team != w.playerTeam && it.role == Role.RIFLEMAN }
        g.x = 17.5f; g.y = 97.5f
        w.applyDamage(g, 999f, null, 1f, 0f)
        run(w, 12f) { cam.angle = 0f }
        assertTrue(w.alarm)
    }

    @Test
    fun takingTheSecurityRoomTurnsTheCamerasOffAndShowsYouTheGuards() {
        val w = world()
        quiet(w)
        val inside = w.actors.filter { it.team != w.playerTeam && it.alive && it.x in 57f..72f && it.y in 77f..96f }
        assertTrue(inside.isNotEmpty())
        w.player.x = 64.5f; w.player.y = 90.5f
        run(w, 0.3f)
        assertFalse(w.facility.cctv)
        inside.forEach { w.applyDamage(it, 999f, w.player, 1f, 0f) }
        run(w, 0.3f)
        assertTrue(w.facility.cctv)
        assertEquals(1, w.score.count(Merit.SECURITY_ROOM))
        // Every hostile on this floor on the markers, scientists aside.
        val floor1 = w.actors.filter { it.alive && it.team != w.playerTeam && w.floors.name(it.x, it.y) == "LEVEL 1 · SECURITY" }
        assertTrue(floor1.isNotEmpty())
        assertTrue(floor1.all { it in w.threats })
        assertTrue(w.threats.keys.none { w.floors.name(it.x, it.y) != "LEVEL 1 · SECURITY" })
        // And the cameras see nothing now.
        val cam = w.facility.cameras.first()
        w.player.x = cam.x + 4f; w.player.y = cam.y
        run(w, 5f)
        assertFalse(w.alarm)
    }

    @Test
    fun aCheckpointKeepsTheUniformTheCamerasAndTheSecurityRoom() {
        val w = world()
        quiet(w)
        val g = guardAt(w, 24, 88)
        w.applyDamage(g, 999f, w.player, 1f, 0f)
        w.player.x = g.x + 0.6f; w.player.y = g.y
        run(w, 0.1f, Input().apply { uniform = true })
        run(w, Facility.CHANGE_TIME + 0.3f)
        w.facility.shootCamera(w.facility.cameras[2], w.player)
        val w2 = World.fromSave(Save.decode(w.snapshot("TEST").encode())!!)
        assertTrue(w2.facility.disguised)
        assertTrue(w2.facility.cameras[2].broken)
        assertFalse(w2.facility.cameras[0].broken)
        assertEquals(null, w2.facility.uniformCandidate().takeIf { dist(w2.player.x, w2.player.y, g.x, g.y) < 1.5f && it?.id == g.id })
    }

    // ------------------------------------------------------------------ stage 4: the warhead, the purge, the way out

    /** Walks you to (x, y) along a route, at your own pace (each frame [each] runs too). */
    private fun walkTo(w: World, x: Float, y: Float, maxSeconds: Float, input: Input.() -> Unit = {}) {
        val p = w.player
        var t = 0f
        var path = w.paths.find(p.x.toInt(), p.y.toInt(), x.toInt(), y.toInt(), 40000, ducts = true)
        var k = 0
        while (t < maxSeconds && w.phase == Phase.PLAYING && dist(p.x, p.y, x, y) > 0.4f) {
            val pts = path ?: break
            while (k < pts.size && dist(p.x, p.y, pts[k] % w.map.w + 0.5f, pts[k] / w.map.w + 0.5f) < 0.35f) k++
            val (tx, ty) = if (k < pts.size) (pts[k] % w.map.w + 0.5f) to (pts[k] / w.map.w + 0.5f) else x to y
            val d = dist(p.x, p.y, tx, ty)
            w.update(1f / 60f, Input().apply { moveX = (tx - p.x) / d; moveY = (ty - p.y) / d; input() })
            t += 1f / 60f
            if (t % 2f < 1f / 60f) { path = w.paths.find(p.x.toInt(), p.y.toInt(), x.toInt(), y.toInt(), 40000, ducts = true); k = 0 }
        }
    }

    /** Opens panel [i] of the warhead: stand at it until it's done. */
    private fun work(w: World, i: Int) {
        val (x, y) = w.silo.panels[i]
        w.player.x = x; w.player.y = y
        run(w, Silo.PANEL_TIME + 0.3f)
    }

    private fun intoTheHangar(w: World) {
        quiet(w)
        allCards(w)
        w.squadmates().forEach { it.alive = false }
        w.player.x = w.silo.wx - 3f; w.player.y = w.silo.wy
        run(w, 0.2f)
    }

    @Test
    fun steppingIntoTheHangarStartsTheClockAndRunningOutLosesIt() {
        val w = world()
        quiet(w)
        assertEquals(SiloState.IDLE, w.silo.state)
        w.player.x = 45f; w.player.y = 148f
        run(w, 1f)
        assertEquals(SiloState.IDLE, w.silo.state)
        intoTheHangar(w)
        assertEquals(SiloState.ARMING, w.silo.state)
        assertTrue(w.silo.goal()!!.startsWith("DISARM IT · 2:5"))
        run(w, Silo.ARM_TIME + 1f)
        assertEquals(Phase.LOST, w.phase)
    }

    @Test
    fun theCodeComesFromTheChiefsPapersAndTheLeadScientist() {
        val w = world()
        quiet(w)
        w.player.x = 78.5f; w.player.y = 83.5f
        run(w, 0.2f)
        assertTrue(w.silo.known[0])
        assertFalse(w.silo.known[1])
        val first = w.silo.order[0]
        assertEquals(1, w.silo.knownPlace(first))
        assertEquals(null, w.silo.knownPlace(w.silo.order[3]))
        // Dr. Voss, tied up, gives up the rest.
        val voss = w.actors.first { it.callsign == Silo.LEAD }
        w.surrender(voss, w.player)
        voss.restrained = true
        run(w, 0.2f)
        assertTrue(w.silo.known[1])
        assertEquals(4, w.silo.knownPlace(w.silo.order[3]))
        assertEquals(2, w.score.count(Merit.CODE))
    }

    @Test
    fun theWrongPanelCostsThirtySecondsAndTheRightOrderDisarmsIt() {
        val w = world()
        intoTheHangar(w)
        val wrongOne = (0..3).first { it != w.silo.order[0] }
        val before = w.silo.countdown
        work(w, wrongOne)
        assertEquals(1, w.silo.wrong)
        assertTrue(w.silo.countdown < before - Silo.WRONG_COST)
        for (i in w.silo.order) work(w, i)
        assertEquals(SiloState.SAFE, w.silo.state)
        assertEquals(0, w.score.count(Merit.CLEAN_DISARM))
        assertEquals(1, w.score.count(Merit.WARHEAD_SAFE))
        // The core: your sidearm, no running, and no swapping.
        assertTrue(w.silo.carrying)
        assertEquals(1, w.player.weaponIndex)
        run(w, 0.2f, Input().apply { moveX = 1f; switchWeapon = true })
        assertFalse(w.player.sprinting)
        assertEquals(1, w.player.weaponIndex)
        // The ladder's open, and the place is in lockdown.
        assertTrue(w.floors.links.first { it.id == '7' }.open)
        assertTrue(w.alarm)
        assertTrue(w.facility.lockdown)
    }

    @Test
    fun theGasSpreadsFromTheWarheadAndHurts() {
        val w = world()
        intoTheHangar(w)
        for (i in w.silo.order) work(w, i)
        assertTrue(w.silo.gasAt(w.silo.wx, w.silo.wy))
        val p = w.player
        val hp = p.hp
        run(w, 2f)
        assertTrue(p.hp < hp)
        // It's crept out across the hangar, and not up to Level 2.
        run(w, 20f)
        assertTrue(w.silo.gasAt(w.silo.wx + 0f, w.silo.wy + 12f) || w.silo.gasAt(w.silo.wx - 12f, w.silo.wy))
        assertFalse(w.silo.gasAt(150.5f, 106.5f))
    }

    @Test
    fun withTheCoreYouCanOutrunTheGasToTheLadderAndGetOut() {
        val w = world()
        intoTheHangar(w)
        val (kx, ky) = w.silo.panels[w.silo.order.last()]
        for (i in w.silo.order) work(w, i)
        assertEquals(SiloState.SAFE, w.silo.state)
        val p = w.player
        p.x = kx; p.y = ky
        p.hp = p.maxHp
        val ladder = w.floors.links.first { it.id == '7' }
        val (lx, ly) = if (w.floors.name(ladder.ax, ladder.ay) == "LEVEL 3 · HANGAR") ladder.ax to ladder.ay else ladder.bx to ladder.by
        walkTo(w, lx, ly, 120f)
        assertTrue("at the ladder", dist(p.x, p.y, lx, ly) < 1f)
        assertTrue("alive: ${p.hp}", p.alive && !p.downed)
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("SURFACE", w.floors.name(p.x, p.y))
        // Trucks running: they come up the road for you.
        run(w, 0.5f)
        assertTrue(w.actors.any { it.team != w.playerTeam && !it.boarded && dist(it.x, it.y, 2.5f, 54.5f) < 4f && it.alive })
    }

    @Test
    fun trucksOutMeansNoReinforcementsAndRadarDownBringsTheHelicopterToTheHatch() {
        val w = world()
        quiet(w)
        allCards(w)
        w.squadmates().forEach { it.alive = false }
        // The trucks: stand by three.
        for (t in w.silo.trucks.take(Silo.TRUCKS_NEEDED)) {
            w.player.x = t.x + 2.4f; w.player.y = t.y
            run(w, Silo.TRUCK_TIME + 0.3f)
        }
        assertEquals(Silo.TRUCKS_NEEDED, w.silo.trucksOut)
        assertEquals(1, w.score.count(Merit.TRUCKS))
        // The radar's fuse box.
        val radar = w.power.boxes.minByOrNull { dist2(it.x, it.y, 212.5f, 6.5f) }!!
        w.power.cut(radar, w.player, smashed = true)
        assertTrue(w.silo.radarDown)
        intoTheHangar(w)
        for (i in w.silo.order) work(w, i)
        val ladder = w.floors.links.first { it.id == '7' }
        val surfaceEnd = if (w.floors.name(ladder.ax, ladder.ay) == "SURFACE") ladder.ax to ladder.ay else ladder.bx to ladder.by
        val hangarEnd = if (surfaceEnd.first == ladder.ax) ladder.bx to ladder.by else ladder.ax to ladder.ay
        w.player.x = hangarEnd.first; w.player.y = hangarEnd.second
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("SURFACE", w.floors.name(w.player.x, w.player.y))
        run(w, 1f)
        assertTrue(w.actors.none { it.team != w.playerTeam && !it.boarded && it.alive && dist(it.x, it.y, 2.5f, 54.5f) < 6f })
        // Right here at the hatch: the helicopter comes in.
        assertTrue(w.silo.goal()!!.contains("HATCH"))
        assertTrue(w.ops.readyToExfil())
        run(w, 1f)
        assertNotNull(w.heli)
        run(w, 60f) { }
        assertEquals(Phase.WON, w.phase)
    }

    @Test
    fun noLeavingWithoutTheCore() {
        val w = world()
        quiet(w)
        assertFalse(w.ops.readyToExfil())
        w.player.x = 205.5f; w.player.y = 46.5f
        run(w, 2f)
        assertEquals(null, w.heli)
    }

    @Test
    fun aCheckpointKeepsTheWarheadTheCodeAndTheTrucks() {
        val w = world()
        intoTheHangar(w)
        w.silo.trucks[1].disabled = true
        w.player.x = 78.5f; w.player.y = 83.5f
        run(w, 0.2f)
        w.player.x = w.silo.wx - 3f; w.player.y = w.silo.wy
        work(w, w.silo.order[0])
        val w2 = World.fromSave(Save.decode(w.snapshot("TEST").encode())!!)
        assertEquals(SiloState.ARMING, w2.silo.state)
        assertEquals(w.silo.countdown, w2.silo.countdown, 0.01f)
        assertTrue(w2.silo.opened[w.silo.order[0]])
        assertTrue(w2.silo.known[0])
        assertTrue(w2.silo.trucks[1].disabled)
        assertEquals(w.silo.order, w2.silo.order)
    }

    // ------------------------------------------------------------------ the whole thing

    @Test
    fun theWholeMissionFromTheTreesToTheHelicopter() {
        val w = world()
        quiet(w)
        w.squadmates().forEach { it.alive = false }
        val p = w.player
        run(w, 0.2f)
        // The motor pool on the way past: three trucks out.
        for (t in w.silo.trucks.take(Silo.TRUCKS_NEEDED)) {
            walkTo(w, t.x + 2.4f, t.y, 60f)
            run(w, Silo.TRUCK_TIME + 0.3f)
        }
        // The checkpoint guard and his green card.
        val gate = guardAt(w, 115, 19)
        w.applyDamage(gate, 999f, p, 1f, 0f)
        walkTo(w, gate.x + 0.8f, gate.y, 60f)
        assertTrue(w.facility.has(Card.GREEN))
        // Down the tunnel lift.
        val l1 = w.floors.links.first { it.id == '1' }
        walkTo(w, l1.ax, l1.ay, 60f)
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("LEVEL 1 · SECURITY", w.floors.name(p.x, p.y))
        // The security chief, his amber card and his papers.
        val chief = guardAt(w, 80, 88)
        w.applyDamage(chief, 999f, p, 1f, 0f)
        walkTo(w, chief.x + 0.8f, chief.y, 60f)
        assertTrue(w.facility.has(Card.AMBER))
        walkTo(w, 78.5f, 83.3f, 30f)
        assertTrue(w.silo.known[0])
        // The freight lift down to Level 2.
        val l4 = w.floors.links.first { it.id == '4' }
        val (l4x, l4y) = if (w.floors.name(l4.ax, l4.ay) == "LEVEL 1 · SECURITY") l4.ax to l4.ay else l4.bx to l4.by
        walkTo(w, l4x, l4y, 60f)
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("LEVEL 2 · LABS", w.floors.name(p.x, p.y))
        // The lead scientist's notes, the red card on the director's desk.
        walkTo(w, 186.5f, 82.3f, 60f)
        assertTrue(w.silo.known[1])
        walkTo(w, 205.5f, 83f, 60f)
        assertTrue(w.facility.has(Card.RED))
        // The hangar lift.
        val l6 = w.floors.links.first { it.id == '6' }
        val (l6x, l6y) = if (w.floors.name(l6.ax, l6.ay) == "LEVEL 2 · LABS") l6.ax to l6.ay else l6.bx to l6.by
        walkTo(w, l6x, l6y, 60f)
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("LEVEL 3 · HANGAR", w.floors.name(p.x, p.y))
        // Into the hangar: the clock starts. The panels, in the order the pages give.
        walkTo(w, w.silo.wx - 3f, w.silo.wy, 60f)
        assertEquals(SiloState.ARMING, w.silo.state)
        for (i in w.silo.order) {
            assertNotNull(w.silo.knownPlace(i))
            val (x, y) = w.silo.panels[i]
            walkTo(w, x, y, 10f)
            run(w, Silo.PANEL_TIME + 0.3f)
        }
        assertEquals(SiloState.SAFE, w.silo.state)
        assertEquals(1, w.score.count(Merit.CLEAN_DISARM))
        // Up the ladder ahead of the gas.
        val l7 = w.floors.links.first { it.id == '7' }
        val (l7x, l7y) = if (w.floors.name(l7.ax, l7.ay) == "LEVEL 3 · HANGAR") l7.ax to l7.ay else l7.bx to l7.by
        walkTo(w, l7x, l7y, 120f)
        run(w, Floors.RIDE_TIME + 0.3f)
        assertEquals("SURFACE", w.floors.name(p.x, p.y))
        assertTrue(p.alive && !p.downed)
        // Out to the LZ: no reinforcements, the helicopter, home.
        walkTo(w, w.map.extractX, w.map.extractY, 150f)
        assertTrue(w.actors.none { it.team != w.playerTeam && it.alive && !it.boarded && it.brain is EnemyBrain && (it.brain as EnemyBrain).alerted })
        run(w, 60f)
        assertEquals(Phase.WON, w.phase)
        assertTrue("score ${w.score.total}", w.score.total >= Campaign.DEEP_WELL.silver - 1500)
    }
}
