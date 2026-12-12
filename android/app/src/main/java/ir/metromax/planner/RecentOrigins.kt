package ir.metromax.planner

/** Keeps the latest two distinct manually selected stations in each city. */
object RecentOrigins {
    private const val LIMIT = 2

    fun record(
        history: Map<String, List<Int>>,
        city: String,
        station: Int
    ): Map<String, List<Int>> =
        history + (city to (listOf(station) + history[city].orEmpty()).distinct().take(LIMIT))

    fun encode(history: Map<String, List<Int>>): String =
        history.entries.joinToString(";") { (city, ids) -> "$city:${ids.joinToString(",")}" }

    fun decode(value: String): Map<String, List<Int>> = value.split(';').mapNotNull { entry ->
        val parts = entry.split(':', limit = 2)
        if (parts.size != 2 || parts[0].isBlank()) null
        else parts[0] to parts[1].split(',')
            .mapNotNull { it.toIntOrNull()?.takeIf { id -> id > 0 } }.distinct().take(LIMIT)
    }.toMap()
}
