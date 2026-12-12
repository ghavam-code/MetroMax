package ir.metromax.ui.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.MetroApp
import ir.metromax.data.settings.ThemeMode
import ir.metromax.engine.Estimate
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.theme.MetroTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * The map's pictures, compared with the ones recorded earlier (the PNGs of `src/androidTest/assets/golden`): a change that
 * should not alter what the map looks like (a refactor of its view state, of the gestures) must pass; one that does
 * alter it fails and writes the new picture and a diff to the app's external files (`files/mapvisual`).
 *
 * Every frame is made static (no trains, no marker, no GPS, no reduced-motion surprises) and is captured until three
 * captures a second apart are identical, because the names and the borders are placed off the main thread.
 *
 * The pictures are valid only for the emulator `MetroMax_API36` (software GPU `swiftshader_indirect`), at this size, and
 * for the data they were recorded with (the test draws the real network: record them again after `update` or
 * `import-neshan`). A missing picture FAILS and writes the new one; `-e update true` records every picture:
 *
 *     am instrument -w -e class ir.metromax.ui.map.MapVisualTest [-e update true] ir.metromax.test/androidx.test.runner.AndroidJUnitRunner
 *     adb pull /sdcard/Android/data/ir.metromax/files/mapvisual  (then copy the PNGs to src/androidTest/assets/golden)
 */
