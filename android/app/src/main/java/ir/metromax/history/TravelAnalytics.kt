package ir.metromax.history

import ir.metromax.schedule.JalaliDate
import ir.metromax.schedule.TehranClock
import java.time.DayOfWeek
import java.time.LocalDate

/** The span the analysis looks at, in the Iranian calendar. */
enum class Period { MONTH, YEAR, ALL }

/** A part of the day a ride started in, by its first hour. */
enum class DayPart(val fromHour: Int) {
    MORNING(4), NOON(11), EVENING(16), NIGHT(21);

    companion object {
        fun of(hour: Int): DayPart = entries.lastOrNull { hour >= it.fromHour } ?: NIGHT
    }
}

/** A station and how often it was reached. */
data class StationCount(val stationId: Int, val count: Int)

/** A way ridden from one station to another and how often. */
data class WayCount(val fromId: Int, val toId: Int, val count: Int)

/** Stations reached on one line. */
data class LineCount(val lineId: String, val count: Int)

/** One column of the trend: a day of the month or a month of the year, 1-based. */
data class TrendPoint(val year: Int, val month: Int, val day: Int?, val trips: Int)

data class TravelStats(
    val trips: Int = 0,
    val stationVisits: Int = 0,
    val distinctStations: Int = 0,
    /** Time between the first and the last station of every ride, added up. */
    val minutes: Long = 0,
    /** Straight distance between neighbouring stations ridden through, added up: a lower estimate of the way. */
    val distanceKm: Double = 0.0,
    val averageMinutes: Int = 0,
    val averageStations: Int = 0,
    /** Days with at least one trip, and the longest run of such days one after another. */
    val activeDays: Int = 0,
    val longestStreakDays: Int = 0,
    val topStations: List<StationCount> = emptyList(),
    val topWays: List<WayCount> = emptyList(),
    val lines: List<LineCount> = emptyList(),
    /** Trips by weekday, Saturday first (7 values). */
    val byWeekday: List<Int> = List(7) { 0 },
    /** Trips by [DayPart], in its order. */
    val byDayPart: List<Int> = List(DayPart.entries.size) { 0 },
    /** The most stations reached on one ride, and the longest time of one. */
    val longestRideStations: Int = 0,
    val longestRideMinutes: Int = 0,
    /** The latest trips, newest first. */
    val recent: List<Ride> = emptyList(),
) {
    val isEmpty: Boolean get() = stationVisits == 0
}

/** One period as the page shows it. [previousTrips]: the trips of the period before (null for "all"). */
data class PeriodView(
    val stats: TravelStats = TravelStats(),
    val trend: List<TrendPoint> = emptyList(),
    val previousTrips: Int? = null
)

/** Everything "my trips" shows, worked out once. */
data class TravelPage(val hasRides: Boolean, val year: Int, val periods: Map<Period, PeriodView>) {
    fun of(period: Period): PeriodView = periods[period] ?: PeriodView()

    companion object {
        /** [hopMeters]: the distance between two stations when they are neighbours, else null. */
        fun of(
            rides: List<Ride>,
            now: Long,
            hopMeters: (Int, Int) -> Double? = { _, _ -> null }
        ): TravelPage {
            val periods = Period.entries.associateWith { period ->
                PeriodView(
                    TravelAnalytics.of(TravelAnalytics.within(rides, period, now), hopMeters),
                    TravelAnalytics.trend(rides, period, now),
                    TravelAnalytics.previous(rides, period, now)?.count { it.isTrip },
                )
            }
            return TravelPage(rides.isNotEmpty(), TravelAnalytics.dateOf(now).year, periods)
        }
    }
}

/** The numbers of a person's rides. Pure: the same rides give the same answer on any machine. */
object TravelAnalytics {
    private const val TOP = 5
    private const val RECENT = 5
    private const val MONTHS = 12

    fun dateOf(t: Long): JalaliDate = JalaliDate.of(TehranClock.at(t).toLocalDate())

    private fun dayOf(ride: Ride): LocalDate = TehranClock.at(ride.startedAt).toLocalDate()

    fun within(rides: List<Ride>, period: Period, now: Long): List<Ride> {
        if (period == Period.ALL) return rides
        val today = dateOf(now)
        return rides.filter { ride ->
            val d = dateOf(ride.startedAt)
            d.year == today.year && (period == Period.YEAR || d.month == today.month)
        }
    }

