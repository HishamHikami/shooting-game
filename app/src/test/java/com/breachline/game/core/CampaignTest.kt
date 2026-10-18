package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

class CampaignTest {
    private fun cell(v: Float) = floor(v).toInt()

    @Test
    fun everyLevelHasWhatItsMissionNeedsAndAllOfItIsReachable() {
        for (lv in Campaign.levels) {
            val m = GameMap(lv.rows, lv.theme)
            val paths = Pathfinder(m)
            val sx = cell(m.playerX)
            val sy = cell(m.playerY)
            assertTrue(lv.operation, m.tiles.any { it == Tile.EXTRACT })
            assertEquals(lv.operation, 3, m.teammateSpawns.size)
            assertNotNull("${lv.operation}: intel", paths.find(sx, sy, cell(m.intelX), cell(m.intelY), 20000))
            assertNotNull("${lv.operation}: extract", paths.find(sx, sy, cell(m.extractX), cell(m.extractY), 20000))
            if (m.hasRadio) assertNotNull("${lv.operation}: radio", paths.find(sx, sy, cell(m.radioX), cell(m.radioY), 20000))
            for (e in m.enemySpawns) assertNotNull("${lv.operation}: guard at ${e.x},${e.y}", paths.find(sx, sy, cell(e.x), cell(e.y), 20000))
            for (r in lv.routes) for ((x, y) in r) {
                assertTrue("${lv.operation}: route point $x,$y on the floor", m.tile(x, y).isFloor)
                assertNotNull("${lv.operation}: route point $x,$y", paths.find(sx, sy, x, y, 20000))
            }
            val w = World(seed = 1, level = lv)
            assertEquals(m.enemySpawns.size + lv.routes.size, w.hostilesLeft)
        }
    }

    @Test
    fun levelOneIsABiggerCompoundWithARadioAndGuardsSpreadOut() {
        val lv = Campaign.DUST_GATE
        val m = GameMap(lv.rows, lv.theme)
        val old = GameMap(GameMap.KESTREL_EMBASSY)
        assertTrue("bigger than the embassy", m.w * m.h > 2 * old.w * old.h)
        assertTrue(m.hasRadio)
        val w = World(seed = 1, level = lv)
        // Guards are spread round the compound, not in one place: every quarter has some.
        val hostiles = w.actors.filter { it.team != w.playerTeam }
        for ((qx, qy) in listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)) {
            assertTrue("quarter $qx,$qy", hostiles.any { (it.x > m.w / 2) == (qx == 1) && (it.y > 27) == (qy == 1) })
        }
    }

    /** Level 1 with nobody there but you. */
    private fun emptyCompound(): World {
        val w = World(seed = 4, squad = false, level = Campaign.DUST_GATE)
        w.actors.removeAll { it.team != w.playerTeam }
        return w
    }

    private fun stand(w: World, seconds: Float) = repeat((seconds * 60).toInt()) { w.update(1f / 60f, Input()) }

    @Test
    fun theLedgerDownloadsWhileYouStayWithItAndKeepsItsProgress() {
        val w = emptyCompound()
        val p = w.player
        p.x = w.map.intelX - 0.6f; p.y = w.map.intelY + 0.4f
        stand(w, 2f)
        assertTrue("half way", w.intelProgress in 0.4f..0.6f)
        assertTrue(!w.intelTaken)
        // Step away: the download waits.
        p.x = w.map.intelX - 3f
        stand(w, 1f)
        assertEquals(0.5f, w.intelProgress, 0.1f)
        p.x = w.map.intelX - 0.6f
        stand(w, 2.2f)
        assertTrue(w.intelTaken)
        // Then out to the landing zone.
        p.x = w.map.extractX; p.y = w.map.extractY
        stand(w, 0.1f)
        assertEquals(Phase.WON, w.phase)
    }

    @Test
    fun withTheRadioCutNobodyCanCallTheAlarmIn() {
        val w = World(seed = 4, squad = false, level = Campaign.DUST_GATE)
        val p = w.player
        val guard = w.actors.first { it.team != w.playerTeam }
        w.actors.removeAll { it.team != w.playerTeam && it !== guard }
        guard.x = 60.5f; guard.y = 2.5f // far away, outside
        p.x = w.map.radioX + 0.6f; p.y = w.map.radioY + 0.6f
        stand(w, World.RADIO_CUT_TIME + 0.3f)
        assertTrue(w.radioCut)
        w.raiseAlarm(guard, guard.x, guard.y)
        assertTrue("no radio, no alarm", !w.alarm)
    }

    @Test
    fun whenTheAlarmGoesUpOnlyAFewGuardsComeAndEachToItsOwnSpot() {
        val w = World(seed = 7, squad = false, level = Campaign.DUST_GATE)
        val p = w.player
        p.x = 2.5f; p.y = 53.5f // outside, out of sight
        val caller = w.actors.first { it.team != w.playerTeam }
        // Trouble in the middle of the courtyard.
        w.raiseAlarm(caller, 30.5f, 30.5f)
        assertTrue(w.alarm)
        val guards = w.actors.filter { it.team != w.playerTeam && it !== caller }
        val going = guards.filter { (it.brain as EnemyBrain).state == EnemyBrain.State.INVESTIGATE }
        assertTrue("some go to look: ${going.size}", going.isNotEmpty())
        assertTrue("but only a few: ${going.size}", going.size <= EnemyBrain.MAX_RESPONDERS)
        // The rest hold their ground.
        assertTrue(guards.count { (it.brain as EnemyBrain).state == EnemyBrain.State.PATROL } >= guards.size - EnemyBrain.MAX_RESPONDERS)
        // A few seconds later the ones who went are spread out, not in one clump.
        stand(w, 8f)
        for (i in going.indices) for (j in i + 1 until going.size) {
            assertTrue("apart", dist(going[i].x, going[i].y, going[j].x, going[j].y) > 1f)
        }
    }
}

