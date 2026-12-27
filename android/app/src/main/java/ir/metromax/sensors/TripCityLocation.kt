package ir.metromax.sensors

import android.content.Context
import android.util.Log
import ir.metromax.model.City
import ir.metromax.model.CityRegions
import ir.metromax.model.GpsFix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.InflaterInputStream

/** Loads city limits once, off the UI thread, for comparing trip and phone locations. */
internal class TripCityLocation(context: Context) {
    private val regions by lazy {
        runCatching {
            CityRegions.read { city ->
                ir.metromax.data.reference.ReferenceAssets.open(context, city.map.bordersAsset).use {
                    InflaterInputStream(it).bufferedReader(Charsets.UTF_8).readText()
                }
            }
        }.onFailure { Log.w("TripCityLocation", "City boundaries unavailable", it) }.getOrNull()
    }

    /** A usable position can identify a city or conclusively fall outside the metro maps. */
    data class Result(val city: City?, val outside: Boolean)

    /** Prefers the latest usable city over a less recent cached position. */
    suspend fun find(fixes: List<GpsFix>, now: Long): Result? = withContext(Dispatchers.Default) {
        if (fixes.isEmpty()) return@withContext null
        val bounds = withContext(Dispatchers.IO) { regions } ?: return@withContext null
        val latest = fixes.filter {
            now - it.timeMillis in 0..ir.metromax.model.RecentFix.MAX_AGE_MS &&
                    it.accuracyM in 0f..ir.metromax.model.RecentFix.MAX_ACCURACY_M
        }.maxWithOrNull(compareBy<GpsFix> { it.timeMillis }.thenByDescending { it.accuracyM })
        latest?.let { Result(bounds.cityAt(it, now), bounds.isOutside(it)) }
    }
}
