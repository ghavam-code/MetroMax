package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.data.settings.AppSettings
import ir.metromax.data.settings.ThemeMode
import ir.metromax.online.ReferenceIssue
import ir.metromax.ui.live.MapStationSearch
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

/** Covers the two entry points without registering a test account or changing the phone's settings. */
class LiveSearchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** A failed first request should leave a reachable retry and replace the old error. */
    @Test fun activationRetriesInPlace() {
        var first = true
        rule.setContent {
            MetroTheme(ThemeMode.LIGHT) {
                ReferenceActivation {
                    if (first) {
                        first = false
                        ReferenceIssue.NETWORK
                    } else ReferenceIssue.UNAVAILABLE
                }
            }
        }
        rule.onNodeWithText(rule.activity.getString(R.string.settings_reference_network)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.settings_reference_retry)).performScrollTo().performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.settings_reference_unavailable)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.settings_reference_network)).assertDoesNotExist()
    }

    /** Check actual results for the metro platform and the bus stop used in the transfer. */
    @Test fun searchShowsTheActualLine() {
        val app = rule.activity.application as MetroApp
        val ref = runBlocking { app.container.reference.get() }
        var guideRequests = 0
        rule.setContent {
            MetroTheme(ThemeMode.DARK) {
                MapStationSearch(
                    ref.network, ref.mapPlane, null, AppSettings(),
                    onGuideNeeded = { guideRequests++ },
                ) {}
            }
        }
        val input = rule.onNode(hasSetTextAction())
        input.performClick()
        val list = hasScrollToIndexAction()
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodes(list).fetchSemanticsNodes().isNotEmpty() }
        val count = ref.network.stations.filterNot { it.id in ref.network.passOnly }
            .distinctBy { ir.metromax.model.BrtPlatforms.logical(it.id) }.size
        val stop = ref.network.stationById.getValue(105407)
        for (name in listOf(stop.nameFa, stop.nameEn)) {
            check(ref.network.stopSearch(name).filter { it.id == 105407 || it.id == 105409 } == listOf(stop))
        }
        rule.onNode(list).performScrollToIndex(count - 1)
        val transfer = ref.network.stations.first { it.nameFa == "دروازه شمیران" }
        rule.runOnIdle { check(guideRequests == 0) }
        input.performTextReplacement(transfer.nameFa)
        val lines = ref.network.linesOf(transfer.id)
        check(lines.size > 1)
        for (line in lines) {
            val label = rule.activity.getString(R.string.mode_metro_line, persianDigits(line.ref))
            rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        }
        for (id in listOf(BASIJ, MAHALLATI)) {
            val station = ref.network.stationById.getValue(id)
            val line = ref.network.linesOf(id).first()
            val bus = ref.network.isBrtStation(id)
            val label = rule.activity.getString(
                if (bus) R.string.mode_brt_line else R.string.mode_metro_line,
                persianDigits(if (bus) line.ref.filter(Char::isDigit) else line.ref)
            )
            input.performTextReplacement(station.nameFa)
            rule.waitUntil(TIMEOUT_MS) {
                rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
            }
        }
        rule.runOnIdle { check(guideRequests == 1) }
    }

    private companion object {
        const val BASIJ = 142
        const val MAHALLATI = 105429
        const val TIMEOUT_MS = 15_000L
    }
}
