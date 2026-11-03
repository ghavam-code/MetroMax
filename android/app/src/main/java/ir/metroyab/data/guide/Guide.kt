package ir.metroyab.data.guide

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ir.metroyab.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Sights near metro stations, curated from published "Tehran by metro" guides (each place
 * names its source). Bundled in assets/guide/attractions.json; hours change, so the UI
 * says they are indicative.
 */

@Serializable
data class GuideSource(val title: String, val url: String)

@Serializable
data class Attraction(
    /** Station id in the reference DB. */
    val s: Int,
    val n: String,
    val c: String,
    val d: String,
    /** Visiting hours, as published. */
    val h: String? = null,
    /** How to get there from the station. */
    val a: String? = null,
    /** Source keys. */
    val src: String = "",
) {
    val stationId get() = s
    val name get() = n
    val category get() = AttractionCategory.of(c)
}

@Serializable
data class GuideData(val version: Int, val sources: Map<String, GuideSource>, val places: List<Attraction>) {
    val byStation: Map<Int, List<Attraction>> by lazy { places.groupBy { it.s } }
}

/** Category with its 3D icon (Microsoft Fluent Emoji 3D, MIT licence). */
enum class AttractionCategory(val key: String, @param:DrawableRes val icon: Int, @param:StringRes val label: Int) {
    MUSEUM("museum", R.drawable.poi_museum, R.string.cat_museum),
    PALACE("palace", R.drawable.poi_palace, R.string.cat_palace),
    HISTORIC("historic_house", R.drawable.poi_historic_house, R.string.cat_historic),
    RELIGIOUS("religious", R.drawable.poi_religious, R.string.cat_religious),
    BAZAAR("bazaar", R.drawable.poi_bazaar, R.string.cat_bazaar),
    PARK("park", R.drawable.poi_park, R.string.cat_park),
    NATURE("nature", R.drawable.poi_nature, R.string.cat_nature),
    LAKE("lake", R.drawable.poi_lake, R.string.cat_lake),
    ART("art", R.drawable.poi_art, R.string.cat_art),
    THEATER("theater", R.drawable.poi_theater, R.string.cat_theater),
    CINEMA("cinema", R.drawable.poi_cinema, R.string.cat_cinema),
    MUSIC("music", R.drawable.poi_music, R.string.cat_music),
    CULTURE("culture", R.drawable.poi_culture, R.string.cat_culture),
    FUN("fun", R.drawable.poi_fun, R.string.cat_fun),
    WATERPARK("waterpark", R.drawable.poi_waterpark, R.string.cat_waterpark),
    TOWER("tower", R.drawable.poi_tower, R.string.cat_tower),
    BRIDGE("bridge", R.drawable.poi_bridge, R.string.cat_bridge),
    CAFE("cafe", R.drawable.poi_cafe, R.string.cat_cafe),
    MALL("mall", R.drawable.poi_mall, R.string.cat_mall),
    JEWEL("jewel", R.drawable.poi_jewel, R.string.cat_jewel),
    SCIENCE("science", R.drawable.poi_science, R.string.cat_science),
    DOLPHIN("dolphin", R.drawable.poi_dolphin, R.string.cat_dolphin),
    OTHER("other", R.drawable.poi_star, R.string.cat_other);

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: OTHER
    }
}

class GuideRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var cached: GuideData? = null

    suspend fun get(): GuideData = lock.withLock {
        cached ?: withContext(Dispatchers.IO) {
            context.assets.open("guide/attractions.json").bufferedReader().use { json.decodeFromString(GuideData.serializer(), it.readText()) }
        }.also { cached = it }
    }
}
