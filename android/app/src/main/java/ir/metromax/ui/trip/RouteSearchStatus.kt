package ir.metromax.ui.trip

import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.ui.MainViewModel
import ir.metromax.ui.components.Banner
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay

internal const val ROUTE_SEARCH_TIMEOUT_MS = 300_000L
internal const val INITIAL_SEARCH_MS = 60_000L
private const val SECOND_MS = 1_000L

/** Both tabs display the same search deadline and cancel action. */
@Composable
internal fun RouteSearchStatus(vm: MainViewModel) {
    val started by vm.routeSearchStarted.collectAsStateWithLifecycle()
    val expired by vm.routeSearchExpired.collectAsStateWithLifecycle()
    val start = started
    if (start != null) {
        val now by produceState(SystemClock.elapsedRealtime(), start) {
            while (true) {
                value = SystemClock.elapsedRealtime()
                delay(SECOND_MS)
            }
        }
        val remaining = (start + ROUTE_SEARCH_TIMEOUT_MS - now).coerceAtLeast(0)
        val seconds = ((remaining + SECOND_MS - 1) / SECOND_MS).toInt()
        Banner(if (now - start >= INITIAL_SEARCH_MS) stringResource(R.string.trip_search_signal)
            else pluralStringResource(R.plurals.trip_search_remaining, seconds, persianDigits(seconds))) {
            TextButton(onClick = vm::cancelRouteSearch) { Text(stringResource(R.string.common_cancel)) }
        }
    } else if (expired) {
        Banner(stringResource(R.string.trip_search_expired))
    }
}
