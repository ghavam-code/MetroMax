package ir.metromax.ui.wallet

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.Feature
import ir.metromax.profile.can
import ir.metromax.ui.components.rememberDeviceAuth
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.toman
import ir.metromax.wallet.WalletResult

private const val REQUIRE_BALANCE_UNLOCK = false

/** Keep the amount private until tapped. Never persist it across sessions. */
@Composable
internal fun WalletBalance(vm: WalletViewModel, compact: Boolean = false) {
    val owner by vm.userCode.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val server by vm.serverSettings.collectAsStateWithLifecycle()
    val version by vm.balanceVersion.collectAsStateWithLifecycle()
    val allowed = profile.verified && profile.can(Feature.WALLET)
    val available = allowed && server.walletEnabled && vm.walletOnline
    var hidden by remember(owner, available) { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hidden = true }
    val authorize = rememberDeviceAuth()
    val title = stringResource(R.string.wallet_show_balance)
    var amount by remember(hidden, owner, version) { mutableStateOf<Long?>(null) }
    LaunchedEffect(hidden, owner, version) {
        if (!hidden && available) amount = (vm.readBalance() as? WalletResult.Ok)?.value
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                hidden -> stringResource(R.string.wallet_balance_hidden)
                else -> amount?.let { stringResource(R.string.wallet_balance_value, toman(it)) }
                    ?: stringResource(R.string.wallet_balance_unknown)
            },
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineSmall,
            color = OnBoard, modifier = Modifier.weight(1f)
        )
        if (allowed) IconButton(onClick = {
            when {
                !hidden -> hidden = true
                REQUIRE_BALANCE_UNLOCK -> authorize(title) { hidden = false }
                else -> hidden = false
            }
        }) {
            Icon(
                if (hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                if (hidden) title else stringResource(R.string.wallet_hide_balance),
                tint = OnBoardMuted
            )
        }
    }
}
