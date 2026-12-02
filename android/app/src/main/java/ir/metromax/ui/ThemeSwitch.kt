package ir.metromax.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard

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

/** Light, dark or as the phone: an icon in the menu's header that drops the three choices (owner, Dec 2026). */
@Composable
internal fun ThemeSwitch(current: ThemeMode, onChoose: (ThemeMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(current.icon, stringResource(R.string.theme_choose, stringResource(current.label)), tint = OnBoard)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // Automatic first, then the moon and the sun.
            listOf(ThemeMode.SYSTEM, ThemeMode.DARK, ThemeMode.LIGHT).forEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.label)) },
                    leadingIcon = { Icon(mode.icon, null) },
                    trailingIcon = if (mode == current) ({ Icon(Icons.Default.Check, null, tint = MetroYellow) }) else null,
                    onClick = {
                        open = false
                        onChoose(mode)
                    },
                )
            }
        }
    }
}
