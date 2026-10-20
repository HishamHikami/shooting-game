package com.breachline.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The heavy's armour, the sniper's slow aim and long sight, the dog's nose and bite. */
class SpecialistsTest {
    private fun world(vararg rows: String) = World(
        Level(
            number = 93, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows.toList(),
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        seed = 8,
    ).also { w -> w.squadmates().forEach { it.alive = false } }

    private fun run(w: World, seconds: Float, each: () -> Unit = {}) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); each(); t += 1f / 60f }
    }

    private fun one(w: World, role: Role) = w.actors.single { it.role == role }

    @Test
    fun theMarkersPutTheNewHostilesDown() {
        val w = world(
            "##########",
            "#H.N.K..P#",
            "##########",
        )
        val h = one(w, Role.HEAVY)
        assertEquals(World.HEAVY_ARMOR, h.armor, 0f)
        assertEquals(Arsenal.ANVIL_60.id, h.weapon.spec.id)
        assertTrue(one(w, Role.SNIPER).brain is SniperBrain)
        val dog = one(w, Role.DOG)
        assertTrue((dog.brain as DogBrain).handler === one(w, Role.HANDLER))
    }

    @Test
    fun armourSoaksBodyHitsByCalibreButNotHeadshots() {
        val w = world("##########", "#H......P#", "##########")
        val h = one(w, Role.HEAVY)
        w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.TORSO, pen = AmmoType.RIFLE.penetration)
        val rifle = h.maxHp - h.hp
        assertTrue("most of a 5.56 round soaked: $rifle", rifle < 12f)
        assertTrue(h.armor < World.HEAVY_ARMOR)
        h.hp = h.maxHp
        w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.TORSO, pen = AmmoType.SHELLS.penetration)
        assertTrue("pellets barely scratch it", h.maxHp - h.hp < rifle)
        h.hp = h.maxHp
        w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.TORSO, pen = AmmoType.FIFTY.penetration)
        assertEquals("the .50 goes straight through", 20f, h.maxHp - h.hp, 0.01f)
        h.hp = h.maxHp
        val armor = h.armor
        w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.HEAD, pen = AmmoType.NINE_MM.penetration)
        assertEquals(20f, h.maxHp - h.hp, 0.01f)
        assertEquals(armor, h.armor, 0f)
    }

    @Test
    fun theArmourComesOffInTheEnd() {
        val w = world("##########", "#H......P#", "##########")
        val h = one(w, Role.HEAVY)
        repeat(30) { if (h.alive) { h.hp = h.maxHp; w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.TORSO, pen = 0.75f) } }
        assertEquals(0f, h.armor, 0f)
        h.hp = h.maxHp
        w.applyDamage(h, 20f, w.player, 0f, 0f, zone = HitZone.TORSO, pen = 0.75f)
        assertEquals(20f, h.maxHp - h.hp, 0.01f)
    }

    @Test
    fun theHeavyNeverGivesUp() {
        val w = world(
            "####################",
            "#........H.........#",
            "#..................#",
            "#..................#",
            "#........P.........#",
            "####################",
        )
        val h = one(w, Role.HEAVY)
        h.hp = 20f
        h.brain!!.onDamaged(w, h, w.player)
        run(w, 5f) { w.player.hp = 100f; w.player.facing = -PI_F / 2f; h.hp = 20f }
        assertFalse(h.surrendered)
    }

    private val range = arrayOf(
        "##############################",
        "#............................#",
        "#.N..........................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#............................#",
        "#..P.........................#",
        "##############################",
    )

    @Test
    fun theSniperSeesFarButTakesAMomentToAim() {
        val w = world(*range)
        val p = w.player
        val s = one(w, Role.SNIPER)
        // Watching the way you come in.
        val toward = kotlin.math.atan2(p.y - s.y, p.x - s.x)
        s.facing = toward
        s.brain = SniperBrain(toward)
        val sb = s.brain as SniperBrain
        // You're 18 m off, beyond anyone else's sight.
        assertTrue(dist(s.x, s.y, p.x, p.y) > 15f)
        var firstHit = -1f
        run(w, 5f) { if (firstHit < 0f && p.hp < p.maxHp) firstHit = w.time }
        assertNotNull(sb.target)
        assertTrue("he fired", firstHit > 0f)
        assertTrue("but not straight away: $firstHit", firstHit >= SniperBrain.AIM_TIME - 0.05f)
    }

    @Test
    fun theDogSmellsYouBehindItInTheDark() {
        val w = world(
            "##################",
            "#F...............#",
            "#................#",
            "#....K...........#",
            "#................#",
            "#..........P.....#",
            "#................#",
            "##################",
        )
        w.power.load(listOf(false to false))
        val p = w.player
        val dog = one(w, Role.DOG)
        val handler = one(w, Role.HANDLER)
        handler.brain = EnemyBrain(handler.x, handler.y, patrols = false)
        dog.facing = PI_F // looking away from you
        handler.facing = PI_F
        var barked = false
        run(w, 1.5f) { if (dog.emote == Emote.ALERT) barked = true }
        assertTrue(barked)
        assertTrue("the handler's coming to look", (handler.brain as EnemyBrain).state != EnemyBrain.State.PATROL)
        // Then it comes for you and bites.
        run(w, 6f) { p.hp = maxOf(p.hp, 50f) }
        assertTrue((dog.brain as DogBrain).target === p || p.timeSinceHit < 6f)
        assertTrue("bitten", p.legWound || p.armWound)
    }

    @Test
    fun theDogStaysAtHeel() {
        val w = world(
            "##################",
            "#................#",
            "#....K...........#",
            "#................#",
            "#................#",
            "#................#",
            "#................#",
            "#................#",
            "#................#",
            "#................#",
            "#................#",
            "#...............P#",
            "##################",
        )
        val dog = one(w, Role.DOG)
        val h = one(w, Role.HANDLER)
        h.brain = null
        h.x = 10.5f; h.y = 4.5f
        run(w, 4f)
        assertTrue(dist(dog.x, dog.y, h.x, h.y) < DogBrain.HEEL + 0.6f)
    }
}
