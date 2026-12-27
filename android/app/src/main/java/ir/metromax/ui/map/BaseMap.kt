package ir.metromax.ui.map

import ir.metromax.data.reference.ReferenceAssets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import ir.metromax.model.City
import ir.metromax.model.CityMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.zip.InflaterInputStream
import kotlin.math.floor

/** A place name on the city map (a district, a town); [kind] 0 = city ... 4 = quarter.
 * [nameEn] is empty when OSM had no Latin label; English then falls back to [name]. */
class MapPlace(val kind: Int, val x: Float, val y: Float, val name: String, val nameEn: String = "") {
    fun shown(english: Boolean): String =
        if (english && nameEn.isNotBlank()) nameEn else name
}

/**
 * The map under the metro: the city's roads in four layers (main roads first, then ever smaller
 * ones) and the names of its districts, read from the city's file ([CityMap.roadsAsset]; tools: fetch-basemap --city).
 * Coordinates are metres on the plane of [MapGeometry]. Each layer is cut into square cells, so a
 * zoomed-in view draws only what is on screen, and the small streets only when zoomed in.
 */
class BaseMap(val layers: List<Layer>, val places: List<MapPlace>) {

    class Layer(val cells: Map<Long, FloatArray>)

    private val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val poolLock = Any()
    private var bufA: Bitmap? = null
    private var bufB: Bitmap? = null
    private var imgA: ImageBitmap? = null
    private var imgB: ImageBitmap? = null
    private var drawIntoA = true

    /**
     * Draws the layers that matter at [scale] (pixels per metre) into the world rectangle [view],
     * on the canvas already translated and scaled to the world. Widths and colours per layer.
     */
    private fun draw(
        canvas: Canvas,
        scale: Float,
        view: Rect,
        widthsPx: List<Float>,
        colors: List<Int>
    ) {
        for ((i, layer) in layers.withIndex()) {
            if (scale < MIN_SCALE[i]) break
            paint.color = colors[i]
            // A stroke thinner than a pixel is hair-line: keep it at one device pixel.
            paint.strokeWidth = maxOf(widthsPx[i], 1f) / scale
            for (cx in cellOf(view.left)..cellOf(view.right)) {
                for (cy in cellOf(view.top)..cellOf(view.bottom)) {
                    layer.cells[key(cx, cy)]?.let { canvas.drawLines(it, paint) }
                }
            }
        }
    }

    /**
     * Draws the roads once into a picture a little larger than the screen (off the main thread),
     * so panning and zooming only move that picture: tens of thousands of line segments were
     * re-issued every frame (150 ms a frame, Nov 2026); a picture costs a frame nothing. When the
     * view settles, a new, sharp picture is drawn.
     */
    suspend fun render(
        scale: Float,
        origin: Offset,
        size: Size,
        widthsPx: List<Float>,
        colors: List<Int>,
        visible: RenderedBase? = null,
    ): RenderedBase =
        withContext(Dispatchers.Default) {
            val margin = size.width * MARGIN
            val q = QUALITY
            val width = ((size.width + 2 * margin) * q).toInt().coerceAtLeast(1)
            val height = ((size.height + 2 * margin) * q).toInt().coerceAtLeast(1)
            synchronized(poolLock) {
                // A cancelled render can advance the pool cursor without publishing its result.
                if (visible != null) drawIntoA = visible.image !== imgA
                val bitmap = obtainBuffer(width, height)
                val image = if (bitmap === bufA) imgA else imgB
                bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                val canvas = Canvas(bitmap)
                canvas.scale(q, q)
                canvas.translate(margin + origin.x, margin + origin.y)
                canvas.scale(scale, scale)
                val view = Rect(
                    (-margin - origin.x) / scale, (-margin - origin.y) / scale,
                    (size.width + margin - origin.x) / scale, (size.height + margin - origin.y) / scale
                )
                draw(canvas, scale, view, widthsPx, colors)
                bitmap.prepareToDraw()
                RenderedBase(image ?: bitmap.asImageBitmap(), scale, origin, margin, q, bitmap)
            }
        }

    /** Two reused pictures: a pan that redraws the roads must not upload a new GPU texture each time. */
    private fun obtainBuffer(width: Int, height: Int): Bitmap {
        fun ready(current: Bitmap?): Bitmap? =
            current?.takeIf { !it.isRecycled && it.width == width && it.height == height }
        if (ready(bufA) == null || ready(bufB) == null) {
            releasePicturesLocked()
            bufA = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bufB = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            imgA = bufA!!.asImageBitmap()
            imgB = bufB!!.asImageBitmap()
            drawIntoA = true
        }
        val bitmap = if (drawIntoA) bufA!! else bufB!!
        drawIntoA = !drawIntoA
        return bitmap
    }

    /** Drops the reused street pictures when the city layer is switched off. */
    fun releasePictures() {
        synchronized(poolLock) { releasePicturesLocked() }
    }

    private fun releasePicturesLocked() {
        // A display list may still own the old pixels after a resize. Let Android retire them.
        bufA = null
        bufB = null
        imgA = null
        imgB = null
        drawIntoA = true
    }

