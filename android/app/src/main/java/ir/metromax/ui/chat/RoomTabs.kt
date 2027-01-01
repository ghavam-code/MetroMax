package ir.metromax.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R

internal enum class RoomSection(val label: Int) {
    CHAT(R.string.chat_section_room), GAMES(R.string.chat_games), DUELS(R.string.chat_section_duels),
    ONLINE(R.string.chat_section_online), GROUP(R.string.chat_section_group)
}

private const val PANEL_FRACTION = 0.55f

/** Keep the same chat and composer under every game, even when the keyboard reduces the available height. */
@Composable
internal fun RoomPanel(section: RoomSection, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scroll = key(section) { rememberScrollState() }
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight * PANEL_FRACTION).verticalScroll(scroll)) {
            content()
        }
    }
}

/** Room actions remain reachable while a game is expanded. Tapping the game again folds it. */
@Composable
internal fun RoomTabs(
    joined: Boolean, gamesAvailable: Boolean, expanded: Boolean, running: Boolean,
    browse: () -> Unit, leave: () -> Unit, toggleGame: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (joined) {
            RoomAction(R.string.chat_rooms, Modifier.weight(1.4f), browse)
            RoomAction(R.string.chat_leave, Modifier.weight(1f), leave)
        }
        if (gamesAvailable) RoomAction(R.string.chat_games, Modifier.weight(1f), toggleGame, expanded, running)
    }
}

@Composable
private fun RoomAction(label: Int, modifier: Modifier, click: () -> Unit, active: Boolean = false, running: Boolean = false) {
    Surface(onClick = click, modifier = modifier, shape = RoundedCornerShape(16.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
        Box(Modifier.heightIn(min = 48.dp).padding(4.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(label) + if (running) " •" else "",
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

/** Identify local participants without adding text to their display names. */
@Composable
internal fun BotBadge(tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) {
    Icon(Icons.Default.SmartToy, stringResource(R.string.chat_automated),
        Modifier.size(16.dp), tint = tint)
}

/** Group play belongs to this room. A duel can be local or paired online. */
@Composable
internal fun GameChoices(group: Boolean, duels: Boolean, select: (RoomSection) -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (group) GameChoice(RoomSection.GROUP, R.string.chat_group_hint, select)
        if (duels) GameChoice(RoomSection.DUELS, R.string.chat_duel_hint, select)
    }
}

@Composable
private fun GameChoice(section: RoomSection, hint: Int, select: (RoomSection) -> Unit) {
    ElevatedCard(onClick = { select(section) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(section.label), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
