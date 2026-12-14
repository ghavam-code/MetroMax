package ir.metromax.ui.trip

import ir.metromax.data.reference.ReferenceData
import ir.metromax.planner.Place
import ir.metromax.planner.PlannedWay
import ir.metromax.planner.TripPlanner
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A single preview survives tab disposal. A different station pair never inherits the old itinerary. */
internal class MixedPreview(private val scope: CoroutineScope) {
    class Snapshot(val ref: ReferenceData, val from: Place, val to: Place, val way: PlannedWay?) {
        fun matches(data: ReferenceData, origin: Place, destination: Place) =
            ref === data && from == origin && to == destination
    }

    private val latest = MutableStateFlow<Snapshot?>(null)
    val result = latest.asStateFlow()
    private var job: Job? = null
    private var minute = Long.MIN_VALUE

    /** Refresh in the view model so leaving the tab cannot interrupt an in-flight calculation. */
    fun refresh(ref: ReferenceData, from: Place, to: Place, clock: RouteView) {
        val requested = clock.now / MINUTE_MS
        if (latest.value?.matches(ref, from, to) == true && requested == minute && job?.isActive != true) return
        job?.cancel()
        job = scope.launch {
            val way = withContext(Dispatchers.Default) {
                TripPlanner(ref.network, ref.lineTimes).plan(from, to, clock.nowS)
            }
            minute = requested
            latest.value = Snapshot(ref, from, to, way)
        }
    }

    companion object {
        const val MINUTE_MS = 60_000L
    }
}