    /** The rides of the month or year before this one; null for "all", which has nothing before it. */
    fun previous(rides: List<Ride>, period: Period, now: Long): List<Ride>? {
        if (period == Period.ALL) return null
        val today = dateOf(now)
        val (year, month) = if (period == Period.YEAR) today.year - 1 to null else monthsBefore(
            today,
            1
        )
        return rides.filter { dateOf(it.startedAt).let { d -> d.year == year && (month == null || d.month == month) } }
    }

    /** Month: a column a day, up to today. Year: its months so far. All: the last twelve months. */
    fun trend(rides: List<Ride>, period: Period, now: Long): List<TrendPoint> {
        val today = dateOf(now)
        val dates = rides.filter { it.isTrip }.map { dateOf(it.startedAt) }
        if (period == Period.MONTH) {
            return (1..today.day).map { day ->
                TrendPoint(
                    today.year,
                    today.month,
                    day,
                    dates.count { it.year == today.year && it.month == today.month && it.day == day })
            }
        }
        val months = if (period == Period.YEAR) (1..today.month).map { today.year to it }
        else (MONTHS - 1 downTo 0).map { monthsBefore(today, it) }
        return months.map { (year, month) ->
            TrendPoint(
                year,
                month,
                null,
                dates.count { it.year == year && it.month == month })
        }
    }

    private fun monthsBefore(date: JalaliDate, back: Int): Pair<Int, Int> {
        val index = date.year * MONTHS + (date.month - 1) - back
        return index / MONTHS to index % MONTHS + 1
    }

    fun of(rides: List<Ride>, hopMeters: (Int, Int) -> Double? = { _, _ -> null }): TravelStats {
        val trips = rides.filter { it.isTrip }
        val visits = rides.flatMap { it.visits }
        val weekday = IntArray(7)
        val part = IntArray(DayPart.entries.size)
        for (ride in trips) {
            val at = TehranClock.at(ride.startedAt)
            weekday[saturdayFirst(at.dayOfWeek)]++
            part[DayPart.of(at.hour).ordinal]++
        }
        val days = trips.mapTo(sortedSetOf()) { dayOf(it).toEpochDay() }
        val meters = rides.sumOf { ride ->
            ride.visits.zipWithNext { a, b ->
                hopMeters(
                    a.stationId,
                    b.stationId
                ) ?: 0.0
            }.sum()
        }
        return TravelStats(
            trips = trips.size,
            stationVisits = visits.size,
            distinctStations = visits.mapTo(HashSet()) { it.stationId }.size,
            minutes = rides.sumOf { it.durationMs } / 60_000,
            distanceKm = meters / 1000,
            averageMinutes = if (trips.isEmpty()) 0 else (trips.sumOf { it.durationMs } / trips.size / 60_000).toInt(),
            averageStations = if (trips.isEmpty()) 0 else (trips.sumOf { it.visits.size } + trips.size / 2) / trips.size,
            activeDays = days.size,
            longestStreakDays = longestRun(days.toList()),
            topStations = visits.groupingBy { it.stationId }.eachCount()
                .map { StationCount(it.key, it.value) }
                .sortedWith(compareByDescending<StationCount> { it.count }.thenBy { it.stationId })
                .take(TOP),
            topWays = trips.mapNotNull { r ->
                r.fromId?.let { from ->
                    r.toId?.takeIf { it != from }?.let { from to it }
                }
            }
                .groupingBy { it }.eachCount()
                .map { WayCount(it.key.first, it.key.second, it.value) }
                .sortedWith(compareByDescending<WayCount> { it.count }.thenBy { it.fromId }
                    .thenBy { it.toId })
                .take(TOP),
            lines = visits.mapNotNull { it.lineId }.groupingBy { it }.eachCount()
                .map { LineCount(it.key, it.value) }
                .sortedWith(compareByDescending<LineCount> { it.count }.thenBy { it.lineId }),
            byWeekday = weekday.toList(),
            byDayPart = part.toList(),
            longestRideStations = rides.maxOfOrNull { r -> r.visits.mapTo(HashSet()) { it.stationId }.size }
                ?: 0,
            longestRideMinutes = ((rides.maxOfOrNull { it.durationMs } ?: 0L) / 60_000).toInt(),
            recent = trips.sortedByDescending { it.startedAt }.take(RECENT),
        )
    }

    /** The longest run of consecutive numbers in the sorted [days]. */
    private fun longestRun(days: List<Long>): Int {
        var best = 0
        var run = 0
        var last: Long? = null
        for (day in days) {
            run = if (last != null && day == last + 1) run + 1 else 1
            best = maxOf(best, run)
            last = day
        }
        return best
    }

    private fun saturdayFirst(day: DayOfWeek): Int = (day.value + 1) % 7
}
