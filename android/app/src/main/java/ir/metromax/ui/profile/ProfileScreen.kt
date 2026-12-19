package ir.metromax.ui.profile

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import ir.metromax.ui.wallet.WalletShortcut
import ir.metromax.ui.components.withFont
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.BoardTrack
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted
import ir.metromax.util.format.persianDigits

/** Profile: who I am, identity checks, the Pro subscription, my avatar and my rank. */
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

    val scroll = rememberScrollState()
    val invite by vm.pendingInvite.collectAsStateWithLifecycle()
    var detail by rememberSaveable(vm.accountOwner(), invite) {
        mutableStateOf(if (invite != null) ProfileDetail.INVITE else null)
    }
    val page = detail
    if (page != null) {
        BackHandler { detail = null }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = { detail = null }) { Text(stringResource(R.string.profile_login_back)) }
            when (page) {
                ProfileDetail.PERSONAL -> PersonalCard(profile, onSave = { first, last ->
                    vm.updateProfile { it.copy(firstName = first, lastName = last) }
                })
                ProfileDetail.IDENTITY -> KycCard(vm, profile)
                ProfileDetail.BUSINESS -> MyBusinessCard(viewModel(), onOpenShop)
                ProfileDetail.HEALTH -> HealthCard()
                ProfileDetail.INVITE -> InviteCard(vm)
                ProfileDetail.SUPPORT -> ProCard(vm, profile)
            }
        }
        return
    }
    Column(
        Modifier
            .verticalScroll(scroll)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProfileHeader(profile, progress) { choosingAvatar = true }
        WalletShortcut(onWallet)
        ProfileDashboard(
            onCompetition, onMedals, onTravel,
            onSecurity = { flow.security = true },
            onDetail = { detail = it }
        )
        SessionActions(vm.login::submit, flow::discard)
    }
}

/** Keep the passenger's rank and avatar together above the shortcuts. */
@Composable
internal fun ProfileHeader(profile: Profile, progress: RankProgress, chooseAvatar: () -> Unit) {
    val pro = profile.access().pro
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(BoardBg)
            .padding(18.dp)
    ) {
        val beside = maxWidth >= HEADER_ROOM.withFont()
        Column {
            Row(verticalAlignment = Alignment.Top) {
                // The picture, and under it the button that changes it.
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AvatarView(
                        Avatars.get(profile.avatar),
                        88.dp,
                        Modifier.clickable(onClick = chooseAvatar))
                    TextButton(onClick = chooseAvatar) {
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
}

/** The width the header needs, at the normal font, to hold them beside the picture. */
private val HEADER_ROOM = 238.dp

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
