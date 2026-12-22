package ir.metromax.data.settings

import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import ir.metromax.model.DisplayNames
import ir.metromax.model.Line
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.profile.Avatar
import ir.metromax.profile.AvatarTitles
import ir.metromax.profile.Rank
import ir.metromax.profile.Ranks
import ir.metromax.profile.Tier
import ir.metromax.schedule.JalaliDate

/** Station, line, route and city names in the language currently applied on this process. */
fun Station.shown(): String = DisplayNames.station(this, AppLocale.current)

fun Line.shown(): String = DisplayNames.line(this, AppLocale.current)

fun Route.shown(): String = DisplayNames.route(this, AppLocale.current)

fun City.shown(): String = DisplayNames.city(this, AppLocale.current)

fun Station.shownSecondary(): String? = DisplayNames.stationSecondary(this, AppLocale.current)

fun Rank.shownTitle(): String =
    if (AppLocale.current == AppLanguage.ENGLISH) Ranks.titleEn(level) else title

fun Tier.shownTitle(): String =
    if (AppLocale.current == AppLanguage.ENGLISH) Ranks.tierEn(this) else title

fun Avatar.shownTitle(): String =
    if (AppLocale.current == AppLanguage.ENGLISH) AvatarTitles.en(id) else title

fun JalaliDate.uiLabel(): String {
    val months = if (AppLocale.current == AppLanguage.ENGLISH) JalaliDate.MONTHS_EN else JalaliDate.MONTHS
    return "$day ${months[month - 1]} $year"
}
