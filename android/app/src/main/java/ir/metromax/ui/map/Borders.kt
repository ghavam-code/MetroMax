package ir.metromax.ui.map

import ir.metromax.data.reference.ReferenceAssets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import ir.metromax.model.City
import ir.metromax.model.CityMap
import ir.metromax.model.MapPlane
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.zip.InflaterInputStream

/** One border: a province's or a city's, as a path in the map's world (metres, see [MapPlane]). */
class Border(val province: Boolean, val name: String, val path: Path) {
    val bounds = path.getBounds()
}

/**
 * The borders of the city's map ([CityMap.bordersAsset], made by `fetch-boundaries --city`): for Tehran its and
 * Alborz's provinces and towns, elsewhere the city's own. Small (some 20 KB), so it is always loaded and always drawn.
 */
class Borders(val items: List<Border>) {
    /** The extent of everything drawn here: how far the map may be panned. Null without any border. */
    val bounds: Rect? = items.map { it.bounds }.reduceOrNull(::unionOf)

    companion object {
        /** Reads and projects the border asset on the same plane as the tracks. */
        fun load(context: Context, plane: MapPlane): Borders? = runCatching {
            val city = plane.city
            val shown = city.map.bordersShown
            val text = ReferenceAssets.open(context, city.map.bordersAsset)
                .use { InflaterInputStream(it).readBytes() }.decodeToString()
            val root = Json.parseToJsonElement(text).jsonObject
            Borders(root["items"]!!.jsonArray.map { item ->
                val o: JsonObject = item.jsonObject
                val path = Path()
                for (way in o["w"]!!.jsonArray) {
                    val v: JsonArray = way.jsonArray
                    var la = v[0].jsonPrimitive.int
                    var lo = v[1].jsonPrimitive.int
                    var p = plane.project(la / 1e5, lo / 1e5)
                    path.moveTo(p.x, p.y)
                    var i = 2
                    while (i + 1 < v.size) {
                        la += v[i].jsonPrimitive.int
                        lo += v[i + 1].jsonPrimitive.int
                        p = plane.project(la / 1e5, lo / 1e5)
                        path.lineTo(p.x, p.y)
                        i += 2
                    }
                }
                Border(
                    o["k"]!!.jsonPrimitive.content == "province",
                    o["n"]!!.jsonPrimitive.content,
                    path
                )
            }.filter { shown.isEmpty() || it.name in shown })
        }.getOrNull()
    }
}

private var cachedBorders: Pair<City, Borders>? = null

/** Loads only this plane's borders, starting with an empty layer if the city changes. */
@Composable
fun rememberBorders(plane: MapPlane): State<Borders?> {
    val context = LocalContext.current.applicationContext
    val city = plane.city
    return key(city) {
        produceState(cachedBorders?.takeIf { it.first == city }?.second, context) {
            val borders = value ?: withContext(Dispatchers.IO) { Borders.load(context, plane) }
            if (borders != null) cachedBorders = city to borders
            value = borders
        }
    }
}
