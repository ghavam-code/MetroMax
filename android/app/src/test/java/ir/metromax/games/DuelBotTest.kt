package ir.metromax.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuelBotTest {
    @Test
    fun botDoesNotPlayForFirstPlayer() {
        assertEquals(Morris(), DuelBot.move(Morris()))
        assertEquals(Reversi(), DuelBot.move(Reversi()))
        assertEquals(DotsAndBoxes(), DuelBot.move(DotsAndBoxes()))
    }

    @Test
    fun botChoosesLegalMovesForSecondPlayer() {
        val morris = Morris().tap(0)
        val reversi = Reversi().let { it.play(it.moves().first()) }
        val dots = DotsAndBoxes().let { it.draw(it.allLines().first()) }
        assertTrue(
            morris.board.indices.filter { morris.board[it] == null }.map(morris::tap)
                .contains(DuelBot.move(morris))
        )
        assertTrue(reversi.moves().map(reversi::play).contains(DuelBot.move(reversi)))
        assertTrue(
            dots.allLines().filterNot { it in dots.lines }.map(dots::draw)
                .contains(DuelBot.move(dots))
        )
    }
}
