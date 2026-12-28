package ir.metromax.ui.trip

import ir.metromax.data.reference.ReferenceData
import ir.metromax.planner.Place
import ir.metromax.planner.PlannedWay
import ir.metromax.planner.RouteAlternatives
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ir.metromax.data.settings.AppLocale
import ir.metromax.model.AppLanguage
import ir.metromax.model.TransitMode

/** A single preview survives tab disposal. A different station pair never inherits the old itinerary. */
internal class MixedPreview(private val scope: CoroutineScope) {
    class Snapshot(
        val ref: ReferenceData, val from: Place, val to: Place, val way: PlannedWay?,
        val metro: PlannedWay? = null, val bus: PlannedWay? = null,
        val language: AppLanguage = AppLocale.current,
        val alternative: ir.metromax.planner.PlatformOption? = null,
    ) {
        fun matches(data: ReferenceData, origin: Place, destination: Place) =
            ref === data && from == origin && to == destination &&
                language == AppLocale.current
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
            val snapshot = withContext(Dispatchers.Default) {
                val routes = RouteAlternatives(
                    ref.network, ref.lineTimes, AppLocale.current,
                    AppLocale.unknownStation,
                )
                val metro = routes.only(from, to, clock.nowS, TransitMode.METRO)
                val bus = routes.only(from, to, clock.nowS, TransitMode.BRT)
                val best = routes.preferred(from, to, clock.nowS, metro)
                Snapshot(
                    ref, from, to, best, metro, bus, AppLocale.current,
                    routes.otherPlatform(from, to, clock.nowS, best),
                )
            }
            minute = requested
            latest.value = snapshot
        }
    }

    companion object {
        const val MINUTE_MS = 60_000L
    }
}
