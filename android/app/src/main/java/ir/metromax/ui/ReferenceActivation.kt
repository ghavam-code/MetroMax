package ir.metromax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.BuildConfig
import ir.metromax.online.OnlineDatabase
import ir.metromax.ui.profile.ProfileScreen
import kotlinx.coroutines.launch

/** Keeps account verification available before the private reference has been installed. */
@Composable
internal fun ReferenceActivation(vm: MainViewModel) {
    if (BuildConfig.BUILD_TYPE == "dev" && !OnlineDatabase.configured) {
        Text(stringResource(R.string.settings_dev_reference), modifier = Modifier.padding(16.dp))
        return
    }
    var profile by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_activate_reference))
        if (failed) Text(stringResource(R.string.settings_reference_unavailable))
        Button(enabled = !loading, onClick = {
            loading = true
            scope.launch { try { failed = !vm.activateReference() } finally { loading = false } }
        }) { Text(stringResource(R.string.settings_download_reference)) }
        if (profile) ProfileScreen(viewModel(), onCompetition = {})
        else TextButton(onClick = { profile = true }) { Text(stringResource(R.string.settings_verify_reference_account)) }
    }
}
