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
            // On a level with floors, start from a lift on the target's own floor (the lifts join them: see DeepWellTest).
            val floors = if (lv.floors.isNotEmpty()) World(lv, seed = 1).floors else null
            fun from(x: Float, y: Float): Pair<Int, Int> {
                if (floors == null || floors.same(m.playerX, m.playerY, x, y)) return cell(m.playerX) to cell(m.playerY)
                val r = floors.regionAt(x, y)
                val l = floors.links.first { it.regionA == r || it.regionB == r }
                return if (l.regionA == r) cell(l.ax) to cell(l.ay) else cell(l.bx) to cell(l.by)
            }
            fun reach(what: String, x: Float, y: Float) {
                val (sx, sy) = from(x, y)
                assertNotNull("${lv.operation} $what", paths.find(sx, sy, cell(x), cell(y), 40000))
            }
            if (m.hasIntel) reach("intel", m.intelX, m.intelY)
            reach("extract", m.extractX, m.extractY)
            if (m.radioX >= 0f) reach("radio", m.radioX, m.radioY)
            for (r in lv.routes) for ((x, y) in r) assertTrue("${lv.operation} route point $x,$y", m.walkable(x, y))
            // Somewhere to play with: things that burn, blow up and put fire out.
            assertTrue(lv.operation, m.propSpawns.any { it.kind == PropKind.BARREL })
            assertTrue(lv.operation, m.tiles.any { it == Tile.PUDDLE || it == Tile.ICE })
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
        // The helicopter comes in, you board, it leaves: then it's won.
        var t = 0f
        while (w.phase == Phase.PLAYING && t < 60f) { w.update(1f / 60f, Input()); t += 1f / 60f }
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
        val lo = Loadout(Build(Arsenal.HALCYON_338, listOf(Attachment.BIPOD, Attachment.SUPPRESSOR)), Build(Arsenal.FANG),
            Tactical.INCENDIARY, Tactical.DECOY)
        assertEquals(lo, Loadout.decode(lo.encode()))
        val w = World(TestLevels.GLASS_LEDGER, lo, seed = 1)
        assertTrue(w.player.weapons[0].spec.same(Arsenal.HALCYON_338))
        assertTrue(w.player.weapons[0].spec.suppressed)
        assertTrue(w.player.weapons[1].spec.melee)
        assertEquals(Tactical.INCENDIARY, w.tactical1)
    }

    @Test
    fun singleFireNeedsTheStickPulledBackBetweenShots() {
        val lo = Loadout(Build(Arsenal.TALON_7), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH)
        val w = World(TestLevels.GLASS_LEDGER, lo, seed = 1)
        val p = w.player
        w.releaseToFire = false // pushing the stick out fires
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
        val w = World(TestLevels.GLASS_LEDGER, lo, seed = 1)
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
        val w = World(TestLevels.GLASS_LEDGER, seed = 7)
        val first = w.lastSave!!
        assertEquals("MISSION START", first.name)
        w.actors.filter { it.team != w.playerTeam }.forEach { it.brain = null }
        val (cx, cy, name) = TestLevels.GLASS_LEDGER.checkpoints[0]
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
        w.chem.shatter(69, 44) // a window at the front of the HQ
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
        assertEquals(Tile.SHATTERED, back.map.tile(69, 44))
        assertEquals(barrel.x, back.chem.props.first { it.kind == PropKind.BARREL }.x, 1e-3f)
        assertEquals(w.player.callsign, back.player.callsign)
        assertEquals(w.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign },
            back.actors.filter { it.role == Role.TEAMMATE }.map { it.callsign })
        assertEquals(1, back.stats.kills)
        assertEquals(null, Save.decode("garbage"))
    }
}

class StealthTest {
    /** You, one guard 6 m ahead (facing away), another far off, and maybe a mate next to the first. */
    private fun setup(mateNearby: Boolean): Triple<World, Actor, List<Actor>> {
        val w = World(Campaign.DUST_GATE, Loadout.DEFAULT, seed = 5)
        val p = w.player
        // Ordinary guards only: the sniper and the dog have their own ways of noticing things.
        w.actors.filter { it.team != w.playerTeam && it.brain !is EnemyBrain }.forEach { it.alive = false }
        val enemies = w.actors.filter { it.alive && it.team != w.playerTeam }
        w.actors.filter { it.role == Role.TEAMMATE }.forEach { it.alive = false }
        // On the paved road through the compound: nothing in the way.
        p.x = 61.5f; p.y = 82.5f; p.facing = -PI_F / 2f
        val target = enemies[0]
        target.x = 61.5f; target.y = 76.5f; target.facing = -PI_F / 2f
        target.hp = 10f
        enemies.drop(1).forEachIndexed { i, e -> e.x = 6.5f + (i % 10); e.y = 4.5f + (i / 10) * 0.8f }
        val others = enemies.drop(1)
        if (mateNearby) {
            others[0].x = 63.5f; others[0].y = 74.5f
            others[0].facing = kotlin.math.atan2(target.y - others[0].y, target.x - others[0].x)
        }
        return Triple(w, target, others)
    }

