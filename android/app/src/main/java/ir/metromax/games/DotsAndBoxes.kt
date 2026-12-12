package ir.metromax.games

/** A line between two neighbouring dots: [across] lines run from dot ([row], [col]) to the right, the others down. */
data class DotLine(val across: Boolean, val row: Int, val col: Int)

/**
 * Dots and boxes on [size] x [size] boxes: the players draw one line each in turn; whoever draws the fourth side of a
 * box owns it and draws again. All lines drawn, the one with more boxes wins.
 */
data class DotsAndBoxes(
    val size: Int = 4,
    /** The lines drawn, with who drew each. */
    val lines: Map<DotLine, Player> = emptyMap(),
    /** The owner of each box, row by row (null = open). */
    val boxes: List<Player?> = List(size * size) { null },
    val turn: Player = Player.FIRST,
) {
    val over: Boolean get() = boxes.none { it == null }
    fun count(p: Player): Int = boxes.count { it == p }

    /** Null while playing and on a tie. */
    val winner: Player?
        get() = if (!over || count(Player.FIRST) == count(Player.SECOND)) null
        else if (count(Player.FIRST) > count(Player.SECOND)) Player.FIRST else Player.SECOND

    fun allLines(): List<DotLine> {
        // Not inside a list builder: there "size" would be the list's own.
        val across = (0..size).flatMap { r -> (0 until size).map { c -> DotLine(true, r, c) } }
        return across + (0 until size).flatMap { r -> (0..size).map { c -> DotLine(false, r, c) } }
    }

    fun draw(line: DotLine): DotsAndBoxes {
        val onBoard =
            if (line.across) line.row in 0..size && line.col in 0 until size else line.row in 0 until size && line.col in 0..size
        if (over || !onBoard || line in lines) return this
        val drawn = lines + (line to turn)
        val owned = boxes.toMutableList()
        var closed = false
        for (i in owned.indices) {
            if (owned[i] != null) continue
            val r = i / size
            val c = i % size
            val sides = listOf(
                DotLine(true, r, c),
                DotLine(true, r + 1, c),
                DotLine(false, r, c),
                DotLine(false, r, c + 1)
            )
            if (sides.all { it in drawn }) {
                owned[i] = turn
                closed = true
            }
        }
        return copy(lines = drawn, boxes = owned, turn = if (closed) turn else turn.other)
    }
}
