package ir.metromax.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ReversiAndDotsTest {
    @Test
    fun reversi_opens_with_four_pieces_and_four_moves() {
        val g = Reversi()
        assertEquals(2, g.count(Player.FIRST))
        assertEquals(2, g.count(Player.SECOND))
        assertEquals(setOf(19, 26, 37, 44), g.moves())
    }

    @Test
    fun a_move_turns_the_shut_pieces_and_a_cell_that_shuts_none_is_no_move() {
        val g = Reversi().play(19)
        assertEquals(Player.FIRST, g.board[19])
        assertEquals(Player.FIRST, g.board[27])
        assertEquals(4, g.count(Player.FIRST))
        assertEquals(1, g.count(Player.SECOND))
        assertEquals(Player.SECOND, g.turn)
        assertEquals(g, g.play(0))
    }

    @Test
    fun a_player_without_a_move_is_passed_over_and_without_any_the_game_ends() {
        // First at 0, second at 1: the first puts on 2 and takes it; nothing is left to take anywhere.
        val board = MutableList<Player?>(64) { null }
        board[0] = Player.FIRST
        board[1] = Player.SECOND
        val end = Reversi(board = board).play(2)
        assertTrue(end.over)
        assertEquals(Player.FIRST, end.winner)
        assertEquals(3, end.count(Player.FIRST))
    }

    @Test
    fun every_random_reversi_game_ends() {
        repeat(30) { seed ->
            val random = Random(seed)
            var g = Reversi()
            var steps = 0
            while (!g.over) {
                g = g.play(g.moves().random(random))
                assertTrue(++steps <= 60)
            }
            assertTrue(g.count(Player.FIRST) + g.count(Player.SECOND) <= 64)
        }
    }

    @Test
    fun the_fourth_side_owns_the_box_and_draws_again() {
        var g = DotsAndBoxes(size = 2)
        g = g.draw(DotLine(true, 0, 0))
        g = g.draw(DotLine(false, 0, 0))
        g = g.draw(DotLine(true, 1, 0))
        assertEquals(Player.SECOND, g.turn)
        g = g.draw(DotLine(false, 0, 1))
        assertEquals(Player.SECOND, g.boxes[0])
        assertEquals(Player.SECOND, g.turn)
        // Drawn twice or off the board: nothing happens.
        assertEquals(g, g.draw(DotLine(true, 0, 0)))
        assertEquals(g, g.draw(DotLine(true, 0, 5)))
    }

    @Test
    fun one_line_can_close_two_boxes_and_all_lines_end_the_game() {
        var g = DotsAndBoxes(size = 2)
        val shared = DotLine(false, 0, 1)
        assertEquals(12, g.allLines().toSet().size)
        // Every side of the two top boxes but the one they share.
        for (line in listOf(
            DotLine(true, 0, 0), DotLine(true, 0, 1), DotLine(false, 0, 0), DotLine(false, 0, 2),
            DotLine(true, 1, 0), DotLine(true, 1, 1)
        )) {
            g = g.draw(line)
        }
        assertTrue(g.boxes.all { it == null })
        val before = g.turn
        g = g.draw(shared)
        assertEquals(before, g.boxes[0])
        assertEquals(before, g.boxes[1])
        for (line in g.allLines()) g = g.draw(line)
        assertTrue(g.over)
        assertEquals(4, g.count(Player.FIRST) + g.count(Player.SECOND))
        assertEquals(12, g.lines.size)
    }

    @Test
    fun an_even_split_is_a_tie() {
        val g = DotsAndBoxes(
            size = 2,
            boxes = listOf(Player.FIRST, Player.FIRST, Player.SECOND, Player.SECOND)
        )
        assertTrue(g.over)
        assertNull(g.winner)
    }
}