class GuardTacticsTest {
    /** The compound with only you and one guard, in the open courtyard near the crates. */
    private fun duel(seed: Long = 11): Triple<World, Actor, EnemyBrain> {
        val w = World(seed = seed, squad = false, level = Campaign.DUST_GATE)
        val g = w.actors.first { it.team != w.playerTeam && it.role == Role.RIFLEMAN }
        w.actors.removeAll { it.team != w.playerTeam && it !== g }
        val p = w.player
        p.x = 24.5f; p.y = 36.5f; p.facing = -PI_F / 2f
        g.x = 27.5f; g.y = 30.5f; g.facing = PI_F / 2f
        return Triple(w, g, g.brain as EnemyBrain)
    }

    private fun run(w: World, seconds: Float, until: () -> Boolean = { false }) {
        var t = 0f
        while (t < seconds && !until()) { w.update(1f / 60f, Input()); w.player.hp = 100f; t += 1f / 60f }
    }

    @Test
    fun aGuardUnderFireGetsIntoCoverAndShootsFromIt() {
        val (w, g, b) = duel()
        val p = w.player
        w.applyDamage(g, 15f, p, 0f, -1f, HitZone.TORSO)
        run(w, 1f)
        w.applyDamage(g, 15f, p, 0f, -1f, HitZone.TORSO)
        run(w, 6f) { b.tactic == EnemyBrain.Tactic.HIDE }
        assertEquals(EnemyBrain.Tactic.HIDE, b.tactic)
        // Hidden: your bullets can't reach them there.
        assertTrue("behind cover", !w.map.lineClear(p.x, p.y, g.x, g.y, Block.BULLET) || (g.inCover && !g.peeking))
        // Then they come up to shoot, and duck again.
        run(w, 6f) { b.tactic == EnemyBrain.Tactic.PEEK }
        assertEquals(EnemyBrain.Tactic.PEEK, b.tactic)
    }

    @Test
    fun aBadlyHurtGuardFallsBackInsteadOfStandingThere() {
        val (w, g, b) = duel()
        val p = w.player
        w.applyDamage(g, 10f, p, 0f, -1f, HitZone.TORSO)
        run(w, 0.5f)
        val before = dist(p.x, p.y, g.x, g.y)
        g.hp = 40f
        w.applyDamage(g, 5f, p, 0f, -1f, HitZone.LEG)
        assertEquals(EnemyBrain.Tactic.FALL_BACK, b.tactic)
        run(w, 4f)
        assertTrue("got further away: $before -> ${dist(p.x, p.y, g.x, g.y)}", dist(p.x, p.y, g.x, g.y) > before + 1.5f)
    }

    @Test
    fun guardsThrowGrenadesAtSomeoneTheyCantSee() {
        var thrown = 0
        for (seed in 1L..4L) {
            val (w, g, _) = duel(seed)
            val p = w.player
            g.frags = 1; g.flashes = 1
            w.applyDamage(g, 10f, p, 0f, -1f, HitZone.TORSO)
            run(w, 0.3f)
            // You back off a few metres and stay out there.
            p.x = 23.5f; p.y = 37.5f
            run(w, 12f) { g.frags + g.flashes < 2 }
            if (g.frags + g.flashes < 2) thrown++
        }
        assertTrue("at least some guards threw something ($thrown of 4)", thrown >= 2)
    }
}
