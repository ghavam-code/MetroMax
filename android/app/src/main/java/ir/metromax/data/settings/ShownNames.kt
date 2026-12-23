package ir.metromax.data.settings

import ir.metromax.model.AppLanguage
import ir.metromax.model.City
import ir.metromax.model.DisplayNames
import ir.metromax.model.Line
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.model.Station
import ir.metromax.planner.Place
import ir.metromax.planner.PlaceNames
import ir.metromax.profile.Avatar
import ir.metromax.profile.AvatarTitles
import ir.metromax.profile.Rank
import ir.metromax.profile.Ranks
import ir.metromax.profile.Tier
import ir.metromax.schedule.JalaliDate

/** Station, line, route and city names in the language currently applied on this process. */
fun Station.shown(): String = DisplayNames.station(this, AppLocale.current, AppLocale.unknownStation)

/** Station ends follow the current language; a link or GPS point keeps its stored label. */
fun Place.shown(network: MetroNetwork): String =
    PlaceNames.shown(this, network, AppLocale.current, AppLocale.unknownStation)

/** A planned walk end that is a station name, in the current language. */
fun shownWalk(text: String, network: MetroNetwork): String =
    PlaceNames.walkLabel(text, network, AppLocale.current, AppLocale.unknownStation)

fun Line.shown(): String = DisplayNames.line(this, AppLocale.current, AppLocale.unknownLine)

fun Route.shown(): String = DisplayNames.route(this, AppLocale.current, AppLocale.unknownRoute)

fun City.shown(): String = DisplayNames.city(this, AppLocale.current, AppLocale.unknownCity)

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
