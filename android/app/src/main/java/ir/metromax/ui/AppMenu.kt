package ir.metromax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.profile.Access
import ir.metromax.profile.AccessPolicy
import ir.metromax.profile.Profile
import ir.metromax.ui.components.fontGrowth
import ir.metromax.ui.profile.ProBadge
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.util.format.persianDigits

/** Each destination appears once. Keep the edition's visibility and access rules on every entry. */
@Composable
internal fun MenuSheet(
    current: Section,
    profile: Profile,
    admin: Boolean,
    unread: Int,
    inboxUnread: Int,
    access: Access,
    theme: ThemeMode = ThemeMode.SYSTEM,
    onTheme: (ThemeMode, androidx.compose.ui.geometry.Offset) -> Unit = { _, _ -> },
    onSelect: (Section) -> Unit,
) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            MenuHeader(profile, inboxUnread, onSelect)
            val entries = AppSections.filter {
                it.inMenu && it.key != SectionKeys.PROFILE && (!it.adminOnly || admin)
            }
            val (quick, others) = entries.partition { it.group == MenuGroup.RIDE || it.group == MenuGroup.CITY }
            MenuShortcuts(quick, current, access, onSelect)
            others.groupBy { it.group }.forEach { (group, sections) ->
                Row(
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(stringResource(group.label), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.weight(1f))
                }
                sections.forEach { section ->
                    MenuRow(
                        section, selected = section.key == current.key,
                        locked = !AccessPolicy.allows(access, section.feature),
                        unread = if (section.key == SectionKeys.CHAT) unread else 0,
                        onClick = { onSelect(section) }
                    )
                    if (section.key == "why_metromax") ir.metromax.update.UpdateRow()
                }
            }
            ThemeSwitch(theme, onTheme)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Keep peripheral actions quiet while preserving lock and unread indicators. */
@Composable
private fun MenuRow(section: Section, selected: Boolean, locked: Boolean, unread: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(section.icon, null, Modifier.size(22.dp),
            tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        Text(stringResource(section.label), Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface)
        if (locked) Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        else if (unread > 0) Badge { Text(persianDigits(unread)) }
    }
}

/** The app icon: the metro train, black on signal yellow. */
@Composable
internal fun Logo(size: Int) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.28f).dp))
            .background(MetroYellow),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.DirectionsSubway,
            null,
            tint = Color.Black,
            modifier = Modifier.size((size * 0.66f).dp)
        )
    }
}

/**
 * Menu button, logo and the section's name; a live dot while tracking runs. Not Material's fixed-height bar: this
 * one grows with the phone's font size, so a long name wraps to a second line instead of being cut off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrandBar(
    section: Section, running: Boolean, pro: Boolean, unread: Boolean, onMenu: () -> Unit,
    /** The station the ride is at (owner, Nov 2026: its name instead of "searching", updated station by station). */
    stationName: String? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .heightIn(min = 64.dp)
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMenu) {
                Box {
                    Icon(Icons.Default.Menu, stringResource(R.string.menu_open))
                    // A dot on the menu button too: the unread messages are in the menu, which is closed.
                    if (unread) Box(
                        Modifier
                            .size(10.dp)
                            .align(Alignment.TopEnd)
                            .background(Color(0xFFE53935), CircleShape)
                    )
                }
            }
            Logo(30)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // The Pro mark sits by the name.
                    if (pro) {
                        Spacer(Modifier.width(6.dp)); ProBadge(fontSize = 9.sp)
                    }
                }
                Text(
                    stringResource(section.label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (running) {
                // The words only while there is room for them; at a large font on a small phone the green dot says it.
                val roomy = fontGrowth <= 1.15f && LocalConfiguration.current.screenWidthDp >= 360
                val label = stationName ?: stringResource(R.string.tracking_on_short)
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(10.dp)
                        .background(Color(0xFF43A047), CircleShape)
                        .semantics { contentDescription = label })
                if (roomy) {
                    Spacer(Modifier.width(6.dp))
                    // A station's name is never cut to one line: up to two lines in a narrow column.
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 130.dp)
                            .clearAndSetSemantics {})
                }
            }
        }
    }
}
