package ir.metroyab.ui.map

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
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

/** One border: a province's or a city's, as a path in the map's world (metres, see [MapGeometry.project]). */
class Border(val province: Boolean, val name: String, val path: Path)

/**
 * The borders of Tehran and Alborz provinces and of their cities (assets/map/boundaries.bin, made by
 * `fetch-boundaries`). Small (some 20 KB), so it is always loaded and always drawn.
 */
class Borders(val items: List<Border>) {
    companion object {
        fun load(context: Context): Borders? = runCatching {
            val text = context.assets.open("map/boundaries.bin").use { InflaterInputStream(it).readBytes() }.decodeToString()
            val root = Json.parseToJsonElement(text).jsonObject
            Borders(root["items"]!!.jsonArray.map { item ->
                val o: JsonObject = item.jsonObject
                val path = Path()
                for (way in o["w"]!!.jsonArray) {
                    val v: JsonArray = way.jsonArray
                    var la = v[0].jsonPrimitive.int
                    var lo = v[1].jsonPrimitive.int
                    var p = MapGeometry.project(la / 1e5, lo / 1e5)
                    path.moveTo(p.x, p.y)
                    var i = 2
                    while (i + 1 < v.size) {
                        la += v[i].jsonPrimitive.int
                        lo += v[i + 1].jsonPrimitive.int
                        p = MapGeometry.project(la / 1e5, lo / 1e5)
                        path.lineTo(p.x, p.y)
                        i += 2
                    }
                }
                Border(o["k"]!!.jsonPrimitive.content == "province", o["n"]!!.jsonPrimitive.content, path)
            })
        }.getOrNull()
    }
}

private var cachedBorders: Borders? = null

@Composable
fun rememberBorders(): State<Borders?> {
    val context = LocalContext.current.applicationContext
    return produceState<Borders?>(initialValue = cachedBorders, context) {
        if (cachedBorders == null) cachedBorders = withContext(Dispatchers.IO) { Borders.load(context) }
        value = cachedBorders
    }
}
