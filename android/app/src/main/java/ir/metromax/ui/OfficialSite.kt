package ir.metromax.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.util.tryOpen

private const val SITE = "https://metromaxiran.ir"

/** Uses the device browser. Keep the address selectable even when there is no handler. */
@Composable
internal fun OfficialSite(download: Boolean = false, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val open = {
        if (context.tryOpen(Intent(Intent.ACTION_VIEW, Uri.parse(SITE)))) onOpened()
        else Toast.makeText(context, R.string.site_unavailable, Toast.LENGTH_LONG).show()
    }
    if (download) Button(onClick = open) { Text(stringResource(R.string.site_download)) }
    else TextButton(onClick = open) {
        Text(stringResource(R.string.site_label))
        SelectionContainer { Text("  \u2066" + SITE.substringAfter("://") + "\u2069") }
    }
}
