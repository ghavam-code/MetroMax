package ir.metroyab.ui

import ir.metroyab.profile.accessLevel
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.util.format.persianDigits
import ir.metroyab.ui.settings.shareExport
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.ui.trip.RideAlertStrip
import kotlinx.coroutines.launch
import ir.metroyab.profile.AccessLevel
import ir.metroyab.ui.settings.UpdateCard
import ir.metroyab.util.Permissions

@Composable
internal fun MetroAppUi(vm: MainViewModel) {
    val nav = rememberSaveable(saver = AppNav.Saver) { AppNav(SectionKeys.LIVE) }
    val invite by vm.pendingInvite.collectAsStateWithLifecycle()
    // Until every access is given, the app opens on the settings, where the missing ones are listed
    // (also when one was taken back later).
    val firstContext = LocalContext.current
    LaunchedEffect(Unit) {
        if (!Permissions.allGranted(firstContext)) nav.go(SectionKeys.SETTINGS)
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
    val unread by vm.chatUnread.collectAsStateWithLifecycle()
    val inboxUnread by vm.inboxUnread.collectAsStateWithLifecycle()
    val pro = profile.isPro()
    val level = profile.accessLevel()
    // Home is the live section for Pro, the route planner for the others (who cannot open the live one).
    val home = if (level atLeast AccessLevel.PRO) SectionKeys.LIVE else SectionKeys.TRIP
    LaunchedEffect(home) { if (nav.current == SectionKeys.LIVE && home != SectionKeys.LIVE) nav.go(home) }
    // An admin-only section never shows on other phones, even restored from saved state.
    val section = sectionOf(nav.current).takeIf { !it.adminOnly || admin } ?: AppSections.first()
    // Back from any section goes to the live one first; from there it leaves the app as usual
    // (tracking, its notification and the station banner carry on).
    BackHandler(enabled = section.key != home && !drawer.isOpen) { nav.go(home) }
    // The menu slides in from the right (the start side in right-to-left). Swiping only
    // closes it: a swipe to open would fight the map's own panning.
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            MenuSheet(section, tracking.trackingOn, profile, admin, unread, inboxUnread, level) { s ->
                nav.go(s.key)
                scope.launch { drawer.close() }
            }
        },
    ) {
        Scaffold(
            topBar = { BrandBar(section, running = tracking.trackingOn, pro = pro, unread = unread > 0 || inboxUnread > 0, onMenu = { scope.launch { drawer.open() } }) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
            // What to do now on the ride, whatever screen is open.
            reference?.network?.let { RideAlertStrip(tracking, it) }
            Box(Modifier.weight(1f)) {
                // Below the section's minimum role it shows what it needs instead of its content.
                if (level atLeast section.minLevel) tabStates.SaveableStateProvider(section.key) { section.content(nav) }
                else LockedSection(section.minLevel, level, onOpenProfile = { nav.go(SectionKeys.PROFILE) })
            }
            }
        }
    }
}

/** Shown instead of the app once this trial build has expired. */
@Composable
internal fun ExpiredScreen(tampered: Boolean = false) {
    Column(
        Modifier.fillMaxSize().background(BoardBg).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Logo(88)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(if (tampered) R.string.tampered_title else R.string.expired_title), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(if (tampered) R.string.tampered_text else R.string.expired_text), style = MaterialTheme.typography.bodyLarge, color = OnBoardMuted,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.expired_update), style = MaterialTheme.typography.titleMedium, color = BoardAccent)
        // An expired version can fetch its successor right here; a changed copy cannot be trusted to.
        if (!tampered) {
            Spacer(Modifier.height(16.dp))
            UpdateCard(textColor = OnBoard)
        }
    }
}
