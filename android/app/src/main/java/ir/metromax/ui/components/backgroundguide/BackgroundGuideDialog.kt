package ir.metromax.ui.components.backgroundguide

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R

/** Plays one seven-second demonstration; only an explicit replay starts another timeline. */
@Composable
fun BackgroundGuideDialog(onOpen: () -> Unit, onDismiss: () -> Unit) {
    var replay by remember { mutableIntStateOf(0) }
    val clock = remember { Animatable(0f) }
    val progress = remember { { clock.value } }
    LaunchedEffect(replay) {
        clock.snapTo(0f)
        clock.animateTo(GuideTimeline.END, tween(GuideTimeline.DURATION, easing = LinearEasing))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.oem_guide_title)) },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = GuideGeometry.MAX_CONTENT_HEIGHT.dp)
                    .verticalScroll(rememberScrollState()),
            ) { PhoneScene(progress) }
        },
        confirmButton = { TextButton(onClick = onOpen) { Text(stringResource(R.string.oem_guide_open)) } },
        dismissButton = {
            Row {
                TextButton(onClick = { replay++ }) { Text(stringResource(R.string.oem_guide_replay)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.oem_guide_later)) }
            }
        },
    )
}

/**
 * The same seven-second demonstration on a page of its own (the welcome's background step): it plays once, and
 * [replay] (a key that changes) plays it again. Not an endless animation.
 */
@Composable
fun BackgroundGuideAnimation(replay: Int, modifier: Modifier = Modifier) {
    val clock = remember { Animatable(0f) }
    val progress = remember { { clock.value } }
    LaunchedEffect(replay) {
        clock.snapTo(0f)
        clock.animateTo(GuideTimeline.END, tween(GuideTimeline.DURATION, easing = LinearEasing))
    }
    Box(modifier.fillMaxWidth()) { PhoneScene(progress) }
}
