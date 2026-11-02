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
}
