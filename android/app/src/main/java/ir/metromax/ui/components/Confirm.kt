package ir.metromax.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import ir.metromax.R

/**
 * A yes/no question before something that cannot be undone by a stray touch (stop, cancel). Returns
 * `ask(action)`: the action runs only after the user confirms.
 */
@Composable
fun rememberConfirm(title: Int, text: Int, confirm: Int): (() -> Unit) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(text)) },
            confirmButton = {
                TextButton(onClick = { pending = null; action() }) {
                    Text(
                        stringResource(confirm),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pending = null
                }) { Text(stringResource(R.string.confirm_keep)) }
            },
        )
    }
    return remember { { action -> pending = action } }
}
