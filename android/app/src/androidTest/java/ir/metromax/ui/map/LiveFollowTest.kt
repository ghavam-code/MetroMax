package ir.metromax.ui.map

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

/** Exercise real gestures with a reference station so no device location or permissions are needed. */
class LiveFollowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** A second gesture restarts the delay and an explicit opt-out survives the same delay. */
    @Test fun followResumesAfterTheLastTouch() {
        val app = rule.activity.application as MetroApp
        val ref = runBlocking { app.container.reference.get() }
        val geometry = MapGeometry(ref.metro, ref.mapPlane, geographic = true)
        val view = MapViewState()
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MetroMap(
                        ref.metro, geometry, Estimate.Empty, false, null, emptySet(), null, {},
                        modifier = Modifier.fillMaxSize().testTag(MAP),
                        gpsPoint = geometry.points.values.first(),
                        cameraFix = GpsFix(
                            System.currentTimeMillis(), 35.7, 51.4, 12f,
                            elapsedNanos = SystemClock.elapsedRealtimeNanos(),
                        ),
                        geographicStyle = false, viewState = view
                    )
                }
            }
        }
        val map = rule.onNodeWithTag(MAP)
        map.performTouchInput { swipeLeft() }
        rule.runOnIdle { assertTrue(view.followEnabled && !view.follow) }
        rule.mainClock.advanceTimeBy(HALF_DELAY)
        map.performTouchInput { swipeRight() }
        rule.mainClock.advanceTimeBy(HALF_DELAY)
        rule.runOnIdle { assertFalse(view.follow) }
        rule.mainClock.advanceTimeBy(HALF_DELAY + SETTLE)
        rule.runOnIdle { assertTrue(view.follow) }
        rule.onNodeWithContentDescription(app.getString(R.string.map_layers)).performClick()
        rule.onNodeWithText(app.getString(R.string.map_toggle_style)).assertExists()
        rule.mainClock.advanceTimeBy(BUTTONS_FOLD_MS + SETTLE)
        rule.onNodeWithText(app.getString(R.string.map_toggle_style)).assertDoesNotExist()
        rule.onNodeWithContentDescription(app.getString(R.string.map_layers)).performClick()
        rule.onNodeWithText(app.getString(R.string.map_follow)).performClick()
        rule.mainClock.advanceTimeBy(FOLLOW_IDLE_MS + SETTLE)
        rule.runOnIdle { assertFalse(view.followEnabled || view.follow) }
    }

    private companion object {
        const val MAP = "live-follow"
        const val HALF_DELAY = FOLLOW_IDLE_MS / 2
        const val SETTLE = 500L
    }
}
