package ir.metromax.history

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.City

/** One city's lines in the collection. */
data class CityCollection(val city: City, val lines: List<LineCollection>)

/**
 * The medals and stamps of every city together, with the badges held. [current] is the city chosen in Settings: its
 * drawer opens by itself; nothing else here changes with it.
 */
data class Collections(
    val cities: List<CityCollection> = emptyList(),
    val badges: Set<String> = emptySet(),
    val current: City = City.Default
) {
    val lines: List<LineCollection> get() = cities.flatMap { it.lines }

    /** Lines of [city] whose medal is held. A medal stays lit even if the line has grown since. */
    fun earned(city: CityCollection): List<LineCollection> =
        city.lines.filter { it.line.id in badges }

    companion object {
        fun of(
            catalog: MetroCatalog,
            visited: Set<Int>,
            badges: Set<String>,
            current: City
        ): Collections {
            val byCity = StationCollection.of(catalog.network, visited)
                .groupBy { catalog.cityOf(it.line.id) }
            return Collections(City.entries.mapNotNull { city ->
                byCity[city]?.let {
                    CityCollection(
                        city,
                        it
                    )
                }
            }, badges, current)
        }
    }
}
