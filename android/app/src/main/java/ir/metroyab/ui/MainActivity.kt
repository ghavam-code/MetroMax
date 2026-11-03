package ir.metroyab.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.settings.ThemeMode
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AccountCircle
import ir.metroyab.ui.wallet.WalletScreen
import androidx.compose.material.icons.filled.RateReview
import ir.metroyab.profile.Invites
import ir.metroyab.ui.feedback.FeedbackScreen
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import ir.metroyab.profile.Avatars
import ir.metroyab.profile.Profile
import ir.metroyab.ui.admin.AdminScreen
import ir.metroyab.ui.chat.ChatScreen
import ir.metroyab.ui.profile.CompetitionScreen
import ir.metroyab.ui.profile.AvatarView
import ir.metroyab.ui.profile.ProBadge
import ir.metroyab.ui.profile.ProfileScreen
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.guide.GuideScreen
import ir.metroyab.ui.live.LiveScreen
import ir.metroyab.ui.settings.SettingsScreen
import ir.metroyab.ui.settings.shareExport
import ir.metroyab.ui.shops.ShopsScreen
import ir.metroyab.ui.survey.SurveyScreen
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.MetroTheme
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.trip.RideAlertStrip
import ir.metroyab.ui.trip.TripScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val mode = runCatching { ThemeMode.valueOf(settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            MetroTheme(mode) { MetroAppUi(vm) }
        }
        readInvite(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readInvite(intent)
    }

    /** metroyab://invite/CODE */
    private fun readInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "metroyab" && uri.host == "invite") {
            uri.lastPathSegment?.takeIf(Invites::isCode)?.let { vm.pendingInvite.value = it.uppercase() }
        }
    }

    override fun onStop() {
        super.onStop()
        vm.applyLauncherIcon()
    }
}

private enum class Tab(val label: Int, val icon: ImageVector, val group: Int) {
    LIVE(R.string.tab_live, Icons.Default.Train, R.string.menu_group_ride),
    TRIP(R.string.tab_trip, Icons.Default.Route, R.string.menu_group_ride),
    GUIDE(R.string.tab_guide, Icons.Default.Explore, R.string.menu_group_city),
    SHOPS(R.string.tab_shops, Icons.Default.Storefront, R.string.menu_group_city),
    PROFILE(R.string.tab_profile, Icons.Default.AccountCircle, R.string.menu_group_people),
    COMPETITION(R.string.tab_competition, Icons.Default.EmojiEvents, R.string.menu_group_people),
    CHAT(R.string.tab_chat, Icons.Default.Forum, R.string.menu_group_people),
    WALLET(R.string.tab_wallet, Icons.Default.AccountBalanceWallet, R.string.menu_group_people),
    SURVEY(R.string.tab_survey, Icons.Default.EditLocationAlt, R.string.menu_group_app),
    FEEDBACK(R.string.tab_feedback, Icons.Default.RateReview, R.string.menu_group_app),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings, R.string.menu_group_app),
    /** Only on admin phones. */
    ADMIN(R.string.tab_admin, Icons.Default.AdminPanelSettings, R.string.menu_group_app),
}

