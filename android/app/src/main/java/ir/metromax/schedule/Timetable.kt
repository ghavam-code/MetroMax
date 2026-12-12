package ir.metromax.schedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Which official timetable applies. Iranian week: Saturday-Wednesday are regular days. */
enum class DayType(val key: String) {
    WEEKDAY("weekday"), THURSDAY("thursday"), FRIDAY("friday");

    companion object {
        /** Fridays and official holidays share one timetable. */
        fun of(date: LocalDate): DayType = when {
            date.dayOfWeek == DayOfWeek.FRIDAY || IranHolidays.isHoliday(date) -> FRIDAY
            date.dayOfWeek == DayOfWeek.THURSDAY -> THURSDAY
            else -> WEEKDAY
        }
    }
}

/** Tehran wall-clock helpers: the timetable is in seconds after local midnight. */
object TehranClock {
    val zone: ZoneId = ZoneId.of("Asia/Tehran")

    fun at(epochMillis: Long): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone)

    fun secondOfDay(epochMillis: Long): Int = at(epochMillis).toLocalTime().toSecondOfDay()

    fun dayType(epochMillis: Long): DayType = DayType.of(at(epochMillis).toLocalDate())

    /** "۱۴:۳۵"-style label (digits converted by the UI). */
    fun hhmm(secondOfDay: Int): String {
        val s = ((secondOfDay % 86_400) + 86_400) % 86_400
        return "%02d:%02d".format(s / 3600, s % 3600 / 60)
    }
}

data class PatternStop(val stationId: Int, val offsetS: Int)

/**
 * Scheduled trains sharing one station list and one set of travel times; only their
 * start times differ. [starts] is sorted, [tripNos] parallel to it.
 */
class SchedulePattern(
    val id: Int,
    val routeId: String,
    val lineId: String,
    /** weekday | thursday | friday | any */
    val dayType: String,
    val stops: List<PatternStop>,
    val tripNos: IntArray,
    val starts: IntArray,
    /** An express train (EXP in the timetable): it calls only at [stops] and runs through the stations between. */
    val express: Boolean = false,
) {
    private val indexOf: Map<Int, Int> = stops.withIndex().associate { (i, s) -> s.stationId to i }

    val durationS: Int get() = stops.last().offsetS

    fun serves(stationId: Int): Boolean = stationId in indexOf
    fun indexOfStation(stationId: Int): Int? = indexOf[stationId]
    fun offsetAt(stationId: Int): Int? = indexOf[stationId]?.let { stops[it].offsetS }
    fun appliesTo(day: DayType): Boolean = dayType == "any" || dayType == day.key

    /** First trip index whose time at a stop with [offset] is >= [timeS]. */
    fun firstAtOrAfter(offset: Int, timeS: Int): Int {
        var lo = 0
        var hi = starts.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] + offset < timeS) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

/** One scheduled train: a pattern and one of its departures. */
data class ScheduledTrain(val pattern: SchedulePattern, val index: Int) {
    val tripNo: Int get() = pattern.tripNos[index]
    val startS: Int get() = pattern.starts[index]
    val routeId: String get() = pattern.routeId
    val lineId: String get() = pattern.lineId

    fun timeAt(stationId: Int): Int? = pattern.offsetAt(stationId)?.let { startS + it }
}

/** A train calling at a station at [timeS] (scheduled, seconds after midnight). */
data class Departure(val train: ScheduledTrain, val timeS: Int)

/** Where a scheduled train is: between [fromStation] and [toStation], [fraction] of the way. */
data class TrainPosition(
    val train: ScheduledTrain,
    val fromStation: Int,
    val toStation: Int,
    val fraction: Double
)

/** The official timetable of the whole network, in memory (a few thousand trips). */
class Timetable(val patterns: List<SchedulePattern>) {
    val isEmpty: Boolean get() = patterns.isEmpty()

    fun patternsFor(day: DayType): List<SchedulePattern> = patterns.filter { it.appliesTo(day) }

    /**
     * Trains calling at [stationId] between [fromS] and [toS], sorted by time; optionally
     * only on [routeId] and only those that also call at [mustServe] afterwards.
     */
    fun departures(
        stationId: Int, day: DayType, fromS: Int, toS: Int = fromS + 3 * 3600,
        routeId: String? = null, mustServe: Int? = null, limit: Int = Int.MAX_VALUE,
    ): List<Departure> {
        val out = ArrayList<Departure>()
        for (p in patternsFor(day)) {
            if (routeId != null && p.routeId != routeId) continue
            val i = p.indexOfStation(stationId) ?: continue
            if (mustServe != null) {
                val j = p.indexOfStation(mustServe) ?: continue
                if (j <= i) continue
            }
            if (i == p.stops.lastIndex) continue          // terminating here, not departing
            val off = p.stops[i].offsetS
            var k = p.firstAtOrAfter(off, fromS)
            while (k < p.starts.size && p.starts[k] + off <= toS) {
                out += Departure(ScheduledTrain(p, k), p.starts[k] + off)
                k++
            }
        }
        out.sortBy { it.timeS }
        return if (out.size > limit) out.subList(0, limit) else out
    }

    /**
     * Every train on the map at [days]' moment: today's, and yesterday's still running past midnight (stored past
     * 24:00, [ServiceDays]).
     */
    fun positions(days: ServiceDays): List<TrainPosition> =
        positions(days.today, days.nowS) + positions(days.yesterday, days.nowS + ServiceDays.DAY_S)

    /** Where every scheduled train of [day] is at [nowS], each standing [TrainMovement.DWELL_S] s at its stops. */
    fun positions(day: DayType, nowS: Int): List<TrainPosition> {
        val out = ArrayList<TrainPosition>()
        for (p in patternsFor(day)) {
            val dur = TrainMovement.visibleFor(p.stops)
            // trips on the map now: started in [now - visible time, now]
            var k = p.firstAtOrAfter(0, nowS - dur)
            while (k < p.starts.size && p.starts[k] <= nowS) {
                positionOf(ScheduledTrain(p, k), nowS)?.let(out::add)
                k++
            }
        }
        return out
    }

    /** Where [train] is at [timeS] on the map (null before its start or once it has left its last stop). */
    fun positionOf(train: ScheduledTrain, timeS: Int): TrainPosition? {
        val stops = train.pattern.stops
        val at = TrainMovement.locate(stops, timeS - train.startS) ?: return null
        return TrainPosition(
            train,
            stops[at.segment].stationId,
            stops[at.segment + 1].stationId,
            at.fraction
        )
    }

    /** Scheduled time from [a] to the next stop [b] on [routeId] (dwell at [a] included). */
    fun runTimeS(routeId: String, a: Int, b: Int): Int? = patterns.asSequence()
        .filter { it.routeId == routeId }
        .mapNotNull { p ->
            val i = p.indexOfStation(a) ?: return@mapNotNull null
            val j = p.indexOfStation(b) ?: return@mapNotNull null
            if (j > i) p.stops[j].offsetS - p.stops[i].offsetS else null
        }
        .firstOrNull()

    companion object {
        val Empty = Timetable(emptyList())
    }
}
