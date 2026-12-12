package ir.metromax.ui

import android.content.Intent
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.notify.AlarmScreenArgs
import ir.metromax.util.openSafely

/** Reuses the destination alarm screen in its silent preview mode. */
@Composable
internal fun AlarmPreviewButton() {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        context.openSafely(
            Intent(context, AlarmActivity::class.java)
                .putExtra(AlarmScreenArgs.TEST, true)
                .putExtra(
                    AlarmScreenArgs.TITLE,
                    context.getString(R.string.settings_alarm_screen_test)
                )
                .putExtra(AlarmScreenArgs.TEXT, context.getString(R.string.alarm_text))
        )
    }) { Text(stringResource(R.string.settings_alarm_screen_test)) }
}
