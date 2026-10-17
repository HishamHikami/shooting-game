package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

class CoreTest {
    private val map = GameMap(GameMap.KESTREL_EMBASSY)
    private val paths = Pathfinder(map)

    private fun cell(v: Float) = floor(v).toInt()

    @Test
    fun angleDiffWrapsAround() {
        assertEquals(rad(20f), angleDiff(rad(350f), rad(10f)), 1e-4f)
        assertEquals(-rad(20f), angleDiff(rad(10f), rad(350f)), 1e-4f)
    }

    @Test
    fun mapHasEverythingTheMissionNeeds() {
        assertEquals(2, map.teammateSpawns.size)
        assertTrue(map.enemySpawns.size >= 10)
        assertTrue(map.doors.isNotEmpty())
        assertTrue(map.tiles.any { it == Tile.EXTRACT })
        assertTrue(map.tile(cell(map.playerX), cell(map.playerY)).isFloor)
    }

    @Test
    fun intelAndEveryHostileAreReachableFromTheStart() {
        val sx = cell(map.playerX)
        val sy = cell(map.playerY)
        assertNotNull(paths.find(sx, sy, cell(map.intelX), cell(map.intelY), 5000))
        for (e in map.enemySpawns) {
            assertNotNull("enemy at ${e.x},${e.y}", paths.find(sx, sy, cell(e.x), cell(e.y), 5000))
        }
    }

    @Test
    fun rayStopsAtWallsAndSeesOverCrates() {
        // From the street, looking up the path, the closed front doors block sight.
        val d = map.castRay(12.5f, 41.5f, 0f, -1f, 40f, Block.SIGHT)
        assertEquals(41.5f - 32f, d, 1e-3f)
        assertTrue(map.lineClear(2.5f, 24.5f, 2.5f, 26.5f, Block.SIGHT)) // over a desk
        assertTrue(!map.lineClear(2.5f, 24.5f, 2.5f, 26.5f, Block.BULLET)) // but the desk stops bullets
    }

    @Test
    fun closedDoorsBlockSightUntilOpened() {
        val door = map.doors.first { it.x == 12 && it.y == 31 }
        assertTrue(map.blocks(12, 31, Block.SIGHT))
        door.open = 1f
        assertTrue(!map.blocks(12, 31, Block.SIGHT))
        assertTrue(!map.blocks(12, 31, Block.MOVE))
    }

    @Test
    fun worldRunsAFullFightWithoutCrashing() {
        val w = World(seed = 42)
        val input = Input()
        // Walk north up the path towards the embassy, firing at anything, for 90 simulated seconds.
        var t = 0f
        while (t < 90f && w.phase == Phase.PLAYING) {
            input.moveX = 0f
            input.moveY = -1f
            input.aimX = 0f
            input.aimY = -1f
            input.aimLen = if (w.actors.any { it.team == Team.HOSTILE && it.alive && it.seen > 0.5f }) 1f else 0f
            if (w.player.weapon.mag == 0) input.reload = true
            w.update(1f / 60f, input)
            t += 1f / 60f
        }
        assertTrue(w.time > 1f)
        assertTrue(w.player.y < map.playerY) // actually moved
    }

    @Test
    fun visionConeFadesToTheSides() {
        val w = World(seed = 1)
        val p = w.player
        p.facing = 0f
        assertEquals(1f, w.coneFactor(p.x + 3f, p.y), 1e-3f)
        val side = w.coneFactor(p.x + 3f * kotlin.math.cos(rad(62f)), p.y + 3f * kotlin.math.sin(rad(62f)))
        assertTrue(side in 0.1f..0.9f)
        assertEquals(0f, w.coneFactor(p.x - 3f, p.y), 1e-3f)
    }

    private fun duel(): Pair<World, Actor> {
        val w = World(seed = 9)
        val p = w.player
        // Put one hostile in clear view 5 m north of the player on the street, freeze everyone else.
        val e = w.actors.first { it.team == Team.HOSTILE }
        w.actors.filter { it !== p && it !== e }.forEach { it.alive = false }
        e.x = p.x; e.y = p.y - 5f
        e.brain = null
        p.facing = -PI_F / 2f
        return w to e
    }

    @Test
    fun aimingAtAVisibleEnemyAutoFires() {
        val (w, _) = duel()
        val input = Input().apply { aimX = 0f; aimY = -1f; aimLen = 0.25f } // barely pushed
        repeat(30) { w.update(1f / 60f, input) }
        assertTrue("player should auto-fire, shots=${w.stats.shots}", w.stats.shots > 0)
    }

    @Test
    fun pushingTheStickFiresEvenWithNoTarget() {
        val (w, e) = duel()
        e.alive = false
        val input = Input().apply { aimX = 1f; aimY = 0f; aimLen = 0.6f }
        repeat(30) { w.update(1f / 60f, input) }
        assertTrue(w.stats.shots > 0)
    }

    @Test
    fun tapFiresOneShot() {
        val (w, e) = duel()
        e.alive = false
        val input = Input().apply { tapFire = true }
        w.update(1f / 60f, input)
        assertEquals(1, w.stats.shots)
    }
}
