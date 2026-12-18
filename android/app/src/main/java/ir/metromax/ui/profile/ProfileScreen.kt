package ir.metromax.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.metromax.R
import ir.metromax.profile.Avatars
import ir.metromax.profile.Points
import ir.metromax.profile.Profile
import ir.metromax.profile.RankProgress
import ir.metromax.profile.Ranks
import ir.metromax.profile.access
import ir.metromax.profile.realAccess
import ir.metromax.ui.components.SectionCard
import ir.metromax.ui.components.withFont
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardTrack
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits

/** Profile: who I am, identity checks, the Pro subscription, my avatar and my rank. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    vm: ProfileViewModel,
    onCompetition: () -> Unit,
    onWallet: () -> Unit = {},
    onOpenShop: (Long) -> Unit = {},
    onTravel: () -> Unit = {},
    onMedals: () -> Unit = {},
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val flow = vm.accountFlow
    LaunchedEffect(profile.verified, vm.accountOwner()) { flow.bind(vm.accountOwner()) }
    LaunchedEffect(profile.verified) {
        if (!profile.verified && flow.security) {
            flow.security = false
            flow.choose(null)
        }
    }
    if (!profile.verified) {
        PassengerSignIn(flow, vm.login::submit, vm.login::receipt)
        return
    }
    if (flow.security) {
        AccountSecurity(flow, vm.login::submit, vm.login::receipt)
        return
    }
    val stats by vm.stats.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStats() }
    val progress = Ranks.progress(Points.of(stats))
    val pro = profile.access().pro
    var choosingAvatar by rememberSaveable { mutableStateOf(false) }
    if (choosingAvatar) AvatarDialog(
        profile.avatar,
        ir.metromax.profile.AccessPolicy.allows(
            profile.realAccess(),
            ir.metromax.profile.Feature.PRO_AVATARS
        ),
        onDismiss = { choosingAvatar = false }) { n ->
        vm.updateProfile { it.copy(avatar = n) }
        choosingAvatar = false
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: avatar, name, Pro, rank.
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(BoardBg)
                .padding(18.dp)
        ) {
            // Beside the picture and the competition the name and rank have room only on a wide screen or with a small font.
            val beside = maxWidth >= HEADER_ROOM.withFont()
            Column {
                Row(verticalAlignment = Alignment.Top) {
                    // The picture, and under it the button that changes it.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AvatarView(
                            Avatars.get(profile.avatar),
                            88.dp,
                            Modifier.clickable { choosingAvatar = true })
                        TextButton(onClick = { choosingAvatar = true }) {
                            Text(
                                stringResource(R.string.profile_change_avatar),
                                color = BoardAccent,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        if (beside) HeaderWho(profile, pro, progress)
                    }
                    // The competition, on the far side of the header (its own section; back returns here).
                    // Icon with its name under it (owner, Nov 2026); the name may wrap at a large font.
                    // Under it the line medals, a section of their own.
                    Column(
                        Modifier.widthIn(max = 76.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        HeaderLink(
                            Icons.Default.EmojiEvents,
                            R.string.profile_competitions_label,
                            onCompetition
                        )
                        Spacer(Modifier.height(8.dp))
                        HeaderLink(Icons.Default.WorkspacePremium, R.string.tab_medals, onMedals)
                    }
                }
                if (!beside) HeaderWho(profile, pro, progress)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress.fraction }, color = BoardAccent, trackColor = BoardTrack,
                    gapSize = 0.dp, drawStopIndicator = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                )
            }
        }
        PersonalCard(profile, onSave = { f, l ->
            vm.updateProfile { it.copy(firstName = f, lastName = l) }
        })
        AccountActions(vm.login::submit, { flow.security = true }, flow::discard)
        WalletRow(onWallet)
        OpenRow(Icons.Default.Insights, R.string.tab_travel, R.string.profile_travel_hint, onTravel)

        HealthCard()
        KycCard(vm, profile)
        MyBusinessCard(viewModel(), onOpenShop)
        InviteCard(vm)
        ProCard(vm, profile)
    }
}

/** An icon with its name under it, in the profile's header. */
@Composable
private fun HeaderLink(icon: ImageVector, label: Int, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = MetroYellow, modifier = Modifier.size(34.dp))
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = MetroYellow,
            textAlign = TextAlign.Center
        )
    }
}

/** The width the header needs, at the normal font, to hold them beside the picture. */
private val HEADER_ROOM = 270.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeaderWho(profile: Profile, pro: Boolean, progress: RankProgress) {
    Column {
        // A long name wraps; the Pro mark keeps its room (it was squeezed to nothing at a large font).
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                profile.displayName.ifEmpty { stringResource(R.string.profile_guest) },
                style = MaterialTheme.typography.titleLarge, color = OnBoard
            )
            if (pro) ProBadge() else Text(stringResource(R.string.profile_free_access), color = BoardAccent)
        }
        Text(stringResource(R.string.kyc1_done), color = OnBoardMuted, style = MaterialTheme.typography.bodySmall)
        if (profile.isPro()) {
            val days = ir.metromax.profile.ProDays.left(profile.proEnd(), System.currentTimeMillis())
            Text(stringResource(R.string.profile_pro_remaining, persianDigits(days)), color = OnBoardMuted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RankEmblem(progress.rank, 34.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                progress.rank.title,
                style = MaterialTheme.typography.titleSmall,
                color = BoardAccent
            )
        }
        Text(
            stringResource(
                R.string.rank_level_points,
                persianDigits(progress.rank.level),
                persianDigits(progress.points)
            ),
            style = MaterialTheme.typography.bodySmall, color = OnBoardMuted
        )
    }
}

/** The wallet, opened from the profile (its own section; back returns here). */
@Composable
private fun WalletRow(onClick: () -> Unit) {
    OpenRow(
        Icons.Default.AccountBalanceWallet,
        R.string.tab_wallet,
        R.string.profile_wallet_hint,
        onClick
    )
}

/** A row that opens a section of its own from the profile. */
@Composable
private fun OpenRow(icon: ImageVector, title: Int, hint: Int, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The avatars in a dialog, opened from under the profile picture; a pick closes it. */
@Composable
private fun AvatarDialog(
    selected: Int,
    pro: Boolean,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp)
            ) {
                AvatarCard(selected, pro, onPick)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(
                        stringResource(R.string.common_cancel)
                    )
                }
            }
        }
    }
}

/** For blind passengers (owner, Nov 2026): an eligibility inquiry, not yet available. */
@Composable
private fun BlindAccessCard() {
    SectionCard(stringResource(R.string.blind_title)) {
        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.blind_inquiry), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.blind_inquiry_unavailable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
