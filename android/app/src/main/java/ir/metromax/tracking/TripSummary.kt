package ir.metromax.tracking

internal enum class TripOutcome { ARRIVED_DESTINATION, GOT_OFF_EARLY, UNFINISHED }

internal data class TripArrival(val stationId: Int, val timestamp: Long)

internal fun tripSummaryJson(
    origin: Int?, arrivals: List<TripArrival>, outcome: TripOutcome, distinctCells: Int = 0,
): String {
    val reached =
        arrivals.joinToString(",") { "{\"stationId\":${it.stationId},\"timestamp\":${it.timestamp}}" }
    return "{\"originStationId\":$origin,\"arrivals\":[$reached]," +
            "\"lastStationId\":${arrivals.lastOrNull()?.stationId ?: origin}," +
            "\"outcome\":\"${outcome.name}\",\"distinctCells\":$distinctCells}"
}
