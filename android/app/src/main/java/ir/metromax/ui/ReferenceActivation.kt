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

import android.net.ConnectivityManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val RETRY_MS = 1_000L

/** Pause retries while hidden, but let an in-flight installation finish without a second request. */
@Composable
internal fun ReferenceActivation(
    connected: (() -> Boolean)? = null,
    activate: suspend ((Float) -> Unit) -> ReferenceIssue?
) {
    var attempt by remember { mutableIntStateOf(0) }
    var issue by remember { mutableStateOf<ReferenceIssue?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val network = LocalContext.current.getSystemService(ConnectivityManager::class.java)
    LaunchedEffect(attempt, lifecycle) {
        while (true) {
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
            if (issue != ReferenceIssue.NETWORK || withContext(Dispatchers.IO) { connected?.invoke() ?: (network?.activeNetwork != null) }) {
                progress = 0f
                issue = activate {
                    progress = it
                    issue = null
                }
                if (issue != ReferenceIssue.NETWORK) break
            }
            delay(RETRY_MS)
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Logo(72)
            Text(stringResource(R.string.settings_download_reference), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.settings_activate_reference), textAlign = TextAlign.Center)
            val problem = issue
            if (problem == null || problem == ReferenceIssue.NETWORK) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            if (problem == null) {
                Text(stringResource(when (progress) {
                    ir.metromax.online.ReferenceUpdates.VERIFYING -> R.string.settings_reference_verifying
                    1f -> R.string.settings_reference_loading
                    else -> R.string.settings_reference_receiving
                }))
                return@Column
            }
            val message = when (problem) {
                ReferenceIssue.NETWORK -> R.string.settings_reference_network
                ReferenceIssue.ACCOUNT -> R.string.settings_reference_account
                ReferenceIssue.SERVER -> R.string.settings_reference_server
                ReferenceIssue.UNAVAILABLE -> R.string.settings_reference_unavailable
                ReferenceIssue.INVALID -> R.string.settings_reference_invalid
                ReferenceIssue.LOCAL -> R.string.settings_reference_local
            }
            Text(stringResource(message), textAlign = TextAlign.Center,
                color = if (problem == ReferenceIssue.NETWORK) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.error)
            Button(onClick = { issue = null; attempt++ }) {
                Text(stringResource(R.string.settings_reference_retry))
            }
        }
    }
}
