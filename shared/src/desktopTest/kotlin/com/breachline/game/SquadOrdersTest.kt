package com.breachline.game

import com.breachline.game.core.Arsenal
import com.breachline.game.core.Build
import com.breachline.game.core.Input
import com.breachline.game.core.Level
import com.breachline.game.core.Loadout
import com.breachline.game.core.Order
import com.breachline.game.core.Tactical
import com.breachline.game.core.Theme
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SquadOrdersTest {
    private fun world(rows: List<String>) = World(
        Level(
            number = 89, operation = "TEST", location = "", briefing = emptyList(), theme = Theme.CITY, rows = rows,
            intelGoal = "", extractGoal = "", intro = "", intelDone = "", titleView = 1f to 1f,
        ),
        Loadout(Build(Arsenal.HORNET_MX), Build(Arsenal.VIPER_9), Tactical.FRAG, Tactical.FLASH),
        seed = 3,
    )

    private fun run(w: World, seconds: Float) {
        var t = 0f
        while (t < seconds) { w.update(1f / 60f, Input()); w.player.hp = w.player.maxHp; t += 1f / 60f }
    }

    /** A house with a door at the front (south, by you) and one at the back (north). */
    private val house = listOf(
        "##############################",
        "#dddddddddddddddddddddddddddd#",
        "#dddddddddddddddddddddddddddd#",
        "#ddddddd#######D######ddddddd#",
        "#ddddddd#,,,,,,,,,,,,#ddddddd#",
        "#ddddddd#,,,,,,,,,,,,#ddddddd#",
        "#ddddddd#,,,,,,,,,,,,#ddddddd#",
        "#ddddddd#,,,,,,,,,,,,#ddddddd#",
        "#ddddddd#######D######ddddddd#",
        "#ddddddddddddddPddddddddddddd#",
        "#ddddddddddddddddddddddddddddd#".take(30).dropLast(1) + "#",
        "#dddddddddddddTTTddddddddddddd#".take(29) + "#",
        "#dddddddddddddddddddddddddddd#",
        "##############################",
    )

    @Test
    fun flankDoorSendsAManRoundToTheBackDoorAndInWhenYouGoIn() {
        val w = world(house)
        val p = w.player
        val plan = assertNotNull(w.flankPlan(), "two ways into the house")
        assertEquals(3, plan.third.y, "the other way in is the back door")
        w.command(Order.FLANK)
        val f = assertNotNull(w.flank)
        run(w, 20f)
        assertTrue(dist(f.mate.x, f.mate.y, f.waitX, f.waitY) < 1f, "he's waiting outside the back door")
        assertTrue(f.waitY < 3f, "on the outside")
        // You go in: so does he, from his side.
        p.x = 15.5f; p.y = 7f
        run(w, 0.2f)
        assertTrue(f.going)
        run(w, 6f)
        assertTrue(w.roofs.at(f.mate.x, f.mate.y) == plan.first, "he came in the back")
    }

    @Test
    fun breachStacksUpKicksTheDoorFlashesAndGoesIn() {
        val w = world(house)
        val door = assertNotNull(w.breachDoor(), "you're at the front door")
        assertEquals(8, door.y)
        w.command(Order.BREACH)
        val b = assertNotNull(w.breach)
        val inside = w.roofs.at(15.5f, 6f)
        run(w, 3f)
        assertTrue(b.stage >= 1 || b.mates.all { it.y > 8.5f }, "stacking on your side of the door")
        var t = 0f
        while (b.stage < 3 && t < 10f) { run(w, 0.1f); t += 0.1f }
        assertTrue(door.open > 0.5f || door.destroyed, "the door's open")
        assertEquals(World.SQUAD_FLASHES - 1, w.squadFlashes, "a flashbang went in")
        run(w, 6f)
        assertNotNull(w.breach)
        assertTrue(b.mates.all { w.roofs.at(it.x, it.y) == inside && it.y < door.y.toFloat() }, "the squad's inside, past the door")
    }

    @Test
    fun doorOrdersSayWhatTheyNeedWhenThereIsNoDoor() {
        val rows = listOf("#".repeat(20)) + List(4) { "#" + "d".repeat(18) + "#" } +
            listOf("#ddddPddddddddddddd#", "#dddTTTdddddddddddd#") + List(3) { "#" + "d".repeat(18) + "#" } + listOf("#".repeat(20))
        val w = world(rows)
        assertNull(w.flankPlan()); assertNull(w.breachDoor())
        w.toasts.clear()
        val silent = w.squadSilent
        w.command(Order.BREACH)
        assertNull(w.breach)
        assertTrue(w.toasts.isNotEmpty())
        assertEquals(silent, w.squadSilent, "a door order that can't happen leaves the standing orders alone")
    }

    private val field = listOf("#".repeat(60)) + List(4) { "#" + "d".repeat(58) + "#" } +
        listOf("#ddddP" + "d".repeat(53) + "#", "#dddTTT" + "d".repeat(52) + "#") +
        List(4) { "#" + "d".repeat(58) + "#" } + listOf("#".repeat(60))

    @Test
    fun goThereSendsThemToWhereYouLookAndTheyHoldIt() {
        val w = world(field)
        val p = w.player
        p.facing = 0f
        w.command(Order.GO_THERE)
        assertTrue(w.goX > p.x + 20f, "25 m out, east")
        run(w, 14f)
        assertTrue(w.squadmates().all { dist(it.x, it.y, w.goX, w.goY) < 3f }, "they're at the spot")
        // And they stay there when you move.
        p.x -= 10f
        run(w, 4f)
        assertTrue(w.squadmates().all { dist(it.x, it.y, w.goX, w.goY) < 3f })
    }

    @Test
    fun coverMeHoldsAndFiresAndRegroupBringsThemBack() {
        val w = world(field)
        val p = w.player
        w.command(Order.COVER)
        assertEquals(Order.COVER, w.squadMove)
        assertTrue(!w.squadSilent, "cover means shoot")
        val spots = w.squadmates().map { it.x to it.y }
        p.x += 30f
        run(w, 4f)
        assertTrue(w.squadmates().zip(spots).all { (m, s) -> dist(m.x, m.y, s.first, s.second) < 1.5f }, "they stayed put")
        w.command(Order.REGROUP)
        assertEquals(Order.ON_ME, w.squadMove)
        run(w, 10f)
        assertTrue(w.squadmates().all { dist(it.x, it.y, p.x, p.y) < 4f }, "back with you")
    }
}
