package ir.metromax.model

/**
 * Physical BRT platforms of one logical stop. A logical destination may be left at any of its
 * platforms; an explicit platform choice stays that platform. No walk between street sides is added.
 */
object BrtPlatforms {
    @Volatile
    private var logicalOf: Map<Int, Int> = emptyMap()

    @Volatile
    private var platformsOf: Map<Int, List<Int>> = emptyMap()

    fun install(pairs: Map<Int, Int>) {
        logicalOf = pairs
        platformsOf = pairs.entries.groupBy({ it.value }, { it.key }).mapValues { (_, ids) -> ids.sorted() }
    }

    fun logical(stationId: Int): Int = logicalOf[stationId] ?: stationId

    fun platforms(stationId: Int): List<Int> {
        val logical = logical(stationId)
        return platformsOf[logical] ?: listOf(stationId)
    }

    /** Exit or arrival ids for a chosen destination. */
    fun access(stationId: Int): List<Int> =
        if (stationId == logical(stationId)) platforms(stationId) else listOf(stationId)

    fun matches(arrived: Int, destination: Int): Boolean =
        arrived == destination || (destination == logical(destination) && logical(arrived) == destination)
}
