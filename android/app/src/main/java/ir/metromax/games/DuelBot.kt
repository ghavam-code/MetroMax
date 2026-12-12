package ir.metromax.games

/** Chooses one legal action for the second player using each game's existing rules. */
object DuelBot {
    fun move(game: Morris): Morris {
        if (game.winner != null || game.turn != Player.SECOND) return game
        val choices = when {
            game.removing -> game.takable()
            game.placing -> game.board.indices.filter { game.board[it] == null }
            game.selected != null -> game.movesFrom(game.selected)
            else -> game.board.indices.filter { game.movesFrom(it).isNotEmpty() }
        }
        return choices.randomOrNull()?.let(game::tap) ?: game
    }

    fun move(game: Reversi): Reversi =
        if (game.turn == Player.SECOND) game.moves().randomOrNull()?.let(game::play)
            ?: game else game

    fun move(game: DotsAndBoxes): DotsAndBoxes =
        if (!game.over && game.turn == Player.SECOND) {
            game.allLines().filterNot { it in game.lines }.randomOrNull()?.let(game::draw) ?: game
        } else game
}
