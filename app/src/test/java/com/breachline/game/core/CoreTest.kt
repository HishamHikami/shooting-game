package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

class CoreTest {
    private val map = GameMap(TestLevels.KESTREL_EMBASSY)
    private val paths = Pathfinder(map)

    private fun cell(v: Float) = floor(v).toInt()

    @Test
    fun angleDiffWrapsAround() {
        assertEquals(rad(20f), angleDiff(rad(350f), rad(10f)), 1e-4f)
        assertEquals(-rad(20f), angleDiff(rad(10f), rad(350f)), 1e-4f)
    }

    @Test
    fun mapHasEverythingTheMissionNeeds() {
        assertEquals(3, map.teammateSpawns.size)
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
        val w = World(TestLevels.GLASS_LEDGER, seed = 42)
        val input = Input()
        // Walk north up the path towards the embassy, firing at anything, for 90 simulated seconds.
        var t = 0f
        while (t < 90f && w.phase == Phase.PLAYING) {
            input.moveX = 0f
            input.moveY = -1f
            input.aimX = 0f
            input.aimY = -1f
            input.aimLen = if (w.actors.any { it.team == Team.RED && it.alive && it.seen > 0.5f }) 1f else 0f
            if (w.player.weapon.mag == 0) input.reload = true
            w.update(1f / 60f, input)
            t += 1f / 60f
        }
        assertTrue(w.time > 1f)
        assertTrue(w.player.y < map.playerY) // actually moved
    }

    @Test
    fun visionConeFadesToTheSides() {
        val w = World(TestLevels.GLASS_LEDGER, seed = 1)
        val p = w.player
        p.facing = 0f
        assertEquals(1f, w.coneFactor(p.x + 3f, p.y), 1e-3f)
        assertEquals(1f, w.coneFactor(p.x + 3f * kotlin.math.cos(rad(58f)), p.y + 3f * kotlin.math.sin(rad(58f))), 1e-3f)
        val side = w.coneFactor(p.x + 3f * kotlin.math.cos(rad(80f)), p.y + 3f * kotlin.math.sin(rad(80f)))
        assertTrue(side in 0.1f..0.9f)
        assertEquals(0f, w.coneFactor(p.x - 3f, p.y), 1e-3f)
    }

    private fun duel(): Pair<World, Actor> {
        val w = World(TestLevels.GLASS_LEDGER, SHOTGUN_LOADOUT, seed = 9)
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        w.actors.filter { it !== p && it !== e }.forEach { it.alive = false }
        e.x = p.x; e.y = p.y - 4f
        e.brain = null
        p.facing = -PI_F / 2f
        return w to e
    }

    @Test
    fun enemiesInLineOfSightAreFaintlyVisibleEvenBehindYou() {
        val (w, e) = duel()
        w.player.facing = PI_F / 2f // looking away
        repeat(30) { w.update(1f / 60f, Input()) }
        assertTrue("seen=${e.seen}", e.seen in 0.2f..0.6f)
    }

    @Test
    fun fragGrenadeKillsAnEnemyNextToIt() {
        val (w, e) = duel()
        e.y = w.player.y - 7.5f
        val input = Input().apply { tac1 = true }
        w.update(1f / 60f, input)
        assertEquals(1, w.tactical1Left)
        repeat(200) { w.update(1f / 60f, Input()) }
        assertTrue("enemy hp=${e.hp}", !e.alive)
        assertTrue(w.player.alive)
    }

    @Test
    fun shotgunLoadsOneShellAtATimeAndPistolHasItsOwnTime() {
        val (w, _) = duel()
        val p = w.player
        p.weaponIndex = p.weapons.indexOfFirst { it.spec.same(Arsenal.BREAKER_12) }
        p.weapon.mag = 3
        w.startReload(p)
        repeat((1.0f * 60).toInt()) { w.update(1f / 60f, Input()) }
        assertEquals(4, p.weapon.mag) // 0.45 s start + 0.5 s per shell
        while (!p.weapon.spec.same(Arsenal.VIPER_9)) w.switchWeapon(p)
        p.weapon.mag = 0
        w.startReload(p)
        assertEquals(Arsenal.VIPER_9.emptyReloadTime, p.reloadTotal, 1e-4f)
    }

    companion object {
        val SHOTGUN_LOADOUT = Loadout(Build(Arsenal.BREAKER_12), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
    }

    @Test
    fun saidLinesPutABubbleOverTheSpeaker() {
        val w = World(TestLevels.GLASS_LEDGER, seed = 2)
        val mate = w.squadmates().first()
        assertTrue(w.say(mate, VoiceLine.CONTACT))
        assertEquals(Emote.ALERT, mate.emote)
        // No subtitles: the bubble is the message.
        assertTrue(w.toasts.none { it.text.contains(VoiceLine.CONTACT.text) })
    }
}
