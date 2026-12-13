package ir.metromax.ui.map

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Ordered like the four road layers in BaseMap, from highways to local streets. */
internal val DayRoads = listOf(Color.White, Color(0xE6FFFFFF), Color(0xB3FFFFFF), Color(0x88FFFFFF))
internal val NightRoads =
    listOf(Color(0xFF375E83), Color(0xFF2C5075), Color(0xFF234263), Color(0xFF1A3656))
internal val DayCity = Color(0xFFDCEBF7)
internal val NightCity = Color(0xFF08172A)
internal const val MAP_ZOOM_STEP = 1.6f
internal const val TRACK_EDGE = 1.4f
internal const val NIGHT_THRESHOLD = 0.5f

/** Sizes, scales and thresholds of the map, in one place (world units are metres of the schematic grid). */
internal val GPS_COLOR = Color(0xFFFF6D00)   // orange: the GPS, apart from "you are here"
internal val MARKER_DOT = 9.dp
internal val HALO_GROW = 22.dp
internal const val HALO_REST = 0.35f
internal const val DETAIL_DISTANCE_M = 1_000f  // full-size dots once one hop spans 40 dp
internal val UNDER_CONSTRUCTION = Color(0xFF7B2D4E)  // dark ring, as on the official map
internal const val WORLD_NAME_HEIGHT = 300f    // station-name line height in world units (0.3 hop)
internal const val NAME_GAP = 175f             // station centre -> name, world units
internal const val TRANSFER_NAME_GAP = 255f
internal const val DOT_OBSTACLE = 130f         // station dot size the names keep clear of
internal val COMFORT_NAME_HEIGHT =
    12.dp       // zoom target when the user switches names on; trains and signs full size here
internal const val FOLLOW_IDLE_MS = 10_000L
internal const val FOLLOW_ZOOM = 5f

/** While following the person, their marker sits two thirds down the screen (the upper part shows the way ahead). */
internal const val FOLLOW_ANCHOR_Y = 2f / 3f

/** City map scales, pixels per metre: the opening view, the zoom that follows the user, the deepest zoom. */
internal const val BUTTONS_FOLD_MS = 10_000L

// Opening view of each city: CityMap.startStationId / startScale (Tehran: Hazrat Vali-e Asr Square at 0.0263 px/m, the
// widest zoom that still shows lines 2, 3, 4, 6, 7 on a 720 px screen).
internal const val GEO_FOLLOW_SCALE = 0.12f
internal const val GEO_MAX_SCALE = 8f
internal const val METRO_NAME_BOOST = 1.15f

/** City map: names smaller; BRT names smaller still. */
internal const val GEO_NAME_SIZE = 0.9f
internal const val BRT_NAME_SIZE = 0.85f

/** Pixels per metre from which a place name shows: city, town, district, neighbourhood, quarter. */
internal val PLACE_MIN_SCALE = floatArrayOf(0.002f, 0.006f, 0.02f, 0.05f, 0.05f)
internal const val PULSE_AFTER_ARRIVAL_MS = 15_000L
internal const val BRT_WIDTH = 0.55f           // BRT corridors: thinner than metro tracks
internal const val OWN_TRAIN_SNAP = 600f       // world units (0.6 hop): train and user "agree"

/** The marks on the map beat once in this long and rest in between. */
internal const val PULSE_EVERY_MS = 3_600L
