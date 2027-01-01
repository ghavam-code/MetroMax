package ir.metromax.chat.bots

/** One local script per room visit. Stable topic and speaker keys survive translations. */
internal object RoomScript {
    val speakers = listOf("arman", "amirali", "parsa", "nazanin", "sara")
    val topics = listOf(
        "route", "walk", "alarm", "guide", "offline",
        "search", "bus", "colors", "switch", "pins",
        "story", "title", "museum", "park", "quiet",
        "crowd", "rain", "book", "photo", "sign",
        "duel", "science", "timer", "clue", "guess",
        "mistake", "score", "loser", "champion", "rematch",
        "math", "planet", "sound", "mapquiz", "direction",
        "history", "bridge", "language", "word", "wrong",
        "zoom", "gps", "brt", "change", "night",
        "plan", "window", "team", "pause", "end"
    )
    private const val FIRST_MS = 1_500L
    private const val READ_MS = 85L
    private const val TOPIC_MS = 45_000L
    private const val QUIET_MS = 120_000L
    private const val MAX_VISIBLE = 10

    data class Turn(val id: String, val speaker: Int, val text: String, val delayMs: Long)

    /** Speaker controls change the visible cast without renumbering message IDs. */
    fun turns(lines: List<String>, cast: List<String>, disabled: Set<String> = emptySet()): List<Turn> {
        if (cast.isEmpty() || disabled.containsAll(cast)) return emptyList()
        return lines.mapIndexed { i, text ->
            val actor = i % cast.size
            val scene = i / cast.size
            val topic = if (cast == speakers) topics[scene] else "legacy-$scene"
            val pause = if (i > 0 && actor == 0) TOPIC_MS else FIRST_MS
            Turn("$topic/${cast[actor]}", actor, text, pause + lines.getOrNull(i - 1).orEmpty().length * READ_MS)
        }.filter { cast[it.speaker] !in disabled }
    }

    /** Walk all 50 topics before repeating. The stride and deck size are relatively prime. */
    fun next(position: Int): Int {
        val size = speakers.size
        return if ((position + 1) % size != 0) position + 1
        else ((position / size + TOPIC_STRIDE) % topics.size) * size
    }

    /** Keep each dialogue in order, varying the opening voice and group size between scenes. */
    fun actor(position: Int): Int {
        val scene = position / speakers.size
        val voices = when (scene / speakers.size % 4) {
            1 -> 2
            2 -> 3
            else -> speakers.size
        }
        return (scene % speakers.size + (position % speakers.size) % voices) % speakers.size
    }

    private const val TOPIC_STRIDE = 17

    /** A real passenger restarts the quiet period without a polling timer. */
    fun quietDelay(last: Long?, now: Long) = if (last == null) 0L else
        (QUIET_MS - (now - last)).coerceIn(0L, QUIET_MS)

    fun visibleCount(total: Int) = total.coerceAtMost(MAX_VISIBLE)
}
