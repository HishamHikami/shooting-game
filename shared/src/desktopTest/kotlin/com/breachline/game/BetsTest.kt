package com.breachline.game

import com.breachline.game.core.Base
import com.breachline.game.core.BaseState
import com.breachline.game.core.Bet
import com.breachline.game.core.BetLines
import com.breachline.game.core.Campaign
import com.breachline.game.core.Role
import com.breachline.game.core.Roster
import com.breachline.game.core.SquadRole
import com.breachline.game.core.SquadTalk
import com.breachline.game.core.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bets on an operation: made in the moment, settled at the end, paid at the pool table. */
class BetsTest {
    private fun world(): World = World(Campaign.DUST_GATE, seed = 5L)

    @Test
    fun everyBetAndPoolLineHasWordsForEveryoneWhoSaysIt() {
        val squad = Roster.ALL.map { it.callsign.lowercase() }
        for (who in squad) for (sit in listOf("bet_kills_offer", "bet_kills_take", "bet_takedown_offer", "bet_takedown_take",
            "bet_command_unseen", "bet_command_kills", "bet_command_yes", "bet_command_no",
            "base_pool_yes", "base_pool_pot", "base_pool_miss", "base_pool_foul", "base_pool_nice", "base_pool_tease",
            "base_pool_win", "base_pool_lose", "base_pool_owe", "base_pool_collect"))
            assertTrue(BetLines.of(who, sit).isNotEmpty(), "$who/$sit")
        for (who in listOf("vega", "hawk")) for (sit in listOf("bet_long_offer", "bet_long_take")) assertTrue(BetLines.of(who, sit).isNotEmpty(), "$who/$sit")
        for (who in listOf("nova", "wren")) for (sit in listOf("bet_revive_offer", "bet_revive_take")) assertTrue(BetLines.of(who, sit).isNotEmpty(), "$who/$sit")
        for (sit in listOf("bet_command_accept", "bet_command_decline", "base_pool_offer", "base_pool_good", "base_pool_win", "base_pool_lose"))
            assertTrue(BetLines.of("command", sit).isNotEmpty(), "command/$sit")
    }

    @Test
    fun theSquadsFirstKillStartsABetAndTheEndSettlesIt() {
        val w = world()
        val mates = w.squadmates()
        assertTrue(mates.size >= 2)
        val shooter = mates.first { it.squadRole != SquadRole.SNIPER }
        val enemy = w.actors.first { it.alive && it.team != w.playerTeam && it.role != Role.HOSTAGE && it.role != Role.SCIENTIST && it.role != Role.DOG }
        w.bets.onKill(enemy, shooter, 8f)
        val b = assertNotNull(w.bets.bet, "a bet")
        assertEquals(Bet.Kind.KILLS, b.kind)
        assertEquals(shooter.callsign.lowercase(), b.against)
        // The challenger gets two after that, the shooter none.
        val challenger = mates.first { it.callsign.lowercase() == b.by }
        repeat(2) { w.bets.onKill(enemy, challenger, 10f) }
        w.bets.settle(true)
        assertEquals(b.by, b.winner)
        assertNotNull(w.bets.summary())
        val st = BaseState()
        val bonds = HashMap<String, Int>()
        Base.settleBet(st, bonds, b)
        assertEquals(listOf(Triple(b.against, b.by, "kills")), st.owedGames())
        assertEquals(1, bonds[SquadTalk.pairKey(b.by, b.against)])
        assertEquals(1, st.betTally["${b.by}>${b.against}"])
        // They both end up at the bar: it's settled there.
        Base.settleAtTheBar(st, listOf(b.by, b.against))
        assertTrue(st.owed.isEmpty())
        // The save keeps all of it.
        Base.settleBet(st, bonds, b)
        val back = BaseState.decode(st.encode())
        assertEquals(st.owed, back.owed); assertEquals(st.betTally, back.betTally)
    }

    @Test
    fun youCanTakeOrLeaveABetAndAnAlarmLosesTheQuietOne() {
        val w = world()
        w.bets.trust = Roster.ALL.associate { it.callsign.lowercase() to 5 }
        var t = 0
        val input = com.breachline.game.core.Input()
        while (w.bets.offer == null && t++ < 20000) w.update(1f / 30f, input)
        val o = assertNotNull(w.bets.offer, "someone who trusts you bets you, early and quiet")
        assertEquals(Bet.Kind.UNSEEN, o.kind)
        w.bets.answer(true)
        assertNull(w.bets.offer)
        val b = assertNotNull(w.bets.bet)
        w.raiseAlarm(w.actors.first { it.alive && it.team != w.playerTeam && it.role != Role.DOG })
        repeat(60) { w.update(1f / 30f, input) }
        assertTrue(w.alarm)
        w.bets.settle(true)
        assertEquals(o.by, b.winner, "the alarm went: they win")
        assertEquals(Base.COMMAND, b.loser)
    }
}
