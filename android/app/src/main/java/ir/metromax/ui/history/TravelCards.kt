package ir.metromax.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.history.Period
import ir.metromax.history.PeriodView
import ir.metromax.history.Ride
import ir.metromax.history.TravelAnalytics
import ir.metromax.history.TravelStats
import ir.metromax.history.TrendPoint
import ir.metromax.model.Line
import ir.metromax.data.settings.AppLocale
import ir.metromax.data.settings.uiLabel
import ir.metromax.model.AppLanguage
import ir.metromax.schedule.DateDisplay
import ir.metromax.schedule.JalaliDate
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.theme.lineColor
import ir.metromax.util.format.persianDigits
import kotlin.math.roundToInt
import ir.metromax.data.settings.shown

/** The period's headline: how many trips, against the period before, and the main numbers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeroCard(view: PeriodView, period: Period) {
    val s = view.stats
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(BoardBg)
            .padding(18.dp)
    ) {
        Text(
            persianDigits(s.trips),
            style = MaterialTheme.typography.displayMedium,
            color = MetroYellow
        )
        Text(
            stringResource(R.string.travel_trips),
            style = MaterialTheme.typography.titleMedium,
            color = OnBoard
        )
        view.previousTrips?.let { before ->
            val label =
                if (period == Period.MONTH) R.plurals.travel_last_month else R.plurals.travel_last_year
            Text(
                pluralStringResource(label, before, persianDigits(before)),
                style = MaterialTheme.typography.bodySmall,
                color = OnBoardMuted
            )
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = OnBoardMuted.copy(alpha = 0.3f))
        Spacer(Modifier.height(10.dp))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Figure(durationText(s.minutes), stringResource(R.string.travel_time))
            Figure(distanceText(s.distanceKm), stringResource(R.string.travel_distance))
            Figure(persianDigits(s.stationVisits), stringResource(R.string.travel_stations))
            Figure(persianDigits(s.distinctStations), stringResource(R.string.travel_distinct))
            Figure(
                durationText(s.averageMinutes.toLong()),
                stringResource(R.string.travel_average_time)
            )
            Figure(
                persianDigits(s.averageStations),
                stringResource(R.string.travel_average_stations)
            )
        }
    }
}

@Composable
private fun Figure(value: String, label: String) {
    Column(Modifier.widthIn(min = 120.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = OnBoard)
        Text(label, style = MaterialTheme.typography.labelSmall, color = OnBoardMuted)
    }
}

/** Trips over the days of the month or the months of the year. */
@Composable
internal fun TrendCard(trend: List<TrendPoint>) {
    SectionCard(stringResource(R.string.travel_trend)) {
        // A month's days are named by their number (the month is known) and only days with a trip are counted aloud.
        val days = trend.firstOrNull()?.day != null
        ColumnChart(trend.map { p ->
            val language = AppLocale.current
            if (p.day != null) {
                val jalali = JalaliDate(p.year, p.month, p.day)
                if (language == AppLanguage.ENGLISH) {
                    val gregorian = jalali.toGregorian()
                    ChartColumn(p.trips, gregorian.dayOfMonth.toString(), DateDisplay.date(gregorian, language))
                } else {
                    ChartColumn(p.trips, persianDigits(p.day), persianDigits(p.day) + " " + JalaliDate.MONTHS[p.month - 1])
                }
            } else ChartColumn(
                p.trips,
                DateDisplay.jalaliMonthChart(p.year, p.month, language),
                DateDisplay.jalaliMonthName(p.year, p.month, language)
            )
        }, showZeros = !days)
    }
}

/** When the person rides: by weekday and by part of the day. */
@Composable
internal fun HabitCards(s: TravelStats) {
    HabitCard(
        R.string.travel_weekdays,
        stringArrayResource(R.array.travel_weekday_names).toList(),
        s.byWeekday
    )
    HabitCard(
        R.string.travel_day_parts,
        stringArrayResource(R.array.travel_day_part_names).toList(),
        s.byDayPart
    )
}

@Composable
private fun HabitCard(title: Int, names: List<String>, values: List<Int>) {
    SectionCard(stringResource(title)) {
        ColumnChart(names.zip(values) { n, v ->
            ChartColumn(
                v,
                shortChartLabel(n),
                n,
            )
        })
    }
}