    /** A drawn picture of the roads and the scale and screen position of the world origin it was drawn at. */
    class RenderedBase(
        val image: ImageBitmap,
        val scale: Float,
        val origin: Offset,
        val margin: Float,
        val quality: Float,
        private val bitmap: Bitmap? = null,
    ) {
        /** The pool owns the pixels; a single picture is not recycled while the other buffer may still draw. */
        fun release() {
            // Kept so callers can drop a cancelled picture without freeing the reused buffers.
        }
    }

    companion object {
        /** Pixels per metre from which a layer is drawn: main roads always, small streets deep in. */
        val MIN_SCALE = floatArrayOf(0f, 0.012f, 0.03f, 0.08f)
        const val CELL_M = 2_000f

        /** The picture reaches this far past the screen (fraction of its width) so a pan shows no gap. */
        private const val MARGIN = 0.35f

        /** Drawn at this fraction of the screen's resolution: the roads are faint, thin lines. */
        private const val QUALITY = 0.8f

        fun cellOf(v: Float): Int = floor(v / CELL_M).toInt()
        fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) xor (cy.toLong() and 0xFFFFFFFFL)

        /** Reads the packed file (see tools/metro_tools/basemap.py for the format). */
        fun load(context: Context, city: City, placesOnly: Boolean = false): BaseMap? = try {
            ReferenceAssets.open(context, city.map.roadsAsset).use { raw ->
                DataInputStream(
                    BufferedInputStream(
                        InflaterInputStream(raw),
                        1 shl 16
                    )
                ).use { inp -> read(inp, placesOnly) }
            }
        } catch (e: IOException) {
            android.util.Log.w("BaseMap", "Could not read city map", e)
            null
        }

        private fun readVarint(inp: DataInputStream): Long {
            var shift = 0
            var result = 0L
            while (true) {
                val b = inp.readUnsignedByte()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return (result ushr 1) xor -(result and 1)          // zigzag
        }

        private fun readIntLE(inp: DataInputStream): Int = Integer.reverseBytes(inp.readInt())

        /** Optional English labels after the Persian places. Older MBM1 files end here. */
        private fun readEnglish(inp: DataInputStream, placeCount: Int): List<String> = try {
            val count = readIntLE(inp)
            if (count != placeCount) List(placeCount) { "" }
            else List(count) {
                val len = inp.readUnsignedByte()
                ByteArray(len).also { inp.readFully(it) }.toString(Charsets.UTF_8)
            }
        } catch (_: IOException) {
            List(placeCount) { "" }
        }

        private fun read(inp: DataInputStream, placesOnly: Boolean): BaseMap {
            val magic = ByteArray(4).also { inp.readFully(it) }
            check(String(magic) == "MBM1") { "not a map file" }
            val layerCount = inp.readUnsignedByte()
            val layers = List(layerCount) {
                val polylines = readIntLE(inp)
                val cells = HashMap<Long, FloatList>()
                repeat(polylines) road@{
                    val n = readVarint(inp).toInt()
                    // Search only needs the final labels. Skip road coordinates without allocating line geometry.
                    if (placesOnly) {
                        repeat(n) { readVarint(inp); readVarint(inp) }
                        return@road
                    }
                    var x = 0L
                    var y = 0L
                    var px = 0f
                    var py = 0f
                    for (k in 0 until n) {
                        x += readVarint(inp)
                        y += readVarint(inp)
                        val fx = x / 10f
                        val fy = y / 10f
                        if (k > 0) {
                            // The segment belongs to the cell of its middle.
                            val cell = cells.getOrPut(
                                key(
                                    cellOf((fx + px) / 2),
                                    cellOf((fy + py) / 2)
                                )
                            ) { FloatList() }
                            cell.add(px); cell.add(py); cell.add(fx); cell.add(fy)
                        }
                        px = fx
                        py = fy
                    }
                }
                Layer(cells.mapValues { it.value.toArray() })
            }
            val placeCount = readIntLE(inp)
            val packed = List(placeCount) {
                val kind = inp.readUnsignedByte()
                val x = readIntLE(inp)
                val y = readIntLE(inp)
                val len = inp.readUnsignedByte()
                val name = ByteArray(len).also { inp.readFully(it) }.toString(Charsets.UTF_8)
                MapPlace(kind, x.toFloat(), y.toFloat(), name)
            }
            val english = readEnglish(inp, placeCount)
            val places = packed.mapIndexed { i, place ->
                MapPlace(place.kind, place.x, place.y, place.name, english[i])
            }
            return BaseMap(layers, places)
        }
    }
}

/** The city map, read once off the main thread; null until then (and where the file is absent). */
@Composable
fun rememberBaseMap(city: City, enabled: Boolean = true): State<BaseMap?> {
    val context = LocalContext.current.applicationContext
    // Recreate the displayed state on city changes while keeping at most one parsed map in the shared cache.
    return key(city, enabled) {
        produceState(cachedBaseMap?.takeIf { enabled && it.first == city }?.second, context) {
            if (enabled) {
                val map = value ?: withContext(Dispatchers.IO) { BaseMap.load(context, city) }
                if (map != null) cachedBaseMap = city to map
                value = map
            } else {
                if (cachedBaseMap?.first == city) cachedBaseMap = null
                value = null
            }
        }
    }
}

private var cachedBaseMap: Pair<City, BaseMap>? = null

/** A growing float array (a boxed list of a million segments would cost tens of megabytes). */
private class FloatList {
    private var data = FloatArray(64)
    private var size = 0
    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    fun toArray(): FloatArray = data.copyOf(size)
}