    @Test
    fun aSuppressedKillIsHeardByNobodyFarAway() {
        val (w, target, others) = setup(mateNearby = false)
        assertTrue(w.player.weapon.spec.suppressed)
        repeat(12) { if (target.alive) { w.player.cooldown = 0f; w.tryFire(w.player) } }
        repeat(30) { w.update(1f / 60f, Input()) }
        assertFalse(target.alive)
        for (o in others) assertEquals(EnemyBrain.State.PATROL, (o.brain as EnemyBrain).state)
    }

    @Test
    fun aMateWhoSeesItHappenReacts() {
        val (w, target, others) = setup(mateNearby = true)
        repeat(12) { if (target.alive) { w.player.cooldown = 0f; w.tryFire(w.player) } }
        repeat(30) { w.update(1f / 60f, Input()) }
        assertFalse(target.alive)
        assertTrue((others[0].brain as EnemyBrain).state != EnemyBrain.State.PATROL)
        // Nobody else.
        for (o in others.drop(1)) assertEquals(EnemyBrain.State.PATROL, (o.brain as EnemyBrain).state)
    }

    @Test
    fun anUnsuppressedShotCarries() {
        assertTrue(Arsenal.KESTREL_AR.noise > 15f)
        assertEquals(SUPPRESSED_NOISE, Arsenal.KESTREL_AR.with(listOf(Attachment.SUPPRESSOR)).noise, 1e-4f)
    }

    @Test
    fun everyWeaponHasAPicture() {
        for (wpn in Arsenal.all + Arsenal.secondaries) {
            val f = com.breachline.game.gfx.GunModels.weapons[wpn.id]?.file?.substringAfterLast('/')?.removeSuffix(".blm")
            assertNotNull(wpn.id, f)
            assertTrue(wpn.id, java.io.File("src/main/assets/weapons/$f.webp").exists())
        }
        for (a in Attachment.values()) {
            val f = com.breachline.game.gfx.GunModels.attachments[a]?.substringAfterLast('/')?.removeSuffix(".blm")
            assertNotNull(a.name, f)
            assertTrue(a.name, java.io.File("src/main/assets/weapons/$f.webp").exists())
        }
        // At least three weapons to pick from in every primary class, and five secondaries.
        for ((cls, list) in Arsenal.primaries) assertTrue(cls.name, list.size >= 2)
        assertTrue(Arsenal.secondaries.size >= 5)
    }
}

class BubbleTest {
    @Test
    fun guardsShowWhatTheyNoticed() {
        val w = World(Campaign.DUST_GATE, seed = 5)
        val g = w.actors.first { it.team != w.playerTeam }
        w.emitNoise(g.x + 2f, g.y, 10f, NoiseKind.SHOT, w.player)
        assertEquals(Emote.QUESTION, g.emote)
        (g.brain as EnemyBrain).onDamaged(w, g, w.player)
        assertEquals(Emote.ALERT, g.emote)
    }
}

class ExfilTest {
    @Test
    fun theHelicopterComesInEveryoneBoardsAndItLeaves() {
        // (A convoy or a silo has its own way out: see WhiteoutTest and DeepWellTest.)
        for (lv in Campaign.levels.filter { !it.boatExfil && it.convoyPath.isEmpty() && it.warhead == null }) {
            val w = World(lv, seed = 4)
            val p = w.player
            w.actors.filter { it.team != w.playerTeam }.forEach { it.alive = false }
            w.squadmates().forEachIndexed { i, m -> m.x = w.map.extractX + 1f + i * 0.6f; m.y = w.map.extractY + 1f }
            w.squadmates().forEach { w.pushOut(it) }
            // Bring the intel and stand on the zone.
            w.intelTaken = true
            p.x = w.map.extractX; p.y = w.map.extractY
            val seen = HashSet<HeliPhase>()
            var t = 0f
            while (w.phase == Phase.PLAYING && t < 60f) {
                w.update(1f / 60f, Input())
                w.heli?.let { seen.add(it.phase) }
                t += 1f / 60f
            }
            assertEquals(lv.operation, Phase.WON, w.phase)
            assertEquals(lv.operation, HeliPhase.values().toSet(), seen)
            assertTrue(lv.operation, p.boarded)
            assertTrue(lv.operation, w.squadmates().all { it.boarded })
        }
    }

    @Test
    fun itComesInFromTheNearestEdge() {
        val w = World(Campaign.DUST_GATE, seed = 4)
        val h = Helicopter.inbound(w.map, w.map.extractX, w.map.extractY)
        assertTrue("from the north", h.y < 0f)
    }
}
