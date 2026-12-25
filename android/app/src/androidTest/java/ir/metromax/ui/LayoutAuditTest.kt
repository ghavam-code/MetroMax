package ir.metromax.ui

import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import ir.metromax.MetroApp
import ir.metromax.data.reference.MetroCatalog
import ir.metromax.data.settings.ThemeMode
import ir.metromax.engine.Candidate
import ir.metromax.engine.Estimate
import ir.metromax.engine.TransferInstruction
import ir.metromax.history.Collections
import ir.metromax.history.Ride
import ir.metromax.history.StationCollection
import ir.metromax.history.TravelPage
import ir.metromax.history.Visit
import ir.metromax.model.City
import ir.metromax.model.MotionState
import ir.metromax.planner.FavouriteTrip
import ir.metromax.planner.SavedPlace
import ir.metromax.profile.Access
import ir.metromax.profile.Need
import ir.metromax.profile.Profile
import ir.metromax.profile.Ranks
import ir.metromax.profile.access
import ir.metromax.ui.profile.ProfileDashboard
import ir.metromax.ui.profile.ProfileHeader
import ir.metromax.ui.wallet.WalletShortcut
import ir.metromax.tracking.alarm.AlarmKind
import ir.metromax.tracking.contract.TrackingState
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.components.StationSearchDialog
import ir.metromax.ui.components.backgroundguide.BackgroundGuideDialog
import ir.metromax.ui.games.DuelGame
import ir.metromax.ui.games.DuelScreen
import ir.metromax.ui.games.GamesViewModel
import ir.metromax.ui.guide.StoryCard
import ir.metromax.ui.history.TravelContent
import ir.metromax.ui.intro.IntroScreen
import ir.metromax.ui.medals.MedalsContent
import ir.metromax.ui.theme.MetroTheme
import ir.metromax.ui.trip.FavouriteList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Opens every section of the app (under the app's own top bar, as on the phone), a few screens outside the menu
 * and the main dialogs, at small to huge font sizes and on narrow to normal screens. It scrolls through each one and
 * lists every text that does not fit:
 * - CLIP: cut off without an ellipsis (wider or taller than its box);
 * - TRUNC: shortened with "…" (fine for names in lists, not for buttons and menu entries: read these by hand);
 * - OFFSCREEN: past the side of the screen; BELOW: below a screen that cannot scroll; CUT: hidden by a too small parent.
 *
 * The report is `files/audit/report.txt` of the app (adb shell run-as ir.metromax cat files/audit/report.txt),
 * written after every screen; a picture of each screen goes to the app's external files/audit.
 *
 * Instrumentation arguments: `strict=true` fails the test when anything except TRUNC is found;
 * `sections=live,trip` limits the screens; `shots=false` skips the pictures; `cases=2,6` runs some sizes only.
 */
@RunWith(AndroidJUnit4::class)
class LayoutAuditTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private data class Case(val fontScale: Float, val width: Int, val height: Int) {
        override fun toString() = "font${fontScale}_w$width"
    }

    // Smallest and largest font settings phones offer, on a small (320 dp) and a common (411 dp) screen.
    private val cases = listOf(
        Case(0.85f, 411, 800), Case(1.0f, 411, 800), Case(1.3f, 360, 640),
        Case(2.0f, 411, 800), Case(1.0f, 320, 570), Case(1.3f, 320, 570), Case(2.0f, 320, 570),
    )

    /** One screen to check; [shell] = shown under the app's top bar like the menu's sections. */
    private class Screen(val key: String, val shell: Boolean, val content: @Composable () -> Unit)

    private val args = InstrumentationRegistry.getArguments()
    private val targetContext get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = targetContext.applicationContext as MetroApp
    private val reportFile: File by lazy {
        File(targetContext.filesDir, "audit").apply { deleteRecursively(); mkdirs() }
            .resolve("report.txt")
    }
    private val shotDir: File by lazy {
        File(
            targetContext.getExternalFilesDir(null) ?: targetContext.filesDir,
            "audit"
        ).apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun everySectionFitsAtEveryFontSize() {
        val only = args.getString("sections")?.split(',')?.map(String::trim)?.toSet()
        val caseFilter =
            args.getString("cases")?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet()
        val runCases = cases.filterIndexed { i, _ -> caseFilter == null || i in caseFilter }
        val screens = allScreens().filter { only == null || it.key in only }
        val shots = args.getString("shots") != "false"
        val theme = if (args.getString("theme") == "light") ThemeMode.LIGHT else ThemeMode.DARK
        val language =
            if (args.getString("language") == "en") ir.metromax.model.AppLanguage.ENGLISH
            else ir.metromax.model.AppLanguage.PERSIAN
        val previousLanguage = ir.metromax.data.settings.AppLocale.current
        val previousConfirmed = ir.metromax.data.settings.AppLocale.confirmed(targetContext)
        runBlocking {
            val settings = app.container.settings
            settings.migrate()
            settings.setLanguage(language)
        }
        var case by mutableStateOf(runCases.first())
        var current by mutableStateOf(screens.first())
        try {
        rule.setContent {
            key(case, current) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.FontScale(case.fontScale) then
                            DeviceConfigurationOverride.ForcedSize(
                                DpSize(
                                    case.width.dp,
                                    case.height.dp
                                )
                            ),
                ) {
                    val localized = remember(language) {
                        val locale = java.util.Locale.forLanguageTag(language.tag)
                        val config = android.content.res.Configuration(rule.activity.resources.configuration)
                        config.setLocale(locale)
                        config.setLayoutDirection(locale)
                        rule.activity.createConfigurationContext(config)
                    }
                    MetroTheme(theme, language) {
                        CompositionLocalProvider(
                            LocalContext provides localized,
                            LocalConfiguration provides localized.resources.configuration,
                            LocalActivityResultRegistryOwner provides rule.activity,
                            LocalLifecycleOwner provides rule.activity,
                            LocalReducedMotion provides true,
                        ) {
                            Surface(
                                Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                val s = current
                                if (s.shell) {
                                    // As in AppShell: the bar on top (tracking on, Pro, unread: its tallest form), the section below.
                                    Column(Modifier.fillMaxSize()) {
                                        BrandBar(
                                            sectionOf(s.key.substringBefore('_')),
                                            running = true,
                                            pro = true,
                                            unread = true,
                                            onMenu = {})
                                        Box(
                                            Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .testTag(SCREEN)
                                        ) { s.content() }
                                    }
                                } else {
                                    Box(Modifier
                                        .fillMaxSize()
                                        .testTag(SCREEN)) { s.content() }
                                }
                            }
                        }
                    }
                }
            }
        }
        reportFile.writeText("Android ${Build.VERSION.SDK_INT}\n")
        var serious = 0
        for (c in runCases) for (s in screens) {
            case = c
            current = s
            Log.i(TAG, "screen ${s.key} @ $c")
            val found = linkedSetOf<String>()
            runCatching {
                rule.waitForIdle()
                found += audit()
                if (shots) shot("${s.key}_${c}_0")
                found += scrollThrough { page -> if (shots && page < 3) shot("${s.key}_${c}_${page + 1}") }
            }.onFailure {
                found += "ERROR ${it.javaClass.simpleName}: ${
                    it.message?.lineSequence()?.firstOrNull()?.take(160)
                }"
            }
            serious += found.count { !it.startsWith("TRUNC") }
            reportFile.appendText(buildString {
                append("== ${s.key} @ $c (${found.size})\n")
                found.forEach { append("   ").append(it).append('\n') }
            })
        }
        reportFile.appendText("serious=$serious\n")
        if (args.getString("strict") == "true") assertTrue(
            "layout problems: $serious (see files/audit/report.txt)",
            serious == 0
        )
        } finally {
            runBlocking {
                if (previousConfirmed) app.container.settings.setLanguage(previousLanguage)
                else ir.metromax.data.settings.AppLocale.persist(targetContext, previousLanguage, false)
            }
        }
    }

    /** The alarm with a real network: the station sign, and the line card or the passed station. */
    @Composable
    private fun LongRing(kind: AlarmKind, quiz: Boolean) {
        val network = remember { runBlocking { app.container.reference.get().network } }
        val long =
            remember(network) { network.stationById.values.sortedByDescending { it.nameFa.length } }
        val line = network.linesOf(long[0].id).first()
        RingScreen(
            "تعویض خط",
            "متن هشدار",
            quiz = quiz,
            overshoot = if (kind == AlarmKind.DESTINATION) listOf(long[1].id) else emptyList(),
            network = network,
            onDismiss = {},
            destinationId = long[0].id,
            kind = kind,
            stationId = long[0].id,
            transfer = if (kind == AlarmKind.TRANSFER) TransferInstruction(
                long[0].id,
                null,
                line.id,
                null,
                long[2].id,
                null
            ) else null
        )
    }

    /** A game for two, the sudoku already made. */
    @Composable
    private fun DuelDemo(game: DuelGame) {
        val vm =
            remember { GamesViewModel().also { if (game == DuelGame.SUDOKU) it.newSudoku(40) } }
        DuelScreen(game, vm, onClose = {})
    }

    /** "My trips" with a year of rides between the longest station names. */
    @Composable
    private fun TravelDemo() {
        val network = remember { runBlocking { app.container.reference.get().network } }
        val long = remember(network) {
            network.stationById.values.sortedByDescending { it.nameFa.length }.map { it.id }
        }
        val now = remember { System.currentTimeMillis() }
        val rides = remember(network) {
            (0 until 40).map { i ->
                val line = network.lines[i % 4].id
                Ride((0..3).map { k ->
                    Visit(
                        long[(i + k) % 6],
                        now - i * 3_600_000L * 9 + k * 4_000_000L,
                        line
                    )
                })
            }
        }
        TravelContent(
            TravelPage.of(rides, now) { _, _ -> 900.0 },
            { network.stationById[it]?.nameFa },
            { network.lineById[it] },
            onDelete = {})
    }

    private fun demoCollections(catalog: MetroCatalog): Collections {
        val first = StationCollection.of(catalog.network, emptySet())
            .first { catalog.cityOf(it.line.id) == City.TEHRAN }
        return Collections.of(
            catalog,
            first.stationIds.toSet(),
            setOf(first.line.id, "mashhad-1"),
            City.TEHRAN
        )
    }

    @Composable
    private fun MedalsDemo() {
        val catalog = remember { runBlocking { app.container.reference.catalog() } }
        val collections = remember(catalog) { demoCollections(catalog) }
        MedalsContent(
            collections,
            catalog.network.stationById,
            openLine = collections.badges.first()
        )
    }

    /** The saved trips with long names. */
    @Composable
    private fun FavouritesDemo() {
        val place = SavedPlace("فرودگاه مهرآباد ترمینال‌های ۴ و ۶", 35.7, 51.3, 1)
        val network = remember { runBlocking { app.container.reference.get().network } }
        Column(Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)) {
            FavouriteList((1..3).map {
                FavouriteTrip(
                    it.toLong(),
                    "tehran",
                    "خانهٔ مادرم",
                    place,
                    place
                )
            }, full = false, network, {}, {}, {})
        }
    }

    @Composable
    private fun StoryDemo() {
        val book = remember { runBlocking { app.container.stories.get() } }
        Column(Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp)) {
            StoryCard(book.stories.maxByOrNull { it.story.length }!!)
        }
    }

    private fun allScreens(): List<Screen> {
        // Use the same long name and two-digit subscription on both surfaces, without changing the account.
        val passenger = Profile(
            firstName = "امیرحسین", lastName = "شریعتمداری‌نژاد",
            proUntil = System.currentTimeMillis() + java.util.concurrent.TimeUnit.DAYS.toMillis(31)
        ).withServerKyc(1)
        val longText =
            "مترومکس برای این کار باید در پس‌زمینه کار کند؛ اگر گوشی آن را ببندد، رسیدن به ایستگاه مقصد را خبر نمی‌دهد."
        return AppSections.map { s ->
            Screen(s.key, true) {
                val nav = remember { AppNav(s.key) }; s.content(nav)
            }
        } + listOf(
            // The live and trip sections in the middle of a ride, with the longest station names there are.
            Screen("live_riding", true) {
                Riding();
                val nav =
                    remember { AppNav(SectionKeys.LIVE) }; sectionOf(SectionKeys.LIVE).content(nav)
            },
            Screen("trip_riding", true) {
                Riding();
                val nav =
                    remember { AppNav(SectionKeys.TRIP) }; sectionOf(SectionKeys.TRIP).content(nav)
            },
            // A clean emulator opens sign-in. Exercise the dashboard without changing the account.
            Screen("profile_dashboard", true) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProfileHeader(
                        passenger,
                        Ranks.progress(0)
                    ) {}
                    WalletShortcut(onOpen = {})
                    ProfileDashboard({}, {}, {}, {}) {}
                }
            },
            Screen("_menu", false) {
                MenuSheet(
                    AppSections.first(),
                    passenger,
                    admin = true,
                    unread = 12,
                    inboxUnread = 3,
                    access = passenger.access()
                ) {}
            },
            Screen("_locked", true) { LockedSection(Need.PRO_KYC1, Access.NONE) {} },
            Screen("_ring", false) {
                RingScreen(
                    "رسیدید: تجریش",
                    "پیاده شوید؛ مقصد شما همین ایستگاه است.",
                    quiz = false,
                    overshoot = emptyList(),
                    network = null,
                    onDismiss = {})
            },
            Screen("_ring_quiz", false) {
                RingScreen(
                    "رسیدید: تجریش",
                    "پیاده شوید؛ مقصد شما همین ایستگاه است.",
                    quiz = true,
                    overshoot = emptyList(),
                    network = null,
                    onDismiss = {})
            },
            Screen("_ring_transfer", false) { LongRing(AlarmKind.TRANSFER, quiz = false) },
            Screen("_ring_passed_quiz", false) { LongRing(AlarmKind.DESTINATION, quiz = true) },
            Screen("_travel", false) { TravelDemo() },
            Screen("_story", false) { StoryDemo() },
            Screen("_medals", false) { MedalsDemo() },
            Screen("_favourites", false) { FavouritesDemo() },
            Screen("_duel_sudoku", false) { DuelDemo(DuelGame.SUDOKU) },
            Screen("_duel_ttt", false) { DuelDemo(DuelGame.TIC_TAC_TOE) },
            Screen("_duel_morris", false) { DuelDemo(DuelGame.MORRIS) },
            Screen("_duel_reversi", false) { DuelDemo(DuelGame.REVERSI) },
            Screen("_duel_dots", false) { DuelDemo(DuelGame.DOTS) },
            Screen("_expired", false) { ExpiredScreen() },
            Screen("_language", false) { ir.metromax.ui.intro.LanguageScreen(saving = false, error = false) {} },
            Screen("_intro_welcome", false) { IntroScreen(City.TEHRAN, {}, {}, auditPage = 0) },
            Screen("_intro_city", false) { IntroScreen(City.TEHRAN, {}, {}, auditPage = 1) },
            Screen("_intro_tour", false) { IntroScreen(City.TEHRAN, {}, {}, auditPage = 2) },
            Screen("_intro_access", false) { IntroScreen(City.TEHRAN, {}, {}, auditPage = 3) },
            Screen("_intro_ready", false) { IntroScreen(City.TEHRAN, {}, {}, auditPage = 4) },
            Screen("_tampered", false) { ExpiredScreen(tampered = true) },
            Screen("_unsafe", false) { UnsafeDeviceScreen(checking = false) },
            // Dialogs: their own window, measured against it.
            Screen("_dialog_confirm", false) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("لغو سفر به ایستگاه شهید بهشتی؟") },
                    text = { Text(longText) },
                    confirmButton = { TextButton(onClick = {}) { Text("بله، سفر را لغو کن") } },
                    dismissButton = { TextButton(onClick = {}) { Text("نه، ادامه بده") } },
                )
            },
            Screen("_dialog_station", false) {
                val network = remember { runBlocking { app.container.reference.get().network } }
                StationSearchDialog(
                    network,
                    onDismiss = {},
                    onSelect = {},
                    modeFilter = true,
                    pins = network.stationById.keys.take(3),
                    onPinsChange = {})
            },
            Screen("_dialog_background", false) {
                BackgroundGuideDialog(
                    onOpen = {},
                    onDismiss = {})
            },
        )
    }

    /** Scrolls every scrollable area to its end, a screen at a time, checking on the way. */
    private fun scrollThrough(onPage: (Int) -> Unit): List<String> {
        val out = mutableListOf<String>()
        val matcher = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        val count = rule.onAllNodes(matcher, useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false).size
        for (i in 0 until count) {
            for (page in 0 until MAX_PAGES) {
                // Looked up again each time: scrolling a list can add or remove other scrollable areas.
                val node = rule.onAllNodes(matcher, useUnmergedTree = true)
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).getOrNull(i) ?: break
                val range =
                    node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: break
                val before = range.value()
                if (before >= range.maxValue() - 1f) break
                rule.runOnUiThread {
                    node.config[SemanticsActions.ScrollBy].action?.invoke(
                        0f,
                        node.size.height * 0.8f
                    )
                }
                rule.waitForIdle()
                out += audit()
                if (i == 0) onPage(page)
                if (range.value() <= before) break
            }
        }
        return out
    }

    /** A ride in progress at the station with the longest name, between two other long-named ones. */
    private val ridingState: TrackingState by lazy {
        val network = runBlocking { app.container.reference.get().network }
        val longest = network.stationById.values.sortedByDescending { it.nameFa.length }
        val here = longest[0]
        TrackingState(
            running = true, trackingOn = true,
            estimate = Estimate.Empty.copy(
                timeMillis = System.currentTimeMillis(),
                stationId = here.id,
                probability = 0.87,
                previousStationId = longest[1].id,
                nextStationId = longest[2].id,
                candidates = listOf(Candidate(here.id, 0.87), Candidate(longest[1].id, 0.1)),
                motion = MotionState.MOVING,
            ),
        )
    }

    /** Puts [ridingState] in place while on screen (only the shown state; no tracking is started). */
    @Composable
    private fun Riding() {
        DisposableEffect(Unit) {
            app.container.tracking.publish { ridingState }
            onDispose { app.container.tracking.publish { TrackingState() } }
        }
    }

    /** Every text node on screen (and in open dialogs) that does not fit. */
    private fun audit(): List<String> {
        val out = mutableListOf<String>()
        val screenNode = rule.onNodeWithTag(SCREEN, useUnmergedTree = true).fetchSemanticsNode()
        val nodes = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true
        )
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        for (n in nodes) {
            val text = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
                ?: n.config.getOrNull(SemanticsProperties.EditableText)?.text).orEmpty().trim()
            if (text.isEmpty()) continue
            val label = "'${text.replace('\n', ' ').take(60)}'"
            // A dialog is its own window: its texts are measured against that window, the rest against the screen area.
            val top = topOf(n)
            val screen =
                if (top.id == topOf(screenNode).id) screenNode.boundsInRoot else top.boundsInRoot
            val inScroll = scrolls(n)
            overflow(n)?.let { out += "$it $label" }
            val full = Rect(n.positionInRoot, Size(n.size.width.toFloat(), n.size.height.toFloat()))
            if (!inScroll && (full.left < screen.left - 2 || full.right > screen.right + 2)) out += "OFFSCREEN $label"
            if (!inScroll && full.top < screen.bottom && full.bottom > screen.bottom + 2) out += "BELOW $label"
            val shown = n.boundsInRoot
            if (!inScroll && full.top >= screen.top && full.bottom <= screen.bottom &&
                (shown.width < full.width - 2 || shown.height < full.height - 2)
            ) out += "CUT $label"
        }
        return out
    }

    /**
     * TRUNC when the text ends in "…", CLIP when a line is wider than the box or the lines are taller than it.
     * (Compose's own hasVisualOverflow is not used: the layout handed to tests is laid out at the full width.)
     */
    private fun overflow(n: SemanticsNode): String? {
        val results = mutableListOf<TextLayoutResult>()
        runCatching { n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) }
        val layout = results.firstOrNull() ?: return null
        if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) return "TRUNC"
        val boxW = n.size.width.toFloat()
        val boxH = n.size.height.toFloat()
        val widest =
            (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) }
                ?: 0f
        val tall = layout.getLineBottom(layout.lineCount - 1) - layout.getLineTop(0)
        return when {
            widest > boxW + 2 -> "CLIP(width ${widest.toInt()}>${boxW.toInt()})"
            tall > boxH + 2 -> "CLIP(height ${tall.toInt()}>${boxH.toInt()}, ${layout.lineCount} lines)"
            layout.multiParagraph.didExceedMaxLines -> "CLIP(lines)"
            else -> null
        }
    }

    private fun topOf(node: SemanticsNode): SemanticsNode {
        var p = node
        while (true) p = p.parent ?: return p
    }

    private fun scrolls(node: SemanticsNode): Boolean {
        var p = node.parent
        while (p != null) {
            if (p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null ||
                p.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
            ) return true
            p = p.parent
        }
        return false
    }

    private fun shot(name: String) {
        runCatching {
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(shotDir, "$name.png").outputStream()
                .use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private companion object {
        const val TAG = "LayoutAudit"
        const val MAX_PAGES = 12
        const val SCREEN = "audit-screen"
    }
}
