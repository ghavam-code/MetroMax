package ir.metromax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.metromax.R
import ir.metromax.data.settings.ThemeMode
import ir.metromax.profile.Access
import ir.metromax.profile.Avatars
import ir.metromax.profile.ProDays
import ir.metromax.profile.Profile
import ir.metromax.profile.access
import ir.metromax.ui.components.fontGrowth
import ir.metromax.ui.profile.AvatarView
import ir.metromax.ui.profile.ProBadge
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.wallet.WalletShortcut
import ir.metromax.util.format.persianDigits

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
    drawerOpen: Boolean = true,
    onSelect: (Section) -> Unit,
) {
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // Brand header, as a station sign.
            Column(Modifier
                .fillMaxWidth()
                .background(BoardBg)
                .padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(44)
                    if (profile.access().pro) {
                        // The days of Pro left, a bare number between the logo and the badge (owner, Dec 2026); none at 0.
                        val days = ProDays.left(profile.proUntil, System.currentTimeMillis())
                        if (days > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                persianDigits(days),
                                style = MaterialTheme.typography.titleMedium,
                                color = BoardAccent,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(6.dp)); ProBadge()
                    }
                    // The notifications: a bell with the unread count (no row of its own in the list).
                    IconButton(onClick = { onSelect(sectionOf(SectionKeys.INBOX)) }) {
                        BadgedBox(badge = {
                            if (inboxUnread > 0) Badge {
                                Text(
                                    persianDigits(
                                        inboxUnread
                                    )
                                )
                            }
                        }) {
                            Icon(
                                Icons.Default.Notifications,
                                stringResource(R.string.tab_inbox),
                                tint = OnBoard
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // Me: avatar and name, a tap opens the profile.
                    AvatarView(
                        Avatars.get(profile.avatar),
                        48.dp,
                        Modifier.clickable { onSelect(sectionOf(SectionKeys.PROFILE)) })
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = OnBoard
                )
                if (profile.displayName.isNotEmpty()) Text(
                    profile.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = BoardAccent
                )
                Text(
                    stringResource(R.string.menu_tagline),
                    style = MaterialTheme.typography.bodySmall, color = OnBoardMuted,
                )
            }
            WalletShortcut(
                onOpen = { onSelect(sectionOf(SectionKeys.WALLET)) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                compact = true,
                active = drawerOpen && profile.verified
            )
            ThemeSwitch(theme, onTheme)
            AppSections.filter { it.inMenu && (!it.adminOnly || admin) }.groupBy { it.group }
                .forEach { (group, sections) ->
                    Text(
                        stringResource(group.label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 6.dp),
                    )
                    Surface(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column {
                            sections.forEach { t ->
                                val count = if (t.key == SectionKeys.CHAT) unread else 0
                                MenuRow(
                                    stringResource(t.label),
                                    t.icon,
                                    selected = t.key == current.key,
                                    onClick = { onSelect(t) },
                                    badge = when {
                                        !ir.metromax.profile.AccessPolicy.allows(
                                            access,
                                            t.feature
                                        ) -> ({
                                            Icon(
                                                Icons.Default.Lock,
                                                null,
                                                Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        })
                                        // Unread messages: a red circle with the count, on the far side of the row.
                                        count > 0 -> ({
                                            Box(
                                                Modifier
                                                    .defaultMinSize(
                                                        minWidth = 24.dp,
                                                        minHeight = 24.dp
                                                    )
                                                    .background(Color(0xFFC62828), CircleShape)
                                                    .padding(horizontal = 6.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    persianDigits(count),
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        })

                                        else -> null
                                    },
                                )
                            }
                        }
                    }
                }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * One entry of the menu. Like Material's drawer item, but at least (not exactly) 56 dp high: at a large font the
 * label wraps to a second line instead of being cut off.
 */
@Composable
private fun MenuRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    badge: (@Composable () -> Unit)?
) {
    val content =
        if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(start = 16.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(4.dp, 24.dp)
                .background(if (selected) MetroYellow else Color.Transparent, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Icon(icon, null, tint = content)
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) content else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp)); badge()
        } else Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            Modifier.size(20.dp),
            tint = content
        )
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
