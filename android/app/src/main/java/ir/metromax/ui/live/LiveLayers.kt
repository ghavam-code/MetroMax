package ir.metromax.ui.live

/**
 * Which layers the live map shows and how a ride changes them. Pure: every change is a new value.
 * - starting on a walk turns the city map on;
 * - the first station found turns the city map off (less detail) and the moving trains on;
 * both only once a ride, so what the person switches afterwards stays.
 */
data class LiveLayers(
    val metro: Boolean = true,
    val brt: Boolean = false,
    val city: Boolean = false,
    val trains: Boolean = true,
    /** A ride is being followed. */
    val riding: Boolean = false,
    /** This ride's first station was already acted on. */
    val found: Boolean = false,
    /** The person used the trains switch during this ride. */
    val trainsChosen: Boolean = false,
    /** The guided way already shown. */
    val wayId: Long = 0,
) {
    fun toggleMetro(): LiveLayers = copy(metro = !metro, trains = trains && !metro).settled()
    fun toggleBrt(): LiveLayers = copy(brt = !brt).settled()
    fun toggleCity(): LiveLayers = copy(city = !city).settled()
    fun toggleTrains(): LiveLayers =
        copy(trains = !trains, metro = metro || !trains, trainsChosen = true)

    /** A BRT stop was found by the satellite receiver. */
    fun showBus(): LiveLayers = copy(brt = true)

    fun tracking(on: Boolean): LiveLayers =
        if (on == riding) this else if (on) copy(riding = true) else copy(
            riding = false,
            found = false,
            trainsChosen = false
        )

    /** A new guided way: the city map, to walk by; the bus lines when the way takes a bus. */
    fun walking(id: Long): LiveLayers = if (id == wayId) this else copy(wayId = id, city = true)

    /** Keep the visibility preference separate from timetable access so a late profile can enable trains. */
    fun showsTrains(allowed: Boolean, hasTimetable: Boolean) =
        trains && metro && allowed && hasTimetable

    fun stationFound(trainsAllowed: Boolean): LiveLayers {
        if (found) return this
        val moving = trainsAllowed && (trains || !trainsChosen)
        return copy(found = true, city = false, trains = moving, metro = metro || moving).settled()
    }

    /** At least one layer stays on. */
    private fun settled(): LiveLayers = if (!metro && !brt && !city) copy(metro = true) else this
}
