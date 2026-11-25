package ir.metromax.ui.profile

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.metromax.R
import ir.metromax.profile.Avatars
import ir.metromax.profile.Points
import ir.metromax.profile.Profile
import ir.metromax.profile.Ranks
import ir.metromax.util.format.persianDigits
import ir.metromax.ui.theme.BoardInk
import ir.metromax.ui.theme.MetroYellow
import ir.metromax.ui.theme.BoardAccent
import ir.metromax.ui.theme.BoardTrack
import ir.metromax.ui.theme.BoardBg
import ir.metromax.ui.theme.OnBoard
import ir.metromax.ui.theme.OnBoardMuted

/** Profile: who I am, identity checks, the Pro subscription, my avatar and my rank. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(vm: ProfileViewModel, onCompetition: () -> Unit, onOpenShop: (Long) -> Unit = {}) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val admin by vm.isAdmin.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshStats() }
    val progress = Ranks.progress(Points.of(stats))
    val pro = profile.isPro()

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header: avatar, name, Pro, rank.
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(BoardBg).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarView(Avatars.get(profile.avatar), 88.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    // A long name wraps; the Pro mark keeps its room (it was squeezed to nothing at a large font).
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(profile.displayName.ifEmpty { stringResource(R.string.profile_guest) },
                            style = MaterialTheme.typography.titleLarge, color = OnBoard)
                        if (pro) ProBadge()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RankEmblem(progress.rank, 34.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(progress.rank.title, style = MaterialTheme.typography.titleSmall, color = BoardAccent)
                    }
                    Text(stringResource(R.string.rank_level_points, persianDigits(progress.rank.level), persianDigits(progress.points)),
                        style = MaterialTheme.typography.bodySmall, color = OnBoardMuted)
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { progress.fraction }, color = BoardAccent, trackColor = BoardTrack,
                gapSize = 0.dp, drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
            Spacer(Modifier.height(10.dp))
            Button(onClick = onCompetition, colors = ButtonDefaults.buttonColors(containerColor = MetroYellow, contentColor = BoardInk)) {
                Icon(Icons.Default.EmojiEvents, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.profile_competition))
            }
        }

        PersonalCard(profile, onSave = { f, l, n, m ->
            // A new mobile must be confirmed again, and a new code or mobile matched again (Shahkar).
            vm.updateProfile {
                it.copy(firstName = f, lastName = l, nationalId = n, mobile = m,
                    mobileVerified = it.mobileVerified && m == it.mobile,
                    identityVerified = it.identityVerified && m == it.mobile && n == it.nationalId)
            }
        })
        IdentityCard(vm, profile)
        KycCard(vm, profile)
        MyBusinessCard(viewModel(), onOpenShop)
        InviteCard(vm)
        ProCard(vm, profile, admin)
        AvatarCard(profile.avatar, pro) { n -> vm.updateProfile { it.copy(avatar = n) } }
    }
}
