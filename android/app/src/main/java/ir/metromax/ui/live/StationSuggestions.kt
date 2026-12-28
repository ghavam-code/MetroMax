package ir.metromax.ui.live

import ir.metromax.model.MetroNetwork
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.Station
import ir.metromax.data.settings.shown

private const val FUZZY_THRESHOLD = 4
private const val RESULT_LIMIT = 12
private const val AREA_LIMIT = 3
private const val MIN_FUZZY_LENGTH = 4

/** A labelled point in the city's metre-based map plane, never an inferred street address. */
internal data class SearchPoint(val name: String, val x: Double, val y: Double)

/** A station and the reason it matched when the passenger entered a place name. */
internal data class StationHit(
    val station: Station,
    val area: String? = null,
    val landmark: String? = null
)

/** Match only open stations in this city. Prefer exact names, then places and finally approximate spellings. */
internal class StationSuggestions(
    network: MetroNetwork,
    private val coordinates: Map<Int, SearchPoint>,
    areas: List<SearchPoint>,
    private val landmarks: List<Pair<Int, String>>,
) {
    private val stations =
        network.stations.filterNot { it.id in network.passOnly }.associateBy { it.id }
    private val metro = stations.values.filterNot { network.isBrtStation(it.id) }
    private val areaNames = areas.map { clean(it.name) to it }.sortedBy { it.first.length }
    private val names = stations.mapValues { (_, s) ->
        network.namesOf(s)
            .map(::clean).filter { it.isNotEmpty() }.distinct()
    }

    /** Keep pins and recent stops in personal order without letting stale city IDs leak into results. */
    fun find(text: String, preferred: List<Int>): List<StationHit> {
        val raw = text.trim()
        if (raw.isEmpty()) return (preferred.mapNotNull(stations::get) + metro.sortedBy { it.shown() } + stations.values.sortedBy { it.shown() })
            .distinctBy { BrtPlatforms.logical(it.id) }.map { StationHit(it) }
        val q = clean(raw.replaceFirst(prefix, ""))
        if (q.isEmpty()) return emptyList()
        val hits = linkedMapOf<Int, StationHit>()
        val matches = names.mapNotNull { (id, values) ->
            values.map { it.indexOf(q) }.filter { it >= 0 }.minOrNull()?.let { id to it }
        }.sortedBy { it.second }

        fun add(id: Int) {
            hits.putIfAbsent(id, StationHit(stations.getValue(id)))
        }
        matches.filter { q in names.getValue(it.first) }.forEach { add(it.first) }
        // Exact line aliases include both directions. Limit only ordinary text searches.
        if (q.removePrefix("brt").toIntOrNull() in 101..110 && hits.isNotEmpty()) {
            return hits.values.distinctBy { BrtPlatforms.logical(it.station.id) }
        }
        if (q.length >= 2) {
            val area = areaNames.firstOrNull { (name, _) ->
                name == q || (q.length >= 3 && name.startsWith(q))
            }?.second
            if (area != null) {
                metro.mapNotNull { station ->
                    val p = coordinates[station.id] ?: return@mapNotNull null
                    val dx = p.x - area.x
                    val dy = p.y - area.y
                    station to dx * dx + dy * dy
                }.sortedBy { it.second }.take(AREA_LIMIT).forEach { (station, _) ->
                    hits.putIfAbsent(station.id, StationHit(station, area = area.name))
                }
            }
        }
        matches.forEach { add(it.first) }
        if (q.length >= 2) {
            landmarks.filter { it.first in stations && clean(it.second).contains(q) }
                .sortedBy { it.second.length }.forEach { (id, name) ->
                    hits.putIfAbsent(id, StationHit(stations.getValue(id), landmark = name))
                }
        }
        if (q.length >= MIN_FUZZY_LENGTH && hits.size < FUZZY_THRESHOLD) {
            names.filterValues { values -> values.any { oneEdit(q, it) } }.keys.forEach(::add)
        }
        return hits.values.distinctBy { BrtPlatforms.logical(it.station.id) }.take(RESULT_LIMIT)
    }

    private companion object {
        val prefix = Regex("^(?:خیابان|خیابون|محله|ایستگاه|street|station|line)\\s+", RegexOption.IGNORE_CASE)
        fun clean(value: String) = MetroNetwork.normalize(value).filter { it.isLetterOrDigit() }

        /** Accept one missing, extra or mistyped character without a full distance matrix. */
        fun oneEdit(a: String, b: String): Boolean {
            if (a.length > b.length) return oneEdit(b, a)
            if (b.length - a.length > 1) return false
            val i = a.indices.firstOrNull { a[it] != b[it] } ?: return true
            return a.substring(if (a.length == b.length) i + 1 else i) == b.substring(i + 1)
        }
    }
}
