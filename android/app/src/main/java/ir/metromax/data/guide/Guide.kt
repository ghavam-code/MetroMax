package ir.metromax.data.guide

import ir.metromax.data.reference.ReferenceAssets

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ir.metromax.R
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
    val nEn: String = "",
    val dEn: String = "",
    val hEn: String? = null,
    val aEn: String? = null,
    /** Straight-line metres from the assigned station; not a walking route. */
    val m: Int? = null,
    /** Closer BRT platform when the logical station has two. */
    val p: Int? = null,
    /** Source Poi id, kept so a second import cannot duplicate the row. */
    val poi: Int? = null,
    /** Source coordinates of a new Poi; absent on the original guide rows. */
    val lat: Double? = null,
    val lon: Double? = null,
) {
    val stationId get() = s
    val name get() = n
    val category get() = AttractionCategory.of(c)
}

/** A service at a station (owner's workbook, Nov 2026): [k] = "wc" (toilet) or "bike" (bike parking), [t] where. */
@Serializable
data class Facility(val s: Int, val k: String, val t: String = "", val tEn: String = "")

/** The services the guide can filter stations by. */
enum class FacilityKind(val key: String) { WC("wc"), BIKE("bike") }

@Serializable
data class GuideData(
    val version: Int,
    val sources: Map<String, GuideSource>,
    val places: List<Attraction>,
    val facilities: List<Facility> = emptyList(),
    /** Physical BRT platform id -> confirmed logical station id. */
    val brtLogical: Map<String, Int> = emptyMap(),
) {
    val byStation: Map<Int, List<Attraction>> by lazy { places.groupBy { it.s } }
    val facilitiesOf: Map<Int, List<Facility>> by lazy { facilities.groupBy { it.s } }

    /** The guide page of a BRT platform is its confirmed logical station; other ids stay themselves. */
    fun logicalOf(stationId: Int): Int = brtLogical[stationId.toString()] ?: stationId

    /** Physical platforms of a logical BRT stop; other ids stay themselves. */
    fun platformsOf(stationId: Int): List<Int> {
        val logical = logicalOf(stationId)
        val ids = brtLogical.filterValues { it == logical }.keys.map { it.toInt() }.sorted()
        return ids.ifEmpty { listOf(stationId) }
    }

    /** An explicit platform stays; a logical stop keeps its representative id for planning to expand. */
    fun routeStation(open: Int): Int = if (open != logicalOf(open)) open else logicalOf(open)

    fun choiceOf(open: Int): ir.metromax.model.PlaceKind =
        if (open != logicalOf(open)) ir.metromax.model.PlaceKind.PLATFORM
        else if (platformsOf(open).size > 1) ir.metromax.model.PlaceKind.LOGICAL
        else if (brtLogical.containsKey(open.toString()) || open in brtLogical.values) {
            ir.metromax.model.PlaceKind.PLATFORM
        } else {
            ir.metromax.model.PlaceKind.STATION
        }

    fun placesOf(stationId: Int): List<Attraction> = byStation[logicalOf(stationId)].orEmpty()

    /** Stations that have [kind]. */
    fun stationsWith(kind: FacilityKind): Set<Int> =
        facilities.filter { it.k == kind.key }.mapTo(HashSet()) { it.s }
}

/** Category with its 3D icon (Microsoft Fluent Emoji 3D, MIT licence). */
enum class AttractionCategory(
    val key: String,
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int
) {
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
    MUSIC("music", R.drawable.poi_music, R.string.cat_music),
    CULTURE("culture", R.drawable.poi_culture, R.string.cat_culture),
    FUN("fun", R.drawable.poi_fun, R.string.cat_fun),
    WATERPARK("waterpark", R.drawable.poi_waterpark, R.string.cat_waterpark),
    TOWER("tower", R.drawable.poi_tower, R.string.cat_tower),
    BRIDGE("bridge", R.drawable.poi_bridge, R.string.cat_bridge),
    CAFE("cafe", R.drawable.poi_cafe, R.string.cat_cafe),
    MALL("mall", R.drawable.poi_mall, R.string.cat_mall),
    SCIENCE("science", R.drawable.poi_science, R.string.cat_science),
    DOLPHIN("dolphin", R.drawable.poi_dolphin, R.string.cat_dolphin),

    // Places of every kind on the metro's posters (owner, Nov 2026), each with its own icon.
    HOSPITAL("hospital", R.drawable.poi_hospital, R.string.cat_hospital),
    OFFICE("office", R.drawable.poi_office, R.string.cat_office),
    SCHOOL("school", R.drawable.poi_school, R.string.cat_school),
    SPORT("sport", R.drawable.poi_sport, R.string.cat_sport),
    SOCIAL("social", R.drawable.poi_social, R.string.cat_social),
    EMBASSY("embassy", R.drawable.poi_embassy, R.string.cat_embassy),
    PUBLIC("public", R.drawable.poi_public, R.string.cat_public),
    COURT("court", R.drawable.poi_court, R.string.cat_court),
    BANK("bank", R.drawable.poi_bank, R.string.cat_bank),
    MEDIA("media", R.drawable.poi_media, R.string.cat_media),
    HOTEL("hotel", R.drawable.poi_hotel, R.string.cat_hotel),
    OTHER("other", R.drawable.poi_star, R.string.cat_other);

    companion object {
        /** Merged categories (owner, Nov 2026): jewels are museums, cinema goes with theatre. */
        private val MERGED = mapOf("jewel" to "museum", "cinema" to "theater")

        fun of(key: String): AttractionCategory =
            (MERGED[key] ?: key).let { k -> entries.firstOrNull { it.key == k } } ?: OTHER
    }
}

class GuideRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var cached: GuideData? = null

    /** Reopening a station after process death needs only its indexed places and facilities. */
    suspend fun station(id: Int): GuideData {
        if (ir.metromax.BuildConfig.DEBUG) return get()
        return lock.withLock {
            cached ?: withContext(Dispatchers.IO) {
                ir.metromax.data.reference.OfflineSet.open(context, "guide/attractions.json", id).bufferedReader()
                    .use { json.decodeFromString(GuideData.serializer(), it.readText()) }
            }
        }
    }

    suspend fun get(): GuideData = lock.withLock {
        cached ?: withContext(Dispatchers.IO) {
            ReferenceAssets.open(context, "guide/attractions.json").bufferedReader()
                .use { json.decodeFromString(GuideData.serializer(), it.readText()) }
        }.also { cached = it }
    }
}
