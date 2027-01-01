package ir.metromax.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import ir.metromax.ui.chat.RoomPanel
import ir.metromax.ui.chat.RoomSection
import ir.metromax.ui.chat.RoomTabs
import ir.metromax.ui.chat.OnlineDuel
import ir.metromax.ui.chat.roomCompanionMessages
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import ir.metromax.R
import ir.metromax.data.history.HistoryDatabase
import ir.metromax.model.City
import ir.metromax.model.GpsFix
import ir.metromax.model.RecentFix
import ir.metromax.planner.Place
import ir.metromax.session.TripPlaces
import ir.metromax.ui.chat.CompanionDialog
import ir.metromax.ui.chat.CompanionPanel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Exercises the phone UI and migrates an isolated v2 fixture without writing to the passenger's database. */
class LocalCompanionPhoneTest {
    @get:Rule
    val ui = createAndroidComposeRule<ComponentActivity>()

    /** Always start at the first topic without reading or modifying a passenger's cursor. */
    @androidx.compose.runtime.Composable
    private fun fixtureMessages() = roomCompanionMessages("fixture", null,
        androidx.compose.runtime.remember { ir.metromax.ui.chat.ChatViewModel.LocalPage() }, { 0 }, {})

    /** The online lobby does not contact the server until a match is requested. */
    @Test
    fun onlineLobbyKeepsConversationVisible() {
        val ctx = ui.activity
        val lines = ctx.resources.getStringArray(R.array.chat_companion_lines)
        org.junit.Assert.assertTrue(lines.size > 50)
        ui.setContent {
            val messages = fixtureMessages()
            Column {
                RoomTabs(true, true, true, false, {}, {}, {})
                Column(androidx.compose.ui.Modifier.weight(1f)) {
                    RoomPanel(RoomSection.ONLINE) {
                        OnlineDuel("fixture", androidx.lifecycle.viewmodel.compose.viewModel(), true)
                    }
                    messages.takeLast(2).forEach { Text(it.text) }
                }
                Text(ctx.getString(R.string.chat_section_room))
            }
        }
        ui.waitUntil(12_000) { ui.onAllNodesWithText(lines[1]).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(ctx.getString(R.string.duel_online_join)).assertIsDisplayed()
        ui.onNodeWithText(lines[0]).assertIsDisplayed()
        ui.onNodeWithText(lines[1]).assertIsDisplayed()
    }

    @Test
    fun localChatAndGameRunWithoutTransport() {
        val ctx = ui.activity
        ui.setContent {
            val selected = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<Int?>(null)
            }
            fixtureMessages().forEach {
                androidx.compose.material3.Text(it.text)
            }
            CompanionPanel(2) { selected.value = it }
            selected.value?.let {
                CompanionDialog(
                    ctx.getString(it),
                    canPlay = true
                ) { selected.value = null }
            }
        }
        ui.waitUntil(5000) {
            ui.onAllNodesWithText(ctx.resources.getStringArray(R.array.chat_companion_lines).first()).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText(ctx.getString(R.string.bot_ava)).performClick()
        ui.onAllNodesWithText("·")[0].performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("○").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(ctx.getString(R.string.common_cancel)).performClick()
        ui.onNodeWithText(ctx.getString(R.string.bot_radin)).assertExists()
    }

    @Test
    fun menuKeepsWhyUnderWatchAndFeedbackUnderSettings() {
        val sections = AppSections.filter { it.inMenu }
        assertEquals(
            "why_metromax",
            sections[sections.indexOfFirst { it.key == "watch_guide" } + 1].key)
        assertEquals(
            SectionKeys.FEEDBACK,
            sections[sections.indexOfFirst { it.key == SectionKeys.SETTINGS } + 1].key)
        assertEquals("why_metromax", sectionOf(SectionKeys.ABOUT).parent)
        org.junit.Assert.assertTrue(sections.none { it.key == SectionKeys.ABOUT })
        ui.setContent { WhyMetroMax {} }
        ui.onNodeWithText(ui.activity.getString(R.string.why_sleep_body)).assertExists()
        ui.onNodeWithText(ui.activity.getString(R.string.why_guide_body)).assertExists()
    }

    @Test
    fun automaticFavouriteResolvesAgainAndManualOriginWins() {
        val selection = TripPlaces(destination = Place("end", 35.6, 51.4))
        fun resolve(lat: Double, accuracy: Float, time: Long, allowed: Boolean = true): Place? {
            val fix = GpsFix(time, lat, 51.4, accuracy).takeIf { allowed }
            return fix?.takeIf { RecentFix.usableOrigin(it, City.TEHRAN.map, 200000) }
                ?.let { Place("GPS", it.lat, it.lon) }
        }

        val a = resolve(35.6, 99f, 200000)
        val b = resolve(35.7, 99f, 200000)
        assertNotNull(a)
        assertNotEquals(selection.planningOrigin(a), selection.planningOrigin(b))
        assertEquals(a, selection.copy(origin = a).planningOrigin(b))
        assertNull(selection.origin)
        for (acc in listOf(100f, 150f, 199f)) assertNotNull(resolve(35.7, acc, 200000))
        for (acc in listOf(200f, 201f)) assertNull(resolve(35.7, acc, 200000))
        assertNull(resolve(35.7, 99f, 1))
        assertNull(resolve(35.7, 99f, 200000, false))
    }

    @Test
    fun v2FixedFavouriteAndNewAutomaticFavouriteSurviveReopen() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val name = "favourite-test-" + UUID.randomUUID()
        val schema = inst.context.assets.open("ir.metromax.data.history.HistoryDatabase/2.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val file = ctx.getDatabasePath(name)
        try {
            android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun ddl(sql: String) =
                        db.execSQL(sql.replace("${'$'}{TABLE_NAME}", table.getString("tableName")))
                    ddl(table.getString("createSql"))
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) ddl(
                        indices.getJSONObject(j).getString("createSql")
                    )
                }
                db.execSQL("INSERT INTO favourite_trip VALUES(1,'tehran','home','fixed',35.6,51.4,NULL,'end',35.7,51.4,NULL)")
                db.version = 2
            }
            fun open() = Room.databaseBuilder(ctx, HistoryDatabase::class.java, name).build()
            val db = open()
            try {
                val dao = db.userState()
                val old = dao.favouritesNow().single()
                assertEquals("fixed", old.originName)
                dao.addFavourites(
                    listOf(
                        old.copy(
                            id = 2,
                            originName = null,
                            originLat = null,
                            originLon = null
                        )
                    )
                )
            } finally {
                db.close()
            }
            val reopened = open()
            try {
                assertNull(reopened.userState().favouritesNow().last().originLat)
            } finally {
                reopened.close()
            }
        } finally {
            ctx.deleteDatabase(name)
        }
    }
}
