package ir.metroyab.ui

import ir.metroyab.profile.AccessLevel
import androidx.compose.material.icons.filled.Lock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metroyab.R
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.sp
import ir.metroyab.profile.Avatars
import ir.metroyab.profile.Profile
import ir.metroyab.ui.profile.AvatarView
import ir.metroyab.ui.profile.ProBadge
import ir.metroyab.util.format.persianDigits
import ir.metroyab.ui.theme.MetroYellow
import ir.metroyab.ui.theme.BoardAccent
import ir.metroyab.ui.theme.BoardBg
import ir.metroyab.ui.theme.OnBoard
import ir.metroyab.ui.theme.OnBoardMuted

@Composable
internal fun MenuSheet(current: Section, running: Boolean, profile: Profile, admin: Boolean, unread: Int, inboxUnread: Int, level: AccessLevel, onSelect: (Section) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // Brand header, as a station sign.
            Column(Modifier.fillMaxWidth().background(BoardBg).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    if (profile.isPro()) { Spacer(Modifier.width(8.dp)); ProBadge() }
                    Spacer(Modifier.weight(1f))
                    // Me: avatar and name, a tap opens the profile.
                    AvatarView(Avatars.get(profile.avatar), 48.dp, Modifier.clickable { onSelect(sectionOf(SectionKeys.PROFILE)) })
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = OnBoard)
                if (profile.displayName.isNotEmpty()) Text(profile.displayName, style = MaterialTheme.typography.titleSmall, color = BoardAccent)
                Text(
                    stringResource(if (running) R.string.tracking_on_short else R.string.menu_tagline),
                    style = MaterialTheme.typography.bodySmall, color = if (running) MetroYellow else OnBoardMuted,
                )
            }
            AppSections.filter { !it.adminOnly || admin }.groupBy { it.group }.forEach { (group, sections) ->
                Text(
                    stringResource(group.label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
                )
                sections.forEach { t ->
                    NavigationDrawerItem(
                        label = { Text(stringResource(t.label), style = MaterialTheme.typography.titleSmall) },
                        icon = { Icon(t.icon, null) },
                        selected = t.key == current.key,
                        onClick = { onSelect(t) },
                        // Unread chat messages: a red circle with the count, on the far side of the row.
                        badge = if (!(level atLeast t.minLevel)) ({
                            Icon(Icons.Default.Lock, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }) else if ((if (t.key == SectionKeys.CHAT) unread else if (t.key == SectionKeys.INBOX) inboxUnread else 0) > 0) ({
                            Box(
                                Modifier.defaultMinSize(minWidth = 24.dp, minHeight = 24.dp).background(Color(0xFFE53935), CircleShape).padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(persianDigits(if (t.key == SectionKeys.INBOX) inboxUnread else unread), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
                        }) else null,
                        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The app icon: the metro train, black on signal yellow. */
@Composable
internal fun Logo(size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.28f).dp)).background(MetroYellow), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.DirectionsSubway, null, tint = Color.Black, modifier = Modifier.size((size * 0.66f).dp))
    }
}

/** Menu button, logo and the section's name; a live dot while tracking runs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrandBar(section: Section, running: Boolean, pro: Boolean, unread: Boolean, onMenu: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onMenu) {
                Box {
                    Icon(Icons.Default.Menu, stringResource(R.string.menu_open))
                    // A dot on the menu button too: the unread messages are in the menu, which is closed.
                    if (unread) Box(Modifier.size(10.dp).align(Alignment.TopEnd).background(Color(0xFFE53935), CircleShape))
                }
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(30)
                Spacer(Modifier.width(10.dp))
                Column {
                    // The Pro mark sits at the top right, by the name (right-to-left start).
                    if (pro) ProBadge(fontSize = 9.sp)
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(section.label), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        actions = {
            if (running) {
                Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFF43A047), CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tracking_on_short), style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}
