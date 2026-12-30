package ir.metromax.ui.profile

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ir.metromax.R
import ir.metromax.online.*
import ir.metromax.profile.LoginForm
import ir.metromax.profile.Validators
import ir.metromax.ui.components.SectionCard
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keep visibility local to each password field so revealing one secret never reveals another. */
@Composable
internal fun LoginInput(value: String, label: Int, enabled: Boolean, hidden: Boolean = false, change: (String) -> Unit) {
    var visible by remember(label, enabled) { mutableStateOf(false) }
    if (hidden) LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { visible = false }
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        textStyle = LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        label = { Text(stringResource(label)) },
        trailingIcon = if (hidden) {
            {
                IconButton(onClick = { visible = !visible }, enabled = enabled) {
                    Icon(
                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        stringResource(if (visible) R.string.profile_hide_password else R.string.profile_show_password)
                    )
                }
            }
        } else null,
        visualTransformation = if (hidden && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (hidden) KeyboardType.Password else KeyboardType.Phone))
}

/** Show recovery guidance separately from the server retry timer. */
@Composable
internal fun LoginMessage(reply: LoginReply?, password: Boolean, sending: Boolean) {
    val label = when (reply) {
        LoginReply.WAIT, null, LoginReply.OK, LoginReply.DIFFERENT -> return
        LoginReply.UNKNOWN -> R.string.profile_unknown_delivery
        LoginReply.MONTH -> R.string.profile_number_month
        LoginReply.DAILY -> R.string.profile_daily
        LoginReply.SESSION -> R.string.profile_session
        LoginReply.RESTORING -> R.string.profile_restoring
        LoginReply.MATCH -> R.string.profile_match
        LoginReply.MISSING -> R.string.profile_lookup_missing
        LoginReply.UNAVAILABLE -> if (sending) R.string.profile_login_unavailable else R.string.profile_service
        LoginReply.OFFLINE -> R.string.profile_network
        LoginReply.INVALID -> R.string.kyc1_invalid
        LoginReply.WRONG -> if (password) R.string.profile_denied else R.string.profile_login_wrong
        LoginReply.EXPIRED -> R.string.profile_expired
        LoginReply.CONFLICT -> R.string.profile_conflict
        LoginReply.LIMIT -> R.string.profile_limit
        LoginReply.REAUTH -> R.string.profile_reauth
        LoginReply.WEAK -> R.string.profile_weak
        LoginReply.ENDED -> R.string.profile_ended
    }
    Text(stringResource(label), color = MaterialTheme.colorScheme.error)
}
