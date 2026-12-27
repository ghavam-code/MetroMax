package ir.metromax.data.reference

import android.content.Context
import ir.metromax.model.SearchAliases

/** Bundled former and extra search names; display names stay on the station itself. */
object SearchAliasAsset {
    private const val FILE = "station_search_aliases.csv"

    fun load(context: Context): Map<Int, List<String>> =
        ReferenceAssets.open(context, FILE).bufferedReader().use { SearchAliases.parse(it.readText()) }
}
