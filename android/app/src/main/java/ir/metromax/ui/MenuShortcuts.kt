package ir.metromax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.Access
import ir.metromax.profile.AccessPolicy
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow

private const val COLUMNS = 2

/** The trip and city sections share two columns. A longer label grows both tiles in its row. */
@Composable
internal fun MenuShortcuts(entries: List<Section>, current: Section, access: Access, select: (Section) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.chunked(COLUMNS).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { entry ->
                    ShortcutTile(
                        entry, selected = entry.key == current.key,
                        locked = !AccessPolicy.allows(access, entry.feature),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { select(entry) }
                    )
                }
            }
        }
    }
}

/** A locked shortcut still opens the existing access screen so passengers can see what it requires. */
@Composable
private fun ShortcutTile(entry: Section, selected: Boolean, locked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = if (entry.key == SectionKeys.LIVE) R.string.menu_live_map else entry.label
    Box(
        modifier.clip(MaterialTheme.shapes.medium)
            .background(if (selected) MetroYellow else colors.surfaceContainerHigh)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = 80.dp).padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(entry.icon, null, Modifier.size(24.dp), tint = if (selected) BoardInk else colors.primary)
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall,
                color = if (selected) BoardInk else colors.onSurface, textAlign = TextAlign.Center)
        }
        if (locked) Icon(Icons.Default.Lock, null, Modifier.align(Alignment.TopEnd).size(14.dp),
            tint = if (selected) BoardInk else colors.onSurfaceVariant)
    }
}
