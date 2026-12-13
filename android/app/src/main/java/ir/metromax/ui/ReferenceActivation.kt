package ir.metromax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.online.ReferenceIssue

/** Start automatically after onboarding and let the user retry without leaving this screen. */
@Composable
internal fun ReferenceActivation(activate: suspend () -> ReferenceIssue?) {
    var attempt by remember { mutableIntStateOf(0) }
    var issue by remember { mutableStateOf<ReferenceIssue?>(null) }
    LaunchedEffect(attempt) { issue = activate() }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.settings_download_reference), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.settings_activate_reference))
        val problem = issue
        if (problem == null) {
            Text(stringResource(R.string.settings_reference_loading))
        } else {
            val message = when (problem) {
                ReferenceIssue.NETWORK -> R.string.settings_reference_network
                ReferenceIssue.ACCOUNT -> R.string.settings_reference_account
                ReferenceIssue.SERVER -> R.string.settings_reference_server
                ReferenceIssue.UNAVAILABLE -> R.string.settings_reference_unavailable
                ReferenceIssue.INVALID -> R.string.settings_reference_invalid
                ReferenceIssue.LOCAL -> R.string.settings_reference_local
            }
            Text(stringResource(message), color = MaterialTheme.colorScheme.error)
            Button(onClick = { issue = null; attempt++ }) {
                Text(stringResource(R.string.settings_reference_retry))
            }
        }
    }
}
