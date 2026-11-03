package ir.metroyab.ui.wallet

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metroyab.R
import ir.metroyab.profile.Validators
import ir.metroyab.ui.MainViewModel
import ir.metroyab.ui.components.Banner
import ir.metroyab.ui.components.rememberDeviceAuth
import ir.metroyab.ui.components.SectionTitle
import ir.metroyab.ui.format.persianDigits
import ir.metroyab.ui.shops.toman
import ir.metroyab.ui.theme.BoardInk
import ir.metroyab.ui.theme.LocalBoard
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted
import ir.metroyab.wallet.Operator
import ir.metroyab.wallet.Operators
import ir.metroyab.wallet.TransitCard
import ir.metroyab.wallet.TransitCards
import ir.metroyab.wallet.UserCode
import ir.metroyab.wallet.WalletResult

/** What the wallet screen is showing on top of itself. */
private enum class Sheet { TOP_UP, PAY, RECEIVE, TRANSIT, CREDIT, PACKAGE, HISTORY }

/**
 * The wallet: pay sellers by their personal code (no card handed over), charge metro / BRT
 * cards, buy credit and internet. Needs a verified identity (a wallet is a financial account).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(vm: MainViewModel, payTo: String?, onPayToUsed: () -> Unit, onVerify: () -> Unit) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val code by vm.userCode.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var payCode by rememberSaveable { mutableStateOf("") }
    // Opened from a shop or a vendor: straight to paying them.
    LaunchedEffect(payTo) {
        if (payTo != null) { payCode = payTo; sheet = Sheet.PAY; onPayToUsed() }
    }
    var balanceText by remember { mutableStateOf<String?>(null) }
    val hidden by remember { vm.balanceHidden }.collectAsStateWithLifecycle(true)
    val authorize = rememberDeviceAuth()
    val showTitle = stringResource(R.string.wallet_show_balance)
    val needsServer = stringResource(R.string.wallet_needs_server)
    LaunchedEffect(Unit) {
        vm.wallet({ balance() }) { r -> balanceText = (r as? WalletResult.Ok)?.let { toman(it.value) } }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The card: balance and the user's own code.
        Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(Brush.linearGradient(
                    if (LocalBoard.current.dark) listOf(Color(0xFF1E1E1E), Color(0xFF3A2F00), Color(0xFF141414))
                    else listOf(Color.White, Color(0xFFFFF1BF), Color.White),
                ))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.wallet_title), style = MaterialTheme.typography.titleMedium, color = OnBoardMuted, modifier = Modifier.weight(1f))
                Image(painterResource(R.drawable.wl_money_bag), null, Modifier.size(40.dp))
            }
            Spacer(Modifier.height(6.dp))
            // Hidden by default; hiding is free, showing asks for the phone's lock.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        hidden -> stringResource(R.string.wallet_balance_hidden)
                        else -> balanceText?.let { stringResource(R.string.wallet_balance_value, persianDigits(it)) } ?: stringResource(R.string.wallet_balance_unknown)
                    },
                    style = MaterialTheme.typography.headlineMedium, color = OnBoard, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { if (hidden) authorize(showTitle) { vm.setBalanceHidden(false) } else vm.setBalanceHidden(true) }) {
                    Icon(if (hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        stringResource(if (hidden) R.string.wallet_show_balance else R.string.wallet_hide_balance), tint = OnBoardMuted)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.wallet_your_code), style = MaterialTheme.typography.labelMedium, color = OnBoardMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(persianDigits(UserCode.pretty(code.orEmpty())), style = MaterialTheme.typography.headlineSmall, color = BoardAccent,
                    modifier = Modifier.weight(1f))
                CopyButton(code.orEmpty())
            }
            Text(stringResource(R.string.wallet_code_hint), style = MaterialTheme.typography.labelSmall, color = OnBoardMuted)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val pad = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                val v = profile.verified
                Button(onClick = { sheet = Sheet.TOP_UP }, enabled = v, contentPadding = pad, modifier = Modifier.weight(1.3f),
                    colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk)) {
                    Text(stringResource(R.string.wallet_top_up), maxLines = 1)
                }
                OutlinedButton(onClick = { payCode = ""; sheet = Sheet.PAY }, enabled = v, contentPadding = pad, modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, if (v) MetroYellow else OnBoardMuted.copy(alpha = 0.4f))) {
                    Text(stringResource(R.string.wallet_pay), color = if (v) OnBoard else OnBoardMuted.copy(alpha = 0.5f), maxLines = 1)
                }
                OutlinedButton(onClick = { sheet = Sheet.RECEIVE }, contentPadding = pad, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, OnBoardMuted)) {
                    Text(stringResource(R.string.wallet_receive), color = OnBoard, maxLines = 1)
                }
            }
        }

        if (!profile.verified) {
            Banner(stringResource(R.string.wallet_needs_verify)) { TextButton(onClick = onVerify) { Text(stringResource(R.string.wallet_go_verify)) } }
        }
        if (!vm.walletOnline) Banner(stringResource(R.string.wallet_offline))

        SectionTitle(stringResource(R.string.wallet_services))
        listOf(
            listOf(Triple(Sheet.PAY, R.drawable.wl_vendor, R.string.wallet_svc_pay), Triple(Sheet.TRANSIT, R.drawable.wl_metro, R.string.wallet_svc_transit),
                Triple(Sheet.TRANSIT, R.drawable.wl_bus, R.string.wallet_svc_brt)),
            listOf(Triple(Sheet.CREDIT, R.drawable.wl_phone, R.string.wallet_svc_credit), Triple(Sheet.PACKAGE, R.drawable.wl_antenna, R.string.wallet_svc_package),
                Triple(Sheet.HISTORY, R.drawable.wl_receipt, R.string.wallet_svc_history)),
        ).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (target, icon, label) ->
                    Card(
                        onClick = { if (target == Sheet.PAY) payCode = ""; sheet = target },
                        enabled = profile.verified || target == Sheet.HISTORY,
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(painterResource(icon), null, Modifier.size(46.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.wl_lock), null, Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.wallet_security), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    val open = sheet ?: return
    ModalBottomSheet(onDismissRequest = { sheet = null }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (open) {
                Sheet.TOP_UP -> TopUpForm(vm, needsServer)
                Sheet.PAY -> PayForm(vm, payCode, needsServer)
                Sheet.RECEIVE -> ReceiveCard(code.orEmpty())
                Sheet.TRANSIT -> TransitForm(vm, needsServer)
                Sheet.CREDIT -> CreditForm(vm, profile.mobile, needsServer, packages = false)
                Sheet.PACKAGE -> CreditForm(vm, profile.mobile, needsServer, packages = true)
                Sheet.HISTORY -> HistoryView(vm, needsServer)
            }
        }
    }
}

@Composable
private fun CopyButton(text: String) {
    val context = LocalContext.current
    val copied = stringResource(R.string.settings_copied)
    IconButton(onClick = {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("code", text))
        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
    }) { Icon(Icons.Default.ContentCopy, null, tint = OnBoardMuted) }
}

/** Toman amount field with quick picks; digits in any script, "٬" thousands. */
@Composable
private fun AmountField(amount: Long?, onChange: (Long?) -> Unit, quick: List<Long>) {
    var text by remember { mutableStateOf(amount?.toString().orEmpty()) }
    OutlinedTextField(
        text, { t -> text = t.take(12); onChange(Validators.latin(t).filter { it.isDigit() }.toLongOrNull()) },
        label = { Text(stringResource(R.string.wallet_amount)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { amount?.let { Text(stringResource(R.string.shops_price, toman(it))) } },
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(quick) { q -> FilterChip(selected = amount == q, onClick = { text = q.toString(); onChange(q) }, label = { Text(toman(q)) }) }
    }
}

@Composable
private fun Result(message: String?) { message?.let { Banner(it) } }

private fun <T> WalletResult<T>.message(needsServer: String, ok: String): String = when (this) {
    is WalletResult.Ok -> ok
    WalletResult.NeedsServer -> needsServer
    is WalletResult.Failed -> reason
}

@Composable
private fun TopUpForm(vm: MainViewModel, needsServer: String) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val ok = stringResource(R.string.wallet_done)
    SheetHeader(R.drawable.wl_money_bag, R.string.wallet_top_up)
    AmountField(amount, { amount = it }, listOf(100_000L, 200_000L, 500_000L, 1_000_000L))
    Button(onClick = { vm.wallet({ topUp(amount!!) }) { result = it.message(needsServer, ok) } },
        enabled = (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_go_gateway)) }
    Result(result)
}

