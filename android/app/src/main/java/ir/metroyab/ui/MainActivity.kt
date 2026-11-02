package ir.metroyab.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import ir.metroyab.R
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.live.LiveScreen
import ir.metroyab.ui.settings.SettingsScreen
import ir.metroyab.ui.settings.shareExport
import ir.metroyab.ui.survey.SurveyScreen
import ir.metroyab.ui.theme.MetroTheme
import ir.metroyab.ui.trip.TripScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { MetroTheme { MetroAppUi(vm) } }
    }
}

private enum class Tab(val label: Int, val icon: ImageVector) {
    LIVE(R.string.tab_live, Icons.Default.Train),
    TRIP(R.string.tab_trip, Icons.Default.Route),
    SURVEY(R.string.tab_survey, Icons.Default.EditLocationAlt),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings),
}

@Composable
private fun MetroAppUi(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.LIVE) }
    // Each tab keeps its own state (selections, scroll) while another tab is shown.
    val tabStates = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current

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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            tabStates.SaveableStateProvider(tab.name) {
                when (tab) {
                    Tab.LIVE -> LiveScreen(vm)
                    Tab.TRIP -> TripScreen(vm)
                    Tab.SURVEY -> SurveyScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm)
                }
            }
        }
    }
}
