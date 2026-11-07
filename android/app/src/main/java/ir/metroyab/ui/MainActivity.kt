package ir.metroyab.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import ir.metroyab.BuildExpiry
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
import androidx.compose.material.icons.filled.Menu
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.data.settings.ThemeMode
import androidx.compose.foundation.clickable
import ir.metroyab.profile.Invites
import androidx.compose.ui.unit.sp
import ir.metroyab.profile.Avatars
import ir.metroyab.profile.Profile
import ir.metroyab.ui.profile.AvatarView
import ir.metroyab.ui.profile.ProBadge
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.settings.shareExport
import ir.metroyab.ui.theme.MetroTheme
import ir.metroyab.ui.components.ProvideReducedMotion
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.trip.RideAlertStrip
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A ride still being tracked when the trial ends is stopped.
        if (BuildExpiry.expired(this)) vm.stopTracking()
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
            // Trial over: nothing but the update notice (checked at every start).
            val expired = remember { BuildExpiry.expired(this@MainActivity) }
            MetroTheme(mode) {
                if (expired) ExpiredScreen() else ProvideReducedMotion(settings.lowPower) { MetroAppUi(vm) }
            }
        }
        readInvite(intent)
        // The intent that started the activity is read once, not again after a rotation.
        if (savedInstanceState == null) readPlace(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readInvite(intent)
        readPlace(intent)
    }

    /** A place another app opened or shared with us (map links, geo: points, shared text). */
    private fun readPlace(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme != "metroyab" }?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        vm.offerLink(text)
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

@Composable
private fun MetroAppUi(vm: MainViewModel) {
    val nav = rememberSaveable(saver = AppNav.Saver) { AppNav(SectionKeys.LIVE) }
    val invite by vm.pendingInvite.collectAsStateWithLifecycle()
    // First time the app opens: the few accesses it needs, one by one, each with its reason.
    val firstGate = ir.metroyab.ui.components.rememberPermissionGate()
    val firstContext = LocalContext.current
    LaunchedEffect(Unit) {
        val prefs = firstContext.getSharedPreferences("permission_offers", android.content.Context.MODE_PRIVATE)
        if (!prefs.getBoolean("first_run_done", false)) {
            prefs.edit().putBoolean("first_run_done", true).apply()
            firstGate(ir.metroyab.ui.components.PermissionNeed.TRACKING) { }
        }
    }
    LaunchedEffect(invite) { if (invite != null) nav.go(SectionKeys.PROFILE) }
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
    SharedPlaceDialogs(vm) { nav.go(SectionKeys.TRIP) }

    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    val pro = profile.isPro()
    // An admin-only section never shows on other phones, even restored from saved state.
    val section = sectionOf(nav.current).takeIf { !it.adminOnly || admin } ?: AppSections.first()
    // Back from any section goes to the live one first; from there it leaves the app as usual
    // (tracking, its notification and the station banner carry on).
    BackHandler(enabled = section.key != SectionKeys.LIVE && !drawer.isOpen) { nav.go(SectionKeys.LIVE) }
    // The menu slides in from the right (the start side in right-to-left). Swiping only
    // closes it: a swipe to open would fight the map's own panning.
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            MenuSheet(section, tracking.trackingOn, profile, admin) { s ->
                nav.go(s.key)
                scope.launch { drawer.close() }
            }
        },
    ) {
        Scaffold(
            topBar = { BrandBar(section, running = tracking.trackingOn, pro = pro, onMenu = { scope.launch { drawer.open() } }) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
            // What to do now on the ride, whatever screen is open.
            reference?.network?.let { RideAlertStrip(tracking, it) }
            Box(Modifier.weight(1f)) {
                tabStates.SaveableStateProvider(section.key) { section.content(nav) }
            }
            }
        }
    }
}

@Composable
private fun MenuSheet(current: Section, running: Boolean, profile: Profile, admin: Boolean, onSelect: (Section) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // Brand header, as a station sign.
            Column(Modifier.fillMaxWidth().background(BoardBg).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    if (profile.isPro()) { Spacer(Modifier.width(8.dp)); ProBadge() }
                    Spacer(Modifier.weight(1f))
                    // Me: avatar and name, a tap opens the profile.
                    AvatarView(Avatars.get(profile.avatar), 48.dp, Modifier.clickable { onSelect(sectionOf(SectionKeys.PROFILE)) })
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
                if (profile.displayName.isNotEmpty()) Text(profile.displayName, style = MaterialTheme.typography.titleSmall, color = BoardAccent)
                Text(
                    stringResource(if (running) R.string.tracking_on_short else R.string.menu_tagline),
                    style = MaterialTheme.typography.bodySmall, color = if (running) MetroYellow else OnBoardMuted,
                )
            }
            AppSections.filter { !it.adminOnly || admin }.groupBy { it.group }.forEach { (group, sections) ->
                Text(
                    stringResource(group.label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
                )
                sections.forEach { t ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(t.label), style = MaterialTheme.typography.titleSmall) },
                        icon = { Icon(t.icon, null) },
                        selected = t.key == current.key,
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
private fun BrandBar(section: Section, running: Boolean, pro: Boolean, onMenu: () -> Unit) {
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
                    Text(stringResource(section.label), style = MaterialTheme.typography.labelMedium,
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

/** Shown instead of the app once this trial build has expired. */
@Composable
private fun ExpiredScreen() {
    Column(
        Modifier.fillMaxSize().background(BoardBg).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Logo(88)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.expired_title), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.expired_text), style = MaterialTheme.typography.bodyLarge, color = OnBoardMuted,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.expired_update), style = MaterialTheme.typography.titleMedium, color = BoardAccent)
    }
}
