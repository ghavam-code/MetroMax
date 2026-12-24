package ir.metromax.ui.map

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.theme.LocalBoard
import kotlinx.coroutines.delay

private const val MOTION_MS = 220
private val ToolSize = 48.dp
private val NightPanel = Color(0xFF14283E)
private val NightAccent = Color(0xFF244463)
private val NightSwitch = Color(0xFF62B9FA)

/**
 * The map's button column: zoom in and out, fit all, names, optional layers (BRT, trains, city map) and
 * "follow me". Zoom stays available while secondary layers fold away after inactivity.
 */
@Composable
internal fun BoxScope.MapButtons(
    showNames: Boolean,
    showTrains: Boolean,
    follow: Boolean,
    hasFollow: Boolean,
    hasTimetable: Boolean,
    liveTrainsAllowed: Boolean,
    brtShown: Boolean?,
    geographicStyle: Boolean?,
    onZoom: (Float) -> Unit,
    onFit: () -> Unit,
    onToggleNames: () -> Unit,
    onToggleBrt: () -> Unit,
    onTrainsToggle: () -> Unit,
    onTrainsLocked: () -> Unit,
    onToggleStyle: () -> Unit,
    onFollow: () -> Unit,
    /** Real bounds of the zoom rail and settings button, in the map's pixels. */
    onControls: (Rect) -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    var buttonsOpen by rememberSaveable { mutableStateOf(false) }
    var buttonsTouched by remember { mutableIntStateOf(0) }
    LaunchedEffect(buttonsOpen, buttonsTouched) {
        if (buttonsOpen) {
            delay(BUTTONS_FOLD_MS)
            buttonsOpen = false
        }
    }
    val night = LocalBoard.current.dark
    val panel = if (night) NightPanel else colors.surfaceContainer
    // Listen only over the controls so the empty space next to the narrow rail stays pannable.
    val touched = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.pressed }) buttonsTouched++
            }
        }
    }
    BoxWithConstraints(Modifier
        .align(Alignment.BottomStart)
        .padding(10.dp)
        .onGloballyPositioned { coords ->
            val box = coords.boundsInParent()
            onControls(Rect(box.left, box.top, box.right, box.bottom))
        }) {
        val compact = maxHeight < 320.dp
        val railHeight = (maxHeight - ToolSize - 16.dp).coerceAtLeast(0.dp)
        Column(horizontalAlignment = Alignment.Start) {
            AnimatedVisibility(
                visible = buttonsOpen,
                modifier = Modifier.weight(1f, fill = false),
                enter = expandVertically(tween(MOTION_MS), expandFrom = Alignment.Bottom) + fadeIn(
                    tween(MOTION_MS)
                ),
                exit = shrinkVertically(
                    tween(MOTION_MS),
                    shrinkTowards = Alignment.Bottom
                ) + fadeOut(tween(MOTION_MS)),
            ) {
                Surface(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .width(232.dp)
                        .then(touched),
                    color = panel, contentColor = colors.onSurface,
                    shape = MaterialTheme.shapes.large, shadowElevation = 4.dp,
                ) {
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                    ) {
                        ToolRow(R.string.map_fit, Icons.Default.ZoomOutMap, null, onFit)
                        HorizontalDivider(
                            Modifier.padding(horizontal = 14.dp),
                            color = colors.outlineVariant
                        )
                        ToolRow(
                            R.string.map_toggle_names,
                            Icons.Default.TextFields,
                            showNames,
                            onToggleNames
                        )
                        if (brtShown != null) ToolRow(
                            R.string.map_brt,
                            Icons.Default.DirectionsBus,
                            brtShown,
                            onToggleBrt
                        )
                        if (hasTimetable) {
                            ToolRow(
                                R.string.map_toggle_trains,
                                Icons.Default.DirectionsSubway,
                                showTrains,
                                if (liveTrainsAllowed) onTrainsToggle else onTrainsLocked
                            )
                        }
                        if (geographicStyle != null) ToolRow(
                            R.string.map_toggle_style,
                            Icons.Default.Map,
                            geographicStyle,
                            onToggleStyle
                        )
                        if (hasFollow) ToolRow(
                            R.string.map_follow,
                            Icons.Default.MyLocation,
                            follow,
                            onFollow
                        )
                    }
                }
            }
            if (!compact || !buttonsOpen) {
                Surface(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .heightIn(max = railHeight)
                        .then(touched),
                    color = panel, contentColor = colors.onSurface,
                    shape = MaterialTheme.shapes.medium, shadowElevation = 4.dp,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        IconButton(onClick = { onZoom(MAP_ZOOM_STEP) }) {
                            Icon(Icons.Default.Add, stringResource(R.string.map_zoom_in))
                        }
                        IconButton(onClick = { onZoom(1 / MAP_ZOOM_STEP) }) {
                            Icon(Icons.Default.Remove, stringResource(R.string.map_zoom_out))
                        }
                    }
                }
            }
            Surface(
                onClick = { buttonsOpen = !buttonsOpen },
                modifier = Modifier.size(ToolSize),
                shape = CircleShape, shadowElevation = 4.dp,
                color = if (night) NightAccent else colors.secondaryContainer,
                contentColor = colors.onSurface,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Settings,
                        stringResource(if (buttonsOpen) R.string.map_close else R.string.map_layers),
                        Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

/** A single accessible touch target per row. Fit is an action, all other rows expose their state. */
@Composable
private fun ToolRow(
    @StringRes label: Int,
    icon: ImageVector,
    checked: Boolean?,
    onClick: () -> Unit
) {
    val action = if (checked == null) Modifier.clickable(role = Role.Button, onClick = onClick)
    else Modifier.toggleable(checked, role = Role.Switch) { onClick() }
    Row(
        Modifier
            .fillMaxWidth()
            .then(action)
            .heightIn(min = ToolSize)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(
            stringResource(label),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        if (checked != null) {
            val colors = MaterialTheme.colorScheme
            Switch(
                checked = checked, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = if (LocalBoard.current.dark) NightSwitch else colors.primary,
                    checkedThumbColor = Color.White,
                    uncheckedTrackColor = colors.surfaceContainerHighest,
                    uncheckedThumbColor = colors.onSurfaceVariant,
                ),
            )
        }
    }
}
