package ir.metromax.ui.survey

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.ui.components.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CLOCK_PERIOD_MS = 1_000L
private val ClockAutoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp)

/** Shows the time next to the survey mark button so a rider can note when an event happened. */
@Composable
internal fun SurveyClock() {
    val clock = rememberNow(CLOCK_PERIOD_MS)
    val time by produceState(initialValue = "", clock) {
        snapshotFlow { clock.value }.collect { millis ->
            value = withContext(Dispatchers.Default) { SurveyClockFormat.at(millis) }
        }
    }
    BasicText(
        text = stringResource(R.string.survey_clock_tehran, "\u2066$time\u2069"),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium.copy(
            color = LocalContentColor.current,
            textAlign = TextAlign.Center,
            textDirection = TextDirection.Rtl,
        ),
        maxLines = 1,
        autoSize = ClockAutoSize,
    )
}
