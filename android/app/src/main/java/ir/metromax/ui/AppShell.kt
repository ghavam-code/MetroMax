package ir.metromax.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.BuildConfig
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.model.City
import ir.metromax.profile.access
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.CenteredPage
import ir.metromax.ui.components.DeviceLockedPage
import ir.metromax.ui.components.LocalReducedMotion
import ir.metromax.ui.components.rememberDeviceAuth
import ir.metromax.ui.intro.IntroScreen
import ir.metromax.ui.intro.LanguageScreen
import ir.metromax.ui.settings.UpdateCard
import ir.metromax.ui.settings.shareExport
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.trip.RideAlertStrip
import ir.metromax.util.Access
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.launch
import ir.metromax.data.settings.shown

/**
 * The first start opens on the welcome, then city and tour. An update from a version
 * without it skips it when every essential access is already given.
 */
@Composable
internal fun MetroAppUi(vm: MainViewModel) {
    val showIntro by vm.showIntro.collectAsStateWithLifecycle()
    val showLanguage by vm.showLanguage.collectAsStateWithLifecycle()
    val languageSaving by vm.languageSaving.collectAsStateWithLifecycle()
    val languageError by vm.languageError.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val server by vm.serverSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ride by vm.tracking.collectAsStateWithLifecycle()
    val busy = ride.trackingOn || ride.alarmRinging || ride.missed != null || ride.surveyOn
    val required = server.requiresUpdate(includeVersionCode = true)
    if (required && !busy) {
        ExpiredScreen(outdated = true, minimum = server.mandatoryVersion)
        return
    }
    if (!busy) ir.metromax.update.UpdateDialog()
    val target = server.minimumRunnableVersion
    val eligible = !BuildConfig.DEBUG && !required && !busy && showLanguage == false && showIntro == false &&
        ir.metromax.online.VersionReminder.below(BuildConfig.VERSION_NAME, target)
    var reminder by rememberSaveable(target) { mutableStateOf(false) }
    val resumed by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    LaunchedEffect(target, resumed, eligible) {
        if (eligible && resumed == Lifecycle.State.RESUMED && vm.claimUpdateReminder(target)) reminder = true
    }
    if (eligible && reminder) UpdateSuggestion { reminder = false }
    // A fresh install always gets the welcome (on Android 5 every access is given at install, so that cannot tell).
    // An update from a version without it skips it when the essential accesses are already given.
    val alreadySetUp = remember {
        val info = runCatching {
            context.packageManager.getPackageInfo(
                context.packageName,
                0
            )
        }.getOrNull()
        val updated = info != null && info.lastUpdateTime > info.firstInstallTime
        updated && Access.entries.filter { it.essential }.all { it.granted(context) }
    }
    when {
        showIntro == null || showLanguage == null -> Unit  // settings not read yet: a blank frame, not a flash of the wrong screen
        showLanguage == true -> LanguageScreen(
            languageSaving,
            languageError,
            onSelectionChanged = { vm.clearLanguageFailure() },
        ) { language ->
            vm.setLanguage(language, firstRun = true) { recreate ->
                if (recreate) (activity as? MainActivity)?.recreateForLanguage() ?: activity?.recreate()
            }
        }
        // The server no longer accepts this version: only the update is offered.
        showIntro == true && alreadySetUp -> LaunchedEffect(Unit) { vm.finishIntro() }
        showIntro == true -> IntroScreen(City.of(settings.city), vm::setCity, vm::finishIntro)
        else -> {
            val reference by vm.reference.collectAsStateWithLifecycle()
            if (reference == null) ReferenceActivation(activate = vm::activateReference) else MainUi(vm)
        }
    }
}