/**
 * Pay a vendor or a shop by the seller's code. The name is looked up first so the payer
 * sees who gets the money; the phone's own lock (fingerprint / PIN) confirms the payment.
 */
@Composable
private fun PayForm(vm: MainViewModel, prefill: String, needsServer: String) {
    val context = LocalContext.current
    var code by rememberSaveable(prefill) { mutableStateOf(prefill) }
    var amount by remember { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val ok = stringResource(R.string.wallet_paid)
    val valid = UserCode.isValid(code)
    val digits = UserCode.normalize(code)
    val pay = { vm.wallet({ pay(digits, amount!!, note.trim()) }) { result = it.message(needsServer, ok) } }
    val lock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) pay()
    }
    val title = stringResource(R.string.wallet_confirm_title)
    SheetHeader(R.drawable.wl_money_wings, R.string.wallet_pay)
    Text(stringResource(R.string.wallet_pay_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(
        code, { code = it.take(UserCode.LENGTH + 2) }, label = { Text(stringResource(R.string.wallet_seller_code)) }, singleLine = true,
        isError = code.length >= UserCode.LENGTH && !valid, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = {
            Text(when {
                valid -> stringResource(R.string.wallet_code_ok)
                code.length >= UserCode.LENGTH -> stringResource(R.string.wallet_code_bad)
                else -> stringResource(R.string.wallet_code_len, persianDigits(UserCode.LENGTH))
            })
        },
    )
    AmountField(amount, { amount = it }, listOf(20_000L, 50_000L, 100_000L, 200_000L))
    OutlinedTextField(note, { note = it.take(80) }, label = { Text(stringResource(R.string.wallet_note)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { confirm = true }, enabled = valid && (amount ?: 0) >= 1_000, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.wallet_pay_now))
    }
    Result(result)
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(title) },
            text = { Text(stringResource(R.string.wallet_confirm_text, toman(amount ?: 0), persianDigits(UserCode.pretty(digits)))) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val km = context.getSystemService(KeyguardManager::class.java)
                    @Suppress("DEPRECATION")
                    val intent = km?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(title, null)
                    if (intent != null) lock.launch(intent) else pay()
                }) { Text(stringResource(R.string.wallet_pay_now)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun ReceiveCard(code: String) {
    SheetHeader(R.drawable.wl_handshake, R.string.wallet_receive)
    Text(stringResource(R.string.wallet_receive_desc), style = MaterialTheme.typography.bodyMedium)
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(BoardBg).padding(24.dp), contentAlignment = Alignment.Center) {
        Text(persianDigits(UserCode.pretty(code)), style = MaterialTheme.typography.displaySmall, color = BoardAccent)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.wallet_receive_latin, UserCode.pretty(code)), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        CopyButton(code)
    }
}

