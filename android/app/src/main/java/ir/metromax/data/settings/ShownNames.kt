package ir.metromax.data.settings

import ir.metromax.data.guide.Attraction
import ir.metromax.data.guide.Facility
import ir.metromax.data.guide.StationStory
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
import ir.metromax.schedule.DateDisplay
import ir.metromax.schedule.JalaliDate
import java.time.LocalDate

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

fun JalaliDate.uiLabel(): String = DateDisplay.date(toGregorian(), AppLocale.current)

fun LocalDate.uiLabel(): String = DateDisplay.date(this, AppLocale.current)

/** Place name in the current language; Persian stays when English is missing. */
fun Attraction.shownName(): String =
    if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(nEn, n, n)
    else DisplayNames.pick(n, nEn, n)

fun Attraction.shownDesc(): String =
    if (d.isBlank()) ""
    else if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(dEn, d, d)
    else d

fun Attraction.shownAccess(): String? {
    val fa = a?.takeIf { it.isNotBlank() } ?: return null
    return if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(aEn, fa, fa) else fa
}

fun Attraction.shownHours(): String? {
    val fa = h?.takeIf { it.isNotBlank() } ?: return null
    return if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(hEn, fa, fa) else fa
}

fun Facility.shownWhere(): String =
    if (t.isBlank()) ""
    else if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(tEn, t, t)
    else t

fun StationStory.shownWhere(): String =
    if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(whereEn, where, where) else where

fun StationStory.shownStory(): String =
    if (story.isBlank()) ""
    else if (AppLocale.current == AppLanguage.ENGLISH) DisplayNames.pick(storyEn, story, story)
    else story