/** The share of each line in the stations reached, in the line's own colour and under its name. */
@Composable
internal fun LinesCard(s: TravelStats, line: (String) -> Line?) {
    val rows = s.lines.mapNotNull { c -> line(c.lineId)?.let { it to c.count } }
    if (rows.isEmpty()) return
    val total = rows.sumOf { it.second }
    val most = rows.maxOf { it.second }
    SectionCard(stringResource(R.string.travel_lines)) {
        rows.forEach { (l, count) ->
            val share = (count * 100f / total).roundToInt()
            BarRow(
                l.shown(),
                pluralStringResource(R.plurals.travel_share, count, persianDigits(count), persianDigits(share)),
                count.toFloat() / most,
                lineColor(l.color)
            )
        }
    }
}

@Composable
internal fun FavouritePlacesCards(s: TravelStats, name: (Int) -> String?) {
    val stations = s.topStations.mapNotNull { c -> name(c.stationId)?.let { it to c.count } }
    if (stations.isNotEmpty()) {
        SectionCard(stringResource(R.string.travel_top_stations)) {
            val most = stations.first().second
            stations.forEachIndexed { i, (n, count) ->
                BarRow(
                    persianDigits(i + 1) + ". " + n,
                    persianDigits(count),
                    count.toFloat() / most
                )
            }
        }
    }
    val ways = s.topWays.mapNotNull { w ->
        val from = name(w.fromId) ?: return@mapNotNull null
        val to = name(w.toId) ?: return@mapNotNull null
        stringResource(R.string.travel_way, from, to) to w.count
    }
    if (ways.isNotEmpty()) {
        SectionCard(stringResource(R.string.travel_top_ways)) {
            val most = ways.first().second
            ways.forEach { (way, count) ->
                BarRow(
                    way,
                    persianDigits(count),
                    count.toFloat() / most
                )
            }
        }
    }
}

@Composable
internal fun RecordsCard(s: TravelStats) {
    SectionCard(stringResource(R.string.travel_records)) {
        Record(R.string.travel_longest, persianDigits(s.longestRideStations))
        Record(R.string.travel_longest_time, durationText(s.longestRideMinutes.toLong()))
        Record(R.string.travel_active_days, persianDigits(s.activeDays))
        Record(R.string.travel_streak, persianDigits(s.longestStreakDays))
    }
}

/** A name and its value, side by side, or the value under the name when they do not fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Record(label: Int, value: String) {
    FlowRow(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun RecentCard(rides: List<Ride>, name: (Int) -> String?) {
    if (rides.isEmpty()) return
    SectionCard(stringResource(R.string.travel_recent)) {
        rides.forEachIndexed { i, ride ->
            val from = ride.fromId?.let(name).orEmpty()
            val to = ride.toId?.let(name).orEmpty()
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)) {
                Text(
                    stringResource(R.string.travel_way, from, to),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    pluralStringResource(
                        R.plurals.travel_recent_detail,
                        ride.visits.size,
                        persianDigits(TravelAnalytics.dateOf(ride.startedAt).uiLabel()),
                        persianDigits(ride.visits.size),
                        durationText(ride.durationMs / 60_000)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "۳ ساعت و ۱۲ دقیقه" */
@Composable
internal fun durationText(minutes: Long): String =
    if (minutes < 60) pluralStringResource(
        R.plurals.travel_minutes,
        minutes.toInt(),
        persianDigits(minutes.toInt()),
    )
    else stringResource(
        R.string.travel_hours,
        persianDigits((minutes / 60).toInt()),
        persianDigits((minutes % 60).toInt())
    )

@Composable
private fun distanceText(km: Double): String =
    stringResource(R.string.travel_km, persianDigits(km.roundToInt()))

/** Chart ticks stay short so a large font does not clip Wednesday; the full name stays in the spoken column. */
internal fun shortChartLabel(name: String): String = when (name) {
    "Saturday" -> "Sat"
    "Sunday" -> "Sun"
    "Monday" -> "Mon"
    "Tuesday" -> "Tue"
    "Wednesday" -> "Wed"
    "Thursday" -> "Thu"
    "Friday" -> "Fri"
    "Morning" -> "Morn"
    "Noon and afternoon" -> "Noon"
    "Evening and night" -> "Eve"
    else -> name
}
