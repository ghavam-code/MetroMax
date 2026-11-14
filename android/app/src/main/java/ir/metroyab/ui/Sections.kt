package ir.metroyab.ui

import ir.metroyab.BuildConfig
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Train
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metroyab.R
import ir.metroyab.profile.AccessLevel
import ir.metroyab.ui.admin.AdminScreen
import ir.metroyab.ui.chat.ChatScreen
import ir.metroyab.ui.feedback.FeedbackScreen
import ir.metroyab.ui.guide.GuideScreen
import ir.metroyab.ui.inbox.InboxScreen
import ir.metroyab.ui.live.LiveScreen
import ir.metroyab.ui.missions.MissionsScreen
import ir.metroyab.ui.profile.CompetitionScreen
import ir.metroyab.ui.profile.ProfileScreen
import ir.metroyab.ui.settings.SettingsScreen
import ir.metroyab.ui.shops.ShopsScreen
import ir.metroyab.ui.survey.SurveyScreen
import ir.metroyab.ui.trip.TripScreen
import ir.metroyab.ui.wallet.WalletScreen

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
    /** The lowest role that may open it (the menu shows it locked below that). */
    val minLevel: AccessLevel = AccessLevel.NORMAL,
    val content: @Composable (AppNav) -> Unit,
)

/** Which section is open, and the few values one section hands to another. */
@Stable
class AppNav(current: String) {
    var current by mutableStateOf(current)
        private set
    /** Station the shops section opens on (from a station page of the guide). */
    var shopsStation by mutableStateOf<Int?>(null)
    /** Seller code to pay, handed from a shop or vendor to the wallet. */
    var payTo by mutableStateOf<String?>(null)
    /** The user's own shop, opened from the profile to manage its products. */
    var openShopId by mutableStateOf<Long?>(null)

    fun go(key: String) { current = key }

    companion object {
        val Saver: Saver<AppNav, Any> = listSaver(
            save = { listOf(it.current, it.shopsStation, it.payTo, it.openShopId) },
            restore = {
                AppNav(it[0] as String).apply {
                    shopsStation = it[1] as Int?
                    payTo = it[2] as String?
                    openShopId = it[3] as Long?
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
    const val SURVEY = "survey"
    const val FEEDBACK = "feedback"
    const val SETTINGS = "settings"
    const val ADMIN = "admin"
}

/**
 * Every section, in menu order. Adding or removing a section is one entry here (plus its
 * screen and view model in their own package); nothing else in the app lists them.
 */
val AppSections: List<Section> = with(SectionKeys) {
    listOf(
        Section(LIVE, R.string.tab_live, Icons.Default.Train, MenuGroup.RIDE, minLevel = AccessLevel.PRO) { nav -> LiveScreen(viewModel(), onOpenTrip = { nav.go(TRIP) }) },
        Section(TRIP, R.string.tab_trip, Icons.Default.Route, MenuGroup.RIDE) { TripScreen(viewModel()) },
        Section(GUIDE, R.string.tab_guide, Icons.Default.Explore, MenuGroup.CITY, minLevel = AccessLevel.PRO) { nav ->
            GuideScreen(viewModel(), onOpenShops = { nav.shopsStation = it; nav.go(SHOPS) }, onRoute = { nav.go(LIVE) })
        },
        Section(SHOPS, R.string.tab_shops, Icons.Default.Storefront, MenuGroup.CITY) { nav ->
            ShopsScreen(viewModel(), nav.shopsStation, nav.openShopId, onPay = { nav.payTo = it; nav.go(WALLET) })
        },
        Section(PROFILE, R.string.tab_profile, Icons.Default.AccountCircle, MenuGroup.PEOPLE) { nav ->
            ProfileScreen(viewModel(), onCompetition = { nav.go(COMPETITION) }, onOpenShop = { nav.openShopId = it; nav.go(SHOPS) })
        },
        Section(INBOX, R.string.tab_inbox, Icons.Default.Notifications, MenuGroup.PEOPLE) { InboxScreen(viewModel()) },
        Section(COMPETITION, R.string.tab_competition, Icons.Default.EmojiEvents, MenuGroup.PEOPLE) { CompetitionScreen(viewModel()) },
        Section(MISSIONS, R.string.tab_missions, Icons.Default.Flag, MenuGroup.PEOPLE) { MissionsScreen(viewModel()) },
        Section(CHAT, R.string.tab_chat, Icons.Default.Forum, MenuGroup.PEOPLE) { ChatScreen(viewModel()) },
        Section(WALLET, R.string.tab_wallet, Icons.Default.AccountBalanceWallet, MenuGroup.PEOPLE, minLevel = AccessLevel.PRO_KYC1) { nav ->
            WalletScreen(viewModel(), nav.payTo, onPayToUsed = { nav.payTo = null }, onVerify = { nav.go(PROFILE) })
        },
        Section(SURVEY, R.string.tab_survey, Icons.Default.EditLocationAlt, MenuGroup.APP) { SurveyScreen(viewModel()) },
        Section(FEEDBACK, R.string.tab_feedback, Icons.Default.RateReview, MenuGroup.APP) { FeedbackScreen(viewModel()) },
        Section(SETTINGS, R.string.tab_settings, Icons.Default.Settings, MenuGroup.APP) { SettingsScreen(viewModel()) },
        Section(ADMIN, R.string.tab_admin, Icons.Default.AdminPanelSettings, MenuGroup.APP, adminOnly = true) { AdminScreen(viewModel()) },
    ).filter { BuildConfig.DATA_COLLECTION || it.key !in setOf(SURVEY, ADMIN) } // the published version has neither
}

fun sectionOf(key: String): Section = AppSections.firstOrNull { it.key == key } ?: AppSections.first()
