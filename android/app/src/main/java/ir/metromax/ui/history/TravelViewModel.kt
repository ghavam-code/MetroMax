package ir.metromax.ui.history

import android.app.Application
import androidx.lifecycle.viewModelScope
import ir.metromax.data.reference.LegacyBrtIds
import ir.metromax.history.TravelPage
import ir.metromax.model.distanceM
import ir.metromax.ui.MetroViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "My trips": the rides kept on this phone. */
class TravelViewModel(application: Application) : MetroViewModel(application) {
    private val _page = MutableStateFlow<TravelPage?>(null)

    /** Null while being read. */
    val page: StateFlow<TravelPage?> = _page.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val rides = container.history.rides()
            val network = container.reference.catalog().network
            // Years of rides are added up off the main thread.
            _page.value = withContext(Dispatchers.Default) {
                TravelPage.of(rides, System.currentTimeMillis()) { a, b ->
                    val fromId = LegacyBrtIds.currentId(a)
                    val toId = LegacyBrtIds.currentId(b)
                    val from = network.stationById[fromId]
                    val to = network.stationById[toId]
                    if (from?.lat == null || from.lon == null || to?.lat == null || to.lon == null || toId !in network.neighbors[fromId].orEmpty()) null
                    else distanceM(from.lat, from.lon, to.lat, to.lon)
                }
            }
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            container.history.deleteAll()
            _page.value = TravelPage.of(emptyList(), System.currentTimeMillis())
        }
    }
}
