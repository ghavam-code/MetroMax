package ir.metromax.schedule

/**
 * The timetable days around a moment: a day's trains are stored in seconds after that day's midnight, and a late one
 * runs past 24:00 (a 00:30 train is 88 200 s of the day before; the owner expects service to reach 04:00 some day).
 * So "now" is looked up in [today] at [nowS] and in [yesterday] at [nowS] + [DAY_S]; [tomorrow] gives the first train
 * of the next morning. All times handed out are seconds after today's midnight (yesterday's late trains below zero
 * are never handed out; tomorrow's are above [DAY_S]).
 */
data class ServiceDays(
    val yesterday: DayType,
    val today: DayType,
    val tomorrow: DayType,
    val nowS: Int
) {
    companion object {
        const val DAY_S = 86_400
        private const val DAY_MS = DAY_S * 1000L

        fun at(epochMillis: Long) = ServiceDays(
            yesterday = TehranClock.dayType(epochMillis - DAY_MS),
            today = TehranClock.dayType(epochMillis),
            tomorrow = TehranClock.dayType(epochMillis + DAY_MS),
            nowS = TehranClock.secondOfDay(epochMillis),
        )
    }
}
