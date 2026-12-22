package ir.metromax.ui.trip

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.engine.TripProgress
import ir.metromax.engine.boardingRoute
import ir.metromax.model.MetroNetwork
import ir.metromax.model.Route
import ir.metromax.ui.components.Banner
import ir.metromax.data.settings.shown

/** Both screens show the same direction as soon as the tracked origin resolves. */
@Composable
internal fun BoardingHint(network: MetroNetwork, trip: TripProgress): Route? {
    val route = remember(network, trip) { trip.boardingRoute(network) } ?: return null
    val line = network.lineById[route.lineId] ?: return null
    val origin = trip.plan.first().stationId
    val stops = route.stopIds
    val next = network.stationById[stops[stops.indexOf(origin) + 1]] ?: return null
    val towards = network.stationById[stops.last()] ?: return null
    val here = network.stationById[origin] ?: return null
    Banner(stringResource(R.string.ride_board_from, here.shown(), line.shown(), towards.shown(), next.shown()))
    return route
}
