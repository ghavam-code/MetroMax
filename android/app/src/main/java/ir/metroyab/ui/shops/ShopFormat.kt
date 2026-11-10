package ir.metroyab.ui.shops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ir.metroyab.util.format.persianDigits

internal fun hm(min: Int) = persianDigits("%02d:%02d".format(min / 60, min % 60))


/** The inviter's code, optional: letters and digits only, six of them; anything else is ignored. */
@androidx.compose.runtime.Composable
internal fun InviterField(value: String, onChange: (String) -> Unit) {
    val ok = value.isEmpty() || ir.metroyab.profile.Invites.isCode(value)
    androidx.compose.material3.OutlinedTextField(
        value, { onChange(it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6)) }, singleLine = true, isError = !ok,
        label = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(ir.metroyab.R.string.inviter_code)) },
        supportingText = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(ir.metroyab.R.string.inviter_code_hint)) },
    )
}
