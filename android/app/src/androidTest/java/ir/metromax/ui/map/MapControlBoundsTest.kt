package ir.metromax.ui.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import ir.metromax.MetroApp
import ir.metromax.data.settings.ThemeMode
import ir.metromax.engine.Estimate
import ir.metromax.model.AppLanguage
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.theme.MetroTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The real zoom rail sits on the start edge: left in English, right in Persian. */
class MapControlBoundsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun persianZoomRailSitsOnTheRight() {
        showMap(AppLanguage.PERSIAN)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val zoom = zoomBounds()
        val mid = (root.left + root.right) / 2
        assertTrue(zoom.left > mid)
        assertTrue(zoom.bottom <= root.bottom + 1.dp)
    }

    @Test
    fun englishZoomRailSitsOnTheLeft() {
        showMap(AppLanguage.ENGLISH)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val zoom = zoomBounds()
        val mid = (root.left + root.right) / 2
        assertTrue(zoom.right < mid)
        assertTrue(zoom.bottom <= root.bottom + 1.dp)
    }

    private fun showMap(language: AppLanguage) {
        val app = rule.activity.application as MetroApp
        val ref = runBlocking { app.container.reference.get() }
        val geometry = MapGeometry(ref.metro, ref.mapPlane, geographic = true)
        rule.setContent {
            MetroTheme(ThemeMode.DARK, language) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MetroMap(
                        ref.metro, geometry, Estimate.Empty, false, null, emptySet(), null, {},
                        modifier = Modifier.fillMaxSize().testTag("map-controls"),
                        geographicStyle = false,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun zoomBounds() = try {
        rule.onNodeWithContentDescription("بزرگ‌نمایی نقشه").getUnclippedBoundsInRoot()
    } catch (_: AssertionError) {
        rule.onNodeWithContentDescription("Zoom in on the map").getUnclippedBoundsInRoot()
    }
}
