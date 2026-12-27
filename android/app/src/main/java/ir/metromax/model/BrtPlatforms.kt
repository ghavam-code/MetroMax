package ir.metromax.model

/**
 * Physical BRT platforms of one logical stop. Access depends on how the end was chosen, not on
 * whether the numeric id happens to equal the logical id.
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

    fun isPlatform(stationId: Int): Boolean = stationId in logicalOf

    fun platforms(stationId: Int): List<Int> {
        val logical = logical(stationId)
        return platformsOf[logical] ?: listOf(stationId)
    }

    /** Old callers that only have an id: a non-representative platform stays exact; otherwise keep previous expansion. */
    fun access(stationId: Int): List<Int> =
        access(stationId, inferredKind(stationId))

    fun access(stationId: Int, kind: PlaceKind): List<Int> = when (kind) {
        PlaceKind.LOGICAL -> platforms(stationId)
        PlaceKind.POINT -> emptyList()
        PlaceKind.PLATFORM, PlaceKind.STATION -> listOf(stationId)
    }

    fun matches(arrived: Int, destination: Int, kind: PlaceKind): Boolean = when (kind) {
        PlaceKind.LOGICAL -> logical(arrived) == logical(destination)
        else -> arrived == destination
    }

    fun matches(arrived: Int, destination: Int): Boolean =
        matches(arrived, destination, inferredKind(destination))

    /** Missing choice on an old trip: expand only when the stored id is the logical representative. */
    fun inferredKind(stationId: Int): PlaceKind =
        if (isPlatform(stationId) && stationId == logical(stationId) && platforms(stationId).size > 1) {
            PlaceKind.LOGICAL
        } else if (isPlatform(stationId)) {
            PlaceKind.PLATFORM
        } else {
            PlaceKind.STATION
        }
}
