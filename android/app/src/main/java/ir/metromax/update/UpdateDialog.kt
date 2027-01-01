package ir.metromax.update

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.MetroApp
import ir.metromax.R
import ir.metromax.ui.settings.UpdateCard

@Composable
internal fun UpdateRow() {
    if (!UpdatePolicy.enabled) return
    val feed = (LocalContext.current.applicationContext as MetroApp).updates
    val info by feed.offer.collectAsStateWithLifecycle()
    info?.let {
        Button(onClick = { feed.dialog.value = true }, modifier = Modifier.fillMaxWidth().padding(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA6FF00), contentColor = Color.Black)) {
            Text("↓  " + stringResource(R.string.update_menu) + "  " + it.versionName)
        }
    }
}

@Composable
internal fun UpdateDialog() {
    if (!UpdatePolicy.enabled) return
    val feed = (LocalContext.current.applicationContext as MetroApp).updates
    val shown by feed.dialog.collectAsStateWithLifecycle()
    if (!shown) return
    val offer by feed.offer.collectAsStateWithLifecycle()
    val info = offer ?: return
    val close = { feed.dialog.value = false }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.update_menu)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.update_details, ir.metromax.BuildConfig.VERSION_NAME, info.versionName, info.size / 1e6))
            key(info) { UpdateCard(initial = info) }
        } }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.update_later)) } })
}
