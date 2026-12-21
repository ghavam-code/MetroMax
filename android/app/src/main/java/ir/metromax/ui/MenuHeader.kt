package ir.metromax.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ir.metromax.R
import ir.metromax.profile.Avatars
import ir.metromax.profile.Profile
import ir.metromax.ui.profile.AvatarView
import ir.metromax.ui.profile.SubscriptionBadge
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardInkSoft
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.ui.wallet.WalletShortcut
import ir.metromax.util.format.persianDigits

/** Group identity and private shortcuts above navigation, with a separate target for unread messages. */
@Composable
internal fun MenuHeader(profile: Profile, unread: Int, open: Boolean, select: (Section) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(BoardInkSoft, BoardBg)))
            .routePattern(BoardAccent).padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(42)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), color = OnBoard, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.menu_tagline), color = OnBoardMuted,
                    style = MaterialTheme.typography.bodySmall)
            }
            // Keep the count outside the circular background so large digits are never clipped.
            Box(
                Modifier.clickable(role = Role.Button) { select(sectionOf(SectionKeys.INBOX)) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Notifications, stringResource(R.string.tab_inbox),
                    Modifier.size(48.dp).background(BoardBg, CircleShape).padding(12.dp),
                    tint = OnBoard
                )
                if (unread > 0) Badge(Modifier.align(Alignment.TopEnd)) {
                    Text(persianDigits(unread))
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = OnBoardMuted.copy(alpha = 0.18f))
        Row(
            Modifier.fillMaxWidth().clickable(
                role = Role.Button, onClickLabel = stringResource(R.string.tab_profile)
            ) { select(sectionOf(SectionKeys.PROFILE)) }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarView(Avatars.get(profile.avatar), 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(profile.displayName.ifEmpty { stringResource(R.string.profile_guest) },
                    color = OnBoard, style = MaterialTheme.typography.titleMedium)
                SubscriptionBadge(profile)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = OnBoardMuted)
        }
        WalletShortcut(
            onOpen = { select(sectionOf(SectionKeys.WALLET)) },
            compact = true, active = open && profile.verified
        )
    }
}

/** A faint schematic behind the header stays static and scales with the drawer. */
private fun Modifier.routePattern(accent: Color) = drawBehind {
    val ink = accent.copy(alpha = 0.09f)
    val joint = Offset(size.width * 0.28f, size.height * 0.44f)
    val bend = Offset(joint.x + 32.dp.toPx(), joint.y - 32.dp.toPx())
    val stroke = 2.dp.toPx()
    drawLine(ink, Offset(0f, joint.y), joint, stroke)
    drawLine(ink, joint, bend, stroke)
    drawLine(ink, bend, Offset(bend.x, 0f), stroke)
    drawCircle(ink, 5.dp.toPx(), joint)
    drawCircle(ink, 5.dp.toPx(), bend)
}