@Composable
private fun TransitForm(vm: MainViewModel, needsServer: String) {
    val saved by remember { vm.transitCards }.collectAsStateWithLifecycle(emptyList())
    var number by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var save by rememberSaveable { mutableStateOf(true) }
    var amount by remember { mutableStateOf<Long?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val ok = stringResource(R.string.wallet_charged)
    val digits = Validators.latin(number).filter { it.isDigit() }
    SheetHeader(R.drawable.wl_metro, R.string.wallet_svc_transit)
    Text(stringResource(R.string.wallet_transit_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (saved.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(saved) { c -> FilterChip(selected = digits == c.number, onClick = { number = c.number; nickname = c.nickname }, label = { Text(c.nickname) }) }
        }
    }
    OutlinedTextField(number, { number = it.take(19) }, label = { Text(stringResource(R.string.wallet_card_number)) }, singleLine = true,
        isError = digits.isNotEmpty() && !TransitCards.isValid(digits), modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(save, { save = it })
        OutlinedTextField(nickname, { nickname = it.take(20) }, label = { Text(stringResource(R.string.wallet_card_nickname)) }, singleLine = true,
            enabled = save, modifier = Modifier.weight(1f))
    }
    AmountField(amount, { amount = it }, TransitCards.amounts)
    Button(onClick = {
        if (save) vm.saveTransitCard(TransitCard(digits, nickname.ifBlank { digits.takeLast(4) }))
        vm.wallet({ chargeTransitCard(digits, amount!!) }) { result = it.message(needsServer, ok) }
    }, enabled = TransitCards.isValid(digits) && (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_charge_card)) }
    Result(result)
}

/** Mobile credit, or ([packages]) internet packages, for this or another number. */
@Composable
private fun CreditForm(vm: MainViewModel, ownMobile: String, needsServer: String, packages: Boolean) {
    var mobile by rememberSaveable { mutableStateOf(ownMobile) }
    var op by rememberSaveable { mutableStateOf(Operators.of(ownMobile)) }
    LaunchedEffect(mobile) { Operators.of(mobile)?.let { op = it } }
    var amount by remember { mutableStateOf<Long?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val ok = stringResource(R.string.wallet_done)
    val number = Validators.normalizeMobile(mobile)
    SheetHeader(if (packages) R.drawable.wl_antenna else R.drawable.wl_phone, if (packages) R.string.wallet_svc_package else R.string.wallet_svc_credit)
    OutlinedTextField(mobile, { mobile = it.take(14) }, label = { Text(stringResource(R.string.profile_mobile)) }, singleLine = true,
        isError = mobile.isNotEmpty() && number == null, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Operator.entries.forEach { o -> FilterChip(selected = op == o, onClick = { op = o }, label = { Text(o.title) }) }
    }
    if (packages) {
        Button(onClick = { vm.wallet({ packages(number!!, op!!) }) { result = it.message(needsServer, ok) } },
            enabled = number != null && op != null, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_show_packages)) }
    } else {
        AmountField(amount, { amount = it }, Operators.topUpAmounts)
        Button(onClick = { vm.wallet({ buyCredit(number!!, op!!, amount!!) }) { result = it.message(needsServer, ok) } },
            enabled = number != null && op != null && (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_buy_credit)) }
    }
    Result(result)
}

@Composable
private fun HistoryView(vm: MainViewModel, needsServer: String) {
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.wallet({ history() }) { r -> result = if (r is WalletResult.Ok) null else r.message(needsServer, "") } }
    SheetHeader(R.drawable.wl_receipt, R.string.wallet_svc_history)
    Result(result)
}

@Composable
private fun SheetHeader(icon: Int, title: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(icon), null, Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    }
}
