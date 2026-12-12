package ir.metromax.profile

import ir.metromax.history.RideRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The rides' points exactly as the server counts them (function award_ride, tools/publish/schema_v2.sql), so the
 * phone's number is the one the server will confirm: per ride, oldest first, every station reached [Points.STATION], a
 * station reached for the first time ever [Points.NEW_STATION] more, a ride of two or more stations [Points.TRIP]; all of
 * a Tehran day together never more than the day's cap (base_setting daily_trip_points_max). A station reached on a day
 * already at the cap still counts as reached. Medals of whole lines are apart ([Points.LINE]).
 */
object RidePoints {
    const val DAILY_CAP = 1500
    private val TEHRAN: ZoneId = ZoneId.of("Asia/Tehran")

    fun of(rides: List<RideRecord>, cap: Int = DAILY_CAP): Int {
        val perDay = HashMap<LocalDate, Int>()
        val seen = HashSet<Int>()
        var total = 0
        for (ride in rides.sortedBy { it.startedAt }) {
            val day = Instant.ofEpochMilli(ride.startedAt).atZone(TEHRAN).toLocalDate()
            var today = perDay[day] ?: 0
            val start = today
            for (v in ride.visits) {
                if (today >= cap) {
                    seen += v.stationId; continue
                }
                today += minOf(Points.STATION, cap - today)
                if (seen.add(v.stationId) && today < cap) today += minOf(
                    Points.NEW_STATION,
                    cap - today
                )
            }
            if (today < cap && ride.visits.map { it.stationId }
                    .distinct().size >= 2) today += minOf(Points.TRIP, cap - today)
            perDay[day] = today
            total += today - start
        }
        return total
    }
}
