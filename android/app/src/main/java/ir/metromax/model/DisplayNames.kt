package ir.metromax.model

/**
 * Picks the station, line, route or city name for the UI language, with a fallback to the other
 * language when the preferred one is missing. Never invents a name. A blank result means the
 * display layer must substitute a translated placeholder; search and routing keep the raw names.
 */
object DisplayNames {
    fun pick(primary: String?, secondary: String?, missing: String): String {
        val first = primary?.trim().orEmpty()
        if (first.isNotEmpty()) return first
        val second = secondary?.trim().orEmpty()
        if (second.isNotEmpty()) return second
        return missing.trim()
    }

    fun station(station: Station, language: AppLanguage, missing: String = ""): String =
        if (language == AppLanguage.ENGLISH) pick(station.nameEn, station.nameFa, missing)
        else pick(station.nameFa, station.nameEn, missing)

    fun line(line: Line, language: AppLanguage, missing: String = ""): String =
        if (language == AppLanguage.ENGLISH) pick(line.nameEn, line.nameFa, missing)
        else pick(line.nameFa, line.nameEn, missing)

    fun route(route: Route, language: AppLanguage, missing: String = ""): String =
        if (language == AppLanguage.ENGLISH) pick(route.nameEn, route.nameFa, missing)
        else pick(route.nameFa, route.nameEn, missing)

    fun city(city: City, language: AppLanguage, missing: String = ""): String =
        if (language == AppLanguage.ENGLISH) pick(city.nameEn, city.nameFa, missing)
        else pick(city.nameFa, city.nameEn, missing)

    /** The other language's name, or null when it is blank or the same as [shown]. */
    fun secondary(shown: String, other: String?): String? {
        val alt = other?.trim().orEmpty()
        if (alt.isEmpty() || alt == shown) return null
        return alt
    }

    fun stationSecondary(station: Station, language: AppLanguage): String? {
        val shown = station(station, language)
        val other = if (language == AppLanguage.ENGLISH) station.nameFa else station.nameEn
        return secondary(shown, other)
    }
}