@Composable
private fun MainUi(vm: MainViewModel) {
    val nav = rememberSaveable(saver = AppNav.Saver) { AppNav(SectionKeys.LIVE) }
    val invite by vm.pendingInvite.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    // Keep the map available for browsing even when tracking permissions are missing.
    LaunchedEffect(invite) { if (invite != null) nav.go(SectionKeys.PROFILE) }
    // Each section keeps its own state (selections, scroll) while another one is shown.
    val tabStates = rememberSaveableStateHolder()
    // The app lock: opened once, it stays open until the app leaves the screen.
    var unlocked by remember { mutableStateOf(false) }
    val askLock = rememberDeviceAuth()
    val lockTitle = stringResource(R.string.device_lock_prompt)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { unlocked = false }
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
                    snackbar.showSnackbar(
                        resources.getString(
                            R.string.settings_export_done,
                            event.file.name
                        )
                    )
                }

                UiEvent.ExportFailed -> snackbar.showSnackbar(resources.getString(R.string.settings_export_failed))
                UiEvent.NothingToExport -> snackbar.showSnackbar(resources.getString(R.string.settings_export_none))
                is UiEvent.Deleted ->
                    snackbar.showSnackbar(
                        resources.getQuantityString(
                            R.plurals.settings_deleted,
                            event.sessions,
                            persianDigits(event.sessions)
                        )
                    )
            }
        }
    }
    val host = LocalActivity.current
    SharedPlaceDialogs(vm) { nav.go(SectionKeys.TRIP) }

    val tracking by vm.tracking.collectAsStateWithLifecycle()
    val offlineCity by vm.offlineTripCity.collectAsStateWithLifecycle()
    val reference by vm.reference.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    val unread by vm.chatUnread.collectAsStateWithLifecycle()
    val inboxUnread by vm.inboxUnread.collectAsStateWithLifecycle()
    reference?.let { ir.metromax.ui.trip.MetroClosedDialog(vm, it) }
    val access = profile.access()
    val pro = access.pro
    // Home is the live section for Pro, the route planner for the others (who cannot open the live one).
    val home = if (ir.metromax.profile.AccessPolicy.allows(
            access,
            ir.metromax.profile.Feature.LIVE
        )
    ) SectionKeys.LIVE else SectionKeys.TRIP
    nav.home = home
    LaunchedEffect(home) {
        if (home != SectionKeys.LIVE && (nav.current == SectionKeys.LIVE || nav.current == home)) nav.goHome()
    }
    // An admin-only section never shows on other phones, even restored from saved state.
    val section = sectionOf(nav.current).takeIf { !it.adminOnly || admin } ?: AppSections.first()
    ir.metromax.monitoring.Monitor.Screen(section.key)
    // Section handlers registered below take priority over this root handler.
    BackHandler(!drawer.isOpen) {
        if (!nav.back()) scope.launch { drawer.open() }
    }
    // The menu slides in from the right (the start side in right-to-left). Swiping only
    // closes it: a swipe to open would fight the map's own panning.
    val themeReveal = rememberThemeReveal(drawer.isOpen) { mode ->
        vm.updateSettings { it.copy(themeMode = mode.name) }
    }
    ModalNavigationDrawer(
        modifier = themeReveal.modifier,
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            val theme =
                ThemeMode.entries.firstOrNull { it.name == settings.themeMode } ?: ThemeMode.SYSTEM
            MenuSheet(
                section,
                profile,
                admin,
                unread,
                inboxUnread,
                access,
                theme,
                themeReveal.choose,
            ) { s ->
                scope.launch {
                    // A selection goes straight to the destination; back and swipe still animate.
                    drawer.snapTo(DrawerValue.Closed)
                    // Present the closed drawer before the first layout of a heavy list.
                    withFrameNanos { }
                    withFrameNanos { }
                    if (s.key == SectionKeys.SHOPS) {
                        nav.openShopId = null
                        nav.shopsStation = null
                    }
                    if (nav.current == section.key) nav.chooseMenu(s.key)
                }
            }
        },
    ) {
        Scaffold(
            topBar = {
                val here = tracking.estimate.stationId?.takeIf { offlineCity == null }
                    ?.let { reference?.network?.stationById?.get(it)?.shown() }
                BrandBar(
                    section,
                    running = tracking.trackingOn && offlineCity == null,
                    pro = pro,
                    unread = unread > 0 || inboxUnread > 0,
                    onMenu = { scope.launch { drawer.open() } },
                    stationName = here
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                // Until the stop command completes, the old trip must not leak its status into route preview.
                if (offlineCity == null) reference?.network?.let { RideAlertStrip(tracking, it) }
                ir.metromax.ui.trip.TripCityDialog(
                    vm,
                    onSwitch = { nav.go(SectionKeys.LIVE) },
                    onTrip = { nav.go(SectionKeys.TRIP) })
                // A notice from the server while it is being worked on.
                val server by vm.serverSettings.collectAsStateWithLifecycle()
                if (section.key == SectionKeys.LIVE && !tracking.alarmRinging && offlineCity == null &&
                    server.chatEnabled && ir.metromax.profile.AccessPolicy.allows(access, ir.metromax.profile.Feature.CHAT_VIEW)) {
                    val currentRoom by vm.currentRoom.collectAsStateWithLifecycle()
                    currentRoom?.let { room ->
                        reference?.network?.let { network ->
                            ir.metromax.ui.chat.CurrentRoom(network, room) {
                                nav.requestedRoom = room
                                nav.go(SectionKeys.CHAT)
                            }
                        }
                    }
                }
                if (server.maintenance) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Banner(server.maintenanceText.ifBlank { stringResource(R.string.server_maintenance) })
                }
                // Animate the incoming section only. A second live map would duplicate its workers.
                val reduced = LocalReducedMotion.current
                var firstScreen by remember { mutableStateOf(true) }
                val entrance = remember(section.key, reduced) {
                    Animatable(if (reduced || firstScreen) 1f else 0f)
                }
                LaunchedEffect(entrance) {
                    firstScreen = false
                    if (entrance.value < 1f) entrance.animateTo(1f, tween(150))
                }
                Box(Modifier
                    .weight(1f)
                    .graphicsLayer {
                        val remaining = 1f - entrance.value
                        alpha = 1f - 0.25f * remaining
                        translationX = 10.dp.toPx() * remaining
                    }) {
                    // Below the section's minimum role it shows what it needs instead of its content.
                    if (settings.deviceLock && !unlocked && section.key in LOCKED_SECTIONS) DeviceLockedPage {
                        askLock(
                            lockTitle
                        ) { unlocked = true }
                    }
                    else if (ir.metromax.profile.AccessPolicy.allows(
                            access,
                            section.feature
                        )
                    ) tabStates.SaveableStateProvider(section.key) { section.content(nav) }
                    else {
                        val required =
                            ir.metromax.profile.AccessPolicy.need(access, section.feature)
                        if (required == null) Banner(stringResource(R.string.feature_off))
                        else LockedSection(
                            required,
                            access,
                            onOpenProfile = { nav.go(SectionKeys.PROFILE) })
                    }
                }
            }
        }
    }
    // Register last, above both the drawer and any handler in the obscured screen.
    BackHandler(drawer.isOpen) {
        if (section.key == home || nav.atMenuRoot) {
            host?.moveTaskToBack(true)
            scope.launch { drawer.snapTo(DrawerValue.Closed) }
        } else scope.launch { drawer.close() }
    }
}

