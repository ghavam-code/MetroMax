package ir.metromax.data.reference

import android.content.Context

/** Loads the retired-id table once from assets. A missing file leaves ids unchanged. */
object LegacyBrtAsset {
    private const val FILE = "database/brt_legacy_ids.csv"

    fun install(context: Context) {
        val text = runCatching {
            ReferenceAssets.open(context, FILE).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return
        LegacyBrtIds.install(text)
    }
}
