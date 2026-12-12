package ir.metromax.games

/** The two players of a game on one phone. */
enum class Player {
    FIRST, SECOND;

    val other: Player get() = if (this == FIRST) SECOND else FIRST
}

/** Dooz on 3x3 (cross and circle): the first with three in a row wins the round; rounds are counted. */
data class TicTacToe(
    val board: List<Player?> = List(9) { null },
    /** Who opened this round; the next round the other one opens. */
    val starter: Player = Player.FIRST,
    val turn: Player = starter,
    val winsFirst: Int = 0,
    val winsSecond: Int = 0,
    val draws: Int = 0,
) {
    /** The three cells that won, or null. */
    val line: List<Int>? get() = LINES.firstOrNull { (a, b, c) -> board[a] != null && board[a] == board[b] && board[b] == board[c] }
    val winner: Player? get() = line?.let { board[it[0]] }
    val over: Boolean get() = winner != null || board.none { it == null }

    fun play(cell: Int): TicTacToe {
        if (over || cell !in 0..8 || board[cell] != null) return this
        val next = copy(board = board.toMutableList().also { it[cell] = turn }, turn = turn.other)
        if (!next.over) return next
        return when (next.winner) {
            Player.FIRST -> next.copy(winsFirst = winsFirst + 1)
            Player.SECOND -> next.copy(winsSecond = winsSecond + 1)
            null -> next.copy(draws = draws + 1)
        }
    }

    fun nextRound(): TicTacToe = TicTacToe(
        starter = starter.other,
        winsFirst = winsFirst,
        winsSecond = winsSecond,
        draws = draws
    )

    private companion object {
        val LINES = listOf(
            listOf(0, 1, 2),
            listOf(3, 4, 5),
            listOf(6, 7, 8),
            listOf(0, 3, 6),
            listOf(1, 4, 7),
            listOf(2, 5, 8),
            listOf(0, 4, 8),
            listOf(2, 4, 6),
        )
    }
}
