package ir.metromax.games

/**
 * The traditional nine-piece dooz on three squares one inside the other. Each player puts nine pieces on the 24
 * points, then moves them along the lines; three in a line takes one piece of the other (one outside a line of three,
 * if there is any). With three pieces left a player may jump to any free point. Whoever is down to two pieces, or
 * cannot move, loses.
 *
 * Points: 0..7 the outer square clockwise from its top-left corner, 8..15 the middle one, 16..23 the inner one.
 */
data class Morris(
    val board: List<Player?> = List(POINTS) { null },
    val turn: Player = Player.FIRST,
    val toPlaceFirst: Int = PIECES,
    val toPlaceSecond: Int = PIECES,
    /** The piece chosen to move. */
    val selected: Int? = null,
    /** [turn] has just made three in a line and takes a piece of the other. */
    val removing: Boolean = false,
    val winner: Player? = null,
) {
    fun toPlace(p: Player): Int = if (p == Player.FIRST) toPlaceFirst else toPlaceSecond
    fun onBoard(p: Player): Int = board.count { it == p }
    val placing: Boolean get() = toPlace(turn) > 0
    fun flies(p: Player): Boolean = toPlace(p) == 0 && onBoard(p) == 3

    /** Where the piece at [from] may go. */
    fun movesFrom(from: Int): List<Int> =
        if (board[from] != turn || placing) emptyList()
        else (if (flies(turn)) (0 until POINTS).toList() else neighbours(from)).filter { board[it] == null }

    /** The pieces of the other player that may be taken now. */
    fun takable(): List<Int> {
        if (!removing) return emptyList()
        val theirs = (0 until POINTS).filter { board[it] == turn.other }
        return theirs.filterNot { inLine(board, it) }.ifEmpty { theirs }
    }

    /** A tap on [point]: put, choose, move or take, whichever the moment asks for. */
    fun tap(point: Int): Morris {
        if (winner != null || point !in 0 until POINTS) return this
        if (removing) {
            if (point !in takable()) return this
            return endTurn(board.toMutableList().also { it[point] = null }, this)
        }
        if (placing) {
            if (board[point] != null) return this
            val next = copy(
                toPlaceFirst = toPlaceFirst - if (turn == Player.FIRST) 1 else 0,
                toPlaceSecond = toPlaceSecond - if (turn == Player.SECOND) 1 else 0,
            )
            return next.after(board.toMutableList().also { it[point] = turn }, point)
        }
        if (board[point] == turn) return copy(selected = if (selected == point) null else point)
        val from = selected ?: return this
        if (point !in movesFrom(from)) return this
        return after(board.toMutableList().also { it[from] = null; it[point] = turn }, point)
    }

    /** After a piece landed on [point]: a line of three asks for a capture, else the turn passes. */
    private fun after(newBoard: List<Player?>, point: Int): Morris =
        if (inLine(newBoard, point) && newBoard.any { it == turn.other }) copy(
            board = newBoard,
            selected = null,
            removing = true
        )
        else endTurn(newBoard, this)

    private fun endTurn(newBoard: List<Player?>, from: Morris): Morris {
        val next =
            from.copy(board = newBoard, turn = from.turn.other, selected = null, removing = false)
        return if (next.lost(next.turn)) next.copy(winner = from.turn) else next
    }

    /** Fewer than three pieces once all are placed, or no move at all. */
    private fun lost(p: Player): Boolean {
        if (toPlace(p) > 0) return false
        if (onBoard(p) < 3) return true
        if (flies(p)) return false
        return (0 until POINTS).none { from -> board[from] == p && neighbours(from).any { board[it] == null } }
    }

    companion object {
        const val POINTS = 24
        const val PIECES = 9

        /** Where each point lies on a 7x7 grid (column, row), for drawing and tapping. */
        val PLACES: List<Pair<Int, Int>> = (0..2).flatMap { ring ->
            val lo = ring
            val hi = 6 - ring
            listOf(lo to lo, 3 to lo, hi to lo, hi to 3, hi to hi, 3 to hi, lo to hi, lo to 3)
        }

        /** The sixteen lines of three: the sides of the three squares and the four lines crossing them. */
        val LINES: List<List<Int>> = (0..2).flatMap { ring ->
            val base = ring * 8
            listOf(
                listOf(0, 1, 2),
                listOf(2, 3, 4),
                listOf(4, 5, 6),
                listOf(6, 7, 0)
            ).map { side -> side.map { base + it } }
        } + listOf(1, 3, 5, 7).map { listOf(it, it + 8, it + 16) }

        fun neighbours(point: Int): List<Int> = LINES.flatMap { line ->
            val i = line.indexOf(point)
            if (i < 0) emptyList() else listOfNotNull(line.getOrNull(i - 1), line.getOrNull(i + 1))
        }.distinct()

        fun inLine(board: List<Player?>, point: Int): Boolean {
            val p = board[point] ?: return false
            return LINES.any { line -> point in line && line.all { board[it] == p } }
        }
    }
}
