package ir.metromax.schedule

import ir.metromax.schedule.IranHolidays.published
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** A Solar Hijri (Jalali) date; months are 1..12 (Farvardin..Esfand). */
data class JalaliDate(val year: Int, val month: Int, val day: Int) {
    fun toGregorian(): LocalDate = Jalali.toGregorian(this)

    /** Last day of this Jalali month: 31, 30, or 29/30 in Esfand. */
    fun lastDay(): Int = when (month) {
        in 1..6 -> 31
        in 7..11 -> 30
        else -> if (Jalali.isLeap(year)) 30 else 29
    }

    /** "۱۲ آذر ۱۴۰۵" (digits converted by the UI). */
    fun label(): String = "$day ${MONTHS[month - 1]} $year"

    companion object {
        fun of(date: LocalDate): JalaliDate = Jalali.fromGregorian(date)

        val MONTHS = listOf(
            "فروردین",
            "اردیبهشت",
            "خرداد",
            "تیر",
            "مرداد",
            "شهریور",
            "مهر",
            "آبان",
            "آذر",
            "دی",
            "بهمن",
            "اسفند"
        )

        val MONTHS_EN = listOf(
            "Farvardin",
            "Ordibehesht",
            "Khordad",
            "Tir",
            "Mordad",
            "Shahrivar",
            "Mehr",
            "Aban",
            "Azar",
            "Dey",
            "Bahman",
            "Esfand"
        )
    }
}

/** Jalali <-> Gregorian conversion (the 33-year arithmetic rule, exact for 1300-1500). */
internal object Jalali {
    private val monthStart = intArrayOf(0, 31, 62, 93, 124, 155, 186, 216, 246, 276, 306, 336)

    /** Gregorian date of 1 Farvardin of [year]. */
    private fun nowruz(year: Int): LocalDate {
        var date = LocalDate.of(1979, 3, 21)          // 1 Farvardin 1358
        if (year >= 1358) {
            for (y in 1358 until year) date = date.plusDays(if (isLeap(y)) 366 else 365)
        } else {
            for (y in year until 1358) date = date.minusDays(if (isLeap(y)) 366 else 365)
        }
        return date
    }

    /** Leap years of the 33-year cycle (…, 1399, 1403, 1408, …). */
    fun isLeap(year: Int): Boolean = Math.floorMod(year, 33) in LEAP_REMAINDERS

    private val LEAP_REMAINDERS = setOf(1, 5, 9, 13, 17, 22, 26, 30)

    fun toGregorian(j: JalaliDate): LocalDate =
        nowruz(j.year).plusDays((monthStart[j.month - 1] + j.day - 1).toLong())

    fun fromGregorian(date: LocalDate): JalaliDate {
        var year = date.year - 621
        if (date < nowruz(year)) year--
        val dayOfYear = (date.toEpochDay() - nowruz(year).toEpochDay()).toInt()
        val month = monthStart.indexOfLast { it <= dayOfYear } + 1
        return JalaliDate(year, month, dayOfYear - monthStart[month - 1] + 1)
    }
}

/**
 * Official Iranian holidays. On these days the metro runs its Friday timetable.
 *
 * Solar holidays are fixed. Religious holidays follow the lunar calendar as announced in
 * Iran, which can differ by a day from computed Hijri dates, so the published calendar of
 * each year is listed in [published]; later years fall back to the Umm al-Qura calendar
 * and may be one day off. Add each new year's official dates when they are announced.
 */
object IranHolidays {
    /** month to day, every year. */
    private val solar = listOf(
        1 to 1, 1 to 2, 1 to 3, 1 to 4,   // Nowruz
        1 to 12, 1 to 13,                 // Islamic Republic Day, Nature Day
        3 to 14, 3 to 15,                 // Imam Khomeini, 15 Khordad uprising
        11 to 22,                         // Revolution
        12 to 29,                         // Oil nationalisation
    )

    /** Religious holidays from the official calendar, by Jalali year: (month, day). */
    private val published: Map<Int, List<Pair<Int, Int>>> = mapOf(
        1405 to listOf(
            1 to 1, 1 to 2,      // Eid al-Fitr 1447
            1 to 25,             // Imam Sadiq
            3 to 6,              // Eid al-Adha
            3 to 14,             // Eid al-Ghadir
            4 to 3, 4 to 4,      // Tasua, Ashura
            5 to 13,             // Arbaeen
            5 to 21, 5 to 22,    // Prophet and Imam Hasan, Imam Reza
            6 to 8,              // Prophet's birth (8 Rabi I fell on a Friday)
            8 to 22,             // Fatima
            10 to 2,             // Imam Ali's birth
            10 to 16,            // Mab'ath
            11 to 4,             // 15 Sha'ban
            12 to 9,             // Imam Ali's martyrdom
            12 to 19, 12 to 20,  // Eid al-Fitr 1448
        ),
    )

    /** Hijri (month, day) of every religious holiday; Imam Reza (last day of Safar) is checked apart. */
    private val lunar = listOf(
        1 to 9, 1 to 10,     // Tasua, Ashura
        2 to 20,             // Arbaeen
        2 to 28,             // Prophet and Imam Hasan
        3 to 8, 3 to 17,     // Imam Hasan Askari, Prophet's birth
        6 to 3,              // Fatima
        7 to 13, 7 to 27,    // Imam Ali's birth, Mab'ath
        8 to 15,             // 15 Sha'ban
        9 to 21,             // Imam Ali's martyrdom
        10 to 1, 10 to 2,    // Eid al-Fitr
        10 to 25,            // Imam Sadiq
        12 to 10, 12 to 18,  // Eid al-Adha, Eid al-Ghadir
    )

    fun isHoliday(date: LocalDate): Boolean {
        val j = JalaliDate.of(date)
        if (j.month to j.day in solar) return true
        published[j.year]?.let { return j.month to j.day in it }
        return isLunarHoliday(date)
    }

    private fun isLunarHoliday(date: LocalDate): Boolean {
        val h = runCatching { HijrahDate.from(date) }.getOrNull() ?: return false
        val month = h.get(ChronoField.MONTH_OF_YEAR)
        val day = h.get(ChronoField.DAY_OF_MONTH)
        if (month == 2 && day == h.lengthOfMonth()) return true   // last day of Safar
        return month to day in lunar
    }
}
