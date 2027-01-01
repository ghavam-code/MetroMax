package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import ir.metromax.online.BoardEntry
import ir.metromax.ui.profile.LiveStandings
import org.junit.Rule
import org.junit.Test

/** Exercise the nested leaderboard without reading a profile or requesting live scores. */
class LiveStandingsTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun fiveVisibleAndLastPlaceReachable() {
        val entries = (1..100).map { BoardEntry(it, "Player-$it", 1, 100 - it, 1, false) }
        ui.setContent { LazyColumn { item { LiveStandings(entries) } } }
        for (place in 1..5) ui.onNodeWithText("Player-$place").assertIsDisplayed()
        ui.onNodeWithText("Player-6").assertIsNotDisplayed()
        val inner = hasScrollToIndexAction() and hasAnyAncestor(hasScrollToIndexAction())
        ui.onNode(inner).performScrollToIndex(99)
        ui.onNodeWithText("Player-100").assertIsDisplayed()
        ui.onNodeWithText("Player-95").assertIsNotDisplayed()
    }
}
