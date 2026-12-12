package ir.metromax.ui.wallet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.access
import ir.metromax.ui.components.ActionRow
import ir.metromax.ui.components.Banner
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.components.rememberDeviceAuth
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.LocalBoard
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits
import ir.metromax.util.format.toman
import ir.metromax.wallet.UserCode
import ir.metromax.wallet.WalletResult

/** What the wallet screen is showing on top of itself. */
private enum class Sheet { TOP_UP, PAY, RECEIVE, TRANSIT, HISTORY }

/**
 * The wallet: pay sellers by their personal code (no card handed over) and top up the city ticket card (one card for
 * the metro and the BRT). Needs a verified identity (a wallet is a financial account).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    vm: WalletViewModel,
    payTo: String?,
    onPayToUsed: () -> Unit,
    onVerify: () -> Unit
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val code by vm.userCode.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var payCode by rememberSaveable { mutableStateOf("") }
    // Opened from a shop or a vendor: straight to paying them.
    LaunchedEffect(payTo) {
        if (payTo != null) {
            payCode = payTo; sheet = Sheet.PAY; onPayToUsed()
        }
    }
    var balanceText by remember { mutableStateOf<String?>(null) }
    // Shown only until the user looks away: another section (this screen leaves composition), another app
    // or the phone locked (ON_PAUSE, before the recent-apps thumbnail is taken) hides it again.
    var hidden by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { hidden = true }
    val authorize = rememberDeviceAuth()
    val showTitle = stringResource(R.string.wallet_show_balance)
    val needsServer = stringResource(R.string.wallet_needs_server)
    // The balance is fetched only while it is shown, and again after every operation that went through.
    val version by vm.balanceVersion.collectAsStateWithLifecycle()
    LaunchedEffect(hidden, version) {
        if (hidden) balanceText = null
        else vm.wallet({ balance() }) { r ->
            balanceText = (r as? WalletResult.Ok)?.let { toman(it.value) }
        }
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // The card: balance and the user's own code.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(
                    Brush.linearGradient(
                        if (LocalBoard.current.dark) listOf(
                            Color(0xFF193859),
                            Color(0xFF28547C),
                            Color(0xFF142F50)
                        )
                        else listOf(Color.White, Color(0xFFFFF1BF), Color.White),
                    )
                )
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.wallet_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = OnBoardMuted,
                    modifier = Modifier.weight(1f)
                )
                Image(painterResource(R.drawable.wl_money_bag), null, Modifier.size(40.dp))
            }
            Spacer(Modifier.height(6.dp))
            // Hidden by default; hiding is free, showing asks for the phone's lock.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        hidden -> stringResource(R.string.wallet_balance_hidden)
                        else -> balanceText?.let {
                            stringResource(
                                R.string.wallet_balance_value,
                                persianDigits(it)
                            )
                        } ?: stringResource(R.string.wallet_balance_unknown)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnBoard,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    if (hidden) authorize(showTitle) {
                        hidden = false
                    } else hidden = true
                }) {
                    Icon(
                        if (hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        stringResource(if (hidden) R.string.wallet_show_balance else R.string.wallet_hide_balance),
                        tint = OnBoardMuted
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.wallet_your_code),
                style = MaterialTheme.typography.labelMedium,
                color = OnBoardMuted
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    persianDigits(UserCode.pretty(code.orEmpty())),
                    style = MaterialTheme.typography.headlineSmall,
                    color = BoardAccent,
                    modifier = Modifier.weight(1f)
                )
                CopyButton(code.orEmpty())
            }
            Text(
                stringResource(R.string.wallet_code_hint),
                style = MaterialTheme.typography.labelSmall,
                color = OnBoardMuted
            )
            Spacer(Modifier.height(14.dp))
            val pad = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
            val v = profile.verified
            // Side by side when they fit; at a large font one under the other, never cut short.
            ActionRow(
                { m ->
                    Button(
                        onClick = { sheet = Sheet.TOP_UP },
                        enabled = v,
                        contentPadding = pad,
                        modifier = m,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MetroYellow,
                            contentColor = BoardInk
                        )
                    ) {
                        Text(stringResource(R.string.wallet_top_up), textAlign = TextAlign.Center)
                    }
                },
                { m ->
                    OutlinedButton(
                        onClick = { payCode = ""; sheet = Sheet.PAY },
                        enabled = v,
                        contentPadding = pad,
                        modifier = m,
                        border = BorderStroke(
                            1.dp,
                            if (v) MetroYellow else OnBoardMuted.copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            stringResource(R.string.wallet_pay),
                            color = if (v) OnBoard else OnBoardMuted.copy(alpha = 0.5f),
                            textAlign = TextAlign.Center
                        )
                    }
                },
                { m ->
                    OutlinedButton(
                        onClick = { sheet = Sheet.RECEIVE },
                        contentPadding = pad,
                        modifier = m,
                        border = BorderStroke(1.dp, OnBoardMuted)
                    ) {
                        Text(
                            stringResource(R.string.wallet_receive),
                            color = OnBoard,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                minWidth = 96.dp,
            )
        }

        if (!profile.verified) {
            Banner(stringResource(R.string.wallet_needs_verify)) {
                TextButton(onClick = onVerify) {
                    Text(
                        stringResource(R.string.wallet_go_verify)
                    )
                }
            }
        }
        val server by vm.serverSettings.collectAsStateWithLifecycle()
        if (!server.walletEnabled) Banner(stringResource(R.string.server_wallet_off))
        else if (!vm.walletOnline) Banner(stringResource(R.string.wallet_offline))

        SectionTitle(stringResource(R.string.wallet_services))
        listOf(
            listOf(
                Triple(Sheet.PAY, R.drawable.wl_vendor, R.string.wallet_svc_pay),
                Triple(Sheet.TRANSIT, R.drawable.wl_metro, R.string.wallet_svc_transit),
                Triple(Sheet.HISTORY, R.drawable.wl_receipt, R.string.wallet_svc_history)
            ),
        ).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (target, icon, label) ->
                    Card(
                        onClick = { if (target == Sheet.PAY) payCode = ""; sheet = target },
                        enabled = (ir.metromax.profile.AccessPolicy.allows(
                            profile.access(),
                            ir.metromax.profile.Feature.WALLET_PAY
                        )) || target == Sheet.HISTORY,
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(painterResource(icon), null, Modifier.size(46.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.wl_lock), null, Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.wallet_security),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    val open = sheet ?: return
    ModalBottomSheet(onDismissRequest = { sheet = null }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (open) {
                Sheet.TOP_UP -> TopUpForm(vm, needsServer)
                Sheet.PAY -> PayForm(vm, payCode, needsServer)
                Sheet.RECEIVE -> ReceiveCard(code.orEmpty())
                Sheet.TRANSIT -> TransitForm(vm, needsServer)
                Sheet.HISTORY -> HistoryView(vm, needsServer)
            }
        }
    }
}
