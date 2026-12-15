package ir.metromax.ui.profile

import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.util.format.persianDigits
import kotlinx.coroutines.delay

private const val SECOND_MS = 1000L
private const val HOUR = 3600L
private const val MINUTE = 60L

/** Only the server grants another attempt. The monotonic clock keeps the display independent of clock edits. */
@Composable
internal fun AttemptTimer(until: Long) {
    var left by remember(until) { mutableLongStateOf(0L) }
    LaunchedEffect(until) {
        while (until > 0) {
            left = (until - SystemClock.elapsedRealtime() + SECOND_MS - 1) / SECOND_MS
            if (left <= 0) break
            delay(SECOND_MS)
        }
    }
    if (left > 0) {
        val time = listOf(left / HOUR, left / MINUTE % MINUTE, left % MINUTE)
            .joinToString(":") { it.toString().padStart(2, '0') }
        Text(stringResource(R.string.profile_wait, persianDigits(time)))
    }
}

internal fun retryDeadline(seconds: Long) = SystemClock.elapsedRealtime() + seconds * SECOND_MS
