package ir.metromax.chat

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.Line
import ir.metromax.model.Station
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable

/** Build the picker locally. Only the single room chosen by the passenger is watched online. */
internal class RoomDirectory(val catalog: MetroCatalog, private val timetable: Timetable) {
    private val network = catalog.network
    data class Entry(val room: ChatRoom, val lines: List<Line>, val station: Station, val departure: Int? = null)

    private val stops = network.stations.groupBy { BrtPlatforms.logical(it.id) }.map { (id, platforms) ->
        val lines = platforms.flatMap { network.linesOf(it.id) }.distinctBy { it.id }
        Triple(id, lines, network.stationById[id] ?: platforms.first())
    }

    /** Use the same Tehran day as live detection, including late trains from yesterday. */
    fun entries(now: Long, trains: Boolean): List<Entry> {
        val day = TehranClock.at(now).toLocalDate().toString()
        if (!trains) return stops.map { (id, lines, station) -> Entry(ChatRoom.station(day, id), lines, station) }
        return timetable.positions(ServiceDays.at(now)).mapNotNull { position ->
            val train = position.train
            val line = network.lineById[train.lineId] ?: return@mapNotNull null
            val end = network.stationById[train.pattern.stops.last().stationId] ?: return@mapNotNull null
            Entry(ChatRoom.train(day, train.lineId, train.tripNo), listOf(line), end, train.startS)
        }.distinctBy { it.room.id }.sortedBy { it.departure }
    }
}
