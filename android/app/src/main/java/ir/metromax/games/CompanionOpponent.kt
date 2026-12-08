package ir.metromax.games

/** Selects a legal dooz move, taking a win or blocking the passenger before choosing a free square. */
object CompanionOpponent {
    private val preferred = listOf(4, 0, 2, 6, 8, 1, 3, 5, 7)

    fun move(game: TicTacToe): TicTacToe {
        if (game.over || game.turn != Player.SECOND) return game
        val open = preferred.filter { game.board[it] == null }
        val threat = game.copy(turn = Player.FIRST)
        val cell = open.firstOrNull { game.play(it).winner == Player.SECOND }
            ?: open.firstOrNull { threat.play(it).winner == Player.FIRST } ?: open.first()
        return game.play(cell)
    }
}
