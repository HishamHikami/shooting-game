package com.breachline.game

import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Campaign
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Pathfinder
import com.breachline.game.core.Role
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.Tile
import com.breachline.game.core.World
import com.breachline.game.core.WeaponState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LootAndFootbridgeTest {
    private val rows = listOf("#".repeat(20)) + List(3) { "#" + "d".repeat(18) + "#" } +
        listOf("#ddddPddEdddddddddd#") + List(3) { "#" + "d".repeat(18) + "#" } + listOf("#".repeat(20))

    private fun world(primary: com.breachline.game.core.WeaponSpec) = World(
        Level(
            number = 89, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(primary), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 3,
    )

    /** Shoots [e] dead in place and gives him [gun]. */
    private fun deadWith(w: World, gun: com.breachline.game.core.WeaponSpec) = w.actors.first { it.team != w.playerTeam && it.role != Role.TEAMMATE }.also { e ->
        e.weapons.clear(); e.weapons.add(WeaponState(gun).apply { reserve = 9999; mag = 7 })
        w.applyDamage(e, 999f, w.player, 0f, 1f)
        assertTrue(!e.alive)
    }

    @Test
    fun walkingOverABodyTakesOnlyRoundsThatFitYourGuns() {
        val w = world(Arsenal.BREAKER_12)
        val shotgun = w.player.weapons[0]
        shotgun.reserve = 0
        // A rifleman's rounds don't fit a shotgun or a 9 mm pistol: nothing taken, the body keeps them.
        val e = deadWith(w, Arsenal.KESTREL_AR)
        w.player.x = e.x; w.player.y = e.y
        w.update(1f / 60f, Input())
        assertEquals(0, shotgun.reserve)
        assertTrue(!e.scavenged)
        // A shotgunner's shells do.
        e.weapons[0] = WeaponState(Arsenal.BREAKER_12)
        w.update(1f / 60f, Input())
        assertEquals(Arsenal.BREAKER_12.magSize, shotgun.reserve)
        assertTrue(e.scavenged)
        // Once only.
        w.update(1f / 60f, Input())
        assertEquals(Arsenal.BREAKER_12.magSize, shotgun.reserve)
    }

    @Test
    fun takeGunSwapsYourGunForHisAndYoursStaysOnTheBody() {
        val w = world(Arsenal.BREAKER_12)
        val p = w.player
        p.weapons[0].mag = 0; p.weapons[0].reserve = 0
        val e = deadWith(w, Arsenal.KESTREL_AR)
        p.x = e.x + 1f; p.y = e.y
        assertEquals(e, w.gunCandidate())
        w.update(1f / 60f, Input().apply { takeGun = true })
        assertEquals(Arsenal.KESTREL_AR.id, p.weapon.spec.id)
        assertEquals(7, p.weapon.mag)
        assertEquals(Arsenal.KESTREL_AR.magSize * World.LOOT_MAGS, p.weapon.reserve)
        assertEquals(Arsenal.BREAKER_12.id, e.weapons[0].spec.id)
        // Swap back: you get your own (empty) gun back, and he gets the rifle with what's left in it.
        w.update(1f / 60f, Input().apply { takeGun = true })
        assertEquals(Arsenal.BREAKER_12.id, p.weapon.spec.id)
        assertEquals(Arsenal.KESTREL_AR.id, e.weapons[0].spec.id)
        assertEquals(Arsenal.KESTREL_AR.magSize * World.LOOT_MAGS, e.weapons[0].reserve)
        // And the picked-up gun survives a checkpoint.
        w.update(1f / 60f, Input().apply { takeGun = true })
        val s = com.breachline.game.core.Save.decode(w.snapshot("T").encode())!!
        assertEquals(Arsenal.KESTREL_AR.id, s.guns[0])
    }

    @Test
    fun noGunToTakeFromADogOrWhenYouAlreadyCarryIt() {
        val w = world(Arsenal.KESTREL_AR)
        val e = deadWith(w, Arsenal.KESTREL_AR)
        w.player.x = e.x + 1f; w.player.y = e.y
        assertNull(w.gunCandidate())
        e.weapons[0] = WeaponState(Arsenal.FANG)
        assertNull(w.gunCandidate())
    }

    @Test
    fun whiteoutGorgeCanStillBeCrossedOnFootOnceTheBridgeIsDown() {
        val w = World(Campaign.WHITEOUT, seed = 3)
        val m = w.map
        // Blow the road bridge.
        w.convoy.collapseBridge(105f, 80f)
        assertEquals(Tile.CHASM, m.tile(104, 80), "the road bridge is gone")
        // East of the gorge back to the start in the west: still a way, over a footbridge.
        val path = assertNotNull(Pathfinder(m).find(120, 60, 90, 60, 40000), "a way across")
        val xs = path.map { it % m.w to it / m.w }
        assertTrue(xs.any { (x, y) -> m.tile(x, y) == Tile.DECK && (y < 40 || y > 100) }, "over a footbridge")
    }
}
