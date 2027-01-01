package ir.metromax.chat

import ir.metromax.data.reference.MetroCatalog
import ir.metromax.model.BrtPlatforms
import ir.metromax.model.City
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.model.distanceM
import ir.metromax.model.Line
import ir.metromax.model.Station
import ir.metromax.schedule.ServiceDays
import ir.metromax.schedule.TehranClock
import ir.metromax.schedule.Timetable

/** Build the picker locally. Only the single room chosen by the passenger is watched online. */
internal class RoomDirectory(val catalog: MetroCatalog, private val timetable: Timetable, val city: City = City.Default) {
    private val network = catalog.network
    data class Entry(val room: ChatRoom, val lines: List<Line>, val station: Station, val departure: Int? = null)

    private val stops = network.stations.groupBy { BrtPlatforms.logical(it.id) }.map { (id, platforms) ->
        val lines = platforms.flatMap { network.linesOf(it.id) }.distinctBy { it.id }
        Triple(id, lines, network.stationById[id] ?: platforms.first())
    }

    /** Check city membership even for a shortcut captured before changing city. */
    fun contains(room: ChatRoom) = when (room.kind) {
        ChatRoom.Kind.TRAIN -> room.lineId in network.lineById
        ChatRoom.Kind.STATION -> room.stationId in network.stationById
    }

    /** Compare physical access points, then join the corresponding logical station. */
    fun nearest(fix: GpsFix, now: Long): ChatRoom? {
        if (!RecentFix.isUsableIn(fix, city.map, now) || fix.accuracyM <= 0f) return null
        val stop = network.stations.asSequence().filter { it.lat != null && it.lon != null }
            .minByOrNull { distanceM(fix.lat, fix.lon, it.lat!!, it.lon!!) } ?: return null
        return ChatRoom.station(TehranClock.at(now).toLocalDate().toString(), BrtPlatforms.logical(stop.id))
    }

    /** Use the same Tehran day as live detection, including late trains from yesterday. */
    fun entries(now: Long, trains: Boolean): List<Entry> {
        val day = TehranClock.at(now).toLocalDate().toString()
        if (!trains) return stops.map { (id, lines, station) -> Entry(ChatRoom.station(day, id), lines, station) }
        val days = ServiceDays.at(now)
        return timetable.positions(days).mapNotNull { position ->
            val train = position.train
            val line = network.lineById[train.lineId] ?: return@mapNotNull null
            val end = network.stationById[train.pattern.stops.last().stationId] ?: return@mapNotNull null
            Entry(ChatRoom.train(now, train, days) ?: return@mapNotNull null, listOf(line), end, train.startS)
        }.distinctBy { it.room.id }.sortedBy { it.departure }
    }
}
