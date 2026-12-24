package ir.metromax.planner

import ir.metromax.model.AppLanguage
import ir.metromax.model.DisplayNames
import ir.metromax.model.MetroNetwork

/**
 * Names of trip ends and planned walks follow the current UI language. A stored [Place.name]
 * is only a snapshot from the moment it was chosen.
 */
object PlaceNames {
    /** The live station name when [place] is a station; otherwise the stored label. */
    fun shown(
        place: Place,
        network: MetroNetwork,
        language: AppLanguage,
        missing: String = "",
    ): String {
        val id = place.stationId ?: return place.name
        return network.stationById[id]?.let { DisplayNames.station(it, language, missing) } ?: place.name
    }

    /** [place] with its station name rewritten for [language]; points keep their stored label. */
    fun relocalize(
        place: Place,
        network: MetroNetwork,
        language: AppLanguage,
        missing: String = "",
    ): Place {
        if (place.stationId == null) return place
        val name = shown(place, network, language, missing)
        return if (name == place.name) place else place.copy(name = name)
    }

    /**
     * A walk end that is a unique station name in either language becomes that station's
     * name in [language]. Custom labels (a link, "here") stay as they are.
     */
    fun walkLabel(
        text: String,
        network: MetroNetwork,
        language: AppLanguage,
        missing: String = "",
    ): String {
        val hits = network.stations.filter { station ->
            text == station.nameFa.trim() || text == station.nameEn.trim() ||
                network.searchAliases[station.id].orEmpty().any { text == it.trim() }
        }
        val station = hits.singleOrNull() ?: return text
        return DisplayNames.station(station, language, missing)
    }

    /** Rewrites walk ends of a planned way for [language] without changing the route. */
    fun relocalize(
        way: PlannedWay,
        network: MetroNetwork,
        language: AppLanguage,
        missing: String = "",
    ): PlannedWay = PlannedWay(
        way.legs.map { leg ->
            if (leg is Leg.Walk) {
                leg.copy(
                    from = walkLabel(leg.from, network, language, missing),
                    to = walkLabel(leg.to, network, language, missing),
                )
            } else {
                leg
            }
        }
    )

    fun relocalize(
        guided: GuidedWay,
        network: MetroNetwork,
        language: AppLanguage,
        missing: String = "",
    ): GuidedWay = guided.copy(
        from = relocalize(guided.from, network, language, missing),
        to = relocalize(guided.to, network, language, missing),
        way = relocalize(guided.way, network, language, missing),
    )
}
