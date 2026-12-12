package ir.metromax.ui.wallet

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ir.metromax.R
import ir.metromax.profile.Validators
import ir.metromax.ui.components.Banner
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.toman
import ir.metromax.wallet.WalletResult

@Composable
internal fun CopyButton(text: String) {
    val context = LocalContext.current
    val copied = stringResource(R.string.settings_copied)
    IconButton(onClick = {
        ContextCompat.getSystemService(context, ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("code", text))
        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
    }) { Icon(Icons.Default.ContentCopy, null, tint = OnBoardMuted) }
}

/** Toman amount field with quick picks; digits in any script, "٬" thousands. */
@Composable
internal fun AmountField(amount: Long?, onChange: (Long?) -> Unit, quick: List<Long>) {
    var text by remember { mutableStateOf(amount?.toString().orEmpty()) }
    OutlinedTextField(
        text,
        { t ->
            text = t.take(12); onChange(Validators.latin(t).filter { it.isDigit() }.toLongOrNull())
        },
        label = { Text(stringResource(R.string.wallet_amount)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { amount?.let { Text(stringResource(R.string.shops_price, toman(it))) } },
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(quick) { q ->
            FilterChip(
                selected = amount == q,
                onClick = { text = q.toString(); onChange(q) },
                label = { Text(toman(q)) })
        }
    }
}

@Composable
internal fun Result(message: String?) {
    message?.let { Banner(it) }
}

internal fun <T> WalletResult<T>.message(needsServer: String, ok: String): String = when (this) {
    is WalletResult.Ok -> ok
    WalletResult.NeedsServer -> needsServer
    is WalletResult.Failed -> reason
}

@Composable
internal fun SheetHeader(icon: Int, title: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(icon), null, Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    }
}
