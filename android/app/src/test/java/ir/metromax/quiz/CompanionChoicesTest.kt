package ir.metromax.quiz

import org.junit.Assert.*
import org.junit.Test

class CompanionChoicesTest {
    @Test fun timedChoicesNeverBecomePassengerPoints() {
        val engine = GameEngine(GameFactory { _, _, _, _ -> GameQuestion("?", listOf("a", "b"), 0) },
            { "room" }, pool = listOf(Game.MATH), companions = { true })
        val start = engine.advance(0) as GameState.Voting
        assertTrue(engine.picks(start, 0).isEmpty())
        assertEquals(1, engine.picks(start, 2_000).size)
        val voted = engine.advance(5_000) as GameState.Voting
        assertEquals(2, voted.votes[Game.MATH])
        assertNull(voted.myVote)
        val round = engine.advance(GameRounds.VOTE_MS) as GameState.Playing
        val picks = engine.picks(round, round.endsAt)
        assertEquals(2, picks.size)
        assertEquals(picks, engine.picks(round, round.endsAt - 1))
        assertTrue(picks.all { it in round.question.options.indices })
        assertNull(round.myAnswer)
        assertEquals(0, round.score)
    }
}
