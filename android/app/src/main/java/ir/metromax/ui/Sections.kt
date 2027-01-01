package ir.metromax.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.admin.createAdminFeatures
import ir.metromax.profile.Need
import ir.metromax.ui.about.AboutScreen
import ir.metromax.ui.chat.ChatScreen
import ir.metromax.ui.feedback.FeedbackScreen
import ir.metromax.ui.guide.GuideScreen
import ir.metromax.ui.history.TravelScreen
import ir.metromax.ui.inbox.InboxScreen
import ir.metromax.ui.live.LiveScreen
import ir.metromax.ui.medals.MedalsScreen
import ir.metromax.ui.missions.MissionsScreen
import ir.metromax.ui.profile.CompetitionScreen
import ir.metromax.ui.profile.ProfileScreen
import ir.metromax.ui.settings.SettingsScreen
import ir.metromax.ui.shops.ShopsScreen
import ir.metromax.ui.trip.TripScreen
import ir.metromax.ui.wallet.WalletScreen

/** The menu's headings, in menu order. */
enum class MenuGroup(@StringRes val label: Int) {
    RIDE(R.string.menu_group_ride),
    CITY(R.string.menu_group_city),
    PEOPLE(R.string.menu_group_people),
    APP(R.string.menu_group_app),
}

/**
 * One section of the app: its menu entry and its screen. The screen gets its own view
 * model through `viewModel()`, created the first time the section opens.
 */
class Section(
    val key: String,
    @StringRes val label: Int,
    val icon: ImageVector,
    val group: MenuGroup,
    /** Shown only on admin phones. */
    val adminOnly: Boolean = false,
    /** What it asks for (the menu shows it locked without that). */
    val need: Need = Need.NONE,
    /** Listed in the menu; false: opened from elsewhere (the profile, the bell in the menu's header). */
    val inMenu: Boolean = true,
    /** Back goes here (the section it was opened from) instead of the home section. */
    val parent: String? = null,
    val content: @Composable (AppNav) -> Unit,
)

/** Which section is open, and the few values one section hands to another. */
@Stable
class AppNav(current: String) {
    var current by mutableStateOf(current)
        private set

    /** Station the shops section opens on (from a station page of the guide). */
    var shopsStation by mutableStateOf<Int?>(null)

    /** One-shot entry from the travel shortcut. Do not reopen an old room after process death. */
    var requestedRoom by mutableStateOf<ir.metromax.chat.ChatRoom?>(null)

    /** Seller code to pay, handed from a shop or vendor to the wallet. */
    var payTo by mutableStateOf<String?>(null)

    /** The user's own shop, opened from the profile to manage its products. */
    var openShopId by mutableStateOf<Long?>(null)

    /** The section the app opens on (set by the shell: it depends on the access). */
    var home: String = SectionKeys.TRIP

    private var trail by mutableStateOf(emptyList<String>())
    val atMenuRoot get() = trail.isEmpty()

    /** Explicit home and changes of entitlement must not return to a restricted section. */
    fun goHome() {
        trail = emptyList()
        current = home
    }

    /** A drawer destination starts its own trail. Only nested pages return to their caller. */
    fun chooseMenu(key: String) {
        trail = emptyList()
        current = key
    }

    /** Save actual visits, including the caller of a nested page opened from multiple sections. */
    fun go(key: String) {
        if (key == current) return
        trail = (trail + current).takeLast(HISTORY_LIMIT)
        current = key
    }

    /** Pop without pushing the page we just left. At the root the shell opens the menu. */
    fun back(): Boolean {
        val target = trail.lastOrNull() ?: return false
        trail = trail.dropLast(1)
        current = target
        return true
    }

    companion object {
        private const val HISTORY_LIMIT = 40
        val Saver: Saver<AppNav, Any> = listSaver(
            save = { listOf(it.current, it.shopsStation, it.payTo, it.openShopId) + it.trail },
            restore = {
                AppNav(it[0] as String).apply {
                    shopsStation = it[1] as Int?
                    payTo = it[2] as String?
                    openShopId = it[3] as Long?
                    trail = it.drop(4).filterIsInstance<String>().takeLast(HISTORY_LIMIT)
                }
            },
        )
    }
}

object SectionKeys {
    const val LIVE = "live"
    const val TRIP = "trip"
    const val GUIDE = "guide"
    const val SHOPS = "shops"
    const val PROFILE = "profile"
    const val COMPETITION = "competition"
    const val MISSIONS = "missions"
    const val INBOX = "inbox"
    const val CHAT = "chat"
    const val WALLET = "wallet"
    const val TRAVEL = "travel"
    const val MEDALS = "medals"
    const val SURVEY = "survey"
    const val FEEDBACK = "feedback"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val ADMIN = "admin"
}

/** Maps a page to the same policy that protects its menu entry and restored or direct navigation. */
internal val Section.feature: ir.metromax.profile.Feature
    get() = when (key) {
        "chat" -> ir.metromax.profile.Feature.CHAT_VIEW
        "travel" -> ir.metromax.profile.Feature.TRAVEL_ANALYSIS
        "watch_guide" -> ir.metromax.profile.Feature.SETTINGS
        "diagnostics" -> ir.metromax.profile.Feature.SETTINGS
        else -> ir.metromax.profile.Feature.valueOf(key.uppercase(java.util.Locale.ROOT))
    }

