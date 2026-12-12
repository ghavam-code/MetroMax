package ir.metromax.ui.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import ir.metromax.R
import ir.metromax.online.OnlineDataDisplay
import ir.metromax.online.OnlineResult
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits

/** The admin-only entry point loads once after sign-in and keeps snapshots until an explicit reload. */
@Composable
fun OnlineDataScreen(vm: OnlineDataViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lastRefresh by vm.lastRefresh.collectAsStateWithLifecycle()
    val signingIn by vm.signingIn.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.runVisible() }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val current = state
        if (current is OnlineDataState.SignedOut) {
            SignInStatus(current.error, signingIn, vm::signIn)
        } else {
            lastRefresh?.let { time ->
                Text(
                    stringResource(
                        R.string.online_data_last_refresh,
                        OnlineDataDisplay.loadedAt(time)
                    ), style = MaterialTheme.typography.bodySmall
                )
            }
            when (current) {
                is OnlineDataState.Tables -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(
                        12.dp
                    )
                ) {
                    onlineTables(current, vm::openTable, vm::reload, vm::decideRide)
                }

                is OnlineDataState.Rows -> OnlineRows(current, vm::tables, vm::page, vm::reload)
                is OnlineDataState.SignedOut -> Unit
            }
        }
    }
}

/** Explains missing configuration or automatic sign-in, offering a retry only after a classified failure. */
@Composable
internal fun SignInStatus(
    error: OnlineResult.Failure?,
    loading: Boolean,
    onSubmit: (String, String) -> Unit
) {
    var email by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var password by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    SectionCard(stringResource(R.string.online_data_title)) {
        androidx.compose.material3.OutlinedTextField(
            email, { email = it }, singleLine = true,
            label = { Text(stringResource(R.string.online_admin_email)) })
        androidx.compose.material3.OutlinedTextField(
            password, { password = it }, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            label = { Text(stringResource(R.string.online_admin_password)) })
        OnlineError(error)
        Button(enabled = !loading && email.isNotBlank() && password.isNotBlank(), onClick = {
            onSubmit(email, password)
            password = ""
        }) { Text(stringResource(R.string.online_admin_sign_in)) }
    }
}

/** Shows only classified failures, keeping raw backend responses out of user-facing text. */
@Composable
internal fun OnlineError(error: OnlineResult.Failure?) {
    val message = when (error) {
        OnlineResult.WrongCredentials -> stringResource(R.string.online_data_wrong_credentials)
        OnlineResult.NotAdministrator -> stringResource(R.string.online_data_not_administrator)
        OnlineResult.NoNetwork -> stringResource(R.string.online_data_no_network)
        is OnlineResult.Server -> stringResource(
            R.string.online_data_server_error,
            persianDigits(error.code)
        )

        null -> return
    }
    Text(message, color = MaterialTheme.colorScheme.error)
}
