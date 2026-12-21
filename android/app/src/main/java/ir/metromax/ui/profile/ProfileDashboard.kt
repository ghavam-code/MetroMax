package ir.metromax.ui.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.ui.components.SectionTitle
import ir.metromax.ui.components.withFont
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted

/** Forms stay out of the dashboard until the passenger needs them. */
internal enum class ProfileDetail { PERSONAL, IDENTITY, BUSINESS, HEALTH, INVITE, SUPPORT }

/** Keep frequent destinations above the account settings and seller tools. */
@Composable
internal fun ProfileDashboard(
    onCompetition: () -> Unit,
    onMedals: () -> Unit,
    onTravel: () -> Unit,
    onSecurity: () -> Unit,
    onDetail: (ProfileDetail) -> Unit,
) {
    SectionTitle(stringResource(R.string.profile_quick))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 276.dp.withFont()
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutPair(stacked,
                { Shortcut(Icons.Default.EmojiEvents, R.string.profile_competitions_label, it, onCompetition) },
                { Shortcut(Icons.Default.WorkspacePremium, R.string.tab_medals, it, onMedals) })
            ShortcutPair(stacked,
                { Shortcut(Icons.Default.Insights, R.string.tab_travel, it, onTravel) },
                { Shortcut(Icons.Default.Share, R.string.invite_title, it) { onDetail(ProfileDetail.INVITE) } })
        }
    }
    Surface(
        onClick = { onDetail(ProfileDetail.SUPPORT) },
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = BoardBg, border = BorderStroke(1.dp, MetroYellow)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProBadge()
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.pro_title), color = OnBoard, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.profile_support_hint), color = OnBoardMuted,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OnBoardMuted)
        }
    }
    ProfileGroup(R.string.profile_account) {
        ProfileRow(Icons.Default.Person, R.string.profile_personal) { onDetail(ProfileDetail.PERSONAL) }
        HorizontalDivider()
        ProfileRow(Icons.Default.VerifiedUser, R.string.kyc_title) { onDetail(ProfileDetail.IDENTITY) }
        HorizontalDivider()
        DeviceUnlock(onSecurity)
    }
    ProfileGroup(R.string.profile_services) {
        ProfileRow(Icons.Default.Storefront, R.string.mybiz_title) { onDetail(ProfileDetail.BUSINESS) }
        HorizontalDivider()
        ProfileRow(Icons.Default.MonitorHeart, R.string.health_title) { onDetail(ProfileDetail.HEALTH) }
    }
}

/** Match the taller label in a pair and fall back to one column at large font scales. */
@Composable
private fun ShortcutPair(
    stacked: Boolean,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (stacked) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

/** Give every shortcut the same touch area and allow long Persian labels to wrap. */
@Composable
private fun Shortcut(icon: ImageVector, @StringRes label: Int, modifier: Modifier, open: () -> Unit) {
    Surface(onClick = open, modifier = modifier, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.heightIn(min = 72.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = MaterialTheme.shapes.small, color = MetroYellow.copy(alpha = 0.17f)) {
                Icon(icon, null, Modifier.padding(7.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Related settings share one surface to avoid a stack of separate cards. */
@Composable
private fun ProfileGroup(@StringRes title: Int, content: @Composable () -> Unit) {
    SectionTitle(stringResource(title))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 14.dp)) { content() }
    }
}

/** Security uses the same row as the other destinations while retaining its device challenge. */
@Composable
internal fun ProfileRow(icon: ImageVector, @StringRes label: Int, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 56.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
