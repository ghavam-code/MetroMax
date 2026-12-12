package ir.metromax.games

/**
 * Reversi (the classic public-domain game) on 8x8: a piece is put where it shuts a straight run of the other player's
 * pieces between itself and one of one's own; the shut pieces turn over. Whoever has no such move is passed over; when
 * neither has one, the one with more pieces wins. Cells are numbered row by row, 0..63.
 */
data class Reversi(
    val board: List<Player?> = opening(),
    val turn: Player = Player.FIRST,
    /** The player who has just been passed over for want of a move. */
    val passed: Player? = null,
    val over: Boolean = false,
    /** The last piece put. */
    val lastCell: Int? = null,
) {
    fun count(p: Player): Int = board.count { it == p }

    /** Null while playing and on a tie. */
    val winner: Player?
        get() = if (!over || count(Player.FIRST) == count(Player.SECOND)) null
        else if (count(Player.FIRST) > count(Player.SECOND)) Player.FIRST else Player.SECOND

    /** The cells [turn] may put a piece on. */
    fun moves(): Set<Int> = if (over) emptySet() else movesFor(board, turn)

    fun play(cell: Int): Reversi {
        if (over || cell !in 0 until CELLS) return this
        val turned = flips(board, cell, turn)
        if (turned.isEmpty()) return this
        val next = board.toMutableList()
        next[cell] = turn
        turned.forEach { next[it] = turn }
        val other = turn.other
        return when {
            movesFor(next, other).isNotEmpty() -> Reversi(next, other, lastCell = cell)
            movesFor(next, turn).isNotEmpty() -> Reversi(
                next,
                turn,
                passed = other,
                lastCell = cell
            )

            else -> Reversi(next, turn, over = true, lastCell = cell)
        }
    }

    companion object {
        const val SIDE = 8
        const val CELLS = SIDE * SIDE

        private fun opening(): List<Player?> = MutableList<Player?>(CELLS) { null }.also {
            it[27] = Player.SECOND
            it[36] = Player.SECOND
            it[28] = Player.FIRST
            it[35] = Player.FIRST
        }

        /** The pieces that turn over when [player] puts one on [cell] (empty = not a move). */
        fun flips(board: List<Player?>, cell: Int, player: Player): List<Int> {
            if (board[cell] != null) return emptyList()
            val out = ArrayList<Int>()
            val row = cell / SIDE
            val col = cell % SIDE
            for (dr in -1..1) for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val run = ArrayList<Int>()
                var r = row + dr
                var c = col + dc
                while (r in 0 until SIDE && c in 0 until SIDE && board[r * SIDE + c] == player.other) {
                    run += r * SIDE + c
                    r += dr
                    c += dc
                }
                if (run.isNotEmpty() && r in 0 until SIDE && c in 0 until SIDE && board[r * SIDE + c] == player) out += run
            }
            return out
        }

        private fun movesFor(board: List<Player?>, player: Player): Set<Int> =
            (0 until CELLS).filterTo(HashSet()) { flips(board, it, player).isNotEmpty() }
    }
}
