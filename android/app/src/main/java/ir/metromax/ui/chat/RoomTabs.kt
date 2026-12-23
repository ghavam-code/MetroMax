package ir.metromax.ui.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R

internal enum class RoomSection(val label: Int) {
    CHAT(R.string.chat_section_room), DUELS(R.string.chat_section_duels),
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

/** A single row scrolls horizontally instead of wrapping game choices above the chat. */
@Composable
internal fun RoomTabs(items: List<RoomSection>, selected: RoomSection, running: Boolean, select: (RoomSection) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { section ->
            FilterChip(
                selected == section,
                { select(section) },
                label = {
                    Text(
                        stringResource(section.label) + if (running && section == RoomSection.GROUP) " •" else "",
                        maxLines = 1,
                        softWrap = false,
                    )
                },
            )
        }
    }
}
