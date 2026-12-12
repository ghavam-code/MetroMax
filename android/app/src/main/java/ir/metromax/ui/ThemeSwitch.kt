package ir.metromax.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.ui.components.LocalReducedMotion

private val ThemeMode.icon: ImageVector
    get() = when (this) {
        ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
        ThemeMode.LIGHT -> Icons.Default.LightMode
        ThemeMode.DARK -> Icons.Default.DarkMode
    }

@get:StringRes
private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_auto
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

/** Keep all three themes visible so switching back to automatic takes a single tap. */
@Composable
internal fun ThemeSwitch(current: ThemeMode, onChoose: (ThemeMode, Offset) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surfaceContainer)
            .padding(4.dp)
            .selectableGroup()
    ) {
        listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM).forEach { mode ->
            val selected = mode == current
            var center by remember { mutableStateOf(Offset.Zero) }
            val emphasis by animateFloatAsState(
                if (selected) 1f else 0f,
                tween(if (LocalReducedMotion.current) 0 else 240), label = "theme icon"
            )
            Tab(
                selected = selected, onClick = { if (!selected) onChoose(mode, center) },
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned {
                        center =
                            it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }
                    .clip(MaterialTheme.shapes.small)
                    .background(if (selected) colors.primaryContainer else colors.surfaceContainer),
                selectedContentColor = colors.onPrimaryContainer,
                unselectedContentColor = colors.onSurfaceVariant,
                icon = {
                    Icon(mode.icon, stringResource(mode.label), Modifier.graphicsLayer {
                        scaleX = 0.92f + 0.16f * emphasis
                        scaleY = scaleX
                        rotationZ = (1f - emphasis) * -10f
                    })
                },
            )
        }
    }
}
