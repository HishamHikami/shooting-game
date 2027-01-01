package com.breachline.game

import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Look
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.Save
import com.breachline.game.core.SquadRole
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RosterTest {
    private class TestPlatform : Platform {
        override val prefs: Prefs = MemoryPrefs()
        override val sound: SoundOut = object : SoundOut {
            override fun load(name: String, pcm: () -> ShortArray) = 0
            override fun play(handle: Int, left: Float, right: Float, priority: Int, rate: Float) {}
            override fun background(work: () -> Unit) {}
            override fun release() {}
        }
        override fun asset(path: String): ByteArray? = null
        override fun haptic() {}
    }

    private fun game() = Game(TestPlatform(), 2.75f, saves = false).apply { resize(2340, 1080); settings.tips = false; settings.level = 1 }

    /** Lets [a] bleed out: dead, for real. */
    private fun bleedOut(w: World, id: Int) {
        val a = w.actors.first { it.rosterId == id }
        a.downed = true; a.hp = 0f; a.bleedOut = 0.01f
        w.update(1f / 60f, Input())
        assertFalse(a.alive)
    }

    @Test
    fun theRosterHasTenAndEveryRole() {
        assertEquals(10, Roster.ALL.size)
        assertEquals(10, Roster.ALL.map { it.id }.toSet().size)
        assertEquals(SquadRole.entries.toSet(), Roster.ALL.map { it.role }.toSet())
        assertTrue(Roster.ALL.count { it.female } in 4..6)
    }

    @Test
    fun thePickedSoldiersGoInWithTheirNamesRolesAndLooks() {
        val squad = listOf(Roster.byId(7)!!, Roster.byId(2)!!, Roster.byId(4)!!)
        val w = World(Campaign.DUST_GATE, seed = 3, squad = squad)
        val mates = w.actors.filter { it.role == Role.TEAMMATE }
        assertEquals(listOf("DRAKE", "VEGA", "NOVA"), mates.map { it.callsign })
        assertEquals(listOf(SquadRole.BREACHER, SquadRole.SNIPER, SquadRole.MEDIC), mates.map { it.squadRole })
        assertEquals(listOf(7, 2, 4), mates.map { it.rosterId })
        assertTrue(mates[0].look === squad[0].look)
        assertTrue(w.player.look === Look.COMMANDER)
        assertEquals(World.SQUAD_FLASHES + World.BREACHER_FLASHES, w.squadFlashes, "the breacher brings extra flashbangs")
        // Fewer left: fewer go in. None: you go alone.
        assertEquals(1, World(Campaign.DUST_GATE, seed = 3, squad = squad.take(1)).actors.count { it.role == Role.TEAMMATE })
        assertEquals(0, World(Campaign.DUST_GATE, seed = 3, squad = emptyList()).actors.count { it.role == Role.TEAMMATE })
    }

    @Test
    fun aDeathIsSavedAtOnceAndNoRetryOrCheckpointBringsThemBack() {
        val g = game()
        g.settings.squadPick.clear(); g.settings.squadPick.addAll(listOf(1, 2, 4))
        g.startMission()
        g.frame(1f / 60f)
        val w = g.world!!
        val checkpoint = w.lastSave!!
        bleedOut(w, 2)
        g.frame(1f / 60f)
        assertEquals(1, g.settings.fallen[2], "VEGA fell in mission 1, and it's saved now")
        assertFalse(2 in g.settings.squadPick)
        // Stored: a new game on the same phone still knows.
        assertEquals("2:1", g.settings.let { s -> (s.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.get(s) as Prefs).getString("s${s.slot}.fallen", "") })
        // Back to the checkpoint taken before she died: she's not there.
        val back = World.fromSave(Save.decode(checkpoint.encode())!!, g.settings.fallen.keys)
        assertEquals(listOf("KNOX", "NOVA"), back.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign })
        // A restart: she's not there either.
        g.startMission()
        assertEquals(listOf("KNOX", "NOVA"), g.world!!.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign })
    }

    @Test
    fun resettingTheCampaignBringsEveryoneBack() {
        val g = game()
        g.settings.markFallen(1, 2); g.settings.markFallen(5, 3)
        g.settings.completed.add(1)
        g.settings.resetProgress()
        assertTrue(g.settings.fallen.isEmpty())
        assertTrue(g.settings.completed.isEmpty())
        assertEquals(Roster.DEFAULT_PICK, g.settings.squadPick)
        assertEquals(3, g.settings.squad().size)
    }

    @Test
    fun theSquadSurvivesACheckpointRoundTrip() {
        val squad = listOf(Roster.byId(3)!!, Roster.byId(6)!!)
        val w = World(Campaign.DUST_GATE, seed = 9, squad = squad)
        val s = Save.decode(w.snapshot("X").encode())!!
        assertEquals(listOf(3, 6), s.squad)
        assertEquals(listOf("ROOK", "SABLE"), World.fromSave(s).actors.filter { it.role == Role.TEAMMATE }.map { it.callsign })
    }
}
