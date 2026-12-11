package ir.metromax.session

import ir.metromax.model.City
import ir.metromax.planner.GuidedWay
import ir.metromax.planner.LinkResult
import ir.metromax.planner.Place
import ir.metromax.planner.TripCityDecision
import kotlinx.coroutines.flow.MutableStateFlow

/** The two ends of the trip being planned; either may be a station or any point. */
data class TripPlaces(val origin: Place? = null, val destination: Place? = null) {
    /** Chooses a coordinate for planning while retaining the automatic selection for the next journey. */
    fun planningOrigin(detected: Place?): Place? = origin ?: detected

    /** An automatic search result belongs only to the same destination with no manual origin. */
    internal fun awaitsAutomaticOriginFor(requestedDestination: Place): Boolean =
        origin == null && destination == requestedDestination
}

/** The shared state of the trip form, its city decision, and the route shown in Live. */
internal class TripSession {
    /** The trip's origin and destination: set in the trip section, or from a place shared by another app. */
    val tripPlaces = MutableStateFlow(TripPlaces())

    /** The walk and bus of the ride being followed (the live map draws it). */
    val guidedWay = MutableStateFlow<GuidedWay?>(null)

    /** The city question and the route-only mode belong to the trip, independently of the visible tab. */
    internal val tripCityDecision = MutableStateFlow<TripCityDecision?>(null)
    internal val offlineTripCity = MutableStateFlow<City?>(null)
    internal val tripOutsideMaps = MutableStateFlow(false)
    internal val tripOriginPickerCity = MutableStateFlow<City?>(null)

    /** A place that came in from another app and waits for "origin or destination?". */
    val sharedPlace = MutableStateFlow<LinkResult.Found?>(null)

    /** The last shared text held no place we could read (shown once). */
    val linkFailed = MutableStateFlow(false)
}