@RunWith(AndroidJUnit4::class)
class MapVisualTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private class Case(
        val name: String,
        val geographic: Boolean,
        val stationOf: ((ir.metromax.model.MetroNetwork) -> Int?)? = null,
        val focus: Boolean = false,
        val way: Boolean = false
    )

    private val cases = listOf(
        Case("geographic_opening", geographic = true),
        Case(
            "geographic_focus_interchange",
            geographic = true,
            stationOf = ::interchange,
            focus = true
        ),
        Case("schematic_opening", geographic = false),
        Case(
            "geographic_way_and_destination",
            geographic = true,
            stationOf = ::interchange,
            focus = true,
            way = true
        ),
    )

    private val args = InstrumentationRegistry.getArguments()
    private val targetContext get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = targetContext.applicationContext as MetroApp
    private val outDir: File by lazy {
        File(
            targetContext.getExternalFilesDir(null) ?: targetContext.filesDir,
            "mapvisual"
        ).apply { mkdirs() }
    }

    @Test
    fun theMapLooksAsRecorded() {
        val update = args.getString("update") == "true"
        val only = args.getString("cases")?.split(',')?.map(String::trim)?.toSet()
        val ref = runBlocking { app.container.reference.get() }
        val network = ref.closed?.let { ref.metro.withClosed(it) } ?: ref.metro
        val closedOnly =
            ref.closed?.stations?.map { it.id }?.filter { ref.metro.stationById[it] == null }
                ?.toSet().orEmpty()
        val closedLines = ref.closed?.lines?.mapTo(HashSet()) { it.id }.orEmpty()
        var current by mutableStateOf(cases.first())
        rule.setContent {
            key(current) {
                val station = current.stationOf?.invoke(network)
                val geometry = androidx.compose.runtime.remember(current) {
                    MapGeometry(
                        network,
                        ref.mapPlane,
                        current.geographic,
                        closedLines,
                        closedOnly
                    )
                }
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.FontScale(1f) then DeviceConfigurationOverride.ForcedSize(
                        DpSize(400.dp, 700.dp)
                    ),
                ) {
                    MetroTheme(ThemeMode.DARK) {
                        CompositionLocalProvider(LocalReducedMotion provides true) {
                            Box(Modifier
                                .fillMaxSize()
                                .testTag(MAP)) {
                                MetroMap(
                                    network = network,
                                    geometry = geometry,
                                    estimate = Estimate.Empty,
                                    riding = false,
                                    destinationId = station.takeIf { current.way },
                                    pathStations = if (current.way) wayAround(
                                        network,
                                        station
                                    ) else emptySet(),
                                    selectedStationId = station.takeIf { current.focus },
                                    onStationTap = {},
                                    modifier = Modifier.fillMaxSize(),
                                    focus = station?.takeIf { current.focus }
                                        ?.let { StationFocus(it, 1L) },
                                )
                            }
                        }
                    }
                }
            }
        }
        val problems = mutableListOf<String>()
        for (case in cases.filter { only == null || it.name in only }) {
            current = case
            rule.waitForIdle()
            val picture = stableCapture(case.name)
            problems += compare(case.name, picture, update)
        }
        assertTrue("the map's pictures differ:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /** The most interchange-rich station with the smallest id: the same one for the same data. */
    private fun interchange(network: ir.metromax.model.MetroNetwork): Int? =
        network.stations.filter { network.linesOf(it.id).size >= 3 }.minByOrNull { it.id }?.id
            ?: network.stations.filter { network.linesOf(it.id).size >= 2 }
                .minByOrNull { it.id }?.id

    /** The stations of the first route through [station], as a planned way. */
    private fun wayAround(network: ir.metromax.model.MetroNetwork, station: Int?): Set<Int> =
        network.routes.firstOrNull { station in it.stationIds }?.stationIds?.toSet().orEmpty()

    /** Captures until three captures about a second apart are identical (names and borders are placed off the main thread). */
    private fun stableCapture(name: String): Bitmap {
        val deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS
        var last: Bitmap? = null
        var same = 0
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(1_000)
            rule.waitForIdle()
            val now = rule.onNodeWithTag(MAP).captureToImage().asAndroidBitmap()
                .copy(Bitmap.Config.ARGB_8888, false)
            if (last != null && last.sameAs(now)) same++ else same = 0
            last = now
            if (same >= 2) return now
        }
        throw AssertionError("the map '$name' never settled within ${SETTLE_TIMEOUT_MS / 1000} s")
    }

    /** What is wrong with [actual] against its recorded picture, or nothing. */
    private fun compare(name: String, actual: Bitmap, update: Boolean): List<String> {
        val actualFile = File(outDir, "$name.png").also { f ->
            f.outputStream().use { actual.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        if (update) return emptyList()
        val recorded = runCatching {
            InstrumentationRegistry.getInstrumentation().context.assets.open("golden/$name.png")
                .use(BitmapFactory::decodeStream)
        }.getOrNull()
            ?: return listOf("$name: no recorded picture (the new one is $actualFile; record with -e update true)")
        if (recorded.width != actual.width || recorded.height != actual.height) {
            return listOf("$name: size ${actual.width}x${actual.height}, recorded ${recorded.width}x${recorded.height}")
        }
        val diff = Bitmap.createBitmap(actual.width, actual.height, Bitmap.Config.ARGB_8888)
        val a = IntArray(actual.width * actual.height).also {
            actual.getPixels(
                it,
                0,
                actual.width,
                0,
                0,
                actual.width,
                actual.height
            )
        }
        val r = IntArray(a.size).also {
            recorded.getPixels(
                it,
                0,
                recorded.width,
                0,
                0,
                recorded.width,
                recorded.height
            )
        }
        var different = 0
        for (i in a.indices) {
            val bad =
                (0..2).any { shift -> abs(((a[i] shr (8 * shift)) and 0xFF) - ((r[i] shr (8 * shift)) and 0xFF)) > CHANNEL_TOLERANCE }
            if (bad) different++
            diff.setPixel(
                i % actual.width,
                i / actual.width,
                if (bad) 0xFFFF0000.toInt() else (a[i] and 0x00FFFFFF) or 0x55000000
            )
        }
        val share = different.toDouble() / a.size
        Log.i(TAG, "$name: ${"%.3f".format(share * 100)} % of the pixels differ")
        if (share <= PIXEL_SHARE_TOLERANCE) return emptyList()
        File(outDir, "${name}_diff.png").outputStream()
            .use { diff.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return listOf("$name: ${"%.2f".format(share * 100)} % of the pixels differ (diff: ${outDir}/${name}_diff.png)")
    }

    private companion object {
        const val TAG = "MapVisualTest"
        const val MAP = "map"
        const val SETTLE_TIMEOUT_MS = 30_000L

        /** A channel may differ by this much (anti-aliasing of the software GPU). */
        const val CHANNEL_TOLERANCE = 8

        /** Share of pixels allowed to differ beyond that. */
        const val PIXEL_SHARE_TOLERANCE = 0.002
    }
}
