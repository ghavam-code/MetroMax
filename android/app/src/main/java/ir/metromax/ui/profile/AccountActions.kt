package ir.metromax.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.online.*
import ir.metromax.ui.components.SectionCard
import kotlinx.coroutines.launch

/** Password changes require fresh proof of ownership. Keep secrets out of saved instance state. */
@Composable
internal fun AccountActions(submit: Submit, open: () -> Unit, onLeft: () -> Unit = {}) {
    SectionCard(stringResource(R.string.profile_security)) {
        DeviceUnlock(open)
        SessionActions(submit, onLeft)
    }
}

/** Confirm sign-out before invalidating this device. */
@Composable
internal fun SessionActions(submit: Submit, onLeft: () -> Unit = {}) {
    var exiting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LoginReply?>(null) }
    val scope = rememberCoroutineScope()
    Column {
        LoginMessage(result, false, false)
        if (exiting) {
            Text(stringResource(R.string.profile_exit_confirm))
            TextButton(onClick = { exiting = false }, enabled = !busy) { Text(stringResource(R.string.profile_stay)) }
        }
        TextButton(onClick = {
            if (!exiting) exiting = true
            else scope.launch {
                busy = true
                try {
                    result = submit(LoginRequest(LoginAction.LOGOUT))
                    if (result == LoginReply.OK || result == LoginReply.ENDED) onLeft()
                }
                finally { busy = false }
            }
        }, enabled = !busy) { Text(stringResource(R.string.profile_sign_out)) }
    }
}