@Composable
private fun MetroAppUi(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.LIVE) }
    val invite by vm.pendingInvite.collectAsStateWithLifecycle()
    LaunchedEffect(invite) { if (invite != null) tab = Tab.PROFILE }
    /** Station the shops section opens on (from a station page of the guide). */
    var shopsStation by rememberSaveable { mutableStateOf<Int?>(null) }
    /** Seller code to pay, handed from a shop or vendor to the wallet. */
    var payTo by rememberSaveable { mutableStateOf<String?>(null) }
    /** The user's own shop, opened from the profile to manage its products. */
    var openShopId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Each section keeps its own state (selections, scroll) while another one is shown.
    val tabStates = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.Exported -> {
                    // showSnackbar suspends until dismissed, so open the share sheet first.
                    shareExport(context, event.file)
                    snackbar.showSnackbar(resources.getString(R.string.settings_export_done, event.file.name))
                }
                UiEvent.NothingToExport -> snackbar.showSnackbar(resources.getString(R.string.settings_export_none))
                is UiEvent.Deleted ->
                    snackbar.showSnackbar(resources.getString(R.string.settings_deleted, persianDigits(event.sessions)))
            }
        }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    val pro = profile.isPro()
    // The menu slides in from the right (the start side in right-to-left). Swiping only
    // closes it: a swipe to open would fight the map's own panning.
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            MenuSheet(tab, tracking.running, profile, admin) { t ->
                tab = t
                scope.launch { drawer.close() }
            }
        },
    ) {
        Scaffold(
            topBar = { BrandBar(tab, running = tracking.running, pro = pro, onMenu = { scope.launch { drawer.open() } }) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
            // What to do now on the ride, whatever screen is open.
            reference?.network?.let { RideAlertStrip(tracking, it) }
            Box(Modifier.weight(1f)) {
                tabStates.SaveableStateProvider(tab.name) {
                    when (tab) {
                        Tab.LIVE -> LiveScreen(vm)
                        Tab.TRIP -> TripScreen(vm)
                        Tab.GUIDE -> GuideScreen(vm, onOpenShops = { shopsStation = it; tab = Tab.SHOPS }, onRoute = { tab = Tab.LIVE })
                        Tab.SHOPS -> ShopsScreen(vm, shopsStation, openShopId, onPay = { payTo = it; tab = Tab.WALLET })
                        Tab.WALLET -> WalletScreen(vm, payTo, onPayToUsed = { payTo = null }, onVerify = { tab = Tab.PROFILE })
                        Tab.PROFILE -> ProfileScreen(vm, onCompetition = { tab = Tab.COMPETITION },
                            onOpenShop = { openShopId = it; tab = Tab.SHOPS })
                        Tab.COMPETITION -> CompetitionScreen(vm)
                        Tab.ADMIN -> AdminScreen(vm)
                        Tab.CHAT -> ChatScreen(vm)
                        Tab.FEEDBACK -> FeedbackScreen(vm)
                        Tab.SURVEY -> SurveyScreen(vm)
                        Tab.SETTINGS -> SettingsScreen(vm)
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MenuSheet(current: Tab, running: Boolean, profile: Profile, admin: Boolean, onSelect: (Tab) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // Brand header, as a station sign.
            Column(Modifier.fillMaxWidth().background(BoardBg).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    if (profile.isPro()) { Spacer(Modifier.width(8.dp)); ProBadge() }
                    Spacer(Modifier.weight(1f))
                    // Me: avatar and name, a tap opens the profile.
                    AvatarView(Avatars.get(profile.avatar), 48.dp, Modifier.clickable { onSelect(Tab.PROFILE) })
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
                if (profile.displayName.isNotEmpty()) Text(profile.displayName, style = MaterialTheme.typography.titleSmall, color = BoardAccent)
                Text(
                    stringResource(if (running) R.string.tracking_on_short else R.string.menu_tagline),
                    style = MaterialTheme.typography.bodySmall, color = if (running) MetroYellow else OnBoardMuted,
                )
            }
            Tab.entries.filter { it != Tab.ADMIN || admin }.groupBy { it.group }.forEach { (group, tabs) ->
                Text(
                    stringResource(group), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
                )
                tabs.forEach { t ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(t.label), style = MaterialTheme.typography.titleSmall) },
                        icon = { Icon(t.icon, null) },
                        selected = t == current,
                        onClick = { onSelect(t) },
                        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The app icon: the metro train, black on signal yellow. */
@Composable
private fun Logo(size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(MetroYellow), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.DirectionsSubway, null, tint = Color.Black, modifier = Modifier.size((size * 0.66f).dp))
    }
}

/** Menu button, logo and the section's name; a live dot while tracking runs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrandBar(tab: Tab, running: Boolean, pro: Boolean, onMenu: () -> Unit) {
    TopAppBar(
        navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, stringResource(R.string.menu_open)) } },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(30)
                Spacer(Modifier.width(10.dp))
                Column {
                    // The Pro mark sits at the top right, by the name (right-to-left start).
                    if (pro) ProBadge(fontSize = 9.sp)
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        actions = {
            if (running) {
                Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFF43A047), CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tracking_on_short), style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}
