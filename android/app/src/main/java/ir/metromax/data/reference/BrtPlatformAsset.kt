package ir.metromax.data.reference

import android.content.Context
import ir.metromax.model.BrtPlatforms

/** Loads the confirmed physical-to-logical BRT map once; the planner and trip tracker share it. */
object BrtPlatformAsset {
    private const val FILE = "database/brt_platforms.csv"

    fun load(context: Context) {
        val text = ReferenceAssets.open(context, FILE).bufferedReader().use { it.readText() }
        BrtPlatforms.install(parse(text))
    }

    fun parse(text: String): Map<Int, Int> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return emptyMap()
        val header = lines.first().removePrefix("\uFEFF").split(',').map { it.trim() }
        val platform = header.indexOf("platform_id")
        val logical = header.indexOf("logical_id")
        require(platform >= 0 && logical >= 0) { "brt_platforms.csv needs platform_id,logical_id" }
        return lines.drop(1).associate { line ->
            val cells = line.split(',')
            cells[platform].toInt() to cells[logical].toInt()
        }
    }
}