/** Core sections in menu order; the active edition supplies its optional sections. */
private val CoreSections: List<Section> = with(SectionKeys) {
    listOf(
        Section(
            LIVE,
            R.string.tab_live,
            Icons.Default.Train,
            MenuGroup.RIDE,
            need = Need.PRO
        ) { nav -> LiveScreen(viewModel(), onOpenTrip = { nav.go(TRIP) }) },
        Section(TRIP, R.string.tab_trip, Icons.Default.Route, MenuGroup.RIDE) { nav ->
            TripScreen(
                viewModel(),
                onOpenLive = { nav.go(LIVE) })
        },
        Section(GUIDE, R.string.tab_guide, Icons.Default.Explore, MenuGroup.CITY) { nav ->
            GuideScreen(
                viewModel(),
                onOpenShops = { nav.openShopId = null; nav.shopsStation = it; nav.go(SHOPS) },
                onRoute = { nav.go(LIVE) },
                onPlanTrip = { nav.go(TRIP) })
        },
        Section(SHOPS, R.string.tab_shops, Icons.Default.Storefront, MenuGroup.CITY) { nav ->
            ShopsScreen(
                viewModel(),
                nav.shopsStation,
                nav.openShopId,
                onPay = { nav.payTo = it; nav.go(WALLET) })
        },
        Section(
            PROFILE,
            R.string.tab_profile,
            Icons.Default.AccountCircle,
            MenuGroup.PEOPLE
        ) { nav ->
            ProfileScreen(
                viewModel(),
                onCompetition = { nav.go(COMPETITION) },
                onWallet = { nav.go(WALLET) },
                onOpenShop = { nav.shopsStation = null; nav.openShopId = it; nav.go(SHOPS) },
                onTravel = { nav.go(TRAVEL) },
                onMedals = { nav.go(MEDALS) })
        },
        Section(
            MEDALS,
            R.string.tab_medals,
            Icons.Default.WorkspacePremium,
            MenuGroup.PEOPLE,
            inMenu = false,
            parent = PROFILE
        ) {
            MedalsScreen(viewModel())
        },
        // The person's own rides, opened from the profile.
        Section(
            TRAVEL,
            R.string.tab_travel,
            Icons.Default.Insights,
            MenuGroup.PEOPLE,
            need = Need.PRO,
            inMenu = false,
            parent = PROFILE
        ) {
            TravelScreen(viewModel())
        },
        // The bell in the menu's header opens the notifications; the profile opens the competition and the wallet.
        Section(
            INBOX,
            R.string.tab_inbox,
            Icons.Default.Notifications,
            MenuGroup.PEOPLE,
            inMenu = false
        ) { InboxScreen(viewModel()) },
        Section(
            COMPETITION,
            R.string.tab_competition,
            Icons.Default.EmojiEvents,
            MenuGroup.PEOPLE,
            inMenu = false,
            parent = PROFILE
        ) {
            CompetitionScreen(viewModel())
        },
        Section(
            MISSIONS,
            R.string.tab_missions,
            Icons.Default.Flag,
            MenuGroup.PEOPLE
        ) { MissionsScreen(viewModel()) },
        Section(CHAT, R.string.tab_chat, Icons.Default.Forum, MenuGroup.PEOPLE) { nav ->
            ChatScreen(viewModel(), nav.requestedRoom) { nav.requestedRoom = null }
        },
        Section(
            WALLET,
            R.string.tab_wallet,
            Icons.Default.AccountBalanceWallet,
            MenuGroup.PEOPLE,
            need = Need.KYC1,
            inMenu = false,
            parent = PROFILE
        ) { nav ->
            WalletScreen(
                viewModel(),
                nav.payTo,
                onPayToUsed = { nav.payTo = null },
                onVerify = { nav.go(PROFILE) })
        },
        // A new city opens on the live section (owner, Nov 2026).
        Section(
            SETTINGS,
            R.string.tab_settings,
            Icons.Default.Settings,
            MenuGroup.APP
        ) { nav -> SettingsScreen(viewModel(), onCityChanged = { nav.go(LIVE) }) },
        Section(
            FEEDBACK,
            R.string.tab_feedback,
            Icons.Default.RateReview,
            MenuGroup.APP
        ) { FeedbackScreen(viewModel()) },
        Section("watch_guide", R.string.watch_menu, Icons.Default.Watch, MenuGroup.APP) {
            ir.metromax.ui.settings.WatchGuideScreen()
        },
        Section("why_metromax", R.string.why_title, Icons.Default.Info, MenuGroup.APP) { nav ->
            WhyMetroMax { nav.go(ABOUT) }
        },
        Section(ABOUT, R.string.tab_about, Icons.Default.Info, MenuGroup.APP,
            inMenu = false, parent = "why_metromax") { nav ->
            AboutScreen(
                onEnter = nav::goHome
            )
        },
    )
}

val AppSections: List<Section> = CoreSections + createAdminFeatures().sections()

fun sectionOf(key: String): Section =
    AppSections.firstOrNull { it.key == key } ?: AppSections.first()
