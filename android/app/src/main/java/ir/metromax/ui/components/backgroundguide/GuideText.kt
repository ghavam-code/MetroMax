package ir.metromax.ui.components.backgroundguide

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import ir.metromax.R
import ir.metromax.notify.OverlayBanner
import kotlin.collections.emptyList
import kotlin.collections.joinToString
import kotlin.collections.listOf
import kotlin.collections.map
import kotlin.map
import kotlin.onFailure
import kotlin.onSuccess
import kotlin.runCatching
import kotlin.sequences.joinToString
import kotlin.sequences.map
import kotlin.text.map

/** Persian names used in the permissions row and in the floating phone hint. */
internal val OEM_OPTIONS = listOf(
    R.string.oem_option_auto_launch,
    R.string.oem_option_secondary_launch,
    R.string.oem_option_background,
)

internal val OEM_ENGLISH_OPTIONS = listOf(
    R.string.oem_option_auto_launch_english,
    R.string.oem_option_secondary_launch_english,
    R.string.oem_option_background_english,
)

internal val OEM_OPTION_DESCRIPTIONS = listOf(
    R.string.oem_auto_launch_description,
    R.string.oem_secondary_launch_description,
    R.string.oem_background_description,
)

/** The background row's text: "off" in red, "all three on" in green, the three named. */
@Composable
fun oemBackgroundText(): AnnotatedString {
    val off = stringResource(R.string.oem_word_off)
    val on = stringResource(R.string.oem_word_all_on)
    val names = OEM_OPTIONS.map { stringResource(it) }.joinToString(stringResource(R.string.list_comma_join))
    return buildAnnotatedString {
        append(stringResource(R.string.oem_text_before))
        withStyle(SpanStyle(color = GuideRed, fontWeight = FontWeight.Bold)) { append(off) }
        append(stringResource(R.string.oem_text_middle))
        withStyle(SpanStyle(color = GuideGreen, fontWeight = FontWeight.Bold)) { append(on) }
        append(" ($names)")
    }
}

/** Opens the phone's background screen with the steps floating over it (when overlays are allowed). */
fun openOemWithHint(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onSuccess {
        val localized = ir.metromax.data.settings.AppLocale.localized(context)
        val names = OEM_OPTIONS.joinToString(localized.getString(R.string.list_comma_join)) {
            localized.getString(it)
        }
        OverlayBanner(context.applicationContext).show(
            localized.getString(R.string.oem_hint_title, localized.getString(R.string.app_name)),
            localized.getString(R.string.oem_hint_subtitle, names),
            emptyList(),
            durationMs = GuideGeometry.HINT_DURATION,
        )
    }.onFailure { Log.w(GuideGeometry.LOG_TAG, "Could not open background settings", it) }
}
