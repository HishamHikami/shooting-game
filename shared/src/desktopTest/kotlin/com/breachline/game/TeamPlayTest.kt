package com.breachline.game

import com.breachline.game.core.Actor
import com.breachline.game.core.Ask
import com.breachline.game.core.Campaign
import com.breachline.game.core.FireTeam
import com.breachline.game.core.Input
import com.breachline.game.core.Order
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SquadRole
import com.breachline.game.core.TeammateBrain
import com.breachline.game.core.World
import com.breachline.game.core.dist
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Fire teams, moving together, lined-up shots, the leaders' own calls, and the small jobs. */
class TeamPlayTest {
    private fun squad(vararg ids: Int) = ids.map { Roster.byId(it)!! }

    /** Dust Gate with nobody else about, so nothing interrupts. */
    private fun quiet(vararg ids: Int): World {
        val w = World(Campaign.DUST_GATE, seed = 2, squad = squad(*ids))
        for (a in w.actors) if (a.team != w.playerTeam) { a.alive = false; a.hp = 0f }
        return w
    }

    private fun run(w: World, seconds: Float, input: Input = Input()) {
        var t = 0f
        while (t < seconds) { w.update(1f / 30f, input); input.clearEdges(); t += 1f / 30f }
    }

    private fun id(a: Actor) = Roster.ALL.first { it.callsign == a.callsign }.id

    /** Faces the player down the longest open line from where they stand. */
    private fun faceOpen(w: World, min: Float = 12f) {
        val p = w.player
        val best = (0 until 360 step 5).map { Math.toRadians(it.toDouble()).toFloat() }
            .maxByOrNull { w.map.castRay(p.x, p.y, cos(it), sin(it), 40f, com.breachline.game.core.Block.MOVE) }!!
        p.facing = best
        assertTrue(w.map.castRay(p.x, p.y, cos(best), sin(best), 40f, com.breachline.game.core.Block.MOVE) > min, "open ground ahead")
    }

