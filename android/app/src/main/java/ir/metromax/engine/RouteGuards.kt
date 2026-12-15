package ir.metromax.engine

import ir.metromax.model.MetroNetwork
import ir.metromax.model.RadioSnapshot

/**
 * The two warnings a trip gets before a station is reached, apart from the engine's own bookkeeping:
 * standing on the platform of the opposite direction ([wrongPlatform]), and riding long on cells that
 * name no station while the next planned stop does not come ([overdue]). Each is said once per place.
 */
class RouteGuards(private val network: MetroNetwork, private val config: EngineConfig) {
    /** (station, route) already warned about, so the wrong-platform warning fires once. */
    private var warnedPlatform: Pair<Int, String>? = null

    /** Require successive evidence even when two SIMs switch cells together. */
    private var platformStreak: Pair<Int, String>? = null
    private var platformStreakScans = 0

    /** Since when only cells that name no station are heard (0 = not now); the station already warned about. */
    private var unknownSince = 0L
    private var overdueWarnedAt: Int? = null

    /** A station was reached: the overdue clock starts again. */
    fun onArrived() {
        unknownSince = 0L
        overdueWarnedAt = null
    }

    /**
     * On a trip, standing on the platform of the right line but the opposite direction: warn before
     * boarding. Only when the plan's next leg uses this line (not while walking to a transfer) and only
     * once per platform. [routeId]: the direction the platform's cell tells; [previous]: where we came from.
     */
    fun wrongPlatform(
        current: Int?,
        previous: Int?,
        routeId: String?,
        progress: TripProgress?,
        snapshot: RadioSnapshot?,
        knowledge: CellKnowledge,
    ): EngineEvent.OffRoute? {
        val cur = current ?: return null
        routeId ?: return null
        val planNext = progress?.nextStationId ?: return null
        val nextLeg = progress.plan.getOrNull(1)?.lineId ?: return null
        val route = network.routes.firstOrNull { it.id == routeId } ?: return null
        if (route.lineId != nextLeg || warnedPlatform == cur to routeId) return null
        // Arrived on a train of that line heading for the planned next stop: we are riding in
        // the right direction already, whatever the cell's direction tag says (Molavi, Nov 2026).
        if (arrivedAlong(nextLeg, previous, cur, planNext)) return null
        // One SIM's sector is no proof: the phone may camp on the other platform's cell
        // (17 Shahrivar, Nov 2026, warned "wrong direction" on the right platform). Both SIMs must agree.
        val votes = snapshot?.let { knowledge.platformRouteVotes(it, cur, routeId) } ?: 0
        if (votes >= MIN_PLATFORM_VOTES) {
            // A brief handover near the entrance must not decide the direction of the platform.
            if (platformStreak != cur to routeId) {
                platformStreak = cur to routeId
                platformStreakScans = 1
                return null
            }
        } else {
            // A phone with one SIM has one witness only: it must say the same for several scans in a row.
            val sims = snapshot?.serving?.mapTo(HashSet()) { it.slot }?.size ?: 0
            if (sims != 1 || votes < 1) {
                platformStreak = null; return null
            }
            if (platformStreak != cur to routeId) {
                platformStreak = cur to routeId; platformStreakScans = 0
            }
            if (++platformStreakScans < config.singleSimPlatformScans) return null
        }
        val i = route.stationIds.indexOf(cur)
        val routeNext = route.stationIds.drop(i + 1).firstOrNull { it !in route.passStationIds }
        if (i < 0 || routeNext == null || routeNext == planNext) return null
        warnedPlatform = cur to routeId
        return EngineEvent.OffRoute(cur, planNext, wrongDirection = true, boarded = false)
    }

    /**
     * On a trip, away from the last station for [EngineConfig.overdueMillis] on cells that name no station,
     * although this phone's operator is known at the next planned stop: said once per station. It covers the
     * stations an operator has no data for (one SIM, or both on the same operator).
     */
    fun overdue(
        now: Long,
        current: Int?,
        plannedNext: Int?,
        evidence: Evidence,
        snapshot: RadioSnapshot,
        knowledge: CellKnowledge,
    ): EngineEvent.Overdue? {
        if (current == null || plannedNext == null || evidence.knownServing > 0 || evidence.unknownServing == 0) {
            unknownSince = 0L
            return null
        }
        if (unknownSince == 0L) unknownSince = now
        if (now - unknownSince < config.overdueMillis || overdueWarnedAt == current) return null
        if (!knowledge.recognisable(plannedNext, snapshot)) return null
        overdueWarnedAt = current
        return EngineEvent.Overdue(current, plannedNext)
    }

    /** [previous] -> [cur] -> [next] lie in this order on one direction of [lineId]. */
    private fun arrivedAlong(lineId: String, previous: Int?, cur: Int, next: Int): Boolean {
        val prev = previous ?: return false
        return network.routes.any { r ->
            if (r.lineId != lineId) return@any false
            val i = r.stationIds.indexOf(prev)
            val j = r.stationIds.indexOf(cur)
            val k = r.stationIds.indexOf(next)
            i >= 0 && i < j && j < k
        }
    }

    private companion object {
        const val MIN_PLATFORM_VOTES = 2
    }
}
