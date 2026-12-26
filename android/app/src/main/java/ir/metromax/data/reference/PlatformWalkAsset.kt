package ir.metromax.data.reference

import android.content.Context
import ir.metromax.planner.PlatformWalks

/** Bundled reviewed metro–BRT walks; unreviewed nearby stops stay out of the planner. */
object PlatformWalkAsset {
    private const val FILE = "database/brt_transfers.csv"

    fun load(context: Context) {
        PlatformWalks.install(context.assets.open(FILE).bufferedReader().use { it.readText() })
    }
}
