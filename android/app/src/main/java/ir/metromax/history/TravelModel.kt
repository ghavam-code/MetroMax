package ir.metromax.history

/** A station reached on a ride, as it was announced. */
data class Visit(val stationId: Int, val t: Long, val lineId: String? = null)

/** A ride with its id and plan, as it is sent to the server. */
data class RideRecord(
    val id: String,
    val startedAt: Long,
    val originId: Int?,
    val destinationId: Int?,
    val reached: Boolean,
    val byBus: Boolean,
    val visits: List<Visit>,
)

/** One ride kept on this phone. */
data class Ride(
    val visits: List<Visit>,
    /** Where the planned trip started; null without a plan. */
    val originId: Int? = null,
    val destinationId: Int? = null,
    /** The planned destination was reached. */
    val reached: Boolean = false,
    val byBus: Boolean = false,
) {
    val startedAt: Long get() = visits.firstOrNull()?.t ?: 0L

    /** From the first station reached to the last. */
    val durationMs: Long get() = if (visits.size < 2) 0L else visits.last().t - visits.first().t

    /** A ride from somewhere to somewhere else (one station alone is not). */
    val isTrip: Boolean get() = visits.any { it.stationId != visits.first().stationId }

    val fromId: Int? get() = originId ?: visits.firstOrNull()?.stationId
    val toId: Int? get() = visits.lastOrNull()?.stationId
}
