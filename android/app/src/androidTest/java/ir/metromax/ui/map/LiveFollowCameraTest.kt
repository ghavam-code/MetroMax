package ir.metromax.ui.map

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.engine.Estimate
import ir.metromax.model.GpsFix
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.theme.MetroTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** Follow camera uses the orange fix only while FollowFix says it is fresh; otherwise the yellow marker. */
class LiveFollowCameraTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun freshOrangeWinsThenStaleOrangeFallsBackToYellow() {
        val app = rule.activity.application as MetroApp
        val ref = runBlocking { app.container.reference.get() }
        val geometry = MapGeometry(ref.network, ref.mapPlane, geographic = true)
        val yellow = geometry.points.getValue(YELLOW)
        val orange = geometry.points.getValue(ORANGE)
        val view = MapViewState()
        var cameraFix by mutableStateOf(freshFix())
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MetroMap(
                        ref.network, geometry, Estimate.Empty.copy(stationId = YELLOW), false, null,
                        emptySet(), null, {},
                        modifier = Modifier.fillMaxSize().testTag(MAP),
                        gpsPoint = orange,
                        cameraFix = cameraFix,
                        geographicStyle = true,
                        viewState = view,
                    )
                }
            }
        }
        rule.waitForIdle()
        val orangeCamera = snapshot(view)
        val orangeWorld = worldAtAnchor(orangeCamera, view)
        assertTrue(distance(orangeWorld, orange) < distance(orangeWorld, yellow))

        cameraFix = staleFix()
        rule.waitForIdle()
        val yellowCamera = snapshot(view)
        val yellowWorld = worldAtAnchor(yellowCamera, view)
        assertTrue(distance(yellowWorld, yellow) < distance(yellowWorld, orange))
    }

    @Test fun turningFollowOffKeepsTheCameraWhenTheFixChanges() {
        val app = rule.activity.application as MetroApp
        val ref = runBlocking { app.container.reference.get() }
        val geometry = MapGeometry(ref.network, ref.mapPlane, geographic = true)
        val view = MapViewState()
        var cameraFix by mutableStateOf(freshFix())
        var orange by mutableStateOf(geometry.points.getValue(ORANGE))
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MetroMap(
                        ref.network, geometry, Estimate.Empty.copy(stationId = YELLOW), false, null,
                        emptySet(), null, {},
                        modifier = Modifier.fillMaxSize().testTag(MAP),
                        gpsPoint = orange,
                        cameraFix = cameraFix,
                        geographicStyle = true,
                        viewState = view,
                    )
                }
            }
        }
        rule.waitForIdle()
        snapshot(view)
        openFollow()
        rule.onNodeWithText(app.getString(R.string.map_follow)).performClick()
        rule.waitForIdle()
        val held = view.offset
        orange = geometry.points.getValue(5063)
        cameraFix = freshFix()
        rule.waitForIdle()
        assertFalse(view.follow)
        assertTrue(hypot(view.offset.x - held.x, view.offset.y - held.y) < 2f)
    }

    private fun snapshot(view: MapViewState): Offset {
        openFollow()
        val follow = rule.activity.getString(R.string.map_follow)
        if (view.followEnabled) {
            rule.onNodeWithText(follow).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText(follow).performClick()
        rule.waitForIdle()
        var offset = Offset.Zero
        rule.runOnIdle { offset = view.offset }
        return offset
    }

    private fun openFollow() {
        val follow = rule.activity.getString(R.string.map_follow)
        if (rule.onAllNodes(hasText(follow)).fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.map_layers)).performClick()
            rule.waitForIdle()
        }
    }

    private fun freshFix() = GpsFix(
        System.currentTimeMillis(), 35.6, 51.4, 12f,
        elapsedNanos = SystemClock.elapsedRealtimeNanos(),
    )

    private fun staleFix() = GpsFix(
        System.currentTimeMillis() - 16_000, 35.6, 51.4, 12f,
        elapsedNanos = SystemClock.elapsedRealtimeNanos() - 16_000_000_000L,
    )

    private fun worldAtAnchor(camera: Offset, view: MapViewState) = Offset(
        (view.size.width / 2f - camera.x) / view.scale,
        (view.size.height * FOLLOW_ANCHOR_Y - camera.y) / view.scale,
    )

    private fun distance(a: Offset, b: Offset) = hypot(a.x - b.x, a.y - b.y)

    private companion object {
        const val MAP = "live-follow-camera"
        const val YELLOW = 101
        const val ORANGE = 5064
    }
}
