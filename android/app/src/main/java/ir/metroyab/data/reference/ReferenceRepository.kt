package ir.metroyab.data.reference

import ir.metroyab.engine.CellKnowledge
import ir.metroyab.engine.StationLikelihood
import ir.metroyab.model.Line
import ir.metroyab.model.MetroNetwork
import ir.metroyab.model.NeighborKey
import ir.metroyab.model.Rat
import ir.metroyab.model.Route
import ir.metroyab.model.ServingKey
import ir.metroyab.model.Station
import ir.metroyab.model.TrackKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Everything static the app knows: the network and the verified cell mappings. */
data class ReferenceData(
    val network: MetroNetwork,
    val knowledge: CellKnowledge,
    val meta: Map<String, String>,
) {
    val dataVersion: String? get() = meta["data_version"]
}

/** Loads the reference DB once into memory (a few hundred KB at most). */
class ReferenceRepository(private val dbProvider: () -> ReferenceDatabase) {
    private val mutex = Mutex()
    private var cached: ReferenceData? = null

    suspend fun get(): ReferenceData = mutex.withLock {
        cached ?: withContext(Dispatchers.IO) { load(dbProvider().dao()) }.also { cached = it }
    }

    private suspend fun load(dao: ReferenceDao): ReferenceData {
        val lines = dao.lines().map {
            Line(it.id, it.ref, it.nameFa, it.nameEn, parseColor(it.color))
        }
        val stations = dao.stations().map { Station(it.id, it.nameFa, it.nameEn, it.lat, it.lon, it.mapX, it.mapY) }
        val stopsByRoute = dao.routeStops().groupBy({ it.routeId }, { it.stationId })
        val routes = dao.routes().map {
            Route(it.id, it.lineId, it.nameFa, it.nameEn, stopsByRoute[it.id].orEmpty())
        }
        val serving = dao.cellStations().mapNotNull { e ->
            val rat = parseRat(e.rat) ?: return@mapNotNull null
            ServingKey(e.mcc, e.mnc, rat, e.cid) to StationLikelihood(e.stationId, e.p)
        }.groupBy({ it.first }, { it.second })
        val neighbor = dao.neighborStations().mapNotNull { e ->
            val rat = parseRat(e.rat) ?: return@mapNotNull null
            NeighborKey(e.mcc, e.mnc, rat, e.arfcn, e.pci) to StationLikelihood(e.stationId, e.p)
        }.groupBy({ it.first }, { it.second })

        val bends = dao.trackBends().groupBy(
            { TrackKey(it.lineId, it.stationA, it.stationB) }, { it.x to it.y },
        )
        return ReferenceData(
            network = MetroNetwork(lines, stations, routes, bends),
            knowledge = CellKnowledge(serving, neighbor),
            meta = dao.meta().associate { it.key to it.value },
        )
    }

    private fun parseRat(value: String): Rat? = Rat.entries.firstOrNull { it.name == value }

    private fun parseColor(hex: String): Long =
        hex.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFF888888
}
