package ir.metromax.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GamesTest {
    // ---- sudoku

    @Test
    fun a_generated_puzzle_has_one_solution_that_obeys_the_rules() {
        repeat(5) { seed ->
            val puzzle = Sudoku.generate(45, Random(seed))
            assertEquals(81, puzzle.solution.size)
            for (i in 0..8) {
                assertEquals((1..9).toSet(), (0..8).map { puzzle.solution[i * 9 + it] }.toSet())
                assertEquals((1..9).toSet(), (0..8).map { puzzle.solution[it * 9 + i] }.toSet())
                assertEquals((1..9).toSet(),
                    (0..8).map { puzzle.solution[(i / 3 * 3 + it / 3) * 9 + i % 3 * 3 + it % 3] }
                        .toSet()
                )
            }
            assertEquals(45, puzzle.givens.count { it == 0 })
            puzzle.givens.forEachIndexed { i, v -> if (v != 0) assertEquals(puzzle.solution[i], v) }
            assertEquals(1, Sudoku.solutions(puzzle.givens.toIntArray(), limit = 2))
        }
    }

    @Test
    fun a_right_digit_stays_and_scores_a_wrong_one_costs_and_the_turn_passes() {
        val duel = SudokuDuel(Sudoku.generate(40, Random(7)))
        val cell = duel.board.indexOf(0)
        val right = duel.puzzle.solution[cell]
        val wrong = right % 9 + 1
        val a = duel.play(cell, wrong)
        assertEquals(0, a.board[cell])
        assertEquals(-1, a.scoreFirst)
        assertEquals(Player.SECOND, a.turn)
        assertFalse(a.lastRight)
        val b = a.play(cell, right)
        assertEquals(right, b.board[cell])
        assertEquals(Player.SECOND, b.owner[cell])
        assertEquals(1, b.scoreSecond)
        assertEquals(Player.FIRST, b.turn)
        // A filled cell takes nothing more.
        assertEquals(b, b.play(cell, right))
    }

    @Test
    fun the_full_board_gives_the_higher_score_the_game() {
        var duel = SudokuDuel(Sudoku.generate(30, Random(3)))
        while (!duel.over) {
            val cell = duel.board.indexOf(0)
            // The second player always misses.
            duel = if (duel.turn == Player.FIRST) duel.play(cell, duel.puzzle.solution[cell])
            else duel.play(cell, duel.puzzle.solution[cell] % 9 + 1)
        }
        assertEquals(Player.FIRST, duel.winner)
        assertEquals(30, duel.scoreFirst)
    }

    // ---- 3x3

    @Test
    fun three_in_a_row_wins_the_round_and_the_other_opens_the_next() {
        var g = TicTacToe()
        for (c in listOf(0, 3, 1, 4, 2)) g = g.play(c)
        assertEquals(Player.FIRST, g.winner)
        assertEquals(listOf(0, 1, 2), g.line)
        assertEquals(1, g.winsFirst)
        // Nothing more once won.
        assertEquals(g, g.play(8))
        val next = g.nextRound()
        assertEquals(Player.SECOND, next.turn)
        assertEquals(1, next.winsFirst)
        assertTrue(next.board.all { it == null })
    }

    @Test
    fun a_full_board_without_a_line_is_a_draw() {
        var g = TicTacToe()
        for (c in listOf(0, 1, 2, 4, 3, 5, 7, 6, 8)) g = g.play(c)
        assertTrue(g.over)
        assertNull(g.winner)
        assertEquals(1, g.draws)
    }

    // ---- nine pieces

    @Test
    fun the_board_has_24_points_16_lines_and_lines_join_only_along_them() {
        assertEquals(24, Morris.PLACES.size)
        assertEquals(24, Morris.PLACES.toSet().size)
        assertEquals(16, Morris.LINES.size)
        // Each point lies on exactly two lines.
        for (p in 0 until 24) assertEquals(2, Morris.LINES.count { p in it })
        assertEquals(setOf(1, 7), Morris.neighbours(0).toSet())
        assertEquals(setOf(0, 2, 9), Morris.neighbours(1).toSet())
        assertEquals(setOf(1, 8, 10, 17), Morris.neighbours(9).toSet())
    }

    @Test
    fun three_in_a_line_takes_a_piece_outside_a_line() {
        var g = Morris()
        for (p in listOf(0, 8, 1, 9)) g = g.tap(p)
        g = g.tap(2)
        assertTrue(g.removing)
        assertEquals(Player.FIRST, g.turn)
        assertEquals(setOf(8, 9), g.takable().toSet())
        g = g.tap(8)
        assertNull(g.board[8])
        assertEquals(Player.SECOND, g.turn)
        assertFalse(g.removing)
    }

    @Test
    fun pieces_move_only_to_a_neighbour_until_three_are_left() {
        val board = MutableList<Player?>(24) { null }
        listOf(0, 4, 12, 20).forEach { board[it] = Player.FIRST }
        listOf(8, 10, 14).forEach { board[it] = Player.SECOND }
        val four = Morris(board = board, toPlaceFirst = 0, toPlaceSecond = 0)
        assertEquals(setOf(1, 7), four.movesFrom(0).toSet())
        assertEquals(four, four.tap(0).tap(23).copy(selected = null))
        val three = four.copy(board = board.toMutableList().also { it[20] = null })
        assertTrue(three.movesFrom(0).size > 3)
    }

    @Test
    fun down_to_two_pieces_loses() {
        val board = MutableList<Player?>(24) { null }
        listOf(0, 1, 3).forEach { board[it] = Player.FIRST }
        listOf(8, 12, 20).forEach { board[it] = Player.SECOND }
        // The first moves 3 -> 2, making the top line, and takes a piece of the second.
        var g = Morris(board = board, toPlaceFirst = 0, toPlaceSecond = 0)
        g = g.tap(3).tap(2)
        assertTrue(g.removing)
        g = g.tap(8)
        assertEquals(Player.FIRST, g.winner)
    }

    @Test
    fun a_player_who_cannot_move_loses() {
        val board = MutableList<Player?>(24) { null }
        // The second has four pieces, all shut in; the first closes the last way.
        listOf(0, 2, 4, 6).forEach { board[it] = Player.SECOND }
        listOf(1, 3, 5, 15).forEach { board[it] = Player.FIRST }
        val g = Morris(board = board, toPlaceFirst = 0, toPlaceSecond = 0).tap(15).tap(7)
        assertEquals(Player.FIRST, g.winner)
    }
}
