package ir.metromax.planner

import ir.metromax.model.City

/** A city mismatch and the original endpoints needed to keep the route if the user declines. */
internal data class TripCityDecision(
    val current: City,
    val found: City,
    val from: Place?,
    val to: Place
) {
    companion object {
        /** Missing and same-city fixes cause no transition. */
        fun forTrip(current: City, found: City?, from: Place?, to: Place): TripCityDecision? =
            found?.takeIf { it != current }?.let { TripCityDecision(current, it, from, to) }
    }
}
