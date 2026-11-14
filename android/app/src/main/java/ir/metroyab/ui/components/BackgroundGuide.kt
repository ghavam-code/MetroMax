package ir.metroyab.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ir.metroyab.R

val GuideRed = Color(0xFFD32F2F)
val GuideGreen = Color(0xFF2E7D32)

/** The phone's three switches behind "Manage manually" (Honor/Huawei names). */
private val OEM_OPTIONS = listOf(R.string.oem_option_auto_launch, R.string.oem_option_secondary_launch, R.string.oem_option_background)

/** The background row's text: "off" in red, "all three on" in green, the three named. */
@Composable
fun oemBackgroundText(): AnnotatedString {
    val off = stringResource(R.string.oem_word_off)
    val on = stringResource(R.string.oem_word_all_on)
    val names = OEM_OPTIONS.map { stringResource(it) }.joinToString("، ")
    return buildAnnotatedString {
        append(stringResource(R.string.oem_text_before))
        withStyle(SpanStyle(color = GuideRed, fontWeight = FontWeight.Bold)) { append(off) }
        append(stringResource(R.string.oem_text_middle))
        withStyle(SpanStyle(color = GuideGreen, fontWeight = FontWeight.Bold)) { append(on) }
        append(" ($names)")
    }
}

/**
 * Shown every time "set up" is pressed on the background row: a picture of the two steps (the app's switch off,
 * then the three switches on), then the phone's screen opens with the same steps floating over it.
 */
@Composable
fun BackgroundGuideDialog(onOpen: () -> Unit, onDismiss: () -> Unit) {
    val app = stringResource(R.string.app_name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.oem_guide_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.oem_guide_step1, app), style = MaterialTheme.typography.bodyMedium)
                MockScreen { MockSwitch(app, on = false, highlight = GuideRed) }
                Text(stringResource(R.string.oem_guide_step2), style = MaterialTheme.typography.bodyMedium)
                MockScreen {
                    Text(stringResource(R.string.oem_manage_manually), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                    OEM_OPTIONS.forEach { MockSwitch(stringResource(it), on = true, highlight = GuideGreen) }
                }
                Text(stringResource(R.string.oem_guide_step3), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onOpen) { Text(stringResource(R.string.oem_guide_open)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.oem_guide_later)) } },
    )
}

@Composable
private fun MockScreen(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
private fun MockSwitch(label: String, on: Boolean, highlight: Color) {
    Row(
        Modifier.fillMaxWidth().border(2.dp, highlight, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = GuideGreen, uncheckedBorderColor = GuideRed, uncheckedThumbColor = GuideRed),
        )
    }
}

/** Opens the phone's background screen with the steps floating over it (when the app may draw over others). */
fun openOemWithHint(context: android.content.Context, intent: android.content.Intent) {
    runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.onSuccess {
        val names = OEM_OPTIONS.joinToString("، ") { context.getString(it) }
        ir.metroyab.notify.OverlayBanner(context.applicationContext).show(
            context.getString(R.string.oem_hint_title, context.getString(R.string.app_name)),
            context.getString(R.string.oem_hint_subtitle, names), null, durationMs = 60_000L,
        )
    }
}