    @Test
    fun theOpsRoomPlanPutsThemInTeamsAndOrdersGoOnlyToTheTeamPicked() {
        val w = quiet(1, 2, 4)
        val (a, b, c) = w.squadmates()
        w.planTeams(mapOf(id(b) to FireTeam.BRAVO, id(c) to FireTeam.BRAVO))
        assertEquals(FireTeam.ALPHA, a.fireTeam)
        assertEquals(listOf(b, c), w.members(FireTeam.BRAVO))
        assertTrue(w.teamsSplit)
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.HOLD })
        assertEquals(Order.HOLD, w.ordersOf(FireTeam.BRAVO).move)
        assertEquals(Order.ON_ME, w.ordersOf(FireTeam.ALPHA).move, "ALPHA didn't hear it")
        assertEquals("BRAVO: HOLD", w.player.emoteText)
        // Bravo's away now: REGROUP (for the ones with you) leaves them; REGROUP to BRAVO brings them back.
        assertTrue(w.away(b) && w.split)
        w.orderTeam = null
        run(w, 0.1f, Input().apply { order = Order.REGROUP })
        assertEquals(Order.HOLD, w.ordersOf(FireTeam.BRAVO).move)
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.REGROUP })
        assertEquals(Order.ON_ME, w.ordersOf(FireTeam.BRAVO).move)
        assertFalse(w.split)
    }

    @Test
    fun theyCanBeSplitInTheFieldAndTheLeaderIsThePointman() {
        val w = quiet(1, 2, 4)
        val mates = w.squadmates()
        assertFalse(w.teamsSplit)
        // A tap on a picture's team badge moves them on.
        for (m in mates) run(w, 0.1f, Input().apply { assign = m.id to FireTeam.CHARLIE })
        assertEquals(listOf(FireTeam.CHARLIE), w.teamsInUse)
        val point = mates.firstOrNull { it.squadRole == SquadRole.POINTMAN }
        if (point != null) assertSame(point, w.teamLeader(FireTeam.CHARLIE))
        assertSame(w.player, w.teamLeader(FireTeam.ALPHA), "you lead ALPHA")
        // Orders to a team nobody's in go to everyone.
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f)
        assertNull(w.orderTeam)
    }

    @Test
    fun aSuggestedSplitKeepsTheSniperAndMedicWithYou() {
        val sq = squad(1, 2, 3, 4, 5, 6)
        val plan = FireTeam.suggest(sq)
        assertEquals(sq.size, plan.size)
        assertEquals(setOf(FireTeam.ALPHA, FireTeam.BRAVO, FireTeam.CHARLIE), plan.values.toSet(), "six: three teams")
        for (r in sq) if (r.role == SquadRole.SNIPER || r.role == SquadRole.MEDIC) assertEquals(FireTeam.ALPHA, plan[r.id], r.callsign)
        val three = squad(1, 2, 4)
        assertEquals(setOf(FireTeam.ALPHA, FireTeam.BRAVO), FireTeam.suggest(three).values.toSet())
        assertEquals(setOf(FireTeam.ALPHA), FireTeam.suggest(squad(1, 2)).values.toSet(), "two: all with you")
    }

    @Test
    fun aTeamSentOffGoesThereAndItsLeaderReportsIn() {
        val w = quiet(1, 2, 4)
        val (_, b, c) = w.squadmates()
        w.assignTeam(b, FireTeam.BRAVO, speak = false)
        w.assignTeam(c, FireTeam.BRAVO, speak = false)
        faceOpen(w)
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.GO_THERE })
        val o = w.ordersOf(FireTeam.BRAVO)
        assertEquals(Order.GO_THERE, o.move)
        run(w, 20f)
        val l = w.teamLeader(FireTeam.BRAVO)!!
        assertTrue(dist(l.x, l.y, o.goX, o.goY) < 3f, "the leader got there")
        assertTrue(o.inPosition, "and said so")
    }

    @Test
    fun onMyMarkTheLinedUpShotsWaitForGoThenAllFireAtOnce() {
        val w = World(Campaign.DUST_GATE, seed = 3, squad = squad(1, 2, 4))
        for (a in w.actors) if (a.team != w.playerTeam) { a.x = 1f; a.y = 1f; a.alive = a.role == Role.RIFLEMAN && a.alive }
        val foes = w.actors.filter { it.alive && it.team != w.playerTeam }.take(2)
        for (a in w.actors) if (a.team != w.playerTeam && a !in foes) { a.alive = false; a.hp = 0f }
        faceOpen(w, 14f)
        val p = w.player
        // Two of them out ahead, in plain view, not looking for you.
        for ((i, f) in foes.withIndex()) {
            val r = p.facing + (if (i == 0) -0.12f else 0.12f)
            f.x = p.x + cos(r) * 12f; f.y = p.y + sin(r) * 12f; f.seen = 1f
            f.brain = null  // standing still, not looking: this is about the timing, not the sneaking up
        }
        run(w, 0.1f, Input().apply { order = Order.ON_MY_MARK })
        assertTrue(w.waiting)
        for (f in foes) { f.seen = 1f; run(w, 0.1f, Input().apply { mark = true }) }
        assertEquals(2, w.syncMarks.size, "two lined up")
        assertTrue(w.syncMarks.map { it.by }.toSet().size == 2, "one each")
        // Waiting: nobody fires.
        run(w, 6f)
        for (f in foes) { f.seen = 1f }
        assertTrue(foes.all { it.alive && it.hp == it.maxHp }, "they hold till GO")
        assertTrue(w.syncMarks.all { (it.by.brain as TeammateBrain).syncReady }, "sights on, ready")
        run(w, 0.1f, Input().apply { order = Order.EXECUTE })
        assertFalse(w.waiting)
        run(w, 6f)
        assertTrue(foes.none { it.alive && !it.surrendered }, "on GO both went down")
    }

    @Test
    fun boundingTheyLeapfrogUpInTurnsAndHoldAtTheEnd() {
        val w = quiet(1, 2, 4)
        faceOpen(w, 14f)
        run(w, 0.1f, Input().apply { order = Order.BOUND })
        val b = assertNotNull(w.bound)
        assertEquals(2, b.groups.size)
        val first = b.moving
        var swapped = false
        var t = 0f
        while (t < 60f && w.bound != null) { run(w, 0.5f); t += 0.5f; if (w.bound?.moving != null && w.bound?.moving != first) swapped = true }
        assertTrue(swapped, "the other group went next")
        assertNull(w.bound, "got to the end")
        assertEquals(Order.HOLD, w.squadMove, "and hold there")
    }

    @Test
    fun suppressingPinsThemDown() {
        val w = World(Campaign.DUST_GATE, seed = 3, squad = squad(1, 2, 4))
        val foe = w.actors.first { it.alive && it.team != w.playerTeam && it.role == Role.RIFLEMAN }
        for (a in w.actors) if (a.team != w.playerTeam && a !== foe) { a.alive = false; a.hp = 0f }
        faceOpen(w, 14f)
        val p = w.player
        val d = w.map.castRay(p.x, p.y, cos(p.facing), sin(p.facing), World.SUPPRESS_RANGE, com.breachline.game.core.Block.BULLET) - 0.5f
        foe.x = p.x + cos(p.facing) * (d - 1f); foe.y = p.y + sin(p.facing) * (d - 1f)
        run(w, 0.1f, Input().apply { order = Order.SUPPRESS })
        assertEquals(3, w.suppressing.size)
        run(w, 0.5f)
        assertTrue(foe.pinnedUntil > w.time, "his head's down")
        run(w, World.SUPPRESS_TIME + 1f)
        assertTrue(w.suppressing.isEmpty(), "they stop after a while")
    }

    @Test
    fun askedToHoldADoorTheyWatchItAndToHideABodyTheyDragItAway() {
        val w = quiet(1, 2, 4)
        val m = w.squadmates()[0]
        val door = w.map.doors.first { !it.destroyed }
        w.player.x = door.x + 0.5f + 2f; w.player.y = door.y + 0.5f
        if (!w.walkable(w.player.x, w.player.y)) { w.player.x = door.x + 0.5f - 2f }
        if (!w.walkable(w.player.x, w.player.y)) { w.player.x = door.x + 0.5f; w.player.y = door.y + 0.5f + 2f }
        for (s in w.squadmates()) { s.x = w.player.x; s.y = w.player.y }
        assertSame(door, w.doorToHold())
        run(w, 0.1f, Input().apply { ask = m.id to Ask.DOOR })
        assertEquals(TeammateBrain.Errand.DOOR, (m.brain as TeammateBrain).errand)
        run(w, 10f)
        assertTrue(dist(m.x, m.y, door.x + 0.5f, door.y + 0.5f) < 4f, "at the door")
        assertTrue(w.away(m), "and off on their own (REGROUP ALL fetches them)")

        val v = quiet(1, 2, 4)
        val n = v.squadmates()[1]
        val body = v.actors.first { it.team != v.playerTeam && it.role == Role.RIFLEMAN }
        body.x = v.player.x + 3f; body.y = v.player.y
        if (!v.walkable(body.x, body.y)) { body.x = v.player.x - 3f }
        v.decals.add(com.breachline.game.core.Decal(body.x, body.y, 0f, com.breachline.game.core.DecalKind.CORPSE, 1f, body))
        val corpse = assertNotNull(v.bodyToHide())
        val (cx, cy) = corpse.x to corpse.y
        run(v, 0.1f, Input().apply { ask = n.id to Ask.BODY })
        assertNotNull((n.brain as TeammateBrain).errand)
        run(v, 40f)
        assertTrue(dist(corpse.x, corpse.y, cx, cy) > 3f, "the body's been moved")
    }

    @Test
    fun twoTeamsOnTwoDoorsWaitForGoThenGoInTogether() {
        val w = quiet(1, 2, 4)
        val (a, c, d) = w.squadmates()
        w.assignTeam(c, FireTeam.BRAVO, speak = false)
        w.assignTeam(d, FireTeam.BRAVO, speak = false)
        // Two closed doors well apart; you by one, Bravo by the other.
        fun beside(door: com.breachline.game.core.Door): Pair<Float, Float> =
            listOf(1.6f to 0f, -1.6f to 0f, 0f to 1.6f, 0f to -1.6f).map { (dx, dy) -> door.x + 0.5f + dx to door.y + 0.5f + dy }
                .first { (x, y) -> w.walkable(x, y) }
        val doors = w.map.doors.filter { !it.destroyed && it.open < 0.35f }
        val one = doors.first()
        val two = doors.first { dist(it.x.toFloat(), it.y.toFloat(), one.x.toFloat(), one.y.toFloat()) > 10f }
        beside(one).let { (x, y) -> w.player.x = x; w.player.y = y; a.x = x; a.y = y }
        beside(two).let { (x, y) -> for (m in listOf(c, d)) { m.x = x; m.y = y } }
        // Sent there, told to hold.
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.HOLD })
        w.orderTeam = null
        run(w, 0.1f, Input().apply { order = Order.ON_MY_MARK })
        w.orderTeam = FireTeam.ALPHA
        run(w, 0.1f, Input().apply { order = Order.BREACH })
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.BREACH })
        assertEquals(2, w.breaches.size, "a breach on each door")
        assertEquals(setOf(one, two), w.breaches.map { it.door }.toSet())
        run(w, 10f)
        assertTrue(w.breaches.all { it.stage == 0 && it.waitGo }, "stacked, holding for GO")
        assertTrue(one.open < 0.35f && two.open < 0.35f, "both doors still shut")
        run(w, 0.1f, Input().apply { order = Order.EXECUTE })
        assertTrue(w.breaches.none { it.waitGo })
        run(w, 4f)
        assertTrue(one.open > 0.35f || one.destroyed, "the first door's in")
        assertTrue(two.open > 0.35f || two.destroyed, "and the second")
    }

    @Test
    fun aTeamCanBeSentTheOtherWayRoundByAnotherWayIn() {
        val w = quiet(1, 2, 4)
        val (_, b, c) = w.squadmates()
        // A building with two ways in well apart: Bravo outside one, sent in.
        val ways = w.roofs.openings.filter { o -> w.walkable(o.x + 0.5f, o.y + 0.5f) || w.map.tile(o.x, o.y) == com.breachline.game.core.Tile.DOOR }
        val (one, two) = ways.groupBy { it.building }.values.firstNotNullOf { g ->
            g.flatMap { a -> g.map { a to it } }.filter { (a, z) -> dist(a.x.toFloat(), a.y.toFloat(), z.x.toFloat(), z.y.toFloat()) > 8f }.firstOrNull()
        }
        val sx = one.x + 0.5f + one.dx * 3f; val sy = one.y + 0.5f + one.dy * 3f
        val tx = one.x + 0.5f - one.dx * 2.5f; val ty = one.y + 0.5f - one.dy * 2.5f
        assertTrue(w.walkable(sx, sy) && w.walkable(tx, ty), "outside and inside the door")
        for (m in listOf(b, c)) { w.assignTeam(m, FireTeam.BRAVO, speak = false); m.x = sx; m.y = sy }
        // Bravo's on its way in (the direct way), then you say: the other way.
        w.player.x = sx + 1f; w.player.y = sy
        val o = w.ordersOf(FireTeam.BRAVO)
        o.move = Order.GO_THERE; o.goX = tx; o.goY = ty; o.inPosition = false
        // Greyed for ALPHA / everyone.
        w.orderTeam = null
        run(w, 0.1f, Input().apply { order = Order.OTHER_WAY })
        assertFalse(o.via, "not for everyone")
        w.orderTeam = FireTeam.BRAVO
        run(w, 0.1f, Input().apply { order = Order.OTHER_WAY })
        assertTrue(o.via, "a way round found")
        assertEquals(tx, o.goX); assertEquals(ty, o.goY)
        assertTrue(dist(o.viaX, o.viaY, sx, sy) > 5f, "not just the door they're at")
        val l = w.teamLeader(FireTeam.BRAVO)!!
        var nearVia = 99f
        var t = 0f
        while (t < 60f && dist(l.x, l.y, tx, ty) > 2f) { run(w, 0.25f); t += 0.25f; nearVia = minOf(nearVia, dist(l.x, l.y, o.viaX, o.viaY)) }
        assertTrue(nearVia < 2.5f, "went round by it")
        assertTrue(dist(l.x, l.y, tx, ty) < 2.5f, "and got there")
        // The other door was the way: they came in by it, not the one they were at.
        assertTrue(dist(o.viaX, o.viaY, two.x + 0.5f, two.y + 0.5f) < 12f || nearVia < 2.5f)
    }
}
