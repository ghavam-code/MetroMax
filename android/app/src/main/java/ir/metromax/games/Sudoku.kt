package ir.metromax.games

import kotlin.random.Random

/** A sudoku puzzle with exactly one solution. Cells are numbered row by row, 0..80; 0 = empty. */
data class SudokuPuzzle(val givens: List<Int>, val solution: List<Int>)

object Sudoku {
    /** [holes] cells are emptied from a random solved grid, never so many that a second solution appears. */
    fun generate(holes: Int, random: Random = Random.Default): SudokuPuzzle {
        val solution = IntArray(81)
        fill(solution, random)
        val grid = solution.copyOf()
        var left = holes
        for (cell in (0..80).shuffled(random)) {
            if (left == 0) break
            val value = grid[cell]
            grid[cell] = 0
            if (solutions(grid, limit = 2) == 1) left-- else grid[cell] = value
        }
        return SudokuPuzzle(grid.toList(), solution.toList())
    }

    /** Whether [digit] may stand in [cell] by the rules (row, column and box). */
    fun allowed(grid: IntArray, cell: Int, digit: Int): Boolean {
        val row = cell / 9
        val col = cell % 9
        for (i in 0..8) if (grid[row * 9 + i] == digit || grid[i * 9 + col] == digit) return false
        val r0 = row / 3 * 3
        val c0 = col / 3 * 3
        for (r in r0 until r0 + 3) for (c in c0 until c0 + 3) if (grid[r * 9 + c] == digit) return false
        return true
    }

    /** How many ways [grid] can be completed, counted up to [limit]. */
    fun solutions(grid: IntArray, limit: Int): Int {
        // The emptiest cell first (fewest candidates): the search stays small.
        var best = -1
        var bestDigits: List<Int> = emptyList()
        for (cell in 0..80) {
            if (grid[cell] != 0) continue
            val digits = (1..9).filter { allowed(grid, cell, it) }
            if (best < 0 || digits.size < bestDigits.size) {
                best = cell
                bestDigits = digits
                if (digits.size <= 1) break
            }
        }
        if (best < 0) return 1
        var found = 0
        for (d in bestDigits) {
            grid[best] = d
            found += solutions(grid, limit - found)
            grid[best] = 0
            if (found >= limit) break
        }
        return found
    }

    private fun fill(grid: IntArray, random: Random, cell: Int = 0): Boolean {
        if (cell == 81) return true
        for (d in (1..9).shuffled(random)) {
            if (!allowed(grid, cell, d)) continue
            grid[cell] = d
            if (fill(grid, random, cell + 1)) return true
            grid[cell] = 0
        }
        return false
    }
}

/**
 * Sudoku for two on one phone: the players take turns putting one digit. A right digit stays, in the player's
 * colour, and earns a point; a wrong one costs a point and the cell stays empty. The turn passes either way. The
 * board full, the higher score wins.
 */
data class SudokuDuel(
    val puzzle: SudokuPuzzle,
    /** What stands on the board now (0 = empty). */
    val board: List<Int> = puzzle.givens,
    /** Who filled each cell (null = a given or empty). */
    val owner: List<Player?> = List(81) { null },
    val turn: Player = Player.FIRST,
    val scoreFirst: Int = 0,
    val scoreSecond: Int = 0,
    /** The last move: its cell and whether it was right (the board says so). */
    val lastCell: Int? = null,
    val lastRight: Boolean = false,
) {
    val over: Boolean get() = board.none { it == 0 }

    /** Null while playing and on a tie. */
    val winner: Player? get() = if (!over || scoreFirst == scoreSecond) null else if (scoreFirst > scoreSecond) Player.FIRST else Player.SECOND

    fun score(player: Player): Int = if (player == Player.FIRST) scoreFirst else scoreSecond

    fun play(cell: Int, digit: Int): SudokuDuel {
        if (over || cell !in 0..80 || digit !in 1..9 || board[cell] != 0) return this
        val right = puzzle.solution[cell] == digit
        val gain = if (right) 1 else -1
        return copy(
            board = if (right) board.toMutableList().also { it[cell] = digit } else board,
            owner = if (right) owner.toMutableList().also { it[cell] = turn } else owner,
            scoreFirst = scoreFirst + if (turn == Player.FIRST) gain else 0,
            scoreSecond = scoreSecond + if (turn == Player.SECOND) gain else 0,
            turn = turn.other, lastCell = cell, lastRight = right,
        )
    }
}
