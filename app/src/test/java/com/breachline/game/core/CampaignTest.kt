package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

class CampaignTest {
    private fun cell(v: Float) = floor(v).toInt()

    @Test
    fun everyLevelHasItsObjectivesAndTheyCanBeReached() {
        for (lv in Campaign.levels) {
            val m = GameMap(lv.rows, lv.theme)
            val paths = Pathfinder(m)
            assertTrue(lv.operation, m.enemySpawns.size >= 10)
            assertTrue(lv.operation, m.tiles.any { it == Tile.EXTRACT })
            val sx = cell(m.playerX)
            val sy = cell(m.playerY)
            assertNotNull("${lv.operation} intel", paths.find(sx, sy, cell(m.intelX), cell(m.intelY), 20000))
            assertNotNull("${lv.operation} extract", paths.find(sx, sy, cell(m.extractX), cell(m.extractY), 20000))
            if (m.radioX >= 0f) assertNotNull("${lv.operation} radio", paths.find(sx, sy, cell(m.radioX), cell(m.radioY), 20000))
            for (r in lv.routes) for ((x, y) in r) assertTrue("${lv.operation} route point $x,$y", m.walkable(x, y))
            // Somewhere to play with: things that burn, blow up and put fire out.
            assertTrue(lv.operation, m.propSpawns.any { it.kind == PropKind.BARREL })
            assertTrue(lv.operation, m.tiles.any { it == Tile.PUDDLE })
        }
    }

    @Test
    fun levelOneIsTheDesertCompoundWithARadio() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        assertEquals(Theme.DESERT, w.map.theme)
        assertTrue(w.radioUp)
        assertTrue(w.map.w >= 60)
    }

    @Test
    fun theLedgerTakesTimeToDownloadAndTheRadioCanBeCut() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        val p = w.player
        w.actors.filter { it !== p }.forEach { it.alive = false }
        p.x = w.map.intelX + 0.6f; p.y = w.map.intelY
        repeat(60) { w.update(1f / 60f, Input()) }
        assertFalse(w.intelTaken)
        assertTrue(w.intelProgress > 0.1f)
        repeat(4 * 60) { w.update(1f / 60f, Input()) }
        assertTrue(w.intelTaken)
        p.x = w.map.radioX + 0.5f; p.y = w.map.radioY
        repeat((World.RADIO_CUT_TIME * 60).toInt() + 10) { w.update(1f / 60f, Input()) }
        assertFalse(w.radioUp)
        p.x = w.map.extractX; p.y = w.map.extractY
        w.update(1f / 60f, Input())
        assertEquals(Phase.WON, w.phase)
    }

    @Test
    fun aGuardWhoSpotsYouCallsTheAlarmInIfTheRadioIsUp() {
        val w = World(Campaign.DUST_GATE, seed = 1)
        val g = w.actors.first { it.team != w.playerTeam }
        w.onGuardAlert(g)
        repeat(((World.RADIO_CALL + 0.5f) * 60).toInt()) { w.update(1f / 60f, Input()) }
        assertTrue(w.alarm || !g.alive)
        val w2 = World(Campaign.DUST_GATE, seed = 1)
        w2.cutRadio(w2.player)
        w2.onGuardAlert(w2.actors.first { it.team != w2.playerTeam })
        repeat(((World.RADIO_CALL + 0.5f) * 60).toInt()) { w2.update(1f / 60f, Input()) }
        assertFalse(w2.alarm)
    }

    @Test
    fun theLoadoutYouPickIsWhatYouCarry() {
        val lo = Loadout(Build(Arsenal.HALCYON_338, listOf(Attachment.SCOPE_8X, Attachment.SUPPRESSOR)), Build(Arsenal.FANG),
            Tactical.INCENDIARY, Tactical.DECOY)
        assertEquals(lo, Loadout.decode(lo.encode()))
        val w = World(Campaign.GLASS_LEDGER, lo, seed = 1)
        assertTrue(w.player.weapons[0].spec.same(Arsenal.HALCYON_338))
        assertTrue(w.player.weapons[0].spec.suppressed)
        assertTrue(w.player.weapons[1].spec.melee)
        assertEquals(Tactical.INCENDIARY, w.tactical1)
    }

    @Test
    fun singleFireNeedsTheStickPulledBackBetweenShots() {
        val lo = Loadout(Build(Arsenal.TALON_7), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
        val w = World(Campaign.GLASS_LEDGER, lo, seed = 1)
        val p = w.player
        w.actors.filter { it !== p }.forEach { it.alive = false }
        p.weapon.mode = FireMode.SINGLE
        val fire = Input().apply { aimX = 0f; aimY = -1f; aimLen = 1f }
        p.facing = -PI_F / 2f
        repeat(60) { w.update(1f / 60f, fire) }
        assertEquals(1, w.stats.shots)
        repeat(5) { w.update(1f / 60f, Input()) }
        repeat(10) { w.update(1f / 60f, fire) }
        assertEquals(2, w.stats.shots)
    }

    @Test
    fun theKnifeKillsAGuardWhoHasntSeenYou() {
        val lo = Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.FANG), Tactical.FRAG, Tactical.FLASH)
        val w = World(Campaign.GLASS_LEDGER, lo, seed = 1)
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        w.actors.filter { it !== p && it !== e }.forEach { it.alive = false }
        e.x = p.x; e.y = p.y - 1f
        e.facing = -PI_F / 2f // facing away
        p.facing = -PI_F / 2f
        w.switchWeapon(p)
        p.cooldown = 0f
        w.tryFire(p)
        assertFalse(e.alive)
        assertEquals(1, w.stats.takedowns)
    }
}

