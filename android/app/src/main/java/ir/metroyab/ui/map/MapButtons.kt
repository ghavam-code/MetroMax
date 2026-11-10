package ir.metroyab.ui.map

import androidx.compose.material.icons.filled.Map
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import kotlinx.coroutines.delay

/**
 * The map's button column: zoom in and out, fit all, names, the layers (M, B, trains, city map) and
 * "follow me". It folds into one button after 30 s without a touch, which opens it again.
 */
@Composable
internal fun BoxScope.MapButtons(
    showNames: Boolean,
    showTrains: Boolean,
    follow: Boolean,
    hasFollow: Boolean,
    hasTimetable: Boolean,
    liveTrainsAllowed: Boolean,
    metroShown: Boolean?,
    brtShown: Boolean?,
    geographicStyle: Boolean?,
    onZoom: (Float) -> Unit,
    onFit: () -> Unit,
    onToggleNames: () -> Unit,
    onToggleMetro: () -> Unit,
    onToggleBrt: () -> Unit,
    onTrainsToggle: () -> Unit,
    onTrainsLocked: () -> Unit,
    onToggleStyle: () -> Unit,
    onFollow: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
        // The buttons fold into one after 30 s without a touch on them; the one button opens them again.
        var buttonsOpen by rememberSaveable { mutableStateOf(true) }
        var buttonsTouched by remember { mutableIntStateOf(0) }
        LaunchedEffect(buttonsOpen, buttonsTouched) {
            if (buttonsOpen) { delay(BUTTONS_FOLD_MS); buttonsOpen = false }
        }
        if (!buttonsOpen) {
            SmallFloatingActionButton(
                onClick = { buttonsOpen = true },
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            ) { Icon(Icons.Default.Tune, null) }
        } else Column(
            Modifier.align(Alignment.BottomStart).padding(10.dp).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); buttonsTouched++ }
                }
            },
        ) {
            SmallFloatingActionButton(onClick = { onZoom(1.6f) }) {
                Icon(Icons.Default.Add, null)
            }
            SmallFloatingActionButton(onClick = { onZoom(1 / 1.6f) }) {
                Icon(Icons.Default.Remove, null)
            }
            SmallFloatingActionButton(onClick = onFit) { Icon(Icons.Default.ZoomOutMap, null) }
            SmallFloatingActionButton(
                onClick = onToggleNames,
                containerColor = if (showNames) colors.primaryContainer else colors.surfaceVariant,
            ) { Icon(Icons.Default.TextFields, stringResource(R.string.map_toggle_names)) }
            if (metroShown != null) {
                SmallFloatingActionButton(
                    onClick = onToggleMetro,
                    containerColor = if (metroShown) colors.primaryContainer else colors.surfaceVariant,
                ) { Text("M", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
            }
            if (brtShown != null) {
                SmallFloatingActionButton(
                    onClick = onToggleBrt,
                    containerColor = if (brtShown) colors.primaryContainer else colors.surfaceVariant,
                ) { Text("B", fontWeight = androidx.compose.ui.text.font.FontWeight.Black) }
            }
            if (hasTimetable) {
                SmallFloatingActionButton(
                    onClick = { if (liveTrainsAllowed) onTrainsToggle() else onTrainsLocked() },
                    containerColor = if (showTrains) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.DirectionsSubway, stringResource(R.string.map_toggle_trains)) }
            }
            if (geographicStyle != null) {
                SmallFloatingActionButton(
                    onClick = onToggleStyle,
                    containerColor = if (geographicStyle) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.Map, stringResource(R.string.map_toggle_style)) }
            }
            if (hasFollow) {
                SmallFloatingActionButton(
                    onClick = onFollow,
                    containerColor = if (follow) colors.primaryContainer else colors.surfaceVariant,
                ) { Icon(Icons.Default.MyLocation, null) }
            }
            // Under all of them: fold the column away by hand.
            SmallFloatingActionButton(onClick = { buttonsOpen = false }) { Icon(Icons.Default.ExpandMore, null) }
        }
}
