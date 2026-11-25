package ir.metromax.ui.shops

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import ir.metromax.util.format.persianDigits
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.profile.Invites

internal fun hm(min: Int) = persianDigits("%02d:%02d".format(min / 60, min % 60))


/** The inviter's code, optional: letters and digits only, six of them; anything else is ignored. */
@Composable
internal fun InviterField(value: String, onChange: (String) -> Unit) {
    val ok = value.isEmpty() || Invites.isCode(value)
    OutlinedTextField(
        value, { onChange(it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6)) }, singleLine = true, isError = !ok,
        label = { Text(stringResource(R.string.inviter_code)) },
        supportingText = { Text(stringResource(R.string.inviter_code_hint)) },
    )
}
