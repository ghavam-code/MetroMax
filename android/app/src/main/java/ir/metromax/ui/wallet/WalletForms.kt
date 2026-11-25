package ir.metromax.ui.wallet

import android.os.Build
import ir.metromax.ui.components.Banner
import ir.metromax.util.format.toman
import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.Validators
import ir.metromax.util.format.persianDigits
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.wallet.Operator
import ir.metromax.wallet.Operators
import ir.metromax.wallet.TransitCard
import ir.metromax.wallet.TransitCards
import ir.metromax.wallet.UserCode
import ir.metromax.wallet.WalletResult
import ir.metromax.data.shops.ShopDiscount
import ir.metromax.missions.MissionKind
import androidx.core.content.ContextCompat

@Composable
internal fun TopUpForm(vm: WalletViewModel, needsServer: String) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val ok = stringResource(R.string.wallet_done)
    SheetHeader(R.drawable.wl_money_bag, R.string.wallet_top_up)
    AmountField(amount, { amount = it }, listOf(100_000L, 200_000L, 500_000L, 1_000_000L))
    Button(onClick = { val a = amount ?: return@Button; vm.wallet({ topUp(a) }) { result = it.message(needsServer, ok) } },
        enabled = (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_go_gateway)) }
    Result(result)
}

/**
 * Pay a vendor or a shop by the seller's code. The name is looked up first so the payer
 * sees who gets the money; the phone's own lock (fingerprint / PIN) confirms the payment.
 */
@Composable
internal fun PayForm(vm: WalletViewModel, prefill: String, needsServer: String) {
    val context = LocalContext.current
    var code by rememberSaveable(prefill) { mutableStateOf(prefill) }
    var amount by remember { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val ok = stringResource(R.string.wallet_paid)
    val valid = UserCode.isValid(code)
    val digits = UserCode.normalize(code)
    val pay = { amount?.let { a -> vm.wallet({ pay(digits, a, note.trim()) }, mission = MissionKind.WALLET_PAY) { result = it.message(needsServer, ok) } } ?: Unit }
    val lock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) pay()
    }
    val title = stringResource(R.string.wallet_confirm_title)
    // The seller's own discount for paying with the wallet (the real charge is worked out by the server).
    var discount by remember { mutableStateOf(0) }
    LaunchedEffect(digits, valid) { discount = if (valid) vm.sellerDiscount(digits) else 0 }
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
    if (discount > 0) {
        val a = amount ?: 0L
        Banner(
            if (a > 0) stringResource(R.string.discount_preview, persianDigits(discount), toman(ShopDiscount.discounted(a, discount)))
            else stringResource(R.string.discount_seller_gives, persianDigits(discount)),
        )
    }
    OutlinedTextField(note, { note = it.take(80) }, label = { Text(stringResource(R.string.wallet_note)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(onClick = { confirm = true }, enabled = valid && (amount ?: 0) >= 1_000, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.wallet_pay))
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
                    val km = ContextCompat.getSystemService(context, KeyguardManager::class.java)
                    @Suppress("DEPRECATION")
                    val intent = km?.takeIf { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) it.isDeviceSecure else it.isKeyguardSecure }?.createConfirmDeviceCredentialIntent(title, null)
                    if (intent != null) lock.launch(intent) else pay()
                }) { Text(stringResource(R.string.wallet_pay)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
internal fun ReceiveCard(code: String) {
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
internal fun TransitForm(vm: WalletViewModel, needsServer: String) {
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
        amount?.let { a -> vm.wallet({ chargeTransitCard(digits, a) }) { result = it.message(needsServer, ok) } }
    }, enabled = TransitCards.isValid(digits) && (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_charge_card)) }
    Result(result)
}

/** Mobile credit, or ([packages]) internet packages, for this or another number. */
@Composable
internal fun CreditForm(vm: WalletViewModel, ownMobile: String, needsServer: String, packages: Boolean) {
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
        Button(onClick = { val n = number ?: return@Button; val o = op ?: return@Button; vm.wallet({ packages(n, o) }) { result = it.message(needsServer, ok) } },
            enabled = number != null && op != null, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_show_packages)) }
    } else {
        AmountField(amount, { amount = it }, Operators.topUpAmounts)
        Button(onClick = { val n = number ?: return@Button; val o = op ?: return@Button; val a = amount ?: return@Button; vm.wallet({ buyCredit(n, o, a) }) { result = it.message(needsServer, ok) } },
            enabled = number != null && op != null && (amount ?: 0) >= 10_000, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wallet_svc_credit)) }
    }
    Result(result)
}

@Composable
internal fun HistoryView(vm: WalletViewModel, needsServer: String) {
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.wallet({ history() }) { r -> result = if (r is WalletResult.Ok) null else r.message(needsServer, "") } }
    SheetHeader(R.drawable.wl_receipt, R.string.wallet_svc_history)
    Result(result)
}
