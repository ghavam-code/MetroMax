package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.PlannedStop

/**
 * What to do at the next line change: get off [fromLineId] at [stationId], walk to the
 * [toLineId] platform signed "towards [towardsStationId]" (the direction's terminus) and
 * board for [nextStopId].
 */
data class TransferInstruction(
    val stationId: Int,
    val fromLineId: String?,
    val toLineId: String,
    val routeId: String?,
    val towardsStationId: Int?,
    val nextStopId: Int?,
)

object TransferGuide {
    /** The first line change of [plan] (plan[i].lineId is the line used to reach stop i). */
    fun next(network: MetroNetwork, plan: List<PlannedStop>): TransferInstruction? {
        val i = plan.indexOfFirst { it.isTransfer }.takeIf { it >= 0 } ?: return null
        val at = plan[i].stationId
        val toLine = plan.getOrNull(i + 1)?.lineId ?: return null
        val nextStop =
            plan.drop(i + 1).firstOrNull { network.isStop(toLine, it.stationId) }?.stationId
        val route = network.routes.firstOrNull { r ->
            val a = r.stationIds.indexOf(at)
            r.lineId == toLine && a >= 0 && nextStop != null && r.stationIds.indexOf(nextStop) > a
        }
        return TransferInstruction(
            stationId = at,
            fromLineId = plan[i].lineId,
            toLineId = toLine,
            routeId = route?.id,
            towardsStationId = route?.stopIds?.lastOrNull(),
            nextStopId = nextStop,
        )
    }
}