/**
 * Shown instead of the app on a device the build refuses (root, debugger, emulator, developer options: see
 * security/DeviceIntegrity); only a blank board while the check is still running. It never says what was found.
 */
@Composable
internal fun UnsafeDeviceScreen(checking: Boolean) {
    CenteredPage(Modifier.background(BoardBg)) {
        if (checking) return@CenteredPage
        Logo(88)
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.unsafe_title),
            style = MaterialTheme.typography.headlineSmall,
            color = OnBoard,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.unsafe_text),
            style = MaterialTheme.typography.bodyLarge,
            color = OnBoardMuted,
            textAlign = TextAlign.Center
        )
    }
}

/** Shown instead of the app once this trial build has expired. */
@Composable
internal fun ExpiredScreen(tampered: Boolean = false, outdated: Boolean = false, minimum: String? = null) {
    CenteredPage(Modifier.background(BoardBg)) {
        Logo(88)
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(
                when {
                    tampered -> R.string.tampered_title; outdated -> R.string.server_outdated_title; else -> R.string.expired_title
                }
            ), style = MaterialTheme.typography.headlineSmall, color = OnBoard
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(
                when {
                    tampered -> R.string.tampered_text; outdated -> R.string.server_outdated_text; else -> R.string.expired_text
                }
            ), style = MaterialTheme.typography.bodyLarge, color = OnBoardMuted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.expired_update),
            style = MaterialTheme.typography.titleMedium,
            color = BoardAccent
        )
        // An expired version can fetch its successor right here; a changed copy cannot be trusted to.
        if (!tampered) {
            Spacer(Modifier.height(16.dp))
            if (outdated) {
                Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), color = OnBoard)
                minimum?.let { Text(stringResource(R.string.site_minimum, it), color = OnBoard) }
                if (BuildConfig.ADMIN_EDITION) {
                    Text(stringResource(R.string.settings_admin_update_pc), color = OnBoard)
                } else {
                    OfficialSite(download = true)
                    OfficialSite()
                }
            } else if (BuildConfig.ADMIN_EDITION) {
                Text(stringResource(R.string.settings_admin_update_pc), color = OnBoard)
            } else {
                UpdateCard(textColor = OnBoard)
            }
        }
    }
}

/** What the app lock guards: money and the person's own data. */
private val LOCKED_SECTIONS = setOf(
    SectionKeys.WALLET,
    SectionKeys.PROFILE,
    SectionKeys.COMPETITION,
    SectionKeys.MEDALS,
    SectionKeys.TRAVEL
)


/** The reminder is dismissible and never replaces an active trip screen. */
@Composable
internal fun UpdateSuggestion(dismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { dismiss() },
        text = {
            Text(stringResource(if (BuildConfig.ADMIN_EDITION) R.string.settings_admin_update_pc
                else R.string.settings_update_reminder))
        },
        confirmButton = { if (!BuildConfig.ADMIN_EDITION) OfficialSite(download = true) { dismiss() } },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { dismiss() }) {
                Text(stringResource(R.string.site_later))
            }
        },
    )
}