class CheckpointTest {
    @Test
    fun reachingACheckpointWhenItsQuietSavesThere() {
        val w = World(Campaign.GLASS_LEDGER, seed = 7)
        val first = w.lastSave!!
        assertEquals("MISSION START", first.name)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
        val (cx, cy, name) = Campaign.GLASS_LEDGER.checkpoints[0]
        w.player.x = cx + 0.5f; w.player.y = cy + 0.5f
        w.player.timeSinceHit = 10f
        repeat(10) { w.update(1f / 60f, Input()) }
        assertEquals(name, w.lastSave!!.name)
        assertTrue(w.saveVersion > 0)
    }

    @Test
    fun aSavedCheckpointPutsTheMissionBackTheWayItWas() {
        val w = World(Campaign.DUST_GATE, seed = 11)
        val p = w.player
        val dead = w.actors.first { it.team != w.playerTeam }
        w.applyDamage(dead, 500f, p, 1f, 0f)
        w.chem.shatter(21, 8) // a window of the HQ wing
        val barrel = w.chem.props.first { it.kind == PropKind.BARREL }
        barrel.x += 1f
        p.x = 30.5f; p.y = 40.5f
        p.weapon.mag = 7
        w.tactical1Left = 1
        val text = w.snapshot("TEST").encode()

        val back = World.fromSave(Save.decode(text)!!)
        assertEquals(30.5f, back.player.x, 1e-3f)
        assertEquals(7, back.player.weapon.mag)
        assertEquals(1, back.tactical1Left)
        assertFalse(back.actors.first { it.id == dead.id }.alive)
        assertTrue(back.decals.any { it.kind == DecalKind.CORPSE })
        assertEquals(Tile.SHATTERED, back.map.tile(21, 8))
        assertEquals(barrel.x, back.chem.props.first { it.kind == PropKind.BARREL }.x, 1e-3f)
        assertEquals(w.player.callsign, back.player.callsign)
        assertEquals(w.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign },
            back.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign })
        assertEquals(1, back.stats.kills)
        assertEquals(null, Save.decode("garbage"))
    }
}
