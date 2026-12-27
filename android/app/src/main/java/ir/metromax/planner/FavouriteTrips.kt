package ir.metromax.planner

import kotlinx.serialization.Serializable

/** One end of a saved trip. */
@Serializable
data class SavedPlace(
    val name: String,
    val lat: Double,
    val lon: Double,
    val stationId: Int? = null,
    val kind: ir.metromax.model.PlaceKind =
        if (stationId == null) ir.metromax.model.PlaceKind.POINT else ir.metromax.model.PlaceKind.STATION,
) {
    fun toPlace(): Place = Place(name, lat, lon, stationId, kind)

    companion object {
        fun of(place: Place): SavedPlace =
            SavedPlace(place.name, place.lat, place.lon, place.stationId, place.kind)
    }
}

/** A trip the person kept under a short name. [city]: its stations belong to that city's metro. */
@Serializable
data class FavouriteTrip(
    val id: Long,
    val city: String,
    val name: String,
    val origin: SavedPlace?,
    val destination: SavedPlace
)

/** The rules of the saved trips: a few per city, each with a short name. */
object FavouriteTrips {
    const val MAX_PER_CITY = 10
    const val NAME_MAX = 10

    fun cleanName(name: String): String = name.take(NAME_MAX)

    fun of(all: List<FavouriteTrip>, city: String): List<FavouriteTrip> =
        all.filter { it.city == city }

    fun isFull(all: List<FavouriteTrip>, city: String): Boolean = of(all, city).size >= MAX_PER_CITY

    /** [all] with [trip] added; unchanged when the city is full or the name is blank. */
    fun add(all: List<FavouriteTrip>, trip: FavouriteTrip): List<FavouriteTrip> {
        val name = cleanName(trip.name.trim())
        return if (name.isEmpty() || isFull(all, trip.city)) all else all + trip.copy(name = name)
    }

    fun remove(all: List<FavouriteTrip>, id: Long): List<FavouriteTrip> =
        all.filterNot { it.id == id }
}
