package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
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
        val w = World(seed = 42)
        val input = Input()
        // Walk north up the path towards the embassy, firing at anything, for 90 simulated seconds.
        var t = 0f
        while (t < 90f && w.phase == Phase.PLAYING) {
            input.moveX = 0f
            input.moveY = -1f
            input.fireHeld = w.actors.any { it.team == Team.RED && it.alive && it.seen > 0.5f }
            if (w.player.weapon.mag == 0) input.reload = true
            w.update(1f / 60f, input)
            t += 1f / 60f
        }
        assertTrue(w.time > 1f)
        assertTrue(w.player.y < map.playerY) // actually moved
    }

    @Test
    fun onlyWhatIsOnScreenCountsAsSeen() {
        val w = World(seed = 1)
        val p = w.player
        p.facing = 0f
        assertEquals(1f, w.coneFactor(p.x + 3f, p.y), 1e-3f)
        assertEquals(1f, w.coneFactor(p.x + 3f * kotlin.math.cos(rad(30f)), p.y + 3f * kotlin.math.sin(rad(30f))), 1e-3f)
        assertEquals(0f, w.coneFactor(p.x + 3f * kotlin.math.cos(rad(60f)), p.y + 3f * kotlin.math.sin(rad(60f))), 1e-3f)
        assertEquals(0f, w.coneFactor(p.x - 3f, p.y), 1e-3f)
    }

    private fun duel(loadout: Loadout = Loadout.DEFAULT): Pair<World, Actor> {
        val w = World(seed = 9, loadout = loadout)
        val p = w.player
        val e = w.actors.first { it.team != w.playerTeam }
        w.actors.filter { it !== p && it !== e }.forEach { it.alive = false }
        e.x = p.x; e.y = p.y - 4f
        e.brain = null
        p.facing = -PI_F / 2f
        return w to e
    }

    @Test
    fun anEnemyBehindYouIsNotMarkedButOneInFrontIs() {
        val (w, e) = duel()
        w.player.facing = PI_F / 2f // looking away
        repeat(30) { w.update(1f / 60f, Input()) }
        assertEquals(0f, e.seen, 1e-3f)
        w.player.facing = -PI_F / 2f
        repeat(30) { w.update(1f / 60f, Input()) }
        assertTrue(e.seen > 0.9f)
    }

    @Test
    fun fragGrenadeKillsAnEnemyNextToIt() {
        val (w, e) = duel()
        e.y = w.player.y - 7.5f
        val input = Input().apply { tactical1 = true }
        w.update(1f / 60f, input)
        assertEquals(1, w.tacticalLeft[0])
        repeat(200) { w.update(1f / 60f, Input()) }
        assertTrue("enemy hp=${e.hp}", !e.alive)
        assertTrue(w.player.alive)
    }

    @Test
    fun shotgunLoadsOneShellAtATimeAndPistolHasItsOwnTime() {
        val (w, _) = duel(Loadout.DEFAULT.copy(primary = Build(Arsenal.BREAKER_12)))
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

    @Test
    fun everyVoiceLineHasARecording() {
        val dir = java.io.File("src/main/assets/voice")
        for (line in VoiceLine.values()) for (f in listOf(false, true)) {
            assertTrue("missing ${line.file(f)}", java.io.File(dir, line.file(f) + ".ogg").exists())
        }
    }

    @Test
    fun headshotsKillInOneShotAndLimbsTakeLessThanTheBody() {
        val (w, e) = duel()
        e.facing = PI_F / 2f
        val p = w.player
        while (!p.weapon.spec.same(Arsenal.VIPER_9)) w.switchWeapon(p)
        p.weapon.spec.let { assertTrue(it.damage.base < 100f) }
        fun shootAt(h: Float): Float {
            e.alive = true; e.hp = 100f
            p.cooldown = 0f; p.bloom = 0f; p.speed = 0f; p.reloadTimer = 0f
            p.pitch = w.aimPitch(p, e, h)
            val before = e.hp
            // Average out spread: aim dead-centre with the triangle spread at its narrowest.
            w.tryFire(p)
            return before - e.hp
        }
        assertTrue(w.zoneAt(e, 1.7f, 0f) == HitZone.HEAD)
        assertTrue(w.zoneAt(e, 1.2f, 0f) == HitZone.TORSO)
        assertTrue(w.zoneAt(e, 1.2f, 0.3f) == HitZone.ARM)
        assertTrue(w.zoneAt(e, 0.5f, 0f) == HitZone.LEG)
        assertTrue(w.zoneAt(e, 2.2f, 0f) == null) // over their head
        e.crouching = true
        assertTrue(w.zoneAt(e, 1.7f, 0f) == null) // crouched: that shot goes over
        e.crouching = false
        val head = shootAt(1.72f)
        assertTrue("headshot dealt $head", !e.alive && w.stats.headshots == 1)
        val body = shootAt(1.2f)
        val leg = shootAt(0.45f)
        assertTrue("body=$body leg=$leg", body > leg && leg > 0f)
    }

    @Test
    fun bulletsFlyOverLowCoverButNotThroughIt() {
        // Reception counter (1.08 m) in the lobby at row 27, cols 11-14.
        val m = map
        val low = m.castBullet(12.5f, 29.5f, 0.6f, 0f, -1f, 0f, 10f)
        assertTrue("low shot hits the counter: $low", low < 2.6f && m.hitSurface == 0)
        val high = m.castBullet(12.5f, 29.5f, 1.6f, 0f, -1f, 0f, 3f)
        assertTrue("high shot passes over", high >= 3f)
        val down = m.castBullet(9.5f, 29.5f, 1.6f, 0f, -1f, -0.5f, 10f) // clear marble floor, no counter
        assertTrue("aimed at the floor: $down", m.hitSurface == 1 && kotlin.math.abs(down - 3.2f) < 0.01f)
        val up = m.castBullet(9.5f, 29.5f, 1.6f, 0f, -1f, 0.5f, 10f)
        assertTrue("aimed at the ceiling: $up", m.hitSurface == 2 && kotlin.math.abs(up - 2.4f) < 0.01f)
    }

    @Test
    fun lookingUpAndDownIsLimited() {
        val (w, e) = duel()
        e.alive = false
        w.update(1f / 60f, Input().apply { pitchDelta = 5f })
        assertEquals(World.MAX_PITCH, w.player.pitch, 1e-4f)
        w.update(1f / 60f, Input().apply { pitchDelta = -10f })
        assertEquals(-World.MAX_PITCH, w.player.pitch, 1e-4f)
    }

    @Test
    fun footstepsOnYourRightAreLouderInYourRightEar() {
        // Standing on the street looking north (up the map); someone running to the east.
        val lx = 12.5f; val ly = 41.5f; val north = -PI_F / 2f
        val h = Hearing.place(lx, ly, north, lx + 5f, ly, 1f, 18f, map)!!
        assertTrue("left=${h.left} right=${h.right}", h.right > h.left * 3f)
        assertTrue(!h.muffled)
        // Turn around (face south): now the same steps are in the left ear.
        val turned = Hearing.place(lx, ly, PI_F / 2f, lx + 5f, ly, 1f, 18f, map)!!
        assertTrue(turned.left > turned.right * 3f)
    }

    @Test
    fun soundsGetQuieterWithDistanceAndMuffledBehindOrThroughWalls() {
        val lx = 12.5f; val ly = 41.5f; val north = -PI_F / 2f
        val near = Hearing.place(lx, ly, north, lx, ly - 3f, 1f, 18f, map)!!
        val far = Hearing.place(lx, ly, north, lx, ly - 9f, 1f, 18f, map)!!
        assertTrue(near.left > far.left)
        assertTrue(Hearing.place(lx, ly, north, lx, ly + 3f, 1f, 18f, map)!!.muffled) // behind you
        // Inside the lobby, through the closed front doors.
        assertTrue(Hearing.place(lx, ly - 5f, north, 12.5f, 30.5f, 1f, 30f, map)!!.muffled)
    }

    @Test
    fun fireModesDependOnTheWeapon() {
        assertEquals(listOf(FireMode.AUTO, FireMode.BURST, FireMode.SINGLE), Arsenal.HORNET_MX.modes)
        assertEquals(listOf(FireMode.SINGLE), Arsenal.VIPER_9.modes)
        assertEquals(listOf(FireMode.SINGLE), Arsenal.BREAKER_12.modes)
        val pistol = WeaponState(Arsenal.VIPER_9)
        assertTrue(!pistol.cycleMode())
        val smg = WeaponState(Arsenal.HORNET_MX)
        assertTrue(smg.cycleMode()); assertEquals(FireMode.BURST, smg.mode)
        assertTrue(smg.cycleMode()); assertEquals(FireMode.SINGLE, smg.mode)
    }

    @Test
    fun burstFiresThreeRoundsPerTapAndSingleFiresOne() {
        val (w, e) = duel()
        e.alive = false
        val p = w.player
        p.weaponIndex = p.weapons.indexOfFirst { it.spec.same(Arsenal.HORNET_MX) }
        val smg = p.weapon
        smg.cycleMode() // BURST
        w.update(1f / 60f, Input().apply { firePressed = true; fireHeld = true })
        repeat(40) { w.update(1f / 60f, Input().apply { fireHeld = true }) }
        assertEquals(27, smg.mag)
        smg.cycleMode() // SINGLE
        w.update(1f / 60f, Input().apply { firePressed = true; fireHeld = true })
        repeat(40) { w.update(1f / 60f, Input().apply { fireHeld = true }) }
        assertEquals(26, smg.mag)
        smg.cycleMode() // AUTO
        repeat(40) { w.update(1f / 60f, Input().apply { fireHeld = true }) }
        assertTrue(smg.mag < 20)
    }

    @Test
    fun lookingTurnsYouAndTheStickMovesRelativeToYourView() {
        val (w, e) = duel()
        e.alive = false
        val p = w.player
        val x0 = p.x
        w.update(1f / 60f, Input().apply { lookDelta = PI_F / 2f }) // turn right: now facing east
        repeat(30) { w.update(1f / 60f, Input().apply { moveY = -1f }) } // stick forward
        assertTrue("moved east: ${p.x - x0}", p.x - x0 > 0.5f)
    }

    @Test
    fun damageComesFromTheWeaponProfileAndBodyPart() {
        val smg = Arsenal.HORNET_MX.damage
        val body = Damage.compute(smg, HitZone.TORSO, 5f).amount
        assertEquals(21f, body, 1e-3f)
        assertEquals(21f * 0.6f, Damage.compute(smg, HitZone.ARM, 5f).amount, 1e-3f)
        assertEquals(21f * 0.7f, Damage.compute(smg, HitZone.LEG, 5f).amount, 1e-3f)
        // Range falloff: full to 8 m, 60% by 17 m.
        assertEquals(21f * 0.6f, Damage.compute(smg, HitZone.TORSO, 17f).amount, 1e-3f)
        assertTrue(Damage.compute(smg, HitZone.TORSO, 12f).amount in 12.6f..21f)
        // Headshots kill within the weapon's headshot range; a far shotgun pellet to the head doesn't.
        assertTrue(Damage.compute(smg, HitZone.HEAD, 10f).lethal)
        assertTrue(Damage.compute(Arsenal.BREAKER_12.damage, HitZone.HEAD, 4f).lethal)
        val far = Damage.compute(Arsenal.BREAKER_12.damage, HitZone.HEAD, 9f)
        assertTrue(!far.lethal && far.amount > 0f)
    }

    @Test
    fun scoreCountsDamageKillsAndHeadshots() {
        val (w, e) = duel()
        val p = w.player
        w.applyDamage(e, 30f, p, 0f, -1f, HitZone.TORSO)
        assertEquals(30, w.stats.score)
        assertEquals(1, w.stats.zoneHits[HitZone.TORSO.ordinal])
        assertEquals(1, w.damageNumbers.size)
        w.applyDamage(e, 10f, p, 0f, -1f, HitZone.HEAD, lethal = true)
        assertTrue(!e.alive)
        // 30 + the remaining 70 health + kill + headshot bonus.
        assertEquals(30 + 70 + Points.KILL + Points.HEADSHOT_KILL, w.stats.score)
        assertEquals(1, w.stats.headshots)
    }

    @Test
    fun damageTableInTheGamePlanMatchesTheWeapons() {
        val table = Damage.table(Arsenal.all)
        val doc = java.io.File("../GAME_PLAN.md").readText()
        if (!doc.contains(table)) {
            java.io.File("build/damage_table.md").writeText(table)
            org.junit.Assert.fail("GAME_PLAN.md damage table is out of date; new table written to app/build/damage_table.md:\n$table")
        }
    }

    @Test
    fun deadSoldiersDropTheirWeaponWithAmmo() {
        val (w, e) = duel()
        w.applyDamage(e, 500f, w.player, 0f, -1f)
        assertEquals(1, w.pickups.size)
        val pk = w.pickups[0]
        assertTrue(pk.spec === e.weapon.spec && pk.ammo > 0)
        assertTrue(e.deathAnim in 0..3)
    }

    @Test
    fun ammoPickupFillsUpToTheLimitAndNotWhenFull() {
        val (w, e) = duel()
        e.alive = false
        val p = w.player
        val smg = p.weapons.first { it.spec.same(Arsenal.HORNET_MX) }
        val pistol = p.weapons.first { it.spec.same(Arsenal.VIPER_9) }
        smg.reserve = 140   // 10 short of 150
        pistol.reserve = 60 // 12 short of 72
        w.pickups.add(Pickup(p.x, p.y, 0f, Arsenal.HORNET_MX, 50))
        w.update(1f / 60f, Input())
        assertEquals(150, smg.reserve)
        assertEquals(72, pistol.reserve) // 9mm is shared between them
        assertEquals(50 - 10 - 12, w.pickups[0].ammo)
        // Everything full now: nothing more is taken and the HUD says so.
        w.update(1f / 60f, Input())
        assertEquals(28, w.pickups[0].ammo)
        assertTrue(w.nearPickupFull)
        // Ammo of a type you don't use stays on the floor.
        w.pickups.clear()
        w.pickups.add(Pickup(p.x, p.y, 0f, Arsenal.KESTREL_AR, 40))
        w.update(1f / 60f, Input())
        assertEquals(40, w.pickups[0].ammo)
    }

    @Test
    fun youCanSwapForADroppedWeapon() {
        val (w, e) = duel()
        e.alive = false
        val p = w.player
        val before = p.weapon.spec
        w.pickups.add(Pickup(p.x, p.y, 0f, Arsenal.KESTREL_AR, 45))
        w.update(1f / 60f, Input().apply { pickUp = true })
        assertTrue(p.weapon.spec === Arsenal.KESTREL_AR)
        assertEquals(30, p.weapon.mag)
        assertEquals(15, p.weapon.reserve)
        assertTrue(w.pickups.any { it.spec === before }) // your old one is on the floor
    }

    @Test
    fun botsNeverRunDryButThePlayerDoes() {
        val (w, e) = duel()
        e.infiniteAmmo = true
        e.weapon.mag = 0
        e.weapon.reserve = 0
        w.startReload(e)
        assertTrue(e.reloading)
        val p = w.player
        p.weapon.mag = 0
        p.weapon.reserve = 0
        w.startReload(p)
        assertTrue(!p.reloading)
    }

    @Test
    fun easyDifficultySoftensHitsAndHeadshotsDontKillYou() {
        val w = World(seed = 9, difficulty = Difficulty.EASY)
        val e = w.actors.first { it.team != w.playerTeam }
        w.applyDamage(w.player, 20f, e, 0f, 1f)
        assertEquals(100f - 12f, w.player.hp, 1e-3f)
        w.player.hp = 100f
        w.applyDamage(w.player, 20f, e, 0f, 1f, HitZone.HEAD, lethal = true)
        assertTrue(w.player.alive)
        val hard = World(seed = 9, difficulty = Difficulty.HARD)
        val he = hard.actors.first { it.team != hard.playerTeam }
        hard.applyDamage(hard.player, 20f, he, 0f, 1f)
        assertEquals(75f, hard.player.hp, 1e-3f)
    }

    @Test
    fun proneIsLowSlowSteadyAndHardToHit() {
        val (w, e) = duel()
        e.alive = false
        val p = w.player
        // Getting down takes a moment, then you crawl slowly.
        w.update(1f / 60f, Input().apply { prone = true })
        assertTrue(p.prone && !p.crouching)
        assertEquals(0.42f, w.eyeHeight(p), 1e-4f)
        assertTrue("can't fire while getting down", !w.tryFire(p))
        repeat(40) { w.update(1f / 60f, Input().apply { prone = true }) }
        val y0 = p.y
        repeat(60) { w.update(1f / 60f, Input().apply { prone = true; moveY = -1f }) }
        val crawl = y0 - p.y
        assertTrue("crawls about 0.8 m/s: $crawl", crawl in 0.5f..1.1f)
        // A shot at chest height of a standing man passes over someone lying down.
        assertTrue(w.zoneAt(p, 1.2f, 0f) == null)
        assertTrue(w.zoneAt(p, 0.2f, 0f) != null)
    }

    // ------------------------------------------------------------------ stealth

    /** A solo world on the street with only the given number of guards left, placed by the caller. */
    private fun stealthWorld(guards: Int, squad: Boolean = false, loadout: Loadout = Loadout.DEFAULT): Pair<World, List<Actor>> {
        val w = World(seed = 5, squad = squad, loadout = loadout)
        val hostiles = w.actors.filter { it.team != w.playerTeam }
        val keep = hostiles.take(guards)
        w.actors.removeAll { it.team != w.playerTeam && it !in keep }
        w.player.facing = -PI_F / 2f // north, up the street
        return w to keep
    }

    private fun brain(a: Actor) = a.brain as EnemyBrain

    @Test
    fun theMissionHasTwelveHostilesAndSoloHasNoSquad() {
        assertEquals(12, World(seed = 1).hostilesLeft)
        assertEquals(3, World(seed = 1).squadmates().size)
        val solo = World(seed = 1, squad = false)
        assertEquals(0, solo.squadmates().size)
        assertEquals(12, solo.hostilesLeft)
    }

    @Test
    fun aTakedownFromBehindIsSilent() {
        val (w, g) = stealthWorld(2)
        val p = w.player
        val (e, other) = g
        e.x = p.x; e.y = p.y - 1f; e.facing = -PI_F / 2f   // right in front of you, looking away
        other.x = p.x + 6f; other.y = p.y; other.facing = 0f // further off, looking away too
        w.update(1f / 60f, Input())
        assertTrue("takedown offered", w.takedownTarget === e)
        w.update(1f / 60f, Input().apply { takedown = true })
        assertTrue(!e.alive)
        assertEquals(1, w.stats.takedowns)
        assertEquals(Points.TAKEDOWN + Points.KILL, w.stats.score)
        repeat(120) { w.update(1f / 60f, Input()) }
        assertEquals(EnemyBrain.State.PATROL, brain(other).state)
        assertTrue(!w.alarm)
        assertEquals(Stealth.HIDDEN, w.stealth())
    }

    @Test
    fun noTakedownOnAGuardWhoIsFacingYouInAFight() {
        val (w, g) = stealthWorld(1)
        val p = w.player
        val e = g[0]
        e.x = p.x; e.y = p.y - 1.2f; e.facing = PI_F / 2f // facing you
        repeat(30) { w.update(1f / 60f, Input()); p.hp = 100f }
        assertTrue(brain(e).hunting === p)
        assertTrue(w.takedownTarget == null)
    }

    @Test
    fun theSuppressedPistolOnlyCarriesAFewMetres() {
        val (w, g) = stealthWorld(1)
        val p = w.player
        val e = g[0]
        e.x = p.x + 7f; e.y = p.y; e.facing = 0f // 7 m to your right, looking away
        assertTrue(p.weapon.spec.suppressed)
        w.update(1f / 60f, Input().apply { firePressed = true; fireHeld = true })
        repeat(10) { w.update(1f / 60f, Input()) }
        assertEquals(1, w.stats.shots)
        assertEquals(EnemyBrain.State.PATROL, brain(e).state)
        // An SMG without a suppressor is loud: the same shot brings the guard over.
        p.weapons[p.weaponIndex] = WeaponState(Arsenal.HORNET_MX)
        p.cooldown = 0f
        w.update(1f / 60f, Input().apply { firePressed = true; fireHeld = true })
        w.update(1f / 60f, Input())
        assertEquals(EnemyBrain.State.INVESTIGATE, brain(e).state)
    }

    @Test
    fun aGuardWhoSpotsYouRadiosTheAlarmUnlessYouStopHimFirst() {
        for (stopHim in listOf(false, true)) {
            val (w, g) = stealthWorld(2)
            val p = w.player
            val (e, far) = g
            e.x = p.x; e.y = p.y - 5f; e.facing = PI_F / 2f // looking straight at you
            far.x = p.x + 10f; far.y = p.y; far.facing = 0f
            var t = 0f
            while (brain(e).hunting !== p && t < 3f) { w.update(1f / 60f, Input()); p.hp = 100f; t += 1f / 60f }
            assertTrue("spotted", brain(e).hunting === p)
            assertEquals(Stealth.SPOTTED, w.stealth())
            assertTrue(!w.alarm)
            if (stopHim) w.applyDamage(e, 10f, p, 0f, -1f, HitZone.HEAD, lethal = true)
            repeat(((EnemyBrain.RADIO_TIME + 1f) * 60).toInt()) { w.update(1f / 60f, Input()); p.hp = 100f }
            if (stopHim) {
                assertTrue("killed before the call got out: no alarm", !w.alarm)
            } else {
                assertTrue(w.alarm)
                assertTrue(w.stats.alarmRaised)
                assertEquals(Stealth.ALARM, w.stealth())
                // Everyone close enough comes looking.
                assertTrue(brain(far).state != EnemyBrain.State.PATROL)
            }
        }
    }

    @Test
    fun aGuardWhoFindsABodyComesToLookAndRaisesTheAlarm() {
        val (w, g) = stealthWorld(2)
        val p = w.player
        val (body, e) = g
        p.x = 3.5f; p.y = 42.5f // out of the way, behind the van
        body.x = 18.5f; body.y = 41.5f; body.alive = false; body.hp = 0f
        e.x = 22.5f; e.y = 41.5f; e.facing = PI_F // a few metres away, looking at it
        repeat(30) { w.update(1f / 60f, Input()) }
        assertTrue(body.id in w.foundBodies)
        assertEquals(EnemyBrain.State.INVESTIGATE, brain(e).state)
        repeat(((EnemyBrain.RADIO_TIME + 1f) * 60).toInt()) { w.update(1f / 60f, Input()) }
        assertTrue(w.alarm)
    }

    @Test
    fun theSquadHoldsFireUntilTheShootingStarts() {
        val (w, g) = stealthWorld(2, squad = true)
        val p = w.player
        val (e, far) = g
        // A guard in the garden in plain view of the squad, looking away.
        e.x = 12.5f; e.y = 35.5f; e.facing = -PI_F / 2f
        far.x = 2.5f; far.y = 1.5f
        repeat(120) { w.update(1f / 60f, Input()); p.hp = 100f; e.facing = -PI_F / 2f }
        assertTrue(!w.weaponsFree)
        assertEquals(100f, e.hp, 0.01f)
        w.raiseAlarm(far, far.x, far.y)
        assertTrue(w.weaponsFree)
        var t = 0f
        while (e.alive && e.hp >= 100f && t < 5f) { w.update(1f / 60f, Input()); p.hp = 100f; t += 1f / 60f }
        assertTrue("squad opened fire", !e.alive || e.hp < 100f)
    }

    // ------------------------------------------------------------------ cover and mounting

    @Test
    fun coverSlidesAlongTheVanStopsAtTheEndAndLeansOutFromThere() {
        val (w, _) = stealthWorld(0)
        val p = w.player
        p.x = 8.5f; p.y = 41.5f; p.facing = PI_F // the van is just to your left (west)
        w.update(1f / 60f, Input())
        assertTrue(w.coverAvailable)
        w.update(1f / 60f, Input().apply { cover = true })
        assertTrue(p.inCover)
        assertEquals(1f, p.coverNx, 1e-3f)
        assertTrue("back against it", p.x - 8f < p.radius + 0.08f)
        // Look along the van and push forward: you slide along it and stop at its end.
        p.facing = PI_F / 2f
        repeat(240) { w.update(1f / 60f, Input().apply { moveY = -1f }) }
        assertTrue(p.inCover)
        assertTrue("stopped at the end, still against it: ${p.y}", p.y in 42.3f..43f)
        assertTrue(p.coverEdge != 0)
        // Aim: lean out past the end, weapon mounted.
        repeat(30) { w.update(1f / 60f, Input().apply { ads = true }) }
        assertTrue(p.peeking && p.mounted)
        assertTrue("leaning out: ${p.leanY}", p.leanY > 0.25f)
        // Let go: back in cover; pull away from it: out of cover.
        repeat(30) { w.update(1f / 60f, Input()) }
        assertTrue(!p.peeking && abs(p.leanY) < 0.05f)
        p.facing = 0f // facing away from the van, stick forward = away
        repeat(30) { w.update(1f / 60f, Input().apply { moveY = -1f }) }
        assertTrue(!p.inCover)
    }

    @Test
    fun duckedBehindLowCoverYouAreHiddenAndRiseToShoot() {
        val (w, g) = stealthWorld(1)
        val p = w.player
        val e = g[0]
        p.x = 5.5f; p.y = 37.5f; p.facing = -PI_F / 2f // a garden crate just north of you
        e.x = 5.5f; e.y = 32.5f; e.facing = PI_F / 2f   // a guard beyond it, looking your way
        w.update(1f / 60f, Input().apply { cover = true })
        assertTrue(p.inCover && p.coverLow)
        w.update(1f / 60f, Input())
        assertTrue(p.crouching)
        assertTrue("hidden behind the crate", !w.canSee(e, p, rad(65f), 15f))
        // Aim: rise up over it, mounted on the crate, and now you can be seen.
        w.update(1f / 60f, Input().apply { ads = true })
        assertTrue(p.peeking && p.mounted && !p.crouching)
        assertTrue(w.canSee(e, p, rad(65f), 15f))
    }

    @Test
    fun aimingAtAWallCornerOrADeskMountsTheWeapon() {
        val (w, _) = stealthWorld(0)
        val p = w.player
        // Standing behind a garden crate, facing it, aiming down sights.
        p.x = 5.5f; p.y = 37.5f; p.facing = -PI_F / 2f
        p.lastX = p.x; p.lastY = p.y; p.speed = 0f // teleported, not running
        repeat(5) { w.update(1f / 60f, Input().apply { ads = true }) }
        assertTrue(p.mounted && !p.inCover)
        repeat(5) { w.update(1f / 60f, Input()) }
        assertTrue(!p.mounted)
        // Recoil is much smaller mounted.
        p.weaponIndex = p.weapons.indexOfFirst { it.spec.same(Arsenal.HORNET_MX) }
        val free = run {
            val (w2, _) = stealthWorld(0)
            val q = w2.player
            q.facing = -PI_F / 2f
            q.weaponIndex = q.weapons.indexOfFirst { it.spec.same(Arsenal.HORNET_MX) }
            repeat(5) { w2.update(1f / 60f, Input().apply { ads = true }) }
            val p0 = q.pitch
            repeat(10) { w2.update(1f / 60f, Input().apply { ads = true; fireHeld = true }) }
            q.pitch - p0
        }
        repeat(5) { w.update(1f / 60f, Input().apply { ads = true }) }
        val p0 = p.pitch
        repeat(10) { w.update(1f / 60f, Input().apply { ads = true; fireHeld = true }) }
        val mounted = p.pitch - p0
        assertTrue("mounted climb $mounted vs free $free", mounted < free * 0.5f)
    }

    // ------------------------------------------------------------------ loadout

    @Test
    fun loadoutsSaveAndLoadAndRejectNonsense() {
        val l = Loadout(Build(Arsenal.HALCYON_338, listOf(Attachment.SCOPE_8X, Attachment.BIPOD)), Build(Arsenal.FANG), Tactical.SMOKE, Tactical.DECOY)
        assertEquals(l, Loadout.decode(l.encode()))
        assertEquals(Loadout.DEFAULT, Loadout.decode("garbage"))
        assertEquals(Loadout.DEFAULT, Loadout.decode(null))
        // A pistol isn't a primary; an 8x scope doesn't go on an SMG.
        assertEquals(Loadout.DEFAULT.primary, Loadout.decode("VIPER_9:;FANG:;FRAG;FRAG").primary)
        assertEquals(emptyList<Attachment>(), Loadout.decode("HORNET_MX:SCOPE_8X;VIPER_9:;FRAG;FLASH").primary.attachments)
        // One attachment per slot: a new optic replaces the old one; tapping it again takes it off.
        val b = Build(Arsenal.KESTREL_AR).toggle(Attachment.RED_DOT).toggle(Attachment.SCOPE_2X)
        assertEquals(listOf(Attachment.SCOPE_2X), b.attachments)
        assertEquals(emptyList<Attachment>(), b.toggle(Attachment.SCOPE_2X).attachments)
        // Every class has primaries, and every attachment fits something.
        assertEquals(listOf(WeaponClass.RIFLE, WeaponClass.SMG, WeaponClass.LMG, WeaponClass.SNIPER, WeaponClass.SHOTGUN), Arsenal.primaries.map { it.first })
        for (a in Attachment.values()) assertTrue(Arsenal.all.any { it.cls in a.fits })
    }

    @Test
    fun attachmentsChangeHowTheWeaponBehaves() {
        val base = Arsenal.KESTREL_AR
        val quiet = base.with(listOf(Attachment.SUPPRESSOR))
        assertTrue(quiet.suppressed && quiet.noise <= 5f && !base.suppressed)
        assertTrue(quiet.damage.falloffEnd < base.damage.falloffEnd)
        assertEquals(45, base.with(listOf(Attachment.EXTENDED_MAG)).magSize)
        assertEquals(8, Arsenal.BREAKER_12.with(listOf(Attachment.EXTENDED_MAG)).magSize)
        assertEquals(base.reloadTime * 0.7f, base.with(listOf(Attachment.FAST_MAG)).reloadTime, 1e-4f)
        assertTrue(base.with(listOf(Attachment.COMPENSATOR, Attachment.VERTICAL_GRIP)).kick < base.kick * 0.6f)
        assertTrue(base.with(listOf(Attachment.SCOPE_2X)).adsZoom < base.with(listOf(Attachment.RED_DOT)).adsZoom)
        assertTrue(Arsenal.HALCYON_338.with(listOf(Attachment.SCOPE_8X)).scope)
        // The sniper rifle's scope is built in: aiming always looks through it, even with no optic chosen
        // or an old loadout that carried a red dot over from another gun.
        assertTrue(Arsenal.HALCYON_338.scope)
        val carried = Loadout.decode("HALCYON_338:RED_DOT;VIPER_9:;FRAG;FLASH").primary.spec
        assertTrue(carried.scope && carried.adsZoom <= 0.2f)
        assertTrue(Arsenal.HALCYON_338.with(listOf(Attachment.SCOPE_2X)).let { it.scope && it.adsZoom > 0.2f })
        // Attachments that don't fit are ignored.
        assertEquals(base.magSize, Arsenal.FANG.with(listOf(Attachment.EXTENDED_MAG)).magSize.let { if (it == 0) base.magSize else -1 })
    }

    @Test
    fun youDeployWithYourLoadout() {
        val l = Loadout(Build(Arsenal.ANVIL_60, listOf(Attachment.BIPOD)), Build(Arsenal.FANG), Tactical.SMOKE, Tactical.DECOY)
        val w = World(seed = 2, loadout = l)
        val p = w.player
        assertEquals(listOf("ANVIL_60", "FANG"), p.weapons.map { it.spec.id })
        assertEquals(100, p.weapon.mag)
        assertTrue(p.weapon.spec.bipod)
        assertEquals(Tactical.SMOKE, w.tacticals[0])
        assertEquals(2, w.tacticalLeft[1])
    }

    @Test
    fun theKnifeKillsSilentlyFromBehindAndHitsHardFromTheFront() {
        val knife = Loadout.DEFAULT.copy(secondary = Build(Arsenal.FANG))
        for (fromBehind in listOf(true, false)) {
            val (w, g) = stealthWorld(1, loadout = knife)
            val p = w.player
            val e = g[0]
            p.weaponIndex = 1
            assertTrue(p.weapon.spec.melee)
            e.x = p.x; e.y = p.y - 1.2f
            e.facing = if (fromBehind) -PI_F / 2f else PI_F / 2f
            if (!fromBehind) { repeat(40) { w.update(1f / 60f, Input()); p.hp = 100f }; assertTrue(brain(e).hunting === p) }
            p.cooldown = 0f
            w.update(1f / 60f, Input().apply { firePressed = true; fireHeld = true })
            if (fromBehind) {
                assertTrue(!e.alive)
                assertEquals(1, w.stats.takedowns)
            } else {
                assertTrue(e.alive)
                assertEquals(100f - Arsenal.FANG.damage.base, e.hp, 0.5f)
            }
            assertEquals(0, w.stats.shots)
        }
    }

    @Test
    fun smokeBlocksSightBothWays() {
        val (w, g) = stealthWorld(1)
        val p = w.player
        val e = g[0]
        e.x = p.x; e.y = p.y - 6f; e.facing = PI_F / 2f
        assertTrue(w.canSee(e, p, rad(65f), 15f))
        w.smokes.add(Smoke(p.x, p.y - 3f).apply { life = 10f })
        assertTrue(!w.canSee(e, p, rad(65f), 15f))
        assertTrue(!w.canSee(p, e, rad(65f), 15f))
        // Thrown from the tactical slot, it turns into a cloud.
        val (w2, _) = stealthWorld(0, loadout = Loadout.DEFAULT.copy(tactical1 = Tactical.SMOKE))
        w2.update(1f / 60f, Input().apply { tactical1 = true })
        repeat(120) { w2.update(1f / 60f, Input()) }
        assertEquals(1, w2.smokes.size)
        assertTrue(w2.particles.any { it.kind == PKind.SMOKE })
    }

    @Test
    fun aDecoyDrawsAGuardOverToLook() {
        val (w, g) = stealthWorld(1, loadout = Loadout.DEFAULT.copy(tactical2 = Tactical.DECOY))
        val p = w.player
        val e = g[0]
        e.x = p.x + 8f; e.y = p.y; e.facing = 0f // looking away down the street
        p.facing = 0f
        w.update(1f / 60f, Input().apply { tactical2 = true })
        assertEquals(1, w.tacticalLeft[1])
        // Then slip away behind the van while he goes to look.
        p.x = 2.5f; p.y = 41.5f; p.lastX = p.x; p.lastY = p.y
        repeat(180) { w.update(1f / 60f, Input()) }
        assertEquals(1, w.decoys.size)
        assertTrue(brain(e).state != EnemyBrain.State.PATROL)
        assertTrue(!w.alarm && brain(e).hunting == null)
    }
}
